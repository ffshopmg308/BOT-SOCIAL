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

/**
 * Pure-Kotlin pixel detector calibrated specifically for AFree's exact UI colors:
 * - Shorts LIKED: bright solid orange circle (#FF7A00–#FF9800) with white heart inside
 * - Shorts UNLIKED: dark translucent circle with white outlined heart
 * - Video Detail LIKED: bright solid orange pill with white heart + count
 * - Video Detail UNLIKED: light neutral grey/white pill (#F0F2F5–#FFFFFF) with dark outlined heart
 *
 * STRICT ZERO-UNLIKE RULE:
 * Whenever color classification is ambiguous (UNKNOWN), the bot MUST NEVER tap Like.
 */
object AFreePixelDetector {

  private fun red(argb: Int): Int = (argb ushr 16) and 0xFF
  private fun green(argb: Int): Int = (argb ushr 8) and 0xFF
  private fun blue(argb: Int): Int = argb and 0xFF

  fun isAfreeOrange(argb: Int): Boolean {
    val r = red(argb)
    val g = green(argb)
    val b = blue(argb)
    // Fast RGB guard calibrated against AFree screenshots (#FD6801 .. #FF9A1F)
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

  fun isNeutralDarkPixel(argb: Int): Boolean {
    val r = red(argb)
    val g = green(argb)
    val b = blue(argb)
    val maxC = max(r, max(g, b))
    val minC = min(r, min(g, b))
    return maxC <= 115 && (maxC - minC) <= 32
  }

  /**
   * Classifies a circular Shorts heart button region around (centerX, centerY).
   * Requires at least 3/4 quadrants to contain strong AFree orange to report ORANGE_LIKED
   * so random orange clothing/backgrounds never trigger false positives.
   */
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

    // Solid orange disc across 3-4 quadrants -> definitely LIKED!
    if (orangeRatio >= 0.24f && quadrantsOrange >= 3) {
      return LikeColorState.ORANGE_LIKED
    }
    // Any notable orange (>10%) without full solidity is ambiguous -> DO NOT TAP!
    if (orangeRatio >= 0.08f) {
      return LikeColorState.UNKNOWN
    }

    // Unliked Shorts heart: white outlined heart sitting on dark/neutral video circle (even on black loading frame!)
    val whiteRatio = brightWhite.toFloat() / total.toFloat()
    val darkRatio = darkNeutral.toFloat() / total.toFloat()
    val hasVisibleHeartOutline = whiteRatio >= 0.025f && (darkRatio >= 0.25f || nonUniformCount >= 4)
    if (orangeRatio < 0.04f && (nodeFound || hasVisibleHeartOutline)) {
      return LikeColorState.NOT_LIKED
    }
    return LikeColorState.UNKNOWN
  }

  /**
   * Scans the entire right-side Shorts action strip for a solid bright-orange heart circle.
   * Extra zero-unlike safety net in case the heart shifts vertically slightly on unusual screen sizes!
   */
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
    val minY = (height * 0.34f).toInt().coerceIn(0, height - 1)
    val maxY = (height * 0.64f).toInt().coerceIn(minY, height - 1)
    val radius = (width * 0.052f).toInt().coerceIn(14, 70)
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
   * Classifies AFree Video Detail Like pill button:
   * - ORANGE_LIKED: solid bright orange rounded pill across >= 3/4 quadrants
   * - NOT_LIKED: light neutral white/grey pill (#F0F2F5..#FFFFFF) with zero orange
   * - UNKNOWN: loading, black player overlay, or ambiguous color -> NEVER TAP!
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
    if (lightRatio >= 0.42f) {
      return LikeColorState.NOT_LIKED
    }
    return LikeColorState.UNKNOWN
  }

  /**
   * Detects which AFree bottom tab is underlined in orange:
   * SHORTS (left third), VIDEOS (middle third), or null if bottom tab bar isn't visible (e.g. Video Detail).
   */
  fun detectActiveTabFromOrangeUnderline(
    pixels: IntArray,
    width: Int,
    height: Int,
  ): AFreeMode? {
    if (width <= 0 || height <= 0 || pixels.size < width * height) return null
    val y0 = (height * 0.885f).toInt().coerceIn(0, height - 1)
    val y1 = (height * 0.922f).toInt().coerceIn(y0, height - 1)
    val stepX = (width / 120).coerceAtLeast(1)
    val counts = IntArray(3)
    var y = y0
    while (y <= y1) {
      var x = 0
      while (x < width) {
        if (isAfreeOrange(pixels[y * width + x])) {
          val third = (x * 3 / width).coerceIn(0, 2)
          counts[third]++
        }
        x += stepX
      }
      y += 2
    }
    val bestIdx = counts.indices.maxByOrNull { counts[it] } ?: return null
    val bestCount = counts[bestIdx]
    val otherSum = counts.sum() - bestCount
    if (bestCount < 8 || bestCount < otherSum * 2) return null
    return when (bestIdx) {
      0 -> AFreeMode.SHORTS
      1 -> AFreeMode.VIDEOS
      else -> null
    }
  }

  /**
   * Fast 8x4 grayscale thumbnail signature hash to distinguish two different videos
   * posted by the same author (both titled "Vidéo sans titre").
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

  /**
   * Returns true if two thumbnail hashes differ enough to represent different videos/frames.
   */
  fun isDifferentHash(a: String, b: String): Boolean {
    if (a.isBlank() || b.isBlank() || a.length != b.length) return a != b
    var diffs = 0
    for (i in a.indices) {
      if (abs(a[i] - b[i]) >= 1) diffs++
    }
    return diffs >= 5
  }
}
