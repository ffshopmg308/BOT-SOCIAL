package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.DashboardCustomize
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.automation.AutomationState
import com.example.automation.BotRuntimeState
import com.example.automation.BotZoneFraction
import com.example.automation.MultiBotConfigState
import com.example.ui.theme.AlertRed
import com.example.ui.theme.ElectricOrange
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SkyCyan
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.SlateSurfaceElevated
import com.example.ui.theme.TelemetryGreen
import com.example.ui.theme.WarmAmber

@Composable
fun MultiBotScreen(
  automationState: AutomationState,
  multiBotState: MultiBotConfigState,
  onToggleMultiBot: (Boolean) -> Unit,
  onSelectBotCount: (Int) -> Unit,
  onStartZoneConfig: () -> Unit,
  onCancelZoneConfig: () -> Unit,
  onResetZones: () -> Unit,
  onStartAutomation: () -> Unit,
  onTogglePause: () -> Unit,
  onStopAutomation: () -> Unit,
  onNavigateBack: () -> Unit,
) {
  BackHandler {
    onNavigateBack()
  }

  LazyColumn(
    modifier = Modifier.widthIn(max = 680.dp).fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    item {
      MultiBotHeaderCard(
        multiBotState = multiBotState,
        onToggleMultiBot = onToggleMultiBot,
      )
    }

    item {
      MultiBotCountAndZonesCard(
        automationState = automationState,
        multiBotState = multiBotState,
        onSelectBotCount = onSelectBotCount,
        onStartZoneConfig = onStartZoneConfig,
        onCancelZoneConfig = onCancelZoneConfig,
        onResetZones = onResetZones,
      )
    }

    item {
      MultiBotControlBar(
        automationState = automationState,
        multiBotState = multiBotState,
        onEnableAndStart = {
          if (!multiBotState.isMultiBotEnabled) {
            onToggleMultiBot(true)
          }
          onStartAutomation()
        },
        onTogglePause = onTogglePause,
        onStop = onStopAutomation,
      )
    }

    item {
      MultiBotRuntimeFeedCard(
        multiBotState = multiBotState,
      )
    }

    item {
      MultiBotArchitectureNoteCard()
    }
  }
}

@Composable
private fun MultiBotHeaderCard(
  multiBotState: MultiBotConfigState,
  onToggleMultiBot: (Boolean) -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(20.dp),
    color = SlateSurface,
    border =
      BorderStroke(
        1.dp,
        if (multiBotState.isMultiBotEnabled) ElectricOrange.copy(alpha = 0.65f) else SlateBorder,
      ),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.DashboardCustomize,
          contentDescription = null,
          tint = ElectricOrange,
          modifier = Modifier.size(22.dp),
        )
        Text(
          text = "Multi-Bot Web",
          style = MaterialTheme.typography.titleLarge,
          color = MaterialTheme.colorScheme.onSurface,
          modifier = Modifier.weight(1f),
        )
        Surface(
          color = WarmAmber.copy(alpha = 0.16f),
          shape = CircleShape,
          border = BorderStroke(1.dp, WarmAmber.copy(alpha = 0.55f)),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Science,
              contentDescription = null,
              tint = WarmAmber,
              modifier = Modifier.size(13.dp),
            )
            Text(
              text = "EXPÉRIMENTAL",
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.Bold,
              color = WarmAmber,
            )
          }
        }
      }

      Text(
        text =
          "Exécute plusieurs comptes pr.social + Instagram 100% Web en parallèle dans des fenêtres flottantes ou écran scindé.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      HorizontalDivider(color = SlateBorder)

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
          Text(
            text = "Activer le mode Multi-Bot",
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text =
              if (multiBotState.isMultiBotEnabled) {
                "Actif — le bouton Démarrer pilote vos ${multiBotState.botCount} zones Web."
              } else {
                "Désactivé — PR BOT normal (mono-fenêtre + IG Lite/Web) fonctionne à l'identique."
              },
            style = MaterialTheme.typography.labelSmall,
            color = if (multiBotState.isMultiBotEnabled) TelemetryGreen else MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Switch(
          checked = multiBotState.isMultiBotEnabled,
          onCheckedChange = onToggleMultiBot,
          colors =
            SwitchDefaults.colors(
              checkedThumbColor = Color.White,
              checkedTrackColor = ElectricOrange,
            ),
          modifier = Modifier.testTag("multibot_enable_switch"),
        )
      }
    }
  }
}

