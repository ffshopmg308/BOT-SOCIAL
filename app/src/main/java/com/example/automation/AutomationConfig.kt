package com.example.automation

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.example.BuildConfig

object AutomationConfig {
  // Piloté par BuildConfig.BETA_DISCLAIMER_ENABLED (app/build.gradle.kts)
  val IS_BETA_RELEASE: Boolean = BuildConfig.BETA_DISCLAIMER_ENABLED
  val BETA_BUILD_TAG: String = BuildConfig.BETA_BUILD_TAG

  fun appDisplayTitle(): String =
    if (BETA_BUILD_TAG.isNotBlank()) "Turbautom $BETA_BUILD_TAG" else "Turbautom"

  const val TARGET_TASKS_URL = "https://app.turboabonnes.com/tasks?net=instagram"

  fun isTargetTasksDomain(normalizedText: String): Boolean =
    normalizedText.contains("turboabonnes.com") ||
      normalizedText.contains("turboabonnes") ||
      normalizedText.contains("pr.social")
  const val CHROME_PACKAGE = "com.android.chrome"
  const val BRAVE_PACKAGE = "com.brave.browser"
  const val BRAVE_BETA_PACKAGE = "com.brave.browser_beta"
  const val BRAVE_NIGHTLY_PACKAGE = "com.brave.browser_nightly"
  const val SAMSUNG_BROWSER_PACKAGE = "com.sec.android.app.sbrowser"
  const val FIREFOX_PACKAGE = "org.mozilla.firefox"
  const val EDGE_PACKAGE = "com.microsoft.emmx"
  const val OPERA_PACKAGE = "com.opera.browser"
  const val INSTAGRAM_PACKAGE = "com.instagram.android"
  const val INSTAGRAM_LITE_PACKAGE = "com.instagram.lite"

  val INSTAGRAM_PACKAGES = setOf(INSTAGRAM_PACKAGE, INSTAGRAM_LITE_PACKAGE)

  val CHROME_VARIANTS = listOf(CHROME_PACKAGE, "com.chrome.beta", "com.chrome.dev", "com.chrome.canary")
  val BRAVE_VARIANTS = listOf(BRAVE_PACKAGE, BRAVE_BETA_PACKAGE, BRAVE_NIGHTLY_PACKAGE)
  val FIREFOX_VARIANTS = listOf(FIREFOX_PACKAGE, "org.mozilla.firefox_beta", "org.mozilla.fenix", "org.mozilla.focus")
  val EDGE_VARIANTS = listOf(EDGE_PACKAGE, "com.microsoft.emmx.beta", "com.microsoft.emmx.canary")
  val OPERA_VARIANTS = listOf(OPERA_PACKAGE, "com.opera.mini.native", "com.opera.gx", "com.opera.touch")
  val SAMSUNG_VARIANTS = listOf(SAMSUNG_BROWSER_PACKAGE, "com.sec.android.app.sbrowser.beta")

  val EXTRA_BROWSER_PACKAGES =
    listOf(
      "com.vivaldi.browser",
      "com.kiwibrowser.browser",
      "com.duckduckgo.mobile.android",
      "mark.via.gp",
      "com.mi.globalbrowser",
      "org.chromium.chrome",
      "org.cromite.cromite",
      "com.naver.whale",
      "com.android.browser",
      "org.adblockplus.browser",
      "com.ecosia.android",
      "com.qwant.liberty",
      "com.yandex.browser",
      "com.UCMobile.intl",
      "com.cloudmosa.puffinFree",
      "com.alohamobile.browser",
    )

  val SUPPORTED_BROWSER_PACKAGES =
    (CHROME_VARIANTS + BRAVE_VARIANTS + FIREFOX_VARIANTS + EDGE_VARIANTS + OPERA_VARIANTS + SAMSUNG_VARIANTS + EXTRA_BROWSER_PACKAGES).toSet()

  private val NON_BROWSER_VIEW_HANDLERS =
    setOf(
      "android",
      "com.android.internal",
      "com.google.android.googlequicksearchbox",
      "com.google.android.gms",
      "com.android.systemui",
      "com.android.settings",
      "com.google.android.webview",
      "com.android.webview",
    )

