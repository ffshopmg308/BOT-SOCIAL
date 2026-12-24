package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.afree.AFreeCoordinator
import com.example.afree.AFreeState
import com.example.afree.AFreeTaskSchedule
import com.example.afree.CustomTimingsMs
import com.example.afree.SpeedPreset
import com.example.afree.SpeedProfile
import com.example.ui.theme.LocalAFreeTheme
import kotlin.math.roundToInt

@Composable
fun AFreeSpeedScreen(state: AFreeState) {
  val theme = LocalAFreeTheme.current
  val scroll = rememberScrollState()
  val profile = state.speedProfile
  val speedTierLabel = when {
    state.useCustomTimings -> "Manuel ms"
    state.speedPercent >= 260 -> "Ultra Max"
    state.speedPercent >= 185 -> "Éclair"
    state.speedPercent >= 115 -> "Rapide"
    else -> "Prudent"
  }

  var tapText by remember { mutableStateOf(state.customTimings.tapDurationMs.toString()) }
  var initVerifyText by remember { mutableStateOf(state.customTimings.initialVerifyDelayMs.toString()) }
  var pollText by remember { mutableStateOf(state.customTimings.verifyPollMs.toString()) }
  var maxWaitText by remember { mutableStateOf(state.customTimings.verifyMaxWaitMs.toString()) }
  var settleText by remember { mutableStateOf(state.customTimings.scrollSettleMs.toString()) }
  var loopText by remember { mutableStateOf(state.customTimings.loopDelayMs.toString()) }
  var swipeText by remember { mutableStateOf(state.customTimings.swipeMs.toString()) }
  var videoOpenText by remember { mutableStateOf(state.customTimings.videoOpenPollMs.toString()) }
  var videoReturnText by remember { mutableStateOf(state.customTimings.videoReturnSettleMs.toString()) }
  var maxLikesText by remember { mutableStateOf(state.maxLikesLimit.toString()) }
  var shortsTargetText by remember { mutableStateOf(state.shortsTargetLimit.toString()) }
  var videosTargetText by remember { mutableStateOf(state.videosTargetLimit.toString()) }

  LaunchedEffect(state.customTimings) {
    tapText = state.customTimings.tapDurationMs.toString()
    initVerifyText = state.customTimings.initialVerifyDelayMs.toString()
    pollText = state.customTimings.verifyPollMs.toString()
    maxWaitText = state.customTimings.verifyMaxWaitMs.toString()
    settleText = state.customTimings.scrollSettleMs.toString()
    loopText = state.customTimings.loopDelayMs.toString()
    swipeText = state.customTimings.swipeMs.toString()
    videoOpenText = state.customTimings.videoOpenPollMs.toString()
    videoReturnText = state.customTimings.videoReturnSettleMs.toString()
  }

  LaunchedEffect(state.maxLikesLimit) {
    maxLikesText = state.maxLikesLimit.toString()
  }
  LaunchedEffect(state.shortsTargetLimit) {
    shortsTargetText = state.shortsTargetLimit.toString()
  }
  LaunchedEffect(state.videosTargetLimit) {
    videosTargetText = state.videosTargetLimit.toString()
  }

  fun parseMs(raw: String, fallback: Long): Long =
    raw.filter { it.isDigit() }.toLongOrNull()?.coerceAtLeast(0L) ?: fallback

  fun commitCustomTimings() {
    AFreeCoordinator.updateCustomTimings(
      CustomTimingsMs(
        tapDurationMs = parseMs(tapText, state.customTimings.tapDurationMs),
        initialVerifyDelayMs = parseMs(initVerifyText, state.customTimings.initialVerifyDelayMs),
        verifyPollMs = parseMs(pollText, state.customTimings.verifyPollMs),
        verifyMaxWaitMs = parseMs(maxWaitText, state.customTimings.verifyMaxWaitMs),
        scrollSettleMs = parseMs(settleText, state.customTimings.scrollSettleMs),
        loopDelayMs = parseMs(loopText, state.customTimings.loopDelayMs),
        swipeMs = parseMs(swipeText, state.customTimings.swipeMs),
        videoOpenPollMs = parseMs(videoOpenText, state.customTimings.videoOpenPollMs),
        videoReturnSettleMs = parseMs(videoReturnText, state.customTimings.videoReturnSettleMs),
      ),
    )
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(scroll)
      .padding(horizontal = 16.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text("Réglages & Vitesse", color = theme.textPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp)
      ThemedStatusPill(
        text = if (state.useCustomTimings) "MS MANUELS" else "${state.speedPercent}% • $speedTierLabel",
        color = if (state.useCustomTimings || state.speedPercent >= 240) theme.primary else theme.secondary,
      )
    }

    // Objectifs Shorts & Vidéos + Alternance
    ThemedCard(highlighted = state.taskSchedule == AFreeTaskSchedule.ALTERNATE) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(Icons.Rounded.Repeat, contentDescription = null, tint = theme.primary)
        Column(modifier = Modifier.weight(1f)) {
          Text("Objectifs Shorts & Vidéos + Alternance", color = theme.textPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
          Text("0 = illimité. Quand le quota est atteint, le bot s'arrête ou bascule vers l'autre.", color = theme.textMuted, fontSize = 11.sp)
        }
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AFreeTaskSchedule.entries.forEach { sched ->
          val selected = state.taskSchedule == sched
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = if (selected) theme.primarySoft else theme.surfaceHigh,
            border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) theme.primary else theme.border),
            modifier = Modifier
              .weight(1f)
              .minimumInteractiveComponentSize()
              .clip(RoundedCornerShape(14.dp))
              .clickable { AFreeCoordinator.setTaskSchedule(sched) }
              .testTag("schedule_${sched.name.lowercase()}"),
          ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Text(
                if (sched == AFreeTaskSchedule.STAY_CURRENT) "Rester sur 1 tâche" else "Alterner S ↔ V",
                color = if (selected) theme.primaryLight else theme.textPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 12.5.sp,
                maxLines = 1,
              )
              Text(
                if (sched == AFreeTaskSchedule.STAY_CURRENT) "Fixe sur le mode" else "Bascule auto",
                color = theme.textMuted,
                fontSize = 10.5.sp,
              )
            }
          }
        }
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
          value = shortsTargetText,
          onValueChange = { raw ->
            val clean = raw.filter { it.isDigit() }.take(6)
            shortsTargetText = clean
            AFreeCoordinator.setShortsTargetLimit(clean.toIntOrNull() ?: 0)
          },
          label = { Text("Nb Shorts (0 = ∞)", fontSize = 10.5.sp, maxLines = 1) },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          colors = themedTextFieldColors(),
          modifier = Modifier.weight(1f).testTag("shorts_target_input"),
        )
        OutlinedButton(
          onClick = { AFreeCoordinator.setShortsTargetLimit(0) },
          border = BorderStroke(1.dp, theme.border),
          modifier = Modifier.heightIn(min = 48.dp).testTag("shorts_target_unlimited_btn"),
        ) {
          Text("∞", color = theme.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
          value = videosTargetText,
          onValueChange = { raw ->
            val clean = raw.filter { it.isDigit() }.take(6)
            videosTargetText = clean
            AFreeCoordinator.setVideosTargetLimit(clean.toIntOrNull() ?: 0)
          },
          label = { Text("Nb Vidéos (0 = ∞)", fontSize = 10.5.sp, maxLines = 1) },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          colors = themedTextFieldColors(),
          modifier = Modifier.weight(1f).testTag("videos_target_input"),
        )
        OutlinedButton(
          onClick = { AFreeCoordinator.setVideosTargetLimit(0) },
          border = BorderStroke(1.dp, theme.border),
          modifier = Modifier.heightIn(min = 48.dp).testTag("videos_target_unlimited_btn"),
        ) {
          Text("∞", color = theme.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
      }

      val sLimLabel = if (state.shortsTargetLimit == 0) "∞" else state.shortsTargetLimit.toString()
      val vLimLabel = if (state.videosTargetLimit == 0) "∞" else state.videosTargetLimit.toString()
      Text(
        "Cycle actuel : Shorts ${state.cycleShortsDone}/$sLimLabel • Vidéos ${state.cycleVideosDone}/$vLimLabel",
        color = theme.primaryLight,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.SemiBold,
      )
    }

    // Curseur vitesse rapide (50% .. 300%)
    ThemedCard(highlighted = !state.useCustomTimings && state.speedPercent >= 240) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text("Curseur rapide (50% → 300%)", color = theme.textPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
          Text("Désactive automatiquement le mode ms manuel si ajusté", color = theme.textMuted, fontSize = 11.sp)
        }
      }

      Slider(
        value = state.speedPercent.toFloat(),
        onValueChange = { raw ->
          val stepped = ((raw / 10f).roundToInt() * 10)
            .coerceIn(SpeedProfile.MIN_SPEED_PERCENT, SpeedProfile.MAX_SPEED_PERCENT)
          if (state.useCustomTimings) AFreeCoordinator.setUseCustomTimings(false)
          AFreeCoordinator.setSpeedPercent(stepped)
        },
        valueRange = SpeedProfile.MIN_SPEED_PERCENT.toFloat()..SpeedProfile.MAX_SPEED_PERCENT.toFloat(),
        steps = ((SpeedProfile.MAX_SPEED_PERCENT - SpeedProfile.MIN_SPEED_PERCENT) / 10) - 1,
        colors = SliderDefaults.colors(
          thumbColor = theme.primary,
          activeTrackColor = theme.primary,
          inactiveTrackColor = theme.surfaceHigh,
        ),
        modifier = Modifier.testTag("speed_manual_slider"),
      )

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("50% Prudent", color = theme.textMuted, fontSize = 10.sp)
        Text("180% Rapide", color = theme.textMuted, fontSize = 10.sp)
        Text("300% Ultra Max", color = theme.primaryLight, fontSize = 10.sp, fontWeight = FontWeight.Bold)
      }

      Text(
        "Actif : Tap ${profile.tapDurationMs}ms • Poll ${profile.verifyPollMs}ms • Swipe ${profile.swipeMs}ms • Scroll ${profile.scrollSettleMs}ms",
        color = theme.textSecondary,
        fontSize = 11.sp,
      )
    }

    // Réglages manuels exacts en millisecondes (0 -> +∞ ms)
    ThemedCard(highlighted = state.useCustomTimings) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.weight(1f),
        ) {
          Icon(Icons.Rounded.Tune, contentDescription = null, tint = theme.primary)
          Column {
            Text("Réglages manuels exacts (ms)", color = theme.textPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text("Saisie libre 0..+∞ (plancher anti-délike garanti)", color = theme.textMuted, fontSize = 11.sp)
          }
        }
        Switch(
          checked = state.useCustomTimings,
          onCheckedChange = { enabled ->
            if (enabled) commitCustomTimings() else AFreeCoordinator.setUseCustomTimings(false)
          },
          colors = SwitchDefaults.colors(checkedThumbColor = theme.onPrimary, checkedTrackColor = theme.primary),
          modifier = Modifier.testTag("toggle_custom_ms_switch"),
        )
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MsField("Tap (ms)", tapText, { tapText = it }, Modifier.weight(1f), "ms_tap_input")
        MsField("Pré-vérif (ms)", initVerifyText, { initVerifyText = it }, Modifier.weight(1f), "ms_init_verify_input")
        MsField("Poll ♥ (ms)", pollText, { pollText = it }, Modifier.weight(1f), "ms_poll_input")
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MsField("Attente max ♥ (ms)", maxWaitText, { maxWaitText = it }, Modifier.weight(1f), "ms_max_wait_input")
        MsField("Post-scroll (ms)", settleText, { settleText = it }, Modifier.weight(1f), "ms_settle_input")
        MsField("Inter-boucle (ms)", loopText, { loopText = it }, Modifier.weight(1f), "ms_loop_input")
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MsField("Swipe (ms)", swipeText, { swipeText = it }, Modifier.weight(1f), "ms_swipe_input")
        MsField("Ouvrir vidéo (ms)", videoOpenText, { videoOpenText = it }, Modifier.weight(1f), "ms_video_open_input")
        MsField("Retour liste (ms)", videoReturnText, { videoReturnText = it }, Modifier.weight(1f), "ms_video_return_input")
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
          onClick = {
            tapText = "12"; initVerifyText = "35"; pollText = "25"; maxWaitText = "480"
            settleText = "60"; loopText = "0"; swipeText = "65"; videoOpenText = "35"; videoReturnText = "30"
            commitCustomTimings()
          },
          border = BorderStroke(1.dp, theme.border),
          contentPadding = PaddingValues(horizontal = 10.dp),
          modifier = Modifier.weight(1f).heightIn(min = 48.dp),
        ) {
          Icon(Icons.Rounded.Bolt, contentDescription = null, tint = theme.amber, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(4.dp))
          Text("Rapide Sûr", color = theme.textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
        }
        Button(
          onClick = { commitCustomTimings() },
          colors = ButtonDefaults.buttonColors(containerColor = theme.primary, contentColor = theme.onPrimary),
          modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("apply_custom_ms_button"),
        ) {
          Text("Appliquer les ms", fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
      }
    }

    // Paliers rapides
    Text("Paliers rapides", color = theme.textSecondary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      SpeedPreset.entries.forEach { preset ->
        val selected = !state.useCustomTimings && kotlin.math.abs(state.speedPercent - preset.percent) <= 5
        val presetProfile = SpeedProfile.fromPercent(preset.percent)
        Surface(
          shape = RoundedCornerShape(16.dp),
          color = if (selected) theme.primarySoft else theme.surface,
          border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) theme.primary else theme.border),
          modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(16.dp))
            .clickable { AFreeCoordinator.setSpeedPreset(preset) }
            .testTag("speed_${preset.name.lowercase()}"),
        ) {
          Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                "${preset.label} (${preset.percent}%)",
                color = if (selected) theme.primaryLight else theme.textPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
              )
              Text(
                "${preset.subtitle} • poll ${presetProfile.verifyPollMs}ms • scroll ${presetProfile.scrollSettleMs}ms",
                color = theme.textMuted,
                fontSize = 11.sp,
              )
            }
            if (selected) {
              Icon(Icons.Rounded.CheckCircle, contentDescription = "Vitesse active", tint = theme.primary)
            }
          }
        }
      }
    }

    // Contrôle flottant
    ThemedCard {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          modifier = Modifier.weight(1f),
        ) {
          Icon(Icons.Rounded.Layers, contentDescription = null, tint = theme.primaryLight)
          Column {
            Text("Contrôle flottant", color = theme.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text("Pilule compacte en haut à gauche (hors zone cœur)", color = theme.textMuted, fontSize = 11.sp)
          }
        }
        Switch(
          checked = state.showFloatingOverlay,
          onCheckedChange = { AFreeCoordinator.setShowFloatingOverlay(it) },
          colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = theme.primary),
          modifier = Modifier.testTag("toggle_overlay_switch"),
        )
      }
    }

    // Plafond global de likes (0 = illimité)
    ThemedCard {
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text("Plafond global session (0 = ∞)", color = theme.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Text(
          if (state.maxLikesLimit == 0) "Illimité" else "${state.maxLikesLimit}",
          color = theme.primaryLight,
          fontWeight = FontWeight.Bold,
          fontSize = 13.sp,
        )
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
          value = maxLikesText,
          onValueChange = { raw ->
            val clean = raw.filter { it.isDigit() }.take(7)
            maxLikesText = clean
            AFreeCoordinator.setMaxLikesLimit(clean.toIntOrNull() ?: 0)
          },
          label = { Text("Limite globale") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          colors = themedTextFieldColors(),
          modifier = Modifier.weight(1f).testTag("max_likes_input"),
        )
        OutlinedButton(
          onClick = { AFreeCoordinator.setMaxLikesLimit(0) },
          border = BorderStroke(1.dp, theme.border),
          modifier = Modifier.heightIn(min = 48.dp),
        ) {
          Text("Illimité", color = theme.textPrimary, fontSize = 12.sp)
        }
      }
    }

    // Détection automatique stricte
    ThemedCard {
      Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
      ) {
        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = theme.primary, modifier = Modifier.size(22.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text("Protection stricte 0 délike (tous modes)", color = theme.textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
          Text(
            "Reconnaît le bouton Play ▶, le cœur Shorts et la pilule J'aime (sans confondre l'avatar orange du créateur). En cas de délike accidentel ou rebond, re-like immédiatement 1 fois puis vérifie l'orange stable.",
            color = theme.textSecondary,
            fontSize = 12.sp,
            lineHeight = 17.sp,
          )
        }
      }
    }
  }
}

@Composable
private fun MsField(
  label: String,
  value: String,
  onValueChange: (String) -> Unit,
  modifier: Modifier,
  tag: String,
) {
  OutlinedTextField(
    value = value,
    onValueChange = { raw -> onValueChange(raw.filter { it.isDigit() }.take(8)) },
    label = { Text(label, fontSize = 10.sp, maxLines = 1) },
    singleLine = true,
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    colors = themedTextFieldColors(),
    modifier = modifier.testTag(tag),
  )
}
