package com.example.automation

import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.random.Random

enum class AntiDetectionLevel(
  val label: String,
  val shortLabel: String,
  val description: String,
) {
  OFF("Désactivé", "Off", "Aucun ralentissement ni variation supplémentaire"),
  LIGHT("Léger", "Léger", "Variations discrètes pour garder une vitesse élevée"),
  BALANCED("Équilibré", "Équilibré", "Recommandé : gestes courbés, pauses et rythme humain"),
  STEALTH("Furtif", "Furtif", "Discrétion maximale, pauses fréquentes et plafond strict"),
}

data class AntiDetectionConfig(
  val enabled: Boolean = true,
  val level: AntiDetectionLevel = AntiDetectionLevel.BALANCED,
  val organicGestures: Boolean = true,
  val naturalWatchTime: Boolean = true,
  val randomSkipEnabled: Boolean = true,
  val autoRestBreaks: Boolean = true,
  val hourlyLikeCapEnabled: Boolean = true,
  val maxLikesPerHour: Int = 120,
) {
  val effectiveLevel: AntiDetectionLevel
    get() = if (enabled) level else AntiDetectionLevel.OFF
}

data class TapPlan(
  val dxPx: Int,
  val dyPx: Int,
  val durationMs: Long,
)

data class CurvedSwipePlan(
  val startX: Float,
  val startY: Float,
  val controlX: Float,
  val controlY: Float,
  val endX: Float,
  val endY: Float,
  val durationMs: Long,
)

data class RestBreakPlan(
  val durationMs: Long,
  val reason: String,
  val nextThresholdLikes: Int,
)

data class HourlyCapStatus(
  val likesInWindow: Int,
  val maxLikesPerHour: Int,
  val isCapReached: Boolean,
  val waitMsUntilSlotFrees: Long,
)

data class StealthScore(
  val scorePercent: Int,
  val label: String,
)

/**
 * Pure-Kotlin humanization and rate-limiting engine for AFree Shorts automation.
 * Produces organic touch distributions, curved Bézier swipes, variable reading times,
 * occasional natural skips, periodic rest breaks, and rolling hourly rate limits.
 */
object AntiDetectionEngine {
  const val ONE_HOUR_MS = 60L * 60L * 1000L
  const val MIN_HOURLY_CAP = 30
  const val MAX_HOURLY_CAP = 400

  fun defaultMaxLikesForLevel(level: AntiDetectionLevel): Int =
    when (level) {
      AntiDetectionLevel.OFF -> 0
      AntiDetectionLevel.LIGHT -> 220
      AntiDetectionLevel.BALANCED -> 120
      AntiDetectionLevel.STEALTH -> 70
    }

  fun presetConfig(level: AntiDetectionLevel): AntiDetectionConfig =
    when (level) {
      AntiDetectionLevel.OFF ->
        AntiDetectionConfig(
          enabled = false,
          level = AntiDetectionLevel.OFF,
          organicGestures = false,
          naturalWatchTime = false,
          randomSkipEnabled = false,
          autoRestBreaks = false,
          hourlyLikeCapEnabled = false,
          maxLikesPerHour = 180,
        )
      AntiDetectionLevel.LIGHT ->
        AntiDetectionConfig(
          enabled = true,
          level = AntiDetectionLevel.LIGHT,
          organicGestures = true,
          naturalWatchTime = true,
          randomSkipEnabled = false,
          autoRestBreaks = true,
          hourlyLikeCapEnabled = true,
          maxLikesPerHour = 220,
        )
      AntiDetectionLevel.BALANCED ->
        AntiDetectionConfig(
          enabled = true,
          level = AntiDetectionLevel.BALANCED,
          organicGestures = true,
          naturalWatchTime = true,
          randomSkipEnabled = true,
          autoRestBreaks = true,
          hourlyLikeCapEnabled = true,
          maxLikesPerHour = 120,
        )
      AntiDetectionLevel.STEALTH ->
        AntiDetectionConfig(
          enabled = true,
          level = AntiDetectionLevel.STEALTH,
          organicGestures = true,
          naturalWatchTime = true,
          randomSkipEnabled = true,
          autoRestBreaks = true,
          hourlyLikeCapEnabled = true,
          maxLikesPerHour = 70,
        )
    }

