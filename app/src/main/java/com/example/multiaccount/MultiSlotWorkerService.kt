package com.example.multiaccount

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Presentation
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.automation.BrowserTaskEngine
import com.example.automation.CrashLogStore
import com.example.automation.DataSaverInterceptor
import com.example.automation.InstagramWebEngine
import com.example.automation.PrTurboWebBridge
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayInputStream

/**
 * Isolated background worker hosting a dedicated PR.SOCIAL + Instagram WebView pair
 * inside an offscreen VirtualDisplay + Presentation (`390x844`) so React DOM layout
 * and `getBoundingClientRect()` run reliably in Full Background.
 */
open class BaseSlotWorkerService(protected open val defaultSlotIndex: Int = 1) : Service(), SlotWebExecutor {

  private var slotIndex: Int = defaultSlotIndex
  private val handler = Handler(Looper.getMainLooper())
  private val errHandler = CoroutineExceptionHandler { _, t ->
    CrashLogStore.recordThrowable("SLOT_N$slotIndex", t)
  }
  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + errHandler)

  private var wakeLock: PowerManager.WakeLock? = null
  private var bgImageReader: ImageReader? = null
  private var bgDrainThread: HandlerThread? = null
  private var bgDrainHandler: Handler? = null
  private var virtualDisplay: VirtualDisplay? = null
  private var presentation: Presentation? = null
  private var offscreenRoot: FrameLayout? = null
  private var prWebView: WebView? = null
  private var igWebView: WebView? = null
  private var engine: SlotAutomationEngine? = null
  private var notifJob: Job? = null

  override fun onCreate() {
    super.onCreate()
    slotIndex = defaultSlotIndex.coerceIn(1, MultiAccountHubState.MAX_SLOTS)
    ensureChannel()
    startForegroundCompat(buildNotification("Initialisation N$slotIndex…"))
    acquireWakeLock()
    setupOffscreenContainerAndWebViews()
    engine = SlotAutomationEngine(slotIndex, applicationContext, serviceScope, this)
    notifJob = serviceScope.launch {
      while (isActive) {
        delay(2_500L)
        val e = engine ?: continue
        val txt = "AB ${e.currentFollows()} • LK ${e.currentLikes()} • ${e.currentTelemetry()}"
        updateNotification(txt)
      }
    }
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    val action = intent?.action ?: ACTION_START
    val e = engine ?: return START_NOT_STICKY
    when (action) {
      ACTION_START -> e.start()
      ACTION_PAUSE_RESUME -> e.togglePauseResume()
      ACTION_PAUSE_ONLY -> e.pause()
      ACTION_RESUME_ONLY -> e.resume()
      ACTION_INSPECT_MY_TASKS -> e.requestMyTasksInspection()
      ACTION_CLEAR_SESSION -> {
        e.clearSession()
        stopSelf()
        return START_NOT_STICKY
      }
      ACTION_STOP -> {
        e.stop("Arrêt demandé")
        stopSelf()
        return START_NOT_STICKY
      }
    }
    return START_STICKY
  }

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onDestroy() {
    notifJob?.cancel()
    runCatching { presentation?.dismiss() }
    presentation = null
    runCatching { virtualDisplay?.release() }
    virtualDisplay = null
    runCatching { bgImageReader?.setOnImageAvailableListener(null, null) }
    runCatching { bgImageReader?.close() }
    bgImageReader = null
    runCatching { bgDrainThread?.quitSafely() }
    bgDrainThread = null
    bgDrainHandler = null
    destroyWebView(prWebView)
    destroyWebView(igWebView)
    prWebView = null
    igWebView = null
    releaseWakeLock()
    serviceScope.cancel()
    super.onDestroy()
  }

  override fun loadPrUrl(url: String) {
    handler.post { prWebView?.loadUrl(url, SlotIsolationManager.extraHeadersForSlot(slotIndex)) }
  }

  override fun loadIgUrl(url: String) {
    handler.post {
      igWebView?.let { wv ->
        wv.visibility = android.view.View.VISIBLE
        wv.onResume()
        wv.resumeTimers()
        wv.bringToFront()
        offscreenRoot?.requestLayout()
        wv.loadUrl(url, SlotIsolationManager.extraHeadersForSlot(slotIndex))
      }
    }
  }

  override fun hardReloadIgUrl(url: String) {
    handler.post {
      igWebView?.let { wv ->
        wv.visibility = android.view.View.VISIBLE
        wv.stopLoading()
        wv.clearCache(false)
        wv.onResume()
        wv.resumeTimers()
        wv.bringToFront()
        offscreenRoot?.requestLayout()
        wv.loadUrl(url, SlotIsolationManager.extraHeadersForSlot(slotIndex))
      }
    }
  }

  override fun bringPrToFront() {
    handler.post {
      prWebView?.let { wv ->
        wv.visibility = android.view.View.VISIBLE
        wv.bringToFront()
        offscreenRoot?.requestLayout()
      }
    }
  }

  override fun bringIgToFront() {
    handler.post {
      igWebView?.let { wv ->
        wv.visibility = android.view.View.VISIBLE
        wv.bringToFront()
        offscreenRoot?.requestLayout()
      }
    }
  }

  override fun reloadPr() {
    handler.post { prWebView?.reload() }
  }

  override fun evaluatePrJs(script: String) {
    handler.post { prWebView?.evaluateJavascript(script, null) }
  }

  override fun evaluateIgJs(script: String) {
    handler.post { igWebView?.evaluateJavascript(script, null) }
  }

  override fun clearSlotCookies() {
    handler.post {
      val views = listOfNotNull(prWebView, igWebView)
      prWebView = null
      igWebView = null
      SlotIsolationManager.wipeSlotStorageCompletely(applicationContext, slotIndex, views)
    }
  }

  @SuppressLint("SetJavaScriptEnabled")
  private fun setupOffscreenContainerAndWebViews() {
    val dmMetrics = resources.displayMetrics
    val density = dmMetrics.density.coerceAtLeast(1f)
    val densityDpi = dmMetrics.densityDpi.coerceAtLeast(160)
    val widthPx = maxOf(dmMetrics.widthPixels, (420f * density).toInt(), 900).coerceAtMost(1440)
    val heightPx = maxOf((dmMetrics.heightPixels * 0.88f).toInt(), (820f * density).toInt(), 1600).coerceAtMost(2880)

    var presentationRoot: FrameLayout? = null
    val createdPresentation = runCatching {
      val drainThread = HandlerThread("PrTurboSlotDrainN$slotIndex").apply { start() }
      val drainHandler = Handler(drainThread.looper)
      val reader = ImageReader.newInstance(widthPx, heightPx, PixelFormat.RGBA_8888, 3).apply {
        setOnImageAvailableListener({ r ->
          runCatching { r.acquireLatestImage()?.close() }
        }, drainHandler)
      }
      val dm = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
      val vd = dm.createVirtualDisplay(
        "prturbo_slot_n$slotIndex",
        widthPx,
        heightPx,
        densityDpi,
        reader.surface,
        DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY,
      )
      bgDrainThread = drainThread
      bgDrainHandler = drainHandler
      bgImageReader = reader
      virtualDisplay = vd
      Presentation(applicationContext, vd.display).apply {
        val presRoot = FrameLayout(context).apply {
          layoutParams = ViewGroup.LayoutParams(widthPx, heightPx)
        }
        presentationRoot = presRoot
        setContentView(presRoot)
        show()
      }
    }.getOrNull()

    val hostContext: Context = createdPresentation?.context ?: this
    val root = presentationRoot ?: FrameLayout(hostContext).apply {
      layoutParams = ViewGroup.LayoutParams(widthPx, heightPx)
    }
    offscreenRoot = root

    if (createdPresentation != null) {
      presentation = createdPresentation
    } else {
      // Fallback: synthetic measure/layout if VirtualDisplay cannot be allocated
      val wSpec = android.view.View.MeasureSpec.makeMeasureSpec(widthPx, android.view.View.MeasureSpec.EXACTLY)
      val hSpec = android.view.View.MeasureSpec.makeMeasureSpec(heightPx, android.view.View.MeasureSpec.EXACTLY)
      root.measure(wSpec, hSpec)
      root.layout(0, 0, widthPx, heightPx)
    }

    val bridge = PrTurboWebBridge(
      onDomEventCallback = { json -> handler.post { engine?.onPrDomEventJson(json) } },
      onInstagramUrlCallback = { url, label -> handler.post { engine?.onInstantIgUrlFromJs(url, label) } },
      onInstagramDomEventCallback = { json -> handler.post { engine?.onIgDomEventJson(json) } },
      onJsErrorCallback = { _, _ -> },
    )

    val taskWv = createConfiguredWebView(hostContext, bridge, isInstagram = false)
    val igWv = createConfiguredWebView(hostContext, bridge, isInstagram = true)
    root.addView(igWv, FrameLayout.LayoutParams(widthPx, heightPx))
    root.addView(taskWv, FrameLayout.LayoutParams(widthPx, heightPx))
    prWebView = taskWv
    igWebView = igWv
  }

  @SuppressLint("SetJavaScriptEnabled")
  private fun createConfiguredWebView(hostContext: Context, bridge: PrTurboWebBridge, isInstagram: Boolean): WebView {
    return WebView(hostContext).apply {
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
        // Keep loadsImagesAutomatically=true so Instagram React & captchas load cleanly;
        // DataSaverInterceptor filters media/font requests selectively.
        loadsImagesAutomatically = true
        blockNetworkImage = false
      }
      addJavascriptInterface(bridge, "PrTurboBridge")
      webChromeClient = object : WebChromeClient() {
        override fun onProgressChanged(view: WebView?, newProgress: Int) {
          if (isInstagram) engine?.onIgProgressChanged(newProgress)
        }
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
          return engine?.onExternalUrl(u) ?: true
        }

        override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
          val reqUrl = request?.url?.toString()
          val saver = engine?.dataSaverEnabled ?: true
          val bypass = isInstagram && (engine?.shouldBypassDataSaverForRecovery() == true)
          val blocked = if (isInstagram) {
            DataSaverInterceptor.shouldBlockInstagramRequest(
              reqUrl,
              saver,
              engine?.currentIgUrl().orEmpty(),
              bypassMediaForRecovery = bypass,
            )
          } else {
            DataSaverInterceptor.shouldBlockTaskSiteRequest(reqUrl, saver)
          }
          return if (blocked) {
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
          } else {
            null
          }
        }

        override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
          val u = url.orEmpty()
          view?.evaluateJavascript(SlotIsolationManager.buildBrowserIdentityHardeningScript(slotIndex), null)
          if (isInstagram) engine?.onIgPageStarted(u) else engine?.onPrPageStarted(u)
        }

        override fun onPageFinished(view: WebView?, url: String?) {
          val u = url.orEmpty()
          view?.evaluateJavascript(SlotIsolationManager.buildBrowserIdentityHardeningScript(slotIndex), null)
          if (isInstagram) {
            view?.evaluateJavascript(DataSaverInterceptor.buildInstagramMediaKillerScript(engine?.dataSaverEnabled ?: true), null)
            engine?.onIgPageFinished(u)
          } else {
            view?.evaluateJavascript(BrowserTaskEngine.buildInstantPopupHookScript(), null)
            engine?.onPrPageFinished(u)
          }
        }

        override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
          if (request?.isForMainFrame == true) {
            val desc = error?.description?.toString().orEmpty()
            val u = request.url?.toString().orEmpty()
            if (isInstagram) engine?.onIgPageError(desc, u) else engine?.onPrPageError(desc, u)
          }
        }

        override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
          if (isInstagram) igWebView?.reload() else prWebView?.reload()
          return true
        }
      }
    }
  }

  private fun destroyWebView(wv: WebView?) {
    runCatching {
      wv?.stopLoading()
      (wv?.parent as? ViewGroup)?.removeView(wv)
      wv?.destroy()
    }
  }

  private fun acquireWakeLock() {
    runCatching {
      val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
      wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PRTurbo:SlotN$slotIndex").apply {
        setReferenceCounted(false)
        acquire(60L * 60L * 1000L)
      }
    }
  }

  private fun releaseWakeLock() {
    runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
    wakeLock = null
  }

  private fun ensureChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val nm = getSystemService(NotificationManager::class.java) ?: return
      if (nm.getNotificationChannel(CHANNEL_ID) == null) {
        val ch = NotificationChannel(CHANNEL_ID, "PR-Turbo Multi-Compte", NotificationManager.IMPORTANCE_LOW).apply {
          setShowBadge(false)
          enableVibration(false)
          setSound(null, null)
        }
        runCatching { nm.createNotificationChannel(ch) }
      }
    }
  }

  private fun startForegroundCompat(notification: Notification) {
    runCatching {
      val notifId = BASE_NOTIF_ID + slotIndex
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        startForeground(notifId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
      } else {
        startForeground(notifId, notification)
      }
    }
  }

  private fun updateNotification(body: String) {
    runCatching {
      val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
      nm.notify(BASE_NOTIF_ID + slotIndex, buildNotification(body))
    }
  }

  private fun buildNotification(body: String): Notification {
    val openIntent = Intent(this, MainActivity::class.java).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
    val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    } else {
      PendingIntent.FLAG_UPDATE_CURRENT
    }
    val pi = PendingIntent.getActivity(this, 4100 + slotIndex, openIntent, flags)
    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.mipmap.ic_launcher)
      .setContentTitle("PR-Turbo • N$slotIndex (${SlotIsolationManager.identityForSlot(slotIndex).shortTag} isolé)")
      .setContentText(body)
      .setContentIntent(pi)
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setSilent(true)
      .setPriority(NotificationCompat.PRIORITY_LOW)
      .build()
  }

  companion object {
    private const val CHANNEL_ID = "prturbo_multi_slot_channel"
    private const val BASE_NOTIF_ID = 7200
    const val EXTRA_SLOT_INDEX = "slot_index"
    const val ACTION_START = "com.example.multiaccount.ACTION_SLOT_START"
    const val ACTION_PAUSE_RESUME = "com.example.multiaccount.ACTION_SLOT_PAUSE_RESUME"
    const val ACTION_PAUSE_ONLY = "com.example.multiaccount.ACTION_SLOT_PAUSE_ONLY"
    const val ACTION_RESUME_ONLY = "com.example.multiaccount.ACTION_SLOT_RESUME_ONLY"
    const val ACTION_STOP = "com.example.multiaccount.ACTION_SLOT_STOP"
    const val ACTION_INSPECT_MY_TASKS = "com.example.multiaccount.ACTION_SLOT_INSPECT_MY_TASKS"
    const val ACTION_CLEAR_SESSION = "com.example.multiaccount.ACTION_SLOT_CLEAR_SESSION"
  }
}

class SlotWorkerServiceN1 : BaseSlotWorkerService(defaultSlotIndex = 1)
class SlotWorkerServiceN2 : BaseSlotWorkerService(defaultSlotIndex = 2)
class SlotWorkerServiceN3 : BaseSlotWorkerService(defaultSlotIndex = 3)
class SlotWorkerServiceN4 : BaseSlotWorkerService(defaultSlotIndex = 4)
