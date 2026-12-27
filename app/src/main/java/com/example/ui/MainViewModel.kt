package com.example.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import com.example.automation.AutomationCoordinator
import com.example.automation.AutomationState
import com.example.automation.BrowserCommand
import com.example.automation.BrowserPane
import com.example.automation.CrashLogStore
import com.example.automation.CrashReport
import com.example.automation.InstagramWebEngine
import com.example.automation.LogCategory
import com.example.automation.LogLevel
import com.example.automation.SiteMode
import com.example.automation.TaskSite
import com.example.multiaccount.MultiAccountHubState
import com.example.multiaccount.MultiSlotCoordinator
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

class MainViewModel(application: Application) : AndroidViewModel(application) {

  val state: StateFlow<AutomationState> = AutomationCoordinator.state
  val multiAccountState: StateFlow<MultiAccountHubState> = MultiSlotCoordinator.state
  val browserCommands: SharedFlow<BrowserCommand> = AutomationCoordinator.browserCommands

  init {
    AutomationCoordinator.init(application.applicationContext)
    MultiSlotCoordinator.init(application.applicationContext)
  }

  fun selectMultiSlot(slotIndex: Int) = MultiSlotCoordinator.selectSlot(slotIndex)
  fun openSlotConnect(slotIndex: Int, tab: String) =
    MultiSlotCoordinator.openConnectScreen(getApplication(), slotIndex, tab)
  fun startAllMultiSlots() = MultiSlotCoordinator.startAllReadySlots()
  fun toggleMultiSlot(slotIndex: Int) = MultiSlotCoordinator.startOrToggleSlot(slotIndex)
  fun pauseAllMultiSlots() = MultiSlotCoordinator.pauseAllSlots()
  fun resumeAllMultiSlots() = MultiSlotCoordinator.resumeAllSlots()
  fun stopMultiSlot(slotIndex: Int) = MultiSlotCoordinator.stopSlot(slotIndex)
  fun stopAllMultiSlots() = MultiSlotCoordinator.stopAllSlots()
  fun inspectSlotMyTasks(slotIndex: Int) = MultiSlotCoordinator.inspectMyTasks(slotIndex)
  fun clearMultiSlotSession(slotIndex: Int) = MultiSlotCoordinator.clearSlotSession(slotIndex)

  fun refreshEnvironmentStatus() {
    AutomationCoordinator.refreshEnvironmentFlags(getApplication())
    AutomationCoordinator.refreshCrashReports()
    MultiSlotCoordinator.refreshDeviceProfile(getApplication())
  }

  fun onAppResumed() {
    AutomationCoordinator.setAppInForeground(true)
    refreshEnvironmentStatus()
    AutomationCoordinator.onReturnedToBrowser()
  }

  fun onAppPaused() {
    AutomationCoordinator.setAppInForeground(false)
    AutomationCoordinator.sendBrowserCommand(BrowserCommand.FlushCookies)
  }

  fun onPipModeChanged(inPip: Boolean) {
    AutomationCoordinator.setInPipMode(inPip)
  }

  fun startAutomation() = AutomationCoordinator.startAutomation()
  fun togglePause() = AutomationCoordinator.togglePause()
  fun stopAutomation() = AutomationCoordinator.stopAutomation("Arrêt manuel")
  fun resumeAfterAlert() = AutomationCoordinator.resumeAfterUserAlert()

  fun switchSite(site: TaskSite) = AutomationCoordinator.switchActiveSite(site, forceLoad = true)
  fun selectBrowserPane(pane: BrowserPane) = AutomationCoordinator.setBrowserPane(pane)
  fun setSiteMode(mode: SiteMode) = AutomationCoordinator.setSiteMode(mode)
  fun setSpeedPercent(percent: Int) = AutomationCoordinator.setSpeedPercent(percent)
  fun setFastRecognitionEnabled(enabled: Boolean) = AutomationCoordinator.setFastRecognitionEnabled(enabled)
  fun setUseCustomTimingsMs(enabled: Boolean) = AutomationCoordinator.setUseCustomTimingsMs(enabled)
  fun updateCustomTimingsMs(timings: com.example.automation.CustomTimingsMs) = AutomationCoordinator.updateCustomTimingsMs(timings)
  fun updateCustomization(settings: com.example.ui.theme.CustomizationSettings) = AutomationCoordinator.updateCustomization(settings)
  fun setHumanJitterEnabled(enabled: Boolean) = AutomationCoordinator.setHumanJitterEnabled(enabled)
  fun setAutoSwitchOnNoTasks(enabled: Boolean) = AutomationCoordinator.setAutoSwitchOnNoTasks(enabled)
  fun setSkipComments(enabled: Boolean) = AutomationCoordinator.setSkipComments(enabled)
  fun setFollowOnlyMode(enabled: Boolean) = AutomationCoordinator.setFollowOnlyMode(enabled)
  fun setDirectTurboVerify(enabled: Boolean) = AutomationCoordinator.setDirectTurboVerify(enabled)
  fun setKeepScreenOn(enabled: Boolean) = AutomationCoordinator.setKeepScreenOn(enabled)
  fun setCycleBreakEnabled(enabled: Boolean) = AutomationCoordinator.setCycleBreakEnabled(enabled)
  fun setCycleMaxTasks(maxTasks: Int) = AutomationCoordinator.setCycleMaxTasks(maxTasks)
  fun setCycleBreakMinutes(minutes: Int) = AutomationCoordinator.setCycleBreakMinutes(minutes)
  fun setPreVerifyDelaySec(seconds: Int) = AutomationCoordinator.setPreVerifyDelaySec(seconds)
  fun setReverifyDelaySec(seconds: Int) = AutomationCoordinator.setReverifyDelaySec(seconds)
  fun setIgTimeoutSec(seconds: Int) = AutomationCoordinator.setIgTimeoutSec(seconds)
  fun setStrictStayOnIg(enabled: Boolean) = AutomationCoordinator.setStrictStayOnIg(enabled)
  fun setVisualColorCheckEnabled(enabled: Boolean) = AutomationCoordinator.setVisualColorCheckEnabled(enabled)
  fun setDataSaverEnabled(enabled: Boolean) = AutomationCoordinator.setDataSaverEnabled(enabled)
  fun setDebugLoggingEnabled(enabled: Boolean) = AutomationCoordinator.setDebugLoggingEnabled(enabled)
  fun skipCycleBreak() = AutomationCoordinator.skipCycleBreak()
  fun setUseEmbeddedInstagram(enabled: Boolean) = AutomationCoordinator.setUseEmbeddedInstagram(enabled)
  fun setPreferIgLite(enabled: Boolean) = AutomationCoordinator.setPreferIgLite(enabled)
  fun setMaxTasksPerHour(cap: Int) = AutomationCoordinator.setMaxTasksPerHour(cap)
  fun setShowOverlayWhenIdle(enabled: Boolean) = AutomationCoordinator.setShowOverlayWhenIdle(enabled)
  fun setHideOverlayInsideApp(enabled: Boolean) = AutomationCoordinator.setHideOverlayInsideApp(enabled)

