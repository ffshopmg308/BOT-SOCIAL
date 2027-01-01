package com.example.multiaccount

import android.app.Application
import android.content.Context
import android.os.Build
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.io.File
import java.security.MessageDigest

/**
 * Guarantees 100% hard isolation between Solo ("Default") and Multi-Account slots (N1..N4).
 *
 * Each slot receives a completely distinct browser identity & storage partition:
 * - N1: Chrome Mobile (`prturbo_chrome_n1` / `:slot_n1`)
 * - N2: Brave Mobile (`prturbo_brave_n2` / `:slot_n2`, GPC/DNT privacy headers)
 * - N3: Firefox Mobile (`prturbo_firefox_n3` / `:slot_n3`, Gecko mobile UA & vendor)
 * - N4: Edge Mobile (`prturbo_edge_n4` / `:slot_n4`, EdgA mobile UA)
 *
 * Critically, this class **never** silently falls back to Solo's global `CookieManager.getInstance()`
 * inside the main process: if `WebViewFeature.MULTI_PROFILE` is unavailable or returns the same
 * instance as Solo, `shouldUseDedicatedProcess(slotIndex)` forces routing into the slot's own
 * OS process (`:slot_n1..:slot_n4` with `WebView.setDataDirectorySuffix`).
 */
object SlotIsolationManager {

  private const val LEGACY_PROFILE_PREFIX = "prturbo_slot_"
  private val RESERVED_IG_SEGMENTS = setOf(
    "instagram", "accueil", "home", "explore", "reels", "messages", "direct",
    "notifications", "create", "creer", "créer", "profile", "profil",
    "search", "recherche", "more", "plus", "settings", "parametres", "paramètres",
    "accounts", "challenge", "privacy", "about", "help", "login", "signin",
  )

  fun identityForSlot(slotIndex: Int): BrowserIdentityProfile =
    BrowserIdentityProfile.forSlot(slotIndex)

  fun profileNameForSlot(slotIndex: Int): String =
    identityForSlot(slotIndex).profileName

