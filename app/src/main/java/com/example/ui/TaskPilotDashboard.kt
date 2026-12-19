package com.example.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Help
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.automation.AutomationConfig
import com.example.ui.theme.AFreeBg
import com.example.ui.theme.AFreeBorder
import com.example.ui.theme.AFreeOrange
import com.example.ui.theme.AFreeOrangeDark
import com.example.ui.theme.AFreeOrangeSoft
import com.example.ui.theme.AFreeSurface
import com.example.ui.theme.AFreeTextMuted
import com.example.ui.theme.AFreeTextPrimary

private enum class AFreeTab {
  HOME,
  PERF,
  GUIDE,
  LOGS,
}

@Composable
fun TaskPilotDashboard(viewModel: MainViewModel) {
  val context = LocalContext.current
  val state by viewModel.state.collectAsStateWithLifecycle()
  val analysis by viewModel.powerAnalysis.collectAsStateWithLifecycle()
  var activeTab by rememberSaveable { mutableStateOf(AFreeTab.HOME) }

  BackHandler(enabled = activeTab != AFreeTab.HOME) {
    activeTab = AFreeTab.HOME
  }

  Scaffold(
    containerColor = AFreeBg,
    contentWindowInsets = WindowInsets.safeDrawing,
    bottomBar = {
      AFreeBottomNavBar(
        activeTab = activeTab,
        isRunningAndActive = state.isRunning && !state.isPaused,
        onSelectTab = { activeTab = it },
        onCenterPlayPause = {
          if (!state.isRunning) {
            if (!state.isAccessibilityEnabled) {
              Toast.makeText(context, "Active d'abord l'accessibilité A-Easy-Bot", Toast.LENGTH_SHORT).show()
              viewModel.openAccessibilitySettings(context)
            } else {
              viewModel.startAutomation()
            }
          } else {
            viewModel.togglePause()
          }
        },
      )
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier.fillMaxSize().padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 600.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        // Top Brand Header
        item {
          Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              Surface(
                shape = CircleShape,
                color = AFreeSurface,
                border = BorderStroke(1.dp, AFreeBorder),
                modifier = Modifier.size(40.dp),
              ) {
                Image(
                  painter = painterResource(id = R.drawable.aeasybot_icon_fg_1797624325171),
                  contentDescription = "A-Easy-Bot",
                  contentScale = ContentScale.Crop,
                  modifier = Modifier.fillMaxSize().clip(CircleShape),
                )
              }
              Column {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                  Text(
                    text = "A-Easy-Bot",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = AFreeTextPrimary,
                  )
                  if (AutomationConfig.IS_BETA_RELEASE) {
                    Surface(shape = RoundedCornerShape(99.dp), color = AFreeOrangeSoft) {
                      Text(
                        text = "BÊTA",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = AFreeOrangeDark,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                      )
                    }
                  }
                }
                Text(
                  text = "AFree Shorts • A-E-B 0.0.1-${AutomationConfig.BETA_BUILD_TAG.ifBlank { "beta01" }}",
                  style = MaterialTheme.typography.labelSmall,
                  color = AFreeTextMuted,
                )
              }
            }

            Surface(
              shape = RoundedCornerShape(99.dp),
              color = AFreeSurface,
              border = BorderStroke(1.dp, AFreeBorder),
              modifier =
                Modifier.minimumInteractiveComponentSize()
                  .clip(RoundedCornerShape(99.dp))
                  .clickable { viewModel.showDonationPopup() }
                  .testTag("support_creator_button"),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
              ) {
                Icon(Icons.Rounded.Favorite, contentDescription = null, tint = AFreeOrange, modifier = Modifier.size(15.dp))
                Text("Don", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = AFreeTextPrimary)
              }
            }
          }
        }

        when (activeTab) {
          AFreeTab.HOME -> {
            item {
              AFreeHeroCard(
                state = state,
                onStartOrPause = {
                  if (!state.isRunning) {
                    viewModel.startAutomation()
                  } else {
                    viewModel.togglePause()
                  }
                },
                onStop = { viewModel.stopAutomation() },
                onOpenAFree = { viewModel.openAFree() },
              )
            }
            item {
              AFreeMetricsStrip(
                state = state,
                onResetStats = { viewModel.resetStats() },
              )
            }
            item {
              SessionGoalCard(
                currentLimit = state.likeTargetLimit,
                onSelectLimit = { viewModel.setLikeTargetLimit(it) },
              )
            }
            item {
              SetupChecklistCard(
                state = state,
                onEnableAccessibility = { viewModel.openAccessibilitySettings(context) },
                onEnableOverlay = { viewModel.openOverlaySettings(context) },
                onDisableBatteryOpt = { viewModel.openBatteryOptimizationSettings(context) },
                onOpenAFree = { viewModel.openAFree() },
              )
            }
          }

          AFreeTab.PERF -> {
            item {
              PerformanceSettingsScreen(
                state = state,
                analysis = analysis,
                onPowerChange = { viewModel.setPowerLevelPercent(it) },
                onFastBoostToggle = { viewModel.setFastDetectionBoost(it) },
                onLikeXChange = { viewModel.setLikeButtonXRatio(it) },
                onLikeYChange = { viewModel.setLikeButtonYRatio(it) },
                onAutoDetectHeartToggle = { viewModel.setAutoDetectHeartPosition(it) },
                onRescanHeart = {
                  viewModel.triggerRescanHeart()
                  Toast.makeText(context, "Re-scan auto activé", Toast.LENGTH_SHORT).show()
                },
                onResetCalibration = { viewModel.resetCalibration() },
                onShowOverlayToggle = { viewModel.setShowOverlayWhenIdle(it) },
                onAntiDuplicateToggle = { viewModel.setAntiDuplicateEnabled(it) },
                onAutoRefreshToggle = { viewModel.setAutoRefreshOnStuck(it) },
                onOcrToggle = { viewModel.setOcrEnabled(it) },
                onAntiDetectionConfigChange = { viewModel.setAntiDetectionConfig(it) },
                onRunAnalysis = {
                  viewModel.runSystemPowerAnalysis()
                  Toast.makeText(context, "Analyse terminée", Toast.LENGTH_SHORT).show()
                },
                onApplyRecommended = { pct ->
                  viewModel.applyRecommendedPower(pct)
                  Toast.makeText(context, "Puissance réglée sur $pct%", Toast.LENGTH_SHORT).show()
                },
                onClearMemory = { viewModel.clearVideoMemory() },
              )
            }
          }

          AFreeTab.GUIDE -> {
            item { TutorialScreen() }
          }

          AFreeTab.LOGS -> {
            item {
              LogsDiagnosticScreen(
                logs = state.logs,
                onCopyReport = {
                  val ok = viewModel.copyDiagnosticReport(context)
                  Toast.makeText(context, if (ok) "Diagnostic copié" else "Erreur copie", Toast.LENGTH_SHORT).show()
                },
                onClearLogs = { viewModel.clearLogs() },
              )
            }
          }
        }
      }
    }
  }

  CreatorDonationDialog(
    visible = state.shouldShowDonationPopup,
    onCopyNumber = { num -> viewModel.copyTextToClipboard(context, "Numéro Don", num) },
    onDismiss = { viewModel.dismissDonationPopup() },
  )
}

