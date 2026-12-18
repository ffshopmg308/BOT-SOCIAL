package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SwipeUp
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.automation.AutomationPhase
import com.example.automation.AutomationState
import com.example.automation.HeartColorStatus
import com.example.ui.theme.AFreeBorder
import com.example.ui.theme.AFreeGreen
import com.example.ui.theme.AFreeGreenSoft
import com.example.ui.theme.AFreeOrange
import com.example.ui.theme.AFreeOrangeDark
import com.example.ui.theme.AFreeOrangeSoft
import com.example.ui.theme.AFreePhoneFrame
import com.example.ui.theme.AFreeRed
import com.example.ui.theme.AFreeRedSoft
import com.example.ui.theme.AFreeSurface
import com.example.ui.theme.AFreeSurfaceMuted
import com.example.ui.theme.AFreeTextMuted
import com.example.ui.theme.AFreeTextPrimary
import com.example.ui.theme.AFreeTextSecondary

@Composable
fun AFreeHeroCard(
  state: AutomationState,
  onStartOrPause: () -> Unit,
  onStop: () -> Unit,
  onOpenAFree: () -> Unit,
) {
  val statusColor =
    when {
      state.phase == AutomationPhase.ERROR -> AFreeRed
      state.isRunning && !state.isPaused -> AFreeGreen
      state.isRunning && state.isPaused -> AFreeOrange
      else -> AFreeTextMuted
    }
  val statusBg =
    when {
      state.phase == AutomationPhase.ERROR -> AFreeRedSoft
      state.isRunning && !state.isPaused -> AFreeGreenSoft
      state.isRunning && state.isPaused -> AFreeOrangeSoft
      else -> AFreeSurfaceMuted
    }

  Surface(
    shape = RoundedCornerShape(24.dp),
    color = AFreeSurface,
    border = BorderStroke(1.dp, AFreeBorder),
    shadowElevation = 2.dp,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Surface(shape = RoundedCornerShape(99.dp), color = statusBg) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(statusColor))
              Text(
                text = if (state.isRunning && !state.isPaused) "EN COURS" else if (state.isPaused) "PAUSE" else "PRÊT",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = statusColor,
              )
            }
          }

          Text(
            text = state.phase.label,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.ExtraBold,
            color = AFreeTextPrimary,
          )

          Text(
            text = state.hudTelemetry,
            style = MaterialTheme.typography.bodySmall,
            color = AFreeTextSecondary,
            maxLines = 2,
          )

          Surface(shape = RoundedCornerShape(10.dp), color = AFreeSurfaceMuted) {
            val orangePct = (state.lastHeartOrangeRatio * 100).toInt()
            val heartTxt =
              when (state.lastHeartStatus) {
                HeartColorStatus.LIKED_ORANGE -> "Cœur orange ($orangePct%)"
                HeartColorStatus.UNLIKED_DARK -> "Cœur blanc (à liker)"
                HeartColorStatus.UNKNOWN -> "Détection prête"
              }
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(
                imageVector = if (state.lastHeartStatus == HeartColorStatus.LIKED_ORANGE) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                contentDescription = null,
                tint = if (state.lastHeartStatus == HeartColorStatus.LIKED_ORANGE) AFreeOrange else AFreeTextSecondary,
                modifier = Modifier.size(15.dp),
              )
              Text(
                text = heartTxt,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = AFreeTextPrimary,
              )
            }
          }

          val stealth = state.stealthScore
          val isCooling = state.phase == AutomationPhase.COOLING_DOWN && state.cooldownRemainingSec > 0
          val adBg = if (isCooling) AFreeOrangeSoft else if (state.antiDetectionConfig.enabled) AFreeGreenSoft else AFreeRedSoft
          val adFg = if (isCooling) AFreeOrangeDark else if (state.antiDetectionConfig.enabled) AFreeGreen else AFreeRed
          Surface(shape = RoundedCornerShape(10.dp), color = adBg) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(
                imageVector = if (state.antiDetectionConfig.enabled) Icons.Rounded.VerifiedUser else Icons.Rounded.Shield,
                contentDescription = null,
                tint = adFg,
                modifier = Modifier.size(14.dp),
              )
              Text(
                text =
                  if (isCooling) "Pause anti-détection ${state.cooldownRemainingSec}s"
                  else "Anti-détection : ${stealth.label} (${stealth.scorePercent}%)",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = adFg,
              )
            }
          }
        }

        // Sleek mini AFree Shorts monitor preview showing the heart state & calibrated tap target
        AFreeMiniShortsPreview(
          likeXRatio = state.likeButtonXRatio,
          likeYRatio = state.likeButtonYRatio,
          isHeartOrange = state.lastHeartStatus == HeartColorStatus.LIKED_ORANGE,
          modifier = Modifier.width(84.dp).height(148.dp),
        )
      }

      // Action buttons row
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(
          onClick = onStartOrPause,
          enabled = state.isAccessibilityEnabled || state.isRunning,
          colors = ButtonDefaults.buttonColors(
            containerColor = if (state.isRunning && !state.isPaused) AFreeTextPrimary else AFreeOrange,
            contentColor = Color.White,
          ),
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.weight(1f).height(50.dp).minimumInteractiveComponentSize().testTag("hero_play_pause_button"),
        ) {
          Icon(
            imageVector = if (state.isRunning && !state.isPaused) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
          )
          Spacer(Modifier.width(6.dp))
          Text(
            text = when {
              !state.isRunning -> "Démarrer"
              state.isPaused -> "Reprendre"
              else -> "Pause"
            },
            fontWeight = FontWeight.Bold,
          )
        }

        if (state.isRunning) {
          OutlinedButton(
            onClick = onStop,
            border = BorderStroke(1.2.dp, AFreeRed.copy(alpha = 0.45f)),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.height(50.dp).minimumInteractiveComponentSize().testTag("hero_stop_button"),
          ) {
            Icon(Icons.Rounded.Stop, contentDescription = "Arrêter", tint = AFreeRed, modifier = Modifier.size(20.dp))
          }
        }

        OutlinedButton(
          onClick = onOpenAFree,
          border = BorderStroke(1.dp, AFreeBorder),
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.height(50.dp).minimumInteractiveComponentSize().testTag("hero_open_afree_button"),
        ) {
          Icon(Icons.Rounded.OpenInNew, contentDescription = "Ouvrir AFree", tint = AFreeOrangeDark, modifier = Modifier.size(18.dp))
        }
      }
    }
  }
}

