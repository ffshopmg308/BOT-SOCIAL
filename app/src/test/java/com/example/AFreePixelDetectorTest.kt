package com.example

import com.example.afree.AFreeMode
import com.example.afree.AFreePixelDetector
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
  private val darkCircle = rgb(36, 36, 40)
  private val pureWhite = rgb(250, 250, 250)
  private val neutralGreyPill = rgb(242, 243, 246)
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
  fun `classifyShortsHeart detects solid orange liked circle`() {
    val w = 200
    val h = 400
    val pixels = IntArray(w * h) { darkCircle }
    val cx = 180
    val cy = 200
    val radius = 18
    for (y in (cy - radius)..(cy + radius)) {
      for (x in (cx - radius)..(cx + radius)) {
        val dx = x - cx
        val dy = y - cy
        if (dx * dx + dy * dy <= radius * radius) {
          pixels[y * w + x] = if (dx * dx + dy * dy <= 25) pureWhite else afreeOrange
        }
      }
    }
    assertEquals(
      LikeColorState.ORANGE_LIKED,
      AFreePixelDetector.classifyShortsHeart(pixels, w, h, cx, cy, radius),
    )
  }

  @Test
  fun `classifyShortsHeart detects unliked white outline on dark circle`() {
    val w = 200
    val h = 400
    val pixels = IntArray(w * h) { darkCircle }
    val cx = 180
    val cy = 200
    val radius = 18
    // Draw a thin white ring/outline inside the dark circle
    for (y in (cy - 6)..(cy + 6)) {
      for (x in (cx - 6)..(cx + 6)) {
        val distSq = (x - cx) * (x - cx) + (y - cy) * (y - cy)
        if (distSq in 16..28) {
          pixels[y * w + x] = pureWhite
        }
      }
    }
    assertEquals(
      LikeColorState.NOT_LIKED,
      AFreePixelDetector.classifyShortsHeart(pixels, w, h, cx, cy, radius),
    )
  }

  @Test
  fun `classifyShortsHeart returns UNKNOWN on partial orange to enforce zero unlike`() {
    val w = 200
    val h = 400
    val pixels = IntArray(w * h) { darkCircle }
    val cx = 180
    val cy = 200
    val radius = 18
    // Only top-left corner is orange (~16% of circle) -> ambiguous -> MUST return UNKNOWN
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
  fun `scanShortsRightStripForOrangeHeart finds shifted orange circle`() {
    val w = 360
    val h = 800
    val pixels = IntArray(w * h) { darkCircle }
    val cx = 330
    val cy = 360 // slightly higher than default
    val radius = 20
    for (y in (cy - radius)..(cy + radius)) {
      for (x in (cx - radius)..(cx + radius)) {
        val dx = x - cx
        val dy = y - cy
        if (dx * dx + dy * dy <= radius * radius) {
          pixels[y * w + x] = if (dx * dx + dy * dy <= 25) pureWhite else afreeOrange
        }
      }
    }
    val result = AFreePixelDetector.scanShortsRightStripForOrangeHeart(pixels, w, h)
    assertTrue(result.found)
    assertTrue(result.quadrantsOrange >= 3)
  }

  @Test
  fun `classifyVideoDetailPill distinguishes orange liked pill vs neutral grey pill vs ambiguous`() {
    val w = 360
    val h = 800
    val orangePixels = IntArray(w * h) { pureWhite }
    val greyPixels = IntArray(w * h) { pureWhite }
    val darkPixels = IntArray(w * h) { darkCircle }
    for (y in 455..495) {
      for (x in 72..128) {
        orangePixels[y * w + x] = if (x in 92..100 && y in 470..480) pureWhite else afreeOrange
        greyPixels[y * w + x] = neutralGreyPill
      }
    }
    assertEquals(
      LikeColorState.ORANGE_LIKED,
      AFreePixelDetector.classifyVideoDetailPill(orangePixels, w, h, 72, 455, 128, 495),
    )
    assertEquals(
      LikeColorState.NOT_LIKED,
      AFreePixelDetector.classifyVideoDetailPill(greyPixels, w, h, 72, 455, 128, 495),
    )
    assertEquals(
      LikeColorState.UNKNOWN,
      AFreePixelDetector.classifyVideoDetailPill(darkPixels, w, h, 72, 455, 128, 495),
    )
  }

  @Test
  fun `detectActiveTabFromOrangeUnderline detects Shorts, Videos, or null`() {
    val w = 360
    val h = 800
    val shortsPixels = IntArray(w * h) { pureWhite }
    val videosPixels = IntArray(w * h) { pureWhite }
    val detailPixels = IntArray(w * h) { pureWhite }
    for (y in 716..726) {
      for (x in 20..100) shortsPixels[y * w + x] = afreeOrange
      for (x in 140..220) videosPixels[y * w + x] = afreeOrange
    }
    assertEquals(
      AFreeMode.SHORTS,
      AFreePixelDetector.detectActiveTabFromOrangeUnderline(shortsPixels, w, h),
    )
    assertEquals(
      AFreeMode.VIDEOS,
      AFreePixelDetector.detectActiveTabFromOrangeUnderline(videosPixels, w, h),
    )
    assertNull(
      AFreePixelDetector.detectActiveTabFromOrangeUnderline(detailPixels, w, h),
    )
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
