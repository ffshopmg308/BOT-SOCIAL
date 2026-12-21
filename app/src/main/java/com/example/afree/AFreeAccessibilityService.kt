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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * High-speed AccessibilityService driving A-Free-Bot on AFree:
 * - Mode Shorts: check right-side heart circle pixels (+ entire right strip scan!) ->
 *   if ORANGE_LIKED: NEVER tap, swipe UP immediately!
 *   if NOT_LIKED: tap once -> verify ORANGE -> swipe UP immediately!
 * - Mode Vidéos: pick next unvisited card (author + title + thumbnail hash!) -> open ->
 *   check Video Detail pill pixels ->
 *   if ORANGE_LIKED: NEVER tap, close (X / Back) immediately!
 *   if NOT_LIKED: tap once -> verify ORANGE -> close (X / Back) immediately!
 *
 * Uses Android 11+ AccessibilityService.takeScreenshot() (no MediaProjection popup, ultra-fast!).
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
    // Active coroutine loop drives high-speed execution without spamming main thread.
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
        if (!s.isRunning || s.isPaused) {
          delay(250L)
          continue
        }
        val activePkg = rootInActiveWindow?.packageName?.toString()
        if (!AFreeBotEngine.isAfreePackage(activePkg)) {
          AFreeCoordinator.updatePhase(BotPhase.WAITING_AFREE, "En attente d'AFree…")
          delay(350L)
          continue
        }
        runCatching {
          when (s.mode) {
            AFreeMode.SHORTS -> runShortsStep(s)
            AFreeMode.VIDEOS -> runVideosStep(s)
          }
        }.onFailure { err ->
          AFreeCoordinator.log(LogKind.ERROR, "Erreur boucle : ${err.message ?: err.javaClass.simpleName}")
          delay(450L)
        }
        delay(AFreeCoordinator.state.value.speedPreset.loopDelayMs)
      }
    }
  }

  // =====================================================================
  // MODE SHORTS — Pixel-verified heart -> Orange -> Fast swipe UP
  // =====================================================================
  private suspend fun runShortsStep(s: AFreeState) {
    val speed = s.speedPreset
    val (w, h) = screenDimensions()
    val snap = captureScreenPixels() ?: run {
      AFreeCoordinator.updatePhase(BotPhase.SCANNING, "Attente capture écran…")
      delay(220L)
      return
    }
    val nodes = snapshotNodes()
    val pixelTab = AFreePixelDetector.detectActiveTabFromOrangeUnderline(snap.pixels, snap.width, snap.height)
    val screenType = AFreeBotEngine.classifyScreen(nodes, w, h, pixelTab)

    // Ensure we are on Shorts feed (not Video List or Video Detail)
    if (screenType == AFreeScreenType.VIDEO_DETAIL) {
      AFreeCoordinator.updatePhase(BotPhase.CLOSING_VIDEO, "Fermeture vidéo → Shorts…")
      val closeBtn = AFreeBotEngine.findVideoDetailCloseButton(nodes, w, h, s.calibration)
      dispatchTap(closeBtn.x, closeBtn.y, speed.tapDurationMs)
      delay(speed.scrollSettleMs)
      return
    }
    if (screenType == AFreeScreenType.VIDEO_LIST) {
      AFreeCoordinator.updatePhase(BotPhase.SWITCHING_TAB, "Bascule vers Shorts…")
      val shortsTab = AFreeBotEngine.findTabCenter(nodes, AFreeMode.SHORTS, w, h)
      dispatchTap(shortsTab.x, shortsTab.y, speed.tapDurationMs)
      delay(speed.scrollSettleMs)
      return
    }

    val startMs = System.currentTimeMillis()
    val heartTarget = AFreeBotEngine.findShortsHeartTarget(nodes, w, h, s.calibration)
    val scaleX = snap.width.toFloat() / w.coerceAtLeast(1).toFloat()
    val scaleY = snap.height.toFloat() / h.coerceAtLeast(1).toFloat()
    val hcx = (heartTarget.x * scaleX).toInt()
    val hcy = (heartTarget.y * scaleY).toInt()
    val heartRadiusPx = (snap.width * 0.056f).toInt().coerceIn(14, 72)

    // 1. STRICT ZERO-UNLIKE CHECK: check both exact target AND entire right-side Shorts strip!
    val stripOrange = AFreePixelDetector.scanShortsRightStripForOrangeHeart(snap.pixels, snap.width, snap.height)
    val targetColor = if (stripOrange.found) {
      LikeColorState.ORANGE_LIKED
    } else {
      AFreePixelDetector.classifyShortsHeart(
        pixels = snap.pixels,
        width = snap.width,
        height = snap.height,
        centerX = hcx,
        centerY = hcy,
        radiusPx = heartRadiusPx,
        nodeFound = heartTarget.fromNode,
      )
    }

    val sig = AFreeBotEngine.extractShortsSignature(nodes, w, h)

    when (targetColor) {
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
          AFreeCoordinator.updatePhase(BotPhase.SCANNING, "Couleur incertaine — revérification…")
          delay(140L)
          return
        }
        shortsUnknownStreak = 0
        AFreeCoordinator.recordAmbiguousSkip("Cœur Shorts incertain (0 délike) → scroll")
        scrollNextShort(w, h, speed)
        return
      }

      LikeColorState.NOT_LIKED -> {
        shortsUnknownStreak = 0
        if (!stillRunning()) return

        // Single crisp tap on the unliked heart
        AFreeCoordinator.updatePhase(BotPhase.LIKING, "Like Short…")
        dispatchTap(heartTarget.x, heartTarget.y, speed.tapDurationMs)

        // Verify heart turned SOLID ORANGE before scrolling!
        AFreeCoordinator.updatePhase(BotPhase.VERIFYING, "Vérification orange…")
        delay(speed.verifyDelayMs)
        var verifiedOrange = verifyShortsOrangeAfterTap(hcx, hcy, heartRadiusPx)

        // At most 1 safe retry ONLY if pixel check STILL strictly reads NOT_LIKED!
        if (verifiedOrange == LikeColorState.NOT_LIKED && stillRunning()) {
          AFreeCoordinator.updatePhase(BotPhase.LIKING, "Nouvel essai like (non orange)…")
          dispatchTap(heartTarget.x, heartTarget.y, speed.tapDurationMs)
          delay(speed.verifyDelayMs)
          verifiedOrange = verifyShortsOrangeAfterTap(hcx, hcy, heartRadiusPx)
        }

        val elapsed = System.currentTimeMillis() - startMs
        if (verifiedOrange == LikeColorState.ORANGE_LIKED) {
          AFreeCoordinator.recordLikeSuccess(elapsed, "Short liké (orange confirmé ♥)")
        } else {
          AFreeCoordinator.recordAmbiguousSkip("Short non confirmé orange → passage suivant")
        }

        if (stillRunning()) {
          scrollNextShort(w, h, speed)
          if (sig.isNotBlank() && sig == lastShortsSignature) {
            sameShortsStreak++
            if (sameShortsStreak >= 2) {
              // Extra strong swipe if ViewPager resisted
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

  private suspend fun verifyShortsOrangeAfterTap(hcx: Int, hcy: Int, radiusPx: Int): LikeColorState {
    val after = captureScreenPixels() ?: return LikeColorState.UNKNOWN
    if (AFreePixelDetector.scanShortsRightStripForOrangeHeart(after.pixels, after.width, after.height).found) {
      return LikeColorState.ORANGE_LIKED
    }
    return AFreePixelDetector.classifyShortsHeart(
      pixels = after.pixels,
      width = after.width,
      height = after.height,
      centerX = hcx,
      centerY = hcy,
      radiusPx = radiusPx,
      nodeFound = true,
    )
  }

  private suspend fun scrollNextShort(w: Int, h: Int, speed: SpeedPreset, stronger: Boolean = false) {
    AFreeCoordinator.updatePhase(BotPhase.SCROLLING, "Short suivant…")
    val startY = if (stronger) h * 0.82f else h * 0.76f
    val endY = if (stronger) h * 0.14f else h * 0.21f
    dispatchSwipe(w * 0.46f, startY, w * 0.46f, endY, speed.swipeMs)
    AFreeCoordinator.recordScroll()
    delay(speed.scrollSettleMs)
  }

  // =====================================================================
  // MODE VIDÉOS — List -> Open -> Pixel-verified pill -> Orange -> Close -> Next
  // =====================================================================
  private suspend fun runVideosStep(s: AFreeState) {
    val speed = s.speedPreset
    val (w, h) = screenDimensions()
    val snap = captureScreenPixels() ?: run {
      AFreeCoordinator.updatePhase(BotPhase.SCANNING, "Attente capture écran…")
      delay(220L)
      return
    }
    val nodes = snapshotNodes()
    val pixelTab = AFreePixelDetector.detectActiveTabFromOrangeUnderline(snap.pixels, snap.width, snap.height)
    val screenType = AFreeBotEngine.classifyScreen(nodes, w, h, pixelTab)

    // 1. If we're currently inside a VIDEO_DETAIL screen, handle Like + Close cleanly!
    if (screenType == AFreeScreenType.VIDEO_DETAIL) {
      handleVideoDetailScreen(s, nodes, snap, w, h)
      return
    }

    // 2. If we're on SHORTS feed, switch cleanly to the "Vidéos" tab first!
    if (screenType == AFreeScreenType.SHORTS_FEED) {
      AFreeCoordinator.updatePhase(BotPhase.SWITCHING_TAB, "Bascule vers Vidéos…")
      val videosTab = AFreeBotEngine.findTabCenter(nodes, AFreeMode.VIDEOS, w, h)
      dispatchTap(videosTab.x, videosTab.y, speed.tapDurationMs)
      delay(speed.scrollSettleMs)
      return
    }

    // 3. On VIDEO_LIST: find first UNVISITED video card (author + title + thumbnail hash!)
    val scaleX = snap.width.toFloat() / w.coerceAtLeast(1).toFloat()
    val scaleY = snap.height.toFloat() / h.coerceAtLeast(1).toFloat()
    val cards = AFreeBotEngine.findVideoCards(nodes, w, h)
    val screenHash = AFreePixelDetector.computeRegionHash(
      snap.pixels, snap.width, snap.height,
      0, (snap.height * 0.08f).toInt(),
      snap.width - 1, (snap.height * 0.80f).toInt(),
    )

    var nextCard: Pair<VideoCardTarget, String>? = null
    for (card in cards) {
      val thumbHash = AFreePixelDetector.computeRegionHash(
        snap.pixels, snap.width, snap.height,
        (card.thumbLeft * scaleX).toInt(),
        (card.thumbTop * scaleY).toInt(),
        (card.thumbRight * scaleX).toInt(),
        (card.thumbBottom * scaleY).toInt(),
      )
      val uniqueKey = "${card.baseKey}#$thumbHash"
      if (!AFreeCoordinator.isVideoVisited(uniqueKey)) {
        nextCard = card to uniqueKey
        break
      }
    }

    if (nextCard == null) {
      // All visible videos visited -> scroll DOWN to reveal the next videos!
      if (screenHash == lastScreenHash) {
        emptyScrollStreak++
        if (emptyScrollStreak >= 4) {
          emptyScrollStreak = 0
          AFreeCoordinator.updatePhase(BotPhase.SCANNING, "Bas de la liste — nouvelle tentative…")
          delay(500L)
        }
      } else {
        emptyScrollStreak = 0
        lastScreenHash = screenHash
      }
      AFreeCoordinator.updatePhase(BotPhase.SCROLLING, "Défilement vers prochaines vidéos…")
      dispatchSwipe(w * 0.50f, h * 0.78f, w * 0.50f, h * 0.22f, speed.swipeMs + 45L)
      AFreeCoordinator.recordScroll()
      delay(speed.scrollSettleMs + 90L)
      return
    }

    emptyScrollStreak = 0
    val (card, uniqueKey) = nextCard
    AFreeCoordinator.markVideoVisited(uniqueKey)
    AFreeCoordinator.recordVideoOpened()
    val startMs = System.currentTimeMillis()
    AFreeCoordinator.updatePhase(BotPhase.SCANNING, "Ouverture : ${card.author.ifBlank { card.title }}…")
    dispatchTap(card.tapX, card.tapY, speed.tapDurationMs)

    // Poll fast until VIDEO_DETAIL opens (max ~2.4s)
    var opened = false
    var detailNodes: List<SimpleNode> = emptyList()
    var detailSnap: PixelSnapshot? = null
    val deadline = System.currentTimeMillis() + 2_400L
    while (System.currentTimeMillis() < deadline && stillRunning()) {
      delay(speed.videoOpenPollMs)
      val dNodes = snapshotNodes()
      val dSnap = captureScreenPixels() ?: continue
      val dTab = AFreePixelDetector.detectActiveTabFromOrangeUnderline(dSnap.pixels, dSnap.width, dSnap.height)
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
    val speed = s.speedPreset
    val scaleX = snap.width.toFloat() / w.coerceAtLeast(1).toFloat()
    val scaleY = snap.height.toFloat() / h.coerceAtLeast(1).toFloat()
    val pill = AFreeBotEngine.findVideoDetailLikePillBounds(nodes, w, h, s.calibration)

    fun classifyPill(pxSnap: PixelSnapshot): LikeColorState =
      AFreePixelDetector.classifyVideoDetailPill(
        pixels = pxSnap.pixels,
        width = pxSnap.width,
        height = pxSnap.height,
        left = (pill.left * scaleX).toInt(),
        top = (pill.top * scaleY).toInt(),
        right = (pill.right * scaleX).toInt(),
        bottom = (pill.bottom * scaleY).toInt(),
      )

    var colorState = classifyPill(snap)

    // Brief re-check if player is still settling (NEVER tap on UNKNOWN!)
    var retries = 0
    while (colorState == LikeColorState.UNKNOWN && retries < 3 && stillRunning()) {
      delay(140L)
      val fresh = captureScreenPixels() ?: break
      colorState = classifyPill(fresh)
      retries++
    }

    when (colorState) {
      LikeColorState.ORANGE_LIKED -> {
        AFreeCoordinator.recordAlreadyLikedSkipped("Vidéo déjà orange ♥ — retour liste")
      }

      LikeColorState.UNKNOWN -> {
        AFreeCoordinator.recordAmbiguousSkip("Pilule J'aime incertaine (0 délike) → retour liste")
      }

      LikeColorState.NOT_LIKED -> {
        if (stillRunning()) {
          AFreeCoordinator.updatePhase(BotPhase.LIKING, "Like vidéo…")
          dispatchTap(pill.centerX, pill.centerY, speed.tapDurationMs)
          AFreeCoordinator.updatePhase(BotPhase.VERIFYING, "Vérification pilule orange…")
          delay(speed.verifyDelayMs)

          var afterState = captureScreenPixels()?.let(::classifyPill) ?: LikeColorState.UNKNOWN
          if (afterState == LikeColorState.NOT_LIKED && stillRunning()) {
            dispatchTap(pill.centerX, pill.centerY, speed.tapDurationMs)
            delay(speed.verifyDelayMs)
            afterState = captureScreenPixels()?.let(::classifyPill) ?: LikeColorState.UNKNOWN
          }

          val elapsed = System.currentTimeMillis() - startedAtMs
          if (afterState == LikeColorState.ORANGE_LIKED) {
            AFreeCoordinator.recordLikeSuccess(elapsed, "Vidéo likée (orange confirmé ♥)")
          } else {
            AFreeCoordinator.recordAmbiguousSkip("Vidéo non confirmée orange → retour liste")
          }
        }
      }
    }

    // Close VIDEO_DETAIL back to VIDEO_LIST cleanly
    if (stillRunning()) {
      AFreeCoordinator.updatePhase(BotPhase.CLOSING_VIDEO, "Retour à la liste…")
      val closeBtn = AFreeBotEngine.findVideoDetailCloseButton(nodes, w, h, s.calibration)
      dispatchTap(closeBtn.x, closeBtn.y, speed.tapDurationMs)
      delay(speed.scrollSettleMs)
      // Fallback Back action if X didn't close the player
      val postNodes = snapshotNodes()
      if (AFreeBotEngine.classifyScreen(postNodes, w, h, null) == AFreeScreenType.VIDEO_DETAIL) {
        performGlobalAction(GLOBAL_ACTION_BACK)
        delay(speed.scrollSettleMs)
      }
    }
  }

  private fun stillRunning(): Boolean {
    val st = AFreeCoordinator.state.value
    return st.isRunning && !st.isPaused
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
    val out = ArrayList<SimpleNode>(64)
    val rect = Rect()
    fun walk(node: AccessibilityNodeInfo?, depth: Int) {
      if (node == null || depth > 22 || out.size >= 180) return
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

  private suspend fun dispatchTap(x: Float, y: Float, durationMs: Long): Boolean =
    suspendCancellableCoroutine { cont ->
      val path = Path().apply { moveTo(x, y) }
      val gesture = GestureDescription.Builder()
        .addStroke(GestureDescription.StrokeDescription(path, 0L, durationMs.coerceAtLeast(20L)))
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

  private suspend fun dispatchSwipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long): Boolean =
    suspendCancellableCoroutine { cont ->
      val path = Path().apply {
        moveTo(x1, y1)
        lineTo(x2, y2)
      }
      val gesture = GestureDescription.Builder()
        .addStroke(GestureDescription.StrokeDescription(path, 0L, durationMs.coerceAtLeast(100L)))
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
              // Downscale to ~540px wide for blazing-fast pixel checks & tiny RAM footprint!
              val sw = wrapped.copy(Bitmap.Config.ARGB_8888, false)
              wrapped.recycle()
              val targetW = sw.width.coerceAtMost(540)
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
