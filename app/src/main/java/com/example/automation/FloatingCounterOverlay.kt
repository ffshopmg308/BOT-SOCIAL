package com.example.automation

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.example.multiaccount.BrowserSlotState
import com.example.multiaccount.MultiAccountHubState
import com.example.multiaccount.MultiSlotCoordinator
import com.example.multiaccount.SlotRunStatus
import kotlin.math.abs

enum class HudExpandLevel {
  COLLAPSED,
  GLOBAL_SIMPLE,
  PER_BOT_DETAILS,
}

data class HudBotDetailItem(
  val slotIndex: Int,
  val status: SlotRunStatus,
  val statusText: String,
  val accountsLine: String,
  val countersLine: String,
  val phaseTelemetryLine: String,
  val balanceText: String,
  val isRunningOrCooling: Boolean,
  val isPaused: Boolean,
  val isReady: Boolean,
)

data class HudPresentationModel(
  val isMultiMode: Boolean,
  val showSlotBadges: Boolean,
  val dotColorHex: String,
  val headerTitle: String,
  val isPlaying: Boolean,
  val totalFollows: Int,
  val totalLikes: Int,
  val totalSkipped: Int,
  val totalErrors: Int,
  val globalPhaseLine: String,
  val globalTelemetryLine: String,
  val compactGlobalBarText: String,
  val botDetails: List<HudBotDetailItem>,
) {
  companion object {
    fun nextLevel(current: HudExpandLevel, isMultiMode: Boolean): HudExpandLevel =
      when (current) {
        HudExpandLevel.COLLAPSED -> HudExpandLevel.GLOBAL_SIMPLE
        HudExpandLevel.GLOBAL_SIMPLE -> if (isMultiMode) HudExpandLevel.PER_BOT_DETAILS else HudExpandLevel.COLLAPSED
        HudExpandLevel.PER_BOT_DETAILS -> HudExpandLevel.COLLAPSED
      }

    fun from(state: AutomationState, multiState: MultiAccountHubState): HudPresentationModel {
      val multiActive = multiState.isAnySlotRunning
      val hasMultiSlots = multiActive || multiState.readySlotsCount > 0

      val botDetails = multiState.slots
        .filter {
          it.isReady ||
            it.isActiveInBackground ||
            it.status == SlotRunStatus.PAUSED ||
            it.status == SlotRunStatus.ALERT ||
            it.followsDone > 0 ||
            it.likesDone > 0
        }
        .ifEmpty { multiState.slots }
        .map { slot -> buildBotDetail(slot) }

      if (multiActive || (!state.isRunning && hasMultiSlots)) {
        val running = multiState.runningSlotsCount
        val dotColor = when {
          running > 0 -> "#10B981"
          multiState.pausedSlotsCount > 0 -> "#F59E0B"
          else -> "#22D3EE"
        }
        val follows = multiState.totalFollows
        val likes = multiState.totalLikes
        val skipped = multiState.totalSkipped
        val errors = multiState.totalErrors
        val totalBal = multiState.slots.filter { it.liveBalanceUsd >= 0.0 }.sumOf { it.liveBalanceUsd }
        val balPart = if (totalBal > 0.0) String.format(" • $%.3f", totalBal) else ""
        val activeSlot = multiState.slots.firstOrNull { it.isActiveInBackground }
          ?: multiState.slots.firstOrNull { it.status == SlotRunStatus.PAUSED }
          ?: multiState.slots.firstOrNull { it.isReady }

        return HudPresentationModel(
          isMultiMode = true,
          showSlotBadges = hasMultiSlots,
          dotColorHex = dotColor,
          headerTitle = "PR-Turbo • Multi ($running/${multiState.readySlotsCount})",
          isPlaying = running > 0,
          totalFollows = follows,
          totalLikes = likes,
          totalSkipped = skipped,
          totalErrors = errors,
          globalPhaseLine = activeSlot?.let {
            "Global (${running} actif${if (running > 1) "s" else ""}$balPart) • N${it.slotIndex}: ${it.phaseLabel}"
          } ?: "Global Multi-Compte ($balPart)",
          globalTelemetryLine = activeSlot?.telemetry?.take(72) ?: "Sessions 100% isolées",
          compactGlobalBarText = "Global : $follows ab. • $likes lk • $skipped ign. • $errors err.$balPart",
          botDetails = botDetails,
        )
      }

      val dotColor = when {
        state.activeAlert != PageAlertType.NONE -> "#F59E0B"
        state.isRunning && !state.isPaused -> "#10B981"
        state.isRunning && state.isPaused -> "#F59E0B"
        else -> "#64748B"
      }
      return HudPresentationModel(
        isMultiMode = false,
        showSlotBadges = hasMultiSlots,
        dotColorHex = dotColor,
        headerTitle = "PR-Turbo • ${state.activeSite.shortLabel}",
        isPlaying = state.isRunning && !state.isPaused,
        totalFollows = state.followsDone,
        totalLikes = state.likesDone,
        totalSkipped = state.alreadyDoneSkipped,
        totalErrors = state.errorsCount,
        globalPhaseLine = "${state.phase.label} • ${state.speedPercent}%",
        globalTelemetryLine = state.hudTelemetry.take(72),
        compactGlobalBarText = "${state.followsDone} ab. • ${state.likesDone} lk • ${state.errorsCount} err.",
        botDetails = botDetails,
      )
    }

    private fun buildBotDetail(slot: BrowserSlotState): HudBotDetailItem {
      val prLabel = slot.prAccountHint.ifBlank { if (slot.prConnected) "Connecté" else "Vierge" }
      val igLabel = slot.igAccountHint.ifBlank { if (slot.igConnected) "Connecté" else "Vierge" }
      val statusText = if (slot.status == SlotRunStatus.COOLING_DOWN) {
        "PAUSE ${slot.formattedCooldown}"
      } else {
        slot.status.label
      }
      val bal = if (slot.liveBalanceUsd >= 0.0) String.format("$%.3f", slot.liveBalanceUsd) else ""
      return HudBotDetailItem(
        slotIndex = slot.slotIndex,
        status = slot.status,
        statusText = statusText,
        accountsLine = "PR: $prLabel • IG: $igLabel",
        countersLine = "AB ${slot.followsDone} • LK ${slot.likesDone} • IGN ${slot.skippedCount} • ERR ${slot.errorsCount} • C#${slot.cycleNumber}",
        phaseTelemetryLine = "${slot.phaseLabel} — ${slot.telemetry}".take(84),
        balanceText = bal,
        isRunningOrCooling = slot.isActiveInBackground,
        isPaused = slot.status == SlotRunStatus.PAUSED || slot.status == SlotRunStatus.ALERT,
        isReady = slot.isReady,
      )
    }
  }
}