  fun isBrowserPackage(packageName: String?): Boolean {
    if (packageName.isNullOrBlank()) return false
    if (packageName in INSTAGRAM_PACKAGES || packageName in NON_BROWSER_VIEW_HANDLERS) return false
    if (packageName in SUPPORTED_BROWSER_PACKAGES) return true
    val lower = packageName.lowercase()
    return lower.contains("brave") ||
      lower.contains("chrome") ||
      lower.contains("chromium") ||
      lower.contains("firefox") ||
      lower.contains("fenix") ||
      lower.contains("mozilla") ||
      lower.contains("emmx") ||
      lower.contains("edge") ||
      lower.contains("opera") ||
      lower.contains("vivaldi") ||
      lower.contains("kiwi") ||
      lower.contains("duckduckgo") ||
      lower.contains("sbrowser") ||
      lower.contains("bromite") ||
      lower.contains("cromite") ||
      lower.contains("browser") ||
      lower.contains("navigateur") ||
      lower.contains("whale") ||
      lower.contains("aloha") ||
      lower.contains("ecosia") ||
      lower.contains("qwant") ||
      lower.contains("yandex") ||
      lower == "mark.via.gp"
  }

  fun isRuntimeBrowserPackage(
    packageName: String?,
    installedBrowsers: List<InstalledBrowserInfo> = emptyList(),
    preferredPackage: String? = null,
  ): Boolean {
    if (packageName.isNullOrBlank()) return false
    if (packageName in INSTAGRAM_PACKAGES || packageName in NON_BROWSER_VIEW_HANDLERS) return false
    if (!preferredPackage.isNullOrBlank() && packageName == preferredPackage) return true
    if (installedBrowsers.any { it.packageName == packageName }) return true
    return isBrowserPackage(packageName)
  }

  const val DEFAULT_MAX_LOOPS_PER_CYCLE = 50
  const val COOLDOWN_DURATION_MS = 35L * 60L * 1000L // 35 minutes
  const val POST_VERIFY_WAIT_MS = 2_400L // Max fallback wait ("Prochaine tâche dans 1-2 s")
  const val ACTION_COOLDOWN_MS = 350L // Fast debounce between automated actions
  const val HUMAN_JITTER_MAX_MS = 180L // Subtle random extra delay when human mode is active
  const val STEP_POLL_INTERVAL_MS = 240L // Fast tree poll; OCR internally throttles
  const val TAP_GESTURE_DURATION_MS = 32L

