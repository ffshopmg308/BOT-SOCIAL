package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.WarningAmber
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.R
import com.example.automation.AutomationConfig
import com.example.ui.theme.CosmosBg
import com.example.ui.theme.CosmosBorder
import com.example.ui.theme.CosmosSurface
import com.example.ui.theme.CosmosSurfaceElevated
import com.example.ui.theme.CrimsonPulse
import com.example.ui.theme.IceCyan
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TurbineGold
import com.example.ui.theme.TurbineViolet
import com.example.ui.theme.TurbineVioletDeep
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun PrBotSplashOverlay(
  visible: Boolean,
  betaNoticeEnabled: Boolean = AutomationConfig.IS_BETA_RELEASE,
  onSplashFinished: () -> Unit,
  onDeclineAndExit: () -> Unit = {},
) {
  var showBetaGate by rememberSaveable { mutableStateOf(false) }

  val logoScale = remember { Animatable(0.45f) }
  val logoAlpha = remember { Animatable(0f) }
  val titleAlpha = remember { Animatable(0f) }
  val titleOffsetY = remember { Animatable(32f) }
  val barWidthFactor = remember { Animatable(0f) }
  val messageAlpha = remember { Animatable(0f) }
  val messageOffsetY = remember { Animatable(22f) }
  val buttonAlpha = remember { Animatable(0f) }
  val buttonScale = remember { Animatable(0.92f) }
  val creditAlpha = remember { Animatable(0f) }

  val infiniteTransition = rememberInfiniteTransition(label = "turbautom_splash_glow")
  val glowPulse by
    infiniteTransition.animateFloat(
      initialValue = 0.88f,
      targetValue = 1.16f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(1700, easing = FastOutSlowInEasing),
          repeatMode = RepeatMode.Reverse,
        ),
      label = "glow_pulse",
    )

  LaunchedEffect(Unit) {
    launch {
      logoAlpha.animateTo(1f, animationSpec = tween(650, easing = FastOutSlowInEasing))
    }
    launch {
      logoScale.animateTo(
        1f,
        animationSpec =
          spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessVeryLow,
          ),
      )
    }
    delay(400L)
    launch { titleAlpha.animateTo(1f, animationSpec = tween(650)) }
    launch { titleOffsetY.animateTo(0f, animationSpec = tween(650, easing = FastOutSlowInEasing)) }
    delay(300L)
    launch { barWidthFactor.animateTo(1f, animationSpec = tween(700, easing = FastOutSlowInEasing)) }
    delay(350L)
    launch { messageAlpha.animateTo(1f, animationSpec = tween(600)) }
    launch { messageOffsetY.animateTo(0f, animationSpec = tween(600, easing = FastOutSlowInEasing)) }
    delay(300L)
    launch { buttonAlpha.animateTo(1f, animationSpec = tween(550)) }
    launch {
      buttonScale.animateTo(
        1f,
        animationSpec =
          spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow,
          ),
      )
    }
    launch { creditAlpha.animateTo(1f, animationSpec = tween(600)) }
  }

  AnimatedVisibility(
    visible = visible,
    exit = fadeOut(animationSpec = tween(360)),
  ) {
    BackHandler(enabled = showBetaGate) {
      // Explicit Accept or Decline is required while the Beta gate is displayed
    }

    Box(
      modifier =
        Modifier.fillMaxSize()
          .background(
            Brush.verticalGradient(
              colors = listOf(CosmosBg, Color(0xFF0E0B24), CosmosBg),
            ),
          )
          .drawBehind {
            drawCircle(
              brush =
                Brush.radialGradient(
                  colors =
                    listOf(
                      TurbineViolet.copy(alpha = 0.28f * logoAlpha.value),
                      Color.Transparent,
                    ),
                  center = Offset(size.width * 0.48f, size.height * 0.34f),
                  radius = size.width * 0.62f * glowPulse,
                ),
            )
            drawCircle(
              brush =
                Brush.radialGradient(
                  colors =
                    listOf(
                      TurbineGold.copy(alpha = 0.14f * logoAlpha.value),
                      Color.Transparent,
                    ),
                  center = Offset(size.width * 0.85f, size.height * 0.78f),
                  radius = size.width * 0.48f,
                ),
            )
          }
          .statusBarsPadding()
          .navigationBarsPadding()
          .padding(horizontal = 24.dp),
    ) {
      Column(
        modifier = Modifier.align(Alignment.Center).offset(y = (-44).dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
      ) {
        // Outer luminous ring + rounded emblem
        Box(
          modifier =
            Modifier.size(134.dp)
              .scale(logoScale.value)
              .alpha(logoAlpha.value)
              .clip(CircleShape)
              .background(
                Brush.radialGradient(
                  colors = listOf(TurbineViolet.copy(alpha = 0.28f), Color.Transparent),
                ),
              ),
          contentAlignment = Alignment.Center,
        ) {
          Box(
            modifier =
              Modifier.size(110.dp)
                .clip(RoundedCornerShape(32.dp))
                .border(
                  width = 2.dp,
                  brush =
                    Brush.linearGradient(
                      colors = listOf(TurbineViolet, IceCyan, TurbineGold),
                    ),
                  shape = RoundedCornerShape(32.dp),
                ),
            contentAlignment = Alignment.Center,
          ) {
            Image(
              painter = painterResource(id = R.drawable.turbautom_icon_1797538105007),
              contentDescription = "Turbautom",
              modifier = Modifier.fillMaxSize(),
            )
          }
        }

        Spacer(Modifier.height(22.dp))

        Text(
          text = "TURBAUTOM",
          fontFamily = SpaceGroteskFontFamily,
          fontWeight = FontWeight.ExtraBold,
          fontSize = 38.sp,
          letterSpacing = 4.5.sp,
          color = TextPrimary,
          modifier =
            Modifier.offset { IntOffset(0, titleOffsetY.value.toInt()) }
              .alpha(titleAlpha.value)
              .testTag("splash_app_name"),
        )

        Spacer(Modifier.height(10.dp))

        Box(
          modifier =
            Modifier.width((124f * barWidthFactor.value).dp)
              .height(3.5.dp)
              .clip(CircleShape)
              .background(
                Brush.horizontalGradient(
                  colors = listOf(TurbineViolet, IceCyan, TurbineGold),
                ),
              ),
        )

        Spacer(Modifier.height(14.dp))

        Surface(
          shape = CircleShape,
          color = CosmosSurfaceElevated.copy(alpha = 0.85f),
          border = BorderStroke(1.dp, TurbineViolet.copy(alpha = 0.4f)),
          modifier = Modifier.alpha(titleAlpha.value),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Bolt,
              contentDescription = null,
              tint = IceCyan,
              modifier = Modifier.size(15.dp),
            )
            Text(
              text = "TURBO ENGINE • INSTAGRAM & WEB",
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.Bold,
              letterSpacing = 0.8.sp,
              color = TextSecondary,
            )
          }
        }

        if (betaNoticeEnabled) {
          Spacer(Modifier.height(12.dp))
          Surface(
            color = TurbineGold.copy(alpha = 0.14f),
            shape = CircleShape,
            border = BorderStroke(1.dp, TurbineGold.copy(alpha = 0.55f)),
            modifier = Modifier.alpha(titleAlpha.value).testTag("splash_beta_badge"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = TurbineGold,
                modifier = Modifier.size(14.dp),
              )
              Text(
                text = "${stringResource(R.string.beta_badge_label)} • v${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = TurbineGold,
                letterSpacing = 0.8.sp,
              )
            }
          }
        }
      }

      Column(
        modifier =
          Modifier.align(Alignment.BottomCenter)
            .widthIn(max = 460.dp)
            .fillMaxWidth()
            .padding(bottom = 26.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        Text(
          text = "Nomeko gratosy pr lesany de mba manomeza gratosy",
          style = MaterialTheme.typography.bodyLarge,
          fontWeight = FontWeight.SemiBold,
          color = CrimsonPulse,
          textAlign = TextAlign.Center,
          modifier =
            Modifier.offset { IntOffset(0, messageOffsetY.value.toInt()) }
              .alpha(messageAlpha.value)
              .testTag("splash_red_message"),
        )

        Button(
          onClick = {
            if (betaNoticeEnabled) {
              showBetaGate = true
            } else {
              onSplashFinished()
            }
          },
          enabled = buttonAlpha.value > 0.3f && !showBetaGate,
          contentPadding = PaddingValues(0.dp),
          colors =
            ButtonDefaults.buttonColors(
              containerColor = Color.Transparent,
              contentColor = Color.White,
              disabledContainerColor = Color.Transparent,
              disabledContentColor = Color.White.copy(alpha = 0.6f),
            ),
          shape = RoundedCornerShape(50.dp),
          modifier =
            Modifier.fillMaxWidth()
              .height(54.dp)
              .minimumInteractiveComponentSize()
              .scale(buttonScale.value)
              .alpha(buttonAlpha.value)
              .testTag("enter_bot_button"),
        ) {
          Box(
            modifier =
              Modifier.fillMaxSize()
                .clip(RoundedCornerShape(50.dp))
                .background(
                  Brush.horizontalGradient(
                    colors = listOf(TurbineVioletDeep, TurbineViolet, IceCyan.copy(alpha = 0.85f)),
                  ),
                ),
            contentAlignment = Alignment.Center,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.Center,
            ) {
              Text(
                text = "Lancer Turbautom",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
              )
              Spacer(Modifier.width(8.dp))
              Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(20.dp),
              )
            }
          }
        }

        Text(
          text = "Développé par Joh Nah",
          style = MaterialTheme.typography.labelLarge,
          color = TextSecondary,
          letterSpacing = 0.6.sp,
          modifier = Modifier.alpha(creditAlpha.value).testTag("splash_developer_credit"),
        )
      }

      AnimatedVisibility(
        visible = betaNoticeEnabled && showBetaGate,
        enter =
          fadeIn(animationSpec = tween(220)) +
            scaleIn(
              initialScale = 0.94f,
              animationSpec =
                spring(
                  dampingRatio = Spring.DampingRatioNoBouncy,
                  stiffness = Spring.StiffnessMediumLow,
                ),
            ),
        exit = fadeOut(animationSpec = tween(180)),
        modifier = Modifier.fillMaxSize(),
      ) {
        BetaDisclaimerGateCard(
          onAcceptAndEnter = {
            showBetaGate = false
            onSplashFinished()
          },
          onDeclineAndExit = {
            onDeclineAndExit()
          },
        )
      }
    }
  }
}

