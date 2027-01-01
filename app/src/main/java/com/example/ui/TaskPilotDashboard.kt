package com.example.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Palette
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.automation.BrowserPane
import com.example.licensing.LicenseState
import com.example.support.SupportViewModel
import com.example.ui.theme.LocalPrTurboTheme

import androidx.compose.material.icons.rounded.Layers
import com.example.multiaccount.BaseSlotConnectActivity

private enum class PrTurboTab(val label: String, val icon: ImageVector) {
  NAV("Nav", Icons.Rounded.Language),
  HOME("Accueil", Icons.Rounded.Dashboard),
  SPEED("Vitesse", Icons.Rounded.Speed),
  MORE("Plus", Icons.Rounded.GridView),
}

private enum class MoreSubScreen {
  HUB,
  MULTI_ACCOUNT,
  CHAT,
  THEMES,
  SUPPORT_AI,
  LOGS,
}

@Composable
fun TaskPilotDashboard(
  viewModel: MainViewModel,
  supportViewModel: SupportViewModel,
  licenseState: LicenseState = LicenseState(),
  onRequestPipMode: () -> Unit = {},
) {
  val palette = LocalPrTurboTheme.current
  val state by viewModel.state.collectAsStateWithLifecycle()
  val multiState by viewModel.multiAccountState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  var activeTab by rememberSaveable { mutableStateOf(PrTurboTab.NAV) }
  var moreSub by rememberSaveable { mutableStateOf(MoreSubScreen.HUB) }
  var showManualDonation by rememberSaveable { mutableStateOf(false) }
  val effectiveTab = if (state.isInPipMode) PrTurboTab.NAV else activeTab

  BackHandler(enabled = !state.isInPipMode && activeTab == PrTurboTab.MORE && moreSub != MoreSubScreen.HUB) {
    moreSub = MoreSubScreen.HUB
  }

  val healthIndicator = computeBotHealthLight(
    state = state,
    licenseState = licenseState,
    multiAnyRunning = multiState.isAnySlotRunning,
  )

  Scaffold(
    containerColor = palette.bg,
    contentWindowInsets = WindowInsets.safeDrawing,
    topBar = {
      if (!state.isInPipMode) {
        Surface(
          color = palette.surface,
          border = androidx.compose.foundation.BorderStroke(0.5.dp, palette.border),
          modifier = Modifier.fillMaxWidth(),
        ) {
          androidx.compose.foundation.layout.Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
          ) {
            StatusIndicatorLightBar(indicator = healthIndicator)
            androidx.compose.foundation.layout.Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
            ) {
              if (multiState.runningSlotsCount > 0) {
                Surface(
                  shape = androidx.compose.foundation.shape.RoundedCornerShape(999.dp),
                  color = palette.primarySoft,
                ) {
                  Text(
                    text = "Multi ${multiState.runningSlotsCount}",
                    color = palette.primary,
                    fontSize = 10.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                  )
                }
              }
              Text(
                text = "v${com.example.BuildConfig.VERSION_NAME}",
                color = palette.textMuted,
                fontSize = 10.5.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
              )
            }
          }
        }
      }
    },
    bottomBar = {
      if (!state.isInPipMode) {
        PrTurboBottomBar(
          activeTab = activeTab,
          isRunning = state.isRunning && !state.isPaused,
          moreBadgeCount = state.crashReports.size + licenseState.unreadNotifications,
          onSelectTab = { tab ->
            activeTab = tab
            if (tab == PrTurboTab.MORE && moreSub != MoreSubScreen.HUB) {
              moreSub = MoreSubScreen.HUB
            }
          },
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
      // Keep BrowserScreen mounted at full alpha & bounds at all times so Chromium never
      // throttles or collapses WebView layouts when viewing Accueil, Vitesse, or Plus/Logs.
      Box(
        modifier = Modifier
          .fillMaxSize()
          .zIndex(if (effectiveTab == PrTurboTab.NAV) 1f else 0f),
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

      if (effectiveTab != PrTurboTab.NAV) {
        Box(
          modifier = Modifier
            .fillMaxSize()
            .zIndex(1.5f)
            .pointerInput(Unit) {
              awaitPointerEventScope {
                while (true) {
                  awaitPointerEvent().changes.forEach { it.consume() }
                }
              }
            },
        )
      }

      if (effectiveTab == PrTurboTab.HOME) {
        Surface(color = palette.bg, modifier = Modifier.fillMaxSize().zIndex(2f)) {
          HomeDashboardCard(
            state = state,
            licenseState = licenseState,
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
            onOpenLogs = {
              activeTab = PrTurboTab.MORE
              moreSub = MoreSubScreen.LOGS
            },
            onOpenChat = {
              activeTab = PrTurboTab.MORE
              moreSub = MoreSubScreen.CHAT
            },
            onOpenThemes = {
              activeTab = PrTurboTab.MORE
              moreSub = MoreSubScreen.THEMES
            },
            onOpenSupportAi = {
              activeTab = PrTurboTab.MORE
              moreSub = MoreSubScreen.SUPPORT_AI
            },
            onOpenMultiAccount = {
              activeTab = PrTurboTab.MORE
              moreSub = MoreSubScreen.MULTI_ACCOUNT
            },
            multiAccountReadyCount = multiState.readySlotsCount,
            multiAccountActiveCount = multiState.runningSlotsCount,
            onResetStats = {
              viewModel.resetStats()
              Toast.makeText(context, "Compteurs réinitialisés", Toast.LENGTH_SHORT).show()
            },
            onOpenDonation = { showManualDonation = true },
            onSkipBreak = viewModel::skipCycleBreak,
            modifier = Modifier.fillMaxSize(),
          )
        }
      }

      if (effectiveTab == PrTurboTab.SPEED) {
        Surface(color = palette.bg, modifier = Modifier.fillMaxSize().zIndex(2f)) {
          SpeedSettingsScreen(
            state = state,
            onSpeedChange = viewModel::setSpeedPercent,
            onToggleFastRecognition = viewModel::setFastRecognitionEnabled,
            onToggleUseCustomTimingsMs = viewModel::setUseCustomTimingsMs,
            onUpdateCustomTimingsMs = viewModel::updateCustomTimingsMs,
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
            modifier = Modifier.fillMaxSize(),
          )
        }
      }

      if (effectiveTab == PrTurboTab.MORE) {
        Surface(color = palette.bg, modifier = Modifier.fillMaxSize().zIndex(2f)) {
          when (moreSub) {
            MoreSubScreen.HUB -> MoreHubScreen(
              crashCount = state.crashReports.size,
              unreadNotifications = licenseState.unreadNotifications,
              multiReadyCount = multiState.readySlotsCount,
              onOpenMultiAccount = { moreSub = MoreSubScreen.MULTI_ACCOUNT },
              onOpenChat = { moreSub = MoreSubScreen.CHAT },
              onOpenThemes = { moreSub = MoreSubScreen.THEMES },
              onOpenSupportAi = { moreSub = MoreSubScreen.SUPPORT_AI },
              onOpenLogs = { moreSub = MoreSubScreen.LOGS },
            )
            MoreSubScreen.MULTI_ACCOUNT -> MultiAccountScreen(
              hubState = multiState,
              overlayPermissionGranted = state.isOverlayPermissionGranted,
              onBack = { moreSub = MoreSubScreen.HUB },
              onSelectSlot = viewModel::selectMultiSlot,
              onConnectPr = { idx -> viewModel.openSlotConnect(idx, BaseSlotConnectActivity.TAB_PR) },
              onConnectIg = { idx -> viewModel.openSlotConnect(idx, BaseSlotConnectActivity.TAB_IG) },
              onLaunchAllReady = { viewModel.startAllMultiSlots() },
              onPauseAll = { viewModel.pauseAllMultiSlots() },
              onResumeAll = { viewModel.resumeAllMultiSlots() },
              onStopAll = { viewModel.stopAllMultiSlots() },
              onToggleSlot = viewModel::toggleMultiSlot,
              onStopSlot = viewModel::stopMultiSlot,
              onInspectMyTasks = { idx ->
                viewModel.inspectSlotMyTasks(idx)
                Toast.makeText(context, "Inspection Mes tâches lancée sur N$idx", Toast.LENGTH_SHORT).show()
              },
              onClearSlot = { idx ->
                viewModel.clearMultiSlotSession(idx)
                Toast.makeText(context, "Session N$idx réinitialisée", Toast.LENGTH_SHORT).show()
              },
              onOpenOverlaySettings = viewModel::openOverlaySettings,
              modifier = Modifier.fillMaxSize(),
            )
            MoreSubScreen.CHAT -> ChatScreen(
              licenseState = licenseState,
              onBack = { moreSub = MoreSubScreen.HUB },
            )
            MoreSubScreen.THEMES -> ProfileThemeScreen(
              automationState = state,
              licenseState = licenseState,
              onUpdateCustomization = viewModel::updateCustomization,
              onBack = { moreSub = MoreSubScreen.HUB },
            )
            MoreSubScreen.SUPPORT_AI -> SupportScreen(
              supportViewModel = supportViewModel,
              automationState = state,
              licenseState = licenseState,
              onBack = { moreSub = MoreSubScreen.HUB },
            )
            MoreSubScreen.LOGS -> LogsDiagnosticScreen(
              state = state,
              onToggleDebugLogging = viewModel::setDebugLoggingEnabled,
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
              modifier = Modifier.fillMaxSize(),
            )
          }
        }
      }
    }
  }

  CreatorDonationDialog(
    visible = state.shouldShowDonationPopup || showManualDonation,
    onOpenFacebookPage = { fbUrl ->
      val opened = viewModel.openExternalUrl(fbUrl)
      if (!opened) {
        val copied = viewModel.copyTextToClipboard("Page Facebook PR-Turbo", fbUrl)
        Toast.makeText(
          context,
          if (copied) "Lien Facebook copié ✓" else "Impossible d'ouvrir le lien",
          Toast.LENGTH_SHORT,
        ).show()
      }
    },
    onCopyLink = { fbUrl ->
      val ok = viewModel.copyTextToClipboard("Page Facebook PR-Turbo", fbUrl)
      if (ok) Toast.makeText(context, "Lien Facebook copié ✓", Toast.LENGTH_SHORT).show()
      ok
    },
    onDismiss = {
      showManualDonation = false
      viewModel.dismissDonationPopup()
    },
  )
}

@Composable
private fun MoreHubScreen(
  crashCount: Int,
  unreadNotifications: Int,
  multiReadyCount: Int,
  onOpenMultiAccount: () -> Unit,
  onOpenChat: () -> Unit,
  onOpenThemes: () -> Unit,
  onOpenSupportAi: () -> Unit,
  onOpenLogs: () -> Unit,
) {
  val palette = LocalPrTurboTheme.current
  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(palette.bg)
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 16.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Text("Plus de fonctionnalités", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = palette.textPrimary)
    Text("Multi-compte isolé, communauté, Support IA et diagnostics", fontSize = 12.sp, color = palette.textSecondary)

    HubActionTile(
      icon = Icons.Rounded.Layers,
      title = "Espace Multi-Compte (N1–N4)",
      subtitle = "$multiReadyCount / 4 navigateurs prêts • exécution simultanée en Full Background",
      accent = palette.primary,
      badge = multiReadyCount,
      onClick = onOpenMultiAccount,
      tag = "hub_multi_account_tile",
    )
    HubActionTile(
      icon = Icons.Rounded.ChatBubbleOutline,
      title = "Chat communautaire PR-Turbo",
      subtitle = "Global, messages privés (DM) et groupes avec ton pseudo unique",
      accent = palette.primary,
      badge = 0,
      onClick = onOpenChat,
      tag = "hub_chat_tile",
    )
    HubActionTile(
      icon = Icons.Rounded.Palette,
      title = "Profil, 38 Thèmes & Notifications",
      subtitle = "Avatar emoji, bio synchronisée, dark modes, styles et messages admin",
      accent = palette.amber,
      badge = unreadNotifications,
      onClick = onOpenThemes,
      tag = "hub_themes_tile",
    )
    HubActionTile(
      icon = Icons.Rounded.AutoAwesome,
      title = "Support IA en direct",
      subtitle = "Questions sur les réglages, délais ms, Éco Data et dépannage",
      accent = palette.secondary,
      badge = 0,
      onClick = onOpenSupportAi,
      tag = "hub_support_ai_tile",
    )
    HubActionTile(
      icon = Icons.Rounded.BugReport,
      title = "Logs & Crash Logger",
      subtitle = "Journal DOM / WebView filtrable et rapports de crash complets",
      accent = if (crashCount > 0) palette.danger else palette.secondary,
      badge = crashCount,
      onClick = onOpenLogs,
      tag = "hub_logs_tile",
    )
  }
}

