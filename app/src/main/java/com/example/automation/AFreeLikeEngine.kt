package com.example.automation

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin

enum class HeartColorStatus(val label: String) {
  LIKED_ORANGE("Orange (déjà liké)"),
  UNLIKED_DARK("Non liké"),
  UNKNOWN("Indéterminé"),
}

data class HeartColorAnalysis(
  val status: HeartColorStatus,
  val orangeRatio: Float,
  val whiteRatio: Float,
  val darkRatio: Float,
  val sampleCount: Int,
  val centerX: Int,
  val centerY: Int,
)

data class AFreeTimings(
  val postScrollSettleMs: Long,
  val postLikeVerifyDelayMs: Long,
  val swipeDurationMs: Long,
  val pollIntervalMs: Long,
  val retryLikeDelayMs: Long,
  val humanJitterMaxMs: Long,
)

data class DetectedPoint(
  val x: Int,
  val y: Int,
  val fromAccessibilityNode: Boolean = false,
)

object AFreeLikeEngine {
  // Default coordinates calibrated from AFree Shorts screenshots (1080x2400)
  const val DEFAULT_LIKE_X_RATIO = 0.908f
  const val DEFAULT_LIKE_Y_RATIO = 0.495f
  const val REFRESH_X_RATIO = 0.905f
  const val REFRESH_Y_RATIO = 0.088f
  const val SWIPE_START_Y_RATIO = 0.74f
  const val SWIPE_END_Y_RATIO = 0.24f
  const val SWIPE_X_RATIO = 0.50f

  // HSV thresholds tuned specifically for AFree's solid orange liked button (#FF7A00 range)
  const val ORANGE_HUE_MIN = 14f
  const val ORANGE_HUE_MAX = 44f
  const val ORANGE_MIN_SAT = 0.54f
  const val ORANGE_MIN_VAL = 0.60f
  const val LIKED_ORANGE_RATIO_THRESHOLD = 0.48f
  const val LIKED_INNER_WHITE_RATIO_THRESHOLD = 0.16f

  fun computeTimings(
    profile: PerformanceProfile,
    humanModeEnabled: Boolean,
  ): AFreeTimings {
    val p = profile.powerPercent.coerceIn(PerformanceEngine.MIN_POWER_PERCENT, PerformanceEngine.MAX_POWER_PERCENT)
    val t = ((p - PerformanceEngine.MIN_POWER_PERCENT).toFloat() /
      (PerformanceEngine.MAX_POWER_PERCENT - PerformanceEngine.MIN_POWER_PERCENT).toFloat()).coerceIn(0f, 1f)
    val boost = if (profile.fastDetectionBoost) 0.80f else 1.0f

    // Roughly x2 faster overall compared to v0.0.1-beta01, scaling up to 200% Ultra x2
    val settle = (lerp(720L, 140L, t) * boost).roundToLong().coerceAtLeast(110L)
    val verify = (lerp(420L, 105L, t) * boost).roundToLong().coerceAtLeast(85L)
    val swipe = (lerp(280L, 105L, t) * boost).roundToLong().coerceAtLeast(90L)
    val poll = (lerp(260L, 60L, t) * boost).roundToLong().coerceAtLeast(45L)
    val retry = (lerp(320L, 95L, t) * boost).roundToLong().coerceAtLeast(80L)
    val jitter = if (humanModeEnabled) lerp(110L, 15L, t) else 0L

    return AFreeTimings(
      postScrollSettleMs = settle,
      postLikeVerifyDelayMs = verify,
      swipeDurationMs = swipe,
      pollIntervalMs = poll,
      retryLikeDelayMs = retry,
      humanJitterMaxMs = jitter,
    )
  }

  private fun lerp(start: Long, end: Long, fraction: Float): Long {
    val f = fraction.coerceIn(0f, 1f)
    return (start + (end - start) * f).roundToLong()
  }

  private fun red(argb: Int): Int = (argb ushr 16) and 0xFF
  private fun green(argb: Int): Int = (argb ushr 8) and 0xFF
  private fun blue(argb: Int): Int = argb and 0xFF

  fun isOrangePixel(argb: Int): Boolean {
    val r = red(argb)
    val g = green(argb)
    val b = blue(argb)
    // Fast rejection for dark or neutral pixels
    if (r < 145 || r <= b + 45 || r <= g + 15) return false

    val rf = r / 255f
    val gf = g / 255f
    val bf = b / 255f
    val cMax = max(rf, max(gf, bf))
    val cMin = min(rf, min(gf, bf))
    val delta = cMax - cMin
    if (cMax < ORANGE_MIN_VAL || delta <= 0.001f) return false
    val sat = delta / cMax
    if (sat < ORANGE_MIN_SAT) return false

    val hue =
      when (cMax) {
        rf -> 60f * (((gf - bf) / delta) % 6f)
        gf -> 60f * (((bf - rf) / delta) + 2f)
        else -> 60f * (((rf - gf) / delta) + 4f)
      }.let { if (it < 0f) it + 360f else it }

    return hue in ORANGE_HUE_MIN..ORANGE_HUE_MAX
  }

