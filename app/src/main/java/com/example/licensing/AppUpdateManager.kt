package com.example.licensing

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File

data class AppUpdateInfo(
  val enabled: Boolean = false,
  val latestVersionName: String = "",
  val latestVersionCode: Int = 0,
  val apkSizeText: String = "",
  val changelog: String = "",
  val downloadUrl: String = "",
  val forceUpdate: Boolean = true,
) {
  val hasValidDownloadUrl: Boolean
    get() = downloadUrl.trim().startsWith("https://", ignoreCase = true)

  fun isUpdateRequired(
    currentVersionCode: Int = BuildConfig.VERSION_CODE,
    currentVersionName: String = BuildConfig.VERSION_NAME,
  ): Boolean {
    if (!enabled) return false
    if (latestVersionCode > 0) {
      return currentVersionCode < latestVersionCode
    }
    if (latestVersionName.isNotBlank()) {
      return compareVersionNames(currentVersionName, latestVersionName) < 0
    }
    return false
  }

  companion object {
    fun compareVersionNames(current: String, target: String): Int {
      val a = extractNumericParts(current)
      val b = extractNumericParts(target)
      val maxLen = maxOf(a.size, b.size)
      for (i in 0 until maxLen) {
        val av = a.getOrElse(i) { 0 }
        val bv = b.getOrElse(i) { 0 }
        if (av != bv) return av.compareTo(bv)
      }
      return 0
    }

    private fun extractNumericParts(raw: String): List<Int> =
      raw.substringBefore('-')
        .split('.')
        .map { part -> part.filter(Char::isDigit).toIntOrNull() ?: 0 }
  }
}

sealed class UpdateDownloadState {
  data object Idle : UpdateDownloadState()
  data class Downloading(val progressPercent: Int, val downloadedLabel: String) : UpdateDownloadState()
  data class ReadyToInstall(val apkFile: File) : UpdateDownloadState()
  data class Error(val message: String) : UpdateDownloadState()
}

/**
 * Handles mandatory in-app update enforcement, secure HTTPS APK download via Android
 * [DownloadManager], live progress tracking, and [FileProvider] installation launch.
 */
object AppUpdateManager {

  private val _downloadState = MutableStateFlow<UpdateDownloadState>(UpdateDownloadState.Idle)
  val downloadState: StateFlow<UpdateDownloadState> = _downloadState.asStateFlow()

  @Volatile private var activeDownloadId: Long = -1L

