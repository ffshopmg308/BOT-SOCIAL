package com.example.afree

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class OrangeBlobResult(
  val found: Boolean,
  val centerX: Int = 0,
  val centerY: Int = 0,
  val orangeRatio: Float = 0f,
  val quadrantsOrange: Int = 0,
)

data class ShortsHeartDetection(
  val state: LikeColorState,
  val centerX: Int,
  val centerY: Int,
  val fromAutoVision: Boolean,
)

data class VisualThumbnailBand(
  val left: Int,
  val top: Int,
  val right: Int,
  val bottom: Int,
) {
  val height: Int get() = (bottom - top).coerceAtLeast(0)
  val tapX: Int get() = (left + right) / 2
  val tapY: Int get() = (top + bottom) / 2
}

data class PlayButtonDetection(
  val found: Boolean,
  val centerX: Int,
  val centerY: Int,
  val whiteGlyphPixels: Int = 0,
  val darkCircleRatio: Float = 0f,
)

data class VisualPillDetection(
  val state: LikeColorState,
  val left: Int,
  val top: Int,
  val right: Int,
  val bottom: Int,
) {
  val centerX: Int get() = (left + right) / 2
  val centerY: Int get() = (top + bottom) / 2
}

/**
 * Pure-Kotlin strict computer-vision detector for AFree (com.arround.afree):
 * - Calibrated directly against real AFree 1080x2340 screenshots:
 *   - Real orange Like pill: RGB(255, 122, 0) at x ∈ [0.196..0.363], y ∈ [0.588..0.633].
 *   - Creator avatars sit at x ∈ [0.045..0.118] and MUST be excluded from orange pill scanning!
 *   - Video cards carry a centered Play circle + crisp white triangle at x ≈ 0.495w.
 * - STRICT ZERO-UNLIKE RULE:
 *   Whenever color state is ORANGE_LIKED or UNKNOWN, the bot MUST NEVER tap Like.
 */
object AFreePixelDetector {

  private fun red(argb: Int): Int = (argb ushr 16) and 0xFF
  private fun green(argb: Int): Int = (argb ushr 8) and 0xFF
  private fun blue(argb: Int): Int = argb and 0xFF

  fun isAfreeOrange(argb: Int): Boolean {
    val r = red(argb)
    val g = green(argb)
    val b = blue(argb)
    // Calibrated against real AFree screenshots (#FD6801 .. #FF7A00 .. #FF9A1F)
    if (r < 195 || g < 65 || g > 200 || b > 105) return false
    if (r - b < 110 || r - g < 22) return false
    val maxC = max(r, max(g, b))
    val minC = min(r, min(g, b))
    val delta = maxC - minC
    if (delta == 0) return false
    val sat = delta.toFloat() / maxC.toFloat()
    val valF = maxC.toFloat() / 255f
    if (sat < 0.56f || valF < 0.74f) return false
    val hue = when (maxC) {
      r -> 60f * (((g - b).toFloat() / delta.toFloat()) % 6f)
      g -> 60f * (((b - r).toFloat() / delta.toFloat()) + 2f)
      else -> 60f * (((r - g).toFloat() / delta.toFloat()) + 4f)
    }.let { if (it < 0f) it + 360f else it }
    return hue in 14f..45f
  }

  /**
   * Stricter check matching the vivid solid AFree Like pill (#FF7A00 / #FD6801)
   * while rejecting muted skin tones / orange shirts in creator avatars.
   */
  fun isVividAfreePillOrange(argb: Int): Boolean {
    val r = red(argb)
    val g = green(argb)
    val b = blue(argb)
    if (r < 225 || g < 72 || g > 180 || b > 65) return false
    val maxC = max(r, max(g, b))
    val minC = min(r, min(g, b))
    val delta = maxC - minC
    if (delta == 0) return false
    val sat = delta.toFloat() / maxC.toFloat()
    return sat >= 0.72f && isAfreeOrange(argb)
  }

  fun isNeutralLightPixel(argb: Int): Boolean {
    val r = red(argb)
    val g = green(argb)
    val b = blue(argb)
    val maxC = max(r, max(g, b))
    val minC = min(r, min(g, b))
    if (maxC < 198) return false
    val sat = if (maxC == 0) 0f else (maxC - minC).toFloat() / maxC.toFloat()
    return sat <= 0.16f
  }

  fun isLightCardBackground(argb: Int): Boolean {
    val r = red(argb)
    val g = green(argb)
    val b = blue(argb)
    val maxC = max(r, max(g, b))
    val minC = min(r, min(g, b))
    return maxC >= 234 && (maxC - minC) <= 18
  }

  fun isNeutralDarkPixel(argb: Int): Boolean {
    val r = red(argb)
    val g = green(argb)
    val b = blue(argb)
    val maxC = max(r, max(g, b))
    val minC = min(r, min(g, b))
    return maxC <= 115 && (maxC - minC) <= 32
  }

  fun isTranslucentDarkButtonPixel(argb: Int): Boolean {
    if (isAfreeOrange(argb) || isNeutralLightPixel(argb)) return false
    val lum = (red(argb) * 3 + green(argb) * 4 + blue(argb)) / 8
    return lum <= 178
  }

