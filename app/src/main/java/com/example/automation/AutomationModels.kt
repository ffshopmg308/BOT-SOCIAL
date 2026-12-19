package com.example.automation

import android.os.Build

enum class AutomationPhase(val label: String) {
  IDLE("En attente"),
  OPENING_AFREE("Ouverture d'AFree"),
  WAITING_FOR_AFREE("En attente d'AFree Shorts"),
  ANALYZING_VIDEO("Analyse du bouton cœur"),
  LIKING_VIDEO("Clic sur J'aime"),
  VERIFYING_ORANGE("Vérification cœur orange"),
  SKIPPING_ALREADY_LIKED("Déjà liké → vidéo suivante"),
  NATURAL_SKIP("Saut naturel (anti-détection)"),
  SCROLLING_NEXT("Défilement vers le bas"),
  REFRESHING_FEED("Actualisation du fil Shorts"),
  COOLING_DOWN("Pause anti-détection"),
  TARGET_REACHED("Objectif atteint (Pause)"),
  PAUSED("En pause"),
  ERROR("Intervention requise"),
}

enum class LogLevel {
  INFO,
  SUCCESS,
  WARNING,
  ERROR,
}

data class AutomationLogEntry(
  val id: Long,
  val timestampMs: Long,
  val level: LogLevel,
  val message: String,
)

data class AutomationState(
  val isRunning: Boolean = false,
  val isPaused: Boolean = false,
  val isAccessibilityEnabled: Boolean = false,
  val isServiceConnected: Boolean = false,
  val canRetrieveWindowContent: Boolean = true,
  val canPerformGestures: Boolean = true,
  val canTakeScreenshotCapability: Boolean = true,
  val isOverlayPermissionGranted: Boolean = false,
  val isNotificationPermissionGranted: Boolean = true,
  val isBatteryOptimizationIgnored: Boolean = false,
  val isKeepAliveServiceActive: Boolean = false,
  val androidSdkInt: Int = Build.VERSION.SDK_INT,
  val androidRelease: String = Build.VERSION.RELEASE ?: "?",
  val isOcrSupportedOnDevice: Boolean = AutomationConfig.isOcrSupportedOnDevice(),
  val isAFreeInstalled: Boolean = false,
  val afreePackageName: String = AutomationConfig.AFREE_DEFAULT_PACKAGE,
  val phase: AutomationPhase = AutomationPhase.IDLE,
  val likesCount: Int = 0,
  val alreadyLikedSkippedCount: Int = 0,
  val scrollsCount: Int = 0,
  val failedVerifyCount: Int = 0,
  val knownLikedMemorySize: Int = 0,
  val likeTargetLimit: Int = 0, // 0 = illimité
  val likeButtonXRatio: Float = AFreeLikeEngine.DEFAULT_LIKE_X_RATIO,
  val likeButtonYRatio: Float = AFreeLikeEngine.DEFAULT_LIKE_Y_RATIO,
  val autoDetectHeartPosition: Boolean = true,
  val autoDetectedHeartXRatio: Float? = null,
  val autoDetectedHeartYRatio: Float? = null,
  val autoDetectStackCount: Int = 0,
  val autoDetectSourceLabel: String = "En attente de scan",
  val autoRefreshOnStuck: Boolean = true,
  val antiDuplicateEnabled: Boolean = true,
  val showOverlayWhenIdle: Boolean = true,
  val ocrEnabled: Boolean = AutomationConfig.isOcrSupportedOnDevice(),
  val humanModeEnabled: Boolean = true,
  val antiDetectionConfig: AntiDetectionConfig = AntiDetectionConfig(),
  val naturalSkipsCount: Int = 0,
  val restBreaksCount: Int = 0,
  val likesInLastHour: Int = 0,
  val cooldownRemainingSec: Int = 0,
  val lastCooldownReason: String? = null,
  val powerLevelPercent: Int = PerformanceEngine.DEFAULT_POWER_PERCENT,
  val fastDetectionBoost: Boolean = false,
  val cpuCores: Int = Runtime.getRuntime().availableProcessors().coerceAtLeast(1),
  val totalRamGb: Double = 0.0,
  val isLowRamDevice: Boolean = false,
  val lastReactionLatencyMs: Long = 0L,
  val isHudClosedByUser: Boolean = false,
  val lastDonationPopupAtMs: Long = 0L,
  val shouldShowDonationPopup: Boolean = false,
  val lastHeartStatus: HeartColorStatus = HeartColorStatus.UNKNOWN,
  val lastHeartOrangeRatio: Float = 0f,
  val lastDetectedSignature: String? = null,
  val hudTelemetry: String = "Prêt — ouvre AFree puis appuie sur Play",
  val diagnosticWindowPkg: String = "—",
  val diagnosticNodeCount: Int = 0,
  val diagnosticTickCount: Long = 0L,
  val logs: List<AutomationLogEntry> = emptyList(),
) {
  val totalProcessedVideos: Int
    get() = likesCount + alreadyLikedSkippedCount

  val effectiveOcrEnabled: Boolean
    get() = isOcrSupportedOnDevice && ocrEnabled

  val performanceProfile: PerformanceProfile
    get() = PerformanceEngine.computeProfile(powerLevelPercent, cpuCores, fastDetectionBoost)

  val afreeTimings: AFreeTimings
    get() = AFreeLikeEngine.computeTimings(performanceProfile, antiDetectionConfig.enabled || humanModeEnabled)

  val stealthScore: StealthScore
    get() = AntiDetectionEngine.computeStealthScore(antiDetectionConfig)

  val formattedHardwareSummary: String
    get() =
      if (totalRamGb > 0.0) {
        String.format(java.util.Locale.US, "%d CPU • %.1f Go RAM", cpuCores, totalRamGb)
      } else {
        "$cpuCores CPU"
      }

  val targetLimitLabel: String
    get() = if (likeTargetLimit <= 0) "Illimité" else "$likeTargetLimit likes"
}
