package com.example.automation

import android.annotation.SuppressLint
import android.content.Context
import android.content.MutableContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.net.http.SslError
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.ByteArrayInputStream

data class SoloHostUiState(
  val taskRendererFailed: Boolean = false,
  val igRendererFailed: Boolean = false,
)

/**
 * Persistent, lifecycle-independent host for Solo Mode's dual WebViews (PR Social + Instagram).
 *
 * Previously, both WebViews lived inside Compose `AndroidView` + `LaunchedEffect`, which meant
 * backgrounding `MainActivity` stopped Compose recomposition and collapsed `igWebView` to
 * `View.GONE` (0x0), freezing Instagram rendering & DOM detection forever.
 *
 * Now:
 * - Commands from [AutomationCoordinator.browserCommands] are collected directly on Main thread,
 *   even when `MainActivity` is stopped or destroyed.
 * - WebViews seamlessly move between [BrowserScreen] (foreground) and
 *   [KeepAliveForegroundService]'s offscreen `VirtualDisplay` + `Presentation` (background),
 *   staying `View.VISIBLE` with real viewport dimensions at all times.
 */
object SoloWebViewHost {

  private val errorHandler = CoroutineExceptionHandler { _, throwable ->
    CrashLogStore.recordThrowable("SOLO_WEBVIEW_HOST", throwable)
  }
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + errorHandler)
  private val mainHandler = Handler(Looper.getMainLooper())

  private val _uiState = MutableStateFlow(SoloHostUiState())
  val uiState: StateFlow<SoloHostUiState> = _uiState.asStateFlow()

  @Volatile private var initialized = false
  @Volatile private var appContext: Context? = null

  private var taskCtxWrapper: MutableContextWrapper? = null
  private var igCtxWrapper: MutableContextWrapper? = null
  private var taskWebView: WebView? = null
  private var igWebView: WebView? = null

  private var lastTaskUrl: String = TaskSite.PR_SOCIAL.tasksUrl
  private var lastIgUrl: String = InstagramWebEngine.INSTAGRAM_HOME_URL

  private var taskCrashAttempts = 0
  private var igCrashAttempts = 0
  private var pendingTaskRebuildJob: Job? = null
  private var pendingIgRebuildJob: Job? = null

  private var fgTaskContainer: FrameLayout? = null
  private var fgIgContainer: FrameLayout? = null
  private var fgContext: Context? = null
  private var fgWindowProvider: (() -> Window?)? = null

  private var isAttachedToBackground = false
  private var bgRoot: FrameLayout? = null
  private var bgWindow: Window? = null

  fun init(context: Context) {
    val ctx = context.applicationContext
    appContext = ctx
    if (initialized) return
    initialized = true

    AutomationCoordinator.instagramPixelProbe = { cssRect, actionType, callback ->
      mainHandler.post {
        val wv = igWebView
        if (wv == null || wv.width <= 0 || wv.height <= 0 || (!wv.isShown && !isAttachedToBackground)) {
          callback(VisualAnalysisResult(VisualButtonState.UNKNOWN, summary = "IG non visible"))
          return@post
        }
        val activeWindow = if (isAttachedToBackground) bgWindow else fgWindowProvider?.invoke()
        probeWebViewRegionColor(wv, cssRect, actionType, activeWindow, mainHandler, callback)
      }
    }

    mainHandler.post {
      ensureTaskWebView()
      ensureIgWebView()
    }

    scope.launch {
      AutomationCoordinator.browserCommands.collect { cmd ->
        handleBrowserCommand(cmd)
      }
    }

    scope.launch {
      AutomationCoordinator.state.collectLatest { st ->
        applyResumeAndPriority(st)
        if (isAttachedToBackground) {
          syncBackgroundZOrder(st.browserPane)
        }
      }
    }
  }

  fun attachForeground(
    activityContext: Context,
    taskContainer: FrameLayout,
    igContainer: FrameLayout,
    windowProvider: () -> Window?,
  ) {
    init(activityContext.applicationContext)
    fgContext = activityContext
    fgTaskContainer = taskContainer
    fgIgContainer = igContainer
    fgWindowProvider = windowProvider

    if (!isAttachedToBackground) {
      attachWebViewsToForeground()
    }
    reportIgHostStatus()
  }

  fun detachForeground(taskContainer: FrameLayout, igContainer: FrameLayout) {
    if (fgTaskContainer === taskContainer) {
      if (!isAttachedToBackground) {
        runCatching {
          taskWebView?.let { wv ->
            if (wv.parent === taskContainer) taskContainer.removeView(wv)
          }
        }
      }
      fgTaskContainer = null
    }
    if (fgIgContainer === igContainer) {
      if (!isAttachedToBackground) {
        runCatching {
          igWebView?.let { wv ->
            if (wv.parent === igContainer) igContainer.removeView(wv)
          }
        }
      }
      fgIgContainer = null
    }
    if (fgTaskContainer == null && fgIgContainer == null) {
      fgWindowProvider = null
      fgContext = null
      if (!isAttachedToBackground) {
        appContext?.let { app ->
          runCatching {
            taskCtxWrapper?.baseContext = app
            igCtxWrapper?.baseContext = app
          }
        }
      }
    }
    reportIgHostStatus()
  }

  fun attachBackground(root: FrameLayout, presentationWindow: Window?) {
    init(root.context.applicationContext)
    isAttachedToBackground = true
    bgRoot = root
    bgWindow = presentationWindow

    val taskWv = ensureTaskWebView()
    val igWv = ensureIgWebView()

    runCatching {
      taskCtxWrapper?.baseContext = root.context
      igCtxWrapper?.baseContext = root.context
    }

    if (igWv != null) moveWebViewToContainer(igWv, root)
    if (taskWv != null) moveWebViewToContainer(taskWv, root)

    val st = AutomationCoordinator.state.value
    syncBackgroundZOrder(st.browserPane)
    applyResumeAndPriority(st)
    reportIgHostStatus()
  }

  fun detachBackground() {
    if (!isAttachedToBackground) return
    val oldRoot = bgRoot
    isAttachedToBackground = false
    bgRoot = null
    bgWindow = null

    if (fgTaskContainer != null || fgIgContainer != null) {
      attachWebViewsToForeground()
    } else {
      runCatching {
        taskWebView?.let { wv -> if (wv.parent === oldRoot) oldRoot?.removeView(wv) }
        igWebView?.let { wv -> if (wv.parent === oldRoot) oldRoot?.removeView(wv) }
      }
      appContext?.let { app ->
        runCatching {
          taskCtxWrapper?.baseContext = app
          igCtxWrapper?.baseContext = app
        }
      }
    }
    reportIgHostStatus()
  }

  private var lastMeasuredIgWidthPx = 0
  private var lastMeasuredIgHeightPx = 0

  private fun ensureWebViewNonZeroSize(wv: WebView, target: FrameLayout?) {
    val container = target ?: (wv.parent as? FrameLayout)
    val cw = container?.width ?: 0
    val ch = container?.height ?: 0
    val targetW = when {
      cw > 0 -> cw
      lastMeasuredIgWidthPx > 0 && wv === igWebView -> lastMeasuredIgWidthPx
      else -> appContext?.resources?.displayMetrics?.widthPixels?.coerceAtLeast(900) ?: 1080
    }
    val targetH = when {
      ch > 0 -> ch
      lastMeasuredIgHeightPx > 0 && wv === igWebView -> lastMeasuredIgHeightPx
      else -> ((appContext?.resources?.displayMetrics?.heightPixels ?: 1920) * 0.85f).toInt().coerceAtLeast(1400)
    }
    if ((wv.width <= 0 || wv.height <= 0) && targetW > 0 && targetH > 0) {
      runCatching {
        val wSpec = View.MeasureSpec.makeMeasureSpec(targetW, View.MeasureSpec.EXACTLY)
        val hSpec = View.MeasureSpec.makeMeasureSpec(targetH, View.MeasureSpec.EXACTLY)
        wv.measure(wSpec, hSpec)
        wv.layout(0, 0, targetW, targetH)
      }
    }
  }

  private fun reportIgHostStatus() {
    val wv = igWebView
    val mode = when {
      isAttachedToBackground && bgWindow != null -> "BG Presentation"
      isAttachedToBackground -> "BG Fallback Layout"
      fgIgContainer != null -> "Foreground"
      else -> "Détaché"
    }
    val parent = wv?.parent as? ViewGroup
    val parentInfo = if (wv != null && (wv.width <= 0 || wv.height <= 0) && parent != null) {
      " parent=${parent.width}x${parent.height}"
    } else {
      ""
    }
    val dims = if (wv != null) "${wv.width}x${wv.height} vis=${wv.visibility == View.VISIBLE} att=${wv.isAttachedToWindow}$parentInfo" else "wv=null"
    AutomationCoordinator.updateIgHostDebugStatus("$mode ($dims)")
  }

  fun retryTaskWebView() {
    mainHandler.post {
      pendingTaskRebuildJob?.cancel()
      taskCrashAttempts = 0
      _uiState.update { it.copy(taskRendererFailed = false) }
      destroyTaskWebView()
      ensureTaskWebView()
      reattachToActiveHost()
    }
  }

  fun retryIgWebView() {
    mainHandler.post {
      pendingIgRebuildJob?.cancel()
      igCrashAttempts = 0
      _uiState.update { it.copy(igRendererFailed = false) }
      destroyIgWebView()
      ensureIgWebView()
      reattachToActiveHost()
    }
  }

  private fun attachWebViewsToForeground() {
    val actCtx = fgContext ?: appContext ?: return
    runCatching {
      taskCtxWrapper?.baseContext = actCtx
      igCtxWrapper?.baseContext = actCtx
    }
    fgTaskContainer?.let { container ->
      ensureTaskWebView()?.let { wv -> moveWebViewToContainer(wv, container) }
    }
    fgIgContainer?.let { container ->
      ensureIgWebView()?.let { wv -> moveWebViewToContainer(wv, container) }
    }
    applyResumeAndPriority(AutomationCoordinator.state.value)
  }

  private fun reattachToActiveHost() {
    if (isAttachedToBackground) {
      bgRoot?.let { attachBackground(it, bgWindow) }
    } else {
      attachWebViewsToForeground()
    }
  }

  private fun syncBackgroundZOrder(pane: BrowserPane) {
    val taskWv = taskWebView
    val igWv = igWebView
    if (taskWv == null && igWv == null) return
    runCatching {
      taskWv?.visibility = View.VISIBLE
      igWv?.visibility = View.VISIBLE
      if (pane == BrowserPane.INSTAGRAM) {
        igWv?.bringToFront()
      } else {
        taskWv?.bringToFront()
      }
      bgRoot?.requestLayout()
    }
  }

  private fun moveWebViewToContainer(wv: WebView, target: FrameLayout) {
    runCatching {
      val currentParent = wv.parent as? ViewGroup
      if (currentParent !== target) {
        currentParent?.removeView(wv)
        target.addView(
          wv,
          FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
          ),
        )
      }
      wv.visibility = View.VISIBLE
      wv.requestLayout()
      target.requestLayout()
      ensureWebViewNonZeroSize(wv, target)
      target.post {
        ensureWebViewNonZeroSize(wv, target)
        if (wv === igWebView) reportIgHostStatus()
      }
    }.onFailure { CrashLogStore.recordThrowable("WEBVIEW_REPARENT", it) }
  }

  private fun applyResumeAndPriority(st: AutomationState) {
    val activeBg = isAttachedToBackground || (st.isRunning && !st.isPaused)
    if (!st.isAppInForeground && !activeBg) return

    val taskWv = taskWebView
    val igWv = igWebView
    runCatching {
      taskWv?.onResume()
      igWv?.onResume()
      taskWv?.resumeTimers()
      igWv?.resumeTimers()
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val showIg = st.browserPane == BrowserPane.INSTAGRAM
      val isSplit = st.browserPane == BrowserPane.SPLIT
      val keepBothHot = isAttachedToBackground || (st.isRunning && !st.isPaused)
      runCatching {
        taskWv?.setRendererPriorityPolicy(
          if (keepBothHot || !showIg || isSplit) WebView.RENDERER_PRIORITY_IMPORTANT else WebView.RENDERER_PRIORITY_BOUND,
          true,
        )
      }
      runCatching {
        igWv?.setRendererPriorityPolicy(
          if (keepBothHot || showIg || isSplit) WebView.RENDERER_PRIORITY_IMPORTANT else WebView.RENDERER_PRIORITY_BOUND,
          true,
        )
      }
    }
  }

  private fun handleBrowserCommand(cmd: BrowserCommand) {
    val taskWv = if (
      cmd !is BrowserCommand.LoadInstagramUrl &&
      cmd !is BrowserCommand.HardReloadInstagram &&
      cmd !is BrowserCommand.InjectInstagramScan
    ) {
      taskWebView ?: ensureTaskWebView()
    } else {
      taskWebView
    }
    val igWv = when (cmd) {
      is BrowserCommand.LoadInstagramUrl,
      is BrowserCommand.HardReloadInstagram,
      -> igWebView ?: ensureIgWebView(loadInitialUrl = false)
      is BrowserCommand.InjectInstagramScan,
      BrowserCommand.ReloadInstagram,
      BrowserCommand.GoBackInstagram,
      BrowserCommand.GoForwardInstagram,
      BrowserCommand.ClearCookiesAndReload,
      -> igWebView ?: ensureIgWebView()
      else -> igWebView
    }

    when (cmd) {
      is BrowserCommand.LoadUrl -> {
        lastTaskUrl = cmd.url
        taskWv?.loadUrl(cmd.url)
      }
      is BrowserCommand.LoadInstagramUrl -> {
        lastIgUrl = cmd.url
        igWv?.let { wv ->
          wv.visibility = View.VISIBLE
          if (wv.width <= 0 || wv.height <= 0) {
            ensureWebViewNonZeroSize(wv, if (isAttachedToBackground) bgRoot else fgIgContainer)
          }
          wv.onResume()
          wv.resumeTimers()
          if (isAttachedToBackground) syncBackgroundZOrder(BrowserPane.INSTAGRAM)
          reportIgHostStatus()
          AutomationCoordinator.debugLog(
            "LoadInstagramUrl exécuté",
            details = "${cmd.url} | ${wv.width}x${wv.height} att=${wv.isAttachedToWindow} bg=$isAttachedToBackground",
          )
          wv.loadUrl(cmd.url)
        } ?: AutomationCoordinator.debugLog("LoadInstagramUrl : igWebView NULL", details = cmd.url)
      }
      is BrowserCommand.HardReloadInstagram -> {
        lastIgUrl = cmd.url
        val current = igWv
        if (current != null && (current.width <= 0 || current.height <= 0)) {
          ensureWebViewNonZeroSize(current, if (isAttachedToBackground) bgRoot else fgIgContainer)
        }
        if (current == null || !current.isAttachedToWindow || current.width <= 0) {
          AutomationCoordinator.debugLog(
            "HardReload → Recréation igWebView",
            details = "null=${current == null} att=${current?.isAttachedToWindow} w=${current?.width} | ${cmd.url}",
          )
          destroyIgWebView()
          val rebuilt = ensureIgWebView(loadInitialUrl = false)
          reattachToActiveHost()
          rebuilt?.let { wv ->
            wv.visibility = View.VISIBLE
            ensureWebViewNonZeroSize(wv, if (isAttachedToBackground) bgRoot else fgIgContainer)
            wv.onResume()
            wv.resumeTimers()
            if (isAttachedToBackground) syncBackgroundZOrder(BrowserPane.INSTAGRAM)
            reportIgHostStatus()
            wv.loadUrl(cmd.url)
          }
        } else {
          AutomationCoordinator.debugLog(
            "HardReload → stop+clearCache+loadUrl",
            details = "${cmd.url} | ${current.width}x${current.height} bg=$isAttachedToBackground",
          )
          current.visibility = View.VISIBLE
          current.stopLoading()
          current.clearCache(false)
          current.onResume()
          current.resumeTimers()
          if (isAttachedToBackground) syncBackgroundZOrder(BrowserPane.INSTAGRAM)
          reportIgHostStatus()
          current.loadUrl(cmd.url)
        }
      }
      BrowserCommand.Reload -> taskWv?.reload()
      BrowserCommand.ReloadInstagram -> igWv?.reload()
      BrowserCommand.GoBack -> if (taskWv?.canGoBack() == true) taskWv.goBack()
      BrowserCommand.GoBackInstagram -> if (igWv?.canGoBack() == true) igWv.goBack()
      BrowserCommand.GoForward -> if (taskWv?.canGoForward() == true) taskWv.goForward()
      BrowserCommand.GoForwardInstagram -> if (igWv?.canGoForward() == true) igWv.goForward()
      BrowserCommand.FlushCookies -> runCatching { CookieManager.getInstance().flush() }
      BrowserCommand.ClearCookiesAndReload -> {
        runCatching {
          val cm = CookieManager.getInstance()
          cm.removeAllCookies { cm.flush() }
          taskWv?.clearCache(true)
          taskWv?.clearHistory()
          igWv?.clearCache(true)
          igWv?.clearHistory()
          val homeSiteUrl = AutomationCoordinator.state.value.activeSite.tasksUrl
          lastTaskUrl = homeSiteUrl
          lastIgUrl = InstagramWebEngine.INSTAGRAM_HOME_URL
          taskWv?.loadUrl(homeSiteUrl)
          igWv?.loadUrl(InstagramWebEngine.INSTAGRAM_HOME_URL)
        }
      }
      is BrowserCommand.InjectDomScan -> {
        val script = BrowserTaskEngine.buildDomActionScript(
          site = cmd.site,
          phaseName = cmd.phaseName,
          allowOpenTask = cmd.allowOpenTask,
          allowClickVerify = cmd.allowClickVerify,
          allowClickNext = cmd.allowClickNext,
          skipComments = cmd.skipComments,
          skippedHandlesJson = cmd.skippedHandlesJson,
          stepCooldownMs = cmd.stepCooldownMs,
          allowCancelTask = cmd.allowCancelTask,
          allowClickReverify = cmd.allowClickReverify,
          waitingForVerifyOutcome = cmd.waitingForVerifyOutcome,
          followOnly = cmd.followOnly,
          directTurboVerify = cmd.directTurboVerify,
        )
        taskWv?.evaluateJavascript(script, null)
      }
      is BrowserCommand.InjectRawPrJs -> {
        taskWv?.evaluateJavascript(cmd.script, null)
      }
      is BrowserCommand.InjectInstagramScan -> {
        val script = InstagramWebEngine.buildInstagramActionScript(
          actionType = cmd.actionType,
          stepCooldownMs = cmd.stepCooldownMs,
          verifyOnly = cmd.verifyOnly,
        )
        igWv?.evaluateJavascript(script, null)
      }
    }
  }

  @SuppressLint("SetJavaScriptEnabled")
  private fun ensureTaskWebView(): WebView? {
    taskWebView?.let { return it }
    if (_uiState.value.taskRendererFailed) return null
    val app = appContext ?: return null
    val wrapper = taskCtxWrapper ?: MutableContextWrapper(fgContext ?: bgRoot?.context ?: app).also {
      taskCtxWrapper = it
    }
    val wv = createBaseWebView(wrapper).apply {
      addJavascriptInterface(
        PrTurboWebBridge(
          onDomEventCallback = { json -> AutomationCoordinator.onDomEventJson(json) },
          onInstagramUrlCallback = { url, label -> AutomationCoordinator.onInstantInstagramUrlFromJs(url, label) },
          onInstagramDomEventCallback = {},
          onJsErrorCallback = { msg, url -> AutomationCoordinator.onJsError(msg, url) },
        ),
        "PrTurboBridge",
      )
      val popupHookJs = BrowserTaskEngine.buildInstantPopupHookScript()
      webViewClient = object : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
          val reqUrl = request?.url?.toString()
          if (DataSaverInterceptor.shouldBlockTaskSiteRequest(reqUrl, AutomationCoordinator.state.value.dataSaverEnabled)) {
            AutomationCoordinator.recordDataRequestBlocked()
            return emptyWebResourceResponse()
          }
          return super.shouldInterceptRequest(view, request)
        }

        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
          if (!url.isNullOrBlank()) {
            lastTaskUrl = url
            AutomationCoordinator.onBrowserPageStarted(url)
          }
          view?.evaluateJavascript(popupHookJs, null)
        }

        override fun onPageFinished(view: WebView?, url: String?) {
          val safeUrl = url.orEmpty()
          if (safeUrl.isNotBlank()) lastTaskUrl = safeUrl
          view?.evaluateJavascript(popupHookJs, null)
          runCatching { CookieManager.getInstance().flush() }
          AutomationCoordinator.onBrowserPageFinished(safeUrl, view?.title.orEmpty())
        }

        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
          val target = request?.url?.toString() ?: return false
          return AutomationCoordinator.onExternalUrlIntercepted(target)
        }

        @Deprecated("Deprecated in Java")
        override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
          if (url.isNullOrBlank()) return false
          return AutomationCoordinator.onExternalUrlIntercepted(url)
        }

        override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
          if (request?.isForMainFrame == true) {
            val desc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) error?.description?.toString().orEmpty() else "Erreur chargement"
            AutomationCoordinator.onBrowserError(desc, request.url?.toString().orEmpty())
          }
        }

        override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: SslError?) {
          handler?.cancel()
          AutomationCoordinator.onBrowserSslError(error?.url.orEmpty())
        }

        override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
          val didCrash = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) detail?.didCrash() == true else true
          val priority = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) detail?.rendererPriorityAtExit() ?: 0 else 0
          val shouldRebuild = AutomationCoordinator.onWebViewRendererCrashed(didCrash, priority)
          destroyTaskWebView()
          taskCrashAttempts++
          if (shouldRebuild && taskCrashAttempts <= 3) {
            val backoffMs = (1_200L * taskCrashAttempts).coerceAtMost(4_500L)
            pendingTaskRebuildJob?.cancel()
            pendingTaskRebuildJob = scope.launch {
              delay(backoffMs)
              ensureTaskWebView()
              reattachToActiveHost()
            }
          } else {
            _uiState.update { it.copy(taskRendererFailed = true) }
          }
          return true
        }
      }
      webChromeClient = object : WebChromeClient() {
        override fun onProgressChanged(view: WebView?, newProgress: Int) {
          AutomationCoordinator.onBrowserProgressChanged(newProgress)
        }

        override fun onCreateWindow(
          view: WebView?,
          isDialog: Boolean,
          isUserGesture: Boolean,
          resultMsg: Message?,
        ): Boolean {
          val tempWebView = WebView(app)
          var destroyed = false
          val destroyTemp = {
            if (!destroyed) {
              destroyed = true
              runCatching { tempWebView.destroy() }
            }
          }
          mainHandler.postDelayed(destroyTemp, 3_000L)
          tempWebView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView?, req: WebResourceRequest?): Boolean {
              val u = req?.url?.toString()
              if (!u.isNullOrBlank()) {
                val handled = AutomationCoordinator.onExternalUrlIntercepted(u)
                if (!handled) view?.loadUrl(u)
              }
              destroyTemp()
              return true
            }

            override fun onPageStarted(v: WebView?, url: String?, favicon: Bitmap?) {
              if (!url.isNullOrBlank() && url != "about:blank") {
                val handled = AutomationCoordinator.onExternalUrlIntercepted(url)
                if (!handled) view?.loadUrl(url)
                destroyTemp()
              }
            }

            override fun onRenderProcessGone(v: WebView?, detail: RenderProcessGoneDetail?): Boolean {
              destroyTemp()
              return true
            }
          }
          (resultMsg?.obj as? WebView.WebViewTransport)?.webView = tempWebView
          resultMsg?.sendToTarget()
          return true
        }

        override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
          if (consoleMessage != null && consoleMessage.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
            AutomationCoordinator.log(
              LogLevel.WARNING,
              "Console Web: ${consoleMessage.message().take(160)}",
              details = "${consoleMessage.sourceId()}:${consoleMessage.lineNumber()}",
              category = LogCategory.WEB,
            )
          }
          return true
        }
      }
      val startUrl = lastTaskUrl.ifBlank { AutomationCoordinator.state.value.currentUrl.ifBlank { TaskSite.PR_SOCIAL.tasksUrl } }
      loadUrl(startUrl)
    }
    taskWebView = wv
    if (isAttachedToBackground) {
      bgRoot?.let { moveWebViewToContainer(wv, it) }
    } else {
      fgTaskContainer?.let { moveWebViewToContainer(wv, it) }
    }
    return wv
  }

  @SuppressLint("SetJavaScriptEnabled")
  private fun ensureIgWebView(loadInitialUrl: Boolean = true): WebView? {
    igWebView?.let { return it }
    if (_uiState.value.igRendererFailed) return null
    val app = appContext ?: return null
    val wrapper = igCtxWrapper ?: MutableContextWrapper(fgContext ?: bgRoot?.context ?: app).also {
      igCtxWrapper = it
    }
    val wv = createBaseWebView(wrapper).apply {
      settings.loadsImagesAutomatically = true
      settings.blockNetworkImage = false
      addJavascriptInterface(
        PrTurboWebBridge(
          onDomEventCallback = {},
          onInstagramUrlCallback = { url, _ -> loadUrl(url) },
          onInstagramDomEventCallback = { json -> AutomationCoordinator.onInstagramDomEventJson(json) },
          onJsErrorCallback = { msg, url -> AutomationCoordinator.onJsError(msg, url) },
        ),
        "PrTurboBridge",
      )
      webViewClient = object : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
          val reqUrl = request?.url?.toString()
          val igState = AutomationCoordinator.state.value
          if (
            DataSaverInterceptor.shouldBlockInstagramRequest(
              rawUrl = reqUrl,
              dataSaverEnabled = igState.dataSaverEnabled,
              pageUrl = igState.igCurrentUrl,
              bypassMediaForRecovery = AutomationCoordinator.shouldBypassDataSaverForRecovery(),
            )
          ) {
            AutomationCoordinator.recordDataRequestBlocked(reqUrl, isInstagram = true)
            return emptyWebResourceResponse()
          }
          return super.shouldInterceptRequest(view, request)
        }

        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
          if (!url.isNullOrBlank()) {
            lastIgUrl = url
            AutomationCoordinator.onIgPageStarted(url)
          }
          reportIgHostStatus()
          view?.evaluateJavascript(
            DataSaverInterceptor.buildInstagramMediaKillerScript(AutomationCoordinator.state.value.dataSaverEnabled),
            null,
          )
        }

        override fun onPageFinished(view: WebView?, url: String?) {
          val safeUrl = url.orEmpty()
          if (safeUrl.isNotBlank()) lastIgUrl = safeUrl
          view?.evaluateJavascript(
            DataSaverInterceptor.buildInstagramMediaKillerScript(AutomationCoordinator.state.value.dataSaverEnabled),
            null,
          )
          runCatching { CookieManager.getInstance().flush() }
          reportIgHostStatus()
          AutomationCoordinator.onIgPageFinished(safeUrl, view?.title.orEmpty())
        }

        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
          val target = request?.url?.toString() ?: return false
          val lower = target.lowercase()
          if (
            lower.startsWith("intent://") ||
            lower.startsWith("instagram://") ||
            lower.startsWith("market://") ||
            lower.contains("l.instagram.com/")
          ) {
            val resolved = BrowserTaskEngine.resolveInstagramDeepLink(target)
            AutomationCoordinator.debugLog(
              "IG deep link intercepté",
              details = "raw=${target.take(80)} -> resolved=$resolved",
            )
            if (resolved != null) view?.loadUrl(resolved)
            return true
          }
          val isHttp = lower.startsWith("http://") || lower.startsWith("https://")
          if (!isHttp) {
            AutomationCoordinator.debugLog("IG schéma bloqué", details = target.take(90))
            return true
          }
          val isAllowed = BrowserTaskEngine.isInstagramUrl(target) ||
            lower.contains("facebook.com") ||
            lower.contains("meta.com") ||
            lower.contains("fbcdn.net") ||
            lower.contains("accounts.google.com") ||
            lower.contains("recaptcha") ||
            lower.contains("hcaptcha") ||
            lower.contains("arkoselabs")
          if (!isAllowed) {
            AutomationCoordinator.debugLog("IG redirection externe bloquée", details = target.take(90))
            return true
          }
          return false
        }

        override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
          if (request?.isForMainFrame == true) {
            val desc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) error?.description?.toString().orEmpty() else "Erreur réseau IG"
            AutomationCoordinator.onIgPageError(desc, request.url?.toString().orEmpty())
          }
        }

        override fun onReceivedHttpError(
          view: WebView?,
          request: WebResourceRequest?,
          errorResponse: WebResourceResponse?,
        ) {
          AutomationCoordinator.onIgHttpError(
            statusCode = errorResponse?.statusCode ?: 0,
            url = request?.url?.toString().orEmpty(),
            isMainFrame = request?.isForMainFrame == true,
          )
        }

        override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: SslError?) {
          handler?.cancel()
          AutomationCoordinator.onBrowserSslError(error?.url.orEmpty())
        }

        override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
          val didCrash = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) detail?.didCrash() == true else true
          val priority = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) detail?.rendererPriorityAtExit() ?: 0 else 0
          val shouldRebuild = AutomationCoordinator.onWebViewRendererCrashed(didCrash, priority)
          destroyIgWebView()
          igCrashAttempts++
          if (shouldRebuild && igCrashAttempts <= 3) {
            val backoffMs = (1_200L * igCrashAttempts).coerceAtMost(4_500L)
            pendingIgRebuildJob?.cancel()
            pendingIgRebuildJob = scope.launch {
              delay(backoffMs)
              ensureIgWebView()
              reattachToActiveHost()
            }
          } else {
            _uiState.update { it.copy(igRendererFailed = true) }
          }
          return true
        }
      }
      webChromeClient = object : WebChromeClient() {
        override fun onProgressChanged(view: WebView?, newProgress: Int) {
          AutomationCoordinator.onIgProgressChanged(newProgress)
        }

        override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
          if (consoleMessage != null && consoleMessage.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
            AutomationCoordinator.debugLog(
              "IG Console Error: ${consoleMessage.message().take(120)}",
              details = "${consoleMessage.sourceId()}:${consoleMessage.lineNumber()}",
              throttledKey = "ig_console_${consoleMessage.message().take(32)}",
              minIntervalMs = 2_500L,
            )
          }
          return true
        }
      }
      if (loadInitialUrl) {
        val startUrl = lastIgUrl.ifBlank { AutomationCoordinator.state.value.igCurrentUrl.ifBlank { InstagramWebEngine.INSTAGRAM_HOME_URL } }
        loadUrl(startUrl)
      }
    }
    wv.addOnLayoutChangeListener { _, left, top, right, bottom, _, _, _, _ ->
      val w = right - left
      val h = bottom - top
      if (w > 0 && h > 0) {
        lastMeasuredIgWidthPx = w
        lastMeasuredIgHeightPx = h
        reportIgHostStatus()
      }
    }
    igWebView = wv
    if (isAttachedToBackground) {
      bgRoot?.let { moveWebViewToContainer(wv, it) }
    } else {
      fgIgContainer?.let { moveWebViewToContainer(wv, it) }
    }
    reportIgHostStatus()
    return wv
  }

  private fun destroyTaskWebView() {
    val wv = taskWebView
    taskWebView = null
    runCatching {
      wv?.stopLoading()
      (wv?.parent as? ViewGroup)?.removeView(wv)
      wv?.destroy()
    }
  }

  private fun destroyIgWebView() {
    val wv = igWebView
    igWebView = null
    runCatching {
      wv?.stopLoading()
      (wv?.parent as? ViewGroup)?.removeView(wv)
      wv?.destroy()
    }
  }

  private fun emptyWebResourceResponse(): WebResourceResponse =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
      WebResourceResponse(
        "text/plain",
        "utf-8",
        200,
        "OK",
        mapOf(
          "Access-Control-Allow-Origin" to "*",
          "Access-Control-Allow-Methods" to "GET, POST, OPTIONS",
          "Access-Control-Allow-Headers" to "*",
        ),
        ByteArrayInputStream(ByteArray(0)),
      )
    } else {
      WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
    }

  @SuppressLint("SetJavaScriptEnabled")
  private fun createBaseWebView(context: Context): WebView {
    val wv = WebView(context)
    wv.setBackgroundColor(android.graphics.Color.parseColor("#0B1120"))
    wv.layoutParams = ViewGroup.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT,
      ViewGroup.LayoutParams.MATCH_PARENT,
    )
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      runCatching {
        wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, true)
      }
    }
    val s = wv.settings
    s.javaScriptEnabled = true
    s.domStorageEnabled = true
    s.databaseEnabled = true
    s.loadsImagesAutomatically = true
    s.mediaPlaybackRequiresUserGesture = true
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
      s.offscreenPreRaster = false
    }
    s.useWideViewPort = false
    s.loadWithOverviewMode = false
    s.builtInZoomControls = true
    s.displayZoomControls = false
    s.setSupportMultipleWindows(true)
    s.javaScriptCanOpenWindowsAutomatically = true
    s.cacheMode = WebSettings.LOAD_DEFAULT
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
      s.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
    }
    s.userAgentString = BrowserTaskEngine.cleanChromeUserAgent(s.userAgentString.orEmpty())

    val cm = CookieManager.getInstance()
    cm.setAcceptCookie(true)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
      cm.setAcceptThirdPartyCookies(wv, true)
    }
    wv.onResume()
    wv.resumeTimers()
    return wv
  }

  private fun probeWebViewRegionColor(
    webView: WebView,
    cssRect: VisualRect,
    actionType: IgActionType,
    window: Window?,
    handler: Handler,
    callback: (VisualAnalysisResult) -> Unit,
  ) {
    runCatching {
      val scaleX = webView.width.toFloat() / cssRect.viewportWidth.coerceAtLeast(1f)
      val scaleY = webView.height.toFloat() / cssRect.viewportHeight.coerceAtLeast(1f)
      val viewLeft = (cssRect.left * scaleX).toInt().coerceIn(0, (webView.width - 2).coerceAtLeast(0))
      val viewTop = (cssRect.top * scaleY).toInt().coerceIn(0, (webView.height - 2).coerceAtLeast(0))
      val cropW = (cssRect.width * scaleX).toInt().coerceIn(8, (webView.width - viewLeft).coerceAtLeast(8))
      val cropH = (cssRect.height * scaleY).toInt().coerceIn(8, (webView.height - viewTop).coerceAtLeast(8))

      val targetW = cropW.coerceAtMost(96)
      val targetH = cropH.coerceAtMost(48)
      val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)

      fun analyzeAndRecycle(sourceBmp: Bitmap) {
        val result = runCatching { InstagramVisualDetector.classifyBitmap(sourceBmp, actionType) }
          .getOrElse { VisualAnalysisResult(VisualButtonState.UNKNOWN, summary = "Erreur analyse image") }
        runCatching { sourceBmp.recycle() }
        callback(result)
      }

      val canvasFallback = {
        runCatching {
          val c = Canvas(bmp)
          c.scale(targetW.toFloat() / cropW.toFloat(), targetH.toFloat() / cropH.toFloat())
          c.translate(-viewLeft.toFloat(), -viewTop.toFloat())
          webView.draw(c)
          analyzeAndRecycle(bmp)
        }.onFailure {
          runCatching { bmp.recycle() }
          callback(VisualAnalysisResult(VisualButtonState.UNKNOWN, summary = "Capture indisponible"))
        }
      }

      val useDirectCanvas = isAttachedToBackground || AutomationCoordinator.state.value.isInPipMode
      if (!useDirectCanvas && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && window != null) {
        val loc = IntArray(2)
        webView.getLocationInWindow(loc)
        val winRect = Rect(
          loc[0] + viewLeft,
          loc[1] + viewTop,
          loc[0] + viewLeft + cropW,
          loc[1] + viewTop + cropH,
        )
        runCatching {
          PixelCopy.request(
            window,
            winRect,
            bmp,
            { copyResult ->
              if (copyResult == PixelCopy.SUCCESS) {
                analyzeAndRecycle(bmp)
              } else {
                canvasFallback()
              }
            },
            handler,
          )
        }.onFailure {
          canvasFallback()
        }
      } else {
        canvasFallback()
      }
    }.onFailure {
      callback(VisualAnalysisResult(VisualButtonState.UNKNOWN, summary = "Erreur sonde visuelle"))
    }
  }
}
