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

          // Immediately kill any auto-playing video/audio buffers to save mobile data
          try {
            var mediaEls = document.querySelectorAll('video, audio');
            for (var mi = 0; mi < mediaEls.length; mi++) {
              var md = mediaEls[mi];
              md.autoplay = false;
              md.muted = true;
              md.preload = 'none';
              md.pause();
            }
          } catch (e) {}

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

          function getEffectiveBgColor(el) {
            var cur = el;
            for (var i = 0; i < 4 && cur; i++) {
              try {
                var st = window.getComputedStyle(cur);
                var bg = String(st.backgroundColor || '');
                var m = bg.match(/rgba?\(\s*(\d+)\s*,\s*(\d+)\s*,\s*(\d+)(?:\s*,\s*([0-9.]+))?/i);
                if (m) {
                  var a = m[4] !== undefined ? parseFloat(m[4]) : 1;
                  if (a >= 0.25) return bg;
                }
              } catch (e) {}
              cur = cur.parentElement;
            }
            return '';
          }

          function classifyCssColor(cssBg) {
            var m = String(cssBg || '').match(/rgba?\(\s*(\d+)\s*,\s*(\d+)\s*,\s*(\d+)(?:\s*,\s*([0-9.]+))?/i);
            if (!m) return 'UNKNOWN';
            var r = parseInt(m[1], 10), g = parseInt(m[2], 10), b = parseInt(m[3], 10);
            var a = m[4] !== undefined ? parseFloat(m[4]) : 1;
            if (a < 0.25) return 'UNKNOWN';
            var maxC = Math.max(r, g, b), minC = Math.min(r, g, b), chroma = maxC - minC;
            if (b >= 165 && chroma >= 55 && b > r + 45 && b >= g + 15) return 'BLUE_FOLLOW';
            if (r >= 180 && chroma >= 65 && r > g + 70 && r > b + 45) return 'RED_HEART_LIKED';
            if (chroma <= 26) return 'NEUTRAL_FOLLOWING';
            return 'UNKNOWN';
          }

          function getVisualMeta(el) {
            if (!el) return { visualState: 'UNKNOWN', bgColor: '', hasChevron: false, rect: null };
            var bg = getEffectiveBgColor(el);
            var vs = classifyCssColor(bg);
            var txt = String(el.innerText || el.textContent || '');
            var hasChevron = /[⌄▾▼]/.test(txt);
            if (!hasChevron && el.querySelector) {
              var svgsIn = el.querySelectorAll('svg');
              if (svgsIn && svgsIn.length > 0) {
                for (var si = 0; si < svgsIn.length; si++) {
                  var sr = svgsIn[si].getBoundingClientRect();
                  var al = clean(svgsIn[si].getAttribute('aria-label') || '');
                  if (sr.width >= 6 && sr.width <= 18 && sr.height >= 6 && sr.height <= 18 &&
                      (al.indexOf('down') >= 0 || al.indexOf('bas') >= 0 || al.indexOf('chevron') >= 0 || al === '')) {
                    hasChevron = true;
                    break;
                  }
                }
              }
            }
            var r = el.getBoundingClientRect();
            return {
              visualState: vs,
              bgColor: bg,
              hasChevron: hasChevron,
              rect: {
                left: r.left,
                top: r.top,
                width: r.width,
                height: r.height,
                dpr: window.devicePixelRatio || 1,
                vw: window.innerWidth || 1,
                vh: window.innerHeight || 1
              }
            };
          }

          function hasLoadingSpinner(el) {
            if (!el) return false;
            if (el.getAttribute('aria-busy') === 'true') return true;
            if (el.querySelector && el.querySelector('[role="progressbar"], [data-visualcompletion="loading-state"], [class*="spinner"], [class*="animate-spin"]')) return true;
            return false;
          }

          function analyzeHeartSvg(svg) {
            if (!svg) return { visualState: 'UNKNOWN', isFilled: false, rect: null };
            var colorStr = '';
            try { colorStr = String(window.getComputedStyle(svg).color || ''); } catch (e) {}
            var path = svg.querySelector ? svg.querySelector('path') : null;
            var fillAttr = path ? String(path.getAttribute('fill') || svg.getAttribute('fill') || '').toLowerCase() : '';
            var fillStyle = '';
            try { if (path) fillStyle = String(window.getComputedStyle(path).fill || ''); } catch (e) {}
            var vs = classifyCssColor(fillStyle);
            if (vs === 'UNKNOWN') vs = classifyCssColor(colorStr);
            if (vs === 'UNKNOWN' && (fillAttr.indexOf('#ff3040') >= 0 || fillAttr.indexOf('#ed4956') >= 0 || fillAttr.indexOf('#ff2d55') >= 0)) {
              vs = 'RED_HEART_LIKED';
            }
            var isFilled = fillAttr !== '' && fillAttr !== 'none' && fillAttr !== 'transparent';
            var r = svg.getBoundingClientRect();
            return {
              visualState: vs,
              isFilled: isFilled,
              rect: {
                left: r.left,
                top: r.top,
                width: r.width,
                height: r.height,
                dpr: window.devicePixelRatio || 1,
                vw: window.innerWidth || 1,
                vh: window.innerHeight || 1
              }
            };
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

            // Check SVG hearts first (label + color + fill check!)
            var svgs = Array.prototype.slice.call(document.querySelectorAll('svg[aria-label]'));
            var mainAlreadyHeart = null;
            var mainLikeCandidates = [];
            for (var s = 0; s < svgs.length; s++) {
              var svg = svgs[s];
              var al = clean(svg.getAttribute('aria-label'));
              if (!al) continue;
              var rSvg = svg.getBoundingClientRect();
              if (rSvg.width < 14 || rSvg.height < 14) continue;
              var hMeta = analyzeHeartSvg(svg);
              if (alreadyLikeWords.some(function(w) { return al === w || al.indexOf(w) >= 0; }) ||
                  (hMeta.visualState === 'RED_HEART_LIKED' && hMeta.isFilled && rSvg.width >= 18)) {
                if (!mainAlreadyHeart || rSvg.width >= mainAlreadyHeart.rect.width) {
                  mainAlreadyHeart = { svg: svg, rect: rSvg, label: al, meta: hMeta };
                }
              } else if (likeWords.some(function(w) { return al === w; })) {
                var btnWrap = svg.closest('button, [role="button"], div[tabindex]') || svg.parentElement;
                if (btnWrap && isVisible(btnWrap)) {
                  mainLikeCandidates.push({ btn: btnWrap, rect: rSvg, label: al, meta: hMeta });
                }
              }
            }
            // Prefer the biggest post heart (24px) over mini comment hearts (12-16px)
            if (mainAlreadyHeart && mainAlreadyHeart.rect.width >= 18) {
              emit('ig_already_done', {
                reason: 'Déjà liké (cœur rouge/actif)',
                visualState: mainAlreadyHeart.meta.visualState,
                isFilledHeart: mainAlreadyHeart.meta.isFilled,
                rect: mainAlreadyHeart.meta.rect
              });
              return;
            }
            if (mainLikeCandidates.length > 0) {
              mainLikeCandidates.sort(function(a, b) {
                return (b.rect.width * b.rect.height) - (a.rect.width * a.rect.height);
              });
              var chosenLike = mainLikeCandidates[0];
              if ($verifyOnlyJs) {
                emit('ig_still_not_followed', {
                  reason: 'Cœur pas encore rouge/liké',
                  visualState: chosenLike.meta.visualState,
                  rect: chosenLike.meta.rect
                });
                return;
              }
              triggerClick(chosenLike.btn);
              emit('ig_clicked', {
                label: chosenLike.label || 'J\'aime',
                visualState: chosenLike.meta.visualState,
                rect: chosenLike.meta.rect
              });
              return;
            }
            // Fallback button text search
            var alreadyLikeBtn = allBtns.find(function(b) {
              var t = clean(b.innerText || b.getAttribute('aria-label') || '');
              return t.length <= 28 && !isPromoIgLite(t) && alreadyLikeWords.some(function(w) { return t === w || t.indexOf(w) >= 0; });
            });
            if (alreadyLikeBtn) {
              var albMeta = getVisualMeta(alreadyLikeBtn);
              emit('ig_already_done', { reason: 'Déjà liké', visualState: albMeta.visualState, rect: albMeta.rect });
              return;
            }
            var likeBtn = allBtns.find(function(b) {
              var t = clean(b.innerText || b.getAttribute('aria-label') || '');
              if (isPromoIgLite(t) || t.indexOf('comment') >= 0 || t.indexOf('partag') >= 0 || t.indexOf('share') >= 0) return false;
              return likeWords.some(function(w) { return t === w; });
            });
            if (likeBtn) {
              var lbMeta = getVisualMeta(likeBtn);
              if ($verifyOnlyJs) {
                emit('ig_still_not_followed', { reason: 'Like pas encore confirmé', visualState: lbMeta.visualState, rect: lbMeta.rect });
                return;
              }
              triggerClick(likeBtn);
              emit('ig_clicked', { label: clean(likeBtn.innerText || likeBtn.getAttribute('aria-label')), visualState: lbMeta.visualState, rect: lbMeta.rect });
              return;
            }
            emit('ig_loading', { reason: 'Chargement du bouton J\'aime…' });
            return;
          }

          // FOLLOW (default for profiles) — STRICT text + color + chevron icon verification!
          var alreadyFollowWords = [
            'suivi(e)', 'suivie', 'suivi', 'abonne(e)', 'abonné(e)', 'abonnee', 'abonnée',
            'abonné', 'abonne', 'followed', 'following', 'demandé', 'demande', 'demandée', 'requested',
            'en attente', 'se désabonner', 'unfollow', 'siguiendo', 'seguindo'
          ];
          var followWords = ['s\'abonner', 'sabonner', 'suivre en retour', 'suivre', 'follow back', 'follow', 'seguir'];

          function isAlreadyFollowingLabel(t) {
            if (!t) return false;
            var nt = String(t).replace(/[⌄▾▼›»]/g, '').replace(/\s+/g, ' ').trim();
            if (!nt || nt.length < 4 || nt.length > 28) return false;
            // Ignore profile stats counter & "Suivi(e) par @..." mutual-friend text!
            if (/\d/.test(nt) || nt.indexOf('suivi(e) par') >= 0 || nt.indexOf('suivi par') >= 0 || nt.indexOf('followed by') >= 0 ||
                nt.indexOf('suivi(e)s') >= 0 || nt.indexOf('suivis') >= 0 || nt.indexOf('abonnés') >= 0 || nt.indexOf('abonnes') >= 0 || nt.indexOf('followers') >= 0) {
              return false;
            }
            return alreadyFollowWords.some(function(w) {
              return nt === w || nt.indexOf(w + ' ') === 0 || nt.indexOf(w) === 0 && nt.length <= w.length + 3;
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

          function isInsideSuggestedSection(el) {
            if (!el) return false;
            try {
              var cur = el;
              for (var si = 0; si < 6 && cur; si++) {
                var tid = clean(cur.getAttribute && (cur.getAttribute('data-testid') || '') || '');
                if (tid.indexOf('suggest') >= 0) return true;
                var heading = cur.querySelector && cur.querySelector('h2, h3, h4, span');
                if (heading && si >= 2) {
                  var ht = clean(heading.innerText || '');
                  if (ht === 'suggestions pour vous' || ht === 'suggested for you' || ht === 'comptes similaires' || ht === 'similar accounts') {
                    return true;
                  }
                }
                cur = cur.parentElement;
              }
            } catch (e) {}
            return false;
          }

          function handleFollowMatch(btnList, allowFallbackAlready) {
            // 3a. Filter out buttons inside suggested-users carousels/lists
            var targetBtns = btnList.filter(function(b) { return !isInsideSuggestedSection(b); });
            if (targetBtns.length === 0) return false;

            // 3b. Active Follow button FIRST! Prevents a stray "Suivi" button anywhere else on page from skipping Follow!
            var followBtn = targetBtns.find(function(b) {
              var t = clean(b.innerText || b.textContent || b.getAttribute('aria-label') || '');
              if (isPromoIgLite(t) || isAlreadyFollowingLabel(t)) return false;
              var meta = getVisualMeta(b);
              return isFollowActionLabel(t) || (meta.visualState === 'BLUE_FOLLOW' && t.indexOf('messag') < 0 && t.indexOf('partag') < 0 && t.length <= 24 && t.length >= 4);
            });
            if (followBtn) {
              var fm = getVisualMeta(followBtn);
              var fLbl = clean(followBtn.innerText || followBtn.textContent || followBtn.getAttribute('aria-label')).slice(0, 24);
              if ($verifyOnlyJs) {
                emit('ig_still_not_followed', {
                  reason: 'Bouton encore actif/bleu (' + fLbl + ' • ' + fm.visualState + ')',
                  label: fLbl,
                  visualState: fm.visualState,
                  bgColor: fm.bgColor,
                  hasChevron: fm.hasChevron,
                  rect: fm.rect
                });
                return true;
              }
              triggerClick(followBtn);
              emit('ig_clicked', {
                label: fLbl,
                visualState: fm.visualState,
                bgColor: fm.bgColor,
                hasChevron: fm.hasChevron,
                rect: fm.rect
              });
              return true;
            }

            // 3c. Wait if an action button itself is currently spinning (Instagram saving Follow mutation)
            var spinningBtn = targetBtns.find(function(b) {
              var r = b.getBoundingClientRect();
              return r.width >= 60 && r.height >= 26 && hasLoadingSpinner(b);
            });
            if (spinningBtn) {
              emit('ig_loading', { reason: 'Validation Instagram en cours…' });
              return true;
            }

            // 3d. Strict anti-unfollow + neutral color check ONLY after confirming NO active Follow button exists!
            if (allowFallbackAlready) {
              var alreadyBtn = targetBtns.find(function(b) {
                var t = clean(b.innerText || b.textContent || b.getAttribute('aria-label') || '');
                var meta = getVisualMeta(b);
                if (isAlreadyFollowingLabel(t)) {
                  // Reject false-positive if button is STILL unmistakably bright Instagram blue!
                  return meta.visualState !== 'BLUE_FOLLOW';
                }
                return false;
              });
              if (alreadyBtn) {
                var am = getVisualMeta(alreadyBtn);
                var aLbl = clean(alreadyBtn.innerText || alreadyBtn.textContent || alreadyBtn.getAttribute('aria-label')).slice(0, 24);
                emit('ig_already_done', {
                  reason: 'Suivi confirmé (' + aLbl + ' • ' + am.visualState + (am.hasChevron ? ' • ⌄' : '') + ')',
                  label: aLbl,
                  visualState: am.visualState,
                  bgColor: am.bgColor,
                  hasChevron: am.hasChevron,
                  rect: am.rect
                });
                return true;
              }
            }
            return false;
          }

          // Inspect profile header buttons (top 65% of viewport so suggested profiles below are never clicked!)
          var headerBtns = allBtns.filter(function(b) {
            var r = b.getBoundingClientRect();
            return r.top >= 0 && r.top <= (window.innerHeight || 800) * 0.65 && r.width >= 48;
          });

          // Prefer active Follow anywhere in header first, then already-following confirmation in header
          if (handleFollowMatch(headerBtns, true)) return;
          // Secondary scan across all visible buttons (long bio pushing Follow slightly below 65%!)
          if (handleFollowMatch(allBtns, false)) return;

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
