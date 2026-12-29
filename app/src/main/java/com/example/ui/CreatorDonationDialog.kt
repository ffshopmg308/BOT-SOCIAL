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
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Public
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.ui.theme.PrBorder
import com.example.ui.theme.PrCyan
import com.example.ui.theme.PrCyanDark
import com.example.ui.theme.PrCyanSoft
import com.example.ui.theme.PrEmerald
import com.example.ui.theme.PrEmeraldSoft
import com.example.ui.theme.PrSurface
import com.example.ui.theme.PrSurfaceMuted
import com.example.ui.theme.PrTextPrimary
import com.example.ui.theme.PrTextSecondary
import kotlinx.coroutines.delay

const val CREATOR_FACEBOOK_PAGE_URL = "https://www.facebook.com/profile.php?id=61597414743945"

@Composable
fun CreatorDonationDialog(
  visible: Boolean,
  onOpenFacebookPage: (String) -> Unit,
  onCopyLink: (String) -> Boolean,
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
        color = PrSurface,
        border = BorderStroke(1.2.dp, PrBorder),
        shadowElevation = 10.dp,
        modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth().testTag("creator_donation_dialog"),
      ) {
        Box(modifier = Modifier.fillMaxWidth().padding(22.dp)) {
          IconButton(
            onClick = onDismiss,
            modifier = Modifier.align(Alignment.TopEnd).minimumInteractiveComponentSize().testTag("donation_close_icon_button"),
          ) {
            Icon(Icons.Rounded.Close, contentDescription = "Fermer", tint = PrTextSecondary)
          }

          Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
          ) {
            Box(
              modifier = Modifier.size(60.dp).clip(CircleShape).background(PrCyanSoft),
              contentAlignment = Alignment.Center,
            ) {
              Icon(Icons.Rounded.Favorite, contentDescription = null, tint = PrCyan, modifier = Modifier.size(30.dp))
            }

            Text(
              text = stringResource(R.string.donation_dialog_title),
              style = MaterialTheme.typography.headlineSmall,
              fontWeight = FontWeight.Bold,
              color = PrTextPrimary,
              textAlign = TextAlign.Center,
            )

            Text(
              text = stringResource(R.string.donation_dialog_subtitle),
              style = MaterialTheme.typography.bodyMedium,
              color = PrTextSecondary,
              textAlign = TextAlign.Center,
            )

            Surface(
              shape = RoundedCornerShape(16.dp),
              color = if (copied) PrEmeraldSoft else PrSurfaceMuted,
              border = BorderStroke(1.dp, if (copied) PrEmerald else PrBorder),
              modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .clickable { onOpenFacebookPage(CREATOR_FACEBOOK_PAGE_URL) }
                .testTag("creator_facebook_card"),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(12.dp),
                  modifier = Modifier.weight(1f),
                ) {
                  Icon(Icons.Rounded.Public, contentDescription = null, tint = PrCyanDark, modifier = Modifier.size(22.dp))
                  Column {
                    Text(
                      text = "Page Facebook du créateur (Dons & soutien)",
                      style = MaterialTheme.typography.labelSmall,
                      fontWeight = FontWeight.Bold,
                      color = PrTextSecondary,
                    )
                    Text(
                      text = CREATOR_FACEBOOK_PAGE_URL,
                      style = MaterialTheme.typography.bodySmall,
                      fontWeight = FontWeight.SemiBold,
                      color = PrTextPrimary,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                }
                IconButton(
                  onClick = { if (onCopyLink(CREATOR_FACEBOOK_PAGE_URL)) copied = true },
                  modifier = Modifier.minimumInteractiveComponentSize().testTag("copy_creator_facebook_link_icon"),
                ) {
                  Icon(
                    imageVector = if (copied) Icons.Rounded.CheckCircle else Icons.Rounded.ContentCopy,
                    contentDescription = "Copier le lien Facebook",
                    tint = if (copied) PrEmerald else PrCyanDark,
                    modifier = Modifier.size(20.dp),
                  )
                }
              }
            }

            Button(
              onClick = { onOpenFacebookPage(CREATOR_FACEBOOK_PAGE_URL) },
              colors = ButtonDefaults.buttonColors(
                containerColor = Color(0xFF1877F2),
                contentColor = Color.White,
              ),
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.fillMaxWidth().height(50.dp).minimumInteractiveComponentSize().testTag("open_creator_facebook_button"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(Modifier.width(8.dp))
              Text(stringResource(R.string.support_creator_button), fontWeight = FontWeight.Bold)
            }

            OutlinedButton(
              onClick = onDismiss,
              border = BorderStroke(1.dp, PrBorder),
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.fillMaxWidth().height(48.dp).minimumInteractiveComponentSize().testTag("donation_dismiss_button"),
            ) {
              Text("Plus tard", color = PrTextSecondary, fontWeight = FontWeight.SemiBold)
            }
          }
        }
      }
    }
  }
}
