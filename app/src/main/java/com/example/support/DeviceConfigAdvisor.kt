package com.example.support

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import com.example.automation.AutomationCoordinator
import com.example.automation.AutomationState
import com.example.automation.CustomTimingsMs
import com.example.automation.LogCategory
import com.example.automation.LogLevel
import com.example.automation.PrTurboSpeedEngine
import com.example.multiaccount.DeviceCapabilityProfile

data class DeviceSpecsTelemetry(
  val deviceBrandModel: String = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
  val androidRelease: String = Build.VERSION.RELEASE ?: "?",
  val androidSdkInt: Int = Build.VERSION.SDK_INT,
  val totalRamMb: Long = 4096L,
  val availRamMb: Long = 2048L,
  val isLowRamDevice: Boolean = false,
  val cpuCores: Int = Runtime.getRuntime().availableProcessors().coerceAtLeast(1),
  val primaryAbi: String = Build.SUPPORTED_ABIS.firstOrNull().orEmpty().ifBlank { "arm64-v8a" },
  val recommendedMaxSlots: Int = 3,
  val tierLabel: String = "Standard",
  val supportsProcessWebViewIsolation: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P,
  val batteryOptimizationIgnored: Boolean = false,
  val overlayPermissionGranted: Boolean = false,
) {
  fun toShortSummary(): String {
    val totalGb = String.format("%.1f Go", totalRamMb / 1024f)
    return "$deviceBrandModel • RAM $totalGb • $cpuCores cœurs • Android $androidRelease • Max $recommendedMaxSlots nav."
  }

  fun toPromptBlock(): String = buildString {
    appendLine("[CONFIGURATION MATÉRIELLE RÉELLE DE L'APPAREIL]")
    appendLine("- Modèle : $deviceBrandModel ($primaryAbi)")
    appendLine("- Android : $androidRelease (API $androidSdkInt) | Isolation WebView multi-process : $supportsProcessWebViewIsolation")
    appendLine("- RAM totale : $totalRamMb Mo | RAM libre : $availRamMb Mo | Appareil Low-RAM : $isLowRamDevice")
    appendLine("- CPU : $cpuCores cœurs | Profil capacité : $tierLabel | Max navigateurs N1-N4 supportés : $recommendedMaxSlots")
    appendLine("- Permissions fond : batterie non restreinte=$batteryOptimizationIgnored | HUD overlay=$overlayPermissionGranted")
  }

  companion object {
    fun collect(context: Context, state: AutomationState): DeviceSpecsTelemetry {
      val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
      val memInfo = ActivityManager.MemoryInfo()
      var totalMb = 4096L
      var availMb = 2048L
      var lowRam = false
      if (am != null) {
        am.getMemoryInfo(memInfo)
        totalMb = (memInfo.totalMem / (1024L * 1024L)).coerceAtLeast(1024L)
        availMb = (memInfo.availMem / (1024L * 1024L)).coerceAtLeast(128L)
        lowRam = am.isLowRamDevice
      }
      val profile = DeviceCapabilityProfile.detect(context)
      return DeviceSpecsTelemetry(
        totalRamMb = totalMb,
        availRamMb = availMb,
        isLowRamDevice = lowRam,
        cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1),
        recommendedMaxSlots = profile.recommendedMaxSlots,
        tierLabel = profile.tierLabel,
        supportsProcessWebViewIsolation = profile.supportsProcessWebViewIsolation,
        batteryOptimizationIgnored = state.isBatteryOptimizationIgnored,
        overlayPermissionGranted = state.isOverlayPermissionGranted,
      )
    }
  }
}

data class AiDeviceConfigPlan(
  val speedPercent: Int,
  val fastRecognitionEnabled: Boolean,
  val useCustomTimingsMs: Boolean,
  val customTimingsMs: CustomTimingsMs,
  val humanJitterEnabled: Boolean,
  val dataSaverEnabled: Boolean,
  val strictStayOnIg: Boolean,
  val visualColorCheckEnabled: Boolean,
  val cycleBreakEnabled: Boolean,
  val cycleMaxTasks: Int,
  val cycleBreakMinutes: Int,
  val maxTasksPerHour: Int,
  val recommendedMaxSlots: Int,
  val explanation: String,
  val deviceSummary: String,
  val modelTag: String,
  val applied: Boolean = false,
)

