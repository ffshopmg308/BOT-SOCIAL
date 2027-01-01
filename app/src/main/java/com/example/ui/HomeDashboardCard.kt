package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Engineering
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.automation.AutomationPhase
import com.example.automation.AutomationState
import com.example.automation.SiteMode
import com.example.licensing.LicenseState
import com.example.ui.theme.LocalPrTurboTheme
import com.example.ui.theme.PrNavy

@Composable
fun HomeDashboardCard(
  state: AutomationState,
  licenseState: LicenseState = LicenseState(),
  onStartPause: () -> Unit,
  onStop: () -> Unit,
  onOpenBrowser: () -> Unit,
  onOpenInstagramTab: () -> Unit = {},
  onEnterPipMode: () -> Unit = {},
  onSelectSiteMode: (SiteMode) -> Unit,
  onOpenAccessibility: () -> Unit,
  onOpenOverlay: () -> Unit,
  onOpenBattery: () -> Unit,
  onOpenIgStore: () -> Unit,
  onOpenLogs: () -> Unit,
  onOpenChat: () -> Unit = {},
  onOpenThemes: () -> Unit = {},
  onOpenSupportAi: () -> Unit = {},
  onOpenMultiAccount: () -> Unit = {},
  multiAccountReadyCount: Int = 0,
  multiAccountActiveCount: Int = 0,
  onResetStats: () -> Unit,
  onOpenDonation: () -> Unit,
  onSkipBreak: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val palette = LocalPrTurboTheme.current

  Column(
    modifier = modifier
      .fillMaxWidth()
      .background(palette.bg)
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 16.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    // Maintenance warning banner
    if (licenseState.maintenanceActive) {
      Surface(
        shape = RoundedCornerShape(16.dp),
        color = palette.amberSoft,
        border = BorderStroke(1.dp, palette.amber),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier.padding(12.dp),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(Icons.Rounded.Engineering, contentDescription = null, tint = palette.amber, modifier = Modifier.size(22.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text("Maintenance serveur en cours", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = palette.textPrimary)
            Text(
              licenseState.maintenanceMessage.ifBlank { "Les bots actifs seront réactivés automatiquement après la maintenance." },
              fontSize = 11.sp,
              color = palette.textSecondary,
            )
          }
        }
      }
    }

    // Unread admin notifications banner
    if (licenseState.unreadNotifications > 0) {
      Surface(
        shape = RoundedCornerShape(16.dp),
        color = palette.primarySoft,
        border = BorderStroke(1.dp, palette.primary),
        modifier = Modifier
          .fillMaxWidth()
          .minimumInteractiveComponentSize()
          .clip(RoundedCornerShape(16.dp))
          .clickable { onOpenThemes() }
          .testTag("home_unread_notifications_banner"),
      ) {
        Row(
          modifier = Modifier.padding(12.dp),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(Icons.Rounded.NotificationsActive, contentDescription = null, tint = palette.primary, modifier = Modifier.size(20.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              "${licenseState.unreadNotifications} message(s) non lu(s) de l'admin",
              fontWeight = FontWeight.Bold,
              fontSize = 12.sp,
              color = palette.textPrimary,
            )
            Text("Appuie pour ouvrir la boîte de réception", fontSize = 10.sp, color = palette.textSecondary)
          }
          Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = palette.primary)
        }
      }
    }

    // Hero status card
    Surface(
      shape = RoundedCornerShape(22.dp),
      color = if (palette.isDark) palette.surfaceHigh else PrNavy,
      border = if (palette.isDark) BorderStroke(1.dp, palette.border) else null,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = state.activeSite.label,
              color = palette.primaryLight,
              fontSize = 12.sp,
              fontWeight = FontWeight.Bold,
            )
            Text(
              text = state.phase.label,
              color = Color.White,
              fontSize = 20.sp,
              fontWeight = FontWeight.ExtraBold,
            )
          }
          Surface(
            shape = RoundedCornerShape(99.dp),
            color = when {
              state.isRunning && !state.isPaused -> palette.secondary
              state.isRunning && state.isPaused -> palette.amber
              else -> Color(0xFF334155)
            },
          ) {
            Text(
              text = when {
                state.isRunning && !state.isPaused -> "ACTIF"
                state.isRunning && state.isPaused -> "PAUSE"
                else -> "PRÊT"
              },
              color = Color.White,
              fontSize = 11.sp,
              fontWeight = FontWeight.Bold,
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
            )
          }
        }

        Text(
          text = state.hudTelemetry,
          color = Color(0xFFCBD5E1),
          fontSize = 12.sp,
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
          Surface(shape = RoundedCornerShape(99.dp), color = Color(0xFF1E293B)) {
            Text(
              text = if (state.followOnlyMode) "Abonnements seuls" else "Abonnements + Likes",
              color = palette.primaryLight,
              fontSize = 10.sp,
              fontWeight = FontWeight.Bold,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
          }
          if (state.useCustomTimingsMs) {
            Surface(shape = RoundedCornerShape(99.dp), color = Color(0xFF1E293B)) {
              Text(
                text = "Manuel ms",
                color = palette.amber,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
              )
            }
          } else if (state.cycleBreakEnabled) {
            Surface(shape = RoundedCornerShape(99.dp), color = Color(0xFF1E293B)) {
              Text(
                text = "Cycle : ${state.tasksInCurrentCycle}/${state.cycleMaxTasks} • Pause ${state.cycleBreakMinutes}m",
                color = Color(0xFFE2E8F0),
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
              )
            }
          }
        }

        if (state.phase == AutomationPhase.COOLING_DOWN && state.cooldownRemainingSec > 0) {
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = palette.amber.copy(alpha = 0.2f),
            border = BorderStroke(1.dp, palette.amber),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text("Pause cycle : ${state.formattedCooldown}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
              OutlinedButton(
                onClick = onSkipBreak,
                border = BorderStroke(1.dp, palette.amber),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.minimumInteractiveComponentSize().testTag("home_skip_break_button"),
              ) {
                Text("Passer", color = palette.amber, fontSize = 11.sp, fontWeight = FontWeight.Bold)
              }
            }
          }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
          Button(
            onClick = onStartPause,
            colors = ButtonDefaults.buttonColors(
              containerColor = if (state.isRunning && !state.isPaused) palette.amber else palette.primary,
              contentColor = if (state.isRunning && !state.isPaused) Color.White else palette.onPrimary,
            ),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.weight(1f).height(48.dp).minimumInteractiveComponentSize().testTag("home_play_pause_button"),
          ) {
            Icon(
              imageVector = if (state.isRunning && !state.isPaused) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
              text = when {
                state.isRunning && !state.isPaused -> "Pause"
                state.isRunning && state.isPaused -> "Reprendre"
                else -> "Démarrer"
              },
              fontWeight = FontWeight.Bold,
            )
          }

          if (state.isRunning) {
            OutlinedButton(
              onClick = onStop,
              border = BorderStroke(1.dp, palette.danger),
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.height(48.dp).minimumInteractiveComponentSize().testTag("home_stop_button"),
            ) {
              Icon(Icons.Rounded.Stop, contentDescription = "Arrêter", tint = palette.danger, modifier = Modifier.size(18.dp))
            }
          }

          OutlinedButton(
            onClick = onOpenBrowser,
            border = BorderStroke(1.dp, Color(0xFF334155)),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.height(48.dp).minimumInteractiveComponentSize().testTag("home_open_browser_button"),
          ) {
            Icon(Icons.Rounded.Language, contentDescription = "Navigateur", tint = Color.White, modifier = Modifier.size(18.dp))
          }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
          OutlinedButton(
            onClick = onOpenInstagramTab,
            border = BorderStroke(1.dp, palette.primaryLight.copy(alpha = 0.6f)),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.weight(1f).height(48.dp).minimumInteractiveComponentSize().testTag("home_open_ig_tab_button"),
          ) {
            Icon(Icons.Rounded.Language, contentDescription = null, tint = palette.primaryLight, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Onglet IG", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
          }
          OutlinedButton(
            onClick = onEnterPipMode,
            border = BorderStroke(1.dp, palette.secondary.copy(alpha = 0.6f)),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.weight(1f).height(48.dp).minimumInteractiveComponentSize().testTag("home_enter_pip_button"),
          ) {
            Icon(Icons.Rounded.PictureInPictureAlt, contentDescription = null, tint = palette.secondary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Flottant (PiP)", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
          }
        }
      }
    }

    if (state.myTasksSnapshot.hasData) {
      val mt = state.myTasksSnapshot
      Surface(
        shape = RoundedCornerShape(16.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.border),
        modifier = Modifier.fillMaxWidth().testTag("home_my_tasks_card"),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "Mes tâches (PR Social)",
              color = palette.textPrimary,
              fontSize = 13.sp,
              fontWeight = FontWeight.ExtraBold,
            )
            if (mt.lifetimeEarningsText.isNotBlank()) {
              Surface(shape = RoundedCornerShape(99.dp), color = palette.secondarySoft) {
                Text(
                  text = "Total : ${mt.lifetimeEarningsText}",
                  color = palette.secondary,
                  fontSize = 11.sp,
                  fontWeight = FontWeight.ExtraBold,
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
              }
            }
          }
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            MiniStatPill("Vérif.", "${mt.verifyingCount}", palette.amber, Modifier.weight(1f))
            MiniStatPill("Payées", "${mt.paidCount}", palette.secondary, Modifier.weight(1f))
            MiniStatPill("Rejet.", "${mt.rejectedCount}", palette.danger, Modifier.weight(1f))
            MiniStatPill("Auj.", mt.todayEarningsText.ifBlank { "—" }, palette.primary, Modifier.weight(1f))
          }
        }
      }
    }

    // Espace Multi-Compte (N1-N4) Full Background entry banner
    Surface(
      shape = RoundedCornerShape(16.dp),
      color = palette.primarySoft,
      border = BorderStroke(1.dp, palette.primary),
      modifier = Modifier
        .fillMaxWidth()
        .minimumInteractiveComponentSize()
        .clip(RoundedCornerShape(16.dp))
        .clickable { onOpenMultiAccount() }
        .testTag("home_open_multi_account"),
    ) {
      Row(
        modifier = Modifier.padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(Icons.Rounded.Layers, contentDescription = null, tint = palette.primary, modifier = Modifier.size(22.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text("Espace Multi-Compte (N1–N4)", fontWeight = FontWeight.ExtraBold, fontSize = 13.sp, color = palette.textPrimary)
          Text(
            if (multiAccountActiveCount > 0) "$multiAccountActiveCount navigateur(s) actif(s) en Full Background"
            else "$multiAccountReadyCount / 4 navigateurs isolés prêts",
            fontSize = 11.sp,
            color = palette.textSecondary,
          )
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = palette.primary)
      }
    }

    if (state.isRunning && multiAccountActiveCount > 0) {
      Surface(
        shape = RoundedCornerShape(14.dp),
        color = palette.amberSoft,
        border = BorderStroke(1.dp, palette.amber.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth().testTag("home_solo_multi_overlap_warning"),
      ) {
        Text(
          text = "Attention : le Bot Solo et $multiAccountActiveCount navigateur(s) N1–N4 tournent en même temps. Vérifie qu'ils n'utilisent pas le même compte PR Social / Instagram.",
          fontSize = 11.sp,
          color = palette.textPrimary,
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
        )
      }
    }

    // Quick-access 2x2 hub cards
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
      QuickFeatureCard(Icons.Rounded.ChatBubbleOutline, "Chat", "Global / DM / Groupe", palette.primary, onOpenChat, "home_quick_chat", Modifier.weight(1f))
      QuickFeatureCard(Icons.Rounded.Palette, "Profil & 38 Thèmes", "Style & messages admin", palette.amber, onOpenThemes, "home_quick_themes", Modifier.weight(1f))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
      QuickFeatureCard(Icons.Rounded.AutoAwesome, "Support IA", "Aide PR-Turbo en direct", palette.secondary, onOpenSupportAi, "home_quick_support_ai", Modifier.weight(1f))
      QuickFeatureCard(Icons.Rounded.BugReport, "Logs (${state.crashReports.size})", "Diagnostic & crashs", if (state.crashReports.isEmpty()) palette.secondary else palette.danger, onOpenLogs, "home_quick_logs", Modifier.weight(1f))
    }

    // Site Mode selector
    Surface(
      shape = RoundedCornerShape(18.dp),
      color = palette.surface,
      border = BorderStroke(1.dp, palette.border),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Plateforme active", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = palette.textPrimary)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = palette.primarySoft,
            border = BorderStroke(1.dp, palette.primary),
            modifier = Modifier
              .weight(1f)
              .minimumInteractiveComponentSize()
              .clip(RoundedCornerShape(12.dp))
              .clickable { onSelectSiteMode(SiteMode.PR_SOCIAL_ONLY) }
              .testTag("site_mode_pr_social_only"),
          ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp)) {
              Text("PR Social (actif)", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.primary, maxLines = 1)
            }
          }
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = palette.surfaceHigh,
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier.weight(1f).testTag("site_mode_turbo_disabled"),
          ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp)) {
              Text("Turbo désactivé", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = palette.textSecondary, maxLines = 1)
            }
          }
        }
        Text("TurboAbonnés est temporairement désactivé (instable).", fontSize = 10.sp, color = palette.textSecondary)
      }
    }

    // Live Metrics Grid
    Surface(
      shape = RoundedCornerShape(18.dp),
      color = palette.surface,
      border = BorderStroke(1.dp, palette.border),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Statistiques en direct", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = palette.textPrimary)
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = palette.surfaceHigh,
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .clip(RoundedCornerShape(10.dp))
              .clickable { onResetStats() }
              .testTag("home_reset_stats_button"),
          ) {
            Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
              Icon(Icons.Rounded.Refresh, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(14.dp))
              Text("RAZ", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = palette.textSecondary)
            }
          }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
          MetricTile("Abonnements", state.followsDone.toString(), palette.primary, palette.primarySoft, Modifier.weight(1f))
          MetricTile("Likes", state.likesDone.toString(), palette.secondary, palette.secondarySoft, Modifier.weight(1f))
          MetricTile("Déjà faits", state.alreadyDoneSkipped.toString(), palette.amber, palette.amberSoft, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
          MetricTile("Non-IG bloqués", state.nonIgBlockedCount.toString(), palette.textSecondary, palette.surfaceHigh, Modifier.weight(1f))
          MetricTile("Erreurs", state.errorsCount.toString(), palette.danger, palette.dangerSoft, Modifier.weight(1f))
          MetricTile("Crashs logs", state.crashReports.size.toString(), if (state.crashReports.isEmpty()) palette.secondary else palette.danger, if (state.crashReports.isEmpty()) palette.secondarySoft else palette.dangerSoft, Modifier.weight(1f))
        }
      }
    }

    // Setup Checklist
    Surface(
      shape = RoundedCornerShape(18.dp),
      color = palette.surface,
      border = BorderStroke(1.dp, palette.border),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Préparation & protections", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = palette.textPrimary)
        SetupCheckRow(Icons.Rounded.Language, "Instagram intégré (${state.activeInstagramPackageLabel})", if (state.useEmbeddedInstagram) "Actif : zéro IG Lite requis" else "Mode externe IG Lite / Instagram", state.useEmbeddedInstagram, onOpenInstagramTab, "setup_embedded_ig_row")
        SetupCheckRow(Icons.Rounded.PictureInPictureAlt, "Mode flottant (PiP) & Vue Double", "Surveille les tâches et Instagram en continu", true, onEnterPipMode, "setup_pip_row")
        SetupCheckRow(Icons.Rounded.AccessibilityNew, "Pont Accessibilité (optionnel)", if (state.isAccessibilityEnabled) "Actif" else if (state.useEmbeddedInstagram) "Non requis en mode intégré" else "Requis hors navigateur", state.isAccessibilityEnabled || state.useEmbeddedInstagram, onOpenAccessibility, "setup_accessibility_row")
        SetupCheckRow(Icons.Rounded.Download, "Instagram Lite (secours externe)", if (state.hasAnyInstagramApp) "Détecté" else "Optionnel en mode intégré", state.hasAnyInstagramApp || state.useEmbeddedInstagram, onOpenIgStore, "setup_ig_row")
        SetupCheckRow(Icons.Rounded.Layers, "Fenêtre flottante (HUD)", if (state.isOverlayPermissionGranted) "Autorisée" else "Optionnel : mini compteur hors appli", state.isOverlayPermissionGranted, onOpenOverlay, "setup_overlay_row")
        SetupCheckRow(Icons.Rounded.BatteryChargingFull, "Batterie non restreinte", if (state.isBatteryOptimizationIgnored) "Protégé contre l'arrêt Android" else "Recommandé pour éviter les coupures", state.isBatteryOptimizationIgnored, onOpenBattery, "setup_battery_row")
        SetupCheckRow(Icons.Rounded.BugReport, "Journal des crashs (${state.crashReports.size})", "Voir, copier ou partager tous les crashs et logs DOM", state.crashReports.isEmpty(), onOpenLogs, "setup_crash_logs_row")
      }
    }

    // Security card
    Surface(
      shape = RoundedCornerShape(18.dp),
      color = palette.secondarySoft,
      border = BorderStroke(1.dp, palette.secondary.copy(alpha = 0.35f)),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(modifier = Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
        Icon(Icons.Rounded.Shield, contentDescription = null, tint = palette.secondary, modifier = Modifier.size(20.dp))
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
          Text("Sécurité & anti-erreurs intégrées", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = palette.textPrimary)
          Text(
            text = "• Coffre Keystore AES-256-GCM pour la session\n• Empreinte appareil anonymisée SHA-256\n• HTTPS uniquement & code d'activation masqué\n• Filtre strict Instagram + anti-délike / anti-désabonnement\n• Pause auto Captcha / Cloudflare / Login",
            fontSize = 11.sp,
            color = palette.textSecondary,
            lineHeight = 16.sp,
          )
        }
      }
    }

    OutlinedButton(
      onClick = onOpenDonation,
      border = BorderStroke(1.dp, palette.border),
      shape = RoundedCornerShape(14.dp),
      modifier = Modifier.fillMaxWidth().height(48.dp).minimumInteractiveComponentSize().testTag("home_donation_button"),
    ) {
      Icon(Icons.Rounded.Favorite, contentDescription = null, tint = palette.danger, modifier = Modifier.size(16.dp))
      Spacer(Modifier.width(8.dp))
      Text("Soutenir le créateur", color = palette.textPrimary, fontWeight = FontWeight.SemiBold)
    }

    Spacer(Modifier.height(12.dp))
  }
}

