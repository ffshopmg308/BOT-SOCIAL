package com.example.multiaccount

import android.content.Context
import android.os.Bundle
import com.example.automation.AutomationPhase
import com.example.automation.BrowserTaskEngine
import com.example.automation.IgActionType
import com.example.automation.InstagramWebEngine
import com.example.automation.LogCategory
import com.example.automation.LogLevel
import com.example.automation.PageAlertType
import com.example.automation.PrTurboSpeedEngine
import com.example.automation.PrTurboTimings
import com.example.automation.TaskSite
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

interface SlotWebExecutor {
  fun loadPrUrl(url: String)
  fun loadIgUrl(url: String)
  fun hardReloadIgUrl(url: String) = loadIgUrl(url)
  fun reloadPr()
  fun evaluatePrJs(script: String)
  fun evaluateIgJs(script: String)
  fun clearSlotCookies()
  fun bringPrToFront() {}
  fun bringIgToFront() {}
}

/**
 * Isolated per-slot automation state machine for Navigateur N1..N4.
 * Runs inside [MultiSlotWebViewHost] (AndroidX WebKit `ProfileStore`) or fallback `:slot_nX`
 * [BaseSlotWorkerService], with PR-Turbo's strict step gating, anti-unfollow/anti-bounce
 * verification, auto-recovery, dynamic PR Social cooldown detection, and `pr.social/my-tasks` inspection.
 */