  /**
   * Detects which AFree bottom sub-tab has the horizontal orange underline bar:
   * SHORTS (left 1/3), VIDEOS (middle 1/3), CHAINES (right 1/3), or null if absent.
   */
  fun detectActiveTabFromOrangeUnderline(
    pixels: IntArray,
    width: Int,
    height: Int,
    tabBarTopPx: Int? = null,
    tabBarBottomPx: Int? = null,
  ): AFreeScreenType? {
    if (width <= 0 || height <= 0 || pixels.size < width * height) return null
    val defaultY0 = (height * 0.830f).toInt()
    val defaultY1 = (height * 0.904f).toInt()
    val y0 = (if (tabBarTopPx != null) min(defaultY0, tabBarTopPx - (height * 0.025f).toInt()) else defaultY0)
      .coerceIn(0, height - 1)
    val y1 = (if (tabBarBottomPx != null) min(defaultY1, tabBarBottomPx) else defaultY1)
      .coerceIn(y0, height - 1)

    val stepX = (width / 120).coerceAtLeast(1)
    val thirdSamples = ((width / 3) / stepX).coerceAtLeast(1)
    val counts = IntArray(3)
    var barRows = 0

    var y = y0
    while (y <= y1) {
      val rowCounts = IntArray(3)
      var x = 0
      while (x < width) {
        if (isAfreeOrange(pixels[y * width + x])) {
          val third = (x * 3 / width).coerceIn(0, 2)
          rowCounts[third]++
        }
        x += stepX
      }
      val maxRowIdx = rowCounts.indices.maxByOrNull { rowCounts[it] } ?: 0
      val rowBest = rowCounts[maxRowIdx]
      val rowOther = rowCounts.sum() - rowBest
      if (rowBest >= (thirdSamples * 0.35f).toInt().coerceAtLeast(4) && rowBest > rowOther * 3) {
        counts[maxRowIdx] += rowBest
        barRows++
      }
      y += 1
    }

    if (barRows == 0) return null
    val bestIdx = counts.indices.maxByOrNull { counts[it] } ?: return null
    val bestCount = counts[bestIdx]
    val otherSum = counts.sum() - bestCount
    if (bestCount < 8 || bestCount < otherSum * 2) return null
    return when (bestIdx) {
      0 -> AFreeScreenType.SHORTS_FEED
      1 -> AFreeScreenType.VIDEO_LIST
      2 -> AFreeScreenType.CHAINES_TAB
      else -> null
    }
  }

  /**
   * Detects AFree's signature centered orange `+` circular action button in the bottom nav bar
   * (`x ∈ [0.44w..0.56w]`, `y ∈ [0.905h..0.960h]`).
   * Present on SHORTS_FEED / VIDEO_LIST / CHAINES_TAB (~50% orange) and strictly ABSENT on VIDEO_DETAIL (0%).
   */
  fun detectBottomNavOrangePlus(
    pixels: IntArray,
    width: Int,
    height: Int,
  ): Boolean {
    if (width <= 0 || height <= 0 || pixels.size < width * height) return false
    val x0 = (width * 0.44f).toInt().coerceIn(0, width - 1)
    val x1 = (width * 0.56f).toInt().coerceIn(x0, width - 1)
    val y0 = (height * 0.905f).toInt().coerceIn(0, height - 1)
    val y1 = (height * 0.960f).toInt().coerceIn(y0, height - 1)
    var tot = 0
    var orange = 0
    val step = if (width >= 480) 2 else 1
    var y = y0
    while (y <= y1) {
      var x = x0
      while (x <= x1) {
        tot++
        if (isAfreeOrange(pixels[y * width + x])) orange++
        x += step
      }
      y += step
    }
    return tot >= 20 && orange.toFloat() / tot.toFloat() >= 0.16f
  }

  /**
   * Foolproof pixel-level detector for VIDEO_DETAIL (works even when Accessibility omits nodes!).
   * Checks: no bottom orange `+` button, no bottom tab underline, and edge-to-edge player OR top-right `×` OR action pill.
   */
  fun detectVideoDetailByPixels(
    pixels: IntArray,
    width: Int,
    height: Int,
  ): Boolean {
    if (width <= 0 || height <= 0 || pixels.size < width * height) return false
    if (detectBottomNavOrangePlus(pixels, width, height)) return false
    if (detectActiveTabFromOrangeUnderline(pixels, width, height) != null) return false

    // On Video Detail, the 16:9 player sits edge-to-edge (`x < 0.03w`) rather than having feed card side margins,
    // OR the bottom navigation strip (`y ∈ [0.86h..0.96h]`) is a solid light sheet.
    var edgeLight = 0
    var edgeTot = 0
    val ex0 = (width * 0.004f).toInt().coerceIn(0, width - 1)
    val ex1 = (width * 0.028f).toInt().coerceIn(ex0, width - 1)
    val ey0 = (height * 0.15f).toInt().coerceIn(0, height - 1)
    val ey1 = (height * 0.33f).toInt().coerceIn(ey0, height - 1)
    var y = ey0
    while (y <= ey1) {
      var x = ex0
      while (x <= ex1) {
        edgeTot++
        if (isLightCardBackground(pixels[y * width + x])) edgeLight++
        x += 2
      }
      y += 4
    }
    val edgeIsMedia = edgeTot >= 16 && edgeLight.toFloat() / edgeTot.toFloat() < 0.35f
    val hasClose = detectVideoDetailCloseAuto(pixels, width, height) != null
    return edgeIsMedia || hasClose
  }

