package com.example.afree

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.util.DisplayMetrics
import android.view.Display
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * 100% Automatic & Strict AccessibilityService for A-Free-Bot v1.0.3 on AFree (com.arround.afree):
 * - ZERO BLIND / MANUAL CLICKS: recognizes Shorts heart, Vidéos Play button `▶`, Like pill (avatar-safe),
 *   bottom tabs, and Close `×` strictly by Accessibility nodes + computer vision.
 * - ZERO-UNLIKE RULE (ALL SPEEDS incl. 0 ms):
 *   1. Pre-tap fresh re-check before every single Like tap.
 *   2. Safe minimum verify floor (`effectiveVerifyWindowMs` / `effectiveVerifyPollMs`).
 *   3. Post-orange stability double-check (`ANTI_UNLIKE_STABILITY_DELAY_MS`).
 *   4. Automatic single recovery re-like (`RECOVERING_UNLIKE`) if accidentally unliked or bounced back to NOT_LIKED.
 * - Recents / Overview safety: blocks EVERY gesture if AFree leaves full-screen foreground.
 */
class AFreeAccessibilityService : AccessibilityService() {

  companion object {
    @Volatile
    var instance: AFreeAccessibilityService? = null
      private set
  }

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private var loopJob: Job? = null
  private var overlayJob: Job? = null
  private var overlay: AFreeFloatingOverlay? = null

  @Volatile private var externalWindowActive = false
  @Volatile private var lastScreenChangeMs = 0L
  @Volatile private var lastShotSnap: PixelSnapshot? = null
  @Volatile private var lastShotAtMs = 0L
  @Volatile private var lastUiGestureAtMs = 0L
  @Volatile private var adaptiveShotIntervalMs = 140L

  private var lastShortsSignature = ""
  private var sameShortsStreak = 0
  private var shortsUnknownStreak = 0
  private var emptyScrollStreak = 0
  private var lastScreenHash = ""
  private val failedOpenCounts = HashMap<String, Int>()
  private val failedDetailCounts = HashMap<String, Int>()

  private fun invalidateScreenshotCache() {
    lastUiGestureAtMs = System.currentTimeMillis()
    lastShotSnap = null
  }

  private fun classifyScreenWithVision(
    nodes: List<SimpleNode>,
    snap: PixelSnapshot,
    w: Int,
    h: Int,
  ): AFreeScreenType {
    val scaleY = snap.height.toFloat() / h.coerceAtLeast(1).toFloat()
    val tabBounds = AFreeBotEngine.findTabBarBounds(nodes, h)
    val pixelTab = AFreePixelDetector.detectActiveTabFromOrangeUnderline(
      pixels = snap.pixels,
      width = snap.width,
      height = snap.height,
      tabBarTopPx = tabBounds?.first?.let { (it * scaleY).toInt() },
      tabBarBottomPx = tabBounds?.second?.let { (it * scaleY).toInt() },
    )
    val pixelDetail = AFreePixelDetector.detectVideoDetailByPixels(snap.pixels, snap.width, snap.height)
    return AFreeBotEngine.classifyScreen(nodes, w, h, pixelTab, pixelVideoDetail = pixelDetail)
  }

  private fun computeVideoCardHash(
    snap: PixelSnapshot,
    card: VideoCardTarget,
    scaleX: Float,
    scaleY: Float,
    screenH: Int,
  ): String {
    val bottomPx = if (card.baseKey.isBlank()) {
      (card.thumbBottom + (screenH * 0.080f).toInt()).coerceAtMost((screenH * 0.845f).toInt())
    } else {
      card.thumbBottom
    }
    return AFreePixelDetector.computeRegionHash(
      pixels = snap.pixels,
      width = snap.width,
      height = snap.height,
      left = (card.thumbLeft * scaleX).toInt(),
      top = (card.thumbTop * scaleY).toInt(),
      right = (card.thumbRight * scaleX).toInt(),
      bottom = (bottomPx * scaleY).toInt(),
    )
  }

  override fun onServiceConnected() {
    super.onServiceConnected()
    instance = this
    AFreeCoordinator.init(applicationContext)
    AFreeCoordinator.onServiceConnectedChanged(true)
    overlay = AFreeFloatingOverlay(this, useAccessibilityOverlay = true)

    overlayJob?.cancel()
    overlayJob = scope.launch {
      AFreeCoordinator.state.collectLatest { st ->
        syncOverlayVisibility(st)
      }
    }
    wakeLoop()
  }

  override fun onAccessibilityEvent(event: AccessibilityEvent?) {
    if (event == null) return
    val et = event.eventType
    if (et == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || et == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
      lastScreenChangeMs = System.currentTimeMillis()
      val pkg = event.packageName?.toString()
      val cls = event.className?.toString().orEmpty().lowercase()
      val (w, h) = screenDimensions()
      val isRecentsClass = cls.contains("recents") || cls.contains("overview") || cls.contains("launcher")
      if (isRecentsClass || (!pkg.isNullOrBlank() && !AFreeBotEngine.isAfreePackage(pkg) && !isOurOverlayPackage(pkg))) {
        externalWindowActive = !isAfreeForegroundFullScreen(w, h)
      } else if (AFreeBotEngine.isAfreePackage(pkg)) {
        externalWindowActive = !isAfreeForegroundFullScreen(w, h)
      }
    }
  }

  override fun onInterrupt() {
    AFreeCoordinator.log(LogKind.WARNING, "Accessibilité interrompue par le système")
  }

  override fun onDestroy() {
    loopJob?.cancel()
    overlayJob?.cancel()
    overlay?.hide()
    overlay = null
    scope.cancel()
    if (instance === this) instance = null
    AFreeCoordinator.onServiceConnectedChanged(false)
    super.onDestroy()
  }

  fun syncOverlayVisibility(st: AFreeState = AFreeCoordinator.state.value) {
    val ov = overlay ?: return
    if (st.showFloatingOverlay && st.isRunning) {
      ov.show(st)
    } else {
      ov.hide()
    }
  }

  fun wakeLoop() {
    if (loopJob?.isActive == true) return
    loopJob = scope.launch {
      while (true) {
        val s = AFreeCoordinator.state.value
        if (!s.isRunning || s.isPaused || !s.remoteAllowed || s.maintenanceActive) {
          delay(220L)
          continue
        }
        val (w, h) = screenDimensions()
        if (!isAfreeForegroundFullScreen(w, h)) {
          AFreeCoordinator.updatePhase(BotPhase.WAITING_AFREE, "En attente d'AFree (plein écran)…")
          delay(300L)
          continue
        }
        runCatching {
          when (s.mode) {
            AFreeMode.SHORTS -> runShortsStep(s, w, h)
            AFreeMode.VIDEOS -> runVideosStep(s, w, h)
          }
        }.onFailure { err ->
          AFreeCoordinator.log(LogKind.ERROR, "Erreur boucle : ${err.message ?: err.javaClass.simpleName}")
          delay(380L)
        }
        val nextLoopDelay = AFreeCoordinator.state.value.speedProfile.loopDelayMs.coerceAtLeast(0L)
        if (nextLoopDelay > 0L) delay(nextLoopDelay)
      }
    }
  }