/**
 * Draggable floating HUD for PR-Turbo supporting Solo mode and 2-level expandable
 * Multi-Compte monitoring:
 *  - Level 0 ([HudExpandLevel.COLLAPSED]): compact header pill
 *  - Level 1 ([HudExpandLevel.GLOBAL_SIMPLE]): global totals across all bots + N1..N4 chips
 *  - Level 2 ([HudExpandLevel.PER_BOT_DETAILS]): scrollable per-bot cards (accounts, balance, telemetry, controls)
 */
class FloatingCounterOverlay(private val context: Context) {

  private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
  private val mainHandler = Handler(Looper.getMainLooper())

  private var rootView: LinearLayout? = null
  private var bodyContainer: LinearLayout? = null
  private var globalSection: LinearLayout? = null
  private var detailsSection: LinearLayout? = null
  private var detailsCardsContainer: LinearLayout? = null
  private var expandToDetailsBtn: TextView? = null
  private var compactGlobalText: TextView? = null
  private var statusDot: View? = null
  private var titleText: TextView? = null
  private var phaseText: TextView? = null
  private var telemetryText: TextView? = null
  private var followsText: TextView? = null
  private var likesText: TextView? = null
  private var skippedText: TextView? = null
  private var errorsText: TextView? = null
  private var slotsRow: LinearLayout? = null
  private var slotBadges: List<TextView> = emptyList()
  private var playPauseBtn: TextView? = null
  private var expandCycleBtn: TextView? = null

