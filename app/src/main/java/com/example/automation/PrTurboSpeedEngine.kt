package com.example.automation

import kotlin.math.roundToLong
import kotlin.random.Random

/**
 * Réglages manuels exacts en millisecondes (0 ms -> +∞, aucune limite arbitraire haute).
 */
data class CustomTimingsMs(
  val domScanIntervalMs: Long = 350L,
  val domClickDelayMs: Long = 180L,
  val igLoadWaitMs: Long = 900L,
  val igPollIntervalMs: Long = 220L,
  val igVerifyDelayMs: Long = 650L,
  val igTimeoutMs: Long = 15_000L,
  val returnToBrowserDelayMs: Long = 1_200L,
  val preVerifyDelayMs: Long = 1_500L,
  val reverifyDelayMs: Long = 4_000L,
  val cycleBreakDurationMs: Long = 30L * 60_000L,
  val hourlyCapCooldownMs: Long = 60_000L,
  val followStickyDwellMs: Long = 1_300L,
  val followConfirmGapMs: Long = 450L,
) {
  fun toPrTurboTimings(
    speedPercent: Int,
    humanJitterEnabled: Boolean,
    maxTasksPerHour: Int,
  ): PrTurboTimings = PrTurboTimings(
    speedPercent = speedPercent,
    modeLabel = "Manuel ms",
    domScanIntervalMs = domScanIntervalMs.coerceAtLeast(0L),
    domClickDelayMs = domClickDelayMs.coerceAtLeast(0L),
    igLoadWaitMs = igLoadWaitMs.coerceAtLeast(0L),
    igPollIntervalMs = igPollIntervalMs.coerceAtLeast(0L),
    igVerifyDelayMs = igVerifyDelayMs.coerceAtLeast(0L),
    igTimeoutMs = igTimeoutMs.coerceAtLeast(0L),
    returnToBrowserDelayMs = returnToBrowserDelayMs.coerceAtLeast(0L),
    jitterPercent = if (humanJitterEnabled) 5 else 0,
    maxTasksPerHour = maxTasksPerHour.coerceIn(
      PrTurboSpeedEngine.MIN_HOURLY_CAP,
      PrTurboSpeedEngine.MAX_HOURLY_CAP,
    ),
  )

  companion object {
    fun zeroWaitsPreset(keepTimeoutMs: Long = 15_000L): CustomTimingsMs = CustomTimingsMs(
      domScanIntervalMs = 0L,
      domClickDelayMs = 0L,
      igLoadWaitMs = 0L,
      igPollIntervalMs = 0L,
      igVerifyDelayMs = 0L,
      igTimeoutMs = keepTimeoutMs.coerceAtLeast(0L),
      returnToBrowserDelayMs = 0L,
      preVerifyDelayMs = 0L,
      reverifyDelayMs = 0L,
      cycleBreakDurationMs = 0L,
      hourlyCapCooldownMs = 0L,
      followStickyDwellMs = 0L,
      followConfirmGapMs = 0L,
    )
  }
}

data class PrTurboTimings(
  val speedPercent: Int,
  val modeLabel: String,
  val domScanIntervalMs: Long,
  val domClickDelayMs: Long,
  val igLoadWaitMs: Long,
  val igPollIntervalMs: Long,
  val igVerifyDelayMs: Long,
  val igTimeoutMs: Long,
  val returnToBrowserDelayMs: Long,
  val jitterPercent: Int,
  val maxTasksPerHour: Int,
) {
  fun toCustomTimings(
    preVerifyDelayMs: Long = returnToBrowserDelayMs,
    reverifyDelayMs: Long = 4_000L,
    cycleBreakDurationMs: Long = 30L * 60_000L,
    hourlyCapCooldownMs: Long = 60_000L,
    followStickyDwellMs: Long = 1_300L,
    followConfirmGapMs: Long = 450L,
  ): CustomTimingsMs = CustomTimingsMs(
    domScanIntervalMs = domScanIntervalMs,
    domClickDelayMs = domClickDelayMs,
    igLoadWaitMs = igLoadWaitMs,
    igPollIntervalMs = igPollIntervalMs,
    igVerifyDelayMs = igVerifyDelayMs,
    igTimeoutMs = igTimeoutMs,
    returnToBrowserDelayMs = returnToBrowserDelayMs,
    preVerifyDelayMs = preVerifyDelayMs.coerceAtLeast(0L),
    reverifyDelayMs = reverifyDelayMs.coerceAtLeast(0L),
    cycleBreakDurationMs = cycleBreakDurationMs.coerceAtLeast(0L),
    hourlyCapCooldownMs = hourlyCapCooldownMs.coerceAtLeast(0L),
    followStickyDwellMs = followStickyDwellMs.coerceAtLeast(0L),
    followConfirmGapMs = followConfirmGapMs.coerceAtLeast(0L),
  )
}

/**
 * Pure-Kotlin speed curve scaling PR-Turbo smoothly from 5% (Ultra-doux) to 300% (Hyper x3),
 * plus optional manual millisecond overrides (0 -> +∞) and turbo recognition boost.
 */
object PrTurboSpeedEngine {
  const val MIN_SPEED_PERCENT = 5
  const val MAX_SPEED_PERCENT = 300
  const val DEFAULT_SPEED_PERCENT = 100

  const val MIN_HOURLY_CAP = 20
  const val MAX_HOURLY_CAP = 600
  const val DEFAULT_HOURLY_CAP = 240

  const val MIN_CYCLE_MAX_TASKS = 10
  const val MAX_CYCLE_MAX_TASKS = 300
  const val DEFAULT_CYCLE_MAX_TASKS = 50