  private fun isOurOverlayPackage(pkg: String?): Boolean {
    if (pkg.isNullOrBlank()) return false
    return pkg.equals(packageName, ignoreCase = true)
  }

  private fun isAfreeForegroundFullScreen(screenW: Int, screenH: Int): Boolean {
    val root = rootInActiveWindow ?: return false
    val pkg = root.packageName?.toString()
    if (!AFreeBotEngine.isAfreePackage(pkg)) return false

    val rect = Rect()
    root.getBoundsInScreen(rect)
    if (rect.width() < (screenW * 0.90f).toInt() || rect.height() < (screenH * 0.80f).toInt()) {
      return false
    }

    val winList = runCatching { windows }.getOrNull().orEmpty()
    for (win in winList) {
      val winPkg = win.root?.packageName?.toString().orEmpty()
      val winLower = winPkg.lowercase()
      val winType = win.type
      if (winType == AccessibilityWindowInfo.TYPE_APPLICATION &&
        winPkg.isNotBlank() &&
        !AFreeBotEngine.isAfreePackage(winPkg) &&
        !isOurOverlayPackage(winPkg)
      ) {
        return false
      }
      if (winLower.contains("launcher") || winLower.contains("recents") || winLower.contains("trebuchet")) {
        return false
      }
      if (winType == AccessibilityWindowInfo.TYPE_SYSTEM && winLower.contains("systemui")) {
        val wb = Rect()
        win.getBoundsInScreen(wb)
        if (wb.width() > screenW * 0.7f && wb.height() > screenH * 0.35f) {
          return false
        }
      }
    }
    externalWindowActive = false
    return true
  }

