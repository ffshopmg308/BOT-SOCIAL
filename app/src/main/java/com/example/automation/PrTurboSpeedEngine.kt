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
 * Pure-Kotlin speed curve scaling PR-Turbo smoothly from 40% (Prudent) to 200% (Ultra x2).
 */
object PrTurboSpeedEngine {
  const val MIN_SPEED_PERCENT = 40
  const val MAX_SPEED_PERCENT = 200
  const val DEFAULT_SPEED_PERCENT = 120

  const val MIN_HOURLY_CAP = 20
  const val MAX_HOURLY_CAP = 500
  const val DEFAULT_HOURLY_CAP = 180

  fun computeTimings(
    speedPercent: Int,
    humanJitterEnabled: Boolean = true,
    customHourlyCap: Int = DEFAULT_HOURLY_CAP,
  ): PrTurboTimings {
    val p = speedPercent.coerceIn(MIN_SPEED_PERCENT, MAX_SPEED_PERCENT)
    val t = ((p - MIN_SPEED_PERCENT).toFloat() / (MAX_SPEED_PERCENT - MIN_SPEED_PERCENT).toFloat()).coerceIn(0f, 1f)

    val modeLabel =
      when {
        p < 70 -> "Prudent"
        p < 105 -> "Humain"
        p < 140 -> "Rapide"
        p < 180 -> "Turbo"
        else -> "Ultra x2"
      }

    val jitterPct =
      if (!humanJitterEnabled) 0
      else lerp(28L, 8L, t).toInt()

    return PrTurboTimings(
      speedPercent = p,
      modeLabel = modeLabel,
      domScanIntervalMs = lerp(950L, 190L, t).coerceAtLeast(160L),
      domClickDelayMs = lerp(650L, 95L, t).coerceAtLeast(70L),
      igLoadWaitMs = lerp(1_850L, 580L, t).coerceAtLeast(480L),
      igPollIntervalMs = lerp(380L, 110L, t).coerceAtLeast(90L),
      igVerifyDelayMs = lerp(900L, 280L, t).coerceAtLeast(220L),
      igTimeoutMs = lerp(18_000L, 7_500L, t).coerceAtLeast(6_500L),
      returnToBrowserDelayMs = lerp(520L, 120L, t).coerceAtLeast(90L),
      jitterPercent = jitterPct,
      maxTasksPerHour = customHourlyCap.coerceIn(MIN_HOURLY_CAP, MAX_HOURLY_CAP),
    )
  }

  fun applyJitter(baseMs: Long, jitterPercent: Int, random: Random = Random.Default): Long {
    if (baseMs <= 0L || jitterPercent <= 0) return baseMs.coerceAtLeast(0L)
    val delta = ((baseMs * jitterPercent) / 100L).coerceAtLeast(1L)
    val offset = random.nextLong(-delta, delta + 1L)
    return (baseMs + offset).coerceAtLeast((baseMs * 0.65f).roundToLong())
  }

  private fun lerp(start: Long, end: Long, f: Float): Long =
    (start + (end - start) * f.coerceIn(0f, 1f)).roundToLong()
}
