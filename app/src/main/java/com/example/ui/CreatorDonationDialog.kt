package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import com.example.ui.theme.AFreeBorder
import com.example.ui.theme.AFreeGreen
import com.example.ui.theme.AFreeGreenSoft
import com.example.ui.theme.AFreeOrange
import com.example.ui.theme.AFreeOrangeDark
import com.example.ui.theme.AFreeOrangeSoft
import com.example.ui.theme.AFreeSurface
import com.example.ui.theme.AFreeSurfaceMuted
import com.example.ui.theme.AFreeTextPrimary
import com.example.ui.theme.AFreeTextSecondary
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

  LaunchedEffect(copied) {
    if (copied) {
      delay(2_400L)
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
      Surface(
        shape = RoundedCornerShape(24.dp),
        color = AFreeSurface,
        border = BorderStroke(1.2.dp, AFreeBorder),
        shadowElevation = 10.dp,
        modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth().testTag("creator_donation_dialog"),
      ) {
        Box(modifier = Modifier.fillMaxWidth().padding(22.dp)) {
          IconButton(
            onClick = onDismiss,
            modifier = Modifier.align(Alignment.TopEnd).minimumInteractiveComponentSize().testTag("donation_close_icon_button"),
          ) {
            Icon(Icons.Rounded.Close, contentDescription = "Fermer", tint = AFreeTextSecondary)
          }

          Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
          ) {
            Box(
              modifier = Modifier.size(60.dp).clip(CircleShape).background(AFreeOrangeSoft),
              contentAlignment = Alignment.Center,
            ) {
              Icon(Icons.Rounded.Favorite, contentDescription = null, tint = AFreeOrange, modifier = Modifier.size(30.dp))
            }

            Text(
              text = stringResource(R.string.donation_dialog_title),
              style = MaterialTheme.typography.headlineSmall,
              fontWeight = FontWeight.Bold,
              color = AFreeTextPrimary,
              textAlign = TextAlign.Center,
            )

            Text(
              text = stringResource(R.string.donation_dialog_subtitle),
              style = MaterialTheme.typography.bodyMedium,
              color = AFreeTextSecondary,
              textAlign = TextAlign.Center,
            )

            Surface(
              shape = RoundedCornerShape(16.dp),
              color = if (copied) AFreeGreenSoft else AFreeSurfaceMuted,
              border = BorderStroke(1.dp, if (copied) AFreeGreen else AFreeBorder),
              modifier =
                Modifier.fillMaxWidth()
                  .clip(RoundedCornerShape(16.dp))
                  .clickable { if (onCopyNumber(CREATOR_DONATION_NUMBER)) copied = true }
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
                  Icon(Icons.Rounded.PhoneAndroid, contentDescription = null, tint = AFreeOrange, modifier = Modifier.size(22.dp))
                  Column {
                    Text("Numéro Mobile Money", style = MaterialTheme.typography.labelSmall, color = AFreeTextSecondary)
                    Text(
                      text = CREATOR_DONATION_NUMBER,
                      style = MaterialTheme.typography.titleLarge,
                      fontWeight = FontWeight.ExtraBold,
                      letterSpacing = 1.2.sp,
                      color = AFreeTextPrimary,
                    )
                  }
                }
                Icon(
                  imageVector = if (copied) Icons.Rounded.CheckCircle else Icons.Rounded.ContentCopy,
                  contentDescription = "Copier",
                  tint = if (copied) AFreeGreen else AFreeOrangeDark,
                  modifier = Modifier.size(20.dp),
                )
              }
            }

            Surface(
              shape = RoundedCornerShape(14.dp),
              color = AFreeSurfaceMuted,
              border = BorderStroke(1.dp, AFreeBorder),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                Icon(Icons.Rounded.Person, contentDescription = null, tint = AFreeOrangeDark, modifier = Modifier.size(20.dp))
                Column {
                  Text("Nom inscrit au numéro", style = MaterialTheme.typography.labelSmall, color = AFreeTextSecondary)
                  Text(
                    text = CREATOR_DONATION_NAME,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = AFreeTextPrimary,
                  )
                }
              }
            }

            Button(
              onClick = { if (onCopyNumber(CREATOR_DONATION_NUMBER)) copied = true },
              colors = ButtonDefaults.buttonColors(
                containerColor = if (copied) AFreeGreen else AFreeOrange,
                contentColor = Color.White,
              ),
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.fillMaxWidth().height(50.dp).minimumInteractiveComponentSize().testTag("copy_donation_number_button"),
            ) {
              Icon(
                imageVector = if (copied) Icons.Rounded.CheckCircle else Icons.Rounded.ContentCopy,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(Modifier.width(8.dp))
              Text(if (copied) "Numéro copié ✓" else "Copier $CREATOR_DONATION_NUMBER", fontWeight = FontWeight.Bold)
            }

            OutlinedButton(
              onClick = onDismiss,
              border = BorderStroke(1.dp, AFreeBorder),
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.fillMaxWidth().height(48.dp).minimumInteractiveComponentSize().testTag("donation_dismiss_button"),
            ) {
              Text("Plus tard", color = AFreeTextSecondary, fontWeight = FontWeight.SemiBold)
            }
          }
        }
      }
    }
  }
}