  // =====================================================================
  // MODE SHORTS — Strict Recognition -> Never Unlike -> Auto Recovery -> Scroll
  // =====================================================================
  private suspend fun runShortsStep(s: AFreeState, w: Int, h: Int) {
    val speed = s.speedProfile
    val safePollMs = AFreeBotEngine.effectiveVerifyPollMs(speed.verifyPollMs)
    val snap = captureScreenPixels(maxAgeMs = 0L) ?: run {
      AFreeCoordinator.updatePhase(BotPhase.SCANNING, "Attente capture écran…")
      delay(200L)
      return
    }
    if (!isAfreeForegroundFullScreen(w, h)) return

    val nodes = snapshotNodes()
    val scaleX = snap.width.toFloat() / w.coerceAtLeast(1).toFloat()
    val scaleY = snap.height.toFloat() / h.coerceAtLeast(1).toFloat()
    val (screenType, nodeHeart, detected) = withContext(Dispatchers.Default) {
      val st = classifyScreenWithVision(nodes, snap, w, h)
      val nHeart = AFreeBotEngine.findShortsHeartNode(nodes, w, h)
      val det = if (st != AFreeScreenType.VIDEO_DETAIL && st != AFreeScreenType.VIDEO_LIST && st != AFreeScreenType.CHAINES_TAB) {
        AFreePixelDetector.findShortsHeartAuto(
          pixels = snap.pixels,
          width = snap.width,
          height = snap.height,
          nodeHeartX = nHeart?.let { (it.x * scaleX).toInt() },
          nodeHeartY = nHeart?.let { (it.y * scaleY).toInt() },
        )
      } else {
        ShortsHeartDetection(LikeColorState.UNKNOWN, 0, 0, false)
      }
      Triple(st, nHeart, det)
    }

    if (screenType == AFreeScreenType.VIDEO_DETAIL) {
      AFreeCoordinator.updatePhase(BotPhase.CLOSING_VIDEO, "Fermeture vidéo → Shorts…")
      closeVideoDetailScreen(nodes, snap, w, h, speed)
      return
    }
    if (screenType == AFreeScreenType.VIDEO_LIST || screenType == AFreeScreenType.CHAINES_TAB) {
      AFreeCoordinator.updatePhase(BotPhase.SWITCHING_TAB, "Bascule vers Shorts…")
      val shortsTab = AFreeBotEngine.findTabCenter(nodes, AFreeMode.SHORTS, w, h)
      dispatchSafeTap(shortsTab.x, shortsTab.y, speed.tapDurationMs, w, h)
      if (speed.scrollSettleMs > 0L) delay(speed.scrollSettleMs)
      return
    }

    val startMs = System.currentTimeMillis()
    val sig = AFreeBotEngine.extractShortsSignature(nodes, w, h)

    when (detected.state) {
      LikeColorState.ORANGE_LIKED -> {
        shortsUnknownStreak = 0
        AFreeCoordinator.recordShortCompleted(
          liked = false,
          alreadyLiked = true,
          detail = "Short déjà orange ♥ — protégé (0 délike)",
        )
        if (AFreeCoordinator.state.value.mode == AFreeMode.SHORTS && stillRunningOnAfree(w, h)) {
          scrollNextShort(w, h, speed)
          lastShortsSignature = sig
          sameShortsStreak = 0
        }
        return
      }

      LikeColorState.UNKNOWN -> {
        shortsUnknownStreak++
        if (shortsUnknownStreak < 4) {
          AFreeCoordinator.updatePhase(BotPhase.SCANNING, "Reconnaissance cœur Shorts ($shortsUnknownStreak/4)…")
          delay(safePollMs.coerceAtLeast(180L))
          return
        }
        shortsUnknownStreak = 0
        AFreeCoordinator.recordAmbiguousSkip("Cœur Shorts non reconnu (0 délike) → scroll")
        scrollNextShort(w, h, speed)
        return
      }

      LikeColorState.NOT_LIKED -> {
        shortsUnknownStreak = 0
        if (!stillRunningOnAfree(w, h)) return

        // PRE-TAP STRICT RE-CHECK (reuses snap if <150ms old & no window change; never hits cooldown)
        val freshSnap = captureScreenPixels(maxAgeMs = 150L) ?: snap
        val fScaleX = freshSnap.width.toFloat() / w.coerceAtLeast(1).toFloat()
        val fScaleY = freshSnap.height.toFloat() / h.coerceAtLeast(1).toFloat()
        val freshRadiusPx = (freshSnap.width * 0.054f).toInt().coerceIn(12, 72)
        val freshCheck = AFreePixelDetector.findShortsHeartAuto(
          pixels = freshSnap.pixels,
          width = freshSnap.width,
          height = freshSnap.height,
          nodeHeartX = nodeHeart?.let { (it.x * fScaleX).toInt() },
          nodeHeartY = nodeHeart?.let { (it.y * fScaleY).toInt() },
        )
        when (AFreeBotEngine.decideStrictLikeAction(freshCheck.state, tapsPerformed = 0, sawOrangeBefore = false)) {
          StrictLikeDecision.SKIP_ALREADY_LIKED -> {
            AFreeCoordinator.recordShortCompleted(
              liked = false,
              alreadyLiked = true,
              detail = "Short déjà orange ♥ (pré-vérif) — 0 délike",
            )
            if (AFreeCoordinator.state.value.mode == AFreeMode.SHORTS && stillRunningOnAfree(w, h)) {
              scrollNextShort(w, h, speed)
              lastShortsSignature = sig
              sameShortsStreak = 0
            }
            return
          }
          StrictLikeDecision.WAIT_OR_SKIP_UNKNOWN -> {
            AFreeCoordinator.updatePhase(BotPhase.SCANNING, "Re-contrôle cœur Shorts…")
            delay(safePollMs)
            return
          }
          else -> Unit
        }

        val tapX = if (freshCheck.fromAutoVision) (freshCheck.centerX / fScaleX) else (nodeHeart?.x ?: (freshCheck.centerX / fScaleX))
        val tapY = if (freshCheck.fromAutoVision) (freshCheck.centerY / fScaleY) else (nodeHeart?.y ?: (freshCheck.centerY / fScaleY))

        AFreeCoordinator.updatePhase(BotPhase.LIKING, "Like Short…")
        if (!dispatchSafeTap(tapX, tapY, speed.tapDurationMs, w, h)) return

        AFreeCoordinator.updatePhase(BotPhase.VERIFYING, "Vérification orange stricte…")
        val (afterState, sawOrange) = pollShortsOrangeAfterTap(freshCheck.centerX, freshCheck.centerY, freshRadiusPx, w, h, speed)
        var finalConfirmed = false
        var recovered = false

        if (afterState == LikeColorState.ORANGE_LIKED) {
          // Stability double-check so accidental flicker/unlike is caught immediately!
          delay(AFreeBotEngine.ANTI_UNLIKE_STABILITY_DELAY_MS)
          val stableState = checkShortsCurrentState(freshCheck.centerX, freshCheck.centerY, freshRadiusPx, nodeHeart, w, h)
          if (stableState == LikeColorState.ORANGE_LIKED || stableState == LikeColorState.UNKNOWN) {
            finalConfirmed = true
          } else if (
            AFreeBotEngine.decideStrictLikeAction(stableState, tapsPerformed = 1, sawOrangeBefore = true) ==
            StrictLikeDecision.RECOVERY_RELIKE_ONCE
          ) {
            // Confirmed flipped back to NOT_LIKED -> single recovery re-like!
            AFreeCoordinator.updatePhase(BotPhase.RECOVERING_UNLIKE, "Délike détecté → re-like Short…")
            delay(60L)
            if (dispatchSafeTap(tapX, tapY, speed.tapDurationMs, w, h)) {
              val (reAfter, _) = pollShortsOrangeAfterTap(freshCheck.centerX, freshCheck.centerY, freshRadiusPx, w, h, speed)
              if (reAfter == LikeColorState.ORANGE_LIKED) {
                finalConfirmed = true
                recovered = true
              }
            }
          }
        } else {
          // Did not see orange in window 1: strictly re-check before ANY recovery tap
          val current = checkShortsCurrentState(freshCheck.centerX, freshCheck.centerY, freshRadiusPx, nodeHeart, w, h)
          when (AFreeBotEngine.decideStrictLikeAction(current, tapsPerformed = 1, sawOrangeBefore = sawOrange)) {
            StrictLikeDecision.SKIP_ALREADY_LIKED -> {
              finalConfirmed = true
            }
            StrictLikeDecision.RECOVERY_RELIKE_ONCE -> {
              AFreeCoordinator.updatePhase(BotPhase.RECOVERING_UNLIKE, "Re-like de secours Short…")
              delay(60L)
              if (dispatchSafeTap(tapX, tapY, speed.tapDurationMs, w, h)) {
                val (reAfter, _) = pollShortsOrangeAfterTap(freshCheck.centerX, freshCheck.centerY, freshRadiusPx, w, h, speed)
                if (reAfter == LikeColorState.ORANGE_LIKED) {
                  finalConfirmed = true
                  recovered = true
                }
              }
            }
            else -> Unit
          }
        }

        val elapsed = System.currentTimeMillis() - startMs
        if (recovered) {
          AFreeCoordinator.recordAccidentalUnlikeRecovered("Délike accidentel corrigé → Short re-liké ♥")
        }
        if (finalConfirmed) {
          AFreeCoordinator.recordShortCompleted(
            liked = true,
            latencyMs = elapsed,
            detail = if (recovered) "Short re-liké (orange confirmé ♥)" else "Short liké (orange confirmé ♥)",
          )
        } else {
          AFreeCoordinator.recordAmbiguousSkip("Short non confirmé orange (0 double-tap aveugle) → suivant")
        }

        if (AFreeCoordinator.state.value.mode == AFreeMode.SHORTS && stillRunningOnAfree(w, h)) {
          scrollNextShort(w, h, speed)
          if (sig.isNotBlank() && sig == lastShortsSignature) {
            sameShortsStreak++
            if (sameShortsStreak >= 2) {
              scrollNextShort(w, h, speed, stronger = true)
              sameShortsStreak = 0
            }
          } else {
            lastShortsSignature = sig
            sameShortsStreak = 0
          }
        }
      }
    }
  }

  private suspend fun checkShortsCurrentState(
    hcx: Int,
    hcy: Int,
    radiusPx: Int,
    nodeHeart: PointTarget?,
    w: Int,
    h: Int,
  ): LikeColorState {
    val snap = captureScreenPixels() ?: return LikeColorState.UNKNOWN
    if (AFreePixelDetector.scanShortsRightStripForOrangeHeart(snap.pixels, snap.width, snap.height).found) {
      return LikeColorState.ORANGE_LIKED
    }
    val auto = AFreePixelDetector.findShortsHeartAuto(
      pixels = snap.pixels,
      width = snap.width,
      height = snap.height,
      nodeHeartX = nodeHeart?.let { (it.x * (snap.width.toFloat() / w.coerceAtLeast(1))).toInt() },
      nodeHeartY = nodeHeart?.let { (it.y * (snap.height.toFloat() / h.coerceAtLeast(1))).toInt() },
    )
    if (auto.state != LikeColorState.UNKNOWN) return auto.state
    return AFreePixelDetector.classifyShortsHeart(
      pixels = snap.pixels,
      width = snap.width,
      height = snap.height,
      centerX = hcx.coerceIn(0, snap.width - 1),
      centerY = hcy.coerceIn(0, snap.height - 1),
      radiusPx = radiusPx.coerceIn(8, snap.width / 8),
      nodeFound = true,
    )
  }

