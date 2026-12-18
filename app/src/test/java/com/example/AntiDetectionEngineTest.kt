package com.example

import com.example.automation.AntiDetectionEngine
import com.example.automation.AntiDetectionLevel
import kotlin.math.abs
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AntiDetectionEngineTest {

  @Test
  fun presetsAndStealthScore_increaseMonotonicallyFromOffToStealth() {
    val off = AntiDetectionEngine.presetConfig(AntiDetectionLevel.OFF)
    val light = AntiDetectionEngine.presetConfig(AntiDetectionLevel.LIGHT)
    val balanced = AntiDetectionEngine.presetConfig(AntiDetectionLevel.BALANCED)
    val stealth = AntiDetectionEngine.presetConfig(AntiDetectionLevel.STEALTH)

    val sOff = AntiDetectionEngine.computeStealthScore(off)
    val sLight = AntiDetectionEngine.computeStealthScore(light)
    val sBalanced = AntiDetectionEngine.computeStealthScore(balanced)
    val sStealth = AntiDetectionEngine.computeStealthScore(stealth)

    assertEquals(0, sOff.scorePercent)
    assertTrue(sLight.scorePercent > sOff.scorePercent)
    assertTrue(sBalanced.scorePercent > sLight.scorePercent)
    assertTrue(sStealth.scorePercent > sBalanced.scorePercent)
    assertEquals("Furtif", sStealth.label)
  }

  @Test
  fun computeTapPlan_isZeroWhenOffAndBoundedInsideButtonWhenEnabled() {
    val off = AntiDetectionEngine.presetConfig(AntiDetectionLevel.OFF)
    val offPlan = AntiDetectionEngine.computeTapPlan(60, 28L, off, Random(42))
    assertEquals(0, offPlan.dxPx)
    assertEquals(0, offPlan.dyPx)

    val stealth = AntiDetectionEngine.presetConfig(AntiDetectionLevel.STEALTH)
    val rng = Random(123)
    var sawOffset = false
    repeat(30) {
      val plan = AntiDetectionEngine.computeTapPlan(60, 28L, stealth, rng)
      assertTrue(abs(plan.dxPx) <= 28)
      assertTrue(abs(plan.dyPx) <= 28)
      assertTrue(plan.durationMs in 50L..130L)
      if (plan.dxPx != 0 || plan.dyPx != 0) sawOffset = true
    }
    assertTrue(sawOffset)
  }

  @Test
  fun computeCurvedSwipe_generatesStraightPathWhenOffAndCurvedArcWhenOn() {
    val off = AntiDetectionEngine.presetConfig(AntiDetectionLevel.OFF)
    val straight = AntiDetectionEngine.computeCurvedSwipe(1080, 2400, 250L, off, Random(1))
    assertEquals(straight.startX, straight.endX, 0.001f)
    assertEquals(straight.startX, straight.controlX, 0.001f)

    val balanced = AntiDetectionEngine.presetConfig(AntiDetectionLevel.BALANCED)
    val rng = Random(99)
    var sawCurve = false
    repeat(20) {
      val swipe = AntiDetectionEngine.computeCurvedSwipe(1080, 2400, 250L, balanced, rng)
      assertTrue(swipe.startY > swipe.endY)
      assertTrue(swipe.startX in 180f..900f)
      assertTrue(swipe.endX in 180f..900f)
      assertTrue(swipe.durationMs in 95L..680L)
      val midX = (swipe.startX + swipe.endX) * 0.5f
      if (abs(swipe.controlX - midX) > 2f) sawCurve = true
    }
    assertTrue(sawCurve)
  }

  @Test
  fun watchDelaysAndNaturalSkips_respectLevelAndToggle() {
    val off = AntiDetectionEngine.presetConfig(AntiDetectionLevel.OFF)
    assertEquals(500L, AntiDetectionEngine.computeWatchDelayMs(500L, off, Random(7)))
    assertEquals(0L, AntiDetectionEngine.computePreLikePauseMs(off, Random(7)))
    assertEquals(0f, AntiDetectionEngine.skipProbability(off), 0.0001f)
    assertFalse(AntiDetectionEngine.shouldSkipVideoNaturally(off, Random(7)))

    val balanced = AntiDetectionEngine.presetConfig(AntiDetectionLevel.BALANCED)
    assertFalse(balanced.randomSkipEnabled)
    assertEquals(0f, AntiDetectionEngine.skipProbability(balanced), 0.0001f)
    assertTrue(AntiDetectionEngine.computeWatchDelayMs(500L, balanced, Random(7)) > 500L)
    assertTrue(AntiDetectionEngine.computePreLikePauseMs(balanced, Random(7)) >= 70L)

    val stealth = AntiDetectionEngine.presetConfig(AntiDetectionLevel.STEALTH)
    assertTrue(stealth.randomSkipEnabled)
    assertTrue(AntiDetectionEngine.skipProbability(stealth) > 0f)
  }

  @Test
  fun restBreaks_triggerOnlyWhenThresholdReached() {
    val balanced = AntiDetectionEngine.presetConfig(AntiDetectionLevel.BALANCED)
    assertNull(AntiDetectionEngine.computeRestBreakIfNeeded(5, 20, balanced, Random(1)))

    val plan = AntiDetectionEngine.computeRestBreakIfNeeded(20, 20, balanced, Random(1))
    assertNotNull(plan)
    assertTrue(plan!!.durationMs in 14_000L..34_000L)
    assertTrue(plan.nextThresholdLikes in 15..27)

    val off = AntiDetectionEngine.presetConfig(AntiDetectionLevel.OFF)
    assertNull(AntiDetectionEngine.computeRestBreakIfNeeded(500, 1, off, Random(1)))
  }

  @Test
  fun hourlyCap_prunesExpiredEntriesAndReportsAccurateWaitTime() {
    val now = 10_000_000L
    val cfg = AntiDetectionEngine.presetConfig(AntiDetectionLevel.BALANCED).copy(maxLikesPerHour = 30)
    val oldTs = now - AntiDetectionEngine.ONE_HOUR_MS - 5_000L
    val timestamps = listOf(oldTs) + List(30) { i -> now - (30 - i) * 60_000L }

    val status = AntiDetectionEngine.checkHourlyCap(timestamps, now, cfg)
    assertEquals(30, status.likesInWindow)
    assertTrue(status.isCapReached)
    // Oldest in-window timestamp is now - 30 min → wait should be ~30 min
    assertTrue(status.waitMsUntilSlotFrees in (29L * 60_000L)..(31L * 60_000L))

    val noCapCfg = cfg.copy(hourlyLikeCapEnabled = false)
    assertFalse(AntiDetectionEngine.checkHourlyCap(timestamps, now, noCapCfg).isCapReached)
  }
}
