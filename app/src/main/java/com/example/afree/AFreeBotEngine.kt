package com.example.afree

data class SimpleNode(
  val text: String,
  val contentDesc: String,
  val className: String,
  val left: Int,
  val top: Int,
  val right: Int,
  val bottom: Int,
  val isClickable: Boolean,
  val isScrollable: Boolean,
  val viewId: String = "",
) {
  val width: Int get() = (right - left).coerceAtLeast(0)
  val height: Int get() = (bottom - top).coerceAtLeast(0)
  val centerX: Int get() = (left + right) / 2
  val centerY: Int get() = (top + bottom) / 2
  val combinedLower: String get() = "$text $contentDesc".trim().lowercase()
}

data class PointTarget(
  val x: Float,
  val y: Float,
  val fromNode: Boolean,
)

data class RectTarget(
  val left: Int,
  val top: Int,
  val right: Int,
  val bottom: Int,
  val fromNode: Boolean,
) {
  val centerX: Float get() = (left + right) / 2f
  val centerY: Float get() = (top + bottom) / 2f
}

data class VideoCardTarget(
  val baseKey: String,
  val author: String,
  val title: String,
  val tapX: Float,
  val tapY: Float,
  val thumbLeft: Int,
  val thumbTop: Int,
  val thumbRight: Int,
  val thumbBottom: Int,
)

/**
 * Pure-Kotlin screen classifier and UI target resolver tailored to AFree's exact screens:
 * - Bottom sub-tabs: "Shorts" | "Vidéos" | "Chaînes" (with orange underline)
 * - Shorts feed: vertical full-screen video with right-side heart circle above counter
 * - Video list: scrollable cards ("Author • N mentions J'aime • M commentaires")
 * - Video detail: top-right × button, player, middle pill row (leftmost pill = Like)
 */
object AFreeBotEngine {

  const val DEFAULT_AFREE_PACKAGE = "com.arround.afree"

  private val LIKE_COUNT_REGEX = Regex("\\d+\\s*mentions?\\s*j'aime", RegexOption.IGNORE_CASE)
  private val BULLET_SPLIT_REGEX = Regex("[•·|]")

  fun isAfreePackage(pkg: String?): Boolean {
    if (pkg.isNullOrBlank()) return false
    val lower = pkg.lowercase()
    if (lower.contains("afreebot") || lower.startsWith("com.aistudio.")) return false
    return lower == DEFAULT_AFREE_PACKAGE || lower.contains("afree")
  }

  fun classifyScreen(
    nodes: List<SimpleNode>,
    screenW: Int,
    screenH: Int,
    pixelTab: AFreeMode?,
  ): AFreeScreenType {
    val texts = nodes.map { it.combinedLower }.filter { it.isNotBlank() }

    val hasCommentPrompt = texts.any {
      it.contains("ajouter un commentaire public") || it.contains("add a public comment")
    }
    val hasCloseTopRight = nodes.any {
      it.isClickable && it.centerX > screenW * 0.80f && it.centerY < screenH * 0.14f &&
        (it.combinedLower.contains("fermer") || it.combinedLower.contains("close") ||
          it.text.trim() == "×" || it.text.trim() == "✕" ||
          (it.width in 24..(screenW * 0.18f).toInt() && it.height in 24..(screenH * 0.10f).toInt()))
    }
    val hasBottomTabs = texts.any { it == "shorts" } && texts.any { it == "vidéos" || it == "videos" }

    // 1. Video Detail player screen (unique comment prompt or top-right X without bottom tabs)
    if (hasCommentPrompt || (!hasBottomTabs && hasCloseTopRight && texts.any { LIKE_COUNT_REGEX.containsMatchIn(it) })) {
      return AFreeScreenType.VIDEO_DETAIL
    }

    // 2. Active tab from pixel orange underline (most reliable!)
    if (pixelTab == AFreeMode.VIDEOS) return AFreeScreenType.VIDEO_LIST
    if (pixelTab == AFreeMode.SHORTS) return AFreeScreenType.SHORTS_FEED

    // 3. Fallback node-based classification
    val videoCardCount = texts.count { LIKE_COUNT_REGEX.containsMatchIn(it) }
    if (videoCardCount >= 1) return AFreeScreenType.VIDEO_LIST
    val hasHandle = texts.any { it.startsWith("@") && it.length in 2..36 }
    if (hasHandle || hasBottomTabs) return AFreeScreenType.SHORTS_FEED
    return AFreeScreenType.UNKNOWN
  }

