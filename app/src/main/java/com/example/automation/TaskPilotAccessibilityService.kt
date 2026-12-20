package com.example.automation

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Hardened, high-speed Accessibility Service strictly scoped to completing Follow/Like actions
 * inside Instagram Lite (or Instagram Android fallback) when AutomationCoordinator has a pendingTask.
 * Uses ACTION_CLICK first and falls back to a crisp GestureDescription tap if IG Lite reports
 * the button as non-clickable.
 */
class TaskPilotAccessibilityService : AccessibilityService() {

  private val errorHandler = CoroutineExceptionHandler { _, throwable ->
    CrashLogStore.recordThrowable("ACCESSIBILITY", throwable)
    AutomationCoordinator.refreshCrashReports()
    AutomationCoordinator.log(
      LogLevel.CRASH,
      "Crash service Accessibilité capturé",
      details = throwable.message,
      category = LogCategory.CRASH,
    )
  }

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + errorHandler)
  private var overlay: FloatingCounterOverlay? = null
  private var stateJob: Job? = null
  private var igActionJob: Job? = null
  private var activeTaskTimestampMs: Long = 0L

  override fun onServiceConnected() {
    super.onServiceConnected()
    AutomationCoordinator.init(applicationContext)
    AutomationCoordinator.setServiceConnected(true)

    ServiceControlBridge.onStartRequested = { AutomationCoordinator.startAutomation() }
    ServiceControlBridge.onPauseToggled = { AutomationCoordinator.togglePause() }
    ServiceControlBridge.onStopRequested = { AutomationCoordinator.stopAutomation("Arrêt depuis HUD") }
    ServiceControlBridge.onReturnToBrowserRequested = {
      AutomationConfig.bringPrTurboToFront(applicationContext)
    }

    overlay = FloatingCounterOverlay(this)

    stateJob = scope.launch {
      AutomationCoordinator.state.collectLatest { state ->
        runCatching {
          overlay?.syncWithState(state)
        }.onFailure { err ->
          CrashLogStore.recordThrowable("FLOATING_HUD", err)
        }
        val task = state.pendingTask
        if (state.isRunning && !state.isPaused && task != null && !task.useInBrowser) {
          if (task.startedAtMs != activeTaskTimestampMs) {
            activeTaskTimestampMs = task.startedAtMs
            startInstagramTaskLoop(task, state.timings, initialDelayMs = state.timings.igLoadWaitMs / 2)
          }
        } else {
          igActionJob?.cancel()
          igActionJob = null
          if (task == null || task.useInBrowser) activeTaskTimestampMs = 0L
        }
      }
    }
  }

  override fun onAccessibilityEvent(event: AccessibilityEvent?) {
    if (event == null) return
    val pkg = event.packageName?.toString()
    if (InstagramLiteEngine.isInstagramPackage(pkg)) {
      val state = AutomationCoordinator.state.value
      state.pendingTask?.takeIf { !it.useInBrowser }?.let { task ->
        if (igActionJob?.isActive != true) {
          activeTaskTimestampMs = task.startedAtMs
          startInstagramTaskLoop(task, state.timings, initialDelayMs = 80L)
        }
      }
    }
  }

  override fun onInterrupt() {
    AutomationCoordinator.log(LogLevel.WARNING, "Accessibilité interrompue par le système", category = LogCategory.IG_LITE)
  }

  override fun onDestroy() {
    igActionJob?.cancel()
    stateJob?.cancel()
    runCatching { overlay?.hide() }
    overlay = null
    ServiceControlBridge.onStartRequested = null
    ServiceControlBridge.onPauseToggled = null
    ServiceControlBridge.onStopRequested = null
    ServiceControlBridge.onReturnToBrowserRequested = null
    AutomationCoordinator.setServiceConnected(false)
    scope.cancel()
    super.onDestroy()
  }

  private fun startInstagramTaskLoop(
    task: PendingIgTask,
    timings: PrTurboTimings,
    initialDelayMs: Long,
  ) {
    igActionJob?.cancel()
    igActionJob = scope.launch {
      if (initialDelayMs > 0L) {
        delay(PrTurboSpeedEngine.applyJitter(initialDelayMs, timings.jitterPercent))
      }
      val deadlineMs = System.currentTimeMillis() + timings.igTimeoutMs
      var attemptedClick = false
      var clicksCount = 0

      while (System.currentTimeMillis() < deadlineMs) {
        val state = AutomationCoordinator.state.value
        val currentTask = state.pendingTask
        if (!state.isRunning || state.isPaused || currentTask == null || currentTask.startedAtMs != task.startedAtMs) {
          return@launch
        }

        val root = runCatching { rootInActiveWindow }.getOrNull()
        val rootPkg = root?.packageName?.toString()

        if (root == null || !InstagramLiteEngine.isInstagramPackage(rootPkg)) {
          recycleSafe(root)
          delay(PrTurboSpeedEngine.applyJitter(timings.igPollIntervalMs, timings.jitterPercent))
          continue
        }

        val snapshotPairs = collectNodes(root)
        val snapshots = snapshotPairs.map { it.first }
        val result = when (task.actionType) {
          IgActionType.LIKE -> InstagramLiteEngine.analyzeLikeScreen(snapshots)
          else -> InstagramLiteEngine.analyzeFollowScreen(snapshots)
        }

        when (result.outcome) {
          IgScreenOutcome.ALREADY_DONE -> {
            recycleAll(snapshotPairs)
            recycleSafe(root)
            delay(PrTurboSpeedEngine.applyJitter(timings.returnToBrowserDelayMs, timings.jitterPercent))
            performGlobalAction(GLOBAL_ACTION_BACK)
            AutomationCoordinator.completePendingTask(
              if (attemptedClick) IgScreenOutcome.READY_TO_ACT else IgScreenOutcome.ALREADY_DONE,
              result.reason,
            )
            return@launch
          }

          IgScreenOutcome.LOGIN_REQUIRED -> {
            recycleAll(snapshotPairs)
            recycleSafe(root)
            AutomationCoordinator.completePendingTask(IgScreenOutcome.LOGIN_REQUIRED, result.reason)
            return@launch
          }

          IgScreenOutcome.BLOCKED_OR_ERROR -> {
            recycleAll(snapshotPairs)
            recycleSafe(root)
            performGlobalAction(GLOBAL_ACTION_BACK)
            AutomationCoordinator.completePendingTask(IgScreenOutcome.BLOCKED_OR_ERROR, result.reason)
            return@launch
          }

          IgScreenOutcome.READY_TO_ACT -> {
            if (!attemptedClick || clicksCount < 2) {
              val targetIndex = snapshots.indexOf(result.targetNode)
              val targetInfo = snapshotPairs.getOrNull(targetIndex)?.second
              var clicked = performClickOnNodeOrParent(targetInfo)
              if (!clicked && result.targetNode != null) {
                clicked = dispatchTapFallback(result.targetNode.bounds)
              }
              attemptedClick = clicked || attemptedClick
              clicksCount++
              AutomationCoordinator.onInstagramActingState(
                if (clicked) "Clic ${task.actionType.label} envoyé…" else "Attente bouton ${task.actionType.label}…",
              )
              recycleAll(snapshotPairs)
              recycleSafe(root)
              if (clicked) {
                delay(PrTurboSpeedEngine.applyJitter(timings.igVerifyDelayMs, timings.jitterPercent))
                continue
              }
            } else {
              recycleAll(snapshotPairs)
              recycleSafe(root)
              performGlobalAction(GLOBAL_ACTION_BACK)
              AutomationCoordinator.completePendingTask(IgScreenOutcome.READY_TO_ACT, "Action effectuée (confirmation)")
              return@launch
            }
          }

          IgScreenOutcome.LOADING -> {
            AutomationCoordinator.onInstagramActingState(result.reason)
            recycleAll(snapshotPairs)
            recycleSafe(root)
          }
        }

        delay(PrTurboSpeedEngine.applyJitter(timings.igPollIntervalMs, timings.jitterPercent))
      }

      if (attemptedClick) {
        performGlobalAction(GLOBAL_ACTION_BACK)
        AutomationCoordinator.completePendingTask(IgScreenOutcome.READY_TO_ACT, "Action envoyée avant délai")
      } else {
        performGlobalAction(GLOBAL_ACTION_BACK)
        AutomationCoordinator.completePendingTask(IgScreenOutcome.BLOCKED_OR_ERROR, "Bouton introuvable dans IG Lite")
      }
    }
  }

  private fun dispatchTapFallback(bounds: NodeBounds): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N || !bounds.isValid()) return false
    val path = Path().apply {
      moveTo(bounds.centerX().toFloat(), bounds.centerY().toFloat())
    }
    val stroke = GestureDescription.StrokeDescription(path, 0L, 45L)
    val gesture = GestureDescription.Builder().addStroke(stroke).build()
    return runCatching { dispatchGesture(gesture, null, null) }.getOrDefault(false)
  }

  private fun collectNodes(root: AccessibilityNodeInfo): List<Pair<UiNodeSnapshot, AccessibilityNodeInfo>> {
    val result = ArrayList<Pair<UiNodeSnapshot, AccessibilityNodeInfo>>(64)
    val queue = ArrayDeque<AccessibilityNodeInfo>()
    queue.add(root)
    val rect = Rect()
    var visited = 0
    while (queue.isNotEmpty() && visited < 240) {
      val node = queue.removeFirst()
      visited++
      runCatching {
        node.getBoundsInScreen(rect)
        val snap = UiNodeSnapshot(
          text = node.text?.toString().orEmpty(),
          contentDescription = node.contentDescription?.toString().orEmpty(),
          viewIdResourceName = node.viewIdResourceName.orEmpty(),
          className = node.className?.toString().orEmpty(),
          bounds = NodeBounds(rect.left, rect.top, rect.right, rect.bottom),
          isClickable = node.isClickable,
          isSelected = node.isSelected,
          isEnabled = node.isEnabled,
          isVisibleToUser = node.isVisibleToUser,
        )
        if (node !== root) result.add(snap to node)
        val count = node.childCount
        for (i in 0 until count) {
          node.getChild(i)?.let { queue.addLast(it) }
        }
      }
    }
    return result
  }

  private fun performClickOnNodeOrParent(node: AccessibilityNodeInfo?): Boolean {
    var current = node
    var hops = 0
    while (current != null && hops < 4) {
      val ok = runCatching {
        if (current.isClickable && current.isEnabled) {
          current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        } else {
          false
        }
      }.getOrDefault(false)
      if (ok) return true
      current = runCatching { current.parent }.getOrNull()
      hops++
    }
    return false
  }

  private fun recycleAll(pairs: List<Pair<UiNodeSnapshot, AccessibilityNodeInfo>>) {
    for (p in pairs) {
      recycleSafe(p.second)
    }
  }

  @Suppress("DEPRECATION")
  private fun recycleSafe(node: AccessibilityNodeInfo?) {
    if (node != null) runCatching { node.recycle() }
  }
}
