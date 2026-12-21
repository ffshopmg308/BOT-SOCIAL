package com.example.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Launch
import androidx.compose.material.icons.automirrored.rounded.Subject
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.afree.AFreeCoordinator
import com.example.afree.AFreeLogEntry
import com.example.afree.AFreeMode
import com.example.afree.AFreeState
import com.example.afree.LogKind
import com.example.afree.SpeedPreset
import com.example.afree.SpeedProfile
import com.example.ui.theme.AFreeAmber
import com.example.ui.theme.AFreeAmberSoft
import com.example.ui.theme.AFreeBg
import com.example.ui.theme.AFreeBorder
import com.example.ui.theme.AFreeEmerald
import com.example.ui.theme.AFreeEmeraldSoft
import com.example.ui.theme.AFreeOrange
import com.example.ui.theme.AFreeOrangeLight
import com.example.ui.theme.AFreeOrangeSoft
import com.example.ui.theme.AFreeRed
import com.example.ui.theme.AFreeSurface
import com.example.ui.theme.AFreeSurfaceHigh
import com.example.ui.theme.AFreeTextMuted
import com.example.ui.theme.AFreeTextPrimary
import com.example.ui.theme.AFreeTextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private enum class AFreeTab(val label: String, val icon: ImageVector) {
  CONTROL("Contrôle", Icons.Rounded.Favorite),
  SPEED("Vitesse", Icons.Rounded.Speed),
  LOGS("Journal", Icons.AutoMirrored.Rounded.Subject),
}

@Composable
fun AFreeDashboardScreen(state: AFreeState) {
  val ctx = LocalContext.current
  var activeTab by remember { mutableStateOf(AFreeTab.CONTROL) }

  Scaffold(
    containerColor = AFreeBg,
    contentWindowInsets = WindowInsets.safeDrawing,
    bottomBar = {
      NavigationBar(containerColor = AFreeSurface, tonalElevation = 0.dp) {
        AFreeTab.entries.forEach { tab ->
          NavigationBarItem(
            selected = activeTab == tab,
            onClick = { activeTab = tab },
            icon = { Icon(tab.icon, contentDescription = tab.label) },
            label = { Text(tab.label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) },
            colors = NavigationBarItemDefaults.colors(
              selectedIconColor = AFreeOrange,
              selectedTextColor = AFreeOrangeLight,
              unselectedIconColor = AFreeTextMuted,
              unselectedTextColor = AFreeTextMuted,
              indicatorColor = AFreeOrangeSoft,
            ),
            modifier = Modifier.testTag("nav_${tab.name.lowercase()}"),
          )
        }
      }
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier
          .fillMaxSize()
          .widthIn(max = 600.dp),
      ) {
        when (activeTab) {
          AFreeTab.CONTROL -> ControlTab(state, ctx)
          AFreeTab.SPEED -> SpeedTab(state)
          AFreeTab.LOGS -> LogsTab(state, ctx)
        }
      }
    }
  }
}

