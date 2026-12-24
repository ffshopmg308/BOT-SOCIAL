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
  val isFullyVisible: Boolean,
  val playDetected: Boolean = false,
)

data class NextVideoScrollPlan(
  val detectedNextTopY: Int?,
  val startY: Float,
  val endY: Float,
  val fromPartialCard: Boolean,
) {
  val distancePx: Float get() = (startY - endY).coerceAtLeast(0f)
}

/**
 * Pure-Kotlin strict state machine, screen classifier and target resolver for AFree.
 * Zero manual coordinates — combines Accessibility nodes, computer-vision bands & Play button recognition.
 */
object AFreeBotEngine {

  const val DEFAULT_AFREE_PACKAGE = "com.arround.afree"
  const val MIN_SAFE_VERIFY_WINDOW_MS = 480L
  const val ANTI_UNLIKE_STABILITY_DELAY_MS = 130L
  const val MAX_RECOVERY_RELIKES = 1

  private val LIKE_COUNT_REGEX = Regex("\\d+\\s*mentions?\\s*j'aime", RegexOption.IGNORE_CASE)
  private val BULLET_SPLIT_REGEX = Regex("[•·|]")

  /**
   * Strict zero-unlike decision table (unit-tested for Shorts & Vidéos):
   * - ORANGE_LIKED -> ALWAYS skip (NEVER unlike!).
   * - UNKNOWN -> NEVER tap (wait/skip safely).
   * - NOT_LIKED before any tap -> TAP_LIKE.
   * - NOT_LIKED after tap (or flipped back from orange = accidental unlike) -> RECOVERY_RELIKE_ONCE (max 1 time!).
   */
  fun decideStrictLikeAction(
    currentState: LikeColorState,
    tapsPerformed: Int,
    sawOrangeBefore: Boolean,
  ): StrictLikeDecision = when (currentState) {
    LikeColorState.ORANGE_LIKED -> StrictLikeDecision.SKIP_ALREADY_LIKED
    LikeColorState.UNKNOWN -> StrictLikeDecision.WAIT_OR_SKIP_UNKNOWN
    LikeColorState.NOT_LIKED -> when {
      tapsPerformed == 0 -> StrictLikeDecision.TAP_LIKE
      tapsPerformed <= MAX_RECOVERY_RELIKES || (sawOrangeBefore && tapsPerformed <= MAX_RECOVERY_RELIKES) ->
        StrictLikeDecision.RECOVERY_RELIKE_ONCE
      else -> StrictLikeDecision.ABORT_MAX_ATTEMPTS
    }
  }

  /**
   * Computes the safe post-tap verification window even when user selects 0 ms / Ultra Max mode,
   * so fast mode NEVER mistakes a slow UI repaint for "not liked" and NEVER accidentally unlikes.
   */
  fun effectiveVerifyWindowMs(configuredMaxWaitMs: Long): Long =
    configuredMaxWaitMs.coerceAtLeast(MIN_SAFE_VERIFY_WINDOW_MS)

  fun effectiveVerifyPollMs(configuredPollMs: Long): Long =
    configuredPollMs.coerceAtLeast(25L)

  fun effectiveInitialVerifyDelayMs(configuredInitMs: Long): Long =
    configuredInitMs.coerceAtLeast(35L)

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
    pixelTab: AFreeScreenType?,
    pixelVideoDetail: Boolean = false,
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

    if (hasCommentPrompt || (!hasBottomTabs && pixelVideoDetail) ||
      (!hasBottomTabs && hasCloseTopRight && texts.any { LIKE_COUNT_REGEX.containsMatchIn(it) })
    ) {
      return AFreeScreenType.VIDEO_DETAIL
    }

    if (pixelTab != null && pixelTab != AFreeScreenType.UNKNOWN) {
      return pixelTab
    }

