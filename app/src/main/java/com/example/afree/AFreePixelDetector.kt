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
 * Pure-Kotlin automatic computer-vision detector for AFree:
 * - Never relies on manual calibration sliders.
 * - Detects active tab underline bar strictly above the bottom '+' button.
 * - Detects Shorts heart circle automatically across the right action column.
 * - Detects every visible Vidéos thumbnail band (separated by light footers) so cards are tapped
 *   dead-center on the video thumbnail (never descriptions!) top-to-bottom.
 * - Detects Video Detail Like pill & close (×) button automatically.
 *
 * STRICT ZERO-UNLIKE RULE:
 * Whenever color state is ORANGE_LIKED or UNKNOWN, the bot MUST NEVER tap Like.
 */
object AFreePixelDetector {

  private fun red(argb: Int): Int = (argb ushr 16) and 0xFF
  private fun green(argb: Int): Int = (argb ushr 8) and 0xFF
  private fun blue(argb: Int): Int = argb and 0xFF

  fun isAfreeOrange(argb: Int): Boolean {
    val r = red(argb)
    val g = green(argb)
    val b = blue(argb)
    // Calibrated against real AFree screenshots (#FD6801 .. #FF9A1F)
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

  /**
   * Detects which AFree bottom sub-tab has the horizontal orange underline bar:
   * SHORTS (left 1/3), VIDEOS (middle 1/3), CHAINES (right 1/3), or null if absent.
   *
   * Scans strictly in y ∈ [0.830h .. 0.904h] (above the bottom '+' icon at y ≈ 0.915h+)
   * AND requires wide horizontal bar coverage on the same row so round icons never false-trigger!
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
      // Underline bar covers >= 35% of that single third on the row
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

    // 3. Automatic visual cluster search: find top-most dark circle + white heart outline in right stack!
    val minX = (width * 0.84f).toInt().coerceIn(0, width - 1)
    val maxX = (width * 0.98f).toInt().coerceIn(minX, width - 1)
    val minY = (height * 0.30f).toInt().coerceIn(0, height - 1)
    val maxY = (height * 0.57f).toInt().coerceIn(minY, height - 1)
    val minClusterRows = (height * 0.007f).toInt().coerceAtLeast(4)
    val minDarkRatio = 0.34f

    var curStart = -1
    var curEnd = -1
    var curSumX = 0L
    var curCntX = 0L

    fun evaluateCluster(y0: Int, y1: Int, cx: Int): ShortsHeartDetection? {
      if (y1 - y0 + 1 < minClusterRows) return null
      val cy = (y0 + y1) / 2
      // Verify dark circle around the white glyph (rejects random white clouds/sky!)
      var tot = 0
      var dark = 0
      var orange = 0
      var y = (cy - radiusPx).coerceAtLeast(0)
      val yEnd = (cy + radiusPx).coerceAtMost(height - 1)
      val step = (radiusPx / 9).coerceAtLeast(1)
      while (y <= yEnd) {
        val dy = y - cy
        var x = (cx - radiusPx).coerceAtLeast(0)
        val xEnd = (cx + radiusPx).coerceAtMost(width - 1)
        while (x <= xEnd) {
          val dx = x - cx
          if (dx * dx + dy * dy <= radiusPx * radiusPx) {
            val p = pixels[y * width + x]
            tot++
            if (isAfreeOrange(p)) orange++
            else if (isNeutralDarkPixel(p)) dark++
          }
          x += step
        }
        y += step
      }
      if (tot < 12) return null
      val darkRatio = dark.toFloat() / tot.toFloat()
      val orangeRatio = orange.toFloat() / tot.toFloat()
      if (orangeRatio >= 0.05f || darkRatio < minDarkRatio) return null
      val classified = classifyShortsHeart(pixels, width, height, cx, cy, radiusPx, nodeFound = false)
      return if (classified == LikeColorState.NOT_LIKED) {
        ShortsHeartDetection(LikeColorState.NOT_LIKED, cx, cy, fromAutoVision = true)
      } else {
        null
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
        x++
      }
      if (whiteCols >= 2) {
        if (curStart == -1) {
          curStart = y
          curSumX = sumX
          curCntX = whiteCols.toLong()
        } else {
          curSumX += sumX
          curCntX += whiteCols.toLong()
        }
        curEnd = y
      } else if (curStart != -1) {
        val avgX = (curSumX / curCntX.coerceAtLeast(1L)).toInt()
        evaluateCluster(curStart, curEnd, avgX)?.let { return it }
        curStart = -1
        curEnd = -1
        curSumX = 0L
        curCntX = 0L
      }
      y++
    }
    if (curStart != -1) {
      val avgX = (curSumX / curCntX.coerceAtLeast(1L)).toInt()
      evaluateCluster(curStart, curEnd, avgX)?.let { return it }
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
    var darkNeutral = 0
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
          } else if (isNeutralDarkPixel(p)) {
            darkNeutral++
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
    val darkRatio = darkNeutral.toFloat() / total.toFloat()
    val hasVisibleHeartOutline = whiteRatio >= 0.022f && (darkRatio >= 0.25f || nonUniformCount >= 4)
    if (orangeRatio < 0.04f && (nodeFound || hasVisibleHeartOutline)) {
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
   * Each thumbnail is guaranteed to be a non-background media rectangle (>= 10.5% screen height)
   * separated by the light card title/description footer — so taps ALWAYS hit the video itself, NEVER descriptions!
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

    // Bridge brief 1-2 row bright highlights inside a thumbnail without merging card footers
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
   * Automatically detects & classifies the Video Detail Like pill without manual sliders:
   * 1. Scans for an orange pill anywhere in the action band (x ∈ [0.12w..0.46w], y ∈ [bandTop..bandBottom]).
   * 2. Otherwise finds the isolated pill row (dark icons on neutral light pill bounded by blank space)
   *    and returns its leftmost pill (Like pill).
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

    // 1. If Accessibility gave exact pill bounds, verify it directly first
    if (nodeBounds != null && nodeBounds.fromNode) {
      val st = classifyVideoDetailPill(
        pixels, width, height,
        nodeBounds.left, nodeBounds.top, nodeBounds.right, nodeBounds.bottom,
      )
      if (st != LikeColorState.UNKNOWN) {
        return VisualPillDetection(st, nodeBounds.left, nodeBounds.top, nodeBounds.right, nodeBounds.bottom)
      }
    }

    val yMin = (bandTopPx ?: (height * 0.45f).toInt()).coerceIn(0, height - 1)
    val yMax = (bandBottomPx ?: (height * 0.72f).toInt()).coerceIn(yMin, height - 1)

    // 2. Scan for solid ORANGE Like pill in the left half of the action row (strict zero-unlike!)
    val oMinX = (width * 0.12f).toInt()
    val oMaxX = (width * 0.46f).toInt()
    var oSumX = 0L
    var oSumY = 0L
    var oCount = 0L
    var oLeft = width
    var oRight = 0
    var oTop = height
    var oBot = 0
    var y = yMin
    while (y <= yMax) {
      var x = oMinX
      while (x <= oMaxX) {
        if (isAfreeOrange(pixels[y * width + x])) {
          oCount++
          oSumX += x
          oSumY += y
          if (x < oLeft) oLeft = x
          if (x > oRight) oRight = x
          if (y < oTop) oTop = y
          if (y > oBot) oBot = y
        }
        x += 2
      }
      y += 2
    }
    if (oCount >= 24 && oRight - oLeft >= (width * 0.06f).toInt() && oBot - oTop >= (height * 0.015f).toInt()) {
      val pillState = classifyVideoDetailPill(pixels, width, height, oLeft, oTop, oRight, oBot)
      if (pillState == LikeColorState.ORANGE_LIKED) {
        return VisualPillDetection(LikeColorState.ORANGE_LIKED, oLeft, oTop, oRight, oBot)
      }
    }

    // 3. Scan for isolated dark-icon pill row on light sheet (#F5F7FB / #FFFFFF)
    //    Look for narrow horizontal icon clusters with blank rows above and below, then pick the leftmost pill!
    val halfW = (width * 0.070f).toInt().coerceAtLeast(16)
    val halfH = (height * 0.025f).toInt().coerceAtLeast(10)
    val rowStep = (height / 580).coerceAtLeast(1)
    var bestBandCenterY = -1
    var bestGapScore = -1
    val bandStartScan = (yMin + (height * 0.02f).toInt()).coerceAtMost(yMax)
    val bandEndScan = (yMax - (height * 0.02f).toInt()).coerceAtLeast(bandStartScan)

    fun rowDarkCount(ry: Int, x0: Int, x1: Int): Int {
      var cnt = 0
      var x = x0.coerceIn(0, width - 1)
      val end = x1.coerceIn(x, width - 1)
      while (x <= end) {
        val p = pixels[ry * width + x]
        if (max(red(p), max(green(p), blue(p))) < 165) cnt++
        x += 3
      }
      return cnt
    }

    var cy = bandStartScan
    while (cy <= bandEndScan) {
      val iconDark = rowDarkCount(cy, (width * 0.20f).toInt(), (width * 0.78f).toInt())
      if (iconDark in 3..26) {
        val marginDelta = (height * 0.028f).toInt().coerceAtLeast(8)
        val aboveDark = rowDarkCount((cy - marginDelta).coerceAtLeast(0), (width * 0.16f).toInt(), (width * 0.84f).toInt())
        val belowDark = rowDarkCount((cy + marginDelta).coerceAtMost(height - 1), (width * 0.16f).toInt(), (width * 0.84f).toInt())
        if (aboveDark <= 1 && belowDark <= 1) {
          // Verify multiple pill icons horizontally (Like + Comment/Share) rather than single text line
          val leftDark = rowDarkCount(cy, (width * 0.20f).toInt(), (width * 0.36f).toInt())
          val midDark = rowDarkCount(cy, (width * 0.38f).toInt(), (width * 0.56f).toInt())
          val rightDark = rowDarkCount(cy, (width * 0.56f).toInt(), (width * 0.78f).toInt())
          if (leftDark >= 1 && (midDark >= 1 || rightDark >= 1)) {
            val score = iconDark + (if (midDark >= 1) 10 else 0) + (if (rightDark >= 1) 10 else 0)
            if (score > bestGapScore) {
              bestGapScore = score
              bestBandCenterY = cy
            }
          }
        }
      }
      cy += rowStep
    }

    if (bestBandCenterY != -1) {
      // Find leftmost dark icon cluster inside [0.18w..0.38w] on bestBandCenterY ± halfH
      var sumX = 0L
      var cnt = 0L
      val sy0 = (bestBandCenterY - halfH / 2).coerceAtLeast(0)
      val sy1 = (bestBandCenterY + halfH / 2).coerceAtMost(height - 1)
      val sx0 = (width * 0.18f).toInt()
      val sx1 = (width * 0.38f).toInt()
      for (ry in sy0..sy1) {
        for (rx in sx0..sx1 step 2) {
          val p = pixels[ry * width + rx]
          if (max(red(p), max(green(p), blue(p))) < 165) {
            sumX += rx
            cnt++
          }
        }
      }
      if (cnt >= 3) {
        val pillCx = (sumX / cnt).toInt()
        val pLeft = (pillCx - halfW).coerceAtLeast(0)
        val pRight = (pillCx + halfW).coerceAtMost(width - 1)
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

  /**
   * Classifies Video Detail Like pill region:
   * - ORANGE_LIKED: bright solid orange across >= 3/4 quadrants
   * - NOT_LIKED: neutral light pill containing dark heart/count pixels and zero orange
   * - UNKNOWN: loading, player overlay, or ambiguous color -> NEVER TAP!
   */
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
    val stepX = ((x1 - x0) / 16).coerceAtLeast(1)
    val stepY = ((y1 - y0) / 10).coerceAtLeast(1)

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
    if (lightRatio >= 0.42f && darkGlyph >= 1) {
      return LikeColorState.NOT_LIKED
    }
    return LikeColorState.UNKNOWN
  }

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
    val sb = StringBuilder(cols * rows)
    for (r in 0 until rows) {
      val py = y0 + ((y1 - y0) * (r + 0.5f) / rows).toInt().coerceIn(0, y1 - y0)
      for (c in 0 until cols) {
        val px = x0 + ((x1 - x0) * (c + 0.5f) / cols).toInt().coerceIn(0, x1 - x0)
        val p = pixels[py * width + px]
        val lum = (red(p) * 3 + green(p) * 4 + blue(p)) / 8
        val bucket = (lum / 32).coerceIn(0, 7)
        sb.append(bucket)
      }
    }
    return sb.toString()
  }

  fun isDifferentHash(a: String, b: String): Boolean {
    if (a.isBlank() || b.isBlank() || a.length != b.length) return a != b
    var diffs = 0
    for (i in a.indices) {
      if (abs(a[i] - b[i]) >= 1) diffs++
    }
    return diffs >= 5
  }
}
