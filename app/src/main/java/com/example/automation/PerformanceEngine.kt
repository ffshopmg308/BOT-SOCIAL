package com.example.automation

import android.app.ActivityManager
import android.content.Context
import android.os.Build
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
  val ocrMetric: SystemPowerMetric,
  val roundTripMetric: SystemPowerMetric,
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

  val estimatedClickReactionMs: Long
    get() =
      if (stepTransitionDelayMs == 0L && loopFloorDelayMs <= 10L) {
        loopFloorDelayMs.coerceAtLeast(4L)
      } else {
        stepTransitionDelayMs + loopFloorDelayMs
      }
}

object PerformanceEngine {

  const val MIN_POWER_PERCENT = 10
  const val STANDARD_MAX_POWER_PERCENT = 100
  const val MAX_POWER_PERCENT = 150
  const val DEFAULT_POWER_PERCENT = 75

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
    // Normalized 0f (at 10%) -> 1f (at 100%), plus Overdrive ratio 0f -> 1f (100% -> 150%)
    val baseP = p.coerceAtMost(STANDARD_MAX_POWER_PERCENT)
    val t =
      (baseP - MIN_POWER_PERCENT).toFloat() /
        (STANDARD_MAX_POWER_PERCENT - MIN_POWER_PERCENT).toFloat()
    val overdriveRatio =
      ((p - STANDARD_MAX_POWER_PERCENT).coerceAtLeast(0)).toFloat() /
        (MAX_POWER_PERCENT - STANDARD_MAX_POWER_PERCENT).toFloat()

    val baseModeLabel =
      when {
        p >= 135 -> "Overdrive Max (+${p - 100}%)"
        p > 100 -> "Overdrive (+${p - 100}%)"
        p >= 90 -> "Instantané (~7 ms)"
        p >= 70 -> "Turbo"
        p >= 45 -> "Équilibré"
        else -> "Éco Batterie"
      }
    val modeLabel = if (fastDetectionBoost) "$baseModeLabel • +20%" else baseModeLabel

    val fastCurve = t * t
    val boostFactor = if (fastDetectionBoost) 0.80f else 1.0f

    val baseLoopFloor = lerpLong(150L, 7L, t)
    val loopFloorDelayMs =
      if (overdriveRatio > 0f) lerpLong(baseLoopFloor, 4L, overdriveRatio) else baseLoopFloor

    val baseStepPoll = lerpLong(680L, 68L, t)
    val overdriveStepPoll =
      if (overdriveRatio > 0f) lerpLong(baseStepPoll, 38L, overdriveRatio) else baseStepPoll
    val stepPollIntervalMs =
      (overdriveStepPoll * boostFactor).roundToLong().coerceAtLeast(if (overdriveRatio > 0f) 30L else 52L)

    val baseDebounce = lerpLong(1_020L, 310L, t)
    val overdriveDebounce =
      if (overdriveRatio > 0f) lerpLong(baseDebounce, 180L, overdriveRatio) else baseDebounce
    val sameActionDebounceMs =
      (overdriveDebounce * boostFactor).roundToLong().coerceAtLeast(if (overdriveRatio > 0f) 145L else 240L)

    val baseTransition =
      if (p >= 95) 0L
      else lerpLong(560L, 12L, fastCurve)
    val stepTransitionDelayMs =
      if (baseTransition == 0L) 0L else (baseTransition * boostFactor).roundToLong().coerceAtLeast(0L)

    val baseOcrThrottle = lerpLong(980L, 175L, t)
    val overdriveOcrThrottle =
      if (overdriveRatio > 0f) lerpLong(baseOcrThrottle, 100L, overdriveRatio) else baseOcrThrottle
    val ocrThrottleMs =
      (overdriveOcrThrottle * boostFactor).roundToLong().coerceAtLeast(if (overdriveRatio > 0f) 80L else 140L)

    val baseTapDuration = lerpLong(60L, 12L, t)
    val tapGestureDurationMs =
      if (overdriveRatio > 0f) lerpLong(baseTapDuration, 7L, overdriveRatio) else baseTapDuration

    val baseRecentsPoll = lerpLong(320L, 65L, t)
    val overdriveRecentsPoll =
      if (overdriveRatio > 0f) lerpLong(baseRecentsPoll, 38L, overdriveRatio) else baseRecentsPoll
    val recentsPollMs =
      (overdriveRecentsPoll * boostFactor).roundToLong().coerceAtLeast(if (overdriveRatio > 0f) 30L else 50L)