  fun isMultiProfileSupported(): Boolean =
    runCatching { WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) }.getOrDefault(false)

  /**
   * True when the current OS process is already the dedicated isolated process for [slotIndex]
   * (`:slot_n1` .. `:slot_n4`), where `WebView.setDataDirectorySuffix` guarantees separate disk storage.
   */
  fun isRunningInsideDedicatedSlotProcess(slotIndex: Int): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
    val processName = runCatching { Application.getProcessName() }.getOrDefault("")
    val suffix = identityForSlot(slotIndex).processNameLabel
    return processName.endsWith(suffix)
  }

  /**
   * Checks whether `ProfileStore` actually yields a `CookieManager` instance distinct from
   * Solo's global `CookieManager.getInstance()`.
   */
  fun isMultiProfileStrictlyDistinct(slotIndex: Int): Boolean {
    if (!isMultiProfileSupported()) return false
    return runCatching {
      val defaultCm = CookieManager.getInstance()
      val profileCm = ProfileStore.getInstance().getOrCreateProfile(profileNameForSlot(slotIndex)).cookieManager
      profileCm !== defaultCm
    }.getOrDefault(false)
  }

  /**
   * Determines whether slot operations should route to the dedicated OS process (`:slot_nX`)
   * instead of the main process `ProfileStore`. Eliminates any possibility of falling back to Solo.
   */
  fun shouldUseDedicatedProcess(slotIndex: Int): Boolean {
    if (isRunningInsideDedicatedSlotProcess(slotIndex)) return false
    return !isMultiProfileStrictlyDistinct(slotIndex)
  }

  fun isolationModeLabel(slotIndex: Int = 1): String {
    val id = identityForSlot(slotIndex)
    return when {
      isRunningInsideDedicatedSlotProcess(slotIndex) -> "${id.displayName} • Processus ${id.processNameLabel}"
      isMultiProfileStrictlyDistinct(slotIndex) -> "${id.displayName} • Profil isolé (${id.profileName})"
      else -> "${id.displayName} • Processus isolé (${id.processNameLabel})"
    }
  }

  /**
   * Pure UA builder giving each slot a genuine distinct mobile browser signature.
   */
  fun buildDistinctUserAgent(slotIndex: Int, baseWebViewUa: String): String {
    val id = identityForSlot(slotIndex)
    val sanitizedBase = baseWebViewUa
      .replace("; wv", "")
      .replace(Regex("\\s*Version/\\d+\\.\\d+"), "")
      .replace(Regex("\\s+"), " ")
      .trim()
    val chromeVersion = Regex("Chrome/(\\d+\\.\\d+\\.\\d+\\.\\d+)").find(sanitizedBase)?.groupValues?.getOrNull(1)
      ?: "131.0.6778.135"
    val majorVer = chromeVersion.substringBefore('.').toIntOrNull()?.coerceIn(115, 145) ?: 131
    val androidToken = Regex("Android\\s+[0-9.]+[^)]*").find(sanitizedBase)?.value
      ?: "Android 13; Pixel 7"

    return when (id) {
      BrowserIdentityProfile.CHROME_N1 ->
        "Mozilla/5.0 (Linux; $androidToken) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chromeVersion Mobile Safari/537.36"
      BrowserIdentityProfile.BRAVE_N2 ->
        "Mozilla/5.0 (Linux; $androidToken) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chromeVersion Mobile Safari/537.36 Brave/$majorVer"
      BrowserIdentityProfile.FIREFOX_N3 -> {
        val ffVer = (majorVer - 1).coerceIn(120, 140)
        "Mozilla/5.0 (Android 13; Mobile; rv:$ffVer.0) Gecko/$ffVer.0 Firefox/$ffVer.0"
      }
      BrowserIdentityProfile.EDGE_N4 ->
        "Mozilla/5.0 (Linux; $androidToken) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chromeVersion Mobile Safari/537.36 EdgA/$chromeVersion"
    }
  }

  /**
   * Extra HTTP request headers reinforcing per-browser isolation (privacy/GPC headers for Brave/Firefox).
   */
  fun extraHeadersForSlot(slotIndex: Int): Map<String, String> {
    val id = identityForSlot(slotIndex)
    val headers = mutableMapOf<String, String>()
    if (id.sendGpcPrivacyHeaders) {
      headers["Sec-GPC"] = "1"
      headers["DNT"] = "1"
    }
    return headers
  }

  /**
   * JavaScript injected on page start/finish to align `navigator.vendor`, `navigator.platform`,
   * `navigator.brave`, and reduce cross-slot fingerprint correlation.
   */
  fun buildBrowserIdentityHardeningScript(slotIndex: Int): String {
    val id = identityForSlot(slotIndex)
    val vendorJs = id.navigatorVendor.replace("'", "\\'")
    val platformJs = id.navigatorPlatform.replace("'", "\\'")
    val isBrave = id == BrowserIdentityProfile.BRAVE_N2
    val isGecko = id.isGeckoIdentity
    val seedHex = id.profileName
    return """
      (function() {
        try {
          if (window.__prIdentityApplied === '$seedHex') return;
          window.__prIdentityApplied = '$seedHex';
          try { Object.defineProperty(navigator, 'vendor', { get: function() { return '$vendorJs'; }, configurable: true }); } catch (e) {}
          try { Object.defineProperty(navigator, 'platform', { get: function() { return '$platformJs'; }, configurable: true }); } catch (e) {}
          try { Object.defineProperty(navigator, 'webdriver', { get: function() { return false; }, configurable: true }); } catch (e) {}
          ${if (isBrave) """
          try { Object.defineProperty(navigator, 'brave', { get: function() { return { isBrave: function() { return Promise.resolve(true); } }; }, configurable: true }); } catch (e) {}
          """ else ""}
          ${if (isGecko) """
          try { Object.defineProperty(navigator, 'userAgentData', { get: function() { return undefined; }, configurable: true }); } catch (e) {}
          try { Object.defineProperty(navigator, 'productSub', { get: function() { return '20100101'; }, configurable: true }); } catch (e) {}
          """ else ""}
        } catch (e) {}
      })();
    """.trimIndent()
  }

  /**
   * Binds [webView] to its dedicated isolated profile/process partition BEFORE any `loadUrl()` call,
   * disables Android Autofill & form history so credentials never bleed across slots, and applies
   * the slot's distinct browser User-Agent.
   */
  fun bindWebViewToSlot(webView: WebView, slotIndex: Int): CookieManager? {
    val id = identityForSlot(slotIndex)
    if (!isRunningInsideDedicatedSlotProcess(slotIndex) && isMultiProfileSupported()) {
      runCatching { WebViewCompat.setProfile(webView, id.profileName) }
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      runCatching {
        webView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
      }
    }
    runCatching {
      @Suppress("DEPRECATION")
      webView.settings.saveFormData = false
      webView.settings.userAgentString = buildDistinctUserAgent(slotIndex, webView.settings.userAgentString.orEmpty())
    }
    val cm = getCookieManagerForSlot(slotIndex)
    if (cm != null) {
      runCatching {
        cm.setAcceptCookie(true)
        cm.setAcceptThirdPartyCookies(webView, true)
      }
    }
    return cm
  }

  /**
   * Returns an isolated [CookieManager] for [slotIndex], or `null` if running in the main process
   * without a verified distinct `ProfileStore` profile. Never silently returns Solo's global store.
   */
  fun getCookieManagerForSlot(slotIndex: Int): CookieManager? {
    if (isRunningInsideDedicatedSlotProcess(slotIndex)) {
      return runCatching { CookieManager.getInstance() }.getOrNull()
    }
    if (isMultiProfileSupported()) {
      val defaultCm = runCatching { CookieManager.getInstance() }.getOrNull()
      val profileCm = runCatching {
        ProfileStore.getInstance().getOrCreateProfile(profileNameForSlot(slotIndex)).cookieManager
      }.getOrNull()
      if (profileCm != null && profileCm !== defaultCm) {
        return profileCm
      }
    }
    return null
  }

  /**
   * Returns an isolated [WebStorage] for [slotIndex], or `null` if running in the main process
   * without a verified distinct `ProfileStore` profile.
   */
  fun getWebStorageForSlot(slotIndex: Int): WebStorage? {
    if (isRunningInsideDedicatedSlotProcess(slotIndex)) {
      return runCatching { WebStorage.getInstance() }.getOrNull()
    }
    if (isMultiProfileSupported()) {
      val defaultStorage = runCatching { WebStorage.getInstance() }.getOrNull()
      val profileStorage = runCatching {
        ProfileStore.getInstance().getOrCreateProfile(profileNameForSlot(slotIndex)).webStorage
      }.getOrNull()
      if (profileStorage != null && profileStorage !== defaultStorage) {
        return profileStorage
      }
    }
    return null
  }

  fun flushSlotCookies(slotIndex: Int) {
    runCatching { getCookieManagerForSlot(slotIndex)?.flush() }
  }

  fun hasInstagramSessionCookie(slotIndex: Int): Boolean {
    val cm = getCookieManagerForSlot(slotIndex) ?: return false
    val cookies = runCatching { cm.getCookie("https://www.instagram.com").orEmpty() }.getOrDefault("")
    return cookies.split(";").any { part ->
      val trimmed = part.trim()
      trimmed.startsWith("sessionid=") && trimmed.removePrefix("sessionid=").isNotBlank()
    }
  }

  fun hasPrCookies(slotIndex: Int): Boolean {
    val cm = getCookieManagerForSlot(slotIndex) ?: return false
    val cookies = runCatching { cm.getCookie("https://pr.social").orEmpty() }.getOrDefault("")
    return cookies.isNotBlank()
  }

  /**
   * Non-sensitive 6-hex fingerprint identifying this slot's isolated cookie partition without
   * exposing raw session cookies.
   */
  fun computeSlotFingerprintHash(slotIndex: Int): String {
    val id = identityForSlot(slotIndex)
    val cm = getCookieManagerForSlot(slotIndex)
    val igRaw = cm?.let { runCatching { it.getCookie("https://www.instagram.com").orEmpty() }.getOrDefault("") }.orEmpty()
    val prRaw = cm?.let { runCatching { it.getCookie("https://pr.social").orEmpty() }.getOrDefault("") }.orEmpty()
    val material = "${id.profileName}|${igRaw.length}|${prRaw.length}|${igRaw.hashCode()}|${prRaw.hashCode()}"
    return runCatching {
      val digest = MessageDigest.getInstance("SHA-256").digest(material.toByteArray(Charsets.UTF_8))
      digest.take(3).joinToString("") { "%02X".format(it) }
    }.getOrDefault(id.shortTag.uppercase().take(6))
  }

  /**
   * Atomically destroys active WebViews holding the slot profile and wipes ALL storage:
   * cookies, session cookies, localStorage, IndexedDB, WebStorage, HTTP cache, form data,
   * both current (`prturbo_chrome_n1..edge_n4`) and legacy (`prturbo_slot_1..4`) profiles,
   * and any `:slot_nX` data directory on disk.
   */
  fun wipeSlotStorageCompletely(
    context: Context,
    slotIndex: Int,
    webViewsToDestroy: List<WebView> = emptyList(),
    onComplete: (() -> Unit)? = null,
  ) {
    val idx = slotIndex.coerceIn(1, MultiAccountHubState.MAX_SLOTS)
    val id = identityForSlot(idx)
    val cm = runCatching { getCookieManagerForSlot(idx) }.getOrNull()
    val storage = runCatching { getWebStorageForSlot(idx) }.getOrNull()

    webViewsToDestroy.forEach { wv ->
      runCatching {
        wv.stopLoading()
        wv.clearCache(true)
        wv.clearHistory()
        @Suppress("DEPRECATION")
        wv.clearFormData()
        (wv.parent as? android.view.ViewGroup)?.removeView(wv)
        wv.destroy()
      }
    }

    runCatching { storage?.deleteAllData() }
    runCatching {
      cm?.removeSessionCookies(null)
      cm?.removeAllCookies { cm.flush() }
      cm?.flush()
    }

    if (isMultiProfileSupported()) {
      runCatching {
        val store = ProfileStore.getInstance()
        val namesToWipe = listOf(id.profileName, "$LEGACY_PROFILE_PREFIX$idx")
        namesToWipe.forEach { name ->
          val deleted = runCatching { store.deleteProfile(name) }.getOrDefault(false)
          if (!deleted) {
            runCatching { store.getProfile(name)?.webStorage?.deleteAllData() }
            runCatching {
              store.getProfile(name)?.cookieManager?.let { pcm ->
                pcm.removeAllCookies { pcm.flush() }
              }
            }
          }
        }
      }
    }

    runCatching {
      val dataDir = context.applicationInfo?.dataDir?.let(::File) ?: context.filesDir.parentFile
      if (dataDir != null) {
        val suffixDir = File(dataDir, "app_webview_${id.processSuffix}")
        if (suffixDir.exists()) suffixDir.deleteRecursively()
        val cacheSuffixDir = File(dataDir, "cache/WebView_${id.processSuffix}")
        if (cacheSuffixDir.exists()) cacheSuffixDir.deleteRecursively()
      }
    }

    onComplete?.invoke()
  }

  /**
   * Strict PR.SOCIAL login detection JS. Avoids false positives on landing/marketing pages
   * that contain generic words like "tasks" or "$".
   */
  fun buildStrictPrLoginCheckScript(): String = """
    (function() {
      try {
        var href = (location.href || '').toLowerCase();
        var path = (location.pathname || '/').toLowerCase();
        if (href.indexOf('/login') >= 0 || href.indexOf('/signin') >= 0 || href.indexOf('/register') >= 0 || href.indexOf('/connexion') >= 0 || href.indexOf('/auth') >= 0) {
          return '0|';
        }
        var body = document.body ? (document.body.innerText || '') : '';
        var lower = body.toLowerCase();
        var hasLoginForm = !!document.querySelector('input[type="password"], form[action*="login"], a[href*="/login"], button[data-testid*="login"]');
        var hasLogoutLink = !!(
          document.querySelector('a[href*="logout"], button[aria-label*="logout" i], a[href="/my-tasks"], a[href="/wallet"]') ||
          lower.indexOf('déconnexion') >= 0 ||
          lower.indexOf('se déconnecter') >= 0 ||
          lower.indexOf('log out') >= 0 ||
          lower.indexOf('logout') >= 0 ||
          lower.indexOf('mes tâches') >= 0 ||
          lower.indexOf('my tasks') >= 0
        );
        var onTasksArea = path.indexOf('/tasks') === 0 || path.indexOf('/my-tasks') === 0 || path.indexOf('/wallet') === 0 || path.indexOf('/dashboard') === 0;
        var hasTaskUi = (
          lower.indexOf('vérifier') >= 0 ||
          lower.indexOf('verify') >= 0 ||
          lower.indexOf('aucune tâche') >= 0 ||
          lower.indexOf('no tasks') >= 0 ||
          lower.indexOf('tâches disponibles') >= 0 ||
          lower.indexOf('available tasks') >= 0
        );
        var logged = (!hasLoginForm && (hasLogoutLink || (onTasksArea && hasTaskUi)));
        if (!logged) return '0|';
        var headerText = '';
        var headerEl = document.querySelector('header, nav, [class*="sidebar"], [class*="header"], [class*="user"]');
        if (headerEl) headerText = (headerEl.innerText || '').toLowerCase();
        var match = (headerText + ' ' + lower.slice(0, 600)).match(/@[a-z0-9._]{2,28}/);
        return '1|' + (match ? match[0] : '');
      } catch (e) {
        return '0|';
      }
    })();
  """.trimIndent()

  fun buildStrictIgHandleCheckScript(): String = """
    (function() {
      try {
        var links = document.querySelectorAll('a[href^="/"][role="link"] span, a[href^="/"] img[alt]');
        for (var i = 0; i < links.length; i++) {
          var el = links[i];
          var txt = (el.tagName === 'IMG') ? (el.getAttribute('alt') || '') : (el.innerText || '');
          txt = txt.replace(/Photo de profil de /i, '').replace(/'s profile picture/i, '').trim();
          if (txt.length >= 2 && txt.length <= 32 && txt.indexOf(' ') < 0) {
            return txt;
          }
        }
        return '';
      } catch (e) {
        return '';
      }
    })();
  """.trimIndent()

  fun parseStrictPrLoginResult(rawResult: String?, pageUrl: String): Pair<Boolean, String> {
    val u = pageUrl.lowercase().trim()
    if (!u.contains("pr.social")) return false to ""
    val blockedPaths = listOf("/login", "/signin", "/register", "/connexion", "/auth", "/forgot", "/reset", "accounts.google.com")
    if (blockedPaths.any { u.contains(it) }) return false to ""

    val cleaned = rawResult?.trim()?.trim('"')?.replace("\\\"", "\"") ?: return false to ""
    if (cleaned.isBlank() || cleaned == "null") return false to ""

    val parts = cleaned.split("|", limit = 2)
    val logged = parts.firstOrNull()?.trim() == "1"
    if (!logged) return false to ""

    val rawHandle = parts.getOrNull(1).orEmpty().trim()
    val validHandle = if (rawHandle.matches(Regex("^@[a-zA-Z0-9._]{2,30}$"))) rawHandle else ""
    return true to validHandle
  }

  fun parseStrictIgLoginResult(rawHandle: String?, pageUrl: String, hasSessionIdCookie: Boolean): Pair<Boolean, String> {
    if (!hasSessionIdCookie) return false to ""
    val u = pageUrl.lowercase().trim()
    if (u.contains("/accounts/login") || u.contains("/accounts/signup") || u.contains("/challenge/") || u.contains("/consent/")) {
      return false to ""
    }
    val candidate = rawHandle?.trim()?.trim('"')?.removePrefix("@")?.trim().orEmpty()
    val lower = candidate.lowercase()
    val validHandle = if (
      candidate.length in 2..30 &&
      !candidate.contains(" ") &&
      candidate.matches(Regex("^[a-zA-Z0-9._]{2,30}$")) &&
      lower !in RESERVED_IG_SEGMENTS
    ) {
      "@$candidate"
    } else {
      ""
    }
    return true to validHandle
  }

  fun detectAccountCollisions(
    slots: List<BrowserSlotState>,
    soloPrHint: String = "",
    soloIgHint: String = "",
  ): Map<Int, String> {
    fun normHandle(raw: String): String {
      val clean = raw.trim().lowercase().removePrefix("@")
      return if (clean.length >= 2 && clean.matches(Regex("^[a-z0-9._]{2,30}$"))) "@$clean" else ""
    }

    val warnings = mutableMapOf<Int, MutableList<String>>()
    val soloPr = normHandle(soloPrHint)
    val soloIg = normHandle(soloIgHint)

    for (slot in slots) {
      val pr = if (slot.prConnected) normHandle(slot.prAccountHint) else ""
      val ig = if (slot.igConnected) normHandle(slot.igAccountHint) else ""

      if (pr.isNotEmpty() && soloPr.isNotEmpty() && pr == soloPr) {
        warnings.getOrPut(slot.slotIndex) { mutableListOf() }.add("PR.SOCIAL $pr identique au mode Solo")
      }
      if (ig.isNotEmpty() && soloIg.isNotEmpty() && ig == soloIg) {
        warnings.getOrPut(slot.slotIndex) { mutableListOf() }.add("Instagram $ig identique au mode Solo")
      }

      for (other in slots) {
        if (other.slotIndex == slot.slotIndex) continue
        val otherPr = if (other.prConnected) normHandle(other.prAccountHint) else ""
        val otherIg = if (other.igConnected) normHandle(other.igAccountHint) else ""
        if (pr.isNotEmpty() && pr == otherPr) {
          warnings.getOrPut(slot.slotIndex) { mutableListOf() }.add("PR.SOCIAL $pr déjà utilisé sur N${other.slotIndex}")
        }
        if (ig.isNotEmpty() && ig == otherIg) {
          warnings.getOrPut(slot.slotIndex) { mutableListOf() }.add("Instagram $ig déjà utilisé sur N${other.slotIndex}")
        }
      }
    }

    return warnings.mapValues { (_, msgs) -> msgs.distinct().joinToString(" • ") }
  }
}
