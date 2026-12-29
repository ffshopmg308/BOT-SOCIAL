package com.example.multiaccount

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

/**
 * Guarantees 100% storage isolation between Solo ("Default") and Multi-Account slots (N1..N4).
 *
 * Primary mechanism: AndroidX WebKit `ProfileStore` (`prturbo_slot_1..4`), giving each slot its
 * own Chromium profile (cookies, localStorage, sessionStorage, IndexedDB, ServiceWorkers, HTTP cache)
 * inside the app process while drastically saving RAM vs 4 Chromium browser processes.
 *
 * Fallback mechanism: When `WebViewFeature.MULTI_PROFILE` is unavailable on older WebView builds,
 * the legacy `:slot_n1..:slot_n4` process-isolated Activities/Services + `WebView.setDataDirectorySuffix`
 * are used alongside complete disk/WebStorage cleanup.
 */
object SlotIsolationManager {

  private const val PROFILE_PREFIX = "prturbo_slot_"
  private val RESERVED_IG_SEGMENTS = setOf(
    "instagram", "accueil", "home", "explore", "reels", "messages", "direct",
    "notifications", "create", "creer", "créer", "profile", "profil",
    "search", "recherche", "more", "plus", "settings", "parametres", "paramètres",
    "accounts", "challenge", "privacy", "about", "help", "login", "signin",
  )

  fun profileNameForSlot(slotIndex: Int): String {
    val clamped = slotIndex.coerceIn(1, MultiAccountHubState.MAX_SLOTS)
    return "$PROFILE_PREFIX$clamped"
  }

  fun isMultiProfileSupported(): Boolean =
    runCatching { WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) }.getOrDefault(false)

  fun isolationModeLabel(slotIndex: Int = 1): String =
    if (isMultiProfileSupported()) {
      "Profil isolé (${profileNameForSlot(slotIndex)})"
    } else {
      "Processus isolé (:slot_n${slotIndex.coerceIn(1, MultiAccountHubState.MAX_SLOTS)})"
    }

  /**
   * Binds [webView] to its dedicated isolated profile BEFORE any `loadUrl()` call, disables
   * Android Autofill & legacy form history so credentials never bleed across slots, and returns
   * the slot's isolated [CookieManager].
   */
  fun bindWebViewToSlot(webView: WebView, slotIndex: Int): CookieManager {
    val profileName = profileNameForSlot(slotIndex)
    if (isMultiProfileSupported()) {
      runCatching { WebViewCompat.setProfile(webView, profileName) }
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      runCatching {
        webView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
      }
    }
    runCatching {
      @Suppress("DEPRECATION")
      webView.settings.saveFormData = false
    }
    val cm = getCookieManagerForSlot(slotIndex)
    runCatching {
      cm.setAcceptCookie(true)
      cm.setAcceptThirdPartyCookies(webView, true)
    }
    return cm
  }

  fun getCookieManagerForSlot(slotIndex: Int): CookieManager {
    if (isMultiProfileSupported()) {
      val profileCm = runCatching {
        ProfileStore.getInstance().getOrCreateProfile(profileNameForSlot(slotIndex)).cookieManager
      }.getOrNull()
      if (profileCm != null) return profileCm
    }
    return CookieManager.getInstance()
  }

  fun getWebStorageForSlot(slotIndex: Int): WebStorage {
    if (isMultiProfileSupported()) {
      val profileStorage = runCatching {
        ProfileStore.getInstance().getOrCreateProfile(profileNameForSlot(slotIndex)).webStorage
      }.getOrNull()
      if (profileStorage != null) return profileStorage
    }
    return WebStorage.getInstance()
  }

  fun flushSlotCookies(slotIndex: Int) {
    runCatching { getCookieManagerForSlot(slotIndex).flush() }
  }

  fun hasInstagramSessionCookie(slotIndex: Int): Boolean {
    val cm = getCookieManagerForSlot(slotIndex)
    val cookies = runCatching { cm.getCookie("https://www.instagram.com").orEmpty() }.getOrDefault("")
    return cookies.split(";").any { part ->
      val trimmed = part.trim()
      trimmed.startsWith("sessionid=") && trimmed.removePrefix("sessionid=").isNotBlank()
    }
  }

  fun hasPrCookies(slotIndex: Int): Boolean {
    val cm = getCookieManagerForSlot(slotIndex)
    val cookies = runCatching { cm.getCookie("https://pr.social").orEmpty() }.getOrDefault("")
    return cookies.isNotBlank()
  }

  /**
   * Atomically destroys active WebViews holding the slot profile and wipes ALL storage:
   * cookies, session cookies, localStorage, IndexedDB, WebStorage, HTTP cache, form data,
   * and the entire WebView `Profile` (or fallback `app_webview_slot_nX` directory).
   */
  fun wipeSlotStorageCompletely(
    context: Context,
    slotIndex: Int,
    webViewsToDestroy: List<WebView> = emptyList(),
    onComplete: (() -> Unit)? = null,
  ) {
    val idx = slotIndex.coerceIn(1, MultiAccountHubState.MAX_SLOTS)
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
        val name = profileNameForSlot(idx)
        val deleted = store.deleteProfile(name)
        if (!deleted) {
          // Ensure any leftover profile storage is cleared if Chromium delayed file unlock.
          runCatching { store.getProfile(name)?.webStorage?.deleteAllData() }
          runCatching {
            store.getProfile(name)?.cookieManager?.let { pcm ->
              pcm.removeAllCookies { pcm.flush() }
            }
          }
        }
      }
    }

    // Also remove any legacy `:slot_nX` data directory if it exists on disk.
    runCatching {
      val dataDir = context.applicationInfo?.dataDir?.let(::File) ?: context.filesDir.parentFile
      if (dataDir != null) {
        val suffixDir = File(dataDir, "app_webview_slot_n$idx")
        if (suffixDir.exists()) suffixDir.deleteRecursively()
        val cacheSuffixDir = File(dataDir, "cache/WebView_slot_n$idx")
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

  /**
   * Pure parser verifying strict PR.SOCIAL authentication signal. Rejects login URLs and
   * unauthenticated landing pages.
   */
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

  /**
   * Pure parser verifying strict Instagram authentication. Requires an actual `sessionid` cookie
   * AND non-login/challenge page URL.
   */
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

  /**
   * Detects duplicate PR.SOCIAL or Instagram account handles across slots N1..N4 (and optional Solo hints)
   * so users immediately notice if they accidentally logged the same account twice.
   */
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
