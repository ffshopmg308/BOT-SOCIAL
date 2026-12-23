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
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import com.example.ui.theme.PrAmber
import com.example.ui.theme.PrAmberSoft
import com.example.ui.theme.PrBg
import com.example.ui.theme.PrBorder
import com.example.ui.theme.PrCyan
import com.example.ui.theme.PrCyanDark
import com.example.ui.theme.PrCyanSoft
import com.example.ui.theme.PrEmerald
import com.example.ui.theme.PrEmeraldSoft
import com.example.ui.theme.PrNavy
import com.example.ui.theme.PrRed
import com.example.ui.theme.PrRedSoft
import com.example.ui.theme.PrSurface
import com.example.ui.theme.PrSurfaceMuted
import com.example.ui.theme.PrTextPrimary
import com.example.ui.theme.PrTextSecondary

@Composable
fun HomeDashboardCard(
  state: AutomationState,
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
  onResetStats: () -> Unit,
  onOpenDonation: () -> Unit,
  onSkipBreak: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier
      .fillMaxWidth()
      .background(PrBg)
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 16.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    // Hero status card
    Surface(
      shape = RoundedCornerShape(22.dp),
      color = PrNavy,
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
              color = PrCyan,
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
              state.isRunning && !state.isPaused -> PrEmerald
              state.isRunning && state.isPaused -> PrAmber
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
              color = PrCyan,
              fontSize = 10.sp,
              fontWeight = FontWeight.Bold,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
          }
          if (state.cycleBreakEnabled) {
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
            color = PrAmber.copy(alpha = 0.2f),
            border = BorderStroke(1.dp, PrAmber),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = "Pause cycle : ${state.formattedCooldown}",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
              )
              OutlinedButton(
                onClick = onSkipBreak,
                border = BorderStroke(1.dp, PrAmber),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.minimumInteractiveComponentSize().testTag("home_skip_break_button"),
              ) {
                Text("Passer", color = PrAmber, fontSize = 11.sp, fontWeight = FontWeight.Bold)
              }
            }
          }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
          Button(
            onClick = onStartPause,
            colors = ButtonDefaults.buttonColors(
              containerColor = if (state.isRunning && !state.isPaused) PrAmber else PrCyan,
              contentColor = Color.White,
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
              border = BorderStroke(1.dp, PrRed),
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.height(48.dp).minimumInteractiveComponentSize().testTag("home_stop_button"),
            ) {
              Icon(Icons.Rounded.Stop, contentDescription = "Arrêter", tint = PrRed, modifier = Modifier.size(18.dp))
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

        // Quick actions for 100% browser Instagram tab & floating PiP mode
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
          OutlinedButton(
            onClick = onOpenInstagramTab,
            border = BorderStroke(1.dp, PrCyan.copy(alpha = 0.6f)),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.weight(1f).height(48.dp).minimumInteractiveComponentSize().testTag("home_open_ig_tab_button"),
          ) {
            Icon(Icons.Rounded.Language, contentDescription = null, tint = PrCyan, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Onglet IG", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
          }
          OutlinedButton(
            onClick = onEnterPipMode,
            border = BorderStroke(1.dp, PrEmerald.copy(alpha = 0.6f)),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.weight(1f).height(48.dp).minimumInteractiveComponentSize().testTag("home_enter_pip_button"),
          ) {
            Icon(Icons.Rounded.PictureInPictureAlt, contentDescription = null, tint = PrEmerald, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Flottant (PiP)", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
          }
        }
      }
    }

    // Site Mode selector (TurboAbonnés disabled as unstable)
    Surface(
      shape = RoundedCornerShape(18.dp),
      color = PrSurface,
      border = BorderStroke(1.dp, PrBorder),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Plateforme active", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = PrTextPrimary)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = PrCyanSoft,
            border = BorderStroke(1.dp, PrCyan),
            modifier = Modifier
              .weight(1f)
              .minimumInteractiveComponentSize()
              .clip(RoundedCornerShape(12.dp))
              .clickable { onSelectSiteMode(SiteMode.PR_SOCIAL_ONLY) }
              .testTag("site_mode_pr_social_only"),
          ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp)) {
              Text(
                text = "PR Social (actif)",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = PrCyanDark,
                maxLines = 1,
              )
            }
          }
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = PrSurfaceMuted,
            border = BorderStroke(1.dp, PrBorder),
            modifier = Modifier.weight(1f).testTag("site_mode_turbo_disabled"),
          ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp)) {
              Text(
                text = "Turbo désactivé",
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = PrTextSecondary,
                maxLines = 1,
              )
            }
          }
        }
        Text(
          text = "TurboAbonnés est temporairement désactivé (instable).",
          fontSize = 10.sp,
          color = PrTextSecondary,
        )
      }
    }

    // Live Metrics Grid
    Surface(
      shape = RoundedCornerShape(18.dp),
      color = PrSurface,
      border = BorderStroke(1.dp, PrBorder),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Statistiques en direct", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = PrTextPrimary)
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = PrSurfaceMuted,
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .clip(RoundedCornerShape(10.dp))
              .clickable { onResetStats() }
              .testTag("home_reset_stats_button"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Icon(Icons.Rounded.Refresh, contentDescription = null, tint = PrTextSecondary, modifier = Modifier.size(14.dp))
              Text("RAZ", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PrTextSecondary)
            }
          }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
          MetricTile("Abonnements", state.followsDone.toString(), PrCyan, PrCyanSoft, Modifier.weight(1f))
          MetricTile("Likes", state.likesDone.toString(), PrEmerald, PrEmeraldSoft, Modifier.weight(1f))
          MetricTile("Déjà faits", state.alreadyDoneSkipped.toString(), PrAmber, PrAmberSoft, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
          MetricTile("Non-IG bloqués", state.nonIgBlockedCount.toString(), PrTextSecondary, PrSurfaceMuted, Modifier.weight(1f))
          MetricTile("Erreurs", state.errorsCount.toString(), PrRed, PrRedSoft, Modifier.weight(1f))
          MetricTile("Crashs logs", state.crashReports.size.toString(), if (state.crashReports.isEmpty()) PrEmerald else PrRed, if (state.crashReports.isEmpty()) PrEmeraldSoft else PrRedSoft, Modifier.weight(1f))
        }
        if (state.webViewRecoveriesCount > 0 || state.lastTaskLatencyMs > 0L) {
          Text(
            text = "Dernière tâche : ${state.lastTaskLatencyMs}ms • Auto-récupérations WebView : ${state.webViewRecoveriesCount} • Plafond : ${state.tasksInLastHour}/${state.maxTasksPerHour}/h",
            fontSize = 11.sp,
            color = PrTextSecondary,
          )
        }
      }
    }

    // Setup Checklist
    Surface(
      shape = RoundedCornerShape(18.dp),
      color = PrSurface,
      border = BorderStroke(1.dp, PrBorder),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Préparation & protections", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = PrTextPrimary)
        SetupCheckRow(
          icon = Icons.Rounded.Language,
          title = "Instagram intégré (${state.activeInstagramPackageLabel})",
          subtitle = if (state.useEmbeddedInstagram) {
            "Actif : connecte-toi 1 fois dans l'onglet IG (zéro IG Lite requis)"
          } else {
            "Désactivé : mode externe IG Lite / Instagram utilisé"
          },
          ok = state.useEmbeddedInstagram,
          onClick = onOpenInstagramTab,
          tag = "setup_embedded_ig_row",
        )
        SetupCheckRow(
          icon = Icons.Rounded.PictureInPictureAlt,
          title = "Mode flottant (PiP) & Vue Double",
          subtitle = "Surveille les tâches et Instagram en faisant autre chose",
          ok = true,
          onClick = onEnterPipMode,
          tag = "setup_pip_row",
        )
        SetupCheckRow(
          icon = Icons.Rounded.AccessibilityNew,
          title = "Pont Accessibilité (optionnel)",
          subtitle = if (state.isAccessibilityEnabled) {
            "Actif (secours externe IG Lite prêt)"
          } else if (state.useEmbeddedInstagram) {
            "Non requis en mode 100 % navigateur"
          } else {
            "Requis pour cliquer S'abonner / Like hors navigateur"
          },
          ok = state.isAccessibilityEnabled || state.useEmbeddedInstagram,
          onClick = onOpenAccessibility,
          tag = "setup_accessibility_row",
        )
        SetupCheckRow(
          icon = Icons.Rounded.Download,
          title = "Instagram Lite (secours externe)",
          subtitle = if (state.hasAnyInstagramApp) "Détecté en secours" else "Optionnel si le mode intégré est actif",
          ok = state.hasAnyInstagramApp || state.useEmbeddedInstagram,
          onClick = onOpenIgStore,
          tag = "setup_ig_row",
        )
        SetupCheckRow(
          icon = Icons.Rounded.Layers,
          title = "Fenêtre flottante (HUD)",
          subtitle = if (state.isOverlayPermissionGranted) "Autorisée" else "Optionnel : mini compteur hors appli",
          ok = state.isOverlayPermissionGranted,
          onClick = onOpenOverlay,
          tag = "setup_overlay_row",
        )
        SetupCheckRow(
          icon = Icons.Rounded.BatteryChargingFull,
          title = "Batterie non restreinte",
          subtitle = if (state.isBatteryOptimizationIgnored) "Protégé contre l'arrêt Android" else "Recommandé pour éviter les coupures",
          ok = state.isBatteryOptimizationIgnored,
          onClick = onOpenBattery,
          tag = "setup_battery_row",
        )
        SetupCheckRow(
          icon = Icons.Rounded.BugReport,
          title = "Journal des crashs (${state.crashReports.size})",
          subtitle = "Voir, copier ou partager tous les crashs et logs DOM",
          ok = state.crashReports.isEmpty(),
          onClick = onOpenLogs,
          tag = "setup_crash_logs_row",
        )
      }
    }

    // Safety guarantees card
    Surface(
      shape = RoundedCornerShape(18.dp),
      color = PrEmeraldSoft,
      border = BorderStroke(1.dp, PrEmerald.copy(alpha = 0.3f)),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(
        modifier = Modifier.padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
      ) {
        Icon(Icons.Rounded.Shield, contentDescription = null, tint = PrEmerald, modifier = Modifier.size(20.dp))
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
          Text("Sécurité & anti-erreurs intégrées", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = PrTextPrimary)
          Text(
            text = "• Filtre strict Instagram (bloque TikTok, YouTube, etc.)\n• Protection anti-délike / anti-désabonnement\n• Pause auto sur Captcha / Cloudflare / Login\n• Récupération auto si le navigateur plante\n• Aucun mot de passe stocké (cookies locaux)",
            fontSize = 11.sp,
            color = PrTextSecondary,
            lineHeight = 16.sp,
          )
        }
      }
    }

    // Support creator button
    OutlinedButton(
      onClick = onOpenDonation,
      border = BorderStroke(1.dp, PrBorder),
      shape = RoundedCornerShape(14.dp),
      modifier = Modifier.fillMaxWidth().height(48.dp).minimumInteractiveComponentSize().testTag("home_donation_button"),
    ) {
      Icon(Icons.Rounded.Favorite, contentDescription = null, tint = PrRed, modifier = Modifier.size(16.dp))
      Spacer(Modifier.width(8.dp))
      Text("Soutenir le créateur", color = PrTextPrimary, fontWeight = FontWeight.SemiBold)
    }

    Spacer(Modifier.height(12.dp))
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
  Surface(shape = RoundedCornerShape(12.dp), color = bg, modifier = modifier) {
    Column(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Text(text = value, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = accent)
      Text(text = label, fontSize = 10.sp, fontWeight = FontWeight.Medium, color = PrTextSecondary, maxLines = 1)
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
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = PrSurfaceMuted,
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
        modifier = Modifier.size(34.dp).clip(CircleShape).background(if (ok) PrEmeraldSoft else PrAmberSoft),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = if (ok) Icons.Rounded.CheckCircle else icon,
          contentDescription = null,
          tint = if (ok) PrEmerald else PrAmber,
          modifier = Modifier.size(18.dp),
        )
      }
      Column(modifier = Modifier.weight(1f)) {
        Text(text = title, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PrTextPrimary)
        Text(text = subtitle, fontSize = 11.sp, color = PrTextSecondary, maxLines = 1)
      }
      Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = PrTextSecondary, modifier = Modifier.size(18.dp))
    }
  }
}
