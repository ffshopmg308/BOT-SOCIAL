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
 * Pure-Kotlin speed curve scaling PR-Turbo smoothly from 40% (Prudent) to 300% (Hyper x3) —
 * noticeably faster than legacy PR BOT and Turbautom while keeping anti-bot jitter optional.
 */
object PrTurboSpeedEngine {
  const val MIN_SPEED_PERCENT = 40
  const val MAX_SPEED_PERCENT = 300
  const val DEFAULT_SPEED_PERCENT = 200

  const val MIN_HOURLY_CAP = 20
  const val MAX_HOURLY_CAP = 600
  const val DEFAULT_HOURLY_CAP = 240

  const val MIN_CYCLE_MAX_TASKS = 10
  const val MAX_CYCLE_MAX_TASKS = 300
  const val DEFAULT_CYCLE_MAX_TASKS = 50

  const val MIN_CYCLE_BREAK_MINUTES = 1
  const val MAX_CYCLE_BREAK_MINUTES = 120
  const val DEFAULT_CYCLE_BREAK_MINUTES = 30

  const val MIN_REVERIFY_DELAY_SEC = 2
  const val MAX_REVERIFY_DELAY_SEC = 12
  const val DEFAULT_REVERIFY_DELAY_SEC = 5

  const val MIN_IG_TIMEOUT_SEC = 5
  const val MAX_IG_TIMEOUT_SEC = 25
  const val DEFAULT_IG_TIMEOUT_SEC = 10

  fun computeTimings(
    speedPercent: Int,
    humanJitterEnabled: Boolean = true,
    customHourlyCap: Int = DEFAULT_HOURLY_CAP,
    customIgTimeoutSec: Int? = null,
  ): PrTurboTimings {
    val p = speedPercent.coerceIn(MIN_SPEED_PERCENT, MAX_SPEED_PERCENT)
    val t = ((p - MIN_SPEED_PERCENT).toFloat() / (MAX_SPEED_PERCENT - MIN_SPEED_PERCENT).toFloat()).coerceIn(0f, 1f)

    val modeLabel = when {
      p < 75 -> "Prudent"
      p < 115 -> "Humain"
      p < 155 -> "Rapide"
      p < 215 -> "B1 Turbo"
      p < 265 -> "Ultra x2.5"
      else -> "Hyper x3"
    }

    val jitterPct =
      if (!humanJitterEnabled) 0
      else lerp(20L, 4L, t).toInt()

    val igTimeoutMs =
      if (customIgTimeoutSec != null) customIgTimeoutSec.coerceIn(MIN_IG_TIMEOUT_SEC, MAX_IG_TIMEOUT_SEC) * 1_000L
      else lerp(15_000L, 7_500L, t).coerceAtLeast(7_000L)

    return PrTurboTimings(
      speedPercent = p,
      modeLabel = modeLabel,
      domScanIntervalMs = lerp(540L, 65L, t).coerceAtLeast(60L),
      domClickDelayMs = lerp(300L, 35L, t).coerceAtLeast(35L),
      igLoadWaitMs = lerp(850L, 140L, t).coerceAtLeast(130L),
      igPollIntervalMs = lerp(180L, 45L, t).coerceAtLeast(45L),
      igVerifyDelayMs = lerp(480L, 100L, t).coerceAtLeast(95L),
      igTimeoutMs = igTimeoutMs,
      returnToBrowserDelayMs = lerp(240L, 50L, t).coerceAtLeast(45L),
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