  /**
   * Automatically locates and classifies the Shorts Heart circle across the entire right column
   * without ANY manual coordinate calibration.
   */
  fun findShortsHeartAuto(
    pixels: IntArray,
    width: Int,
    height: Int,
    nodeHeartX: Int? = null,
    nodeHeartY: Int? = null,
  ): ShortsHeartDetection {
    if (width <= 0 || height <= 0 || pixels.size < width * height) {
      return ShortsHeartDetection(LikeColorState.UNKNOWN, 0, 0, fromAutoVision = false)
    }

    val radiusPx = (width * 0.054f).toInt().coerceIn(12, 72)

    // 1. STRICT ZERO-UNLIKE: Scan entire right column for a solid bright-orange heart circle first!
    val orangeBlob = scanShortsRightStripForOrangeHeart(pixels, width, height)
    if (orangeBlob.found) {
      return ShortsHeartDetection(
        state = LikeColorState.ORANGE_LIKED,
        centerX = orangeBlob.centerX,
        centerY = orangeBlob.centerY,
        fromAutoVision = true,
      )
    }

    // 2. If Accessibility explicitly gave the heart node, classify that exact circle first.
    if (nodeHeartX != null && nodeHeartY != null) {
      val st = classifyShortsHeart(pixels, width, height, nodeHeartX, nodeHeartY, radiusPx, nodeFound = true)
      if (st != LikeColorState.UNKNOWN) {
        return ShortsHeartDetection(st, nodeHeartX, nodeHeartY, fromAutoVision = false)
      }
    }

    // 3. Automatic visual cluster search across the right action column [0.32h..0.67h]
    val minX = (width * 0.84f).toInt().coerceIn(0, width - 1)
    val maxX = (width * 0.97f).toInt().coerceIn(minX, width - 1)
    val minY = (height * 0.32f).toInt().coerceIn(0, height - 1)
    val maxY = (height * 0.67f).toInt().coerceIn(minY, height - 1)
    val strideX = if (width >= 360) 2 else 1
    val strideY = if (height >= 720) 2 else 1
    val minClusterRows = ((height * 0.007f) / strideY).toInt().coerceAtLeast(3)

    data class WhiteCluster(val cy: Int, val cx: Int, val rows: Int)
    val clusters = ArrayList<WhiteCluster>(12)

    var curStart = -1
    var curEnd = -1
    var curSumX = 0L
    var curCntX = 0L

    fun flushCluster() {
      if (curStart != -1) {
        val rows = ((curEnd - curStart) / strideY) + 1
        if (rows >= minClusterRows && curCntX > 0L) {
          val avgWhiteWidth = (curCntX.toFloat() * strideX) / rows.toFloat()
          if (avgWhiteWidth <= width * 0.085f) {
            clusters.add(WhiteCluster(cy = (curStart + curEnd) / 2, cx = (curSumX / curCntX).toInt(), rows = rows))
          }
        }
        curStart = -1
        curEnd = -1
        curSumX = 0L
        curCntX = 0L
      }
    }

    var y = minY
    while (y <= maxY) {
      var whiteCols = 0
      var sumX = 0L
      var x = minX
      while (x <= maxX) {
        if (isNeutralLightPixel(pixels[y * width + x])) {
          whiteCols++
          sumX += x
        }
        x += strideX
      }
      if (whiteCols >= 1) {
        if (curStart == -1) {
          curStart = y
          curSumX = sumX
          curCntX = whiteCols.toLong()
        } else {
          curSumX += sumX
          curCntX += whiteCols.toLong()
        }
        curEnd = y
      } else {
        flushCluster()
      }
      y += strideY
    }
    flushCluster()

    val heartMinY = (height * 0.34f).toInt()
    val heartMaxY = (height * 0.56f).toInt()
    val alignToleranceX = (width * 0.042f).toInt().coerceAtLeast(8)
    val minSiblingDy = (height * 0.055f).toInt()
    val maxSiblingDy = (height * 0.135f).toInt()

    var bestDetection: ShortsHeartDetection? = null
    var bestScore = -1

    for (c in clusters) {
      if (c.cy !in heartMinY..heartMaxY) continue

      var tot = 0
      var dark = 0
      var orange = 0
      var white = 0
      var sy = (c.cy - radiusPx).coerceAtLeast(0)
      val yEnd = (c.cy + radiusPx).coerceAtMost(height - 1)
      val step = (radiusPx / 9).coerceAtLeast(1)
      while (sy <= yEnd) {
        val dy = sy - c.cy
        var sx = (c.cx - radiusPx).coerceAtLeast(0)
        val xEnd = (c.cx + radiusPx).coerceAtMost(width - 1)
        while (sx <= xEnd) {
          val dx = sx - c.cx
          if (dx * dx + dy * dy <= radiusPx * radiusPx) {
            val p = pixels[sy * width + sx]
            tot++
            if (isAfreeOrange(p)) orange++
            else if (isNeutralLightPixel(p)) white++
            else if (isTranslucentDarkButtonPixel(p)) dark++
          }
          sx += step
        }
        sy += step
      }
      if (tot < 12) continue

      val darkRatio = dark.toFloat() / tot.toFloat()
      val orangeRatio = orange.toFloat() / tot.toFloat()
      val whiteRatio = white.toFloat() / tot.toFloat()
      val hasAlignedSibling = clusters.any { other ->
        other !== c &&
          abs(other.cx - c.cx) <= alignToleranceX &&
          (other.cy - c.cy) in minSiblingDy..maxSiblingDy
      }
      val minDarkRequired = if (hasAlignedSibling) 0.12f else 0.24f
      if (orangeRatio >= 0.045f || whiteRatio < 0.012f || darkRatio < minDarkRequired) continue

      val classified = classifyShortsHeart(pixels, width, height, c.cx, c.cy, radiusPx, nodeFound = hasAlignedSibling)
      if (classified != LikeColorState.NOT_LIKED) continue

      var score = (darkRatio * 20f).toInt()
      if (hasAlignedSibling) score += 45
      if (c.cx in (width * 0.875f).toInt()..(width * 0.955f).toInt()) score += 15
      if (c.cy in (height * 0.42f).toInt()..(height * 0.55f).toInt()) score += 15
      if (c.rows >= minClusterRows + 2) score += 10

      if (score > bestScore && (hasAlignedSibling || darkRatio >= 0.28f)) {
        bestScore = score
        bestDetection = ShortsHeartDetection(LikeColorState.NOT_LIKED, c.cx, c.cy, fromAutoVision = true)
      }
    }

    if (bestDetection != null) {
      return bestDetection
    }

    return ShortsHeartDetection(
      state = LikeColorState.UNKNOWN,
      centerX = (width * 0.913f).toInt(),
      centerY = (height * 0.493f).toInt(),
      fromAutoVision = false,
    )
  }