  fun findTabCenter(
    nodes: List<SimpleNode>,
    target: AFreeMode,
    screenW: Int,
    screenH: Int,
  ): PointTarget {
    val matchLabels = when (target) {
      AFreeMode.SHORTS -> listOf("shorts", "short")
      AFreeMode.VIDEOS -> listOf("vidéos", "videos", "vidéo", "video")
    }
    val node = nodes.firstOrNull { n ->
      n.centerY > screenH * 0.78f && n.centerY < screenH * 0.94f &&
        matchLabels.any { n.combinedLower == it }
    }
    if (node != null) {
      return PointTarget(node.centerX.toFloat(), node.centerY.toFloat(), fromNode = true)
    }
    val fallbackX = when (target) {
      AFreeMode.SHORTS -> screenW * 0.167f
      AFreeMode.VIDEOS -> screenW * 0.500f
    }
    return PointTarget(fallbackX, screenH * 0.885f, fromNode = false)
  }

  fun findShortsHeartTarget(
    nodes: List<SimpleNode>,
    screenW: Int,
    screenH: Int,
    calibration: AFreeCalibration,
  ): PointTarget {
    // Prefer explicit heart / like node on the right column
    val explicit = nodes.firstOrNull { n ->
      n.centerX > screenW * 0.78f &&
        n.centerY in (screenH * 0.34f).toInt()..(screenH * 0.65f).toInt() &&
        (n.combinedLower.contains("j'aime") || n.combinedLower.contains("like") ||
          n.combinedLower.contains("heart") || n.viewId.lowercase().contains("like"))
    }
    if (explicit != null) {
      return PointTarget(explicit.centerX.toFloat(), explicit.centerY.toFloat(), fromNode = true)
    }

    // Look for top-most small clickable icon above a numeric counter on the right column
    val rightButtons = nodes.filter { n ->
      n.isClickable &&
        n.centerX > screenW * 0.82f &&
        n.centerY in (screenH * 0.38f).toInt()..(screenH * 0.60f).toInt() &&
        n.width in (screenW * 0.06f).toInt()..(screenW * 0.22f).toInt() &&
        n.height in (screenW * 0.06f).toInt()..(screenW * 0.22f).toInt()
    }.sortedBy { it.centerY }
    if (rightButtons.isNotEmpty()) {
      val top = rightButtons.first()
      return PointTarget(top.centerX.toFloat(), top.centerY.toFloat(), fromNode = true)
    }

    // Exact calibrated ratio from user's AFree Shorts screenshots
    return PointTarget(
      x = screenW * calibration.shortsHeartXRatio,
      y = screenH * calibration.shortsHeartYRatio,
      fromNode = false,
    )
  }

