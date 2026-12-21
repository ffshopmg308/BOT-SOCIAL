package com.example

import com.example.afree.AFreePixelDetector
import com.example.afree.AFreeScreenType
import com.example.afree.LikeColorState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AFreePixelDetectorTest {

  private fun rgb(r: Int, g: Int, b: Int): Int = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

  private val afreeOrange = rgb(253, 104, 1) // #FD6801 sampled from AFree
  private val brightOrange = rgb(255, 136, 20)
  private val darkCircle = rgb(28, 30, 36)
  private val pureWhite = rgb(250, 250, 250)
  private val sheetBg = rgb(245, 247, 251)
  private val neutralGreyPill = rgb(242, 244, 248)
  private val darkIcon = rgb(32, 36, 44)
  private val skinTone = rgb(208, 152, 120)
  private val backgroundBlue = rgb(32, 96, 180)

  @Test
  fun `isAfreeOrange matches AFree orange and rejects neutrals or skin tones`() {
    assertTrue(AFreePixelDetector.isAfreeOrange(afreeOrange))
    assertTrue(AFreePixelDetector.isAfreeOrange(brightOrange))
    assertFalse(AFreePixelDetector.isAfreeOrange(darkCircle))
    assertFalse(AFreePixelDetector.isAfreeOrange(pureWhite))
    assertFalse(AFreePixelDetector.isAfreeOrange(neutralGreyPill))
    assertFalse(AFreePixelDetector.isAfreeOrange(skinTone))
    assertFalse(AFreePixelDetector.isAfreeOrange(backgroundBlue))
  }

  @Test
  fun `detectActiveTabFromOrangeUnderline reads real underline bar and ignores bottom plus button`() {
    val w = 360
    val h = 800
    // Place the orange '+' circle in middle bottom nav bar at y = 0.92..0.95 on ALL screens
    fun basePixels(): IntArray {
      val arr = IntArray(w * h) { sheetBg }
      for (y in (h * 0.915f).toInt()..(h * 0.955f).toInt()) {
        for (x in (w * 0.44f).toInt()..(w * 0.56f).toInt()) {
          arr[y * w + x] = afreeOrange
        }
      }
      return arr
    }

    // Shorts screen: thin horizontal orange bar at y ≈ 0.871 in left 1/3 -> MUST return SHORTS_FEED (NOT VIDEO_LIST!)
    val shortsPixels = basePixels()
    for (y in (h * 0.870f).toInt()..(h * 0.874f).toInt()) {
      for (x in 4 until w / 3 - 4) shortsPixels[y * w + x] = afreeOrange
    }
    assertEquals(
      AFreeScreenType.SHORTS_FEED,
      AFreePixelDetector.detectActiveTabFromOrangeUnderline(shortsPixels, w, h),
    )

    // Videos screen: thin bar at y ≈ 0.871 in middle 1/3
    val videosPixels = basePixels()
    for (y in (h * 0.870f).toInt()..(h * 0.874f).toInt()) {
      for (x in (w / 3 + 4) until (2 * w / 3 - 4)) videosPixels[y * w + x] = afreeOrange
    }
    assertEquals(
      AFreeScreenType.VIDEO_LIST,
      AFreePixelDetector.detectActiveTabFromOrangeUnderline(videosPixels, w, h),
    )

    // Chaines screen: thin bar at y ≈ 0.871 in right 1/3
    val chainesPixels = basePixels()
    for (y in (h * 0.870f).toInt()..(h * 0.874f).toInt()) {
      for (x in (2 * w / 3 + 4) until (w - 4)) chainesPixels[y * w + x] = afreeOrange
    }
    assertEquals(
      AFreeScreenType.CHAINES_TAB,
      AFreePixelDetector.detectActiveTabFromOrangeUnderline(chainesPixels, w, h),
    )

    // Video Detail screen: NO underline bar (only bottom '+' if anything) -> MUST return null
    val detailPixels = basePixels()
    assertNull(AFreePixelDetector.detectActiveTabFromOrangeUnderline(detailPixels, w, h))
  }

  @Test
  fun `findShortsHeartAuto detects unliked heart and orange heart automatically without manual coordinates`() {
    val w = 360
    val h = 800
    val cx = 328
    val cy = 370 // non-default height to prove automatic detection
    val radius = 20

    // Unliked Shorts screen: bright blue video with dark translucent circle + white heart outline
    val unliked = IntArray(w * h) { backgroundBlue }
    for (y in (cy - radius)..(cy + radius)) {
      for (x in (cx - radius)..(cx + radius)) {
        val dx = x - cx
        val dy = y - cy
        if (dx * dx + dy * dy <= radius * radius) {
          val distSq = dx * dx + dy * dy
          unliked[y * w + x] = if (distSq in 20..42) pureWhite else darkCircle
        }
      }
    }
    val autoUnliked = AFreePixelDetector.findShortsHeartAuto(unliked, w, h)
    assertEquals(LikeColorState.NOT_LIKED, autoUnliked.state)
    assertTrue(autoUnliked.fromAutoVision)
    assertTrue(kotlin.math.abs(autoUnliked.centerX - cx) <= 6)
    assertTrue(kotlin.math.abs(autoUnliked.centerY - cy) <= 6)

    // Liked Shorts screen: solid orange circle
    val liked = IntArray(w * h) { backgroundBlue }
    for (y in (cy - radius)..(cy + radius)) {
      for (x in (cx - radius)..(cx + radius)) {
        val dx = x - cx
        val dy = y - cy
        if (dx * dx + dy * dy <= radius * radius) {
          liked[y * w + x] = if (dx * dx + dy * dy <= 25) pureWhite else afreeOrange
        }
      }
    }
    val autoLiked = AFreePixelDetector.findShortsHeartAuto(liked, w, h)
    assertEquals(LikeColorState.ORANGE_LIKED, autoLiked.state)
  }

  @Test
  fun `classifyShortsHeart returns UNKNOWN on partial orange to enforce zero unlike`() {
    val w = 200
    val h = 400
    val pixels = IntArray(w * h) { darkCircle }
    val cx = 180
    val cy = 200
    val radius = 18
    for (y in (cy - radius) until cy) {
      for (x in (cx - radius) until cx) {
        val dx = x - cx
        val dy = y - cy
        if (dx * dx + dy * dy <= radius * radius) {
          pixels[y * w + x] = afreeOrange
        }
      }
    }
    assertEquals(
      LikeColorState.UNKNOWN,
      AFreePixelDetector.classifyShortsHeart(pixels, w, h, cx, cy, radius),
    )
  }

  @Test
  fun `detectVideoThumbnailsFromPixels finds stacked cards top-to-bottom ignoring description footers`() {
    val w = 360
    val h = 800
    val pixels = IntArray(w * h) { sheetBg }
    // Card 1 thumbnail: y in [8%..31%], Card 2 thumbnail: y in [41%..64%], Card 3 partial: [73%..85%]
    for (x in 16 until w - 16) {
      for (y in (h * 0.08f).toInt()..(h * 0.31f).toInt()) pixels[y * w + x] = darkCircle
      for (y in (h * 0.41f).toInt()..(h * 0.64f).toInt()) pixels[y * w + x] = backgroundBlue
      for (y in (h * 0.73f).toInt()..(h * 0.85f).toInt()) pixels[y * w + x] = skinTone
    }
    val bands = AFreePixelDetector.detectVideoThumbnailsFromPixels(pixels, w, h)
    assertEquals(3, bands.size)
    assertTrue(bands[0].tapY < bands[1].tapY)
    assertTrue(bands[1].tapY < bands[2].tapY)
    assertTrue(bands[0].tapY in (h * 0.16f).toInt()..(h * 0.23f).toInt())
    assertTrue(bands[1].tapY in (h * 0.48f).toInt()..(h * 0.57f).toInt())
  }

  @Test
  fun `detectVideoDetailPillAuto detects unliked and orange pills automatically`() {
    val w = 360
    val h = 800
    val unliked = IntArray(w * h) { sheetBg }
    val liked = IntArray(w * h) { sheetBg }
    val pillY0 = (h * 0.57f).toInt()
    val pillY1 = (h * 0.61f).toInt()
    for (y in pillY0..pillY1) {
      for (x in 76..126) {
        unliked[y * w + x] = if (x in 92..106 && y in (pillY0 + 6)..(pillY1 - 6)) darkIcon else neutralGreyPill
        liked[y * w + x] = if (x in 92..100 && y in (pillY0 + 8)..(pillY1 - 8)) pureWhite else afreeOrange
      }
      // Second & third icons on the same pill row so row detector confirms action bar
      for (x in 150..185) {
        unliked[y * w + x] = if (x in 160..172 && y in (pillY0 + 6)..(pillY1 - 6)) darkIcon else neutralGreyPill
      }
      for (x in 210..240) {
        unliked[y * w + x] = if (x in 220..228 && y in (pillY0 + 6)..(pillY1 - 6)) darkIcon else neutralGreyPill
      }
    }

    val detUnliked = AFreePixelDetector.detectVideoDetailPillAuto(unliked, w, h)
    assertEquals(LikeColorState.NOT_LIKED, detUnliked.state)
    assertTrue(detUnliked.centerX in 70..135)

    val detLiked = AFreePixelDetector.detectVideoDetailPillAuto(liked, w, h)
    assertEquals(LikeColorState.ORANGE_LIKED, detLiked.state)
    assertTrue(detLiked.centerX in 70..135)
  }

  @Test
  fun `detectVideoDetailCloseAuto locates top-right X button`() {
    val w = 360
    val h = 800
    val pixels = IntArray(w * h) { sheetBg }
    for (y in (h * 0.08f).toInt()..(h * 0.095f).toInt()) {
      for (x in (w * 0.91f).toInt()..(w * 0.94f).toInt()) {
        pixels[y * w + x] = darkIcon
      }
    }
    val pos = AFreePixelDetector.detectVideoDetailCloseAuto(pixels, w, h)
    assertTrue(pos != null)
    assertTrue(pos!!.first in (w * 0.89f).toInt()..(w * 0.96f).toInt())
    assertTrue(pos.second in (h * 0.07f).toInt()..(h * 0.11f).toInt())
  }

  @Test
  fun `computeRegionHash differentiates distinct video thumbnails`() {
    val w = 200
    val h = 200
    val thumbA = IntArray(w * h) { i -> if ((i % w) < 100) rgb(20, 20, 20) else rgb(230, 230, 230) }
    val thumbB = IntArray(w * h) { i -> if ((i / w) < 100) rgb(220, 220, 220) else rgb(30, 30, 30) }
    val hashA = AFreePixelDetector.computeRegionHash(thumbA, w, h, 10, 10, 190, 190)
    val hashB = AFreePixelDetector.computeRegionHash(thumbB, w, h, 10, 10, 190, 190)
    val hashACopy = AFreePixelDetector.computeRegionHash(thumbA, w, h, 10, 10, 190, 190)
    assertTrue(AFreePixelDetector.isDifferentHash(hashA, hashB))
    assertFalse(AFreePixelDetector.isDifferentHash(hashA, hashACopy))
  }
}