  private var expandLevel = HudExpandLevel.GLOBAL_SIMPLE
  private var isShowing = false
  private var lastModel: HudPresentationModel? = null

  fun syncWithState(
    state: AutomationState,
    multiState: MultiAccountHubState = MultiAccountHubState(),
  ) {
    mainHandler.post {
      val canDraw = Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)
      val multiActive = multiState.isAnySlotRunning
      val hiddenInsideOwnApp = (state.hideOverlayInsideApp && state.isAppInForeground) || state.isInPipMode
      val shouldShow = canDraw &&
        !hiddenInsideOwnApp &&
        (state.isRunning || multiActive || (state.showOverlayWhenIdle && !state.isHudClosedByUser && (state.useEmbeddedInstagram || state.isAccessibilityEnabled)))

      if (!shouldShow) {
        hideInternal()
        return@post
      }
      if (!isShowing) showInternal()
      updateViews(state, multiState)
    }
  }

  fun hide() {
    mainHandler.post { hideInternal() }
  }

  private fun dp(value: Int): Int = (value * context.resources.displayMetrics.density).toInt()

  private fun roundedBg(fillHex: String, strokeHex: String? = null, radiusDp: Int = 14, strokeDp: Int = 1): GradientDrawable =
    GradientDrawable().apply {
      setColor(Color.parseColor(fillHex))
      cornerRadius = dp(radiusDp).toFloat()
      if (strokeHex != null) setStroke(dp(strokeDp), Color.parseColor(strokeHex))
    }

  @SuppressLint("ClickableViewAccessibility")
  private fun showInternal() {
    if (isShowing) return
    val lpType =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
      else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE

    val params = WindowManager.LayoutParams(
      WindowManager.LayoutParams.WRAP_CONTENT,
      WindowManager.LayoutParams.WRAP_CONTENT,
      lpType,
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
      PixelFormat.TRANSLUCENT,
    ).apply {
      gravity = Gravity.TOP or Gravity.START
      x = dp(12)
      y = dp(92)
    }

    val root = LinearLayout(context).apply {
      orientation = LinearLayout.VERTICAL
      background = roundedBg("#F50F172A", "#22D3EE", radiusDp = 16, strokeDp = 1)
      setPadding(dp(10), dp(8), dp(10), dp(8))
      elevation = dp(8).toFloat()
    }

    val header = LinearLayout(context).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
    }

    val dot = View(context).apply {
      background = roundedBg("#64748B", radiusDp = 99)
      layoutParams = LinearLayout.LayoutParams(dp(9), dp(9)).apply { rightMargin = dp(6) }
    }
    statusDot = dot

    val title = TextView(context).apply {
      text = "PR-Turbo"
      setTextColor(Color.WHITE)
      textSize = 12f
      setTypeface(null, Typeface.BOLD)
      maxLines = 1
      ellipsize = TextUtils.TruncateAt.END
      layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
        rightMargin = dp(8)
      }
    }
    titleText = title

    val playBtn = chipButton("▶", "#0891B2") {
      if (lastModel?.isMultiMode == true) {
        val m = MultiSlotCoordinator.state.value
        if (m.runningSlotsCount > 0) MultiSlotCoordinator.pauseAllSlots() else MultiSlotCoordinator.resumeAllSlots()
      } else {
        ServiceControlBridge.onPauseToggled?.invoke() ?: AutomationCoordinator.togglePause()
      }
    }
    playPauseBtn = playBtn

    val stopBtn = chipButton("■", "#DC2626") {
      if (lastModel?.isMultiMode == true) {
        MultiSlotCoordinator.stopAllSlots()
      } else {
        ServiceControlBridge.onStopRequested?.invoke() ?: AutomationCoordinator.stopAutomation("Arrêt depuis HUD")
      }
    }

    val browserBtn = chipButton("↩", "#059669") {
      ServiceControlBridge.onReturnToBrowserRequested?.invoke()
        ?: AutomationConfig.bringPrTurboToFront(context)
    }
    val expandBtn = chipButton("▾", "#334155") { cycleExpandLevel() }
    expandCycleBtn = expandBtn
    val closeBtn = chipButton("×", "#475569") { AutomationCoordinator.setHudClosedByUser(true) }

    header.addView(dot)
    header.addView(title)
    header.addView(playBtn)
    header.addView(stopBtn)
    header.addView(browserBtn)
    header.addView(expandBtn)
    header.addView(closeBtn)

    val body = LinearLayout(context).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(0, dp(6), 0, 0)
    }
    bodyContainer = body

    // LEVEL 1: Global (simple) view of all bots
    val globalBox = LinearLayout(context).apply {
      orientation = LinearLayout.VERTICAL
    }
    globalSection = globalBox

    val statsRow = LinearLayout(context).apply {
      orientation = LinearLayout.HORIZONTAL
    }
    followsText = statPill(statsRow, "AB", "0", "#0891B2")
    likesText = statPill(statsRow, "LK", "0", "#059669")
    skippedText = statPill(statsRow, "IGN", "0", "#D97706")
    errorsText = statPill(statsRow, "ERR", "0", "#DC2626")

    val multiRow = LinearLayout(context).apply {
      orientation = LinearLayout.HORIZONTAL
      setPadding(0, dp(5), 0, 0)
      visibility = View.GONE
    }
    slotsRow = multiRow
    slotBadges = (1..MultiAccountHubState.MAX_SLOTS).map { idx ->
      TextView(context).apply {
        text = "N$idx"
        setTextColor(Color.WHITE)
        textSize = 10f
        setTypeface(null, Typeface.BOLD)
        gravity = Gravity.CENTER
        background = roundedBg("#1E293B", "#334155", radiusDp = 8, strokeDp = 1)
        setPadding(dp(7), dp(3), dp(7), dp(3))
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
          rightMargin = dp(4)
        }
        setOnClickListener { MultiSlotCoordinator.startOrToggleSlot(idx) }
      }.also { multiRow.addView(it) }
    }

    val phase = TextView(context).apply {
      text = "Prêt"
      setTextColor(Color.parseColor("#22D3EE"))
      textSize = 11f
      setTypeface(null, Typeface.BOLD)
      setPadding(0, dp(5), 0, 0)
    }
    phaseText = phase

    val telemetry = TextView(context).apply {
      text = "Connecte-toi puis Play"
      setTextColor(Color.parseColor("#CBD5E1"))
      textSize = 10f
      maxLines = 2
      setPadding(0, dp(2), 0, 0)
    }
    telemetryText = telemetry

    val openDetailsPill = TextView(context).apply {
      text = "▾ À propos de chaque bot (N1–N4)"
      setTextColor(Color.parseColor("#67E8F9"))
      textSize = 10f
      setTypeface(null, Typeface.BOLD)
      gravity = Gravity.CENTER
      background = roundedBg("#164E63", "#0891B2", radiusDp = 8, strokeDp = 1)
      setPadding(dp(8), dp(5), dp(8), dp(5))
      layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
        topMargin = dp(6)
      }
      setOnClickListener { setExpandLevel(HudExpandLevel.PER_BOT_DETAILS) }
    }
    expandToDetailsBtn = openDetailsPill

    globalBox.addView(statsRow)
    globalBox.addView(multiRow)
    globalBox.addView(phase)
    globalBox.addView(telemetry)
    globalBox.addView(openDetailsPill)

    // LEVEL 2: Per-bot detailed cards (scrollable, bounded height)
    val detailsBox = LinearLayout(context).apply {
      orientation = LinearLayout.VERTICAL
      visibility = View.GONE
    }
    detailsSection = detailsBox

    val compactBar = TextView(context).apply {
      text = "Global : 0 ab. • 0 lk"
      setTextColor(Color.parseColor("#E2E8F0"))
      textSize = 10f
      setTypeface(null, Typeface.BOLD)
      background = roundedBg("#1E293B", "#334155", radiusDp = 8, strokeDp = 1)
      setPadding(dp(8), dp(5), dp(8), dp(5))
      layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
        bottomMargin = dp(6)
      }
    }
    compactGlobalText = compactBar

    val cardsList = LinearLayout(context).apply {
      orientation = LinearLayout.VERTICAL
    }
    detailsCardsContainer = cardsList

    val maxCardsHeightPx = (context.resources.displayMetrics.heightPixels * 0.36f).toInt().coerceIn(dp(180), dp(300))
    val maxWidthPx = (context.resources.displayMetrics.widthPixels * 0.84f).toInt().coerceIn(dp(250), dp(320))
    val scrollView = ScrollView(context).apply {
      layoutParams = LinearLayout.LayoutParams(maxWidthPx, maxCardsHeightPx)
      isVerticalScrollBarEnabled = true
      addView(cardsList)
    }

    val backToGlobalPill = TextView(context).apply {
      text = "▴ Vue globale simple"
      setTextColor(Color.parseColor("#CBD5E1"))
      textSize = 10f
      setTypeface(null, Typeface.BOLD)
      gravity = Gravity.CENTER
      background = roundedBg("#1E293B", "#475569", radiusDp = 8, strokeDp = 1)
      setPadding(dp(8), dp(5), dp(8), dp(5))
      layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
        topMargin = dp(6)
      }
      setOnClickListener { setExpandLevel(HudExpandLevel.GLOBAL_SIMPLE) }
    }

    detailsBox.addView(compactBar)
    detailsBox.addView(scrollView)
    detailsBox.addView(backToGlobalPill)

    body.addView(globalBox)
    body.addView(detailsBox)

    root.addView(header)
    root.addView(body)

    var initX = 0
    var initY = 0
    var touchX = 0f
    var touchY = 0f
    var dragging = false
    header.setOnTouchListener { _, event ->
      when (event.actionMasked) {
        MotionEvent.ACTION_DOWN -> {
          initX = params.x
          initY = params.y
          touchX = event.rawX
          touchY = event.rawY
          dragging = false
          true
        }
        MotionEvent.ACTION_MOVE -> {
          val dx = (event.rawX - touchX).toInt()
          val dy = (event.rawY - touchY).toInt()
          if (abs(dx) > 6 || abs(dy) > 6) dragging = true
          params.x = (initX + dx).coerceAtLeast(0)
          params.y = (initY + dy).coerceAtLeast(0)
          runCatching { windowManager.updateViewLayout(root, params) }
          true
        }
        MotionEvent.ACTION_UP -> {
          if (!dragging) cycleExpandLevel()
          true
        }
        else -> false
      }
    }

    runCatching {
      windowManager.addView(root, params)
      rootView = root
      isShowing = true
      applyExpandLevelVisibility()
    }.onFailure { err ->
      CrashLogStore.recordThrowable("HUD_ADD_VIEW", err)
    }
  }

  private fun chipButton(label: String, colorHex: String, onClick: () -> Unit): TextView =
    TextView(context).apply {
      text = label
      setTextColor(Color.WHITE)
      textSize = 12f
      setTypeface(null, Typeface.BOLD)
      gravity = Gravity.CENTER
      background = roundedBg(colorHex, radiusDp = 8)
      layoutParams = LinearLayout.LayoutParams(dp(26), dp(26)).apply { leftMargin = dp(4) }
      setOnClickListener { onClick() }
    }

  private fun statPill(parent: LinearLayout, label: String, initial: String, accentHex: String): TextView {
    val box = LinearLayout(context).apply {
      orientation = LinearLayout.VERTICAL
      gravity = Gravity.CENTER
      background = roundedBg("#1E293B", "#334155", radiusDp = 8, strokeDp = 1)
      setPadding(dp(7), dp(3), dp(7), dp(3))
      layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
        rightMargin = dp(4)
      }
    }
    val lbl = TextView(context).apply {
      text = label
      setTextColor(Color.parseColor(accentHex))
      textSize = 9f
      setTypeface(null, Typeface.BOLD)
    }
    val value = TextView(context).apply {
      text = initial
      setTextColor(Color.WHITE)
      textSize = 12f
      setTypeface(null, Typeface.BOLD)
    }
    box.addView(lbl)
    box.addView(value)
    parent.addView(box)
    return value
  }

  private fun cycleExpandLevel() {
    val isMulti = lastModel?.isMultiMode == true || lastModel?.showSlotBadges == true
    setExpandLevel(HudPresentationModel.nextLevel(expandLevel, isMulti))
  }

  private fun setExpandLevel(level: HudExpandLevel) {
    expandLevel = level
    applyExpandLevelVisibility()
    lastModel?.let { model ->
      if (expandLevel == HudExpandLevel.PER_BOT_DETAILS) {
        rebuildPerBotCards(model)
      }
    }
  }

  private fun applyExpandLevelVisibility() {
    val isMulti = lastModel?.isMultiMode == true || lastModel?.showSlotBadges == true
    if (expandLevel == HudExpandLevel.PER_BOT_DETAILS && !isMulti) {
      expandLevel = HudExpandLevel.GLOBAL_SIMPLE
    }
    when (expandLevel) {
      HudExpandLevel.COLLAPSED -> {
        bodyContainer?.visibility = View.GONE
        expandCycleBtn?.text = "+"
      }
      HudExpandLevel.GLOBAL_SIMPLE -> {
        bodyContainer?.visibility = View.VISIBLE
        globalSection?.visibility = View.VISIBLE
        detailsSection?.visibility = View.GONE
        expandCycleBtn?.text = if (isMulti) "▾" else "–"
      }
      HudExpandLevel.PER_BOT_DETAILS -> {
        bodyContainer?.visibility = View.VISIBLE
        globalSection?.visibility = View.GONE
        detailsSection?.visibility = View.VISIBLE
        expandCycleBtn?.text = "▴"
      }
    }
  }

  private fun updateViews(state: AutomationState, multiState: MultiAccountHubState) {
    val model = HudPresentationModel.from(state, multiState)
    lastModel = model

    statusDot?.background = roundedBg(model.dotColorHex, radiusDp = 99)
    titleText?.text = model.headerTitle
    playPauseBtn?.text = if (model.isPlaying) "⏸" else "▶"
    playPauseBtn?.background = roundedBg(if (model.isPlaying) "#D97706" else "#0891B2", radiusDp = 8)

    followsText?.text = model.totalFollows.toString()
    likesText?.text = model.totalLikes.toString()
    skippedText?.text = model.totalSkipped.toString()
    errorsText?.text = model.totalErrors.toString()
    phaseText?.text = model.globalPhaseLine
    telemetryText?.text = model.globalTelemetryLine
    compactGlobalText?.text = model.compactGlobalBarText
    expandToDetailsBtn?.visibility = if (model.showSlotBadges || model.isMultiMode) View.VISIBLE else View.GONE

    slotsRow?.visibility = if (model.showSlotBadges) View.VISIBLE else View.GONE
    if (model.showSlotBadges) {
      multiState.slots.forEachIndexed { idx, slot ->
        val badge = slotBadges.getOrNull(idx) ?: return@forEachIndexed
        val (fill, stroke) = slotColorsHex(slot.status)
        badge.background = roundedBg(fill, stroke, radiusDp = 8, strokeDp = 1)
        badge.text = when (slot.status) {
          SlotRunStatus.COOLING_DOWN -> "N${slot.slotIndex} ${slot.formattedCooldown}"
          SlotRunStatus.RUNNING -> "N${slot.slotIndex}:${slot.followsDone + slot.likesDone}"
          SlotRunStatus.READY -> "N${slot.slotIndex}✓"
          else -> "N${slot.slotIndex}"
        }
      }
    }

    applyExpandLevelVisibility()
    if (expandLevel == HudExpandLevel.PER_BOT_DETAILS) {
      rebuildPerBotCards(model)
    }
  }

  private fun rebuildPerBotCards(model: HudPresentationModel) {
    val container = detailsCardsContainer ?: return
    container.removeAllViews()
    model.botDetails.forEach { item ->
      val (fill, stroke) = slotColorsHex(item.status)
      val card = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = roundedBg("#111C2D", stroke, radiusDp = 10, strokeDp = 1)
        setPadding(dp(8), dp(7), dp(8), dp(7))
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
          bottomMargin = dp(6)
        }
      }

      val topRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
      }

      val badge = TextView(context).apply {
        text = "N${item.slotIndex} • ${item.statusText}"
        setTextColor(Color.WHITE)
        textSize = 10f
        setTypeface(null, Typeface.BOLD)
        background = roundedBg(fill, stroke, radiusDp = 6, strokeDp = 1)
        setPadding(dp(6), dp(2), dp(6), dp(2))
      }

      val balView = TextView(context).apply {
        text = if (item.balanceText.isNotBlank()) " ${item.balanceText}" else ""
        setTextColor(Color.parseColor("#34D399"))
        textSize = 10f
        setTypeface(null, Typeface.BOLD)
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
          leftMargin = dp(6)
        }
      }

      val slotPlayBtn = TextView(context).apply {
        text = if (item.isRunningOrCooling) "⏸" else "▶"
        setTextColor(Color.WHITE)
        textSize = 10f
        setTypeface(null, Typeface.BOLD)
        gravity = Gravity.CENTER
        background = roundedBg(if (item.isRunningOrCooling) "#D97706" else "#0891B2", radiusDp = 6)
        layoutParams = LinearLayout.LayoutParams(dp(24), dp(22)).apply { leftMargin = dp(4) }
        isEnabled = item.isReady || item.isRunningOrCooling || item.isPaused
        setOnClickListener { MultiSlotCoordinator.startOrToggleSlot(item.slotIndex) }
      }

      val slotStopBtn = TextView(context).apply {
        text = "■"
        setTextColor(Color.WHITE)
        textSize = 10f
        setTypeface(null, Typeface.BOLD)
        gravity = Gravity.CENTER
        background = roundedBg("#DC2626", radiusDp = 6)
        layoutParams = LinearLayout.LayoutParams(dp(24), dp(22)).apply { leftMargin = dp(4) }
        setOnClickListener { MultiSlotCoordinator.stopSlot(item.slotIndex) }
      }

      topRow.addView(badge)
      topRow.addView(balView)
      topRow.addView(slotPlayBtn)
      topRow.addView(slotStopBtn)

      val accountsView = TextView(context).apply {
        text = item.accountsLine
        setTextColor(Color.parseColor("#E2E8F0"))
        textSize = 10f
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        setPadding(0, dp(4), 0, 0)
      }

      val countersView = TextView(context).apply {
        text = item.countersLine
        setTextColor(Color.parseColor("#67E8F9"))
        textSize = 10f
        setTypeface(null, Typeface.BOLD)
        setPadding(0, dp(2), 0, 0)
      }

      val telemetryView = TextView(context).apply {
        text = item.phaseTelemetryLine
        setTextColor(Color.parseColor("#94A3B8"))
        textSize = 9.5f
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
        setPadding(0, dp(2), 0, 0)
      }

      card.addView(topRow)
      card.addView(accountsView)
      card.addView(countersView)
      card.addView(telemetryView)
      container.addView(card)
    }
  }

  private fun slotColorsHex(status: SlotRunStatus): Pair<String, String> = when (status) {
    SlotRunStatus.RUNNING -> "#064E3B" to "#10B981"
    SlotRunStatus.COOLING_DOWN -> "#451A03" to "#F59E0B"
    SlotRunStatus.PAUSED -> "#451A03" to "#D97706"
    SlotRunStatus.ALERT -> "#450A0A" to "#EF4444"
    SlotRunStatus.READY -> "#1E293B" to "#22D3EE"
    else -> "#0F172A" to "#334155"
  }

  private fun hideInternal() {
    val view = rootView
    if (view != null && isShowing) {
      runCatching { windowManager.removeView(view) }
    }
    rootView = null
    bodyContainer = null
    globalSection = null
    detailsSection = null
    detailsCardsContainer = null
    expandToDetailsBtn = null
    compactGlobalText = null
    slotsRow = null
    slotBadges = emptyList()
    isShowing = false
  }
}