@Composable
fun AFreeMiniShortsPreview(
  likeXRatio: Float,
  likeYRatio: Float,
  isHeartOrange: Boolean,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = AFreePhoneFrame,
    border = BorderStroke(1.5.dp, AFreeBorder),
    modifier = modifier,
  ) {
    Box(modifier = Modifier.fillMaxSize()) {
      Canvas(modifier = Modifier.fillMaxSize()) {
        // White bottom nav bar mirroring AFree Shorts
        val navH = size.height * 0.14f
        drawRect(
          color = Color.White,
          topLeft = Offset(0f, size.height - navH),
          size = Size(size.width, navH),
        )
        // Orange active underline under "Shorts"
        drawRect(
          color = AFreeOrange,
          topLeft = Offset(0f, size.height - navH - 2.dp.toPx()),
          size = Size(size.width * 0.34f, 2.dp.toPx()),
        )
        // Center orange + circle in mini nav bar
        drawCircle(
          color = AFreeOrange,
          radius = navH * 0.34f,
          center = Offset(size.width * 0.5f, size.height - navH * 0.5f),
        )
        // Caption placeholders bottom-left
        drawRoundRect(
          color = Color.White.copy(alpha = 0.72f),
          topLeft = Offset(size.width * 0.10f, size.height * 0.72f),
          size = Size(size.width * 0.45f, 3.dp.toPx()),
          cornerRadius = CornerRadius(4f, 4f),
        )
        drawRoundRect(
          color = Color.White.copy(alpha = 0.40f),
          topLeft = Offset(size.width * 0.10f, size.height * 0.77f),
          size = Size(size.width * 0.58f, 2.5.dp.toPx()),
          cornerRadius = CornerRadius(4f, 4f),
        )
        // Top-right refresh circle
        drawCircle(
          color = Color.White.copy(alpha = 0.22f),
          radius = 6.dp.toPx(),
          center = Offset(size.width * 0.87f, size.height * 0.10f),
        )

        // Calibrated heart button circle
        val hx = size.width * likeXRatio.coerceIn(0.70f, 0.96f)
        val hy = size.height * likeYRatio.coerceIn(0.22f, 0.80f)
        drawCircle(
          color = AFreeOrange.copy(alpha = 0.35f),
          radius = 13.dp.toPx(),
          center = Offset(hx, hy),
        )
        drawCircle(
          color = if (isHeartOrange) AFreeOrange else Color(0xFF2B2B31),
          radius = 9.dp.toPx(),
          center = Offset(hx, hy),
        )
        // Small white dot symbolizing heart
        drawCircle(
          color = Color.White,
          radius = if (isHeartOrange) 3.8.dp.toPx() else 2.6.dp.toPx(),
          center = Offset(hx, hy),
        )
      }
    }
  }
}