/**
 * Bottom navigation bar directly echoing AFree's clean white bar with elevated center orange button.
 */
@Composable
private fun AFreeBottomNavBar(
  activeTab: AFreeTab,
  isRunningAndActive: Boolean,
  onSelectTab: (AFreeTab) -> Unit,
  onCenterPlayPause: () -> Unit,
) {
  Surface(
    color = AFreeSurface,
    shadowElevation = 8.dp,
    modifier = Modifier.fillMaxWidth().navigationBarsPadding(),
  ) {
    Column {
      HorizontalDivider(color = AFreeBorder, thickness = 1.dp)
      Box(modifier = Modifier.fillMaxWidth().height(64.dp), contentAlignment = Alignment.Center) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
          horizontalArrangement = Arrangement.SpaceAround,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          NavTabItem(
            label = "Accueil",
            selected = activeTab == AFreeTab.HOME,
            activeIcon = Icons.Rounded.Home,
            inactiveIcon = Icons.Outlined.Home,
            testTag = "nav_home",
            onClick = { onSelectTab(AFreeTab.HOME) },
          )
          NavTabItem(
            label = "Perf",
            selected = activeTab == AFreeTab.PERF,
            activeIcon = Icons.Rounded.Tune,
            inactiveIcon = Icons.Outlined.Tune,
            testTag = "nav_perf",
            onClick = { onSelectTab(AFreeTab.PERF) },
          )
          Spacer(Modifier.width(64.dp))
          NavTabItem(
            label = "Guide",
            selected = activeTab == AFreeTab.GUIDE,
            activeIcon = Icons.Rounded.Help,
            inactiveIcon = Icons.Outlined.HelpOutline,
            testTag = "nav_guide",
            onClick = { onSelectTab(AFreeTab.GUIDE) },
          )
          NavTabItem(
            label = "Logs",
            selected = activeTab == AFreeTab.LOGS,
            activeIcon = Icons.Rounded.ReceiptLong,
            inactiveIcon = Icons.Outlined.ReceiptLong,
            testTag = "nav_logs",
            onClick = { onSelectTab(AFreeTab.LOGS) },
          )
        }

        // Elevated AFree-style circular orange primary button
        Surface(
          shape = CircleShape,
          color = AFreeOrange,
          shadowElevation = 6.dp,
          modifier =
            Modifier.offset(y = (-8).dp)
              .size(56.dp)
              .clip(CircleShape)
              .clickable { onCenterPlayPause() }
              .testTag("bottom_center_play_button"),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = if (isRunningAndActive) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
              contentDescription = if (isRunningAndActive) "Pause" else "Démarrer",
              tint = Color.White,
              modifier = Modifier.size(30.dp),
            )
          }
        }
      }
    }
  }
}

@Composable
private fun NavTabItem(
  label: String,
  selected: Boolean,
  activeIcon: ImageVector,
  inactiveIcon: ImageVector,
  testTag: String,
  onClick: () -> Unit,
) {
  Column(
    modifier =
      Modifier.minimumInteractiveComponentSize()
        .clip(RoundedCornerShape(12.dp))
        .clickable { onClick() }
        .padding(horizontal = 12.dp, vertical = 4.dp)
        .testTag(testTag),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(2.dp),
  ) {
    if (selected) {
      Box(modifier = Modifier.width(22.dp).height(2.5.dp).clip(RoundedCornerShape(99.dp)).background(AFreeOrange))
    } else {
      Spacer(Modifier.height(2.5.dp))
    }
    Icon(
      imageVector = if (selected) activeIcon else inactiveIcon,
      contentDescription = label,
      tint = if (selected) AFreeOrange else AFreeTextMuted,
      modifier = Modifier.size(22.dp),
    )
    Text(
      text = label,
      fontSize = 10.sp,
      fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
      color = if (selected) AFreeOrange else AFreeTextMuted,
    )
  }
}
