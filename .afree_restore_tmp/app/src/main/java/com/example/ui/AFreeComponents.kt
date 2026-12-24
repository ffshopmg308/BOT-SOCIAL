package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.afree.AFreeCoordinator
import com.example.afree.AFreeState
import com.example.afree.AdminNotificationItem
import com.example.afree.DisplayStyle
import com.example.ui.theme.LocalAFreeCustomization
import com.example.ui.theme.LocalAFreeTheme
import kotlinx.coroutines.launch

@Composable
fun ThemedCard(
  modifier: Modifier = Modifier,
  highlighted: Boolean = false,
  accentColor: Color? = null,
  customBackground: Color? = null,
  content: @Composable ColumnScope.() -> Unit,
) {
  val theme = LocalAFreeTheme.current
  val custom = LocalAFreeCustomization.current
  val radius = custom.cornerRadiusDp.coerceIn(6, 28).dp
  val accent = accentColor ?: theme.primary
  val pad: Dp = if (custom.displayStyle == DisplayStyle.COMPACT) 11.dp else 14.dp

  val border = when {
    highlighted -> BorderStroke(1.6.dp, accent)
    custom.displayStyle == DisplayStyle.NEON_BORDER -> BorderStroke(1.3.dp, accent.copy(alpha = 0.55f))
    custom.displayStyle == DisplayStyle.MINIMAL -> BorderStroke(0.6.dp, theme.border.copy(alpha = 0.45f))
    else -> BorderStroke(1.dp, theme.border)
  }

  val bg = customBackground ?: when {
    highlighted -> accent.copy(alpha = if (theme.isDark) 0.16f else 0.10f)
    custom.displayStyle == DisplayStyle.MINIMAL -> theme.surfaceHigh.copy(alpha = 0.62f)
    else -> theme.surface
  }

  Surface(
    shape = RoundedCornerShape(radius),
    color = bg,
    border = border,
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(pad),
      verticalArrangement = Arrangement.spacedBy(if (custom.displayStyle == DisplayStyle.COMPACT) 7.dp else 10.dp),
      content = content,
    )
  }
}