  fun classifyShortsHeart(
    pixels: IntArray,
    width: Int,
    height: Int,
    centerX: Int,
    centerY: Int,
    radiusPx: Int,
    nodeFound: Boolean = false,
  ): LikeColorState {
    if (width <= 0 || height <= 0 || pixels.size < width * height || radiusPx < 6) {
      return LikeColorState.UNKNOWN
    }
    val x0 = (centerX - radiusPx).coerceIn(0, width - 1)
    val x1 = (centerX + radiusPx).coerceIn(0, width - 1)
    val y0 = (centerY - radiusPx).coerceIn(0, height - 1)
    val y1 = (centerY + radiusPx).coerceIn(0, height - 1)
    val rSq = (radiusPx * radiusPx).toLong()
    val step = (radiusPx / 14).coerceAtLeast(1)

    var total = 0
    var orange = 0
    var brightWhite = 0
    var darkBackdrop = 0
    var varianceCheckFirst = -1
    var nonUniformCount = 0
    val quadTotal = IntArray(4)
    val quadOrange = IntArray(4)

    var y = y0
    while (y <= y1) {
      val dy = y - centerY
      var x = x0
      while (x <= x1) {
        val dx = x - centerX
        if ((dx * dx + dy * dy).toLong() <= rSq) {
          val p = pixels[y * width + x]
          val q = (if (dy >= 0) 2 else 0) + (if (dx >= 0) 1 else 0)
          total++
          quadTotal[q]++
          if (isAfreeOrange(p)) {
            orange++
            quadOrange[q]++
          } else if (isNeutralLightPixel(p)) {
            brightWhite++
          } else if (isTranslucentDarkButtonPixel(p)) {
            darkBackdrop++
          }
          if (varianceCheckFirst == -1) {
            varianceCheckFirst = p
          } else if (
            abs(red(p) - red(varianceCheckFirst)) > 16 ||
            abs(green(p) - green(varianceCheckFirst)) > 16 ||
            abs(blue(p) - blue(varianceCheckFirst)) > 16
          ) {
            nonUniformCount++
          }
        }
        x += step
      }
      y += step
    }

    if (total < 12) return LikeColorState.UNKNOWN
    val orangeRatio = orange.toFloat() / total.toFloat()
    var quadrantsOrange = 0
    for (q in 0..3) {
      if (quadTotal[q] > 0 && quadOrange[q].toFloat() / quadTotal[q].toFloat() >= 0.16f) {
        quadrantsOrange++
      }
    }

    if (orangeRatio >= 0.24f && quadrantsOrange >= 3) {
      return LikeColorState.ORANGE_LIKED
    }
    if (orangeRatio >= 0.08f) {
      return LikeColorState.UNKNOWN
    }

    val whiteRatio = brightWhite.toFloat() / total.toFloat()
    val darkRatio = darkBackdrop.toFloat() / total.toFloat()
    val hasVisibleHeartOutline = whiteRatio >= 0.016f && (darkRatio >= 0.28f || nonUniformCount >= 4)
    if (orangeRatio < 0.045f && (nodeFound || hasVisibleHeartOutline)) {
      return LikeColorState.NOT_LIKED
    }
    return LikeColorState.UNKNOWN
  }

  fun scanShortsRightStripForOrangeHeart(
    pixels: IntArray,
    width: Int,
    height: Int,
  ): OrangeBlobResult {
    if (width <= 0 || height <= 0 || pixels.size < width * height) {
      return OrangeBlobResult(found = false)
    }
    val minX = (width * 0.81f).toInt().coerceIn(0, width - 1)
    val maxX = (width * 0.99f).toInt().coerceIn(minX, width - 1)
    val minY = (height * 0.30f).toInt().coerceIn(0, height - 1)
    val maxY = (height * 0.64f).toInt().coerceIn(minY, height - 1)
    val radius = (width * 0.052f).toInt().coerceIn(12, 70)
    val stepGrid = (radius * 0.65f).toInt().coerceAtLeast(8)

    var bestRatio = 0f
    var bestX = 0
    var bestY = 0
    var bestQuads = 0

    var cy = minY + radius / 2
    while (cy <= maxY - radius / 2) {
      var cx = minX + radius / 2
      while (cx <= maxX - radius / 2) {
        val sampleStep = (radius / 8).coerceAtLeast(2)
        var total = 0
        var orange = 0
        val qt = IntArray(4)
        val qo = IntArray(4)
        var y = (cy - radius).coerceAtLeast(0)
        val yEnd = (cy + radius).coerceAtMost(height - 1)
        while (y <= yEnd) {
          val dy = y - cy
          var x = (cx - radius).coerceAtLeast(0)
          val xEnd = (cx + radius).coerceAtMost(width - 1)
          while (x <= xEnd) {
            val dx = x - cx
            if (dx * dx + dy * dy <= radius * radius) {
              val q = (if (dy >= 0) 2 else 0) + (if (dx >= 0) 1 else 0)
              total++
              qt[q]++
              if (isAfreeOrange(pixels[y * width + x])) {
                orange++
                qo[q]++
              }
            }
            x += sampleStep
          }
          y += sampleStep
        }
        if (total >= 8) {
          val ratio = orange.toFloat() / total.toFloat()
          var qCount = 0
          for (q in 0..3) {
            if (qt[q] > 0 && qo[q].toFloat() / qt[q].toFloat() >= 0.22f) qCount++
          }
          if (qCount >= 3 && ratio > bestRatio) {
            bestRatio = ratio
            bestX = cx
            bestY = cy
            bestQuads = qCount
          }
        }
        cx += stepGrid
      }
      cy += stepGrid
    }

    return if (bestRatio >= 0.30f && bestQuads >= 3) {
      OrangeBlobResult(found = true, centerX = bestX, centerY = bestY, orangeRatio = bestRatio, quadrantsOrange = bestQuads)
    } else {
      OrangeBlobResult(found = false, orangeRatio = bestRatio, quadrantsOrange = bestQuads)
    }
  }