  fun isAndroid71OrHigher(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
    sdkInt >= Build.VERSION_CODES.N_MR1

  fun isOcrSupportedOnDevice(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
    sdkInt >= Build.VERSION_CODES.R

  fun isOverlayPermissionSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
    sdkInt >= Build.VERSION_CODES.O

  fun androidCompatibilitySummary(
    sdkInt: Int = Build.VERSION.SDK_INT,
    release: String? = Build.VERSION.RELEASE,
  ): String {
    val safeRelease = release?.takeIf { it.isNotBlank() } ?: "?"
    return if (isOcrSupportedOnDevice(sdkInt)) {
      "Android $safeRelease (API $sdkInt) • Mode Complet (Arbre + OCR + Couleur)"
    } else {
      "Android $safeRelease (API $sdkInt) • Mode Compatibilité 7.1–10 (Arbre avancé)"
    }
  }

  fun isInstagramLiteInstalled(context: Context): Boolean {
    val pm = context.packageManager
    val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.instagram.com/")).setPackage(INSTAGRAM_LITE_PACKAGE)
    return pm.resolveActivity(viewIntent, 0) != null || pm.getLaunchIntentForPackage(INSTAGRAM_LITE_PACKAGE) != null
  }

  fun isPackageInPreferredFamily(packageName: String, preferred: String): Boolean {
    if (packageName.isBlank() || preferred.isBlank()) return false
    if (packageName == preferred) return true
    return when {
      preferred in CHROME_VARIANTS -> packageName in CHROME_VARIANTS
      preferred in BRAVE_VARIANTS -> packageName in BRAVE_VARIANTS
      preferred in FIREFOX_VARIANTS -> packageName in FIREFOX_VARIANTS
      preferred in EDGE_VARIANTS -> packageName in EDGE_VARIANTS
      preferred in OPERA_VARIANTS -> packageName in OPERA_VARIANTS
      preferred in SAMSUNG_VARIANTS -> packageName in SAMSUNG_VARIANTS
      else -> false
    }
  }

  fun displayNameForPackage(
    packageName: String?,
    installedBrowsers: List<InstalledBrowserInfo> = emptyList(),
  ): String {
    if (!packageName.isNullOrBlank()) {
      installedBrowsers
        .firstOrNull { it.packageName == packageName }
        ?.label
        ?.takeIf { it.isNotBlank() }
        ?.let { return it }
    }
    return when {
      packageName == "com.chrome.beta" -> "Chrome Beta"
      packageName == "com.chrome.dev" -> "Chrome Dev"
      packageName == "com.chrome.canary" -> "Chrome Canary"
      packageName in CHROME_VARIANTS || packageName?.contains("chrome", ignoreCase = true) == true -> "Chrome"
      packageName == BRAVE_BETA_PACKAGE -> "Brave Beta"
      packageName == BRAVE_NIGHTLY_PACKAGE -> "Brave Nightly"
      packageName in BRAVE_VARIANTS || packageName?.contains("brave", ignoreCase = true) == true -> "Brave"
      packageName in SAMSUNG_VARIANTS || packageName?.contains("sbrowser", ignoreCase = true) == true -> "Samsung Internet"
      packageName == "org.mozilla.focus" -> "Firefox Focus"
      packageName in FIREFOX_VARIANTS || packageName?.contains("firefox", ignoreCase = true) == true || packageName?.contains("fenix", ignoreCase = true) == true -> "Firefox"
      packageName in EDGE_VARIANTS || packageName?.contains("emmx", ignoreCase = true) == true || packageName?.contains("edge", ignoreCase = true) == true -> "Edge"
      packageName == "com.opera.mini.native" -> "Opera Mini"
      packageName == "com.opera.gx" -> "Opera GX"
      packageName in OPERA_VARIANTS || packageName?.contains("opera", ignoreCase = true) == true -> "Opera"
      packageName?.contains("duckduckgo", ignoreCase = true) == true -> "DuckDuckGo"
      packageName?.contains("vivaldi", ignoreCase = true) == true -> "Vivaldi"
      packageName?.contains("kiwi", ignoreCase = true) == true -> "Kiwi"
      packageName == "mark.via.gp" -> "Via"
      packageName?.contains("mi.globalbrowser", ignoreCase = true) == true -> "Mi Browser"
      packageName?.contains("cromite", ignoreCase = true) == true -> "Cromite"
      packageName?.contains("whale", ignoreCase = true) == true -> "Whale"
      packageName == INSTAGRAM_LITE_PACKAGE -> "Instagram Lite"
      packageName == INSTAGRAM_PACKAGE -> "Instagram"
      else -> "Navigateur"
    }
  }

  fun browserKeywordsForPackage(
    packageName: String,
    customLabel: String? = null,
  ): List<String> {
    val keywords = linkedSetOf<String>()
    customLabel?.trim()?.lowercase()?.takeIf { it.length >= 2 }?.let { lbl ->
      keywords += lbl
      lbl.split(' ', '-', '_').forEach { part ->
        val clean = part.trim()
        if (clean.length >= 3 && clean !in setOf("browser", "navigateur", "app", "web", "mobile")) {
          keywords += clean
        }
      }
    }
    val lower = packageName.lowercase()
    when {
      lower in BRAVE_VARIANTS || lower.contains("brave") -> keywords += "brave"
      lower in CHROME_VARIANTS || lower.contains("chrome") -> keywords += "chrome"
      lower in SAMSUNG_VARIANTS || lower.contains("sbrowser") -> {
        keywords += "samsung internet"
        keywords += "internet"
        keywords += "samsung"
      }
      lower in FIREFOX_VARIANTS || lower.contains("firefox") || lower.contains("fenix") -> {
        keywords += "firefox"
        keywords += "mozilla"
      }
      lower in EDGE_VARIANTS || lower.contains("emmx") || lower.contains("edge") -> {
        keywords += "microsoft edge"
        keywords += "edge"
      }
      lower in OPERA_VARIANTS || lower.contains("opera") -> {
        keywords += "opera"
      }
      lower.contains("duckduckgo") -> keywords += "duckduckgo"
      lower.contains("vivaldi") -> keywords += "vivaldi"
      lower.contains("kiwi") -> keywords += "kiwi"
      lower == "mark.via.gp" -> keywords += "via"
      lower.contains("mi.globalbrowser") -> {
        keywords += "mi browser"
        keywords += "navigateur"
      }
      lower.contains("cromite") -> keywords += "cromite"
      lower.contains("whale") -> keywords += "whale"
      else -> {
        val label = displayNameForPackage(packageName).lowercase()
        if (label != "navigateur") keywords += label
        lower.split('.').forEach { seg ->
          if (seg.length >= 3 && seg !in setOf("com", "org", "net", "app", "android", "mobile", "browser")) {
            keywords += seg
          }
        }
      }
    }
    return keywords.toList()
  }

  fun detectInstalledBrowsers(context: Context): List<InstalledBrowserInfo> {
    val pm = context.packageManager
    val selfPkg = context.packageName
    val discovered = linkedMapOf<String, String>()
    val queryFlags =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) android.content.pm.PackageManager.MATCH_ALL
      else android.content.pm.PackageManager.MATCH_DEFAULT_ONLY

    fun recordPackage(pkg: String?, resolvedLabel: CharSequence? = null) {
      if (pkg.isNullOrBlank() || pkg == selfPkg || pkg in INSTAGRAM_PACKAGES || pkg in NON_BROWSER_VIEW_HANDLERS) return
      val rawLabel =
        resolvedLabel?.toString()?.trim()?.takeIf { it.isNotBlank() }
          ?: runCatching {
            val appInfo = pm.getApplicationInfo(pkg, 0)
            pm.getApplicationLabel(appInfo).toString().trim()
          }.getOrNull()?.takeIf { it.isNotBlank() }
          ?: displayNameForPackage(pkg)
      if (!discovered.containsKey(pkg)) {
        discovered[pkg] = rawLabel
      }
    }

    // 1. All apps explicitly registered in Android's APP_BROWSER category
    val browserCategoryIntent =
      Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_BROWSER)
    runCatching { pm.queryIntentActivities(browserCategoryIntent, queryFlags) }
      .getOrDefault(emptyList())
      .forEach { info ->
        val pkg = info.activityInfo?.packageName
        if (!pkg.isNullOrBlank() && pkg != selfPkg && pkg !in NON_BROWSER_VIEW_HANDLERS && pkg !in INSTAGRAM_PACKAGES) {
          recordPackage(pkg, info.loadLabel(pm))
        }
      }

    // 2. HTTP/HTTPS handlers that pass browser filtering (catches browsers missing CATEGORY_APP_BROWSER)
    val webViewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(TARGET_TASKS_URL))
    runCatching { pm.queryIntentActivities(webViewIntent, queryFlags) }
      .getOrDefault(emptyList())
      .forEach { info ->
        val pkg = info.activityInfo?.packageName
        if (isBrowserPackage(pkg)) {
          recordPackage(pkg, info.loadLabel(pm))
        }
      }

