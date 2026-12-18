package com.example

import com.example.automation.AutomationState
import com.example.automation.PerformanceEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PerformanceEngineTest {

  @Test
  fun `power 100 unlocks instant transitions and urgent worker priority`() {
    val profile = PerformanceEngine.computeProfile(rawPowerPercent = 100, cpuCores = 8)

    assertEquals(100, profile.powerPercent)
    assertEquals(0L, profile.stepTransitionDelayMs)
    assertEquals(10L, profile.loopFloorDelayMs)
    assertEquals(2, profile.pixelScanStridePx)
    assertEquals(4, profile.workerThreads)
    assertTrue(profile.useUrgentThreadPriority)
  }

  @Test
  fun `higher power strictly decreases poll, ocr, and tap latencies compared to eco`() {
    val eco = PerformanceEngine.computeProfile(rawPowerPercent = 25, cpuCores = 8)
    val balanced = PerformanceEngine.computeProfile(rawPowerPercent = 55, cpuCores = 8)
    val turbo = PerformanceEngine.computeProfile(rawPowerPercent = 90, cpuCores = 8)

    assertTrue(eco.stepPollIntervalMs > balanced.stepPollIntervalMs)
    assertTrue(balanced.stepPollIntervalMs > turbo.stepPollIntervalMs)

    assertTrue(eco.ocrThrottleMs > balanced.ocrThrottleMs)
    assertTrue(balanced.ocrThrottleMs > turbo.ocrThrottleMs)

    assertTrue(eco.tapGestureDurationMs > balanced.tapGestureDurationMs)
    assertTrue(balanced.tapGestureDurationMs > turbo.tapGestureDurationMs)

    assertFalse(eco.useUrgentThreadPriority)
    assertTrue(turbo.useUrgentThreadPriority)
  }

  @Test
  fun `clamps out-of-range power levels safely and respects core count`() {
    val low = PerformanceEngine.computeProfile(rawPowerPercent = -20, cpuCores = 2)
    val high = PerformanceEngine.computeProfile(rawPowerPercent = 250, cpuCores = 2)

    assertEquals(PerformanceEngine.MIN_POWER_PERCENT, low.powerPercent)
    assertEquals(PerformanceEngine.MAX_POWER_PERCENT, high.powerPercent)
    assertTrue(high.workerThreads <= 2)
  }

  @Test
  fun `fastDetectionBoost speeds up polling, ocr, debounce, and return settlement by ~20 percent`() {
    val normal = PerformanceEngine.computeProfile(rawPowerPercent = 70, cpuCores = 8, fastDetectionBoost = false)
    val boosted = PerformanceEngine.computeProfile(rawPowerPercent = 70, cpuCores = 8, fastDetectionBoost = true)

    assertTrue(boosted.fastDetectionBoost)
    assertTrue(boosted.stepPollIntervalMs < normal.stepPollIntervalMs)
    assertTrue(boosted.ocrThrottleMs < normal.ocrThrottleMs)
    assertTrue(boosted.sameActionDebounceMs < normal.sameActionDebounceMs)
    assertTrue(boosted.returnSettlementMs < normal.returnSettlementMs)
    assertEquals(2, boosted.pixelScanStridePx)
    assertTrue(boosted.useUrgentThreadPriority)
    assertTrue(boosted.modeLabel.contains("+20%"))
  }

  @Test
  fun `overdrive 150 percent surpasses 100 percent speed safely and boosts threads`() {
    val standard100 = PerformanceEngine.computeProfile(rawPowerPercent = 100, cpuCores = 8, fastDetectionBoost = true)
    val overdrive150 = PerformanceEngine.computeProfile(rawPowerPercent = 150, cpuCores = 8, fastDetectionBoost = true)

    assertFalse(standard100.isOverdrive)
    assertTrue(overdrive150.isOverdrive)
    assertEquals(150, overdrive150.powerPercent)
    assertTrue(overdrive150.stepPollIntervalMs < standard100.stepPollIntervalMs)
    assertTrue(overdrive150.ocrThrottleMs < standard100.ocrThrottleMs)
    assertTrue(overdrive150.returnSettlementMs < standard100.returnSettlementMs)
    assertTrue(overdrive150.loopFloorDelayMs < standard100.loopFloorDelayMs)
    assertTrue(overdrive150.workerThreads >= standard100.workerThreads)
    assertTrue(overdrive150.modeLabel.contains("Overdrive"))
  }

  @Test
  fun `system power analyzer scores vision, scroll, and workflow metrics for AFree`() {
    val highSpecState =
      AutomationState(
        isAccessibilityEnabled = true,
        isServiceConnected = true,
        isAFreeInstalled = true,
        canRetrieveWindowContent = true,
        canPerformGestures = true,
        canTakeScreenshotCapability = true,
        isOverlayPermissionGranted = true,
        isBatteryOptimizationIgnored = true,
        isOcrSupportedOnDevice = true,
        ocrEnabled = true,
        cpuCores = 8,
        totalRamGb = 8.0,
        isLowRamDevice = false,
      )
    val lowSpecState =
      AutomationState(
        isAccessibilityEnabled = true,
        isServiceConnected = false,
        isAFreeInstalled = false,
        isOverlayPermissionGranted = false,
        isBatteryOptimizationIgnored = false,
        isOcrSupportedOnDevice = false,
        canTakeScreenshotCapability = false,
        canPerformGestures = false,
        cpuCores = 2,
        totalRamGb = 1.5,
        isLowRamDevice = true,
      )

    val highAnalysis = PerformanceEngine.analyzeSystemPower(highSpecState, measureBenchmark = true)
    val lowAnalysis = PerformanceEngine.analyzeSystemPower(lowSpecState, measureBenchmark = false)

    assertTrue(highAnalysis.recommendedMaxPowerPercent >= 140)
    assertTrue(highAnalysis.overallScorePercent > lowAnalysis.overallScorePercent)
    assertTrue(highAnalysis.visionMetric.scorePercent > lowAnalysis.visionMetric.scorePercent)
    assertTrue(highAnalysis.scrollMetric.scorePercent > lowAnalysis.scrollMetric.scorePercent)
    assertTrue(highAnalysis.workflowMetric.scorePercent > lowAnalysis.workflowMetric.scorePercent)
    assertTrue(lowAnalysis.recommendedMaxPowerPercent <= 100)
  }
}
