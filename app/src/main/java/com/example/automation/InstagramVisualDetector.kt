package com.example.automation

import android.graphics.Bitmap
import kotlin.math.max
import kotlin.math.min

enum class VisualButtonState {
  BLUE_FOLLOW,
  NEUTRAL_FOLLOWING,
  RED_HEART_LIKED,
  NEUTRAL_HEART_UNLIKED,
  UNKNOWN,
}

data class VisualRect(
  val left: Float,
  val top: Float,
  val width: Float,
  val height: Float,
  val dpr: Float = 1f,
  val viewportWidth: Float = 1f,
  val viewportHeight: Float = 1f,
)

data class VisualAnalysisResult(
  val state: VisualButtonState,
  val blueRatio: Float = 0f,
  val neutralRatio: Float = 0f,
  val redRatio: Float = 0f,
  val summary: String = "",
)

/**
 * Pure-Kotlin color + bitmap pixel analyzer for Instagram Follow buttons and Like hearts.
 *
 * Works in TWO layers:
 * 1) Hardware-rendered WebView Bitmap crop analysis (`classifyBitmap` / `classifyRgbPixels`)
 *    verifying real screen pixels (blue Follow vs grey/neutral Following, red/pink heart vs outline).
 * 2) CSS computed background color parsing (`classifyCssColor`) as a fast secondary signal.
 */
object InstagramVisualDetector {

  fun classifyBitmap(bitmap: Bitmap, actionType: IgActionType): VisualAnalysisResult {
    val w = bitmap.width
    val h = bitmap.height
    if (w <= 0 || h <= 0) {
      return VisualAnalysisResult(VisualButtonState.UNKNOWN, summary = "Bitmap vide")
    }
    val pixels = IntArray(w * h)
    bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
    return classifyRgbPixels(pixels, w, h, actionType)
  }

  /**
   * Pure-JVM pixel classifier (ARGB ints).
   * - FOLLOW: detects Instagram blue (#0095F6, #1877F2, #3897F0, #4A5DF9, #0064E0) vs
   *   neutral grey/light/dark Following button (#EFEFEF, #DBDBDB, #262626, #363636).
   * - LIKE: detects Instagram red/pink heart (#FF3040, #ED4956, #FF2D55) vs neutral outline.
   */
  fun classifyRgbPixels(
    pixels: IntArray,
    width: Int,
    height: Int,
    actionType: IgActionType,
  ): VisualAnalysisResult {
    if (pixels.isEmpty() || width <= 0 || height <= 0) {
      return VisualAnalysisResult(VisualButtonState.UNKNOWN, summary = "Aucun pixel")
    }

    // Sample interior region (skip outer 10% border to avoid page background noise)
    val xStart = (width * 0.1f).toInt().coerceIn(0, width - 1)
    val xEnd = (width * 0.9f).toInt().coerceIn(xStart + 1, width)
    val yStart = (height * 0.12f).toInt().coerceIn(0, height - 1)
    val yEnd = (height * 0.88f).toInt().coerceIn(yStart + 1, height)

    var total = 0
    var blueCount = 0
    var neutralCount = 0
    var redCount = 0

    for (y in yStart until yEnd) {
      val row = y * width
      for (x in xStart until xEnd) {
        val c = pixels[row + x]
        val r = (c shr 16) and 0xFF
        val g = (c shr 8) and 0xFF
        val b = c and 0xFF
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val chroma = maxC - minC

        total++
        if (isInstagramBlue(r, g, b, chroma)) {
          blueCount++
        } else if (isInstagramRedHeart(r, g, b, chroma)) {
          redCount++
        } else if (chroma <= 26) {
          neutralCount++
        }
      }
    }

    if (total == 0) {
      return VisualAnalysisResult(VisualButtonState.UNKNOWN, summary = "Zone vide")
    }

    val blueRatio = blueCount.toFloat() / total.toFloat()
    val neutralRatio = neutralCount.toFloat() / total.toFloat()
    val redRatio = redCount.toFloat() / total.toFloat()

    return when (actionType) {
      IgActionType.LIKE -> {
        when {
          redRatio >= 0.04f -> VisualAnalysisResult(
            state = VisualButtonState.RED_HEART_LIKED,
            blueRatio = blueRatio,
            neutralRatio = neutralRatio,
            redRatio = redRatio,
            summary = "Cœur rouge (${(redRatio * 100).toInt()}%)",
          )
          else -> VisualAnalysisResult(
            state = VisualButtonState.NEUTRAL_HEART_UNLIKED,
            blueRatio = blueRatio,
            neutralRatio = neutralRatio,
            redRatio = redRatio,
            summary = "Cœur neutre/vide (rouge ${(redRatio * 100).toInt()}%)",
          )
        }
      }
      else -> {
        when {
          blueRatio >= 0.22f -> VisualAnalysisResult(
            state = VisualButtonState.BLUE_FOLLOW,
            blueRatio = blueRatio,
            neutralRatio = neutralRatio,
            redRatio = redRatio,
            summary = "Bouton BLEU (${(blueRatio * 100).toInt()}%)",
          )
          neutralRatio >= 0.65f && blueRatio < 0.08f -> VisualAnalysisResult(
            state = VisualButtonState.NEUTRAL_FOLLOWING,
            blueRatio = blueRatio,
            neutralRatio = neutralRatio,
            redRatio = redRatio,
            summary = "Bouton GRIS/NEUTRE (${(neutralRatio * 100).toInt()}%)",
          )
          else -> VisualAnalysisResult(
            state = VisualButtonState.UNKNOWN,
            blueRatio = blueRatio,
            neutralRatio = neutralRatio,
            redRatio = redRatio,
            summary = "Indéterminé (bleu ${(blueRatio * 100).toInt()}%, gris ${(neutralRatio * 100).toInt()}%)",
          )
        }
      }
    }
  }

