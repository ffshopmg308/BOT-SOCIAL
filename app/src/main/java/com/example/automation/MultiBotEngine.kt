package com.example.automation

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import kotlin.math.abs
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class WindowCandidate(
  val windowId: Int,
  val bounds: Rect,
  val isFocused: Boolean,
  val packageName: String,
  val root: AccessibilityNodeInfo,
)

class MultiBotEngine(
  private val ocrRecognizer: OcrScreenRecognizer,
  private val host: Host,
) {

  interface Host {
    fun getServiceContext(): Context
    fun getScreenDimensions(): Pair<Int, Int>
    fun getOverlayBounds(): Rect?
    fun getAllAppWindows(): List<WindowCandidate>
    fun captureWindowTree(
      root: AccessibilityNodeInfo,
      enhancedCompatibility: Boolean,
    ): Pair<List<UiNodeSnapshot>, Map<Int, AccessibilityNodeInfo>>
    suspend fun captureFullScreenBitmap(
      onScreenshotError: (Int) -> Unit,
      onOcrError: (String) -> Unit,
    ): Bitmap?
    suspend fun dispatchTapAndAwait(
      absX: Int,
      absY: Int,
      screenW: Int,
      screenH: Int,
      durationOverrideMs: Long? = null,
    ): Boolean
    suspend fun dispatchSwipeAndAwait(
      startX: Int,
      startY: Int,
      endX: Int,
      endY: Int,
      durationMs: Long,
    ): Boolean
    fun performNodeClick(rawNode: AccessibilityNodeInfo?): Boolean
    fun pasteUrlIntoNode(rawNode: AccessibilityNodeInfo, screenW: Int, screenH: Int): Boolean
    suspend fun navigateWindowToTasksUrl(
      windowId: Int,
      urlBar: UiNodeSnapshot,
      zoneRect: Rect,
      screenW: Int,
      screenH: Int,
    ): Boolean
    fun performGlobalBack(): Boolean
  }

  private class BotSession(val botIndex: Int) {
    var currentEventStage: TaskEventStage = TaskEventStage.SELECT_TASK
    var initialStageSynced: Boolean = false
    var hasFollowedCurrentTask: Boolean = false
    var verifiedThisTask: Boolean = false
    var hasEnteredInstagramForTask: Boolean = false
    var enteredWebInstagramForTask: Boolean = false
    var firstEnteredInstagramMs: Long = 0L
    var hasClickedVerifyForTask: Boolean = false
    var verifyTapRetries: Int = 0
    var followReturnAttempts: Int = 0
    var lastFollowTapTimeMs: Long = 0L
    var lastFollowTapY: Int = -1
    var preFollowedConfirmStreak: Int = 0
    var lastStartTapTimeMs: Long = 0L
    var hasConfirmedStartGreyOrStep4: Boolean = false
    var awaitingProfileLinkAfterStart: Boolean = false
    var lastLinkTapTimeMs: Long = 0L
    var awaitingInstagramUntilMs: Long = 0L
    var pendingWebReturnAtMs: Long = 0L
    var returnBrowserSettlingUntilMs: Long = 0L
    var modalOpeningSettlingUntilMs: Long = 0L
    var nextTaskSettlingUntilMs: Long = 0L
    var lastSwipeUpTimeMs: Long = 0L
    var selectScrollSwipeCount: Int = 0
    var tooFastDetectedAtMs: Long = 0L
    var tooFastRetryCount: Int = 0
    var instagramProfileReadyAtMs: Long = 0L
    var instagramMediaReadyAtMs: Long = 0L
    var followTapAttempts: Int = 0
    var startErrorRetryCount: Int = 0
    var likeTapAttempts: Int = 0
    var lastLikeTapTimeMs: Long = 0L
    var lastLikeTapX: Int = -1
    var lastLikeTapY: Int = -1
    var likeScrollAttempts: Int = 0
    var lastLikeScrollTimeMs: Long = 0L
    var lastCompletedTargetHandle: String? = null
    var lastActionTimeMs: Long = 0L
    var lastDecisionKind: String? = null
    var lastTapWasUnfocused: Boolean = false
    var lastUrlNavigateTimeMs: Long = 0L
    var lastBannerOcrCheckMs: Long = 0L
    var waitingReasonCount: Int = 0
    var lastStageProgressMs: Long = System.currentTimeMillis()
    var latestOcrNodes: List<UiNodeSnapshot> = emptyList()
    var pendingRewardUsd: Double = 0.0
    var activeTaskType: InstagramTaskType = InstagramTaskType.FOLLOW_ACCOUNT
    var activeTargetHandle: String? = null
    var postVerifyUntilMs: Long = 0L
    var cachedNextDecision: ScreenDecision.WaitAndTapNextTask? = null

    fun resetPerTask() {
      verifiedThisTask = false
      hasEnteredInstagramForTask = false
      enteredWebInstagramForTask = false
      firstEnteredInstagramMs = 0L
      hasClickedVerifyForTask = false
      verifyTapRetries = 0
      followReturnAttempts = 0
      waitingReasonCount = 0
      lastDecisionKind = null
      lastTapWasUnfocused = false
      lastBannerOcrCheckMs = 0L
      lastFollowTapTimeMs = 0L
      lastFollowTapY = -1
      preFollowedConfirmStreak = 0
      lastStartTapTimeMs = 0L
      hasConfirmedStartGreyOrStep4 = false
      awaitingProfileLinkAfterStart = false
      lastLinkTapTimeMs = 0L
      awaitingInstagramUntilMs = 0L
      pendingWebReturnAtMs = 0L
      returnBrowserSettlingUntilMs = 0L
      modalOpeningSettlingUntilMs = 0L
      nextTaskSettlingUntilMs = 0L
      lastSwipeUpTimeMs = 0L
      selectScrollSwipeCount = 0
      tooFastDetectedAtMs = 0L
      tooFastRetryCount = 0
      instagramProfileReadyAtMs = 0L
      instagramMediaReadyAtMs = 0L
      followTapAttempts = 0
      startErrorRetryCount = 0
      likeTapAttempts = 0
      lastLikeTapTimeMs = 0L
      lastLikeTapX = -1
      lastLikeTapY = -1
      likeScrollAttempts = 0
      lastLikeScrollTimeMs = 0L
      latestOcrNodes = emptyList()
      hasFollowedCurrentTask = false
      pendingRewardUsd = 0.0
      activeTargetHandle = null
      postVerifyUntilMs = 0L
      cachedNextDecision = null
      currentEventStage = TaskEventStage.SELECT_TASK
      lastStageProgressMs = System.currentTimeMillis()
    }
  }

  private val gestureMutex = Mutex()
  private val sessions = mutableMapOf<Int, BotSession>()
  private var roundRobinCursor = 0
  private var lastScreenshotTimeMs = 0L
  private var ocrRateLimitUntilMs = 0L
  private var lastGlobalGestureMs = 0L

  fun resetAllSessions() {
    sessions.clear()
    roundRobinCursor = 0
    lastScreenshotTimeMs = 0L
    ocrRateLimitUntilMs = 0L
    lastGlobalGestureMs = 0L
    MultiBotCoordinator.resetRuntimeStates()
  }

  private fun sessionFor(botIndex: Int): BotSession =
    sessions.getOrPut(botIndex) { BotSession(botIndex) }

  private data class BotTickSnapshot(
    val botIdx: Int,
    val matchedWin: WindowCandidate?,
    val effectiveRect: Rect,
    val zoneW: Int,
    val zoneH: Int,
    val pkg: String,
    val isBrowserOrWebWindow: Boolean,
    val localSnapshots: List<UiNodeSnapshot>,
    val localRawNodes: Map<Int, AccessibilityNodeInfo>,
    val isOnPrSocial: Boolean,
    val isOnIgWeb: Boolean,
    val treeHasPrSocialModal: Boolean,
    val treeDecision: ScreenDecision,
    val skipForCooldown: Boolean,
    val postVerifyRemainingMs: Long,
  )

  suspend fun runMultiBotTick(
    globalState: AutomationState,
    workDispatcher: CoroutineDispatcher,
    onScreenshotError: (Int) -> Unit,
    onOcrError: (String) -> Unit,
  ) {
    val config = MultiBotCoordinator.state.value
    if (config.isConfiguringZones) {
      AutomationCoordinator.updateTelemetry("Configuration des zones Multi-Bot en cours…")
      return
    }
    val botCount = config.botCount.coerceIn(MultiBotConfigState.MIN_BOTS, MultiBotConfigState.MAX_BOTS)
    val zones =
      if (config.zones.size == botCount) config.zones
      else MultiBotConfigState.buildDefaultZones(botCount)

    val (screenW, screenH) = host.getScreenDimensions()
    val perf = globalState.performanceProfile
    val allWindows = host.getAllAppWindows()
    val zoneRects = zones.map { it.toPixelRect(screenW, screenH) }
    val assignedWindows = assignWindowsToZones(allWindows, zoneRects)
    val canRunOcr = globalState.effectiveOcrEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
    val hudBounds = host.getOverlayBounds()
    val tickStartNow = System.currentTimeMillis()

    // Phase 1: Parallel Accessibility tree capture & calibration across all bot windows.
    val preSnapshots =
      coroutineScope {
        (0 until botCount).map { botIdx ->
          async(workDispatcher) {
            val session = sessionFor(botIdx)
            val configuredZoneRect = zoneRects[botIdx]
            val matchedWin = assignedWindows[botIdx]
            val effectiveRect = matchedWin?.bounds ?: configuredZoneRect
            val zoneW = effectiveRect.width().coerceAtLeast(100)
            val zoneH = effectiveRect.height().coerceAtLeast(100)
            val pkg = matchedWin?.packageName.orEmpty()
            val isBrowserOrWebWindow = pkg.isNotBlank() && pkg !in AutomationConfig.INSTAGRAM_PACKAGES

            val postRem = if (session.postVerifyUntilMs > 0L) session.postVerifyUntilMs - tickStartNow else 0L
            val inSettling =
              tickStartNow < session.returnBrowserSettlingUntilMs ||
                tickStartNow < session.modalOpeningSettlingUntilMs ||
                tickStartNow < session.nextTaskSettlingUntilMs
            if (postRem > 0L || inSettling) {
              return@async BotTickSnapshot(
                botIdx = botIdx,
                matchedWin = matchedWin,
                effectiveRect = effectiveRect,
                zoneW = zoneW,
                zoneH = zoneH,
                pkg = pkg,
                isBrowserOrWebWindow = isBrowserOrWebWindow,
                localSnapshots = emptyList(),
                localRawNodes = emptyMap(),
                isOnPrSocial = false,
                isOnIgWeb = false,
                treeHasPrSocialModal = false,
                treeDecision = ScreenDecision.WaitingForScreen("Temporisation…"),
                skipForCooldown = true,
                postVerifyRemainingMs = postRem,
              )
            }

            val (localSnapshots, localRawNodes) =
              if (matchedWin != null) {
                val (rawSnapshots, rawMap) =
                  withTimeoutOrNull(950L) {
                    host.captureWindowTree(matchedWin.root, enhancedCompatibility = !globalState.effectiveOcrEnabled)
                  } ?: (emptyList<UiNodeSnapshot>() to emptyMap())
                filterAndTranslateNodesToZone(rawSnapshots, effectiveRect) to rawMap
              } else {
                emptyList<UiNodeSnapshot>() to emptyMap()
              }

            val isOnPrSocial =
              pkg !in AutomationConfig.INSTAGRAM_PACKAGES &&
                isPrSocialPageInZone(localSnapshots, zoneH)
            val isOnIgWeb =
              pkg in AutomationConfig.INSTAGRAM_PACKAGES ||
                (!isOnPrSocial &&
                  (isInstagramBrowserInZone(localSnapshots, zoneH) ||
                    NodeCalibrator.hasInstagramProfileStructure(localSnapshots, zoneH) ||
                    (session.activeTaskType == InstagramTaskType.LIKE_POST &&
                      NodeCalibrator.hasInstagramMediaStructure(localSnapshots, zoneH))))
            val treeHasPrSocialModal =
              pkg !in AutomationConfig.INSTAGRAM_PACKAGES &&
                NodeCalibrator.hasPrSocialModalMarkers(localSnapshots)

            val expectedStageArg = if (session.initialStageSynced) session.currentEventStage else null
            val treeDecision =
              if (localSnapshots.isEmpty()) {
                ScreenDecision.WaitingForScreen("Zone Bot ${botIdx + 1} sans fenêtre")
              } else {
                NodeCalibrator.analyzeScreen(
                  packageName = pkg,
                  nodes = localSnapshots,
                  screenWidth = zoneW,
                  screenHeight = zoneH,
                  hasFollowedCurrentTask = session.hasFollowedCurrentTask,
                  preferInstagramLite = false, // 100% Web
                  expectedStage = expectedStageArg,
                  taskType = session.activeTaskType,
                  forceBrowserContext = isBrowserOrWebWindow,
                )
              }

            BotTickSnapshot(
              botIdx = botIdx,
              matchedWin = matchedWin,
              effectiveRect = effectiveRect,
              zoneW = zoneW,
              zoneH = zoneH,
              pkg = pkg,
              isBrowserOrWebWindow = isBrowserOrWebWindow,
              localSnapshots = localSnapshots,
              localRawNodes = localRawNodes,
              isOnPrSocial = isOnPrSocial,
              isOnIgWeb = isOnIgWeb,
              treeHasPrSocialModal = treeHasPrSocialModal,
              treeDecision = treeDecision,
              skipForCooldown = false,
              postVerifyRemainingMs = postRem,
            )
          }
        }.awaitAll()
      }

    // Update IG Web entry flags safely on caller coroutine
    for (snap in preSnapshots) {
      if (snap.skipForCooldown) continue
      val session = sessionFor(snap.botIdx)
      if (snap.isOnIgWeb) {
        session.hasEnteredInstagramForTask = true
        if (AutomationConfig.isBrowserPackage(snap.pkg) || snap.isBrowserOrWebWindow) {
          session.enteredWebInstagramForTask = true
        }
        if (session.firstEnteredInstagramMs == 0L) {
          session.firstEnteredInstagramMs = tickStartNow
        }
      }
    }

    // Phase 2: On-demand screenshot + Parallel OCR ONLY for bots that genuinely need visual OCR!
    val ocrCandidateBots =
      preSnapshots.filter { snap ->
        if (!canRunOcr || snap.skipForCooldown || snap.matchedWin == null) return@filter false
        val session = sessionFor(snap.botIdx)
        val tree = snap.treeDecision
        val clearFollowSheet =
          tree is ScreenDecision.FollowVerified &&
            tree.matchedLabel.contains("Menu Suivi", ignoreCase = true)
        when {
          snap.isOnIgWeb && !clearFollowSheet -> true
          session.initialStageSynced &&
            session.currentEventStage in listOf(TaskEventStage.FOLLOW_PROFILE, TaskEventStage.RETURN_TO_BROWSER) -> true
          tree is ScreenDecision.WaitingForScreen -> true
          tree is ScreenDecision.TapFollowButton ||
            tree is ScreenDecision.TapLikeButton ||
            tree is ScreenDecision.ScrollToFindLikeHeart -> true
          tree is ScreenDecision.TapStartTask -> true
          tree is ScreenDecision.TapVerifySubscription -> true
          tree is ScreenDecision.TapSubscriptionTask -> (tickStartNow - session.lastBannerOcrCheckMs) >= 900L
          else -> false
        }
      }

    val scaledFloor = if (globalState.fastDetectionBoost) 280L else 380L
    val ocrInterval = maxOf((perf.ocrThrottleMs * 2L) / 3L, scaledFloor)
    val nowForOcr = System.currentTimeMillis()
    var fullBitmap: Bitmap? = null
    if (ocrCandidateBots.isNotEmpty() &&
      nowForOcr >= ocrRateLimitUntilMs &&
      (nowForOcr - lastScreenshotTimeMs) >= ocrInterval
    ) {
      lastScreenshotTimeMs = nowForOcr
      fullBitmap =
        withTimeoutOrNull(2_000L) {
          host.captureFullScreenBitmap(
            onScreenshotError = { code ->
              if (code == 3) ocrRateLimitUntilMs = System.currentTimeMillis() + 1_350L
              onScreenshotError(code)
            },
            onOcrError = onOcrError,
          )
        }
    }

    try {
      val ocrResultsByBot: Map<Int, OcrAnalysisResult?> =
        if (fullBitmap != null && !fullBitmap.isRecycled && ocrCandidateBots.isNotEmpty()) {
          val crops =
            ocrCandidateBots.mapNotNull { snap ->
              cropBitmapToZone(fullBitmap, snap.effectiveRect)?.let { crop -> snap to crop }
            }
          try {
            coroutineScope {
              crops.map { (snap, crop) ->
                async(workDispatcher) {
                  val session = sessionFor(snap.botIdx)
                  val tickNow = System.currentTimeMillis()
                  val localIgnoreRect =
                    hudBounds?.let { hud ->
                      if (Rect.intersects(hud, snap.effectiveRect)) {
                        Rect(
                          (hud.left - snap.effectiveRect.left).coerceIn(0, crop.width),
                          (hud.top - snap.effectiveRect.top).coerceIn(0, crop.height),
                          (hud.right - snap.effectiveRect.left).coerceIn(0, crop.width),
                          (hud.bottom - snap.effectiveRect.top).coerceIn(0, crop.height),
                        )
                      } else {
                        null
                      }
                    }
                  val res =
                    withTimeoutOrNull(2_800L) {
                      ocrRecognizer.analyzeBitmap(
                        bitmap = crop,
                        context = host.getServiceContext(),
                        packageName = snap.pkg,
                        screenWidth = crop.width,
                        screenHeight = crop.height,
                        hasFollowedCurrentTask = session.hasFollowedCurrentTask,
                        preferInstagramLite = false, // Multi-Bot is 100% Web!
                        isReturningViaRecents = false,
                        preferredBrowserPackage = snap.pkg.ifBlank { globalState.preferredBrowserPackage },
                        recentlyTappedFollow = session.lastFollowTapTimeMs > 0L && (tickNow - session.lastFollowTapTimeMs) in 180L..16_000L,
                        lastFollowTapY = session.lastFollowTapY,
                        recentlyTappedLike = session.lastLikeTapTimeMs > 0L && (tickNow - session.lastLikeTapTimeMs) in 180L..16_000L,
                        lastLikeTapX = session.lastLikeTapX,
                        lastLikeTapY = session.lastLikeTapY,
                        taskType = session.activeTaskType,
                        isBrowserOnInstagramHint = snap.isOnIgWeb,
                        isOnPrSocialHint = snap.isOnPrSocial,
                        pixelScanStridePx = perf.pixelScanStridePx,
                        ignoreOverlayRect = localIgnoreRect,
                        expectedStage = if (session.initialStageSynced) session.currentEventStage else null,
                        allowTopEdge = true,
                        useCalibrationCache = false,
                        forceBrowserContext = snap.isBrowserOrWebWindow,
                        onOcrError = onOcrError,
                      )
                    }
                  snap.botIdx to res
                }
              }.awaitAll().toMap()
            }
          } finally {
            for ((_, crop) in crops) {
              if (crop !== fullBitmap && !crop.isRecycled) {
                crop.recycle()
              }
            }
          }
        } else {
          emptyMap()
        }

      // Phase 3: Execute every ready bot independently in round-robin tie-breaking order.
      for (offset in 0 until botCount) {
        val botIdx = (roundRobinCursor + offset) % botCount
        val session = sessionFor(botIdx)
        val snap = preSnapshots[botIdx]
        val tickNow = System.currentTimeMillis()

        if (snap.postVerifyRemainingMs > 0L) {
          MultiBotCoordinator.updateBotState(botIdx) {
            it.copy(
              stage = TaskEventStage.POST_VERIFY_AND_NEXT,
              lastDecision = "Attente vérif ${(snap.postVerifyRemainingMs / 1000L) + 1}s",
            )
          }
          continue
        }
        if (snap.skipForCooldown) continue

        val matchedWin = snap.matchedWin
        val effectiveRect = snap.effectiveRect
        val zoneW = snap.zoneW
        val zoneH = snap.zoneH
        val pkg = snap.pkg
        val isBrowserOrWebWindow = snap.isBrowserOrWebWindow
        val localSnapshots = snap.localSnapshots
        val localRawNodes = snap.localRawNodes
        val isOnPrSocial = snap.isOnPrSocial
        val isOnIgWeb = snap.isOnIgWeb
        val treeDecision = snap.treeDecision

        val ocrResult = ocrResultsByBot[botIdx]
        if (ocrResult != null) {
          session.latestOcrNodes = ocrResult.ocrNodes
          if (treeDecision is ScreenDecision.TapSubscriptionTask) {
            session.lastBannerOcrCheckMs = tickNow
          }
        }

        // Event 5 Return-to-Browser handling inside this bot's window (non-blocking)
        if (session.initialStageSynced && session.currentEventStage == TaskEventStage.RETURN_TO_BROWSER) {
          val ocrPrSocial = ocrResult != null && isPrSocialPageInZone(ocrResult.ocrNodes, zoneH)
          val ocrStillOnIg =
            ocrResult != null &&
              !ocrPrSocial &&
              (isInstagramBrowserInZone(ocrResult.ocrNodes, zoneH) ||
                NodeCalibrator.hasInstagramProfileStructure(ocrResult.ocrNodes, zoneH))
          val backInPrSocial =
            isOnPrSocial ||
              ocrPrSocial ||
              ((AutomationConfig.isBrowserPackage(pkg) || isBrowserOrWebWindow) &&
                !isOnIgWeb &&
                !ocrStillOnIg &&
                localSnapshots.isNotEmpty() &&
                !session.enteredWebInstagramForTask)

          if (backInPrSocial) {
            session.pendingWebReturnAtMs = 0L
            session.returnBrowserSettlingUntilMs = 0L
            session.followReturnAttempts = 0
            session.currentEventStage = TaskEventStage.VERIFY_SUBSCRIPTION
            session.lastStageProgressMs = tickNow
          } else if (session.followReturnAttempts >= 6) {
            // Hard recovery if a cloned browser or tab refused every return mechanism
            session.pendingWebReturnAtMs = 0L
            session.returnBrowserSettlingUntilMs = 0L
            session.followReturnAttempts = 0
            session.initialStageSynced = false
            session.currentEventStage = TaskEventStage.SELECT_TASK
            session.lastStageProgressMs = tickNow
            AutomationCoordinator.log(
              LogLevel.WARNING,
              "[Bot ${botIdx + 1}] ↻ Réinitialisation retour Web bloqué",
            )
          } else {
            val readyToReturn = tickNow >= session.pendingWebReturnAtMs
            if (readyToReturn && (tickNow - session.lastActionTimeMs) >= 380L) {
              session.pendingWebReturnAtMs = 0L
              MultiBotCoordinator.setActiveTurnBotIndex(botIdx)
              performWindowScopedWebReturn(
                botIdx = botIdx,
                session = session,
                matchedWin = matchedWin,
                localSnapshots = localSnapshots + session.latestOcrNodes,
                rawNodes = localRawNodes,
                zoneRect = effectiveRect,
                screenW = screenW,
                screenH = screenH,
                perf = perf,
              )
            }
            MultiBotCoordinator.updateBotState(botIdx) {
              it.copy(
                stage = session.currentEventStage,
                windowPackage = AutomationConfig.displayNameForPackage(pkg),
                isOnInstagramWeb = isOnIgWeb,
                lastDecision =
                  if (tickNow < session.pendingWebReturnAtMs) "Validation IG Web…"
                  else "Retour Web fenêtre Bot ${botIdx + 1}",
              )
            }
            continue
          }
        }

        val ocrDecision = ocrResult?.decision
        val finalDecision =
          mergeTreeAndOcrDecisions(
            treeDecision = treeDecision,
            ocrDecision = ocrDecision,
            isOnPrSocial = isOnPrSocial,
            isOnIgWeb = isOnIgWeb,
            treeHasPrSocialModal = snap.treeHasPrSocialModal,
            localSnapshots = localSnapshots,
            ocrNodes = ocrResult?.ocrNodes.orEmpty(),
            session = session,
            zoneW = zoneW,
            zoneH = zoneH,
          )

        syncSessionStage(session, finalDecision, pkg, isOnIgWeb)

        // Update bot telemetry
        MultiBotCoordinator.updateBotState(botIdx) {
          it.copy(
            stage = session.currentEventStage,
            targetHandle = session.activeTargetHandle,
            activeTaskType = session.activeTaskType,
            windowPackage = AutomationConfig.displayNameForPackage(pkg),
            isOnInstagramWeb = isOnIgWeb,
            lastDecision =
              when (finalDecision) {
                is ScreenDecision.WaitingForScreen -> finalDecision.reason
                else -> finalDecision::class.simpleName ?: "?"
              },
          )
        }

        // Complete non-blocking post-verify wait once timer expires
        if (session.postVerifyUntilMs > 0L && System.currentTimeMillis() >= session.postVerifyUntilMs) {
          session.postVerifyUntilMs = 0L
          val stillOnEnVerifOrTransition =
            finalDecision is ScreenDecision.WaitAndTapNextTask ||
              finalDecision is ScreenDecision.WaitingForScreen
          val nextDec =
            (finalDecision as? ScreenDecision.WaitAndTapNextTask)
              ?: if (stillOnEnVerifOrTransition) session.cachedNextDecision else null
          session.cachedNextDecision = null
          if (nextDec != null && matchedWin != null) {
            MultiBotCoordinator.setActiveTurnBotIndex(botIdx)
            if (!session.verifiedThisTask && session.hasEnteredInstagramForTask) {
              session.verifiedThisTask = true
              MultiBotCoordinator.recordBotVerified(botIdx, session.pendingRewardUsd)
              AutomationCoordinator.log(
                LogLevel.SUCCESS,
                "[Bot ${botIdx + 1}] ✓ Tâche vérifiée",
              )
            }
            val tappedNext =
              tapInZone(
                session = session,
                matchedWin = matchedWin,
                rawNode = localRawNodes[nextDec.node.id],
                localX = nextDec.tapX,
                localY = nextDec.tapY,
                zoneRect = effectiveRect,
                screenW = screenW,
                screenH = screenH,
              )
            if (tappedNext) {
              session.lastCompletedTargetHandle = session.activeTargetHandle
              session.resetPerTask()
              session.nextTaskSettlingUntilMs = System.currentTimeMillis() + 240L
            }
            continue
          }
        }

        // Each ready bot acts independently in the SAME tick without waiting for other bots' turns!
        if (matchedWin != null) {
          val executed =
            executeDecisionInZone(
              botIdx = botIdx,
              session = session,
              decision = finalDecision,
              matchedWin = matchedWin,
              localSnapshots = localSnapshots,
              rawNodes = localRawNodes,
              zoneRect = effectiveRect,
              screenW = screenW,
              screenH = screenH,
              isOnPrSocial = isOnPrSocial,
              isOnIgWeb = isOnIgWeb,
              fastDetectionBoost = globalState.fastDetectionBoost,
              perf = perf,
            )
          if (executed) {
            MultiBotCoordinator.setActiveTurnBotIndex(botIdx)
            MultiBotCoordinator.updateBotState(botIdx) {
              it.copy(lastActionTimeMs = System.currentTimeMillis())
            }
          }
        }
      }

      roundRobinCursor = (roundRobinCursor + 1) % botCount

      val latestStates = MultiBotCoordinator.state.value.botStates
      val verifiedTotal = latestStates.sumOf { it.verifiedCount }
      val matchedCount = assignedWindows.count { it != null }
      val summary =
        latestStates.take(botCount).joinToString(" | ") { st ->
          "B${st.botIndex + 1}:${shortStageLabel(st.stage)}"
        }
      AutomationCoordinator.updateDiagnostics(
        windowPkg = "Multi-Bot ($matchedCount/$botCount fen.)",
        windowCount = allWindows.size,
        nodeCount = verifiedTotal,
        lastDecision = summary,
      )
      AutomationCoordinator.updateTelemetry(
        "Multi-Bot Web ($matchedCount/$botCount fen.) • $summary",
      )
    } finally {
      if (fullBitmap != null && !fullBitmap.isRecycled) {
        fullBitmap.recycle()
      }
    }
  }

  private fun shortStageLabel(stage: TaskEventStage): String =
    when (stage) {
      TaskEventStage.SELECT_TASK -> "Liste"
      TaskEventStage.START_TASK -> "Démarrer"
      TaskEventStage.OPEN_PROFILE_LINK -> "Lien"
      TaskEventStage.FOLLOW_PROFILE -> "IG Web"
      TaskEventStage.RETURN_TO_BROWSER -> "Retour"
      TaskEventStage.VERIFY_SUBSCRIPTION -> "Vérif"
      TaskEventStage.POST_VERIFY_AND_NEXT -> "Suivante"
    }

  private fun mergeTreeAndOcrDecisions(
    treeDecision: ScreenDecision,
    ocrDecision: ScreenDecision?,
    isOnPrSocial: Boolean,
    isOnIgWeb: Boolean,
    treeHasPrSocialModal: Boolean,
    localSnapshots: List<UiNodeSnapshot>,
    ocrNodes: List<UiNodeSnapshot>,
    session: BotSession,
    zoneW: Int,
    zoneH: Int,
  ): ScreenDecision {
    if (ocrDecision == null) return treeDecision
    val now = System.currentTimeMillis()

    // Never allow OCR to click a dimmed background task when modal markers are open or just after tapping a task
    if (ocrDecision is ScreenDecision.TapSubscriptionTask) {
      val ocrHasModal = NodeCalibrator.hasPrSocialModalMarkers(ocrNodes)
      val recentTap = (now - session.lastActionTimeMs) < 700L
      if (treeHasPrSocialModal ||
        ocrHasModal ||
        (treeDecision !is ScreenDecision.TapSubscriptionTask &&
          (session.currentEventStage != TaskEventStage.SELECT_TASK || recentTap))
      ) {
        return treeDecision
      }
    }

    // Never dismiss a verified Instagram modal unless tree itself confirms a non-Instagram modal
    if (ocrDecision is ScreenDecision.DismissWrongTaskModal &&
      treeDecision !is ScreenDecision.DismissWrongTaskModal &&
      treeDecision !is ScreenDecision.WaitingForScreen
    ) {
      if (NodeCalibrator.hasNonInstagramTaskModal(localSnapshots, zoneH, zoneW) == null) {
        return treeDecision
      }
    }

    // Tree FollowVerified / LikeVerified on Instagram must NEVER be overridden back to Follow/Like or Waiting
    if ((treeDecision is ScreenDecision.FollowVerified &&
        (ocrDecision is ScreenDecision.TapFollowButton || ocrDecision is ScreenDecision.WaitingForScreen)) ||
      (treeDecision is ScreenDecision.LikeVerified &&
        (ocrDecision is ScreenDecision.TapLikeButton || ocrDecision is ScreenDecision.WaitingForScreen))
    ) {
      return treeDecision
    }

    val blockPrematureFollow =
      ocrDecision is ScreenDecision.FollowVerified &&
        (isOnPrSocial ||
          (treeDecision is ScreenDecision.TapFollowButton && session.lastFollowTapTimeMs == 0L) ||
          (session.lastLinkTapTimeMs == 0L && !isOnIgWeb))
    val blockPrematureLike =
      ocrDecision is ScreenDecision.LikeVerified &&
        (isOnPrSocial ||
          (treeDecision is ScreenDecision.TapLikeButton && session.lastLikeTapTimeMs == 0L) ||
          (session.lastLinkTapTimeMs == 0L && !isOnIgWeb))
    if (blockPrematureFollow || blockPrematureLike) return treeDecision

    val ocrBanner = NodeCalibrator.inspectActiveTaskBanner(ocrNodes, zoneH, zoneW)
    if (treeDecision is ScreenDecision.TapSubscriptionTask &&
      ((ocrBanner.hasBanner && !ocrBanner.isNonInstagram) ||
        ocrDecision is ScreenDecision.TapResumeActiveTask ||
        ocrDecision is ScreenDecision.TapOpenOtherTask)
    ) {
      return ocrDecision
    }
    if (treeDecision is ScreenDecision.TapStartTask &&
      (ocrDecision is ScreenDecision.TapOpenOtherTask ||
        ocrDecision is ScreenDecision.TapRetryStartTask ||
        (ocrDecision is ScreenDecision.WaitingForScreen &&
          (ocrDecision.reason.contains("gris", ignoreCase = true) ||
            ocrDecision.reason.contains("rebours", ignoreCase = true))))
    ) {
      return ocrDecision
    }
    if (ocrDecision !is ScreenDecision.WaitingForScreen &&
      (treeDecision is ScreenDecision.WaitingForScreen ||
        ocrDecision is ScreenDecision.TapOpenOtherTask ||
        ocrDecision is ScreenDecision.TapResumeActiveTask ||
        ocrDecision is ScreenDecision.TapFollowButton ||
        ocrDecision is ScreenDecision.TapLikeButton ||
        ocrDecision is ScreenDecision.LikeVerified ||
        ocrDecision is ScreenDecision.FollowVerified ||
        ocrDecision is ScreenDecision.TapVerifySubscription ||
        ocrDecision is ScreenDecision.WaitAndTapNextTask ||
        ocrDecision is ScreenDecision.TapNextTaskImmediate ||
        ocrDecision is ScreenDecision.DismissWrongTaskModal)
    ) {
      return ocrDecision
    }
    return treeDecision
  }

  private fun syncSessionStage(
    session: BotSession,
    decision: ScreenDecision,
    pkg: String,
    isOnIgWeb: Boolean,
  ) {
    if (!session.initialStageSynced) {
      when {
        pkg in AutomationConfig.INSTAGRAM_PACKAGES || isOnIgWeb -> {
          session.currentEventStage = TaskEventStage.FOLLOW_PROFILE
          session.initialStageSynced = true
        }
        decision is ScreenDecision.TapVerifySubscription -> {
          // Avoid deadlocking when started on a modal whose link hasn't been opened yet
          session.currentEventStage =
            if (session.hasFollowedCurrentTask || decision.isTooFastRetry) {
              TaskEventStage.VERIFY_SUBSCRIPTION
            } else {
              TaskEventStage.OPEN_PROFILE_LINK
            }
          session.initialStageSynced = true
        }
        decision is ScreenDecision.WaitAndTapNextTask -> {
          session.currentEventStage = TaskEventStage.POST_VERIFY_AND_NEXT
          session.initialStageSynced = true
        }
        decision is ScreenDecision.TapProfileLink -> {
          session.currentEventStage = TaskEventStage.OPEN_PROFILE_LINK
          session.initialStageSynced = true
        }
        decision is ScreenDecision.TapStartTask ||
          decision is ScreenDecision.TapOpenOtherTask ||
          decision is ScreenDecision.TapRetryStartTask -> {
          session.currentEventStage = TaskEventStage.START_TASK
          session.initialStageSynced = true
        }
        decision is ScreenDecision.TapResumeActiveTask ||
          decision is ScreenDecision.TapSubscriptionTask -> {
          session.currentEventStage = TaskEventStage.SELECT_TASK
          session.initialStageSynced = true
        }
      }
    } else if (!session.hasFollowedCurrentTask &&
      session.currentEventStage in listOf(
        TaskEventStage.SELECT_TASK,
        TaskEventStage.START_TASK,
        TaskEventStage.OPEN_PROFILE_LINK,
      ) &&
      isOnIgWeb
    ) {
      session.currentEventStage = TaskEventStage.FOLLOW_PROFILE
    }
  }

  private suspend fun executeDecisionInZone(
    botIdx: Int,
    session: BotSession,
    decision: ScreenDecision,
    matchedWin: WindowCandidate,
    localSnapshots: List<UiNodeSnapshot>,
    rawNodes: Map<Int, AccessibilityNodeInfo>,
    zoneRect: Rect,
    screenW: Int,
    screenH: Int,
    isOnPrSocial: Boolean,
    isOnIgWeb: Boolean,
    fastDetectionBoost: Boolean,
    perf: PerformanceProfile,
  ): Boolean {
    val now = System.currentTimeMillis()
    val kind = decision::class.simpleName.orEmpty()
    val minCooldown =
      if (kind == session.lastDecisionKind) {
        if (session.lastTapWasUnfocused) 360L else maxOf(750L, (perf.sameActionDebounceMs * 3L) / 4L)
      } else {
        if (fastDetectionBoost) 115L else 170L
      }
    if (decision !is ScreenDecision.WaitingForScreen && (now - session.lastActionTimeMs) < minCooldown) {
      return false
    }

    when (decision) {
      is ScreenDecision.NavigateToTasksUrl -> {
        if ((now - session.lastUrlNavigateTimeMs) < 5_000L) return false
        val urlNode = findZoneUrlBarNode(localSnapshots, zoneRect.height()) ?: return false
        val rawBar = rawNodes[urlNode.id] ?: return false
        val ok =
          gestureMutex.withLock {
            enforceGlobalGestureSpacing()
            ensureWindowFocusForNonTap(matchedWin, zoneRect, screenW, screenH)
            val pasted = host.pasteUrlIntoNode(rawBar, screenW, screenH)
            lastGlobalGestureMs = System.currentTimeMillis()
            pasted
          }
        if (ok) {
          session.lastUrlNavigateTimeMs = System.currentTimeMillis()
          session.lastActionTimeMs = session.lastUrlNavigateTimeMs
          session.lastDecisionKind = kind
          session.lastTapWasUnfocused = false
          AutomationCoordinator.log(LogLevel.INFO, "[Bot ${botIdx + 1}] → Navigation pr.social/tasks")
        }
        return ok
      }

      is ScreenDecision.TapSubscriptionTask -> {
        if (NodeCalibrator.hasPrSocialModalMarkers(localSnapshots)) {
          return false
        }
        val ok =
          tapInZone(session, matchedWin, rawNodes[decision.node.id], decision.tapX, decision.tapY, zoneRect, screenW, screenH)
        if (ok) {
          session.resetPerTask()
          session.activeTaskType = decision.taskType
          session.initialStageSynced = true
          session.currentEventStage = TaskEventStage.START_TASK
          session.modalOpeningSettlingUntilMs = System.currentTimeMillis() + 220L
          session.lastActionTimeMs = System.currentTimeMillis()
          session.lastDecisionKind = kind
          AutomationCoordinator.log(LogLevel.INFO, "[Bot ${botIdx + 1}] → Tâche IG sélectionnée")
        }
        return ok
      }

      is ScreenDecision.TapResumeActiveTask -> {
        val ok =
          tapInZone(session, matchedWin, rawNodes[decision.node.id], decision.tapX, decision.tapY, zoneRect, screenW, screenH)
        if (ok) {
          session.resetPerTask()
          session.activeTaskType = decision.taskType
          session.initialStageSynced = false
          session.modalOpeningSettlingUntilMs = System.currentTimeMillis() + 220L
          session.lastActionTimeMs = System.currentTimeMillis()
          session.lastDecisionKind = kind
          AutomationCoordinator.log(LogLevel.INFO, "[Bot ${botIdx + 1}] → Reprise « Continuer »")
        }
        return ok
      }

      is ScreenDecision.TapOpenOtherTask -> {
        val ok =
          tapInZone(session, matchedWin, rawNodes[decision.node.id], decision.tapX, decision.tapY, zoneRect, screenW, screenH)
        if (ok) {
          session.resetPerTask()
          session.initialStageSynced = false
          session.modalOpeningSettlingUntilMs = System.currentTimeMillis() + 220L
          session.lastActionTimeMs = System.currentTimeMillis()
          session.lastDecisionKind = kind
          AutomationCoordinator.log(LogLevel.INFO, "[Bot ${botIdx + 1}] → Clic « Ouvrir l'autre tâche »")
        }
        return ok
      }

      is ScreenDecision.TapRetryStartTask -> {
        val ok =
          tapInZone(session, matchedWin, rawNodes[decision.node.id], decision.tapX, decision.tapY, zoneRect, screenW, screenH)
        if (ok) {
          session.startErrorRetryCount++
          session.lastActionTimeMs = System.currentTimeMillis()
          session.lastDecisionKind = kind
        }
        return ok
      }

      is ScreenDecision.TapStartTask -> {
        if (session.lastStartTapTimeMs > 0L) {
          val sinceStartMs = now - session.lastStartTapTimeMs
          if (NodeCalibrator.hasActiveStep4Markers(localSnapshots)) {
            session.hasConfirmedStartGreyOrStep4 = true
            return false
          }
          val waitWindow = if (session.lastTapWasUnfocused) 450L else 2_200L
          if (sinceStartMs < waitWindow) {
            return false
          }
        }
        val detectedType =
          NodeCalibrator.detectModalTaskType(localSnapshots + session.latestOcrNodes) ?: session.activeTaskType
        val ok =
          tapInZone(session, matchedWin, rawNodes[decision.node.id], decision.tapX, decision.tapY, zoneRect, screenW, screenH)
        if (ok) {
          session.resetPerTask()
          session.activeTaskType = detectedType
          session.activeTargetHandle = decision.targetHandle
          session.pendingRewardUsd = decision.rewardUsd ?: 0.0
          session.initialStageSynced = true
          session.currentEventStage = TaskEventStage.START_TASK
          session.lastStartTapTimeMs = System.currentTimeMillis()
          session.lastActionTimeMs = session.lastStartTapTimeMs
          session.lastDecisionKind = kind
          AutomationCoordinator.log(
            LogLevel.INFO,
            "[Bot ${botIdx + 1}] → Clic « Commencer » ${decision.targetHandle.orEmpty()}".trim(),
          )
        }
        return ok
      }

      is ScreenDecision.TapProfileLink -> {
        if ((now - session.lastLinkTapTimeMs) < 2_200L) return false
        val ok =
          tapInZone(session, matchedWin, rawNodes[decision.node.id], decision.tapX, decision.tapY, zoneRect, screenW, screenH)
        if (ok) {
          session.activeTargetHandle = decision.targetHandle ?: session.activeTargetHandle
          if (session.pendingRewardUsd <= 0.0 && decision.rewardUsd != null) {
            session.pendingRewardUsd = decision.rewardUsd
          }
          session.initialStageSynced = true
          session.currentEventStage = TaskEventStage.OPEN_PROFILE_LINK
          session.lastLinkTapTimeMs = System.currentTimeMillis()
          session.lastActionTimeMs = session.lastLinkTapTimeMs
          session.lastDecisionKind = kind
          session.awaitingInstagramUntilMs = session.lastLinkTapTimeMs + 10_000L
          AutomationCoordinator.log(LogLevel.INFO, "[Bot ${botIdx + 1}] → Ouverture lien Instagram Web")
        }
        return ok
      }

      is ScreenDecision.TapOpenInInstagramPrompt -> {
        // Multi-Bot is 100% Web: stay in the floating browser if a dialog asks to leave Brave/Chrome.
        val cancelStayNode =
          (localSnapshots + session.latestOcrNodes).firstOrNull { node ->
            val l = NodeCalibrator.normalize(node.text ?: node.contentDescription)
            l == "annuler" || l == "cancel" || l == "rester" || l == "continuer sur le web" || l == "non"
          }
        if (cancelStayNode != null) {
          val ok =
            tapInZone(
              session = session,
              matchedWin = matchedWin,
              rawNode = rawNodes[cancelStayNode.id],
              localX = cancelStayNode.bounds.centerX,
              localY = cancelStayNode.bounds.centerY,
              zoneRect = zoneRect,
              screenW = screenW,
              screenH = screenH,
            )
          if (ok) {
            session.lastActionTimeMs = System.currentTimeMillis()
            session.lastDecisionKind = kind
            AutomationCoordinator.log(LogLevel.INFO, "[Bot ${botIdx + 1}] → Maintien dans le navigateur Web")
          }
          return ok
        }
        return false
      }

      is ScreenDecision.TapFollowButton -> {
        if (isOnPrSocial) return false
        val ok =
          tapInZone(session, matchedWin, rawNodes[decision.node.id], decision.tapX, decision.tapY, zoneRect, screenW, screenH)
        if (ok) {
          session.followTapAttempts++
          session.lastFollowTapTimeMs = System.currentTimeMillis()
          session.lastFollowTapY = decision.tapY
          session.lastActionTimeMs = session.lastFollowTapTimeMs
          session.lastDecisionKind = kind
          AutomationCoordinator.log(LogLevel.INFO, "[Bot ${botIdx + 1}] → Clic « Suivre » (Web)")
        }
        return ok
      }

      is ScreenDecision.FollowVerified -> {
        if (isOnPrSocial || (!isOnIgWeb && session.lastLinkTapTimeMs == 0L)) return false
        val isActionSheetConfirmed = decision.matchedLabel.contains("Menu Suivi", ignoreCase = true)
        if (session.lastFollowTapTimeMs == 0L && !isActionSheetConfirmed) {
          session.preFollowedConfirmStreak++
          if (session.preFollowedConfirmStreak < 2) return false
        }
        session.hasFollowedCurrentTask = true
        session.initialStageSynced = true
        session.currentEventStage = TaskEventStage.RETURN_TO_BROWSER
        session.followReturnAttempts = 0
        // Non-blocking return timer so the other bots continue working without waiting!
        session.pendingWebReturnAtMs = System.currentTimeMillis() + maxOf(350L, perf.postVerifyFollowDelayMs)
        session.lastStageProgressMs = System.currentTimeMillis()
        AutomationCoordinator.log(
          LogLevel.SUCCESS,
          "[Bot ${botIdx + 1}] ✓ Suivi Web confirmé (${decision.matchedLabel})",
        )
        return false
      }

      is ScreenDecision.ScrollToFindLikeHeart -> {
        if (isOnPrSocial) return false
        if ((now - session.lastLikeScrollTimeMs) < 950L) return false
        val ok = swipeInsideZone(session, matchedWin, zoneRect, screenW, screenH, swipeUp = session.likeScrollAttempts < 5)
        if (ok) {
          session.likeScrollAttempts++
          session.lastLikeScrollTimeMs = System.currentTimeMillis()
          session.lastActionTimeMs = session.lastLikeScrollTimeMs
          session.lastDecisionKind = kind
        }
        return ok
      }

      is ScreenDecision.TapLikeButton -> {
        if (isOnPrSocial) return false
        val ok =
          tapInZone(session, matchedWin, rawNodes[decision.node.id], decision.tapX, decision.tapY, zoneRect, screenW, screenH)
        if (ok) {
          session.likeTapAttempts++
          session.lastLikeTapX = decision.tapX
          session.lastLikeTapY = decision.tapY
          session.lastLikeTapTimeMs = System.currentTimeMillis()
          session.lastActionTimeMs = session.lastLikeTapTimeMs
          session.lastDecisionKind = kind
          AutomationCoordinator.log(LogLevel.INFO, "[Bot ${botIdx + 1}] → Clic cœur « J'aime » (Web)")
        }
        return ok
      }

      is ScreenDecision.LikeVerified -> {
        if (isOnPrSocial || (!isOnIgWeb && session.lastLinkTapTimeMs == 0L)) return false
        if (session.lastLikeTapTimeMs == 0L) {
          session.preFollowedConfirmStreak++
          if (session.preFollowedConfirmStreak < 2) return false
        }
        session.hasFollowedCurrentTask = true
        session.initialStageSynced = true
        session.currentEventStage = TaskEventStage.RETURN_TO_BROWSER
        session.followReturnAttempts = 0
        // Non-blocking return timer so the other bots continue working without waiting!
        session.pendingWebReturnAtMs = System.currentTimeMillis() + maxOf(350L, perf.postVerifyFollowDelayMs)
        session.lastStageProgressMs = System.currentTimeMillis()
        AutomationCoordinator.log(LogLevel.SUCCESS, "[Bot ${botIdx + 1}] ✓ J'aime Web confirmé")
        return false
      }

      is ScreenDecision.TapVerifySubscription -> {
        if (!decision.isTooFastRetry && (!session.hasFollowedCurrentTask || !session.hasEnteredInstagramForTask)) {
          return false
        }
        if (decision.isTooFastRetry && (now - session.tooFastDetectedAtMs) < 4_200L) {
          if (session.tooFastDetectedAtMs == 0L) session.tooFastDetectedAtMs = now
          return false
        }
        val ok =
          tapInZone(session, matchedWin, rawNodes[decision.node.id], decision.tapX, decision.tapY, zoneRect, screenW, screenH)
        if (ok) {
          session.verifyTapRetries++
          session.hasClickedVerifyForTask = true
          session.lastActionTimeMs = System.currentTimeMillis()
          session.lastDecisionKind = kind
          AutomationCoordinator.log(LogLevel.INFO, "[Bot ${botIdx + 1}] → Clic « Vérifier »")
        }
        return ok
      }

      is ScreenDecision.WaitAndTapNextTask -> {
        session.cachedNextDecision = decision
        if (session.postVerifyUntilMs == 0L) {
          session.postVerifyUntilMs = now + AutomationConfig.POST_VERIFY_WAIT_MS
          session.currentEventStage = TaskEventStage.POST_VERIFY_AND_NEXT
        }
        return false
      }

      is ScreenDecision.TapNextTaskImmediate -> {
        val ok =
          tapInZone(session, matchedWin, rawNodes[decision.node.id], decision.tapX, decision.tapY, zoneRect, screenW, screenH)
        if (ok) {
          MultiBotCoordinator.recordBotSkipped(botIdx)
          session.resetPerTask()
          session.nextTaskSettlingUntilMs = System.currentTimeMillis() + 240L
          AutomationCoordinator.log(LogLevel.WARNING, "[Bot ${botIdx + 1}] ⏭ Places prises → suivante")
        }
        return ok
      }

      is ScreenDecision.TapKeepTask -> {
        return tapInZone(session, matchedWin, rawNodes[decision.node.id], decision.tapX, decision.tapY, zoneRect, screenW, screenH)
      }

      is ScreenDecision.DismissWrongTaskModal -> {
        val closeNode = decision.node
        val ok =
          if (closeNode != null) {
            tapInZone(session, matchedWin, rawNodes[closeNode.id], decision.tapX, decision.tapY, zoneRect, screenW, screenH)
          } else {
            false
          }
        if (ok) {
          session.resetPerTask()
          session.nextTaskSettlingUntilMs = System.currentTimeMillis() + 240L
          AutomationCoordinator.log(LogLevel.INFO, "[Bot ${botIdx + 1}] ⏭ Tâche non-IG ignorée")
        }
        return ok
      }

      is ScreenDecision.AlertInstagramBlockedOrLogin -> {
        AutomationCoordinator.log(LogLevel.WARNING, "[Bot ${botIdx + 1}] ${decision.reason}")
        return false
      }

      is ScreenDecision.TapRecentsBrowserCard -> return false

      is ScreenDecision.WaitingForScreen -> {
        session.waitingReasonCount++
        val stallMs = now - session.lastStageProgressMs
        if (session.currentEventStage == TaskEventStage.SELECT_TASK &&
          session.waitingReasonCount >= 5 &&
          (now - session.lastSwipeUpTimeMs) >= 2_400L &&
          isOnPrSocial &&
          !NodeCalibrator.hasPrSocialModalMarkers(localSnapshots)
        ) {
          val ok = swipeInsideZone(session, matchedWin, zoneRect, screenW, screenH, swipeUp = session.selectScrollSwipeCount % 2 == 0)
          if (ok) {
            session.selectScrollSwipeCount++
            session.lastSwipeUpTimeMs = System.currentTimeMillis()
            session.waitingReasonCount = 0
          }
          return ok
        }
        if (stallMs >= 16_000L && session.currentEventStage != TaskEventStage.SELECT_TASK) {
          session.initialStageSynced = false
          session.currentEventStage = TaskEventStage.SELECT_TASK
          session.lastStageProgressMs = now
        }
        return false
      }
    }
  }

  private suspend fun performWindowScopedWebReturn(
    botIdx: Int,
    session: BotSession,
    matchedWin: WindowCandidate?,
    localSnapshots: List<UiNodeSnapshot>,
    rawNodes: Map<Int, AccessibilityNodeInfo>,
    zoneRect: Rect,
    screenW: Int,
    screenH: Int,
    perf: PerformanceProfile,
  ) {
    session.followReturnAttempts++
    val attempt = session.followReturnAttempts
    val hasFollowedActionSheet =
      localSnapshots.any { node ->
        val l = NodeCalibrator.normalize(node.text ?: node.contentDescription)
        l == "ne plus suivre" ||
          l == "unfollow" ||
          l.contains("ajouter à la liste d'ami") ||
          l.contains("ajouter a la liste d'ami") ||
          l.contains("ajouter aux favoris") ||
          l.contains("mettre en sourdine")
      }
    val ok =
      gestureMutex.withLock {
        enforceGlobalGestureSpacing()
        val backBtn = findZoneToolbarBackButton(localSnapshots, zoneRect.height())
        when {
          // Prefer clicking the browser's enabled Back button only when no IG bottom sheet blocks it
          attempt == 1 && backBtn != null && !hasFollowedActionSheet -> {
            val rawBtn = rawNodes[backBtn.id]
            val nodeOk = host.performNodeClick(rawBtn)
            val clicked =
              if (nodeOk) {
                true
              } else {
                val absX = (zoneRect.left + backBtn.bounds.centerX).coerceIn(zoneRect.left + 4, zoneRect.right - 4)
                val absY = (zoneRect.top + backBtn.bounds.centerY).coerceIn(zoneRect.top + 4, zoneRect.bottom - 4)
                host.dispatchTapAndAwait(absX, absY, screenW, screenH)
              }
            if (clicked) {
              AutomationCoordinator.log(LogLevel.INFO, "[Bot ${botIdx + 1}] ← Retour fenêtre navigateur")
            }
            clicked
          }
          attempt <= 2 -> {
            val hasFocus =
              if (matchedWin != null) {
                ensureWindowFocusForNonTap(matchedWin, zoneRect, screenW, screenH)
              } else {
                false
              }
            val backed = if (hasFocus) host.performGlobalBack() else false
            if (backed) {
              AutomationCoordinator.log(
                LogLevel.INFO,
                "[Bot ${botIdx + 1}] ← Retour pr.social (Focus-Back #$attempt)",
              )
            }
            backed
          }
          else -> {
            val urlBar = findZoneUrlBarNode(localSnapshots, zoneRect.height())
            val navigated =
              if (matchedWin != null && urlBar != null) {
                host.navigateWindowToTasksUrl(matchedWin.windowId, urlBar, zoneRect, screenW, screenH)
              } else {
                false
              }
            if (navigated) {
              AutomationCoordinator.log(
                LogLevel.INFO,
                "[Bot ${botIdx + 1}] ↻ Retour direct pr.social/tasks dans fenêtre",
              )
              true
            } else {
              val hasFocus =
                if (matchedWin != null) {
                  ensureWindowFocusForNonTap(matchedWin, zoneRect, screenW, screenH)
                } else {
                  false
                }
              if (hasFocus) host.performGlobalBack() else false
            }
          }
        }
      }
    lastGlobalGestureMs = System.currentTimeMillis()
    session.lastActionTimeMs = lastGlobalGestureMs
    if (ok) {
      session.returnBrowserSettlingUntilMs =
        lastGlobalGestureMs + maxOf(180L, (perf.returnSettlementMs * 2L) / 3L)
    }
  }

  private suspend fun ensureWindowFocusForNonTap(
    matchedWin: WindowCandidate,
    zoneRect: Rect,
    screenW: Int,
    screenH: Int,
  ): Boolean {
    val liveFocused = host.getAllAppWindows().any { it.windowId == matchedWin.windowId && it.isFocused }
    if (liveFocused) return true

    // Tap a neutral left-scrim edge inside the target floating window so Android actually moves Window Input Focus
    // (AccessibilityNodeInfo.ACTION_FOCUS alone does not transfer Back-key window focus).
    val focusX = (zoneRect.left + 8).coerceIn(4, screenW - 4)
    val focusY = (zoneRect.top + (zoneRect.height() * 0.14f).toInt()).coerceIn(zoneRect.top + 48, screenH - 40)
    host.dispatchTapAndAwait(focusX, focusY, screenW, screenH, durationOverrideMs = 30L)
    for (poll in 0 until 3) {
      delay(65L)
      if (host.getAllAppWindows().any { it.windowId == matchedWin.windowId && it.isFocused }) {
        return true
      }
    }
    return false
  }

  private suspend fun enforceGlobalGestureSpacing() {
    val elapsed = System.currentTimeMillis() - lastGlobalGestureMs
    if (elapsed in 0L..35L) {
      delay(38L - elapsed)
    }
  }

  private suspend fun tapInZone(
    session: BotSession,
    matchedWin: WindowCandidate?,
    rawNode: AccessibilityNodeInfo?,
    localX: Int,
    localY: Int,
    zoneRect: Rect,
    screenW: Int,
    screenH: Int,
  ): Boolean {
    val absX = (zoneRect.left + localX).coerceIn(zoneRect.left + 4, (zoneRect.right - 4).coerceAtLeast(zoneRect.left + 4))
    val absY = (zoneRect.top + localY).coerceIn(zoneRect.top + 4, (zoneRect.bottom - 4).coerceAtLeast(zoneRect.top + 4))
    val wasUnfocused = matchedWin != null && !matchedWin.isFocused
    val tapped =
      gestureMutex.withLock {
        enforceGlobalGestureSpacing()
        val clicked =
          if (absX in 1 until screenW && absY in 1 until screenH) {
            host.dispatchTapAndAwait(absX, absY, screenW, screenH) || host.performNodeClick(rawNode)
          } else {
            host.performNodeClick(rawNode)
          }
        lastGlobalGestureMs = System.currentTimeMillis()
        clicked
      }
    if (tapped) {
      session.lastTapWasUnfocused = wasUnfocused
    }
    return tapped
  }

  private suspend fun swipeInsideZone(
    session: BotSession,
    matchedWin: WindowCandidate?,
    zoneRect: Rect,
    screenW: Int,
    screenH: Int,
    swipeUp: Boolean,
  ): Boolean {
    val cx = zoneRect.centerX().coerceIn(8, screenW - 8)
    val yHigh = (zoneRect.top + (zoneRect.height() * 0.34f).toInt()).coerceIn(8, screenH - 8)
    val yLow = (zoneRect.top + (zoneRect.height() * 0.70f).toInt()).coerceIn(8, screenH - 8)
    val startY = if (swipeUp) yLow else yHigh
    val endY = if (swipeUp) yHigh else yLow
    val wasUnfocused = matchedWin != null && !matchedWin.isFocused
    val swiped =
      gestureMutex.withLock {
        enforceGlobalGestureSpacing()
        if (wasUnfocused) {
          runCatching { matchedWin?.root?.performAction(AccessibilityNodeInfo.ACTION_FOCUS) }
        }
        val ok = host.dispatchSwipeAndAwait(cx, startY, cx, endY, 260L)
        lastGlobalGestureMs = System.currentTimeMillis()
        ok
      }
    if (swiped) {
      session.lastTapWasUnfocused = wasUnfocused
    }
    return swiped
  }

  private fun cropBitmapToZone(full: Bitmap, zoneRect: Rect): Bitmap? {
    if (full.isRecycled || full.width <= 0 || full.height <= 0) return null
    val l = zoneRect.left.coerceIn(0, full.width - 1)
    val t = zoneRect.top.coerceIn(0, full.height - 1)
    val r = zoneRect.right.coerceIn(l + 1, full.width)
    val b = zoneRect.bottom.coerceIn(t + 1, full.height)
    val w = r - l
    val h = b - t
    if (w < 40 || h < 40) return null
    return runCatching { Bitmap.createBitmap(full, l, t, w, h) }.getOrNull()
  }

  companion object {
    fun computeIntersectionArea(a: Rect, b: Rect): Long =
      computeIntersectionAreaBounds(
        NodeBounds(a.left, a.top, a.right, a.bottom),
        NodeBounds(b.left, b.top, b.right, b.bottom),
      )

    fun computeIntersectionAreaBounds(a: NodeBounds, b: NodeBounds): Long {
      val left = maxOf(a.left, b.left)
      val top = maxOf(a.top, b.top)
      val right = minOf(a.right, b.right)
      val bottom = minOf(a.bottom, b.bottom)
      if (right <= left || bottom <= top) return 0L
      return (right - left).toLong() * (bottom - top).toLong()
    }

    fun assignWindowsToZones(
      windows: List<WindowCandidate>,
      zoneRects: List<Rect>,
    ): List<WindowCandidate?> {
      val candidates =
        windows.map {
          NodeBounds(it.bounds.left, it.bounds.top, it.bounds.right, it.bounds.bottom) to it.packageName
        }
      val zones = zoneRects.map { NodeBounds(it.left, it.top, it.right, it.bottom) }
      val indices = assignWindowIndicesToZones(candidates, zones)
      return indices.map { idx -> idx?.let { windows[it] } }
    }

    fun assignWindowIndicesToZones(
      candidates: List<Pair<NodeBounds, String>>,
      zones: List<NodeBounds>,
    ): List<Int?> {
      if (candidates.isEmpty() || zones.isEmpty()) return List(zones.size) { null }
      data class PairScore(val zoneIdx: Int, val winIdx: Int, val score: Long)

      val pairs = mutableListOf<PairScore>()
      for (zIdx in zones.indices) {
        val zoneBounds = zones[zIdx]
        val zoneArea = (zoneBounds.width.toLong() * zoneBounds.height.toLong()).coerceAtLeast(1L)
        for (wIdx in candidates.indices) {
          val (winBounds, pkg) = candidates[wIdx]
          val area = computeIntersectionAreaBounds(winBounds, zoneBounds)
          if (area <= 0L) continue
          val winArea = (winBounds.width.toLong() * winBounds.height.toLong()).coerceAtLeast(1L)
          val overlapPct = (area * 100L) / minOf(zoneArea, winArea)
          if (overlapPct < 20L) continue

          val zoneCenterInside =
            zoneBounds.centerX in winBounds.left..winBounds.right &&
              zoneBounds.centerY in winBounds.top..winBounds.bottom
          val winCenterInside =
            winBounds.centerX in zoneBounds.left..zoneBounds.right &&
              winBounds.centerY in zoneBounds.top..zoneBounds.bottom
          val browserBonus =
            if (AutomationConfig.isBrowserPackage(pkg)) 80_000L
            else if (pkg in AutomationConfig.INSTAGRAM_PACKAGES) 40_000L
            else 0L
          val centerBonus = (if (zoneCenterInside) 250_000L else 0L) + (if (winCenterInside) 250_000L else 0L)
          pairs.add(PairScore(zIdx, wIdx, area + browserBonus + centerBonus))
        }
      }

      val result = MutableList<Int?>(zones.size) { null }
      val usedZones = mutableSetOf<Int>()
      val usedWins = mutableSetOf<Int>()
      for (pair in pairs.sortedByDescending { it.score }) {
        if (pair.zoneIdx in usedZones || pair.winIdx in usedWins) continue
        result[pair.zoneIdx] = pair.winIdx
        usedZones.add(pair.zoneIdx)
        usedWins.add(pair.winIdx)
      }
      return result
    }

    fun findBestMatchingWindow(
      windows: List<WindowCandidate>,
      zoneRect: Rect,
    ): WindowCandidate? {
      val zoneBounds = NodeBounds(zoneRect.left, zoneRect.top, zoneRect.right, zoneRect.bottom)
      val bestIdx =
        findBestMatchingWindowIndex(
          candidates =
            windows.map {
              NodeBounds(it.bounds.left, it.bounds.top, it.bounds.right, it.bounds.bottom) to it.packageName
            },
          zoneBounds = zoneBounds,
        )
      return bestIdx?.let { windows[it] }
    }

    fun findBestMatchingWindowIndex(
      candidates: List<Pair<NodeBounds, String>>,
      zoneBounds: NodeBounds,
    ): Int? {
      val zoneArea = (zoneBounds.width.toLong() * zoneBounds.height.toLong()).coerceAtLeast(1L)
      return candidates.indices
        .filter { idx ->
          val (winBounds, _) = candidates[idx]
          val area = computeIntersectionAreaBounds(winBounds, zoneBounds)
          val winArea = (winBounds.width.toLong() * winBounds.height.toLong()).coerceAtLeast(1L)
          area > 0L && (area * 100L / minOf(zoneArea, winArea)) >= 20L
        }
        .maxByOrNull { idx ->
          val (winBounds, pkg) = candidates[idx]
          val area = computeIntersectionAreaBounds(winBounds, zoneBounds)
          val browserBonus = if (AutomationConfig.isBrowserPackage(pkg)) 50_000L else 0L
          area + browserBonus
        }
    }

    fun filterAndTranslateNodesToZone(
      nodes: List<UiNodeSnapshot>,
      zoneRect: Rect,
    ): List<UiNodeSnapshot> =
      filterAndTranslateNodesToBounds(
        nodes = nodes,
        zoneBounds = NodeBounds(zoneRect.left, zoneRect.top, zoneRect.right, zoneRect.bottom),
      )

    fun filterAndTranslateNodesToBounds(
      nodes: List<UiNodeSnapshot>,
      zoneBounds: NodeBounds,
    ): List<UiNodeSnapshot> {
      val zoneW = zoneBounds.width.coerceAtLeast(1)
      val zoneH = zoneBounds.height.coerceAtLeast(1)
      val pad = 16
      return nodes.mapNotNull { node ->
        val b = node.bounds
        if (!b.isValid()) return@mapNotNull null
        val intersects =
          b.right >= (zoneBounds.left - pad) &&
            b.left <= (zoneBounds.right + pad) &&
            b.bottom >= (zoneBounds.top - pad) &&
            b.top <= (zoneBounds.bottom + pad)
        if (!intersects) return@mapNotNull null
        val localLeft = (b.left - zoneBounds.left).coerceIn(0, zoneW)
        val localTop = (b.top - zoneBounds.top).coerceIn(0, zoneH)
        val localRight = (b.right - zoneBounds.left).coerceIn(localLeft, zoneW)
        val localBottom = (b.bottom - zoneBounds.top).coerceIn(localTop, zoneH)
        val translated = NodeBounds(localLeft, localTop, localRight, localBottom)
        if (!translated.isValid()) return@mapNotNull null
        node.copy(bounds = translated)
      }
    }

    fun findZoneUrlBarNode(nodes: List<UiNodeSnapshot>, zoneH: Int): UiNodeSnapshot? =
      nodes.firstOrNull { node ->
        val id = node.viewIdResourceName.orEmpty().lowercase()
        (id.endsWith("url_bar") || id.endsWith("omnibox_text_input") || id.endsWith("location_bar")) &&
          (node.bounds.top < (zoneH * 0.28f).toInt() || node.bounds.bottom > (zoneH * 0.78f).toInt())
      }

    fun findZoneToolbarBackButton(nodes: List<UiNodeSnapshot>, zoneH: Int): UiNodeSnapshot? =
      nodes.firstOrNull { node ->
        val id = node.viewIdResourceName.orEmpty().lowercase()
        val desc = NodeCalibrator.normalize(node.contentDescription ?: node.text)
        val inToolbar = node.bounds.top < (zoneH * 0.24f).toInt() || node.bounds.bottom > (zoneH * 0.80f).toInt()
        val isBackId = id.endsWith("back_button") || id.endsWith("back") || id.contains("navigation_back")
        val isBackLabel = desc == "back" || desc == "retour" || desc == "précédent" || desc == "precedent"
        inToolbar && node.isEnabled && (isBackId || isBackLabel)
      }

    fun isPrSocialPageInZone(nodes: List<UiNodeSnapshot>, zoneH: Int): Boolean {
      if (NodeCalibrator.hasPrSocialModalMarkers(nodes)) return true
      val hasIgUrlBar =
        nodes.any {
          val id = it.viewIdResourceName.orEmpty().lowercase()
          val l = NodeCalibrator.normalize(it.text)
          (id.endsWith("url_bar") || id.endsWith("omnibox_text_input") || id.endsWith("location_bar")) &&
            (l.contains("instagram.com") || l.contains("ig.me"))
        }
      if (hasIgUrlBar) return false
      return nodes.any {
        val l = NodeCalibrator.normalize(it.text ?: it.contentDescription)
        l.contains("pr.social") ||
          l.contains(".social/tasks") ||
          (l.contains("abonnement sur instagram") && it.bounds.top < (zoneH * 0.72f).toInt()) ||
          ((l.contains("j'aime sur instagram") || l.contains("j’aime sur instagram")) && it.bounds.top < (zoneH * 0.72f).toInt()) ||
          l.contains("les mieux payées")
      }
    }

    fun isInstagramBrowserInZone(nodes: List<UiNodeSnapshot>, zoneH: Int): Boolean {
      if (isPrSocialPageInZone(nodes, zoneH)) return false
      return nodes.any { node ->
        val l = NodeCalibrator.normalize(node.text ?: node.contentDescription)
        val inUrlToolbar = node.bounds.top < (zoneH * 0.22f).toInt() || node.bounds.bottom > (zoneH * 0.80f).toInt()
        (inUrlToolbar && (l.contains("instagram.com") || l.contains("ig.me"))) ||
          l == "ne plus suivre" ||
          l.contains("ajouter à la liste d'ami") ||
          l.contains("ajouter a la liste d'ami") ||
          l.contains("ajouter aux favoris")
      }
    }
  }
}
