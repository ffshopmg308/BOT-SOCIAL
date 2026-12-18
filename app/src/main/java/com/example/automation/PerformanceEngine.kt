package com.example.automation

import android.app.ActivityManager
import android.content.Context
import android.os.Process
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher

data class DeviceHardwareProfile(
  val cpuCores: Int,
  val totalRamGb: Double,
  val isLowRamDevice: Boolean,
)

data class SystemPowerMetric(
  val id: String,
  val title: String,
  val scorePercent: Int,
  val statusLabel: String,
  val detail: String,
)

data class SystemPowerAnalysis(
  val overallScorePercent: Int,
  val recommendedMaxPowerPercent: Int,
  val visionMetric: SystemPowerMetric,
  val scrollMetric: SystemPowerMetric,
  val workflowMetric: SystemPowerMetric,
  val dispatchBenchmarkMicros: Long,
  val summaryHeadline: String,
  val bottleneckTip: String?,
  val analyzedAtMs: Long = System.currentTimeMillis(),
)

data class PerformanceProfile(
  val powerPercent: Int,
  val modeLabel: String,
  val loopFloorDelayMs: Long,
  val stepPollIntervalMs: Long,
  val sameActionDebounceMs: Long,
  val stepTransitionDelayMs: Long,
  val ocrThrottleMs: Long,
  val tapGestureDurationMs: Long,
  val recentsPollMs: Long,
  val returnSettlementMs: Long,
  val postVerifyFollowDelayMs: Long,
  val humanJitterMaxMs: Long,
  val pixelScanStridePx: Int,
  val workerThreads: Int,
  val useUrgentThreadPriority: Boolean,
  val fastDetectionBoost: Boolean = false,
) {
  val isOverdrive: Boolean
    get() = powerPercent > PerformanceEngine.STANDARD_MAX_POWER_PERCENT
}

object PerformanceEngine {
  const val MIN_POWER_PERCENT = 10
  const val STANDARD_MAX_POWER_PERCENT = 100
  const val MAX_POWER_PERCENT = 200
  const val DEFAULT_POWER_PERCENT = 115

  fun detectDeviceHardware(context: Context): DeviceHardwareProfile {
    val cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    val memInfo = ActivityManager.MemoryInfo()
    val hasMem = runCatching { am?.getMemoryInfo(memInfo) }.isSuccess
    val totalRamGb =
      if (hasMem && memInfo.totalMem > 0L) {
        memInfo.totalMem / (1024.0 * 1024.0 * 1024.0)
      } else {
        0.0
      }
    val lowRam = if (hasMem) memInfo.lowMemory else false
    return DeviceHardwareProfile(
      cpuCores = cpuCores,
      totalRamGb = totalRamGb,
      isLowRamDevice = lowRam,
    )
  }

