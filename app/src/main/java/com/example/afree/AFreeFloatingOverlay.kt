package com.example.afree

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

/**
 * Compact, draggable floating pill HUD positioned top-left by default so it NEVER overlaps
 * AFree's right-side Shorts heart button or Video Detail Like pill!
 */
class AFreeFloatingOverlay(
  private val context: Context,
  private val useAccessibilityOverlay: Boolean,
) {
  private val mainHandler = Handler(Looper.getMainLooper())
  private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
  private var rootView: LinearLayout? = null
  private var dotView: View? = null
  private var modeChip: TextView? = null
  private var statsText: TextView? = null
  private var toggleBtn: TextView? = null
  private var layoutParams: WindowManager.LayoutParams? = null
  private var attached = false

  private fun dp(value: Int): Int =
    TypedValue.applyDimension(
      TypedValue.COMPLEX_UNIT_DIP,
      value.toFloat(),
      context.resources.displayMetrics,
    ).toInt()

  @SuppressLint("ClickableViewAccessibility")
  fun show(state: AFreeState) {
    mainHandler.post {
      if (attached) {
        update(state)
        return@post
      }
      if (!useAccessibilityOverlay && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) {
        return@post
      }
      val windowType = when {
        useAccessibilityOverlay -> WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O -> WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else -> @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
      }

      val container = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(10), dp(6), dp(6), dp(6))
        background = GradientDrawable().apply {
          setColor(Color.parseColor("#E610141C"))
          cornerRadius = dp(24).toFloat()
          setStroke(dp(1), Color.parseColor("#55FF7A00"))
        }
        elevation = dp(6).toFloat()
      }

      val dot = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(dp(8), dp(8)).apply { marginEnd = dp(6) }
        background = GradientDrawable().apply {
          shape = GradientDrawable.OVAL
          setColor(Color.parseColor("#10B981"))
        }
      }

      val modeLabel = TextView(context).apply {
        setTextColor(Color.parseColor("#FF9A2E"))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
        paint.isFakeBoldText = true
        setPadding(dp(6), dp(3), dp(6), dp(3))
        background = GradientDrawable().apply {
          setColor(Color.parseColor("#33FF7A00"))
          cornerRadius = dp(8).toFloat()
        }
        layoutParams = LinearLayout.LayoutParams(
          LinearLayout.LayoutParams.WRAP_CONTENT,
          LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { marginEnd = dp(7) }
        setOnClickListener {
          val cur = AFreeCoordinator.state.value
          val next = if (cur.mode == AFreeMode.SHORTS) AFreeMode.VIDEOS else AFreeMode.SHORTS
          AFreeCoordinator.setMode(next)
        }
      }

      val stats = TextView(context).apply {
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        paint.isFakeBoldText = true
        layoutParams = LinearLayout.LayoutParams(
          LinearLayout.LayoutParams.WRAP_CONTENT,
          LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { marginEnd = dp(8) }
      }

      val playPause = TextView(context).apply {
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        paint.isFakeBoldText = true
        minWidth = dp(34)
        minHeight = dp(32)
        background = GradientDrawable().apply {
          setColor(Color.parseColor("#FF7A00"))
          cornerRadius = dp(16).toFloat()
        }
        layoutParams = LinearLayout.LayoutParams(dp(34), dp(32)).apply { marginEnd = dp(4) }
        setOnClickListener {
          AFreeCoordinator.togglePause()
        }
      }

      val close = TextView(context).apply {
        text = "✕"
        gravity = Gravity.CENTER
        setTextColor(Color.parseColor("#CBD5E1"))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        paint.isFakeBoldText = true
        minWidth = dp(30)
        minHeight = dp(32)
        setOnClickListener {
          AFreeCoordinator.stop("Contrôle flottant fermé")
          AFreeCoordinator.setShowFloatingOverlay(false)
        }
      }

      container.addView(dot)
      container.addView(modeLabel)
      container.addView(stats)
      container.addView(playPause)
      container.addView(close)

      val lp = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        windowType,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT,
      ).apply {
        gravity = Gravity.TOP or Gravity.START
        x = dp(12)
        y = dp(44)
      }

      var startX = 0
      var startY = 0
      var touchX = 0f
      var touchY = 0f
      var dragging = false
      container.setOnTouchListener { _, ev ->
        when (ev.action) {
          MotionEvent.ACTION_DOWN -> {
            startX = lp.x
            startY = lp.y
            touchX = ev.rawX
            touchY = ev.rawY
            dragging = false
            true
          }
          MotionEvent.ACTION_MOVE -> {
            val dx = (ev.rawX - touchX).toInt()
            val dy = (ev.rawY - touchY).toInt()
            if (abs(dx) > dp(4) || abs(dy) > dp(4)) dragging = true
            if (dragging) {
              lp.x = (startX + dx).coerceAtLeast(0)
              lp.y = (startY + dy).coerceAtLeast(dp(24))
              runCatching { wm.updateViewLayout(container, lp) }
            }
            true
          }
          else -> dragging
        }
      }

      rootView = container
      dotView = dot
      modeChip = modeLabel
      statsText = stats
      toggleBtn = playPause
      layoutParams = lp
      runCatching {
        wm.addView(container, lp)
        attached = true
        update(state)
      }
    }
  }

  fun update(state: AFreeState) {
    mainHandler.post {
      if (!attached) return@post
      val dotColor = when {
        !state.isRunning -> "#64748B"
        state.isPaused -> "#F59E0B"
        state.phase == BotPhase.WAITING_AFREE -> "#38BDF8"
        else -> "#10B981"
      }
      (dotView?.background as? GradientDrawable)?.setColor(Color.parseColor(dotColor))
      modeChip?.text = state.mode.shortLabel
      statsText?.text = "♥ ${state.sessionLikes}  ⏭ ${state.alreadyLikedSkipped}"
      toggleBtn?.text = if (state.isRunning && !state.isPaused) "⏸" else "▶"
    }
  }

  fun hide() {
    mainHandler.post {
      if (!attached) return@post
      rootView?.let { runCatching { wm.removeView(it) } }
      rootView = null
      dotView = null
      modeChip = null
      statsText = null
      toggleBtn = null
      layoutParams = null
      attached = false
    }
  }
}
