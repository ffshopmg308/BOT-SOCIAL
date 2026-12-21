package com.example.afree

enum class AFreeMode(val label: String, val shortLabel: String) {
  SHORTS("Mode Shorts", "SHORTS"),
  VIDEOS("Mode Vidéos", "VIDÉOS"),
}

enum class AFreeScreenType {
  UNKNOWN,
  SHORTS_FEED,
  VIDEO_LIST,
  VIDEO_DETAIL,
  OTHER_APP,
}

enum class LikeColorState {
  UNKNOWN,
  NOT_LIKED,
  ORANGE_LIKED,
}

enum class SpeedPreset(
  val label: String,
  val subtitle: String,
  val verifyDelayMs: Long,
  val scrollSettleMs: Long,
  val loopDelayMs: Long,
  val swipeMs: Long,
  val tapDurationMs: Long,
  val videoOpenPollMs: Long,
) {
  TURBO(
    label = "Éclair",
    subtitle = "Concurrence maximale",
    verifyDelayMs = 190L,
    scrollSettleMs = 300L,
    loopDelayMs = 85L,
    swipeMs = 165L,
    tapDurationMs = 28L,
    videoOpenPollMs = 95L,
  ),
  FAST(
    label = "Rapide",
    subtitle = "Rapide & fiable (recommandé)",
    verifyDelayMs = 270L,
    scrollSettleMs = 420L,
    loopDelayMs = 135L,
    swipeMs = 215L,
    tapDurationMs = 35L,
    videoOpenPollMs = 120L,
  ),
  SAFE(
    label = "Prudent",
    subtitle = "Réseau lent / appareils anciens",
    verifyDelayMs = 420L,
    scrollSettleMs = 620L,
    loopDelayMs = 220L,
    swipeMs = 290L,
    tapDurationMs = 45L,
    videoOpenPollMs = 170L,
  ),
}

enum class BotPhase(val label: String) {
  IDLE("Prêt"),
  WAITING_AFREE("En attente d'AFree"),
  SWITCHING_TAB("Changement d'onglet…"),
  SCANNING("Analyse…"),
  LIKING("Like…"),
  VERIFYING("Vérification orange…"),
  SCROLLING("Défilement…"),
  CLOSING_VIDEO("Retour liste…"),
  PAUSED("En pause"),
}

enum class LogKind {
  INFO,
  LIKED,
  PROTECTED,
  WARNING,
  ERROR,
}

data class AFreeLogEntry(
  val id: Long,
  val timestampMs: Long,
  val kind: LogKind,
  val message: String,
)

data class AFreeCalibration(
  val shortsHeartXRatio: Float = 0.916f,
  val shortsHeartYRatio: Float = 0.495f,
  val videoPillXRatio: Float = 0.275f,
  val videoPillYRatio: Float = 0.594f,
  val videoCloseXRatio: Float = 0.925f,
  val videoCloseYRatio: Float = 0.088f,
) {
  fun clamped(): AFreeCalibration = copy(
    shortsHeartXRatio = shortsHeartXRatio.coerceIn(0.75f, 0.98f),
    shortsHeartYRatio = shortsHeartYRatio.coerceIn(0.30f, 0.72f),
    videoPillXRatio = videoPillXRatio.coerceIn(0.10f, 0.48f),
    videoPillYRatio = videoPillYRatio.coerceIn(0.40f, 0.76f),
    videoCloseXRatio = videoCloseXRatio.coerceIn(0.82f, 0.98f),
    videoCloseYRatio = videoCloseYRatio.coerceIn(0.04f, 0.16f),
  )
}

data class AFreeState(
  val isRunning: Boolean = false,
  val isPaused: Boolean = false,
  val mode: AFreeMode = AFreeMode.SHORTS,
  val speedPreset: SpeedPreset = SpeedPreset.FAST,
  val phase: BotPhase = BotPhase.IDLE,
  val statusText: String = "Prêt à démarrer",
  val afreeInstalled: Boolean = false,
  val afreePackage: String = "com.arround.afree",
  val accessibilityEnabled: Boolean = false,
  val serviceConnected: Boolean = false,
  val overlayPermissionGranted: Boolean = false,
  val batteryOptimizationIgnored: Boolean = false,
  val screenshotSupported: Boolean = true,
  val showFloatingOverlay: Boolean = true,
  val maxLikesLimit: Int = 0, // 0 = illimité
  val sessionLikes: Int = 0,
  val totalLikes: Int = 0,
  val alreadyLikedSkipped: Int = 0,
  val videosOpened: Int = 0,
  val scrollsCount: Int = 0,
  val ambiguousSkips: Int = 0,
  val likesPerMinute: Int = 0,
  val lastActionLatencyMs: Long = 0L,
  val calibration: AFreeCalibration = AFreeCalibration(),
  val logs: List<AFreeLogEntry> = emptyList(),
)
