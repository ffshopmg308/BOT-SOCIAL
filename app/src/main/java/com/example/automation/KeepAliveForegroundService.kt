package com.example.automation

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
import android.os.PowerManager
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.multiaccount.MultiAccountHubState
import com.example.multiaccount.MultiSlotCoordinator
import com.example.multiaccount.MultiSlotWebViewHost
import com.example.multiaccount.SlotIsolationManager
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class KeepAliveForegroundService : Service() {

  private val scopeHandler = CoroutineExceptionHandler { _, throwable ->
    CrashLogStore.recordThrowable("KEEPALIVE_SERVICE", throwable)
  }
  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + scopeHandler)
  private var stateObserverJob: Job? = null
  private var watchdogJob: Job? = null
  private var wakeLock: PowerManager.WakeLock? = null
  private var overlay: FloatingCounterOverlay? = null

  // Offscreen VirtualDisplay (backed by an actively-drained ImageReader) + Presentation so Solo Mode
  // PR Social & Instagram WebViews keep real mobile viewport layout & GPU frames flowing in background.
  private var bgPresentation: Presentation? = null
  private var bgVirtualDisplay: VirtualDisplay? = null
  private var bgImageReader: ImageReader? = null
  private var bgDrainThread: HandlerThread? = null
  private var bgDrainHandler: Handler? = null
  private var bgOffscreenRoot: FrameLayout? = null

  override fun onCreate() {
    super.onCreate()
    AutomationCoordinator.init(applicationContext)
    SoloWebViewHost.init(applicationContext)
    MultiSlotCoordinator.init(applicationContext)
    if (!AutomationCoordinator.state.value.isAccessibilityEnabled &&
      AutomationConfig.isAccessibilityServiceEnabledInSettings(
        applicationContext,
        TaskPilotAccessibilityService::class.java,
      )
    ) {
      AutomationCoordinator.refreshEnvironmentFlags(applicationContext)
    }
    ensureNotificationChannel()
    val initState = AutomationCoordinator.state.value
    val initMulti = MultiSlotCoordinator.state.value
    if (!startForegroundCompat(buildNotification(initState, initMulti))) {
      AutomationCoordinator.setKeepAliveServiceActive(false)
      AutomationCoordinator.log(
        LogLevel.WARNING,
        "Service arrière-plan bloqué par Android — désactive l'optimisation batterie pour PR-Turbo.",
        category = LogCategory.SYSTEM,
      )
      stopSelf()
      return
    }
    AutomationCoordinator.setKeepAliveServiceActive(true)
    overlay = FloatingCounterOverlay(this)

    stateObserverJob = serviceScope.launch {
      combine(AutomationCoordinator.state, MultiSlotCoordinator.state) { s, m -> s to m }
        .collectLatest { (state, multi) ->
          runCatching { overlay?.syncWithState(state, multi) }
            .onFailure { CrashLogStore.recordThrowable("FLOATING_HUD", it) }

          syncBackgroundPresentation(state, multi)

          if (!shouldStayActive(state, multi)) {
            releaseBackgroundPresentation()
            overlay?.hide()
            releaseWakeLock()
            stopForegroundCompat()
            stopSelf()
            return@collectLatest
          }
          if ((state.isRunning && !state.isPaused) || multi.runningSlotsCount > 0) {
            acquireWakeLock()
          } else {
            releaseWakeLock()
          }
          updateNotification(state, multi)
        }
    }
    watchdogJob = serviceScope.launch {
      while (isActive) {
        delay(10_000L)
        val current = AutomationCoordinator.state.value
        if (current.isAccessibilityEnabled && current.isRunning && !current.isPaused) {
          AutomationCoordinator.notifyWatchdogPulse()
        }
      }
    }
  }

  private fun syncBackgroundPresentation(state: AutomationState, multi: MultiAccountHubState) {
    val needSoloBg = state.isRunning && !state.isAppInForeground && state.useEmbeddedInstagram
    val needMultiBg = multi.slots.any { it.isActiveInBackground && !SlotIsolationManager.shouldUseDedicatedProcess(it.slotIndex) }
    if (needSoloBg || needMultiBg) {
      ensureBackgroundPresentation(attachSolo = needSoloBg, attachMulti = needMultiBg)
    } else {
      releaseBackgroundPresentation()
    }
  }

  private fun ensureBackgroundPresentation(attachSolo: Boolean = true, attachMulti: Boolean = false) {
    val existingRoot = bgOffscreenRoot
    if (existingRoot != null) {
      if (attachSolo) SoloWebViewHost.attachBackground(existingRoot, bgPresentation?.window)
      if (attachMulti) MultiSlotWebViewHost.attachBackground(existingRoot)
      return
    }
    val dmMetrics = resources.displayMetrics
    val density = dmMetrics.density.coerceAtLeast(1f)
    val densityDpi = dmMetrics.densityDpi.coerceAtLeast(160)
    val widthPx = maxOf(dmMetrics.widthPixels, (420f * density).toInt(), 900).coerceAtMost(1440)
    val heightPx = maxOf((dmMetrics.heightPixels * 0.88f).toInt(), (820f * density).toInt(), 1600).coerceAtMost(2880)

    var createdRoot: FrameLayout? = null
    val createdPresentation = runCatching {
      val drainThread = HandlerThread("PrTurboSoloSurfaceDrain").apply { start() }
      val drainHandler = Handler(drainThread.looper)
      val reader = ImageReader.newInstance(widthPx, heightPx, PixelFormat.RGBA_8888, 3).apply {
        setOnImageAvailableListener({ r ->
          runCatching { r.acquireLatestImage()?.close() }
        }, drainHandler)
      }
      val dm = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
      val vd = dm.createVirtualDisplay(
        "prturbo_solo_background",
        widthPx,
        heightPx,
        densityDpi,
        reader.surface,
        DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY,
      )
      bgDrainThread = drainThread
      bgDrainHandler = drainHandler
      bgImageReader = reader
      bgVirtualDisplay = vd
      Presentation(applicationContext, vd.display).apply {
        val presRoot = FrameLayout(context).apply {
          layoutParams = ViewGroup.LayoutParams(widthPx, heightPx)
        }
        createdRoot = presRoot
        setContentView(presRoot)
        show()
      }
    }.getOrElse { err ->
      CrashLogStore.recordThrowable("SOLO_BG_PRESENTATION", err)
      AutomationCoordinator.debugLog(
        "BG Presentation échec → fallback layout synthétique",
        details = "${err.javaClass.simpleName}: ${err.message}",
      )
      null
    }

    val root = createdRoot ?: FrameLayout(applicationContext).apply {
      layoutParams = ViewGroup.LayoutParams(widthPx, heightPx)
    }
    bgOffscreenRoot = root

    if (createdPresentation != null) {
      bgPresentation = createdPresentation
      val cssW = (widthPx / density).toInt()
      val cssH = (heightPx / density).toInt()
      AutomationCoordinator.debugLog(
        "Hôte background actif : Presentation (${widthPx}x${heightPx}@${densityDpi}dpi ≈ ${cssW}x${cssH}css)",
        details = "Drain frames actif pour éviter tout gel GPU",
      )
    } else {
      val wSpec = View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY)
      val hSpec = View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY)
      root.measure(wSpec, hSpec)
      root.layout(0, 0, widthPx, heightPx)
    }

    if (attachSolo) {
      SoloWebViewHost.attachBackground(root, createdPresentation?.window)
    }
    if (attachMulti) {
      MultiSlotWebViewHost.attachBackground(root)
    }
  }

  private fun releaseBackgroundPresentation() {
    if (bgOffscreenRoot == null && bgPresentation == null && bgVirtualDisplay == null && bgImageReader == null) return
    SoloWebViewHost.detachBackground()
    MultiSlotWebViewHost.detachBackground()
    runCatching { bgPresentation?.dismiss() }
    runCatching { bgVirtualDisplay?.release() }
    runCatching { bgImageReader?.setOnImageAvailableListener(null, null) }
    runCatching { bgImageReader?.close() }
    runCatching { bgDrainThread?.quitSafely() }
    bgPresentation = null
    bgVirtualDisplay = null
    bgImageReader = null
    bgDrainHandler = null
    bgDrainThread = null
    bgOffscreenRoot = null
    AutomationCoordinator.debugLog("Hôte background libéré → retour foreground")
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action == ACTION_STOP) {
      releaseBackgroundPresentation()
      overlay?.hide()
      releaseWakeLock()
      stopForegroundCompat()
      stopSelf()
      return START_NOT_STICKY
    }
    val state = AutomationCoordinator.state.value
    val multi = MultiSlotCoordinator.state.value
    syncBackgroundPresentation(state, multi)
    runCatching { overlay?.syncWithState(state, multi) }
    if (!startForegroundCompat(buildNotification(state, multi)) || !shouldStayActive(state, multi)) {
      releaseBackgroundPresentation()
      overlay?.hide()
      releaseWakeLock()
      stopForegroundCompat()
      stopSelf()
      return START_NOT_STICKY
    }
    return START_STICKY
  }

  override fun onTaskRemoved(rootIntent: Intent?) {
    val state = AutomationCoordinator.state.value
    val multi = MultiSlotCoordinator.state.value
    if (shouldStayActive(state, multi)) {
      startForegroundCompat(buildNotification(state, multi))
    }
    super.onTaskRemoved(rootIntent)
  }

  override fun onDestroy() {
    AutomationCoordinator.setKeepAliveServiceActive(false)
    stateObserverJob?.cancel()
    watchdogJob?.cancel()
    releaseBackgroundPresentation()
    runCatching { overlay?.hide() }
    overlay = null
    releaseWakeLock()
    serviceScope.cancel()
    super.onDestroy()
  }

  override fun onBind(intent: Intent?): IBinder? = null

  private fun ensureNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val manager = getSystemService(NotificationManager::class.java) ?: return
      if (manager.getNotificationChannel(CHANNEL_ID) == null) {
        val channel = NotificationChannel(
          CHANNEL_ID,
          getString(R.string.keepalive_channel_name),
          NotificationManager.IMPORTANCE_LOW,
        ).apply {
          description = getString(R.string.keepalive_channel_desc)
          setShowBadge(false)
          enableVibration(false)
          setSound(null, null)
        }
        runCatching { manager.createNotificationChannel(channel) }
      }
    }
  }

  private fun startForegroundCompat(notification: Notification): Boolean =
    runCatching {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
      } else {
        startForeground(NOTIFICATION_ID, notification)
      }
    }.onFailure { err ->
      CrashLogStore.recordThrowable("FOREGROUND_START", err)
    }.isSuccess

  private fun stopForegroundCompat() {
    runCatching {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
        stopForeground(STOP_FOREGROUND_REMOVE)
      } else {
        @Suppress("DEPRECATION")
        stopForeground(true)
      }
    }
  }

  private fun updateNotification(state: AutomationState, multi: MultiAccountHubState) {
    runCatching {
      val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
      manager.notify(NOTIFICATION_ID, buildNotification(state, multi))
    }
  }

  private fun buildNotification(state: AutomationState, multi: MultiAccountHubState): Notification {
    val openAppIntent = Intent(this, MainActivity::class.java).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
    val flags =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
      } else {
        PendingIntent.FLAG_UPDATE_CURRENT
      }
    val openPendingIntent = PendingIntent.getActivity(this, 3001, openAppIntent, flags)

    val title = when {
      multi.isAnySlotRunning ->
        "PR-Turbo Multi (${multi.runningSlotsCount} actif(s)) • ${multi.totalFollows} ab. / ${multi.totalLikes} lk"
      state.isRunning && !state.isPaused ->
        "PR-Turbo actif (${state.activeSite.shortLabel}) • ${state.totalCompletedTasks} tâches"
      state.isRunning && state.isPaused ->
        "PR-Turbo en pause • ${state.totalCompletedTasks} tâches"
      else -> "PR-Turbo prêt • HUD Full Background"
    }
    val content = when {
      multi.isAnySlotRunning ->
        multi.slots.filter { it.isActiveInBackground || it.status == com.example.multiaccount.SlotRunStatus.PAUSED }
          .joinToString(" | ") { "N${it.slotIndex}: ${it.phaseLabel}" }
          .ifBlank { "Navigateurs isolés actifs en arrière-plan" }
      state.activeAlert != PageAlertType.NONE -> state.activeAlert.label
      state.isRunning && !state.isPaused ->
        "${state.phase.label} • ${state.followsDone} ab. / ${state.likesDone} likes"
      state.isRunning && state.isPaused ->
        "Appuie sur Play pour reprendre"
      else -> "Connecte-toi sur PR Social ou lance Espace Multi-Compte"
    }

    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.mipmap.ic_launcher)
      .setContentTitle(title)
      .setContentText(content)
      .setContentIntent(openPendingIntent)
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setSilent(true)
      .setPriority(NotificationCompat.PRIORITY_LOW)
      .setCategory(NotificationCompat.CATEGORY_SERVICE)
      .build()
  }

  private fun acquireWakeLock() {
    runCatching {
      val wl = wakeLock ?: (getSystemService(Context.POWER_SERVICE) as? PowerManager)?.newWakeLock(
        PowerManager.PARTIAL_WAKE_LOCK,
        "PRTurbo:WakeLock",
      )?.apply {
        setReferenceCounted(false)
        wakeLock = this
      }
      if (wl != null && !wl.isHeld) wl.acquire(45L * 60L * 1000L)
    }
  }

  private fun releaseWakeLock() {
    runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
  }

  companion object {
    private const val CHANNEL_ID = "prturbo_keepalive_channel"
    private const val NOTIFICATION_ID = 6201
    private const val ACTION_STOP = "com.example.automation.ACTION_STOP_KEEPALIVE"

    fun shouldStayActive(
      state: AutomationState,
      multiState: MultiAccountHubState = MultiSlotCoordinator.state.value,
    ): Boolean =
      state.isRunning ||
        multiState.isAnySlotRunning ||
        ((state.isAccessibilityEnabled || state.isOverlayPermissionGranted) && state.showOverlayWhenIdle && !state.isHudClosedByUser)

    fun syncWithState(context: Context, state: AutomationState) {
      val appCtx = context.applicationContext
      if (shouldStayActive(state, MultiSlotCoordinator.state.value)) {
        runCatching {
          ContextCompat.startForegroundService(appCtx, Intent(appCtx, KeepAliveForegroundService::class.java))
        }.onFailure { err ->
          CrashLogStore.recordThrowable("SYNC_KEEPALIVE", err)
        }
      } else {
        stop(appCtx)
      }
    }

    fun stop(context: Context) {
      runCatching {
        context.applicationContext.stopService(Intent(context.applicationContext, KeepAliveForegroundService::class.java))
      }
    }
  }
}
