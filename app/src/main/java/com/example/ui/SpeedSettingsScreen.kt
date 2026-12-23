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
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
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
import com.example.automation.AutomationPhase
import com.example.automation.AutomationState
import com.example.automation.PrTurboSpeedEngine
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
import com.example.ui.theme.PrSurface
import com.example.ui.theme.PrSurfaceMuted
import com.example.ui.theme.PrTextPrimary
import com.example.ui.theme.PrTextSecondary
import kotlin.math.roundToInt

private data class SpeedPreset(val label: String, val percent: Int)

private val SPEED_PRESETS = listOf(
  SpeedPreset("5%", 5),
  SpeedPreset("40%", 40),
  SpeedPreset("Humain", 100),
  SpeedPreset("B1", 200),
  SpeedPreset("x3", 300),
)

@Composable
fun SpeedSettingsScreen(
  state: AutomationState,
  onSpeedChange: (Int) -> Unit,
  onToggleJitter: (Boolean) -> Unit,
  onToggleAutoSwitch: (Boolean) -> Unit,
  onToggleSkipComments: (Boolean) -> Unit,
  onToggleFollowOnly: (Boolean) -> Unit,
  onToggleDirectTurboVerify: (Boolean) -> Unit,
  onToggleKeepScreenOn: (Boolean) -> Unit,
  onToggleCycleBreak: (Boolean) -> Unit,
  onCycleMaxTasksChange: (Int) -> Unit,
  onCycleBreakMinutesChange: (Int) -> Unit,
  onPreVerifyDelaySecChange: (Int) -> Unit,
  onReverifyDelaySecChange: (Int) -> Unit,
  onIgTimeoutSecChange: (Int) -> Unit,
  onToggleStrictStayOnIg: (Boolean) -> Unit,
  onToggleVisualColorCheck: (Boolean) -> Unit,
  onToggleDataSaver: (Boolean) -> Unit,
  onSkipCycleBreak: () -> Unit,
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
    // 1. Speed Header & Slider Card (B1 Turbo restored!)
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
              Text("Vitesse & rythme", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = PrTextPrimary)
              Text("Doux dès 5 % • jusqu'à 300 % (Hyper x3)", fontSize = 11.sp, color = PrTextSecondary)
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

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
          TimingPill("Scan DOM", "${timings.domScanIntervalMs}ms", Modifier.weight(1f))
          TimingPill("Attente IG", "${timings.igLoadWaitMs}ms", Modifier.weight(1f))
          TimingPill("Vérif", "${timings.igVerifyDelayMs}ms", Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
          TimingPill("Timeout IG", "${state.igTimeoutSec}s", Modifier.weight(1f))
          TimingPill("Retour", "${timings.returnToBrowserDelayMs}ms", Modifier.weight(1f))
          TimingPill("Variation", "±${timings.jitterPercent}%", Modifier.weight(1f))
        }
      }
    }

    // 2. Task Mode Selector (Follow-only by default as requested!)
    Surface(
      shape = RoundedCornerShape(20.dp),
      color = PrSurface,
      border = BorderStroke(1.dp, PrBorder),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Icon(Icons.Rounded.Tune, contentDescription = null, tint = PrCyan, modifier = Modifier.size(20.dp))
          Text("Types de tâches Instagram", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = PrTextPrimary)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
          ModeChoiceChip(
            label = "Abonnements seuls",
            subtitle = "Recommandé",
            selected = state.followOnlyMode,
            onClick = { onToggleFollowOnly(true) },
            tag = "mode_follow_only",
            modifier = Modifier.weight(1f),
          )
          ModeChoiceChip(
            label = "Abonnements + Likes",
            subtitle = "Tout faire",
            selected = !state.followOnlyMode,
            onClick = { onToggleFollowOnly(false) },
            tag = "mode_follow_and_like",
            modifier = Modifier.weight(1f),
          )
        }
      }
    }

    // 3. Cycle & Break Card (Default: 50 tasks max -> 30 minutes break, both adjustable!)
    Surface(
      shape = RoundedCornerShape(20.dp),
      color = PrSurface,
      border = BorderStroke(1.dp, PrBorder),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
            Icon(Icons.Rounded.PauseCircle, contentDescription = null, tint = PrAmber, modifier = Modifier.size(22.dp))
            Column {
              Text("Cycle & pause automatique", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = PrTextPrimary)
              Text("Ex. : ${state.cycleMaxTasks} tâches puis pause de ${state.cycleBreakMinutes} min", fontSize = 11.sp, color = PrTextSecondary)
            }
          }
          Switch(
            checked = state.cycleBreakEnabled,
            onCheckedChange = onToggleCycleBreak,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = PrAmber),
            modifier = Modifier.testTag("toggle_cycle_break"),
          )
        }

        if (state.cycleBreakEnabled) {
          // Cycle Max Tasks (default 50)
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Maximum de tâches par cycle", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PrTextPrimary)
            Surface(shape = RoundedCornerShape(10.dp), color = PrCyanSoft) {
              Text(
                text = "${state.tasksInCurrentCycle}/${state.cycleMaxTasks}",
                color = PrCyanDark,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
              )
            }
          }
          Slider(
            value = state.cycleMaxTasks.toFloat(),
            onValueChange = { onCycleMaxTasksChange(((it / 5f).roundToInt()) * 5) },
            valueRange = PrTurboSpeedEngine.MIN_CYCLE_MAX_TASKS.toFloat()..PrTurboSpeedEngine.MAX_CYCLE_MAX_TASKS.toFloat(),
            colors = SliderDefaults.colors(thumbColor = PrCyan, activeTrackColor = PrCyan, inactiveTrackColor = PrSurfaceMuted),
            modifier = Modifier.fillMaxWidth().testTag("cycle_max_tasks_slider"),
          )

          // Cycle Break Minutes (default 30 min)
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Durée de la pause après cycle", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PrTextPrimary)
            Surface(shape = RoundedCornerShape(10.dp), color = PrAmberSoft) {
              Text(
                text = "${state.cycleBreakMinutes} min",
                color = PrAmber,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
              )
            }
          }
          Slider(
            value = state.cycleBreakMinutes.toFloat(),
            onValueChange = { onCycleBreakMinutesChange(it.roundToInt()) },
            valueRange = PrTurboSpeedEngine.MIN_CYCLE_BREAK_MINUTES.toFloat()..PrTurboSpeedEngine.MAX_CYCLE_BREAK_MINUTES.toFloat(),
            colors = SliderDefaults.colors(thumbColor = PrAmber, activeTrackColor = PrAmber, inactiveTrackColor = PrSurfaceMuted),
            modifier = Modifier.fillMaxWidth().testTag("cycle_break_minutes_slider"),
          )

          if (state.phase == AutomationPhase.COOLING_DOWN && state.cooldownRemainingSec > 0) {
            OutlinedButton(
              onClick = onSkipCycleBreak,
              border = BorderStroke(1.dp, PrAmber),
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.fillMaxWidth().height(48.dp).minimumInteractiveComponentSize().testTag("settings_skip_break_button"),
            ) {
              Text("Passer la pause (${state.formattedCooldown})", color = PrAmber, fontWeight = FontWeight.Bold)
            }
          }
        }
      }
    }

    // 4. Advanced Timing Customization Card
    Surface(
      shape = RoundedCornerShape(20.dp),
      color = PrSurface,
      border = BorderStroke(1.dp, PrBorder),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Icon(Icons.Rounded.Timer, contentDescription = null, tint = PrEmerald, modifier = Modifier.size(20.dp))
          Text("Délais personnalisés", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = PrTextPrimary)
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
          Text("Pause avant « Vérifier » (PR Social)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PrTextPrimary)
          Surface(shape = RoundedCornerShape(10.dp), color = PrAmberSoft) {
            Text(
              text = "${state.preVerifyDelaySec} s",
              color = PrAmber,
              fontWeight = FontWeight.ExtraBold,
              fontSize = 12.sp,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
          }
        }
        Slider(
          value = state.preVerifyDelaySec.toFloat(),
          onValueChange = { onPreVerifyDelaySecChange(it.roundToInt()) },
          valueRange = PrTurboSpeedEngine.MIN_PRE_VERIFY_DELAY_SEC.toFloat()..PrTurboSpeedEngine.MAX_PRE_VERIFY_DELAY_SEC.toFloat(),
          colors = SliderDefaults.colors(thumbColor = PrAmber, activeTrackColor = PrAmber, inactiveTrackColor = PrSurfaceMuted),
          modifier = Modifier.fillMaxWidth().testTag("pre_verify_delay_slider"),
        )
        Text(
          text = "Évite « Un peu trop vite / Revérifier » juste après le suivi Instagram",
          fontSize = 10.sp,
          color = PrTextSecondary,
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
          Text("Attente avant « Revérifier »", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PrTextPrimary)
          Surface(shape = RoundedCornerShape(10.dp), color = PrEmeraldSoft) {
            Text(
              text = "${state.reverifyDelaySec} s",
              color = PrEmerald,
              fontWeight = FontWeight.ExtraBold,
              fontSize = 12.sp,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
          }
        }
        Slider(
          value = state.reverifyDelaySec.toFloat(),
          onValueChange = { onReverifyDelaySecChange(it.roundToInt()) },
          valueRange = PrTurboSpeedEngine.MIN_REVERIFY_DELAY_SEC.toFloat()..PrTurboSpeedEngine.MAX_REVERIFY_DELAY_SEC.toFloat(),
          colors = SliderDefaults.colors(thumbColor = PrEmerald, activeTrackColor = PrEmerald, inactiveTrackColor = PrSurfaceMuted),
          modifier = Modifier.fillMaxWidth().testTag("reverify_delay_slider"),
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
          Text("Délai max chargement Instagram", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PrTextPrimary)
          Surface(shape = RoundedCornerShape(10.dp), color = PrCyanSoft) {
            Text(
              text = "${state.igTimeoutSec} s",
              color = PrCyanDark,
              fontWeight = FontWeight.ExtraBold,
              fontSize = 12.sp,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
          }
        }
        Slider(
          value = state.igTimeoutSec.toFloat(),
          onValueChange = { onIgTimeoutSecChange(it.roundToInt()) },
          valueRange = PrTurboSpeedEngine.MIN_IG_TIMEOUT_SEC.toFloat()..PrTurboSpeedEngine.MAX_IG_TIMEOUT_SEC.toFloat(),
          colors = SliderDefaults.colors(thumbColor = PrCyan, activeTrackColor = PrCyan, inactiveTrackColor = PrSurfaceMuted),
          modifier = Modifier.fillMaxWidth().testTag("ig_timeout_slider"),
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
          Text("Plafond de sécurité horaire", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PrTextPrimary)
          Surface(shape = RoundedCornerShape(10.dp), color = PrSurfaceMuted) {
            Text(
              text = "${state.maxTasksPerHour}/h",
              color = PrTextPrimary,
              fontWeight = FontWeight.ExtraBold,
              fontSize = 12.sp,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
          }
        }
        Slider(
          value = state.maxTasksPerHour.toFloat(),
          onValueChange = { onHourlyCapChange(((it / 10f).roundToInt()) * 10) },
          valueRange = PrTurboSpeedEngine.MIN_HOURLY_CAP.toFloat()..PrTurboSpeedEngine.MAX_HOURLY_CAP.toFloat(),
          colors = SliderDefaults.colors(thumbColor = PrNavy, activeTrackColor = PrNavy, inactiveTrackColor = PrSurfaceMuted),
          modifier = Modifier.fillMaxWidth().testTag("hourly_cap_slider"),
        )
        Text(
          text = "Effectuées sur la dernière heure : ${state.tasksInLastHour}/${state.maxTasksPerHour}",
          fontSize = 11.sp,
          color = PrTextSecondary,
        )
      }
    }

    // 5. Behavior & Comfort Toggles
    Surface(
      shape = RoundedCornerShape(20.dp),
      color = PrSurface,
      border = BorderStroke(1.dp, PrBorder),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Comportement & personnalisation", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = PrTextPrimary)
        SettingToggleRow(
          title = "Éco Data Instagram (bloque photos & vidéos)",
          subtitle = "Économise ~90 % du forfait mobile • ${state.dataRequestsBlockedCount} médias/trackers bloqués",
          checked = state.dataSaverEnabled,
          onCheckedChange = onToggleDataSaver,
          tag = "toggle_data_saver",
        )
        SettingToggleRow(
          title = "Rester sur IG tant que non suivi (strict)",
          subtitle = "Interdit tout retour vers PR Social tant que le compte n'est pas confirmé suivi",
          checked = state.strictStayOnIg,
          onCheckedChange = onToggleStrictStayOnIg,
          tag = "toggle_strict_stay_on_ig",
        )
        SettingToggleRow(
          title = "Détection couleur + image réelle",
          subtitle = "Analyse les pixels réels du bouton (bleu/gris) et du cœur rouge sur Instagram",
          checked = state.visualColorCheckEnabled,
          onCheckedChange = onToggleVisualColorCheck,
          tag = "toggle_visual_color_check",
        )
        SettingToggleRow(
          title = "Vérification directe B1 (TurboAbonnés)",
          subtitle = "Valide immédiatement sans attente inutile sur TurboAbonnés",
          checked = state.directTurboVerify,
          onCheckedChange = onToggleDirectTurboVerify,
          tag = "toggle_direct_turbo_verify",
        )
        SettingToggleRow(
          title = "Garder l'écran allumé",
          subtitle = "Empêche la mise en veille pendant que le bot tourne",
          checked = state.keepScreenOn,
          onCheckedChange = onToggleKeepScreenOn,
          tag = "toggle_keep_screen_on",
        )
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

    // 6. Session & Maintenance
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
private fun ModeChoiceChip(
  label: String,
  subtitle: String,
  selected: Boolean,
  onClick: () -> Unit,
  tag: String,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = if (selected) PrCyanSoft else PrSurfaceMuted,
    border = BorderStroke(1.dp, if (selected) PrCyan else PrBorder),
    modifier = modifier
      .minimumInteractiveComponentSize()
      .clip(RoundedCornerShape(12.dp))
      .clickable { onClick() }
      .testTag(tag),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Text(
        text = label,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        color = if (selected) PrCyanDark else PrTextPrimary,
        maxLines = 1,
      )
      Text(
        text = subtitle,
        fontSize = 10.sp,
        color = if (selected) PrCyanDark.copy(alpha = 0.85f) else PrTextSecondary,
        maxLines = 1,
      )
    }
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