    // 3. Direct probe for known browsers (handles OEMs or user-disabled default links)
    for (pkg in SUPPORTED_BROWSER_PACKAGES) {
      if (discovered.containsKey(pkg)) continue
      if (isPackageLaunchableOrViewable(pm, pkg)) {
        recordPackage(pkg)
      }
    }

    return discovered.entries
      .map { (pkg, label) -> InstalledBrowserInfo(packageName = pkg, label = label) }
      .sortedWith(
        compareBy<InstalledBrowserInfo>(
          { browserSortRank(it.packageName) },
          { it.label.lowercase() },
          { it.packageName },
        ),
      )
  }

  private fun browserSortRank(packageName: String): Int =
    when (packageName) {
      CHROME_PACKAGE -> 0
      BRAVE_PACKAGE -> 1
      SAMSUNG_BROWSER_PACKAGE -> 2
      FIREFOX_PACKAGE -> 3
      EDGE_PACKAGE -> 4
      OPERA_PACKAGE -> 5
      in CHROME_VARIANTS -> 6
      in BRAVE_VARIANTS -> 7
      in SAMSUNG_VARIANTS -> 8
      in FIREFOX_VARIANTS -> 9
      in EDGE_VARIANTS -> 10
      in OPERA_VARIANTS -> 11
      else -> 20
    }

  fun isPackageLaunchableOrViewable(context: Context, packageName: String): Boolean =
    isPackageLaunchableOrViewable(context.packageManager, packageName)

  private fun isPackageLaunchableOrViewable(
    pm: android.content.pm.PackageManager,
    packageName: String,
  ): Boolean {
    if (packageName.isBlank()) return false
    val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(TARGET_TASKS_URL)).setPackage(packageName)
    return runCatching {
      pm.resolveActivity(viewIntent, 0) != null || pm.getLaunchIntentForPackage(packageName) != null
    }.getOrDefault(false)
  }

  fun resolveBrowserPackage(context: Context, preferred: String): String? {
    val pm = context.packageManager
    if (preferred.isNotBlank() && isPackageLaunchableOrViewable(pm, preferred)) {
      return preferred
    }

    val familyCandidates =
      when {
        preferred in BRAVE_VARIANTS -> BRAVE_VARIANTS
        preferred in CHROME_VARIANTS -> CHROME_VARIANTS
        preferred in FIREFOX_VARIANTS -> FIREFOX_VARIANTS
        preferred in EDGE_VARIANTS -> EDGE_VARIANTS
        preferred in OPERA_VARIANTS -> OPERA_VARIANTS
        preferred in SAMSUNG_VARIANTS -> SAMSUNG_VARIANTS
        else -> emptyList()
      }
    familyCandidates.firstOrNull { isPackageLaunchableOrViewable(pm, it) }?.let { return it }

    val installed = detectInstalledBrowsers(context)
    if (installed.isNotEmpty()) {
      return installed.first().packageName
    }

    return (CHROME_VARIANTS + BRAVE_VARIANTS).firstOrNull { isPackageLaunchableOrViewable(pm, it) }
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
