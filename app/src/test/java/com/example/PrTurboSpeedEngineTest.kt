package com.example

import com.example.automation.PrTurboSpeedEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class PrTurboSpeedEngineTest {

  @Test
  fun `scales timings monotonically from 40 to 300 percent`() {
    val slow = PrTurboSpeedEngine.computeTimings(40, humanJitterEnabled = true, customHourlyCap = 120)
    val mid = PrTurboSpeedEngine.computeTimings(160, humanJitterEnabled = true, customHourlyCap = 240)
    val hyper = PrTurboSpeedEngine.computeTimings(300, humanJitterEnabled = true, customHourlyCap = 500)

    assertEquals("Prudent", slow.modeLabel)
    assertEquals("B1 Turbo", mid.modeLabel)
    assertEquals("Hyper x3", hyper.modeLabel)
    assertTrue(slow.domScanIntervalMs > mid.domScanIntervalMs)
    assertTrue(mid.domScanIntervalMs > hyper.domScanIntervalMs)
    assertTrue(slow.igLoadWaitMs > hyper.igLoadWaitMs)
    assertTrue(slow.igTimeoutMs > hyper.igTimeoutMs)
    assertTrue(slow.jitterPercent >= hyper.jitterPercent)
    assertTrue(hyper.domScanIntervalMs <= 80L)
    assertEquals(50, PrTurboSpeedEngine.DEFAULT_CYCLE_MAX_TASKS)
    assertEquals(30, PrTurboSpeedEngine.DEFAULT_CYCLE_BREAK_MINUTES)
    assertEquals(200, PrTurboSpeedEngine.DEFAULT_SPEED_PERCENT)
    assertEquals(12_000L, PrTurboSpeedEngine.computeTimings(200, customIgTimeoutSec = 12).igTimeoutMs)
  }

  @Test
  fun `clamps out-of-range speed and hourly cap values`() {
    val low = PrTurboSpeedEngine.computeTimings(1, humanJitterEnabled = false, customHourlyCap = 5)
    assertEquals(PrTurboSpeedEngine.MIN_SPEED_PERCENT, low.speedPercent)
    assertEquals(0, low.jitterPercent)
    assertEquals(PrTurboSpeedEngine.MIN_HOURLY_CAP, low.maxTasksPerHour)

    val high = PrTurboSpeedEngine.computeTimings(999, humanJitterEnabled = true, customHourlyCap = 9999)
    assertEquals(PrTurboSpeedEngine.MAX_SPEED_PERCENT, high.speedPercent)
    assertEquals(PrTurboSpeedEngine.MAX_HOURLY_CAP, high.maxTasksPerHour)
  }

  @Test
  fun `applyJitter stays within safe positive bounds`() {
    val rng = Random(42)
    repeat(50) {
      val result = PrTurboSpeedEngine.applyJitter(1000L, 20, rng)
      assertTrue("Jitter result out of bounds: $result", result in 700L..1200L)
    }
    assertEquals(500L, PrTurboSpeedEngine.applyJitter(500L, 0, rng))
  }
}