  fun isWhitePixel(argb: Int): Boolean {
    val r = red(argb)
    val g = green(argb)
    val b = blue(argb)
    return r >= 205 && g >= 205 && b >= 205 &&
      abs(r - g) <= 28 && abs(g - b) <= 28 && abs(r - b) <= 28
  }

  fun isDarkButtonPixel(argb: Int): Boolean {
    val r = red(argb)
    val g = green(argb)
    val b = blue(argb)
    return r <= 115 && g <= 115 && b <= 115
  }

  /**
   * Analyzes a donut-ring around the circular AFree Like button so the white heart icon
   * in the middle does not skew orange background detection.
   */
  fun analyzeHeartRing(
    centerX: Int,
    centerY: Int,
    buttonRadiusPx: Int,
    width: Int,
    height: Int,
    pixelReader: (x: Int, y: Int) -> Int,
  ): HeartColorAnalysis {
    if (width <= 0 || height <= 0 || buttonRadiusPx <= 2) {
      return HeartColorAnalysis(HeartColorStatus.UNKNOWN, 0f, 0f, 0f, 0, centerX, centerY)
    }

    var total = 0
    var orange = 0
    var white = 0
    var dark = 0

    // Sample 3 concentric outer rings around the circle background (ignoring the center heart)
    val radii = floatArrayOf(0.56f, 0.72f, 0.86f)
    val angles = 16
    for (rFactor in radii) {
      val radius = buttonRadiusPx * rFactor
      for (i in 0 until angles) {
        val theta = (2.0 * Math.PI * i) / angles
        val px = (centerX + radius * cos(theta)).roundToInt()
        val py = (centerY + radius * sin(theta)).roundToInt()
        if (px in 0 until width && py in 0 until height) {
          val argb = pixelReader(px, py)
          total++
          when {
            isOrangePixel(argb) -> orange++
            isWhitePixel(argb) -> white++
            isDarkButtonPixel(argb) -> dark++
          }
        }
      }
    }

    if (total == 0) {
      return HeartColorAnalysis(HeartColorStatus.UNKNOWN, 0f, 0f, 0f, 0, centerX, centerY)
    }

    // Verify inner heart icon contains bright white pixels so random orange video backgrounds
    // never masquerade as a liked orange button.
    var innerTotal = 0
    var innerWhite = 0
    val innerRadius = (buttonRadiusPx * 0.28f).coerceAtLeast(4f)
    val innerSamples = 12
    for (i in 0 until innerSamples) {
      val theta = (2.0 * Math.PI * i) / innerSamples
      val px = (centerX + innerRadius * cos(theta)).roundToInt()
      val py = (centerY + innerRadius * sin(theta)).roundToInt()
      if (px in 0 until width && py in 0 until height) {
        innerTotal++
        if (isWhitePixel(pixelReader(px, py))) innerWhite++
      }
    }
    if (centerX in 0 until width && centerY in 0 until height) {
      innerTotal++
      if (isWhitePixel(pixelReader(centerX, centerY))) innerWhite++
    }
    val innerWhiteRatio = if (innerTotal > 0) innerWhite.toFloat() / innerTotal else 0f

    val orangeRatio = orange.toFloat() / total
    val whiteRatio = white.toFloat() / total
    val darkRatio = dark.toFloat() / total

    val status =
      when {
        orangeRatio >= LIKED_ORANGE_RATIO_THRESHOLD &&
          innerWhiteRatio >= LIKED_INNER_WHITE_RATIO_THRESHOLD -> HeartColorStatus.LIKED_ORANGE
        darkRatio >= 0.30f -> HeartColorStatus.UNLIKED_DARK
        else -> HeartColorStatus.UNKNOWN
      }

    return HeartColorAnalysis(
      status = status,
      orangeRatio = orangeRatio,
      whiteRatio = whiteRatio,
      darkRatio = darkRatio,
      sampleCount = total,
      centerX = centerX,
      centerY = centerY,
    )
  }