@Composable
private fun ControlTab(state: AFreeState, ctx: Context) {
  val scroll = rememberScrollState()
  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(scroll)
      .padding(horizontal = 16.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    // Header
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
          modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(AFreeOrange),
          contentAlignment = Alignment.Center,
        ) {
          Icon(Icons.Rounded.Bolt, contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
        }
        Column {
          Text("A-Free-Bot", color = AFreeTextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
          Text(
            text = "Zéro délike • Vitesse ${state.speedPercent}%",
            color = AFreeOrangeLight,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
          )
        }
      }
      StatusPill(
        text = when {
          state.isRunning && !state.isPaused -> "ACTIF"
          state.isPaused -> "PAUSE"
          state.accessibilityEnabled || state.serviceConnected -> "PRÊT"
          else -> "CONFIG."
        },
        color = when {
          state.isRunning && !state.isPaused -> AFreeEmerald
          state.isPaused -> AFreeAmber
          state.accessibilityEnabled || state.serviceConnected -> AFreeOrange
          else -> AFreeRed
        },
      )
    }

    // Android 11+ screenshot check warning
    if (!state.screenshotSupported) {
      Surface(
        shape = RoundedCornerShape(16.dp),
        color = AFreeAmberSoft,
        border = BorderStroke(1.dp, AFreeAmber),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier.padding(14.dp),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(Icons.Rounded.Warning, contentDescription = null, tint = AFreeAmber)
          Text(
            "Android 11+ requis pour vérifier la couleur orange des cœurs sans autorisation popup.",
            color = AFreeTextPrimary,
            fontSize = 12.sp,
          )
        }
      }
    }

    // Setup Checklist (only shown when something is missing)
    val needsA11y = !state.accessibilityEnabled && !state.serviceConnected
    val needsAfree = !state.afreeInstalled
    val needsBattery = !state.batteryOptimizationIgnored
    if (needsA11y || needsAfree || needsBattery) {
      Surface(
        shape = RoundedCornerShape(18.dp),
        color = AFreeSurface,
        border = BorderStroke(1.dp, AFreeBorder),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text("Configuration rapide", color = AFreeTextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
          if (needsA11y) {
            SetupRow(
              icon = Icons.Rounded.AccessibilityNew,
              title = "Activer l'Accessibilité",
              subtitle = "Requis pour cliquer, scroller et vérifier l'orange",
              buttonText = "Activer",
              tag = "setup_accessibility_button",
              onClick = {
                ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
              },
            )
          }
          if (needsBattery) {
            SetupRow(
              icon = Icons.Rounded.BatteryChargingFull,
              title = "Batterie sans restriction",
              subtitle = "Évite les arrêts en arrière-plan",
              buttonText = "Autoriser",
              tag = "setup_battery_button",
              onClick = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                  runCatching {
                    ctx.startActivity(
                      Intent(
                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:${ctx.packageName}"),
                      ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                  }
                }
              },
            )
          }
          if (needsAfree) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(Icons.Rounded.Warning, contentDescription = null, tint = AFreeAmber, modifier = Modifier.size(18.dp))
              Text(
                "AFree non détecté automatiquement — vérifie qu'AFree est installé.",
                color = AFreeTextSecondary,
                fontSize = 12.sp,
              )
            }
          }
        }
      }
    }

    // Mode Selector: Shorts vs Vidéos
    Text("Mode d'automatisation", color = AFreeTextSecondary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      ModeCard(
        title = "Shorts",
        description = "Cœur → Orange → Scroll direct",
        icon = Icons.Rounded.ViewCarousel,
        selected = state.mode == AFreeMode.SHORTS,
        onClick = { AFreeCoordinator.setMode(AFreeMode.SHORTS) },
        tag = "mode_shorts_card",
        modifier = Modifier.weight(1f),
      )
      ModeCard(
        title = "Vidéos",
        description = "Liste → Pilule orange → Retour",
        icon = Icons.Rounded.VideoLibrary,
        selected = state.mode == AFreeMode.VIDEOS,
        onClick = { AFreeCoordinator.setMode(AFreeMode.VIDEOS) },
        tag = "mode_videos_card",
        modifier = Modifier.weight(1f),
      )
    }

    // Live KPI Grid
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      KpiCard("Likes session", "${state.sessionLikes}", AFreeOrange, Modifier.weight(1f))
      KpiCard("Protégés (déjà ♥)", "${state.alreadyLikedSkipped}", AFreeEmerald, Modifier.weight(1f))
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      KpiCard("Débit", "${state.likesPerMinute}/min", AFreeOrangeLight, Modifier.weight(1f))
      KpiCard("Dernier temps", if (state.lastActionLatencyMs > 0) "${state.lastActionLatencyMs}ms" else "—", AFreeTextPrimary, Modifier.weight(1f))
    }

    // Live status strip
    Surface(
      shape = RoundedCornerShape(14.dp),
      color = AFreeSurface,
      border = BorderStroke(1.dp, AFreeBorder),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Icon(Icons.Rounded.Shield, contentDescription = null, tint = AFreeEmerald, modifier = Modifier.size(18.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(state.phase.label, color = AFreeTextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
          Text(
            state.statusText,
            color = AFreeTextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Text(
          "Total ${state.totalLikes}",
          color = AFreeTextMuted,
          fontSize = 11.sp,
          fontWeight = FontWeight.Medium,
        )
      }
    }

    // Primary CTA buttons
    Button(
      onClick = { AFreeCoordinator.togglePause() },
      colors = ButtonDefaults.buttonColors(
        containerColor = if (state.isRunning && !state.isPaused) AFreeAmber else AFreeOrange,
        contentColor = Color.White,
      ),
      shape = RoundedCornerShape(16.dp),
      modifier = Modifier
        .fillMaxWidth()
        .height(54.dp)
        .testTag("start_pause_button"),
    ) {
      Icon(
        if (state.isRunning && !state.isPaused) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
        contentDescription = null,
        modifier = Modifier.size(22.dp),
      )
      Spacer(Modifier.width(8.dp))
      Text(
        text = when {
          state.isRunning && !state.isPaused -> "Mettre en pause"
          state.isPaused -> "Reprendre sur AFree"
          else -> "Démarrer ${state.mode.label}"
        },
        fontWeight = FontWeight.Bold,
        fontSize = 15.sp,
      )
    }

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      OutlinedButton(
        onClick = {
          if (!AFreeCoordinator.openAfreeApp()) {
            Toast.makeText(ctx, "AFree introuvable sur l'appareil", Toast.LENGTH_SHORT).show()
          }
        },
        border = BorderStroke(1.dp, AFreeBorder),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
          .weight(1f)
          .height(48.dp)
          .testTag("open_afree_button"),
      ) {
        Icon(Icons.AutoMirrored.Rounded.Launch, contentDescription = null, tint = AFreeTextSecondary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text("Ouvrir AFree", color = AFreeTextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
      }
      if (state.isRunning) {
        OutlinedButton(
          onClick = { AFreeCoordinator.stop() },
          border = BorderStroke(1.dp, AFreeRed),
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier
            .weight(1f)
            .height(48.dp)
            .testTag("stop_bot_button"),
        ) {
          Icon(Icons.Rounded.Stop, contentDescription = null, tint = AFreeRed, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text("Arrêter", color = AFreeRed, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
      } else {
        OutlinedButton(
          onClick = { AFreeCoordinator.resetStats() },
          border = BorderStroke(1.dp, AFreeBorder),
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier
            .weight(1f)
            .height(48.dp)
            .testTag("reset_stats_button"),
        ) {
          Icon(Icons.Rounded.Refresh, contentDescription = null, tint = AFreeTextSecondary, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text("Réinitialiser", color = AFreeTextSecondary, fontSize = 13.sp)
        }
      }
    }
  }
}

@Composable
private fun SpeedTab(state: AFreeState) {
  val scroll = rememberScrollState()
  val profile = state.speedProfile
  val speedTierLabel = when {
    state.speedPercent >= 260 -> "Ultra Max"
    state.speedPercent >= 185 -> "Éclair"
    state.speedPercent >= 115 -> "Rapide"
    else -> "Prudent"
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(scroll)
      .padding(horizontal = 16.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    Text("Vitesse & Précision", color = AFreeTextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp)

    // Continuous Manual Speed Slider (50% .. 300% Ultra Max)
    Surface(
      shape = RoundedCornerShape(18.dp),
      color = AFreeSurface,
      border = BorderStroke(1.2.dp, if (state.speedPercent >= 240) AFreeOrange else AFreeBorder),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column {
            Text("Vitesse manuelle", color = AFreeTextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text(
              "Ajustable jusqu'au mode très très rapide (300%)",
              color = AFreeTextMuted,
              fontSize = 11.sp,
            )
          }
          StatusPill(
            text = "${state.speedPercent}% • $speedTierLabel",
            color = if (state.speedPercent >= 240) AFreeOrange else AFreeEmerald,
          )
        }

        Slider(
          value = state.speedPercent.toFloat(),
          onValueChange = { raw ->
            val stepped = ((raw / 10f).roundToInt() * 10)
              .coerceIn(SpeedProfile.MIN_SPEED_PERCENT, SpeedProfile.MAX_SPEED_PERCENT)
            AFreeCoordinator.setSpeedPercent(stepped)
          },
          valueRange = SpeedProfile.MIN_SPEED_PERCENT.toFloat()..SpeedProfile.MAX_SPEED_PERCENT.toFloat(),
          steps = ((SpeedProfile.MAX_SPEED_PERCENT - SpeedProfile.MIN_SPEED_PERCENT) / 10) - 1,
          colors = SliderDefaults.colors(
            thumbColor = AFreeOrange,
            activeTrackColor = AFreeOrange,
            inactiveTrackColor = AFreeSurfaceHigh,
          ),
          modifier = Modifier.testTag("speed_manual_slider"),
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text("50% Lent", color = AFreeTextMuted, fontSize = 10.sp)
          Text("150% Rapide", color = AFreeTextMuted, fontSize = 10.sp)
          Text("300% Ultra Max", color = AFreeOrangeLight, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }

        Text(
          "Tap ${profile.tapDurationMs}ms • Poll orange ${profile.verifyPollMs}ms • Swipe ${profile.swipeMs}ms • Settle ${profile.scrollSettleMs}ms",
          color = AFreeTextSecondary,
          fontSize = 11.sp,
        )
      }
    }

    // Quick preset chips
    Text("Paliers rapides", color = AFreeTextSecondary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      SpeedPreset.entries.forEach { preset ->
        val selected = kotlin.math.abs(state.speedPercent - preset.percent) <= 5
        val presetProfile = SpeedProfile.fromPercent(preset.percent)
        Surface(
          shape = RoundedCornerShape(16.dp),
          color = if (selected) AFreeOrangeSoft else AFreeSurface,
          border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) AFreeOrange else AFreeBorder),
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
                color = if (selected) AFreeOrangeLight else AFreeTextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
              )
              Text(
                "${preset.subtitle} • poll ${presetProfile.verifyPollMs}ms • scroll ${presetProfile.scrollSettleMs}ms",
                color = AFreeTextMuted,
                fontSize = 11.sp,
              )
            }
            if (selected) {
              Icon(Icons.Rounded.CheckCircle, contentDescription = "Vitesse active", tint = AFreeOrange)
            }
          }
        }
      }
    }

    // Floating overlay toggle
    Surface(
      shape = RoundedCornerShape(16.dp),
      color = AFreeSurface,
      border = BorderStroke(1.dp, AFreeBorder),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          modifier = Modifier.weight(1f),
        ) {
          Icon(Icons.Rounded.Layers, contentDescription = null, tint = AFreeOrangeLight)
          Column {
            Text("Contrôle flottant", color = AFreeTextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text("Pilule compacte en haut à gauche (hors zone cœur)", color = AFreeTextMuted, fontSize = 11.sp)
          }
        }
        Switch(
          checked = state.showFloatingOverlay,
          onCheckedChange = { AFreeCoordinator.setShowFloatingOverlay(it) },
          colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = AFreeOrange),
          modifier = Modifier.testTag("toggle_overlay_switch"),
        )
      }
    }

    // Optional safety limit
    Surface(
      shape = RoundedCornerShape(16.dp),
      color = AFreeSurface,
      border = BorderStroke(1.dp, AFreeBorder),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
          Text("Plafond de likes (session)", color = AFreeTextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
          Text(
            if (state.maxLikesLimit == 0) "Illimité" else "${state.maxLikesLimit}",
            color = AFreeOrangeLight,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
          )
        }
        Slider(
          value = state.maxLikesLimit.toFloat(),
          onValueChange = { AFreeCoordinator.setMaxLikesLimit((it / 10f).roundToInt() * 10) },
          valueRange = 0f..500f,
          colors = SliderDefaults.colors(thumbColor = AFreeOrange, activeTrackColor = AFreeOrange),
          modifier = Modifier.testTag("max_likes_slider"),
        )
      }
    }

    // Automatic visual detection summary (zero manual coordinates)
    AutoDetectionCard()
  }
}

