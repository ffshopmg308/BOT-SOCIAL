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
    "j'aime", "jaime", "like", "aimer", "coeur", "cœur", "heart",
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
  ): String {
    val siteKey = site.name
    val skipCommentsJs = if (skipComments) "true" else "false"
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
          var sample = bodyText.slice(0, 2600);
          var skippedList = $skippedHandlesJson;

          function clean(s) {
            return String(s || '').replace(/\s+/g, ' ').trim();
          }

          function isVisible(el) {
            if (!el || el.disabled) return false;
            var r = el.getBoundingClientRect();
            if (r.width < 16 || r.height < 16) return false;
            if (r.bottom < 0 || r.top > (window.innerHeight || 900) + 20) return false;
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
            var m = String(txt || '').match(/@[a-zA-Z0-9._]{2,32}/);
            return m ? m[0].toLowerCase() : '';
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

          function emit(evt, extra) {
            var payload = Object.assign({
              event: evt,
              site: '$siteKey',
              phase: '$phaseName',
              url: url,
              title: title,
              bodySample: sample.slice(0, 900)
            }, extra || {});
            window.PrTurboBridge.onDomEvent(JSON.stringify(payload));
          }

          // 0. Alerts (Cloudflare / Captcha / Login)
          var lowerSample = (title + ' ' + sample).toLowerCase();
          if (lowerSample.indexOf('just a moment') >= 0 || lowerSample.indexOf('verify you are human') >= 0 || lowerSample.indexOf('cf-browser-verification') >= 0) {
            emit('alert', { alert: 'CLOUDFLARE' });
            return;
          }
          if (lowerSample.indexOf('recaptcha') >= 0 || lowerSample.indexOf('hcaptcha') >= 0 || lowerSample.indexOf('not a robot') >= 0 || lowerSample.indexOf('pas un robot') >= 0) {
            emit('alert', { alert: 'CAPTCHA' });
            return;
          }

          // 1. Detect an OPEN task bottom-sheet / modal (CRITICAL for PR Social!)
          function findActiveModal() {
            var candidates = Array.prototype.slice.call(
              document.querySelectorAll('[role="dialog"], [aria-modal="true"], [data-state="open"][role], div[class*="modal"], div[class*="sheet"], div[class*="drawer"]')
            ).filter(function(el) {
              if (!isVisible(el)) return false;
              var r = el.getBoundingClientRect();
              if (r.height < 140 || r.width < 220) return false;
              var t = clean(el.innerText || '').toLowerCase();
              return t.indexOf('commencer') >= 0 ||
                t.indexOf('ouvrez le profil') >= 0 ||
                t.indexOf('ouvrir le profil') >= 0 ||
                t.indexOf('confirmez votre') >= 0 ||
                t.indexOf('vérifier') >= 0 ||
                t.indexOf('verifier') >= 0 ||
                t.indexOf('instagram') >= 0 ||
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
            // Fallback: detect PR Social fixed/sticky bottom sheet by CTA button "Commencer · $"
            var allBtns = Array.prototype.slice.call(document.querySelectorAll('button, a, [role="button"]')).filter(isVisible);
            var startBtn = allBtns.find(function(b) {
              var t = textOf(b);
              return (t.indexOf('commencer') >= 0 && (t.indexOf('$') >= 0 || t.length <= 28)) ||
                t.indexOf('confirmez votre abonnement') >= 0 ||
                t.indexOf('vérifier l\'abonnement') >= 0 ||
                t.indexOf('ouvrir le profil') >= 0;
            });
            if (startBtn) {
              var p = startBtn.parentElement;
              for (var j = 0; j < 4 && p; j++) {
                var st = window.getComputedStyle(p);
                var pt = clean(p.innerText || '').toLowerCase();
                if ((st.position === 'fixed' || st.position === 'absolute') && p.getBoundingClientRect().height > 180) {
                  return p;
                }
                if (pt.indexOf('récompense') >= 0 && pt.indexOf('places restantes') >= 0) {
                  return p;
                }
                p = p.parentElement;
              }
            }
            return null;
          }

          var nonIg = ['tiktok','youtube','youtu.be','facebook','fb.com','twitter','x.com','telegram','t.me','snapchat','vk.com','twitch','discord','pinterest','spotify','soundcloud','threads.net'];
          var igWords = ['instagram','insta','ig.me','reel'];
          var blockedNavWords = ['associer un compte','autres réseaux','autres reseaux','portefeuille','wallet','mes tâches','mes taches','les mieux payées','connexion','login','déconnexion','logout','profil','accueil','home','plus','aide','support','filtrer','type','tri'];
          var verifyWords = ['vérifier','verifier','verify','valider','check','confirmer','confirm','j\'ai suivi','j\'ai aimé','j\'ai aime','terminé','termine','effectué','effectue'];
          var nextWords = ['tâche suivante','tache suivante','next task','suivante','suivant','passer','ignorer','skip','next'];
          var cancelWords = ['annuler','fermer','close','abandonner','cancel'];
          var openTaskWords = ['exécuter','executer','réaliser','realiser','commencer','continuer','reprendre','ouvrir le profil','ouvrir la publication','ouvrir le lien','ouvrir','open','lancer','faire','start','go','voir','perform'];

          var activeModal = findActiveModal();
          var searchScope = activeModal || document;
          var modalText = activeModal ? clean(activeModal.innerText || '').toLowerCase() : '';
          var modalHandle = activeModal ? extractHandle(modalText) : '';

          // Helper to get visible clickable items inside chosen scope
          function getClickables(root) {
            return Array.prototype.slice.call(root.querySelectorAll('button, a, [role="button"], input[type="submit"], input[type="button"]'))
              .filter(isVisible);
          }

          var clickables = getClickables(searchScope);

          // 2. If a task modal is open, HANDLE IT EXCLUSIVELY (never click cards behind it!)
          if (activeModal) {
            // 2a. Check if modal reports an expired / full / error task
            if (modalText.indexOf('expirée') >= 0 || modalText.indexOf('expiree') >= 0 ||
                modalText.indexOf('plus de places') >= 0 || modalText.indexOf('indisponible') >= 0 ||
                modalText.indexOf('déjà effectuée') >= 0 || modalText.indexOf('deja effectuee') >= 0 ||
                modalText.indexOf('erreur de vérification') >= 0) {
              var cancelBtn = clickables.find(function(el) {
                var t = textOf(el);
                return cancelWords.some(function(w) { return t.indexOf(w) >= 0; }) && t.length <= 28;
              });
              if (cancelBtn) {
                clickWithLock(cancelBtn, 600);
                emit('modal_closed_error', { handle: modalHandle, label: labelOf(cancelBtn) });
                return;
              }
            }

            // 2b. Direct Instagram link visible inside modal (FASTEST path to IG Lite!)
            var igAnchors = Array.prototype.slice.call(activeModal.querySelectorAll('a[href]')).filter(function(a) {
              return isVisible(a) && isIgHref(a.href);
            });
            if (igAnchors.length > 0 && ($allowOpenTask || modalText.indexOf('lien apparaît') < 0)) {
              var igUrl = igAnchors[0].href;
              var isLikeModal = modalText.indexOf('like') >= 0 || modalText.indexOf('j\'aime') >= 0 || modalText.indexOf('publication') >= 0 || igUrl.toLowerCase().indexOf('/p/') >= 0 || igUrl.toLowerCase().indexOf('/reel/') >= 0;
              var actType = isLikeModal ? 'LIKE' : 'FOLLOW';
              window.__prTurboClickLockUntil = now + 900;
              emit('ig_task_found', { taskUrl: igUrl, actionType: actType, label: labelOf(igAnchors[0]), handle: modalHandle });
              return;
            }

            // 2c. Verify / Confirm button (when returning from IG Lite OR ready to confirm)
            if ($allowClickVerify) {
              var modalVerifyBtn = clickables.find(function(el) {
                var t = textOf(el);
                return verifyWords.some(function(w) { return t.indexOf(w) >= 0; }) && t.length <= 42;
              });
              if (modalVerifyBtn) {
                clickWithLock(modalVerifyBtn, 750);
                emit('clicked_verify', { label: labelOf(modalVerifyBtn), handle: modalHandle });
                return;
              }
            }

            // 2d. "Commencer · $..." / "Ouvrir le profil" / "Continuer" / "Ouvrir" inside modal
            var modalCta = clickables.find(function(el) {
              var t = textOf(el);
              if (t.length > 52 || t === 'x' || t === '×') return false;
              if (cancelWords.some(function(w) { return t === w; })) return false;
              return t.indexOf('commencer') >= 0 ||
                t.indexOf('ouvrir le profil') >= 0 ||
                t.indexOf('ouvrir la publication') >= 0 ||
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
                var isLikeCta = modalText.indexOf('like') >= 0 || modalText.indexOf('j\'aime') >= 0 || ctaHref.toLowerCase().indexOf('/p/') >= 0 || ctaHref.toLowerCase().indexOf('/reel/') >= 0;
                window.__prTurboClickLockUntil = now + 900;
                emit('ig_task_found', { taskUrl: ctaHref, actionType: isLikeCta ? 'LIKE' : 'FOLLOW', label: labelOf(modalCta), handle: modalHandle });
                return;
              }
              clickWithLock(modalCta, 700);
              emit('modal_cta_clicked', { label: labelOf(modalCta), handle: modalHandle });
              return;
            }

            // 2e. Next / Skip inside modal
            if ($allowClickNext) {
              var modalNext = clickables.find(function(el) {
                var t = textOf(el);
                return nextWords.some(function(w) { return t.indexOf(w) >= 0; }) && t.length <= 36;
              });
              if (modalNext) {
                clickWithLock(modalNext, 550);
                emit('clicked_next', { label: labelOf(modalNext), handle: modalHandle });
                return;
              }
            }

            emit('modal_waiting', { handle: modalHandle, modalSample: modalText.slice(0, 140), clickableCount: clickables.length });
            return;
          }

          // 3. NO MODAL OPEN — Verify button (TurboAbonnés or inline PR Social verify)
          if ($allowClickVerify) {
            var vBtn = clickables.find(function(el) {
              var t = textOf(el);
              return verifyWords.some(function(w) { return t.indexOf(w) >= 0; }) && t.length <= 40;
            });
            if (vBtn) {
              clickWithLock(vBtn, 650);
              emit('clicked_verify', { label: labelOf(vBtn) });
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
            // 5a. HIGHEST PRIORITY on PR Social: "Tâche en cours" -> "Continuer" button!
            var continueBtn = clickables.find(function(el) {
              var t = textOf(el);
              if (t !== 'continuer' && t.indexOf('continuer') !== 0 && t !== 'reprendre') return false;
              var ctx = cardTextOf(el).toLowerCase();
              return !nonIg.some(function(nw) { return ctx.indexOf(nw) >= 0; });
            });
            if (continueBtn) {
              var cCtx = cardTextOf(continueBtn);
              var cHandle = extractHandle(cCtx);
              if (!cHandle || !isSkippedSig(cHandle)) {
                clickWithLock(continueBtn, 650);
                emit('opening_task', { actionType: 'FOLLOW', label: 'Continuer tâche en cours', handle: cHandle, cardSample: cCtx.slice(0, 120) });
                return;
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
              var lIsLike = lcard.indexOf('like') >= 0 || lcard.indexOf('j\'aime') >= 0 || lcard.indexOf('aimer') >= 0 || lh.toLowerCase().indexOf('/p/') >= 0 || lh.toLowerCase().indexOf('/reel/') >= 0;
              window.__prTurboClickLockUntil = now + 900;
              emit('ig_task_found', { taskUrl: lh, actionType: lIsLike ? 'LIKE' : 'FOLLOW', label: labelOf(link), handle: lhandle });
              return;
            }

            // 5c. Clickable task cards / buttons (PR Social list rows + TurboAbonnés buttons)
            var blockedFound = 0;
            for (var i = 0; i < clickables.length; i++) {
              var el = clickables[i];
              var bt = textOf(el);
              if (bt.length < 3 || bt.length > 140) continue;
              if (blockedNavWords.some(function(bw) { return bt === bw || bt.indexOf('associer un compte') >= 0 || bt.indexOf('autres réseaux') >= 0; })) {
                continue;
              }
              // Skip header/nav bottom bar links
              var tag = el.tagName;
              var rect = el.getBoundingClientRect();
              if (rect.top > (window.innerHeight || 800) - 62 && bt.length < 18) continue;

              var card = clean(cardTextOf(el) + ' ' + bt).toLowerCase();
              var href = findHrefInScope(el);
              var igHref = isIgHref(href);

              var looksPrSocialRow = (bt.indexOf('abonnement sur instagram') >= 0 || bt.indexOf('j\'aime sur instagram') >= 0 || bt.indexOf('like sur instagram') >= 0 || bt.indexOf('like instagram') >= 0) && bt.indexOf('tâches') < 0 && bt.indexOf('places :') >= 0 || bt.indexOf('abonnement sur instagram') >= 0 && bt.indexOf('$') >= 0;
              var looksActionBtn = openTaskWords.some(function(w) { return bt.indexOf(w) >= 0; }) && bt.length <= 44;

              if (!looksPrSocialRow && !looksActionBtn && !igHref) continue;

              var isNonIg = !igHref && nonIg.some(function(nw) { return card.indexOf(nw) >= 0; });
              if (isNonIg) {
                blockedFound++;
                continue;
              }
              if ($skipCommentsJs && (card.indexOf('commentaire') >= 0 || card.indexOf('commenter') >= 0)) {
                continue;
              }
              var isIgCard = igHref || igWords.some(function(iw) { return card.indexOf(iw) >= 0; }) || (lowerUrl.indexOf('net=instagram') >= 0);
              if (!isIgCard) continue;

              var handle = extractHandle(card);
              if (handle && isSkippedSig(handle)) continue;

              var isLike = card.indexOf('like') >= 0 || card.indexOf('j\'aime') >= 0 || card.indexOf('aimer') >= 0 || href.toLowerCase().indexOf('/p/') >= 0 || href.toLowerCase().indexOf('/reel/') >= 0;
              var actionType = isLike ? 'LIKE' : 'FOLLOW';

              if (igHref) {
                window.__prTurboClickLockUntil = now + 900;
                emit('ig_task_found', { taskUrl: href, actionType: actionType, label: labelOf(el), handle: handle, cardSample: card.slice(0, 120) });
                return;
              } else {
                clickWithLock(el, 650);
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
}