  /**
   * Generates a bell-shaped value in [-1f, 1f] peaked near 0 (Irwin-Hall average of 3 samples),
   * mimicking natural human finger inaccuracy better than uniform random noise.
   */
  fun nextCenteredFactor(random: Random = Random.Default): Float {
    val sum = (random.nextFloat() * 2f - 1f) +
      (random.nextFloat() * 2f - 1f) +
      (random.nextFloat() * 2f - 1f)
    return (sum / 3f).coerceIn(-1f, 1f)
  }

  fun computeTapPlan(
    buttonRadiusPx: Int,
    baseDurationMs: Long,
    config: AntiDetectionConfig,
    random: Random = Random.Default,
  ): TapPlan {
    val lvl = config.effectiveLevel
    if (lvl == AntiDetectionLevel.OFF || !config.organicGestures) {
      return TapPlan(dxPx = 0, dyPx = 0, durationMs = baseDurationMs.coerceIn(22L, 85L))
    }

    val spreadRatio =
      when (lvl) {
        AntiDetectionLevel.LIGHT -> 0.24f
        AntiDetectionLevel.BALANCED -> 0.36f
        AntiDetectionLevel.STEALTH -> 0.44f
        AntiDetectionLevel.OFF -> 0f
      }
    val maxOffset = (buttonRadiusPx.coerceAtLeast(16) * spreadRatio).roundToInt().coerceAtLeast(4)
    val dx = (nextCenteredFactor(random) * maxOffset).roundToInt()
    val dy = (nextCenteredFactor(random) * maxOffset).roundToInt()

    // Realistic finger press durations typically fall around 45–115 ms
    val (durMin, durMax) =
      when (lvl) {
        AntiDetectionLevel.LIGHT -> 38L to 72L
        AntiDetectionLevel.BALANCED -> 48L to 96L
        AntiDetectionLevel.STEALTH -> 58L to 122L
        AntiDetectionLevel.OFF -> baseDurationMs to baseDurationMs
      }
    val dur = random.nextLong(durMin, durMax + 1L)
    return TapPlan(dxPx = dx, dyPx = dy, durationMs = dur.coerceIn(22L, 140L))
  }

  fun computeCurvedSwipe(
    screenW: Int,
    screenH: Int,
    baseDurationMs: Long,
    config: AntiDetectionConfig,
    random: Random = Random.Default,
  ): CurvedSwipePlan {
    val baseStartX = screenW * AFreeLikeEngine.SWIPE_X_RATIO
    val baseStartY = screenH * AFreeLikeEngine.SWIPE_START_Y_RATIO
    val baseEndY = screenH * AFreeLikeEngine.SWIPE_END_Y_RATIO
    val lvl = config.effectiveLevel

    if (lvl == AntiDetectionLevel.OFF || !config.organicGestures) {
      return CurvedSwipePlan(
        startX = baseStartX,
        startY = baseStartY,
        controlX = baseStartX,
        controlY = (baseStartY + baseEndY) * 0.5f,
        endX = baseStartX,
        endY = baseEndY,
        durationMs = baseDurationMs.coerceIn(150L, 650L),
      )
    }

    val xSpread =
      when (lvl) {
        AntiDetectionLevel.LIGHT -> screenW * 0.04f
        AntiDetectionLevel.BALANCED -> screenW * 0.075f
        AntiDetectionLevel.STEALTH -> screenW * 0.11f
        AntiDetectionLevel.OFF -> 0f
      }
    val yJitter =
      when (lvl) {
        AntiDetectionLevel.LIGHT -> screenH * 0.025f
        AntiDetectionLevel.BALANCED -> screenH * 0.045f
        AntiDetectionLevel.STEALTH -> screenH * 0.06f
        AntiDetectionLevel.OFF -> 0f
      }
    val arcSpread =
      when (lvl) {
        AntiDetectionLevel.LIGHT -> screenW * 0.03f
        AntiDetectionLevel.BALANCED -> screenW * 0.06f
        AntiDetectionLevel.STEALTH -> screenW * 0.09f
        AntiDetectionLevel.OFF -> 0f
      }
    val durationMult =
      when (lvl) {
        AntiDetectionLevel.LIGHT -> 0.92f + random.nextFloat() * 0.25f
        AntiDetectionLevel.BALANCED -> 0.95f + random.nextFloat() * 0.45f
        AntiDetectionLevel.STEALTH -> 1.05f + random.nextFloat() * 0.65f
        AntiDetectionLevel.OFF -> 1f
      }

    // Slight thumb-side bias (most people swipe slightly left/right depending on dominant hand)
    val startX = (baseStartX + nextCenteredFactor(random) * xSpread).coerceIn(screenW * 0.20f, screenW * 0.78f)
    val endX = (startX + nextCenteredFactor(random) * (xSpread * 0.75f)).coerceIn(screenW * 0.18f, screenW * 0.80f)
    val startY = (baseStartY + nextCenteredFactor(random) * yJitter).coerceIn(screenH * 0.62f, screenH * 0.83f)
    val endY = (baseEndY + nextCenteredFactor(random) * yJitter).coerceIn(screenH * 0.15f, screenH * 0.36f)

    // Quadratic Bézier control point bends smoothly to mimic natural thumb arc
    val midX = (startX + endX) * 0.5f
    val arcOffset = nextCenteredFactor(random) * arcSpread
    val controlX = (midX + arcOffset).coerceIn(screenW * 0.12f, screenW * 0.85f)
    val controlY = ((startY + endY) * 0.5f) + nextCenteredFactor(random) * (screenH * 0.04f)
    val dur = (baseDurationMs * durationMult).roundToLong().coerceIn(155L, 760L)

    return CurvedSwipePlan(
      startX = startX,
      startY = startY,
      controlX = controlX,
      controlY = controlY,
      endX = endX,
      endY = endY,
      durationMs = dur,
    )
  }