@Composable
fun AFreeMetricsStrip(
  state: AutomationState,
  onResetStats: () -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      MetricTile(
        label = "Likés",
        value = state.likesCount.toString(),
        icon = Icons.Rounded.Favorite,
        tint = AFreeOrange,
        bg = AFreeOrangeSoft,
        modifier = Modifier.weight(1f),
      )
      MetricTile(
        label = "Déjà likés",
        value = state.alreadyLikedSkippedCount.toString(),
        icon = Icons.Rounded.CheckCircle,
        tint = AFreeGreen,
        bg = AFreeGreenSoft,
        modifier = Modifier.weight(1f),
      )
      MetricTile(
        label = "Scrolls",
        value = state.scrollsCount.toString(),
        icon = Icons.Rounded.SwipeUp,
        tint = AFreeTextPrimary,
        bg = AFreeSurfaceMuted,
        modifier = Modifier.weight(1f),
      )
    }

    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = "${state.knownLikedMemorySize} vidéos en mémoire anti-doublon",
        style = MaterialTheme.typography.labelSmall,
        color = AFreeTextSecondary,
      )
      Row(
        modifier =
          Modifier.minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .clickable { onResetStats() }
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .testTag("reset_stats_button"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Icon(Icons.Rounded.Refresh, contentDescription = null, tint = AFreeTextSecondary, modifier = Modifier.size(14.dp))
        Text("Réinitialiser", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = AFreeTextSecondary)
      }
    }
  }
}

@Composable
private fun MetricTile(
  label: String,
  value: String,
  icon: ImageVector,
  tint: Color,
  bg: Color,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(18.dp),
    color = AFreeSurface,
    border = BorderStroke(1.dp, AFreeBorder),
    modifier = modifier,
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
      horizontalAlignment = Alignment.Start,
    ) {
      Box(
        modifier = Modifier.size(30.dp).clip(RoundedCornerShape(9.dp)).background(bg),
        contentAlignment = Alignment.Center,
      ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
      }
      Text(
        text = value,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.ExtraBold,
        color = AFreeTextPrimary,
        fontSize = 22.sp,
      )
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = AFreeTextSecondary,
        maxLines = 1,
      )
    }
  }
}

