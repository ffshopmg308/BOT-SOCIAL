package com.example.automation

import kotlin.math.roundToLong
import kotlin.random.Random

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
)

/**
 * Pure-Kotlin speed curve scaling PR-Turbo smoothly from 5% (Ultra-doux) to 300% (Hyper x3).
 * Calibrated to stay calm enough for Instagram Web mutations and avoid PR Social "un peu trop vite".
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

    return PrTurboTimings(
      speedPercent = p,
      modeLabel = modeLabel,
      domScanIntervalMs = lerp(2_400L, 180L, t).coerceAtLeast(160L),
      domClickDelayMs = lerp(1_300L, 110L, t).coerceAtLeast(100L),
      igLoadWaitMs = lerp(3_600L, 650L, t).coerceAtLeast(600L),
      igPollIntervalMs = lerp(1_250L, 260L, t).coerceAtLeast(240L),
      igVerifyDelayMs = lerp(2_200L, 550L, t).coerceAtLeast(500L),
      igTimeoutMs = igTimeoutMs,
      returnToBrowserDelayMs = returnDelayMs,
      jitterPercent = jitterPct,
      maxTasksPerHour = customHourlyCap.coerceIn(MIN_HOURLY_CAP, MAX_HOURLY_CAP),
    )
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
