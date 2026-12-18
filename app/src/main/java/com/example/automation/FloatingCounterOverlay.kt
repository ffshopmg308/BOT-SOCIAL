package com.example.automation

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

/**
 * Clean white & vibrant orange floating HUD inspired by AFree.
 * Anchored top-left by default so the right-rail Like heart & top-right refresh button remain completely clear.
 */
class FloatingCounterOverlay(
  private val serviceContext: Context,
  private val onTogglePauseClick: () -> Unit,
  private val onStopClick: () -> Unit = {},
  private val onCloseClick: () -> Unit = {},
) {
  private var activeWindowManager: WindowManager? = null
  private var containerView: LinearLayout? = null
  private var statusDot: View? = null
  private var titleText: TextView? = null
  private var expandButton: TextView? = null
  private var stopButton: TextView? = null
  private var actionButton: TextView? = null
  private var closeButton: TextView? = null

  private var metricsRow: LinearLayout? = null
  private var likesValueText: TextView? = null
  private var skippedValueText: TextView? = null
  private var scrollsValueText: TextView? = null

  private var expandedContainer: LinearLayout? = null
  private var phaseValueText: TextView? = null
  private var heartBadgeText: TextView? = null
  private var telemetryText: TextView? = null

  private var layoutParams: WindowManager.LayoutParams? = null
  private var isAttached = false
  private var isUsingAppOverlayType = false
  private var hasCompletedFirstAttach = false
  private var attachIssuedTimeMs = 0L
  private var lastAttachFailureTimeMs = 0L
  private var isExpanded = true
  private var lastState: AutomationState? = null
  private val mainHandler = Handler(Looper.getMainLooper())

  private inline fun runOnMainThread(crossinline block: () -> Unit) {
    if (Looper.myLooper() == Looper.getMainLooper()) block() else mainHandler.post { block() }
  }

  private fun dp(value: Int): Int =
    TypedValue.applyDimension(
      TypedValue.COMPLEX_UNIT_DIP,
      value.toFloat(),
      serviceContext.resources.displayMetrics,
    ).toInt()

  private fun isWindowStillAlive(): Boolean {
    val view = containerView ?: return false
    if (!isAttached) return false
    if (view.isAttachedToWindow) return true
    return !hasCompletedFirstAttach && (System.currentTimeMillis() - attachIssuedTimeMs) < ATTACH_GRACE_MS
  }

  private fun resolveDisplayContext(): Context =
    runCatching {
      val dm = serviceContext.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
      val display = dm?.getDisplay(Display.DEFAULT_DISPLAY)
      if (display != null) serviceContext.createDisplayContext(display) else serviceContext
    }.getOrDefault(serviceContext)

  private fun buildWindowHostCandidates(canAppOverlay: Boolean): List<Triple<Context, WindowManager, Int>> {
    val candidates = mutableListOf<Triple<Context, WindowManager, Int>>()
    if (canAppOverlay && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val overlayType = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val winCtx = runCatching { resolveDisplayContext().createWindowContext(overlayType, null) }.getOrNull()
        val winWm = winCtx?.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        if (winCtx != null && winWm != null) candidates.add(Triple(winCtx, winWm, overlayType))
      }
      val directWm = serviceContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
      if (directWm != null) candidates.add(Triple(serviceContext, directWm, overlayType))
    }
    val accWm = serviceContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
    if (accWm != null) {
      candidates.add(Triple(serviceContext, accWm, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY))
    }
    return candidates
  }

  fun show() {
    runOnMainThread {
      if (isWindowStillAlive()) return@runOnMainThread
      if (isAttached || containerView != null) detach()
      val now = System.currentTimeMillis()
      if (lastAttachFailureTimeMs > 0L && (now - lastAttachFailureTimeMs) < 3_000L) return@runOnMainThread

      val canAppOverlay = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && Settings.canDrawOverlays(serviceContext)
      for ((uiCtx, wm, overlayType) in buildWindowHostCandidates(canAppOverlay)) {
        if (tryAttachOverlay(uiCtx, wm, overlayType).isSuccess) {
          isUsingAppOverlayType = overlayType != WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
          lastAttachFailureTimeMs = 0L
          return@runOnMainThread
        }
      }
      lastAttachFailureTimeMs = now
    }
  }

  @SuppressLint("ClickableViewAccessibility")
  private fun tryAttachOverlay(uiCtx: Context, wm: WindowManager, overlayType: Int): Result<Unit> {
    val root =
      LinearLayout(uiCtx).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(11), dp(9), dp(11), dp(9))
        background =
          GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(18).toFloat()
            setColor(Color.parseColor("#FAFFFFFF"))
            setStroke(dp(2), Color.parseColor("#FF7A00"))
          }
        elevation = dp(14).toFloat()
      }

    // Header row
    val headerRow =
      LinearLayout(uiCtx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
      }

    val dot =
      View(uiCtx).apply {
        val sz = dp(8)
        layoutParams = LinearLayout.LayoutParams(sz, sz).apply { marginEnd = dp(6) }
        background = GradientDrawable().apply {
          shape = GradientDrawable.OVAL
          setColor(Color.parseColor("#9CA3AF"))
        }
      }

    val title =
      TextView(uiCtx).apply {
        text = "♥ A-Easy-Bot"
        setTextColor(Color.parseColor("#18181B"))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        maxLines = 1
        setSingleLine(true)
        ellipsize = TextUtils.TruncateAt.END
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
          marginEnd = dp(4)
        }
      }

    val collapseBtn = makeHudButton(uiCtx, if (isExpanded) "−" else "+", "#FFF3E6", "#E06800") {
      isExpanded = !isExpanded
      expandedContainer?.visibility = if (isExpanded) View.VISIBLE else View.GONE
      expandButton?.text = if (isExpanded) "−" else "+"
    }

    val stopBtn = makeHudButton(uiCtx, "■", "#FDECE9", "#D94B38") { onStopClick() }

    val actionBtn = makeHudButton(uiCtx, "▶", "#FF7A00", "#FFFFFF", minWidthDp = 34) {
      onTogglePauseClick()
    }

    val closeBtn = makeHudButton(uiCtx, "✕", "#F4F4F5", "#6B7280") { onCloseClick() }

    headerRow.addView(dot)
    headerRow.addView(title)
    headerRow.addView(actionBtn)
    headerRow.addView(stopBtn)
    headerRow.addView(collapseBtn)
    headerRow.addView(closeBtn)

    // Compact metric pills row
    val metrics =
      LinearLayout(uiCtx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(
          LinearLayout.LayoutParams.MATCH_PARENT,
          LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(7) }
      }

    val (likeChip, likeVal) = makeMetricChip(uiCtx, "LIKÉS", "0", "#FFF3E6", "#E06800")
    val (skipChip, skipVal) = makeMetricChip(uiCtx, "DÉJÀ", "0", "#ECFDF5", "#1B8A5A")
    val (scrollChip, scrollVal) = makeMetricChip(uiCtx, "SCROLL", "0", "#F4F4F5", "#18181B")

    metrics.addView(likeChip)
    metrics.addView(skipChip)
    metrics.addView(scrollChip)

    // Expanded details
    val expanded =
      LinearLayout(uiCtx).apply {
        orientation = LinearLayout.VERTICAL
        visibility = if (isExpanded) View.VISIBLE else View.GONE
        layoutParams = LinearLayout.LayoutParams(
          LinearLayout.LayoutParams.MATCH_PARENT,
          LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(6) }
      }

    val divider =
      View(uiCtx).apply {
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)).apply {
          bottomMargin = dp(5)
        }
        setBackgroundColor(Color.parseColor("#ECECEF"))
      }

    val infoRow =
      LinearLayout(uiCtx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
      }

    val phaseText =
      TextView(uiCtx).apply {
        text = "PRÊT"
        setTextColor(Color.parseColor("#18181B"))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
      }

    val heartBadge =
      TextView(uiCtx).apply {
        text = "● Cœur"
        setTextColor(Color.parseColor("#6B7280"))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.0f)
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        setPadding(dp(7), dp(2), dp(7), dp(2))
        background = GradientDrawable().apply {
          shape = GradientDrawable.RECTANGLE
          cornerRadius = dp(99).toFloat()
          setColor(Color.parseColor("#F4F4F5"))
        }
      }

    infoRow.addView(phaseText)
    infoRow.addView(heartBadge)

    val telemetry =
      TextView(uiCtx).apply {
        text = "Prêt — ouvre AFree puis appuie sur Play"
        setTextColor(Color.parseColor("#6B7280"))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.0f)
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
        layoutParams = LinearLayout.LayoutParams(
          LinearLayout.LayoutParams.MATCH_PARENT,
          LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(4) }
      }

    expanded.addView(divider)
    expanded.addView(infoRow)
    expanded.addView(telemetry)

    root.addView(headerRow)
    root.addView(metrics)
    root.addView(expanded)

    val params =
      WindowManager.LayoutParams(
        dp(224),
        WindowManager.LayoutParams.WRAP_CONTENT,
        overlayType,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT,
      ).apply {
        gravity = Gravity.TOP or Gravity.START
        x = dp(12)
        y = dp(76)
      }

    // Smooth dragging anywhere on the card header/body
    var initialX = 0
    var initialY = 0
    var initialTouchX = 0f
    var initialTouchY = 0f
    var dragging = false
    root.setOnTouchListener { _, event ->
      when (event.actionMasked) {
        MotionEvent.ACTION_DOWN -> {
          initialX = params.x
          initialY = params.y
          initialTouchX = event.rawX
          initialTouchY = event.rawY
          dragging = false
          true
        }
        MotionEvent.ACTION_MOVE -> {
          val dx = (event.rawX - initialTouchX).toInt()
          val dy = (event.rawY - initialTouchY).toInt()
          if (abs(dx) > 6 || abs(dy) > 6) dragging = true
          if (dragging) {
            params.x = (initialX + dx).coerceAtLeast(0)
            params.y = (initialY + dy).coerceAtLeast(dp(24))
            runCatching { wm.updateViewLayout(root, params) }
          }
          true
        }
        else -> false
      }
    }

    root.addOnAttachStateChangeListener(
      object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) {
          hasCompletedFirstAttach = true
        }
        override fun onViewDetachedFromWindow(v: View) {
          if (containerView === v) isAttached = false
        }
      },
    )

    val result = runCatching { wm.addView(root, params) }
    if (result.isSuccess) {
      activeWindowManager = wm
      containerView = root
      statusDot = dot
      titleText = title
      expandButton = collapseBtn
      stopButton = stopBtn
      actionButton = actionBtn
      closeButton = closeBtn
      metricsRow = metrics
      likesValueText = likeVal
      skippedValueText = skipVal
      scrollsValueText = scrollVal
      expandedContainer = expanded
      phaseValueText = phaseText
      heartBadgeText = heartBadge
      telemetryText = telemetry
      layoutParams = params
      isAttached = true
      hasCompletedFirstAttach = false
      attachIssuedTimeMs = System.currentTimeMillis()
      lastState?.let { applyState(it) }
    }
    return result
  }

  private fun makeHudButton(
    ctx: Context,
    label: String,
    bgHex: String,
    fgHex: String,
    minWidthDp: Int = 26,
    onClick: () -> Unit,
  ): TextView =
    TextView(ctx).apply {
      text = label
      gravity = Gravity.CENTER
      setTextColor(Color.parseColor(fgHex))
      setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
      typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
      setPadding(dp(7), dp(4), dp(7), dp(4))
      minWidth = dp(minWidthDp)
      background = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(9).toFloat()
        setColor(Color.parseColor(bgHex))
      }
      layoutParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT,
        LinearLayout.LayoutParams.WRAP_CONTENT,
      ).apply { marginStart = dp(4) }
      setOnClickListener { onClick() }
    }

  private fun makeMetricChip(
    ctx: Context,
    label: String,
    initialValue: String,
    bgHex: String,
    valueHex: String,
  ): Pair<LinearLayout, TextView> {
    val box =
      LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(6), dp(4), dp(6), dp(4))
        background = GradientDrawable().apply {
          shape = GradientDrawable.RECTANGLE
          cornerRadius = dp(10).toFloat()
          setColor(Color.parseColor(bgHex))
        }
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
          marginEnd = dp(4)
        }
      }
    val lbl = TextView(ctx).apply {
      text = label
      setTextColor(Color.parseColor("#6B7280"))
      setTextSize(TypedValue.COMPLEX_UNIT_SP, 7.5f)
      typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    val value = TextView(ctx).apply {
      text = initialValue
      setTextColor(Color.parseColor(valueHex))
      setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
      typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    box.addView(lbl)
    box.addView(value)
    return box to value
  }

  fun ensureVisibleIfAllowed(state: AutomationState) {
    val shouldShow = state.isRunning || (state.showOverlayWhenIdle && !state.isHudClosedByUser)
    if (shouldShow) show() else detach()
  }

  fun update(state: AutomationState) {
    lastState = state
    runOnMainThread {
      val shouldShow = state.isRunning || (state.showOverlayWhenIdle && !state.isHudClosedByUser)
      if (!shouldShow) {
        detach()
        return@runOnMainThread
      }
      if (!isWindowStillAlive()) show()
      applyState(state)
    }
  }

  private fun applyState(state: AutomationState) {
    val dotColor =
      when {
        state.phase == AutomationPhase.ERROR -> "#D94B38"
        state.isRunning && !state.isPaused -> "#1B8A5A"
        state.isRunning && state.isPaused -> "#FF7A00"
        else -> "#9CA3AF"
      }
    (statusDot?.background as? GradientDrawable)?.setColor(Color.parseColor(dotColor))

    actionButton?.text = if (state.isRunning && !state.isPaused) "⏸" else "▶"
    stopButton?.visibility = if (state.isRunning) View.VISIBLE else View.GONE

    likesValueText?.text = state.likesCount.toString()
    skippedValueText?.text = state.alreadyLikedSkippedCount.toString()
    scrollsValueText?.text = state.scrollsCount.toString()

    phaseValueText?.text =
      when {
        !state.isRunning -> "PRÊT"
        state.phase == AutomationPhase.TARGET_REACHED -> "OBJECTIF OK"
        state.phase == AutomationPhase.COOLING_DOWN && state.cooldownRemainingSec > 0 ->
          "PAUSE ${state.cooldownRemainingSec}s"
        state.isPaused -> "PAUSE"
        else -> state.phase.label
      }

    val (badgeText, badgeBg, badgeFg) =
      when (state.lastHeartStatus) {
        HeartColorStatus.LIKED_ORANGE ->
          Triple("● Orange ${(state.lastHeartOrangeRatio * 100).toInt()}%", "#FFF3E6", "#E06800")
        HeartColorStatus.UNLIKED_DARK ->
          Triple("○ Non liké", "#F4F4F5", "#374151")
        HeartColorStatus.UNKNOWN ->
          Triple("• Analyse", "#F4F4F5", "#6B7280")
      }
    heartBadgeText?.text = badgeText
    heartBadgeText?.setTextColor(Color.parseColor(badgeFg))
    (heartBadgeText?.background as? GradientDrawable)?.setColor(Color.parseColor(badgeBg))

    telemetryText?.text = state.hudTelemetry
  }

  fun detach() {
    runOnMainThread {
      val root = containerView
      val wm = activeWindowManager
      if (root != null && wm != null) {
        runCatching { wm.removeViewImmediate(root) }
      }
      containerView = null
      activeWindowManager = null
      layoutParams = null
      isAttached = false
      hasCompletedFirstAttach = false
    }
  }

  companion object {
    private const val ATTACH_GRACE_MS = 1_500L
  }
}