  /**
   * Checks the calibrated position first, then searches only ±1.5% vertically so it NEVER
   * accidentally latches onto a departing orange heart sliding away during a scroll animation.
   */
  fun analyzeHeartAroundCalibrated(
    screenWidth: Int,
    screenHeight: Int,
    calibratedXRatio: Float,
    calibratedYRatio: Float,
    pixelReader: (x: Int, y: Int) -> Int,
  ): HeartColorAnalysis {
    val cx = (screenWidth * calibratedXRatio.coerceIn(0.75f, 0.96f)).roundToInt()
    val baseCy = (screenHeight * calibratedYRatio.coerceIn(0.28f, 0.78f)).roundToInt()
    val buttonRadius = (screenWidth * 0.056f).roundToInt().coerceIn(22, 92)

    val primary = analyzeHeartRing(cx, baseCy, buttonRadius, screenWidth, screenHeight, pixelReader)
    if (primary.status == HeartColorStatus.LIKED_ORANGE || primary.status == HeartColorStatus.UNLIKED_DARK) {
      return primary
    }

    // Only check tiny ±1.5% offsets when the primary spot is UNKNOWN (e.g. slight nav bar height diff)
    val tinyOffsets = intArrayOf(
      -(screenHeight * 0.015f).roundToInt(),
      (screenHeight * 0.015f).roundToInt(),
    )

    var bestOrange = primary
    for (dy in tinyOffsets) {
      val candidateY = (baseCy + dy).coerceIn(buttonRadius, screenHeight - buttonRadius)
      val sample = analyzeHeartRing(cx, candidateY, buttonRadius, screenWidth, screenHeight, pixelReader)
      if (sample.orangeRatio > bestOrange.orangeRatio) {
        bestOrange = sample
      }
      if (sample.status == HeartColorStatus.LIKED_ORANGE) {
        return sample
      }
    }

    return if (bestOrange.status == HeartColorStatus.LIKED_ORANGE) bestOrange else primary
  }

  /**
   * Detects the AFree Shorts screen via bottom tabs ("Shorts", "Vidéos", "Chaînes")
   * when accessibility text nodes are exposed.
   */
  fun hasShortsNavigationHints(nodes: List<UiNodeSnapshot>, screenHeight: Int): Boolean {
    if (nodes.isEmpty()) return false
    var hasShorts = false
    var hasVideosOrChannels = false
    val minBottomY = (screenHeight * 0.75f).roundToInt()
    for (n in nodes) {
      if (n.bounds.centerY() < minBottomY) continue
      val txt = n.combinedText.lowercase()
      if (txt.contains("shorts") || txt.contains("short")) hasShorts = true
      if (txt.contains("vidéo") || txt.contains("video") || txt.contains("chaîne") || txt.contains("chaine")) {
        hasVideosOrChannels = true
      }
    }
    return hasShorts && hasVideosOrChannels
  }

  /**
   * Locates the Like button accessibility node if AFree exposes one on the right rail.
   */
  fun findLikeButtonNode(
    nodes: List<UiNodeSnapshot>,
    screenWidth: Int,
    screenHeight: Int,
  ): UiNodeSnapshot? {
    val rightEdgeMin = (screenWidth * 0.76f).roundToInt()
    val midTop = (screenHeight * 0.25f).roundToInt()
    val midBottom = (screenHeight * 0.72f).roundToInt()

    val explicit =
      nodes.firstOrNull { node ->
        val txt = node.combinedText.lowercase()
        val id = node.viewIdResourceName.lowercase()
        val inRightBand = node.bounds.centerX() >= rightEdgeMin && node.bounds.centerY() in midTop..midBottom
        inRightBand && (
          txt.contains("j'aime") ||
            txt.contains("aime") ||
            txt.contains("like") ||
            id.contains("like") ||
            id.contains("heart")
          )
      }
    return explicit
  }

  fun isNodeAlreadyLiked(node: UiNodeSnapshot?): Boolean {
    if (node == null) return false
    if (node.isSelected) return true
    val txt = node.combinedText.lowercase()
    return txt.contains("liked") ||
      txt.contains("déjà aimé") ||
      txt.contains("deja aime") ||
      txt.contains("unlike") ||
      txt.contains("retirer le j'aime")
  }

  /**
   * Builds a normalized signature for the current AFree video ("@author | caption")
   * to prevent double-liking if the same video reappears in the feed.
   */
  fun extractVideoSignature(
    nodes: List<UiNodeSnapshot>,
    screenWidth: Int,
    screenHeight: Int,
  ): String? {
    if (nodes.isEmpty()) return null
    val maxLeftX = (screenWidth * 0.80f).roundToInt()
    val minY = (screenHeight * 0.56f).roundToInt()
    val maxY = (screenHeight * 0.87f).roundToInt()

    var handle: String? = null
    var caption: String? = null

    for (n in nodes) {
      if (n.bounds.centerX() > maxLeftX || n.bounds.centerY() !in minY..maxY) continue
      val raw = n.text.ifBlank { n.contentDescription }.trim()
      if (raw.length < 2) continue
      if (raw.startsWith("@") && handle == null) {
        handle = normalizeSignaturePart(raw)
      } else if (caption == null && !raw.all { it.isDigit() || it == '.' || it == ',' || it == 'K' || it == 'k' || it == 'M' }) {
        val lower = raw.lowercase()
        if (lower !in setOf("shorts", "vidéos", "videos", "chaînes", "chaines", "afree")) {
          caption = normalizeSignaturePart(raw)
        }
      }
    }

    return extractSignatureFromLines(listOfNotNull(handle, caption))
  }

