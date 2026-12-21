package com.example.afree

import kotlin.math.roundToInt

enum class AFreeMode(val label: String, val shortLabel: String) {
  SHORTS("Mode Shorts", "SHORTS"),
  VIDEOS("Mode Vidéos", "VIDÉOS"),
}

enum class AFreeScreenType {
  UNKNOWN,
  SHORTS_FEED,
  VIDEO_LIST,
  CHAINES_TAB,
  VIDEO_DETAIL,
  OTHER_APP,
}

enum class LikeColorState {
  UNKNOWN,
  NOT_LIKED,
  ORANGE_LIKED,
}

/**
 * Dynamic timing profile derived from user-controlled speedPercent (50% .. 300%).
 * Even at 300% (Ultra Max), orange verification polls fast (every 30ms) rather than skipping,
 * guaranteeing strict zero-unlike while cutting idle waits to near zero.
 */
data class SpeedProfile(
  val speedPercent: Int,
  val initialVerifyDelayMs: Long,
  val verifyPollMs: Long,
  val verifyMaxWaitMs: Long,
  val scrollSettleMs: Long,
  val loopDelayMs: Long,
  val swipeMs: Long,
  val tapDurationMs: Long,
  val videoOpenPollMs: Long,
  val videoReturnSettleMs: Long,
) {
  companion object {
    const val MIN_SPEED_PERCENT = 50
    const val MAX_SPEED_PERCENT = 300
    const val DEFAULT_SPEED_PERCENT = 160

    fun fromPercent(percent: Int): SpeedProfile {
      val p = percent.coerceIn(MIN_SPEED_PERCENT, MAX_SPEED_PERCENT)
      val factor = 100f / p.toFloat()
      return SpeedProfile(
        speedPercent = p,
        initialVerifyDelayMs = (105f * factor).roundToInt().coerceIn(45, 220).toLong(),
        verifyPollMs = (55f * factor).roundToInt().coerceIn(30, 110).toLong(),
        verifyMaxWaitMs = (750f * (0.65f + 0.35f * factor)).roundToInt().coerceIn(560, 1050).toLong(),
        scrollSettleMs = (340f * factor).roundToInt().coerceIn(115, 680).toLong(),
        loopDelayMs = if (p >= 260) 10L else (70f * factor).roundToInt().coerceIn(14, 180).toLong(),
        swipeMs = (190f * factor).roundToInt().coerceIn(95, 360).toLong(),
        tapDurationMs = (32f * factor).roundToInt().coerceIn(16, 64).toLong(),
        videoOpenPollMs = (95f * factor).roundToInt().coerceIn(45, 180).toLong(),
        videoReturnSettleMs = (110f * factor).roundToInt().coerceIn(35, 220).toLong(),
      )
    }
  }
}

enum class SpeedPreset(
  val label: String,
  val subtitle: String,
  val percent: Int,
) {
  SAFE(
    label = "Prudent",
    subtitle = "Réseau lent / appareils anciens",
    percent = 75,
  ),
  FAST(
    label = "Rapide",
    subtitle = "Équilibré & fiable",
    percent = 130,
  ),
  TURBO(
    label = "Éclair",
    subtitle = "Haute cadence recommandée",
    percent = 200,
  ),
  ULTRA(
    label = "Ultra Max",
    subtitle = "Concurrence extrême (vitesse max)",
    percent = 300,
  ),
}

enum class BotPhase(val label: String) {
  IDLE("Prêt"),
  WAITING_AFREE("En attente d'AFree"),
  SWITCHING_TAB("Changement d'onglet…"),
  SCANNING("Détection auto…"),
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

data class AFreeState(
  val isRunning: Boolean = false,
  val isPaused: Boolean = false,
  val mode: AFreeMode = AFreeMode.SHORTS,
  val speedPercent: Int = SpeedProfile.DEFAULT_SPEED_PERCENT,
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
  val logs: List<AFreeLogEntry> = emptyList(),
) {
  val speedProfile: SpeedProfile get() = SpeedProfile.fromPercent(speedPercent)
}
