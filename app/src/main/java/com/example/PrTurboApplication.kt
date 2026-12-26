package com.example

import android.app.ActivityManager
import android.app.Application
import android.os.Build
import android.os.Process
import android.webkit.WebView
import com.example.automation.AutomationConfig
import com.example.automation.AutomationCoordinator
import com.example.automation.CrashLogStore
import com.example.multiaccount.MultiSlotCoordinator

class PrTurboApplication : Application() {

  override fun onCreate() {
    super.onCreate()

    val processName = resolveProcessName()
    val slotSuffix = Regex(":(slot_n[1-4])$").find(processName)?.groupValues?.getOrNull(1)

    if (slotSuffix != null) {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        runCatching { WebView.setDataDirectorySuffix(slotSuffix) }
      }
      CrashLogStore.init(
        context = this,
        appVersion = AutomationConfig.appDisplayTitle(),
        activeContextProvider = {
          Triple("Multi-Compte", slotSuffix, "Worker isolé")
        },
      )
      setupUncaughtHandler()
      return
    }

    CrashLogStore.init(
      context = this,
      appVersion = AutomationConfig.appDisplayTitle(),
      activeContextProvider = {
        val s = AutomationCoordinator.state.value
        Triple(s.activeSite.label, s.currentUrl.ifBlank { s.activeSite.tasksUrl }, s.phase.label)
      },
    )
    setupUncaughtHandler()

    AutomationCoordinator.init(this)
    MultiSlotCoordinator.init(this)
  }

  private fun setupUncaughtHandler() {
    val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
      runCatching {
        CrashLogStore.recordThrowable(
          source = "UNCAUGHT",
          throwable = throwable,
          threadName = thread.name,
        )
      }
      previousHandler?.uncaughtException(thread, throwable)
    }
  }

  private fun resolveProcessName(): String {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      return Application.getProcessName().orEmpty()
    }
    val pid = Process.myPid()
    val am = getSystemService(ACTIVITY_SERVICE) as? ActivityManager ?: return packageName
    return am.runningAppProcesses?.firstOrNull { it.pid == pid }?.processName ?: packageName
  }
}
