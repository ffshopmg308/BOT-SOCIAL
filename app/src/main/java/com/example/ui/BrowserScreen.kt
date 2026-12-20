package com.example.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.http.SslError
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.automation.AutomationCoordinator
import com.example.automation.AutomationState
import com.example.automation.BrowserCommand
import com.example.automation.BrowserTaskEngine
import com.example.automation.LogCategory
import com.example.automation.LogLevel
import com.example.automation.PageAlertType
import com.example.automation.PrTurboWebBridge
import com.example.automation.TaskSite
import com.example.ui.theme.PrAmber
import com.example.ui.theme.PrAmberSoft
import com.example.ui.theme.PrBorder
import com.example.ui.theme.PrCyan
import com.example.ui.theme.PrCyanSoft
import com.example.ui.theme.PrEmerald
import com.example.ui.theme.PrNavy
import com.example.ui.theme.PrSurface
import com.example.ui.theme.PrSurfaceMuted
import com.example.ui.theme.PrTextMuted
import com.example.ui.theme.PrTextPrimary
import com.example.ui.theme.PrTextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow

/**
 * Embedded dedicated browser for PR Social & TurboAbonnés.
 * Hardened against renderer OOM kills (setRendererPriorityPolicy + rate-limited recovery),
 * zero-leak popup interception, instant window.open hook to Instagram Lite, persistent cookies.
 */