object DeviceConfigAdvisor {
  fun sanitizePlan(raw: AiDeviceConfigPlan): AiDeviceConfigPlan {
    val clampedSpeed = raw.speedPercent.coerceIn(
      PrTurboSpeedEngine.MIN_SPEED_PERCENT,
      PrTurboSpeedEngine.MAX_SPEED_PERCENT,
    )
    val clampedCycleMax = raw.cycleMaxTasks.coerceIn(
      PrTurboSpeedEngine.MIN_CYCLE_MAX_TASKS,
      PrTurboSpeedEngine.MAX_CYCLE_MAX_TASKS,
    )
    val clampedCycleBreak = raw.cycleBreakMinutes.coerceIn(
      PrTurboSpeedEngine.MIN_CYCLE_BREAK_MINUTES,
      PrTurboSpeedEngine.MAX_CYCLE_BREAK_MINUTES,
    )
    val clampedHourly = raw.maxTasksPerHour.coerceIn(
      PrTurboSpeedEngine.MIN_HOURLY_CAP,
      PrTurboSpeedEngine.MAX_HOURLY_CAP,
    )
    val safeTimings = raw.customTimingsMs.copy(
      domScanIntervalMs = raw.customTimingsMs.domScanIntervalMs.coerceAtLeast(80L),
      domClickDelayMs = raw.customTimingsMs.domClickDelayMs.coerceAtLeast(40L),
      igLoadWaitMs = raw.customTimingsMs.igLoadWaitMs.coerceAtLeast(250L),
      igPollIntervalMs = raw.customTimingsMs.igPollIntervalMs.coerceAtLeast(100L),
      igVerifyDelayMs = raw.customTimingsMs.igVerifyDelayMs.coerceAtLeast(220L),
      igTimeoutMs = raw.customTimingsMs.igTimeoutMs.coerceAtLeast(8_000L),
      returnToBrowserDelayMs = raw.customTimingsMs.returnToBrowserDelayMs.coerceAtLeast(600L),
      preVerifyDelayMs = raw.customTimingsMs.preVerifyDelayMs.coerceAtLeast(800L),
      reverifyDelayMs = raw.customTimingsMs.reverifyDelayMs.coerceAtLeast(2_500L),
      cycleBreakDurationMs = clampedCycleBreak * 60_000L,
      hourlyCapCooldownMs = raw.customTimingsMs.hourlyCapCooldownMs.coerceAtLeast(15_000L),
      followStickyDwellMs = raw.customTimingsMs.followStickyDwellMs.coerceAtLeast(800L),
      followConfirmGapMs = raw.customTimingsMs.followConfirmGapMs.coerceAtLeast(250L),
    )
    return raw.copy(
      speedPercent = clampedSpeed,
      customTimingsMs = safeTimings,
      cycleMaxTasks = clampedCycleMax,
      cycleBreakMinutes = clampedCycleBreak,
      maxTasksPerHour = clampedHourly,
      recommendedMaxSlots = raw.recommendedMaxSlots.coerceIn(1, 4),
    )
  }

  fun applyPlanToCoordinator(plan: AiDeviceConfigPlan) {
    val safe = sanitizePlan(plan)
    // Call setSpeedPercent first because it toggles useCustomTimingsMs = false
    AutomationCoordinator.setSpeedPercent(safe.speedPercent)
    AutomationCoordinator.setFastRecognitionEnabled(safe.fastRecognitionEnabled)
    AutomationCoordinator.setHumanJitterEnabled(safe.humanJitterEnabled)
    AutomationCoordinator.setDataSaverEnabled(safe.dataSaverEnabled)
    AutomationCoordinator.setStrictStayOnIg(safe.strictStayOnIg)
    AutomationCoordinator.setVisualColorCheckEnabled(safe.visualColorCheckEnabled)
    AutomationCoordinator.setCycleBreakEnabled(safe.cycleBreakEnabled)
    AutomationCoordinator.setCycleMaxTasks(safe.cycleMaxTasks)
    AutomationCoordinator.setCycleBreakMinutes(safe.cycleBreakMinutes)
    AutomationCoordinator.setMaxTasksPerHour(safe.maxTasksPerHour)
    AutomationCoordinator.updateCustomTimingsMs(safe.customTimingsMs)
    AutomationCoordinator.setUseCustomTimingsMs(safe.useCustomTimingsMs)
    AutomationCoordinator.log(
      LogLevel.SUCCESS,
      "Config IA appliquée : ${safe.speedPercent}% • ${safe.recommendedMaxSlots} nav. max",
      details = safe.deviceSummary,
      category = LogCategory.SPEED,
    )
  }
}
