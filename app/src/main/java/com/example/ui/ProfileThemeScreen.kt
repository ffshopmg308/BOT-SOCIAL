package com.example.ui

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.automation.AutomationState
import com.example.licensing.LicenseState
import com.example.social.AdminNotification
import com.example.social.NotificationsResult
import com.example.social.PrTurboSocialClient
import com.example.social.SimpleRpcResult
import com.example.ui.theme.CustomizationSettings
import com.example.ui.theme.DisplayStyle
import com.example.ui.theme.LocalPrTurboTheme
import com.example.ui.theme.PrTurboThemeSpec
import com.example.ui.theme.PrTurboThemes
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class ThemeFilter(val label: String) {
  ALL("Tous (38)"),
  DARK("Dark & OLED"),
  LIGHT("Clairs"),
}

@Composable
fun ProfileThemeScreen(
  automationState: AutomationState,
  licenseState: LicenseState,
  onUpdateCustomization: (CustomizationSettings) -> Unit,
  onBack: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  val palette = LocalPrTurboTheme.current
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val custom = automationState.customization

  var bioDraft by rememberSaveable(custom.bio) { mutableStateOf(custom.bio.ifBlank { licenseState.bio }) }
  var themeFilter by rememberSaveable { mutableStateOf(ThemeFilter.ALL) }
  var isSyncing by remember { mutableStateOf(false) }
  var notifications by remember { mutableStateOf<List<AdminNotification>>(emptyList()) }
  var notifLoading by remember { mutableStateOf(false) }

  val filteredThemes = remember(themeFilter) {
    when (themeFilter) {
      ThemeFilter.ALL -> PrTurboThemes.ALL
      ThemeFilter.DARK -> PrTurboThemes.ALL.filter { it.isDark }
      ThemeFilter.LIGHT -> PrTurboThemes.ALL.filter { !it.isDark }
    }
  }

  fun refreshNotifications() {
    scope.launch {
      notifLoading = true
      when (val r = PrTurboSocialClient.fetchNotifications()) {
        is NotificationsResult.Success -> notifications = r.items
        is NotificationsResult.Error -> Unit
      }
      notifLoading = false
    }
  }

  LaunchedEffect(Unit) {
    refreshNotifications()
  }

  fun syncProfile(next: CustomizationSettings) {
    onUpdateCustomization(next)
    scope.launch {
      isSyncing = true
      when (
        val r = PrTurboSocialClient.updateProfile(
          bio = next.bio,
          avatarEmoji = next.avatarEmoji,
          themeId = next.themeId,
          displayStyle = next.displayStyle.id,
        )
      ) {
        is SimpleRpcResult.Success -> Toast.makeText(context, "Profil & thème synchronisés ✓", Toast.LENGTH_SHORT).show()
        is SimpleRpcResult.Error -> Toast.makeText(context, r.message, Toast.LENGTH_SHORT).show()
      }
      isSyncing = false
    }
  }

  Column(
    modifier = modifier
      .fillMaxSize()
      .background(palette.bg),
  ) {
    // Header
    Surface(
      color = palette.surface,
      border = BorderStroke(1.dp, palette.border),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        if (onBack != null) {
          IconButton(onClick = onBack, modifier = Modifier.size(48.dp).testTag("profile_back_button")) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Retour", tint = palette.textPrimary)
          }
        } else {
          Spacer(Modifier.width(8.dp))
        }
        Icon(Icons.Rounded.Palette, contentDescription = null, tint = palette.primary, modifier = Modifier.size(22.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text("Profil & 38 Thèmes", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = palette.textPrimary)
          Text("Apparence, avatar, bio et messages admin", fontSize = 11.sp, color = palette.textSecondary)
        }
      }
    }

    Column(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 14.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // 1. Profile Hero Card
      Surface(
        shape = RoundedCornerShape(20.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.border),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Box(
              modifier = Modifier
                .size(58.dp)
                .clip(CircleShape)
                .background(palette.primarySoft),
              contentAlignment = Alignment.Center,
            ) {
              Text(text = custom.avatarEmoji, fontSize = 28.sp)
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Text(
                text = licenseState.botPseudo.ifBlank { "Mon bot PR-Turbo" },
                fontSize = 18.sp,
                fontWeight = FontWeight.ExtraBold,
                color = palette.textPrimary,
              )
              Text(
                text = "Code : ${licenseState.activationCodeMasked.ifBlank { "Masqué" }}",
                fontSize = 11.sp,
                color = palette.textSecondary,
              )
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(Icons.Rounded.Security, contentDescription = null, tint = palette.secondary, modifier = Modifier.size(13.dp))
                Text(
                  text = if (licenseState.isKeystoreSecured) "Coffre Keystore AES-256 actif" else "Protection locale active",
                  fontSize = 10.sp,
                  fontWeight = FontWeight.Bold,
                  color = palette.secondary,
                )
              }
            }
          }

          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            ProfileStatPill("Abonnements", automationState.followsDone.toString(), Modifier.weight(1f))
            ProfileStatPill("Likes", automationState.likesDone.toString(), Modifier.weight(1f))
            ProfileStatPill("Total", automationState.totalCompletedTasks.toString(), Modifier.weight(1f))
          }

          Text("Avatar emoji", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            PrTurboThemes.AVATAR_EMOJIS.forEach { emoji ->
              val active = custom.avatarEmoji == emoji
              Surface(
                shape = CircleShape,
                color = if (active) palette.primarySoft else palette.surfaceHigh,
                border = BorderStroke(if (active) 2.dp else 1.dp, if (active) palette.primary else palette.border),
                modifier = Modifier
                  .size(48.dp)
                  .clip(CircleShape)
                  .clickable { onUpdateCustomization(custom.copy(avatarEmoji = emoji)) }
                  .testTag("profile_avatar_$emoji"),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Text(emoji, fontSize = 20.sp)
                }
              }
            }
          }

          OutlinedTextField(
            value = bioDraft,
            onValueChange = { if (it.length <= 180) bioDraft = it },
            label = { Text("Bio visible sur le profil admin & communauté") },
            maxLines = 3,
            supportingText = { Text("${bioDraft.length}/180", fontSize = 10.sp, color = palette.textMuted) },
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
              focusedTextColor = palette.textPrimary,
              unfocusedTextColor = palette.textPrimary,
              focusedBorderColor = palette.primary,
              unfocusedBorderColor = palette.border,
            ),
            modifier = Modifier.fillMaxWidth().testTag("profile_bio_input"),
          )

          Button(
            onClick = { syncProfile(custom.copy(bio = bioDraft.trim())) },
            enabled = !isSyncing,
            colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = palette.onPrimary),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("profile_sync_button"),
          ) {
            Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (isSyncing) "Synchronisation…" else "Enregistrer & synchroniser le profil", fontWeight = FontWeight.Bold)
          }
        }
      }

      // 2. Admin Notifications Inbox
      Surface(
        shape = RoundedCornerShape(20.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.border),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              Icon(Icons.Rounded.Notifications, contentDescription = null, tint = palette.amber, modifier = Modifier.size(20.dp))
              Text(
                "Messages de l'administrateur (${notifications.count { !it.isRead }} non lus)",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary,
              )
            }
            IconButton(
              onClick = { refreshNotifications() },
              enabled = !notifLoading,
              modifier = Modifier.size(48.dp).testTag("profile_refresh_notifications"),
            ) {
              Icon(Icons.Rounded.Refresh, contentDescription = "Actualiser les notifications", tint = palette.textSecondary)
            }
          }

          if (notifications.isEmpty()) {
            Text(
              "Aucune notification envoyée par l'administrateur.",
              fontSize = 12.sp,
              color = palette.textMuted,
            )
          } else {
            notifications.forEach { n ->
              val accent = when (n.severity.lowercase()) {
                "urgent", "error" -> palette.danger
                "warning" -> palette.amber
                "success" -> palette.secondary
                else -> palette.primary
              }
              Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (n.isRead) palette.surfaceHigh else accent.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, if (n.isRead) palette.border else accent.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text(n.title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary, modifier = Modifier.weight(1f))
                    if (!n.isRead) {
                      Surface(
                        shape = RoundedCornerShape(99.dp),
                        color = accent,
                        modifier = Modifier
                          .minimumInteractiveComponentSize()
                          .clip(RoundedCornerShape(99.dp))
                          .clickable {
                            scope.launch {
                              if (PrTurboSocialClient.markNotificationRead(n.id) is SimpleRpcResult.Success) {
                                refreshNotifications()
                              }
                            }
                          }
                          .testTag("notif_mark_read_${n.id}"),
                      ) {
                        Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                          Icon(Icons.Rounded.Check, contentDescription = null, tint = palette.onPrimary, modifier = Modifier.size(13.dp))
                          Spacer(Modifier.width(3.dp))
                          Text("Lu", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = palette.onPrimary)
                        }
                      }
                    }
                  }
                  Text(n.body, fontSize = 12.sp, color = palette.textSecondary, lineHeight = 17.sp)
                }
              }
            }
          }
        }
      }

      // 3. Display Style & Font Scale
      Surface(
        shape = RoundedCornerShape(20.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.border),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text("Style d'affichage & police", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)
          DisplayStyle.entries.chunked(2).forEach { rowItems ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
              rowItems.forEach { style ->
                val selected = custom.displayStyle == style
                Surface(
                  shape = RoundedCornerShape(14.dp),
                  color = if (selected) palette.primarySoft else palette.surfaceHigh,
                  border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) palette.primary else palette.border),
                  modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onUpdateCustomization(custom.copy(displayStyle = style)) }
                    .testTag("display_style_${style.id}"),
                ) {
                  Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(style.label, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (selected) palette.primary else palette.textPrimary)
                    Text(style.subtitle, fontSize = 10.sp, color = palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                  }
                }
              }
            }
          }

          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Taille du texte", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
            Text("${(custom.fontScale * 100).roundToInt()} %", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = palette.primary)
          }
          Slider(
            value = custom.fontScale,
            onValueChange = { onUpdateCustomization(custom.copy(fontScale = it.coerceIn(0.85f, 1.25f))) },
            valueRange = 0.85f..1.25f,
            colors = SliderDefaults.colors(
              thumbColor = palette.primary,
              activeTrackColor = palette.primary,
              inactiveTrackColor = palette.surfaceHigh,
            ),
            modifier = Modifier.fillMaxWidth().testTag("profile_font_scale_slider"),
          )
        }
      }

      // 4. 38 Themes Grid
      Surface(
        shape = RoundedCornerShape(20.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.border),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text("Galerie des ${PrTurboThemes.ALL.size} thèmes", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            ThemeFilter.entries.forEach { f ->
              val active = themeFilter == f
              Surface(
                shape = RoundedCornerShape(99.dp),
                color = if (active) palette.primary else palette.surfaceHigh,
                border = BorderStroke(1.dp, if (active) palette.primary else palette.border),
                modifier = Modifier
                  .weight(1f)
                  .minimumInteractiveComponentSize()
                  .clip(RoundedCornerShape(99.dp))
                  .clickable { themeFilter = f }
                  .testTag("theme_filter_${f.name.lowercase()}"),
              ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp)) {
                  Text(
                    text = f.label,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (active) palette.onPrimary else palette.textPrimary,
                    maxLines = 1,
                  )
                }
              }
            }
          }

          filteredThemes.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
              pair.forEach { spec ->
                ThemeSwatchCard(
                  spec = spec,
                  selected = custom.themeId.equals(spec.id, ignoreCase = true),
                  onClick = { onUpdateCustomization(custom.copy(themeId = spec.id)) },
                  modifier = Modifier.weight(1f),
                )
              }
              if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
          }
        }
      }

      Spacer(Modifier.height(16.dp))
    }
  }
}