  const val MIN_CYCLE_BREAK_MINUTES = 1
  const val MAX_CYCLE_BREAK_MINUTES = 120
  const val DEFAULT_CYCLE_BREAK_MINUTES = 30

  const val MIN_PRE_VERIFY_DELAY_SEC = 1
  const val MAX_PRE_VERIFY_DELAY_SEC = 10
  const val DEFAULT_PRE_VERIFY_DELAY_SEC = 3

  const val MIN_REVERIFY_DELAY_SEC = 2
  const val MAX_REVERIFY_DELAY_SEC = 15
  const val DEFAULT_REVERIFY_DELAY_SEC = 6

  const val MIN_IG_TIMEOUT_SEC = 8
  const val MAX_IG_TIMEOUT_SEC = 45
  const val DEFAULT_IG_TIMEOUT_SEC = 18

  fun computeTimings(
    speedPercent: Int,
    humanJitterEnabled: Boolean = true,
    customHourlyCap: Int = DEFAULT_HOURLY_CAP,
    customIgTimeoutSec: Int? = null,
    customPreVerifyDelaySec: Int? = null,
    fastRecognitionEnabled: Boolean = false,
  ): PrTurboTimings {
    val p = speedPercent.coerceIn(MIN_SPEED_PERCENT, MAX_SPEED_PERCENT)
    val t = ((p - MIN_SPEED_PERCENT).toFloat() / (MAX_SPEED_PERCENT - MIN_SPEED_PERCENT).toFloat()).coerceIn(0f, 1f)

    val modeLabel = when {
      p < 25 -> "Ultra-doux"
      p < 60 -> "Très lent"
      p < 90 -> "Prudent"
      p < 130 -> "Humain"
      p < 175 -> "Rapide"
      p < 225 -> "B1 Turbo"
      p < 270 -> "Ultra x2.5"
      else -> "Hyper x3"
    }

    val jitterPct =
      if (!humanJitterEnabled) 0
      else lerp(22L, 6L, t).toInt()

    val igTimeoutMs =
      if (customIgTimeoutSec != null) customIgTimeoutSec.coerceIn(MIN_IG_TIMEOUT_SEC, MAX_IG_TIMEOUT_SEC) * 1_000L
      else lerp(28_000L, 12_000L, t).coerceAtLeast(10_000L)

    val returnDelayMs =
      if (customPreVerifyDelaySec != null) {
        customPreVerifyDelaySec.coerceIn(MIN_PRE_VERIFY_DELAY_SEC, MAX_PRE_VERIFY_DELAY_SEC) * 1_000L
      } else {
        lerp(4_500L, 1_500L, t).coerceAtLeast(1_200L)
      }

    // Reconnaissance accélérée : raccourcit les intervalles de scan/poll tout en conservant la vérification stricte.
    val scanBoost = if (fastRecognitionEnabled) 0.58 else 1.0
    val pollBoost = if (fastRecognitionEnabled) 0.55 else 1.0

    val domScanMs = (lerp(2_400L, 180L, t) * scanBoost).roundToLong().coerceAtLeast(if (fastRecognitionEnabled) 85L else 160L)
    val domClickMs = (lerp(1_300L, 110L, t) * scanBoost).roundToLong().coerceAtLeast(if (fastRecognitionEnabled) 55L else 100L)
    val igLoadMs = (lerp(3_600L, 650L, t) * if (fastRecognitionEnabled) 0.72 else 1.0).roundToLong().coerceAtLeast(if (fastRecognitionEnabled) 320L else 600L)
    val igPollMs = (lerp(1_250L, 260L, t) * pollBoost).roundToLong().coerceAtLeast(if (fastRecognitionEnabled) 110L else 240L)
    val igVerifyMs = (lerp(2_200L, 550L, t) * if (fastRecognitionEnabled) 0.70 else 1.0).roundToLong().coerceAtLeast(if (fastRecognitionEnabled) 280L else 500L)

    return PrTurboTimings(
      speedPercent = p,
      modeLabel = if (fastRecognitionEnabled) "$modeLabel ⚡" else modeLabel,
      domScanIntervalMs = domScanMs,
      domClickDelayMs = domClickMs,
      igLoadWaitMs = igLoadMs,
      igPollIntervalMs = igPollMs,
      igVerifyDelayMs = igVerifyMs,
      igTimeoutMs = igTimeoutMs,
      returnToBrowserDelayMs = returnDelayMs,
      jitterPercent = jitterPct,
      maxTasksPerHour = customHourlyCap.coerceIn(MIN_HOURLY_CAP, MAX_HOURLY_CAP),
    )
  }

  fun parseNonNegativeMsOrNull(raw: String): Long? {
    val clean = raw.trim().replace(" ", "")
    if (clean.isEmpty()) return null
    val value = clean.toLongOrNull() ?: return null
    return if (value >= 0L) value else null
  }

  fun applyJitter(baseMs: Long, jitterPercent: Int, random: Random = Random.Default): Long {
    if (baseMs <= 0L || jitterPercent <= 0) return baseMs.coerceAtLeast(0L)
    val delta = ((baseMs * jitterPercent) / 100L).coerceAtLeast(1L)
    val offset = random.nextLong(-delta, delta + 1L)
    return (baseMs + offset).coerceAtLeast((baseMs * 0.7f).roundToLong())
  }

  private fun lerp(start: Long, end: Long, f: Float): Long =
    (start + (end - start) * f.coerceIn(0f, 1f)).roundToLong()
}