    val videoCardCount = texts.count { LIKE_COUNT_REGEX.containsMatchIn(it) }
    if (videoCardCount >= 1) return AFreeScreenType.VIDEO_LIST
    val hasHandle = texts.any { it.startsWith("@") && it.length in 2..36 }
    if (hasHandle || hasBottomTabs) return AFreeScreenType.SHORTS_FEED
    return AFreeScreenType.UNKNOWN
  }

  fun findTabBarBounds(nodes: List<SimpleNode>, screenH: Int): Pair<Int, Int>? {
    val tabNodes = nodes.filter { n ->
      n.centerY in (screenH * 0.76f).toInt()..(screenH * 0.94f).toInt() &&
        (n.combinedLower == "shorts" || n.combinedLower == "vidéos" || n.combinedLower == "videos" || n.combinedLower == "chaînes")
    }
    if (tabNodes.isEmpty()) return null
    return tabNodes.minOf { it.top } to tabNodes.maxOf { it.bottom }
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
      n.centerY > screenH * 0.76f && n.centerY < screenH * 0.94f &&
        matchLabels.any { n.combinedLower == it }
    }
    if (node != null) {
      return PointTarget(node.centerX.toFloat(), node.centerY.toFloat(), fromNode = true)
    }
    val siblingY = findTabBarBounds(nodes, screenH)?.let { (t, b) -> (t + b) / 2f }
    val fallbackX = when (target) {
      AFreeMode.SHORTS -> screenW * 0.167f
      AFreeMode.VIDEOS -> screenW * 0.500f
    }
    return PointTarget(fallbackX, siblingY ?: (screenH * 0.870f), fromNode = false)
  }

  fun findShortsHeartNode(
    nodes: List<SimpleNode>,
    screenW: Int,
    screenH: Int,
  ): PointTarget? {
    val explicit = nodes.firstOrNull { n ->
      n.centerX > screenW * 0.78f &&
        n.centerY in (screenH * 0.30f).toInt()..(screenH * 0.64f).toInt() &&
        (n.combinedLower.contains("j'aime") || n.combinedLower.contains("like") ||
          n.combinedLower.contains("heart") || n.viewId.lowercase().contains("like"))
    }
    if (explicit != null) {
      return PointTarget(explicit.centerX.toFloat(), explicit.centerY.toFloat(), fromNode = true)
    }

    val rightButtons = nodes.filter { n ->
      n.isClickable &&
        n.centerX > screenW * 0.82f &&
        n.centerY in (screenH * 0.34f).toInt()..(screenH * 0.58f).toInt() &&
        n.width in (screenW * 0.06f).toInt()..(screenW * 0.22f).toInt() &&
        n.height in (screenW * 0.06f).toInt()..(screenW * 0.22f).toInt()
    }.sortedBy { it.centerY }
    if (rightButtons.isNotEmpty()) {
      val top = rightButtons.first()
      return PointTarget(top.centerX.toFloat(), top.centerY.toFloat(), fromNode = true)
    }
    return null
  }

  fun findVideoDetailBandY(
    nodes: List<SimpleNode>,
    screenH: Int,
  ): Pair<Int?, Int?> {
    val metaNode = nodes.firstOrNull { LIKE_COUNT_REGEX.containsMatchIn(it.combinedLower) }
    val commentPrompt = nodes.firstOrNull {
      it.combinedLower.contains("ajouter un commentaire") || it.combinedLower.contains("add a public comment")
    }
    val top = metaNode?.bottom?.let { it + (screenH * 0.006f).toInt() }
    val bottom = commentPrompt?.top?.let { it - (screenH * 0.004f).toInt() }
    return top to bottom
  }

  fun findVideoDetailLikePillNode(
    nodes: List<SimpleNode>,
    screenW: Int,
    screenH: Int,
  ): RectTarget? {
    val (metaTop, commentBot) = findVideoDetailBandY(nodes, screenH)
    val bandTop = metaTop ?: (screenH * 0.45f).toInt()
    val bandBottom = commentBot ?: (screenH * 0.72f).toInt()

    val explicitPill = nodes.firstOrNull { n ->
      n.isClickable &&
        n.centerY in bandTop..bandBottom &&
        n.left > screenW * 0.14f &&
        n.right < screenW * 0.48f &&
        n.centerX in (screenW * 0.18f).toInt()..(screenW * 0.42f).toInt() &&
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

    val rowPills = nodes.filter { n ->
      n.isClickable &&
        n.centerY in bandTop..bandBottom &&
        n.left > screenW * 0.14f &&
        n.right < screenW * 0.50f &&
        n.width >= screenW * 0.09f &&
        n.height >= screenH * 0.032f
    }.sortedBy { it.left }
    if (rowPills.isNotEmpty()) {
      val pill = rowPills.first()
      return RectTarget(pill.left, pill.top, pill.right, pill.bottom, fromNode = true)
    }
    return null
  }

  fun findVideoDetailCloseNode(
    nodes: List<SimpleNode>,
    screenW: Int,
    screenH: Int,
  ): PointTarget? {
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
    return topRightBtn?.let {
      PointTarget(it.centerX.toFloat(), it.centerY.toFloat(), fromNode = true)
    }
  }

  fun findVideoCards(
    nodes: List<SimpleNode>,
    visualThumbnails: List<VisualThumbnailBand>,
    screenW: Int,
    screenH: Int,
    scaleX: Float,
    scaleY: Float,
    playButtons: List<PlayButtonDetection> = emptyList(),
    extraPlayBands: List<Pair<VisualThumbnailBand, PlayButtonDetection>> = emptyList(),
  ): List<VideoCardTarget> {
    val metaNodes = nodes.filter { n ->
      LIKE_COUNT_REGEX.containsMatchIn(n.combinedLower) &&
        n.top > screenH * 0.08f &&
        n.bottom < screenH * 0.87f
    }.sortedBy { it.top }

    fun attachMetadata(thumbBottom: Int, fallbackIdx: Int): Triple<String, String, String> {
      val maxFooterGap = (screenH * 0.12f).toInt()
      val matchedMeta = metaNodes.firstOrNull { m ->
        m.top >= thumbBottom - (screenH * 0.015f).toInt() &&
          m.top <= thumbBottom + maxFooterGap
      }
      if (matchedMeta == null) {
        return Triple("", "", "Vidéo #${fallbackIdx + 1}")
      }
      val rawLine = matchedMeta.text.ifBlank { matchedMeta.contentDesc }.trim()
      val author = rawLine.split(BULLET_SPLIT_REGEX).firstOrNull()?.trim().orEmpty()
      val titleNode = nodes
        .filter { t ->
          t.text.isNotBlank() &&
            !LIKE_COUNT_REGEX.containsMatchIn(t.combinedLower) &&
            t.top >= thumbBottom - 10 &&
            t.bottom <= matchedMeta.top + 8 &&
            t.left < screenW * 0.85f &&
            t.text.lowercase() != author.lowercase()
        }
        .maxByOrNull { it.bottom }
      val title = titleNode?.text?.trim().orEmpty().ifBlank { "video" }
      val baseKey = "${author.lowercase().trim()}|${title.lowercase().trim()}"
      return Triple(baseKey, author, title)
    }

    val mergedBands = ArrayList<Pair<VisualThumbnailBand, PlayButtonDetection?>>(visualThumbnails.size + extraPlayBands.size)
    visualThumbnails.forEachIndexed { idx, band ->
      mergedBands.add(band to playButtons.getOrNull(idx))
    }
    for ((extraBand, extraPlay) in extraPlayBands) {
      mergedBands.add(extraBand to extraPlay)
    }
    mergedBands.sortBy { it.first.top }

    if (mergedBands.isNotEmpty()) {
      return mergedBands.mapIndexed { idx, (band, play) ->
        val left = (band.left / scaleX).toInt().coerceIn(0, screenW - 1)
        val top = (band.top / scaleY).toInt().coerceIn(0, screenH - 1)
        val right = (band.right / scaleX).toInt().coerceIn(left + 1, screenW)
        val bottom = (band.bottom / scaleY).toInt().coerceIn(top + 1, screenH)
        val heightPx = bottom - top
        val (baseKey, author, title) = attachMetadata(bottom, idx)
        val isBoundedMidScreen = top >= (screenH * 0.055f).toInt() &&
          bottom <= (screenH * 0.825f).toInt() &&
          (heightPx >= (screenH * 0.105f).toInt() || play?.found == true)
        val full = isBoundedMidScreen ||
          (heightPx >= (screenH * 0.160f).toInt() && bottom <= (screenH * 0.835f).toInt())
        val tapX = if (play != null && play.found) (play.centerX / scaleX) else (left + right) / 2f
        val tapY = if (play != null && play.found) (play.centerY / scaleY) else (top + bottom) / 2f
        VideoCardTarget(
          baseKey = baseKey,
          author = author,
          title = title,
          tapX = tapX,
          tapY = tapY,
          thumbLeft = left,
          thumbTop = top,
          thumbRight = right,
          thumbBottom = bottom,
          isFullyVisible = full,
          playDetected = play?.found == true,
        )
      }
    }

    val approxThumbHeight = (screenH * 0.23f).toInt()
    return metaNodes.mapIndexed { idx, meta ->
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
        .coerceIn((screenH * 0.12f).toInt(), (screenH * 0.80f).toInt())
      val thumbTop = (thumbBottom - approxThumbHeight).coerceAtLeast((screenH * 0.06f).toInt())
      VideoCardTarget(
        baseKey = baseKey,
        author = author,
        title = title,
        tapX = screenW * 0.50f,
        tapY = ((thumbTop + thumbBottom) / 2f).coerceIn(screenH * 0.10f, screenH * 0.78f),
        thumbLeft = (screenW * 0.04f).toInt(),
        thumbTop = thumbTop,
        thumbRight = (screenW * 0.96f).toInt(),
        thumbBottom = thumbBottom,
        isFullyVisible = (thumbBottom - thumbTop) >= (screenH * 0.165f).toInt(),
      )
    }
  }

  fun computeNextVideoScrollPlan(
    cards: List<VideoCardTarget>,
    unvisitedPartial: VideoCardTarget?,
    screenH: Int,
  ): NextVideoScrollPlan {
    val startY = screenH * 0.76f
    val minDrag = screenH * 0.20f
    val maxDrag = screenH * 0.56f

    if (unvisitedPartial != null) {
      val targetTopY = screenH * 0.12f
      val rawDelta = (unvisitedPartial.thumbTop - targetTopY).coerceAtLeast(minDrag)
      val dragPx = (rawDelta * 0.90f).coerceIn(minDrag, maxDrag)
      return NextVideoScrollPlan(
        detectedNextTopY = unvisitedPartial.thumbTop,
        startY = startY,
        endY = (startY - dragPx).coerceAtLeast(screenH * 0.15f),
        fromPartialCard = true,
      )
    }

    val lastBottom = cards.maxOfOrNull { it.thumbBottom } ?: (screenH * 0.64f).toInt()
    val estimatedNextTop = lastBottom + (screenH * 0.095f)
    val rawDelta = (estimatedNextTop - screenH * 0.14f).coerceAtLeast(minDrag)
    val dragPx = (rawDelta * 0.88f).coerceIn(screenH * 0.24f, maxDrag)
    return NextVideoScrollPlan(
      detectedNextTopY = null,
      startY = startY,
      endY = (startY - dragPx).coerceAtLeast(screenH * 0.15f),
      fromPartialCard = false,
    )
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