@Composable
private fun QuickFeatureCard(
  icon: ImageVector,
  title: String,
  subtitle: String,
  accent: Color,
  onClick: () -> Unit,
  tag: String,
  modifier: Modifier = Modifier,
) {
  val palette = LocalPrTurboTheme.current
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = palette.surface,
    border = BorderStroke(1.dp, palette.border),
    modifier = modifier
      .minimumInteractiveComponentSize()
      .clip(RoundedCornerShape(16.dp))
      .clickable { onClick() }
      .testTag(tag),
  ) {
    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
      Box(
        modifier = Modifier.size(34.dp).clip(CircleShape).background(accent.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
      ) {
        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
      }
      Text(title, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary, maxLines = 1)
      Text(subtitle, fontSize = 10.sp, color = palette.textSecondary, maxLines = 1)
    }
  }
}

@Composable
private fun MetricTile(
  label: String,
  value: String,
  accent: Color,
  bg: Color,
  modifier: Modifier = Modifier,
) {
  val palette = LocalPrTurboTheme.current
  Surface(shape = RoundedCornerShape(12.dp), color = bg, modifier = modifier) {
    Column(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Text(text = value, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = accent)
      Text(text = label, fontSize = 10.sp, fontWeight = FontWeight.Medium, color = palette.textSecondary, maxLines = 1)
    }
  }
}

