package com.example.multiaccount

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import com.example.automation.AutomationCoordinator
import com.example.automation.BrowserTaskEngine
import com.example.automation.CrashLogStore
import com.example.automation.DataSaverInterceptor
import com.example.automation.PrTurboWebBridge
import com.example.automation.TaskSite
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.ByteArrayInputStream

/**
 * In-process background host for Multi-Compte (N1..N4) when AndroidX WebKit `MULTI_PROFILE`
 * is supported. Each slot gets its own isolated Chromium profile (`prturbo_slot_1..4`)
 * attached to [KeepAliveForegroundService]'s full-resolution `VirtualDisplay` + `Presentation`.
 */
object MultiSlotWebViewHost {

  private class SlotRuntime(
    val slotIndex: Int,
    var container: FrameLayout,
    var prWebView: WebView?,
    var igWebView: WebView?,
    val engine: SlotAutomationEngine,
  )

  private val errorHandler = CoroutineExceptionHandler { _, throwable ->
    CrashLogStore.recordThrowable("MULTI_SLOT_HOST", throwable)
  }
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + errorHandler)
  private val mainHandler = Handler(Looper.getMainLooper())

  @Volatile private var appContext: Context? = null
  private val runtimes = mutableMapOf<Int, SlotRuntime>()
  private var bgHostRoot: FrameLayout? = null

  fun init(context: Context) {
    appContext = context.applicationContext
  }

  fun attachBackground(root: FrameLayout) {
    appContext = root.context.applicationContext
    mainHandler.post {
      bgHostRoot = root
      val targetW = root.layoutParams?.width?.takeIf { it > 0 }
        ?: root.width.takeIf { it > 0 }
        ?: fallbackWidthPx(root.context)
      val targetH = root.layoutParams?.height?.takeIf { it > 0 }
        ?: root.height.takeIf { it > 0 }
        ?: fallbackHeightPx(root.context)

      runtimes.values.forEach { rt ->
        attachSlotContainerToRoot(rt, root, targetW, targetH)
      }
    }
  }

  fun detachBackground() {
    mainHandler.post {
      val root = bgHostRoot ?: return@post
      bgHostRoot = null
      runtimes.values.forEach { rt ->
        runCatching {
          if (rt.container.parent === root) root.removeView(rt.container)
        }
      }
    }
  }

  fun startSlot(context: Context, slotIndex: Int) {
    appContext = context.applicationContext
    mainHandler.post {
      val rt = getOrCreateRuntime(context.applicationContext, slotIndex)
      rt.engine.start()
    }
  }

  fun toggleSlot(context: Context, slotIndex: Int) {
    appContext = context.applicationContext
    mainHandler.post {
      val rt = getOrCreateRuntime(context.applicationContext, slotIndex)
      rt.engine.togglePauseResume()
    }
  }

  fun pauseSlot(slotIndex: Int) {
    mainHandler.post { runtimes[slotIndex]?.engine?.pause() }
  }

  fun resumeSlot(context: Context, slotIndex: Int) {
    appContext = context.applicationContext
    mainHandler.post {
      val rt = getOrCreateRuntime(context.applicationContext, slotIndex)
      rt.engine.resume()
    }
  }

  fun stopSlot(slotIndex: Int, reason: String = "Arrêt demandé") {
    mainHandler.post {
      val rt = runtimes.remove(slotIndex) ?: return@post
      rt.engine.stop(reason)
      destroyWebView(rt.prWebView)
      destroyWebView(rt.igWebView)
      rt.prWebView = null
      rt.igWebView = null
      runCatching { (rt.container.parent as? ViewGroup)?.removeView(rt.container) }
    }
  }

  fun stopAllSlots() {
    mainHandler.post {
      val keys = runtimes.keys.toList()
      keys.forEach { idx ->
        val rt = runtimes.remove(idx) ?: return@forEach
        rt.engine.stop("Arrêt global Multi-Compte")
        destroyWebView(rt.prWebView)
        destroyWebView(rt.igWebView)
        rt.prWebView = null
        rt.igWebView = null
        runCatching { (rt.container.parent as? ViewGroup)?.removeView(rt.container) }
      }
    }
  }

  fun inspectMyTasks(context: Context, slotIndex: Int) {
    appContext = context.applicationContext
    mainHandler.post {
      val rt = getOrCreateRuntime(context.applicationContext, slotIndex)
      rt.engine.requestMyTasksInspection()
    }
  }

  fun wipeSlotAndDestroy(context: Context, slotIndex: Int, onDone: () -> Unit = {}) {
    appContext = context.applicationContext
    mainHandler.post {
      val rt = runtimes.remove(slotIndex)
      val views = if (rt != null) {
        rt.engine.stop("Session effacée")
        listOfNotNull(rt.prWebView, rt.igWebView).also {
          rt.prWebView = null
          rt.igWebView = null
          runCatching { (rt.container.parent as? ViewGroup)?.removeView(rt.container) }
        }
      } else {
        emptyList()
      }
      SlotIsolationManager.wipeSlotStorageCompletely(context.applicationContext, slotIndex, views, onDone)
    }
  }

  @SuppressLint("SetJavaScriptEnabled")
  private fun getOrCreateRuntime(ctx: Context, slotIndex: Int): SlotRuntime {
    runtimes[slotIndex]?.let { existing ->
      bgHostRoot?.let { root ->
        attachSlotContainerToRoot(
          existing,
          root,
          root.width.takeIf { it > 0 } ?: fallbackWidthPx(ctx),
          root.height.takeIf { it > 0 } ?: fallbackHeightPx(ctx),
        )
      }
      return existing
    }

    val widthPx = bgHostRoot?.width?.takeIf { it > 0 } ?: fallbackWidthPx(ctx)
    val heightPx = bgHostRoot?.height?.takeIf { it > 0 } ?: fallbackHeightPx(ctx)
    val hostCtx = bgHostRoot?.context ?: ctx

    val slotContainer = FrameLayout(hostCtx).apply {
      layoutParams = FrameLayout.LayoutParams(widthPx, heightPx)
    }

    lateinit var runtime: SlotRuntime
    val executor = object : SlotWebExecutor {
      override fun loadPrUrl(url: String) {
        mainHandler.post {
          val wv = runtime.prWebView ?: createSlotWebView(slotContainer.context, slotIndex, runtime, isInstagram = false).also {
            runtime.prWebView = it
            slotContainer.addView(it, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
          }
          ensureWebViewNonZeroSize(wv, slotContainer, widthPx, heightPx)
          wv.visibility = View.VISIBLE
          wv.onResume()
          wv.resumeTimers()
          wv.loadUrl(url, SlotIsolationManager.extraHeadersForSlot(slotIndex))
        }
      }

      override fun loadIgUrl(url: String) {
        mainHandler.post {
          val wv = runtime.igWebView ?: createSlotWebView(slotContainer.context, slotIndex, runtime, isInstagram = true).also {
            runtime.igWebView = it
            slotContainer.addView(it, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
          }
          ensureWebViewNonZeroSize(wv, slotContainer, widthPx, heightPx)
          wv.visibility = View.VISIBLE
          wv.onResume()
          wv.resumeTimers()
          wv.bringToFront()
          slotContainer.requestLayout()
          wv.loadUrl(url, SlotIsolationManager.extraHeadersForSlot(slotIndex))
        }
      }

      override fun hardReloadIgUrl(url: String) {
        mainHandler.post {
          val current = runtime.igWebView
          if (current == null || !current.isAttachedToWindow || current.width <= 0) {
            destroyWebView(current)
            val rebuilt = createSlotWebView(slotContainer.context, slotIndex, runtime, isInstagram = true)
            runtime.igWebView = rebuilt
            slotContainer.addView(rebuilt, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            ensureWebViewNonZeroSize(rebuilt, slotContainer, widthPx, heightPx)
            rebuilt.visibility = View.VISIBLE
            rebuilt.onResume()
            rebuilt.resumeTimers()
            rebuilt.bringToFront()
            slotContainer.requestLayout()
            rebuilt.loadUrl(url, SlotIsolationManager.extraHeadersForSlot(slotIndex))
          } else {
            ensureWebViewNonZeroSize(current, slotContainer, widthPx, heightPx)
            current.visibility = View.VISIBLE
            current.stopLoading()
            current.clearCache(false)
            current.onResume()
            current.resumeTimers()
            current.bringToFront()
            slotContainer.requestLayout()
            current.loadUrl(url, SlotIsolationManager.extraHeadersForSlot(slotIndex))
          }
        }
      }

      override fun reloadPr() {
        mainHandler.post { runtime.prWebView?.reload() }
      }

      override fun evaluatePrJs(script: String) {
        mainHandler.post { runtime.prWebView?.evaluateJavascript(script, null) }
      }

      override fun evaluateIgJs(script: String) {
        mainHandler.post { runtime.igWebView?.evaluateJavascript(script, null) }
      }

      override fun bringPrToFront() {
        mainHandler.post {
          runtime.prWebView?.let { wv ->
            wv.visibility = View.VISIBLE
            wv.bringToFront()
            slotContainer.requestLayout()
          }
        }
      }

      override fun bringIgToFront() {
        mainHandler.post {
          runtime.igWebView?.let { wv ->
            wv.visibility = View.VISIBLE
            wv.bringToFront()
            slotContainer.requestLayout()
          }
        }
      }

      override fun clearSlotCookies() {
        mainHandler.post {
          val views = listOfNotNull(runtime.prWebView, runtime.igWebView)
          runtime.prWebView = null
          runtime.igWebView = null
          SlotIsolationManager.wipeSlotStorageCompletely(ctx, slotIndex, views)
        }
      }
    }

    val engine = SlotAutomationEngine(
      slotIndex = slotIndex,
      context = ctx,
      scope = scope,
      web = executor,
      onDirectStatePush = { idx, bundle ->
        MultiSlotCoordinator.applyInProcessSlotUpdate(idx, bundle)
      },
      onDirectLog = { idx, level, msg, details, cat ->
        AutomationCoordinator.log(level, "[N$idx] $msg", details = details, category = cat)
      },
    )

    runtime = SlotRuntime(
      slotIndex = slotIndex,
      container = slotContainer,
      prWebView = null,
      igWebView = null,
      engine = engine,
    )

    val igWv = createSlotWebView(hostCtx, slotIndex, runtime, isInstagram = true)
    val prWv = createSlotWebView(hostCtx, slotIndex, runtime, isInstagram = false)
    runtime.igWebView = igWv
    runtime.prWebView = prWv

    slotContainer.addView(igWv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    slotContainer.addView(prWv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

    val root = bgHostRoot
    if (root != null) {
      attachSlotContainerToRoot(runtime, root, widthPx, heightPx)
    } else {
      val wSpec = View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY)
      val hSpec = View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY)
      slotContainer.measure(wSpec, hSpec)
      slotContainer.layout(0, 0, widthPx, heightPx)
      ensureWebViewNonZeroSize(igWv, slotContainer, widthPx, heightPx)
      ensureWebViewNonZeroSize(prWv, slotContainer, widthPx, heightPx)
    }

    runtimes[slotIndex] = runtime
    return runtime
  }

  private fun attachSlotContainerToRoot(rt: SlotRuntime, root: FrameLayout, widthPx: Int, heightPx: Int) {
    runCatching {
      val parent = rt.container.parent as? ViewGroup
      if (parent !== root) {
        parent?.removeView(rt.container)
        root.addView(rt.container, FrameLayout.LayoutParams(widthPx, heightPx))
      }
      rt.container.visibility = View.VISIBLE
      rt.prWebView?.let { ensureWebViewNonZeroSize(it, rt.container, widthPx, heightPx) }
      rt.igWebView?.let { ensureWebViewNonZeroSize(it, rt.container, widthPx, heightPx) }
      rt.container.requestLayout()
      root.requestLayout()
    }
  }

  @SuppressLint("SetJavaScriptEnabled")
  private fun createSlotWebView(
    hostContext: Context,
    slotIndex: Int,
    runtime: SlotRuntime,
    isInstagram: Boolean,
  ): WebView {
    val bridge = PrTurboWebBridge(
      onDomEventCallback = { json -> mainHandler.post { runtime.engine.onPrDomEventJson(json) } },
      onInstagramUrlCallback = { url, label -> mainHandler.post { runtime.engine.onInstantIgUrlFromJs(url, label) } },
      onInstagramDomEventCallback = { json -> mainHandler.post { runtime.engine.onIgDomEventJson(json) } },
      onJsErrorCallback = { _, _ -> },
    )

    return WebView(hostContext).apply {
      setBackgroundColor(android.graphics.Color.parseColor("#0B1120"))
      SlotIsolationManager.bindWebViewToSlot(this, slotIndex)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        runCatching { setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, true) }
      }
      onResume()
      resumeTimers()
      settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        databaseEnabled = true
        userAgentString = SlotIsolationManager.buildDistinctUserAgent(slotIndex, userAgentString.orEmpty())
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        mediaPlaybackRequiresUserGesture = true
        loadsImagesAutomatically = true
        blockNetworkImage = false
        setSupportMultipleWindows(true)
        javaScriptCanOpenWindowsAutomatically = true
        useWideViewPort = false
        loadWithOverviewMode = false
      }
      addJavascriptInterface(bridge, "PrTurboBridge")

      addOnLayoutChangeListener { v, left, top, right, bottom, _, _, _, _ ->
        val w = right - left
        val h = bottom - top
        if (w <= 0 || h <= 0) {
          ensureWebViewNonZeroSize(v as WebView, runtime.container, fallbackWidthPx(hostContext), fallbackHeightPx(hostContext))
        }
      }

      webChromeClient = object : WebChromeClient() {
        override fun onProgressChanged(view: WebView?, newProgress: Int) {
          if (isInstagram) runtime.engine.onIgProgressChanged(newProgress)
        }

        override fun onCreateWindow(
          view: WebView?,
          isDialog: Boolean,
          isUserGesture: Boolean,
          resultMsg: Message?,
        ): Boolean {
          val tempWebView = WebView(hostContext)
          SlotIsolationManager.bindWebViewToSlot(tempWebView, slotIndex)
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
                val handled = if (isInstagram) {
                  val resolved = BrowserTaskEngine.resolveInstagramDeepLink(u)
                  if (resolved != null) {
                    view?.loadUrl(resolved)
                    true
                  } else {
                    false
                  }
                } else {
                  runtime.engine.onExternalUrl(u)
                }
                if (!handled) view?.loadUrl(u)
              }
              destroyTemp()
              return true
            }

            override fun onPageStarted(v: WebView?, url: String?, favicon: Bitmap?) {
              if (!url.isNullOrBlank() && url != "about:blank") {
                if (!isInstagram) {
                  val handled = runtime.engine.onExternalUrl(url)
                  if (!handled) view?.loadUrl(url)
                } else {
                  view?.loadUrl(url)
                }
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

        override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean = true
      }

      webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
          val u = request?.url?.toString().orEmpty()
          if (isInstagram) {
            val lower = u.lowercase()
            if (lower.startsWith("intent://") || lower.startsWith("instagram://") || lower.startsWith("market://")) {
              val extracted = BrowserTaskEngine.resolveInstagramDeepLink(u)
              if (extracted != null) view?.loadUrl(extracted)
              return true
            }
            val allowAuthHop = lower.contains("meta.com") || lower.contains("facebook.com") || lower.contains("fbcdn.net")
            return !BrowserTaskEngine.isInstagramUrl(u) && !allowAuthHop
          }
          if (BrowserTaskEngine.isAllowedBrowserHost(u)) return false
          return runtime.engine.onExternalUrl(u)
        }

        override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
          val reqUrl = request?.url?.toString()
          val saver = runtime.engine.dataSaverEnabled
          val bypass = isInstagram && runtime.engine.shouldBypassDataSaverForRecovery()
          val blocked = if (isInstagram) {
            DataSaverInterceptor.shouldBlockInstagramRequest(
              reqUrl,
              saver,
              runtime.engine.currentIgUrl(),
              bypassMediaForRecovery = bypass,
            )
          } else {
            DataSaverInterceptor.shouldBlockTaskSiteRequest(reqUrl, saver)
          }
          return if (blocked) emptyCorsResponse() else null
        }

        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
          val u = url.orEmpty()
          view?.evaluateJavascript(SlotIsolationManager.buildBrowserIdentityHardeningScript(slotIndex), null)
          if (isInstagram) runtime.engine.onIgPageStarted(u) else runtime.engine.onPrPageStarted(u)
        }

        override fun onPageFinished(view: WebView?, url: String?) {
          val u = url.orEmpty()
          SlotIsolationManager.flushSlotCookies(slotIndex)
          view?.evaluateJavascript(SlotIsolationManager.buildBrowserIdentityHardeningScript(slotIndex), null)
          if (isInstagram) {
            view?.evaluateJavascript(DataSaverInterceptor.buildInstagramMediaKillerScript(runtime.engine.dataSaverEnabled), null)
            runtime.engine.onIgPageFinished(u)
          } else {
            view?.evaluateJavascript(BrowserTaskEngine.buildInstantPopupHookScript(), null)
            runtime.engine.onPrPageFinished(u)
          }
        }

        override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
          if (request?.isForMainFrame == true) {
            val desc = error?.description?.toString().orEmpty()
            val u = request.url?.toString().orEmpty()
            if (isInstagram) runtime.engine.onIgPageError(desc, u) else runtime.engine.onPrPageError(desc, u)
          }
        }

        override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
          if (!runtimes.containsKey(slotIndex)) return true
          if (isInstagram) {
            destroyWebView(runtime.igWebView)
            runtime.igWebView = null
            scope.launch {
              delay(1_200L)
              if (runtimes.containsKey(slotIndex)) {
                val rebuilt = createSlotWebView(hostContext, slotIndex, runtime, isInstagram = true)
                runtime.igWebView = rebuilt
                runtime.container.addView(rebuilt, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                rebuilt.loadUrl(runtime.engine.currentIgUrl())
              }
            }
          } else {
            destroyWebView(runtime.prWebView)
            runtime.prWebView = null
            scope.launch {
              delay(1_200L)
              if (runtimes.containsKey(slotIndex)) {
                val rebuilt = createSlotWebView(hostContext, slotIndex, runtime, isInstagram = false)
                runtime.prWebView = rebuilt
                runtime.container.addView(rebuilt, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                rebuilt.loadUrl(TaskSite.PR_SOCIAL.tasksUrl)
              }
            }
          }
          return true
        }
      }
    }
  }

  private fun emptyCorsResponse(): WebResourceResponse =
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

  private fun ensureWebViewNonZeroSize(wv: WebView, container: FrameLayout, fallbackW: Int, fallbackH: Int) {
    val targetW = container.width.takeIf { it > 0 } ?: fallbackW
    val targetH = container.height.takeIf { it > 0 } ?: fallbackH
    if ((wv.width <= 0 || wv.height <= 0) && targetW > 0 && targetH > 0) {
      runCatching {
        val wSpec = View.MeasureSpec.makeMeasureSpec(targetW, View.MeasureSpec.EXACTLY)
        val hSpec = View.MeasureSpec.makeMeasureSpec(targetH, View.MeasureSpec.EXACTLY)
        wv.measure(wSpec, hSpec)
        wv.layout(0, 0, targetW, targetH)
      }
    }
  }

  private fun fallbackWidthPx(ctx: Context): Int {
    val dm = ctx.resources.displayMetrics
    val density = dm.density.coerceAtLeast(1f)
    return maxOf(dm.widthPixels, (420f * density).toInt(), 900).coerceAtMost(1440)
  }

  private fun fallbackHeightPx(ctx: Context): Int {
    val dm = ctx.resources.displayMetrics
    val density = dm.density.coerceAtLeast(1f)
    return maxOf((dm.heightPixels * 0.88f).toInt(), (820f * density).toInt(), 1600).coerceAtMost(2880)
  }

  private fun destroyWebView(wv: WebView?) {
    runCatching {
      wv?.stopLoading()
      (wv?.parent as? ViewGroup)?.removeView(wv)
      wv?.destroy()
    }
  }
}
