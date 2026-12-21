package com.example.ui

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.automation.BrowserPane
import com.example.ui.theme.PrAmber
import com.example.ui.theme.PrBg
import com.example.ui.theme.PrBorder
import com.example.ui.theme.PrCyan
import com.example.ui.theme.PrNavy
import com.example.ui.theme.PrRed
import com.example.ui.theme.PrSurface
import com.example.ui.theme.PrTextSecondary

private enum class PrTurboTab(val label: String, val icon: ImageVector) {
  NAV("Nav", Icons.Rounded.Language),
  HOME("Accueil", Icons.Rounded.Dashboard),
  SPEED("Vitesse", Icons.Rounded.Speed),
  LOGS("Logs", Icons.Rounded.BugReport),
}

@Composable
fun TaskPilotDashboard(
  viewModel: MainViewModel,
  onRequestPipMode: () -> Unit = {},
) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  val context = LocalContext.current
  var activeTab by rememberSaveable { mutableStateOf(PrTurboTab.NAV) }
  var showManualDonation by rememberSaveable { mutableStateOf(false) }
  val effectiveTab = if (state.isInPipMode) PrTurboTab.NAV else activeTab

  Scaffold(
    containerColor = PrBg,
    contentWindowInsets = WindowInsets.safeDrawing,
    bottomBar = {
      if (!state.isInPipMode) {
        PrTurboBottomBar(
          activeTab = activeTab,
          isRunning = state.isRunning && !state.isPaused,
          crashCount = state.crashReports.size,
          onSelectTab = { activeTab = it },
          onCenterPlayPause = { viewModel.togglePause() },
        )
      }
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .then(if (state.isInPipMode) Modifier else Modifier.padding(innerPadding)),
    ) {
      // Keep BrowserScreen mounted at all times so both WebView sessions stay alive while switching tabs!
      Box(
        modifier = Modifier
          .fillMaxSize()
          .zIndex(if (effectiveTab == PrTurboTab.NAV) 1f else 0f)
          .alpha(if (effectiveTab == PrTurboTab.NAV) 1f else 0f),
      ) {
        BrowserScreen(
          state = state,
          commands = viewModel.browserCommands,
          onSwitchSite = viewModel::switchSite,
          onSelectPane = viewModel::selectBrowserPane,
          onBack = viewModel::browserBack,
          onForward = viewModel::browserForward,
          onReload = viewModel::browserReload,
          onOpenTasksHome = viewModel::browserOpenTasksUrl,
          onClearCookies = {
            viewModel.browserClearCookies()
            Toast.makeText(context, "Cookies navigateur effacés", Toast.LENGTH_SHORT).show()
          },
          onResumeAfterAlert = viewModel::resumeAfterAlert,
          onEnterPipMode = onRequestPipMode,
        )
      }

      if (effectiveTab == PrTurboTab.HOME) {
        HomeDashboardCard(
          state = state,
          onStartPause = viewModel::togglePause,
          onStop = viewModel::stopAutomation,
          onOpenBrowser = { activeTab = PrTurboTab.NAV },
          onOpenInstagramTab = {
            viewModel.selectBrowserPane(BrowserPane.INSTAGRAM)
            activeTab = PrTurboTab.NAV
          },
          onEnterPipMode = onRequestPipMode,
          onSelectSiteMode = viewModel::setSiteMode,
          onOpenAccessibility = viewModel::openAccessibilitySettings,
          onOpenOverlay = viewModel::openOverlaySettings,
          onOpenBattery = viewModel::openBatterySettings,
          onOpenIgStore = viewModel::openInstagramPlayStore,
          onOpenLogs = { activeTab = PrTurboTab.LOGS },
          onResetStats = {
            viewModel.resetStats()
            Toast.makeText(context, "Compteurs réinitialisés", Toast.LENGTH_SHORT).show()
          },
          onOpenDonation = { showManualDonation = true },
          onSkipBreak = viewModel::skipCycleBreak,
          modifier = Modifier.fillMaxSize().zIndex(2f),
        )
      }

      if (effectiveTab == PrTurboTab.SPEED) {
        SpeedSettingsScreen(
          state = state,
          onSpeedChange = viewModel::setSpeedPercent,
          onToggleJitter = viewModel::setHumanJitterEnabled,
          onToggleAutoSwitch = viewModel::setAutoSwitchOnNoTasks,
          onToggleSkipComments = viewModel::setSkipComments,
          onToggleFollowOnly = viewModel::setFollowOnlyMode,
          onToggleDirectTurboVerify = viewModel::setDirectTurboVerify,
          onToggleKeepScreenOn = viewModel::setKeepScreenOn,
          onToggleCycleBreak = viewModel::setCycleBreakEnabled,
          onCycleMaxTasksChange = viewModel::setCycleMaxTasks,
          onCycleBreakMinutesChange = viewModel::setCycleBreakMinutes,
          onPreVerifyDelaySecChange = viewModel::setPreVerifyDelaySec,
          onReverifyDelaySecChange = viewModel::setReverifyDelaySec,
          onIgTimeoutSecChange = viewModel::setIgTimeoutSec,
          onToggleStrictStayOnIg = viewModel::setStrictStayOnIg,
          onToggleVisualColorCheck = viewModel::setVisualColorCheckEnabled,
          onToggleDataSaver = viewModel::setDataSaverEnabled,
          onSkipCycleBreak = viewModel::skipCycleBreak,
          onToggleEmbeddedInstagram = viewModel::setUseEmbeddedInstagram,
          onTogglePreferIgLite = viewModel::setPreferIgLite,
          onHourlyCapChange = viewModel::setMaxTasksPerHour,
          onToggleOverlayIdle = viewModel::setShowOverlayWhenIdle,
          onToggleHideOverlayInsideApp = viewModel::setHideOverlayInsideApp,
          onClearCookies = {
            viewModel.browserClearCookies()
            Toast.makeText(context, "Cookies effacés", Toast.LENGTH_SHORT).show()
          },
          onResetStats = {
            viewModel.resetStats()
            Toast.makeText(context, "Compteurs réinitialisés", Toast.LENGTH_SHORT).show()
          },
          modifier = Modifier.fillMaxSize().zIndex(2f),
        )
      }

      if (effectiveTab == PrTurboTab.LOGS) {
        LogsDiagnosticScreen(
          state = state,
          onCopyFullReport = {
            val ok = viewModel.copyTextToClipboard("Diagnostic PR-Turbo", viewModel.buildFullReport())
            Toast.makeText(context, if (ok) "Journal complet copié ✓" else "Échec copie", Toast.LENGTH_SHORT).show()
          },
          onShareFullReport = {
            viewModel.shareText("Rapport PR-Turbo", viewModel.buildFullReport())
          },
          onCopyCrash = { report ->
            val ok = viewModel.copyTextToClipboard("Crash PR-Turbo", viewModel.formatCrashReport(report))
            Toast.makeText(context, if (ok) "Crash copié ✓" else "Échec copie", Toast.LENGTH_SHORT).show()
          },
          onShareCrash = { report ->
            viewModel.shareText("Crash PR-Turbo (${report.source})", viewModel.formatCrashReport(report))
          },
          onClearLogs = viewModel::clearLogs,
          onClearCrashes = viewModel::clearCrashReports,
          modifier = Modifier.fillMaxSize().zIndex(2f),
        )
      }
    }
  }

  CreatorDonationDialog(
    visible = state.shouldShowDonationPopup || showManualDonation,
    onCopyNumber = { num ->
      val ok = viewModel.copyTextToClipboard("Don PR-Turbo", num)
      if (ok) Toast.makeText(context, "Numéro copié : $num", Toast.LENGTH_SHORT).show()
      ok
    },
    onDismiss = {
      showManualDonation = false
      viewModel.dismissDonationPopup()
    },
  )
}