  private suspend fun pollShortsOrangeAfterTap(
    hcx: Int,
    hcy: Int,
    radiusPx: Int,
    w: Int,
    h: Int,
    speed: SpeedProfile,
  ): Pair<LikeColorState, Boolean> {
    val initDelay = AFreeBotEngine.effectiveInitialVerifyDelayMs(speed.initialVerifyDelayMs)
    val pollMs = AFreeBotEngine.effectiveVerifyPollMs(speed.verifyPollMs)
    val windowMs = maxOf(AFreeBotEngine.effectiveVerifyWindowMs(speed.verifyMaxWaitMs), adaptiveShotIntervalMs + 420L)

    delay(initDelay)
    val deadline = System.currentTimeMillis() + windowMs
    var lastState = LikeColorState.UNKNOWN
    var sawOrange = false
    var validCaptures = 0
    while (stillRunningOnAfree(w, h)) {
      val after = captureScreenPixels(maxAgeMs = 0L)
      if (after != null) {
        validCaptures++
        if (AFreePixelDetector.scanShortsRightStripForOrangeHeart(after.pixels, after.width, after.height).found) {
          return LikeColorState.ORANGE_LIKED to true
        }
        lastState = AFreePixelDetector.classifyShortsHeart(
          pixels = after.pixels,
          width = after.width,
          height = after.height,
          centerX = hcx.coerceIn(0, after.width - 1),
          centerY = hcy.coerceIn(0, after.height - 1),
          radiusPx = radiusPx.coerceIn(8, after.width / 8),
          nodeFound = true,
        )
        if (lastState == LikeColorState.ORANGE_LIKED) {
          sawOrange = true
          return LikeColorState.ORANGE_LIKED to true
        }
      }
      if (System.currentTimeMillis() >= deadline && validCaptures >= 1) break
      if (System.currentTimeMillis() >= deadline + 1_200L) break
      delay(pollMs)
    }
    return lastState to sawOrange
  }

  private suspend fun scrollNextShort(w: Int, h: Int, speed: SpeedProfile, stronger: Boolean = false) {
    if (!stillRunningOnAfree(w, h)) return
    AFreeCoordinator.updatePhase(BotPhase.SCROLLING, "Short suivant…")
    val startY = if (stronger) h * 0.80f else h * 0.74f
    val endY = if (stronger) h * 0.16f else h * 0.22f
    dispatchSafeSwipe(w * 0.46f, startY, w * 0.46f, endY, speed.swipeMs.coerceAtLeast(65L), w, h)
    AFreeCoordinator.recordScroll()
    delay(speed.scrollSettleMs.coerceAtLeast(60L))
  }

