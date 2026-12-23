package com.example

import com.example.automation.PrTurboSpeedEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class PrTurboSpeedEngineTest {

  @Test
  fun `scales timings monotonically from 5 to 300 percent`() {
    val ultraSlow = PrTurboSpeedEngine.computeTimings(5, humanJitterEnabled = true, customHourlyCap = 120)
    val slow40 = PrTurboSpeedEngine.computeTimings(40, humanJitterEnabled = true, customHourlyCap = 120)
    val mid = PrTurboSpeedEngine.computeTimings(100, humanJitterEnabled = true, customHourlyCap = 240)
    val b1 = PrTurboSpeedEngine.computeTimings(200, humanJitterEnabled = true, customHourlyCap = 240)
    val hyper = PrTurboSpeedEngine.computeTimings(300, humanJitterEnabled = true, customHourlyCap = 500)

    assertEquals("Ultra-doux", ultraSlow.modeLabel)
    assertEquals("Très lent", slow40.modeLabel)
    assertEquals("Humain", mid.modeLabel)
    assertEquals("B1 Turbo", b1.modeLabel)
    assertEquals("Hyper x3", hyper.modeLabel)
    assertTrue(ultraSlow.domScanIntervalMs > slow40.domScanIntervalMs)
    assertTrue(slow40.domScanIntervalMs > mid.domScanIntervalMs)
    assertTrue(mid.domScanIntervalMs > b1.domScanIntervalMs)
    assertTrue(b1.domScanIntervalMs > hyper.domScanIntervalMs)
    assertTrue(slow40.igLoadWaitMs >= 2_500L)
    assertTrue(ultraSlow.igLoadWaitMs > hyper.igLoadWaitMs)
    assertTrue(ultraSlow.igTimeoutMs > hyper.igTimeoutMs)
    assertTrue(ultraSlow.jitterPercent >= hyper.jitterPercent)
    assertEquals(5, PrTurboSpeedEngine.MIN_SPEED_PERCENT)
    assertEquals(50, PrTurboSpeedEngine.DEFAULT_CYCLE_MAX_TASKS)
    assertEquals(30, PrTurboSpeedEngine.DEFAULT_CYCLE_BREAK_MINUTES)
    assertEquals(100, PrTurboSpeedEngine.DEFAULT_SPEED_PERCENT)
    assertEquals(3, PrTurboSpeedEngine.DEFAULT_PRE_VERIFY_DELAY_SEC)
    assertEquals(12_000L, PrTurboSpeedEngine.computeTimings(200, customIgTimeoutSec = 12).igTimeoutMs)
    assertEquals(4_000L, PrTurboSpeedEngine.computeTimings(200, customPreVerifyDelaySec = 4).returnToBrowserDelayMs)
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
