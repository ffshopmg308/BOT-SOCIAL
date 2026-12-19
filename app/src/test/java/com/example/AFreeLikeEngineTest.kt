package com.example

import com.example.automation.AFreeLikeEngine
import com.example.automation.HeartColorStatus
import com.example.automation.NodeBounds
import com.example.automation.PerformanceEngine
import com.example.automation.RecentVideoMemory
import com.example.automation.UiNodeSnapshot
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AFreeLikeEngineTest {

  private fun rgb(r: Int, g: Int, b: Int): Int =
    (0xFF shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

  private fun buttonPixelReader(
    centerX: Int,
    centerY: Int,
    radius: Int,
    buttonBgColor: Int,
    videoBgColor: Int,
    heartColor: Int = rgb(255, 255, 255),
  ): (Int, Int) -> Int = { x, y ->
    val d = hypot((x - centerX).toDouble(), (y - centerY).toDouble())
    when {
      d <= radius * 0.36 -> heartColor
      d <= radius -> buttonBgColor
      else -> videoBgColor
    }
  }

  @Test
  fun isOrangePixel_matchesAFreeOrangeAndRejectsOtherColors() {
    assertTrue(AFreeLikeEngine.isOrangePixel(rgb(255, 122, 0)))   // #FF7A00
    assertTrue(AFreeLikeEngine.isOrangePixel(rgb(255, 136, 0)))   // #FF8800
    assertTrue(AFreeLikeEngine.isOrangePixel(rgb(245, 118, 12)))

    assertFalse(AFreeLikeEngine.isOrangePixel(rgb(255, 255, 255))) // White heart
    assertFalse(AFreeLikeEngine.isOrangePixel(rgb(20, 20, 24)))    // Dark button
    assertFalse(AFreeLikeEngine.isOrangePixel(rgb(27, 138, 90)))   // Green
    assertFalse(AFreeLikeEngine.isOrangePixel(rgb(217, 30, 30)))   // Pure red
    assertFalse(AFreeLikeEngine.isOrangePixel(rgb(64, 156, 255)))  // Sky blue
  }

  @Test
  fun analyzeHeartRing_distinguishesDarkUnlikedFromOrangeLiked() {
    val w = 1080
    val h = 2400
    val cx = (w * AFreeLikeEngine.DEFAULT_LIKE_X_RATIO).toInt()
    val cy = (h * AFreeLikeEngine.DEFAULT_LIKE_Y_RATIO).toInt()
    val r = (w * 0.056f).toInt()

    val unliked = AFreeLikeEngine.analyzeHeartRing(
      centerX = cx,
      centerY = cy,
      buttonRadiusPx = r,
      width = w,
      height = h,
      pixelReader = buttonPixelReader(cx, cy, r, rgb(32, 34, 40), rgb(10, 10, 12)),
    )
    assertEquals(HeartColorStatus.UNLIKED_DARK, unliked.status)
    assertTrue(unliked.orangeRatio < 0.05f)

    val likedOnDark = AFreeLikeEngine.analyzeHeartRing(
      centerX = cx,
      centerY = cy,
      buttonRadiusPx = r,
      width = w,
      height = h,
      pixelReader = buttonPixelReader(cx, cy, r, rgb(255, 122, 0), rgb(12, 12, 14)),
    )
    assertEquals(HeartColorStatus.LIKED_ORANGE, likedOnDark.status)
    assertTrue(likedOnDark.orangeRatio > 0.8f)

    val likedOnBright = AFreeLikeEngine.analyzeHeartRing(
      centerX = cx,
      centerY = cy,
      buttonRadiusPx = r,
      width = w,
      height = h,
      pixelReader = buttonPixelReader(cx, cy, r, rgb(255, 130, 0), rgb(235, 238, 242)),
    )
    assertEquals(HeartColorStatus.LIKED_ORANGE, likedOnBright.status)
  }

  @Test
  fun analyzeHeartAroundCalibrated_ignoresDepartingOrangeHeartAt6PercentAndAcceptsSmallShift() {
    val w = 1080
    val h = 2400
    val cx = (w * AFreeLikeEngine.DEFAULT_LIKE_X_RATIO).toInt()
    val cy = (h * AFreeLikeEngine.DEFAULT_LIKE_Y_RATIO).toInt()
    val r = (w * 0.056f).toInt()

    // Pure orange background without white heart center MUST NOT be detected as liked
    val pureOrangePatch = AFreeLikeEngine.analyzeHeartRing(
      centerX = cx,
      centerY = cy,
      buttonRadiusPx = r,
      width = w,
      height = h,
      pixelReader = { _, _ -> rgb(255, 122, 0) },
    )
    assertTrue(pureOrangePatch.status != HeartColorStatus.LIKED_ORANGE)

    // Departing orange heart shifted 6% upward during scroll MUST NOT hijack dark unliked heart at center
    val departingCy = (h * (AFreeLikeEngine.DEFAULT_LIKE_Y_RATIO - 0.06f)).toInt()
    val unlikedAtCenter = AFreeLikeEngine.analyzeHeartAroundCalibrated(
      screenWidth = w,
      screenHeight = h,
      calibratedXRatio = AFreeLikeEngine.DEFAULT_LIKE_X_RATIO,
      calibratedYRatio = AFreeLikeEngine.DEFAULT_LIKE_Y_RATIO,
      pixelReader = { x, y ->
        val dOld = hypot((x - cx).toDouble(), (y - departingCy).toDouble())
        val dCur = hypot((x - cx).toDouble(), (y - cy).toDouble())
        when {
          dCur <= r * 0.36 -> rgb(255, 255, 255)
          dCur <= r -> rgb(32, 34, 40)
          dOld <= r * 0.36 -> rgb(255, 255, 255)
          dOld <= r -> rgb(255, 122, 0)
          else -> rgb(14, 16, 20)
        }
      },
    )
    assertEquals(HeartColorStatus.UNLIKED_DARK, unlikedAtCenter.status)

    // Tiny ±1.5% vertical shift on a non-dark unknown center still finds the real liked orange heart
    val smallShiftCy = (h * (AFreeLikeEngine.DEFAULT_LIKE_Y_RATIO + 0.015f)).toInt()
    val smallShift = AFreeLikeEngine.analyzeHeartAroundCalibrated(
      screenWidth = w,
      screenHeight = h,
      calibratedXRatio = AFreeLikeEngine.DEFAULT_LIKE_X_RATIO,
      calibratedYRatio = AFreeLikeEngine.DEFAULT_LIKE_Y_RATIO,
      pixelReader = buttonPixelReader(cx, smallShiftCy, r, rgb(255, 122, 0), rgb(210, 215, 220)),
    )
    assertEquals(HeartColorStatus.LIKED_ORANGE, smallShift.status)
  }

  @Test
  fun isDarkLoadingScreen_detectsBlackFrameAndRejectsVideoFrame() {
    assertTrue(AFreeLikeEngine.isDarkLoadingScreen(1080, 2400) { _, _ -> rgb(2, 2, 2) })
    assertFalse(AFreeLikeEngine.isDarkLoadingScreen(1080, 2400) { x, _ ->
      if (x > 500) rgb(120, 130, 140) else rgb(0, 0, 0)
    })
  }

  @Test
  fun extractSignatureFromLines_andNodes_buildsNormalizedKey() {
    val sig1 = AFreeLikeEngine.extractSignatureFromLines(
      listOf("@hasincdheavss", "L'amour c'est rien #amour", "14"),
    )
    assertEquals("@hasincdheavss|l'amour c'est rien #amour", sig1)

    val sig2 = AFreeLikeEngine.extractSignatureFromLines(
      listOf("@Yannick_Nikov", "Vidéo sans titre", "715"),
    )
    assertEquals("@yannick_nikov|sans_titre", sig2)

    val nodes = listOf(
      UiNodeSnapshot(
        text = "@hasincdheavss",
        contentDescription = "",
        viewIdResourceName = "com.arround.afree:id/author",
        className = "android.widget.TextView",
        bounds = NodeBounds(80, 1780, 520, 1840),
        isClickable = false,
        isSelected = false,
        isEnabled = true,
        isVisibleToUser = true,
      ),
      UiNodeSnapshot(
        text = "L'amour c'est rien #amour",
        contentDescription = "",
        viewIdResourceName = "com.arround.afree:id/caption",
        className = "android.widget.TextView",
        bounds = NodeBounds(80, 1860, 680, 1920),
        isClickable = false,
        isSelected = false,
        isEnabled = true,
        isVisibleToUser = true,
      ),
    )
    assertEquals("@hasincdheavss|l'amour c'est rien #amour", AFreeLikeEngine.extractVideoSignature(nodes, 1080, 2400))
    assertNull(AFreeLikeEngine.extractSignatureFromLines(listOf("113", "0", "Shorts")))
  }

  @Test
  fun findLikeButtonNode_andAlreadyLikedCheck() {
    val likeNode = UiNodeSnapshot(
      text = "",
      contentDescription = "J'aime",
      viewIdResourceName = "com.arround.afree:id/btn_like",
      className = "android.widget.ImageButton",
      bounds = NodeBounds(920, 1120, 1040, 1240),
      isClickable = true,
      isSelected = true,
      isEnabled = true,
      isVisibleToUser = true,
    )
    val found = AFreeLikeEngine.findLikeButtonNode(listOf(likeNode), 1080, 2400)
    assertNotNull(found)
    assertTrue(AFreeLikeEngine.isNodeAlreadyLiked(found))
  }

  @Test
  fun shouldSkipBecauseAlreadyLiked_andRecentVideoMemoryLru() {
    val memory = RecentVideoMemory(maxEntries = 3)
    memory.record("@a|one")
    memory.record("@b|two")
    memory.record("@c|three")
    memory.record("@d|four")

    assertEquals(3, memory.size())
    assertFalse(memory.contains("@a|one"))
    assertTrue(memory.contains("@b|two"))
    assertTrue(memory.contains("@d|four"))

    assertTrue(AFreeLikeEngine.shouldSkipBecauseAlreadyLiked(HeartColorStatus.LIKED_ORANGE, false, null, memory))
    assertTrue(AFreeLikeEngine.shouldSkipBecauseAlreadyLiked(HeartColorStatus.UNLIKED_DARK, true, null, memory))
    // Specific "@author|caption" signature triggers anti-duplicate skip
    memory.record("@creator|ma superbe video")
    assertTrue(AFreeLikeEngine.shouldSkipBecauseAlreadyLiked(HeartColorStatus.UNLIKED_DARK, false, "@creator|ma superbe video", memory))
    // Generic "@author|sans_titre" or "@author" alone must NOT skip a different unliked Short
    memory.record("@creator|sans_titre")
    assertFalse(AFreeLikeEngine.shouldSkipBecauseAlreadyLiked(HeartColorStatus.UNLIKED_DARK, false, "@creator|sans_titre", memory))
    assertFalse(AFreeLikeEngine.shouldSkipBecauseAlreadyLiked(HeartColorStatus.UNLIKED_DARK, false, "@creator", memory))
    assertFalse(AFreeLikeEngine.shouldSkipBecauseAlreadyLiked(HeartColorStatus.UNLIKED_DARK, false, "@new|video", memory))
  }

  @Test
  fun computeTimings_scalesFromEcoToUltraX2AndAppliesBoostAndJitter() {
    val eco = PerformanceEngine.computeProfile(rawPowerPercent = 20, cpuCores = 8, fastDetectionBoost = false)
    val ultraX2 = PerformanceEngine.computeProfile(rawPowerPercent = 200, cpuCores = 8, fastDetectionBoost = false)
    val boosted = PerformanceEngine.computeProfile(rawPowerPercent = 100, cpuCores = 8, fastDetectionBoost = true)
    val normal100 = PerformanceEngine.computeProfile(rawPowerPercent = 100, cpuCores = 8, fastDetectionBoost = false)

    val ecoTimings = AFreeLikeEngine.computeTimings(eco, humanModeEnabled = true)
    val x2Timings = AFreeLikeEngine.computeTimings(ultraX2, humanModeEnabled = false)
    val boostTimings = AFreeLikeEngine.computeTimings(boosted, humanModeEnabled = false)
    val normalTimings = AFreeLikeEngine.computeTimings(normal100, humanModeEnabled = false)

    assertTrue(ecoTimings.postScrollSettleMs > x2Timings.postScrollSettleMs)
    assertTrue(ecoTimings.postLikeVerifyDelayMs > x2Timings.postLikeVerifyDelayMs)
    assertTrue(ecoTimings.swipeDurationMs > x2Timings.swipeDurationMs)
    assertTrue(x2Timings.postScrollSettleMs <= 160L)
    assertTrue(x2Timings.postLikeVerifyDelayMs <= 120L)
    assertTrue(ecoTimings.humanJitterMaxMs > 0L)
    assertEquals(0L, x2Timings.humanJitterMaxMs)
    assertTrue(boostTimings.postScrollSettleMs < normalTimings.postScrollSettleMs)
  }

  private fun rightRailStackReader(
    circleCenters: List<Pair<Int, Int>>,
    radius: Int,
    topCircleColor: Int,
    otherCircleColor: Int,
    videoBgColor: Int,
    hollowTopHeart: Boolean = true,
    extraBlobCenter: Pair<Int, Int>? = null,
    extraBlobColor: Int = rgb(255, 122, 0),
  ): (Int, Int) -> Int = { x, y ->
    var out = videoBgColor
    for ((idx, center) in circleCenters.withIndex()) {
      val d = hypot((x - center.first).toDouble(), (y - center.second).toDouble())
      if (d <= radius) {
        val isWhiteIcon =
          if (idx == 0 && hollowTopHeart) {
            d in (radius * 0.24)..(radius * 0.38)
          } else {
            d <= radius * 0.34
          }
        out =
          when {
            isWhiteIcon -> rgb(255, 255, 255)
            idx == 0 -> topCircleColor
            else -> otherCircleColor
          }
        break
      }
    }
    if (out == videoBgColor && extraBlobCenter != null) {
      val d = hypot((x - extraBlobCenter.first).toDouble(), (y - extraBlobCenter.second).toDouble())
      if (d <= radius * 0.26) out = rgb(255, 255, 255)
      else if (d <= radius) out = extraBlobColor
    }
    out
  }

  @Test
  fun autoDetectLikeButton_tall21x9Phone_picksTopHeartNotComment() {
    val w = 1080
    val h = 2520
    val r = (w * 0.056f).toInt()
    val cx = (w * 0.91f).toInt()
    val heartY = (h * 0.57f).toInt()
    val stepY = (r * 3.1f).toInt()
    val centers = listOf(cx to heartY, cx to heartY + stepY, cx to heartY + stepY * 2, cx to heartY + stepY * 3)

    val detected =
      AFreeLikeEngine.autoDetectLikeButton(
        screenWidth = w,
        screenHeight = h,
        pixelReader = rightRailStackReader(
          circleCenters = centers,
          radius = r,
          topCircleColor = rgb(34, 36, 42),
          otherCircleColor = rgb(34, 36, 42),
          videoBgColor = rgb(140, 145, 155),
          hollowTopHeart = true,
        ),
      )

    assertNotNull(detected)
    assertTrue("Expected stack of >= 3 buttons, got ${detected!!.stackCount}", detected.stackCount >= 3)
    assertEquals(0.91f, detected.xRatio, 0.03f)
    assertEquals(0.57f, detected.yRatio, 0.025f)
    assertEquals(HeartColorStatus.UNLIKED_DARK, detected.analysis.status)
  }

  @Test
  fun autoDetectLikeButton_compact16x9Phone_picksHighHeart() {
    val w = 1080
    val h = 1920
    val r = (w * 0.056f).toInt()
    val cx = (w * 0.89f).toInt()
    val heartY = (h * 0.36f).toInt()
    val stepY = (r * 3.0f).toInt()
    val centers = listOf(cx to heartY, cx to heartY + stepY, cx to heartY + stepY * 2, cx to heartY + stepY * 3)

    val detected =
      AFreeLikeEngine.autoDetectLikeButton(
        screenWidth = w,
        screenHeight = h,
        pixelReader = rightRailStackReader(
          circleCenters = centers,
          radius = r,
          topCircleColor = rgb(28, 30, 36),
          otherCircleColor = rgb(28, 30, 36),
          videoBgColor = rgb(95, 110, 125),
          hollowTopHeart = true,
        ),
      )

    assertNotNull(detected)
    assertTrue(detected!!.stackCount >= 3)
    assertEquals(0.89f, detected.xRatio, 0.03f)
    assertEquals(0.36f, detected.yRatio, 0.025f)
    assertEquals(HeartColorStatus.UNLIKED_DARK, detected.analysis.status)
  }

  @Test
  fun autoDetectLikeButton_likedOrangeHeart_ignoresUnrelatedOrangeBlobAbove() {
    val w = 1080
    val h = 2400
    val r = (w * 0.056f).toInt()
    val cx = (w * 0.908f).toInt()
    val heartY = (h * 0.495f).toInt()
    val stepY = (r * 3.2f).toInt()
    val centers = listOf(cx to heartY, cx to heartY + stepY, cx to heartY + stepY * 2, cx to heartY + stepY * 3)
    val fakeBlob = (w * 0.86f).toInt() to (h * 0.26f).toInt()

    val detected =
      AFreeLikeEngine.autoDetectLikeButton(
        screenWidth = w,
        screenHeight = h,
        pixelReader = rightRailStackReader(
          circleCenters = centers,
          radius = r,
          topCircleColor = rgb(255, 122, 0),
          otherCircleColor = rgb(32, 34, 40),
          videoBgColor = rgb(160, 165, 175),
          hollowTopHeart = false,
          extraBlobCenter = fakeBlob,
        ),
      )

    assertNotNull(detected)
    assertTrue(detected!!.stackCount >= 3)
    assertEquals(0.495f, detected.yRatio, 0.025f)
    assertEquals(HeartColorStatus.LIKED_ORANGE, detected.analysis.status)
  }

  @Test
  fun autoDetectLikeButton_pureBlackVideoFrameAndBlankScreen() {
    val w = 1080
    val h = 2400
    val r = (w * 0.056f).toInt()
    val cx = (w * 0.91f).toInt()
    val heartY = (h * 0.50f).toInt()
    val stepY = (r * 3.2f).toInt()
    val centers = listOf(cx to heartY, cx to heartY + stepY, cx to heartY + stepY * 2, cx to heartY + stepY * 3)

    val onBlack =
      AFreeLikeEngine.autoDetectLikeButton(
        screenWidth = w,
        screenHeight = h,
        pixelReader = rightRailStackReader(
          circleCenters = centers,
          radius = r,
          topCircleColor = rgb(30, 30, 34),
          otherCircleColor = rgb(30, 30, 34),
          videoBgColor = rgb(0, 0, 0),
          hollowTopHeart = true,
        ),
      )
    assertNotNull(onBlack)
    assertEquals(0.50f, onBlack!!.yRatio, 0.025f)

    val blank = AFreeLikeEngine.autoDetectLikeButton(w, h) { _, _ -> rgb(0, 0, 0) }
    assertNull(blank)
  }

  @Test
  fun findLikeButtonNode_unnamedRightRailStack_returnsTopmost() {
    val btn1 = UiNodeSnapshot("", "", "", "android.view.View", NodeBounds(920, 1100, 1040, 1220), true, false, true, true)
    val btn2 = UiNodeSnapshot("", "", "", "android.view.View", NodeBounds(920, 1300, 1040, 1420), true, false, true, true)
    val btn3 = UiNodeSnapshot("", "", "", "android.view.View", NodeBounds(920, 1500, 1040, 1620), true, false, true, true)
    val btn4 = UiNodeSnapshot("", "", "", "android.view.View", NodeBounds(920, 1700, 1040, 1820), true, false, true, true)

    val found = AFreeLikeEngine.findLikeButtonNode(listOf(btn3, btn1, btn4, btn2), 1080, 2400)
    assertNotNull(found)
    assertEquals(1160, found!!.bounds.centerY())
  }

  @Test
  fun antiUnlikeGuards_preventBlindTapsAndDoubleTapUnlikes() {
    val cleanDark = com.example.automation.HeartColorAnalysis(HeartColorStatus.UNLIKED_DARK, 0.02f, 0.1f, 0.7f, 48, 980, 1180)
    val faintOrange = com.example.automation.HeartColorAnalysis(HeartColorStatus.UNLIKED_DARK, 0.24f, 0.05f, 0.5f, 48, 980, 1180)
    val partialOrange = com.example.automation.HeartColorAnalysis(HeartColorStatus.UNKNOWN, 0.30f, 0.05f, 0.2f, 48, 980, 1180)
    val unknownZero = com.example.automation.HeartColorAnalysis(HeartColorStatus.UNKNOWN, 0.0f, 0.3f, 0.1f, 48, 980, 1180)
    val likedOrange = com.example.automation.HeartColorAnalysis(HeartColorStatus.LIKED_ORANGE, 0.78f, 0.02f, 0.0f, 48, 980, 1180)

    // Pre-tap guard
    assertTrue(AFreeLikeEngine.isSafeToTapLike(cleanDark, nodeAlreadyLiked = false, screenshotRequired = true))
    assertFalse(AFreeLikeEngine.isSafeToTapLike(null, nodeAlreadyLiked = false, screenshotRequired = true))
    assertTrue(AFreeLikeEngine.isSafeToTapLike(null, nodeAlreadyLiked = false, screenshotRequired = false))
    assertFalse(AFreeLikeEngine.isSafeToTapLike(cleanDark, nodeAlreadyLiked = true, screenshotRequired = true))
    assertFalse(AFreeLikeEngine.isSafeToTapLike(faintOrange, nodeAlreadyLiked = false, screenshotRequired = true))
    assertFalse(AFreeLikeEngine.isSafeToTapLike(partialOrange, nodeAlreadyLiked = false, screenshotRequired = true))
    assertFalse(AFreeLikeEngine.isSafeToTapLike(unknownZero, nodeAlreadyLiked = false, screenshotRequired = true))
    assertFalse(AFreeLikeEngine.isSafeToTapLike(likedOrange, nodeAlreadyLiked = false, screenshotRequired = true))

    // Retry guard: NEVER double-tap on null (throttled screenshot), UNKNOWN, or emerging orange
    assertTrue(AFreeLikeEngine.shouldRetryLikeTap(cleanDark))
    assertFalse(AFreeLikeEngine.shouldRetryLikeTap(null))
    assertFalse(AFreeLikeEngine.shouldRetryLikeTap(likedOrange))
    assertFalse(AFreeLikeEngine.shouldRetryLikeTap(partialOrange))
    assertFalse(AFreeLikeEngine.shouldRetryLikeTap(unknownZero))
    assertFalse(AFreeLikeEngine.shouldRetryLikeTap(faintOrange))

    // Post-scroll recheck guard: only override skip when positively UNLIKED_DARK with low orange
    assertTrue(AFreeLikeEngine.recheckConfirmsUnliked(cleanDark))
    assertFalse(AFreeLikeEngine.recheckConfirmsUnliked(null))
    assertFalse(AFreeLikeEngine.recheckConfirmsUnliked(partialOrange))
    assertFalse(AFreeLikeEngine.recheckConfirmsUnliked(likedOrange))
    assertFalse(AFreeLikeEngine.recheckConfirmsUnliked(faintOrange))

    // Dimmed / night-light orange heart pixels are now recognized
    assertTrue(AFreeLikeEngine.isOrangePixel(rgb(210, 96, 18)))
    assertTrue(AFreeLikeEngine.isOrangePixel(rgb(175, 82, 16)))
    assertFalse(AFreeLikeEngine.isOrangePixel(rgb(215, 175, 145))) // skin tone / beige rejected
  }
}