@Composable
private fun AutoDetectionCard() {
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = AFreeSurface,
    border = BorderStroke(1.dp, AFreeBorder),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.padding(14.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.Top,
    ) {
      Icon(
        Icons.Rounded.AutoAwesome,
        contentDescription = null,
        tint = AFreeOrange,
        modifier = Modifier.size(22.dp),
      )
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          "Détection 100 % automatique",
          color = AFreeTextPrimary,
          fontWeight = FontWeight.Bold,
          fontSize = 14.sp,
        )
        Text(
          "Aucun réglage manuel requis : A-Free-Bot repère seul le cœur Shorts, chaque vignette Vidéos (sans jamais cliquer sur les descriptions), la pilule J'aime orange, le bouton fermer et bloque tout swipe si AFree est en arrière-plan ou dans Applications récentes.",
          color = AFreeTextSecondary,
          fontSize = 12.sp,
          lineHeight = 17.sp,
        )
      }
    }
  }
}

@Composable
private fun LogsTab(state: AFreeState, ctx: Context) {
  val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
  Column(
    modifier = Modifier
      .fillMaxSize()
      .padding(horizontal = 16.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text("Journal en direct (${state.logs.size})", color = AFreeTextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
      Row {
        IconButton(
          onClick = {
            val txt = state.logs.joinToString("\n") { "[${fmt.format(Date(it.timestampMs))}] ${it.message}" }
            val cb = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cb.setPrimaryClip(ClipData.newPlainText("A-Free-Bot Logs", txt))
            Toast.makeText(ctx, "Journal copié", Toast.LENGTH_SHORT).show()
          },
          modifier = Modifier.minimumInteractiveComponentSize().testTag("copy_logs_button"),
        ) {
          Icon(Icons.Rounded.ContentCopy, contentDescription = "Copier journal", tint = AFreeTextSecondary)
        }
        IconButton(
          onClick = { AFreeCoordinator.clearLogs() },
          modifier = Modifier.minimumInteractiveComponentSize().testTag("clear_logs_button"),
        ) {
          Icon(Icons.Rounded.DeleteOutline, contentDescription = "Effacer journal", tint = AFreeTextSecondary)
        }
      }
    }

    if (state.logs.isEmpty()) {
      Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text("Aucune action enregistrée", color = AFreeTextMuted, fontSize = 13.sp)
      }
    } else {
      LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        items(state.logs, key = { it.id }) { entry ->
          LogRow(entry, fmt)
        }
      }
    }
  }
}

