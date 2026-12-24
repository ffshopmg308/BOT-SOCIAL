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
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.afree.AFreeCoordinator
import com.example.afree.AFreeLogEntry
import com.example.afree.AFreeMode
import com.example.afree.AFreeState
import com.example.afree.AFreeTaskSchedule
import com.example.afree.LogKind
import com.example.ui.theme.LocalAFreeTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class AFreeTab(val label: String, val icon: ImageVector) {
  CONTROL("Bot", Icons.Rounded.Favorite),
  SPEED("Réglages", Icons.Rounded.Speed),
  CHAT("Chat", Icons.Rounded.ChatBubble),
  PROFILE("Profil", Icons.Rounded.Person),
  SUPPORT("Support", Icons.Rounded.SupportAgent),
  LOGS("Logs", Icons.AutoMirrored.Rounded.Subject),
}

@Composable
fun AFreeDashboardScreen(state: AFreeState) {
  val ctx = LocalContext.current
  val theme = LocalAFreeTheme.current
  var activeTab by remember { mutableStateOf(AFreeTab.CONTROL) }
  var showNotifications by remember { mutableStateOf(false) }
  var showActivation by remember { mutableStateOf(false) }

  val bgModifier = if (state.customization.gradientBackground) {
    Modifier.background(Brush.verticalGradient(listOf(theme.bg, theme.bgSecondary, theme.bg)))
  } else {
    Modifier.background(theme.bg)
  }

  Scaffold(
    containerColor = Color.Transparent,
    contentWindowInsets = WindowInsets.safeDrawing,
    modifier = Modifier.fillMaxSize().then(bgModifier),
    bottomBar = {
      NavigationBar(containerColor = theme.surface, tonalElevation = 0.dp) {
        AFreeTab.entries.forEach { tab ->
          NavigationBarItem(
            selected = activeTab == tab,
            onClick = { activeTab = tab },
            icon = { Icon(tab.icon, contentDescription = tab.label, modifier = Modifier.size(20.dp)) },
            label = { Text(tab.label, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) },
            colors = NavigationBarItemDefaults.colors(
              selectedIconColor = theme.primary,
              selectedTextColor = theme.primaryLight,
              unselectedIconColor = theme.textMuted,
              unselectedTextColor = theme.textMuted,
              indicatorColor = theme.primarySoft,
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
          .widthIn(max = 620.dp),
      ) {
        when (activeTab) {
          AFreeTab.CONTROL -> ControlTab(
            state = state,
            ctx = ctx,
            onOpenNotifications = { showNotifications = true },
            onOpenActivation = { showActivation = true },
            onOpenSettings = { activeTab = AFreeTab.SPEED },
          )
          AFreeTab.SPEED -> AFreeSpeedScreen(state = state)
          AFreeTab.CHAT -> AFreeChatScreen(state = state, onOpenActivation = { showActivation = true })
          AFreeTab.PROFILE -> AFreeProfileThemeScreen(state = state, onOpenActivation = { showActivation = true })
          AFreeTab.SUPPORT -> AFreeSupportScreen(state = state)
          AFreeTab.LOGS -> LogsTab(state, ctx)
        }
      }
    }
  }

  if (showNotifications) {
    NotificationsDialog(
      notifications = state.notifications,
      onDismiss = { showNotifications = false },
    )
  }

  if (showActivation) {
    ActivationGateDialog(
      state = state,
      onDismiss = { showActivation = false },
    )
  }
}

@Composable
private fun ControlTab(
  state: AFreeState,
  ctx: Context,
  onOpenNotifications: () -> Unit,
  onOpenActivation: () -> Unit,
  onOpenSettings: () -> Unit,
) {
  val theme = LocalAFreeTheme.current
  val haptics = LocalHapticFeedback.current
  val scroll = rememberScrollState()

  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(scroll)
      .padding(horizontal = 16.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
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
            .background(theme.primary),
          contentAlignment = Alignment.Center,
        ) {
          Icon(Icons.Rounded.Bolt, contentDescription = null, tint = theme.onPrimary, modifier = Modifier.size(26.dp))
        }
        Column {
          Text("A-Free-Bot", color = theme.textPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
          Text(
            text = "${state.profile.avatarEmoji} ${state.profile.pseudo} • ${if (state.useCustomTimings) "ms manuels" else "${state.speedPercent}%"}",
            color = theme.primaryLight,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
          )
        }
      }
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        IconButton(
          onClick = onOpenNotifications,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("notifications_bell_button"),
        ) {
          BadgedBox(
            badge = {
              if (state.unreadNotifications > 0) {
                Badge(containerColor = theme.danger, contentColor = Color.White) {
                  Text("${state.unreadNotifications}")
                }
              }
            },
          ) {
            Icon(Icons.Rounded.Notifications, contentDescription = "Notifications admin", tint = theme.textSecondary)
          }
        }
        IconButton(
          onClick = onOpenActivation,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("header_license_button"),
        ) {
          Icon(
            Icons.Rounded.Key,
            contentDescription = "Licence & sécurité",
            tint = if (state.profile.isActivated) theme.secondary else theme.amber,
          )
        }
        ThemedStatusPill(
          text = when {
            state.maintenanceActive -> "MAINT."
            !state.remoteAllowed -> "BLOQUÉ"
            state.isRunning && !state.isPaused -> "ACTIF"
            state.isPaused -> "PAUSE"
            state.accessibilityEnabled || state.serviceConnected -> "PRÊT"
            else -> "CONFIG."
          },
          color = when {
            state.maintenanceActive -> theme.amber
            !state.remoteAllowed -> theme.danger
            state.isRunning && !state.isPaused -> theme.secondary
            state.isPaused -> theme.amber
            state.accessibilityEnabled || state.serviceConnected -> theme.primary
            else -> theme.danger
          },
        )
      }
    }

    MaintenanceAndRemoteBanner(state = state, onOpenNotifications = onOpenNotifications)

    if (!state.screenshotSupported) {
      ThemedCard(highlighted = true, accentColor = theme.amber) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Rounded.Warning, contentDescription = null, tint = theme.amber)
          Text(
            "Android 11+ requis pour vérifier la couleur orange des cœurs sans autorisation popup.",
            color = theme.textPrimary,
            fontSize = 12.sp,
          )
        }
      }
    }

    val needsA11y = !state.accessibilityEnabled && !state.serviceConnected
    val needsAfree = !state.afreeInstalled
    val needsBattery = !state.batteryOptimizationIgnored
    if (needsA11y || needsAfree || needsBattery) {
      ThemedCard {
        Text("Configuration rapide", color = theme.textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        if (needsA11y) {
          ThemedSetupRow(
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
          ThemedSetupRow(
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
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.Warning, contentDescription = null, tint = theme.amber, modifier = Modifier.size(18.dp))
            Text(
              "AFree non détecté automatiquement — vérifie qu'AFree est installé.",
              color = theme.textSecondary,
              fontSize = 12.sp,
            )
          }
        }
      }
    }

    Text("Mode d'automatisation", color = theme.textSecondary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      ModeCard(
        title = "Shorts",
        description = "Cœur → Orange → Re-like si délike → Scroll",
        icon = Icons.Rounded.ViewCarousel,
        selected = state.mode == AFreeMode.SHORTS,
        onClick = {
          if (state.customization.hapticFeedback) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
          AFreeCoordinator.setMode(AFreeMode.SHORTS)
        },
        tag = "mode_shorts_card",
        modifier = Modifier.weight(1f),
      )
      ModeCard(
        title = "Vidéos",
        description = "Play ▶ → Pilule orange → Retour → Bas",
        icon = Icons.Rounded.VideoLibrary,
        selected = state.mode == AFreeMode.VIDEOS,
        onClick = {
          if (state.customization.hapticFeedback) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
          AFreeCoordinator.setMode(AFreeMode.VIDEOS)
        },
        tag = "mode_videos_card",
        modifier = Modifier.weight(1f),
      )
    }

    // Objectif & Alternance badge (clique pour régler)
    val sLim = if (state.shortsTargetLimit == 0) "∞" else state.shortsTargetLimit.toString()
    val vLim = if (state.videosTargetLimit == 0) "∞" else state.videosTargetLimit.toString()
    Surface(
      shape = RoundedCornerShape(14.dp),
      color = if (state.taskSchedule == AFreeTaskSchedule.ALTERNATE) theme.primarySoft else theme.surface,
      border = BorderStroke(1.dp, if (state.taskSchedule == AFreeTaskSchedule.ALTERNATE) theme.primary else theme.border),
      modifier = Modifier
        .fillMaxWidth()
        .minimumInteractiveComponentSize()
        .clip(RoundedCornerShape(14.dp))
        .clickable { onOpenSettings() }
        .testTag("cycle_schedule_summary_card"),
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Icon(
            Icons.Rounded.Repeat,
            contentDescription = null,
            tint = if (state.taskSchedule == AFreeTaskSchedule.ALTERNATE) theme.primary else theme.textMuted,
            modifier = Modifier.size(18.dp),
          )
          Column {
            Text(
              state.taskSchedule.label,
              color = theme.textPrimary,
              fontSize = 12.sp,
              fontWeight = FontWeight.Bold,
            )
            Text(
              "Shorts ${state.cycleShortsDone}/$sLim • Vidéos ${state.cycleVideosDone}/$vLim",
              color = theme.textSecondary,
              fontSize = 11.sp,
            )
          }
        }
        Text("Modifier", color = theme.primaryLight, fontSize = 11.sp, fontWeight = FontWeight.Bold)
      }
    }

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      ThemedKpiCard("Likes session", "${state.sessionLikes}", theme.primary, Modifier.weight(1f))
      ThemedKpiCard("Protégés (déjà ♥)", "${state.alreadyLikedSkipped}", theme.secondary, Modifier.weight(1f))
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      ThemedKpiCard("Shorts / Vidéos", "${state.shortsLikesDone} / ${state.videosLikesDone}", theme.primaryLight, Modifier.weight(1f))
      ThemedKpiCard("Anti-délike sauv.", "${state.accidentalUnlikeRecoveries}", theme.amber, Modifier.weight(1f))
    }

    ThemedCard {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(Icons.Rounded.Shield, contentDescription = null, tint = theme.secondary, modifier = Modifier.size(18.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(state.phase.label, color = theme.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
          Text(
            state.statusText,
            color = theme.textPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Text("${state.likesPerMinute}/min • Total ${state.totalLikes}", color = theme.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
      }
    }

    Button(
      onClick = {
        if (state.customization.hapticFeedback) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        AFreeCoordinator.togglePause()
      },
      enabled = state.remoteAllowed && !state.maintenanceActive,
      colors = ButtonDefaults.buttonColors(
        containerColor = if (state.isRunning && !state.isPaused) theme.amber else theme.primary,
        contentColor = theme.onPrimary,
      ),
      shape = RoundedCornerShape(state.customization.cornerRadiusDp.coerceIn(6, 28).dp),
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
          state.maintenanceActive -> "Maintenance en cours"
          !state.remoteAllowed -> "Suspendu par l'admin"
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
        border = BorderStroke(1.dp, theme.border),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
          .weight(1f)
          .height(48.dp)
          .testTag("open_afree_button"),
      ) {
        Icon(Icons.AutoMirrored.Rounded.Launch, contentDescription = null, tint = theme.textSecondary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text("Ouvrir AFree", color = theme.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
      }
      if (state.isRunning) {
        OutlinedButton(
          onClick = { AFreeCoordinator.stop() },
          border = BorderStroke(1.dp, theme.danger),
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier
            .weight(1f)
            .height(48.dp)
            .testTag("stop_bot_button"),
        ) {
          Icon(Icons.Rounded.Stop, contentDescription = null, tint = theme.danger, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text("Arrêter", color = theme.danger, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
      } else {
        OutlinedButton(
          onClick = { AFreeCoordinator.resetStats() },
          border = BorderStroke(1.dp, theme.border),
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier
            .weight(1f)
            .height(48.dp)
            .testTag("reset_stats_button"),
        ) {
          Icon(Icons.Rounded.Refresh, contentDescription = null, tint = theme.textSecondary, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text("Réinitialiser", color = theme.textSecondary, fontSize = 13.sp)
        }
      }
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
  val theme = LocalAFreeTheme.current
  val radius = com.example.ui.theme.LocalAFreeCustomization.current.cornerRadiusDp.coerceIn(6, 28).dp
  Surface(
    shape = RoundedCornerShape(radius),
    color = if (selected) theme.primarySoft else theme.surface,
    border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) theme.primary else theme.border),
    modifier = modifier
      .minimumInteractiveComponentSize()
      .clip(RoundedCornerShape(radius))
      .clickable(onClick = onClick)
      .testTag(tag),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Icon(icon, contentDescription = title, tint = if (selected) theme.primary else theme.textSecondary, modifier = Modifier.size(26.dp))
      Text(title, color = if (selected) theme.primaryLight else theme.textPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
      Text(description, color = theme.textMuted, fontSize = 11.sp, maxLines = 2)
    }
  }
}

@Composable
private fun LogsTab(state: AFreeState, ctx: Context) {
  val theme = LocalAFreeTheme.current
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
      Text("Journal en direct (${state.logs.size})", color = theme.textPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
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
          Icon(Icons.Rounded.ContentCopy, contentDescription = "Copier journal", tint = theme.textSecondary)
        }
        IconButton(
          onClick = { AFreeCoordinator.clearLogs() },
          modifier = Modifier.minimumInteractiveComponentSize().testTag("clear_logs_button"),
        ) {
          Icon(Icons.Rounded.DeleteOutline, contentDescription = "Effacer journal", tint = theme.textSecondary)
        }
      }
    }

    if (state.logs.isEmpty()) {
      Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text("Aucune action enregistrée", color = theme.textMuted, fontSize = 13.sp)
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
  val theme = LocalAFreeTheme.current
  val accent = when (entry.kind) {
    LogKind.LIKED -> theme.primary
    LogKind.PROTECTED -> theme.secondary
    LogKind.WARNING -> theme.amber
    LogKind.ERROR -> theme.danger
    LogKind.INFO -> theme.textMuted
  }
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = theme.surface,
    border = BorderStroke(0.8.dp, theme.border),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(accent))
      Text(fmt.format(Date(entry.timestampMs)), color = theme.textMuted, fontSize = 10.sp)
      Text(
        entry.message,
        color = theme.textPrimary,
        fontSize = 12.sp,
        modifier = Modifier.weight(1f),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}
