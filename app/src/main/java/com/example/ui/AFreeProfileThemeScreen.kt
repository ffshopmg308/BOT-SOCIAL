package com.example.ui

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.VerifiedUser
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.afree.AFreeCoordinator
import com.example.afree.AFreeState
import com.example.afree.DisplayStyle
import com.example.ui.theme.AFreeThemes
import com.example.ui.theme.LocalAFreeTheme
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val PROFILE_EMOJIS = listOf(
  "🤖", "⚡", "🔥", "🦁", "🦊", "🐉", "🦅", "💎",
  "🚀", "🎯", "🛡️", "👑", "🐺", "👾", "🧠", "🌟",
  "🌊", "🍀", "🎭", "🕶️", "💎", "⚙️", "🧬", "🛰️",
).distinct()

private enum class ThemeFilter(val label: String) {
  ALL("Tous (36)"),
  DARK("Dark (18)"),
  LIGHT("Light (18)"),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AFreeProfileThemeScreen(
  state: AFreeState,
  onOpenActivation: () -> Unit,
) {
  val theme = LocalAFreeTheme.current
  val custom = state.customization
  val ctx = LocalContext.current
  val haptics = LocalHapticFeedback.current
  val scope = rememberCoroutineScope()
  val scroll = rememberScrollState()

  var pseudoInput by remember { mutableStateOf(state.profile.pseudo) }
  var bioInput by remember { mutableStateOf(state.profile.bio) }
  var emojiInput by remember { mutableStateOf(state.profile.avatarEmoji) }
  var themeFilter by remember { mutableStateOf(ThemeFilter.ALL) }
  var themeSearch by remember { mutableStateOf("") }

  LaunchedEffect(state.profile.pseudo, state.profile.bio, state.profile.avatarEmoji) {
    pseudoInput = state.profile.pseudo
    bioInput = state.profile.bio
    emojiInput = state.profile.avatarEmoji
  }

  val rankTitle = when {
    state.totalLikes >= 10_000 -> "Légende Diamant"
    state.totalLikes >= 2_500 -> "Maître Turbo"
    state.totalLikes >= 500 -> "Pilote Confirmé"
    state.totalLikes >= 100 -> "Opérateur Actif"
    else -> "Recrue A-Free"
  }

  val filteredThemes = remember(themeFilter, themeSearch) {
    AFreeThemes.all.filter { spec ->
      val modeMatch = when (themeFilter) {
        ThemeFilter.ALL -> true
        ThemeFilter.DARK -> spec.isDark
        ThemeFilter.LIGHT -> !spec.isDark
      }
      val q = themeSearch.trim().lowercase()
      val queryMatch = q.isEmpty() || spec.name.lowercase().contains(q) || spec.categoryLabel.lowercase().contains(q)
      modeMatch && queryMatch
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(scroll)
      .padding(horizontal = 16.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    // Page Profil Utilisateur
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text("Profil & Studio Thèmes", color = theme.textPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp)
      ThemedStatusPill(text = rankTitle, color = theme.primary)
    }

    ThemedCard(highlighted = true) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
          modifier = Modifier
            .size(56.dp)
            .clip(CircleShape)
            .background(theme.primarySoft),
          contentAlignment = Alignment.Center,
        ) {
          Text(emojiInput, fontSize = 30.sp)
        }
        Column(modifier = Modifier.weight(1f)) {
          Text(state.profile.pseudo, color = theme.textPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
          Text(
            if (state.profile.isActivated) "Licence ${state.profile.maskedCode} • $rankTitle" else "Mode Local • $rankTitle",
            color = theme.primaryLight,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
          )
        }
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ThemedKpiCard("Total Likes", "${state.totalLikes}", theme.primary, Modifier.weight(1f))
        ThemedKpiCard("Protégés", "${state.alreadyLikedSkipped}", theme.secondary, Modifier.weight(1f))
        ThemedKpiCard("Session", "${state.sessionLikes}", theme.textPrimary, Modifier.weight(1f))
      }

      Text("Avatar du bot", color = theme.textSecondary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        PROFILE_EMOJIS.forEach { emoji ->
          val active = emojiInput == emoji
          Surface(
            shape = CircleShape,
            color = if (active) theme.primarySoft else theme.surfaceHigh,
            border = BorderStroke(if (active) 1.6.dp else 1.dp, if (active) theme.primary else theme.border),
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .size(48.dp)
              .clip(CircleShape)
              .clickable {
                if (custom.hapticFeedback) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                emojiInput = emoji
              },
          ) {
            Box(contentAlignment = Alignment.Center) {
              Text(emoji, fontSize = 20.sp)
            }
          }
        }
      }

      if (!state.profile.isActivated) {
        OutlinedTextField(
          value = pseudoInput,
          onValueChange = { pseudoInput = it.take(24) },
          label = { Text("Pseudo local du bot") },
          singleLine = true,
          colors = themedTextFieldColors(),
          modifier = Modifier.fillMaxWidth().testTag("profile_pseudo_input"),
        )
      }

      OutlinedTextField(
        value = bioInput,
        onValueChange = { bioInput = it.take(160) },
        label = { Text("Bio / statut visible dans le chat & admin") },
        maxLines = 2,
        colors = themedTextFieldColors(),
        modifier = Modifier.fillMaxWidth().testTag("profile_bio_input"),
      )

      Button(
        onClick = {
          if (custom.hapticFeedback) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
          AFreeCoordinator.updateProfile(pseudo = pseudoInput, bio = bioInput, avatarEmoji = emojiInput)
          Toast.makeText(ctx, "Profil enregistré & synchronisé", Toast.LENGTH_SHORT).show()
        },
        colors = ButtonDefaults.buttonColors(containerColor = theme.primary, contentColor = theme.onPrimary),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("save_profile_button"),
      ) {
        Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("Enregistrer le profil", fontWeight = FontWeight.Bold)
      }
    }

    // Carte Sécurité Renforcée
    ThemedCard {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Rounded.Security, contentDescription = null, tint = theme.secondary)
        Text("Sécurité & Confidentialité", color = theme.textPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
      }
      SecurityLine("Chiffrement matériel Keystore AES-256-GCM", state.security.keystoreEncrypted)
      SecurityLine("Transport HTTPS strict & RLS serveur", state.security.httpsEnforced)
      SecurityLine("Isolation stricte IA ↔ Codes d'activation", state.security.aiCodeIsolationStrict)

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
          onClick = onOpenActivation,
          border = BorderStroke(1.dp, theme.border),
          modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("profile_license_button"),
        ) {
          Icon(Icons.Rounded.Key, contentDescription = null, tint = theme.primary, modifier = Modifier.size(17.dp))
          Spacer(Modifier.width(6.dp))
          Text(if (state.profile.isActivated) "Gérer licence" else "Activer licence", color = theme.textPrimary, fontSize = 12.sp)
        }
        if (state.profile.isActivated) {
          OutlinedButton(
            onClick = {
              scope.launch {
                val (_, msg) = AFreeCoordinator.rotateBotToken()
                Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
              }
            },
            border = BorderStroke(1.dp, theme.secondary),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
          ) {
            Icon(Icons.Rounded.VerifiedUser, contentDescription = null, tint = theme.secondary, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(6.dp))
            Text("Rotation clé", color = theme.secondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
          }
        }
      }
    }

    // Studio Thèmes (36 thèmes)
    ThemedCard {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Icon(Icons.Rounded.Palette, contentDescription = null, tint = theme.primary)
          Column {
            Text("Galerie des 36 Thèmes", color = theme.textPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
            Text("Actif : ${theme.name} (${theme.categoryLabel})", color = theme.primaryLight, fontSize = 11.sp)
          }
        }
      }

      OutlinedTextField(
        value = themeSearch,
        onValueChange = { themeSearch = it },
        label = { Text("Chercher un thème (OLED, Neon, Pastel, Nord…)") },
        singleLine = true,
        colors = themedTextFieldColors(),
        modifier = Modifier.fillMaxWidth(),
      )

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ThemeFilter.entries.forEach { f ->
          val sel = themeFilter == f
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = if (sel) theme.primarySoft else theme.surfaceHigh,
            border = BorderStroke(1.dp, if (sel) theme.primary else theme.border),
            modifier = Modifier
              .weight(1f)
              .minimumInteractiveComponentSize()
              .clip(RoundedCornerShape(10.dp))
              .clickable { themeFilter = f },
          ) {
            Box(modifier = Modifier.padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
              Text(f.label, color = if (sel) theme.primaryLight else theme.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
          }
        }
      }

      // Grille 2 colonnes des thèmes
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        filteredThemes.chunked(2).forEach { pair ->
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            pair.forEach { spec ->
              val selected = spec.id == custom.themeId
              Surface(
                shape = RoundedCornerShape(14.dp),
                color = spec.surface,
                border = BorderStroke(if (selected) 2.2.dp else 1.dp, if (selected) spec.primary else spec.border),
                modifier = Modifier
                  .weight(1f)
                  .minimumInteractiveComponentSize()
                  .clip(RoundedCornerShape(14.dp))
                  .clickable {
                    if (custom.hapticFeedback) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    AFreeCoordinator.updateCustomization(custom.copy(themeId = spec.id))
                  }
                  .testTag("theme_${spec.id}"),
              ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                      Box(modifier = Modifier.size(14.dp).clip(CircleShape).background(spec.bg))
                      Box(modifier = Modifier.size(14.dp).clip(CircleShape).background(spec.primary))
                      Box(modifier = Modifier.size(14.dp).clip(CircleShape).background(spec.secondary))
                    }
                    if (selected) {
                      Icon(Icons.Rounded.CheckCircle, contentDescription = "Thème sélectionné", tint = spec.primary, modifier = Modifier.size(16.dp))
                    }
                  }
                  Text(spec.name, color = spec.textPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                  Text(spec.categoryLabel, color = spec.textMuted, fontSize = 10.sp, maxLines = 1)
                }
              }
            }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
          }
        }
      }
    }

    // Style d'affichage & Personnalisation libre
    ThemedCard {
      Text("Style d'affichage & Interface", color = theme.textPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DisplayStyle.entries.chunked(2).forEach { pair ->
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            pair.forEach { st ->
              val sel = custom.displayStyle == st
              Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (sel) theme.primarySoft else theme.surfaceHigh,
                border = BorderStroke(if (sel) 1.5.dp else 1.dp, if (sel) theme.primary else theme.border),
                modifier = Modifier
                  .weight(1f)
                  .minimumInteractiveComponentSize()
                  .clip(RoundedCornerShape(12.dp))
                  .clickable {
                    AFreeCoordinator.updateCustomization(custom.copy(displayStyle = st))
                  },
              ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                  Text(st.label, color = if (sel) theme.primaryLight else theme.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                  Text(st.subtitle, color = theme.textMuted, fontSize = 10.sp, maxLines = 2)
                }
              }
            }
          }
        }
      }

      Spacer(Modifier.height(4.dp))
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("Arrondi des cartes", color = theme.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        Text("${custom.cornerRadiusDp} dp", color = theme.primaryLight, fontWeight = FontWeight.Bold, fontSize = 12.sp)
      }
      Slider(
        value = custom.cornerRadiusDp.toFloat(),
        onValueChange = { raw ->
          AFreeCoordinator.updateCustomization(custom.copy(cornerRadiusDp = raw.roundToInt().coerceIn(6, 28)))
        },
        valueRange = 6f..28f,
        colors = SliderDefaults.colors(thumbColor = theme.primary, activeTrackColor = theme.primary),
      )

      Text("Taille de police", color = theme.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(85, 100, 115, 125).forEach { pct ->
          val sel = custom.fontScalePercent == pct
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = if (sel) theme.primarySoft else theme.surfaceHigh,
            border = BorderStroke(1.dp, if (sel) theme.primary else theme.border),
            modifier = Modifier
              .weight(1f)
              .minimumInteractiveComponentSize()
              .clip(RoundedCornerShape(10.dp))
              .clickable { AFreeCoordinator.updateCustomization(custom.copy(fontScalePercent = pct)) },
          ) {
            Box(modifier = Modifier.padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
              Text("${pct}%", color = if (sel) theme.primaryLight else theme.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
          }
        }
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text("Arrière-plan dégradé", color = theme.textPrimary, fontSize = 13.sp)
        Switch(
          checked = custom.gradientBackground,
          onCheckedChange = { AFreeCoordinator.updateCustomization(custom.copy(gradientBackground = it)) },
          colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = theme.primary),
        )
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text("Retour haptique (vibrations)", color = theme.textPrimary, fontSize = 13.sp)
        Switch(
          checked = custom.hapticFeedback,
          onCheckedChange = { AFreeCoordinator.updateCustomization(custom.copy(hapticFeedback = it)) },
          colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = theme.primary),
        )
      }
    }
  }
}

@Composable
private fun SecurityLine(label: String, ok: Boolean) {
  val theme = LocalAFreeTheme.current
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Icon(
      Icons.Rounded.CheckCircle,
      contentDescription = null,
      tint = if (ok) theme.secondary else theme.amber,
      modifier = Modifier.size(16.dp),
    )
    Text(label, color = theme.textSecondary, fontSize = 12.sp)
  }
}