  fun computeProfile(
    rawPowerPercent: Int,
    cpuCores: Int = Runtime.getRuntime().availableProcessors().coerceAtLeast(1),
    fastDetectionBoost: Boolean = false,
  ): PerformanceProfile {
    val p = rawPowerPercent.coerceIn(MIN_POWER_PERCENT, MAX_POWER_PERCENT)
    val baseP = p.coerceAtMost(STANDARD_MAX_POWER_PERCENT)
    val t =
      (baseP - MIN_POWER_PERCENT).toFloat() /
        (STANDARD_MAX_POWER_PERCENT - MIN_POWER_PERCENT).toFloat()
    val overdriveRatio =
      ((p - STANDARD_MAX_POWER_PERCENT).coerceAtLeast(0)).toFloat() /
        (MAX_POWER_PERCENT - STANDARD_MAX_POWER_PERCENT).toFloat()

    val baseModeLabel =
      when {
        p >= 175 -> "Ultra x2 (+${p - 100}%)"
        p >= 135 -> "Overdrive (+${p - 100}%)"
        p > 100 -> "Turbo (+${p - 100}%)"
        p >= 85 -> "Rapide"
        p >= 55 -> "Équilibré"
        else -> "Éco Batterie"
      }
    val modeLabel = if (fastDetectionBoost) "$baseModeLabel • +20%" else baseModeLabel

    val fastCurve = t * t
    val boostFactor = if (fastDetectionBoost) 0.80f else 1.0f

    val baseLoopFloor = lerpLong(110L, 8L, t)
    val loopFloorDelayMs =
      if (overdriveRatio > 0f) lerpLong(baseLoopFloor, 2L, overdriveRatio) else baseLoopFloor

    val stepPollIntervalMs =
      ((if (overdriveRatio > 0f) lerpLong(38L, 12L, overdriveRatio) else lerpLong(420L, 38L, t)) * boostFactor)
        .roundToLong().coerceAtLeast(if (overdriveRatio > 0f) 9L else 28L)

    val sameActionDebounceMs =
      ((if (overdriveRatio > 0f) lerpLong(140L, 65L, overdriveRatio) else lerpLong(580L, 140L, t)) * boostFactor)
        .roundToLong().coerceAtLeast(if (overdriveRatio > 0f) 52L else 112L)

    val stepTransitionDelayMs =
      if (p >= 95) 0L else (lerpLong(320L, 10L, fastCurve) * boostFactor).roundToLong().coerceAtLeast(0L)

    val ocrThrottleMs =
      ((if (overdriveRatio > 0f) lerpLong(110L, 42L, overdriveRatio) else lerpLong(680L, 110L, t)) * boostFactor)
        .roundToLong().coerceAtLeast(32L)

    val tapGestureDurationMs =
      if (overdriveRatio > 0f) lerpLong(20L, 10L, overdriveRatio) else lerpLong(46L, 20L, t)

    val recentsPollMs =
      ((if (overdriveRatio > 0f) lerpLong(32L, 14L, overdriveRatio) else lerpLong(210L, 32L, t)) * boostFactor)
        .roundToLong().coerceAtLeast(12L)

    val returnSettlementMs =
      ((if (overdriveRatio > 0f) lerpLong(48L, 20L, overdriveRatio) else lerpLong(240L, 48L, t)) * boostFactor)
        .roundToLong().coerceAtLeast(16L)

    val postVerifyFollowDelayMs =
      ((if (overdriveRatio > 0f) lerpLong(16L, 4L, overdriveRatio) else lerpLong(95L, 16L, t)) * boostFactor)
        .roundToLong().coerceAtLeast(3L)

    val humanJitterMaxMs =
      if (overdriveRatio > 0f) lerpLong(22L, 4L, overdriveRatio) else lerpLong(160L, 22L, t)

    val pixelScanStridePx = if (p >= 60 || fastDetectionBoost) 2 else 3
    val standardMaxWorkers = (cpuCores / 2).coerceIn(2, 4)
    val overdriveMaxWorkers = ((cpuCores * 3) / 4).coerceIn(3, 8)
    val workerThreads =
      when {
        p > 100 -> lerpLong(standardMaxWorkers.toLong(), overdriveMaxWorkers.toLong(), overdriveRatio).toInt()
        p >= 85 -> standardMaxWorkers
        p >= 55 -> maxOf(2, standardMaxWorkers - 1)
        else -> 1
      }.coerceIn(1, cpuCores.coerceAtLeast(1).coerceAtMost(8))

    return PerformanceProfile(
      powerPercent = p,
      modeLabel = modeLabel,
      loopFloorDelayMs = loopFloorDelayMs,
      stepPollIntervalMs = stepPollIntervalMs,
      sameActionDebounceMs = sameActionDebounceMs,
      stepTransitionDelayMs = stepTransitionDelayMs,
      ocrThrottleMs = ocrThrottleMs,
      tapGestureDurationMs = tapGestureDurationMs,
      recentsPollMs = recentsPollMs,
      returnSettlementMs = returnSettlementMs,
      postVerifyFollowDelayMs = postVerifyFollowDelayMs,
      humanJitterMaxMs = humanJitterMaxMs,
      pixelScanStridePx = pixelScanStridePx,
      workerThreads = workerThreads,
      useUrgentThreadPriority = p >= 80 || fastDetectionBoost,
      fastDetectionBoost = fastDetectionBoost,
    )
  }