  /**
   * Computes a natural watch pause before acting on a video.
   * Occasionally adds an extra pause (~12-18% of videos) to simulate actually watching a Short.
   */
  fun computeWatchDelayMs(
    baseSettleMs: Long,
    config: AntiDetectionConfig,
    random: Random = Random.Default,
  ): Long {
    val lvl = config.effectiveLevel
    if (lvl == AntiDetectionLevel.OFF || !config.naturalWatchTime) {
      return baseSettleMs.coerceAtLeast(250L)
    }
    val (extraMin, extraMax, lingerChance, lingerMax) =
      when (lvl) {
        AntiDetectionLevel.LIGHT -> Quad(180L, 620L, 0.08f, 1_400L)
        AntiDetectionLevel.BALANCED -> Quad(450L, 1_450L, 0.15f, 3_100L)
        AntiDetectionLevel.STEALTH -> Quad(950L, 2_700L, 0.22f, 5_400L)
        AntiDetectionLevel.OFF -> Quad(0L, 0L, 0f, 0L)
      }
    var delay = baseSettleMs + random.nextLong(extraMin, extraMax + 1L)
    if (random.nextFloat() < lingerChance) {
      delay += random.nextLong(extraMax / 2L, lingerMax + 1L)
    }
    return delay.coerceAtLeast(300L)
  }

  fun computePreLikePauseMs(
    config: AntiDetectionConfig,
    random: Random = Random.Default,
  ): Long {
    val lvl = config.effectiveLevel
    if (lvl == AntiDetectionLevel.OFF || !config.naturalWatchTime) return 0L
    return when (lvl) {
      AntiDetectionLevel.LIGHT -> random.nextLong(90L, 280L)
      AntiDetectionLevel.BALANCED -> random.nextLong(190L, 580L)
      AntiDetectionLevel.STEALTH -> random.nextLong(380L, 1_100L)
      AntiDetectionLevel.OFF -> 0L
    }
  }

  fun skipProbability(config: AntiDetectionConfig): Float {
    val lvl = config.effectiveLevel
    if (lvl == AntiDetectionLevel.OFF || !config.randomSkipEnabled) return 0f
    return when (lvl) {
      AntiDetectionLevel.LIGHT -> 0.04f
      AntiDetectionLevel.BALANCED -> 0.10f
      AntiDetectionLevel.STEALTH -> 0.18f
      AntiDetectionLevel.OFF -> 0f
    }
  }

  fun shouldSkipVideoNaturally(
    config: AntiDetectionConfig,
    random: Random = Random.Default,
  ): Boolean {
    val p = skipProbability(config)
    return p > 0f && random.nextFloat() < p
  }

