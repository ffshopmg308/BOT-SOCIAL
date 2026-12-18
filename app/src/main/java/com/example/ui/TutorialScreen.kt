package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SettingsAccessibility
import androidx.compose.material.icons.rounded.SwipeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AFreeBorder
import com.example.ui.theme.AFreeGreen
import com.example.ui.theme.AFreeGreenSoft
import com.example.ui.theme.AFreeOrange
import com.example.ui.theme.AFreeOrangeDark
import com.example.ui.theme.AFreeOrangeSoft
import com.example.ui.theme.AFreeSurface
import com.example.ui.theme.AFreeTextPrimary
import com.example.ui.theme.AFreeTextSecondary

@Composable
fun TutorialScreen() {
  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Surface(
      shape = RoundedCornerShape(22.dp),
      color = AFreeOrangeSoft,
      border = BorderStroke(1.dp, AFreeOrange.copy(alpha = 0.25f)),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
          text = "Comment fonctionne A-Easy-Bot ?",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.ExtraBold,
          color = AFreeOrangeDark,
        )
        Text(
          text = "Suis ces 4 étapes simples pour automatiser tes likes sur AFree Shorts en toute sécurité.",
          style = MaterialTheme.typography.bodySmall,
          color = AFreeTextPrimary,
        )
      }
    }

    GuideStepCard(
      step = "1",
      icon = Icons.Rounded.SettingsAccessibility,
      title = "Activer l'accessibilité & le HUD",
      body = "Autorise le service A-Easy-Bot dans Accessibilité et la superposition pour afficher la fenêtre flottante Play/Pause.",
      accent = AFreeOrange,
      accentSoft = AFreeOrangeSoft,
    )
    GuideStepCard(
      step = "2",
      icon = Icons.Rounded.PlayArrow,
      title = "Ouvrir AFree sur l'onglet Shorts",
      body = "Clique sur Démarrer ou sur le bouton Play orange au centre. AFree s'ouvre automatiquement : vérifie que tu es bien sur « Shorts ».",
      accent = AFreeGreen,
      accentSoft = AFreeGreenSoft,
    )
    GuideStepCard(
      step = "3",
      icon = Icons.Rounded.Favorite,
      title = "Détection intelligente du cœur orange",
      body = "Si le cœur est blanc/foncé, le bot clique et vérifie qu'il devient orange. S'il est déjà orange (ou déjà vu), il passe sans jamais dé-liker.",
      accent = AFreeOrange,
      accentSoft = AFreeOrangeSoft,
    )
    GuideStepCard(
      step = "4",
      icon = Icons.Rounded.SwipeUp,
      title = "Scroll fluide & calibrage",
      body = "Le bot glisse automatiquement vers la vidéo suivante. Si ton écran est différent, ajuste X et Y dans l'onglet Perf.",
      accent = AFreeGreen,
      accentSoft = AFreeGreenSoft,
    )
  }
}

@Composable
private fun GuideStepCard(
  step: String,
  icon: ImageVector,
  title: String,
  body: String,
  accent: Color,
  accentSoft: Color,
) {
  Surface(
    shape = RoundedCornerShape(20.dp),
    color = AFreeSurface,
    border = BorderStroke(1.dp, AFreeBorder),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.padding(16.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.Top,
    ) {
      Box(
        modifier = Modifier.size(40.dp).clip(CircleShape).background(accentSoft),
        contentAlignment = Alignment.Center,
      ) {
        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
      }
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Étape $step • $title", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = AFreeTextPrimary)
        Text(body, style = MaterialTheme.typography.bodySmall, color = AFreeTextSecondary)
      }
    }
  }
}
