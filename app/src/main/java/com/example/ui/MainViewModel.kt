package com.example.ui

import android.Manifest
import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import com.example.automation.AutomationConfig
import com.example.automation.AutomationCoordinator
import com.example.automation.AutomationState
import com.example.automation.PerformanceEngine
import com.example.automation.SystemPowerAnalysis
import com.example.automation.TaskPilotAccessibilityService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class MainViewModel(application: Application) : AndroidViewModel(application) {

  val state: StateFlow<AutomationState> = AutomationCoordinator.state
  private val _powerAnalysis =
    MutableStateFlow(PerformanceEngine.analyzeSystemPower(AutomationCoordinator.state.value, measureBenchmark = false))
  val powerAnalysis: StateFlow<SystemPowerAnalysis> = _powerAnalysis.asStateFlow()

  init {
    AutomationCoordinator.init(application)
    refreshAccessibilityStatus()
  }

  fun refreshAccessibilityStatus() {
    val app = getApplication<Application>()
    val enabled =
      AutomationConfig.isAccessibilityServiceEnabledInSettings(
        app,
        TaskPilotAccessibilityService::class.java,
      )
    val overlayGranted =
      if (AutomationConfig.isOverlayPermissionSupported()) Settings.canDrawOverlays(app) else true
    val notificationGranted =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) ==
          PackageManager.PERMISSION_GRANTED
      } else {
        true
      }
    val batteryIgnored = isBatteryOptimizationIgnored(app)
    AutomationCoordinator.refreshDeviceEnvironment(app)
    AutomationCoordinator.setAccessibilityEnabled(enabled)
    AutomationCoordinator.setOverlayPermissionGranted(overlayGranted)
    AutomationCoordinator.setNotificationPermissionGranted(notificationGranted)
    AutomationCoordinator.setBatteryOptimizationIgnored(batteryIgnored)
    if (enabled) AutomationCoordinator.refreshOverlay()
    _powerAnalysis.value =
      PerformanceEngine.analyzeSystemPower(AutomationCoordinator.state.value, measureBenchmark = false)
  }

  fun startAutomation() {
    refreshAccessibilityStatus()
    AutomationCoordinator.startAutomation()
  }

  fun togglePause() = AutomationCoordinator.togglePause()
  fun stopAutomation() = AutomationCoordinator.stopAutomation()
  fun openAFree() = AutomationCoordinator.openAFreeNow()
  fun resetStats() = AutomationCoordinator.resetStats()
  fun clearVideoMemory() = AutomationCoordinator.clearVideoMemory()
  fun clearLogs() = AutomationCoordinator.clearLogs()
  fun resetCalibration() = AutomationCoordinator.resetCalibration()

  fun setLikeTargetLimit(limit: Int) = AutomationCoordinator.updatePreferences(likeTargetLimit = limit)
  fun setLikeButtonXRatio(x: Float) = AutomationCoordinator.updatePreferences(likeButtonXRatio = x)
  fun setLikeButtonYRatio(y: Float) = AutomationCoordinator.updatePreferences(likeButtonYRatio = y)
  fun setAutoDetectHeartPosition(enabled: Boolean) {
    AutomationCoordinator.updatePreferences(autoDetectHeartPosition = enabled)
    if (enabled) {
      AutomationCoordinator.clearAutoDetectedHeart("Scan prévu au prochain démarrage")
    }
  }
  fun triggerRescanHeart() {
    AutomationCoordinator.clearAutoDetectedHeart("Re-scan automatique demandé")
    AutomationCoordinator.log(com.example.automation.LogLevel.INFO, "Re-scan automatique du cœur activé.")
  }
  fun setAutoRefreshOnStuck(enabled: Boolean) = AutomationCoordinator.updatePreferences(autoRefreshOnStuck = enabled)
  fun setAntiDuplicateEnabled(enabled: Boolean) = AutomationCoordinator.updatePreferences(antiDuplicateEnabled = enabled)
  fun setOcrEnabled(enabled: Boolean) = AutomationCoordinator.updatePreferences(ocrEnabled = enabled)
  fun setHumanModeEnabled(enabled: Boolean) {
    val cur = AutomationCoordinator.state.value.antiDetectionConfig
    AutomationCoordinator.updatePreferences(
      humanModeEnabled = enabled,
      antiDetectionConfig = cur.copy(enabled = enabled),
    )
  }
  fun setAntiDetectionConfig(config: com.example.automation.AntiDetectionConfig) {
    AutomationCoordinator.updatePreferences(
      humanModeEnabled = config.enabled,
      antiDetectionConfig = config,
    )
  }
  fun setPowerLevelPercent(percent: Int) = AutomationCoordinator.updatePreferences(powerLevelPercent = percent)
  fun setFastDetectionBoost(enabled: Boolean) = AutomationCoordinator.updatePreferences(fastDetectionBoost = enabled)

  fun setShowOverlayWhenIdle(show: Boolean) {
    if (show) {
      AutomationCoordinator.reopenOverlayFromDashboard()
    } else {
      AutomationCoordinator.updatePreferences(showOverlayWhenIdle = false)
      AutomationCoordinator.refreshOverlay()
    }
  }

  fun runSystemPowerAnalysis(): SystemPowerAnalysis {
    refreshAccessibilityStatus()
    val analysis = PerformanceEngine.analyzeSystemPower(AutomationCoordinator.state.value, measureBenchmark = true)
    _powerAnalysis.value = analysis
    return analysis
  }

  fun applyRecommendedPower(targetPercent: Int) {
    AutomationCoordinator.updatePreferences(
      powerLevelPercent = targetPercent,
      fastDetectionBoost = targetPercent >= 115,
    )
    _powerAnalysis.value =
      PerformanceEngine.analyzeSystemPower(AutomationCoordinator.state.value, measureBenchmark = true)
  }

  fun showDonationPopup() = AutomationCoordinator.showDonationPopupNow()
  fun dismissDonationPopup() = AutomationCoordinator.dismissDonationPopup()

  fun copyDiagnosticReport(context: Context): Boolean =
    copyTextToClipboard(context, "A-Easy-Bot Diagnostic", AutomationCoordinator.buildDiagnosticReport())

  fun copyTextToClipboard(context: Context, label: String, text: String): Boolean {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
    return runCatching {
      clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
    }.isSuccess
  }

  fun openAccessibilitySettings(context: Context) {
    runCatching {
      context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
  }

  fun openOverlaySettings(context: Context) {
    if (!AutomationConfig.isOverlayPermissionSupported()) return
    val targeted =
      Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(targeted) }
      .onFailure {
        runCatching {
          context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
      }
  }

  fun openBatteryOptimizationSettings(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
      val req =
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
          .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      runCatching { context.startActivity(req) }
        .onFailure {
          runCatching {
            context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
          }
        }
    }
  }

  private fun isBatteryOptimizationIgnored(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
    return runCatching { pm.isIgnoringBatteryOptimizations(context.packageName) }.getOrDefault(true)
  }
}