  // =====================================================================
  // MODE VIDÉOS — Play `▶` Recognition -> Pill Strict Check -> Recovery -> Return -> Scroll When Done
  // =====================================================================
  private suspend fun runVideosStep(s: AFreeState, w: Int, h: Int) {
    val speed = s.speedProfile
    val snap = captureScreenPixels(maxAgeMs = 0L) ?: run {
      AFreeCoordinator.updatePhase(BotPhase.SCANNING, "Attente capture écran…")
      delay(200L)
      return
    }
    if (!isAfreeForegroundFullScreen(w, h)) return

    val nodes = snapshotNodes()
    val scaleX = snap.width.toFloat() / w.coerceAtLeast(1).toFloat()
    val scaleY = snap.height.toFloat() / h.coerceAtLeast(1).toFloat()
    val screenType = withContext(Dispatchers.Default) {
      classifyScreenWithVision(nodes, snap, w, h)
    }

    if (screenType == AFreeScreenType.VIDEO_DETAIL) {
      handleVideoDetailScreen(s, nodes, snap, w, h, visitedKey = null, cardBaseKey = "", cardThumbHash = "")
      return
    }

    if (screenType == AFreeScreenType.SHORTS_FEED || screenType == AFreeScreenType.CHAINES_TAB) {
      AFreeCoordinator.updatePhase(BotPhase.SWITCHING_TAB, "Bascule vers Vidéos…")
      val videosTab = AFreeBotEngine.findTabCenter(nodes, AFreeMode.VIDEOS, w, h)
      dispatchSafeTap(videosTab.x, videosTab.y, speed.tapDurationMs, w, h)
      if (speed.scrollSettleMs > 0L) delay(speed.scrollSettleMs)
      return
    }

    val (cards, screenHash) = withContext(Dispatchers.Default) {
      val visualThumbnails = AFreePixelDetector.detectVideoThumbnailsFromPixels(snap.pixels, snap.width, snap.height)
      val playButtons = visualThumbnails.map { band ->
        AFreePixelDetector.detectPlayButtonInThumbnail(snap.pixels, snap.width, snap.height, band)
      }
      val extraPlayBands = AFreePixelDetector.detectPlayButtonsDirect(snap.pixels, snap.width, snap.height, visualThumbnails)
      val c = AFreeBotEngine.findVideoCards(nodes, visualThumbnails, w, h, scaleX, scaleY, playButtons, extraPlayBands)
      val sh = AFreePixelDetector.computeRegionHash(
        snap.pixels, snap.width, snap.height,
        0, (snap.height * 0.08f).toInt(),
        snap.width - 1, (snap.height * 0.80f).toInt(),
      )
      c to sh
    }

    // Strict top-to-bottom order: pick the highest unvisited FULLY visible video card on screen.
    var chosen: Pair<VideoCardTarget, String>? = null
    var unvisitedPartial: VideoCardTarget? = null
    for (card in cards) {
      val thumbHash = computeVideoCardHash(snap, card, scaleX, scaleY, h)
      if (!AFreeCoordinator.isVideoVisited(card.baseKey, thumbHash)) {
        if (card.isFullyVisible) {
          chosen = card to thumbHash
          break
        } else if (unvisitedPartial == null && card.thumbTop > h * 0.45f) {
          unvisitedPartial = card
        }
      }
    }

    if (chosen == null) {
      if (!AFreePixelDetector.isDifferentHash(screenHash, lastScreenHash)) {
        emptyScrollStreak++
        if (emptyScrollStreak >= 4) {
          emptyScrollStreak = 0
          for (card in cards) {
            val thumbHash = computeVideoCardHash(snap, card, scaleX, scaleY, h)
            if (!AFreeCoordinator.isVideoVisited(card.baseKey, thumbHash)) {
              chosen = card to thumbHash
              break
            }
          }
          if (chosen == null) {
            AFreeCoordinator.updatePhase(BotPhase.SCANNING, "Bas de liste — attente nouvelles vidéos…")
            delay(500L)
            return
          }
        }
      } else {
        emptyScrollStreak = 0
        lastScreenHash = screenHash
      }

      if (chosen == null) {
        if (!stillRunningOnAfree(w, h)) return
        val plan = AFreeBotEngine.computeNextVideoScrollPlan(cards, unvisitedPartial, h)
        val statusMsg = if (plan.fromPartialCard) {
          "Tout est fait à l'écran → vidéo d'en bas…"
        } else {
          "Scroll vers vidéos suivantes…"
        }
        AFreeCoordinator.updatePhase(BotPhase.SCROLLING, statusMsg)
        val dragDur = (speed.swipeMs * 1.45f).toLong().coerceIn(145L, 380L)
        val settleDur = (speed.scrollSettleMs * 1.05f).toLong().coerceAtLeast(140L)
        dispatchSafeSwipe(
          x1 = w * 0.50f,
          y1 = plan.startY,
          x2 = w * 0.50f,
          y2 = plan.endY,
          durationMs = dragDur,
          screenW = w,
          screenH = h,
          holdAtEndMs = 55L,
        )
        AFreeCoordinator.recordScroll()
        delay(settleDur)
        return
      }
    }

    emptyScrollStreak = 0
    val (card, thumbHash) = chosen
    val visitedKey = "${card.baseKey}|$thumbHash"
    val startMs = System.currentTimeMillis()
    val label = card.author.ifBlank { card.title }
    val playTag = if (card.playDetected) "▶ reconnu" else "vignette"
    AFreeCoordinator.updatePhase(BotPhase.SCANNING, "Lecture ($playTag) : $label…")

    // Tap the EXACT recognized Play `▶` center (do NOT mark visited until VIDEO_DETAIL opens & pill is processed!)
    if (!dispatchSafeTap(card.tapX, card.tapY, speed.tapDurationMs, w, h)) return

    var opened = false
    var detailNodes: List<SimpleNode> = emptyList()
    var detailSnap: PixelSnapshot? = null
    val openPollMs = speed.videoOpenPollMs.coerceAtLeast(50L)
    val deadline = System.currentTimeMillis() + 3_200L
    while (System.currentTimeMillis() < deadline && stillRunningOnAfree(w, h)) {
      delay(openPollMs)
      val dNodes = snapshotNodes()
      val dSnap = captureScreenPixels(maxAgeMs = 0L) ?: continue
      if (classifyScreenWithVision(dNodes, dSnap, w, h) == AFreeScreenType.VIDEO_DETAIL) {
        opened = true
        detailNodes = dNodes
        detailSnap = dSnap
        break
      }
    }

    if (!opened || detailSnap == null) {
      val fails = (failedOpenCounts[visitedKey] ?: 0) + 1
      failedOpenCounts[visitedKey] = fails
      if (fails >= 2) {
        failedOpenCounts.remove(visitedKey)
        AFreeCoordinator.markVideoVisited(card.baseKey, thumbHash)
        AFreeCoordinator.recordAmbiguousSkip("Vidéo inaccessible après 2 essais → suivante")
      } else {
        AFreeCoordinator.recordAmbiguousSkip("Ouverture vidéo ratée (essai $fails/2) → nouvel essai")
      }
      return
    }

    failedOpenCounts.remove(visitedKey)
    AFreeCoordinator.recordVideoOpened()
    handleVideoDetailScreen(s, detailNodes, detailSnap, w, h, visitedKey, card.baseKey, thumbHash, startMs)
  }