  /**
   * Automatically finds EVERY visible video thumbnail card on the Vidéos feed, ordered top-to-bottom.
   */
  fun detectVideoThumbnailsFromPixels(
    pixels: IntArray,
    width: Int,
    height: Int,
  ): List<VisualThumbnailBand> {
    if (width <= 0 || height <= 0 || pixels.size < width * height) return emptyList()
    val yStart = (height * 0.055f).toInt().coerceIn(0, height - 1)
    val yEnd = (height * 0.855f).toInt().coerceIn(yStart, height - 1)
    val xStart = (width * 0.06f).toInt().coerceIn(0, width - 1)
    val xEnd = (width * 0.94f).toInt().coerceIn(xStart, width - 1)
    val stepX = ((xEnd - xStart) / 48).coerceAtLeast(1)
    val rowStep = (height / 580).coerceAtLeast(1)

    val rowsY = ArrayList<Int>(480)
    val rowsMedia = ArrayList<Boolean>(480)

    var y = yStart
    while (y <= yEnd) {
      var tot = 0
      var bg = 0
      var x = xStart
      while (x <= xEnd) {
        tot++
        if (isLightCardBackground(pixels[y * width + x])) bg++
        x += stepX
      }
      rowsY.add(y)
      rowsMedia.add(tot > 0 && bg.toFloat() / tot.toFloat() < 0.55f)
      y += rowStep
    }

    for (i in 1 until rowsMedia.size - 1) {
      if (!rowsMedia[i] && rowsMedia[i - 1] && rowsMedia[i + 1]) {
        rowsMedia[i] = true
      }
    }

    val minThumbHeight = (height * 0.105f).toInt().coerceAtLeast(24)
    val leftEdge = (width * 0.04f).toInt()
    val rightEdge = (width * 0.96f).toInt()
    val out = mutableListOf<VisualThumbnailBand>()

    var bandStart = -1
    for (i in rowsY.indices) {
      if (rowsMedia[i]) {
        if (bandStart == -1) bandStart = rowsY[i]
      } else if (bandStart != -1) {
        val bandEnd = rowsY[i]
        if (bandEnd - bandStart >= minThumbHeight) {
          out.add(VisualThumbnailBand(leftEdge, bandStart, rightEdge, bandEnd))
        }
        bandStart = -1
      }
    }
    if (bandStart != -1 && yEnd - bandStart >= minThumbHeight) {
      out.add(VisualThumbnailBand(leftEdge, bandStart, rightEdge, yEnd))
    }
    return out
  }

  /**
   * Detects the centered translucent dark Play button circle + crisp white ▶ triangle
   * inside a Vidéos thumbnail band (verified on real 1080x2340 AFree screenshots: x≈0.495w, y≈center).
   */
  fun detectPlayButtonInThumbnail(
    pixels: IntArray,
    width: Int,
    height: Int,
    band: VisualThumbnailBand,
  ): PlayButtonDetection {
    val thumbH = band.bottom - band.top
    if (width <= 0 || height <= 0 || pixels.size < width * height || thumbH < (height * 0.10f).toInt()) {
      return PlayButtonDetection(found = false, centerX = band.tapX, centerY = band.tapY)
    }

    val cx0 = (band.left + (band.right - band.left) * 0.44f).toInt().coerceIn(0, width - 1)
    val cx1 = (band.left + (band.right - band.left) * 0.56f).toInt().coerceIn(cx0, width - 1)
    val cy0 = (band.top + thumbH * 0.34f).toInt().coerceIn(0, height - 1)
    val cy1 = (band.bottom - thumbH * 0.34f).toInt().coerceIn(cy0, height - 1)

    val step = 1
    var whiteCount = 0
    var sumX = 0L
    var sumY = 0L
    var y = cy0
    while (y <= cy1) {
      var x = cx0
      while (x <= cx1) {
        if (isNeutralLightPixel(pixels[y * width + x])) {
          whiteCount++
          sumX += x
          sumY += y
        }
        x += step
      }
      y += step
    }

    if (whiteCount < 8) {
      return PlayButtonDetection(found = false, centerX = band.tapX, centerY = band.tapY, whiteGlyphPixels = whiteCount)
    }

    val px = (sumX / whiteCount).toInt()
    val py = (sumY / whiteCount).toInt()
    val radius = (width * 0.056f).toInt().coerceIn(10, 68)
    val innerR = (radius * 0.42f).toInt()
    var ringTot = 0
    var ringDark = 0
    var ry = (py - radius).coerceAtLeast(band.top)
    val ryEnd = (py + radius).coerceAtMost(band.bottom - 1)
    val rStep = (radius / 6).coerceAtLeast(2)
    while (ry <= ryEnd) {
      val dy = ry - py
      var rx = (px - radius).coerceAtLeast(0)
      val rxEnd = (px + radius).coerceAtMost(width - 1)
      while (rx <= rxEnd) {
        val dx = rx - px
        val d2 = dx * dx + dy * dy
        if (d2 in (innerR * innerR)..(radius * radius)) {
          ringTot++
          if (isTranslucentDarkButtonPixel(pixels[ry * width + rx])) {
            ringDark++
          }
        }
        rx += rStep
      }
      ry += rStep
    }
    val darkRatio = if (ringTot > 0) ringDark.toFloat() / ringTot.toFloat() else 0f
    val found = whiteCount >= 8 && darkRatio >= 0.42f
    return PlayButtonDetection(
      found = found,
      centerX = if (found) px else band.tapX,
      centerY = if (found) py else band.tapY,
      whiteGlyphPixels = whiteCount,
      darkCircleRatio = darkRatio,
    )
  }

