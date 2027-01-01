package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.multiaccount.BrowserSlotState
import com.example.multiaccount.MultiAccountHubState
import com.example.multiaccount.SlotRunStatus
import com.example.ui.theme.LocalPrTurboTheme

@Composable
fun MultiAccountScreen(
  hubState: MultiAccountHubState,
  overlayPermissionGranted: Boolean,
  onBack: () -> Unit,
  onSelectSlot: (Int) -> Unit,
  onConnectPr: (Int) -> Unit,
  onConnectIg: (Int) -> Unit,
  onLaunchAllReady: () -> Unit,
  onPauseAll: () -> Unit,
  onResumeAll: () -> Unit,
  onStopAll: () -> Unit,
  onToggleSlot: (Int) -> Unit,
  onStopSlot: (Int) -> Unit,
  onInspectMyTasks: (Int) -> Unit,
  onClearSlot: (Int) -> Unit,
  onOpenOverlaySettings: () -> Unit,
  modifier: Modifier = Modifier,
) {
  BackHandler { onBack() }
  val palette = LocalPrTurboTheme.current
  val profile = hubState.deviceProfile
  val readyCount = hubState.readySlotsCount
  val activeCount = hubState.runningSlotsCount
  val pausedCount = hubState.pausedSlotsCount

  Column(
    modifier = modifier
      .fillMaxSize()
      .background(palette.bg),
  ) {
    // Top Header matching Espace Multi-Compte design
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      IconButton(onClick = onBack, modifier = Modifier.testTag("multi_back_button")) {
        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Retour", tint = palette.textPrimary)
      }
      Column(modifier = Modifier.weight(1f)) {
        Text("Espace Multi-Compte", color = palette.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
        Text(
          "$readyCount / ${MultiAccountHubState.MAX_SLOTS} navigateurs prêts • $activeCount actif(s)",
          color = palette.textSecondary,
          fontSize = 11.sp,
        )
      }
      Surface(
        shape = RoundedCornerShape(99.dp),
        color = palette.secondarySoft,
        border = BorderStroke(1.dp, palette.secondary),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
          Icon(Icons.Rounded.Security, contentDescription = null, tint = palette.secondary, modifier = Modifier.size(14.dp))
          Text("Isolation active", color = palette.secondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
      }
    }

    Column(
      modifier = Modifier
        .weight(1f)
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      // Intro + N1..N4 Quick Selector Card
      Surface(
        shape = RoundedCornerShape(16.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.border),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            "Configurez vos comptes PR.SOCIAL et Instagram dans les navigateurs souhaités (2, 3 ou 4). Chaque navigateur est strictement indépendant.",
            color = palette.textSecondary,
            fontSize = 11.sp,
            lineHeight = 16.sp,
          )
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = palette.surfaceHigh,
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              val ramGb = String.format("%.1f Go", profile.totalRamMb / 1024f)
              Text(
                "Appareil : RAM $ramGb • ${profile.tierLabel}",
                color = palette.textPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
              )
              Text(
                "Conseillé : ≤ ${profile.recommendedMaxSlots} bots",
                color = palette.primary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
              )
            }
          }

          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            hubState.slots.forEach { slot ->
              val selected = hubState.selectedSlotIndex == slot.slotIndex
              val accent = slotAccentColor(slot.slotIndex)
              val dotColor = when {
                slot.isActiveInBackground -> Color(0xFF10B981)
                slot.isReady -> accent
                else -> Color(0xFF64748B)
              }
              Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (selected) accent.copy(alpha = 0.16f) else palette.surfaceHigh,
                border = BorderStroke(1.dp, if (selected) accent else palette.border),
                modifier = Modifier
                  .weight(1f)
                  .minimumInteractiveComponentSize()
                  .clip(RoundedCornerShape(10.dp))
                  .clickable { onSelectSlot(slot.slotIndex) }
                  .testTag("multi_slot_pill_${slot.slotIndex}"),
              ) {
                Row(
                  modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
                  horizontalArrangement = Arrangement.Center,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Box(
                    modifier = Modifier
                      .size(7.dp)
                      .clip(RoundedCornerShape(99.dp))
                      .background(dotColor),
                  )
                  Spacer(Modifier.width(5.dp))
                  Text(
                    slot.badgeTag,
                    color = if (selected) accent else palette.textPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                  )
                }
              }
            }
          }
        }
      }

      if (!overlayPermissionGranted) {
        Surface(
          shape = RoundedCornerShape(14.dp),
          color = palette.amberSoft,
          border = BorderStroke(1.dp, palette.amber),
          modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onOpenOverlaySettings() }
            .testTag("multi_grant_overlay_banner"),
        ) {
          Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(Icons.Rounded.Layers, contentDescription = null, tint = palette.amber, modifier = Modifier.size(20.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text("Autoriser la fenêtre flottante (HUD)", color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
              Text("Recommandé pour suivre N1–N4 en Full Background hors appli", color = palette.textSecondary, fontSize = 10.sp)
            }
          }
        }
      }

      // Browser Cards N1..N4
      hubState.slots.forEach { slot ->
        BrowserSlotCard(
          slot = slot,
          selected = hubState.selectedSlotIndex == slot.slotIndex,
          accent = slotAccentColor(slot.slotIndex),
          onSelect = { onSelectSlot(slot.slotIndex) },
          onConnectPr = { onConnectPr(slot.slotIndex) },
          onConnectIg = { onConnectIg(slot.slotIndex) },
          onToggle = { onToggleSlot(slot.slotIndex) },
          onStop = { onStopSlot(slot.slotIndex) },
          onInspectMyTasks = { onInspectMyTasks(slot.slotIndex) },
          onClear = { onClearSlot(slot.slotIndex) },
        )
      }

      Spacer(Modifier.height(6.dp))
    }

    // Sticky Bottom Launch & Background Controls
    Surface(
      color = palette.surface,
      border = BorderStroke(1.dp, palette.border),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (hubState.isAnySlotRunning) {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
              onClick = { if (activeCount > 0) onPauseAll() else onResumeAll() },
              colors = ButtonDefaults.buttonColors(
                containerColor = if (activeCount > 0) palette.amber else palette.secondary,
                contentColor = Color.White,
              ),
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .minimumInteractiveComponentSize()
                .testTag("multi_pause_resume_all_button"),
            ) {
              Icon(
                if (activeCount > 0) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(Modifier.width(6.dp))
              Text(
                if (activeCount > 0) "Tout mettre en pause" else "Reprendre ($pausedCount)",
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
              )
            }
            OutlinedButton(
              onClick = onStopAll,
              border = BorderStroke(1.dp, palette.danger),
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier
                .height(48.dp)
                .minimumInteractiveComponentSize()
                .testTag("multi_stop_all_button"),
            ) {
              Icon(Icons.Rounded.Stop, contentDescription = "Tout arrêter", tint = palette.danger, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(4.dp))
              Text("Stop", color = palette.danger, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
          }
        } else {
          Button(
            onClick = onLaunchAllReady,
            enabled = readyCount > 0,
            colors = ButtonDefaults.buttonColors(
              containerColor = palette.primary,
              contentColor = palette.onPrimary,
              disabledContainerColor = palette.surfaceHigh,
              disabledContentColor = palette.textSecondary,
            ),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .minimumInteractiveComponentSize()
              .testTag("multi_launch_all_button"),
          ) {
            Icon(Icons.Rounded.RocketLaunch, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
              if (readyCount > 0) "Lancer $readyCount navigateur(s) en Full Background" else "Connectez PR + IG sur au moins 1 navigateur",
              fontWeight = FontWeight.Bold,
              fontSize = 12.sp,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        Text(
          "Seuls les navigateurs avec PR.SOCIAL et Instagram connectés sont activés.",
          color = palette.textSecondary,
          fontSize = 10.sp,
        )
      }
    }
  }
}

@Composable
private fun BrowserSlotCard(
  slot: BrowserSlotState,
  selected: Boolean,
  accent: Color,
  onSelect: () -> Unit,
  onConnectPr: () -> Unit,
  onConnectIg: () -> Unit,
  onToggle: () -> Unit,
  onStop: () -> Unit,
  onInspectMyTasks: () -> Unit,
  onClear: () -> Unit,
) {
  val palette = LocalPrTurboTheme.current
  var menuExpanded by remember { mutableStateOf(false) }

  Surface(
    shape = RoundedCornerShape(16.dp),
    color = palette.surface,
    border = BorderStroke(1.2.dp, if (selected || slot.isActiveInBackground) accent.copy(alpha = 0.7f) else palette.border),
    modifier = Modifier
      .fillMaxWidth()
      .clickable { onSelect() }
      .testTag("multi_slot_card_${slot.slotIndex}"),
  ) {
    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = accent.copy(alpha = 0.18f),
          border = BorderStroke(1.dp, accent.copy(alpha = 0.65f)),
          modifier = Modifier.size(38.dp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Text(slot.badgeTag, color = accent, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
          }
        }

        Column(modifier = Modifier.weight(1f)) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(slot.title, color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            SlotStatusBadge(slot)
          }
          val balText = if (slot.liveBalanceUsd >= 0.0) String.format(" • $%.3f", slot.liveBalanceUsd) else ""
          val fpText = if (slot.cookieFingerprintHash.isNotBlank()) " • #${slot.cookieFingerprintHash}" else ""
          Text(
            "${slot.isolationModeLabel}$fpText • Cycle #${slot.cycleNumber} • ${slot.followsDone} ab. / ${slot.likesDone} lk$balText",
            color = palette.textSecondary,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        Box {
          IconButton(
            onClick = { menuExpanded = true },
            modifier = Modifier.testTag("multi_slot_menu_${slot.slotIndex}"),
          ) {
            Icon(Icons.Rounded.MoreVert, contentDescription = "Options Navigateur ${slot.slotIndex}", tint = palette.textSecondary)
          }
          DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
            if (slot.isReady) {
              DropdownMenuItem(
                text = {
                  Text(if (slot.isActiveInBackground) "Mettre en pause" else "Démarrer en background")
                },
                onClick = {
                  menuExpanded = false
                  onToggle()
                },
              )
            }
            if (slot.prConnected) {
              DropdownMenuItem(
                text = { Text("Inspecter « Mes tâches » PR") },
                onClick = {
                  menuExpanded = false
                  onInspectMyTasks()
                },
              )
            }
            if (slot.isActiveInBackground || slot.status == SlotRunStatus.PAUSED) {
              DropdownMenuItem(
                text = { Text("Arrêter ce navigateur") },
                onClick = {
                  menuExpanded = false
                  onStop()
                },
              )
            }
            DropdownMenuItem(
              text = { Text("Vider profil (compte vierge)") },
              onClick = {
                menuExpanded = false
                onClear()
              },
            )
          }
        }
      }

      if (!slot.duplicateWarning.isNullOrBlank()) {
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = palette.amberSoft,
          border = BorderStroke(1.dp, palette.amber),
          modifier = Modifier.fillMaxWidth().testTag("multi_slot_duplicate_${slot.slotIndex}"),
        ) {
          Text(
            "⚠ ${slot.duplicateWarning}",
            color = palette.amber,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
          )
        }
      }

      if (slot.isActiveInBackground || slot.status == SlotRunStatus.PAUSED || slot.status == SlotRunStatus.ALERT) {
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = palette.surfaceHigh,
          modifier = Modifier.fillMaxWidth(),
        ) {
          val extraCooldown = if (slot.status == SlotRunStatus.COOLING_DOWN) " (${slot.formattedCooldown})" else ""
          Text(
            "${slot.phaseLabel}$extraCooldown — ${slot.telemetry}",
            color = palette.textPrimary,
            fontSize = 11.sp,
            maxLines = 2,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
          )
        }
      }

      if (slot.myTasksSnapshot.hasData) {
        val mt = slot.myTasksSnapshot
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = palette.primarySoft,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            "Mes tâches PR : ${mt.verifyingCount} en vérif. • ${mt.rejectedCount} rejet. • ${mt.paidCount} payées" +
              if (mt.todayEarningsText.isNotBlank()) " (${mt.todayEarningsText})" else "",
            color = palette.primary,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
          )
        }
      }

      // PR.SOCIAL + Instagram pairing buttons
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PairingButton(
          icon = Icons.Rounded.Language,
          title = "PR.SOCIAL",
          subtitle = if (slot.prConnected) slot.prAccountHint.ifBlank { "Connecté ✓" } else "Connecter",
          connected = slot.prConnected,
          accent = Color(0xFF3B82F6),
          onClick = onConnectPr,
          tag = "multi_connect_pr_${slot.slotIndex}",
          modifier = Modifier.weight(1f),
        )
        PairingButton(
          icon = Icons.Rounded.CameraAlt,
          title = "Instagram",
          subtitle = if (slot.igConnected) slot.igAccountHint.ifBlank { "Connecté ✓" } else "Connecter",
          connected = slot.igConnected,
          accent = Color(0xFFEC4899),
          onClick = onConnectIg,
          tag = "multi_connect_ig_${slot.slotIndex}",
          modifier = Modifier.weight(1f),
        )
      }
    }
  }
}

