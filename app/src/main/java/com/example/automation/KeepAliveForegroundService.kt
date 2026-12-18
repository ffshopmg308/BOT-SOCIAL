package com.example.automation

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class KeepAliveForegroundService : Service() {

  private val scopeHandler = CoroutineExceptionHandler { _, _ -> }
  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + scopeHandler)
  private var stateObserverJob: Job? = null
  private var watchdogJob: Job? = null
  private var wakeLock: PowerManager.WakeLock? = null

  override fun onCreate() {
    super.onCreate()
    AutomationCoordinator.init(applicationContext)
    if (!AutomationCoordinator.state.value.isAccessibilityEnabled &&
      AutomationConfig.isAccessibilityServiceEnabledInSettings(
        applicationContext,
        TaskPilotAccessibilityService::class.java,
      )
    ) {
      AutomationCoordinator.setAccessibilityEnabled(true)
    }
    ensureNotificationChannel()
    if (!startForegroundCompat(buildNotification(AutomationCoordinator.state.value))) {
      AutomationCoordinator.setKeepAliveServiceActive(false)
      AutomationCoordinator.log(
        LogLevel.WARNING,
        "Service arrière-plan bloqué par Android — désactivez l'optimisation batterie pour A-Easy-Bot.",
      )
      stopSelf()
      return
    }
    AutomationCoordinator.setKeepAliveServiceActive(true)
    stateObserverJob =
      serviceScope.launch {
        AutomationCoordinator.state.collectLatest { state ->
          if (!shouldStayActive(state)) {
            releaseWakeLock()
            stopForegroundCompat()
            stopSelf()
            return@collectLatest
          }
          if (state.isRunning && !state.isPaused) acquireWakeLock() else releaseWakeLock()
          updateNotification(state)
        }
      }
    watchdogJob =
      serviceScope.launch {
        while (isActive) {
          delay(10_000L)
          val current = AutomationCoordinator.state.value
          if (current.isAccessibilityEnabled && current.isRunning && !current.isPaused) {
            AutomationCoordinator.notifyWatchdogPulse()
          }
        }
      }
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action == ACTION_STOP) {
      releaseWakeLock()
      stopForegroundCompat()
      stopSelf()
      return START_NOT_STICKY
    }
    val state = AutomationCoordinator.state.value
    if (!startForegroundCompat(buildNotification(state)) || !shouldStayActive(state)) {
      releaseWakeLock()
      stopForegroundCompat()
      stopSelf()
      return START_NOT_STICKY
    }
    return START_STICKY
  }

  override fun onTaskRemoved(rootIntent: Intent?) {
    val state = AutomationCoordinator.state.value
    if (shouldStayActive(state)) {
      startForegroundCompat(buildNotification(state))
    }
    super.onTaskRemoved(rootIntent)
  }

  override fun onDestroy() {
    AutomationCoordinator.setKeepAliveServiceActive(false)
    stateObserverJob?.cancel()
    watchdogJob?.cancel()
    releaseWakeLock()
    serviceScope.cancel()
    super.onDestroy()
  }

  override fun onBind(intent: Intent?): IBinder? = null

  private fun ensureNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val manager = getSystemService(NotificationManager::class.java) ?: return
      if (manager.getNotificationChannel(CHANNEL_ID) == null) {
        val channel =
          NotificationChannel(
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

  private fun updateNotification(state: AutomationState) {
    runCatching {
      val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
      manager.notify(NOTIFICATION_ID, buildNotification(state))
    }
  }

  private fun buildNotification(state: AutomationState): Notification {
    val openAppIntent =
      Intent(this, MainActivity::class.java).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
      }
    val flags =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
      } else {
        PendingIntent.FLAG_UPDATE_CURRENT
      }
    val openPendingIntent = PendingIntent.getActivity(this, 2001, openAppIntent, flags)

    val title =
      when {
        state.isRunning && !state.isPaused ->
          "A-Easy-Bot actif • ${state.likesCount} likés"
        state.isRunning && state.isPaused ->
          "A-Easy-Bot en pause • ${state.likesCount} likés"
        else -> "A-Easy-Bot prêt • Fenêtre flottante"
      }
    val content =
      when {
        state.isRunning && !state.isPaused ->
          "${state.phase.label} • ${state.alreadyLikedSkippedCount} déjà likés ignorés"
        state.isRunning && state.isPaused ->
          "Appuie sur Play dans la fenêtre flottante pour reprendre"
        else -> "Ouvre AFree Shorts puis appuie sur Play"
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
      val wl =
        wakeLock
          ?: (getSystemService(Context.POWER_SERVICE) as? PowerManager)?.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "AEasyBot:WakeLock",
          )?.apply {
            setReferenceCounted(false)
            wakeLock = this
          }
      if (wl != null && !wl.isHeld) wl.acquire(45L * 60L * 1000L)
    }
  }

  private fun releaseWakeLock() {
    runCatching {
      if (wakeLock?.isHeld == true) wakeLock?.release()
    }
  }

  companion object {
    private const val CHANNEL_ID = "aeasybot_keepalive_channel"
    private const val NOTIFICATION_ID = 5201
    private const val ACTION_STOP = "com.example.automation.ACTION_STOP_KEEPALIVE"

    fun shouldStayActive(state: AutomationState): Boolean =
      state.isAccessibilityEnabled &&
        (state.isRunning || (state.showOverlayWhenIdle && !state.isHudClosedByUser))

    fun syncWithState(context: Context, state: AutomationState) {
      val appCtx = context.applicationContext
      if (shouldStayActive(state)) {
        runCatching {
          ContextCompat.startForegroundService(appCtx, Intent(appCtx, KeepAliveForegroundService::class.java))
        }
      } else {
        stop(appCtx)
      }
    }

    fun stop(context: Context) {
      runCatching { context.applicationContext.stopService(Intent(context.applicationContext, KeepAliveForegroundService::class.java)) }
    }
  }
}