  /**
   * Scans the center column directly (`x ∈ [0.44w..0.56w]`) for Play button circles (`dark ring + white ▶`)
   * so cards with bright/white thumbnails (where light-background contrast fails) are STILL recognized!
   */
  fun detectPlayButtonsDirect(
    pixels: IntArray,
    width: Int,
    height: Int,
    existingBands: List<VisualThumbnailBand>,
  ): List<Pair<VisualThumbnailBand, PlayButtonDetection>> {
    if (width <= 0 || height <= 0 || pixels.size < width * height) return emptyList()
    val cx0 = (width * 0.44f).toInt().coerceIn(0, width - 1)
    val cx1 = (width * 0.56f).toInt().coerceIn(cx0, width - 1)
    val yMin = (height * 0.085f).toInt().coerceIn(0, height - 1)
    val yMax = (height * 0.840f).toInt().coerceIn(yMin, height - 1)
    val stepX = if (width >= 480) 2 else 1
    val stepY = if (height >= 960) 2 else 1
    val cols = ((cx1 - cx0) / stepX + 1).coerceAtLeast(1)
    val maxGlyphH = (height * 0.048f).toInt().coerceAtLeast(16)
    val minCardGap = (height * 0.14f).toInt()
    val approxHalfThumb = (height * 0.118f).toInt()
    val leftEdge = (width * 0.04f).toInt()
    val rightEdge = (width * 0.96f).toInt()

    val foundCentersY = existingBands.map { it.tapY }.toMutableList()
    val extra = mutableListOf<Pair<VisualThumbnailBand, PlayButtonDetection>>()

    fun isPlayGlyphRow(ry: Int): Boolean {
      var wc = 0
      var dc = 0
      var x = cx0
      while (x <= cx1) {
        val p = pixels[ry * width + x]
        if (isNeutralLightPixel(p)) wc++
        else if (isTranslucentDarkButtonPixel(p)) dc++
        x += stepX
      }
      return wc >= 2 && wc <= (cols * 0.55f).toInt() && dc >= (cols * 0.25f).toInt().coerceAtLeast(4)
    }

    var y = yMin
    while (y <= yMax) {
      if (isPlayGlyphRow(y)) {
        var yEnd = y
        while (yEnd <= yMax && (yEnd - y) <= maxGlyphH && isPlayGlyphRow(yEnd)) {
          yEnd += stepY
        }
        val span = yEnd - y
        if (span in 4..maxGlyphH) {
          val py = (y + yEnd) / 2
          val alreadyCovered = existingBands.any { py in it.top..it.bottom } ||
            foundCentersY.any { abs(it - py) < minCardGap }
          if (!alreadyCovered) {
            val top = (py - approxHalfThumb).coerceAtLeast((height * 0.06f).toInt())
            val bot = (py + approxHalfThumb).coerceAtMost((height * 0.855f).toInt())
            val synthBand = VisualThumbnailBand(leftEdge, top, rightEdge, bot)
            val play = detectPlayButtonInThumbnail(pixels, width, height, synthBand)
            if (play.found && abs(play.centerY - py) <= (height * 0.04f).toInt()) {
              foundCentersY.add(play.centerY)
              extra.add(synthBand to play)
            }
          }
        }
        y = yEnd + stepY * 2
      } else {
        y += stepY
      }
    }
    return extra
  }