@Composable
private fun SetupCheckRow(
  icon: ImageVector,
  title: String,
  subtitle: String,
  ok: Boolean,
  onClick: () -> Unit,
  tag: String,
) {
  val palette = LocalPrTurboTheme.current
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = palette.surfaceHigh,
    modifier = Modifier
      .fillMaxWidth()
      .minimumInteractiveComponentSize()
      .clip(RoundedCornerShape(12.dp))
      .clickable { onClick() }
      .testTag(tag),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Box(
        modifier = Modifier.size(34.dp).clip(CircleShape).background(if (ok) palette.secondarySoft else palette.amberSoft),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = if (ok) Icons.Rounded.CheckCircle else icon,
          contentDescription = null,
          tint = if (ok) palette.secondary else palette.amber,
          modifier = Modifier.size(18.dp),
        )
      }
      Column(modifier = Modifier.weight(1f)) {
        Text(text = title, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)
        Text(text = subtitle, fontSize = 11.sp, color = palette.textSecondary, maxLines = 1)
      }
      Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(18.dp))
    }
  }
}

@Composable
private fun MiniStatPill(
  label: String,
  value: String,
  accent: Color,
  modifier: Modifier = Modifier,
) {
  val palette = LocalPrTurboTheme.current
  Surface(
    shape = RoundedCornerShape(10.dp),
    color = palette.bgSecondary,
    border = BorderStroke(1.dp, accent.copy(alpha = 0.28f)),
    modifier = modifier,
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 6.dp, vertical = 7.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Text(
        text = value,
        color = accent,
        fontSize = 12.sp,
        fontWeight = FontWeight.ExtraBold,
        maxLines = 1,
      )
      Text(
        text = label,
        color = palette.textMuted,
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
      )
    }
  }
}

