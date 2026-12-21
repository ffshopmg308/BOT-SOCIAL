package com.example.automation

/**
 * Pure-Kotlin Instagram Web DOM automation script generator.
 * Runs 100% inside PR-Turbo's persistent Instagram WebView tab — zero external IG Lite app switch needed!
 *
 * Handles:
 * - Follow ("S'abonner", "Suivre", "Suivre en retour", "Follow", "Follow back", "Seguir")
 * - Like ("J'aime", "Like", "Aimer", "Me gusta", "Curtir" + largest SVG heart aria-label)
 * - Auto-switches to LIKE when the loaded Instagram URL is a post/reel (/p/, /reel/, /reels/, /tv/)
 * - Strict anti-unfollow ("Suivi(e)", "Suivi", "Suivie", "Abonné(e)", "Abonnée", "Abonné", "Followed", "Following", "Requested", "Demandé", "En attente", "Siguiendo", "Seguindo")
 * - Strict anti-unlike ("Je n'aime plus", "Unlike", "Retirer le j'aime", "Ya no me gusta", "Descurtir")
 * - Login wall, Action blocked (auto-pause), Page unavailable (skip), popup dismissal
 * - Explicitly ignores and never clicks "Utiliser Instagram Lite" promo banners
 */
object InstagramWebEngine {

  const val INSTAGRAM_HOME_URL = "https://www.instagram.com/"