@Composable
fun BrowserScreen(
  state: AutomationState,
  commands: SharedFlow<BrowserCommand>,
  onSwitchSite: (TaskSite) -> Unit,
  onBack: () -> Unit,
  onForward: () -> Unit,
  onReload: () -> Unit,
  onOpenTasksHome: () -> Unit,
  onClearCookies: () -> Unit,
  onResumeAfterAlert: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var webViewRef by remember { mutableStateOf<WebView?>(null) }
  var recoveryKey by remember { mutableIntStateOf(0) }
  var pendingRebuild by remember { mutableStateOf(false) }
  var lastKnownUrl by remember { mutableStateOf(state.currentUrl.ifBlank { state.activeSite.tasksUrl }) }

  // Delayed rebuild only when Activity is visible to eliminate background OOM loops!
  LaunchedEffect(pendingRebuild, state.isAppInForeground) {
    if (pendingRebuild && state.isAppInForeground) {
      delay(900L)
      pendingRebuild = false
      recoveryKey++
    }
  }

  LaunchedEffect(commands, webViewRef) {
    commands.collect { cmd ->
      val wv = webViewRef
      when (cmd) {
        is BrowserCommand.LoadUrl -> {
          lastKnownUrl = cmd.url
          wv?.loadUrl(cmd.url)
        }
        BrowserCommand.Reload -> wv?.reload()
        BrowserCommand.GoBack -> if (wv?.canGoBack() == true) wv.goBack()
        BrowserCommand.GoForward -> if (wv?.canGoForward() == true) wv.goForward()
        BrowserCommand.FlushCookies -> runCatching { CookieManager.getInstance().flush() }
        BrowserCommand.ClearCookiesAndReload -> {
          runCatching {
            val cm = CookieManager.getInstance()
            cm.removeAllCookies { cm.flush() }
            wv?.clearCache(true)
            wv?.clearHistory()
            wv?.loadUrl(state.activeSite.tasksUrl)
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
          )
          wv?.evaluateJavascript(script, null)
        }
      }
    }
  }

  DisposableEffect(Unit) {
    onDispose {
      runCatching { CookieManager.getInstance().flush() }
      runCatching {
        webViewRef?.apply {
          stopLoading()
          destroy()
        }
      }
      webViewRef = null
    }
  }

  Column(modifier = modifier.fillMaxSize().background(PrSurface)) {
    // Site Switcher & Status Pill
    Surface(color = PrNavy, modifier = Modifier.fillMaxWidth()) {
      Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          TaskSite.entries.forEach { site ->
            val selected = state.activeSite == site
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = if (selected) PrCyan else Color(0xFF1E293B),
              modifier = Modifier
                .weight(1f)
                .height(38.dp)
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(10.dp))
                .clickable { onSwitchSite(site) }
                .testTag("switch_site_${site.name.lowercase()}"),
            ) {
              Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                Text(
                  text = site.label,
                  color = Color.White,
                  fontSize = 12.sp,
                  fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = if (state.isRunning && !state.isPaused) PrEmerald else Color(0xFF334155),
          ) {
            Text(
              text = "${state.speedPercent}%",
              color = Color.White,
              fontSize = 11.sp,
              fontWeight = FontWeight.Bold,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            )
          }
        }

        Spacer(Modifier.height(6.dp))

        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
          IconButton(onClick = onBack, modifier = Modifier.size(48.dp).testTag("browser_back_button")) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Précédent", tint = Color.White, modifier = Modifier.size(20.dp))
          }
          IconButton(onClick = onForward, modifier = Modifier.size(48.dp).testTag("browser_forward_button")) {
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "Suivant", tint = Color.White, modifier = Modifier.size(20.dp))
          }
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = Color(0xFF1E293B),
            modifier = Modifier.weight(1f).height(36.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
              horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
              Icon(Icons.Rounded.Lock, contentDescription = null, tint = PrEmerald, modifier = Modifier.size(13.dp))
              Text(
                text = state.currentUrl.removePrefix("https://").removePrefix("http://"),
                color = Color(0xFFE2E8F0),
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
          IconButton(onClick = onReload, modifier = Modifier.size(48.dp).testTag("browser_reload_button")) {
            Icon(Icons.Rounded.Refresh, contentDescription = "Actualiser", tint = Color.White, modifier = Modifier.size(20.dp))
          }
          IconButton(onClick = onOpenTasksHome, modifier = Modifier.size(48.dp).testTag("browser_tasks_home_button")) {
            Icon(Icons.Rounded.Home, contentDescription = "Page tâches", tint = PrCyan, modifier = Modifier.size(20.dp))
          }
          IconButton(onClick = onClearCookies, modifier = Modifier.size(48.dp).testTag("browser_clear_cookies_button")) {
            Icon(Icons.Rounded.DeleteSweep, contentDescription = "Effacer cookies", tint = PrTextMuted, modifier = Modifier.size(20.dp))
          }
        }
      }
    }

    if (state.isPageLoading && state.pageProgress in 1..99) {
      LinearProgressIndicator(
        progress = { state.pageProgress / 100f },
        color = PrCyan,
        trackColor = PrCyanSoft,
        modifier = Modifier.fillMaxWidth().height(3.dp),
      )
    }

    AnimatedVisibility(visible = state.activeAlert != PageAlertType.NONE) {
      Surface(
        color = PrAmberSoft,
        border = BorderStroke(1.dp, PrAmber),
        modifier = Modifier.fillMaxWidth().padding(8.dp).testTag("browser_alert_banner"),
        shape = RoundedCornerShape(14.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Icon(Icons.Rounded.Warning, contentDescription = null, tint = PrAmber, modifier = Modifier.size(22.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(text = state.activeAlert.label, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = PrTextPrimary)
            Text(
              text = state.alertDetail ?: "Effectue l'action dans la page puis appuie sur Reprendre.",
              fontSize = 11.sp,
              color = PrTextSecondary,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
          Button(
            onClick = onResumeAfterAlert,
            colors = ButtonDefaults.buttonColors(containerColor = PrAmber, contentColor = Color.White),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.minimumInteractiveComponentSize().testTag("browser_resume_alert_button"),
          ) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("OK", fontSize = 12.sp, fontWeight = FontWeight.Bold)
          }
        }
      }
    }

    if (state.isRunning || state.pendingTask != null) {
      Surface(
        color = PrSurfaceMuted,
        border = BorderStroke(0.5.dp, PrBorder),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = "${state.phase.label} • ${state.hudTelemetry}",
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = PrTextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
          Text(
            text = "${state.followsDone} ab. • ${state.likesDone} lk",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = PrEmerald,
          )
        }
      }
    }

    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
      key(recoveryKey) {
        AndroidView(
          factory = { ctx ->
            createConfiguredWebView(
              context = ctx,
              initialUrl = lastKnownUrl,
              onRendererCrash = { shouldRebuild ->
                webViewRef = null
                if (shouldRebuild) pendingRebuild = true
              },
              onUrlUpdated = { url -> lastKnownUrl = url },
            ).also { webViewRef = it }
          },
          modifier = Modifier.fillMaxSize().testTag("prturbo_webview"),
        )
      }
    }
  }
}