  fun findVideoDetailLikePillBounds(
    nodes: List<SimpleNode>,
    screenW: Int,
    screenH: Int,
    calibration: AFreeCalibration,
  ): RectTarget {
    val metaNode = nodes.firstOrNull { LIKE_COUNT_REGEX.containsMatchIn(it.combinedLower) }
    val commentPrompt = nodes.firstOrNull {
      it.combinedLower.contains("ajouter un commentaire") || it.combinedLower.contains("add a public comment")
    }
    val bandTop = (metaNode?.bottom ?: (screenH * 0.51f).toInt()) + (screenH * 0.01f).toInt()
    val bandBottom = (commentPrompt?.top ?: (screenH * 0.66f).toInt()) - (screenH * 0.005f).toInt()

    // Explicit like node inside pill row
    val explicitPill = nodes.firstOrNull { n ->
      n.isClickable &&
        n.centerY in bandTop..bandBottom &&
        n.centerX in (screenW * 0.14f).toInt()..(screenW * 0.45f).toInt() &&
        (n.combinedLower.contains("j'aime") || n.combinedLower.contains("like") ||
          n.viewId.lowercase().contains("like") ||
          (n.text.trim().isNotEmpty() && n.text.trim().all { it.isDigit() }))
    }
    if (explicitPill != null && explicitPill.width >= screenW * 0.08f && explicitPill.height >= screenH * 0.028f) {
      return RectTarget(
        left = explicitPill.left,
        top = explicitPill.top,
        right = explicitPill.right,
        bottom = explicitPill.bottom,
        fromNode = true,
      )
    }

    // Leftmost clickable pill inside the action row
    val rowPills = nodes.filter { n ->
      n.isClickable &&
        n.centerY in bandTop..bandBottom &&
        n.left > screenW * 0.12f &&
        n.right < screenW * 0.50f &&
        n.width >= screenW * 0.09f &&
        n.height >= screenH * 0.032f
    }.sortedBy { it.left }
    if (rowPills.isNotEmpty()) {
      val pill = rowPills.first()
      return RectTarget(pill.left, pill.top, pill.right, pill.bottom, fromNode = true)
    }

    // Calibrated pill bounds directly from user's AFree Video Detail screenshots
    val cx = (screenW * calibration.videoPillXRatio).toInt()
    val cy = (screenH * calibration.videoPillYRatio).toInt()
    val halfW = (screenW * 0.075f).toInt()
    val halfH = (screenH * 0.028f).toInt()
    return RectTarget(
      left = (cx - halfW).coerceAtLeast(0),
      top = (cy - halfH).coerceAtLeast(0),
      right = (cx + halfW).coerceAtMost(screenW - 1),
      bottom = (cy + halfH).coerceAtMost(screenH - 1),
      fromNode = false,
    )
  }

  fun findVideoDetailCloseButton(
    nodes: List<SimpleNode>,
    screenW: Int,
    screenH: Int,
    calibration: AFreeCalibration,
  ): PointTarget {
    val explicit = nodes.firstOrNull { n ->
      n.isClickable &&
        n.centerX > screenW * 0.80f &&
        n.centerY < screenH * 0.14f &&
        (n.combinedLower.contains("fermer") || n.combinedLower.contains("close") ||
          n.text.trim() == "×" || n.text.trim() == "✕" || n.text.trim().equals("x", ignoreCase = true))
    }
    if (explicit != null) {
      return PointTarget(explicit.centerX.toFloat(), explicit.centerY.toFloat(), fromNode = true)
    }
    val topRightBtn = nodes.filter { n ->
      n.isClickable &&
        n.centerX > screenW * 0.83f &&
        n.centerY in (screenH * 0.03f).toInt()..(screenH * 0.13f).toInt() &&
        n.width <= (screenW * 0.16f).toInt()
    }.minByOrNull { it.centerY }
    if (topRightBtn != null) {
      return PointTarget(topRightBtn.centerX.toFloat(), topRightBtn.centerY.toFloat(), fromNode = true)
    }
    return PointTarget(
      x = screenW * calibration.videoCloseXRatio,
      y = screenH * calibration.videoCloseYRatio,
      fromNode = false,
    )
  }

