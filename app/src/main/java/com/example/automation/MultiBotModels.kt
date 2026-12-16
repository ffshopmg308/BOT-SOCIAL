package com.example.automation

import android.graphics.Rect

data class BotZoneFraction(
  val botIndex: Int,
  val leftRatio: Float,
  val topRatio: Float,
  val rightRatio: Float,
  val bottomRatio: Float,
) {
  fun toPixelRect(screenW: Int, screenH: Int): Rect {
    val safeW = screenW.coerceAtLeast(100)
    val safeH = screenH.coerceAtLeast(100)
    val l = (leftRatio * safeW).toInt().coerceIn(0, safeW - 60)
    val t = (topRatio * safeH).toInt().coerceIn(0, safeH - 60)
    val r = (rightRatio * safeW).toInt().coerceIn(l + 60, safeW)
    val b = (bottomRatio * safeH).toInt().coerceIn(t + 60, safeH)
    return Rect(l, t, r, b)
  }

  fun formattedPercentSummary(): String {
    val wPct = ((rightRatio - leftRatio) * 100f).toInt().coerceIn(1, 100)
    val hPct = ((bottomRatio - topRatio) * 100f).toInt().coerceIn(1, 100)
    return "${wPct}% × ${hPct}%"
  }

  companion object {
    const val MIN_WIDTH_RATIO = 0.22f
    const val MIN_HEIGHT_RATIO = 0.18f

    fun fromPixelRect(
      botIndex: Int,
      rect: Rect,
      screenW: Int,
      screenH: Int,
    ): BotZoneFraction {
      val safeW = screenW.coerceAtLeast(100).toFloat()
      val safeH = screenH.coerceAtLeast(100).toFloat()
      val l = (rect.left / safeW).coerceIn(0f, 1f - MIN_WIDTH_RATIO)
      val t = (rect.top / safeH).coerceIn(0f, 1f - MIN_HEIGHT_RATIO)
      val r = (rect.right / safeW).coerceIn(l + MIN_WIDTH_RATIO, 1f)
      val b = (rect.bottom / safeH).coerceIn(t + MIN_HEIGHT_RATIO, 1f)
      return BotZoneFraction(botIndex, l, t, r, b)
    }

    fun defaultForSlot(botIndex: Int, totalBots: Int): BotZoneFraction {
      val safeTotal = totalBots.coerceIn(2, MultiBotConfigState.MAX_BOTS)
      val idx = botIndex.coerceIn(0, safeTotal - 1)
      return when (safeTotal) {
        2 -> {
          if (idx == 0) BotZoneFraction(0, 0.02f, 0.06f, 0.52f, 0.56f)
          else BotZoneFraction(1, 0.48f, 0.36f, 0.98f, 0.88f)
        }
        3, 4 -> {
          val col = idx % 2
          val row = idx / 2
          val l = if (col == 0) 0.02f else 0.51f
          val r = if (col == 0) 0.49f else 0.98f
          val t = if (row == 0) 0.06f else 0.50f
          val b = if (row == 0) 0.48f else 0.92f
          BotZoneFraction(idx, l, t, r, b)
        }
        else -> {
          val col = idx % 2
          val row = idx / 2
          val rowHeight = 0.27f
          val l = if (col == 0) 0.02f else 0.51f
          val r = if (col == 0) 0.49f else 0.98f
          val t = (0.06f + row * (rowHeight + 0.02f)).coerceAtMost(0.68f)
          val b = (t + rowHeight).coerceAtMost(0.95f)
          BotZoneFraction(idx, l, t, r, b)
        }
      }
    }

    fun colorHexForBot(botIndex: Int): String =
      when (botIndex % 6) {
        0 -> "#FF6B2C" // Electric Orange
        1 -> "#38BDF8" // Sky Blue
        2 -> "#4ADE80" // Telemetry Green
        3 -> "#A855F7" // Vivid Purple
        4 -> "#FACC15" // Warm Yellow
        else -> "#F472B6" // Pink
      }
  }
}

data class BotRuntimeState(
  val botIndex: Int,
  val stage: TaskEventStage = TaskEventStage.SELECT_TASK,
  val verifiedCount: Int = 0,
  val skippedCount: Int = 0,
  val earnedUsd: Double = 0.0,
  val targetHandle: String? = null,
  val activeTaskType: InstagramTaskType = InstagramTaskType.FOLLOW_ACCOUNT,
  val windowPackage: String = "",
  val lastDecision: String = "En attente",
  val isOnInstagramWeb: Boolean = false,
  val lastActionTimeMs: Long = 0L,
  val colorHex: String = BotZoneFraction.colorHexForBot(botIndex),
) {
  val formattedEarningsUsd: String
    get() = String.format(java.util.Locale.US, "$%.4f", earnedUsd)
}

data class MultiBotConfigState(
  val isMultiBotEnabled: Boolean = false,
  val botCount: Int = DEFAULT_BOTS,
  val zones: List<BotZoneFraction> = buildDefaultZones(DEFAULT_BOTS),
  val isConfiguringZones: Boolean = false,
  val configuringBotIndex: Int = 0,
  val zonesConfirmed: Boolean = false,
  val botStates: List<BotRuntimeState> = buildDefaultRuntimeStates(DEFAULT_BOTS),
  val activeTurnBotIndex: Int = 0,
) {
  companion object {
    const val MIN_BOTS = 2
    const val MAX_BOTS = 6
    const val DEFAULT_BOTS = 2

    fun buildDefaultZones(count: Int): List<BotZoneFraction> {
      val safe = count.coerceIn(MIN_BOTS, MAX_BOTS)
      return (0 until safe).map { BotZoneFraction.defaultForSlot(it, safe) }
    }

    fun buildDefaultRuntimeStates(count: Int): List<BotRuntimeState> {
      val safe = count.coerceIn(MIN_BOTS, MAX_BOTS)
      return (0 until safe).map { BotRuntimeState(botIndex = it) }
    }
  }
}