@SuppressLint("SetJavaScriptEnabled")
private fun createConfiguredWebView(
  context: android.content.Context,
  initialUrl: String,
  onRendererCrash: (Boolean) -> Unit,
  onUrlUpdated: (String) -> Unit,
): WebView {
  val wv = WebView(context)
  wv.layoutParams = ViewGroup.LayoutParams(
    ViewGroup.LayoutParams.MATCH_PARENT,
    ViewGroup.LayoutParams.MATCH_PARENT,
  )
  // Keep renderer alive during quick Instagram Lite task hops (prevents WebViewOomKill!)
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
    runCatching {
      wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
    }
  }

  val settings = wv.settings
  settings.javaScriptEnabled = true
  settings.domStorageEnabled = true
  settings.databaseEnabled = true
  settings.loadsImagesAutomatically = true
  settings.useWideViewPort = true
  settings.loadWithOverviewMode = true
  settings.builtInZoomControls = true
  settings.displayZoomControls = false
  settings.setSupportMultipleWindows(true)
  settings.javaScriptCanOpenWindowsAutomatically = true
  settings.cacheMode = WebSettings.LOAD_DEFAULT
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
    settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
  }
  settings.userAgentString = BrowserTaskEngine.cleanChromeUserAgent(settings.userAgentString.orEmpty())

  val cm = CookieManager.getInstance()
  cm.setAcceptCookie(true)
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
    cm.setAcceptThirdPartyCookies(wv, true)
  }

  val bridge = PrTurboWebBridge(
    onDomEventCallback = { json -> AutomationCoordinator.onDomEventJson(json) },
    onInstagramUrlCallback = { url, label -> AutomationCoordinator.onInstantInstagramUrlFromJs(url, label) },
    onJsErrorCallback = { msg, url -> AutomationCoordinator.onJsError(msg, url) },
  )
  wv.addJavascriptInterface(bridge, "PrTurboBridge")

  val popupHookJs = BrowserTaskEngine.buildInstantPopupHookScript()
  val mainHandler = Handler(Looper.getMainLooper())

  wv.webViewClient = object : WebViewClient() {
    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
      if (!url.isNullOrBlank()) {
        onUrlUpdated(url)
        AutomationCoordinator.onBrowserPageStarted(url)
      }
      view?.evaluateJavascript(popupHookJs, null)
    }

    override fun onPageFinished(view: WebView?, url: String?) {
      val safeUrl = url.orEmpty()
      if (safeUrl.isNotBlank()) onUrlUpdated(safeUrl)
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
      runCatching {
        (view?.parent as? ViewGroup)?.removeView(view)
        view?.destroy()
      }
      onRendererCrash(shouldRebuild)
      return true
    }
  }

  wv.webChromeClient = object : WebChromeClient() {
    override fun onProgressChanged(view: WebView?, newProgress: Int) {
      AutomationCoordinator.onBrowserProgressChanged(newProgress)
    }

    override fun onCreateWindow(
      view: WebView?,
      isDialog: Boolean,
      isUserGesture: Boolean,
      resultMsg: Message?,
    ): Boolean {
      val tempWebView = WebView(context)
      var destroyed = false
      val destroyTemp = {
        if (!destroyed) {
          destroyed = true
          runCatching { tempWebView.destroy() }
        }
      }
      // Guarantee zero leaked tempWebView even if popup never navigates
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
      }
      val transport = resultMsg?.obj as? WebView.WebViewTransport
      transport?.webView = tempWebView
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

  wv.loadUrl(initialUrl.ifBlank { TaskSite.PR_SOCIAL.tasksUrl })
  return wv
}