  /**
   * Automatically detects & classifies the Video Detail Like pill without manual sliders.
   *
   * CRITICAL REAL-DEVICE FIX:
   * Creator avatars sit at x ∈ [0.045..0.118], y ∈ [0.465..0.500] and can be skin/orange-toned!
   * Scanning strictly in x ∈ [0.155w..0.440w] and locating the tightest contiguous orange
   * row cluster guarantees avatars NEVER corrupt the Like pill bbox or trigger false UNKNOWN!
   */
  fun detectVideoDetailPillAuto(
    pixels: IntArray,
    width: Int,
    height: Int,
    nodeBounds: RectTarget? = null,
    bandTopPx: Int? = null,
    bandBottomPx: Int? = null,
  ): VisualPillDetection {
    if (width <= 0 || height <= 0 || pixels.size < width * height) {
      return VisualPillDetection(LikeColorState.UNKNOWN, 0, 0, 0, 0)
    }

    // 1. UNCONDITIONAL left-column ORANGE pill scan FIRST (strictly x ∈ [0.165w..0.435w] -> skips avatar!)
    val fullScanTop = min(bandTopPx ?: (height * 0.42f).toInt(), (height * 0.42f).toInt()).coerceIn(0, height - 1)
    val fullScanBot = max(bandBottomPx ?: (height * 0.84f).toInt(), (height * 0.84f).toInt()).coerceIn(fullScanTop, height - 1)
    val oMinX = (width * 0.165f).toInt().coerceIn(0, width - 1)
    val oMaxX = (width * 0.435f).toInt().coerceIn(oMinX, width - 1)
    val oStep = if (width >= 320) 2 else 1
    val minRowHits = (((oMaxX - oMinX) / oStep) * 0.18f).toInt().coerceAtLeast(4)

    var bestRunStart = -1
    var bestRunEnd = -1
    var bestRunHeight = 0
    var curStart = -1
    var curEnd = -1

    var oy = fullScanTop
    while (oy <= fullScanBot) {
      var rowHits = 0
      var ox = oMinX
      while (ox <= oMaxX) {
        if (isVividAfreePillOrange(pixels[oy * width + ox]) || isAfreeOrange(pixels[oy * width + ox])) {
          rowHits++
        }
        ox += oStep
      }
      if (rowHits >= minRowHits) {
        if (curStart == -1) curStart = oy
        curEnd = oy
      } else if (curStart != -1) {
        val hRun = curEnd - curStart
        if (hRun > bestRunHeight) {
          bestRunHeight = hRun
          bestRunStart = curStart
          bestRunEnd = curEnd
        }
        curStart = -1
        curEnd = -1
      }
      oy += oStep
    }
    if (curStart != -1 && (curEnd - curStart) > bestRunHeight) {
      bestRunHeight = curEnd - curStart
      bestRunStart = curStart
      bestRunEnd = curEnd
    }

    if (bestRunStart != -1 && bestRunHeight >= (height * 0.016f).toInt() && bestRunHeight <= (height * 0.095f).toInt()) {
      var oLeft = oMaxX
      var oRight = oMinX
      var oHits = 0L
      var ry = bestRunStart
      while (ry <= bestRunEnd) {
        var rx = oMinX
        while (rx <= oMaxX) {
          if (isAfreeOrange(pixels[ry * width + rx])) {
            oHits++
            if (rx < oLeft) oLeft = rx
            if (rx > oRight) oRight = rx
          }
          rx += oStep
        }
        ry += oStep
      }
      if (oHits >= 16L && oRight - oLeft >= (width * 0.07f).toInt()) {
        val pillState = classifyVideoDetailPill(pixels, width, height, oLeft, bestRunStart, oRight, bestRunEnd)
        if (pillState == LikeColorState.ORANGE_LIKED) {
          return VisualPillDetection(LikeColorState.ORANGE_LIKED, oLeft, bestRunStart, oRight, bestRunEnd)
        }
      }
    }

    // 2. If Accessibility gave exact pill bounds inside the left-half Like column, classify it directly
    if (nodeBounds != null && nodeBounds.fromNode &&
      nodeBounds.left >= width * 0.14f && nodeBounds.right <= width * 0.48f &&
      (nodeBounds.right - nodeBounds.left) <= width * 0.30f
    ) {
      val st = classifyVideoDetailPill(
        pixels, width, height,
        nodeBounds.left, nodeBounds.top, nodeBounds.right, nodeBounds.bottom,
      )
      if (st != LikeColorState.UNKNOWN) {
        return VisualPillDetection(st, nodeBounds.left, nodeBounds.top, nodeBounds.right, nodeBounds.bottom)
      }
    }

    // 3. Margin-invariant 4-pill action row scan (works for ANY Like/Comment count width: 0, 3, 30, 1.2K!)
    // Title, views, avatar, "mentions J'aime" and "Ajouter un commentaire" all touch left/right margins;
    // ONLY the 4-pill row has empty white margins [0.03..0.155] and [0.835..0.97] AND clean white rows above/below.
    val yMin = (bandTopPx ?: (height * 0.43f).toInt()).coerceIn(0, height - 1)
    val yMax = max(bandBottomPx ?: (height * 0.83f).toInt(), (height * 0.78f).toInt()).coerceIn(yMin, height - 1)
    val halfW = (width * 0.076f).toInt().coerceAtLeast(16)
    val halfH = (height * 0.024f).toInt().coerceAtLeast(10)
    val rowStep = (height / 650).coerceAtLeast(1)
    val colStep = if (width >= 480) 2 else 1
    var bestBandCenterY = -1
    var bestPillScore = -1
    val bandStartScan = (yMin + (height * 0.008f).toInt()).coerceAtMost(yMax)
    val bandEndScan = (yMax - (height * 0.008f).toInt()).coerceAtLeast(bandStartScan)

    fun rowDarkCount(ry: Int, x0f: Float, x1f: Float): Int {
      var cnt = 0
      var x = (width * x0f).toInt().coerceIn(0, width - 1)
      val end = (width * x1f).toInt().coerceIn(x, width - 1)
      while (x <= end) {
        val p = pixels[ry * width + x]
        if (max(red(p), max(green(p), blue(p))) < 165) cnt++
        x += colStep
      }
      return cnt
    }

    val marginDelta = (height * 0.026f).toInt().coerceAtLeast(10)
    var cy = bandStartScan
    while (cy <= bandEndScan) {
      val leftMargin = rowDarkCount(cy, 0.03f, 0.155f)
      val rightMargin = rowDarkCount(cy, 0.835f, 0.97f)
      if (leftMargin <= 1 && rightMargin <= 1) {
        val pLike = rowDarkCount(cy, 0.185f, 0.365f)
        val pOthers = rowDarkCount(cy, 0.375f, 0.825f)
        if (pLike >= 2 && pOthers >= 4) {
          val aboveDark = rowDarkCount((cy - marginDelta).coerceAtLeast(0), 0.16f, 0.84f)
          val belowDark = rowDarkCount((cy + marginDelta).coerceAtMost(height - 1), 0.16f, 0.84f)
          if (aboveDark <= 2 && belowDark <= 2) {
            val score = pLike + pOthers
            if (score > bestPillScore) {
              bestPillScore = score
              bestBandCenterY = cy
            }
          }
        }
      }
      cy += rowStep
    }

    if (bestBandCenterY != -1) {
      var sumX = 0L
      var cnt = 0L
      val sy0 = (bestBandCenterY - halfH / 2).coerceAtLeast(0)
      val sy1 = (bestBandCenterY + halfH / 2).coerceAtMost(height - 1)
      val sx0 = (width * 0.185f).toInt()
      val sx1 = (width * 0.365f).toInt()
      for (ry in sy0..sy1) {
        for (rx in sx0..sx1) {
          val p = pixels[ry * width + rx]
          if (max(red(p), max(green(p), blue(p))) < 165) {
            sumX += rx
            cnt++
          }
        }
      }
      if (cnt >= 3) {
        val pillCx = (sumX / cnt).toInt().coerceIn((width * 0.22f).toInt(), (width * 0.33f).toInt())
        val pLeft = (pillCx - halfW).coerceAtLeast((width * 0.16f).toInt())
        val pRight = (pillCx + halfW).coerceAtMost((width * 0.40f).toInt())
        val pTop = (bestBandCenterY - halfH).coerceAtLeast(0)
        val pBot = (bestBandCenterY + halfH).coerceAtMost(height - 1)
        val st = classifyVideoDetailPill(pixels, width, height, pLeft, pTop, pRight, pBot)
        return VisualPillDetection(st, pLeft, pTop, pRight, pBot)
      }
    }

    return VisualPillDetection(LikeColorState.UNKNOWN, 0, 0, 0, 0)
  }