  fun analyzeSystemPower(
    state: AutomationState,
    measureBenchmark: Boolean = false,
  ): SystemPowerAnalysis {
    val benchMicros =
      if (measureBenchmark) {
        val startNs = System.nanoTime()
        var checksum = 0L
        for (i in 0 until 250) {
          checksum += if (AFreeLikeEngine.isOrangePixel(0xFFFF7A00.toInt())) i else 0
        }
        if (checksum < 0L) 1L else ((System.nanoTime() - startNs) / 1_000L).coerceAtLeast(40L)
      } else {
        ((1000.0 / state.cpuCores.coerceAtLeast(2)) + if (state.isLowRamDevice) 280.0 else 100.0).roundToLong()
      }

    var visionScore = 38
    if (state.isOcrSupportedOnDevice) visionScore += 24
    if (state.canTakeScreenshotCapability) visionScore += 20
    if (state.effectiveOcrEnabled) visionScore += 8
    if (state.cpuCores >= 6) visionScore += 6 else if (state.cpuCores >= 4) visionScore += 4
    if (!state.isLowRamDevice) visionScore += 4
    val clampedVision = visionScore.coerceIn(20, 100)

    var scrollScore = 44
    if (state.canPerformGestures) scrollScore += 24
    if (state.isOverlayPermissionGranted) scrollScore += 14
    if (state.isBatteryOptimizationIgnored) scrollScore += 12
    if (state.cpuCores >= 6) scrollScore += 6
    val clampedScroll = scrollScore.coerceIn(25, 100)

    var workflowScore = 36
    if (state.isAccessibilityEnabled && state.isServiceConnected) workflowScore += 22
    if (state.isAFreeInstalled) workflowScore += 14
    if (state.canRetrieveWindowContent) workflowScore += 10
    if (state.cpuCores >= 8) workflowScore += 10 else if (state.cpuCores >= 4) workflowScore += 6
    if (!state.isLowRamDevice) workflowScore += 8
    val clampedWorkflow = workflowScore.coerceIn(25, 100)

    val overall = ((clampedVision + clampedScroll + clampedWorkflow) / 3f).roundToInt().coerceIn(25, 100)
    val recommendedMaxPower =
      when {
        state.isLowRamDevice || state.cpuCores <= 2 -> 125
        !state.isBatteryOptimizationIgnored && state.cpuCores < 6 -> 150
        state.cpuCores >= 6 && !state.isLowRamDevice && (state.totalRamGb == 0.0 || state.totalRamGb >= 3.5) -> 185
        state.cpuCores >= 4 -> 160
        else -> 140
      }.coerceIn(STANDARD_MAX_POWER_PERCENT, MAX_POWER_PERCENT)

    val timings = state.afreeTimings
    val bottleneck =
      when {
        !state.isAccessibilityEnabled || !state.isServiceConnected ->
          "Activez l'accessibilité A-Easy-Bot pour piloter AFree Shorts."
        !state.isBatteryOptimizationIgnored ->
          "Désactivez l'optimisation batterie pour garder la fenêtre flottante active."
        !state.canTakeScreenshotCapability ->
          "La capture écran d'accessibilité est requise pour détecter le cœur orange."
        else ->
          "Réglage conseillé : ${recommendedMaxPower}% pour enchaîner likes et scrolls sans rater de vidéo."
      }

    val headline =
      when {
        overall >= 88 -> "Optimal — AFree Auto-Like prêt jusqu'à $recommendedMaxPower%"
        overall >= 70 -> "Fluide — Puissance conseillée $recommendedMaxPower%"
        else -> "Modéré — Restez vers $recommendedMaxPower% pour plus de fiabilité"
      }

    return SystemPowerAnalysis(
      overallScorePercent = overall,
      recommendedMaxPowerPercent = recommendedMaxPower,
      visionMetric =
        SystemPowerMetric(
          id = "vision",
          title = "Détection cœur orange",
          scorePercent = clampedVision,
          statusLabel = if (clampedVision >= 80) "Rapide" else if (clampedVision >= 60) "Bon" else "Limité",
          detail = "Vérif ${timings.postLikeVerifyDelayMs} ms • OCR ${if (state.effectiveOcrEnabled) "actif" else "off"}",
        ),
      scrollMetric =
        SystemPowerMetric(
          id = "scroll",
          title = "Fluidité du scroll Shorts",
          scorePercent = clampedScroll,
          statusLabel = if (clampedScroll >= 80) "Fluide" else if (clampedScroll >= 60) "Correct" else "Freiné",
          detail = "Geste ${timings.swipeDurationMs} ms • Pause vidéo ${timings.postScrollSettleMs} ms",
        ),
      workflowMetric =
        SystemPowerMetric(
          id = "workflow",
          title = "Service & Anti-doublon",
          scorePercent = clampedWorkflow,
          statusLabel = if (clampedWorkflow >= 80) "Optimal" else if (clampedWorkflow >= 60) "Stable" else "Modéré",
          detail = "${state.cpuCores} CPU • ${state.knownLikedMemorySize} vidéos mémorisées",
        ),
      dispatchBenchmarkMicros = benchMicros,
      summaryHeadline = headline,
      bottleneckTip = bottleneck,
    )
  }

  private fun lerpLong(start: Long, end: Long, fraction: Float): Long {
    val f = fraction.coerceIn(0f, 1f)
    return (start + (end - start) * f).roundToLong().coerceAtLeast(minOf(start, end))
  }
}

object PowerDispatcherManager {
  private var activeThreads: Int = -1
  private var activeUrgent: Boolean = false
  private var executor: ExecutorService? = null
  private var cachedDispatcher: CoroutineDispatcher? = null

  @Synchronized
  fun dispatcherFor(profile: PerformanceProfile): CoroutineDispatcher {
    if (
      cachedDispatcher != null &&
        activeThreads == profile.workerThreads &&
        activeUrgent == profile.useUrgentThreadPriority
    ) {
      return cachedDispatcher!!
    }

    val previous = executor
    val threadCounter = AtomicInteger(1)
    val urgent = profile.useUrgentThreadPriority
    val count = profile.workerThreads.coerceIn(1, 8)

    val newExecutor =
      Executors.newFixedThreadPool(count) { runnable ->
        Thread(
          {
            runCatching {
              Process.setThreadPriority(
                if (urgent) Process.THREAD_PRIORITY_URGENT_DISPLAY
                else Process.THREAD_PRIORITY_MORE_FAVORABLE,
              )
            }
            runnable.run()
          },
          "aeasybot-worker-${threadCounter.getAndIncrement()}",
        ).apply {
          isDaemon = true
          priority = if (urgent) Thread.MAX_PRIORITY else (Thread.NORM_PRIORITY + 1)
        }
      }

    val nextDispatcher = newExecutor.asCoroutineDispatcher()
    executor = newExecutor
    cachedDispatcher = nextDispatcher
    activeThreads = count
    activeUrgent = urgent
    runCatching { previous?.shutdown() }
    return nextDispatcher
  }

  @Synchronized
  fun shutdown() {
    runCatching { executor?.shutdownNow() }
    executor = null
    cachedDispatcher = null
    activeThreads = -1
  }
}