@Composable
private fun LogRow(entry: AFreeLogEntry, fmt: SimpleDateFormat) {
  val accent = when (entry.kind) {
    LogKind.LIKED -> AFreeOrange
    LogKind.PROTECTED -> AFreeEmerald
    LogKind.WARNING -> AFreeAmber
    LogKind.ERROR -> AFreeRed
    LogKind.INFO -> AFreeTextMuted
  }
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = AFreeSurface,
    border = BorderStroke(0.8.dp, AFreeBorder),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(accent))
      Text(fmt.format(Date(entry.timestampMs)), color = AFreeTextMuted, fontSize = 10.sp)
      Text(
        entry.message,
        color = AFreeTextPrimary,
        fontSize = 12.sp,
        modifier = Modifier.weight(1f),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun ModeCard(
  title: String,
  description: String,
  icon: ImageVector,
  selected: Boolean,
  onClick: () -> Unit,
  tag: String,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(18.dp),
    color = if (selected) AFreeOrangeSoft else AFreeSurface,
    border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) AFreeOrange else AFreeBorder),
    modifier = modifier
      .clip(RoundedCornerShape(18.dp))
      .clickable(onClick = onClick)
      .testTag(tag),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Icon(icon, contentDescription = title, tint = if (selected) AFreeOrange else AFreeTextSecondary, modifier = Modifier.size(26.dp))
      Text(title, color = if (selected) AFreeOrangeLight else AFreeTextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
      Text(description, color = AFreeTextMuted, fontSize = 11.sp, maxLines = 2)
    }
  }
}