  fun buildInstagramActionScript(
    actionType: IgActionType,
    stepCooldownMs: Long = 350L,
    verifyOnly: Boolean = false,
  ): String {
    val actionName = actionType.name
    val verifyOnlyJs = if (verifyOnly) "true" else "false"
    return """
      (function() {
        try {
          if (!window.PrTurboBridge || !window.PrTurboBridge.onInstagramDomEvent) return;
          var now = Date.now();
          if (window.__prIgLockUntil && now < window.__prIgLockUntil) return;

          var url = location.href || '';
          var lowerUrl = url.toLowerCase();
          var bodyText = (document.body ? document.body.innerText : '') || '';
          var sample = bodyText.replace(/\s+/g, ' ').trim().slice(0, 2000);
          var lowerSample = sample.replace(/[\u2018\u2019]/g, "'").toLowerCase();

          var isMediaUrl = lowerUrl.indexOf('/p/') >= 0 ||
            lowerUrl.indexOf('/reel/') >= 0 ||
            lowerUrl.indexOf('/reels/') >= 0 ||
            lowerUrl.indexOf('/tv/') >= 0;
          var effectiveAction = isMediaUrl ? 'LIKE' : '$actionName';

          function emit(evt, extra) {
            var payload = Object.assign({
              event: evt,
              actionType: effectiveAction,
              url: url,
              sample: sample.slice(0, 220)
            }, extra || {});
            window.PrTurboBridge.onInstagramDomEvent(JSON.stringify(payload));
          }

          function clean(s) {
            return String(s || '').replace(/[\u2018\u2019]/g, "'").replace(/\s+/g, ' ').trim().toLowerCase();
          }

          function isVisible(el) {
            if (!el || el.disabled || el.getAttribute('aria-disabled') === 'true') return false;
            var r = el.getBoundingClientRect();
            if (r.width < 12 || r.height < 12) return false;
            var st = window.getComputedStyle(el);
            return st.visibility !== 'hidden' && st.display !== 'none' && parseFloat(st.opacity || '1') > 0.08;
          }

          function isPromoIgLite(t) {
            return t.indexOf('utiliser instagram lite') >= 0 ||
              t.indexOf('ouvrir dans instagram') >= 0 ||
              t.indexOf('use instagram lite') >= 0 ||
              t.indexOf('open in instagram') >= 0 ||
              t.indexOf('open app') >= 0 ||
              t.indexOf('ouvrir l\'application') >= 0 ||
              t.indexOf('obtenir l\'application') >= 0 ||
              t.indexOf('get the app') >= 0 ||
              t.indexOf('télécharger l\'application') >= 0;
          }

          function triggerClick(el) {
            window.__prIgLockUntil = now + $stepCooldownMs;
            try { el.scrollIntoView({ block: 'center', behavior: 'instant' }); } catch (e) {}
            try {
              el.dispatchEvent(new PointerEvent('pointerdown', { bubbles: true, cancelable: true }));
              el.dispatchEvent(new MouseEvent('mousedown', { bubbles: true, cancelable: true }));
              el.dispatchEvent(new PointerEvent('pointerup', { bubbles: true, cancelable: true }));
              el.dispatchEvent(new MouseEvent('mouseup', { bubbles: true, cancelable: true }));
            } catch (e) {}
            el.click();
          }

          // 0. Dismiss common Instagram mobile web popups ("Pas maintenant", cookies, etc.) — NEVER click "Utiliser Instagram Lite"!
          var allBtns = Array.prototype.slice.call(document.querySelectorAll('button, [role="button"], a[role="button"]')).filter(isVisible);
          var dismissPopupWords = ['pas maintenant', 'not now', 'continuer sur le web', 'continue on web', 'plus tard', 'autoriser tous les cookies', 'allow all cookies', 'accepter tout', 'refuser les cookies optionnels'];
          var popupBtn = allBtns.find(function(b) {
            var t = clean(b.innerText || b.getAttribute('aria-label') || '');
            if (isPromoIgLite(t)) return false;
            return t.length >= 4 && t.length <= 42 && dismissPopupWords.some(function(w) { return t === w || t.indexOf(w) >= 0; });
          });
          if (popupBtn) {
            triggerClick(popupBtn);
            emit('ig_popup_dismissed', { label: clean(popupBtn.innerText || popupBtn.getAttribute('aria-label')) });
            return;
          }

          // 1. Login wall detection (user logs in ONCE in the Instagram tab!)
          if (lowerUrl.indexOf('/accounts/login') >= 0 ||
              lowerUrl.indexOf('/accounts/emailsignup') >= 0 ||
              lowerUrl.indexOf('/challenge/') >= 0 ||
              ((lowerSample.indexOf('se connecter') >= 0 || lowerSample.indexOf('log in') >= 0) &&
               (lowerSample.indexOf('mot de passe') >= 0 || lowerSample.indexOf('password') >= 0 || !!document.querySelector('input[type="password"]')))) {
            emit('ig_login_required', { reason: 'Connexion Instagram requise dans l\'onglet IG' });
            return;
          }

          // 2a. Action blocked / rate-limit detection (AUTO-PAUSE to protect account like PR BOT v0.1.2!)
          var blockWords = [
            'action bloquée', 'action blocked', 'try again later',
            'réessayez plus tard', 'reessayez plus tard', 'nous limitons',
            'we restrict', 'compte suspendu', 'account suspended',
            'temporairement bloqué', 'temporarily blocked'
          ];
          for (var bk = 0; bk < blockWords.length; bk++) {
            if (lowerSample.indexOf(blockWords[bk]) >= 0) {
              emit('ig_action_blocked', { reason: 'Alerte Instagram : ' + blockWords[bk] });
              return;
            }
          }

          // 2b. Unavailable / deleted profile or post (skip cleanly & move on!)
          var errorWords = [
            'cette page n\'est pas disponible', 'désolé, cette page', 'page isn\'t available',
            'sorry, this page', 'utilisateur introuvable', 'user not found',
            'esta página no está disponible', 'link you followed may be broken'
          ];
          for (var e = 0; e < errorWords.length; e++) {
            if (lowerSample.indexOf(errorWords[e]) >= 0) {
              emit('ig_error', { reason: 'Instagram : ' + errorWords[e] });
              return;
            }
          }

          // 3. Action logic
          if (effectiveAction === 'LIKE') {
            var alreadyLikeWords = ['je n\'aime plus', 'unlike', 'retirer le j\'aime', 'ne plus aimer', 'ya no me gusta', 'descurtir', 'déjà aimé', 'liked'];
            var likeWords = ['j\'aime', 'jaime', 'like', 'aimer', 'me gusta', 'curtir'];

            // Check SVG hearts first (most accurate on instagram.com mobile web!)
            var svgs = Array.prototype.slice.call(document.querySelectorAll('svg[aria-label]'));
            var mainAlreadyHeart = null;
            var mainLikeCandidates = [];
            for (var s = 0; s < svgs.length; s++) {
              var svg = svgs[s];
              var al = clean(svg.getAttribute('aria-label'));
              if (!al) continue;
              var rSvg = svg.getBoundingClientRect();
              if (rSvg.width < 14 || rSvg.height < 14) continue;
              if (alreadyLikeWords.some(function(w) { return al === w || al.indexOf(w) >= 0; })) {
                if (!mainAlreadyHeart || rSvg.width >= mainAlreadyHeart.rect.width) {
                  mainAlreadyHeart = { svg: svg, rect: rSvg, label: al };
                }
              } else if (likeWords.some(function(w) { return al === w; })) {
                var btnWrap = svg.closest('button, [role="button"], div[tabindex]') || svg.parentElement;
                if (btnWrap && isVisible(btnWrap)) {
                  mainLikeCandidates.push({ btn: btnWrap, rect: rSvg, label: al });
                }
              }
            }
            // Prefer the biggest post heart (24px) over mini comment hearts (12-16px)
            if (mainAlreadyHeart && mainAlreadyHeart.rect.width >= 18) {
              emit('ig_already_done', { reason: 'Déjà liké (cœur actif)' });
              return;
            }
            if (mainLikeCandidates.length > 0) {
              mainLikeCandidates.sort(function(a, b) {
                return (b.rect.width * b.rect.height) - (a.rect.width * a.rect.height);
              });
              var chosenLike = mainLikeCandidates[0];
              if ($verifyOnlyJs) {
                emit('ig_loading', { reason: 'Vérification du like en cours…' });
                return;
              }
              triggerClick(chosenLike.btn);
              emit('ig_clicked', { label: chosenLike.label || 'J\'aime' });
              return;
            }
            // Fallback button text search
            var alreadyLikeBtn = allBtns.find(function(b) {
              var t = clean(b.innerText || b.getAttribute('aria-label') || '');
              return t.length <= 28 && !isPromoIgLite(t) && alreadyLikeWords.some(function(w) { return t === w || t.indexOf(w) >= 0; });
            });
            if (alreadyLikeBtn) {
              emit('ig_already_done', { reason: 'Déjà liké' });
              return;
            }
            var likeBtn = allBtns.find(function(b) {
              var t = clean(b.innerText || b.getAttribute('aria-label') || '');
              if (isPromoIgLite(t) || t.indexOf('comment') >= 0 || t.indexOf('partag') >= 0 || t.indexOf('share') >= 0) return false;
              return likeWords.some(function(w) { return t === w; });
            });
            if (likeBtn) {
              if ($verifyOnlyJs) {
                emit('ig_loading', { reason: 'Attente confirmation like…' });
                return;
              }
              triggerClick(likeBtn);
              emit('ig_clicked', { label: clean(likeBtn.innerText || likeBtn.getAttribute('aria-label')) });
              return;
            }
            emit('ig_loading', { reason: 'Chargement du bouton J\'aime…' });
            return;
          }

          // FOLLOW (default for profiles)
          var alreadyFollowWords = [
            'suivi(e)', 'suivie', 'suivi', 'abonne(e)', 'abonné(e)', 'abonnee', 'abonnée',
            'abonné', 'abonne', 'followed', 'following', 'demandé', 'demande', 'demandée', 'requested',
            'en attente', 'se désabonner', 'unfollow', 'siguiendo', 'seguindo'
          ];
          var followWords = ['s\'abonner', 'sabonner', 'suivre en retour', 'suivre', 'follow back', 'follow', 'seguir'];

          function isAlreadyFollowingLabel(t) {
            if (!t || t.length < 4 || t.length > 28) return false;
            // Ignore profile stats counter like "4 567 suivi(e)s" or "319 k followers"
            if (/\d/.test(t) || t.indexOf('suivi(e)s') >= 0 || t.indexOf('suivis') >= 0 || t.indexOf('abonnés') >= 0 || t.indexOf('abonnes') >= 0 || t.indexOf('followers') >= 0) {
              return false;
            }
            return alreadyFollowWords.some(function(w) {
              return t === w || t.indexOf(w + ' ') === 0;
            });
          }

          function isFollowActionLabel(t) {
            if (!t || t.length < 4 || t.length > 22) return false;
            if (isPromoIgLite(t)) return false;
            if (/\d/.test(t) || t.indexOf('suivi') >= 0 || t.indexOf('abonnés') >= 0 || t.indexOf('abonnes') >= 0 || t.indexOf('followers') >= 0 || t.indexOf('followed') >= 0 || t.indexOf('following') >= 0 || t.indexOf('abonné') >= 0 || t.indexOf('abonne') >= 0 || t.indexOf('unfollow') >= 0 || t.indexOf('demand') >= 0 || t.indexOf('request') >= 0) {
              return false;
            }
            return followWords.some(function(w) { return t === w; });
          }

          // Inspect profile header buttons (top 65% of viewport so suggested profiles below are never clicked!)
          var headerBtns = allBtns.filter(function(b) {
            var r = b.getBoundingClientRect();
            return r.top >= 0 && r.top <= (window.innerHeight || 800) * 0.65 && r.width >= 48;
          });

          // 3a. Strict anti-unfollow check FIRST (matches "Suivi(e)", "Suivi(e) ⌄", "Abonné(e)", "Following", "Demandé"!)
          var alreadyFollowBtn = headerBtns.find(function(b) {
            var t = clean(b.innerText || b.textContent || b.getAttribute('aria-label') || '');
            return isAlreadyFollowingLabel(t);
          });
          if (alreadyFollowBtn) {
            emit('ig_already_done', { reason: 'Déjà suivi (' + clean(alreadyFollowBtn.innerText || alreadyFollowBtn.getAttribute('aria-label')).slice(0, 20) + ')' });
            return;
          }

          // 3b. Click primary Follow button in profile header
          var followBtn = headerBtns.find(function(b) {
            var t = clean(b.innerText || b.textContent || b.getAttribute('aria-label') || '');
            return isFollowActionLabel(t);
          });
          if (followBtn) {
            if ($verifyOnlyJs) {
              emit('ig_loading', { reason: 'Confirmation abonnement…' });
              return;
            }
            triggerClick(followBtn);
            emit('ig_clicked', { label: clean(followBtn.innerText || followBtn.textContent || followBtn.getAttribute('aria-label')) });
            return;
          }

          // 3c. Secondary scan across all visible buttons (long bio pushing Follow slightly below 65%!)
          var fallbackAlready = allBtns.find(function(b) {
            var t = clean(b.innerText || b.textContent || b.getAttribute('aria-label') || '');
            return isAlreadyFollowingLabel(t);
          });
          if (fallbackAlready) {
            emit('ig_already_done', { reason: 'Déjà suivi (' + clean(fallbackAlready.innerText || fallbackAlready.getAttribute('aria-label')).slice(0, 20) + ')' });
            return;
          }
          var fallbackFollow = allBtns.find(function(b) {
            var t = clean(b.innerText || b.textContent || b.getAttribute('aria-label') || '');
            return isFollowActionLabel(t);
          });
          if (fallbackFollow) {
            if ($verifyOnlyJs) {
              emit('ig_loading', { reason: 'Confirmation abonnement…' });
              return;
            }
            triggerClick(fallbackFollow);
            emit('ig_clicked', { label: clean(fallbackFollow.innerText || fallbackFollow.textContent || fallbackFollow.getAttribute('aria-label')) });
            return;
          }

          emit('ig_loading', { reason: 'Recherche bouton S\'abonner / Suivre…' });
        } catch (err) {
          if (window.PrTurboBridge && window.PrTurboBridge.onJsError) {
            window.PrTurboBridge.onJsError(String(err && err.message ? err.message : err), location.href || '');
          }
        }
      })();
    """.trimIndent()
  }
}
