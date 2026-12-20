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
 * and DOM injector script generator for PR Social & TurboAbonnés.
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
    "j'aime", "jaime", "like", "aimer", "coeur", "cœur", "heart",
  )

  private val IG_TEXT_KEYWORDS = listOf(
    "instagram", "insta", "ig.me", "reel", "reels",
  )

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

  /**
   * Safely extracts an https://www.instagram.com/... URL from an Android intent:// URI
   * without trusting arbitrary fallback packages or non-Instagram schemes.
   */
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
      // Check browser_fallback_url if present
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

    val actionType =
      when {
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
      b.contains("plus de taches") || b.contains("all tasks completed")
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
   * Generates a resilient, idempotent JS script injected into PR Social / TurboAbonnés WebView.
   * Performs strictly DOM-based detection and optional clicking based on the current phase.
   */
  fun buildDomActionScript(
    site: TaskSite,
    phaseName: String,
    allowOpenTask: Boolean,
    allowClickVerify: Boolean,
    allowClickNext: Boolean,
  ): String {
    val siteKey = site.name
    return """
      (function() {
        try {
          if (!window.PrTurboBridge) return;
          var url = location.href || '';
          var title = document.title || '';
          var bodyText = (document.body ? document.body.innerText : '') || '';
          var sample = bodyText.slice(0, 2600);

          function isVisible(el) {
            if (!el) return false;
            var r = el.getBoundingClientRect();
            if (r.width < 12 || r.height < 12) return false;
            var st = window.getComputedStyle(el);
            return st.visibility !== 'hidden' && st.display !== 'none' && parseFloat(st.opacity || '1') > 0.05;
          }

          function textOf(el) {
            return ((el.innerText || el.textContent || '') + ' ' + (el.getAttribute('aria-label') || '') + ' ' + (el.getAttribute('title') || '')).trim().toLowerCase();
          }

          function cardTextOf(el) {
            var cur = el;
            for (var i = 0; i < 4 && cur; i++) {
              var t = (cur.innerText || '').trim();
              if (t.length >= 25 && t.length <= 500) return t;
              cur = cur.parentElement;
            }
            return (el.parentElement ? (el.parentElement.innerText || '') : '').slice(0, 400);
          }

          function findHrefOf(el) {
            if (el.tagName === 'A' && el.href) return el.href;
            var a = el.closest && el.closest('a[href]');
            if (a && a.href) return a.href;
            var dataUrl = el.getAttribute && (el.getAttribute('data-url') || el.getAttribute('data-href') || el.getAttribute('data-link'));
            return dataUrl || '';
          }

          var nonIg = ['tiktok','youtube','youtu.be','facebook','fb.com','twitter','x.com','telegram','t.me','snapchat','vk.com','twitch','discord','pinterest','spotify','soundcloud','threads.net'];
          var igWords = ['instagram','insta','ig.me','reel'];

          var clickables = Array.prototype.slice.call(document.querySelectorAll('button, a, [role="button"], input[type="submit"], input[type="button"]'))
            .filter(isVisible);

          function emit(evt, extra) {
            var payload = Object.assign({
              event: evt,
              site: '$siteKey',
              phase: '$phaseName',
              url: url,
              title: title,
              bodySample: sample.slice(0, 1200)
            }, extra || {});
            window.PrTurboBridge.onDomEvent(JSON.stringify(payload));
          }

          // 1. Always check alerts (Cloudflare / Captcha / Login / Empty)
          var lowerSample = (title + ' ' + sample).toLowerCase();
          if (lowerSample.indexOf('just a moment') >= 0 || lowerSample.indexOf('verify you are human') >= 0 || lowerSample.indexOf('cf-browser-verification') >= 0) {
            emit('alert', { alert: 'CLOUDFLARE' });
            return;
          }
          if (lowerSample.indexOf('recaptcha') >= 0 || lowerSample.indexOf('hcaptcha') >= 0 || lowerSample.indexOf('not a robot') >= 0 || lowerSample.indexOf('pas un robot') >= 0) {
            emit('alert', { alert: 'CAPTCHA' });
            return;
          }

          // 2. Verify button (highest priority when returning from Instagram Lite)
          if ($allowClickVerify) {
            var verifyWords = ['vérifier', 'verifier', 'verify', 'valider', 'check', 'confirmer', 'confirm', 'terminé', 'effectué'];
            var verifyBtn = clickables.find(function(el) {
              var t = textOf(el);
              return verifyWords.some(function(w) { return t.indexOf(w) >= 0; }) && t.length <= 45;
            });
            if (verifyBtn && !verifyBtn.disabled) {
              verifyBtn.click();
              emit('clicked_verify', { label: textOf(verifyBtn).slice(0, 40) });
              return;
            }
          }

          // 3. Next / Skip task button
          if ($allowClickNext) {
            var nextWords = ['tâche suivante', 'tache suivante', 'next task', 'suivante', 'suivant', 'passer', 'ignorer', 'skip', 'next'];
            var nextBtn = clickables.find(function(el) {
              var t = textOf(el);
              return nextWords.some(function(w) { return t.indexOf(w) >= 0; }) && t.length <= 45;
            });
            if (nextBtn && !nextBtn.disabled) {
              nextBtn.click();
              emit('clicked_next', { label: textOf(nextBtn).slice(0, 40) });
              return;
            }
          }

          // 4. Open Instagram task strictly (never click non-Instagram!)
          if ($allowOpenTask) {
            var openWords = ['exécuter', 'executer', 'ouvrir', 'open', 'faire', 'start', 'go', 'voir', 'perform', 'abonne', 'follow', 'j\'aime', 'like', 'aimer'];
            var blockedFound = 0;
            for (var i = 0; i < clickables.length; i++) {
              var el = clickables[i];
              var bt = textOf(el);
              if (bt.length > 60) continue;
              var looksAction = openWords.some(function(w) { return bt.indexOf(w) >= 0; });
              var href = findHrefOf(el);
              var hrefLower = (href || '').toLowerCase();
              var isIgHref = hrefLower.indexOf('instagram.com') >= 0 || hrefLower.indexOf('ig.me') >= 0 || hrefLower.indexOf('instagr.am') >= 0;
              if (!looksAction && !isIgHref) continue;
              // Skip nav links
              if (bt === 'connexion' || bt === 'login' || bt === 'accueil' || bt === 'home' || bt === 'profil' || bt === 'profile') continue;

              var card = (cardTextOf(el) + ' ' + bt).toLowerCase();
              var isNonIg = !isIgHref && nonIg.some(function(nw) { return card.indexOf(nw) >= 0; });
              if (isNonIg) {
                blockedFound++;
                continue;
              }
              var isIgCard = isIgHref || igWords.some(function(iw) { return card.indexOf(iw) >= 0; }) || (url.toLowerCase().indexOf('net=instagram') >= 0);
              if (!isIgCard) continue;

              var isLike = card.indexOf('like') >= 0 || card.indexOf('j\'aime') >= 0 || card.indexOf('aimer') >= 0 || hrefLower.indexOf('/p/') >= 0 || hrefLower.indexOf('/reel/') >= 0;
              var actionType = isLike ? 'LIKE' : 'FOLLOW';

              if (isIgHref) {
                emit('ig_task_found', { taskUrl: href, actionType: actionType, label: bt.slice(0, 40), cardSample: card.slice(0, 120) });
                return;
              } else if (!el.disabled) {
                emit('opening_task', { actionType: actionType, label: bt.slice(0, 40), cardSample: card.slice(0, 120) });
                el.click();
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
}
