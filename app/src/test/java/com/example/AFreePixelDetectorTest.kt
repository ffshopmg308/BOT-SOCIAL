package com.example

import com.example.afree.AFreePixelDetector
import com.example.afree.AFreeScreenType
import com.example.afree.LikeColorState
import com.example.afree.VisualThumbnailBand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AFreePixelDetectorTest {

  private fun rgb(r: Int, g: Int, b: Int): Int = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

  private val afreeOrange = rgb(253, 104, 1) // #FD6801
  private val realPillOrange = rgb(255, 122, 0) // #FF7A00 measured from real 1080x2340 AFree screenshot
  private val brightOrange = rgb(255, 136, 20)
  private val darkCircle = rgb(28, 30, 36)
  private val pureWhite = rgb(250, 250, 250)
  private val sheetBg = rgb(245, 247, 251)
  private val neutralGreyPill = rgb(242, 244, 248)
  private val darkIcon = rgb(32, 36, 44)
  private val skinTone = rgb(208, 152, 120)
  private val backgroundBlue = rgb(32, 96, 180)
  private val pinkThumb = rgb(246, 146, 162)

  @Test
  fun `isAfreeOrange and isVividAfreePillOrange match real AFree orange and reject neutrals or skin tones`() {
    assertTrue(AFreePixelDetector.isAfreeOrange(afreeOrange))
    assertTrue(AFreePixelDetector.isAfreeOrange(realPillOrange))
    assertTrue(AFreePixelDetector.isVividAfreePillOrange(realPillOrange))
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
    fun basePixels(): IntArray {
      val arr = IntArray(w * h) { sheetBg }
      for (y in (h * 0.915f).toInt()..(h * 0.955f).toInt()) {
        for (x in (w * 0.44f).toInt()..(w * 0.56f).toInt()) {
          arr[y * w + x] = afreeOrange
        }
      }
      return arr
    }

    val shortsPixels = basePixels()
    for (y in (h * 0.870f).toInt()..(h * 0.874f).toInt()) {
      for (x in 4 until w / 3 - 4) shortsPixels[y * w + x] = afreeOrange
    }
    assertEquals(AFreeScreenType.SHORTS_FEED, AFreePixelDetector.detectActiveTabFromOrangeUnderline(shortsPixels, w, h))

    val videosPixels = basePixels()
    for (y in (h * 0.870f).toInt()..(h * 0.874f).toInt()) {
      for (x in (w / 3 + 4) until (2 * w / 3 - 4)) videosPixels[y * w + x] = afreeOrange
    }
    assertEquals(AFreeScreenType.VIDEO_LIST, AFreePixelDetector.detectActiveTabFromOrangeUnderline(videosPixels, w, h))

    val chainesPixels = basePixels()
    for (y in (h * 0.870f).toInt()..(h * 0.874f).toInt()) {
      for (x in (2 * w / 3 + 4) until (w - 4)) chainesPixels[y * w + x] = afreeOrange
    }
    assertEquals(AFreeScreenType.CHAINES_TAB, AFreePixelDetector.detectActiveTabFromOrangeUnderline(chainesPixels, w, h))

    val detailPixels = basePixels()
    assertNull(AFreePixelDetector.detectActiveTabFromOrangeUnderline(detailPixels, w, h))
  }

  @Test
  fun `detectVideoDetailPillAuto ignores orange creator avatar at left edge on BOTH liked and unliked real layouts`() {
    val w = 420
    val h = 910

    fun paintCreatorAvatarAndRow(liked: Boolean): IntArray {
      val pixels = IntArray(w * h) { sheetBg }
      // Real creator avatar orange bleed at x = 0.045..0.118, y = 0.465..0.500
      for (y in (h * 0.465f).toInt()..(h * 0.500f).toInt()) {
        for (x in (w * 0.045f).toInt()..(w * 0.118f).toInt()) {
          pixels[y * w + x] = realPillOrange
        }
      }
      // Real 4-pill row at y = 0.588..0.633
      val pillY0 = (h * 0.588f).toInt()
      val pillY1 = (h * 0.633f).toInt()
      for (y in pillY0..pillY1) {
        for (x in (w * 0.196f).toInt()..(w * 0.363f).toInt()) {
          val isGlyph = x in (w * 0.240f).toInt()..(w * 0.315f).toInt() && y in (pillY0 + 11)..(pillY1 - 11)
          pixels[y * w + x] = if (liked) {
            if (isGlyph) pureWhite else realPillOrange
          } else {
            if (isGlyph) darkIcon else neutralGreyPill
          }
        }
        // Adjacent pills (Comment, Share)
        for (x in (w * 0.41f).toInt()..(w * 0.52f).toInt()) {
          val isGlyph = x in (w * 0.44f).toInt()..(w * 0.49f).toInt() && y in (pillY0 + 11)..(pillY1 - 11)
          pixels[y * w + x] = if (isGlyph) darkIcon else neutralGreyPill
        }
        for (x in (w * 0.59f).toInt()..(w * 0.78f).toInt()) {
          val isGlyph = x in (w * 0.63f).toInt()..(w * 0.74f).toInt() && y in (pillY0 + 11)..(pillY1 - 11)
          pixels[y * w + x] = if (isGlyph) darkIcon else neutralGreyPill
        }
      }
      return pixels
    }

    val unlikedDet = AFreePixelDetector.detectVideoDetailPillAuto(paintCreatorAvatarAndRow(liked = false), w, h)
    assertEquals(LikeColorState.NOT_LIKED, unlikedDet.state)
    assertTrue(unlikedDet.centerX in (w * 0.19f).toInt()..(w * 0.37f).toInt())

    val likedDet = AFreePixelDetector.detectVideoDetailPillAuto(paintCreatorAvatarAndRow(liked = true), w, h)
    assertEquals(LikeColorState.ORANGE_LIKED, likedDet.state)
    // Avatar MUST NOT pull bbox left (< 0.155w) or top (< 0.55h)
    assertTrue(likedDet.left >= (w * 0.155f).toInt())
    assertTrue(likedDet.top >= (h * 0.55f).toInt())
    assertTrue(likedDet.centerX in (w * 0.19f).toInt()..(w * 0.37f).toInt())
  }

  @Test
  fun `detectPlayButtonInThumbnail recognizes centered dark circle and white triangle on dark and pink cards`() {
    val w = 420
    val h = 910
    val band = VisualThumbnailBand(left = (w * 0.04f).toInt(), top = (h * 0.406f).toInt(), right = (w * 0.96f).toInt(), bottom = (h * 0.645f).toInt())

    fun makeCard(bgColor: Int): IntArray {
      val pixels = IntArray(w * h) { sheetBg }
      for (y in band.top until band.bottom) {
        for (x in band.left until band.right) {
          pixels[y * w + x] = bgColor
        }
      }
      val cx = (w * 0.496f).toInt()
      val cy = (band.top + band.bottom) / 2
      val r = 24
      for (y in (cy - r)..(cy + r)) {
        for (x in (cx - r)..(cx + r)) {
          val dx = x - cx
          val dy = y - cy
          if (dx * dx + dy * dy <= r * r) {
            // Crisp white right-pointing ▶ triangle inside dark translucent circle
            val inTriangle = dx in -5..8 && kotlin.math.abs(dy) <= ((8 - dx) * 0.65f).toInt()
            pixels[y * w + x] = if (inTriangle) pureWhite else rgb(48, 42, 46)
          }
        }
      }
      return pixels
    }

    val darkDet = AFreePixelDetector.detectPlayButtonInThumbnail(makeCard(rgb(8, 8, 10)), w, h, band)
    assertTrue("Expected Play detected on dark card, got $darkDet", darkDet.found)
    assertTrue(kotlin.math.abs(darkDet.centerX - (w * 0.496f).toInt()) <= 8)

    val pinkDet = AFreePixelDetector.detectPlayButtonInThumbnail(makeCard(pinkThumb), w, h, band)
    assertTrue("Expected Play detected on pink card, got $pinkDet", pinkDet.found)
    assertTrue(kotlin.math.abs(pinkDet.centerX - (w * 0.496f).toInt()) <= 8)

    // Plain card with no Play icon -> found = false
    val plainPixels = IntArray(w * h) { pinkThumb }
    assertFalse(AFreePixelDetector.detectPlayButtonInThumbnail(plainPixels, w, h, band).found)
  }

  @Test
  fun `findShortsHeartAuto detects unliked heart and orange heart automatically without manual coordinates`() {
    val w = 360
    val h = 800
    val cx = 328
    val cy = 370
    val radius = 20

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
  fun `findShortsHeartAuto detects translucent heart over bright colorful video with heart-comment stack`() {
    val w = 360
    val h = 800
    val cx = 329
    val heartY = 395
    val commentY = 470
    val radius = 19
    val translucentOverGreen = rgb(72, 108, 44)
    val translucentOverSky = rgb(118, 138, 152)

    val pixels = IntArray(w * h) { idx ->
      val y = idx / w
      if (y < h / 2) rgb(155, 200, 245) else rgb(95, 165, 68)
    }
    for (y in (h * 0.35f).toInt()..(h * 0.36f).toInt()) {
      for (x in (cx - 4)..(cx + 4)) pixels[y * w + x] = pureWhite
    }

    for (y in (heartY - radius)..(heartY + radius)) {
      for (x in (cx - radius)..(cx + radius)) {
        val dx = x - cx
        val dy = y - heartY
        val d2 = dx * dx + dy * dy
        if (d2 <= radius * radius) {
          pixels[y * w + x] = if (d2 in 16..38) pureWhite else translucentOverSky
        }
      }
    }
    for (y in (commentY - radius)..(commentY + radius)) {
      for (x in (cx - radius)..(cx + radius)) {
        val dx = x - cx
        val dy = y - commentY
        val d2 = dx * dx + dy * dy
        if (d2 <= radius * radius) {
          pixels[y * w + x] = if (d2 in 16..38) pureWhite else translucentOverGreen
        }
      }
    }

    val detected = AFreePixelDetector.findShortsHeartAuto(pixels, w, h)
    assertEquals(LikeColorState.NOT_LIKED, detected.state)
    assertTrue(detected.fromAutoVision)
    assertTrue(kotlin.math.abs(detected.centerX - cx) <= 6)
    assertTrue(kotlin.math.abs(detected.centerY - heartY) <= 6)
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

    // Distinct dark/colored thumbnails MUST NOT collide even in strictMatch mode
    val darkBlue = IntArray(w * h) { rgb(8, 12, 42) }
    val darkRed = IntArray(w * h) { rgb(44, 10, 8) }
    val hBlue = AFreePixelDetector.computeRegionHash(darkBlue, w, h, 10, 10, 190, 190)
    val hRed = AFreePixelDetector.computeRegionHash(darkRed, w, h, 10, 10, 190, 190)
    assertTrue(AFreePixelDetector.isDifferentHash(hBlue, hRed, strictMatch = true))
  }

  @Test
  fun `detectBottomNavOrangePlus and detectVideoDetailByPixels separate feed screens from Video Detail`() {
    val w = 360
    val h = 780

    val feed = IntArray(w * h) { sheetBg }
    // Centered bottom orange `+` button
    for (y in (h * 0.91f).toInt()..(h * 0.955f).toInt()) {
      for (x in (w * 0.45f).toInt()..(w * 0.55f).toInt()) {
        feed[y * w + x] = afreeOrange
      }
    }
    assertTrue(AFreePixelDetector.detectBottomNavOrangePlus(feed, w, h))
    assertFalse(AFreePixelDetector.detectVideoDetailByPixels(feed, w, h))

    // Video Detail: NO bottom orange `+`, NO bottom tab underline, edge-to-edge player + top-right X
    val detail = IntArray(w * h) { sheetBg }
    for (y in (h * 0.12f).toInt()..(h * 0.36f).toInt()) {
      for (x in 0 until w) detail[y * w + x] = rgb(10, 10, 12)
    }
    for (y in (h * 0.08f).toInt()..(h * 0.095f).toInt()) {
      for (x in (w * 0.91f).toInt()..(w * 0.94f).toInt()) detail[y * w + x] = darkIcon
    }
    assertFalse(AFreePixelDetector.detectBottomNavOrangePlus(detail, w, h))
    assertTrue(AFreePixelDetector.detectVideoDetailByPixels(detail, w, h))
  }

  @Test
  fun `detectPlayButtonsDirect finds white-background video cards missed by contrast band scan`() {
    val w = 420
    val h = 910
    val pixels = IntArray(w * h) { pureWhite }
    val cx = (w * 0.496f).toInt()
    val cy = (h * 0.52f).toInt()
    val r = 24
    for (y in (cy - r)..(cy + r)) {
      for (x in (cx - r)..(cx + r)) {
        val dx = x - cx
        val dy = y - cy
        if (dx * dx + dy * dy <= r * r) {
          val inTriangle = dx in -5..8 && kotlin.math.abs(dy) <= ((8 - dx) * 0.65f).toInt()
          pixels[y * w + x] = if (inTriangle) pureWhite else rgb(48, 42, 46)
        }
      }
    }
    assertTrue(AFreePixelDetector.detectVideoThumbnailsFromPixels(pixels, w, h).isEmpty())
    val direct = AFreePixelDetector.detectPlayButtonsDirect(pixels, w, h, emptyList())
    assertEquals(1, direct.size)
    assertTrue(direct[0].second.found)
    assertTrue(kotlin.math.abs(direct[0].second.centerY - cy) <= 10)
  }

  @Test
  fun `detectVideoDetailPillAuto handles narrow single-digit pill counts without fixed gap brittle assumptions`() {
    val w = 420
    val h = 910
    val pixels = IntArray(w * h) { sheetBg }
    val pillY0 = (h * 0.58f).toInt()
    val pillY1 = (h * 0.625f).toInt()
    // Narrow Like pill ("3"), Comment pill ("0"), Share pill, Flag pill (like real Screenshot_20261221-232337)
    for (y in pillY0..pillY1) {
      for (x in (w * 0.21f).toInt()..(w * 0.34f).toInt()) {
        val isGlyph = x in (w * 0.24f).toInt()..(w * 0.31f).toInt() && y in (pillY0 + 10)..(pillY1 - 10)
        pixels[y * w + x] = if (isGlyph) darkIcon else neutralGreyPill
      }
      for (x in (w * 0.38f).toInt()..(w * 0.50f).toInt()) {
        val isGlyph = x in (w * 0.41f).toInt()..(w * 0.47f).toInt() && y in (pillY0 + 10)..(pillY1 - 10)
        pixels[y * w + x] = if (isGlyph) darkIcon else neutralGreyPill
      }
      for (x in (w * 0.54f).toInt()..(w * 0.76f).toInt()) {
        val isGlyph = x in (w * 0.60f).toInt()..(w * 0.70f).toInt() && y in (pillY0 + 10)..(pillY1 - 10)
        pixels[y * w + x] = if (isGlyph) darkIcon else neutralGreyPill
      }
    }
    val det = AFreePixelDetector.detectVideoDetailPillAuto(pixels, w, h)
    assertEquals(LikeColorState.NOT_LIKED, det.state)
    assertTrue(det.centerX in (w * 0.18f).toInt()..(w * 0.37f).toInt())
  }
}