@Composable
private fun PrTurboBottomBar(
  activeTab: PrTurboTab,
  isRunning: Boolean,
  crashCount: Int,
  onSelectTab: (PrTurboTab) -> Unit,
  onCenterPlayPause: () -> Unit,
) {
  Box(
    modifier = Modifier.fillMaxWidth().navigationBarsPadding(),
    contentAlignment = Alignment.BottomCenter,
  ) {
    Surface(
      color = PrSurface,
      border = BorderStroke(1.dp, PrBorder),
      shadowElevation = 8.dp,
      modifier = Modifier.fillMaxWidth().height(64.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceAround,
      ) {
        BottomTabButton(PrTurboTab.NAV, activeTab == PrTurboTab.NAV, 0, { onSelectTab(PrTurboTab.NAV) }, Modifier.weight(1f))
        BottomTabButton(PrTurboTab.HOME, activeTab == PrTurboTab.HOME, 0, { onSelectTab(PrTurboTab.HOME) }, Modifier.weight(1f))
        Box(modifier = Modifier.weight(0.9f))
        BottomTabButton(PrTurboTab.SPEED, activeTab == PrTurboTab.SPEED, 0, { onSelectTab(PrTurboTab.SPEED) }, Modifier.weight(1f))
        BottomTabButton(PrTurboTab.LOGS, activeTab == PrTurboTab.LOGS, crashCount, { onSelectTab(PrTurboTab.LOGS) }, Modifier.weight(1f))
      }
    }

    FloatingActionButton(
      onClick = onCenterPlayPause,
      containerColor = if (isRunning) PrAmber else PrCyan,
      contentColor = Color.White,
      shape = CircleShape,
      modifier = Modifier
        .offset(y = (-18).dp)
        .size(60.dp)
        .minimumInteractiveComponentSize()
        .testTag("bottom_center_play_pause_button"),
    ) {
      Icon(
        imageVector = if (isRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
        contentDescription = if (isRunning) "Pause" else "Démarrer",
        modifier = Modifier.size(30.dp),
      )
    }
  }
}

@Composable
private fun BottomTabButton(
  tab: PrTurboTab,
  selected: Boolean,
  badgeCount: Int,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier
      .minimumInteractiveComponentSize()
      .clip(RoundedCornerShape(12.dp))
      .clickable { onClick() }
      .padding(vertical = 6.dp)
      .testTag("tab_${tab.name.lowercase()}"),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(2.dp),
  ) {
    Box {
      Icon(
        imageVector = tab.icon,
        contentDescription = tab.label,
        tint = if (selected) PrCyan else PrTextSecondary,
        modifier = Modifier.size(22.dp),
      )
      if (badgeCount > 0) {
        Surface(
          shape = CircleShape,
          color = PrRed,
          modifier = Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = (-4).dp),
        ) {
          Text(
            text = badgeCount.coerceAtMost(99).toString(),
            fontSize = 8.sp,
            fontWeight = FontWeight.ExtraBold,
            color = Color.White,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
          )
        }
      }
    }
    Text(
      text = tab.label,
      fontSize = 10.sp,
      fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
      color = if (selected) PrNavy else PrTextSecondary,
    )
  }
}
