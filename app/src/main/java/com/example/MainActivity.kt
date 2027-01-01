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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.automation.AutomationConfig
import com.example.automation.AutomationCoordinator
import com.example.automation.SoloWebViewHost
import com.example.licensing.LicenseManager
import com.example.multiaccount.MultiSlotCoordinator
import com.example.support.SupportViewModel
import com.example.ui.LicenseGateScreen
import com.example.ui.MainViewModel
import com.example.ui.MandatoryUpdateScreen
import com.example.ui.PrBotSplashOverlay
import com.example.ui.TaskPilotDashboard
import com.example.ui.theme.PrTurboThemes
import com.example.ui.theme.TaskPilotTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

  private val viewModel: MainViewModel by viewModels()
  private val supportViewModel: SupportViewModel by viewModels()

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    SoloWebViewHost.init(applicationContext)

    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
      navigationBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
    )
    setContent {
      val state by viewModel.state.collectAsStateWithLifecycle()
      val licenseState by LicenseManager.state.collectAsStateWithLifecycle()
      val scope = rememberCoroutineScope()
      val keepAwake = state.isRunning && !state.isPaused && state.keepScreenOn
      val activeTheme = PrTurboThemes.byId(state.customization.themeId)

      LaunchedEffect(Unit) {
        LicenseManager.initAndVerify(applicationContext)
      }

      LaunchedEffect(activeTheme.isDark) {
        val barStyle = if (activeTheme.isDark) {
          SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        } else {
          SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        }
        enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
      }

      LaunchedEffect(keepAwake) {
        if (keepAwake) {
          window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
          window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
      }

      LaunchedEffect(
        licenseState.isEnabled,
        licenseState.isActivated,
        licenseState.isConfigured,
        licenseState.isBanned,
        licenseState.isPermanentlyBanned,
        licenseState.isAccountDeleted,
        licenseState.isUpdateRequired,
        licenseState.maintenanceActive,
      ) {
        val shouldStop = licenseState.isUpdateRequired || (
          licenseState.isConfigured && (
            !licenseState.isEnabled ||
              !licenseState.isActivated ||
              licenseState.isBanned ||
              licenseState.isPermanentlyBanned ||
              licenseState.isAccountDeleted ||
              licenseState.maintenanceActive
            )
          )
        if (shouldStop) {
          val reason = when {
            licenseState.isUpdateRequired -> "Mise à jour obligatoire v${licenseState.updateInfo.latestVersionName} requise"
            licenseState.isPermanentlyBanned -> "Compte banni définitivement — nouveau code requis"
            licenseState.isAccountDeleted -> "Compte supprimé — nouveau code requis"
            licenseState.isBanned -> "Bot temporairement suspendu par l'administrateur"
            licenseState.maintenanceActive -> "Maintenance serveur en cours"
            else -> "Bot désactivé à distance par l'administrateur"
          }
          if (state.isRunning) {
            AutomationCoordinator.stopAutomation(reason)
          }
          MultiSlotCoordinator.stopAllSlots()
        }
      }

      TaskPilotTheme(darkTheme = activeTheme.isDark, customization = state.customization) {
        var showSplash by rememberSaveable { mutableStateOf(true) }
        Box(modifier = Modifier.fillMaxSize().background(activeTheme.bg)) {
          when {
            !licenseState.isInitialized -> {
              Box(modifier = Modifier.fillMaxSize().background(activeTheme.bg), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = activeTheme.primary)
              }
            }
            licenseState.isUpdateRequired -> {
              MandatoryUpdateScreen(
                updateInfo = licenseState.updateInfo,
                onRecheckStatus = {
                  scope.launch {
                    LicenseManager.checkUpdateOnly()
                    if (licenseState.isActivated) {
                      LicenseManager.verifyOnline(
                        follows = state.followsDone,
                        likes = state.likesDone,
                        totalTasks = state.totalCompletedTasks,
                        earningsUsd = state.reportedEarningsUsd,
                        initialCheck = false,
                      )
                    }
                  }
                },
              )
            }
            !licenseState.requiresGate -> {
              TaskPilotDashboard(
                viewModel = viewModel,
                supportViewModel = supportViewModel,
                licenseState = licenseState,
                onRequestPipMode = { enterFloatingPip() },
              )
            }
            else -> {
              LicenseGateScreen(
                licenseState = licenseState,
                onRetryOnline = {
                  scope.launch {
                    LicenseManager.checkUpdateOnly()
                    LicenseManager.verifyOnline(
                      follows = state.followsDone,
                      likes = state.likesDone,
                      totalTasks = state.totalCompletedTasks,
                      earningsUsd = state.reportedEarningsUsd,
                      initialCheck = true,
                    )
                  }
                },
              )
            }
          }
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