@Composable
private fun KpiCard(label: String, value: String, valueColor: Color, modifier: Modifier = Modifier) {
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = AFreeSurface,
    border = BorderStroke(1.dp, AFreeBorder),
    modifier = modifier,
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(label, color = AFreeTextMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
      Text(value, color = valueColor, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
    }
  }
}

@Composable
private fun SetupRow(
  icon: ImageVector,
  title: String,
  subtitle: String,
  buttonText: String,
  tag: String,
  onClick: () -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Icon(icon, contentDescription = null, tint = AFreeOrangeLight, modifier = Modifier.size(22.dp))
    Column(modifier = Modifier.weight(1f)) {
      Text(title, color = AFreeTextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
      Text(subtitle, color = AFreeTextMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Button(
      onClick = onClick,
      colors = ButtonDefaults.buttonColors(containerColor = AFreeOrange, contentColor = Color.White),
      shape = RoundedCornerShape(10.dp),
      contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
      modifier = Modifier.minimumInteractiveComponentSize().testTag(tag),
    ) {
      Text(buttonText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
  }
}

@Composable
private fun StatusPill(text: String, color: Color) {
  Surface(
    shape = RoundedCornerShape(999.dp),
    color = color.copy(alpha = 0.16f),
    border = BorderStroke(1.dp, color),
  ) {
    Text(
      text = text,
      color = color,
      fontSize = 10.sp,
      fontWeight = FontWeight.ExtraBold,
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
    )
  }
}