    val baseReturnSettlement = lerpLong(390L, 90L, t)
    val overdriveReturnSettlement =
      if (overdriveRatio > 0f) lerpLong(baseReturnSettlement, 50L, overdriveRatio) else baseReturnSettlement
    val returnSettlementMs =
      (overdriveReturnSettlement * boostFactor).roundToLong().coerceAtLeast(if (overdriveRatio > 0f) 40L else 70L)

    val basePostVerifyFollow = lerpLong(155L, 20L, t)
    val overdrivePostVerifyFollow =
      if (overdriveRatio > 0f) lerpLong(basePostVerifyFollow, 10L, overdriveRatio) else basePostVerifyFollow
    val postVerifyFollowDelayMs =
      (overdrivePostVerifyFollow * boostFactor).roundToLong().coerceAtLeast(if (overdriveRatio > 0f) 8L else 16L)

    val baseHumanJitter = lerpLong(330L, 18L, t)
    val humanJitterMaxMs =
      if (overdriveRatio > 0f) lerpLong(baseHumanJitter, 6L, overdriveRatio) else baseHumanJitter

    val pixelScanStridePx = if (p >= 70 || fastDetectionBoost) 2 else 3

    val standardMaxWorkers = (cpuCores / 2).coerceIn(2, 4)
    val overdriveMaxWorkers = ((cpuCores / 2) + 2).coerceIn(2, 6)
    val workerThreads =
      when {
        p > 100 -> lerpLong(standardMaxWorkers.toLong(), overdriveMaxWorkers.toLong(), overdriveRatio).toInt()
        p >= 85 -> standardMaxWorkers
        p >= 55 -> maxOf(2, standardMaxWorkers - 1)
        else -> 1
      }.coerceIn(1, cpuCores.coerceAtLeast(1).coerceAtMost(6))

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

