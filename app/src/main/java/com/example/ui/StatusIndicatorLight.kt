package com.example.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.automation.AutomationPhase
import com.example.automation.AutomationState
import com.example.automation.PageAlertType
import com.example.licensing.LicenseState
import com.example.ui.theme.LocalPrTurboTheme

/**
 * Top-window status indicator light ("veilleuse") giving instant visual confirmation of bot health:
 * - [GREEN] = OK / actively running tasks
 * - [YELLOW] = Waiting / cooldown / paused / maintenance
 * - [RED] = Stopped / alert / ban / account deleted / mandatory update required
 */
enum class BotHealthLight(val label: String) {
  GREEN("ACTIF"),
  YELLOW("ATTENTE"),
  RED("ARRÊT"),
}

data class BotHealthIndicator(
  val light: BotHealthLight,
  val statusText: String,
)

fun computeBotHealthLight(
  state: AutomationState,
  licenseState: LicenseState,
  multiAnyRunning: Boolean = false,
): BotHealthIndicator = when {
  licenseState.isUpdateRequired -> BotHealthIndicator(BotHealthLight.RED, "Mise à jour requise")
  licenseState.isPermanentlyBanned -> BotHealthIndicator(BotHealthLight.RED, "Banni définitivement")
  licenseState.isAccountDeleted -> BotHealthIndicator(BotHealthLight.RED, "Compte supprimé")
  licenseState.isBanned -> BotHealthIndicator(BotHealthLight.RED, "Bot suspendu")
  licenseState.isConfigured && (!licenseState.isActivated || !licenseState.isEnabled) ->
    BotHealthIndicator(BotHealthLight.RED, "Licence inactive")
  state.activeAlert != PageAlertType.NONE -> BotHealthIndicator(BotHealthLight.RED, "Alerte : ${state.activeAlert.label}")
  licenseState.maintenanceActive -> BotHealthIndicator(BotHealthLight.YELLOW, "Maintenance")
  state.phase == AutomationPhase.COOLING_DOWN && state.isRunning ->
    BotHealthIndicator(BotHealthLight.YELLOW, "Pause ${state.formattedCooldown}")
  state.isPaused && (state.isRunning || multiAnyRunning) ->
    BotHealthIndicator(BotHealthLight.YELLOW, "En pause")
  state.isRunning || multiAnyRunning ->
    BotHealthIndicator(BotHealthLight.GREEN, if (multiAnyRunning && !state.isRunning) "Multi actif" else "En cours")
  else ->
    BotHealthIndicator(BotHealthLight.RED, "Arrêté")
}

@Composable
fun StatusIndicatorLightBar(
  indicator: BotHealthIndicator,
  compact: Boolean = false,
  modifier: Modifier = Modifier,
) {
  val palette = LocalPrTurboTheme.current
  val targetColor: Color = when (indicator.light) {
    BotHealthLight.GREEN -> palette.secondary
    BotHealthLight.YELLOW -> palette.amber
    BotHealthLight.RED -> palette.danger
  }
  val dotColor by animateColorAsState(targetColor, animationSpec = tween(260), label = "healthDotColor")

  val infinite = rememberInfiniteTransition(label = "veilleusePulse")
  val pulseAlpha by infinite.animateFloat(
    initialValue = if (indicator.light == BotHealthLight.GREEN) 0.45f else 0.72f,
    targetValue = 1f,
    animationSpec = infiniteRepeatable(
      animation = tween(
        durationMillis = if (indicator.light == BotHealthLight.GREEN) 950 else 1450,
        easing = FastOutSlowInEasing,
      ),
      repeatMode = RepeatMode.Reverse,
    ),
    label = "veilleuseAlpha",
  )

  Surface(
    shape = RoundedCornerShape(999.dp),
    color = dotColor.copy(alpha = if (palette.isDark) 0.16f else 0.12f),
    border = BorderStroke(1.dp, dotColor.copy(alpha = 0.42f)),
    modifier = modifier
      .semantics { contentDescription = "Veilleuse statut : ${indicator.light.label} — ${indicator.statusText}" }
      .testTag("status_indicator_light"),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = if (compact) 8.dp else 10.dp, vertical = if (compact) 4.dp else 5.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Box(
          modifier = Modifier
            .size(if (compact) 11.dp else 13.dp)
            .alpha(if (indicator.light == BotHealthLight.RED) 0.3f else pulseAlpha * 0.45f)
            .clip(CircleShape)
            .background(dotColor),
        )
        Box(
          modifier = Modifier
            .size(if (compact) 6.dp else 7.5.dp)
            .clip(CircleShape)
            .background(dotColor),
        )
      }
      Text(
        text = if (compact) indicator.light.label else "${indicator.light.label} • ${indicator.statusText}",
        color = palette.textPrimary,
        fontSize = if (compact) 9.5.sp else 11.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}