  fun isInstallPermissionGranted(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
    } else {
      true
    }
  }

  fun openInstallPermissionSettings(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      try {
        val intent = Intent(
          Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
          Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
      } catch (_: Exception) {
        // Device Settings activity unavailable.
      }
    }
  }

  fun openBrowserFallback(context: Context, rawUrl: String): Boolean {
    val clean = rawUrl.trim()
    if (!clean.startsWith("https://", ignoreCase = true)) return false
    return runCatching {
      val intent = Intent(Intent.ACTION_VIEW, Uri.parse(clean))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      context.startActivity(intent)
      true
    }.getOrDefault(false)
  }

  suspend fun startDownloadAndTrack(context: Context, updateInfo: AppUpdateInfo) {
    val url = updateInfo.downloadUrl.trim()
    if (!url.startsWith("https://", ignoreCase = true)) {
      _downloadState.value = UpdateDownloadState.Error("Lien de téléchargement invalide (HTTPS requis).")
      return
    }
    val ctx = context.applicationContext
    val safeVersion = updateInfo.latestVersionName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "latest" }
    val fileName = "PR-Turbo-$safeVersion.apk"

    val downloadDir = ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
    if (downloadDir == null) {
      _downloadState.value = UpdateDownloadState.Error(
        "Stockage externe indisponible. Utilise le bouton navigateur ci-dessous.",
      )
      return
    }
    if (!downloadDir.exists()) downloadDir.mkdirs()
    val destFile = File(downloadDir, fileName)
    if (destFile.exists()) {
      try {
        destFile.delete()
      } catch (_: Exception) {
        // Ignore stale file delete failures; DownloadManager will overwrite or fail cleanly.
      }
    }

    val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
    if (dm == null) {
      _downloadState.value = UpdateDownloadState.Error("Gestionnaire de téléchargement indisponible.")
      return
    }

    val request = runCatching {
      DownloadManager.Request(Uri.parse(url)).apply {
        setTitle("Mise à jour PR-Turbo $safeVersion")
        setDescription("Téléchargement de la nouvelle version…")
        setMimeType("application/vnd.android.package-archive")
        setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
        setAllowedOverMetered(true)
        setAllowedOverRoaming(true)
        setDestinationInExternalFilesDir(ctx, Environment.DIRECTORY_DOWNLOADS, fileName)
      }
    }.getOrElse { err ->
      _downloadState.value = UpdateDownloadState.Error("URL de mise à jour refusée : ${err.message ?: "invalide"}")
      return
    }

    _downloadState.value = UpdateDownloadState.Downloading(0, "Démarrage…")

    val downloadId = runCatching { dm.enqueue(request) }.getOrElse { err ->
      _downloadState.value = UpdateDownloadState.Error("Impossible de lancer le téléchargement : ${err.message ?: "erreur"}")
      return
    }
    activeDownloadId = downloadId

    withContext(Dispatchers.IO) {
      var finished = false
      var missingCount = 0
      while (!finished && activeDownloadId == downloadId) {
        val query = DownloadManager.Query().setFilterById(downloadId)
        var cursor: Cursor? = null
        try {
          cursor = dm.query(query)
          if (cursor != null && cursor.moveToFirst()) {
            missingCount = 0
            val statusIdx = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
            val bytesIdx = cursor.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
            val totalIdx = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
            val status = if (statusIdx >= 0) cursor.getInt(statusIdx) else DownloadManager.STATUS_PENDING
            val downloaded = if (bytesIdx >= 0) cursor.getLong(bytesIdx).coerceAtLeast(0L) else 0L
            val total = if (totalIdx >= 0) cursor.getLong(totalIdx) else -1L
            when (status) {
              DownloadManager.STATUS_SUCCESSFUL -> {
                finished = true
                if (destFile.exists() && destFile.length() > 10_000L) {
                  _downloadState.value = UpdateDownloadState.ReadyToInstall(destFile)
                  if (isInstallPermissionGranted(ctx)) {
                    withContext(Dispatchers.Main) {
                      launchApkInstaller(ctx, destFile)
                    }
                  }
                } else {
                  _downloadState.value = UpdateDownloadState.Error("Fichier APK incomplet. Réessaie ou utilise le lien navigateur.")
                }
              }
              DownloadManager.STATUS_FAILED -> {
                finished = true
                val reasonIdx = cursor.getColumnIndex(DownloadManager.COLUMN_REASON)
                val reason = if (reasonIdx >= 0) cursor.getInt(reasonIdx) else -1
                _downloadState.value = UpdateDownloadState.Error("Téléchargement échoué (code $reason). Vérifie le lien ou réessaie.")
              }
              DownloadManager.STATUS_RUNNING, DownloadManager.STATUS_PENDING, DownloadManager.STATUS_PAUSED -> {
                val pct = if (total > 0L) ((downloaded * 100L) / total).toInt().coerceIn(0, 99) else 0
                val label = if (total > 0L) {
                  "${formatMb(downloaded)} / ${formatMb(total)}"
                } else {
                  formatMb(downloaded)
                }
                _downloadState.update { UpdateDownloadState.Downloading(pct, label) }
              }
            }
          } else {
            missingCount += 1
            if (missingCount >= 4) {
              finished = true
              _downloadState.value = UpdateDownloadState.Error("Téléchargement annulé ou introuvable.")
            }
          }
        } catch (_: Exception) {
          finished = true
          _downloadState.value = UpdateDownloadState.Error("Suivi du téléchargement interrompu.")
        } finally {
          cursor?.close()
        }
        if (!finished) delay(500L)
      }
    }
  }

  fun launchApkInstaller(context: Context, apkFile: File): Boolean {
    if (!apkFile.exists()) {
      _downloadState.value = UpdateDownloadState.Error("APK introuvable. Relance le téléchargement.")
      return false
    }
    if (!isInstallPermissionGranted(context)) {
      openInstallPermissionSettings(context)
      return false
    }
    return runCatching {
      val authority = "${context.packageName}.fileprovider"
      val uri = FileProvider.getUriForFile(context, authority, apkFile)
      val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/vnd.android.package-archive")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
      context.startActivity(intent)
      true
    }.onFailure { err ->
      _downloadState.value = UpdateDownloadState.Error("Installation impossible : ${err.message ?: "erreur"}")
    }.getOrDefault(false)
  }

  fun resetState() {
    activeDownloadId = -1L
    _downloadState.value = UpdateDownloadState.Idle
  }

  private fun formatMb(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return String.format("%.1f Mo", mb)
  }
}