  /**
   * Parses a CSS `rgb(r, g, b)` or `rgba(r, g, b, a)` background string into a VisualButtonState.
   */
  fun classifyCssColor(cssColor: String?): VisualButtonState {
    if (cssColor.isNullOrBlank()) return VisualButtonState.UNKNOWN
    val match = Regex("rgba?\\(\\s*(\\d+)\\s*,\\s*(\\d+)\\s*,\\s*(\\d+)(?:\\s*,\\s*([0-9.]+))?", RegexOption.IGNORE_CASE)
      .find(cssColor) ?: return VisualButtonState.UNKNOWN
    val r = match.groupValues[1].toIntOrNull() ?: return VisualButtonState.UNKNOWN
    val g = match.groupValues[2].toIntOrNull() ?: return VisualButtonState.UNKNOWN
    val b = match.groupValues[3].toIntOrNull() ?: return VisualButtonState.UNKNOWN
    val a = match.groupValues.getOrNull(4)?.takeIf { it.isNotBlank() }?.toFloatOrNull() ?: 1f
    if (a < 0.2f) return VisualButtonState.UNKNOWN
    val chroma = max(r, max(g, b)) - min(r, min(g, b))
    return when {
      isInstagramBlue(r, g, b, chroma) -> VisualButtonState.BLUE_FOLLOW
      isInstagramRedHeart(r, g, b, chroma) -> VisualButtonState.RED_HEART_LIKED
      chroma <= 26 -> VisualButtonState.NEUTRAL_FOLLOWING
      else -> VisualButtonState.UNKNOWN
    }
  }

  private fun isInstagramBlue(r: Int, g: Int, b: Int, chroma: Int): Boolean {
    // Classic IG blue (#0095F6, #3897F0), Meta blue (#1877F2), newer IG indigo-blue (#4A5DF9, #0064E0)
    return b >= 165 && chroma >= 55 && b > r + 45 && b >= g + 15
  }

  private fun isInstagramRedHeart(r: Int, g: Int, b: Int, chroma: Int): Boolean {
    // IG liked heart red/pink (#FF3040, #ED4956, #FF2D55)
    return r >= 180 && chroma >= 65 && r > g + 70 && r > b + 45
  }
}