@Composable
fun SessionGoalCard(
  currentLimit: Int,
  onSelectLimit: (Int) -> Unit,
) {
  val limits = listOf(0 to "Illimité", 50 to "50", 100 to "100", 200 to "200", 500 to "500")
  Surface(
    shape = RoundedCornerShape(20.dp),
    color = AFreeSurface,
    border = BorderStroke(1.dp, AFreeBorder),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Text(
        text = "Objectif de likes par session",
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = AFreeTextPrimary,
      )
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        limits.forEach { (value, label) ->
          val selected = currentLimit == value
          FilterChip(
            selected = selected,
            onClick = { onSelectLimit(value) },
            label = {
              Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
              )
            },
            colors = FilterChipDefaults.filterChipColors(
              selectedContainerColor = AFreeOrange,
              selectedLabelColor = Color.White,
              containerColor = AFreeSurfaceMuted,
              labelColor = AFreeTextSecondary,
            ),
            border = null,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("goal_chip_$value"),
          )
        }
      }
    }
  }
}

@Composable
fun SetupChecklistCard(
  state: AutomationState,
  onEnableAccessibility: () -> Unit,
  onEnableOverlay: () -> Unit,
  onDisableBatteryOpt: () -> Unit,
  onOpenAFree: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(20.dp),
    color = AFreeSurface,
    border = BorderStroke(1.dp, AFreeBorder),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(
        text = "Vérification rapide",
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = AFreeTextPrimary,
      )
      ChecklistRow(
        icon = Icons.Rounded.CheckCircle,
        title = "Service d'accessibilité",
        detail = if (state.isAccessibilityEnabled) "Actif & prêt" else "Requis pour liker et scroller",
        isOk = state.isAccessibilityEnabled,
        actionLabel = if (state.isAccessibilityEnabled) "OK" else "Activer",
        onClick = onEnableAccessibility,
      )
      ChecklistRow(
        icon = Icons.Rounded.Layers,
        title = "Fenêtre flottante (HUD)",
        detail = if (state.isOverlayPermissionGranted) "Superposition autorisée" else "Permet Play/Pause sur AFree",
        isOk = state.isOverlayPermissionGranted,
        actionLabel = if (state.isOverlayPermissionGranted) "OK" else "Autoriser",
        onClick = onEnableOverlay,
      )
      ChecklistRow(
        icon = Icons.Rounded.BatteryChargingFull,
        title = "Batterie sans restriction",
        detail = if (state.isBatteryOptimizationIgnored) "Arrière-plan protégé" else "Évite la mise en veille",
        isOk = state.isBatteryOptimizationIgnored,
        actionLabel = if (state.isBatteryOptimizationIgnored) "OK" else "Régler",
        onClick = onDisableBatteryOpt,
      )
      ChecklistRow(
        icon = Icons.Rounded.Smartphone,
        title = "Application AFree",
        detail = if (state.isAFreeInstalled) state.afreePackageName else "Non détectée (installez AFree)",
        isOk = state.isAFreeInstalled,
        actionLabel = "Ouvrir",
        onClick = onOpenAFree,
      )
    }
  }
}

@Composable
private fun ChecklistRow(
  icon: ImageVector,
  title: String,
  detail: String,
  isOk: Boolean,
  actionLabel: String,
  onClick: () -> Unit,
) {
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .minimumInteractiveComponentSize()
        .clip(RoundedCornerShape(12.dp))
        .background(if (isOk) AFreeGreenSoft.copy(alpha = 0.55f) else AFreeOrangeSoft.copy(alpha = 0.65f))
        .clickable { onClick() }
        .padding(horizontal = 12.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Icon(
      imageVector = if (isOk) icon else Icons.Rounded.Warning,
      contentDescription = null,
      tint = if (isOk) AFreeGreen else AFreeOrangeDark,
      modifier = Modifier.size(20.dp),
    )
    Column(modifier = Modifier.weight(1f)) {
      Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = AFreeTextPrimary)
      Text(detail, style = MaterialTheme.typography.labelSmall, color = AFreeTextSecondary, maxLines = 1)
    }
    Surface(
      shape = RoundedCornerShape(99.dp),
      color = if (isOk) AFreeGreen else AFreeOrange,
    ) {
      Text(
        text = actionLabel,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = Color.White,
        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
      )
    }
  }
}
