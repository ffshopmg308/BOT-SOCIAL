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
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.automation.AutomationPhase
import com.example.automation.AutomationState
import com.example.automation.CustomTimingsMs
import com.example.automation.PrTurboSpeedEngine
import com.example.ui.theme.LocalPrTurboTheme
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
  onToggleFastRecognition: (Boolean) -> Unit = {},
  onToggleUseCustomTimingsMs: (Boolean) -> Unit = {},
  onUpdateCustomTimingsMs: (CustomTimingsMs) -> Unit = {},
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
  scrollState: ScrollState = rememberScrollState(),
) {
  val palette = LocalPrTurboTheme.current
  val timings = state.timings
  val custom = state.customTimingsMs

  Column(
    modifier = modifier
      .fillMaxWidth()
      .background(palette.bg)
      .verticalScroll(scrollState)
      .padding(horizontal = 16.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    // 1. Speed Header & Slider Card
    Surface(
      shape = RoundedCornerShape(20.dp),
      color = palette.surface,
      border = BorderStroke(1.dp, palette.border),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.Speed, contentDescription = null, tint = palette.primary, modifier = Modifier.size(22.dp))
            Column {
              Text("Vitesse & rythme", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = palette.textPrimary)
              Text("Doux dès 5 % • jusqu'à 300 % (Hyper x3)", fontSize = 11.sp, color = palette.textSecondary)
            }
          }
          Surface(shape = RoundedCornerShape(99.dp), color = palette.primarySoft) {
            Text(
              text = if (state.useCustomTimingsMs) "Manuel ms" else "${state.speedPercent}% • ${timings.modeLabel}",
              color = palette.primary,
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
          enabled = !state.useCustomTimingsMs,
          colors = SliderDefaults.colors(
            thumbColor = palette.primary,
            activeTrackColor = palette.primary,
            inactiveTrackColor = palette.surfaceHigh,
          ),
          modifier = Modifier.fillMaxWidth().testTag("speed_percent_slider"),
        )

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
          SPEED_PRESETS.forEach { preset ->
            val active = !state.useCustomTimingsMs && kotlin.math.abs(state.speedPercent - preset.percent) <= 8
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = if (active) palette.primary else palette.surfaceHigh,
              modifier = Modifier
                .weight(1f)
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(10.dp))
                .clickable {
                  if (state.useCustomTimingsMs) onToggleUseCustomTimingsMs(false)
                  onSpeedChange(preset.percent)
                }
                .testTag("speed_preset_${preset.percent}"),
            ) {
              Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 8.dp, horizontal = 2.dp)) {
                Text(
                  text = preset.label,
                  fontSize = 11.sp,
                  fontWeight = FontWeight.Bold,
                  color = if (active) palette.onPrimary else palette.textPrimary,
                  maxLines = 1,
                )
              }
            }
          }
        }

        SettingToggleRow(
          title = "Reconnaissance rapide Turbo",
          subtitle = "Scanne le DOM et vérifie Instagram plus vite tout en gardant la sécurité anti-délike",
          checked = state.fastRecognitionEnabled,
          onCheckedChange = onToggleFastRecognition,
          tag = "toggle_fast_recognition",
        )

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
          TimingPill("Scan DOM", "${timings.domScanIntervalMs}ms", Modifier.weight(1f))
          TimingPill("Attente IG", "${timings.igLoadWaitMs}ms", Modifier.weight(1f))
          TimingPill("Vérif", "${timings.igVerifyDelayMs}ms", Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
          TimingPill("Timeout IG", "${timings.igTimeoutMs}ms", Modifier.weight(1f))
          TimingPill("Retour", "${timings.returnToBrowserDelayMs}ms", Modifier.weight(1f))
          TimingPill("Variation", "±${timings.jitterPercent}%", Modifier.weight(1f))
        }
      }
    }

    // 1b. Manual Exact Milliseconds Override (0 ms -> +∞)
    Surface(
      shape = RoundedCornerShape(20.dp),
      color = palette.surface,
      border = BorderStroke(1.dp, if (state.useCustomTimingsMs) palette.primary else palette.border),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
            Icon(Icons.Rounded.Bolt, contentDescription = null, tint = palette.primary, modifier = Modifier.size(22.dp))
            Column {
              Text("Mode manuel exact (ms : 0 → +∞)", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = palette.textPrimary)
              Text("Aucune limite haute • prioritaire sur le curseur %", fontSize = 11.sp, color = palette.textSecondary)
            }
          }
          Switch(
            checked = state.useCustomTimingsMs,
            onCheckedChange = onToggleUseCustomTimingsMs,
            colors = SwitchDefaults.colors(checkedThumbColor = palette.onPrimary, checkedTrackColor = palette.primary),
            modifier = Modifier.testTag("toggle_use_custom_timings_ms"),
          )
        }

        if (state.useCustomTimingsMs) {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
              onClick = {
                onUpdateCustomTimingsMs(CustomTimingsMs.zeroWaitsPreset())
              },
              border = BorderStroke(1.dp, palette.amber.copy(alpha = 0.6f)),
              shape = RoundedCornerShape(10.dp),
              modifier = Modifier.weight(1f).height(48.dp).minimumInteractiveComponentSize().testTag("custom_ms_zero_all"),
            ) {
              Text("Tout à 0 ms (attentes)", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = palette.amber)
            }
            OutlinedButton(
              onClick = {
                val base = PrTurboSpeedEngine.computeTimings(
                  speedPercent = state.speedPercent,
                  humanJitterEnabled = state.humanJitterEnabled,
                  customHourlyCap = state.maxTasksPerHour,
                  customIgTimeoutSec = state.igTimeoutSec,
                  customPreVerifyDelaySec = state.preVerifyDelaySec,
                  fastRecognitionEnabled = state.fastRecognitionEnabled,
                )
                onUpdateCustomTimingsMs(
                  base.toCustomTimings(
                    preVerifyDelayMs = state.preVerifyDelaySec * 1_000L,
                    reverifyDelayMs = state.reverifyDelaySec * 1_000L,
                    cycleBreakDurationMs = state.cycleBreakMinutes * 60_000L,
                    hourlyCapCooldownMs = custom.hourlyCapCooldownMs,
                    followStickyDwellMs = custom.followStickyDwellMs,
                    followConfirmGapMs = custom.followConfirmGapMs,
                  ),
                )
              },
              border = BorderStroke(1.dp, palette.border),
              shape = RoundedCornerShape(10.dp),
              modifier = Modifier.weight(1f).height(48.dp).minimumInteractiveComponentSize().testTag("custom_ms_sync_preset"),
            ) {
              Text("Copier la vitesse %", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)
            }
          }

          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            MsTimingField("Scan DOM (ms)", custom.domScanIntervalMs, { onUpdateCustomTimingsMs(custom.copy(domScanIntervalMs = it)) }, "ms_dom_scan", Modifier.weight(1f))
            MsTimingField("Clic DOM (ms)", custom.domClickDelayMs, { onUpdateCustomTimingsMs(custom.copy(domClickDelayMs = it)) }, "ms_dom_click", Modifier.weight(1f))
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            MsTimingField("Attente IG (ms)", custom.igLoadWaitMs, { onUpdateCustomTimingsMs(custom.copy(igLoadWaitMs = it)) }, "ms_ig_load", Modifier.weight(1f))
            MsTimingField("Polling IG (ms)", custom.igPollIntervalMs, { onUpdateCustomTimingsMs(custom.copy(igPollIntervalMs = it)) }, "ms_ig_poll", Modifier.weight(1f))
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            MsTimingField("Vérif IG (ms)", custom.igVerifyDelayMs, { onUpdateCustomTimingsMs(custom.copy(igVerifyDelayMs = it)) }, "ms_ig_verify", Modifier.weight(1f))
            MsTimingField("Timeout IG (ms)", custom.igTimeoutMs, { onUpdateCustomTimingsMs(custom.copy(igTimeoutMs = it)) }, "ms_ig_timeout", Modifier.weight(1f))
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            MsTimingField("Retour nav (ms)", custom.returnToBrowserDelayMs, { onUpdateCustomTimingsMs(custom.copy(returnToBrowserDelayMs = it)) }, "ms_return_delay", Modifier.weight(1f))
            MsTimingField("Pré-vérif (ms)", custom.preVerifyDelayMs, { onUpdateCustomTimingsMs(custom.copy(preVerifyDelayMs = it)) }, "ms_pre_verify", Modifier.weight(1f))
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            MsTimingField("Attente Revérifier (ms)", custom.reverifyDelayMs, { onUpdateCustomTimingsMs(custom.copy(reverifyDelayMs = it)) }, "ms_reverify", Modifier.weight(1f))
            MsTimingField("Pause cycle (ms)", custom.cycleBreakDurationMs, { onUpdateCustomTimingsMs(custom.copy(cycleBreakDurationMs = it)) }, "ms_cycle_break", Modifier.weight(1f))
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            MsTimingField("Cooldown horaire (ms)", custom.hourlyCapCooldownMs, { onUpdateCustomTimingsMs(custom.copy(hourlyCapCooldownMs = it)) }, "ms_hourly_cooldown", Modifier.weight(1f))
            MsTimingField("Anti-rebond Suivre (ms)", custom.followStickyDwellMs, { onUpdateCustomTimingsMs(custom.copy(followStickyDwellMs = it)) }, "ms_follow_dwell", Modifier.weight(1f))
          }
          MsTimingField("Double vérif Déjà suivi (ms)", custom.followConfirmGapMs, { onUpdateCustomTimingsMs(custom.copy(followConfirmGapMs = it)) }, "ms_follow_gap", Modifier.fillMaxWidth())
        }
      }
    }

    // 2. Task Mode Selector
    Surface(
      shape = RoundedCornerShape(20.dp),
      color = palette.surface,
      border = BorderStroke(1.dp, palette.border),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Icon(Icons.Rounded.Tune, contentDescription = null, tint = palette.primary, modifier = Modifier.size(20.dp))
          Text("Types de tâches Instagram", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = palette.textPrimary)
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

    // 3. Cycle & Break Card
    Surface(
      shape = RoundedCornerShape(20.dp),
      color = palette.surface,
      border = BorderStroke(1.dp, palette.border),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
            Icon(Icons.Rounded.PauseCircle, contentDescription = null, tint = palette.amber, modifier = Modifier.size(22.dp))
            Column {
              Text("Cycle & pause automatique", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = palette.textPrimary)
              Text("Ex. : ${state.cycleMaxTasks} tâches puis pause de ${state.cycleBreakMinutes} min", fontSize = 11.sp, color = palette.textSecondary)
            }
          }
          Switch(
            checked = state.cycleBreakEnabled,
            onCheckedChange = onToggleCycleBreak,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = palette.amber),
            modifier = Modifier.testTag("toggle_cycle_break"),
          )
        }

        if (state.cycleBreakEnabled) {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Maximum de tâches par cycle", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
            Surface(shape = RoundedCornerShape(10.dp), color = palette.primarySoft) {
              Text(
                text = "${state.tasksInCurrentCycle}/${state.cycleMaxTasks}",
                color = palette.primary,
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
            colors = SliderDefaults.colors(thumbColor = palette.primary, activeTrackColor = palette.primary, inactiveTrackColor = palette.surfaceHigh),
            modifier = Modifier.fillMaxWidth().testTag("cycle_max_tasks_slider"),
          )

          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Durée de la pause après cycle", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
            Surface(shape = RoundedCornerShape(10.dp), color = palette.amberSoft) {
              Text(
                text = if (state.useCustomTimingsMs) "${custom.cycleBreakDurationMs} ms" else "${state.cycleBreakMinutes} min",
                color = palette.amber,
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
            enabled = !state.useCustomTimingsMs,
            colors = SliderDefaults.colors(thumbColor = palette.amber, activeTrackColor = palette.amber, inactiveTrackColor = palette.surfaceHigh),
            modifier = Modifier.fillMaxWidth().testTag("cycle_break_minutes_slider"),
          )

          if (state.phase == AutomationPhase.COOLING_DOWN && state.cooldownRemainingSec > 0) {
            OutlinedButton(
              onClick = onSkipCycleBreak,
              border = BorderStroke(1.dp, palette.amber),
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.fillMaxWidth().height(48.dp).minimumInteractiveComponentSize().testTag("settings_skip_break_button"),
            ) {
              Text("Passer la pause (${state.formattedCooldown})", color = palette.amber, fontWeight = FontWeight.Bold)
            }
          }
        }
      }
    }

    // 4. Advanced Timing Customization Card (seconds)
    Surface(
      shape = RoundedCornerShape(20.dp),
      color = palette.surface,
      border = BorderStroke(1.dp, palette.border),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.Timer, contentDescription = null, tint = palette.secondary, modifier = Modifier.size(20.dp))
            Text("Délais rapides (secondes)", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = palette.textPrimary)
          }
          if (state.useCustomTimingsMs) {
            Surface(shape = RoundedCornerShape(99.dp), color = palette.primarySoft) {
              Text(
                text = "Remplacé par Mode manuel (ms)",
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                color = palette.primary,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
              )
            }
          }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
          Text("Pause avant « Vérifier » (PR Social)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
          Surface(shape = RoundedCornerShape(10.dp), color = palette.amberSoft) {
            Text(
              text = if (state.useCustomTimingsMs) "${custom.preVerifyDelayMs} ms" else "${state.preVerifyDelaySec} s",
              color = palette.amber,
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
          enabled = !state.useCustomTimingsMs,
          colors = SliderDefaults.colors(thumbColor = palette.amber, activeTrackColor = palette.amber, inactiveTrackColor = palette.surfaceHigh),
          modifier = Modifier.fillMaxWidth().testTag("pre_verify_delay_slider"),
        )
        Text(
          text = "Évite « Un peu trop vite / Revérifier » juste après le suivi Instagram",
          fontSize = 10.sp,
          color = palette.textSecondary,
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
          Text("Attente avant « Revérifier »", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
          Surface(shape = RoundedCornerShape(10.dp), color = palette.secondarySoft) {
            Text(
              text = if (state.useCustomTimingsMs) "${custom.reverifyDelayMs} ms" else "${state.reverifyDelaySec} s",
              color = palette.secondary,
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
          enabled = !state.useCustomTimingsMs,
          colors = SliderDefaults.colors(thumbColor = palette.secondary, activeTrackColor = palette.secondary, inactiveTrackColor = palette.surfaceHigh),
          modifier = Modifier.fillMaxWidth().testTag("reverify_delay_slider"),
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
          Text("Délai max chargement Instagram", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
          Surface(shape = RoundedCornerShape(10.dp), color = palette.primarySoft) {
            Text(
              text = if (state.useCustomTimingsMs) "${custom.igTimeoutMs} ms" else "${state.igTimeoutSec} s",
              color = palette.primary,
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
          enabled = !state.useCustomTimingsMs,
          colors = SliderDefaults.colors(thumbColor = palette.primary, activeTrackColor = palette.primary, inactiveTrackColor = palette.surfaceHigh),
          modifier = Modifier.fillMaxWidth().testTag("ig_timeout_slider"),
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
          Text("Plafond de sécurité horaire", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
          Surface(shape = RoundedCornerShape(10.dp), color = palette.surfaceHigh) {
            Text(
              text = "${state.maxTasksPerHour}/h",
              color = palette.textPrimary,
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
          colors = SliderDefaults.colors(thumbColor = palette.textPrimary, activeTrackColor = palette.textPrimary, inactiveTrackColor = palette.surfaceHigh),
          modifier = Modifier.fillMaxWidth().testTag("hourly_cap_slider"),
        )
        Text(
          text = "Effectuées sur la dernière heure : ${state.tasksInLastHour}/${state.maxTasksPerHour}",
          fontSize = 11.sp,
          color = palette.textSecondary,
        )
      }
    }

    // 5. Behavior & Comfort Toggles
    Surface(
      shape = RoundedCornerShape(20.dp),
      color = palette.surface,
      border = BorderStroke(1.dp, palette.border),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Comportement & protections", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = palette.textPrimary)
        SettingToggleRow("Éco Data Instagram (bloque photos & vidéos)", "Économise ~90 % du forfait • ${state.dataRequestsBlockedCount} médias/trackers bloqués", state.dataSaverEnabled, onToggleDataSaver, "toggle_data_saver")
        SettingToggleRow("Rester sur IG tant que non suivi (strict)", "Interdit tout retour vers PR Social tant que le compte n'est pas confirmé suivi", state.strictStayOnIg, onToggleStrictStayOnIg, "toggle_strict_stay_on_ig")
        SettingToggleRow("Détection couleur + image réelle", "Analyse les pixels réels du bouton (bleu/gris) et du cœur rouge sur Instagram", state.visualColorCheckEnabled, onToggleVisualColorCheck, "toggle_visual_color_check")
        SettingToggleRow("Garder l'écran allumé", "Empêche la mise en veille pendant que le bot tourne", state.keepScreenOn, onToggleKeepScreenOn, "toggle_keep_screen_on")
        SettingToggleRow("Variation humaine (anti-bot)", "Ajoute des micro-délais naturels autour de chaque action", state.humanJitterEnabled, onToggleJitter, "toggle_human_jitter")
        SettingToggleRow("Ignorer les tâches Commentaire", "Évite de bloquer sur les tâches qui demandent d'écrire un texte", state.skipComments, onToggleSkipComments, "toggle_skip_comments")
        SettingToggleRow("Instagram 100 % navigateur (recommandé)", "Exécute Follow / Like dans l'onglet IG intégré avec Vue Double et mode flottant PiP", state.useEmbeddedInstagram, onToggleEmbeddedInstagram, "toggle_embedded_instagram")
        SettingToggleRow("Prioriser Instagram Lite (secours)", "Utilisé uniquement si le mode 100 % navigateur est désactivé", state.preferIgLite, onTogglePreferIgLite, "toggle_prefer_ig_lite")
        SettingToggleRow("Afficher la fenêtre flottante au repos", "Garde le mini HUD prêt même en pause", state.showOverlayWhenIdle, onToggleOverlayIdle, "toggle_overlay_idle")
        SettingToggleRow("Masquer le HUD dans PR-Turbo", "Ne gêne plus la barre du navigateur ni les logs ; visible sur IG Lite", state.hideOverlayInsideApp, onToggleHideOverlayInsideApp, "toggle_hide_overlay_inside_app")
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = palette.surfaceHigh,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = "Note : les anciennes options TurboAbonnés sont masquées car PR Social seul est actif.",
            fontSize = 10.sp,
            color = palette.textSecondary,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
          )
        }
      }
    }

    // 6. Session & Maintenance
    Surface(
      shape = RoundedCornerShape(20.dp),
      color = palette.surface,
      border = BorderStroke(1.dp, palette.border),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Session navigateur & maintenance", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = palette.textPrimary)
        OutlinedButton(
          onClick = onClearCookies,
          border = BorderStroke(1.dp, palette.danger.copy(alpha = 0.5f)),
          colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.danger),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth().height(48.dp).minimumInteractiveComponentSize().testTag("settings_clear_cookies_button"),
        ) {
          Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(8.dp))
          Text("Effacer cookies & cache navigateur", fontWeight = FontWeight.SemiBold)
        }
        OutlinedButton(
          onClick = onResetStats,
          border = BorderStroke(1.dp, palette.border),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth().height(48.dp).minimumInteractiveComponentSize().testTag("settings_reset_stats_button"),
        ) {
          Icon(Icons.Rounded.Refresh, contentDescription = null, tint = palette.textPrimary, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(8.dp))
          Text("Réinitialiser les compteurs", color = palette.textPrimary, fontWeight = FontWeight.SemiBold)
        }
      }
    }

    Spacer(Modifier.height(12.dp))
  }
}

@Composable
private fun MsTimingField(
  label: String,
  valueMs: Long,
  onValueChange: (Long) -> Unit,
  tag: String,
  modifier: Modifier = Modifier,
) {
  val palette = LocalPrTurboTheme.current
  OutlinedTextField(
    value = valueMs.toString(),
    onValueChange = { raw ->
      val digits = raw.filter { it.isDigit() }
      if (digits.isEmpty()) {
        onValueChange(0L)
      } else {
        PrTurboSpeedEngine.parseNonNegativeMsOrNull(digits)?.let(onValueChange)
      }
    },
    label = { Text(label, fontSize = 10.sp) },
    singleLine = true,
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    shape = RoundedCornerShape(12.dp),
    colors = OutlinedTextFieldDefaults.colors(
      focusedTextColor = palette.textPrimary,
      unfocusedTextColor = palette.textPrimary,
      focusedBorderColor = palette.primary,
      unfocusedBorderColor = palette.border,
      focusedLabelColor = palette.primary,
      unfocusedLabelColor = palette.textSecondary,
    ),
    modifier = modifier.testTag(tag),
  )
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
  val palette = LocalPrTurboTheme.current
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = if (selected) palette.primarySoft else palette.surfaceHigh,
    border = BorderStroke(1.dp, if (selected) palette.primary else palette.border),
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
        color = if (selected) palette.primary else palette.textPrimary,
        maxLines = 1,
      )
      Text(
        text = subtitle,
        fontSize = 10.sp,
        color = palette.textSecondary,
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun TimingPill(label: String, value: String, modifier: Modifier = Modifier) {
  val palette = LocalPrTurboTheme.current
  Surface(shape = RoundedCornerShape(10.dp), color = palette.surfaceHigh, modifier = modifier) {
    Column(
      modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Text(text = label, fontSize = 10.sp, color = palette.textSecondary)
      Text(text = value, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)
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
  val palette = LocalPrTurboTheme.current
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(text = title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
      Text(text = subtitle, fontSize = 11.sp, color = palette.textSecondary)
    }
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      colors = SwitchDefaults.colors(
        checkedThumbColor = palette.onPrimary,
        checkedTrackColor = palette.primary,
      ),
      modifier = Modifier.testTag(tag),
    )
  }
}
