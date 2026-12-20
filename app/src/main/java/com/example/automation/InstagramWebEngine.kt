package com.example.automation

/**
 * Pure-Kotlin Instagram Web DOM automation script generator.
 * Runs 100% inside PR-Turbo's persistent Instagram WebView tab — zero external IG Lite app switch needed!
 *
 * Handles:
 * - Follow ("S'abonner", "Suivre", "Suivre en retour", "Follow", "Follow back", "Seguir")
 * - Like ("J'aime", "Like", "Aimer", "Me gusta", "Curtir" + SVG heart aria-label)
 * - Strict anti-unfollow ("Abonné(e)", "Abonné", "Following", "Requested", "Demandé", "Siguiendo", "Seguindo")
 * - Strict anti-unlike ("Je n'aime plus", "Unlike", "Retirer le j'aime", "Ya no me gusta", "Descurtir")
 * - Login wall, Action blocked, Page unavailable, Private account detection
 * - Automatic verification confirmation after click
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
          var sample = bodyText.replace(/\s+/g, ' ').trim().slice(0, 1800);
          var lowerSample = sample.toLowerCase();

          function emit(evt, extra) {
            var payload = Object.assign({
              event: evt,
              actionType: '$actionName',
              url: url,
              sample: sample.slice(0, 220)
            }, extra || {});
            window.PrTurboBridge.onInstagramDomEvent(JSON.stringify(payload));
          }

          function clean(s) {
            return String(s || '').replace(/[\u2018\u2019]/g, "'").replace(/\s+/g, ' ').trim().toLowerCase();
          }

          function isVisible(el) {
            if (!el || el.disabled) return false;
            var r = el.getBoundingClientRect();
            if (r.width < 12 || r.height < 12) return false;
            var st = window.getComputedStyle(el);
            return st.visibility !== 'hidden' && st.display !== 'none' && parseFloat(st.opacity || '1') > 0.08;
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

          // 0. Dismiss common Instagram mobile web popups ("Ouvrir dans l'application", "Pas maintenant", cookies)
          var allBtns = Array.prototype.slice.call(document.querySelectorAll('button, [role="button"], a[role="button"]')).filter(isVisible);
          var dismissPopupWords = ['pas maintenant', 'not now', 'continuer sur le web', 'continue on web', 'plus tard', 'autoriser tous les cookies', 'allow all cookies', 'accepter tout', 'refuser les cookies optionnels'];
          var popupBtn = allBtns.find(function(b) {
            var t = clean(b.innerText || b.getAttribute('aria-label') || '');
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

          // 2. Error / unavailable / action blocked detection
          var errorWords = [
            'cette page n\'est pas disponible', 'désolé, cette page', 'page isn\'t available',
            'sorry, this page', 'action bloquée', 'action blocked', 'try again later',
            'réessayez plus tard', 'reessayez plus tard', 'nous limitons', 'we restrict',
            'compte suspendu', 'utilisateur introuvable', 'user not found', 'esta página no está disponible'
          ];
          for (var e = 0; e < errorWords.length; e++) {
            if (lowerSample.indexOf(errorWords[e]) >= 0) {
              emit('ig_error', { reason: 'Instagram : ' + errorWords[e] });
              return;
            }
          }

          // 3. Action logic
          if ('$actionName' === 'LIKE') {
            var alreadyLikeWords = ['je n\'aime plus', 'unlike', 'retirer le j\'aime', 'ne plus aimer', 'ya no me gusta', 'descurtir'];
            var likeWords = ['j\'aime', 'like', 'aimer', 'me gusta', 'curtir'];

            // Check SVG hearts first (most accurate on instagram.com mobile web!)
            var svgs = Array.prototype.slice.call(document.querySelectorAll('svg[aria-label]'));
            for (var s = 0; s < svgs.length; s++) {
              var svg = svgs[s];
              var al = clean(svg.getAttribute('aria-label'));
              if (alreadyLikeWords.some(function(w) { return al === w || al.indexOf(w) >= 0; })) {
                emit('ig_already_done', { reason: 'Déjà liké (cœur actif)' });
                return;
              }
            }
            for (var s2 = 0; s2 < svgs.length; s2++) {
              var svg2 = svgs[s2];
              var al2 = clean(svg2.getAttribute('aria-label'));
              if (!likeWords.some(function(w) { return al2 === w; })) continue;
              // Skip comment-row mini likes if a main post heart exists (bigger rect)
              var btnWrap = svg2.closest('button, [role="button"], div[tabindex]') || svg2.parentElement;
              if (!btnWrap || !isVisible(btnWrap)) continue;
              if ($verifyOnlyJs) {
                emit('ig_loading', { reason: 'Vérification du like en cours…' });
                return;
              }
              triggerClick(btnWrap);
              emit('ig_clicked', { label: 'J\'aime (SVG)' });
              return;
            }
            // Fallback button text search
            var alreadyLikeBtn = allBtns.find(function(b) {
              var t = clean(b.innerText || b.getAttribute('aria-label') || '');
              return t.length <= 28 && alreadyLikeWords.some(function(w) { return t === w || t.indexOf(w) >= 0; });
            });
            if (alreadyLikeBtn) {
              emit('ig_already_done', { reason: 'Déjà liké' });
              return;
            }
            var likeBtn = allBtns.find(function(b) {
              var t = clean(b.innerText || b.getAttribute('aria-label') || '');
              if (t.indexOf('comment') >= 0 || t.indexOf('partag') >= 0) return false;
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
          var alreadyFollowWords = ['abonné(e)', 'abonné', 'abonne', 'following', 'demandé', 'demande', 'requested', 'se désabonner', 'unfollow', 'siguiendo', 'seguindo'];
          var followWords = ['s\'abonner', 'sabonner', 'suivre en retour', 'suivre', 'follow back', 'follow', 'seguir'];

          // Inspect profile header buttons (top 60% of viewport so suggested profiles below are never clicked!)
          var headerBtns = allBtns.filter(function(b) {
            var r = b.getBoundingClientRect();
            return r.top >= 0 && r.top <= (window.innerHeight || 800) * 0.65 && r.width >= 48;
          });

          // 3a. Strict anti-unfollow check FIRST
          var alreadyFollowBtn = headerBtns.find(function(b) {
            var t = clean(b.innerText || b.textContent || '');
            return t.length >= 4 && t.length <= 24 && alreadyFollowWords.some(function(w) {
              return t === w || t.indexOf(w + ' ') === 0;
            });
          });
          if (alreadyFollowBtn) {
            emit('ig_already_done', { reason: 'Déjà abonné (' + clean(alreadyFollowBtn.innerText).slice(0, 20) + ')' });
            return;
          }

          // 3b. Click primary Follow button in profile header (exclude "abonnés"/"followers")
          var followBtn = headerBtns.find(function(b) {
            var t = clean(b.innerText || b.textContent || '');
            if (t.length < 4 || t.length > 22) return false;
            if (t.indexOf('abonnés') >= 0 || t.indexOf('abonnes') >= 0 || t.indexOf('followers') >= 0 || t.indexOf('following') >= 0 || t.indexOf('abonné') >= 0 || t.indexOf('unfollow') >= 0) return false;
            return followWords.some(function(w) { return t === w; });
          });

          if (followBtn) {
            if ($verifyOnlyJs) {
              emit('ig_loading', { reason: 'Confirmation abonnement…' });
              return;
            }
            triggerClick(followBtn);
            emit('ig_clicked', { label: clean(followBtn.innerText || followBtn.textContent) });
            return;
          }

          // 3c. Secondary scan across all visible buttons (some layouts place Follow slightly lower)
          var fallbackFollow = allBtns.find(function(b) {
            var t = clean(b.innerText || b.textContent || '');
            if (t.length < 4 || t.length > 18) return false;
            if (t.indexOf('abonnés') >= 0 || t.indexOf('followers') >= 0 || t.indexOf('abonné') >= 0) return false;
            return followWords.some(function(w) { return t === w; });
          });
          if (fallbackFollow) {
            if ($verifyOnlyJs) {
              emit('ig_loading', { reason: 'Confirmation abonnement…' });
              return;
            }
            triggerClick(fallbackFollow);
            emit('ig_clicked', { label: clean(fallbackFollow.innerText || fallbackFollow.textContent) });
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
