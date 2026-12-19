package com.example.automation

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Path
import android.hardware.display.DisplayManager
import android.os.Build
import android.util.DisplayMetrics
import android.view.Display
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * A-Easy-Bot AccessibilityService dedicated to AFree Shorts auto-like:
 * 1. Launches AFree when started.
 * 2. Detects if the current video's heart button is already ORANGE (or in recent-liked memory).
 * 3. If NOT liked: taps the heart, waits briefly, and verifies that it turned ORANGE.
 * 4. If already liked (orange / previously seen): skips liking so it never un-likes!
 * 5. Smoothly scrolls down to the next Short and repeats.
 */
class TaskPilotAccessibilityService :
  AccessibilityService(), AutomationCoordinator.ServiceControlBridge {

  private val scopeExceptionHandler =
    CoroutineExceptionHandler { _, throwable ->
      AutomationCoordinator.log(
        LogLevel.WARNING,
        "Récupération auto (${throwable.javaClass.simpleName}).",
      )
    }
  private val serviceScope =
    CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + scopeExceptionHandler)
  private val ocrHelper = AFreeOcrHelper()
  private var overlay: FloatingCounterOverlay? = null
  private var automationLoopJob: Job? = null
  private var overlayObserverJob: Job? = null

  private var lastScreenshotErrorLogMs = 0L
  private var consecutiveUnknownFrames = 0
  private var consecutiveSameSignature = 0
  private var lastSeenSignature: String? = null
  private var currentActivePkg: String = ""
  private var lastScreenDims: Pair<Int, Int>? = null
  private var needsFullHeartScan: Boolean = true

  override fun onServiceConnected() {
    super.onServiceConnected()
    AutomationCoordinator.init(applicationContext)

    overlay =
      FloatingCounterOverlay(
        serviceContext = this,
        onTogglePauseClick = { AutomationCoordinator.togglePause() },
        onStopClick = { AutomationCoordinator.stopAutomation() },
        onCloseClick = { AutomationCoordinator.closeOverlayFromHud() },
      )

    runCatching {
      val info = serviceInfo
      if (info != null) {
        val desiredFlags =
          AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
            AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
            AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
        if ((info.flags and desiredFlags) != desiredFlags) {
          info.flags = info.flags or desiredFlags
          serviceInfo = info
        }
      }
    }

    serviceScope.launch(Dispatchers.Default) {
      runCatching { ocrHelper.warmUp(applicationContext) }
    }

    AutomationCoordinator.attachService(this)
    reportCapabilities()
    KeepAliveForegroundService.syncWithState(applicationContext, AutomationCoordinator.state.value)
    overlay?.ensureVisibleIfAllowed(AutomationCoordinator.state.value)

    overlayObserverJob?.cancel()
    overlayObserverJob =
      serviceScope.launch {
        AutomationCoordinator.state.collectLatest { state ->
          runCatching { overlay?.update(state) }
        }
      }
  }

  private fun reportCapabilities() {
    val caps = runCatching { serviceInfo?.capabilities }.getOrNull() ?: 0
    val canWindow = (caps and AccessibilityServiceInfo.CAPABILITY_CAN_RETRIEVE_WINDOW_CONTENT) != 0
    val canGestures = (caps and AccessibilityServiceInfo.CAPABILITY_CAN_PERFORM_GESTURES) != 0
    val canScreenshot =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        (caps and AccessibilityServiceInfo.CAPABILITY_CAN_TAKE_SCREENSHOT) != 0
      } else {
        true
      }
    AutomationCoordinator.updateServiceCapabilities(canWindow, canGestures, canScreenshot)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !canScreenshot) {
      AutomationCoordinator.log(
        LogLevel.WARNING,
        "Capture écran d'accessibilité désactivée — la détection couleur orange sera limitée.",
      )
    }
  }

  override fun onAccessibilityEvent(event: AccessibilityEvent?) {
    val pkg = event?.packageName?.toString().orEmpty()
    if (pkg.isNotBlank() && pkg != packageName && pkg != "com.android.systemui" && !pkg.contains("inputmethod")) {
      currentActivePkg = pkg
    }
  }

  override fun onInterrupt() {
    AutomationCoordinator.log(LogLevel.WARNING, "Service interrompu par Android.")
  }

  override fun onDestroy() {
    automationLoopJob?.cancel()
    overlayObserverJob?.cancel()
    overlay?.detach()
    ocrHelper.shutdown()
    AutomationCoordinator.detachService()
    serviceScope.cancel()
    super.onDestroy()
  }

  override fun onStartRequested() {
    consecutiveUnknownFrames = 0
    consecutiveSameSignature = 0
    lastSeenSignature = null
    needsFullHeartScan = true
    lastScreenDims = null
    AutomationCoordinator.clearAutoDetectedHeart("Scan en cours...")
    val state = AutomationCoordinator.state.value
    val launched = AutomationConfig.launchAFree(this, state.afreePackageName)
    if (launched) {
      AutomationCoordinator.log(LogLevel.INFO, "Ouverture d'AFree — place-toi sur Shorts si besoin.")
    } else {
      AutomationCoordinator.log(LogLevel.WARNING, "AFree introuvable automatiquement — ouvre AFree manuellement.")
    }
    startLoop()
  }

  override fun onPauseToggled(paused: Boolean) {
    if (!paused && (automationLoopJob == null || automationLoopJob?.isActive != true)) {
      startLoop()
    }
  }

  override fun onStopRequested() {
    automationLoopJob?.cancel()
    automationLoopJob = null
  }

  override fun onOpenAFreeRequested() {
    val state = AutomationCoordinator.state.value
    if (!AutomationConfig.launchAFree(this, state.afreePackageName)) {
      AutomationCoordinator.log(LogLevel.WARNING, "Impossible d'ouvrir AFree (${state.afreePackageName}).")
    }
  }

  override fun onRefreshOverlayRequested() {
    overlay?.ensureVisibleIfAllowed(AutomationCoordinator.state.value)
  }

  override fun onWatchdogPulse() {
    val state = AutomationCoordinator.state.value
    if (state.isRunning && !state.isPaused && (automationLoopJob == null || automationLoopJob?.isActive != true)) {
      startLoop()
    }
  }

  private fun startLoop() {
    automationLoopJob?.cancel()
    automationLoopJob =
      serviceScope.launch {
        delay(900L) // Let AFree open smoothly
        while (isActive) {
          val state = AutomationCoordinator.state.value
          if (!state.isRunning) break
          if (state.isPaused) {
            delay(280L)
            continue
          }
          if (state.likeTargetLimit > 0 && state.likesCount >= state.likeTargetLimit) {
            AutomationCoordinator.pauseForTargetReached()
            continue
          }
          try {
            runSingleVideoCycle(state)
          } catch (ce: CancellationException) {
            throw ce
          } catch (t: Throwable) {
            AutomationCoordinator.log(LogLevel.WARNING, "Cycle récupéré (${t.javaClass.simpleName}).")
            delay(500L)
          }
        }
      }
  }

  private suspend fun runSingleVideoCycle(state: AutomationState) {
    val timings = state.afreeTimings
    val antiCfg = state.antiDetectionConfig

    // 0. Check rolling hourly like cap (anti-detection rate limit)
    val capStatus = AutomationCoordinator.checkHourlyCapStatus()
    if (capStatus.isCapReached) {
      val waitSec = ((capStatus.waitMsUntilSlotFrees + 999L) / 1_000L).toInt().coerceIn(5, 3_600)
      runInterruptibleCooldown(
        totalMs = capStatus.waitMsUntilSlotFrees,
        reason = "Limite horaire atteinte (${capStatus.likesInWindow}/${capStatus.maxLikesPerHour}) — pause ${waitSec}s",
      )
      return
    }

    val (screenW, screenH) = getScreenSize()
    if (lastScreenDims != null && lastScreenDims != (screenW to screenH)) {
      needsFullHeartScan = true
      AutomationCoordinator.clearAutoDetectedHeart("Écran redimensionné — re-scan")
    }
    lastScreenDims = screenW to screenH
    val root = runCatching { rootInActiveWindow }.getOrNull()
    val activePkg = root?.packageName?.toString().orEmpty().ifBlank { currentActivePkg }

    val onAFree =
      AutomationConfig.isAFreePackage(activePkg, state.afreePackageName) ||
        activePkg.isBlank()

    if (!onAFree) {
      AutomationCoordinator.updatePhase(AutomationPhase.WAITING_FOR_AFREE)
      AutomationCoordinator.updateDiagnostics(activePkg, 0)
      delay(450L)
      return
    }

    val snapshotNodes =
      if (root != null) {
        withContext(Dispatchers.Default) { flattenAccessibilityTree(root) }
      } else {
        emptyList()
      }
    AutomationCoordinator.updateDiagnostics(activePkg, snapshotNodes.size)

    val cycleStartMs = System.currentTimeMillis()
    AutomationCoordinator.updatePhase(AutomationPhase.ANALYZING_VIDEO)

    val likeNode = AFreeLikeEngine.findLikeButtonNode(snapshotNodes, screenW, screenH)
    val nodeAlreadyLiked = AFreeLikeEngine.isNodeAlreadyLiked(likeNode)

    val screenshotRequired = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && state.canTakeScreenshotCapability
    val screenshotBitmap =
      if (screenshotRequired) {
        captureScreenWithThrottleRetry()
      } else {
        null
      }

    // 1. Check if screen is pure black loading screen
    if (screenshotBitmap != null) {
      val isLoading =
        AFreeLikeEngine.isDarkLoadingScreen(screenshotBitmap.width, screenshotBitmap.height) { x, y ->
          screenshotBitmap.getPixel(x, y)
        }
      if (isLoading) {
        screenshotBitmap.recycle()
        consecutiveUnknownFrames++
        if (consecutiveUnknownFrames >= 6 && state.autoRefreshOnStuck) {
          consecutiveUnknownFrames = 0
          tapRefreshButton(screenW, screenH, state.performanceProfile.tapGestureDurationMs)
          delay(1_200L)
        } else {
          delay(timings.pollIntervalMs + 250L)
        }
        return
      }
    }

    // 2. Discover & analyze heart button automatically (no manual X/Y required across devices)
    var resolvedXRatio =
      if (state.autoDetectHeartPosition) {
        state.autoDetectedHeartXRatio ?: state.likeButtonXRatio
      } else {
        state.likeButtonXRatio
      }
    var resolvedYRatio =
      if (state.autoDetectHeartPosition) {
        state.autoDetectedHeartYRatio ?: state.likeButtonYRatio
      } else {
        state.likeButtonYRatio
      }

    var colorAnalysis: HeartColorAnalysis? = null
    var autoDetectedThisFrame: AutoDetectedHeart? = null
    var skipCycleBecauseNoButtonFound = false

    if (likeNode != null) {
      val nxRatio = (likeNode.bounds.centerX().toFloat() / screenW.coerceAtLeast(1)).coerceIn(0.75f, 0.96f)
      val nyRatio = (likeNode.bounds.centerY().toFloat() / screenH.coerceAtLeast(1)).coerceIn(0.20f, 0.80f)
      resolvedXRatio = nxRatio
      resolvedYRatio = nyRatio
      if (state.autoDetectHeartPosition) {
        AutomationCoordinator.updateAutoDetectedHeart(nxRatio, nyRatio, 1, "Bouton AFree détecté")
        needsFullHeartScan = false
      }
    }

    if (screenshotBitmap != null) {
      val bw = screenshotBitmap.width
      val bh = screenshotBitmap.height

      if (state.autoDetectHeartPosition && likeNode == null) {
        val shouldScanNow =
          needsFullHeartScan ||
            state.autoDetectedHeartXRatio == null ||
            state.autoDetectedHeartYRatio == null

        if (!shouldScanNow) {
          val fastCheck =
            AFreeLikeEngine.analyzeHeartAroundCalibrated(
              screenWidth = bw,
              screenHeight = bh,
              calibratedXRatio = resolvedXRatio,
              calibratedYRatio = resolvedYRatio,
              pixelReader = { x, y -> screenshotBitmap.getPixel(x, y) },
            )
          colorAnalysis = fastCheck
          if (fastCheck.status == HeartColorStatus.UNKNOWN) {
            // Self-heal: locked coordinates no longer see a clear heart — scan entire right rail
            val rescanned = runRightRailAutoScan(screenshotBitmap)
            if (rescanned != null) {
              autoDetectedThisFrame = rescanned
              colorAnalysis = rescanned.analysis
              resolvedXRatio = rescanned.xRatio
              resolvedYRatio = rescanned.yRatio
              needsFullHeartScan = false
              AutomationCoordinator.updateAutoDetectedHeart(
                xRatio = rescanned.xRatio,
                yRatio = rescanned.yRatio,
                stackCount = rescanned.stackCount,
                sourceLabel = rescanned.source,
              )
            }
          }
        } else {
          val detected = runRightRailAutoScan(screenshotBitmap)
          if (detected != null) {
            autoDetectedThisFrame = detected
            colorAnalysis = detected.analysis
            resolvedXRatio = detected.xRatio
            resolvedYRatio = detected.yRatio
            needsFullHeartScan = false
            val wasUnset = state.autoDetectedHeartXRatio == null
            AutomationCoordinator.updateAutoDetectedHeart(
              xRatio = detected.xRatio,
              yRatio = detected.yRatio,
              stackCount = detected.stackCount,
              sourceLabel = detected.source,
            )
            if (wasUnset) {
              AutomationCoordinator.log(
                LogLevel.SUCCESS,
                "Cœur auto-localisé : X=${(detected.xRatio * 100).toInt()}%, Y=${(detected.yRatio * 100).toInt()}% (${detected.source}).",
              )
            }
          } else {
            consecutiveUnknownFrames++
            if (consecutiveUnknownFrames <= 2) {
              // Give AFree a moment to finish drawing the right-rail icons before falling back
              skipCycleBecauseNoButtonFound = true
            } else {
              colorAnalysis =
                AFreeLikeEngine.analyzeHeartAroundCalibrated(
                  screenWidth = bw,
                  screenHeight = bh,
                  calibratedXRatio = state.likeButtonXRatio,
                  calibratedYRatio = state.likeButtonYRatio,
                  pixelReader = { x, y -> screenshotBitmap.getPixel(x, y) },
                )
            }
          }
        }
      } else {
        colorAnalysis =
          AFreeLikeEngine.analyzeHeartAroundCalibrated(
            screenWidth = bw,
            screenHeight = bh,
            calibratedXRatio = resolvedXRatio,
            calibratedYRatio = resolvedYRatio,
            pixelReader = { x, y -> screenshotBitmap.getPixel(x, y) },
          )
      }
    }

    if (skipCycleBecauseNoButtonFound) {
      screenshotBitmap?.let { if (!it.isRecycled) it.recycle() }
      AutomationCoordinator.updateHeartObservation(HeartColorStatus.UNKNOWN, 0f, null)
      delay(timings.pollIntervalMs + 160L)
      return
    }

    // 3. Extract video signature (@author + caption) for double anti-duplicate safety
    var videoSignature = AFreeLikeEngine.extractVideoSignature(snapshotNodes, screenW, screenH)
    if (videoSignature == null && state.effectiveOcrEnabled && screenshotBitmap != null) {
      videoSignature =
        withContext(Dispatchers.Default) {
          ocrHelper.extractBottomCaptionSignature(applicationContext, screenshotBitmap)
        }
    }

    val colorStatus = colorAnalysis?.status ?: HeartColorStatus.UNKNOWN
    val orangeRatio = colorAnalysis?.orangeRatio ?: 0f
    AutomationCoordinator.updateHeartObservation(colorStatus, orangeRatio, videoSignature)

    // Detect if stuck on same video across consecutive scrolls
    if (videoSignature != null && videoSignature == lastSeenSignature) {
      consecutiveSameSignature++
    } else {
      consecutiveSameSignature = 0
      lastSeenSignature = videoSignature
    }

    val targetTapX =
      likeNode?.bounds?.centerX()
        ?: autoDetectedThisFrame?.let {
          if (screenshotBitmap != null && screenshotBitmap.width > 0) {
            (it.centerX.toFloat() * screenW / screenshotBitmap.width).roundToInt()
          } else {
            (screenW * resolvedXRatio).roundToInt()
          }
        }
        ?: (screenW * resolvedXRatio).roundToInt()
    val targetTapY =
      likeNode?.bounds?.centerY()
        ?: colorAnalysis?.let {
          if (screenshotBitmap != null && screenshotBitmap.height > 0) {
            (it.centerY.toFloat() * screenH / screenshotBitmap.height).roundToInt()
          } else {
            (screenH * resolvedYRatio).roundToInt()
          }
        }
        ?: (screenH * resolvedYRatio).roundToInt()

    // Release bitmap early before delays/gestures
    screenshotBitmap?.let { if (!it.isRecycled) it.recycle() }

    val alreadyLikedByMemory =
      state.antiDuplicateEnabled &&
        videoSignature != null &&
        AutomationCoordinator.recentVideoMemory.contains(videoSignature)

    val shouldSkipByColorOrMemory =
      AFreeLikeEngine.shouldSkipBecauseAlreadyLiked(
        colorStatus = colorStatus,
        nodeAlreadyLiked = nodeAlreadyLiked,
        videoSignature = if (state.antiDuplicateEnabled) videoSignature else null,
        recentLiked = AutomationCoordinator.recentVideoMemory,
      )

    // Guard against mid-scroll false positives: if the frame looked orange right after scrolling,
    // wait ~120ms for the scroll animation to settle and re-sample. Only override `shouldSkip`
    // if the fresh screenshot POSITIVELY confirms the heart is UNLIKED_DARK with low orange!
    var confirmedColorStatus = colorStatus
    var confirmedOrangeRatio = orangeRatio
    var confirmedAnalysis = colorAnalysis
    val shouldSkip =
      if (
        shouldSkipByColorOrMemory &&
        colorStatus == HeartColorStatus.LIKED_ORANGE &&
        !nodeAlreadyLiked &&
        !alreadyLikedByMemory &&
        screenshotRequired
      ) {
        delay(120L)
        val recheck = confirmHeartStillOrange(state, targetTapX, targetTapY, screenW, screenH)
        if (recheck != null) {
          confirmedColorStatus = recheck.status
          confirmedOrangeRatio = recheck.orangeRatio
          confirmedAnalysis = recheck
          AutomationCoordinator.updateHeartObservation(recheck.status, recheck.orangeRatio, videoSignature)
          if (AFreeLikeEngine.recheckConfirmsUnliked(recheck)) {
            false
          } else {
            // Still orange, ambiguous, or faint orange -> keep skipping to NEVER un-like
            true
          }
        } else {
          // Screenshot unavailable/throttled -> keep skipping to NEVER un-like
          true
        }
      } else {
        shouldSkipByColorOrMemory
      }

    val safeToTap =
      AFreeLikeEngine.isSafeToTapLike(
        analysis = confirmedAnalysis,
        nodeAlreadyLiked = nodeAlreadyLiked,
        screenshotRequired = screenshotRequired,
      )

    if (shouldSkip) {
      AutomationCoordinator.updatePhase(AutomationPhase.SKIPPING_ALREADY_LIKED)
      AutomationCoordinator.recordAlreadyLikedSkip(videoSignature)
      val reason =
        when {
          confirmedColorStatus == HeartColorStatus.LIKED_ORANGE -> "cœur déjà orange (${(confirmedOrangeRatio * 100).toInt()}%)"
          alreadyLikedByMemory -> "vidéo déjà vue/likée"
          confirmedOrangeRatio >= AFreeLikeEngine.SAFE_TAP_MAX_ORANGE_RATIO -> "cœur orange détecté (${(confirmedOrangeRatio * 100).toInt()}%)"
          else -> "état déjà liké"
        }
      AutomationCoordinator.log(LogLevel.INFO, "Ignorée ($reason) → scroll suivant.")
      consecutiveUnknownFrames = 0
    } else if (!safeToTap) {
      // Anti-unlike protection: never blind-tap when screenshot failed or heart is ambiguous/orange-tinted
      if (confirmedAnalysis != null && confirmedAnalysis.orangeRatio >= AFreeLikeEngine.SAFE_TAP_MAX_ORANGE_RATIO) {
        AutomationCoordinator.updatePhase(AutomationPhase.SKIPPING_ALREADY_LIKED)
        AutomationCoordinator.recordAlreadyLikedSkip(videoSignature)
        AutomationCoordinator.log(
          LogLevel.INFO,
          "Protection anti-délike (${(confirmedAnalysis.orangeRatio * 100).toInt()}% orange) → vidéo ignorée.",
        )
        consecutiveUnknownFrames = 0
      } else {
        consecutiveUnknownFrames++
        if (consecutiveUnknownFrames <= 2) {
          AutomationCoordinator.log(LogLevel.INFO, "Lecture cœur incertaine — nouvelle vérification avant de cliquer.")
          delay(220L)
          return
        } else {
          consecutiveUnknownFrames = 0
          AutomationCoordinator.log(LogLevel.WARNING, "Cœur illisible — scroll sans cliquer (protection anti-délike).")
        }
      }
    } else if (AntiDetectionEngine.shouldSkipVideoNaturally(antiCfg)) {
      // Natural human skip: do not like 100% of videos consecutively
      AutomationCoordinator.updatePhase(AutomationPhase.NATURAL_SKIP)
      AutomationCoordinator.recordNaturalSkip()
      AutomationCoordinator.log(LogLevel.INFO, "Saut naturel (anti-détection) → vidéo suivante.")
      consecutiveUnknownFrames = 0
      delay(AntiDetectionEngine.computePreLikePauseMs(antiCfg))
    } else {
      // Short natural hesitation before tapping Like
      val preLikePause = AntiDetectionEngine.computePreLikePauseMs(antiCfg)
      if (preLikePause > 0L) delay(preLikePause)

      val latestBeforeTap = AutomationCoordinator.state.value
      if (!latestBeforeTap.isRunning || latestBeforeTap.isPaused) return

      // Try liking the video
      AutomationCoordinator.updatePhase(AutomationPhase.LIKING_VIDEO)
      val tapped = performLikeTap(likeNode, targetTapX, targetTapY, screenW, latestBeforeTap)
      if (!tapped) {
        AutomationCoordinator.log(LogLevel.WARNING, "Geste J'aime non effectué — nouvelle tentative.")
        delay(timings.retryLikeDelayMs)
        return
      }

      // Wait enough for AFree's orange fill animation to render before reading screenshot
      AutomationCoordinator.updatePhase(AutomationPhase.VERIFYING_ORANGE)
      delay(timings.postLikeVerifyDelayMs.coerceAtLeast(165L) + randomJitter(timings.humanJitterMaxMs))

      val firstVerify =
        if (screenshotRequired) {
          verifyHeartTurnedOrange(state, targetTapX, targetTapY, screenW, screenH)
        } else {
          null
        }

      when {
        !screenshotRequired || firstVerify?.status == HeartColorStatus.LIKED_ORANGE -> {
          consecutiveUnknownFrames = 0
          AutomationCoordinator.recordLikeSuccess(videoSignature)
          val latency = (System.currentTimeMillis() - cycleStartMs).coerceAtLeast(1L)
          AutomationCoordinator.updateReactionLatency(latency)
          val sigSuffix = videoSignature?.let { " • ${it.substringBefore("|")}" } ?: ""
          AutomationCoordinator.log(LogLevel.SUCCESS, "Vidéo likée (cœur orange ✓)$sigSuffix")
        }

        AFreeLikeEngine.shouldRetryLikeTap(firstVerify) -> {
          // Wait briefly and re-check one last time right before retrying, in case the 1st tap
          // finished turning orange during the delay (prevents double-tap un-like).
          delay(timings.retryLikeDelayMs.coerceAtLeast(160L))
          val preRetryCheck = verifyHeartTurnedOrange(state, targetTapX, targetTapY, screenW, screenH)
          if (preRetryCheck?.status == HeartColorStatus.LIKED_ORANGE ||
            (preRetryCheck != null && preRetryCheck.orangeRatio >= AFreeLikeEngine.SAFE_TAP_MAX_ORANGE_RATIO)
          ) {
            consecutiveUnknownFrames = 0
            AutomationCoordinator.recordLikeSuccess(videoSignature)
            AutomationCoordinator.log(LogLevel.SUCCESS, "Vidéo likée (confirmé avant 2e essai ✓).")
          } else if (AFreeLikeEngine.shouldRetryLikeTap(preRetryCheck)) {
            performLikeTap(null, targetTapX, targetTapY, screenW, AutomationCoordinator.state.value)
            delay(timings.postLikeVerifyDelayMs.coerceAtLeast(180L))
            val retryVerify = verifyHeartTurnedOrange(state, targetTapX, targetTapY, screenW, screenH)
            if (retryVerify?.status == HeartColorStatus.LIKED_ORANGE) {
              consecutiveUnknownFrames = 0
              AutomationCoordinator.recordLikeSuccess(videoSignature)
              AutomationCoordinator.log(LogLevel.SUCCESS, "Vidéo likée au 2e essai (cœur orange ✓).")
            } else {
              if (state.autoDetectHeartPosition && retryVerify?.status == HeartColorStatus.UNLIKED_DARK) {
                needsFullHeartScan = true
              }
              AutomationCoordinator.recordVerifyFailure()
              AutomationCoordinator.log(LogLevel.WARNING, "Cœur non confirmé orange — passage au suivant sans re-cliquer.")
            }
          } else {
            AutomationCoordinator.log(LogLevel.INFO, "Capture incertaine avant 2e essai — pas de 2e clic (anti-délike).")
          }
        }

        else -> {
          // Anti-unlike guard: screenshot failed/throttled, ambiguous, or already showing partial orange!
          // NEVER tap a 2nd time here — just wait briefly and re-check the color.
          delay(210L)
          val settleCheck = verifyHeartTurnedOrange(state, targetTapX, targetTapY, screenW, screenH)
          if (settleCheck?.status == HeartColorStatus.LIKED_ORANGE ||
            (settleCheck != null && settleCheck.orangeRatio >= AFreeLikeEngine.SAFE_TAP_MAX_ORANGE_RATIO)
          ) {
            consecutiveUnknownFrames = 0
            AutomationCoordinator.recordLikeSuccess(videoSignature)
            val latency = (System.currentTimeMillis() - cycleStartMs).coerceAtLeast(1L)
            AutomationCoordinator.updateReactionLatency(latency)
            val sigSuffix = videoSignature?.let { " • ${it.substringBefore("|")}" } ?: ""
            AutomationCoordinator.log(LogLevel.SUCCESS, "Vidéo likée (confirmé après transition ✓)$sigSuffix")
          } else if (settleCheck == null) {
            // Rate-limited screenshot: assume first tap went through and DO NOT re-tap
            consecutiveUnknownFrames = 0
            AutomationCoordinator.log(LogLevel.INFO, "Capture différée — pas de 2e clic (protection anti-délike).")
          } else {
            AutomationCoordinator.recordVerifyFailure()
            AutomationCoordinator.log(LogLevel.WARNING, "État incertain après clic — pas de 2e clic (protection anti-délike).")
          }
        }
      }
    }

    // Check stop/pause before scrolling
    val refreshedState = AutomationCoordinator.state.value
    if (!refreshedState.isRunning || refreshedState.isPaused) return
    if (refreshedState.likeTargetLimit > 0 && refreshedState.likesCount >= refreshedState.likeTargetLimit) {
      AutomationCoordinator.pauseForTargetReached()
      return
    }

    // Periodic anti-detection rest break after N likes
    val breakPlan = AutomationCoordinator.consumeRestBreakIfDue()
    if (breakPlan != null) {
      runInterruptibleCooldown(totalMs = breakPlan.durationMs, reason = breakPlan.reason)
      if (!AutomationCoordinator.state.value.isRunning || AutomationCoordinator.state.value.isPaused) return
    }

    // Optional refresh if stuck on exact same video 3+ times
    if (refreshedState.autoRefreshOnStuck && consecutiveSameSignature >= 3) {
      consecutiveSameSignature = 0
      tapRefreshButton(screenW, screenH, refreshedState.performanceProfile.tapGestureDurationMs)
      delay(1_100L)
      return
    }

    // Scroll down to next video (curved Bézier swipe when anti-detection organic gestures enabled)
    AutomationCoordinator.updatePhase(AutomationPhase.SCROLLING_NEXT)
    val scrolled = performScrollToNextShort(screenW, screenH, timings, refreshedState.antiDetectionConfig)
    if (scrolled) {
      AutomationCoordinator.recordScroll()
    }
    val watchDelay = AntiDetectionEngine.computeWatchDelayMs(timings.postScrollSettleMs, refreshedState.antiDetectionConfig)
    delay(watchDelay + randomJitter(timings.humanJitterMaxMs / 2L))
  }

  private suspend fun runInterruptibleCooldown(totalMs: Long, reason: String) {
    val endMs = System.currentTimeMillis() + totalMs.coerceAtLeast(1_000L)
    AutomationCoordinator.updatePhase(AutomationPhase.COOLING_DOWN)
    AutomationCoordinator.log(LogLevel.INFO, "Anti-détection : $reason.")
    while (true) {
      val cur = AutomationCoordinator.state.value
      if (!cur.isRunning || cur.isPaused) break
      val remainingMs = endMs - System.currentTimeMillis()
      if (remainingMs <= 0L) break
      val remainingSec = ((remainingMs + 999L) / 1_000L).toInt()
      AutomationCoordinator.updateCooldown(remainingSec, reason)
      delay(minOf(1_000L, remainingMs))
    }
    AutomationCoordinator.updateCooldown(0, null)
  }

  /**
   * Captures a screenshot, transparently retrying once if Android rate-limits
   * takeScreenshot (ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT = 3).
   */
  private suspend fun captureScreenWithThrottleRetry(): android.graphics.Bitmap? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
    var lastError = 0
    val first = ocrHelper.captureScreenBitmap(this) { errCode ->
      lastError = errCode
      if (errCode != 3) logScreenshotError(errCode)
    }
    if (first != null) return first
    if (lastError == 3) {
      delay(250L)
      return ocrHelper.captureScreenBitmap(this) { errCode -> logScreenshotError(errCode) }
    }
    return null
  }

  private suspend fun verifyHeartTurnedOrange(
    state: AutomationState,
    tapX: Int,
    tapY: Int,
    screenW: Int,
    screenH: Int,
  ): HeartColorAnalysis? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
    val verifyBmp = captureScreenWithThrottleRetry() ?: return null
    return try {
      val xRatio = tapX.toFloat() / screenW.coerceAtLeast(1)
      val yRatio = tapY.toFloat() / screenH.coerceAtLeast(1)
      val check =
        AFreeLikeEngine.analyzeHeartAroundCalibrated(
          screenWidth = verifyBmp.width,
          screenHeight = verifyBmp.height,
          calibratedXRatio = xRatio,
          calibratedYRatio = yRatio,
          pixelReader = { x, y -> verifyBmp.getPixel(x, y) },
        )
      AutomationCoordinator.updateHeartObservation(check.status, check.orangeRatio, state.lastDetectedSignature)
      if (state.autoDetectHeartPosition && check.status == HeartColorStatus.LIKED_ORANGE && verifyBmp.width > 0 && verifyBmp.height > 0) {
        AutomationCoordinator.updateAutoDetectedHeart(
          xRatio = check.centerX.toFloat() / verifyBmp.width.toFloat(),
          yRatio = check.centerY.toFloat() / verifyBmp.height.toFloat(),
          stackCount = state.autoDetectStackCount.coerceAtLeast(1),
          sourceLabel = state.autoDetectSourceLabel.ifBlank { "Cœur orange vérifié" },
        )
      }
      check
    } finally {
      if (!verifyBmp.isRecycled) verifyBmp.recycle()
    }
  }

  private suspend fun confirmHeartStillOrange(
    state: AutomationState,
    tapX: Int,
    tapY: Int,
    screenW: Int,
    screenH: Int,
  ): HeartColorAnalysis? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
    val bmp = captureScreenWithThrottleRetry() ?: return null
    return try {
      val xRatio = (tapX.toFloat() / screenW.coerceAtLeast(1)).coerceIn(0.75f, 0.96f)
      val yRatio = (tapY.toFloat() / screenH.coerceAtLeast(1)).coerceIn(0.20f, 0.80f)
      val cx = (bmp.width * xRatio).roundToInt()
      val cy = (bmp.height * yRatio).roundToInt()
      val r = (bmp.width * 0.056f).roundToInt().coerceIn(22, 92)
      AFreeLikeEngine.analyzeHeartRing(
        centerX = cx,
        centerY = cy,
        buttonRadiusPx = r,
        width = bmp.width,
        height = bmp.height,
        pixelReader = { x, y -> bmp.getPixel(x, y) },
      )
    } finally {
      if (!bmp.isRecycled) bmp.recycle()
    }
  }

  /**
   * Copies only the right 28% strip of the bitmap into a flat IntArray once so scanning
   * hundreds of right-rail candidates takes < 1 ms even on mid-range Android devices.
   */
  private fun runRightRailAutoScan(bitmap: android.graphics.Bitmap): AutoDetectedHeart? {
    val bw = bitmap.width
    val bh = bitmap.height
    if (bw < 160 || bh < 240) return null
    val stripX = (bw * 0.72f).roundToInt().coerceIn(0, bw - 1)
    val stripW = (bw - stripX).coerceAtLeast(1)
    val pixels = IntArray(stripW * bh)
    return runCatching {
      bitmap.getPixels(pixels, 0, stripW, stripX, 0, stripW, bh)
      AFreeLikeEngine.autoDetectLikeButton(
        screenWidth = bw,
        screenHeight = bh,
        pixelReader = { x, y ->
          val sx = x - stripX
          if (sx in 0 until stripW && y in 0 until bh) {
            pixels[y * stripW + sx]
          } else {
            0
          }
        },
      )
    }.getOrNull()
  }

  private suspend fun performLikeTap(
    node: UiNodeSnapshot?,
    x: Int,
    y: Int,
    screenW: Int,
    state: AutomationState,
  ): Boolean {
    val buttonRadius = (screenW * 0.056f).roundToInt().coerceIn(22, 92)
    val tapPlan =
      AntiDetectionEngine.computeTapPlan(
        buttonRadiusPx = buttonRadius,
        baseDurationMs = state.performanceProfile.tapGestureDurationMs,
        config = state.antiDetectionConfig,
      )
    val tapX = (x + tapPlan.dxPx).coerceAtLeast(1)
    val tapY = (y + tapPlan.dyPx).coerceAtLeast(1)
    val useOrganicGesture = state.antiDetectionConfig.enabled && state.antiDetectionConfig.organicGestures
    if (!useOrganicGesture && node != null && node.isClickable) {
      val clicked = runCatching {
        rootInActiveWindow?.let { root ->
          clickNodeAtBounds(root, node.bounds.centerX(), node.bounds.centerY())
        } ?: false
      }.getOrDefault(false)
      if (clicked) return true
    }
    return dispatchTap(tapX.toFloat(), tapY.toFloat(), tapPlan.durationMs)
  }

  private fun clickNodeAtBounds(node: AccessibilityNodeInfo, targetX: Int, targetY: Int): Boolean {
    val rect = android.graphics.Rect()
    node.getBoundsInScreen(rect)
    if (node.isClickable && rect.contains(targetX, targetY) && rect.width() < 260 && rect.height() < 260) {
      if (node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
    }
    for (i in 0 until node.childCount) {
      val child = node.getChild(i) ?: continue
      val hit = clickNodeAtBounds(child, targetX, targetY)
      if (hit) return true
    }
    return false
  }

  private suspend fun tapRefreshButton(screenW: Int, screenH: Int, durationMs: Long) {
    AutomationCoordinator.updatePhase(AutomationPhase.REFRESHING_FEED)
    AutomationCoordinator.log(LogLevel.INFO, "Actualisation automatique du fil Shorts (↻).")
    val rx = screenW * AFreeLikeEngine.REFRESH_X_RATIO
    val ry = screenH * AFreeLikeEngine.REFRESH_Y_RATIO
    dispatchTap(rx, ry, durationMs)
  }

  private suspend fun performScrollToNextShort(
    screenW: Int,
    screenH: Int,
    timings: AFreeTimings,
    antiDetectionConfig: AntiDetectionConfig,
  ): Boolean {
    val plan =
      AntiDetectionEngine.computeCurvedSwipe(
        screenW = screenW,
        screenH = screenH,
        baseDurationMs = timings.swipeDurationMs,
        config = antiDetectionConfig,
      )
    return dispatchCurvedSwipe(plan)
  }

  private suspend fun dispatchTap(x: Float, y: Float, durationMs: Long): Boolean =
    suspendCancellableCoroutine { cont ->
      val path = Path().apply { moveTo(x, y) }
      val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(15L, 140L))
      val gesture = GestureDescription.Builder().addStroke(stroke).build()
      val accepted =
        runCatching {
          dispatchGesture(
            gesture,
            object : GestureResultCallback() {
              override fun onCompleted(gestureDescription: GestureDescription?) {
                if (cont.isActive) cont.resume(true)
              }
              override fun onCancelled(gestureDescription: GestureDescription?) {
                if (cont.isActive) cont.resume(false)
              }
            },
            null,
          )
        }.getOrDefault(false)
      if (!accepted && cont.isActive) cont.resume(false)
    }

  private suspend fun dispatchCurvedSwipe(plan: CurvedSwipePlan): Boolean =
    suspendCancellableCoroutine { cont ->
      val path = Path().apply {
        moveTo(plan.startX, plan.startY)
        quadTo(plan.controlX, plan.controlY, plan.endX, plan.endY)
      }
      val stroke = GestureDescription.StrokeDescription(path, 0L, plan.durationMs.coerceIn(90L, 760L))
      val gesture = GestureDescription.Builder().addStroke(stroke).build()
      val accepted =
        runCatching {
          dispatchGesture(
            gesture,
            object : GestureResultCallback() {
              override fun onCompleted(gestureDescription: GestureDescription?) {
                if (cont.isActive) cont.resume(true)
              }
              override fun onCancelled(gestureDescription: GestureDescription?) {
                if (cont.isActive) cont.resume(false)
              }
            },
            null,
          )
        }.getOrDefault(false)
      if (!accepted && cont.isActive) cont.resume(false)
    }

  private fun flattenAccessibilityTree(root: AccessibilityNodeInfo): List<UiNodeSnapshot> {
    val result = ArrayList<UiNodeSnapshot>(48)
    val stack = ArrayDeque<AccessibilityNodeInfo>()
    stack.add(root)
    var visited = 0
    while (stack.isNotEmpty() && visited < 220) {
      val node = stack.removeLast()
      visited++
      val rect = android.graphics.Rect()
      node.getBoundsInScreen(rect)
      if (rect.width() > 0 && rect.height() > 0) {
        result.add(
          UiNodeSnapshot(
            text = node.text?.toString().orEmpty(),
            contentDescription = node.contentDescription?.toString().orEmpty(),
            viewIdResourceName = node.viewIdResourceName.orEmpty(),
            className = node.className?.toString().orEmpty(),
            bounds = NodeBounds(rect.left, rect.top, rect.right, rect.bottom),
            isClickable = node.isClickable,
            isSelected = node.isSelected || node.isChecked,
            isEnabled = node.isEnabled,
            isVisibleToUser = node.isVisibleToUser,
          ),
        )
      }
      for (i in 0 until node.childCount) {
        node.getChild(i)?.let { stack.add(it) }
      }
    }
    return result
  }

  private fun getScreenSize(): Pair<Int, Int> {
    return runCatching {
      val wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wm != null) {
        val bounds = wm.currentWindowMetrics.bounds
        bounds.width().coerceAtLeast(1) to bounds.height().coerceAtLeast(1)
      } else {
        val dm = DisplayMetrics()
        val displayMgr = getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        @Suppress("DEPRECATION")
        displayMgr?.getDisplay(Display.DEFAULT_DISPLAY)?.getRealMetrics(dm)
        dm.widthPixels.coerceAtLeast(resources.displayMetrics.widthPixels) to
          dm.heightPixels.coerceAtLeast(resources.displayMetrics.heightPixels)
      }
    }.getOrDefault(resources.displayMetrics.widthPixels to resources.displayMetrics.heightPixels)
  }

  private fun randomJitter(maxMs: Long): Long =
    if (maxMs <= 0L) 0L else Random.nextLong(0L, maxMs + 1L)

  private fun logScreenshotError(code: Int) {
    val now = System.currentTimeMillis()
    if (now - lastScreenshotErrorLogMs < 6_000L) return
    lastScreenshotErrorLogMs = now
    val msg =
      when (code) {
        4 -> "Capture bloquée (FLAG_SECURE)."
        3 -> "Capture limitée temporairement par Android."
        1 -> "Permission capture refusée."
        else -> "Erreur capture Android (#$code)."
      }
    AutomationCoordinator.log(LogLevel.WARNING, msg)
  }
}
