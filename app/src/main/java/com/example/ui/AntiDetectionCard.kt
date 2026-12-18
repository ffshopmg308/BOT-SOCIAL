package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import com.example.automation.AntiDetectionConfig
import com.example.automation.AntiDetectionEngine
import com.example.automation.AntiDetectionLevel
import com.example.automation.AutomationPhase
import com.example.automation.AutomationState
import com.example.ui.theme.AFreeBorder
import com.example.ui.theme.AFreeGreen
import com.example.ui.theme.AFreeGreenSoft
import com.example.ui.theme.AFreeOrange
import com.example.ui.theme.AFreeOrangeDark
import com.example.ui.theme.AFreeOrangeSoft
import com.example.ui.theme.AFreeRed
import com.example.ui.theme.AFreeRedSoft
import com.example.ui.theme.AFreeSurface
import com.example.ui.theme.AFreeSurfaceMuted
import com.example.ui.theme.AFreeTextPrimary
import com.example.ui.theme.AFreeTextSecondary

@Composable
fun AntiDetectionCard(
  state: AutomationState,
  onConfigChange: (AntiDetectionConfig) -> Unit,
) {
  val cfg = state.antiDetectionConfig
  val stealth = state.stealthScore
  val badgeBg =
    when {
      !cfg.enabled || stealth.scorePercent == 0 -> AFreeRedSoft
      stealth.scorePercent >= 70 -> AFreeGreenSoft
      else -> AFreeOrangeSoft
    }
  val badgeFg =
    when {
      !cfg.enabled || stealth.scorePercent == 0 -> AFreeRed
      stealth.scorePercent >= 70 -> AFreeGreen
      else -> AFreeOrangeDark
    }

  Surface(
    shape = RoundedCornerShape(22.dp),
    color = AFreeSurface,
    border = BorderStroke(1.dp, if (cfg.enabled && stealth.scorePercent >= 70) AFreeGreen.copy(alpha = 0.35f) else AFreeBorder),
    modifier = Modifier.fillMaxWidth().testTag("anti_detection_card"),
  ) {
    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      // Header
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          modifier = Modifier.weight(1f),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Box(
            modifier = Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(badgeBg),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = if (cfg.enabled) Icons.Rounded.VerifiedUser else Icons.Rounded.Shield,
              contentDescription = "Anti-détection",
              tint = badgeFg,
              modifier = Modifier.size(20.dp),
            )
          }
          Column {
            Text(
              text = "Système anti-détection",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
              color = AFreeTextPrimary,
            )
            Text(
              text = "${stealth.label} • ${stealth.scorePercent}%",
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.Bold,
              color = badgeFg,
            )
          }
        }
        Switch(
          checked = cfg.enabled,
          onCheckedChange = { enabled ->
            if (!enabled) {
              onConfigChange(cfg.copy(enabled = false))
            } else {
              val nextLevel = if (cfg.level == AntiDetectionLevel.OFF) AntiDetectionLevel.BALANCED else cfg.level
              onConfigChange(cfg.copy(enabled = true, level = nextLevel))
            }
          },
          colors = SwitchDefaults.colors(
            checkedThumbColor = Color.White,
            checkedTrackColor = AFreeGreen,
            uncheckedThumbColor = Color.White,
            uncheckedTrackColor = AFreeBorder,
          ),
          modifier = Modifier.testTag("anti_detection_master_switch"),
        )
      }

      // Protection score meter
      LinearProgressIndicator(
        progress = { (stealth.scorePercent / 100f).coerceIn(0f, 1f) },
        color = badgeFg,
        trackColor = AFreeSurfaceMuted,
        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(99.dp)),
      )

      // Level selector presets
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        AntiDetectionLevel.entries.forEach { level ->
          val selected = cfg.effectiveLevel == level
          FilterChip(
            selected = selected,
            onClick = { onConfigChange(AntiDetectionEngine.presetConfig(level)) },
            label = {
              Text(
                text = level.label,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
              )
            },
            colors = FilterChipDefaults.filterChipColors(
              selectedContainerColor = if (level == AntiDetectionLevel.OFF) AFreeRed else AFreeOrange,
              selectedLabelColor = Color.White,
              containerColor = AFreeSurfaceMuted,
              labelColor = AFreeTextSecondary,
            ),
            border = null,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("anti_detection_level_${level.name.lowercase()}"),
          )
        }
      }

      Text(
        text = cfg.effectiveLevel.description,
        style = MaterialTheme.typography.bodySmall,
        color = AFreeTextSecondary,
      )

      // Live telemetry strip
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StealthStatTile(
          label = "Dernière heure",
          value = if (cfg.hourlyLikeCapEnabled) "${state.likesInLastHour}/${cfg.maxLikesPerHour}" else "${state.likesInLastHour}",
          modifier = Modifier.weight(1f),
        )
        StealthStatTile(
          label = "Sauts naturels",
          value = state.naturalSkipsCount.toString(),
          modifier = Modifier.weight(1f),
        )
        StealthStatTile(
          label = "Pauses",
          value = state.restBreaksCount.toString(),
          modifier = Modifier.weight(1f),
        )
      }

      // Active cooldown banner if cooling down
      if (state.phase == AutomationPhase.COOLING_DOWN && state.cooldownRemainingSec > 0) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = AFreeOrangeSoft,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
              text = "Pause en cours : ${state.cooldownRemainingSec}s restantes",
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.Bold,
              color = AFreeOrangeDark,
            )
            state.lastCooldownReason?.let { reason ->
              Text(reason, style = MaterialTheme.typography.labelSmall, color = AFreeTextPrimary)
            }
          }
        }
      }

      if (cfg.enabled && cfg.level != AntiDetectionLevel.OFF) {
        HorizontalDivider(color = AFreeBorder, thickness = 1.dp)

        StealthToggleRow(
          title = "Gestes organiques (Bézier)",
          subtitle = "Swipes courbés et points de clic naturellement décalés",
          checked = cfg.organicGestures,
          onCheckedChange = { onConfigChange(cfg.copy(organicGestures = it)) },
        )
        StealthToggleRow(
          title = "Temps de visionnage naturel",
          subtitle = "Délais variables avant like (s'attarde parfois plus longtemps)",
          checked = cfg.naturalWatchTime,
          onCheckedChange = { onConfigChange(cfg.copy(naturalWatchTime = it)) },
        )
        StealthToggleRow(
          title = "Sauts aléatoires",
          subtitle = "Ignore parfois une vidéo (~${(AntiDetectionEngine.skipProbability(cfg) * 100).toInt()}%) comme un humain",
          checked = cfg.randomSkipEnabled,
          onCheckedChange = { onConfigChange(cfg.copy(randomSkipEnabled = it)) },
        )
        StealthToggleRow(
          title = "Pauses de repos automatiques",
          subtitle = "Micro-pause aléatoire après une série de likes",
          checked = cfg.autoRestBreaks,
          onCheckedChange = { onConfigChange(cfg.copy(autoRestBreaks = it)) },
        )
        StealthToggleRow(
          title = "Plafond horaire de sécurité",
          subtitle = "Met en pause automatiquement si la limite par heure est atteinte",
          checked = cfg.hourlyLikeCapEnabled,
          onCheckedChange = { onConfigChange(cfg.copy(hourlyLikeCapEnabled = it)) },
        )

        if (cfg.hourlyLikeCapEnabled) {
          Spacer(Modifier.height(2.dp))
          Text(
            text = "Limite max : ${cfg.maxLikesPerHour} likes / heure",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = AFreeTextPrimary,
          )
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            listOf(60, 100, 120, 180, 240, 300).forEach { cap ->
              val selected = cfg.maxLikesPerHour == cap
              FilterChip(
                selected = selected,
                onClick = { onConfigChange(cfg.copy(maxLikesPerHour = cap)) },
                label = { Text("$cap/h", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false) },
                colors = FilterChipDefaults.filterChipColors(
                  selectedContainerColor = AFreeOrange,
                  selectedLabelColor = Color.White,
                  containerColor = AFreeSurfaceMuted,
                  labelColor = AFreeTextSecondary,
                ),
                border = null,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("hourly_cap_chip_$cap"),
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun StealthStatTile(label: String, value: String, modifier: Modifier = Modifier) {
  Surface(shape = RoundedCornerShape(12.dp), color = AFreeSurfaceMuted, modifier = modifier) {
    Column(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.ExtraBold, color = AFreeTextPrimary)
      Text(label, style = MaterialTheme.typography.labelSmall, color = AFreeTextSecondary, maxLines = 1, fontSize = 10.sp)
    }
  }
}

@Composable
private fun StealthToggleRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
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
      colors = SwitchDefaults.colors(
        checkedThumbColor = Color.White,
        checkedTrackColor = AFreeOrange,
        uncheckedThumbColor = Color.White,
        uncheckedTrackColor = AFreeBorder,
      ),
    )
  }
}