  /**
   * Extracts visible video cards from AFree's Vidéos feed.
   * Strips dynamic like/comment counts so "Rabibs • 3 mentions J'aime" and "Rabibs • 4 mentions J'aime"
   * produce the EXACT SAME baseKey ("rabibs|vidéo sans titre") and never re-open in a loop!
   */
  fun findVideoCards(
    nodes: List<SimpleNode>,
    screenW: Int,
    screenH: Int,
  ): List<VideoCardTarget> {
    val metaNodes = nodes.filter { n ->
      LIKE_COUNT_REGEX.containsMatchIn(n.combinedLower) &&
        n.top > screenH * 0.06f &&
        n.bottom < screenH * 0.86f
    }.sortedBy { it.top }

    val cards = mutableListOf<VideoCardTarget>()
    val approxThumbHeight = (screenH * 0.24f).toInt()
    val approxGapAboveMeta = (screenH * 0.045f).toInt()

    for (meta in metaNodes) {
      val rawLine = meta.text.ifBlank { meta.contentDesc }.trim()
      val author = rawLine.split(BULLET_SPLIT_REGEX).firstOrNull()?.trim().orEmpty()
      val titleNode = nodes
        .filter { t ->
          t.text.isNotBlank() &&
            !LIKE_COUNT_REGEX.containsMatchIn(t.combinedLower) &&
            t.bottom <= meta.top + 8 &&
            meta.top - t.top <= screenH * 0.09f &&
            t.left < screenW * 0.85f &&
            t.text.lowercase() != author.lowercase()
        }
        .maxByOrNull { it.bottom }
      val title = titleNode?.text?.trim().orEmpty().ifBlank { "video" }
      val baseKey = "${author.lowercase().trim()}|${title.lowercase().trim()}"

      val thumbBottom = ((titleNode?.top ?: meta.top) - (screenH * 0.015f).toInt())
        .coerceIn((screenH * 0.08f).toInt(), (screenH * 0.80f).toInt())
      val thumbTop = (thumbBottom - approxThumbHeight).coerceAtLeast((screenH * 0.05f).toInt())
      val thumbLeft = (screenW * 0.04f).toInt()
      val thumbRight = (screenW * 0.96f).toInt()

      // Tap center of thumbnail when visible; otherwise tap the title line (never the author avatar!)
      val tapY = if (thumbBottom - thumbTop >= screenH * 0.08f) {
        ((thumbTop + thumbBottom) / 2f).coerceIn(screenH * 0.10f, screenH * 0.80f)
      } else {
        (titleNode?.centerY ?: (meta.top - approxGapAboveMeta)).toFloat().coerceIn(screenH * 0.10f, screenH * 0.82f)
      }
      val tapX = (screenW * 0.50f)

      cards.add(
        VideoCardTarget(
          baseKey = baseKey,
          author = author,
          title = title,
          tapX = tapX,
          tapY = tapY,
          thumbLeft = thumbLeft,
          thumbTop = thumbTop,
          thumbRight = thumbRight,
          thumbBottom = thumbBottom,
        ),
      )
    }

    // Fallback when AFree's accessibility tree hides video metadata:
    // provide the 2 standard visible card thumbnail zones from the layout!
    if (cards.isEmpty()) {
      val zones = listOf(
        Pair(0.08f, 0.30f),
        Pair(0.41f, 0.64f),
      )
      zones.forEachIndexed { idx, (topR, botR) ->
        val tTop = (screenH * topR).toInt()
        val tBot = (screenH * botR).toInt()
        cards.add(
          VideoCardTarget(
            baseKey = "slot_$idx",
            author = "",
            title = "Vidéo #${idx + 1}",
            tapX = screenW * 0.50f,
            tapY = ((tTop + tBot) / 2f),
            thumbLeft = (screenW * 0.04f).toInt(),
            thumbTop = tTop,
            thumbRight = (screenW * 0.96f).toInt(),
            thumbBottom = tBot,
          ),
        )
      }
    }

    return cards
  }

  fun extractShortsSignature(nodes: List<SimpleNode>, screenW: Int, screenH: Int): String {
    val handle = nodes.firstOrNull {
      val t = it.text.trim()
      t.startsWith("@") && t.length in 2..36 && it.centerY > screenH * 0.55f
    }?.text?.trim().orEmpty()
    val rightCount = nodes.firstOrNull {
      it.centerX > screenW * 0.82f &&
        it.centerY in (screenH * 0.45f).toInt()..(screenH * 0.65f).toInt() &&
        it.text.trim().isNotEmpty() &&
        it.text.trim().all { ch -> ch.isDigit() || ch == 'K' || ch == 'M' || ch == '.' }
    }?.text?.trim().orEmpty()
    return "$handle|$rightCount"
  }
}