  fun nextBreakThreshold(
    config: AntiDetectionConfig,
    random: Random = Random.Default,
  ): Int =
    when (config.effectiveLevel) {
      AntiDetectionLevel.OFF -> Int.MAX_VALUE
      AntiDetectionLevel.LIGHT -> random.nextInt(26, 42)
      AntiDetectionLevel.BALANCED -> random.nextInt(15, 28)
      AntiDetectionLevel.STEALTH -> random.nextInt(8, 17)
    }

  fun computeRestBreakIfNeeded(
    likesSinceLastBreak: Int,
    nextThresholdLikes: Int,
    config: AntiDetectionConfig,
    random: Random = Random.Default,
  ): RestBreakPlan? {
    val lvl = config.effectiveLevel
    if (lvl == AntiDetectionLevel.OFF || !config.autoRestBreaks) return null
    if (likesSinceLastBreak < nextThresholdLikes) return null

    val (minSec, maxSec) =
      when (lvl) {
        AntiDetectionLevel.LIGHT -> 6 to 14
        AntiDetectionLevel.BALANCED -> 14 to 34
        AntiDetectionLevel.STEALTH -> 28 to 68
        AntiDetectionLevel.OFF -> 0 to 0
      }
    val sec = random.nextInt(minSec, maxSec + 1)
    return RestBreakPlan(
      durationMs = sec * 1_000L,
      reason = "Pause naturelle après $likesSinceLastBreak likes (${sec}s)",
      nextThresholdLikes = nextBreakThreshold(config, random),
    )
  }

  fun pruneHourlyWindow(
    timestamps: List<Long>,
    nowMs: Long,
  ): List<Long> = timestamps.filter { it in (nowMs - ONE_HOUR_MS + 1L)..nowMs }.sorted()

  fun checkHourlyCap(
    timestamps: List<Long>,
    nowMs: Long,
    config: AntiDetectionConfig,
  ): HourlyCapStatus {
    val active = pruneHourlyWindow(timestamps, nowMs)
    val maxCap = config.maxLikesPerHour.coerceIn(MIN_HOURLY_CAP, MAX_HOURLY_CAP)
    if (!config.enabled || !config.hourlyLikeCapEnabled || config.level == AntiDetectionLevel.OFF) {
      return HourlyCapStatus(
        likesInWindow = active.size,
        maxLikesPerHour = maxCap,
        isCapReached = false,
        waitMsUntilSlotFrees = 0L,
      )
    }
    if (active.size < maxCap) {
      return HourlyCapStatus(
        likesInWindow = active.size,
        maxLikesPerHour = maxCap,
        isCapReached = false,
        waitMsUntilSlotFrees = 0L,
      )
    }
    val oldest = active.first()
    val waitMs = ((oldest + ONE_HOUR_MS) - nowMs).coerceAtLeast(1_000L)
    return HourlyCapStatus(
      likesInWindow = active.size,
      maxLikesPerHour = maxCap,
      isCapReached = true,
      waitMsUntilSlotFrees = waitMs,
    )
  }

  fun computeStealthScore(config: AntiDetectionConfig): StealthScore {
    if (!config.enabled || config.level == AntiDetectionLevel.OFF) {
      return StealthScore(0, "Désactivé")
    }
    var score =
      when (config.level) {
        AntiDetectionLevel.LIGHT -> 18
        AntiDetectionLevel.BALANCED -> 30
        AntiDetectionLevel.STEALTH -> 38
        AntiDetectionLevel.OFF -> 0
      }
    if (config.organicGestures) score += 16
    if (config.naturalWatchTime) score += 16
    if (config.randomSkipEnabled) score += 10
    if (config.autoRestBreaks) score += 10
    if (config.hourlyLikeCapEnabled) {
      score +=
        when {
          config.maxLikesPerHour <= 90 -> 10
          config.maxLikesPerHour <= 150 -> 8
          config.maxLikesPerHour <= 240 -> 5
          else -> 2
        }
    }
    val clamped = score.coerceIn(0, 100)
    val label =
      when {
        clamped >= 85 -> "Furtif"
        clamped >= 65 -> "Protégé"
        clamped >= 40 -> "Modéré"
        else -> "Faible"
      }
    return StealthScore(clamped, label)
  }

  private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
}