  private suspend fun handleVideoDetailScreen(
    s: AFreeState,
    nodes: List<SimpleNode>,
    snap: PixelSnapshot,
    w: Int,
    h: Int,
    visitedKey: String?,
    cardBaseKey: String,
    cardThumbHash: String,
    startedAtMs: Long = System.currentTimeMillis(),
  ) {
    val speed = s.speedProfile
    val openPollMs = speed.videoOpenPollMs.coerceAtLeast(35L)

    fun detectPill(pxSnap: PixelSnapshot, curNodes: List<SimpleNode>): VisualPillDetection {
      val sX = pxSnap.width.toFloat() / w.coerceAtLeast(1).toFloat()
      val sY = pxSnap.height.toFloat() / h.coerceAtLeast(1).toFloat()
      val nodePill = AFreeBotEngine.findVideoDetailLikePillNode(curNodes, w, h)?.let {
        RectTarget(
          (it.left * sX).toInt(),
          (it.top * sY).toInt(),
          (it.right * sX).toInt(),
          (it.bottom * sY).toInt(),
          fromNode = true,
        )
      }
      val (bandTop, bandBot) = AFreeBotEngine.findVideoDetailBandY(curNodes, h)
      return AFreePixelDetector.detectVideoDetailPillAuto(
        pixels = pxSnap.pixels,
        width = pxSnap.width,
        height = pxSnap.height,
        nodeBounds = nodePill,
        bandTopPx = bandTop?.let { (it * sY).toInt() },
        bandBottomPx = bandBot?.let { (it * sY).toInt() },
      )
    }

    var curNodes = nodes
    var curSnap = snap
    var pill = detectPill(curSnap, curNodes)
    val pillWaitDeadline = System.currentTimeMillis() + 2_200L
    while (pill.state == LikeColorState.UNKNOWN && System.currentTimeMillis() < pillWaitDeadline && stillRunningOnAfree(w, h)) {
      delay(openPollMs.coerceAtLeast(160L))
      val freshSnap = captureScreenPixels(maxAgeMs = 0L) ?: continue
      curNodes = snapshotNodes()
      curSnap = freshSnap
      pill = detectPill(curSnap, curNodes)
    }

    when (pill.state) {
      LikeColorState.ORANGE_LIKED -> {
        if (visitedKey != null) {
          failedDetailCounts.remove(visitedKey)
          AFreeCoordinator.markVideoVisited(cardBaseKey, cardThumbHash)
        }
        AFreeCoordinator.recordVideoCompleted(
          liked = false,
          alreadyLiked = true,
          detail = "Vidéo déjà orange ♥ — protégée (0 délike)",
        )
      }

      LikeColorState.UNKNOWN -> {
        if (visitedKey != null) {
          val fails = (failedDetailCounts[visitedKey] ?: 0) + 1
          failedDetailCounts[visitedKey] = fails
          if (fails >= 2) {
            failedDetailCounts.remove(visitedKey)
            AFreeCoordinator.markVideoVisited(cardBaseKey, cardThumbHash)
          }
        }
        AFreeCoordinator.recordAmbiguousSkip("Pilule J'aime non reconnue (0 délike) → retour liste")
      }

      LikeColorState.NOT_LIKED -> {
        if (stillRunningOnAfree(w, h)) {
          // PRE-TAP STRICT RE-CHECK (reuses fresh snapshot if <150ms old)
          val freshSnap = captureScreenPixels(maxAgeMs = 150L)
          if (freshSnap != null) {
            val freshNodes = snapshotNodes()
            val freshPill = detectPill(freshSnap, freshNodes)
            when (AFreeBotEngine.decideStrictLikeAction(freshPill.state, tapsPerformed = 0, sawOrangeBefore = false)) {
              StrictLikeDecision.SKIP_ALREADY_LIKED -> {
                if (visitedKey != null) {
                  failedDetailCounts.remove(visitedKey)
                  AFreeCoordinator.markVideoVisited(cardBaseKey, cardThumbHash)
                }
                AFreeCoordinator.recordVideoCompleted(
                  liked = false,
                  alreadyLiked = true,
                  detail = "Vidéo déjà orange ♥ (pré-vérif) — 0 délike",
                )
                if (stillRunningOnAfree(w, h)) {
                  AFreeCoordinator.updatePhase(BotPhase.CLOSING_VIDEO, "Retour à la liste…")
                  closeVideoDetailScreen(freshNodes, freshSnap, w, h, speed)
                }
                return
              }
              StrictLikeDecision.WAIT_OR_SKIP_UNKNOWN -> {
                AFreeCoordinator.recordAmbiguousSkip("Pilule devenue incertaine (0 délike) → retour liste")
                if (stillRunningOnAfree(w, h)) {
                  AFreeCoordinator.updatePhase(BotPhase.CLOSING_VIDEO, "Retour à la liste…")
                  closeVideoDetailScreen(freshNodes, freshSnap, w, h, speed)
                }
                return
              }
              else -> {
                curSnap = freshSnap
                curNodes = freshNodes
                pill = freshPill
              }
            }
          }

          val sX = curSnap.width.toFloat() / w.coerceAtLeast(1).toFloat()
          val sY = curSnap.height.toFloat() / h.coerceAtLeast(1).toFloat()
          val tapX = pill.centerX / sX
          val tapY = pill.centerY / sY
          AFreeCoordinator.updatePhase(BotPhase.LIKING, "Like vidéo…")
          if (dispatchSafeTap(tapX, tapY, speed.tapDurationMs, w, h)) {
            AFreeCoordinator.updatePhase(BotPhase.VERIFYING, "Vérification pilule orange…")
            val (afterState, sawOrange) = pollVideoPillOrangeAfterTap(pill, curNodes, w, h, speed)
            var finalConfirmed = false
            var recovered = false

            if (afterState == LikeColorState.ORANGE_LIKED) {
              delay(AFreeBotEngine.ANTI_UNLIKE_STABILITY_DELAY_MS)
              val checkSnap = captureScreenPixels()
              val stableState = if (checkSnap != null) detectPill(checkSnap, snapshotNodes()).state else LikeColorState.UNKNOWN
              if (stableState == LikeColorState.ORANGE_LIKED || stableState == LikeColorState.UNKNOWN) {
                finalConfirmed = true
              } else if (
                AFreeBotEngine.decideStrictLikeAction(stableState, tapsPerformed = 1, sawOrangeBefore = true) ==
                StrictLikeDecision.RECOVERY_RELIKE_ONCE
              ) {
                AFreeCoordinator.updatePhase(BotPhase.RECOVERING_UNLIKE, "Délike vidéo détecté → re-like…")
                delay(60L)
                if (dispatchSafeTap(tapX, tapY, speed.tapDurationMs, w, h)) {
                  val (reAfter, _) = pollVideoPillOrangeAfterTap(pill, curNodes, w, h, speed)
                  if (reAfter == LikeColorState.ORANGE_LIKED) {
                    finalConfirmed = true
                    recovered = true
                  }
                }
              }
            } else {
              val currentSnap = captureScreenPixels()
              val currentState = if (currentSnap != null) detectPill(currentSnap, snapshotNodes()).state else LikeColorState.UNKNOWN
              when (AFreeBotEngine.decideStrictLikeAction(currentState, tapsPerformed = 1, sawOrangeBefore = sawOrange)) {
                StrictLikeDecision.SKIP_ALREADY_LIKED -> {
                  finalConfirmed = true
                }
                StrictLikeDecision.RECOVERY_RELIKE_ONCE -> {
                  AFreeCoordinator.updatePhase(BotPhase.RECOVERING_UNLIKE, "Re-like de secours vidéo…")
                  delay(60L)
                  if (dispatchSafeTap(tapX, tapY, speed.tapDurationMs, w, h)) {
                    val (reAfter, _) = pollVideoPillOrangeAfterTap(pill, curNodes, w, h, speed)
                    if (reAfter == LikeColorState.ORANGE_LIKED) {
                      finalConfirmed = true
                      recovered = true
                    }
                  }
                }
                else -> Unit
              }
            }

            val elapsed = System.currentTimeMillis() - startedAtMs
            if (recovered) {
              AFreeCoordinator.recordAccidentalUnlikeRecovered("Délike accidentel corrigé → vidéo re-likée ♥")
            }
            if (finalConfirmed) {
              if (visitedKey != null) {
                failedDetailCounts.remove(visitedKey)
                AFreeCoordinator.markVideoVisited(cardBaseKey, cardThumbHash)
              }
              AFreeCoordinator.recordVideoCompleted(
                liked = true,
                latencyMs = elapsed,
                detail = if (recovered) "Vidéo re-likée (orange confirmé ♥)" else "Vidéo likée (orange confirmé ♥)",
              )
            } else {
              if (visitedKey != null) {
                val fails = (failedDetailCounts[visitedKey] ?: 0) + 1
                failedDetailCounts[visitedKey] = fails
                if (fails >= 2) {
                  failedDetailCounts.remove(visitedKey)
                  AFreeCoordinator.markVideoVisited(cardBaseKey, cardThumbHash)
                }
              }
              AFreeCoordinator.recordAmbiguousSkip("Vidéo non confirmée orange (0 double-tap aveugle) → retour liste")
            }
          }
        }
      }
    }

    if (stillRunningOnAfree(w, h)) {
      AFreeCoordinator.updatePhase(BotPhase.CLOSING_VIDEO, "Retour à la liste…")
      closeVideoDetailScreen(curNodes, curSnap, w, h, speed)
    }
  }

