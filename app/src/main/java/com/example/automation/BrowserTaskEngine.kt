package com.example.automation

import java.net.URI
import java.net.URLDecoder

enum class TaskSite(
  val label: String,
  val shortLabel: String,
  val tasksUrl: String,
  val host: String,
) {
  PR_SOCIAL("PR Social", "PR", "https://pr.social/tasks", "pr.social"),
  TURBO_ABONNES("TurboAbonnés", "Turbo", "https://app.turboabonnes.com/tasks?net=instagram", "app.turboabonnes.com"),
}

enum class SiteMode(val label: String) {
  PR_SOCIAL_ONLY("PR Social"),
  TURBO_ONLY("TurboAbonnés"),
  DUAL_ALTERNATE("Les deux (auto)"),
}

enum class IgActionType(val label: String) {
  FOLLOW("Abonnement"),
  LIKE("Like"),
  UNKNOWN("Instagram"),
}

enum class PageAlertType(val label: String) {
  NONE(""),
  CAPTCHA("Captcha détecté"),
  CLOUDFLARE("Vérification Cloudflare"),
  LOGIN_REQUIRED("Connexion requise"),
  GOOGLE_OAUTH("Connexion Google bloquée"),
  NO_TASKS("Plus de tâches disponibles"),
}

data class TaskClassification(
  val isInstagram: Boolean,
  val isBlockedNonInstagram: Boolean,
  val actionType: IgActionType,
  val reason: String,
)

/**
 * Pure-Kotlin browser URL filter, task classifier, anti-bot detector, intent:// parser,
 * and PR Social / TurboAbonnés DOM state-machine script generator.
 *
 * Designed specifically around the real PR Social & TurboAbonnés task flows:
 * - PR Social: "Tâche en cours" -> "Continuer" | Task card -> Modal sheet -> "Commencer · $..."
 *   -> "Ouvrir le profil / publication" (or instagram.com link) -> IG Lite -> "Confirmer / Vérifier"
 * - TurboAbonnés: "?net=instagram" -> "Ouvrir / Exécuter / Réaliser / Commencer" -> IG Lite
 *   -> "Vérifier / Valider / Confirmer" -> "Passer / Suivante"
 */
object BrowserTaskEngine {

  private val INSTAGRAM_HOSTS = setOf(
    "instagram.com",
    "www.instagram.com",
    "m.instagram.com",
    "instagr.am",
    "www.instagr.am",
    "ig.me",
  )

  private val NON_IG_KEYWORDS = listOf(
    "tiktok", "youtube", "youtu.be", "facebook", "fb.com", "fb.watch",
    "twitter", "x.com", "telegram", "t.me", "snapchat", "vk.com",
    "vkontakte", "twitch", "discord", "pinterest", "spotify", "soundcloud",
    "linkedin", "reddit", "likee", "kwai", "threads.net",
  )

  private val FOLLOW_KEYWORDS = listOf(
    "s'abonner", "sabonner", "abonne", "abonner", "abonnement",
    "follow", "subscribe", "suivre",
  )

  private val LIKE_KEYWORDS = listOf(
    "j'aime", "jaime", "like", "aimer", "aimé", "coeur", "cœur", "heart", "publication instagram",
  )

  private val IG_TEXT_KEYWORDS = listOf(
    "instagram", "insta", "ig.me", "reel", "reels",
  )

  private val COMMENT_KEYWORDS = listOf(
    "commentaire", "commenter", "comment",
  )

  fun normalizeCompactText(raw: String, maxLen: Int = 100): String =
    raw.replace(Regex("\\s+"), " ").trim().take(maxLen)

  fun isAllowedBrowserHost(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val host = extractHost(url) ?: return false
    return host == "pr.social" ||
      host.endsWith(".pr.social") ||
      host == "turboabonnes.com" ||
      host.endsWith(".turboabonnes.com") ||
      host.contains("cloudflare") ||
      host.contains("hcaptcha") ||
      host.contains("recaptcha")
  }

  fun isInstagramUrl(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val trimmed = url.trim()
    val lower = trimmed.lowercase()
    if (lower.startsWith("instagram://")) return true
    if (lower.startsWith("intent://")) {
      return extractInstagramUrlFromIntentUri(trimmed) != null
    }
    val host = extractHost(trimmed) ?: return false
    return host in INSTAGRAM_HOSTS || host.endsWith(".instagram.com")
  }

  fun isKnownNonInstagramExternalUrl(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    if (isInstagramUrl(url) || isAllowedBrowserHost(url)) return false
    val lower = url.lowercase()
    return NON_IG_KEYWORDS.any { lower.contains(it) }
  }

  fun isTurboWrongFilterUrl(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val l = url.lowercase()
    val isTurboTasks = l.contains("turboabonnes.com/tasks")
    return isTurboTasks && !l.contains("net=instagram")
  }

  fun extractInstagramUrlFromIntentUri(raw: String): String? {
    val trimmed = raw.trim()
    if (!trimmed.lowercase().startsWith("intent://")) return null
    val hashIdx = trimmed.indexOf("#Intent;")
    val pathPart = if (hashIdx >= 0) trimmed.substring("intent://".length, hashIdx) else trimmed.substring("intent://".length)
    val meta = if (hashIdx >= 0) trimmed.substring(hashIdx + "#Intent;".length) else ""

    val lowerMeta = meta.lowercase()
    val targetsIgPkg = lowerMeta.contains("package=com.instagram.lite") || lowerMeta.contains("package=com.instagram.android")
    val candidatePath = pathPart.trimStart('/')
    val schemeIsHttps = lowerMeta.contains("scheme=https") || lowerMeta.contains("scheme=http")

    if (candidatePath.lowercase().startsWith("instagram.com") ||
      candidatePath.lowercase().startsWith("www.instagram.com") ||
      candidatePath.lowercase().startsWith("m.instagram.com") ||
      candidatePath.lowercase().startsWith("instagr.am") ||
      candidatePath.lowercase().startsWith("ig.me")
    ) {
      return "https://$candidatePath"
    }

    if (targetsIgPkg) {
      val fbMatch = Regex("S\\.browser_fallback_url=([^;]+)").find(meta)
      if (fbMatch != null) {
        val decoded = runCatching { URLDecoder.decode(fbMatch.groupValues[1], "UTF-8") }.getOrNull()
        if (decoded != null && isInstagramUrl(decoded)) return decoded
      }
      if (candidatePath.isNotBlank() && schemeIsHttps) {
        return "https://www.instagram.com/$candidatePath"
      }
      return if (candidatePath.isNotBlank()) "https://www.instagram.com/$candidatePath" else "https://www.instagram.com/"
    }

    return null
  }

