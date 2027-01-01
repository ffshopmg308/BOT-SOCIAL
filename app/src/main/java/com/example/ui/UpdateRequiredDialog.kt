package com.example.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.licensing.AppUpdateInfo
import com.example.licensing.AppUpdateManager
import com.example.licensing.UpdateDownloadState
import com.example.ui.theme.LocalPrTurboTheme
import kotlinx.coroutines.launch

/**
 * Full-screen mandatory update gate blocking both bot automation and app entry until
 * the required version is installed.
 */
@Composable
fun MandatoryUpdateScreen(
  updateInfo: AppUpdateInfo,
  onRecheckStatus: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val palette = LocalPrTurboTheme.current
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val dlState by AppUpdateManager.downloadState.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current
  var canInstall by remember(context) { mutableStateOf(AppUpdateManager.isInstallPermissionGranted(context)) }

  DisposableEffect(lifecycleOwner, context) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        canInstall = AppUpdateManager.isInstallPermissionGranted(context)
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  Box(
    modifier = modifier
      .fillMaxSize()
      .background(palette.bg)
      .safeDrawingPadding()
      .padding(horizontal = 20.dp, vertical = 16.dp),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      modifier = Modifier
        .widthIn(max = 460.dp)
        .fillMaxWidth()
        .verticalScroll(rememberScrollState()),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      // Status indicator pill at top
      Surface(
        shape = RoundedCornerShape(999.dp),
        color = palette.dangerSoft,
        border = BorderStroke(1.dp, palette.danger.copy(alpha = 0.45f)),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Box(
            modifier = Modifier
              .size(10.dp)
              .clip(CircleShape)
              .background(palette.danger),
          )
          Text(
            text = "MISE À JOUR OBLIGATOIRE",
            color = palette.danger,
            fontSize = 11.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.8.sp,
          )
        }
      }

      Surface(
        shape = CircleShape,
        color = palette.surfaceHigh,
        border = BorderStroke(2.dp, palette.danger),
        modifier = Modifier.size(72.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = Icons.Rounded.SystemUpdate,
            contentDescription = "Mise à jour disponible",
            tint = palette.danger,
            modifier = Modifier.size(36.dp),
          )
        }
      }

      Text(
        text = "Nouvelle version disponible",
        color = palette.textPrimary,
        fontSize = 23.sp,
        fontWeight = FontWeight.ExtraBold,
        textAlign = TextAlign.Center,
      )

      Text(
        text = "Le bot est arrêté par sécurité jusqu'à l'installation de la dernière mise à jour.",
        color = palette.textSecondary,
        fontSize = 13.5.sp,
        textAlign = TextAlign.Center,
      )

      Surface(
        shape = RoundedCornerShape(18.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.border),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.padding(18.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Text("Version actuelle", color = palette.textMuted, fontSize = 11.sp)
              Text(
                text = "v${BuildConfig.VERSION_NAME}",
                color = palette.textSecondary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
              )
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Text("Nouvelle version", color = palette.textMuted, fontSize = 11.sp)
              Text(
                text = "v${updateInfo.latestVersionName.ifBlank { updateInfo.latestVersionCode.toString() }}",
                color = palette.primary,
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold,
              )
            }
          }

          if (updateInfo.apkSizeText.isNotBlank()) {
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = palette.surfaceHigh,
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text("Taille de l'APK", color = palette.textMuted, fontSize = 12.sp)
                Text(
                  text = updateInfo.apkSizeText,
                  color = palette.textPrimary,
                  fontSize = 12.sp,
                  fontWeight = FontWeight.Bold,
                )
              }
            }
          }

          if (updateInfo.changelog.isNotBlank()) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Text(
                text = "Nouveautés",
                color = palette.textPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
              )
              Text(
                text = updateInfo.changelog,
                color = palette.textSecondary,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
              )
            }
          }

          if (!canInstall) {
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = palette.amberSoft,
              border = BorderStroke(1.dp, palette.amber.copy(alpha = 0.45f)),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Security,
                  contentDescription = null,
                  tint = palette.amber,
                  modifier = Modifier.size(20.dp),
                )
                Text(
                  text = "Autorise l'installation depuis cette source pour installer l'APK directement.",
                  color = palette.textPrimary,
                  fontSize = 12.sp,
                  modifier = Modifier.weight(1f),
                )
              }
            }
          }

          when (val s = dlState) {
            is UpdateDownloadState.Downloading -> {
              Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                LinearProgressIndicator(
                  progress = { (s.progressPercent / 100f).coerceIn(0f, 1f) },
                  modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(99.dp)),
                  color = palette.primary,
                  trackColor = palette.surfaceHigh,
                )
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Text("Téléchargement…", color = palette.textSecondary, fontSize = 12.sp)
                  Text(
                    "${s.progressPercent}% (${s.downloadedLabel})",
                    color = palette.primary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                  )
                }
              }
            }
            is UpdateDownloadState.ReadyToInstall -> {
              Button(
                onClick = { AppUpdateManager.launchApkInstaller(context, s.apkFile) },
                colors = ButtonDefaults.buttonColors(
                  containerColor = palette.secondary,
                  contentColor = palette.onPrimary,
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                  .fillMaxWidth()
                  .height(50.dp)
                  .testTag("update_install_apk_button"),
              ) {
                Icon(Icons.Rounded.InstallMobile, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Installer la mise à jour", fontWeight = FontWeight.ExtraBold)
              }
            }
            is UpdateDownloadState.Error -> {
              Text(
                text = s.message,
                color = palette.danger,
                fontSize = 12.sp,
              )
            }
            UpdateDownloadState.Idle -> Unit
          }

          if (dlState !is UpdateDownloadState.Downloading && dlState !is UpdateDownloadState.ReadyToInstall) {
            Button(
              onClick = {
                scope.launch {
                  AppUpdateManager.startDownloadAndTrack(context, updateInfo)
                }
              },
              enabled = updateInfo.hasValidDownloadUrl,
              colors = ButtonDefaults.buttonColors(
                containerColor = palette.primary,
                contentColor = palette.onPrimary,
              ),
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("update_download_apk_button"),
            ) {
              Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(20.dp))
              Spacer(Modifier.width(8.dp))
              Text(
                text = if (updateInfo.hasValidDownloadUrl) "Télécharger et installer" else "Lien en attente",
                fontWeight = FontWeight.ExtraBold,
              )
            }
          }

          if (!canInstall) {
            OutlinedButton(
              onClick = { AppUpdateManager.openInstallPermissionSettings(context) },
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("update_permission_button"),
            ) {
              Text("Autoriser les installations", color = palette.textPrimary, fontWeight = FontWeight.SemiBold)
            }
          }

          if (updateInfo.hasValidDownloadUrl) {
            OutlinedButton(
              onClick = { AppUpdateManager.openBrowserFallback(context, updateInfo.downloadUrl) },
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("update_open_browser_button"),
            ) {
              Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(8.dp))
              Text("Télécharger via le navigateur", color = palette.textSecondary, fontWeight = FontWeight.SemiBold)
            }
          }

          OutlinedButton(
            onClick = onRecheckStatus,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("update_recheck_button"),
          ) {
            Icon(Icons.Rounded.Refresh, contentDescription = null, tint = palette.primary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Revérifier", color = palette.primary, fontWeight = FontWeight.SemiBold)
          }
        }
      }
    }
  }
}
