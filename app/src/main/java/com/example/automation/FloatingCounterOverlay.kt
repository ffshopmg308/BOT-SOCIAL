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
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

/**
 * Compact draggable floating HUD for PR-Turbo styled in Slate Navy / Electric Cyan / Emerald.
 */
class FloatingCounterOverlay(private val context: Context) {

  private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
  private val mainHandler = Handler(Looper.getMainLooper())

  private var rootView: LinearLayout? = null
  private var bodyContainer: LinearLayout? = null
  private var statusDot: View? = null
  private var titleText: TextView? = null
  private var phaseText: TextView? = null
  private var telemetryText: TextView? = null
  private var followsText: TextView? = null
  private var likesText: TextView? = null
  private var skippedText: TextView? = null
  private var errorsText: TextView? = null
  private var playPauseBtn: TextView? = null
  private var isMinimized = false
  private var isShowing = false
  private var layoutParams: WindowManager.LayoutParams? = null

  fun syncWithState(state: AutomationState) {
    mainHandler.post {
      val canDraw = Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)
      val hiddenInsideOwnApp = (state.hideOverlayInsideApp && state.isAppInForeground) || state.isInPipMode
      val shouldShow = canDraw &&
        !hiddenInsideOwnApp &&
        (state.isRunning || (state.showOverlayWhenIdle && !state.isHudClosedByUser && (state.useEmbeddedInstagram || state.isAccessibilityEnabled)))

      if (!shouldShow) {
        hideInternal()
        return@post
      }
      if (!isShowing) showInternal()
      updateViews(state)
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

    // Header row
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
      layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
        rightMargin = dp(8)
      }
    }
    titleText = title

    val playBtn = chipButton("▶", "#0891B2") { ServiceControlBridge.onPauseToggled?.invoke() }
    playPauseBtn = playBtn

    val stopBtn = chipButton("■", "#DC2626") { ServiceControlBridge.onStopRequested?.invoke() }
    val browserBtn = chipButton("↩", "#059669") { ServiceControlBridge.onReturnToBrowserRequested?.invoke() }
    val minBtn = chipButton("–", "#334155") { toggleMinimize() }
    val closeBtn = chipButton("×", "#475569") { AutomationCoordinator.setHudClosedByUser(true) }

    header.addView(dot)
    header.addView(title)
    header.addView(playBtn)
    header.addView(stopBtn)
    header.addView(browserBtn)
    header.addView(minBtn)
    header.addView(closeBtn)

    // Body container
    val body = LinearLayout(context).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(0, dp(6), 0, 0)
    }
    bodyContainer = body

    val statsRow = LinearLayout(context).apply {
      orientation = LinearLayout.HORIZONTAL
    }
    followsText = statPill(statsRow, "AB", "0", "#0891B2")
    likesText = statPill(statsRow, "LK", "0", "#059669")
    skippedText = statPill(statsRow, "IGN", "0", "#D97706")
    errorsText = statPill(statsRow, "ERR", "0", "#DC2626")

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

    body.addView(statsRow)
    body.addView(phase)
    body.addView(telemetry)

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
          if (!dragging) toggleMinimize()
          true
        }
        else -> false
      }
    }

    runCatching {
      windowManager.addView(root, params)
      rootView = root
      layoutParams = params
      isShowing = true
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
      val lp = LinearLayout.LayoutParams(dp(26), dp(26)).apply { leftMargin = dp(4) }
      layoutParams = lp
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

  private fun toggleMinimize() {
    isMinimized = !isMinimized
    bodyContainer?.visibility = if (isMinimized) View.GONE else View.VISIBLE
  }

  private fun updateViews(state: AutomationState) {
    val dotColor = when {
      state.activeAlert != PageAlertType.NONE -> "#F59E0B"
      state.isRunning && !state.isPaused -> "#10B981"
      state.isRunning && state.isPaused -> "#F59E0B"
      else -> "#64748B"
    }
    statusDot?.background = roundedBg(dotColor, radiusDp = 99)
    titleText?.text = "PR-Turbo • ${state.activeSite.shortLabel}"
    playPauseBtn?.text = if (state.isRunning && !state.isPaused) "⏸" else "▶"
    playPauseBtn?.background = roundedBg(if (state.isRunning && !state.isPaused) "#D97706" else "#0891B2", radiusDp = 8)
    followsText?.text = state.followsDone.toString()
    likesText?.text = state.likesDone.toString()
    skippedText?.text = state.alreadyDoneSkipped.toString()
    errorsText?.text = state.errorsCount.toString()
    phaseText?.text = "${state.phase.label} • ${state.speedPercent}%"
    telemetryText?.text = state.hudTelemetry.take(72)
  }

  private fun hideInternal() {
    val view = rootView
    if (view != null && isShowing) {
      runCatching { windowManager.removeView(view) }
    }
    rootView = null
    bodyContainer = null
    isShowing = false
  }
}
