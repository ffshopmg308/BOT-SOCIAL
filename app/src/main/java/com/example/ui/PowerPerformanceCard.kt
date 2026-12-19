package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import com.example.automation.PerformanceEngine
import com.example.automation.SystemPowerAnalysis
import com.example.automation.SystemPowerMetric
import com.example.ui.theme.AFreeBorder
import com.example.ui.theme.AFreeGreen
import com.example.ui.theme.AFreeOrange
import com.example.ui.theme.AFreeOrangeDark
import com.example.ui.theme.AFreeOrangeSoft
import com.example.ui.theme.AFreeSurface
import com.example.ui.theme.AFreeSurfaceMuted
import com.example.ui.theme.AFreeTextPrimary
import com.example.ui.theme.AFreeTextSecondary

@Composable
fun PerformanceSettingsScreen(
  state: AutomationState,
  analysis: SystemPowerAnalysis,
  onPowerChange: (Int) -> Unit,
  onFastBoostToggle: (Boolean) -> Unit,
  onLikeXChange: (Float) -> Unit,
  onLikeYChange: (Float) -> Unit,
  onAutoDetectHeartToggle: (Boolean) -> Unit,
  onRescanHeart: () -> Unit,
  onResetCalibration: () -> Unit,
  onShowOverlayToggle: (Boolean) -> Unit,
  onAntiDuplicateToggle: (Boolean) -> Unit,
  onAutoRefreshToggle: (Boolean) -> Unit,
  onOcrToggle: (Boolean) -> Unit,
  onAntiDetectionConfigChange: (com.example.automation.AntiDetectionConfig) -> Unit,
  onRunAnalysis: () -> Unit,
  onApplyRecommended: (Int) -> Unit,
  onClearMemory: () -> Unit,
) {
  val profile = state.performanceProfile
  val timings = state.afreeTimings

  Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
    // 1. Speed & Power Card
    Surface(
      shape = RoundedCornerShape(22.dp),
      color = AFreeSurface,
      border = BorderStroke(1.dp, AFreeBorder),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
              modifier = Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(AFreeOrangeSoft),
              contentAlignment = Alignment.Center,
            ) {
              Icon(Icons.Rounded.Speed, contentDescription = null, tint = AFreeOrange, modifier = Modifier.size(20.dp))
            }
            Column {
              Text("Vitesse & Puissance", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = AFreeTextPrimary)
              Text(profile.modeLabel, style = MaterialTheme.typography.labelSmall, color = AFreeOrangeDark, fontWeight = FontWeight.SemiBold)
            }
          }
          Surface(shape = RoundedCornerShape(99.dp), color = AFreeOrangeSoft) {
            Text(
              text = "${state.powerLevelPercent}%",
              fontWeight = FontWeight.ExtraBold,
              color = AFreeOrangeDark,
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
            )
          }
        }

        Slider(
          value = state.powerLevelPercent.toFloat(),
          onValueChange = { onPowerChange(it.toInt()) },
          valueRange = PerformanceEngine.MIN_POWER_PERCENT.toFloat()..PerformanceEngine.MAX_POWER_PERCENT.toFloat(),
          colors = SliderDefaults.colors(
            thumbColor = AFreeOrange,
            activeTrackColor = AFreeOrange,
            inactiveTrackColor = AFreeSurfaceMuted,
          ),
          modifier = Modifier.fillMaxWidth().testTag("power_slider"),
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          listOf(50 to "Éco", 100 to "Norm.", 140 to "Turbo", 170 to "Max", 200 to "x2").forEach { (pct, lbl) ->
            val selected = kotlin.math.abs(state.powerLevelPercent - pct) <= 8
            FilterChip(
              selected = selected,
              onClick = { onPowerChange(pct) },
              label = { Text(lbl, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false) },
              colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = AFreeOrange,
                selectedLabelColor = Color.White,
                containerColor = AFreeSurfaceMuted,
                labelColor = AFreeTextSecondary,
              ),
              border = null,
              modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("power_preset_$pct"),
            )
          }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          TimingPill("Scroll", "${timings.swipeDurationMs} ms", Modifier.weight(1f))
          TimingPill("Vérif orange", "${timings.postLikeVerifyDelayMs} ms", Modifier.weight(1f))
          TimingPill("Attente vidéo", "${timings.postScrollSettleMs} ms", Modifier.weight(1f))
        }
      }
    }

    // 2. Anti-Detection System Card
    AntiDetectionCard(
      state = state,
      onConfigChange = onAntiDetectionConfigChange,
    )

    // 3. Automatic Heart Button Detection Card (manual X/Y shown only as fallback)
    val previewX =
      if (state.autoDetectHeartPosition) state.autoDetectedHeartXRatio ?: state.likeButtonXRatio
      else state.likeButtonXRatio
    val previewY =
      if (state.autoDetectHeartPosition) state.autoDetectedHeartYRatio ?: state.likeButtonYRatio
      else state.likeButtonYRatio

    Surface(
      shape = RoundedCornerShape(22.dp),
      color = AFreeSurface,
      border = BorderStroke(1.dp, AFreeBorder),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
              modifier = Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(AFreeOrangeSoft),
              contentAlignment = Alignment.Center,
            ) {
              Icon(Icons.Rounded.CenterFocusStrong, contentDescription = null, tint = AFreeOrange, modifier = Modifier.size(20.dp))
            }
            Column {
              Text("Position du bouton cœur", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = AFreeTextPrimary)
              Text(
                if (state.autoDetectHeartPosition) "Multi-appareils automatique" else "Réglage manuel de secours",
                style = MaterialTheme.typography.labelSmall,
                color = if (state.autoDetectHeartPosition) AFreeGreen else AFreeOrangeDark,
                fontWeight = FontWeight.SemiBold,
              )
            }
          }
          if (state.autoDetectHeartPosition) {
            OutlinedButton(
              onClick = onRescanHeart,
              border = BorderStroke(1.dp, AFreeBorder),
              shape = RoundedCornerShape(10.dp),
              modifier = Modifier.minimumInteractiveComponentSize().testTag("rescan_heart_button"),
            ) {
              Icon(Icons.Rounded.Refresh, contentDescription = null, tint = AFreeTextSecondary, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("Scanner", color = AFreeTextSecondary, fontSize = 12.sp)
            }
          } else {
            OutlinedButton(
              onClick = onResetCalibration,
              border = BorderStroke(1.dp, AFreeBorder),
              shape = RoundedCornerShape(10.dp),
              modifier = Modifier.minimumInteractiveComponentSize().testTag("reset_calibration_button"),
            ) {
              Icon(Icons.Rounded.Refresh, contentDescription = null, tint = AFreeTextSecondary, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("Défaut", color = AFreeTextSecondary, fontSize = 12.sp)
            }
          }
        }

        OptionSwitchRow(
          title = "Détection automatique",
          subtitle = "Localise seul le cœur sur la colonne droite selon l'écran du téléphone",
          checked = state.autoDetectHeartPosition,
          onCheckedChange = onAutoDetectHeartToggle,
          switchTestTag = "auto_detect_heart_switch",
        )

        val autoDetected = state.autoDetectedHeartXRatio != null && state.autoDetectedHeartYRatio != null
        val badgeText =
          when {
            !state.autoDetectHeartPosition -> "Mode manuel actif — X=${(state.likeButtonXRatio * 100).toInt()}% • Y=${(state.likeButtonYRatio * 100).toInt()}%"
            autoDetected -> "Auto-détecté : X=${((state.autoDetectedHeartXRatio ?: 0f) * 100).toInt()}% • Y=${((state.autoDetectedHeartYRatio ?: 0f) * 100).toInt()}% (${state.autoDetectSourceLabel})"
            else -> "Scan automatique prêt dès l'ouverture d'AFree Shorts"
          }
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = if (state.autoDetectHeartPosition && autoDetected) AFreeGreen.copy(alpha = 0.12f) else AFreeSurfaceMuted,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = badgeText,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (state.autoDetectHeartPosition && autoDetected) AFreeGreen else AFreeTextSecondary,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
          )
        }

        if (state.autoDetectHeartPosition) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            AFreeMiniShortsPreview(
              likeXRatio = previewX,
              likeYRatio = previewY,
              isHeartOrange = true,
              modifier = Modifier.width(64.dp).height(114.dp),
            )
            Text(
              text = "Aucun réglage X/Y requis pour partager l'application. Le bot repère automatiquement le bouton cœur (en haut de la pile droite) même s'il est plus haut ou plus bas sur un autre modèle.",
              style = MaterialTheme.typography.bodySmall,
              color = AFreeTextSecondary,
              modifier = Modifier.weight(1f),
            )
          }
        } else {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            AFreeMiniShortsPreview(
              likeXRatio = previewX,
              likeYRatio = previewY,
              isHeartOrange = true,
              modifier = Modifier.width(74.dp).height(132.dp),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Text("Horizontal (X) : ${(state.likeButtonXRatio * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = AFreeTextPrimary)
              Slider(
                value = state.likeButtonXRatio,
                onValueChange = onLikeXChange,
                valueRange = 0.78f..0.95f,
                colors = SliderDefaults.colors(thumbColor = AFreeOrange, activeTrackColor = AFreeOrange),
                modifier = Modifier.testTag("calibration_x_slider"),
              )
              Text("Vertical (Y) : ${(state.likeButtonYRatio * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = AFreeTextPrimary)
              Slider(
                value = state.likeButtonYRatio,
                onValueChange = onLikeYChange,
                valueRange = 0.22f..0.78f,
                colors = SliderDefaults.colors(thumbColor = AFreeOrange, activeTrackColor = AFreeOrange),
                modifier = Modifier.testTag("calibration_y_slider"),
              )
            }
          }
        }
      }
    }

    // 3. Hardware Analysis Card
    Surface(
      shape = RoundedCornerShape(22.dp),
      color = AFreeSurface,
      border = BorderStroke(1.dp, AFreeBorder),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
          Column(modifier = Modifier.weight(1f)) {
            Text("Analyse du téléphone", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = AFreeTextPrimary)
            Text(state.formattedHardwareSummary, style = MaterialTheme.typography.labelSmall, color = AFreeTextSecondary)
          }
          Text(
            text = "${analysis.overallScorePercent}/100",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.ExtraBold,
            color = AFreeOrange,
          )
        }

        AnalysisBar(analysis.visionMetric)
        AnalysisBar(analysis.scrollMetric)
        AnalysisBar(analysis.workflowMetric)

        analysis.bottleneckTip?.let { tip ->
          Text(tip, style = MaterialTheme.typography.bodySmall, color = AFreeTextSecondary)
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedButton(
            onClick = onRunAnalysis,
            border = BorderStroke(1.dp, AFreeBorder),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.weight(1f).height(48.dp).minimumInteractiveComponentSize().testTag("run_analysis_button"),
          ) {
            Text("Analyser", color = AFreeTextPrimary, fontWeight = FontWeight.SemiBold)
          }
          Button(
            onClick = { onApplyRecommended(analysis.recommendedMaxPowerPercent) },
            colors = ButtonDefaults.buttonColors(containerColor = AFreeOrange, contentColor = Color.White),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.weight(1f).height(48.dp).minimumInteractiveComponentSize().testTag("apply_recommended_power_button"),
          ) {
            Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Appliquer ${analysis.recommendedMaxPowerPercent}%", fontWeight = FontWeight.Bold)
          }
        }
      }
    }

    // 4. Smart Options Card
    Surface(
      shape = RoundedCornerShape(22.dp),
      color = AFreeSurface,
      border = BorderStroke(1.dp, AFreeBorder),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Options intelligentes", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = AFreeTextPrimary)
        Spacer(Modifier.height(4.dp))
        OptionSwitchRow("Fenêtre flottante (HUD)", "Affiche Play/Pause et compteurs sur AFree", state.showOverlayWhenIdle, onShowOverlayToggle)
        OptionSwitchRow("Anti-doublon @auteur", "Mémorise les vidéos déjà likées pour ne pas les dé-liker", state.antiDuplicateEnabled, onAntiDuplicateToggle)
        OptionSwitchRow("Actualisation auto (↻)", "Rafraîchit si la même vidéo revient 3 fois", state.autoRefreshOnStuck, onAutoRefreshToggle)
        OptionSwitchRow("Lecture OCR des légendes", "Renforce la détection anti-doublon (Android 11+)", state.ocrEnabled, onOcrToggle, enabled = state.isOcrSupportedOnDevice)
        OptionSwitchRow("Boost détection +20%", "Accélère la boucle d'analyse du cœur orange", state.fastDetectionBoost, onFastBoostToggle)

        Spacer(Modifier.height(6.dp))
        OutlinedButton(
          onClick = onClearMemory,
          border = BorderStroke(1.dp, AFreeBorder),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth().height(48.dp).minimumInteractiveComponentSize().testTag("clear_video_memory_button"),
        ) {
          Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = AFreeTextSecondary, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text("Vider la mémoire (${state.knownLikedMemorySize} vidéos)", color = AFreeTextSecondary, fontWeight = FontWeight.SemiBold)
        }
      }
    }
  }
}