  fun browserReload() {
    val cmd = if (state.value.browserPane == BrowserPane.INSTAGRAM) BrowserCommand.ReloadInstagram else BrowserCommand.Reload
    AutomationCoordinator.sendBrowserCommand(cmd)
  }

  fun browserBack() {
    val cmd = if (state.value.browserPane == BrowserPane.INSTAGRAM) BrowserCommand.GoBackInstagram else BrowserCommand.GoBack
    AutomationCoordinator.sendBrowserCommand(cmd)
  }

  fun browserForward() {
    val cmd = if (state.value.browserPane == BrowserPane.INSTAGRAM) BrowserCommand.GoForwardInstagram else BrowserCommand.GoForward
    AutomationCoordinator.sendBrowserCommand(cmd)
  }

  fun browserOpenTasksUrl() {
    if (state.value.browserPane == BrowserPane.INSTAGRAM) {
      AutomationCoordinator.sendBrowserCommand(BrowserCommand.LoadInstagramUrl(InstagramWebEngine.INSTAGRAM_HOME_URL))
    } else {
      AutomationCoordinator.sendBrowserCommand(BrowserCommand.LoadUrl(state.value.activeSite.tasksUrl))
    }
  }

  fun browserClearCookies() {
    AutomationCoordinator.sendBrowserCommand(BrowserCommand.ClearCookiesAndReload)
    AutomationCoordinator.log(LogLevel.INFO, "Cookies & sessions navigateur effacés", category = LogCategory.WEB)
  }

  fun resetStats() = AutomationCoordinator.resetStats()
  fun clearLogs() = AutomationCoordinator.clearLogs()
  fun clearCrashReports() = AutomationCoordinator.clearCrashReports()
  fun refreshCrashReports() = AutomationCoordinator.refreshCrashReports()
  fun dismissDonationPopup() = AutomationCoordinator.dismissDonationPopup()

  fun copyTextToClipboard(label: String, text: String): Boolean =
    runCatching {
      val cm = getApplication<Application>().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
      cm.setPrimaryClip(ClipData.newPlainText(label, text))
      true
    }.getOrDefault(false)

  fun buildFullReport(): String = AutomationCoordinator.buildFullDiagnosticReport()
  fun formatCrashReport(report: CrashReport): String = CrashLogStore.formatSingleReport(report)

  fun shareText(title: String, text: String) {
    val ctx = getApplication<Application>()
    val intent = Intent(Intent.ACTION_SEND).apply {
      type = "text/plain"
      putExtra(Intent.EXTRA_SUBJECT, title)
      putExtra(Intent.EXTRA_TEXT, text)
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val chooser = Intent.createChooser(intent, title).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
    runCatching { ctx.startActivity(chooser) }.onFailure { err ->
      CrashLogStore.recordThrowable("SHARE_INTENT", err)
    }
  }

  fun openExternalUrl(url: String): Boolean =
    runCatching {
      val ctx = getApplication<Application>()
      val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
      ctx.startActivity(intent)
      true
    }.onFailure { err ->
      CrashLogStore.recordThrowable("OPEN_URL", err)
    }.getOrDefault(false)

  fun openAccessibilitySettings() {
    val ctx = getApplication<Application>()
    runCatching {
      ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
    }
  }

  fun openOverlaySettings() {
    val ctx = getApplication<Application>()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
      runCatching {
        ctx.startActivity(
          Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
          },
        )
      }
    }
  }

  fun openBatterySettings() {
    val ctx = getApplication<Application>()
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
      Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))
    } else {
      Intent(Settings.ACTION_SETTINGS)
    }.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
    runCatching { ctx.startActivity(intent) }.onFailure {
      runCatching {
        ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
      }
    }
  }

  fun openInstagramPlayStore() {
    val ctx = getApplication<Application>()
    runCatching {
      ctx.startActivity(
        Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=com.instagram.lite")).apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        },
      )
    }
  }
}