@Composable
private fun MultiBotCountAndZonesCard(
  automationState: AutomationState,
  multiBotState: MultiBotConfigState,
  onSelectBotCount: (Int) -> Unit,
  onStartZoneConfig: () -> Unit,
  onCancelZoneConfig: () -> Unit,
  onResetZones: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(20.dp),
    color = SlateSurface,
    border = BorderStroke(1.dp, SlateBorder),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Nombre de bots (fenêtres)",
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = if (multiBotState.zonesConfirmed) "Zones confirmées ✓" else "Zones par défaut",
          style = MaterialTheme.typography.labelSmall,
          fontWeight = FontWeight.SemiBold,
          color = if (multiBotState.zonesConfirmed) TelemetryGreen else WarmAmber,
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        (MultiBotConfigState.MIN_BOTS..MultiBotConfigState.MAX_BOTS).forEach { count ->
          FilterChip(
            selected = multiBotState.botCount == count,
            onClick = { onSelectBotCount(count) },
            label = { Text("$count") },
            colors =
              FilterChipDefaults.filterChipColors(
                selectedContainerColor = ElectricOrange.copy(alpha = 0.22f),
                selectedLabelColor = ElectricOrange,
              ),
            modifier = Modifier.weight(1f).testTag("multibot_count_$count"),
          )
        }
      }

      // Visual mini-map of configured screen zones
      BoxWithConstraints(
        modifier =
          Modifier.fillMaxWidth(0.54f)
            .align(Alignment.CenterHorizontally)
            .aspectRatio(9f / 16f)
            .clip(RoundedCornerShape(16.dp))
            .background(ObsidianBg)
            .border(1.dp, SlateBorder, RoundedCornerShape(16.dp)),
      ) {
        val previewW = maxWidth
        val previewH = maxHeight
        multiBotState.zones.take(multiBotState.botCount).forEach { zone ->
          val zoneColor = Color(android.graphics.Color.parseColor(BotZoneFraction.colorHexForBot(zone.botIndex)))
          val xDp = previewW * zone.leftRatio
          val yDp = previewH * zone.topRatio
          val wDp = (previewW * (zone.rightRatio - zone.leftRatio)).coerceAtLeast(24.dp)
          val hDp = (previewH * (zone.bottomRatio - zone.topRatio)).coerceAtLeast(24.dp)
          Box(
            modifier =
              Modifier.offset(x = xDp, y = yDp)
                .size(width = wDp, height = hDp)
                .clip(RoundedCornerShape(8.dp))
                .background(zoneColor.copy(alpha = 0.22f))
                .border(1.5.dp, zoneColor, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
          ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
              Text(
                text = "Bot ${zone.botIndex + 1}",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = zoneColor,
              )
              Text(
                text = zone.formattedPercentSummary(),
                fontSize = 9.sp,
                color = Color.White.copy(alpha = 0.85f),
              )
            }
          }
        }
      }

      if (multiBotState.isConfiguringZones) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = ElectricOrange.copy(alpha = 0.12f),
          border = BorderStroke(1.dp, ElectricOrange.copy(alpha = 0.5f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text =
                "Éditeur ouvert sur l'écran : Bot ${multiBotState.configuringBotIndex + 1}/${multiBotState.botCount}. Déplacez le cadre sur votre fenêtre navigateur, ajustez ◢ puis touchez « ✓ Confirmer ».",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurface,
            )
            OutlinedButton(
              onClick = onCancelZoneConfig,
              border = BorderStroke(1.dp, AlertRed.copy(alpha = 0.6f)),
              colors = ButtonDefaults.outlinedButtonColors(contentColor = AlertRed),
              modifier = Modifier.fillMaxWidth().height(48.dp).testTag("multibot_cancel_zones_btn"),
            ) {
              Text("Fermer l'éditeur de zones")
            }
          }
        }
      } else {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Button(
            onClick = onStartZoneConfig,
            enabled = automationState.isAccessibilityEnabled,
            colors =
              ButtonDefaults.buttonColors(
                containerColor = SlateSurfaceElevated,
                contentColor = SkyCyan,
                disabledContainerColor = SlateSurfaceElevated.copy(alpha = 0.5f),
              ),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.weight(1f).height(48.dp).testTag("multibot_configure_zones_btn"),
          ) {
            Icon(Icons.Rounded.CropFree, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(
              text = "Définir zones (${multiBotState.botCount})",
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              fontWeight = FontWeight.SemiBold,
            )
          }

          OutlinedButton(
            onClick = onResetZones,
            border = BorderStroke(1.dp, SlateBorder),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.height(48.dp).testTag("multibot_reset_zones_btn"),
          ) {
            Icon(Icons.Rounded.RestartAlt, contentDescription = "Réinitialiser les zones", modifier = Modifier.size(18.dp))
          }
        }
        if (!automationState.isAccessibilityEnabled) {
          Text(
            text = "Activez le service d'accessibilité PR BOT pour afficher le cadre redimensionnable par-dessus vos navigateurs.",
            style = MaterialTheme.typography.labelSmall,
            color = WarmAmber,
          )
        }
      }
    }
  }
}