  private suspend fun pollVideoPillOrangeAfterTap(
    pill: VisualPillDetection,
    nodes: List<SimpleNode>,
    w: Int,
    h: Int,
    speed: SpeedProfile,
  ): Pair<LikeColorState, Boolean> {
    val initDelay = AFreeBotEngine.effectiveInitialVerifyDelayMs(speed.initialVerifyDelayMs)
    val pollMs = AFreeBotEngine.effectiveVerifyPollMs(speed.verifyPollMs)
    val windowMs = maxOf(AFreeBotEngine.effectiveVerifyWindowMs(speed.verifyMaxWaitMs), adaptiveShotIntervalMs + 420L)

    delay(initDelay)
    val (bandTop, bandBot) = AFreeBotEngine.findVideoDetailBandY(nodes, h)
    val deadline = System.currentTimeMillis() + windowMs
    var lastState = LikeColorState.UNKNOWN
    var sawOrange = false
    var validCaptures = 0
    while (stillRunningOnAfree(w, h)) {
      val after = captureScreenPixels(maxAgeMs = 0L)
      if (after != null) {
        validCaptures++
        val sY = after.height.toFloat() / h.coerceAtLeast(1).toFloat()
        val autoPill = AFreePixelDetector.detectVideoDetailPillAuto(
          pixels = after.pixels,
          width = after.width,
          height = after.height,
          nodeBounds = null,
          bandTopPx = bandTop?.let { (it * sY).toInt() },
          bandBottomPx = bandBot?.let { (it * sY).toInt() },
        )
        if (autoPill.state == LikeColorState.ORANGE_LIKED) {
          sawOrange = true
          return LikeColorState.ORANGE_LIKED to true
        }
        lastState = AFreePixelDetector.classifyVideoDetailPill(
          after.pixels,
          after.width,
          after.height,
          pill.left.coerceIn(0, after.width - 1),
          pill.top.coerceIn(0, after.height - 1),
          pill.right.coerceIn(0, after.width - 1),
          pill.bottom.coerceIn(0, after.height - 1),
        )
        if (lastState == LikeColorState.ORANGE_LIKED) {
          sawOrange = true
          return LikeColorState.ORANGE_LIKED to true
        }
      }
      if (System.currentTimeMillis() >= deadline && validCaptures >= 1) break
      if (System.currentTimeMillis() >= deadline + 1_200L) break
      delay(pollMs)
    }
    return lastState to sawOrange
  }

  private suspend fun closeVideoDetailScreen(
    nodes: List<SimpleNode>,
    snap: PixelSnapshot,
    w: Int,
    h: Int,
    speed: SpeedProfile,
  ) {
    val nodeClose = AFreeBotEngine.findVideoDetailCloseNode(nodes, w, h)
    val autoClose = AFreePixelDetector.detectVideoDetailCloseAuto(snap.pixels, snap.width, snap.height)
    val closeX = nodeClose?.x ?: autoClose?.let { it.first * (w.toFloat() / snap.width.coerceAtLeast(1)) } ?: (w * 0.925f)
    val closeY = nodeClose?.y ?: autoClose?.let { it.second * (h.toFloat() / snap.height.coerceAtLeast(1)) } ?: (h * 0.088f)
    dispatchSafeTap(closeX, closeY, speed.tapDurationMs, w, h)

    val startCloseMs = System.currentTimeMillis()
    val returnDeadline = startCloseMs + 2_400L
    var backFallbackUsed = false
    var secondBackUsed = false
    while (System.currentTimeMillis() < returnDeadline && stillRunningOnAfree(w, h)) {
      delay(speed.videoOpenPollMs.coerceAtLeast(60L))
      val elapsed = System.currentTimeMillis() - startCloseMs
      if (!backFallbackUsed && elapsed >= 550L && isAfreeForegroundFullScreen(w, h)) {
        backFallbackUsed = true
        invalidateScreenshotCache()
        performGlobalAction(GLOBAL_ACTION_BACK)
        delay(180L)
      }
      val curNodes = snapshotNodes()
      val curSnap = captureScreenPixels(maxAgeMs = 0L)
      val curType = if (curSnap != null) {
        classifyScreenWithVision(curNodes, curSnap, w, h)
      } else {
        AFreeBotEngine.classifyScreen(curNodes, w, h, pixelTab = null, pixelVideoDetail = false)
      }
      if (curType != AFreeScreenType.VIDEO_DETAIL && (curSnap != null || curType == AFreeScreenType.VIDEO_LIST || curType == AFreeScreenType.SHORTS_FEED)) {
        delay(speed.videoReturnSettleMs.coerceAtLeast(60L))
        return
      }
      if (backFallbackUsed && !secondBackUsed && elapsed >= 1_450L && isAfreeForegroundFullScreen(w, h)) {
        secondBackUsed = true
        invalidateScreenshotCache()
        performGlobalAction(GLOBAL_ACTION_BACK)
        delay(180L)
      }
    }
  }

  private fun stillRunningOnAfree(w: Int, h: Int): Boolean {
    val st = AFreeCoordinator.state.value
    return st.isRunning && !st.isPaused && st.remoteAllowed && !st.maintenanceActive && isAfreeForegroundFullScreen(w, h)
  }

