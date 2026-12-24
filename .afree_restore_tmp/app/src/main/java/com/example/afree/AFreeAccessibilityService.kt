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
import kotlin.coroutines.resume

/**
 * 100% Automatic AccessibilityService for A-Free-Bot on AFree (com.arround.afree):
 * - Zero manual positioning: detects Shorts heart, Vidéos thumbnails, Like pill, tabs, and Close '×' automatically.
 * - Recents / Overview protection: monitors active windows & fullscreen bounds continuously and blocks EVERY tap/swipe
 *   if AFree leaves fullscreen foreground (e.g. Recent Apps / Launcher / SystemUI) so AFree is NEVER swiped away!
 * - Mode Shorts: auto-finds heart button on right strip -> taps only if NOT_LIKED -> verifies ORANGE -> swipes UP.
 * - Mode Vidéos: detects ALL visible thumbnails top-to-bottom -> opens Card 1 -> likes pill -> returns -> opens Card 2
 *   right below Card 1 -> only scrolls gently when all full visible cards on screen are finished.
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

  private var lastShortsSignature = ""
  private var sameShortsStreak = 0
  private var shortsUnknownStreak = 0
  private var emptyScrollStreak = 0
  private var lastScreenHash = ""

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

  /**
   * Ironclad Recents / Overview / Multi-window protection:
   * Returns true ONLY when AFree is genuinely full-screen in the foreground — never in Recent Apps!
   */
  private fun isAfreeForegroundFullScreen(screenW: Int, screenH: Int): Boolean {
    val root = rootInActiveWindow ?: return false
    val pkg = root.packageName?.toString()
    if (!AFreeBotEngine.isAfreePackage(pkg)) return false

    // In Android Recent Apps / Overview, the AFree window card is scaled down (< 92% width or < 82% height)
    val rect = Rect()
    root.getBoundsInScreen(rect)
    if (rect.width() < (screenW * 0.90f).toInt() || rect.height() < (screenH * 0.80f).toInt()) {
      return false
    }

    // Check interactive windows to catch Launcher / Overview / SystemUI overlays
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
        // Another application window (e.g., Launcher / Recents) is visible!
        return false
      }
      if (winLower.contains("launcher") || winLower.contains("recents") || winLower.contains("trebuchet")) {
        return false
      }
      if (winType == AccessibilityWindowInfo.TYPE_SYSTEM && winLower.contains("systemui")) {
        val wb = Rect()
        win.getBoundsInScreen(wb)
        // A full/large SystemUI window covering the center means Notification Shade or Recents!
        if (wb.width() > screenW * 0.7f && wb.height() > screenH * 0.35f) {
          return false
        }
      }
    }
    externalWindowActive = false
    return true
  }

  // =====================================================================
  // MODE SHORTS — Auto Heart Detection -> Orange -> Fast Swipe UP
  // =====================================================================
  private suspend fun runShortsStep(s: AFreeState, w: Int, h: Int) {
    val speed = s.speedProfile
    val snap = captureScreenPixels() ?: run {
      AFreeCoordinator.updatePhase(BotPhase.SCANNING, "Attente capture écran…")
      delay(160L)
      return
    }
    if (!isAfreeForegroundFullScreen(w, h)) return

    val nodes = snapshotNodes()
    val scaleX = snap.width.toFloat() / w.coerceAtLeast(1).toFloat()
    val scaleY = snap.height.toFloat() / h.coerceAtLeast(1).toFloat()
    val (screenType, nodeHeart, detected) = withContext(Dispatchers.Default) {
      val tabBounds = AFreeBotEngine.findTabBarBounds(nodes, h)
      val pixelTab = AFreePixelDetector.detectActiveTabFromOrangeUnderline(
        pixels = snap.pixels,
        width = snap.width,
        height = snap.height,
        tabBarTopPx = tabBounds?.first?.let { (it * scaleY).toInt() },
        tabBarBottomPx = tabBounds?.second?.let { (it * scaleY).toInt() },
      )
      val st = AFreeBotEngine.classifyScreen(nodes, w, h, pixelTab)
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
    val tapX = nodeHeart?.x ?: (detected.centerX / scaleX)
    val tapY = nodeHeart?.y ?: (detected.centerY / scaleY)
    val radiusPx = (snap.width * 0.054f).toInt().coerceIn(12, 72)

    val sig = AFreeBotEngine.extractShortsSignature(nodes, w, h)

    when (detected.state) {
      LikeColorState.ORANGE_LIKED -> {
        shortsUnknownStreak = 0
        AFreeCoordinator.recordAlreadyLikedSkipped("Short déjà orange ♥ — scroll direct")
        scrollNextShort(w, h, speed)
        lastShortsSignature = sig
        sameShortsStreak = 0
        return
      }

      LikeColorState.UNKNOWN -> {
        shortsUnknownStreak++
        if (shortsUnknownStreak < 2) {
          AFreeCoordinator.updatePhase(BotPhase.SCANNING, "Détection cœur Shorts…")
          delay(speed.verifyPollMs * 2L)
          return
        }
        shortsUnknownStreak = 0
        AFreeCoordinator.recordAmbiguousSkip("Cœur Shorts non détecté (0 délike) → scroll")
        scrollNextShort(w, h, speed)
        return
      }

      LikeColorState.NOT_LIKED -> {
        shortsUnknownStreak = 0
        if (!stillRunningOnAfree(w, h)) return

        AFreeCoordinator.updatePhase(BotPhase.LIKING, "Like Short…")
        if (!dispatchSafeTap(tapX, tapY, speed.tapDurationMs, w, h)) return

        // Single-tap + fast orange polling (NEVER double-tap Like so we NEVER unlike!)
        AFreeCoordinator.updatePhase(BotPhase.VERIFYING, "Vérification orange…")
        val verified = pollShortsOrangeAfterTap(detected.centerX, detected.centerY, radiusPx, w, h, speed)

        val elapsed = System.currentTimeMillis() - startMs
        if (verified == LikeColorState.ORANGE_LIKED) {
          AFreeCoordinator.recordLikeSuccess(elapsed, "Short liké (orange confirmé ♥)")
        } else {
          AFreeCoordinator.recordAmbiguousSkip("Short non confirmé orange → suivant")
        }

        if (stillRunningOnAfree(w, h)) {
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

  private suspend fun pollShortsOrangeAfterTap(
    hcx: Int,
    hcy: Int,
    radiusPx: Int,
    w: Int,
    h: Int,
    speed: SpeedProfile,
  ): LikeColorState {
    delay(speed.initialVerifyDelayMs)
    val deadline = System.currentTimeMillis() + speed.verifyMaxWaitMs
    var lastState = LikeColorState.UNKNOWN
    while (stillRunningOnAfree(w, h)) {
      val after = captureScreenPixels()
      if (after != null) {
        if (AFreePixelDetector.scanShortsRightStripForOrangeHeart(after.pixels, after.width, after.height).found) {
          return LikeColorState.ORANGE_LIKED
        }
        lastState = AFreePixelDetector.classifyShortsHeart(
          pixels = after.pixels,
          width = after.width,
          height = after.height,
          centerX = hcx,
          centerY = hcy,
          radiusPx = radiusPx,
          nodeFound = true,
        )
        if (lastState == LikeColorState.ORANGE_LIKED) {
          return LikeColorState.ORANGE_LIKED
        }
      }
      if (System.currentTimeMillis() >= deadline) break
      delay(speed.verifyPollMs)
    }
    return lastState
  }

  private suspend fun scrollNextShort(w: Int, h: Int, speed: SpeedProfile, stronger: Boolean = false) {
    if (!stillRunningOnAfree(w, h)) return
    AFreeCoordinator.updatePhase(BotPhase.SCROLLING, "Short suivant…")
    val startY = if (stronger) h * 0.80f else h * 0.74f
    val endY = if (stronger) h * 0.16f else h * 0.22f
    dispatchSafeSwipe(w * 0.46f, startY, w * 0.46f, endY, speed.swipeMs, w, h)
    AFreeCoordinator.recordScroll()
    delay(speed.scrollSettleMs)
  }

  // =====================================================================
  // MODE VIDÉOS — Top-to-Bottom Video Cards -> Tap Thumbnail -> Pill -> Close -> Next Card Below
  // =====================================================================
  private suspend fun runVideosStep(s: AFreeState, w: Int, h: Int) {
    val speed = s.speedProfile
    val snap = captureScreenPixels() ?: run {
      AFreeCoordinator.updatePhase(BotPhase.SCANNING, "Attente capture écran…")
      delay(160L)
      return
    }
    if (!isAfreeForegroundFullScreen(w, h)) return

    val nodes = snapshotNodes()
    val scaleX = snap.width.toFloat() / w.coerceAtLeast(1).toFloat()
    val scaleY = snap.height.toFloat() / h.coerceAtLeast(1).toFloat()
    val screenType = withContext(Dispatchers.Default) {
      val tabBounds = AFreeBotEngine.findTabBarBounds(nodes, h)
      val pixelTab = AFreePixelDetector.detectActiveTabFromOrangeUnderline(
        pixels = snap.pixels,
        width = snap.width,
        height = snap.height,
        tabBarTopPx = tabBounds?.first?.let { (it * scaleY).toInt() },
        tabBarBottomPx = tabBounds?.second?.let { (it * scaleY).toInt() },
      )
      AFreeBotEngine.classifyScreen(nodes, w, h, pixelTab)
    }

    // 1. Inside VIDEO_DETAIL: check Like pill, like if needed, close cleanly, wait for VIDEO_LIST!
    if (screenType == AFreeScreenType.VIDEO_DETAIL) {
      handleVideoDetailScreen(s, nodes, snap, w, h)
      return
    }

    // 2. If on SHORTS or CHAINES, switch cleanly to Vidéos tab!
    if (screenType == AFreeScreenType.SHORTS_FEED || screenType == AFreeScreenType.CHAINES_TAB) {
      AFreeCoordinator.updatePhase(BotPhase.SWITCHING_TAB, "Bascule vers Vidéos…")
      val videosTab = AFreeBotEngine.findTabCenter(nodes, AFreeMode.VIDEOS, w, h)
      dispatchSafeTap(videosTab.x, videosTab.y, speed.tapDurationMs, w, h)
      if (speed.scrollSettleMs > 0L) delay(speed.scrollSettleMs)
      return
    }

    // 3. On VIDEO_LIST: automatically detect ALL visible video thumbnails top-to-bottom on worker pool!
    val (cards, screenHash) = withContext(Dispatchers.Default) {
      val visualThumbnails = AFreePixelDetector.detectVideoThumbnailsFromPixels(snap.pixels, snap.width, snap.height)
      val c = AFreeBotEngine.findVideoCards(nodes, visualThumbnails, w, h, scaleX, scaleY)
      val sh = AFreePixelDetector.computeRegionHash(
        snap.pixels, snap.width, snap.height,
        0, (snap.height * 0.08f).toInt(),
        snap.width - 1, (snap.height * 0.80f).toInt(),
      )
      c to sh
    }

    // Choose top-most UNVISITED FULL video card first (so Card 1 -> Card 2 -> Card 3 in strict downward order!)
    var chosen: Pair<VideoCardTarget, String>? = null
    var unvisitedPartial: VideoCardTarget? = null
    for (card in cards) {
      val thumbHash = AFreePixelDetector.computeRegionHash(
        snap.pixels, snap.width, snap.height,
        (card.thumbLeft * scaleX).toInt(),
        (card.thumbTop * scaleY).toInt(),
        (card.thumbRight * scaleX).toInt(),
        (card.thumbBottom * scaleY).toInt(),
      )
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
            val thumbHash = AFreePixelDetector.computeRegionHash(
              snap.pixels, snap.width, snap.height,
              (card.thumbLeft * scaleX).toInt(),
              (card.thumbTop * scaleY).toInt(),
              (card.thumbRight * scaleX).toInt(),
              (card.thumbBottom * scaleY).toInt(),
            )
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
          "Prochaine vidéo détectée → ajustement ciblé…"
        } else {
          "Défilement ciblé vers vidéo suivante…"
        }
        AFreeCoordinator.updatePhase(BotPhase.SCROLLING, statusMsg)
        val dragDur = (speed.swipeMs * 1.45f).toLong().coerceIn(135L, 380L)
        val settleDur = (speed.scrollSettleMs * 1.05f).toLong().coerceAtLeast(115L)
        dispatchSafeSwipe(
          x1 = w * 0.50f,
          y1 = plan.startY,
          x2 = w * 0.50f,
          y2 = plan.endY,
          durationMs = dragDur,
          screenW = w,
          screenH = h,
          holdAtEndMs = 55L, // Zero-fling stop so RecyclerView lands cleanly on detected next video!
        )
        AFreeCoordinator.recordScroll()
        delay(settleDur)
        return
      }
    }

    emptyScrollStreak = 0
    val (card, thumbHash) = chosen
    AFreeCoordinator.markVideoVisited(card.baseKey, thumbHash)
    AFreeCoordinator.recordVideoOpened()
    val startMs = System.currentTimeMillis()
    val label = card.author.ifBlank { card.title }
    AFreeCoordinator.updatePhase(BotPhase.SCANNING, "Ouverture vidéo : $label…")

    // Tap DEAD CENTER on the video thumbnail (NEVER on descriptions!)
    if (!dispatchSafeTap(card.tapX, card.tapY, speed.tapDurationMs, w, h)) return

    // Poll until VIDEO_DETAIL opens cleanly (max 2.4s)
    var opened = false
    var detailNodes: List<SimpleNode> = emptyList()
    var detailSnap: PixelSnapshot? = null
    val deadline = System.currentTimeMillis() + 2_400L
    while (System.currentTimeMillis() < deadline && stillRunningOnAfree(w, h)) {
      delay(speed.videoOpenPollMs)
      val dNodes = snapshotNodes()
      val dSnap = captureScreenPixels() ?: continue
      val dTabBounds = AFreeBotEngine.findTabBarBounds(dNodes, h)
      val dTab = AFreePixelDetector.detectActiveTabFromOrangeUnderline(
        dSnap.pixels, dSnap.width, dSnap.height,
        dTabBounds?.first?.let { (it * (dSnap.height.toFloat() / h)).toInt() },
        dTabBounds?.second?.let { (it * (dSnap.height.toFloat() / h)).toInt() },
      )
      if (AFreeBotEngine.classifyScreen(dNodes, w, h, dTab) == AFreeScreenType.VIDEO_DETAIL) {
        opened = true
        detailNodes = dNodes
        detailSnap = dSnap
        break
      }
    }

    if (!opened || detailSnap == null) {
      AFreeCoordinator.recordAmbiguousSkip("Vidéo non ouverte — passage suivante")
      return
    }
    handleVideoDetailScreen(s, detailNodes, detailSnap, w, h, startMs)
  }

  private suspend fun handleVideoDetailScreen(
    s: AFreeState,
    nodes: List<SimpleNode>,
    snap: PixelSnapshot,
    w: Int,
    h: Int,
    startedAtMs: Long = System.currentTimeMillis(),
  ) {
    val speed = s.speedProfile
    val scaleX = snap.width.toFloat() / w.coerceAtLeast(1).toFloat()
    val scaleY = snap.height.toFloat() / h.coerceAtLeast(1).toFloat()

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

    var pill = detectPill(snap, nodes)
    var retries = 0
    while (pill.state == LikeColorState.UNKNOWN && retries < 4 && stillRunningOnAfree(w, h)) {
      delay(speed.videoOpenPollMs)
      val freshSnap = captureScreenPixels() ?: break
      val freshNodes = snapshotNodes()
      pill = detectPill(freshSnap, freshNodes)
      retries++
    }

    when (pill.state) {
      LikeColorState.ORANGE_LIKED -> {
        AFreeCoordinator.recordAlreadyLikedSkipped("Vidéo déjà orange ♥ — retour liste")
      }

      LikeColorState.UNKNOWN -> {
        AFreeCoordinator.recordAmbiguousSkip("Pilule J'aime non détectée (0 délike) → retour liste")
      }

      LikeColorState.NOT_LIKED -> {
        if (stillRunningOnAfree(w, h)) {
          val tapX = pill.centerX / scaleX
          val tapY = pill.centerY / scaleY
          AFreeCoordinator.updatePhase(BotPhase.LIKING, "Like vidéo…")
          if (dispatchSafeTap(tapX, tapY, speed.tapDurationMs, w, h)) {
            // Single-tap + fast orange polling (NEVER double-tap pill so we NEVER unlike!)
            AFreeCoordinator.updatePhase(BotPhase.VERIFYING, "Vérification pilule orange…")
            val afterState = pollVideoPillOrangeAfterTap(pill, nodes, w, h, speed)
            val elapsed = System.currentTimeMillis() - startedAtMs
            if (afterState == LikeColorState.ORANGE_LIKED) {
              AFreeCoordinator.recordLikeSuccess(elapsed, "Vidéo likée (orange confirmé ♥)")
            } else {
              AFreeCoordinator.recordAmbiguousSkip("Vidéo non confirmée orange → retour liste")
            }
          }
        }
      }
    }

    if (stillRunningOnAfree(w, h)) {
      AFreeCoordinator.updatePhase(BotPhase.CLOSING_VIDEO, "Retour à la liste…")
      closeVideoDetailScreen(nodes, snap, w, h, speed)
    }
  }

  private suspend fun pollVideoPillOrangeAfterTap(
    pill: VisualPillDetection,
    nodes: List<SimpleNode>,
    w: Int,
    h: Int,
    speed: SpeedProfile,
  ): LikeColorState {
    delay(speed.initialVerifyDelayMs)
    val (bandTop, bandBot) = AFreeBotEngine.findVideoDetailBandY(nodes, h)
    val deadline = System.currentTimeMillis() + speed.verifyMaxWaitMs
    var lastState = LikeColorState.UNKNOWN
    while (stillRunningOnAfree(w, h)) {
      val after = captureScreenPixels()
      if (after != null) {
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
          return LikeColorState.ORANGE_LIKED
        }
        lastState = AFreePixelDetector.classifyVideoDetailPill(
          after.pixels, after.width, after.height, pill.left, pill.top, pill.right, pill.bottom,
        )
        if (lastState == LikeColorState.ORANGE_LIKED) {
          return LikeColorState.ORANGE_LIKED
        }
      }
      if (System.currentTimeMillis() >= deadline) break
      delay(speed.verifyPollMs)
    }
    return lastState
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

    val returnDeadline = System.currentTimeMillis() + 1_600L
    var backFallbackUsed = false
    while (System.currentTimeMillis() < returnDeadline && stillRunningOnAfree(w, h)) {
      delay(speed.videoOpenPollMs)
      val curNodes = snapshotNodes()
      val curSnap = captureScreenPixels() ?: continue
      val tabBounds = AFreeBotEngine.findTabBarBounds(curNodes, h)
      val tab = AFreePixelDetector.detectActiveTabFromOrangeUnderline(
        curSnap.pixels, curSnap.width, curSnap.height,
        tabBounds?.first?.let { (it * (curSnap.height.toFloat() / h)).toInt() },
        tabBounds?.second?.let { (it * (curSnap.height.toFloat() / h)).toInt() },
      )
      val curType = AFreeBotEngine.classifyScreen(curNodes, w, h, tab)
      if (curType != AFreeScreenType.VIDEO_DETAIL) {
        delay(speed.videoReturnSettleMs)
        return
      }
      if (!backFallbackUsed && System.currentTimeMillis() > returnDeadline - 950L) {
        backFallbackUsed = true
        if (isAfreeForegroundFullScreen(w, h)) {
          performGlobalAction(GLOBAL_ACTION_BACK)
        }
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
    return suspendCancellableCoroutine { cont ->
      val path = Path().apply { moveTo(x, y) }
      val gesture = GestureDescription.Builder()
        .addStroke(GestureDescription.StrokeDescription(path, 0L, durationMs.coerceAtLeast(10L)))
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
    return suspendCancellableCoroutine { cont ->
      val dragMs = durationMs.coerceAtLeast(40L)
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

  private suspend fun captureScreenPixels(): PixelSnapshot? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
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
              val targetW = sw.width.coerceAtMost(420)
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
            if (cont.isActive) cont.resume(snap)
          }

          override fun onFailure(errorCode: Int) {
            if (cont.isActive) cont.resume(null)
          }
        },
      )
    }
  }
}
