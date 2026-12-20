package com.example.automation

import android.os.Build

enum class AutomationPhase(val label: String) {
  IDLE("Prêt"),
  SCANNING_BROWSER("Analyse page tâches"),
  OPENING_IG_LITE("Ouverture Instagram Lite"),
  ACTING_IN_IG_LITE("Action dans IG Lite"),
  RETURNING_TO_BROWSER("Retour navigateur"),
  VERIFYING_TASK("Vérification tâche"),
  NEXT_TASK("Tâche suivante"),
  WAITING_FOR_USER("Intervention requise"),
  COOLING_DOWN("Pause plafond horaire"),
  PAUSED("En pause"),
  ERROR("Erreur"),
}

data class PendingIgTask(
  val site: TaskSite,
  val url: String,
  val actionType: IgActionType,
  val startedAtMs: Long = System.currentTimeMillis(),
  val label: String = "",
  val handle: String = "",
)

data class AutomationState(
  val isRunning: Boolean = false,
  val isPaused: Boolean = false,
  val isAppInForeground: Boolean = true,
  val isAccessibilityEnabled: Boolean = false,
  val isServiceConnected: Boolean = false,
  val isOverlayPermissionGranted: Boolean = false,
  val isNotificationPermissionGranted: Boolean = true,
  val isBatteryOptimizationIgnored: Boolean = false,
  val isKeepAliveServiceActive: Boolean = false,
  val isIgLiteInstalled: Boolean = false,
  val isIgAndroidInstalled: Boolean = false,
  val preferIgLite: Boolean = true,
  val androidSdkInt: Int = Build.VERSION.SDK_INT,
  val androidRelease: String = Build.VERSION.RELEASE ?: "?",
  val siteMode: SiteMode = SiteMode.PR_SOCIAL_ONLY,
  val activeSite: TaskSite = TaskSite.PR_SOCIAL,
  val currentUrl: String = TaskSite.PR_SOCIAL.tasksUrl,
  val currentPageTitle: String = "",
  val isPageLoading: Boolean = false,
  val pageProgress: Int = 0,
  val activeAlert: PageAlertType = PageAlertType.NONE,
  val alertDetail: String? = null,
  val phase: AutomationPhase = AutomationPhase.IDLE,
  val pendingTask: PendingIgTask? = null,
  val followsDone: Int = 0,
  val likesDone: Int = 0,
  val alreadyDoneSkipped: Int = 0,
  val nonIgBlockedCount: Int = 0,
  val errorsCount: Int = 0,
  val webViewRecoveriesCount: Int = 0,
  val tasksInLastHour: Int = 0,
  val cooldownRemainingSec: Int = 0,
  val speedPercent: Int = PrTurboSpeedEngine.DEFAULT_SPEED_PERCENT,
  val humanJitterEnabled: Boolean = true,
  val autoSwitchOnNoTasks: Boolean = true,
  val skipComments: Boolean = true,
  val maxTasksPerHour: Int = PrTurboSpeedEngine.DEFAULT_HOURLY_CAP,
  val showOverlayWhenIdle: Boolean = true,
  val hideOverlayInsideApp: Boolean = true,
  val isHudClosedByUser: Boolean = false,
  val shouldShowDonationPopup: Boolean = false,
  val lastDonationPopupAtMs: Long = 0L,
  val lastTaskLatencyMs: Long = 0L,
  val hudTelemetry: String = "Connecte-toi sur PR Social ou TurboAbonnés puis Play",
  val crashReports: List<CrashReport> = emptyList(),
  val logs: List<AutomationLogEntry> = emptyList(),
) {
  val totalCompletedTasks: Int
    get() = followsDone + likesDone

  val timings: PrTurboTimings
    get() = PrTurboSpeedEngine.computeTimings(speedPercent, humanJitterEnabled, maxTasksPerHour)

  val hasAnyInstagramApp: Boolean
    get() = isIgLiteInstalled || isIgAndroidInstalled

  val activeInstagramPackageLabel: String
    get() = when {
      preferIgLite && isIgLiteInstalled -> "Instagram Lite"
      isIgAndroidInstalled -> "Instagram"
      isIgLiteInstalled -> "Instagram Lite"
      else -> "Non installé"
    }
}