@Composable
private fun ProfileStatPill(label: String, value: String, modifier: Modifier = Modifier) {
  val palette = LocalPrTurboTheme.current
  Surface(shape = RoundedCornerShape(12.dp), color = palette.surfaceHigh, modifier = modifier) {
    Column(modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
      Text(value, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = palette.primary)
      Text(label, fontSize = 10.sp, color = palette.textSecondary)
    }
  }
}

@Composable
private fun ThemeSwatchCard(
  spec: PrTurboThemeSpec,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = spec.surface,
    border = BorderStroke(if (selected) 2.5.dp else 1.dp, if (selected) spec.primary else spec.border),
    modifier = modifier
      .minimumInteractiveComponentSize()
      .clip(RoundedCornerShape(14.dp))
      .clickable { onClick() }
      .testTag("theme_card_${spec.id}"),
  ) {
    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          Box(modifier = Modifier.size(14.dp).clip(CircleShape).background(spec.bg))
          Box(modifier = Modifier.size(14.dp).clip(CircleShape).background(spec.primary))
          Box(modifier = Modifier.size(14.dp).clip(CircleShape).background(spec.secondary))
        }
        if (selected) {
          Icon(Icons.Rounded.CheckCircle, contentDescription = "Actif", tint = spec.primary, modifier = Modifier.size(16.dp))
        }
      }
      Text(
        text = spec.name,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        color = spec.textPrimary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = spec.categoryLabel,
        fontSize = 9.sp,
        color = spec.textSecondary,
        maxLines = 1,
      )
    }
  }
}