  private fun screenDimensions(): Pair<Int, Int> {
    val wm = getSystemService(WINDOW_SERVICE) as WindowManager
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      val b = wm.currentWindowMetrics.bounds
      b.width() to b.height()
    } else {
      val dm = DisplayMetrics()
      @Suppress("DEPRECATION")
      wm.defaultDisplay.getRealMetrics(dm)
      dm.widthPixels to dm.heightPixels
    }
  }

  private fun snapshotNodes(): List<SimpleNode> {
    val root = rootInActiveWindow ?: return emptyList()
    val out = ArrayList<SimpleNode>(96)
    val rect = Rect()
    fun walk(node: AccessibilityNodeInfo?, depth: Int) {
      if (node == null || depth > 24 || out.size >= 260) return
      node.getBoundsInScreen(rect)
      if (rect.width() > 0 && rect.height() > 0) {
        val txt = node.text?.toString().orEmpty()
        val desc = node.contentDescription?.toString().orEmpty()
        val vid = node.viewIdResourceName.orEmpty()
        if (txt.isNotBlank() || desc.isNotBlank() || node.isClickable || node.isScrollable || vid.isNotBlank()) {
          out.add(
            SimpleNode(
              text = txt,
              contentDesc = desc,
              className = node.className?.toString().orEmpty(),
              left = rect.left,
              top = rect.top,
              right = rect.right,
              bottom = rect.bottom,
              isClickable = node.isClickable,
              isScrollable = node.isScrollable,
              viewId = vid,
            ),
          )
        }
      }
      val count = node.childCount
      for (i in 0 until count) {
        walk(node.getChild(i), depth + 1)
      }
    }
    runCatching { walk(root, 0) }
    return out
  }

  private suspend fun dispatchSafeTap(x: Float, y: Float, durationMs: Long, screenW: Int, screenH: Int): Boolean {
    if (externalWindowActive || !isAfreeForegroundFullScreen(screenW, screenH)) {
      AFreeCoordinator.updatePhase(BotPhase.WAITING_AFREE, "Pause sécurité (hors plein écran AFree)")
      return false
    }
    invalidateScreenshotCache()
    return suspendCancellableCoroutine { cont ->
      val path = Path().apply { moveTo(x, y) }
      val gesture = GestureDescription.Builder()
        .addStroke(GestureDescription.StrokeDescription(path, 0L, durationMs.coerceAtLeast(38L)))
        .build()
      val dispatched = dispatchGesture(
        gesture,
        object : GestureResultCallback() {
          override fun onCompleted(gestureDescription: GestureDescription?) {
            if (cont.isActive) cont.resume(true)
          }

          override fun onCancelled(gestureDescription: GestureDescription?) {
            if (cont.isActive) cont.resume(false)
          }
        },
        null,
      )
      if (!dispatched && cont.isActive) cont.resume(false)
    }
  }

  private suspend fun dispatchSafeSwipe(
    x1: Float,
    y1: Float,
    x2: Float,
    y2: Float,
    durationMs: Long,
    screenW: Int,
    screenH: Int,
    holdAtEndMs: Long = 0L,
  ): Boolean {
    if (externalWindowActive || !isAfreeForegroundFullScreen(screenW, screenH)) {
      AFreeCoordinator.updatePhase(BotPhase.WAITING_AFREE, "Swipe bloqué (Applications récentes / arrière-plan)")
      return false
    }
    invalidateScreenshotCache()
    return suspendCancellableCoroutine { cont ->
      val dragMs = durationMs.coerceAtLeast(45L)
      val dragPath = Path().apply {
        moveTo(x1, y1)
        lineTo(x2, y2)
      }
      val gesture = if (holdAtEndMs > 0L && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val stroke1 = GestureDescription.StrokeDescription(dragPath, 0L, dragMs, true)
        val holdPath = Path().apply {
          moveTo(x2, y2)
          lineTo(x2, y2)
        }
        val stroke2 = stroke1.continueStroke(holdPath, dragMs, holdAtEndMs, false)
        GestureDescription.Builder()
          .addStroke(stroke1)
          .addStroke(stroke2)
          .build()
      } else {
        GestureDescription.Builder()
          .addStroke(GestureDescription.StrokeDescription(dragPath, 0L, dragMs))
          .build()
      }
      val dispatched = dispatchGesture(
        gesture,
        object : GestureResultCallback() {
          override fun onCompleted(gestureDescription: GestureDescription?) {
            if (cont.isActive) cont.resume(true)
          }

          override fun onCancelled(gestureDescription: GestureDescription?) {
            if (cont.isActive) cont.resume(false)
          }
        },
        null,
      )
      if (!dispatched && cont.isActive) cont.resume(false)
    }
  }

  private data class PixelSnapshot(val pixels: IntArray, val width: Int, val height: Int)
  private data class ShotOutcome(val snap: PixelSnapshot?, val errorCode: Int)

  private suspend fun captureScreenPixels(maxAgeMs: Long = 0L, maxRetries: Int = 2): PixelSnapshot? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
    val nowCached = System.currentTimeMillis()
    val cached = lastShotSnap
    if (maxAgeMs > 0L &&
      cached != null &&
      nowCached - lastShotAtMs <= maxAgeMs &&
      lastShotAtMs >= lastUiGestureAtMs &&
      lastShotAtMs >= lastScreenChangeMs
    ) {
      return cached
    }

    repeat(maxRetries + 1) { attempt ->
      val elapsedSinceShot = System.currentTimeMillis() - lastShotAtMs
      if (elapsedSinceShot in 0L until adaptiveShotIntervalMs) {
        delay(adaptiveShotIntervalMs - elapsedSinceShot)
      }
      val outcome = withTimeoutOrNull(1_800L) { takeScreenshotOnce() } ?: ShotOutcome(null, -1)
      if (outcome.snap != null) {
        lastShotSnap = outcome.snap
        lastShotAtMs = System.currentTimeMillis()
        adaptiveShotIntervalMs = (adaptiveShotIntervalMs - 20L).coerceAtLeast(140L)
        return outcome.snap
      }
      if (outcome.errorCode == ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT) {
        adaptiveShotIntervalMs = when {
          adaptiveShotIntervalMs < 380L -> 380L
          adaptiveShotIntervalMs < 1_040L -> 1_040L
          else -> adaptiveShotIntervalMs
        }
      }
      if (attempt < maxRetries) {
        delay(adaptiveShotIntervalMs.coerceAtLeast(220L))
      }
    }
    return null
  }

  private suspend fun takeScreenshotOnce(): ShotOutcome {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return ShotOutcome(null, -1)
    return suspendCancellableCoroutine { cont ->
      takeScreenshot(
        Display.DEFAULT_DISPLAY,
        mainExecutor,
        object : TakeScreenshotCallback {
          override fun onSuccess(screenshot: ScreenshotResult) {
            val snap = runCatching {
              val hw = screenshot.hardwareBuffer
              val cs = screenshot.colorSpace
              val wrapped = Bitmap.wrapHardwareBuffer(hw, cs)
              hw.close()
              if (wrapped == null) return@runCatching null
              val sw = wrapped.copy(Bitmap.Config.ARGB_8888, false)
              wrapped.recycle()
              val targetW = sw.width.coerceAtMost(720)
              val scale = targetW.toFloat() / sw.width.coerceAtLeast(1).toFloat()
              val targetH = (sw.height * scale).toInt().coerceAtLeast(1)
              val scaled = if (targetW < sw.width) {
                Bitmap.createScaledBitmap(sw, targetW, targetH, false).also { sw.recycle() }
              } else {
                sw
              }
              val px = IntArray(scaled.width * scaled.height)
              scaled.getPixels(px, 0, scaled.width, 0, 0, scaled.width, scaled.height)
              val result = PixelSnapshot(px, scaled.width, scaled.height)
              scaled.recycle()
              result
            }.getOrNull()
            if (cont.isActive) cont.resume(ShotOutcome(snap, 0))
          }

          override fun onFailure(errorCode: Int) {
            if (cont.isActive) cont.resume(ShotOutcome(null, errorCode))
          }
        },
      )
    }
  }
}
