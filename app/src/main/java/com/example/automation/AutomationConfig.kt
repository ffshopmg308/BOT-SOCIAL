package com.example.automation

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.example.BuildConfig

object AutomationConfig {
  val IS_BETA_RELEASE: Boolean = BuildConfig.BETA_DISCLAIMER_ENABLED
  val BETA_BUILD_TAG: String = BuildConfig.BETA_BUILD_TAG

  fun appDisplayTitle(): String =
    if (BETA_BUILD_TAG.isNotBlank()) "A-Easy-Bot $BETA_BUILD_TAG" else "A-Easy-Bot"

  const val AFREE_DEFAULT_PACKAGE = "com.arround.afree"
  const val AFREE_DISPLAY_NAME = "AFree"

  fun isAndroid71OrHigher(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
    sdkInt >= Build.VERSION_CODES.N_MR1

  fun isScreenshotSupportedOnDevice(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
    sdkInt >= Build.VERSION_CODES.R

  fun isOcrSupportedOnDevice(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
    sdkInt >= Build.VERSION_CODES.R

  fun isOverlayPermissionSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
    sdkInt >= Build.VERSION_CODES.O

  fun androidCompatibilitySummary(
    sdkInt: Int = Build.VERSION.SDK_INT,
    release: String? = Build.VERSION.RELEASE,
  ): String {
    val safeRelease = release?.takeIf { it.isNotBlank() } ?: "?"
    return if (isScreenshotSupportedOnDevice(sdkInt)) {
      "Android $safeRelease (API $sdkInt) • Détection orange + OCR + Arbre"
    } else {
      "Android $safeRelease (API $sdkInt) • Mode Accessibilité (Android < 11)"
    }
  }

  /**
   * Resolves AFree's package name: prefers the known package com.arround.afree,
   * and falls back to scanning installed launcher apps whose label or package matches "afree".
   */
  fun findAFreePackage(context: Context): String? {
    val pm = context.packageManager
    val selfPkg = context.packageName
    if (runCatching { pm.getLaunchIntentForPackage(AFREE_DEFAULT_PACKAGE) }.getOrNull() != null) {
      return AFREE_DEFAULT_PACKAGE
    }
    val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val flags =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PackageManager.MATCH_ALL
      else PackageManager.MATCH_DEFAULT_ONLY
    val apps = runCatching { pm.queryIntentActivities(launcherIntent, flags) }.getOrDefault(emptyList())
    for (resolveInfo in apps) {
      val pkg = resolveInfo.activityInfo?.packageName ?: continue
      if (pkg == selfPkg) continue
      val label = resolveInfo.loadLabel(pm).toString().trim()
      if (label.equals("afree", ignoreCase = true) || pkg.contains("afree", ignoreCase = true)) {
        return pkg
      }
    }
    return null
  }

  fun isAFreePackage(packageName: String?, resolvedAFreePackage: String?): Boolean {
    if (packageName.isNullOrBlank()) return false
    if (packageName == AFREE_DEFAULT_PACKAGE) return true
    if (!resolvedAFreePackage.isNullOrBlank() && packageName == resolvedAFreePackage) return true
    return packageName.contains("afree", ignoreCase = true)
  }

  fun launchAFree(context: Context, resolvedPackage: String? = null): Boolean {
    val targetPkg = resolvedPackage?.takeIf { it.isNotBlank() } ?: findAFreePackage(context) ?: AFREE_DEFAULT_PACKAGE
    val intent =
      runCatching { context.packageManager.getLaunchIntentForPackage(targetPkg) }.getOrNull()
        ?: return false
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    return runCatching {
      context.startActivity(intent)
      true
    }.getOrDefault(false)
  }

  fun isAccessibilityServiceEnabledInSettings(
    context: Context,
    serviceClass: Class<*>,
  ): Boolean {
    val expectedComponent =
      android.content.ComponentName(context, serviceClass).flattenToString()
    val enabledServices =
      runCatching {
        android.provider.Settings.Secure.getString(
          context.contentResolver,
          android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        )
      }.getOrNull() ?: return false

    val splitter = android.text.TextUtils.SimpleStringSplitter(':')
    splitter.setString(enabledServices)
    while (splitter.hasNext()) {
      if (splitter.next().equals(expectedComponent, ignoreCase = true)) {
        return true
      }
    }
    return false
  }
}
