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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.automation.AutomationState
import com.example.automation.PrTurboSpeedEngine
import com.example.ui.theme.PrBg
import com.example.ui.theme.PrBorder
import com.example.ui.theme.PrCyan
import com.example.ui.theme.PrCyanDark
import com.example.ui.theme.PrCyanSoft
import com.example.ui.theme.PrEmerald
import com.example.ui.theme.PrEmeraldSoft
import com.example.ui.theme.PrNavy
import com.example.ui.theme.PrRed
import com.example.ui.theme.PrSurface
import com.example.ui.theme.PrSurfaceMuted
import com.example.ui.theme.PrTextPrimary
import com.example.ui.theme.PrTextSecondary
import kotlin.math.roundToInt

private data class SpeedPreset(val label: String, val percent: Int)

private val SPEED_PRESETS = listOf(
  SpeedPreset("Éco", 50),
  SpeedPreset("Humain", 100),
  SpeedPreset("Turbo", 160),
  SpeedPreset("x2", 220),
  SpeedPreset("x3", 300),
)

@Composable
fun SpeedSettingsScreen(
  state: AutomationState,
  onSpeedChange: (Int) -> Unit,
  onToggleJitter: (Boolean) -> Unit,
  onToggleAutoSwitch: (Boolean) -> Unit,
  onToggleSkipComments: (Boolean) -> Unit,
  onToggleEmbeddedInstagram: (Boolean) -> Unit,
  onTogglePreferIgLite: (Boolean) -> Unit,
  onHourlyCapChange: (Int) -> Unit,
  onToggleOverlayIdle: (Boolean) -> Unit,
  onToggleHideOverlayInsideApp: (Boolean) -> Unit,
  onClearCookies: () -> Unit,
  onResetStats: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val timings = state.timings

  Column(
    modifier = modifier
      .fillMaxWidth()
      .background(PrBg)
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 16.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    // Speed Header & Slider Card
    Surface(
      shape = RoundedCornerShape(20.dp),
      color = PrSurface,
      border = BorderStroke(1.dp, PrBorder),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.Speed, contentDescription = null, tint = PrCyan, modifier = Modifier.size(22.dp))
            Column {
              Text("Vitesse d'exécution", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = PrTextPrimary)
              Text("Réglage de 40 % à 300 % (mode Hyper x3)", fontSize = 11.sp, color = PrTextSecondary)
            }
          }
          Surface(shape = RoundedCornerShape(99.dp), color = PrCyanSoft) {
            Text(
              text = "${state.speedPercent}% • ${timings.modeLabel}",
              color = PrCyanDark,
              fontWeight = FontWeight.Bold,
              fontSize = 11.sp,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            )
          }
        }

        Slider(
          value = state.speedPercent.toFloat(),
          onValueChange = { onSpeedChange(it.roundToInt()) },
          valueRange = PrTurboSpeedEngine.MIN_SPEED_PERCENT.toFloat()..PrTurboSpeedEngine.MAX_SPEED_PERCENT.toFloat(),
          colors = SliderDefaults.colors(
            thumbColor = PrCyan,
            activeTrackColor = PrCyan,
            inactiveTrackColor = PrSurfaceMuted,
          ),
          modifier = Modifier.fillMaxWidth().testTag("speed_percent_slider"),
        )

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
          SPEED_PRESETS.forEach { preset ->
            val active = kotlin.math.abs(state.speedPercent - preset.percent) <= 8
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = if (active) PrNavy else PrSurfaceMuted,
              modifier = Modifier
                .weight(1f)
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(10.dp))
                .clickable { onSpeedChange(preset.percent) }
                .testTag("speed_preset_${preset.percent}"),
            ) {
              Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 8.dp, horizontal = 2.dp)) {
                Text(
                  text = preset.label,
                  fontSize = 11.sp,
                  fontWeight = FontWeight.Bold,
                  color = if (active) Color.White else PrTextPrimary,
                  maxLines = 1,
                )
              }
            }
          }
        }

        // Live timing pills
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
          TimingPill("Scan DOM", "${timings.domScanIntervalMs}ms", Modifier.weight(1f))
          TimingPill("Attente IG", "${timings.igLoadWaitMs}ms", Modifier.weight(1f))
          TimingPill("Vérif", "${timings.igVerifyDelayMs}ms", Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
          TimingPill("Watchdog", "${timings.igTimeoutMs / 1000}s", Modifier.weight(1f))
          TimingPill("Retour", "${timings.returnToBrowserDelayMs}ms", Modifier.weight(1f))
          TimingPill("Variation", "±${timings.jitterPercent}%", Modifier.weight(1f))
        }
      }
    }

    // Hourly Cap Card
    Surface(
      shape = RoundedCornerShape(20.dp),
      color = PrSurface,
      border = BorderStroke(1.dp, PrBorder),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text("Plafond de sécurité horaire", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = PrTextPrimary)
            Text("Pause auto de 60s si atteint pour protéger ton compte", fontSize = 11.sp, color = PrTextSecondary)
          }
          Surface(shape = RoundedCornerShape(10.dp), color = PrEmeraldSoft) {
            Text(
              text = "${state.maxTasksPerHour}/h",
              color = PrEmerald,
              fontWeight = FontWeight.ExtraBold,
              fontSize = 12.sp,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            )
          }
        }

        Slider(
          value = state.maxTasksPerHour.toFloat(),
          onValueChange = { onHourlyCapChange(((it / 10f).roundToInt()) * 10) },
          valueRange = PrTurboSpeedEngine.MIN_HOURLY_CAP.toFloat()..PrTurboSpeedEngine.MAX_HOURLY_CAP.toFloat(),
          colors = SliderDefaults.colors(
            thumbColor = PrEmerald,
            activeTrackColor = PrEmerald,
            inactiveTrackColor = PrSurfaceMuted,
          ),
          modifier = Modifier.fillMaxWidth().testTag("hourly_cap_slider"),
        )
        Text(
          text = "Effectuées sur la dernière heure : ${state.tasksInLastHour}/${state.maxTasksPerHour}",
          fontSize = 11.sp,
          color = PrTextSecondary,
        )
      }
    }

    // Behavior Toggles
    Surface(
      shape = RoundedCornerShape(20.dp),
      color = PrSurface,
      border = BorderStroke(1.dp, PrBorder),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Comportement & protections", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = PrTextPrimary)
        SettingToggleRow(
          title = "Variation humaine (anti-bot)",
          subtitle = "Ajoute des micro-délais naturels autour de chaque action",
          checked = state.humanJitterEnabled,
          onCheckedChange = onToggleJitter,
          tag = "toggle_human_jitter",
        )
        SettingToggleRow(
          title = "Bascule auto PR Social ↔ Turbo",
          subtitle = "Change de site automatiquement quand il n'y a plus de tâches (mode Les deux)",
          checked = state.autoSwitchOnNoTasks,
          onCheckedChange = onToggleAutoSwitch,
          tag = "toggle_auto_switch",
        )
        SettingToggleRow(
          title = "Ignorer les tâches Commentaire",
          subtitle = "Évite de bloquer sur les tâches qui demandent d'écrire un texte",
          checked = state.skipComments,
          onCheckedChange = onToggleSkipComments,
          tag = "toggle_skip_comments",
        )
        SettingToggleRow(
          title = "Instagram 100 % navigateur (recommandé)",
          subtitle = "Exécute Follow / Like dans l'onglet IG intégré avec Vue Double et mode flottant PiP",
          checked = state.useEmbeddedInstagram,
          onCheckedChange = onToggleEmbeddedInstagram,
          tag = "toggle_embedded_instagram",
        )
        SettingToggleRow(
          title = "Prioriser Instagram Lite (secours)",
          subtitle = "Utilisé uniquement si le mode 100 % navigateur est désactivé",
          checked = state.preferIgLite,
          onCheckedChange = onTogglePreferIgLite,
          tag = "toggle_prefer_ig_lite",
        )
        SettingToggleRow(
          title = "Afficher la fenêtre flottante au repos",
          subtitle = "Garde le mini HUD prêt même en pause",
          checked = state.showOverlayWhenIdle,
          onCheckedChange = onToggleOverlayIdle,
          tag = "toggle_overlay_idle",
        )
        SettingToggleRow(
          title = "Masquer le HUD dans PR-Turbo",
          subtitle = "Ne gêne plus la barre du navigateur ni les logs ; visible sur IG Lite",
          checked = state.hideOverlayInsideApp,
          onCheckedChange = onToggleHideOverlayInsideApp,
          tag = "toggle_hide_overlay_inside_app",
        )
      }
    }

    // Session & Maintenance
    Surface(
      shape = RoundedCornerShape(20.dp),
      color = PrSurface,
      border = BorderStroke(1.dp, PrBorder),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Session navigateur & maintenance", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = PrTextPrimary)
        OutlinedButton(
          onClick = onClearCookies,
          border = BorderStroke(1.dp, PrRed.copy(alpha = 0.5f)),
          colors = ButtonDefaults.outlinedButtonColors(contentColor = PrRed),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth().height(48.dp).minimumInteractiveComponentSize().testTag("settings_clear_cookies_button"),
        ) {
          Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(8.dp))
          Text("Effacer cookies & cache navigateur", fontWeight = FontWeight.SemiBold)
        }
        OutlinedButton(
          onClick = onResetStats,
          border = BorderStroke(1.dp, PrBorder),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth().height(48.dp).minimumInteractiveComponentSize().testTag("settings_reset_stats_button"),
        ) {
          Icon(Icons.Rounded.Refresh, contentDescription = null, tint = PrTextPrimary, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(8.dp))
          Text("Réinitialiser les compteurs", color = PrTextPrimary, fontWeight = FontWeight.SemiBold)
        }
      }
    }

    Spacer(Modifier.height(12.dp))
  }
}

@Composable
private fun TimingPill(label: String, value: String, modifier: Modifier = Modifier) {
  Surface(shape = RoundedCornerShape(10.dp), color = PrSurfaceMuted, modifier = modifier) {
    Column(
      modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Text(text = label, fontSize = 10.sp, color = PrTextSecondary)
      Text(text = value, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PrTextPrimary)
    }
  }
}

@Composable
private fun SettingToggleRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  tag: String,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(text = title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = PrTextPrimary)
      Text(text = subtitle, fontSize = 11.sp, color = PrTextSecondary)
    }
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      colors = SwitchDefaults.colors(
        checkedThumbColor = Color.White,
        checkedTrackColor = PrCyan,
      ),
      modifier = Modifier.testTag(tag),
    )
  }
}
