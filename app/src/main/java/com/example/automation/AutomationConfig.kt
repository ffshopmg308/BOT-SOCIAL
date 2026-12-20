package com.example.automation

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.TextUtils
import com.example.BuildConfig
import com.example.MainActivity

object AutomationConfig {
  val IS_BETA_RELEASE: Boolean = BuildConfig.BETA_DISCLAIMER_ENABLED
  val BETA_BUILD_TAG: String = BuildConfig.BETA_BUILD_TAG

  fun appDisplayTitle(): String =
    if (BETA_BUILD_TAG.isNotBlank()) "PR-Turbo 0.0.1-$BETA_BUILD_TAG" else "PR-Turbo 0.0.1"

  fun isOverlayPermissionSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
    sdkInt >= Build.VERSION_CODES.O

  fun androidCompatibilitySummary(
    sdkInt: Int = Build.VERSION.SDK_INT,
    release: String? = Build.VERSION.RELEASE,
  ): String {
    val safeRelease = release?.takeIf { it.isNotBlank() } ?: "?"
    return "Android $safeRelease (API $sdkInt) • Navigateur DOM + Pont IG Lite"
  }

  /**
   * Resolves Instagram Lite first (lighter & faster), falling back to full Instagram if absent.
   */
  fun findInstagramPackage(context: Context, preferLite: Boolean = true): String? {
    val pm = context.packageManager
    val ordered =
      if (preferLite) listOf(InstagramLiteEngine.IG_LITE_PACKAGE, InstagramLiteEngine.IG_ANDROID_PACKAGE)
      else listOf(InstagramLiteEngine.IG_ANDROID_PACKAGE, InstagramLiteEngine.IG_LITE_PACKAGE)
    for (pkg in ordered) {
      if (runCatching { pm.getPackageInfo(pkg, 0) }.getOrNull() != null) {
        return pkg
      }
      if (runCatching { pm.getLaunchIntentForPackage(pkg) }.getOrNull() != null) {
        return pkg
      }
    }
    return null
  }

  fun isPackageInstalled(context: Context, pkg: String): Boolean {
    val pm = context.packageManager
    return runCatching { pm.getPackageInfo(pkg, if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) 0 else PackageManager.GET_ACTIVITIES) }.getOrNull() != null ||
      runCatching { pm.getLaunchIntentForPackage(pkg) }.getOrNull() != null
  }

  fun launchInstagramUrl(
    context: Context,
    rawUrl: String,
    preferLite: Boolean = true,
  ): Pair<Boolean, String> {
    val resolvedUrl =
      if (rawUrl.lowercase().startsWith("intent://")) {
        BrowserTaskEngine.extractInstagramUrlFromIntentUri(rawUrl)
          ?: return false to "Lien intent:// non-Instagram ignoré"
      } else if (BrowserTaskEngine.isInstagramUrl(rawUrl)) {
        rawUrl
      } else {
        return false to "Lien externe non-Instagram bloqué"
      }

    val targetPkg = findInstagramPackage(context, preferLite)
      ?: return false to "Instagram Lite ni Instagram n'est installé"

    val uri = runCatching { Uri.parse(resolvedUrl) }.getOrNull()
      ?: return false to "URL Instagram invalide"

    val viewIntent = Intent(Intent.ACTION_VIEW, uri).apply {
      setPackage(targetPkg)
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }

    val launched = runCatching {
      context.startActivity(viewIntent)
      true
    }.getOrDefault(false)

    if (launched) return true to targetPkg

    // Fallback: launch package home only if VIEW intent was rejected by OEM ROM
    val fallback = runCatching { context.packageManager.getLaunchIntentForPackage(targetPkg) }.getOrNull()
      ?.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP) }
      ?: return false to "Impossible de lancer $targetPkg"

    return if (runCatching { context.startActivity(fallback); true }.getOrDefault(false)) {
      true to "$targetPkg (fallback)"
    } else {
      false to "Échec ouverture $targetPkg"
    }
  }

  fun bringPrTurboToFront(context: Context): Boolean {
    val intent = Intent(context, MainActivity::class.java).apply {
      addFlags(
        Intent.FLAG_ACTIVITY_NEW_TASK or
          Intent.FLAG_ACTIVITY_SINGLE_TOP or
          Intent.FLAG_ACTIVITY_REORDER_TO_FRONT,
      )
    }
    return runCatching {
      context.startActivity(intent)
      true
    }.getOrDefault(false)
  }

  fun isAccessibilityServiceEnabledInSettings(
    context: Context,
    serviceClass: Class<*>,
  ): Boolean {
    val expectedComponent = ComponentName(context, serviceClass).flattenToString()
    val enabledServices =
      runCatching {
        Settings.Secure.getString(
          context.contentResolver,
          Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        )
      }.getOrNull() ?: return false

    val splitter = TextUtils.SimpleStringSplitter(':')
    splitter.setString(enabledServices)
    while (splitter.hasNext()) {
      if (splitter.next().equals(expectedComponent, ignoreCase = true)) {
        return true
      }
    }
    return false
  }
}
