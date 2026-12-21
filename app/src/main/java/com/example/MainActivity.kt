package com.example

import android.app.PictureInPictureParams
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.automation.AutomationConfig
import com.example.ui.MainViewModel
import com.example.ui.PrBotSplashOverlay
import com.example.ui.TaskPilotDashboard
import com.example.ui.theme.TaskPilotTheme

class MainActivity : ComponentActivity() {

  private val viewModel: MainViewModel by viewModels()

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
      navigationBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
    )
    setContent {
      val state by viewModel.state.collectAsStateWithLifecycle()
      val keepAwake = state.isRunning && !state.isPaused && state.keepScreenOn
      LaunchedEffect(keepAwake) {
        if (keepAwake) {
          window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
          window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
      }
      TaskPilotTheme(darkTheme = false) {
        var showSplash by rememberSaveable { mutableStateOf(true) }
        Box(modifier = Modifier.fillMaxSize()) {
          TaskPilotDashboard(
            viewModel = viewModel,
            onRequestPipMode = { enterFloatingPip() },
          )
          PrBotSplashOverlay(
            visible = showSplash,
            betaNoticeEnabled = AutomationConfig.IS_BETA_RELEASE,
            onSplashFinished = { showSplash = false },
            onDeclineAndExit = { finishAndRemoveTask() },
          )
        }
      }
    }
  }

  fun enterFloatingPip() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val params = PictureInPictureParams.Builder()
        .setAspectRatio(Rational(9, 14))
        .build()
      runCatching { enterPictureInPictureMode(params) }
    }
  }

  override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
    super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
    viewModel.onPipModeChanged(isInPictureInPictureMode)
  }

  override fun onResume() {
    super.onResume()
    viewModel.onAppResumed()
  }

  override fun onPause() {
    viewModel.onAppPaused()
    super.onPause()
  }
}