class SlotAutomationEngine(
  private val slotIndex: Int,
  private val context: Context,
  private val scope: CoroutineScope,
  private val web: SlotWebExecutor,
  private val onDirectStatePush: ((Int, Bundle) -> Unit)? = null,
  private val onDirectLog: ((Int, LogLevel, String, String?, LogCategory) -> Unit)? = null,
  private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
  companion object {
    private const val FOLLOW_STICKY_DWELL_MS = 1_300L
    private const val FOLLOW_CONFIRM_GAP_MS = 450L
    private const val MAX_IG_FOLLOW_ATTEMPTS = 3
    private const val FAILED_TTL_MS = 90_000L
    private const val COMPLETED_TTL_MS = 5 * 60_000L
    private const val MY_TASKS_URL = "https://pr.social/my-tasks"
  }

  private var isRunning = false
  private var isPaused = false
  private var phase = AutomationPhase.IDLE
  private var status = SlotRunStatus.READY
  private var prConnected = true
  private var igConnected = true
  private var followsDone = 0
  private var likesDone = 0
  private var skippedCount = 0
  private var errorsCount = 0
  private var cycleNumber = 1
  private var tasksInCycle = 0
  private var cooldownRemainingSec = 0
  private var liveBalanceUsd = -1.0
  private var prUrl = TaskSite.PR_SOCIAL.tasksUrl
  @Volatile private var igUrl = InstagramWebEngine.INSTAGRAM_HOME_URL
  private var isPrLoading = false
  private var isIgLoading = false
  private var igProgress = 0
  private var igPageStartedSeen = false
  private var igNudged = false
  @Volatile private var igRecoveryBypassDataSaver = false
  private var phaseLabel = "Session isolée"
  private var telemetry = "Prêt en arrière-plan"
  private var alertMessage: String? = null
  private var myTasksSnapshot = MyTasksSnapshot()

  // Config fetched from main process
  private var timings: PrTurboTimings = PrTurboSpeedEngine.computeTimings(100)
  private var useCustomTimingsMs = false
  private var skipComments = true
  private var followOnlyMode = true
  var dataSaverEnabled = true
    private set
  private var cycleBreakEnabled = true
  private var cycleMaxTasks = 50
  private var cycleBreakMinutes = 30
  private var cycleBreakDurationMs = 30L * 60_000L
  private var hourlyCapCooldownMs = 60_000L
  private var preVerifyDelayMs = 2_000L
  private var reverifyDelayMs = 6_000L
  private var reverifyDelaySec = 6
  private var followStickyDwellMs = FOLLOW_STICKY_DWELL_MS
  private var followConfirmGapMs = FOLLOW_CONFIRM_GAP_MS

  // Task state
  private var pendingIgUrl = ""
  private var pendingHandle = ""
  private var pendingAction = IgActionType.FOLLOW
  private var pendingStartedAtMs = 0L
  private var lastTaskIgUrl = ""
  private var lastCompletedIgUrl = ""
  private var igClickedForTask = false
  private var igHadAttemptForTask = false
  private var igClickedAtMs = 0L
  private var igAlreadyDoneCount = 0
  private var igAlreadyDoneFirstMs = 0L
  private var igFollowAttempts = 0
  private var igStillBlueChecks = 0
  private var igConfirmedDone = false
  private var igRecoveryReloadCount = 0
  private var igLinkClickPendingHandle = ""
  private var igLinkFallbackTicks = 0
  private var shouldCancelModal = false
  private var allowVerifyForCurrentTask = false
  private var waitingForVerifyOutcome = false
  private var allowClickReverifyNow = false
  private var reverifyAttempts = 0
  private var lastReverifyAllowedAtMs = 0L
  private var preVerifyBlockedUntilMs = 0L
  private var noTaskIdleTicks = 0
  private var verifyWaitTicks = 0
  private var modalWaitTicks = 0
  private var cancelWaitTicks = 0
  private var isRecoveringInProgressTask = false
  private var inProgressConflictCount = 0
  private var lastInProgressConflictAtMs = 0L
  private var inspectRequested = false
  private var isInspectingMyTasks = false
  private var tasksSinceLastInspect = 0
  private val skippedHandles = LinkedHashMap<String, Long>()

  private var domLoopJob: Job? = null
  private var igLoopJob: Job? = null
  private var timeoutJob: Job? = null
  private var cooldownJob: Job? = null
  private var preVerifyJob: Job? = null
  private var reverifyJob: Job? = null
  private var inspectJob: Job? = null
  private var recoveryJob: Job? = null
  private var lastPushAtMs = 0L

  fun currentFollows(): Int = followsDone
  fun currentLikes(): Int = likesDone
  fun currentStatus(): SlotRunStatus = status
  fun currentTelemetry(): String = telemetry
  fun isRunningActive(): Boolean = isRunning
  fun currentIgUrl(): String = igUrl
  fun shouldBypassDataSaverForRecovery(): Boolean = igRecoveryBypassDataSaver

  fun start() {
    refreshConfigFromMain()
    if (isRunning && !isPaused) return
    isRunning = true
    isPaused = false
    status = SlotRunStatus.RUNNING
    phase = AutomationPhase.SCANNING_BROWSER
    phaseLabel = "Analyse PR Social"
    telemetry = "Démarrage N$slotIndex en background…"
    alertMessage = null
    resetTaskTransientState()
    logSlot(LogLevel.SUCCESS, "Démarré en Full Background (Cycle #$cycleNumber)", category = LogCategory.SYSTEM)
    web.bringPrToFront()
    web.loadPrUrl(TaskSite.PR_SOCIAL.tasksUrl)
    startDomLoop()
    pushState(force = true)
  }

  fun pause(reason: String = "En pause") {
    if (!isRunning || isPaused) return
    isPaused = true
    status = SlotRunStatus.PAUSED
    phase = AutomationPhase.PAUSED
    phaseLabel = "En pause"
    telemetry = reason
    domLoopJob?.cancel()
    igLoopJob?.cancel()
    timeoutJob?.cancel()
    preVerifyJob?.cancel()
    reverifyJob?.cancel()
    pushState(force = true)
  }

  fun resume() {
    refreshConfigFromMain()
    if (!isRunning) {
      start()
      return
    }
    if (!isPaused) return
    isPaused = false
    alertMessage = null
    if (cooldownRemainingSec > 0) {
      status = SlotRunStatus.COOLING_DOWN
      phase = AutomationPhase.COOLING_DOWN
    } else {
      status = SlotRunStatus.RUNNING
      phase = if (pendingIgUrl.isNotBlank()) AutomationPhase.ACTING_IN_IG_WEB else AutomationPhase.SCANNING_BROWSER
      telemetry = "Reprise N$slotIndex"
      startDomLoop()
      if (pendingIgUrl.isNotBlank()) {
        startIgLoop(pendingStartedAtMs)
        scheduleIgTimeout(pendingStartedAtMs)
      }
    }
    pushState(force = true)
  }

  fun togglePauseResume() {
    if (!isRunning) start() else if (isPaused) resume() else pause("Mis en pause")
  }

  fun stop(reason: String = "Arrêté") {
    isRunning = false
    isPaused = false
    status = if (prConnected && igConnected) SlotRunStatus.READY else SlotRunStatus.NOT_CONFIGURED
    phase = AutomationPhase.IDLE
    phaseLabel = "Session isolée"
    telemetry = reason
    cooldownRemainingSec = 0
    alertMessage = null
    domLoopJob?.cancel()
    igLoopJob?.cancel()
    timeoutJob?.cancel()
    cooldownJob?.cancel()
    preVerifyJob?.cancel()
    reverifyJob?.cancel()
    inspectJob?.cancel()
    recoveryJob?.cancel()
    resetTaskTransientState()
    logSlot(LogLevel.INFO, "Arrêté : $reason", category = LogCategory.SYSTEM)
    pushState(force = true)
  }

  fun requestMyTasksInspection() {
    if (isInspectingMyTasks) return
    inspectRequested = true
    if (!isRunning || pendingIgUrl.isBlank()) {
      runMyTasksInspectionNow()
    } else {
      telemetry = "Inspection Mes tâches programmée…"
      pushState(force = true)
    }
  }

  fun clearSession() {
    stop("Session effacée")
    prConnected = false
    igConnected = false
    followsDone = 0
    likesDone = 0
    skippedCount = 0
    errorsCount = 0
    cycleNumber = 1
    tasksInCycle = 0
    liveBalanceUsd = -1.0
    myTasksSnapshot = MyTasksSnapshot()
    web.clearSlotCookies()
    pushState(force = true)
  }

  fun onPrPageStarted(url: String) {
    prUrl = url
    isPrLoading = true
  }

  fun onPrPageFinished(url: String) {
    prUrl = url
    isPrLoading = false
    if (isRecoveringInProgressTask && url.contains("/my-tasks", ignoreCase = true)) {
      emitPrScan()
      return
    }
    if (isInspectingMyTasks && url.contains("/my-tasks", ignoreCase = true)) {
      web.evaluatePrJs(buildMyTasksScrapeScript())
      return
    }
    val alert = BrowserTaskEngine.detectPageAlert(url, "", "")
    if (alert == PageAlertType.LOGIN_REQUIRED || alert == PageAlertType.GOOGLE_OAUTH) {
      handleAlert(alert.label)
      return
    }
    if (isRunning && !isPaused && pendingIgUrl.isBlank() && !isInspectingMyTasks) {
      emitPrScan()
    }
  }

  fun onPrPageError(desc: String, url: String) {
    isPrLoading = false
    errorsCount++
    telemetry = "Erreur réseau PR ($desc)"
    SlotStateProvider.sendLog(context, slotIndex, LogLevel.WARNING, "Erreur PR : $desc", details = url, category = LogCategory.WEB)
    pushState(force = false)
  }

  fun onIgPageStarted(url: String) {
    igUrl = url
    isIgLoading = true
    igPageStartedSeen = true
  }

  fun onIgProgressChanged(progress: Int) {
    igProgress = progress.coerceIn(0, 100)
  }

  fun onIgPageFinished(url: String) {
    igUrl = url
    isIgLoading = false
    igProgress = 100
    if (isRunning && !isPaused && pendingIgUrl.isNotBlank()) {
      emitIgScan()
    }
  }

  fun onIgPageError(desc: String, url: String) {
    isIgLoading = false
    telemetry = "Erreur réseau IG ($desc)"
    SlotStateProvider.sendLog(context, slotIndex, LogLevel.WARNING, "Erreur IG : $desc", details = url, category = LogCategory.WEB)
  }

  fun onExternalUrl(rawUrl: String): Boolean {
    if (BrowserTaskEngine.isAllowedBrowserHost(rawUrl)) return false
    if (BrowserTaskEngine.isInstagramUrl(rawUrl)) {
      val resolved = BrowserTaskEngine.resolveInstagramDeepLink(rawUrl) ?: rawUrl
      val action = BrowserTaskEngine.inferActionFromUrlAndText(resolved, "")
      if (isRunning && !isPaused) {
        launchInstagramTask(resolved, action, extractHandleFromUrl(resolved))
      }
      return true
    }
    return true
  }

  fun onInstantIgUrlFromJs(rawUrl: String, label: String) {
    if (!isRunning || isPaused || isInspectingMyTasks) return
    if (phase == AutomationPhase.VERIFYING_TASK || phase == AutomationPhase.NEXT_TASK || shouldCancelModal) return
    val resolved = BrowserTaskEngine.resolveInstagramDeepLink(rawUrl) ?: return
    if (!BrowserTaskEngine.isInstagramUrl(resolved)) return
    val h = extractHandleFromUrl(resolved)
    if (isRecentlySkipped(resolved, h)) return
    val action = BrowserTaskEngine.inferActionFromUrlAndText(resolved, label)
    if (followOnlyMode && action == IgActionType.LIKE) return
    launchInstagramTask(resolved, action, h)
  }

  fun onPrDomEventJson(json: String) {
    runCatching {
      val obj = JSONObject(json)
      val event = obj.optString("event", "")
      val label = BrowserTaskEngine.normalizeCompactText(obj.optString("label", ""), 48)
      val handle = obj.optString("handle", "").trim().lowercase()
      val url = obj.optString("url", prUrl)
      val bodySample = obj.optString("bodySample", "")
      val bal = obj.optDouble("balanceUsd", -1.0)
      if (!bal.isNaN() && bal >= 0.0 && url.contains("pr.social", ignoreCase = true)) {
        liveBalanceUsd = bal
      }

      if (event == "my_tasks_snapshot") {
        handleMyTasksEvent(obj)
        return@runCatching
      }

      val alert = BrowserTaskEngine.detectPageAlert(url, obj.optString("title", ""), bodySample)
      if (alert == PageAlertType.CLOUDFLARE || alert == PageAlertType.CAPTCHA ||
        alert == PageAlertType.LOGIN_REQUIRED || alert == PageAlertType.GOOGLE_OAUTH
      ) {
        handleAlert(alert.label)
        return@runCatching
      }

      when (event) {
        "alert" -> handleAlert("Vérification requise sur PR.SOCIAL")
        "pr_cooldown_detected" -> {
          val mins = obj.optInt("minutes", 15).coerceIn(2, 300)
          startCooldownMs("Pause PR Social ($mins min)", mins * 60_000L, resetCycle = false)
        }
        "ig_task_found" -> {
          if (phase == AutomationPhase.VERIFYING_TASK || phase == AutomationPhase.NEXT_TASK || shouldCancelModal) return@runCatching
          noTaskIdleTicks = 0
          modalWaitTicks = 0
          verifyWaitTicks = 0
          inProgressConflictCount = 0
          val taskUrl = obj.optString("taskUrl", "")
          val resolvedHandle = handle.ifBlank { extractHandleFromUrl(taskUrl) }
          if (taskUrl.isBlank() || !BrowserTaskEngine.isInstagramUrl(taskUrl)) return@runCatching
          if (isRecentlySkipped(taskUrl, resolvedHandle)) return@runCatching
          val act = runCatching { IgActionType.valueOf(obj.optString("actionType", "FOLLOW")) }.getOrDefault(IgActionType.FOLLOW)
          if (followOnlyMode && act == IgActionType.LIKE) return@runCatching
          launchInstagramTask(taskUrl, act, resolvedHandle)
        }
        "modal_cta_clicked" -> {
          noTaskIdleTicks = 0
          modalWaitTicks = 0
          val isIgClick = obj.optBoolean("isIgLinkClick", false)
          if (isIgClick && handle.isNotBlank() && !handle.contains("..")) {
            val cleanH = handle.removePrefix("@").trim()
            if (igLinkClickPendingHandle == cleanH) {
              igLinkFallbackTicks++
              if (igLinkFallbackTicks >= 2) {
                igLinkClickPendingHandle = ""
                igLinkFallbackTicks = 0
                val direct = "https://www.instagram.com/$cleanH/"
                if (!isRecentlySkipped(direct, "@$cleanH")) {
                  launchInstagramTask(direct, IgActionType.FOLLOW, "@$cleanH")
                  return@runCatching
                }
              }
            } else {
              igLinkClickPendingHandle = cleanH
              igLinkFallbackTicks = 0
            }
          }
          telemetry = "Modale : ${label.ifBlank { "action" }}"
          pushState(force = false)
        }
        "modal_countdown" -> {
          noTaskIdleTicks = 0
          modalWaitTicks = 0
          val secs = obj.optInt("seconds", 5)
          telemetry = "Attente PR (${secs}s)…"
          pushState(force = false)
        }
        "verify_too_fast" -> {
          waitingForVerifyOutcome = false
          allowClickReverifyNow = false
          if (reverifyJob?.isActive == true) return@runCatching
          reverifyAttempts++
          if (reverifyAttempts > 3) {
            reverifyAttempts = 0
            if (handle.isNotBlank()) markSkipped(handle, FAILED_TTL_MS)
            phase = AutomationPhase.SCANNING_BROWSER
            telemetry = "Revérifier dépassé → tâche suivante"
            pushState(force = false)
            return@runCatching
          }
          val secs = obj.optInt("seconds", reverifyDelaySec).coerceIn(2, 15)
          val waitMs = if (useCustomTimingsMs) {
            maxOf(secs * 1_000L, reverifyDelayMs)
          } else {
            maxOf(secs * 1_000L, reverifyDelaySec * 1_000L) + (reverifyAttempts - 1) * 1_000L
          }
          lastReverifyAllowedAtMs = clockMs() + waitMs
          telemetry = "Trop vite — Revérifier dans ${waitMs / 1_000L}s"
          pushState(force = true)
          reverifyJob = scope.launch {
            if (waitMs > 0L) delay(waitMs)
            lastReverifyAllowedAtMs = 0L
            allowClickReverifyNow = true
            waitingForVerifyOutcome = false
            if (isRunning && !isPaused) emitPrScan()
          }
        }
        "verify_confirmed" -> {
          val nextClicked = obj.optBoolean("nextClicked", false)
          reverifyJob?.cancel()
          waitingForVerifyOutcome = false
          allowClickReverifyNow = false
          allowVerifyForCurrentTask = false
          reverifyAttempts = 0
          lastReverifyAllowedAtMs = 0L
          inProgressConflictCount = 0
          if (handle.isNotBlank()) markSkipped(handle, COMPLETED_TTL_MS)
          tasksSinceLastInspect++
          if (cycleBreakEnabled && tasksInCycle >= cycleMaxTasks) {
            cycleNumber++
            val breakMs = if (useCustomTimingsMs) cycleBreakDurationMs else cycleBreakMinutes * 60_000L
            val breakLabel = if (breakMs >= 60_000L) "${breakMs / 60_000L}m" else "${breakMs}ms"
            startCooldownMs("Cycle #$cycleNumber ($tasksInCycle/$cycleMaxTasks) → pause $breakLabel", breakMs, resetCycle = true)
            return@runCatching
          }
          phase = if (nextClicked) AutomationPhase.SCANNING_BROWSER else AutomationPhase.NEXT_TASK
          phaseLabel = "Validée ✓"
          telemetry = if (nextClicked) "En vérification ✓ → suivante" else "Validée ✓ → Tâche suivante"
          pushState(force = true)
          if (inspectRequested || tasksSinceLastInspect >= 15) {
            runMyTasksInspectionNow()
          }
        }
        "verify_failed" -> {
          waitingForVerifyOutcome = false
          allowClickReverifyNow = false
          allowVerifyForCurrentTask = false
          shouldCancelModal = true
          cancelWaitTicks = 0
          reverifyAttempts = 0
          if (handle.isNotBlank()) markSkipped(handle, FAILED_TTL_MS)
          phase = AutomationPhase.SCANNING_BROWSER
          telemetry = "Non vérifiée → annulation tâche en cours"
          pushState(force = false)
          emitPrScan()
        }
        "task_in_progress_conflict" -> {
          val action = obj.optString("action", "resume")
          val nowMs = clockMs()
          if (nowMs - lastInProgressConflictAtMs > 35_000L) {
            inProgressConflictCount = 0
          }
          lastInProgressConflictAtMs = nowMs
          inProgressConflictCount++
          noTaskIdleTicks = 0
          modalWaitTicks = 0
          verifyWaitTicks = 0
          waitingForVerifyOutcome = false
          allowClickReverifyNow = false
          val needsUnblock = action in setOf("stuck", "banner_no_button") ||
            (action in setOf("dismiss", "dismiss_to_cancel") && inProgressConflictCount >= 2) ||
            inProgressConflictCount >= 3
          if (needsUnblock) {
            startMyTasksUnblockRecovery()
          } else {
            if (!shouldCancelModal) phase = AutomationPhase.SCANNING_BROWSER
            telemetry = "Tâche en cours ($action • #$inProgressConflictCount)…"
            pushState(force = false)
          }
        }
        "my_tasks_unblock_step" -> {
          noTaskIdleTicks = 0
          telemetry = "Mes tâches : ${label.ifBlank { "nettoyage" }}…"
          pushState(force = false)
        }
        "my_tasks_unblocked" -> {
          finishMyTasksUnblockRecovery(label.ifBlank { "Tâche en cours libérée" })
        }
        "task_already_taken" -> {
          noTaskIdleTicks = 0
          modalWaitTicks = 0
          verifyWaitTicks = 0
          shouldCancelModal = false
          allowVerifyForCurrentTask = false
          waitingForVerifyOutcome = false
          allowClickReverifyNow = false
          inProgressConflictCount = 0
          if (handle.isNotBlank()) markSkipped(handle, FAILED_TTL_MS)
          skippedCount++
          phase = AutomationPhase.SCANNING_BROWSER
          telemetry = "Tâche déjà prise → recherche autre tâche"
          pushState(force = false)
        }
        "cancel_step_clicked" -> {
          noTaskIdleTicks = 0
          modalWaitTicks = 0
          verifyWaitTicks = 0
          allowVerifyForCurrentTask = false
          waitingForVerifyOutcome = false
          allowClickReverifyNow = false
          shouldCancelModal = true
          cancelWaitTicks = 0
          phase = AutomationPhase.SCANNING_BROWSER
          telemetry = "Annulation : ${label.ifBlank { "confirmation" }}…"
          pushState(force = false)
        }
        "modal_closed_error" -> {
          waitingForVerifyOutcome = false
          allowClickReverifyNow = false
          allowVerifyForCurrentTask = false
          shouldCancelModal = false
          reverifyAttempts = 0
          inProgressConflictCount = 0
          if (handle.isNotBlank()) markSkipped(handle, FAILED_TTL_MS)
          phase = AutomationPhase.SCANNING_BROWSER
          telemetry = "Tâche annulée → suivante"
          pushState(force = false)
        }
        "clicked_verify" -> {
          waitingForVerifyOutcome = true
          allowClickReverifyNow = false
          shouldCancelModal = false
          if (handle.isNotBlank()) markSkipped(handle, COMPLETED_TTL_MS)
          phase = AutomationPhase.VERIFYING_TASK
          phaseLabel = "Vérification PR"
          telemetry = "Vérification envoyée…"
          pushState(force = false)
        }
        "clicked_next", "fresh_start_modal" -> {
          noTaskIdleTicks = 0
          waitingForVerifyOutcome = false
          allowClickReverifyNow = false
          allowVerifyForCurrentTask = false
          shouldCancelModal = false
          inProgressConflictCount = 0
          phase = AutomationPhase.SCANNING_BROWSER
          phaseLabel = "Recherche tâche"
          telemetry = "Recherche prochaine tâche…"
          if (event == "fresh_start_modal") emitPrScan()
        }
        "places_taken" -> {
          skippedCount++
          noTaskIdleTicks = 0
          telemetry = "Places prises — suivante"
        }
        "scan_idle" -> {
          if (shouldCancelModal) {
            cancelWaitTicks++
            if (cancelWaitTicks >= 4) {
              cancelWaitTicks = 0
              startMyTasksUnblockRecovery()
              return@runCatching
            }
          }
          noTaskIdleTicks++
          val threshold = if (alert == PageAlertType.NO_TASKS) 4 else 18
          if (noTaskIdleTicks >= threshold) {
            noTaskIdleTicks = 0
            if (inspectRequested) {
              runMyTasksInspectionNow()
            } else {
              telemetry = "Actualisation PR Social…"
              web.reloadPr()
            }
          }
        }
        "modal_waiting" -> {
          if (waitingForVerifyOutcome) {
            verifyWaitTicks++
            if (verifyWaitTicks >= 6) {
              waitingForVerifyOutcome = false
              verifyWaitTicks = 0
              phase = AutomationPhase.NEXT_TASK
            }
          } else if (shouldCancelModal) {
            cancelWaitTicks++
            if (cancelWaitTicks >= 5) {
              cancelWaitTicks = 0
              startMyTasksUnblockRecovery()
            }
          } else {
            modalWaitTicks++
            if (modalWaitTicks >= 7) {
              modalWaitTicks = 0
              allowVerifyForCurrentTask = false
              if (handle.isNotBlank()) markSkipped(handle, FAILED_TTL_MS)
              shouldCancelModal = true
            }
          }
        }
      }
    }
  }

  fun onIgDomEventJson(json: String) {
    runCatching {
      val obj = JSONObject(json)
      val event = obj.optString("event", "")
      val reason = BrowserTaskEngine.normalizeCompactText(obj.optString("reason", ""), 100)
      if (pendingIgUrl.isBlank()) return@runCatching

      val eventUrl = obj.optString("url", "")
      if (event in setOf("ig_already_done", "ig_clicked", "ig_still_not_followed")) {
        val elapsedMs = clockMs() - pendingStartedAtMs
        val normEvent = normalizeUrlKey(eventUrl)
        val normTask = normalizeUrlKey(pendingIgUrl)
        val eventMatchesTarget = normEvent.isNotBlank() && normEvent == normTask
        if (isIgLoading && igProgress < 45 && elapsedMs < 1_500L && !eventMatchesTarget) return@runCatching
        val lower = eventUrl.lowercase().trimEnd('/')
        if (lower == "https://www.instagram.com" || lower == "https://instagram.com" || lower.contains("/explore/")) {
          return@runCatching
        }
        val normLast = normalizeUrlKey(lastCompletedIgUrl)
        if (normEvent.isNotBlank() && normLast.isNotBlank() && normEvent == normLast && normTask != normLast) {
          return@runCatching
        }
        val expectedH = pendingHandle.removePrefix("@").trim().lowercase()
        if (pendingAction == IgActionType.FOLLOW && expectedH.isNotBlank() && eventUrl.isNotBlank()) {
          val actualH = extractHandleFromUrl(eventUrl).removePrefix("@").lowercase()
          if (actualH.isNotBlank() && actualH != expectedH) return@runCatching
          val headerH = obj.optString("headerHandle", "").removePrefix("@").trim().lowercase()
          if (headerH.isNotBlank() && headerH != expectedH) return@runCatching
        }
      }

      when (event) {
        "ig_login_required" -> handleAlert("Connexion Instagram requise sur N$slotIndex")
        "ig_action_blocked" -> handleAlert(reason.ifBlank { "Instagram limite les actions sur N$slotIndex" })
        "ig_error" -> {
          if (pendingHandle.isNotBlank()) markSkipped(pendingHandle, FAILED_TTL_MS)
          markSkipped(normalizeUrlKey(pendingIgUrl), FAILED_TTL_MS)
          completeIgTask(success = false, alreadyDone = false, detail = reason.ifBlank { "Page IG indisponible" })
        }
        "ig_clicked" -> {
          igClickedForTask = true
          igHadAttemptForTask = true
          igClickedAtMs = clockMs()
          igAlreadyDoneCount = 0
          igAlreadyDoneFirstMs = 0L
          igStillBlueChecks = 0
          igFollowAttempts++
          telemetry = "Clic IG (#$igFollowAttempts) — anti-rebond…"
          pushState(force = false)
        }
        "ig_still_not_followed" -> {
          igStillBlueChecks++
          igAlreadyDoneCount = 0
          igAlreadyDoneFirstMs = 0L
          val elapsed = clockMs() - igClickedAtMs
          if (igFollowAttempts in 1 until MAX_IG_FOLLOW_ATTEMPTS && (elapsed >= 500L || igStillBlueChecks >= 2)) {
            igStillBlueChecks = 0
            igClickedForTask = false
            telemetry = "Rebond détecté — nouvel essai ${igFollowAttempts + 1}/$MAX_IG_FOLLOW_ATTEMPTS"
            pushState(force = false)
          } else if (igFollowAttempts >= MAX_IG_FOLLOW_ATTEMPTS && (elapsed >= 1_400L || igStillBlueChecks >= 3)) {
            if (igRecoveryReloadCount == 0 && pendingIgUrl.isNotBlank()) {
              igRecoveryReloadCount = 1
              igFollowAttempts = 0
              igStillBlueChecks = 0
              igClickedForTask = false
              isIgLoading = true
              telemetry = "Suivre bloqué → relance IG…"
              web.hardReloadIgUrl(pendingIgUrl)
              pushState(force = true)
            } else {
              completeIgTask(success = false, alreadyDone = false, detail = "Bouton Suivre bloqué après relance")
            }
          }
        }
        "ig_already_done" -> {
          val vs = obj.optString("visualState", "UNKNOWN")
          if (pendingAction != IgActionType.LIKE && vs == "BLUE_FOLLOW") {
            igClickedForTask = false
            igAlreadyDoneCount = 0
            igAlreadyDoneFirstMs = 0L
            return@runCatching
          }
          val nowMs = clockMs()
          if (igClickedForTask && followStickyDwellMs > 0L && (nowMs - igClickedAtMs) < followStickyDwellMs) {
            telemetry = "Stabilisation suivi…"
            return@runCatching
          }
          if (followConfirmGapMs > 0L) {
            if (igAlreadyDoneCount == 0) {
              igAlreadyDoneCount = 1
              igAlreadyDoneFirstMs = nowMs
              telemetry = "Double vérification IG…"
              return@runCatching
            }
            if (nowMs - igAlreadyDoneFirstMs < followConfirmGapMs) return@runCatching
          }
          if (!igConfirmedDone) {
            igConfirmedDone = true
            val didAct = igClickedForTask || igHadAttemptForTask || igFollowAttempts > 0
            completeIgTask(
              success = didAct,
              alreadyDone = !didAct,
              detail = reason.ifBlank { "Confirmé" },
            )
          }
        }
        "ig_scrolling_for_heart" -> {
          telemetry = reason.ifBlank { "Scroll recherche cœur ❤️…" }
          pushState(force = false)
        }
        "ig_loading" -> {
          telemetry = reason.ifBlank { "Chargement profil IG…" }
        }
      }
    }
  }

  private fun launchInstagramTask(url: String, action: IgActionType, handle: String) {
    if (!isRunning || isPaused) return
    val targetUrl = BrowserTaskEngine.normalizeInstagramTargetUrl(url)
    val now = clockMs()
    pendingIgUrl = targetUrl
    pendingAction = action
    pendingHandle = handle
    pendingStartedAtMs = now
    lastTaskIgUrl = targetUrl
    igClickedForTask = false
    igHadAttemptForTask = false
    igClickedAtMs = 0L
    igAlreadyDoneCount = 0
    igAlreadyDoneFirstMs = 0L
    igFollowAttempts = 0
    igStillBlueChecks = 0
    igConfirmedDone = false
    igRecoveryReloadCount = 0
    igProgress = 5
    igPageStartedSeen = false
    igNudged = false
    igRecoveryBypassDataSaver = false
    isIgLoading = true
    igLinkClickPendingHandle = ""
    igLinkFallbackTicks = 0
    allowVerifyForCurrentTask = false
    shouldCancelModal = false
    phase = AutomationPhase.OPENING_IG_WEB
    phaseLabel = "Action IG (${action.label})"
    telemetry = "${action.label} ${handle.ifBlank { "IG" }}…"
    web.bringIgToFront()
    web.loadIgUrl(targetUrl)
    startIgLoop(now)
    scheduleIgTimeout(now)
    pushState(force = true)
  }

  private fun completeIgTask(success: Boolean, alreadyDone: Boolean, detail: String) {
    timeoutJob?.cancel()
    igLoopJob?.cancel()
    val finishedUrl = pendingIgUrl
    val finishedAction = pendingAction
    val finishedHandle = pendingHandle
    lastCompletedIgUrl = igUrl.ifBlank { finishedUrl }
    pendingIgUrl = ""
    pendingHandle = ""
    igClickedForTask = false
    igConfirmedDone = false

    when {
      success -> {
        if (finishedAction == IgActionType.LIKE) likesDone++ else followsDone++
        tasksInCycle++
        if (finishedHandle.isNotBlank()) markSkipped(finishedHandle, COMPLETED_TTL_MS)
        markSkipped(normalizeUrlKey(finishedUrl), COMPLETED_TTL_MS)
        shouldCancelModal = false
        allowVerifyForCurrentTask = true
        phase = AutomationPhase.VERIFYING_TASK
        phaseLabel = "Vérification PR"
        telemetry = "${finishedAction.label} OK → Vérifier PR"
        SlotStateProvider.sendLog(context, slotIndex, LogLevel.SUCCESS, "${finishedAction.label} confirmé ($finishedHandle)", details = detail, category = LogCategory.WEB)
      }
      alreadyDone -> {
        skippedCount++
        if (finishedHandle.isNotBlank()) markSkipped(finishedHandle, COMPLETED_TTL_MS)
        markSkipped(normalizeUrlKey(finishedUrl), COMPLETED_TTL_MS)
        shouldCancelModal = false
        allowVerifyForCurrentTask = true
        phase = AutomationPhase.VERIFYING_TASK
        phaseLabel = "Déjà suivi → Vérifier"
        telemetry = "Déjà suivi protégé → retour PR"
        SlotStateProvider.sendLog(context, slotIndex, LogLevel.INFO, "Déjà suivi/aimé protégé ($finishedHandle)", category = LogCategory.ANTI_BOT)
      }
      else -> {
        errorsCount++
        if (finishedHandle.isNotBlank()) markSkipped(finishedHandle, FAILED_TTL_MS)
        markSkipped(normalizeUrlKey(finishedUrl), FAILED_TTL_MS)
        allowVerifyForCurrentTask = false
        shouldCancelModal = true
        phase = AutomationPhase.SCANNING_BROWSER
        phaseLabel = "Annulation tâche"
        telemetry = "IG bloqué ($detail) → annulation PR"
        SlotStateProvider.sendLog(context, slotIndex, LogLevel.WARNING, "Tâche IG ignorée : $detail", details = finishedUrl, category = LogCategory.WEB)
      }
    }
    pushState(force = true)

    val settleMs = if (success || alreadyDone) {
      if (useCustomTimingsMs) preVerifyDelayMs.coerceAtLeast(0L) else preVerifyDelayMs.coerceAtLeast(600L)
    } else {
      minOf(timings.returnToBrowserDelayMs, 500L).coerceAtLeast(0L)
    }
    preVerifyJob?.cancel()
    preVerifyBlockedUntilMs = if (settleMs > 0L) clockMs() + settleMs else 0L
    web.bringPrToFront()
    preVerifyJob = scope.launch {
      if (settleMs > 0L) delay(settleMs)
      preVerifyBlockedUntilMs = 0L
      if (isRunning && !isPaused && pendingIgUrl.isBlank()) {
        emitPrScan()
      }
    }
  }

  private fun scheduleIgTimeout(taskStartedAtMs: Long) {
    timeoutJob?.cancel()
    val timeoutMs = if (useCustomTimingsMs) timings.igTimeoutMs else timings.igTimeoutMs.coerceAtLeast(10_000L)
    if (timeoutMs <= 0L) return
    timeoutJob = scope.launch {
      delay(timeoutMs)
      if (!isRunning || isPaused) return@launch
      if (pendingStartedAtMs == taskStartedAtMs && pendingIgUrl.isNotBlank() && !igConfirmedDone) {
        if (igRecoveryReloadCount == 0) {
          igRecoveryReloadCount = 1
          igRecoveryBypassDataSaver = true
          igPageStartedSeen = false
          igNudged = true
          igProgress = 5
          igClickedForTask = false
          igAlreadyDoneCount = 0
          igAlreadyDoneFirstMs = 0L
          isIgLoading = true
          telemetry = "Relance IG auto (aucun arrêt)…"
          logSlot(LogLevel.WARNING, "Délai IG atteint — relance auto sans arrêt", details = pendingIgUrl, category = LogCategory.WEB)
          web.hardReloadIgUrl(pendingIgUrl)
          scheduleIgTimeout(taskStartedAtMs)
          pushState(force = true)
          return@launch
        }
        completeIgTask(success = false, alreadyDone = false, detail = "Page IG bloquée après relance")
      }
    }
  }

  private fun startDomLoop() {
    domLoopJob?.cancel()
    domLoopJob = scope.launch {
      while (isActive && isRunning && !isPaused) {
        if (pendingIgUrl.isBlank() && !isPrLoading && !isInspectingMyTasks && status != SlotRunStatus.COOLING_DOWN) {
          emitPrScan()
        }
        val minScan = if (useCustomTimingsMs) 16L else 160L
        val wait = PrTurboSpeedEngine.applyJitter(timings.domScanIntervalMs, timings.jitterPercent).coerceAtLeast(minScan)
        delay(wait)
      }
    }
  }

  private fun startIgLoop(taskStartedAtMs: Long) {
    igLoopJob?.cancel()
    igLoopJob = scope.launch {
      val initialWait = if (useCustomTimingsMs) timings.igLoadWaitMs else timings.igLoadWaitMs.coerceAtLeast(350L)
      if (initialWait > 0L) {
        delay(PrTurboSpeedEngine.applyJitter(initialWait, timings.jitterPercent))
      }
      while (isActive && isRunning && !isPaused && pendingStartedAtMs == taskStartedAtMs && pendingIgUrl.isNotBlank()) {
        val elapsedMs = clockMs() - taskStartedAtMs
        if (elapsedMs >= 4_500L && !igNudged && (!igPageStartedSeen || igProgress <= 20)) {
          igNudged = true
          isIgLoading = true
          igProgress = 5
          web.hardReloadIgUrl(pendingIgUrl)
        }
        if (!isIgLoading || igProgress >= 45 || elapsedMs >= 1_500L) {
          emitIgScan(forceAllowDuringLoad = true)
        }
        val rawPoll = if (igClickedForTask) timings.igVerifyDelayMs else timings.igPollIntervalMs
        val minSafe = if (useCustomTimingsMs) 16L else if (igClickedForTask) 280L else 160L
        val poll = PrTurboSpeedEngine.applyJitter(rawPoll, timings.jitterPercent).coerceAtLeast(minSafe)
        delay(poll)
      }
    }
  }

  private fun emitPrScan() {
    if (!isRunning || isPaused || pendingIgUrl.isNotBlank() || isPrLoading || isInspectingMyTasks) return
    val stepCooldown = if (useCustomTimingsMs) {
      (timings.domClickDelayMs * 2L).coerceAtLeast(0L)
    } else {
      (timings.domClickDelayMs * 2L).coerceIn(300L, 1_800L)
    }
    if (isRecoveringInProgressTask) {
      if (prUrl.contains("/my-tasks", ignoreCase = true)) {
        web.evaluatePrJs(BrowserTaskEngine.buildMyTasksUnblockScript(stepCooldown))
      }
      return
    }
    val now = clockMs()
    if (preVerifyBlockedUntilMs > 0L && now < preVerifyBlockedUntilMs) return
    if (lastReverifyAllowedAtMs > 0L && now < lastReverifyAllowedAtMs) return
    val script = BrowserTaskEngine.buildDomActionScript(
      site = TaskSite.PR_SOCIAL,
      phaseName = phase.name,
      allowOpenTask = phase == AutomationPhase.SCANNING_BROWSER && !shouldCancelModal && !waitingForVerifyOutcome,
      allowClickVerify = phase == AutomationPhase.VERIFYING_TASK && allowVerifyForCurrentTask && !shouldCancelModal,
      allowClickNext = phase == AutomationPhase.NEXT_TASK && !shouldCancelModal,
      skipComments = skipComments,
      skippedHandlesJson = skippedHandlesJson(),
      stepCooldownMs = stepCooldown,
      allowCancelTask = shouldCancelModal,
      allowClickReverify = allowClickReverifyNow,
      waitingForVerifyOutcome = waitingForVerifyOutcome,
      followOnly = followOnlyMode,
      directTurboVerify = false,
    )
    web.evaluatePrJs(script)
  }

  private fun startMyTasksUnblockRecovery() {
    if (isRecoveringInProgressTask || !isRunning || isPaused) return
    isRecoveringInProgressTask = true
    shouldCancelModal = false
    allowVerifyForCurrentTask = false
    waitingForVerifyOutcome = false
    allowClickReverifyNow = false
    phase = AutomationPhase.SCANNING_BROWSER
    phaseLabel = "Déblocage tâche"
    telemetry = "Déblocage « tâche en cours » via Mes tâches…"
    SlotStateProvider.sendLog(context, slotIndex, LogLevel.WARNING, "Blocage « Vous avez une tâche en cours » → nettoyage via Mes tâches", category = LogCategory.WEB)
    pushState(force = true)
    web.loadPrUrl(MY_TASKS_URL)
    recoveryJob?.cancel()
    recoveryJob = scope.launch {
      delay(10_500L)
      if (isRecoveringInProgressTask) {
        finishMyTasksUnblockRecovery("Délai atteint → retour tâches")
      }
    }
  }

  private fun finishMyTasksUnblockRecovery(reason: String) {
    recoveryJob?.cancel()
    recoveryJob = null
    if (!isRecoveringInProgressTask) return
    isRecoveringInProgressTask = false
    inProgressConflictCount = 0
    lastInProgressConflictAtMs = 0L
    shouldCancelModal = false
    allowVerifyForCurrentTask = false
    cancelWaitTicks = 0
    noTaskIdleTicks = 0
    phase = AutomationPhase.SCANNING_BROWSER
    phaseLabel = "Analyse PR Social"
    telemetry = "$reason → retour tâches"
    SlotStateProvider.sendLog(context, slotIndex, LogLevel.SUCCESS, "Mes tâches : $reason", category = LogCategory.WEB)
    pushState(force = true)
    if (isRunning && !isPaused) {
      web.loadPrUrl(TaskSite.PR_SOCIAL.tasksUrl)
    }
  }

  private fun emitIgScan(forceAllowDuringLoad: Boolean = false) {
    if (!isRunning || isPaused || pendingIgUrl.isBlank() || (isIgLoading && !forceAllowDuringLoad)) return
    val stepCooldown = if (useCustomTimingsMs) {
      (timings.domClickDelayMs * 2L).coerceAtLeast(0L)
    } else {
      (timings.domClickDelayMs * 2L).coerceIn(300L, 1_500L)
    }
    val script = InstagramWebEngine.buildInstagramActionScript(
      actionType = pendingAction,
      stepCooldownMs = stepCooldown,
      verifyOnly = igClickedForTask,
    )
    web.evaluateIgJs(script)
  }

  private fun startCooldownMs(reason: String, durationMs: Long, resetCycle: Boolean) {
    if (durationMs <= 0L) {
      cooldownRemainingSec = 0
      if (resetCycle) tasksInCycle = 0
      status = SlotRunStatus.RUNNING
      phase = AutomationPhase.SCANNING_BROWSER
      phaseLabel = "Reprise immédiate"
      telemetry = "Pause 0 ms → cycle suivant"
      pushState(force = true)
      return
    }
    if (cooldownJob?.isActive == true) return
    val totalSec = ((durationMs + 999L) / 1_000L).toInt().coerceAtLeast(1)
    status = SlotRunStatus.COOLING_DOWN
    phase = AutomationPhase.COOLING_DOWN
    cooldownRemainingSec = totalSec
    phaseLabel = "Pause dynamique"
    telemetry = reason
    SlotStateProvider.sendLog(context, slotIndex, LogLevel.INFO, reason, category = LogCategory.SYSTEM)
    pushState(force = true)
    cooldownJob = scope.launch {
      var remainingMs = durationMs
      if (durationMs >= 20_000L && !isInspectingMyTasks) {
        delay(800L)
        if (isRunning && !isPaused && !isInspectingMyTasks) {
          runMyTasksInspectionNow()
        }
      }
      while (isActive && remainingMs > 0L && isRunning) {
        if (!isPaused) {
          val remSec = ((remainingMs + 999L) / 1_000L).toInt().coerceAtLeast(1)
          cooldownRemainingSec = remSec
          val mtTag = if (myTasksSnapshot.hasData) " • ${myTasksSnapshot.verifyingCount} vérif. / ${myTasksSnapshot.paidCount} payées" else ""
          telemetry = String.format("Pause • reprise %02d:%02d%s", remSec / 60, remSec % 60, mtTag)
          if (remSec % 5 == 0 || remSec <= 10) pushState(force = true)
          val step = minOf(1_000L, remainingMs)
          delay(step)
          remainingMs -= step
        } else {
          delay(500L)
        }
      }
      if (isRunning && !isPaused) {
        cooldownRemainingSec = 0
        if (resetCycle) tasksInCycle = 0
        status = SlotRunStatus.RUNNING
        phase = AutomationPhase.SCANNING_BROWSER
        phaseLabel = "Reprise cycle"
        telemetry = "Fin de pause — reprise des tâches"
        SlotStateProvider.sendLog(context, slotIndex, LogLevel.SUCCESS, "Fin de pause — reprise auto", category = LogCategory.SYSTEM)
        web.loadPrUrl(TaskSite.PR_SOCIAL.tasksUrl)
        pushState(force = true)
      }
    }
  }

  private fun handleAlert(message: String) {
    isPaused = true
    status = SlotRunStatus.ALERT
    phase = AutomationPhase.WAITING_FOR_USER
    phaseLabel = "Alerte compte"
    alertMessage = message
    telemetry = message
    domLoopJob?.cancel()
    igLoopJob?.cancel()
    timeoutJob?.cancel()
    SlotStateProvider.sendLog(context, slotIndex, LogLevel.WARNING, message, category = LogCategory.ANTI_BOT)
    pushState(force = true)
  }

  private fun runMyTasksInspectionNow() {
    inspectRequested = false
    tasksSinceLastInspect = 0
    isInspectingMyTasks = true
    telemetry = "Inspection pr.social/my-tasks…"
    pushState(force = true)
    web.loadPrUrl(MY_TASKS_URL)
    inspectJob?.cancel()
    inspectJob = scope.launch {
      delay(8_500L)
      if (isInspectingMyTasks) {
        isInspectingMyTasks = false
        if (isRunning) web.loadPrUrl(TaskSite.PR_SOCIAL.tasksUrl)
        pushState(force = true)
      }
    }
  }

  private fun handleMyTasksEvent(obj: JSONObject) {
    isInspectingMyTasks = false
    inspectJob?.cancel()
    val rawText = obj.optString("text", "")
    myTasksSnapshot = if (rawText.isNotBlank()) {
      com.example.automation.PrSocialMyTasksParser.parseFromText(rawText, clockMs())
    } else {
      MyTasksSnapshot(
        inProgressCount = obj.optInt("inProgress", 0),
        verifyingCount = obj.optInt("verifying", 0),
        rejectedCount = obj.optInt("rejected", 0),
        paidCount = obj.optInt("paid", 0),
        todayEarningsText = obj.optString("today", ""),
        last30DaysEarningsText = obj.optString("last30d", ""),
        lastCheckedAtMs = clockMs(),
      )
    }
    if (myTasksSnapshot.lifetimeEarningsUsd > liveBalanceUsd) {
      liveBalanceUsd = maxOf(liveBalanceUsd, myTasksSnapshot.todayEarningsUsd)
    }
    SlotStateProvider.sendLog(
      context,
      slotIndex,
      LogLevel.INFO,
      "Mes tâches : ${myTasksSnapshot.verifyingCount} vérif. • ${myTasksSnapshot.rejectedCount} rejet. • ${myTasksSnapshot.paidCount} payées • Total ${myTasksSnapshot.lifetimeEarningsText}",
      category = LogCategory.WEB,
    )
    if (isRunning && cooldownRemainingSec <= 0) {
      telemetry = "Mes tâches lu ✓ (${myTasksSnapshot.verifyingCount} vérif.)"
      web.loadPrUrl(TaskSite.PR_SOCIAL.tasksUrl)
    } else {
      telemetry = "Pause • ${myTasksSnapshot.verifyingCount} vérif. • ${myTasksSnapshot.lifetimeEarningsText}"
    }
    pushState(force = true)
  }

  private fun buildMyTasksScrapeScript(): String = """
    (function() {
      try {
        if (!window.PrTurboBridge) return;
        var text = (document.body ? (document.body.innerText || document.body.textContent || '') : '').replace(/\u00a0/g, ' ');
        window.PrTurboBridge.onDomEvent(JSON.stringify({
          event: 'my_tasks_snapshot',
          url: location.href || '',
          text: text.slice(0, 6000)
        }));
      } catch (e) {}
    })();
  """.trimIndent()

  private fun refreshConfigFromMain() {
    val b = SlotStateProvider.fetchConfig(context) ?: return
    val speed = b.getInt("speedPercent", 100)
    val fastRec = b.getBoolean("fastRecognitionEnabled", false)
    val useCustom = b.getBoolean("useCustomTimingsMs", false)
    useCustomTimingsMs = useCustom
    timings = if (useCustom) {
      PrTurboTimings(
        speedPercent = speed,
        modeLabel = "Manuel ms",
        domScanIntervalMs = b.getLong("domScanIntervalMs", 350L).coerceAtLeast(0L),
        domClickDelayMs = b.getLong("domClickDelayMs", 180L).coerceAtLeast(0L),
        igLoadWaitMs = b.getLong("igLoadWaitMs", 900L).coerceAtLeast(0L),
        igPollIntervalMs = b.getLong("igPollIntervalMs", 220L).coerceAtLeast(0L),
        igVerifyDelayMs = b.getLong("igVerifyDelayMs", 650L).coerceAtLeast(0L),
        igTimeoutMs = b.getLong("igTimeoutMs", 15_000L).coerceAtLeast(0L),
        returnToBrowserDelayMs = b.getLong("returnToBrowserDelayMs", 1_200L).coerceAtLeast(0L),
        jitterPercent = b.getInt("jitterPercent", 5),
        maxTasksPerHour = b.getInt("maxTasksPerHour", 240),
      )
    } else {
      PrTurboSpeedEngine.computeTimings(speedPercent = speed, fastRecognitionEnabled = fastRec)
    }
    skipComments = b.getBoolean("skipComments", true)
    followOnlyMode = b.getBoolean("followOnlyMode", true)
    dataSaverEnabled = b.getBoolean("dataSaverEnabled", true)
    cycleBreakEnabled = b.getBoolean("cycleBreakEnabled", true)
    cycleMaxTasks = b.getInt("cycleMaxTasks", 50).coerceIn(10, 300)
    cycleBreakMinutes = b.getInt("cycleBreakMinutes", 30).coerceIn(1, 120)
    preVerifyDelayMs = b.getLong("effectivePreVerifyDelayMs", timings.returnToBrowserDelayMs).coerceAtLeast(0L)
    reverifyDelayMs = b.getLong("effectiveReverifyDelayMs", 6_000L).coerceAtLeast(0L)
    cycleBreakDurationMs = b.getLong("effectiveCycleBreakMs", cycleBreakMinutes * 60_000L).coerceAtLeast(0L)
    hourlyCapCooldownMs = b.getLong("effectiveHourlyCooldownMs", 60_000L).coerceAtLeast(0L)
    followStickyDwellMs = b.getLong("effectiveFollowStickyDwellMs", FOLLOW_STICKY_DWELL_MS).coerceAtLeast(0L)
    followConfirmGapMs = b.getLong("effectiveFollowConfirmGapMs", FOLLOW_CONFIRM_GAP_MS).coerceAtLeast(0L)
    reverifyDelaySec = b.getInt("reverifyDelaySec", 6)
  }

  private fun resetTaskTransientState() {
    pendingIgUrl = ""
    pendingHandle = ""
    pendingStartedAtMs = 0L
    igClickedForTask = false
    igHadAttemptForTask = false
    igClickedAtMs = 0L
    igAlreadyDoneCount = 0
    igAlreadyDoneFirstMs = 0L
    igFollowAttempts = 0
    igStillBlueChecks = 0
    igConfirmedDone = false
    igRecoveryReloadCount = 0
    igProgress = 0
    igPageStartedSeen = false
    igNudged = false
    igRecoveryBypassDataSaver = false
    igLinkClickPendingHandle = ""
    igLinkFallbackTicks = 0
    shouldCancelModal = false
    allowVerifyForCurrentTask = false
    waitingForVerifyOutcome = false
    allowClickReverifyNow = false
    reverifyAttempts = 0
    lastReverifyAllowedAtMs = 0L
    preVerifyBlockedUntilMs = 0L
    noTaskIdleTicks = 0
    verifyWaitTicks = 0
    modalWaitTicks = 0
    cancelWaitTicks = 0
    isRecoveringInProgressTask = false
    inProgressConflictCount = 0
    lastInProgressConflictAtMs = 0L
    recoveryJob?.cancel()
    recoveryJob = null
  }

  private fun normalizeUrlKey(url: String): String =
    url.trim().lowercase().substringBefore('?').trimEnd('/')

  private fun extractHandleFromUrl(url: String): String {
    val clean = normalizeUrlKey(url)
    val path = clean.substringAfter("instagram.com/", "").substringAfter("instagr.am/", "")
    if (path.isBlank()) return ""
    val seg = path.substringBefore('/')
    if (seg in setOf("p", "reel", "reels", "tv", "stories", "explore", "accounts", "direct")) return ""
    return if (seg.length in 2..32) "@$seg" else ""
  }

  private fun isRecentlySkipped(url: String, handle: String): Boolean {
    val now = clockMs()
    val uk = normalizeUrlKey(url)
    val ch = handle.trim().lowercase()
    synchronized(skippedHandles) {
      if (ch.isNotBlank() && (skippedHandles[ch] ?: 0L) >= now) return true
      if (uk.isNotBlank() && (skippedHandles[uk] ?: 0L) >= now) return true
    }
    return false
  }

  private fun markSkipped(key: String, ttlMs: Long) {
    val clean = key.trim().lowercase()
    if (clean.isBlank()) return
    synchronized(skippedHandles) {
      skippedHandles[clean] = clockMs() + ttlMs
      if (skippedHandles.size > 60) skippedHandles.keys.firstOrNull()?.let { skippedHandles.remove(it) }
    }
  }

  private fun skippedHandlesJson(): String {
    val now = clockMs()
    val arr = JSONArray()
    synchronized(skippedHandles) {
      val it = skippedHandles.entries.iterator()
      while (it.hasNext()) {
        val e = it.next()
        if (e.value < now) it.remove() else arr.put(e.key)
      }
    }
    return arr.toString()
  }

  private fun pushState(force: Boolean) {
    val now = clockMs()
    if (!force && now - lastPushAtMs < 650L) return
    lastPushAtMs = now
    val b = Bundle().apply {
      putInt(SlotStateProvider.KEY_SLOT_INDEX, slotIndex)
      putBoolean("prConnected", prConnected)
      putBoolean("igConnected", igConnected)
      putString("status", status.name)
      putString("phaseLabel", phaseLabel)
      putString("telemetry", telemetry)
      putInt("followsDone", followsDone)
      putInt("likesDone", likesDone)
      putInt("skippedCount", skippedCount)
      putInt("errorsCount", errorsCount)
      putInt("cycleNumber", cycleNumber)
      putInt("tasksInCycle", tasksInCycle)
      putInt("cooldownRemainingSec", cooldownRemainingSec)
      putDouble("liveBalanceUsd", liveBalanceUsd)
      putString("alertMessage", alertMessage)
      if (myTasksSnapshot.hasData) {
        putBoolean("hasMyTasks", true)
        putInt("mtInProgress", myTasksSnapshot.inProgressCount)
        putInt("mtVerifying", myTasksSnapshot.verifyingCount)
        putInt("mtRejected", myTasksSnapshot.rejectedCount)
        putInt("mtPaid", myTasksSnapshot.paidCount)
        putInt("mtTotalListed", myTasksSnapshot.totalListedTasks)
        putString("mtToday", myTasksSnapshot.todayEarningsText)
        putDouble("mtTodayUsd", myTasksSnapshot.todayEarningsUsd)
        putInt("mtTodayVerified", myTasksSnapshot.todayVerifiedTasks)
        putString("mt30d", myTasksSnapshot.last30DaysEarningsText)
        putDouble("mt30dUsd", myTasksSnapshot.last30DaysEarningsUsd)
        putInt("mt30dVerified", myTasksSnapshot.last30DaysVerifiedTasks)
        putString("mtLifetime", myTasksSnapshot.lifetimeEarningsText)
        putDouble("mtLifetimeUsd", myTasksSnapshot.lifetimeEarningsUsd)
        putInt("mtLifetimeVerified", myTasksSnapshot.lifetimeVerifiedTasks)
        putLong("mtCheckedAtMs", myTasksSnapshot.lastCheckedAtMs)
      }
    }
    if (onDirectStatePush != null) {
      onDirectStatePush.invoke(slotIndex, b)
    } else {
      SlotStateProvider.reportState(context, b)
    }
  }

  private fun logSlot(
    level: LogLevel,
    message: String,
    details: String? = null,
    category: LogCategory = LogCategory.WEB,
  ) {
    if (onDirectLog != null) {
      onDirectLog.invoke(slotIndex, level, message, details, category)
    } else {
      SlotStateProvider.sendLog(context, slotIndex, level, message, details, category)
    }
  }
}