@Composable
private fun SlotStatusBadge(slot: BrowserSlotState) {
  val palette = LocalPrTurboTheme.current
  val (bg, fg) = when (slot.status) {
    SlotRunStatus.RUNNING -> palette.secondarySoft to palette.secondary
    SlotRunStatus.COOLING_DOWN, SlotRunStatus.PAUSED -> palette.amberSoft to palette.amber
    SlotRunStatus.ALERT -> palette.dangerSoft to palette.danger
    SlotRunStatus.READY -> palette.primarySoft to palette.primary
    else -> palette.surfaceHigh to palette.textSecondary
  }
  Surface(shape = RoundedCornerShape(6.dp), color = bg) {
    Text(
      text = if (slot.status == SlotRunStatus.COOLING_DOWN) "PAUSE ${slot.formattedCooldown}" else slot.status.label,
      color = fg,
      fontSize = 9.sp,
      fontWeight = FontWeight.ExtraBold,
      modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
    )
  }
}

@Composable
private fun PairingButton(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  title: String,
  subtitle: String,
  connected: Boolean,
  accent: Color,
  onClick: () -> Unit,
  tag: String,
  modifier: Modifier = Modifier,
) {
  val palette = LocalPrTurboTheme.current
  val borderCol = if (connected) Color(0xFF10B981) else accent.copy(alpha = 0.55f)
  val bgCol = if (connected) Color(0xFF10B981).copy(alpha = 0.14f) else accent.copy(alpha = 0.12f)
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = bgCol,
    border = BorderStroke(1.dp, borderCol),
    modifier = modifier
      .minimumInteractiveComponentSize()
      .clip(RoundedCornerShape(12.dp))
      .clickable { onClick() }
      .testTag(tag),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Icon(
        imageVector = if (connected) Icons.Rounded.CheckCircle else icon,
        contentDescription = null,
        tint = if (connected) Color(0xFF10B981) else accent,
        modifier = Modifier.size(18.dp),
      )
      Column(modifier = Modifier.weight(1f)) {
        Text(title, color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(
          subtitle,
          color = if (connected) Color(0xFF34D399) else accent,
          fontSize = 10.sp,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

private fun slotAccentColor(index: Int): Color = when (index) {
  1 -> Color(0xFF10B981)
  2 -> Color(0xFF3B82F6)
  3 -> Color(0xFFEC4899)
  else -> Color(0xFFF59E0B)
}