@Composable
private fun HubActionTile(
  icon: ImageVector,
  title: String,
  subtitle: String,
  accent: Color,
  badge: Int,
  onClick: () -> Unit,
  tag: String,
) {
  val palette = LocalPrTurboTheme.current
  Surface(
    shape = RoundedCornerShape(18.dp),
    color = palette.surface,
    border = BorderStroke(1.dp, palette.border),
    modifier = Modifier
      .fillMaxWidth()
      .minimumInteractiveComponentSize()
      .clip(RoundedCornerShape(18.dp))
      .clickable { onClick() }
      .testTag(tag),
  ) {
    Row(
      modifier = Modifier.padding(16.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Box(
        modifier = Modifier.size(44.dp).clip(CircleShape).background(accent.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
      ) {
        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
      }
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)
        Text(subtitle, fontSize = 11.sp, color = palette.textSecondary)
      }
      if (badge > 0) {
        Surface(shape = CircleShape, color = palette.danger) {
          Text(
            badge.coerceAtMost(99).toString(),
            fontSize = 10.sp,
            fontWeight = FontWeight.ExtraBold,
            color = Color.White,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
          )
        }
      }
      Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = palette.textSecondary)
    }
  }
}

@Composable
private fun PrTurboBottomBar(
  activeTab: PrTurboTab,
  isRunning: Boolean,
  moreBadgeCount: Int,
  onSelectTab: (PrTurboTab) -> Unit,
  onCenterPlayPause: () -> Unit,
) {
  val palette = LocalPrTurboTheme.current
  Box(
    modifier = Modifier.fillMaxWidth().navigationBarsPadding(),
    contentAlignment = Alignment.BottomCenter,
  ) {
    Surface(
      color = palette.surface,
      border = BorderStroke(1.dp, palette.border),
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
        BottomTabButton(PrTurboTab.MORE, activeTab == PrTurboTab.MORE, moreBadgeCount, { onSelectTab(PrTurboTab.MORE) }, Modifier.weight(1f))
      }
    }

    FloatingActionButton(
      onClick = onCenterPlayPause,
      containerColor = if (isRunning) palette.amber else palette.primary,
      contentColor = if (isRunning) Color.White else palette.onPrimary,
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
  val palette = LocalPrTurboTheme.current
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
        tint = if (selected) palette.primary else palette.textSecondary,
        modifier = Modifier.size(22.dp),
      )
      if (badgeCount > 0) {
        Surface(
          shape = CircleShape,
          color = palette.danger,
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
      color = if (selected) palette.textPrimary else palette.textSecondary,
    )
  }
}
