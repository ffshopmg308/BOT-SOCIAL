package com.example.ui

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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.ui.theme.ElectricOrange
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.SlateSurfaceElevated
import com.example.ui.theme.TelemetryGreen
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarmAmber
import kotlinx.coroutines.delay

const val CREATOR_DONATION_NUMBER = "0345132836"
const val CREATOR_DONATION_NAME = "ANDRIATAHINARIVELO"

@Composable
fun CreatorDonationDialog(
  visible: Boolean,
  onCopyNumber: (String) -> Boolean,
  onDismiss: () -> Unit,
) {
  if (!visible) return

  var copied by remember { mutableStateOf(false) }
  var cardVisible by remember { mutableStateOf(false) }
  val badgeScale = remember { Animatable(0.6f) }

  val pulseTransition = rememberInfiniteTransition(label = "donation_pulse")
  val heartScale by
    pulseTransition.animateFloat(
      initialValue = 0.94f,
      targetValue = 1.12f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(900, easing = FastOutSlowInEasing),
          repeatMode = RepeatMode.Reverse,
        ),
      label = "heart_scale",
    )
  val glowAlpha by
    pulseTransition.animateFloat(
      initialValue = 0.14f,
      targetValue = 0.30f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(1400, easing = FastOutSlowInEasing),
          repeatMode = RepeatMode.Reverse,
        ),
      label = "glow_alpha",
    )

  LaunchedEffect(Unit) {
    cardVisible = true
    badgeScale.animateTo(
      1f,
      animationSpec =
        spring(
          dampingRatio = Spring.DampingRatioMediumBouncy,
          stiffness = Spring.StiffnessLow,
        ),
    )
  }

  LaunchedEffect(copied) {
    if (copied) {
      delay(2_600L)
      copied = false
    }
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Box(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
      contentAlignment = Alignment.Center,
    ) {
      AnimatedVisibility(
        visible = cardVisible,
        enter =
          fadeIn(tween(240)) +
            scaleIn(
              initialScale = 0.86f,
              animationSpec =
                spring(
                  dampingRatio = Spring.DampingRatioMediumBouncy,
                  stiffness = Spring.StiffnessMediumLow,
                ),
            ),
        exit = fadeOut(tween(180)),
      ) {
        Surface(
          shape = RoundedCornerShape(26.dp),
          color = SlateSurface,
          border =
            BorderStroke(
              1.4.dp,
              Brush.linearGradient(
                colors = listOf(ElectricOrange, WarmAmber, ElectricOrange.copy(alpha = 0.6f)),
              ),
            ),
          tonalElevation = 12.dp,
          modifier =
            Modifier.widthIn(max = 440.dp)
              .fillMaxWidth()
              .testTag("creator_donation_dialog"),
        ) {
          Box(
            modifier =
              Modifier.fillMaxWidth()
                .drawBehind {
                  drawCircle(
                    brush =
                      Brush.radialGradient(
                        colors = listOf(ElectricOrange.copy(alpha = glowAlpha), Color.Transparent),
                        center = Offset(size.width * 0.5f, size.height * 0.14f),
                        radius = size.width * 0.68f,
                      ),
                  )
                }
                .padding(22.dp),
          ) {
            IconButton(
              onClick = onDismiss,
              modifier =
                Modifier.align(Alignment.TopEnd)
                  .minimumInteractiveComponentSize()
                  .testTag("donation_close_icon_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Fermer",
                tint = TextSecondary,
              )
            }

            Column(
              modifier = Modifier.fillMaxWidth(),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
              Box(
                modifier =
                  Modifier.size(68.dp)
                    .scale(badgeScale.value)
                    .clip(CircleShape)
                    .background(
                      Brush.linearGradient(
                        colors = listOf(ElectricOrange.copy(alpha = 0.28f), WarmAmber.copy(alpha = 0.22f)),
                      ),
                    )
                    .border(1.5.dp, ElectricOrange.copy(alpha = 0.65f), CircleShape),
                contentAlignment = Alignment.Center,
              ) {
                Icon(
                  imageVector = Icons.Rounded.Favorite,
                  contentDescription = null,
                  tint = ElectricOrange,
                  modifier = Modifier.size(34.dp).scale(heartScale),
                )
              }

              Text(
                text = stringResource(R.string.donation_dialog_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag("donation_dialog_title"),
              )

              Text(
                text = stringResource(R.string.donation_dialog_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                textAlign = TextAlign.Center,
              )

              // Copyable phone number card
              Surface(
                shape = RoundedCornerShape(16.dp),
                color = SlateSurfaceElevated,
                border =
                  BorderStroke(
                    1.dp,
                    if (copied) TelemetryGreen.copy(alpha = 0.7f) else ElectricOrange.copy(alpha = 0.45f),
                  ),
                modifier =
                  Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable {
                      if (onCopyNumber(CREATOR_DONATION_NUMBER)) {
                        copied = true
                      }
                    }
                    .testTag("donation_number_card"),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f),
                  ) {
                    Box(
                      modifier =
                        Modifier.size(38.dp)
                          .clip(RoundedCornerShape(10.dp))
                          .background(ElectricOrange.copy(alpha = 0.16f)),
                      contentAlignment = Alignment.Center,
                    ) {
                      Icon(
                        imageVector = Icons.Rounded.PhoneAndroid,
                        contentDescription = null,
                        tint = ElectricOrange,
                        modifier = Modifier.size(20.dp),
                      )
                    }
                    Column {
                      Text(
                        text = "Numéro Mobile Money",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                      )
                      Text(
                        text = CREATOR_DONATION_NUMBER,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.4.sp,
                        color = TextPrimary,
                        modifier = Modifier.testTag("donation_phone_number"),
                      )
                    }
                  }

                  Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (copied) TelemetryGreen.copy(alpha = 0.18f) else ObsidianBg,
                    border =
                      BorderStroke(
                        1.dp,
                        if (copied) TelemetryGreen.copy(alpha = 0.6f) else SlateBorder,
                      ),
                  ) {
                    Row(
                      modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                      Icon(
                        imageVector = if (copied) Icons.Rounded.CheckCircle else Icons.Rounded.ContentCopy,
                        contentDescription = "Copier le numéro",
                        tint = if (copied) TelemetryGreen else WarmAmber,
                        modifier = Modifier.size(16.dp),
                      )
                      Text(
                        text = if (copied) "Copié ✓" else "Copier",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (copied) TelemetryGreen else WarmAmber,
                      )
                    }
                  }
                }
              }

              // Registered holder name
              Surface(
                shape = RoundedCornerShape(14.dp),
                color = SlateSurfaceElevated.copy(alpha = 0.8f),
                border = BorderStroke(1.dp, SlateBorder),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                  Box(
                    modifier =
                      Modifier.size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(WarmAmber.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                  ) {
                    Icon(
                      imageVector = Icons.Rounded.Person,
                      contentDescription = null,
                      tint = WarmAmber,
                      modifier = Modifier.size(20.dp),
                    )
                  }
                  Column {
                    Text(
                      text = "Nom inscrit au numéro",
                      style = MaterialTheme.typography.labelSmall,
                      color = TextSecondary,
                    )
                    Text(
                      text = CREATOR_DONATION_NAME,
                      style = MaterialTheme.typography.titleMedium,
                      fontWeight = FontWeight.Bold,
                      letterSpacing = 0.6.sp,
                      color = WarmAmber,
                      modifier = Modifier.testTag("donation_holder_name"),
                    )
                  }
                }
              }

              Button(
                onClick = {
                  if (onCopyNumber(CREATOR_DONATION_NUMBER)) {
                    copied = true
                  }
                },
                colors =
                  ButtonDefaults.buttonColors(
                    containerColor = if (copied) TelemetryGreen else ElectricOrange,
                    contentColor = if (copied) ObsidianBg else Color.White,
                  ),
                shape = RoundedCornerShape(14.dp),
                modifier =
                  Modifier.fillMaxWidth()
                    .height(50.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("copy_donation_number_button"),
              ) {
                Icon(
                  imageVector = if (copied) Icons.Rounded.CheckCircle else Icons.Rounded.ContentCopy,
                  contentDescription = null,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                  text =
                    if (copied) "Numéro copié ($CREATOR_DONATION_NUMBER) ✓"
                    else "Copier le numéro $CREATOR_DONATION_NUMBER",
                  fontWeight = FontWeight.Bold,
                )
              }

              OutlinedButton(
                onClick = onDismiss,
                border = BorderStroke(1.dp, SlateBorder),
                shape = RoundedCornerShape(14.dp),
                modifier =
                  Modifier.fillMaxWidth()
                    .height(48.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("donation_dismiss_button"),
              ) {
                Text("Plus tard", color = TextSecondary, fontWeight = FontWeight.SemiBold)
              }
            }
          }
        }
      }
    }
  }
}
