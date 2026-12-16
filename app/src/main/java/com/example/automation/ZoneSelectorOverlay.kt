package com.example.automation

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

class ZoneSelectorOverlay(
  private val serviceContext: Context,
  private val screenDimensionsProvider: () -> Pair<Int, Int>,
  private val onConfirmZone: (botIndex: Int, zone: BotZoneFraction) -> Unit,
  private val onResetZone: (botIndex: Int) -> BotZoneFraction,
  private val onCancelConfig: () -> Unit,
) {
  private var activeWm: WindowManager? = null
  private var rootView: FrameLayout? = null
  private var layoutParams: WindowManager.LayoutParams? = null
  private var titleText: TextView? = null
  private var dimsText: TextView? = null
  private var currentBotIndex: Int = 0
  private var currentTotalBots: Int = 2
  private var isAttached = false
  private val mainHandler = Handler(Looper.getMainLooper())

  private inline fun runOnMainThread(crossinline block: () -> Unit) {
    if (Looper.myLooper() == Looper.getMainLooper()) block()
    else mainHandler.post { block() }
  }

  private fun dp(value: Int): Int =
    TypedValue.applyDimension(
      TypedValue.COMPLEX_UNIT_DIP,
      value.toFloat(),
      serviceContext.resources.displayMetrics,
    ).toInt()

  fun showForBot(botIndex: Int, totalBots: Int, zone: BotZoneFraction) {
    runOnMainThread {
      currentBotIndex = botIndex
      currentTotalBots = totalBots
      val (screenW, screenH) = screenDimensionsProvider()
      val rect = zone.toPixelRect(screenW, screenH)
      val colorHex = BotZoneFraction.colorHexForBot(botIndex)
      val strokeColor = Color.parseColor(colorHex)

      if (isAttached && rootView != null && layoutParams != null && activeWm != null) {
        val params = layoutParams!!
        params.x = rect.left
        params.y = rect.top
        params.width = rect.width().coerceAtLeast(dp(180))
        params.height = rect.height().coerceAtLeast(dp(200))
        rootView?.background = buildFrameBackground(strokeColor)
        titleText?.setTextColor(strokeColor)
        titleText?.text = "≡ Bot ${botIndex + 1}/$totalBots"
        dimsText?.text = "${params.width}×${params.height}px"
        runCatching { activeWm?.updateViewLayout(rootView, params) }
        return@runOnMainThread
      }

      detachInternal()
      val canAppOverlay =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && Settings.canDrawOverlays(serviceContext)
      val candidates = buildWindowCandidates(canAppOverlay)
      for ((uiCtx, wm, overlayType) in candidates) {
        if (attachInternal(uiCtx, wm, overlayType, rect, strokeColor, screenW, screenH)) {
          return@runOnMainThread
        }
      }
      AutomationCoordinator.log(
        LogLevel.WARNING,
        "Impossible d'afficher l'éditeur de zone Multi-Bot — vérifiez la permission superposition.",
      )
    }
  }

  fun hide() {
    runOnMainThread {
      detachInternal()
    }
  }

  private fun resolveDisplayContext(): Context {
    return runCatching {
      val dm = serviceContext.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
      val display = dm?.getDisplay(Display.DEFAULT_DISPLAY)
      if (display != null) serviceContext.createDisplayContext(display) else serviceContext
    }.getOrDefault(serviceContext)
  }

  private fun buildWindowCandidates(canAppOverlay: Boolean): List<Triple<Context, WindowManager, Int>> {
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

  private fun buildFrameBackground(strokeColor: Int): GradientDrawable =
    GradientDrawable().apply {
      shape = GradientDrawable.RECTANGLE
      cornerRadius = dp(14).toFloat()
      val fillColor = Color.argb(38, Color.red(strokeColor), Color.green(strokeColor), Color.blue(strokeColor))
      setColor(fillColor)
      setStroke(dp(3), strokeColor)
    }

  @SuppressLint("ClickableViewAccessibility")
  private fun attachInternal(
    uiCtx: Context,
    wm: WindowManager,
    overlayType: Int,
    initialRect: Rect,
    strokeColor: Int,
    screenW: Int,
    screenH: Int,
  ): Boolean {
    val minW = dp(180).coerceAtMost((screenW * 0.45f).toInt().coerceAtLeast(140))
    val minH = dp(200).coerceAtMost((screenH * 0.35f).toInt().coerceAtLeast(160))

    val params =
      WindowManager.LayoutParams(
        initialRect.width().coerceAtLeast(minW),
        initialRect.height().coerceAtLeast(minH),
        overlayType,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
          WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT,
      ).apply {
        gravity = Gravity.TOP or Gravity.START
        x = initialRect.left.coerceIn(0, (screenW - width).coerceAtLeast(0))
        y = initialRect.top.coerceIn(dp(20), (screenH - height).coerceAtLeast(dp(20)))
      }

    val container =
      FrameLayout(uiCtx).apply {
        background = buildFrameBackground(strokeColor)
      }

    // Top drag bar
    val topBar =
      LinearLayout(uiCtx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(10), dp(6), dp(10), dp(6))
        background =
          GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadii = floatArrayOf(dp(14).toFloat(), dp(14).toFloat(), dp(14).toFloat(), dp(14).toFloat(), 0f, 0f, 0f, 0f)
            setColor(Color.parseColor("#D9090D16"))
          }
      }

    val titleTv =
      TextView(uiCtx).apply {
        text = "≡ Bot ${currentBotIndex + 1}/$currentTotalBots"
        setTextColor(strokeColor)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
      }

    val dimsTv =
      TextView(uiCtx).apply {
        text = "${params.width}×${params.height}px"
        setTextColor(Color.parseColor("#CBD5E1"))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
        typeface = Typeface.MONOSPACE
      }

    topBar.addView(titleTv)
    topBar.addView(dimsTv)
    container.addView(
      topBar,
      FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP),
    )

    // Center hint + action buttons
    val centerBox =
      LinearLayout(uiCtx).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        setPadding(dp(10), dp(8), dp(10), dp(8))
        background =
          GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(12).toFloat()
            setColor(Color.parseColor("#E60F172A"))
            setStroke(dp(1), Color.parseColor("#475569"))
          }
      }

    val hintTv =
      TextView(uiCtx).apply {
        text = "Déplacez sur la fenêtre\nRedimensionnez via ◢"
        setTextColor(Color.parseColor("#E2E8F0"))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
        gravity = Gravity.CENTER
        setPadding(0, 0, 0, dp(8))
      }
    centerBox.addView(hintTv)

    val buttonsRow =
      LinearLayout(uiCtx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
      }

    val resetBtn =
      makeActionPill(uiCtx, "↺", "#1E293B", "#CBD5E1") {
        val resetZone = onResetZone(currentBotIndex)
        val (curW, curH) = screenDimensionsProvider()
        val r = resetZone.toPixelRect(curW, curH)
        params.x = r.left
        params.y = r.top
        params.width = r.width().coerceAtLeast(minW)
        params.height = r.height().coerceAtLeast(minH)
        dimsTv.text = "${params.width}×${params.height}px"
        runCatching { wm.updateViewLayout(container, params) }
      }

    val cancelBtn =
      makeActionPill(uiCtx, "✕", "#3F1D24", "#FCA5A5") {
        onCancelConfig()
      }.apply {
        (layoutParams as LinearLayout.LayoutParams).marginStart = dp(6)
      }

    val confirmBtn =
      makeActionPill(uiCtx, "✓ Confirmer", "#22C55E", "#052E16", wide = true) {
        val (curW, curH) = screenDimensionsProvider()
        val rect = Rect(params.x, params.y, params.x + params.width, params.y + params.height)
        val frac = BotZoneFraction.fromPixelRect(currentBotIndex, rect, curW, curH)
        onConfirmZone(currentBotIndex, frac)
      }.apply {
        (layoutParams as LinearLayout.LayoutParams).marginStart = dp(6)
      }

    buttonsRow.addView(resetBtn)
    buttonsRow.addView(cancelBtn)
    buttonsRow.addView(confirmBtn)
    centerBox.addView(buttonsRow)

    container.addView(
      centerBox,
      FrameLayout.LayoutParams(
        FrameLayout.LayoutParams.WRAP_CONTENT,
        FrameLayout.LayoutParams.WRAP_CONTENT,
        Gravity.CENTER,
      ),
    )

    // Bottom-right resize grip (48dp touch target)
    val resizeGrip =
      TextView(uiCtx).apply {
        text = "◢"
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        gravity = Gravity.CENTER
        background =
          GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadii = floatArrayOf(dp(10).toFloat(), 0f, 0f, 0f, dp(12).toFloat(), dp(12).toFloat(), 0f, 0f)
            setColor(Color.parseColor("#E6FF6B2C"))
          }
      }
    container.addView(
      resizeGrip,
      FrameLayout.LayoutParams(dp(48), dp(48), Gravity.BOTTOM or Gravity.END),
    )

    // Drag listener on container body & top bar
    var dragStartX = 0
    var dragStartY = 0
    var touchDownRawX = 0f
    var touchDownRawY = 0f

    val moveListener =
      View.OnTouchListener { _, event ->
        val (curW, curH) = screenDimensionsProvider()
        when (event.actionMasked) {
          MotionEvent.ACTION_DOWN -> {
            dragStartX = params.x
            dragStartY = params.y
            touchDownRawX = event.rawX
            touchDownRawY = event.rawY
            true
          }
          MotionEvent.ACTION_MOVE -> {
            val dx = (event.rawX - touchDownRawX).toInt()
            val dy = (event.rawY - touchDownRawY).toInt()
            val maxX = (curW - params.width).coerceAtLeast(0)
            val maxY = (curH - params.height).coerceAtLeast(dp(20))
            params.x = (dragStartX + dx).coerceIn(0, maxX)
            params.y = (dragStartY + dy).coerceIn(dp(20), maxY)
            runCatching { wm.updateViewLayout(container, params) }
            true
          }
          else -> false
        }
      }
    topBar.setOnTouchListener(moveListener)
    container.setOnTouchListener(moveListener)

    // Resize listener on bottom-right grip
    var startWidth = 0
    var startHeight = 0
    var resizeDownX = 0f
    var resizeDownY = 0f

    resizeGrip.setOnTouchListener { _, event ->
      val (curW, curH) = screenDimensionsProvider()
      when (event.actionMasked) {
        MotionEvent.ACTION_DOWN -> {
          startWidth = params.width
          startHeight = params.height
          resizeDownX = event.rawX
          resizeDownY = event.rawY
          true
        }
        MotionEvent.ACTION_MOVE -> {
          val dx = (event.rawX - resizeDownX).toInt()
          val dy = (event.rawY - resizeDownY).toInt()
          val maxW = (curW - params.x).coerceAtLeast(minW)
          val maxH = (curH - params.y).coerceAtLeast(minH)
          params.width = (startWidth + dx).coerceIn(minW, maxW)
          params.height = (startHeight + dy).coerceIn(minH, maxH)
          dimsTv.text = "${params.width}×${params.height}px"
          runCatching { wm.updateViewLayout(container, params) }
          true
        }
        else -> true
      }
    }

    return runCatching {
      wm.addView(container, params)
      activeWm = wm
      rootView = container
      layoutParams = params
      titleText = titleTv
      dimsText = dimsTv
      isAttached = true
      true
    }.getOrDefault(false)
  }

  private fun makeActionPill(
    uiCtx: Context,
    label: String,
    bgHex: String,
    fgHex: String,
    wide: Boolean = false,
    onClick: () -> Unit,
  ): TextView {
    val minSize = dp(40)
    return TextView(uiCtx).apply {
      text = label
      setTextColor(Color.parseColor(fgHex))
      setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
      typeface = Typeface.DEFAULT_BOLD
      gravity = Gravity.CENTER
      setPadding(if (wide) dp(12) else dp(10), dp(8), if (wide) dp(12) else dp(10), dp(8))
      minWidth = minSize
      minHeight = minSize
      layoutParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT,
        LinearLayout.LayoutParams.WRAP_CONTENT,
      )
      background =
        GradientDrawable().apply {
          shape = GradientDrawable.RECTANGLE
          cornerRadius = dp(10).toFloat()
          setColor(Color.parseColor(bgHex))
        }
      setOnClickListener { onClick() }
    }
  }

  private fun detachInternal() {
    val view = rootView
    val wm = activeWm
    if (view != null && wm != null) {
      runCatching { wm.removeViewImmediate(view) }
        .onFailure { runCatching { wm.removeView(view) } }
    }
    rootView = null
    activeWm = null
    layoutParams = null
    titleText = null
    dimsText = null
    isAttached = false
  }
}
