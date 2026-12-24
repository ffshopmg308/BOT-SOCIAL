package com.example.afree

import kotlin.math.roundToInt

enum class AFreeMode(val label: String, val shortLabel: String) {
  SHORTS("Mode Shorts", "SHORTS"),
  VIDEOS("Mode Vidéos", "VIDÉOS"),
}

enum class AFreeTaskSchedule(val label: String, val subtitle: String) {
  STAY_CURRENT("Rester sur la tâche", "Reste uniquement sur Shorts ou Vidéos"),
  ALTERNATE("Alterner Shorts ↔ Vidéos", "Passe automatiquement à l'autre quand l'objectif est atteint"),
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

enum class StrictLikeDecision {
  SKIP_ALREADY_LIKED,
  WAIT_OR_SKIP_UNKNOWN,
  TAP_LIKE,
  RECOVERY_RELIKE_ONCE,
  ABORT_MAX_ATTEMPTS,
}

enum class DisplayStyle(val id: String, val label: String, val subtitle: String) {
  MODERN("modern", "Moderne", "Cartes douces et aérées"),
  COMPACT("compact", "Compact", "Densité maximale sans scroller"),
  NEON_BORDER("neon", "Néon Cyber", "Bordures lumineuses accentuées"),
  MINIMAL("minimal", "Épuré", "Surfaces légères sans bordures lourdes");