  /**
   * Automatically detects the top-right '×' close button on Video Detail header.
   */
  fun detectVideoDetailCloseAuto(
    pixels: IntArray,
    width: Int,
    height: Int,
  ): Pair<Int, Int>? {
    if (width <= 0 || height <= 0 || pixels.size < width * height) return null
    val x0 = (width * 0.85f).toInt().coerceIn(0, width - 1)
    val x1 = (width * 0.98f).toInt().coerceIn(x0, width - 1)
    val y0 = (height * 0.045f).toInt().coerceIn(0, height - 1)
    val y1 = (height * 0.135f).toInt().coerceIn(y0, height - 1)

    var sumX = 0L
    var sumY = 0L
    var darkCount = 0L
    var lightBgCount = 0L

    for (y in y0..y1 step 2) {
      for (x in x0..x1 step 2) {
        val p = pixels[y * width + x]
        val mx = max(red(p), max(green(p), blue(p)))
        if (mx < 105) {
          darkCount++
          sumX += x
          sumY += y
        } else if (isLightCardBackground(p)) {
          lightBgCount++
        }
      }
    }
    if (darkCount >= 4 && lightBgCount >= 20) {
      return (sumX / darkCount).toInt() to (sumY / darkCount).toInt()
    }
    return null
  }

  fun classifyVideoDetailPill(
    pixels: IntArray,
    width: Int,
    height: Int,
    left: Int,
    top: Int,
    right: Int,
    bottom: Int,
  ): LikeColorState {
    if (width <= 0 || height <= 0 || pixels.size < width * height) return LikeColorState.UNKNOWN
    val padX = ((right - left) * 0.10f).toInt().coerceAtLeast(2)
    val padY = ((bottom - top) * 0.12f).toInt().coerceAtLeast(2)
    val x0 = (left + padX).coerceIn(0, width - 1)
    val x1 = (right - padX).coerceIn(x0, width - 1)
    val y0 = (top + padY).coerceIn(0, height - 1)
    val y1 = (bottom - padY).coerceIn(y0, height - 1)
    if (x1 - x0 < 10 || y1 - y0 < 8) return LikeColorState.UNKNOWN

    val midX = (x0 + x1) / 2
    val midY = (y0 + y1) / 2
    // Dense 1px sampling inside small pill bounds so thin 2px heart outlines are NEVER skipped!
    val stepX = if (x1 - x0 > 180) 2 else 1
    val stepY = if (y1 - y0 > 90) 2 else 1

    var total = 0
    var orange = 0
    var lightNeutral = 0
    var darkGlyph = 0
    val qt = IntArray(4)
    val qo = IntArray(4)

    var y = y0
    while (y <= y1) {
      var x = x0
      while (x <= x1) {
        val p = pixels[y * width + x]
        val q = (if (y >= midY) 2 else 0) + (if (x >= midX) 1 else 0)
        total++
        qt[q]++
        if (isAfreeOrange(p)) {
          orange++
          qo[q]++
        } else if (isNeutralLightPixel(p)) {
          lightNeutral++
        } else if (max(red(p), max(green(p), blue(p))) < 165) {
          darkGlyph++
        }
        x += stepX
      }
      y += stepY
    }

    if (total < 12) return LikeColorState.UNKNOWN
    val orangeRatio = orange.toFloat() / total.toFloat()
    val lightRatio = lightNeutral.toFloat() / total.toFloat()
    var qOrange = 0
    for (q in 0..3) {
      if (qt[q] > 0 && qo[q].toFloat() / qt[q].toFloat() >= 0.20f) qOrange++
    }

    if (orangeRatio >= 0.26f && qOrange >= 3) {
      return LikeColorState.ORANGE_LIKED
    }
    if (orangeRatio >= 0.06f) {
      return LikeColorState.UNKNOWN
    }
    if (lightRatio >= 0.38f && darkGlyph >= 1) {
      return LikeColorState.NOT_LIKED
    }
    return LikeColorState.UNKNOWN
  }

  /**
   * Computes a color-aware RGB bucket hash (8x4 grid * 3 channels = 96 chars)
   * so distinct dark/colored video thumbnails never collide falsely as "already visited".
   */
  fun computeRegionHash(
    pixels: IntArray,
    width: Int,
    height: Int,
    left: Int,
    top: Int,
    right: Int,
    bottom: Int,
  ): String {
    if (width <= 0 || height <= 0 || pixels.size < width * height) return "0"
    val x0 = left.coerceIn(0, width - 1)
    val x1 = right.coerceIn(x0, width - 1)
    val y0 = top.coerceIn(0, height - 1)
    val y1 = bottom.coerceIn(y0, height - 1)
    if (x1 - x0 < 8 || y1 - y0 < 8) return "0"
    val cols = 8
    val rows = 4
    val sb = StringBuilder(cols * rows * 3)
    for (r in 0 until rows) {
      val py = y0 + ((y1 - y0) * (r + 0.5f) / rows).toInt().coerceIn(0, y1 - y0)
      for (c in 0 until cols) {
        val px = x0 + ((x1 - x0) * (c + 0.5f) / cols).toInt().coerceIn(0, x1 - x0)
        val p = pixels[py * width + px]
        sb.append((red(p) / 32).coerceIn(0, 7))
        sb.append((green(p) / 32).coerceIn(0, 7))
        sb.append((blue(p) / 32).coerceIn(0, 7))
      }
    }
    return sb.toString()
  }

  fun isDifferentHash(a: String, b: String, strictMatch: Boolean = false): Boolean {
    if (a.isBlank() || b.isBlank() || a.length != b.length) return a != b
    var diffs = 0
    for (i in a.indices) {
      if (abs(a[i] - b[i]) >= 1) diffs++
    }
    val threshold = if (strictMatch) (a.length / 16).coerceAtLeast(3) else (a.length / 7).coerceAtLeast(5)
    return diffs >= threshold
  }
}