@Composable
fun ThemedStatusPill(text: String, color: Color) {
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

@Composable
fun ThemedKpiCard(
  label: String,
  value: String,
  valueColor: Color,
  modifier: Modifier = Modifier,
) {
  val theme = LocalAFreeTheme.current
  val custom = LocalAFreeCustomization.current
  val radius = custom.cornerRadiusDp.coerceIn(6, 28).dp
  Surface(
    shape = RoundedCornerShape(radius),
    color = theme.surface,
    border = BorderStroke(
      if (custom.displayStyle == DisplayStyle.NEON_BORDER) 1.2.dp else 1.dp,
      if (custom.displayStyle == DisplayStyle.NEON_BORDER) valueColor.copy(alpha = 0.45f) else theme.border,
    ),
    modifier = modifier,
  ) {
    Column(
      modifier = Modifier.padding(if (custom.displayStyle == DisplayStyle.COMPACT) 11.dp else 14.dp),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Text(label, color = theme.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(value, color = valueColor, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
    }
  }
}

@Composable
fun ThemedSetupRow(
  icon: ImageVector,
  title: String,
  subtitle: String,
  buttonText: String,
  tag: String,
  onClick: () -> Unit,
) {
  val theme = LocalAFreeTheme.current
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Icon(icon, contentDescription = null, tint = theme.primaryLight, modifier = Modifier.size(22.dp))
    Column(modifier = Modifier.weight(1f)) {
      Text(title, color = theme.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
      Text(subtitle, color = theme.textMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Button(
      onClick = onClick,
      colors = ButtonDefaults.buttonColors(containerColor = theme.primary, contentColor = theme.onPrimary),
      shape = RoundedCornerShape(10.dp),
      contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
      modifier = Modifier
        .minimumInteractiveComponentSize()
        .testTag(tag),
    ) {
      Text(buttonText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
  }
}

@Composable
fun MaintenanceAndRemoteBanner(
  state: AFreeState,
  onOpenNotifications: () -> Unit,
) {
  val theme = LocalAFreeTheme.current

  if (state.maintenanceActive) {
    ThemedCard(highlighted = true, accentColor = theme.amber) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Icon(Icons.Rounded.Build, contentDescription = null, tint = theme.amber, modifier = Modifier.size(22.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text("Maintenance en cours", color = theme.amber, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
          Text(
            state.maintenanceMessage.ifBlank { "Les bots actifs sont mis en pause et reprendront automatiquement à la fin de l'intervention." },
            color = theme.textPrimary,
            fontSize = 12.sp,
          )
        }
      }
    }
  } else if (!state.remoteAllowed) {
    ThemedCard(highlighted = true, accentColor = theme.danger) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Icon(Icons.Rounded.Block, contentDescription = null, tint = theme.danger, modifier = Modifier.size(22.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text("Accès suspendu à distance", color = theme.danger, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
          Text(
            state.remoteBlockMessage.ifBlank { "Ce bot a été désactivé ou banni temporairement par l'administrateur." },
            color = theme.textPrimary,
            fontSize = 12.sp,
          )
        }
      }
    }
  }

  val latestUnread = state.notifications.firstOrNull { !it.isRead }
  if (latestUnread != null) {
    val bannerColor = when (latestUnread.severity.lowercase()) {
      "urgent" -> theme.danger
      "warning" -> theme.amber
      "success" -> theme.secondary
      else -> theme.primary
    }
    ThemedCard(
      highlighted = true,
      accentColor = bannerColor,
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Icon(Icons.Rounded.NotificationsActive, contentDescription = null, tint = bannerColor, modifier = Modifier.size(20.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(latestUnread.title, color = theme.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
          Text(latestUnread.message, color = theme.textSecondary, fontSize = 11.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        TextButton(
          onClick = onOpenNotifications,
          modifier = Modifier.minimumInteractiveComponentSize(),
        ) {
          Text("Voir (${state.unreadNotifications})", color = bannerColor, fontWeight = FontWeight.Bold, fontSize = 11.sp)
        }
      }
    }
  }
}

@Composable
fun themedTextFieldColors() = OutlinedTextFieldDefaults.colors(
  focusedTextColor = LocalAFreeTheme.current.textPrimary,
  unfocusedTextColor = LocalAFreeTheme.current.textPrimary,
  focusedBorderColor = LocalAFreeTheme.current.primary,
  unfocusedBorderColor = LocalAFreeTheme.current.border,
  focusedLabelColor = LocalAFreeTheme.current.primaryLight,
  unfocusedLabelColor = LocalAFreeTheme.current.textMuted,
  cursorColor = LocalAFreeTheme.current.primary,
)

@Composable
fun NotificationsDialog(
  notifications: List<AdminNotificationItem>,
  onDismiss: () -> Unit,
) {
  val theme = LocalAFreeTheme.current
  val scope = rememberCoroutineScope()
  var refreshing by remember { mutableStateOf(false) }

  Dialog(onDismissRequest = onDismiss) {
    Surface(
      shape = RoundedCornerShape(22.dp),
      color = theme.surface,
      border = BorderStroke(1.dp, theme.border),
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(max = 540.dp),
    ) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text("Notifications Admin", color = theme.textPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
          Row {
            IconButton(
              onClick = {
                scope.launch {
                  refreshing = true
                  AFreeCoordinator.refreshNotifications()
                  refreshing = false
                }
              },
              modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
              Icon(Icons.Rounded.Refresh, contentDescription = "Actualiser", tint = theme.textSecondary)
            }
            IconButton(
              onClick = onDismiss,
              modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
              Icon(Icons.Rounded.Close, contentDescription = "Fermer", tint = theme.textSecondary)
            }
          }
        }

        if (refreshing) {
          Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = theme.primary, modifier = Modifier.size(28.dp))
          }
        } else if (notifications.isEmpty()) {
          Box(modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) {
            Text("Aucune notification reçue", color = theme.textMuted, fontSize = 13.sp)
          }
        } else {
          LazyColumn(
            modifier = Modifier.weight(1f, fill = false),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            items(notifications, key = { it.id }) { item ->
              val sevColor = when (item.severity.lowercase()) {
                "urgent" -> theme.danger
                "warning" -> theme.amber
                "success" -> theme.secondary
                else -> theme.primary
              }
              Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (!item.isRead) sevColor.copy(alpha = 0.12f) else theme.surfaceHigh,
                border = BorderStroke(1.dp, if (!item.isRead) sevColor else theme.border),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                      Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(sevColor))
                      Text(item.title, color = theme.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                    if (!item.isRead) {
                      Text("NOUVEAU", color = sevColor, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold)
                    }
                  }
                  Text(item.message, color = theme.textSecondary, fontSize = 12.sp)
                  Text(
                    "${if (item.targetType == "all") "Diffusion générale" else "Message ciblé"} • ${item.createdAt.take(16).replace("T", " ")}",
                    color = theme.textMuted,
                    fontSize = 10.sp,
                  )
                }
              }
            }
          }
        }

        if (notifications.any { !it.isRead }) {
          Button(
            onClick = { AFreeCoordinator.markAllNotificationsRead() },
            colors = ButtonDefaults.buttonColors(containerColor = theme.primary, contentColor = theme.onPrimary),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .testTag("mark_notifications_read_btn"),
          ) {
            Icon(Icons.Rounded.DoneAll, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Tout marquer comme lu", fontWeight = FontWeight.Bold)
          }
        }
      }
    }
  }
}

@Composable
fun ActivationGateDialog(
  state: AFreeState,
  onDismiss: () -> Unit,
) {
  val theme = LocalAFreeTheme.current
  val scope = rememberCoroutineScope()
  var code by remember { mutableStateOf("") }
  var pseudo by remember { mutableStateOf(state.profile.pseudo.takeIf { it != "BotLocal" }.orEmpty()) }
  var busy by remember { mutableStateOf(false) }
  var feedback by remember { mutableStateOf<String?>(null) }
  var feedbackOk by remember { mutableStateOf(false) }

  Dialog(onDismissRequest = onDismiss) {
    Surface(
      shape = RoundedCornerShape(22.dp),
      color = theme.surface,
      border = BorderStroke(1.dp, theme.border),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.Key, contentDescription = null, tint = theme.primary)
            Text("Licence & Sécurité Cloud", color = theme.textPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
          }
          IconButton(onClick = onDismiss, modifier = Modifier.minimumInteractiveComponentSize()) {
            Icon(Icons.Rounded.Close, contentDescription = "Fermer", tint = theme.textSecondary)
          }
        }

        if (state.profile.isActivated) {
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = theme.secondarySoft,
            border = BorderStroke(1.dp, theme.secondary),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.VerifiedUser, contentDescription = null, tint = theme.secondary, modifier = Modifier.size(18.dp))
                Text("Licence active : ${state.profile.pseudo}", color = theme.secondary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
              }
              Text("Code masqué : ${state.profile.maskedCode}", color = theme.textPrimary, fontSize = 12.sp)
              Text(
                if (state.security.keystoreEncrypted) "Jeton chiffré matériellement (Android Keystore AES-256-GCM)" else "Stockage protégé actif",
                color = theme.textMuted,
                fontSize = 11.sp,
              )
            }
          }
        } else {
          Text(
            "Entre ton code d'activation à 12 caractères et le pseudo de ton bot (utilisé aussi dans le Chat). Tu peux aussi continuer en mode local.",
            color = theme.textSecondary,
            fontSize = 12.sp,
          )
        }

        if (!state.profile.cloudConfigured) {
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = theme.amberSoft,
            border = BorderStroke(1.dp, theme.amber),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(modifier = Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Icon(Icons.Rounded.Warning, contentDescription = null, tint = theme.amber, modifier = Modifier.size(18.dp))
              Text(
                "Variables SUPABASE_URL / SUPABASE_ANON_KEY absentes des Secrets AI Studio : la synchro cloud et le chat nécessitent leur configuration.",
                color = theme.textPrimary,
                fontSize = 11.sp,
              )
            }
          }
        }

        OutlinedTextField(
          value = code,
          onValueChange = { raw ->
            code = raw.uppercase().replace(Regex("[^A-Z0-9]"), "").take(12)
          },
          label = { Text("Code d'activation (12 car.)") },
          singleLine = true,
          colors = themedTextFieldColors(),
          modifier = Modifier.fillMaxWidth().testTag("activation_code_input"),
        )

        OutlinedTextField(
          value = pseudo,
          onValueChange = { pseudo = it.take(24) },
          label = { Text("Pseudo du bot") },
          singleLine = true,
          colors = themedTextFieldColors(),
          modifier = Modifier.fillMaxWidth().testTag("activation_pseudo_input"),
        )

        feedback?.let { msg ->
          Text(
            msg,
            color = if (feedbackOk) theme.secondary else theme.danger,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
          )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          if (state.profile.isActivated) {
            OutlinedButton(
              onClick = {
                scope.launch {
                  busy = true
                  val (ok, msg) = AFreeCoordinator.rotateBotToken()
                  feedbackOk = ok
                  feedback = msg
                  busy = false
                }
              },
              enabled = !busy,
              border = BorderStroke(1.dp, theme.border),
              modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) {
              Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(16.dp), tint = theme.textPrimary)
              Spacer(Modifier.width(4.dp))
              Text("Renouveler clé", color = theme.textPrimary, fontSize = 12.sp)
            }
          }
          Button(
            onClick = {
              scope.launch {
                busy = true
                val res = AFreeCoordinator.activateWithCode(code, pseudo)
                feedbackOk = res.ok
                feedback = res.message.ifBlank { if (res.ok) "Bot activé !" else "Activation refusée." }
                busy = false
              }
            },
            enabled = !busy && code.length == 12 && pseudo.trim().length >= 3,
            colors = ButtonDefaults.buttonColors(containerColor = theme.primary, contentColor = theme.onPrimary),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("activate_submit_button"),
          ) {
            if (busy) {
              CircularProgressIndicator(color = theme.onPrimary, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
              Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(6.dp))
              Text("Activer", fontWeight = FontWeight.Bold)
            }
          }
        }
      }
    }
  }
}