@Composable
private fun BetaDisclaimerGateCard(
  onAcceptAndEnter: () -> Unit,
  onDeclineAndExit: () -> Unit,
) {
  val blockerInteraction = remember { MutableInteractionSource() }

  Box(
    modifier =
      Modifier.fillMaxSize()
        .background(CosmosBg.copy(alpha = 0.90f))
        .clickable(
          interactionSource = blockerInteraction,
          indication = null,
          onClick = {},
        )
        .padding(horizontal = 4.dp),
    contentAlignment = Alignment.Center,
  ) {
    Surface(
      color = CosmosSurface,
      shape = RoundedCornerShape(26.dp),
      border =
        BorderStroke(
          1.4.dp,
          Brush.linearGradient(colors = listOf(TurbineViolet, TurbineGold)),
        ),
      tonalElevation = 8.dp,
      modifier =
        Modifier.widthIn(max = 460.dp)
          .fillMaxWidth()
          .testTag("beta_disclaimer_dialog"),
    ) {
      Column(
        modifier =
          Modifier.fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Surface(
            color = TurbineGold.copy(alpha = 0.16f),
            shape = CircleShape,
            border = BorderStroke(1.dp, TurbineGold.copy(alpha = 0.55f)),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = stringResource(R.string.beta_badge_label),
                tint = TurbineGold,
                modifier = Modifier.size(16.dp),
              )
              Text(
                text = "${stringResource(R.string.beta_badge_label)} • v${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = TurbineGold,
                letterSpacing = 0.7.sp,
              )
            }
          }
        }

        Text(
          text = stringResource(R.string.beta_disclaimer_title),
          style = MaterialTheme.typography.headlineMedium,
          color = TextPrimary,
          fontWeight = FontWeight.Bold,
        )

        Text(
          text = stringResource(R.string.beta_disclaimer_body),
          style = MaterialTheme.typography.bodyLarge,
          color = TextPrimary.copy(alpha = 0.92f),
        )

        Surface(
          color = CosmosSurfaceElevated,
          shape = RoundedCornerShape(14.dp),
          border = BorderStroke(1.dp, CosmosBorder),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.BugReport,
              contentDescription = null,
              tint = TurbineViolet,
              modifier = Modifier.size(20.dp).padding(top = 1.dp),
            )
            Text(
              text = stringResource(R.string.beta_disclaimer_note),
              style = MaterialTheme.typography.bodyMedium,
              color = TextSecondary,
            )
          }
        }

        Column(
          modifier = Modifier.fillMaxWidth(),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Button(
            onClick = onAcceptAndEnter,
            colors =
              ButtonDefaults.buttonColors(
                containerColor = TurbineViolet,
                contentColor = Color.White,
              ),
            shape = RoundedCornerShape(14.dp),
            modifier =
              Modifier.fillMaxWidth()
                .height(52.dp)
                .minimumInteractiveComponentSize()
                .testTag("beta_accept_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.CheckCircle,
              contentDescription = null,
              modifier = Modifier.size(19.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
              text = stringResource(R.string.beta_accept_enter),
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
            )
          }

          OutlinedButton(
            onClick = onDeclineAndExit,
            border = BorderStroke(1.dp, CrimsonPulse.copy(alpha = 0.65f)),
            colors =
              ButtonDefaults.outlinedButtonColors(
                contentColor = CrimsonPulse,
              ),
            shape = RoundedCornerShape(14.dp),
            modifier =
              Modifier.fillMaxWidth()
                .height(50.dp)
                .minimumInteractiveComponentSize()
                .testTag("beta_decline_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.ExitToApp,
              contentDescription = null,
              modifier = Modifier.size(19.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
              text = stringResource(R.string.beta_decline_exit),
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
            )
          }
        }
      }
    }
  }
}
