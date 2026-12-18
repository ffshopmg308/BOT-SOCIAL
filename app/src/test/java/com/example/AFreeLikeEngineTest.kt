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
}
