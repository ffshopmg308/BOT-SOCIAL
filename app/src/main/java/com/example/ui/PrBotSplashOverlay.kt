package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.automation.AutomationConfig
import com.example.ui.theme.PrBorder
import com.example.ui.theme.PrCyan
import com.example.ui.theme.PrCyanDark
import com.example.ui.theme.PrCyanSoft
import com.example.ui.theme.PrNavy
import com.example.ui.theme.PrSurface
import com.example.ui.theme.PrTextPrimary
import com.example.ui.theme.PrTextSecondary
import kotlinx.coroutines.delay

@Composable
fun PrBotSplashOverlay(
  visible: Boolean,
  betaNoticeEnabled: Boolean = true,
  onSplashFinished: () -> Unit,
  onDeclineAndExit: () -> Unit = {},
) {
  var showBetaGate by remember { mutableStateOf(false) }
  val logoScale = remember { Animatable(0.75f) }

  LaunchedEffect(visible) {
    if (!visible) return@LaunchedEffect
    logoScale.animateTo(
      1f,
      animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
    )
    delay(650L)
    if (betaNoticeEnabled) {
      showBetaGate = true
    } else {
      onSplashFinished()
    }
  }

  AnimatedVisibility(visible = visible, exit = fadeOut(tween(220))) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .background(PrNavy)
        .safeDrawingPadding()
        .padding(horizontal = 24.dp),
      contentAlignment = Alignment.Center,
    ) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.widthIn(max = 420.dp),
      ) {
        Surface(
          shape = CircleShape,
          color = PrNavy,
          shadowElevation = 12.dp,
          border = BorderStroke(2.dp, PrCyan),
          modifier = Modifier.size(104.dp).scale(logoScale.value),
        ) {
          Image(
            painter = painterResource(id = R.drawable.prturbo_icon_fg_1797752968462),
            contentDescription = "Logo PR-Turbo",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().clip(CircleShape),
          )
        }

        Text(
          text = "PR-Turbo",
          style = MaterialTheme.typography.headlineMedium,
          fontWeight = FontWeight.ExtraBold,
          color = Color.White,
        )

        Surface(shape = RoundedCornerShape(99.dp), color = PrCyanSoft) {
          Text(
            text = "${AutomationConfig.appDisplayTitle()} • PR Social & Turbo",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = PrCyanDark,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
          )
        }

        if (showBetaGate) {
          Spacer(Modifier.height(6.dp))
          Surface(
            shape = RoundedCornerShape(22.dp),
            color = PrSurface,
            border = BorderStroke(1.dp, PrBorder),
            shadowElevation = 6.dp,
            modifier = Modifier.fillMaxWidth().testTag("beta_disclaimer_card"),
          ) {
            Column(
              modifier = Modifier.padding(20.dp),
              verticalArrangement = Arrangement.spacedBy(12.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(Icons.Rounded.Info, contentDescription = null, tint = PrCyan, modifier = Modifier.size(22.dp))
                Text(
                  text = stringResource(R.string.beta_disclaimer_title),
                  style = MaterialTheme.typography.titleMedium,
                  fontWeight = FontWeight.Bold,
                  color = PrTextPrimary,
                )
              }

              Text(
                text = stringResource(R.string.beta_disclaimer_body),
                style = MaterialTheme.typography.bodyMedium,
                color = PrTextSecondary,
                textAlign = TextAlign.Center,
                lineHeight = 20.sp,
              )

              Text(
                text = stringResource(R.string.beta_disclaimer_note),
                style = MaterialTheme.typography.bodySmall,
                color = PrCyanDark,
                textAlign = TextAlign.Center,
              )

              Button(
                onClick = onSplashFinished,
                colors = ButtonDefaults.buttonColors(containerColor = PrCyan, contentColor = Color.White),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().height(50.dp).minimumInteractiveComponentSize().testTag("beta_accept_button"),
              ) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.beta_accept_enter), fontWeight = FontWeight.Bold)
              }

              OutlinedButton(
                onClick = onDeclineAndExit,
                border = BorderStroke(1.dp, PrBorder),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().height(48.dp).minimumInteractiveComponentSize().testTag("beta_decline_button"),
              ) {
                Text(stringResource(R.string.beta_decline_exit), color = PrTextSecondary, fontWeight = FontWeight.SemiBold)
              }
            }
          }
        }
      }
    }
  }
}