@Composable
private fun TimingPill(label: String, value: String, modifier: Modifier = Modifier) {
  Surface(shape = RoundedCornerShape(12.dp), color = AFreeSurfaceMuted, modifier = modifier) {
    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
      Text(label, style = MaterialTheme.typography.labelSmall, color = AFreeTextSecondary, maxLines = 1)
      Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = AFreeTextPrimary)
    }
  }
}

@Composable
private fun AnalysisBar(metric: SystemPowerMetric) {
  Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      Text(metric.title, style = MaterialTheme.typography.labelMedium, color = AFreeTextPrimary, fontWeight = FontWeight.SemiBold)
      Text("${metric.scorePercent}% • ${metric.statusLabel}", style = MaterialTheme.typography.labelSmall, color = AFreeGreen, fontWeight = FontWeight.Bold)
    }
    LinearProgressIndicator(
      progress = { (metric.scorePercent / 100f).coerceIn(0f, 1f) },
      color = if (metric.scorePercent >= 80) AFreeOrange else AFreeGreen,
      trackColor = AFreeSurfaceMuted,
      modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(99.dp)),
    )
    Text(metric.detail, style = MaterialTheme.typography.labelSmall, color = AFreeTextSecondary)
  }
}

@Composable
private fun OptionSwitchRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  enabled: Boolean = true,
  switchTestTag: String? = null,
) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
      Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = AFreeTextPrimary)
      Text(subtitle, style = MaterialTheme.typography.labelSmall, color = AFreeTextSecondary)
    }
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      enabled = enabled,
      colors = SwitchDefaults.colors(
        checkedThumbColor = Color.White,
        checkedTrackColor = AFreeOrange,
        uncheckedThumbColor = Color.White,
        uncheckedTrackColor = AFreeBorder,
      ),
      modifier = if (switchTestTag != null) Modifier.testTag(switchTestTag) else Modifier,
    )
  }
}