  /**
   * Evaluates device capacity across the 3 key execution axes:
   * 1) OCR & visual detection, 2) Navigation round-trips (va-et-vient), 3) Actions & steps (démarches),
   * and computes the safest maximum power recommendation (100%..150%).
   */
  fun analyzeSystemPower(
    state: AutomationState,
    measureBenchmark: Boolean = false,
  ): SystemPowerAnalysis {
    val benchMicros =
      if (measureBenchmark) {
        measureThreadAndTreeBenchmarkMicros()
      } else {
        // Synthetic lightweight estimate based on core/RAM when rendered without blocking
        ((1200.0 / state.cpuCores.coerceAtLeast(2)) + if (state.isLowRamDevice) 350.0 else 120.0).roundToLong()
      }

    // 1. OCR & Reconnaissance Visuelle
    var ocrScore = 35
    if (state.isOcrSupportedOnDevice) ocrScore += 28
    if (state.canTakeScreenshotCapability) ocrScore += 14
    if (state.effectiveOcrEnabled) ocrScore += 8
    if (state.cpuCores >= 6) ocrScore += 9 else if (state.cpuCores >= 4) ocrScore += 5
    if (state.totalRamGb >= 5.5 || (!state.isLowRamDevice && state.totalRamGb <= 0.0)) ocrScore += 6
    val clampedOcrScore = ocrScore.coerceIn(20, 100)
    val ocrDetail =
      if (state.isOcrSupportedOnDevice) {
        val stateTag = if (state.effectiveOcrEnabled) "ML Kit + Couleur actif" else "OCR désactivé (activable)"
        "API ${state.androidSdkInt} • $stateTag • Stride ${state.performanceProfile.pixelScanStridePx}px"
      } else {
        "Android ${state.androidRelease} (<11) • Arbre d'accessibilité rapide"
      }

    // 2. Va-et-vient (Navigation Navigateur ↔ Instagram)
    var roundTripScore = 44
    if (state.canPerformGestures) roundTripScore += 20
    if (state.isOverlayPermissionGranted) roundTripScore += 14
    if (state.isBatteryOptimizationIgnored) roundTripScore += 12
    if (state.isInstagramLiteInstalled) roundTripScore += 6
    if (state.cpuCores >= 6) roundTripScore += 4
    val clampedRoundTrip = roundTripScore.coerceIn(25, 100)
    val navShort =
      if (state.navigationReturnMode == NavigationReturnMode.THREE_BUTTON_RECENTS) "Récents (▢)"
      else "Retour (◁)"
    val igModeShort =
      if (state.isInstagramLiteInstalled && state.useInstagramLiteIfAvailable) "IG Lite"
      else "Web / IG"
    val roundTripDetail =
      "$navShort • $igModeShort • Settling ${state.performanceProfile.returnSettlementMs} ms"

    // 3. Démarches & Gestes (Service Accessibilité + CPU/RAM + Dispatch)
    var workflowScore = 36
    if (state.isAccessibilityEnabled && state.isServiceConnected) workflowScore += 18
    if (state.canRetrieveWindowContent) workflowScore += 14
    if (state.canPerformGestures) workflowScore += 12
    if (state.cpuCores >= 8) workflowScore += 12 else if (state.cpuCores >= 4) workflowScore += 7
    if (!state.isLowRamDevice) workflowScore += 8
    val clampedWorkflow = workflowScore.coerceIn(25, 100)
    val workflowDetail =
      "${state.cpuCores} CPU (${state.performanceProfile.workerThreads}T) • Cycle ${state.performanceProfile.loopFloorDelayMs} ms • Vérif directe"

    val overall = ((clampedOcrScore + clampedRoundTrip + clampedWorkflow) / 3f).roundToInt().coerceIn(25, 100)

    val recommendedMaxPower =
      when {
        state.isLowRamDevice || state.cpuCores <= 2 -> 110
        !state.isBatteryOptimizationIgnored && state.cpuCores < 6 -> 125
        state.cpuCores >= 6 && !state.isLowRamDevice && (state.totalRamGb == 0.0 || state.totalRamGb >= 3.5) -> 150
        state.cpuCores >= 4 -> 135
        else -> 120
      }.coerceIn(STANDARD_MAX_POWER_PERCENT, MAX_POWER_PERCENT)

    val bottleneck =
      when {
        !state.isAccessibilityEnabled || !state.isServiceConnected ->
          "Activez l'accessibilité Turbautom pour exploiter l'Overdrive."
        !state.isBatteryOptimizationIgnored ->
          "Désactivez l'optimisation batterie pour éviter les ralentissements lors des va-et-vient."
        state.isOcrSupportedOnDevice && !state.effectiveOcrEnabled ->
          "Activez la reconnaissance OCR + Couleur pour accélérer la détection sur Instagram."
        recommendedMaxPower >= 150 ->
          "Matériel optimal : vous pouvez pousser jusqu'à 150% Overdrive (vérification directe TurboAbonnés)."
        else ->
          "Profil recommandé : ${recommendedMaxPower}% pour un équilibre optimal vitesse/stabilité."
      }

    val headline =
      when {
        overall >= 88 -> "Capacité Maximale — Overdrive $recommendedMaxPower% prêt"
        overall >= 70 -> "Bonne capacité — Overdrive $recommendedMaxPower% recommandé"
        else -> "Capacité modérée — Overdrive $recommendedMaxPower% conseillé"
      }

    return SystemPowerAnalysis(
      overallScorePercent = overall,
      recommendedMaxPowerPercent = recommendedMaxPower,
      ocrMetric =
        SystemPowerMetric(
          id = "ocr",
          title = "Reconnaissance OCR & Visuelle",
          scorePercent = clampedOcrScore,
          statusLabel = if (clampedOcrScore >= 80) "Rapide" else if (clampedOcrScore >= 60) "Bon" else "Limité",
          detail = ocrDetail,
        ),
      roundTripMetric =
        SystemPowerMetric(
          id = "roundtrip",
          title = "Va-et-vient Navigateur ↔ IG",
          scorePercent = clampedRoundTrip,
          statusLabel = if (clampedRoundTrip >= 80) "Fluide" else if (clampedRoundTrip >= 60) "Correct" else "Freiné",
          detail = roundTripDetail,
        ),
      workflowMetric =
        SystemPowerMetric(
          id = "workflow",
          title = "Démarches, Gestes & Vérif",
          scorePercent = clampedWorkflow,
          statusLabel = if (clampedWorkflow >= 80) "Optimal" else if (clampedWorkflow >= 60) "Stable" else "Modéré",
          detail = workflowDetail,
        ),
      dispatchBenchmarkMicros = benchMicros,
      summaryHeadline = headline,
      bottleneckTip = bottleneck,
    )
  }

  private fun measureThreadAndTreeBenchmarkMicros(): Long {
    val startNs = System.nanoTime()
    var checksum = 0L
    val sb = StringBuilder(64)
    for (i in 0 until 250) {
      sb.setLength(0)
      sb.append("abonnement instagram ").append(i)
      checksum += sb.length
    }
    if (checksum < 0L) return 1L
    val elapsedMicros = ((System.nanoTime() - startNs) / 1_000L).coerceAtLeast(50L)
    return elapsedMicros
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
    val count = profile.workerThreads.coerceIn(1, 6)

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
          "turbautom-worker-${threadCounter.getAndIncrement()}",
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