  /**
   * Resolves `intent://`, `instagram://user?username=foo`, and `l.instagram.com/?u=...`
   * links into standard `https://www.instagram.com/...` URLs so WebView never cancels navigation.
   */
  fun resolveInstagramDeepLink(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isBlank()) return null
    val lower = trimmed.lowercase()
    if (lower.startsWith("intent://")) {
      return extractInstagramUrlFromIntentUri(trimmed)?.let { normalizeInstagramTargetUrl(it) }
    }
    if (lower.startsWith("instagram://")) {
      val usernameMatch = Regex("[?&](?:username|user)=([a-zA-Z0-9._]{1,32})", RegexOption.IGNORE_CASE).find(trimmed)
      if (usernameMatch != null) {
        val uname = usernameMatch.groupValues[1].trimStart('@')
        if (uname.isNotBlank()) return "https://www.instagram.com/$uname/"
      }
      val urlMatch = Regex("[?&]u=([^&]+)", RegexOption.IGNORE_CASE).find(trimmed)
      if (urlMatch != null) {
        val decoded = runCatching { URLDecoder.decode(urlMatch.groupValues[1], "UTF-8") }.getOrNull()
        if (!decoded.isNullOrBlank() && isInstagramUrl(decoded)) return normalizeInstagramTargetUrl(decoded)
      }
      val afterScheme = trimmed.substringAfter("://").trimStart('/')
      if (afterScheme.isNotBlank() && !afterScheme.startsWith("user", ignoreCase = true) && !afterScheme.startsWith("media", ignoreCase = true)) {
        return normalizeInstagramTargetUrl("https://www.instagram.com/$afterScheme")
      }
      return InstagramWebEngine.INSTAGRAM_HOME_URL
    }
    if (lower.contains("l.instagram.com/")) {
      val uMatch = Regex("[?&]u=([^&]+)", RegexOption.IGNORE_CASE).find(trimmed)
      if (uMatch != null) {
        val decoded = runCatching { URLDecoder.decode(uMatch.groupValues[1], "UTF-8") }.getOrNull()
        if (!decoded.isNullOrBlank() && isInstagramUrl(decoded)) return normalizeInstagramTargetUrl(decoded)
      }
    }
    return if (isInstagramUrl(trimmed)) normalizeInstagramTargetUrl(trimmed) else null
  }

  /**
   * Ensures Instagram profile/media URLs keep canonical `https://www.instagram.com/.../` format
   * to avoid extra HTTP 301 redirect hops inside background WebView.
   */
  fun normalizeInstagramTargetUrl(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isBlank()) return InstagramWebEngine.INSTAGRAM_HOME_URL
    val qIdx = trimmed.indexOf('?')
    val base = if (qIdx >= 0) trimmed.substring(0, qIdx) else trimmed
    val query = if (qIdx >= 0) trimmed.substring(qIdx) else ""
    val normalizedBase = base
      .replace(Regex("^http://", RegexOption.IGNORE_CASE), "https://")
      .replace(Regex("^https://instagram\\.com", RegexOption.IGNORE_CASE), "https://www.instagram.com")
      .replace(Regex("^https://m\\.instagram\\.com", RegexOption.IGNORE_CASE), "https://www.instagram.com")
      .let { if (it.endsWith("/")) it else "$it/" }
    return normalizedBase + query
  }

  fun classifyTaskText(text: String, href: String? = null): TaskClassification {
    val combined = "${text.lowercase()} ${href.orEmpty().lowercase()}"
    if (!href.isNullOrBlank() && isKnownNonInstagramExternalUrl(href)) {
      return TaskClassification(
        isInstagram = false,
        isBlockedNonInstagram = true,
        actionType = IgActionType.UNKNOWN,
        reason = "Lien non-Instagram bloqué",
      )
    }

    val hasNonIgWord = NON_IG_KEYWORDS.any { kw -> combined.contains(kw) }
    val hasIgUrl = !href.isNullOrBlank() && isInstagramUrl(href)
    val hasIgWord = hasIgUrl || IG_TEXT_KEYWORDS.any { kw -> combined.contains(kw) }

    if (hasNonIgWord && !hasIgUrl) {
      return TaskClassification(
        isInstagram = false,
        isBlockedNonInstagram = true,
        actionType = IgActionType.UNKNOWN,
        reason = "Réseau non-Instagram détecté",
      )
    }

    val actionType = when {
      FOLLOW_KEYWORDS.any { combined.contains(it) } -> IgActionType.FOLLOW
      LIKE_KEYWORDS.any { combined.contains(it) } -> IgActionType.LIKE
      else -> IgActionType.UNKNOWN
    }

    if (!hasIgWord) {
      return TaskClassification(
        isInstagram = false,
        isBlockedNonInstagram = false,
        actionType = actionType,
        reason = "Aucune mention Instagram confirmée",
      )
    }

    return TaskClassification(
      isInstagram = true,
      isBlockedNonInstagram = false,
      actionType = actionType,
      reason = "Tâche Instagram (${actionType.label})",
    )
  }

  fun isCommentTaskText(text: String): Boolean {
    val lower = text.lowercase()
    return COMMENT_KEYWORDS.any { lower.contains(it) }
  }

  fun inferActionFromUrlAndText(url: String, taskText: String = ""): IgActionType {
    val u = url.lowercase()
    val t = taskText.lowercase()
    return when {
      u.contains("/p/") || u.contains("/reel/") || u.contains("/reels/") || u.contains("/tv/") -> IgActionType.LIKE
      LIKE_KEYWORDS.any { t.contains(it) } -> IgActionType.LIKE
      FOLLOW_KEYWORDS.any { t.contains(it) } -> IgActionType.FOLLOW
      else -> IgActionType.FOLLOW
    }
  }

  fun detectPageAlert(url: String, title: String, bodySample: String): PageAlertType {
    val u = url.lowercase()
    val t = title.lowercase()
    val b = bodySample.lowercase()

    if (b.contains("just a moment") || b.contains("cf-browser-verification") ||
      t.contains("just a moment") || b.contains("verify you are human") ||
      b.contains("vérifiez que vous êtes humain")
    ) {
      return PageAlertType.CLOUDFLARE
    }

    if (b.contains("recaptcha") || b.contains("hcaptcha") || b.contains("i'm not a robot") ||
      b.contains("je ne suis pas un robot") || b.contains("captcha")
    ) {
      return PageAlertType.CAPTCHA
    }

    if (b.contains("disallowed_useragent") || u.contains("accounts.google.com/o/oauth2")) {
      return PageAlertType.GOOGLE_OAUTH
    }

    if (u.contains("/login") || u.contains("/signin") || u.contains("/connexion") ||
      (b.contains("mot de passe") && (b.contains("se connecter") || b.contains("connexion"))) ||
      (b.contains("password") && b.contains("sign in"))
    ) {
      return PageAlertType.LOGIN_REQUIRED
    }

    if (b.contains("aucune tâche") || b.contains("aucune tache") ||
      b.contains("no tasks") || b.contains("plus de tâches") ||
      b.contains("plus de taches") || b.contains("all tasks completed") ||
      b.contains("pas de tâches") || b.contains("pas de taches")
    ) {
      return PageAlertType.NO_TASKS
    }

    return PageAlertType.NONE
  }

  fun cleanChromeUserAgent(defaultUa: String): String =
    defaultUa
      .replace("; wv", "")
      .replace(Regex("Version/[0-9.]+\\s*"), "")
      .replace(Regex("\\s{2,}"), " ")
      .trim()

  fun extractHost(url: String): String? =
    runCatching {
      val normalized = if (url.contains("://")) url else "https://$url"
      URI(normalized).host?.lowercase()?.removePrefix("www.")
    }.getOrNull()

  fun isTurboInstagramFilterUrl(url: String): Boolean {
    val l = url.lowercase()
    return l.contains("turboabonnes.com") && l.contains("net=instagram")
  }

  /**
   * One-shot JS hook injected on page start/finish so `window.open("https://instagram.com/...")`
   * immediately routes to Instagram Lite with zero polling delay!
   */
  fun buildInstantPopupHookScript(): String = """
    (function() {
      try {
        if (window.__prTurboHooked) return;
        window.__prTurboHooked = true;
        var origOpen = window.open;
        window.open = function(url, target, features) {
          try {
            var u = url ? String(url) : '';
            var lower = u.toLowerCase();
            if (u && (lower.indexOf('instagram.com') >= 0 || lower.indexOf('instagr.am') >= 0 || lower.indexOf('ig.me') >= 0 || lower.indexOf('instagram://') === 0 || lower.indexOf('intent://') === 0)) {
              if (window.PrTurboBridge && window.PrTurboBridge.onInstagramUrl) {
                window.PrTurboBridge.onInstagramUrl(u, '');
                return null;
              }
            }
          } catch (e) {}
          return origOpen ? origOpen.apply(this, arguments) : null;
        };
      } catch (e) {}
    })();
  """.trimIndent()

  /**
   * Generates a resilient, PR Social + TurboAbonnés-aware DOM state machine script.
   * Key improvements over v1:
   * - Detects active bottom-sheet/modal FIRST so it NEVER re-clicks the list card behind the sheet.
   * - Supports PR Social's exact buttons: "Continuer" (Tâche en cours), "Commencer · $...",
   *   "Ouvrir le profil / publication", "Confirmer / Vérifier / Valider".
   * - Skips "Associer un compte", "autres réseaux", nav items, and optionally comment tasks.
   * - Enforces per-signature cooldown memory passed from Kotlin so dead tasks are never spammed.
   */
  fun buildDomActionScript(
    site: TaskSite,
    phaseName: String,
    allowOpenTask: Boolean,
    allowClickVerify: Boolean,
    allowClickNext: Boolean,
    skipComments: Boolean = true,
    skippedHandlesJson: String = "[]",
    stepCooldownMs: Long = 550L,
    allowCancelTask: Boolean = false,
    allowClickReverify: Boolean = false,
    waitingForVerifyOutcome: Boolean = false,
    followOnly: Boolean = true,
    directTurboVerify: Boolean = true,
  ): String {
    val siteKey = site.name
    val skipCommentsJs = if (skipComments) "true" else "false"
    val allowCancelJs = if (allowCancelTask) "true" else "false"
    val allowReverifyJs = if (allowClickReverify) "true" else "false"
    val waitingVerifyOutcomeJs = if (waitingForVerifyOutcome) "true" else "false"
    val followOnlyJs = if (followOnly) "true" else "false"
    val directTurboVerifyJs = if (directTurboVerify && site == TaskSite.TURBO_ABONNES) "true" else "false"
    return """
      (function() {
        try {
          if (!window.PrTurboBridge) return;
          var now = Date.now();
          if (window.__prTurboClickLockUntil && now < window.__prTurboClickLockUntil) {
            return;
          }

          var url = location.href || '';
          var lowerUrl = url.toLowerCase();
          var title = document.title || '';
          var bodyText = (document.body ? document.body.innerText : '') || '';
          var sample = bodyText.slice(0, 2800);
          var skippedList = $skippedHandlesJson;

          function clean(s) {
            return String(s || '').replace(/[\u2018\u2019]/g, "'").replace(/\s+/g, ' ').trim();
          }

          function isVisible(el, allowBelowViewport) {
            if (!el || el.disabled || el.getAttribute('aria-disabled') === 'true') return false;
            var r = el.getBoundingClientRect();
            if (r.width < 16 || r.height < 16) return false;
            if (!allowBelowViewport && (r.bottom < 0 || r.top > (window.innerHeight || 900) + 20)) return false;
            var st = window.getComputedStyle(el);
            return st.visibility !== 'hidden' && st.display !== 'none' && parseFloat(st.opacity || '1') > 0.08;
          }

          function textOf(el) {
            return clean((el.innerText || el.textContent || '') + ' ' + (el.getAttribute('aria-label') || '') + ' ' + (el.getAttribute('title') || '')).toLowerCase();
          }

          function labelOf(el) {
            return clean(el.innerText || el.textContent || el.getAttribute('aria-label') || '').slice(0, 56);
          }

          function cardTextOf(el) {
            var cur = el;
            for (var i = 0; i < 4 && cur; i++) {
              var t = clean(cur.innerText || '');
              if (t.length >= 18 && t.length <= 420) return t;
              cur = cur.parentElement;
            }
            return clean(el.parentElement ? el.parentElement.innerText : '').slice(0, 300);
          }

          function findHrefInScope(el) {
            if (!el) return '';
            if (el.tagName === 'A' && el.href) return el.href;
            var closestA = el.closest && el.closest('a[href]');
            if (closestA && closestA.href) return closestA.href;
            var childA = el.querySelector && el.querySelector('a[href]');
            if (childA && childA.href) return childA.href;
            return (el.getAttribute && (el.getAttribute('data-url') || el.getAttribute('data-href') || el.getAttribute('data-link'))) || '';
          }

          function isIgHref(href) {
            var h = String(href || '').toLowerCase();
            return h.indexOf('instagram.com') >= 0 || h.indexOf('instagr.am') >= 0 || h.indexOf('ig.me') >= 0 || h.indexOf('instagram://') === 0 || h.indexOf('intent://') === 0 && h.indexOf('instagram') >= 0;
          }

          function isSkippedSig(txt) {
            var lt = String(txt || '').toLowerCase();
            for (var k = 0; k < skippedList.length; k++) {
              var sk = String(skippedList[k] || '').toLowerCase();
              if (sk && lt.indexOf(sk) >= 0) return true;
            }
            return false;
          }

          function extractHandle(txt) {
            var s = String(txt || '');
            var m = s.match(/@[a-zA-Z0-9._]{2,32}/);
            if (!m) return '';
            var raw = m[0].toLowerCase();
            if (raw.indexOf('..') >= 0) return '';
            var nextCh = s.charAt(m.index + m[0].length);
            if (nextCh === '\u2026' || nextCh === '.') return '';
            var cleaned = raw.replace(/\.+$/, '');
            return cleaned.length >= 3 ? cleaned : '';
          }

          function extractTargetHandleFromModal(modalEl, fullText) {
            // Avoid grabbing the user's own account inside the "COMPTE" cell (e.g. @joh_nan_308)
            var s = String(fullText || '');
            var ownMatch = s.match(/compte\s*[:\s]*(@[a-zA-Z0-9._]{2,32})/i);
            var ownHandle = ownMatch ? ownMatch[1].toLowerCase().replace(/\.+$/, '') : '';
            var matches = s.match(/@[a-zA-Z0-9._]{2,32}/g) || [];
            for (var hi = 0; hi < matches.length; hi++) {
              var cand = matches[hi].toLowerCase();
              if (cand.indexOf('..') >= 0) continue;
              var cleanCand = cand.replace(/\.+$/, '');
              if (cleanCand.length < 3) continue;
              if (ownHandle && cleanCand === ownHandle) continue;
              return cleanCand;
            }
            return '';
          }

          function clickWithLock(el, lockMs) {
            window.__prTurboClickLockUntil = now + (lockMs || $stepCooldownMs);
            try { el.scrollIntoView({ block: 'center', behavior: 'instant' }); } catch (e) {}
            try {
              el.dispatchEvent(new MouseEvent('pointerdown', { bubbles: true, cancelable: true }));
              el.dispatchEvent(new MouseEvent('mousedown', { bubbles: true, cancelable: true }));
              el.dispatchEvent(new MouseEvent('pointerup', { bubbles: true, cancelable: true }));
              el.dispatchEvent(new MouseEvent('mouseup', { bubbles: true, cancelable: true }));
            } catch (e) {}
            el.click();
          }

          function parseUsdAmount(raw) {
            var s = clean(raw || '');
            if (!s || s.length > 36) return -1;
            // Require explicit currency indicator ($ / USD / €) so random numbers are never mistaken for balance
            if (!/(\$|usd|€)/i.test(s)) return -1;
            var m = s.match(/(?:\$|usd\s*|€\s*)(\d{1,5}(?:[.,]\d{1,6})?)/i) ||
              s.match(/(\d{1,5}(?:[.,]\d{1,6})?)\s*(?:\$|usd|€)/i);
            if (!m) return -1;
            var v = parseFloat(m[1].replace(',', '.'));
            return (!isNaN(v) && v >= 0 && v < 100000) ? v : -1;
          }

          function isInsideTaskOrModalCard(el, activeModalEl) {
            if (activeModalEl && activeModalEl.contains(el)) return true;
            var p = el;
            for (var ci = 0; ci < 4 && p; ci++) {
              var ctx = clean(p.innerText || '').toLowerCase();
              if (ctx.length <= 280 && (
                  ctx.indexOf('places') >= 0 ||
                  ctx.indexOf('récompense') >= 0 ||
                  ctx.indexOf('recompense') >= 0 ||
                  ctx.indexOf('abonnement sur') >= 0 ||
                  ctx.indexOf('j\'aime sur') >= 0 ||
                  ctx.indexOf('commentaire') >= 0 ||
                  ctx.indexOf('commencer') >= 0
              )) {
                return true;
              }
              p = p.parentElement;
            }
            return false;
          }

          function extractBalanceUsd(activeModalEl) {
            try {
              // 1. Priority: explicit wallet / balance link anywhere outside the active modal
              var walletLinks = document.querySelectorAll('a[href*="/wallet"], a[href*="/balance"], a[href*="/portefeuille"], a[href*="/earnings"], a[href*="/funds"], a[href*="/retrait"]');
              for (var wi = 0; wi < walletLinks.length; wi++) {
                var wl = walletLinks[wi];
                if (activeModalEl && activeModalEl.contains(wl)) continue;
                var wv = parseUsdAmount(wl.innerText || wl.textContent || '');
                if (wv >= 0) return wv;
              }

              // 2. Fallback: visible top header / sticky bar (<= 120px from top), ignoring modals & task rows
              var nodes = document.querySelectorAll('header a, header button, header span, header div, a, button, span, div');
              for (var bi = 0; bi < nodes.length && bi < 240; bi++) {
                var n = nodes[bi];
                if (n.children && n.children.length > 2) continue;
                var r = n.getBoundingClientRect();
                if (r.top < 0 || r.top > 120 || r.width < 18 || r.height < 10 || r.height > 64) continue;
                if (isInsideTaskOrModalCard(n, activeModalEl)) continue;
                var txt = clean(n.innerText || n.textContent || '');
                if (txt.length > 30) continue;
                var v = parseUsdAmount(txt);
                if (v >= 0) return v;
              }
            } catch (e) {}
            return -1;
          }

          function extractModalRewardUsd(modalEl) {
            if (!modalEl) return -1;
            try {
              var mt = clean(modalEl.innerText || '');
              var rm = mt.match(/r[eé]compense\s*[:\s]*\$?\s*(\d{1,3}(?:[.,]\d{1,6}))/i) ||
                mt.match(/commencer\s*[·•:\-\s]*\$\s*(\d{1,3}(?:[.,]\d{1,6}))/i) ||
                mt.match(/\$\s*(\d{1,2}[.,]\d{2,6})/);
              if (!rm) return -1;
              var rv = parseFloat(rm[1].replace(',', '.'));
              return (!isNaN(rv) && rv > 0 && rv < 5) ? rv : -1;
            } catch (e) {}
            return -1;
          }

          function emit(evt, extra) {
            var safeModal = (typeof activeModal !== 'undefined') ? activeModal : null;
            var bal = (lowerUrl.indexOf('pr.social') >= 0 && !safeModal) ? extractBalanceUsd(safeModal) : -1;
            var rw = (safeModal && lowerUrl.indexOf('pr.social') >= 0) ? extractModalRewardUsd(safeModal) : -1;
            var payload = Object.assign({
              event: evt,
              site: '$siteKey',
              phase: '$phaseName',
              url: url,
              title: title,
              balanceUsd: bal,
              rewardUsd: rw,
              bodySample: sample.slice(0, 900)
            }, extra || {});
            window.PrTurboBridge.onDomEvent(JSON.stringify(payload));
          }

          // 0. Alerts (Cloudflare / Captcha)
          var lowerSample = clean(title + ' ' + sample).toLowerCase();
          if (lowerSample.indexOf('just a moment') >= 0 || lowerSample.indexOf('verify you are human') >= 0 || lowerSample.indexOf('cf-browser-verification') >= 0) {
            emit('alert', { alert: 'CLOUDFLARE' });
            return;
          }
          if (lowerSample.indexOf('recaptcha') >= 0 || lowerSample.indexOf('hcaptcha') >= 0 || lowerSample.indexOf('not a robot') >= 0 || lowerSample.indexOf('pas un robot') >= 0) {
            emit('alert', { alert: 'CAPTCHA' });
            return;
          }

          // 0b. TurboAbonnés countdown banner ("Prochaine tâche dans 3 s") — wait cleanly!
          if (lowerSample.indexOf('prochaine tâche dans') >= 0 || lowerSample.indexOf('prochaine tache dans') >= 0) {
            emit('countdown_wait', { label: 'Compte à rebours' });
            return;
          }

          // 0b2. Dynamic PR Social cooldown / break detection (handles separated "Une pause pour protéger vos comptes" + "Limite horaire atteinte: 50." + "20 min" pill)
          if (lowerUrl.indexOf('pr.social') >= 0) {
            var hasCdCtx = (
              lowerSample.indexOf('pause pour protéger') >= 0 ||
              lowerSample.indexOf('pause pour proteger') >= 0 ||
              lowerSample.indexOf('protéger vos comptes') >= 0 ||
              lowerSample.indexOf('proteger vos comptes') >= 0 ||
              lowerSample.indexOf('limite horaire atteinte') >= 0 ||
              lowerSample.indexOf('aucune tâche en ce moment') >= 0 ||
              lowerSample.indexOf('aucune tache en ce moment') >= 0 ||
              lowerSample.indexOf('fin du minuteur') >= 0 ||
              lowerSample.indexOf('take a break') >= 0 ||
              lowerSample.indexOf('hourly limit reached') >= 0 ||
              lowerSample.indexOf('reviens dans') >= 0 ||
              lowerSample.indexOf('revenez dans') >= 0 ||
              lowerSample.indexOf('come back in') >= 0 ||
              lowerSample.indexOf('cooldown') >= 0
            );
            if (hasCdCtx) {
              var cdText = lowerSample
                .replace(/limite\s+horaire\s+atteinte\s*[:\-]?\s*\d+\.?/gi, ' ')
                .replace(/hourly\s+limit\s+reached\s*[:\-]?\s*\d+\.?/gi, ' ')
                .replace(/il\s+y\s+a\s+\d+\s*(?:min|h|sec|s)\b/gi, ' ')
                .replace(/\b\d+\s*(?:min|h)\s+ago\b/gi, ' ');
              var cdMins = 0;
              var cdHmMatch = cdText.match(/\b(\d{1,2})\s*(?:h|hr|hrs|heure|heures)\s*(?:(\d{1,2})\s*(?:m|min|mn|minute|minutes))?\b/i);
              var cdMinMatch = cdText.match(/\b(\d{1,3})\s*(?:min|mins|mn|minute|minutes)\b/i);
              var cdHmsMatch = cdText.match(/\b(\d{1,2}):(\d{2}):(\d{2})\b/);
              var cdMsMatch = cdText.match(/\b(\d{1,2}):(\d{2})\b/);
              if (cdHmMatch) {
                var hVal = parseInt(cdHmMatch[1], 10) || 0;
                var mVal = cdHmMatch[2] ? (parseInt(cdHmMatch[2], 10) || 0) : 0;
                cdMins = (hVal * 60) + mVal;
              } else if (cdMinMatch) {
                cdMins = parseInt(cdMinMatch[1], 10) || 0;
              } else if (cdHmsMatch) {
                cdMins = ((parseInt(cdHmsMatch[1], 10) || 0) * 60) + (parseInt(cdHmsMatch[2], 10) || 0) + (((parseInt(cdHmsMatch[3], 10) || 0) > 0) ? 1 : 0);
              } else if (cdMsMatch) {
                cdMins = (parseInt(cdMsMatch[1], 10) || 0) + (((parseInt(cdMsMatch[2], 10) || 0) > 0) ? 1 : 0);
              }
              if (cdMins >= 1 && cdMins <= 720) {
                emit('pr_cooldown_detected', { minutes: cdMins, label: 'Pause PR Social (' + cdMins + ' min)' });
                return;
              }
            }
          }

          // 0c. Top banner "Toutes les places sont prises" (Turbautom feature)
          var hasPlacesTakenBanner = lowerSample.indexOf('toutes les places sont prises') >= 0 || lowerSample.indexOf('all spots taken') >= 0;

          // 1. Detect an OPEN task bottom-sheet / modal (CRITICAL for PR Social & TurboAbonnés!)
          function isRendered(el) {
            if (!el) return false;
            var r = el.getBoundingClientRect();
            if (r.width < 16 || r.height < 16) return false;
            if (r.bottom < 0 || r.top > (window.innerHeight || 900) + 20) return false;
            var st = window.getComputedStyle(el);
            return st.visibility !== 'hidden' && st.display !== 'none' && parseFloat(st.opacity || '1') > 0.08;
          }

          function hasConflictNotice(txt) {
            var s = clean(txt || '').toLowerCase();
            return s.indexOf('vous avez une tâche en cours') >= 0 ||
              s.indexOf('vous avez une tache en cours') >= 0 ||
              s.indexOf('vous avez déjà une tâche en cours') >= 0 ||
              s.indexOf('vous avez deja une tache en cours') >= 0 ||
              s.indexOf('vous avez une autre tâche en cours') >= 0 ||
              s.indexOf('vous avez une autre tache en cours') >= 0 ||
              s.indexOf('une tâche est en cours') >= 0 ||
              s.indexOf('une tache est en cours') >= 0 ||
              s.indexOf('une tâche est déjà en cours') >= 0 ||
              s.indexOf('une tache est deja en cours') >= 0 ||
              s.indexOf('tâche déjà en cours') >= 0 ||
              s.indexOf('tache deja en cours') >= 0 ||
              s.indexOf('terminez votre tâche en cours') >= 0 ||
              s.indexOf('terminez d\'abord') >= 0;
          }

          function hasAlreadyTakenNotice(txt) {
            var s = clean(txt || '').toLowerCase();
            return s.indexOf('vous avez déjà pris cette tâche') >= 0 ||
              s.indexOf('vous avez deja pris cette tache') >= 0 ||
              s.indexOf('déjà pris cette tâche') >= 0 ||
              s.indexOf('deja pris cette tache') >= 0 ||
              s.indexOf('tâche déjà prise') >= 0 ||
              s.indexOf('tache deja prise') >= 0 ||
              s.indexOf('vous avez déjà accepté cette tâche') >= 0 ||
              s.indexOf('vous avez deja accepte cette tache') >= 0 ||
              s.indexOf('vous avez déjà effectué cette tâche') >= 0 ||
              s.indexOf('vous avez deja effectue cette tache') >= 0 ||
              s.indexOf('already taken this task') >= 0;
          }

          function markLastClickedCardSkipped() {
            try {
              if (window.__prTurboLastCardMarkedAlreadyTaken) return;
              window.__prTurboLastCardMarkedAlreadyTaken = true;
              if (window.__prTurboLastClickedCardEl) {
                window.__prTurboLastClickedCardEl.__prTurboSkippedUntil = now + 90000;
              }
              if (typeof window.__prTurboLastClickedCardIdx === 'number' && window.__prTurboLastClickedCardIdx >= 0) {
                window.__prTurboSkippedSlotMap = window.__prTurboSkippedSlotMap || {};
                window.__prTurboSkippedSlotMap[String(window.__prTurboLastClickedCardIdx)] = now + 45000;
              }
            } catch (e) {}
          }

          function isResumeTaskBtnText(rawT, t) {
            return rawT === 'continuer' ||
              t === 'continuer' ||
              t.indexOf('continuer') === 0 ||
              t.indexOf('continuer la tâche') >= 0 ||
              t.indexOf('continuer la tache') >= 0 ||
              rawT === 'reprendre' ||
              t === 'reprendre' ||
              t.indexOf('reprendre') === 0 ||
              t.indexOf('ouvrir l\'autre tâche') >= 0 ||
              t.indexOf('ouvrir l\'autre tache') >= 0 ||
              t.indexOf('ouvrir la tâche en cours') >= 0 ||
              t.indexOf('ouvrir la tache en cours') >= 0 ||
              t.indexOf('ouvrir la tâche') >= 0 ||
              t.indexOf('ouvrir la tache') >= 0 ||
              t.indexOf('voir la tâche') >= 0 ||
              t.indexOf('voir la tache') >= 0 ||
              t.indexOf('aller à la tâche') >= 0 ||
              t.indexOf('aller a la tache') >= 0;
          }

          function tightBannerContext(el) {
            var cur = el;
            for (var ci = 0; ci < 3 && cur; ci++) {
              var ct = clean(cur.innerText || '');
              var cl = ct.toLowerCase();
              if (cl.indexOf('tâche en cours') >= 0 || cl.indexOf('tache en cours') >= 0 || hasConflictNotice(cl)) {
                if (ct.length <= 360) return ct;
              }
              if (ct.length >= 24 && ct.length <= 260) return ct;
              cur = cur.parentElement;
            }
            return clean(el.parentElement ? el.parentElement.innerText : '').slice(0, 220);
          }

          function findActiveModal() {
            var candidates = Array.prototype.slice.call(
              document.querySelectorAll('[role="dialog"], [role="alertdialog"], [aria-modal="true"], [data-state="open"][role], div[class*="modal"], div[class*="dialog"], div[class*="sheet"], div[class*="drawer"], div[class*="popup"]')
            ).filter(function(el) {
              if (!isRendered(el)) return false;
              var r = el.getBoundingClientRect();
              var t = clean(el.innerText || '').toLowerCase();
              var isCompactAlertBox = hasConflictNotice(t) || hasAlreadyTakenNotice(t);
              if (r.width < 200) return false;
              if (r.height < (isCompactAlertBox ? 56 : 120)) return false;
              return t.indexOf('commencer') >= 0 ||
                t.indexOf('ouvrez le profil') >= 0 ||
                t.indexOf('ouvrir le profil') >= 0 ||
                t.indexOf('ouvrir la publication') >= 0 ||
                t.indexOf('ouvrir le reel') >= 0 ||
                t.indexOf('confirmez votre') >= 0 ||
                t.indexOf('un peu trop vite') >= 0 ||
                t.indexOf('vous avez une autre tâche en cours') >= 0 ||
                hasConflictNotice(t) ||
                hasAlreadyTakenNotice(t) ||
                t.indexOf('ouvrir l\'autre tâche') >= 0 ||
                t.indexOf('ouvrir la tâche') >= 0 ||
                t.indexOf('ouvrir la tache') >= 0 ||
                t.indexOf('garder la tâche') >= 0 ||
                t.indexOf('annuler la tâche') >= 0 ||
                t.indexOf('annuler la tache') >= 0 ||
                t.indexOf('abandonner') >= 0 ||
                t.indexOf('en vérification') >= 0 ||
                t.indexOf('en verification') >= 0 ||
                t.indexOf('tâche suivante') >= 0 ||
                t.indexOf('tache suivante') >= 0 ||
                t.indexOf('vérification...') >= 0 ||
                t.indexOf('verification...') >= 0 ||
                t.indexOf('vérification…') >= 0 ||
                t.indexOf('verification…') >= 0 ||
                t.indexOf('vérifier mon abonnement') >= 0 ||
                t.indexOf('vérifier mon j\'aime') >= 0 ||
                t.indexOf('revérifier') >= 0 ||
                t.indexOf('vérifier') >= 0 ||
                t.indexOf('verifier') >= 0 ||
                t.indexOf('récompense') >= 0 ||
                t.indexOf('places restantes') >= 0;
            });
            if (candidates.length > 0) {
              candidates.sort(function(a, b) {
                var za = parseInt(window.getComputedStyle(a).zIndex || '0', 10) || 0;
                var zb = parseInt(window.getComputedStyle(b).zIndex || '0', 10) || 0;
                return zb - za;
              });
              return candidates[0];
            }
            // Fallback: detect PR Social fixed/sticky bottom sheet by unique CTA button (including DISABLED countdown/loading buttons!)
            var allBtns = Array.prototype.slice.call(document.querySelectorAll('button, a, [role="button"]')).filter(isRendered);
            var startBtn = allBtns.find(function(b) {
              var t = textOf(b);
              return (t.indexOf('commencer') >= 0 && (t.indexOf('$') >= 0 || t.indexOf('€') >= 0 || t.indexOf('dans ') >= 0 || t.length <= 32)) ||
                t.indexOf('ouvrir l\'autre tâche') >= 0 ||
                t.indexOf('ouvrir l\'autre tache') >= 0 ||
                t.indexOf('ouvrir la tâche') >= 0 ||
                t.indexOf('ouvrir la tache') >= 0 ||
                t.indexOf('continuer la tâche') >= 0 ||
                t.indexOf('continuer la tache') >= 0 ||
                t.indexOf('voir la tâche') >= 0 ||
                t.indexOf('voir la tache') >= 0 ||
                t.indexOf('garder la tâche') >= 0 ||
                t.indexOf('garder la tache') >= 0 ||
                t.indexOf('tâche suivante') >= 0 ||
                t.indexOf('tache suivante') >= 0 ||
                t.indexOf('vérification...') >= 0 ||
                t.indexOf('verification...') >= 0 ||
                t.indexOf('vérification…') >= 0 ||
                t.indexOf('verification…') >= 0 ||
                t.indexOf('revérifier') >= 0 ||
                t.indexOf('reverifier') >= 0 ||
                t.indexOf('vérifier mon abonnement') >= 0 ||
                t.indexOf('vérifier mon j\'aime') >= 0 ||
                t.indexOf('vérifier l\'abonnement') >= 0 ||
                t.indexOf('ouvrir le profil') >= 0 ||
                t.indexOf('ouvrir la publication') >= 0;
            });
            if (startBtn) {
              var p = startBtn.parentElement;
              for (var j = 0; j < 5 && p; j++) {
                var st = window.getComputedStyle(p);
                var pt = clean(p.innerText || '').toLowerCase();
                if ((st.position === 'fixed' || st.position === 'absolute') && p.getBoundingClientRect().height > 120) {
                  return p;
                }
                if ((pt.indexOf('récompense') >= 0 && pt.indexOf('places restantes') >= 0) ||
                    (pt.indexOf('en cours') >= 0 && (pt.indexOf('ouvrez le profil') >= 0 || pt.indexOf('vérifier mon abonnement') >= 0 || pt.indexOf('vérifier mon j\'aime') >= 0)) ||
                    pt.indexOf('en vérification') >= 0 ||
                    pt.indexOf('vous avez une autre tâche en cours') >= 0 ||
                    hasConflictNotice(pt) ||
                    pt.indexOf('un peu trop vite') >= 0) {
                  return p;
                }
                p = p.parentElement;
              }
            }
            // Last fallback: fixed/floating conflict or already-taken dialog/alert (even if CTA is only Fermer/OK/×)
            var conflictContainers = Array.prototype.slice.call(document.querySelectorAll('div, section, aside')).filter(function(el) {
              if (!isRendered(el)) return false;
              var st = window.getComputedStyle(el);
              if (st.position !== 'fixed' && st.position !== 'absolute') return false;
              var r = el.getBoundingClientRect();
              if (r.width < 200 || r.height < 48 || r.height > (window.innerHeight || 900) * 0.92) return false;
              var ct = clean(el.innerText || '').toLowerCase();
              return ct.length <= 900 && (hasConflictNotice(ct) || hasAlreadyTakenNotice(ct));
            });
            if (conflictContainers.length > 0) {
              conflictContainers.sort(function(a, b) {
                var aa = a.getBoundingClientRect().width * a.getBoundingClientRect().height;
                var ab = b.getBoundingClientRect().width * b.getBoundingClientRect().height;
                return aa - ab;
              });
              return conflictContainers[0];
            }
            return null;
          }

          var nonIg = ['tiktok','youtube','youtu.be','facebook','fb.com','twitter','x.com','telegram','t.me','snapchat','vk.com','twitch','discord','pinterest','spotify','soundcloud','threads.net'];
          var igWords = ['instagram','insta','ig.me','reel'];
          var forbiddenDangerWords = ['le lien ne fonctionne pas','lien ne fonctionne pas','signaler la tâche','signaler la tache','ouvrir « mes tâches »','ouvrir "mes tâches"','ouvrir « mes taches »'];
          var blockedNavWords = ['associer un compte','autres réseaux','autres reseaux','portefeuille','wallet','mes tâches','mes taches','les mieux payées','connexion','login','déconnexion','logout','profil','accueil','home','plus','aide','support','filtrer','type','tri','toutes les places','le lien ne fonctionne pas','signaler la tâche'];
          var verifyWords = ['vérifier mon abonnement','verifier mon abonnement','vérifier mon j\'aime','vérifier le like','vérifier','verifier','verify','valider','check','confirmer mon abonnement','confirmer le like','confirmer','confirm','j\'ai suivi','j\'ai aimé','j\'ai aime','terminé','termine','effectué','effectue'];
          var reverifyWords = ['revérifier','reverifier','re-vérifier','re-verifier','réessayer','reessayer'];
          var nextWords = ['tâche suivante','tache suivante','next task','suivante','suivant','passer','ignorer','skip','next'];
          var cancelWords = ['annuler la tâche','annuler la tache','annuler','abandonner','cancel'];
          var openTaskWords = ['exécuter','executer','réaliser','realiser','commencer','continuer','reprendre','ouvrir le profil','ouvrir la publication','ouvrir le reel','ouvrir le lien','ouvrir l\'autre tâche','ouvrir','open','lancer','faire','start','go','voir','perform'];

          function isForbiddenDangerBtn(t) {
            return forbiddenDangerWords.some(function(fw) { return t.indexOf(fw) >= 0; });
          }

          var activeModal = findActiveModal();
          var searchScope = activeModal || document;
          var modalText = activeModal ? clean(activeModal.innerText || '').toLowerCase() : '';
          var modalHandle = activeModal ? (extractTargetHandleFromModal(activeModal, modalText) || extractHandle(modalText)) : '';

          // Helper to get visible clickable items inside chosen scope (active modals auto-scroll CTAs into view)
          function getClickables(root) {
            var insideModal = !!activeModal && root === activeModal;
            return Array.prototype.slice.call(root.querySelectorAll('button, a, [role="button"], input[type="submit"], input[type="button"]'))
              .filter(function(el) { return isVisible(el, insideModal); });
          }

          function isDarkGreyLoadingBg(el, st) {
            var t = textOf(el);
            var isPrimaryAction = t.indexOf('commencer') >= 0 || t.indexOf('vérifier') >= 0 || t.indexOf('verifier') >= 0 ||
              t.indexOf('vérification') >= 0 || t.indexOf('verification') >= 0 || t.indexOf('revérifier') >= 0 || t.indexOf('reverifier') >= 0;
            if (!isPrimaryAction) return false;
            var bgImg = String(st.backgroundImage || '').toLowerCase();
            if (bgImg && bgImg !== 'none' && bgImg.indexOf('gradient') >= 0) return false;
            var m = String(st.backgroundColor || '').match(/rgba?\(\s*(\d+)\s*,\s*(\d+)\s*,\s*(\d+)/i);
            if (!m) return false;
            var r = parseInt(m[1], 10), g = parseInt(m[2], 10), b = parseInt(m[3], 10);
            var maxC = Math.max(r, g, b), minC = Math.min(r, g, b);
            return (maxC - minC) <= 24 && maxC >= 18 && maxC <= 115;
          }

          function isDisabledBtn(el) {
            if (!el) return false;
            if (el.disabled || el.getAttribute('aria-disabled') === 'true' || el.getAttribute('aria-busy') === 'true') return true;
            var st = window.getComputedStyle(el);
            var cls = String(el.className || '').toLowerCase();
            if (cls.indexOf('disabled') >= 0 || cls.indexOf('cursor-not-allowed') >= 0 || cls.indexOf('loading') >= 0) return true;
            if (st.pointerEvents === 'none' || st.cursor === 'wait' || st.cursor === 'progress') return true;
            if (parseFloat(st.opacity || '1') < 0.72) return true;
            if (el.querySelector && el.querySelector('[class*="spinner"], [class*="animate-spin"], svg[class*="spin"]')) return true;
            if (isDarkGreyLoadingBg(el, st)) return true;
            return false;
          }

          function extractCountdownSeconds(txt) {
            var m = String(txt || '').match(/(?:commencer|v[eé]rifier|rev[eé]rifier|patienter|réessayer|reessayer|dans|wait)\D{0,16}(\d{1,2})\s*s?\b/i);
            if (!m) return 0;
            var val = parseInt(m[1], 10);
            return (val >= 1 && val <= 60) ? val : 0;
          }

          function isReverifyButton(el) {
            var r = el.getBoundingClientRect();
            if (r.height > 120) return false;
            var t = textOf(el);
            return reverifyWords.some(function(w) { return t === w || t.indexOf(w) >= 0; });
          }

          function isVerifyButton(el) {
            var r = el.getBoundingClientRect();
            if (r.height > 120) return false;
            var t = textOf(el);
            if (t.length < 4 || t.length > 48) return false;
            if (reverifyWords.some(function(w) { return t === w || t.indexOf(w) >= 0; })) return false;
            // Ignore countdown text on verify button!
            if (/\bdans\s+\d+\s*s?\b/.test(t)) return false;
            // Ignore static instructional titles that happen to live in a clickable card
            if (t.indexOf('nous vérifions') >= 0 || t.indexOf('aucune capture') >= 0 || t === 'confirmez votre abonnement' || t === 'confirmez votre j\'aime' || t === 'confirmez votre like') return false;
            return verifyWords.some(function(w) { return t === w || t.indexOf(w) >= 0; });
          }

          function isLikeContext(txt, href) {
            var l = clean(txt || '').toLowerCase();
            var h = String(href || '').toLowerCase();
            return h.indexOf('/p/') >= 0 || h.indexOf('/reel/') >= 0 || h.indexOf('/reels/') >= 0 || h.indexOf('/tv/') >= 0 ||
              l.indexOf('j\'aime') >= 0 || l.indexOf('jaime') >= 0 || l.indexOf('like') >= 0 ||
              l.indexOf('aimer') >= 0 || l.indexOf('publication') >= 0 || l.indexOf('reel') >= 0;
          }

          var clickables = getClickables(searchScope);

          // 2. If a task modal is open, HANDLE IT EXCLUSIVELY (never click cards behind it!)
          if (activeModal) {
            var isConflictModalNow = hasConflictNotice(modalText);
            // 2a-0. Accidental cancel/report popup ("Garder la tâche" / "Ne pas annuler" / "Continuer la tâche")
            // ONLY preserve the task when we are NOT explicitly cancelling a stuck/broken task and NOT handling an active-task conflict popup.
            if (!$allowCancelJs && !isConflictModalNow) {
              var keepBtn = clickables.find(function(el) {
                var t = textOf(el);
                if (isForbiddenDangerBtn(t)) return false;
                return t.indexOf('garder la tâche') >= 0 || t.indexOf('garder la tache') >= 0 ||
                  t.indexOf('ne pas annuler') >= 0 || t.indexOf('continuer la tâche') >= 0 || t.indexOf('continuer la tache') >= 0;
              });
              if (keepBtn) {
                clickWithLock(keepBtn, 260);
                emit('modal_cta_clicked', { label: labelOf(keepBtn), handle: modalHandle });
                return;
              }
            }

            // 2a-0b. Unsupported task modal (Commentaire, Republication, Story, Partage, or Like when Follow-only!)
            var isCommentModal = modalText.indexOf('commentaire sur instagram') >= 0 ||
              modalText.indexOf('copiez le commentaire') >= 0 ||
              modalText.indexOf('plus aucun texte de commentaire') >= 0 ||
              modalText.indexOf('tous les commentaires de cette tâche') >= 0 ||
              modalText.indexOf('collez le commentaire') >= 0;
            var isUnsupportedModal = ($skipCommentsJs && isCommentModal) ||
              ($followOnlyJs && (
                isCommentModal ||
                modalText.indexOf('j\'aime sur instagram') >= 0 ||
                modalText.indexOf('like sur instagram') >= 0 ||
                modalText.indexOf('republication') >= 0 ||
                modalText.indexOf('story sur instagram') >= 0 ||
                modalText.indexOf('partage sur instagram') >= 0 ||
                modalText.indexOf('enregistrement sur instagram') >= 0 ||
                modalText.indexOf('ajoutez une capture d\'écran') >= 0 ||
                modalText.indexOf('ajoutez une capture d\'ecran') >= 0
              ));
            if (isUnsupportedModal) {
              var skipNextBtn = clickables.find(function(el) {
                var t = textOf(el);
                return !isForbiddenDangerBtn(t) && t.indexOf('mes tâches') < 0 && t.indexOf('mes taches') < 0 &&
                  nextWords.some(function(w) { return t.indexOf(w) >= 0; }) && t.length <= 36;
              });
              if (skipNextBtn) {
                clickWithLock(skipNextBtn, 300);
                emit('clicked_next', { label: labelOf(skipNextBtn), handle: modalHandle });
                return;
              }
              var skipCancelBtn = clickables.find(function(el) {
                var t = textOf(el);
                return !isForbiddenDangerBtn(t) && cancelWords.some(function(w) { return t === w || t.indexOf(w) >= 0; }) && t.length <= 28;
              });
              if (skipCancelBtn) {
                clickWithLock(skipCancelBtn, 340);
                emit('modal_closed_error', { handle: modalHandle, label: 'Tâche non supportée annulée' });
                return;
              }
              var skipCloseX = clickables.find(function(el) {
                var rawT = clean(el.innerText || el.textContent || '');
                var al = clean(el.getAttribute('aria-label') || '').toLowerCase();
                var r = el.getBoundingClientRect();
                return (rawT === '×' || rawT === 'x' || rawT === '✕' || al === 'close' || al === 'fermer') && r.width <= 64 && r.height <= 64;
              });
              if (skipCloseX) {
                clickWithLock(skipCloseX, 340);
                emit('modal_closed_error', { handle: modalHandle, label: 'Modale non supportée fermée' });
                return;
              }
            }

            // 2a-1. If we must cancel a stuck/failed/timed-out task so PR Social unblocks new tasks!
            // Never emit modal_closed_error prematurely — wait until the modal & 2-step confirm actually close!
            if ($allowCancelJs) {
              var alreadyCancelledToast = modalText.indexOf('tâche annulée') >= 0 ||
                modalText.indexOf('tache annulee') >= 0 ||
                modalText.indexOf('annulation confirmée') >= 0 ||
                modalText.indexOf('annulation effect') >= 0;
              if (alreadyCancelledToast) {
                var okCancelClose = clickables.find(function(el) {
                  var rawT = clean(el.innerText || el.textContent || '').toLowerCase();
                  var t = textOf(el);
                  var al = clean(el.getAttribute('aria-label') || '').toLowerCase();
                  return t === 'fermer' || t === 'close' || t === 'ok' || rawT === '×' || rawT === 'x' || rawT === '✕' || al === 'close' || al === 'fermer';
                });
                if (okCancelClose) clickWithLock(okCancelClose, 260);
                emit('modal_closed_error', { handle: modalHandle, label: 'Tâche annulée confirmée' });
                return;
              }
              var forcedCancel = clickables.find(function(el) {
                var t = textOf(el);
                if (isForbiddenDangerBtn(t)) return false;
                if (t.indexOf('garder') >= 0 || t.indexOf('ne pas annuler') >= 0 || t.indexOf('continuer') >= 0 || t === 'non' || t === 'retour') return false;
                if (t.length > 44) return false;
                return cancelWords.some(function(w) { return t === w || t.indexOf(w) >= 0; }) ||
                  t.indexOf('oui, annuler') >= 0 ||
                  t.indexOf('oui annuler') >= 0 ||
                  t.indexOf('confirmer l\'annulation') >= 0 ||
                  t.indexOf('confirmer annulation') >= 0 ||
                  t.indexOf('oui, abandonner') >= 0 ||
                  t === 'confirmer' ||
                  t === 'oui';
              });
              if (forcedCancel) {
                clickWithLock(forcedCancel, 450);
                emit('cancel_step_clicked', { handle: modalHandle, label: labelOf(forcedCancel) });
                return;
              }
            }

            // 2a-2. Check if modal reports an expired / full / already taken / error task
            var isAlreadyTakenModal = hasAlreadyTakenNotice(modalText) ||
              modalText.indexOf('déjà effectuée') >= 0 || modalText.indexOf('deja effectuee') >= 0;
            if (isAlreadyTakenModal ||
                modalText.indexOf('expirée') >= 0 || modalText.indexOf('expiree') >= 0 ||
                modalText.indexOf('plus de places') >= 0 || modalText.indexOf('places prises') >= 0 ||
                modalText.indexOf('toutes les places sont prises') >= 0 ||
                modalText.indexOf('indisponible') >= 0 ||
                modalText.indexOf('erreur de vérification') >= 0) {
              markLastClickedCardSkipped();
              var fullNextBtn = clickables.find(function(el) {
                var t = textOf(el);
                return !isForbiddenDangerBtn(t) && t.indexOf('mes tâches') < 0 && t.indexOf('mes taches') < 0 &&
                  nextWords.some(function(w) { return t.indexOf(w) >= 0; }) && t.length <= 36;
              });
              if (fullNextBtn) {
                clickWithLock(fullNextBtn, 280);
                if (isAlreadyTakenModal) {
                  emit('task_already_taken', { label: labelOf(fullNextBtn), handle: modalHandle });
                } else {
                  emit('places_taken', { label: labelOf(fullNextBtn), handle: modalHandle });
                  emit('clicked_next', { label: labelOf(fullNextBtn), handle: modalHandle });
                }
                return;
              }
              var cancelBtn = clickables.find(function(el) {
                var rawT = clean(el.innerText || el.textContent || '').toLowerCase();
                var t = textOf(el);
                var al = clean(el.getAttribute('aria-label') || '').toLowerCase();
                if (isForbiddenDangerBtn(t) || t.indexOf('mes tâches') >= 0 || t.indexOf('mes taches') >= 0) return false;
                return (cancelWords.some(function(w) { return t.indexOf(w) >= 0; }) ||
                  t === 'fermer' || t === 'close' || t === 'ok' || t === 'compris' || t === 'd\'accord' ||
                  rawT === '×' || rawT === 'x' || rawT === '✕' || al === 'close' || al === 'fermer') && t.length <= 28;
              });
              if (cancelBtn) {
                clickWithLock(cancelBtn, 320);
                emit(isAlreadyTakenModal ? 'task_already_taken' : 'modal_closed_error', { handle: modalHandle, label: labelOf(cancelBtn) });
                return;
              }
              if (isAlreadyTakenModal) {
                emit('task_already_taken', { handle: modalHandle, label: 'Déjà prise' });
                return;
              }
            }

            // 2a-3. Check PR Social "En vérification" SUCCESS modal & click "Tâche suivante →" INSTANTLY (never "Ouvrir « Mes tâches »")!
            var isEnVerificationModal = modalText.indexOf('en vérification') >= 0 ||
              modalText.indexOf('en verification') >= 0 ||
              modalText.indexOf('vérification réussie') >= 0 ||
              modalText.indexOf('récompense ajoutée') >= 0 ||
              modalText.indexOf('vérification prend généralement') >= 0 ||
              modalText.indexOf('ajoutée à votre solde') >= 0 ||
              modalText.indexOf('tâche validée') >= 0 ||
              modalText.indexOf('tache validee') >= 0 ||
              modalText.indexOf('abonnement confirmé') >= 0 ||
              modalText.indexOf('crédité') >= 0 ||
              modalText.indexOf('merci !') >= 0;
            if (isEnVerificationModal && !$allowCancelJs) {
              var instantNextBtn = clickables.find(function(el) {
                var t = textOf(el);
                if (isForbiddenDangerBtn(t) || t.indexOf('mes tâches') >= 0 || t.indexOf('mes taches') >= 0) return false;
                return nextWords.some(function(w) { return t.indexOf(w) >= 0; }) && t.length <= 36;
              });
              if (instantNextBtn) {
                clickWithLock(instantNextBtn, 260);
                emit('verify_confirmed', { label: labelOf(instantNextBtn), handle: modalHandle, nextClicked: true });
                return;
              }
              if ($waitingVerifyOutcomeJs) {
                emit('verify_confirmed', { label: 'En vérification', handle: modalHandle, nextClicked: false });
                return;
              }
            }

            // 2a-4. Check GREY / DISABLED / COUNTDOWN / LOADING buttons FIRST (e.g. "Commencer dans 4 s", "Vérification...")
            var renderedModalBtns = Array.prototype.slice.call(activeModal.querySelectorAll('button, a, [role="button"], input[type="submit"]')).filter(isRendered);
            var countdownBtn = renderedModalBtns.find(function(el) {
              var t = textOf(el);
              if (isForbiddenDangerBtn(t)) return false;
              var hasLoadingOrCountdown = /\bdans\s+\d+\s*s?\b/.test(t) ||
                t.indexOf('patienter') >= 0 ||
                t.indexOf('vérification en cours') >= 0 ||
                t.indexOf('vérification...') >= 0 ||
                t.indexOf('verification...') >= 0 ||
                t.indexOf('vérification…') >= 0 ||
                t.indexOf('verification…') >= 0 ||
                t.indexOf('chargement') >= 0;
              var isActionWord = t.indexOf('commencer') >= 0 || t.indexOf('vérifier') >= 0 || t.indexOf('verifier') >= 0 ||
                t.indexOf('revérifier') >= 0 || t.indexOf('reverifier') >= 0 || t.indexOf('confirmer') >= 0 || t.indexOf('ouvrir') >= 0;
              return hasLoadingOrCountdown || (isActionWord && isDisabledBtn(el));
            });
            if (countdownBtn) {
              var cdLabel = labelOf(countdownBtn);
              var secs = extractCountdownSeconds(cdLabel) || extractCountdownSeconds(modalText) || 5;
              emit('modal_countdown', { seconds: secs, label: cdLabel || 'Bouton en attente', handle: modalHandle });
              return;
            }

            // 2a-5. Check "Un peu trop vite" warning / "Revérifier" button (direct on TurboAbonnés B1 when enabled, safe wait on PR Social!)
            var hasTooFastBanner = modalText.indexOf('un peu trop vite') >= 0 || modalText.indexOf('trop rapide') >= 0 ||
              modalText.indexOf('veuillez patienter') >= 0 || modalText.indexOf('patienter quelques secondes') >= 0;
            var reverifyBtn = clickables.find(isReverifyButton);
            if (hasTooFastBanner || reverifyBtn) {
              if (($allowReverifyJs || $directTurboVerifyJs) && reverifyBtn) {
                clickWithLock(reverifyBtn, 550);
                emit('clicked_verify', { label: labelOf(reverifyBtn), handle: modalHandle, isReverify: true });
                return;
              }
              var waitSec = extractCountdownSeconds(modalText) || 5;
              emit('verify_too_fast', { seconds: waitSec, label: reverifyBtn ? labelOf(reverifyBtn) : 'Un peu trop vite', handle: modalHandle });
              return;
            }

            // 2a-6. PR Social conflict modal: "Vous avez une tâche en cours" / "Vous avez une autre tâche en cours"
            var openOtherBtn = clickables.find(function(el) {
              var t = textOf(el);
              if (isForbiddenDangerBtn(t) || t.indexOf('mes tâches') >= 0 || t.indexOf('mes taches') >= 0) return false;
              if (cancelWords.some(function(w) { return t === w || t.indexOf(w) >= 0; })) return false;
              if (t.indexOf('ouvrir l\'autre tâche') >= 0 || t.indexOf('ouvrir l\'autre tache') >= 0) return true;
              if (!isConflictModalNow) return false;
              var rawT = clean(el.innerText || el.textContent || '').toLowerCase();
              return isResumeTaskBtnText(rawT, t) || t === 'ouvrir' || t === 'voir';
            });
            if (isConflictModalNow || openOtherBtn) {
              if ($allowCancelJs) {
                var conflictCancelFirst = clickables.find(function(el) {
                  var t = textOf(el);
                  return !isForbiddenDangerBtn(t) && t.length <= 32 && cancelWords.some(function(w) { return t === w || t.indexOf(w) >= 0; });
                });
                if (conflictCancelFirst) {
                  clickWithLock(conflictCancelFirst, 480);
                  emit('cancel_step_clicked', { handle: modalHandle, label: labelOf(conflictCancelFirst) });
                  return;
                }
                if (openOtherBtn) {
                  clickWithLock(openOtherBtn, 600);
                  emit('task_in_progress_conflict', { action: 'resume_to_cancel', label: labelOf(openOtherBtn), handle: modalHandle });
                  return;
                }
              } else if (openOtherBtn) {
                clickWithLock(openOtherBtn, 650);
                emit('task_in_progress_conflict', { action: 'resume', label: labelOf(openOtherBtn), handle: modalHandle });
                return;
              }
              var conflictCancelBtn = clickables.find(function(el) {
                var t = textOf(el);
                return !isForbiddenDangerBtn(t) && t.length <= 32 && cancelWords.some(function(w) { return t === w || t.indexOf(w) >= 0; });
              });
              if (conflictCancelBtn) {
                clickWithLock(conflictCancelBtn, 480);
                emit('task_in_progress_conflict', { action: 'cancel', label: labelOf(conflictCancelBtn), handle: modalHandle });
                return;
              }
              var conflictDismissBtn = clickables.find(function(el) {
                var rawT = clean(el.innerText || el.textContent || '').toLowerCase();
                var t = textOf(el);
                var al = clean(el.getAttribute('aria-label') || '').toLowerCase();
                if (isForbiddenDangerBtn(t) || t.indexOf('mes tâches') >= 0 || t.indexOf('mes taches') >= 0) return false;
                return t === 'fermer' || t === 'close' || t === 'ok' || t === 'compris' || t === 'd\'accord' ||
                  rawT === '×' || rawT === 'x' || rawT === '✕' || al === 'close' || al === 'fermer';
              });
              if (conflictDismissBtn) {
                clickWithLock(conflictDismissBtn, 420);
                emit('task_in_progress_conflict', {
                  action: $allowCancelJs ? 'dismiss_to_cancel' : 'dismiss',
                  label: labelOf(conflictDismissBtn),
                  handle: modalHandle
                });
                return;
              }
              emit('task_in_progress_conflict', { action: 'stuck', label: 'Conflit tâche en cours bloqué', handle: modalHandle });
              return;
            }

            // 2a-7. If we are waiting for verify result and PR Social reports verification failed
            if ($waitingVerifyOutcomeJs && (modalText.indexOf('non détecté') >= 0 || modalText.indexOf('pas encore abonné') >= 0 || modalText.indexOf('vérification échouée') >= 0)) {
              emit('verify_failed', { handle: modalHandle, label: 'Non détecté' });
              return;
            }

            // 2a-8. Fast-track fresh pre-start modal ("Commencer · $..." + "PLACES RESTANTES") if phase lagged in NEXT_TASK / VERIFYING_TASK
            var isPreStartModal = modalText.indexOf('commencer') >= 0 &&
              modalText.indexOf('places restantes') >= 0 &&
              modalText.indexOf('en cours') < 0 &&
              modalText.indexOf('en vérification') < 0 &&
              modalText.indexOf('en verification') < 0 &&
              modalText.indexOf('vérifier mon abonnement') < 0 &&
              modalText.indexOf('vérifier mon j\'aime') < 0 &&
              modalText.indexOf('vérification...') < 0 &&
              modalText.indexOf('verification...') < 0 &&
              modalText.indexOf('vérification…') < 0 &&
              modalText.indexOf('verification…') < 0 &&
              !isConflictModalNow &&
              !hasAlreadyTakenNotice(modalText) &&
              modalText.indexOf('vous avez une autre tâche') < 0 &&
              modalText.indexOf('ouvrir l\'autre tâche') < 0 &&
              modalText.indexOf('ouvrir la tâche') < 0 &&
              modalText.indexOf('garder la tâche') < 0 &&
              modalText.indexOf('un peu trop vite') < 0 &&
              modalText.indexOf('revérifier') < 0;
            if (isPreStartModal && !$allowOpenTask && ($allowClickVerify || $allowClickNext) && !$waitingVerifyOutcomeJs && !$allowCancelJs) {
              emit('fresh_start_modal', { handle: modalHandle, label: 'Commencer prêt' });
              return;
            }

            // While cancelling, NEVER click Verify / Next / Commencer / Open IG — wait or escalate cleanly!
            if ($allowCancelJs) {
              emit('modal_waiting', { handle: modalHandle, modalSample: modalText.slice(0, 140), clickableCount: clickables.length });
              return;
            }

            // 2b. Verify / Confirm button ONLY when $allowClickVerify is strictly true (IG follow/like confirmed!)
            if ($allowClickVerify && !$allowCancelJs) {
              var modalVerifyBtn = clickables.find(function(el) {
                return !isForbiddenDangerBtn(textOf(el)) && isVerifyButton(el);
              });
              if (modalVerifyBtn && !$waitingVerifyOutcomeJs) {
                clickWithLock(modalVerifyBtn, 550);
                emit('clicked_verify', { label: labelOf(modalVerifyBtn), handle: modalHandle, isReverify: false });
                return;
              }
              // Next / Skip button if task already got validated
              var modalNextAfterVerify = clickables.find(function(el) {
                var t = textOf(el);
                if (isForbiddenDangerBtn(t) || t.indexOf('mes tâches') >= 0 || t.indexOf('mes taches') >= 0) return false;
                return nextWords.some(function(w) { return t.indexOf(w) >= 0; }) && t.length <= 36;
              });
              if (modalNextAfterVerify) {
                clickWithLock(modalNextAfterVerify, 280);
                emit('clicked_next', { label: labelOf(modalNextAfterVerify), handle: modalHandle });
                return;
              }
              if ($allowClickVerify) {
                emit('modal_waiting', { handle: modalHandle, modalSample: modalText.slice(0, 140), clickableCount: clickables.length });
                return;
              }
            }

            // 2c. Direct Instagram link visible inside modal (ONLY when $allowOpenTask is true AND task has already passed "Commencer"!)
            var hasActiveStartBtn = clickables.some(function(el) {
              if (isDisabledBtn(el)) return false;
              var t = textOf(el);
              return t.indexOf('commencer') >= 0 && t.indexOf('vérifier') < 0 && t.indexOf('verifier') < 0;
            });
            var mustStartFirst = (isPreStartModal || hasActiveStartBtn) && modalText.indexOf('en cours') < 0;
            if ($allowOpenTask) {
              if (!mustStartFirst) {
                var igAnchors = Array.prototype.slice.call(activeModal.querySelectorAll('a[href]')).filter(function(a) {
                  return isVisible(a) && isIgHref(a.href);
                });
                if (igAnchors.length > 0) {
                  var igUrl = igAnchors[0].href;
                  if (!modalHandle || !isSkippedSig(modalHandle)) {
                    window.__prTurboClickLockUntil = now + 700;
                    emit('ig_task_found', {
                      taskUrl: igUrl,
                      actionType: isLikeContext(modalText, igUrl) ? 'LIKE' : 'FOLLOW',
                      label: labelOf(igAnchors[0]),
                      handle: modalHandle
                    });
                    return;
                  }
                }

                // 2c-raw. Extract full Instagram URL directly from modal HTML / text / data-* attributes if present
                var rawModalHtml = String(activeModal.innerHTML || '') + ' ' + String(activeModal.innerText || '');
                var rawIgMatch = rawModalHtml.match(/https?:\/\/(?:www\.|m\.)?instagram\.com\/[a-zA-Z0-9._\-\/?=&%]+/i);
                if (rawIgMatch && (!modalHandle || !isSkippedSig(modalHandle))) {
                  var extractedRawUrl = rawIgMatch[0].replace(/["'<>),;]+$/, '');
                  var lowerExt = extractedRawUrl.toLowerCase();
                  if (lowerExt.indexOf('/accounts/') < 0 && lowerExt.length > 26) {
                    window.__prTurboClickLockUntil = now + 700;
                    emit('ig_task_found', {
                      taskUrl: extractedRawUrl,
                      actionType: isLikeContext(modalText, extractedRawUrl) ? 'LIKE' : 'FOLLOW',
                      label: 'Lien Instagram modal',
                      handle: modalHandle
                    });
                    return;
                  }
                }

                // 2c-fallback. Click PR Social's "www.instagram.com... ↗" (including truncated "www.instagram.c...") link box via its real interactive parent!
                var igLinkCandidates = Array.prototype.slice.call(activeModal.querySelectorAll('a, button, [role="button"], span, div')).filter(function(el) {
                  if (!isVisible(el) || isDisabledBtn(el)) return false;
                  var r = el.getBoundingClientRect();
                  if (r.height < 20 || r.height > 92 || r.width < 90) return false;
                  var t = textOf(el);
                  if (t.length < 10 || t.length > 80) return false;
                  if (t.indexOf('copier') >= 0 || t.indexOf('copy') >= 0 || t.indexOf('abonnement sur') >= 0 || t.indexOf('commentaire') >= 0 || t.indexOf('j\'aime sur') >= 0 || isForbiddenDangerBtn(t)) return false;
                  return t.indexOf('www.instagram.com') >= 0 ||
                    t.indexOf('instagram.com/') >= 0 ||
                    t.indexOf('www.instagram.c') >= 0 ||
                    t.indexOf('instagram.c') >= 0 ||
                    (t.indexOf('instagram') >= 0 && t.indexOf('↗') >= 0);
                });
                if (igLinkCandidates.length > 0 && (!modalHandle || !isSkippedSig(modalHandle))) {
                  igLinkCandidates.sort(function(a, b) {
                    var areaA = a.getBoundingClientRect().width * a.getBoundingClientRect().height;
                    var areaB = b.getBoundingClientRect().width * b.getBoundingClientRect().height;
                    return areaA - areaB;
                  });
                  var igLinkBox = igLinkCandidates[0];
                  var interactiveTarget = (igLinkBox.closest && igLinkBox.closest('a[href], button, [role="button"]')) || igLinkBox;
                  var directHref = findHrefInScope(interactiveTarget);
                  if (isIgHref(directHref)) {
                    window.__prTurboClickLockUntil = now + 700;
                    emit('ig_task_found', {
                      taskUrl: directHref,
                      actionType: isLikeContext(modalText, directHref) ? 'LIKE' : 'FOLLOW',
                      label: labelOf(interactiveTarget) || 'Lien Instagram',
                      handle: modalHandle
                    });
                    return;
                  }
                  clickWithLock(interactiveTarget, 420);
                  emit('modal_cta_clicked', {
                    label: labelOf(interactiveTarget) || 'Lien Instagram',
                    handle: modalHandle,
                    isIgLinkClick: true
                  });
                  return;
                }
              }

              // 2d. "Commencer · $..." / "Ouvrir le profil" / "Ouvrir la publication" / "Continuer" inside modal
              var modalCta = clickables.find(function(el) {
                if (isDisabledBtn(el)) return false;
                var t = textOf(el);
                if (t.length > 56 || t === 'x' || t === '×' || isForbiddenDangerBtn(t)) return false;
                if (t.indexOf('mes tâches') >= 0 || t.indexOf('mes taches') >= 0) return false;
                if (/\bdans\s+\d+\s*s?\b/.test(t) || t.indexOf('patienter') >= 0 || t.indexOf('vérification') >= 0 || t.indexOf('verification') >= 0) return false;
                if (cancelWords.some(function(w) { return t === w || t.indexOf(w) >= 0; }) || t === 'fermer' || t === 'close') return false;
                return t.indexOf('commencer') >= 0 ||
                  t.indexOf('ouvrir le profil') >= 0 ||
                  t.indexOf('ouvrir la publication') >= 0 ||
                  t.indexOf('ouvrir le reel') >= 0 ||
                  t.indexOf('ouvrir le lien') >= 0 ||
                  t.indexOf('continuer') >= 0 ||
                  t.indexOf('reprendre') >= 0 ||
                  t === 'ouvrir' || t.indexOf('ouvrir ') === 0 ||
                  t.indexOf('aller sur') >= 0 ||
                  t.indexOf('start') >= 0;
              });
              if (modalCta) {
                var ctaHref = findHrefInScope(modalCta);
                if (isIgHref(ctaHref)) {
                  window.__prTurboClickLockUntil = now + 650;
                  emit('ig_task_found', {
                    taskUrl: ctaHref,
                    actionType: isLikeContext(modalText, ctaHref) ? 'LIKE' : 'FOLLOW',
                    label: labelOf(modalCta),
                    handle: modalHandle
                  });
                  return;
                }
                clickWithLock(modalCta, 380);
                emit('modal_cta_clicked', { label: labelOf(modalCta), handle: modalHandle });
                return;
              }
            }

            // 2e. Next / Skip inside modal (never "Ouvrir « Mes tâches »"!)
            if ($allowClickNext) {
              var modalNext = clickables.find(function(el) {
                var t = textOf(el);
                if (isForbiddenDangerBtn(t) || t.indexOf('mes tâches') >= 0 || t.indexOf('mes taches') >= 0) return false;
                return nextWords.some(function(w) { return t.indexOf(w) >= 0; }) && t.length <= 36;
              });
              if (modalNext) {
                clickWithLock(modalNext, 280);
                emit('clicked_next', { label: labelOf(modalNext), handle: modalHandle });
                return;
              }
            }

            emit('modal_waiting', { handle: modalHandle, modalSample: modalText.slice(0, 140), clickableCount: clickables.length });
            return;
          }

          // 2f. If we were waiting for verification result and the modal just CLOSED -> SUCCESS!
          if ($waitingVerifyOutcomeJs && !$allowCancelJs) {
            emit('verify_confirmed', { label: 'Modale fermée (validée)' });
            return;
          }

          // 3. NO MODAL OPEN — Cancel stuck task (re-open via Continuer, or confirm cancel complete once modal & banner are gone)
          if ($allowCancelJs) {
            var cancelResumeBtn = clickables.find(function(el) {
              var rawT = clean(el.innerText || el.textContent || '').toLowerCase();
              var t = textOf(el);
              if (isForbiddenDangerBtn(t) || t.indexOf('mes tâches') >= 0 || t.indexOf('mes taches') >= 0) return false;
              return isResumeTaskBtnText(rawT, t);
            });
            if (cancelResumeBtn) {
              clickWithLock(cancelResumeBtn, 650);
              emit('cancel_step_clicked', { label: 'Continuer pour annuler', handle: extractHandle(tightBannerContext(cancelResumeBtn)) });
              return;
            }
            emit('modal_closed_error', { label: 'Modale annulée fermée' });
            return;
          }

          // 3b. ALWAYS check PR Social "Tâche en cours" -> "Continuer" banner even if scrolled slightly off top or in NEXT_TASK!
          if (!$allowCancelJs && !activeModal) {
            var allResumeBtns = Array.prototype.slice.call(document.querySelectorAll('button, a, [role="button"]')).filter(function(el) {
              if (!el || el.disabled || el.getAttribute('aria-disabled') === 'true') return false;
              var st = window.getComputedStyle(el);
              if (st.visibility === 'hidden' || st.display === 'none' || parseFloat(st.opacity || '1') <= 0.08) return false;
              var r = el.getBoundingClientRect();
              if (r.width < 40 || r.height < 22) return false;
              var rawT = clean(el.innerText || el.textContent || '').toLowerCase();
              var t = textOf(el);
              if (isForbiddenDangerBtn(t) || t.indexOf('mes tâches') >= 0 || t.indexOf('mes taches') >= 0) return false;
              return isResumeTaskBtnText(rawT, t);
            });
            var validBannerContinue = allResumeBtns.find(function(el) {
              var ctx = tightBannerContext(el).toLowerCase();
              if (ctx.indexOf('instagram') >= 0) return true;
              return !nonIg.some(function(nw) { return ctx.indexOf(nw) >= 0; });
            });
            if (validBannerContinue) {
              var rCtx = tightBannerContext(validBannerContinue);
              var rHandle = extractHandle(rCtx);
              clickWithLock(validBannerContinue, 650);
              emit('opening_task', {
                actionType: isLikeContext(rCtx, '') ? 'LIKE' : 'FOLLOW',
                label: 'Continuer tâche en cours',
                handle: rHandle,
                cardSample: rCtx.slice(0, 120)
              });
              return;
            }
          }

          if ($allowClickVerify) {
            var vBtn = clickables.find(isVerifyButton);
            if (vBtn) {
              clickWithLock(vBtn, 650);
              emit('clicked_verify', { label: labelOf(vBtn) });
              return;
            }
            // If PR Social closed the modal after returning from IG, click "Continuer" on "Tâche en cours" banner to re-open modal!
            var resumeBannerBtn = clickables.find(function(el) {
              var rawT = clean(el.innerText || el.textContent || '').toLowerCase();
              var t = textOf(el);
              if (isForbiddenDangerBtn(t) || t.indexOf('mes tâches') >= 0 || t.indexOf('mes taches') >= 0) return false;
              return isResumeTaskBtnText(rawT, t);
            });
            if (resumeBannerBtn) {
              clickWithLock(resumeBannerBtn, 650);
              emit('modal_cta_clicked', { label: 'Continuer pour vérifier', handle: extractHandle(tightBannerContext(resumeBannerBtn)) });
              return;
            }
          }

          // 4. Next / Skip button
          if ($allowClickNext) {
            var nBtn = clickables.find(function(el) {
              var t = textOf(el);
              return nextWords.some(function(w) { return t.indexOf(w) >= 0; }) && t.length <= 40;
            });
            if (nBtn) {
              clickWithLock(nBtn, 550);
              emit('clicked_next', { label: labelOf(nBtn) });
              return;
            }
          }

          // 5. Open task (list screen)
          if ($allowOpenTask) {
            if (hasPlacesTakenBanner) {
              emit('places_taken', { label: 'Toutes les places sont prises' });
            }

            // 5a. HIGHEST PRIORITY on PR Social: "Tâche en cours" -> "Continuer" button!
            var continueBtn = clickables.find(function(el) {
              var rawT = clean(el.innerText || el.textContent || '').toLowerCase();
              var t = textOf(el);
              if (isForbiddenDangerBtn(t) || t.indexOf('mes tâches') >= 0 || t.indexOf('mes taches') >= 0) return false;
              if (!isResumeTaskBtnText(rawT, t)) return false;
              var ctx = tightBannerContext(el).toLowerCase();
              if (ctx.indexOf('instagram') >= 0) return true;
              return !nonIg.some(function(nw) { return ctx.indexOf(nw) >= 0; });
            });
            if (continueBtn) {
              var cCtx = tightBannerContext(continueBtn);
              var cHandle = extractHandle(cCtx);
              clickWithLock(continueBtn, 650);
              emit('opening_task', {
                actionType: isLikeContext(cCtx, '') ? 'LIKE' : 'FOLLOW',
                label: 'Continuer tâche en cours',
                handle: cHandle,
                cardSample: cCtx.slice(0, 120)
              });
              return;
            }

            // 5a-bis. If PR Social shows an active-task conflict notice ("Vous avez une tâche en cours") with NO resume button on /tasks,
            // do NOT spam task cards — escalate cleanly so Kotlin can unblock via /my-tasks!
            if (hasConflictNotice(lowerSample)) {
              emit('task_in_progress_conflict', {
                action: 'banner_no_button',
                label: 'Vous avez une tâche en cours',
                handle: extractHandle(sample)
              });
              return;
            }

            // 5a-ter. If PR Social displays an inline toast/banner "Vous avez déjà pris cette tâche",
            // close it if it has a close button, mark the last clicked card skipped once per toast, and continue to another task card!
            if (hasAlreadyTakenNotice(lowerSample)) {
              var toastCandidates = Array.prototype.slice.call(document.querySelectorAll('div, section, aside, p, span, [role="alert"], [role="status"]')).filter(function(el) {
                if (!isVisible(el)) return false;
                var ct = clean(el.innerText || '').toLowerCase();
                return ct.length <= 280 && hasAlreadyTakenNotice(ct);
              });
              toastCandidates.sort(function(a, b) {
                var aa = a.getBoundingClientRect().width * a.getBoundingClientRect().height;
                var ab = b.getBoundingClientRect().width * b.getBoundingClientRect().height;
                return aa - ab;
              });
              var toastEl = toastCandidates[0];
              if (toastEl && !toastEl.__prTurboAlreadyHandled) {
                toastEl.__prTurboAlreadyHandled = true;
                markLastClickedCardSkipped();
                var toastCloseBtn = Array.prototype.slice.call(toastEl.querySelectorAll('button, a, [role="button"]')).filter(isVisible).find(function(el) {
                  var rawT = clean(el.innerText || el.textContent || '').toLowerCase();
                  var t = textOf(el);
                  var al = clean(el.getAttribute('aria-label') || '').toLowerCase();
                  return t === 'fermer' || t === 'close' || t === 'ok' || t === 'compris' ||
                    rawT === '×' || rawT === 'x' || rawT === '✕' || al === 'close' || al === 'fermer';
                });
                if (toastCloseBtn) {
                  clickWithLock(toastCloseBtn, 240);
                }
                emit('task_already_taken', {
                  label: 'Vous avez déjà pris cette tâche',
                  handle: extractHandle(toastEl.innerText || sample)
                });
                if (toastCloseBtn) return;
              }
            }

            // 5b. Direct Instagram anchor links on page (TurboAbonnés fast path)
            var directIgLinks = Array.prototype.slice.call(document.querySelectorAll('a[href]')).filter(function(a) {
              return isVisible(a) && isIgHref(a.href);
            });
            for (var d = 0; d < directIgLinks.length; d++) {
              var link = directIgLinks[d];
              var lh = link.href;
              var lcard = cardTextOf(link).toLowerCase();
              if ($skipCommentsJs && (lcard.indexOf('commentaire') >= 0 || lcard.indexOf('commenter') >= 0)) continue;
              var lhandle = extractHandle(lcard);
              if (lhandle && isSkippedSig(lhandle)) continue;
              if (isSkippedSig(lh.toLowerCase())) continue;
              var lAction = isLikeContext(lcard, lh) ? 'LIKE' : 'FOLLOW';
              if ($followOnlyJs && lAction === 'LIKE') continue;
              window.__prTurboClickLockUntil = now + 650;
              emit('ig_task_found', {
                taskUrl: lh,
                actionType: lAction,
                label: labelOf(link),
                handle: lhandle
              });
              return;
            }

            // 5c. Clickable task cards / buttons (PR Social list rows + TurboAbonnés Follow & Like cards!)
            var taskCandidates = clickables.slice();
            var extraRows = Array.prototype.slice.call(document.querySelectorAll('div[role="button"], li, article')).filter(function(el) {
              if (!isVisible(el)) return false;
              var r = el.getBoundingClientRect();
              return r.height >= 44 && r.height <= 145 && r.width >= 200;
            });
            for (var er = 0; er < extraRows.length; er++) {
              if (taskCandidates.indexOf(extraRows[er]) < 0) taskCandidates.push(extraRows[er]);
            }

            var blockedFound = 0;
            var taskCardSlotIdx = 0;
            for (var i = 0; i < taskCandidates.length; i++) {
              var el = taskCandidates[i];
              var bt = textOf(el);
              if (bt.length < 3 || bt.length > 180) continue;
              if (isForbiddenDangerBtn(bt) || blockedNavWords.some(function(bw) { return bt === bw || bt.indexOf('associer un compte') >= 0 || bt.indexOf('autres réseaux') >= 0 || bt.indexOf('autres reseaux') >= 0 || bt.indexOf('les mieux payées') >= 0; })) {
                continue;
              }
              // Skip header/nav bottom bar links
              var rect = el.getBoundingClientRect();
              if (rect.top > (window.innerHeight || 800) - 70 && bt.length < 24) continue;

              var card = clean(cardTextOf(el) + ' ' + bt).toLowerCase();
              var href = findHrefInScope(el);
              var igHref = isIgHref(href);

              var hasPrTaskPhrase =
                bt.indexOf('abonnement sur instagram') >= 0 ||
                bt.indexOf('s\'abonner sur instagram') >= 0 ||
                bt.indexOf('suivre sur instagram') >= 0 ||
                bt.indexOf('j\'aime sur instagram') >= 0 ||
                bt.indexOf('like sur instagram') >= 0 ||
                bt.indexOf('like instagram') >= 0 ||
                bt.indexOf('aimer sur instagram') >= 0 ||
                bt.indexOf('publication instagram') >= 0;
              var hasTaskMeta = bt.indexOf('places :') >= 0 || bt.indexOf('places:') >= 0 || bt.indexOf('$') >= 0 || bt.indexOf('€') >= 0;
              var looksPrSocialRow = hasPrTaskPhrase && bt.indexOf('tâches') < 0 && hasTaskMeta;
              var looksActionBtn = openTaskWords.some(function(w) { return bt.indexOf(w) >= 0; }) && bt.length <= 44;

              if (!looksPrSocialRow && !looksActionBtn && !igHref) continue;

              var isNonIg = !igHref && nonIg.some(function(nw) { return card.indexOf(nw) >= 0; });
              if (isNonIg) {
                blockedFound++;
                continue;
              }
              if ($skipCommentsJs && (card.indexOf('commentaire') >= 0 || card.indexOf('commenter') >= 0 || card.indexOf('capture') >= 0)) {
                continue;
              }
              if ($followOnlyJs && (
                card.indexOf('commentaire') >= 0 ||
                card.indexOf('commenter') >= 0 ||
                card.indexOf('republication') >= 0 ||
                card.indexOf('partage') >= 0 ||
                card.indexOf('story') >= 0 ||
                card.indexOf('enregistrement') >= 0 ||
                card.indexOf('capture') >= 0 ||
                card.indexOf('j\'aime') >= 0 ||
                card.indexOf('like') >= 0
              )) {
                continue;
              }
              if ($followOnlyJs && '$siteKey' === 'PR_SOCIAL' && !igHref &&
                  card.indexOf('abonnement sur instagram') < 0 &&
                  card.indexOf('s\'abonner sur instagram') < 0 &&
                  card.indexOf('suivre sur instagram') < 0) {
                continue;
              }
              var isIgCard = igHref || igWords.some(function(iw) { return card.indexOf(iw) >= 0; }) || (lowerUrl.indexOf('net=instagram') >= 0);
              if (!isIgCard) continue;

              var handle = extractHandle(card);
              if (handle && isSkippedSig(handle)) continue;
              if (href && isSkippedSig(href.toLowerCase())) continue;

              var actionType = isLikeContext(card, href) ? 'LIKE' : 'FOLLOW';
              if ($followOnlyJs && actionType === 'LIKE') continue;

              var curSlotIdx = taskCardSlotIdx++;
              if (el.__prTurboSkippedUntil && now < el.__prTurboSkippedUntil) continue;
              if (window.__prTurboSkippedSlotMap && window.__prTurboSkippedSlotMap[String(curSlotIdx)] && now < window.__prTurboSkippedSlotMap[String(curSlotIdx)]) continue;

              window.__prTurboLastClickedCardEl = el;
              window.__prTurboLastClickedCardIdx = curSlotIdx;
              window.__prTurboLastCardClickAt = now;
              window.__prTurboLastCardMarkedAlreadyTaken = false;

              if (igHref) {
                window.__prTurboClickLockUntil = now + 650;
                emit('ig_task_found', { taskUrl: href, actionType: actionType, label: labelOf(el), handle: handle, cardSample: card.slice(0, 120) });
                return;
              } else {
                clickWithLock(el, 380);
                emit('opening_task', { actionType: actionType, label: labelOf(el), handle: handle, cardSample: card.slice(0, 120) });
                return;
              }
            }

            emit('scan_idle', { blockedCount: blockedFound, clickableCount: clickables.length });
            return;
          }

          emit('scan_heartbeat', { clickableCount: clickables.length });
        } catch (err) {
          if (window.PrTurboBridge && window.PrTurboBridge.onJsError) {
            window.PrTurboBridge.onJsError(String(err && err.message ? err.message : err), location.href || '');
          }
        }
      })();
    """.trimIndent()
  }

  /**
   * Recovery script run on https://pr.social/my-tasks when an in-progress task blocks /tasks
   * ("Vous avez une tâche en cours"). Finds and cancels the stuck in-progress task cleanly,
   * or confirms "Aucune tâche en cours" so automation can immediately return to /tasks.
   */
  fun buildMyTasksUnblockScript(stepCooldownMs: Long = 550L): String = """
    (function() {
      try {
        if (!window.PrTurboBridge) return;
        var now = Date.now();
        if (window.__prTurboMyTasksLockUntil && now < window.__prTurboMyTasksLockUntil) return;

        function clean(s) {
          return String(s || '').replace(/[\u2018\u2019]/g, "'").replace(/\s+/g, ' ').trim();
        }
        function textOf(el) {
          return clean((el.innerText || el.textContent || '') + ' ' + (el.getAttribute('aria-label') || '')).toLowerCase();
        }
        function isVisible(el) {
          if (!el || el.disabled || el.getAttribute('aria-disabled') === 'true') return false;
          var r = el.getBoundingClientRect();
          if (r.width < 18 || r.height < 18) return false;
          if (r.bottom < 0 || r.top > (window.innerHeight || 900) + 40) return false;
          var st = window.getComputedStyle(el);
          return st.visibility !== 'hidden' && st.display !== 'none' && parseFloat(st.opacity || '1') > 0.08;
        }
        function clickEl(el, lockMs) {
          window.__prTurboMyTasksLockUntil = now + (lockMs || $stepCooldownMs);
          try { el.scrollIntoView({ block: 'center', behavior: 'instant' }); } catch (e) {}
          el.click();
        }
        function emit(evt, extra) {
          var payload = Object.assign({
            event: evt,
            url: location.href || '',
            title: document.title || ''
          }, extra || {});
          window.PrTurboBridge.onDomEvent(JSON.stringify(payload));
        }

        var bodyLower = clean(document.body ? document.body.innerText : '').toLowerCase();
        var modal = Array.prototype.slice.call(
          document.querySelectorAll('[role="dialog"], [role="alertdialog"], [aria-modal="true"], div[class*="modal"], div[class*="sheet"], div[class*="drawer"]')
        ).find(function(el) {
          if (!isVisible(el)) return false;
          var r = el.getBoundingClientRect();
          return r.width >= 200 && r.height >= 100;
        });

        if (modal) {
          var modalBtns = Array.prototype.slice.call(modal.querySelectorAll('button, a, [role="button"]')).filter(isVisible);
          var confirmCancel = modalBtns.find(function(el) {
            var t = textOf(el);
            if (t.indexOf('garder') >= 0 || t.indexOf('ne pas annuler') >= 0 || t === 'non' || t === 'fermer' || t === 'retour') return false;
            return t.indexOf('annuler la tâche') >= 0 ||
              t.indexOf('annuler la tache') >= 0 ||
              t.indexOf('oui, annuler') >= 0 ||
              t.indexOf('confirmer') >= 0 ||
              t.indexOf('abandonner') >= 0 ||
              t === 'annuler' ||
              t === 'oui';
          });
          if (confirmCancel) {
            clickEl(confirmCancel, 700);
            emit('my_tasks_unblock_step', { label: clean(confirmCancel.innerText || 'Annuler') });
            return;
          }
        }

        if (bodyLower.indexOf('aucune tâche en cours') >= 0 || bodyLower.indexOf('aucune tache en cours') >= 0) {
          emit('my_tasks_unblocked', { cleared: true, label: 'Aucune tâche en cours' });
          return;
        }

        var allBtns = Array.prototype.slice.call(document.querySelectorAll('button, a, [role="button"]')).filter(function(el) {
          if (!isVisible(el)) return false;
          var r = el.getBoundingClientRect();
          if (r.top > (window.innerHeight || 900) - 70 && textOf(el).length < 28) return false;
          return true;
        });

        // If "En cours" tab shows 0 count directly and is selected, we are done
        var zeroInProgressTab = allBtns.find(function(el) {
          var t = textOf(el);
          return /^0\s+en\s+cours$/.test(t);
        });
        if (zeroInProgressTab && bodyLower.indexOf('en cours') >= 0 && bodyLower.indexOf('aucune') >= 0) {
          emit('my_tasks_unblocked', { cleared: true, label: '0 en cours' });
          return;
        }

        // Direct cancel / abandon button on the in-progress task row
        var rowCancelBtn = allBtns.find(function(el) {
          var t = textOf(el);
          if (t.indexOf('garder') >= 0 || t.indexOf('ne pas annuler') >= 0 || t.indexOf('signaler') >= 0 || t.indexOf('lien ne fonctionne pas') >= 0) return false;
          return t.indexOf('annuler la tâche') >= 0 ||
            t.indexOf('annuler la tache') >= 0 ||
            t.indexOf('abandonner') >= 0 ||
            t === 'annuler' ||
            t === 'supprimer';
        });
        if (rowCancelBtn) {
          clickEl(rowCancelBtn, 700);
          emit('my_tasks_unblock_step', { label: clean(rowCancelBtn.innerText || 'Annuler') });
          return;
        }

        // Otherwise open the listed in-progress task ("Continuer" / "Ouvrir" / card) so its modal reveals "Annuler la tâche"
        var openRowBtn = allBtns.find(function(el) {
          var t = textOf(el);
          if (t.indexOf('tout afficher') >= 0 || t.indexOf('accueil') >= 0 || t.indexOf('mes tâches') >= 0 || t.indexOf('portefeuille') >= 0) return false;
          return t === 'continuer' || t.indexOf('continuer') === 0 || t === 'reprendre' || t.indexOf('ouvrir') === 0 || t.indexOf('voir la tâche') >= 0;
        });
        if (openRowBtn) {
          clickEl(openRowBtn, 650);
          emit('my_tasks_unblock_step', { label: clean(openRowBtn.innerText || 'Ouvrir') });
          return;
        }

        // Ensure "En cours" filter tab is selected if user landed on another tab
        var enCoursTab = allBtns.find(function(el) {
          var t = textOf(el);
          return /^\d+\s+en\s+cours$/.test(t) || t === 'en cours';
        });
        if (enCoursTab && enCoursTab.getBoundingClientRect().top < 420) {
          clickEl(enCoursTab, 650);
          emit('my_tasks_unblock_step', { label: 'Onglet En cours' });
        }
      } catch (err) {
        if (window.PrTurboBridge && window.PrTurboBridge.onJsError) {
          window.PrTurboBridge.onJsError(String(err && err.message ? err.message : err), location.href || '');
        }
      }
    })();
  """.trimIndent()
}