  fun extractSignatureFromLines(lines: List<String>): String? {
    var handle: String? = null
    var caption: String? = null
    for (rawLine in lines) {
      val clean = rawLine.trim()
      if (clean.length < 2) continue
      val atMatch = Regex("@[A-Za-z0-9._-]{2,}").find(clean)
      if (atMatch != null && handle == null) {
        handle = normalizeSignaturePart(atMatch.value)
        continue
      }
      val lower = clean.lowercase()
      if (
        caption == null &&
        clean.length >= 4 &&
        !clean.all { it.isDigit() || it == '.' || it == ',' || it == 'K' || it == 'k' || it == 'M' || it == ' ' } &&
        lower !in setOf("shorts", "vidéos", "videos", "chaînes", "chaines", "afree", "video sans titre", "vidéo sans titre", "untitled video")
      ) {
        caption = normalizeSignaturePart(clean)
      } else if (caption == null && (lower == "video sans titre" || lower == "vidéo sans titre" || lower == "untitled video")) {
        caption = "sans_titre"
      }
    }
    return when {
      handle != null && caption != null -> "$handle|$caption"
      handle != null -> handle
      caption != null && caption != "sans_titre" && caption.length >= 8 -> caption
      else -> null
    }
  }

  private fun normalizeSignaturePart(input: String): String =
    input.trim().lowercase()
      .replace(Regex("\\s+"), " ")
      .take(48)

  fun isSpecificSignature(signature: String?): Boolean {
    if (signature.isNullOrBlank()) return false
    // Do not skip purely on "@creator" or "@creator|sans_titre" because the same creator
    // often posts multiple distinct Shorts with identical default titles ("Untitled video").
    if (!signature.contains("|")) return false
    val caption = signature.substringAfter("|").trim()
    return caption.length >= 5 && caption != "sans_titre"
  }

  fun shouldSkipBecauseAlreadyLiked(
    colorStatus: HeartColorStatus,
    nodeAlreadyLiked: Boolean,
    videoSignature: String?,
    recentLiked: RecentVideoMemory,
  ): Boolean {
    if (colorStatus == HeartColorStatus.LIKED_ORANGE) return true
    if (nodeAlreadyLiked) return true
    if (isSpecificSignature(videoSignature) && recentLiked.contains(videoSignature!!)) return true
    return false
  }

  fun isDarkLoadingScreen(
    screenWidth: Int,
    screenHeight: Int,
    pixelReader: (x: Int, y: Int) -> Int,
  ): Boolean {
    var darkCount = 0
    var total = 0
    val xs = floatArrayOf(0.25f, 0.50f, 0.75f)
    val ys = floatArrayOf(0.25f, 0.45f, 0.65f)
    for (xf in xs) {
      for (yf in ys) {
        val x = (screenWidth * xf).roundToInt().coerceIn(0, screenWidth - 1)
        val y = (screenHeight * yf).roundToInt().coerceIn(0, screenHeight - 1)
        val argb = pixelReader(x, y)
        total++
        if (red(argb) < 18 && green(argb) < 18 && blue(argb) < 18) {
          darkCount++
        }
      }
    }
    return total > 0 && darkCount == total
  }
}

class RecentVideoMemory(private val maxEntries: Int = 300) {
  private val entries = LinkedHashSet<String>()

  @Synchronized
  fun contains(signature: String): Boolean = signature.isNotBlank() && entries.contains(signature)

  @Synchronized
  fun record(signature: String) {
    if (signature.isBlank()) return
    entries.remove(signature)
    entries.add(signature)
    while (entries.size > maxEntries) {
      val iterator = entries.iterator()
      if (iterator.hasNext()) {
        iterator.next()
        iterator.remove()
      }
    }
  }

  @Synchronized
  fun clear() {
    entries.clear()
  }

  @Synchronized
  fun snapshot(): Set<String> = entries.toSet()

  @Synchronized
  fun restore(saved: Collection<String>) {
    entries.clear()
    saved.toList().takeLast(maxEntries).forEach { if (it.isNotBlank()) entries.add(it) }
  }

  @Synchronized
  fun size(): Int = entries.size
}
