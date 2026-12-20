package com.example

import android.app.Application
import com.example.automation.AutomationConfig
import com.example.automation.AutomationCoordinator
import com.example.automation.CrashLogStore

class PrTurboApplication : Application() {

  override fun onCreate() {
    super.onCreate()

    CrashLogStore.init(
      context = this,
      appVersion = AutomationConfig.appDisplayTitle(),
      activeContextProvider = {
        val s = AutomationCoordinator.state.value
        Triple(s.activeSite.label, s.currentUrl.ifBlank { s.activeSite.tasksUrl }, s.phase.label)
      },
    )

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

    AutomationCoordinator.init(this)
  }
}