@Composable
private fun MultiBotControlBar(
  automationState: AutomationState,
  multiBotState: MultiBotConfigState,
  onEnableAndStart: () -> Unit,
  onTogglePause: () -> Unit,
  onStop: () -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    if (!automationState.isRunning) {
      Button(
        onClick = onEnableAndStart,
        enabled = automationState.isAccessibilityEnabled,
        colors =
          ButtonDefaults.buttonColors(
            containerColor = ElectricOrange,
            contentColor = Color.White,
            disabledContainerColor = SlateSurfaceElevated,
          ),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.weight(1f).height(52.dp).testTag("multibot_start_button"),
      ) {
        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(8.dp))
        Text(
          text = "Démarrer Multi-Bot (${multiBotState.botCount} zones)",
          fontWeight = FontWeight.Bold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    } else {
      Button(
        onClick = onTogglePause,
        colors =
          ButtonDefaults.buttonColors(
            containerColor = if (automationState.isPaused) TelemetryGreen else WarmAmber,
            contentColor = Color(0xFF0A0E17),
          ),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.weight(1f).height(52.dp).testTag("multibot_pause_button"),
      ) {
        Icon(
          imageVector = if (automationState.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
          contentDescription = null,
          modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(if (automationState.isPaused) "Reprendre" else "Pause", fontWeight = FontWeight.Bold)
      }

      OutlinedButton(
        onClick = onStop,
        border = BorderStroke(1.dp, AlertRed.copy(alpha = 0.65f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = AlertRed),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.height(52.dp).testTag("multibot_stop_button"),
      ) {
        Icon(Icons.Rounded.Stop, contentDescription = "Arrêter", modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Text("Arrêter", fontWeight = FontWeight.SemiBold)
      }
    }
  }
}

@Composable
private fun MultiBotRuntimeFeedCard(multiBotState: MultiBotConfigState) {
  Surface(
    shape = RoundedCornerShape(20.dp),
    color = SlateSurface,
    border = BorderStroke(1.dp, SlateBorder),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text(
        text = "État en direct des fenêtres (${multiBotState.botCount})",
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
      )
      multiBotState.botStates.take(multiBotState.botCount).forEach { bot ->
        BotStatusRow(
          bot = bot,
          isActiveTurn = bot.botIndex == multiBotState.activeTurnBotIndex,
        )
      }
    }
  }
}

@Composable
private fun BotStatusRow(
  bot: BotRuntimeState,
  isActiveTurn: Boolean,
) {
  val botColor = Color(android.graphics.Color.parseColor(bot.colorHex))
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = SlateSurfaceElevated,
    border =
      BorderStroke(
        1.dp,
        if (isActiveTurn) botColor.copy(alpha = 0.7f) else SlateBorder,
      ),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Box(
            modifier = Modifier.size(10.dp).clip(CircleShape).background(botColor),
          )
          Text(
            text = "Bot ${bot.botIndex + 1} • ${bot.windowPackage.ifBlank { "Fenêtre libre" }}",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
          )
        }
        Text(
          text = "${bot.verifiedCount} ✓ • ${bot.formattedEarningsUsd}",
          style = MaterialTheme.typography.labelMedium,
          color = TelemetryGreen,
          fontWeight = FontWeight.SemiBold,
        )
      }
      Text(
        text =
          "${bot.stage.name}${bot.targetHandle?.let { " ($it)" }.orEmpty()} • ${bot.lastDecision}",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun MultiBotArchitectureNoteCard() {
  Surface(
    shape = RoundedCornerShape(20.dp),
    color = SlateSurface,
    border = BorderStroke(1.dp, SlateBorder),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.Info,
          contentDescription = null,
          tint = SkyCyan,
          modifier = Modifier.size(18.dp),
        )
        Text(
          text = "Conseils Multi-Fenêtre & Retour Web",
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }
      Text(
        text =
          "• Utilisez 2 à 3 navigateurs distincts (Chrome, Brave, Brave Beta / Edge / Profils séparés) en fenêtres flottantes non superposées.\n" +
            "• Désactivez « Ouvrir les liens dans l'app externe » dans chaque navigateur pour que les tâches restent 100% dans le Web.\n" +
            "• Retour automatique ciblé : PR BOT focalise d'abord la zone du Bot avant Retour (Focus-Back), puis tente le bouton Retour de la barre du navigateur, puis réinjecte pr.social/tasks dans la barre URL de la zone.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}
