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
  const val DEFAULT_SPEED_PERCENT = 160

  const val MIN_HOURLY_CAP = 20
  const val MAX_HOURLY_CAP = 600
  const val DEFAULT_HOURLY_CAP = 240

  fun computeTimings(
    speedPercent: Int,
    humanJitterEnabled: Boolean = true,
    customHourlyCap: Int = DEFAULT_HOURLY_CAP,
  ): PrTurboTimings {
    val p = speedPercent.coerceIn(MIN_SPEED_PERCENT, MAX_SPEED_PERCENT)
    val t = ((p - MIN_SPEED_PERCENT).toFloat() / (MAX_SPEED_PERCENT - MIN_SPEED_PERCENT).toFloat()).coerceIn(0f, 1f)

    val modeLabel = when {
      p < 75 -> "Prudent"
      p < 115 -> "Humain"
      p < 155 -> "Rapide"
      p < 210 -> "Turbo"
      p < 260 -> "Ultra x2"
      else -> "Hyper x3"
    }

    val jitterPct =
      if (!humanJitterEnabled) 0
      else lerp(22L, 5L, t).toInt()

    return PrTurboTimings(
      speedPercent = p,
      modeLabel = modeLabel,
      domScanIntervalMs = lerp(750L, 95L, t).coerceAtLeast(85L),
      domClickDelayMs = lerp(420L, 55L, t).coerceAtLeast(45L),
      igLoadWaitMs = lerp(1_200L, 220L, t).coerceAtLeast(180L),
      igPollIntervalMs = lerp(260L, 70L, t).coerceAtLeast(60L),
      igVerifyDelayMs = lerp(650L, 140L, t).coerceAtLeast(120L),
      igTimeoutMs = lerp(14_000L, 5_500L, t).coerceAtLeast(5_000L),
      returnToBrowserDelayMs = lerp(360L, 75L, t).coerceAtLeast(60L),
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