  companion object {
    fun fromId(id: String?): DisplayStyle =
      entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: MODERN
  }
}

/**
 * Réglages manuels exacts en millisecondes (0 ms -> +∞, aucune limite arbitraire).
 */
data class CustomTimingsMs(
  val tapDurationMs: Long = 24L,
  val initialVerifyDelayMs: Long = 70L,
  val verifyPollMs: Long = 35L,
  val verifyMaxWaitMs: Long = 620L,
  val scrollSettleMs: Long = 210L,
  val loopDelayMs: Long = 10L,
  val swipeMs: Long = 135L,
  val videoOpenPollMs: Long = 60L,
  val videoReturnSettleMs: Long = 70L,
) {
  fun toSpeedProfile(speedPercent: Int): SpeedProfile = SpeedProfile(
    speedPercent = speedPercent,
    initialVerifyDelayMs = initialVerifyDelayMs.coerceAtLeast(0L),
    verifyPollMs = verifyPollMs.coerceAtLeast(0L),
    verifyMaxWaitMs = verifyMaxWaitMs.coerceAtLeast(0L),
    scrollSettleMs = scrollSettleMs.coerceAtLeast(0L),
    loopDelayMs = loopDelayMs.coerceAtLeast(0L),
    swipeMs = swipeMs.coerceAtLeast(0L),
    tapDurationMs = tapDurationMs.coerceAtLeast(0L),
    videoOpenPollMs = videoOpenPollMs.coerceAtLeast(0L),
    videoReturnSettleMs = videoReturnSettleMs.coerceAtLeast(0L),
  )
}

/**
 * Timing profile used by the bot engine (from slider preset OR manual ms 0..+∞).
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
  fun toCustomTimings(): CustomTimingsMs = CustomTimingsMs(
    tapDurationMs = tapDurationMs,
    initialVerifyDelayMs = initialVerifyDelayMs,
    verifyPollMs = verifyPollMs,
    verifyMaxWaitMs = verifyMaxWaitMs,
    scrollSettleMs = scrollSettleMs,
    loopDelayMs = loopDelayMs,
    swipeMs = swipeMs,
    videoOpenPollMs = videoOpenPollMs,
    videoReturnSettleMs = videoReturnSettleMs,
  )

  companion object {
    const val MIN_SPEED_PERCENT = 50
    const val MAX_SPEED_PERCENT = 300
    const val DEFAULT_SPEED_PERCENT = 180

    fun fromPercent(percent: Int): SpeedProfile {
      val p = percent.coerceIn(MIN_SPEED_PERCENT, MAX_SPEED_PERCENT)
      val factor = 100f / p.toFloat()
      return SpeedProfile(
        speedPercent = p,
        initialVerifyDelayMs = (95f * factor).roundToInt().coerceIn(35, 220).toLong(),
        verifyPollMs = (48f * factor).roundToInt().coerceIn(25, 110).toLong(),
        verifyMaxWaitMs = (750f * (0.65f + 0.35f * factor)).roundToInt().coerceIn(580, 1100).toLong(),
        scrollSettleMs = (300f * factor).roundToInt().coerceIn(110, 620).toLong(),
        loopDelayMs = if (p >= 250) 8L else (60f * factor).roundToInt().coerceIn(10, 160).toLong(),
        swipeMs = (175f * factor).roundToInt().coerceIn(85, 340).toLong(),
        tapDurationMs = (28f * factor).roundToInt().coerceIn(16, 60).toLong(),
        videoOpenPollMs = (82f * factor).roundToInt().coerceIn(40, 160).toLong(),
        videoReturnSettleMs = (105f * factor).roundToInt().coerceIn(40, 200).toLong(),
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
    percent = 140,
  ),
  TURBO(
    label = "Éclair",
    subtitle = "Haute cadence recommandée",
    percent = 220,
  ),
  ULTRA(
    label = "Ultra Max",
    subtitle = "Reconnaissance & gestes ultra rapides",
    percent = 300,
  ),
}

enum class BotPhase(val label: String) {
  IDLE("Prêt"),
  WAITING_AFREE("En attente d'AFree"),
  SWITCHING_TAB("Changement d'onglet…"),
  SCANNING("Reconnaissance stricte…"),
  LIKING("Like…"),
  VERIFYING("Vérification orange…"),
  RECOVERING_UNLIKE("Re-like anti-délike…"),
  SCROLLING("Défilement…"),
  CLOSING_VIDEO("Retour liste…"),
  PAUSED("En pause"),
  MAINTENANCE("Maintenance en cours"),
  DISABLED("Désactivé / Banni"),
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

data class CustomizationSettings(
  val themeId: String = "obsidian_orange",
  val displayStyle: DisplayStyle = DisplayStyle.MODERN,
  val cornerRadiusDp: Int = 18,
  val fontScalePercent: Int = 100,
  val gradientBackground: Boolean = true,
  val hapticFeedback: Boolean = true,
)

data class BotProfile(
  val botId: String = "",
  val pseudo: String = "BotLocal",
  val bio: String = "",
  val avatarEmoji: String = "🤖",
  val maskedCode: String = "MODE-LOCAL",
  val isActivated: Boolean = false,
  val cloudConfigured: Boolean = false,
)

data class AdminNotificationItem(
  val id: String,
  val title: String,
  val message: String,
  val severity: String = "info",
  val targetType: String = "all",
  val createdAt: String = "",
  val isRead: Boolean = false,
)

enum class ChatChannelType(val rpcKey: String, val label: String) {
  GLOBAL("global", "Global"),
  DM("dm", "Individuel"),
  GROUP("group", "Groupes"),
}

data class ChatPeer(
  val id: String,
  val pseudo: String,
  val avatarEmoji: String,
  val bio: String,
  val themeId: String,
  val likesDone: Int,
  val isOnline: Boolean,
)

data class ChatGroup(
  val id: String,
  val name: String,
  val description: String,
  val memberCount: Int,
  val isMember: Boolean,
)

data class ChatMessage(
  val id: String,
  val channelType: String,
  val senderPseudo: String,
  val senderEmoji: String,
  val body: String,
  val createdAt: String,
  val isMine: Boolean,
)

data class SecurityStatus(
  val httpsEnforced: Boolean = true,
  val keystoreEncrypted: Boolean = true,
  val antiTamperOk: Boolean = true,
  val aiCodeIsolationStrict: Boolean = true,
)

data class AFreeState(
  val isRunning: Boolean = false,
  val isPaused: Boolean = false,
  val mode: AFreeMode = AFreeMode.SHORTS,
  val taskSchedule: AFreeTaskSchedule = AFreeTaskSchedule.STAY_CURRENT,
  val shortsTargetLimit: Int = 0, // 0 = illimité
  val videosTargetLimit: Int = 0, // 0 = illimité
  val cycleShortsDone: Int = 0,
  val cycleVideosDone: Int = 0,
  val shortsLikesDone: Int = 0,
  val videosLikesDone: Int = 0,
  val accidentalUnlikeRecoveries: Int = 0,
  val speedPercent: Int = SpeedProfile.DEFAULT_SPEED_PERCENT,
  val useCustomTimings: Boolean = false,
  val customTimings: CustomTimingsMs = SpeedProfile.fromPercent(SpeedProfile.DEFAULT_SPEED_PERCENT).toCustomTimings(),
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
  val maxLikesLimit: Int = 0, // 0 = illimité (global session cap)
  val sessionLikes: Int = 0,
  val totalLikes: Int = 0,
  val alreadyLikedSkipped: Int = 0,
  val videosOpened: Int = 0,
  val scrollsCount: Int = 0,
  val ambiguousSkips: Int = 0,
  val likesPerMinute: Int = 0,
  val lastActionLatencyMs: Long = 0L,
  val logs: List<AFreeLogEntry> = emptyList(),
  // Profil, Thèmes & Personnalisation
  val profile: BotProfile = BotProfile(),
  val customization: CustomizationSettings = CustomizationSettings(),
  // Contrôle distant Admin (Maintenance, Ban, Notifications)
  val remoteAllowed: Boolean = true,
  val maintenanceActive: Boolean = false,
  val maintenanceMessage: String = "",
  val remoteBlockMessage: String = "",
  val notifications: List<AdminNotificationItem> = emptyList(),
  val unreadNotifications: Int = 0,
  // Sécurité renforcée
  val security: SecurityStatus = SecurityStatus(),
) {
  val speedProfile: SpeedProfile
    get() = if (useCustomTimings) customTimings.toSpeedProfile(speedPercent)
    else SpeedProfile.fromPercent(speedPercent)
}
