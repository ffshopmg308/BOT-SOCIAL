package com.example.automation

import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import com.example.licensing.LicenseManager
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicLong

sealed class BrowserCommand {
  data class LoadUrl(val url: String) : BrowserCommand()
  data class LoadInstagramUrl(val url: String) : BrowserCommand()
  data class HardReloadInstagram(val url: String) : BrowserCommand()
  data object Reload : BrowserCommand()
  data object ReloadInstagram : BrowserCommand()
  data object GoBack : BrowserCommand()
  data object GoBackInstagram : BrowserCommand()
  data object GoForward : BrowserCommand()
  data object GoForwardInstagram : BrowserCommand()
  data object ClearCookiesAndReload : BrowserCommand()
  data object FlushCookies : BrowserCommand()
  data class InjectDomScan(
    val site: TaskSite,
    val phaseName: String,
    val allowOpenTask: Boolean,
    val allowClickVerify: Boolean,
    val allowClickNext: Boolean,
    val skipComments: Boolean,
    val skippedHandlesJson: String,
    val stepCooldownMs: Long,
    val allowCancelTask: Boolean = false,
    val allowClickReverify: Boolean = false,
    val waitingForVerifyOutcome: Boolean = false,
    val followOnly: Boolean = true,
    val directTurboVerify: Boolean = true,
  ) : BrowserCommand()
  data class InjectRawPrJs(val script: String) : BrowserCommand()
  data class InjectInstagramScan(
    val actionType: IgActionType,
    val stepCooldownMs: Long,
    val verifyOnly: Boolean,
  ) : BrowserCommand()
}

object ServiceControlBridge {
  @Volatile var onStartRequested: (() -> Unit)? = null
  @Volatile var onPauseToggled: (() -> Unit)? = null
  @Volatile var onStopRequested: (() -> Unit)? = null
  @Volatile var onReturnToBrowserRequested: (() -> Unit)? = null
}

/**
 * Central state & orchestration hub for PR-Turbo:
 * Runs 100% INSIDE PR-Turbo's dual embedded WebViews by default:
 *   Task WebView (PR Social / TurboAbonnés) ↔ Instagram WebView (instagram.com)
 * Zero external IG Lite switch required, zero Accessibility blocker, supports Split View & PiP!
 * Optional fallback to external Instagram Lite remains available in settings.
 */
object AutomationCoordinator {
  private const val MAX_LOGS = 500
  private const val DONATION_POPUP_INTERVAL_MS = 24L * 60L * 60L * 1000L
  private const val FAILED_HANDLE_TTL_MS = 90_000L
  private const val COMPLETED_HANDLE_TTL_MS = 5 * 60_000L
  private const val MAX_IG_FOLLOW_ATTEMPTS = 3
  private const val FOLLOW_STICKY_DWELL_MS = 1_300L
  private const val FOLLOW_CONFIRM_GAP_MS = 450L

  private val coroutineErrorHandler = CoroutineExceptionHandler { _, throwable ->
    CrashLogStore.recordThrowable("COROUTINE", throwable)
    refreshCrashReportsInternal()
    log(
      LogLevel.CRASH,
      "Exception coroutine capturée : ${throwable.javaClass.simpleName}",
      details = throwable.message,
      category = LogCategory.CRASH,
    )
  }

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + coroutineErrorHandler)
  private val logCounter = AtomicLong(1L)
  private val completedTimestampsMs = ArrayDeque<Long>()
  private val skippedHandlesUntilMs = LinkedHashMap<String, Long>()
  private val rendererReclaimTimestamps = ArrayDeque<Long>()

  private val _state = MutableStateFlow(AutomationState())
  val state: StateFlow<AutomationState> = _state.asStateFlow()

  private val _browserCommands = MutableSharedFlow<BrowserCommand>(extraBufferCapacity = 48)
  val browserCommands: SharedFlow<BrowserCommand> = _browserCommands.asSharedFlow()

  @Volatile private var repository: AutomationRepository? = null
  @Volatile private var appContext: Context? = null
  @Volatile private var initialized = false

  private var domLoopJob: Job? = null
  private var igWebLoopJob: Job? = null
  private var cooldownJob: Job? = null
  private var pendingTimeoutJob: Job? = null
  private var reverifyCooldownJob: Job? = null
  private var preVerifyDelayJob: Job? = null
  private var licenseHeartbeatJob: Job? = null
  private var preVerifyBlockedUntilMs = 0L
  private var noTaskIdleTicks = 0
  private var lastLaunchedUrl: String = ""
  private var lastLaunchedAtMs: Long = 0L
  private var lastTaskIgUrl: String = ""
  private var igLinkClickPendingHandle: String = ""
  private var igLinkClickFallbackTicks = 0
  private var reverifyCheckPendingOnIg = false
  private var reverifyCheckTimeoutJob: Job? = null
  private var verifyAttemptsForCurrentTask = 0
  private var lastDomLogKey: String = ""
  private var lastDomLogAtMs: Long = 0L
  private var modalWaitingTicks = 0
  private var verifyWaitingTicks = 0
  private var verifyConfirmWaitTicks = 0
  private var cancelWaitingTicks = 0
  private var shouldCancelCurrentModal = false
  private var allowVerifyForCurrentTask = false
  private var isRecoveringInProgressTask = false
  @Volatile private var isInspectingMyTasksStats = false
  private var inProgressConflictCount = 0
  private var lastInProgressConflictAtMs = 0L
  private var myTasksRecoveryJob: Job? = null
  private var waitingForVerifyOutcome = false
  private var allowClickReverifyNow = false
  private var reverifyAttempts = 0
  private var lastReverifyAllowedAtMs = 0L
  private var igWebClickedForCurrentTask = false
  private var igClickedAtMs = 0L
  private var igAlreadyDoneConfirmCount = 0
  private var igAlreadyDoneFirstSeenAtMs = 0L
  private var igWebVerifyChecks = 0
  private var igStillBlueChecks = 0
  private var igFollowAttempts = 0
  private var igHadAttemptForCurrentTask = false
  private var igConfirmedDoneForCurrentTask = false
  private var igRecoveryReloadCount = 0
  private var lastCompletedIgUrl: String = ""
  private val dataBlockedCounter = java.util.concurrent.atomic.AtomicInteger(0)
  private var lastPersistedBalanceUsd = -1.0
  private var lastLoggedBalanceUsd = -1.0
  private var currentTaskRewardUsd = 0.0
  private var currentTaskRewardCounted = false
  private val debugThrottleTimestamps = HashMap<String, Long>()
  private var igPageStartedSeenForTask = false
  private var igPageStartedAtMsForTask = 0L
  private var igLastProgressLogged = -1
  private var igNudgedForCurrentTask = false
  @Volatile private var igRecoveryBypassDataSaver = false
  private var igBlockedSampleLoggedForTask = false

  fun shouldBypassDataSaverForRecovery(): Boolean = igRecoveryBypassDataSaver

  /**
   * Optional real-bitmap pixel probe registered by BrowserScreen on the Instagram WebView.
   * Returns a VisualAnalysisResult from the actual rendered screen pixels of the button/heart crop.
   */
  @Volatile
  var instagramPixelProbe: ((VisualRect, IgActionType, (VisualAnalysisResult) -> Unit) -> Unit)? = null

  fun init(context: Context) {
    val ctx = context.applicationContext
    appContext = ctx
    if (initialized) {
      refreshEnvironmentFlags(ctx)
      refreshCrashReportsInternal()
      return
    }
    initialized = true
    val repo = AutomationRepository(ctx)
    repository = repo

    refreshEnvironmentFlags(ctx)
    refreshCrashReportsInternal()

    scope.launch {
      runCatching {
        val saved = repo.settingsFlow.first()
        // TurboAbonnés is temporarily disabled (unstable) — always use PR Social
        val initialSite = TaskSite.PR_SOCIAL
        _state.update {
          it.copy(
            siteMode = SiteMode.PR_SOCIAL_ONLY,
            activeSite = initialSite,
            currentUrl = initialSite.tasksUrl,
            speedPercent = saved.speedPercent,
            fastRecognitionEnabled = saved.fastRecognitionEnabled,
            useCustomTimingsMs = saved.useCustomTimingsMs,
            customTimingsMs = saved.customTimingsMs,
            customization = saved.customization,
            humanJitterEnabled = saved.humanJitterEnabled,
            autoSwitchOnNoTasks = saved.autoSwitchOnNoTasks,
            skipComments = saved.skipComments,
            followOnlyMode = saved.followOnlyMode,
            directTurboVerify = saved.directTurboVerify,
            keepScreenOn = saved.keepScreenOn,
            cycleBreakEnabled = saved.cycleBreakEnabled,
            cycleMaxTasks = saved.cycleMaxTasks,
            cycleBreakMinutes = saved.cycleBreakMinutes,
            preVerifyDelaySec = saved.preVerifyDelaySec,
            reverifyDelaySec = saved.reverifyDelaySec,
            igTimeoutSec = saved.igTimeoutSec,
            strictStayOnIg = saved.strictStayOnIg,
            visualColorCheckEnabled = saved.visualColorCheckEnabled,
            dataSaverEnabled = saved.dataSaverEnabled,
            debugLoggingEnabled = saved.debugLoggingEnabled,
            useEmbeddedInstagram = saved.useEmbeddedInstagram,
            preferIgLite = saved.preferIgLite,
            maxTasksPerHour = saved.maxTasksPerHour,
            showOverlayWhenIdle = saved.showOverlayWhenIdle,
            hideOverlayInsideApp = saved.hideOverlayInsideApp,
            followsDone = saved.followsDone,
            likesDone = saved.likesDone,
            alreadyDoneSkipped = saved.alreadyDoneSkipped,
            nonIgBlockedCount = saved.nonIgBlockedCount,
            errorsCount = saved.errorsCount,
            lastDonationPopupAtMs = saved.lastDonationPopupAtMs,
            liveBalanceUsd = saved.liveBalanceUsd,
            verifiedRewardsUsd = saved.verifiedRewardsUsd,
          )
        }
        lastPersistedBalanceUsd = saved.liveBalanceUsd
        lastLoggedBalanceUsd = saved.liveBalanceUsd
        val nextOpens = saved.appOpenCount + 1
        repo.incrementAppOpenCount(nextOpens)
        val now = System.currentTimeMillis()
        if (nextOpens >= 2 && (now - saved.lastDonationPopupAtMs) > DONATION_POPUP_INTERVAL_MS) {
          _state.update { it.copy(shouldShowDonationPopup = true, lastDonationPopupAtMs = now) }
          repo.saveLastDonationPopupAt(now)
        }
      }.onFailure { err ->
        CrashLogStore.recordThrowable("INIT_SETTINGS", err)
      }
      log(
        LogLevel.INFO,
        "PR-Turbo initialisé (${AutomationConfig.appDisplayTitle()}) — Mode 100 % navigateur",
        details = AutomationConfig.androidCompatibilitySummary(),
        category = LogCategory.SYSTEM,
      )
      syncKeepAlive()
    }
  }

  fun setAppInForeground(inForeground: Boolean) {
    _state.update { it.copy(isAppInForeground = inForeground) }
  }

  fun setInPipMode(inPip: Boolean) {
    _state.update { it.copy(isInPipMode = inPip) }
  }

  fun setBrowserPane(pane: BrowserPane) {
    _state.update { it.copy(browserPane = pane) }
  }

  fun refreshEnvironmentFlags(context: Context? = appContext) {
    val ctx = context ?: return
    val a11yEnabled = AutomationConfig.isAccessibilityServiceEnabledInSettings(
      ctx,
      TaskPilotAccessibilityService::class.java,
    )
    val overlayGranted =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) Settings.canDrawOverlays(ctx) else true
    val notifGranted = NotificationManagerCompat.from(ctx).areNotificationsEnabled()
    val batteryIgnored =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        (ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager)
          ?.isIgnoringBatteryOptimizations(ctx.packageName) == true
      } else {
        true
      }
    val igLite = AutomationConfig.isPackageInstalled(ctx, InstagramLiteEngine.IG_LITE_PACKAGE)
    val igFull = AutomationConfig.isPackageInstalled(ctx, InstagramLiteEngine.IG_ANDROID_PACKAGE)

    _state.update {
      it.copy(
        isAccessibilityEnabled = a11yEnabled,
        isOverlayPermissionGranted = overlayGranted,
        isNotificationPermissionGranted = notifGranted,
        isBatteryOptimizationIgnored = batteryIgnored,
        isIgLiteInstalled = igLite,
        isIgAndroidInstalled = igFull,
      )
    }
    syncKeepAlive()
  }

  fun setServiceConnected(connected: Boolean) {
    _state.update {
      it.copy(
        isServiceConnected = connected,
        isAccessibilityEnabled = connected || it.isAccessibilityEnabled,
      )
    }
    log(
      if (connected) LogLevel.SUCCESS else LogLevel.WARNING,
      if (connected) "Pont Accessibilité connecté (optionnel)" else "Pont Accessibilité déconnecté",
      category = LogCategory.IG_LITE,
    )
    syncKeepAlive()
  }

  fun setKeepAliveServiceActive(active: Boolean) {
    _state.update { it.copy(isKeepAliveServiceActive = active) }
  }

  fun startAutomation() {
    if (!LicenseManager.state.value.canRunBot) {
      val msg = if (!LicenseManager.state.value.isEnabled) {
        "Bot désactivé à distance par l'administrateur"
      } else {
        "Active ton bot avec un code valide"
      }
      log(LogLevel.WARNING, msg, category = LogCategory.SYSTEM)
      _state.update { it.copy(hudTelemetry = msg) }
      return
    }
    val s = _state.value
    if (!s.useEmbeddedInstagram) {
      if (!s.isAccessibilityEnabled) {
        log(
          LogLevel.WARNING,
          "Active l'Accessibilité pour le mode IG Lite externe, ou passe en mode 100 % navigateur.",
          category = LogCategory.SYSTEM,
        )
        _state.update { it.copy(hudTelemetry = "Active l'accessibilité ou le mode navigateur") }
        return
      }
      if (!s.hasAnyInstagramApp) {
        log(LogLevel.ERROR, "Instagram Lite ni Instagram n'est installé.", category = LogCategory.IG_LITE)
        _state.update { it.copy(hudTelemetry = "Installe IG Lite ou utilise le navigateur") }
        return
      }
    }

    noTaskIdleTicks = 0
    verifyAttemptsForCurrentTask = 0
    modalWaitingTicks = 0
    verifyWaitingTicks = 0
    verifyConfirmWaitTicks = 0
    cancelWaitingTicks = 0
    shouldCancelCurrentModal = false
    allowVerifyForCurrentTask = false
    isRecoveringInProgressTask = false
    isInspectingMyTasksStats = false
    inProgressConflictCount = 0
    lastInProgressConflictAtMs = 0L
    myTasksRecoveryJob?.cancel()
    myTasksRecoveryJob = null
    waitingForVerifyOutcome = false
    allowClickReverifyNow = false
    reverifyAttempts = 0
    lastReverifyAllowedAtMs = 0L
    reverifyCooldownJob?.cancel()
    reverifyCooldownJob = null
    preVerifyDelayJob?.cancel()
    preVerifyDelayJob = null
    preVerifyBlockedUntilMs = 0L
    igWebClickedForCurrentTask = false
    igClickedAtMs = 0L
    igAlreadyDoneConfirmCount = 0
    igAlreadyDoneFirstSeenAtMs = 0L
    igWebVerifyChecks = 0
    igStillBlueChecks = 0
    igFollowAttempts = 0
    igHadAttemptForCurrentTask = false
    igConfirmedDoneForCurrentTask = false
    igRecoveryReloadCount = 0

    _state.update {
      it.copy(
        isRunning = true,
        isPaused = false,
        isHudClosedByUser = false,
        activeAlert = PageAlertType.NONE,
        alertDetail = null,
        phase = AutomationPhase.SCANNING_BROWSER,
        browserPane = if (it.browserPane == BrowserPane.SPLIT) BrowserPane.SPLIT else BrowserPane.TASKS,
        hudTelemetry = "Analyse rapide sur ${it.activeSite.label}…",
      )
    }
    log(
      LogLevel.SUCCESS,
      "Bot démarré sur ${s.activeSite.label} (${s.speedPercent}% • ${s.timings.modeLabel})",
      details = "Exécution : ${s.activeInstagramPackageLabel}",
      category = LogCategory.SYSTEM,
    )
    if (s.siteMode != SiteMode.PR_SOCIAL_ONLY && BrowserTaskEngine.isTurboWrongFilterUrl(s.currentUrl)) {
      _browserCommands.tryEmit(BrowserCommand.LoadUrl(TaskSite.TURBO_ABONNES.tasksUrl))
    }
    igLinkClickPendingHandle = ""
    igLinkClickFallbackTicks = 0
    reverifyCheckPendingOnIg = false
    reverifyCheckTimeoutJob?.cancel()
    reverifyCheckTimeoutJob = null
    syncKeepAlive()
    startDomLoop()
    startLicenseHeartbeatLoop()
  }

  fun togglePause() {
    val s = _state.value
    if (!s.isRunning) {
      startAutomation()
      return
    }
    val nextPaused = !s.isPaused
    _state.update {
      it.copy(
        isPaused = nextPaused,
        phase = if (nextPaused) AutomationPhase.PAUSED else AutomationPhase.SCANNING_BROWSER,
        activeAlert = if (!nextPaused) PageAlertType.NONE else it.activeAlert,
        alertDetail = if (!nextPaused) null else it.alertDetail,
        hudTelemetry = if (nextPaused) "En pause — appuie sur Play pour reprendre" else "Reprise sur ${it.activeSite.label}…",
      )
    }
    log(
      LogLevel.INFO,
      if (nextPaused) "Automatisation mise en pause" else "Automatisation reprise",
      category = LogCategory.SYSTEM,
    )
    if (nextPaused) {
      domLoopJob?.cancel()
      igWebLoopJob?.cancel()
      pendingTimeoutJob?.cancel()
      pendingTimeoutJob = null
      reverifyCooldownJob?.cancel()
      reverifyCooldownJob = null
      preVerifyDelayJob?.cancel()
      preVerifyDelayJob = null
      preVerifyBlockedUntilMs = 0L
      _browserCommands.tryEmit(BrowserCommand.FlushCookies)
    } else {
      startDomLoop()
      val activePending = _state.value.pendingTask
      if (activePending != null && activePending.useInBrowser) {
        startInBrowserInstagramLoop(activePending)
        schedulePendingTimeout(activePending)
      }
    }
    syncKeepAlive()
  }

  fun resumeAfterUserAlert() {
    val s = _state.value
    _state.update {
      it.copy(
        activeAlert = PageAlertType.NONE,
        alertDetail = null,
        isPaused = false,
        phase = when {
          !it.isRunning -> AutomationPhase.IDLE
          it.pendingTask?.useInBrowser == true -> AutomationPhase.ACTING_IN_IG_WEB
          else -> AutomationPhase.SCANNING_BROWSER
        },
        hudTelemetry = "Reprise après intervention utilisateur",
      )
    }
    log(LogLevel.INFO, "Alerte validée — reprise du navigateur", category = LogCategory.ANTI_BOT)
    if (s.isRunning) {
      startDomLoop()
      s.pendingTask?.takeIf { it.useInBrowser }?.let {
        startInBrowserInstagramLoop(it)
        schedulePendingTimeout(it)
      }
    }
  }

  fun stopAutomation(reason: String = "Arrêt demandé") {
    domLoopJob?.cancel()
    igWebLoopJob?.cancel()
    cooldownJob?.cancel()
    pendingTimeoutJob?.cancel()
    reverifyCooldownJob?.cancel()
    preVerifyDelayJob?.cancel()
    reverifyCheckTimeoutJob?.cancel()
    licenseHeartbeatJob?.cancel()
    domLoopJob = null
    igWebLoopJob = null
    cooldownJob = null
    pendingTimeoutJob = null
    reverifyCooldownJob = null
    preVerifyDelayJob = null
    reverifyCheckTimeoutJob = null
    licenseHeartbeatJob = null
    preVerifyBlockedUntilMs = 0L
    igLinkClickPendingHandle = ""
    igLinkClickFallbackTicks = 0
    reverifyCheckPendingOnIg = false
    noTaskIdleTicks = 0
    verifyAttemptsForCurrentTask = 0
    modalWaitingTicks = 0
    verifyWaitingTicks = 0
    verifyConfirmWaitTicks = 0
    cancelWaitingTicks = 0
    shouldCancelCurrentModal = false
    allowVerifyForCurrentTask = false
    isRecoveringInProgressTask = false
    isInspectingMyTasksStats = false
    inProgressConflictCount = 0
    lastInProgressConflictAtMs = 0L
    myTasksRecoveryJob?.cancel()
    myTasksRecoveryJob = null
    waitingForVerifyOutcome = false
    allowClickReverifyNow = false
    reverifyAttempts = 0
    lastReverifyAllowedAtMs = 0L
    igWebClickedForCurrentTask = false
    igClickedAtMs = 0L
    igAlreadyDoneConfirmCount = 0
    igAlreadyDoneFirstSeenAtMs = 0L
    igWebVerifyChecks = 0
    igStillBlueChecks = 0
    igFollowAttempts = 0
    igHadAttemptForCurrentTask = false
    igConfirmedDoneForCurrentTask = false
    igRecoveryReloadCount = 0

    _state.update {
      it.copy(
        isRunning = false,
        isPaused = false,
        pendingTask = null,
        phase = AutomationPhase.IDLE,
        cooldownRemainingSec = 0,
        hudTelemetry = reason,
      )
    }
    _browserCommands.tryEmit(BrowserCommand.FlushCookies)
    log(LogLevel.INFO, "PR-Turbo arrêté : $reason", category = LogCategory.SYSTEM)
    syncKeepAlive()
  }

  fun setHudClosedByUser(closed: Boolean) {
    _state.update { it.copy(isHudClosedByUser = closed) }
    syncKeepAlive()
  }

  fun switchActiveSite(site: TaskSite, forceLoad: Boolean = true) {
    val safeSite = TaskSite.PR_SOCIAL
    noTaskIdleTicks = 0
    if (site == TaskSite.TURBO_ABONNES) {
      log(LogLevel.INFO, "TurboAbonnés est temporairement désactivé (instable) — maintien sur PR Social", category = LogCategory.SYSTEM)
    }
    _state.update {
      it.copy(
        activeSite = safeSite,
        siteMode = SiteMode.PR_SOCIAL_ONLY,
        currentUrl = safeSite.tasksUrl,
        browserPane = if (it.browserPane == BrowserPane.SPLIT) BrowserPane.SPLIT else BrowserPane.TASKS,
        activeAlert = PageAlertType.NONE,
        alertDetail = null,
        hudTelemetry = "Ouverture ${safeSite.label}…",
      )
    }
    log(LogLevel.INFO, "Bascule vers ${safeSite.label}", details = safeSite.tasksUrl, category = LogCategory.WEB)
    if (forceLoad) _browserCommands.tryEmit(BrowserCommand.LoadUrl(safeSite.tasksUrl))
  }

  fun setSiteMode(mode: SiteMode) {
    val targetSite = TaskSite.PR_SOCIAL
    _state.update { it.copy(siteMode = SiteMode.PR_SOCIAL_ONLY, activeSite = targetSite) }
    persistPreferences()
    log(
      LogLevel.INFO,
      if (mode != SiteMode.PR_SOCIAL_ONLY) "TurboAbonnés désactivé — PR Social actif" else "Mode site : PR Social",
      category = LogCategory.SYSTEM,
    )
    _browserCommands.tryEmit(BrowserCommand.LoadUrl(targetSite.tasksUrl))
  }

  fun setSpeedPercent(percent: Int) {
    val clamped = percent.coerceIn(PrTurboSpeedEngine.MIN_SPEED_PERCENT, PrTurboSpeedEngine.MAX_SPEED_PERCENT)
    _state.update { it.copy(speedPercent = clamped, useCustomTimingsMs = false) }
    persistPreferences()
    val t = _state.value.timings
    log(LogLevel.INFO, "Vitesse réglée : ${t.speedPercent}% (${t.modeLabel})", category = LogCategory.SPEED)
  }

  fun setFastRecognitionEnabled(enabled: Boolean) {
    _state.update { it.copy(fastRecognitionEnabled = enabled) }
    persistPreferences()
    log(
      LogLevel.INFO,
      if (enabled) "Reconnaissance rapide Turbo activée" else "Reconnaissance standard activée",
      category = LogCategory.SPEED,
    )
  }

  fun setUseCustomTimingsMs(enabled: Boolean) {
    _state.update { current ->
      val synced = if (enabled && !current.useCustomTimingsMs) {
        current.timings.toCustomTimings(
          preVerifyDelayMs = current.preVerifyDelaySec * 1_000L,
          reverifyDelayMs = current.reverifyDelaySec * 1_000L,
          cycleBreakDurationMs = current.cycleBreakMinutes * 60_000L,
          hourlyCapCooldownMs = current.customTimingsMs.hourlyCapCooldownMs.coerceAtLeast(0L),
          followStickyDwellMs = current.customTimingsMs.followStickyDwellMs.coerceAtLeast(0L),
          followConfirmGapMs = current.customTimingsMs.followConfirmGapMs.coerceAtLeast(0L),
        )
      } else {
        current.customTimingsMs
      }
      current.copy(useCustomTimingsMs = enabled, customTimingsMs = synced)
    }
    persistPreferences()
    log(
      LogLevel.INFO,
      if (enabled) "Mode délais manuels exacts (0 ms → +∞) activé" else "Retour au curseur de vitesse automatique",
      category = LogCategory.SPEED,
    )
  }

  fun updateCustomTimingsMs(updated: CustomTimingsMs) {
    val safe = updated.copy(
      domScanIntervalMs = updated.domScanIntervalMs.coerceAtLeast(0L),
      domClickDelayMs = updated.domClickDelayMs.coerceAtLeast(0L),
      igLoadWaitMs = updated.igLoadWaitMs.coerceAtLeast(0L),
      igPollIntervalMs = updated.igPollIntervalMs.coerceAtLeast(0L),
      igVerifyDelayMs = updated.igVerifyDelayMs.coerceAtLeast(0L),
      igTimeoutMs = updated.igTimeoutMs.coerceAtLeast(0L),
      returnToBrowserDelayMs = updated.returnToBrowserDelayMs.coerceAtLeast(0L),
      preVerifyDelayMs = updated.preVerifyDelayMs.coerceAtLeast(0L),
      reverifyDelayMs = updated.reverifyDelayMs.coerceAtLeast(0L),
      cycleBreakDurationMs = updated.cycleBreakDurationMs.coerceAtLeast(0L),
      hourlyCapCooldownMs = updated.hourlyCapCooldownMs.coerceAtLeast(0L),
      followStickyDwellMs = updated.followStickyDwellMs.coerceAtLeast(0L),
      followConfirmGapMs = updated.followConfirmGapMs.coerceAtLeast(0L),
    )
    _state.update { it.copy(customTimingsMs = safe) }
    persistPreferences()
  }

  fun updateCustomization(updated: com.example.ui.theme.CustomizationSettings) {
    val safe = updated.copy(
      fontScale = updated.fontScale.coerceIn(0.85f, 1.25f),
      avatarEmoji = updated.avatarEmoji.ifBlank { "⚡" },
      bio = updated.bio.take(160),
    )
    _state.update { it.copy(customization = safe) }
    persistPreferences()
  }

  fun setHumanJitterEnabled(enabled: Boolean) {
    _state.update { it.copy(humanJitterEnabled = enabled) }
    persistPreferences()
  }

  fun setAutoSwitchOnNoTasks(enabled: Boolean) {
    _state.update { it.copy(autoSwitchOnNoTasks = enabled) }
    persistPreferences()
  }

  fun setSkipComments(enabled: Boolean) {
    _state.update { it.copy(skipComments = enabled) }
    persistPreferences()
  }

  fun setFollowOnlyMode(enabled: Boolean) {
    _state.update { it.copy(followOnlyMode = enabled) }
    persistPreferences()
    log(
      LogLevel.INFO,
      if (enabled) "Mode tâches : Abonnements Instagram seulement" else "Mode tâches : Abonnements + Likes",
      category = LogCategory.SYSTEM,
    )
  }

  fun setDirectTurboVerify(enabled: Boolean) {
    _state.update { it.copy(directTurboVerify = enabled) }
    persistPreferences()
    log(
      LogLevel.INFO,
      if (enabled) "Vérification directe B1 activée (TurboAbonnés)" else "Vérification prudente activée",
      category = LogCategory.SPEED,
    )
  }

  fun setKeepScreenOn(enabled: Boolean) {
    _state.update { it.copy(keepScreenOn = enabled) }
    persistPreferences()
  }

  fun setCycleBreakEnabled(enabled: Boolean) {
    _state.update { it.copy(cycleBreakEnabled = enabled) }
    persistPreferences()
  }

  fun setCycleMaxTasks(maxTasks: Int) {
    val clamped = maxTasks.coerceIn(PrTurboSpeedEngine.MIN_CYCLE_MAX_TASKS, PrTurboSpeedEngine.MAX_CYCLE_MAX_TASKS)
    _state.update { it.copy(cycleMaxTasks = clamped) }
    persistPreferences()
  }

  fun setCycleBreakMinutes(minutes: Int) {
    val clamped = minutes.coerceIn(PrTurboSpeedEngine.MIN_CYCLE_BREAK_MINUTES, PrTurboSpeedEngine.MAX_CYCLE_BREAK_MINUTES)
    _state.update { it.copy(cycleBreakMinutes = clamped) }
    persistPreferences()
  }

  fun setPreVerifyDelaySec(seconds: Int) {
    val clamped = seconds.coerceIn(PrTurboSpeedEngine.MIN_PRE_VERIFY_DELAY_SEC, PrTurboSpeedEngine.MAX_PRE_VERIFY_DELAY_SEC)
    _state.update { it.copy(preVerifyDelaySec = clamped) }
    persistPreferences()
  }

  fun setReverifyDelaySec(seconds: Int) {
    val clamped = seconds.coerceIn(PrTurboSpeedEngine.MIN_REVERIFY_DELAY_SEC, PrTurboSpeedEngine.MAX_REVERIFY_DELAY_SEC)
    _state.update { it.copy(reverifyDelaySec = clamped) }
    persistPreferences()
  }

  fun setIgTimeoutSec(seconds: Int) {
    val clamped = seconds.coerceIn(PrTurboSpeedEngine.MIN_IG_TIMEOUT_SEC, PrTurboSpeedEngine.MAX_IG_TIMEOUT_SEC)
    _state.update { it.copy(igTimeoutSec = clamped) }
    persistPreferences()
  }

  fun setStrictStayOnIg(enabled: Boolean) {
    _state.update { it.copy(strictStayOnIg = enabled) }
    persistPreferences()
  }

  fun setVisualColorCheckEnabled(enabled: Boolean) {
    _state.update { it.copy(visualColorCheckEnabled = enabled) }
    persistPreferences()
  }

  fun setDataSaverEnabled(enabled: Boolean) {
    _state.update { it.copy(dataSaverEnabled = enabled) }
    persistPreferences()
    log(
      LogLevel.INFO,
      if (enabled) "Éco Data activée (photos/vidéos Instagram bloquées)" else "Éco Data désactivée (médias complets)",
      category = LogCategory.WEB,
    )
  }

  fun setDebugLoggingEnabled(enabled: Boolean) {
    _state.update { it.copy(debugLoggingEnabled = enabled) }
    persistPreferences()
    log(
      LogLevel.INFO,
      if (enabled) "Mode Debug détaillé activé" else "Mode Debug détaillé désactivé",
      category = if (enabled) LogCategory.DEBUG else LogCategory.SYSTEM,
    )
  }

  fun updateIgHostDebugStatus(status: String) {
    val clean = BrowserTaskEngine.normalizeCompactText(status, 120)
    if (clean.isBlank()) return
    val prev = _state.value.igHostDebugStatus
    if (prev != clean) {
      _state.update { it.copy(igHostDebugStatus = clean) }
      debugLog("Hôte IG : $clean", throttledKey = "ig_host_$clean", minIntervalMs = 2_500L)
    }
  }

  fun debugLog(
    message: String,
    details: String? = null,
    throttledKey: String? = null,
    minIntervalMs: Long = 1_500L,
  ) {
    if (!_state.value.debugLoggingEnabled) return
    if (throttledKey != null) {
      val now = System.currentTimeMillis()
      val allowed = synchronized(debugThrottleTimestamps) {
        val last = debugThrottleTimestamps[throttledKey] ?: 0L
        if (now - last < minIntervalMs) {
          false
        } else {
          debugThrottleTimestamps[throttledKey] = now
          if (debugThrottleTimestamps.size > 120) {
            debugThrottleTimestamps.keys.firstOrNull()?.let { debugThrottleTimestamps.remove(it) }
          }
          true
        }
      }
      if (!allowed) return
    }
    log(LogLevel.DEBUG, message, details = details, category = LogCategory.DEBUG)
  }

  fun recordDataRequestBlocked(sampleUrl: String? = null, isInstagram: Boolean = false) {
    val next = dataBlockedCounter.incrementAndGet()
    if (next <= 5 || next % 10 == 0) {
      _state.update { it.copy(dataRequestsBlockedCount = next) }
    }
    if (isInstagram && !sampleUrl.isNullOrBlank()) {
      if (!igBlockedSampleLoggedForTask && _state.value.pendingTask != null) {
        igBlockedSampleLoggedForTask = true
        debugLog("Éco Data IG bloqué (ex: #$next)", details = sampleUrl.take(120))
      } else if (next % 100 == 0) {
        debugLog("Éco Data IG bloqué (#$next)", details = sampleUrl.take(120), throttledKey = "ds_ig", minIntervalMs = 20_000L)
      }
    }
  }

  fun skipCycleBreak() {
    cooldownJob?.cancel()
    cooldownJob = null
    _state.update {
      it.copy(
        cooldownRemainingSec = 0,
        tasksInCurrentCycle = 0,
        phase = if (it.isRunning && !it.isPaused) AutomationPhase.SCANNING_BROWSER else it.phase,
        hudTelemetry = "Pause passée — reprise immédiate",
      )
    }
    log(LogLevel.INFO, "Pause de cycle passée manuellement — compteur cycle remis à 0", category = LogCategory.SYSTEM)
    if (_state.value.isRunning && !_state.value.isPaused) {
      startDomLoop()
    }
  }

  fun setUseEmbeddedInstagram(enabled: Boolean) {
    _state.update { it.copy(useEmbeddedInstagram = enabled) }
    persistPreferences()
    log(
      LogLevel.INFO,
      if (enabled) "Instagram 100 % navigateur activé (recommandé)" else "Mode Instagram Lite externe activé",
      category = LogCategory.WEB,
    )
  }

  fun setPreferIgLite(enabled: Boolean) {
    _state.update { it.copy(preferIgLite = enabled) }
    persistPreferences()
  }

  fun setMaxTasksPerHour(cap: Int) {
    val clamped = cap.coerceIn(PrTurboSpeedEngine.MIN_HOURLY_CAP, PrTurboSpeedEngine.MAX_HOURLY_CAP)
    _state.update { it.copy(maxTasksPerHour = clamped) }
    persistPreferences()
  }

  fun setShowOverlayWhenIdle(enabled: Boolean) {
    _state.update {
      it.copy(
        showOverlayWhenIdle = enabled,
        isHudClosedByUser = if (enabled) false else it.isHudClosedByUser,
      )
    }
    persistPreferences()
    syncKeepAlive()
  }

  fun setHideOverlayInsideApp(enabled: Boolean) {
    _state.update { it.copy(hideOverlayInsideApp = enabled) }
    persistPreferences()
  }

  fun sendBrowserCommand(cmd: BrowserCommand) {
    _browserCommands.tryEmit(cmd)
  }

  fun onBrowserPageStarted(url: String) {
    val inferredSite = when {
      url.contains("turboabonnes.com", ignoreCase = true) -> TaskSite.TURBO_ABONNES
      url.contains("pr.social", ignoreCase = true) -> TaskSite.PR_SOCIAL
      else -> _state.value.activeSite
    }
    _state.update { it.copy(currentUrl = url, activeSite = inferredSite, isPageLoading = true) }
    CrashLogStore.addBreadcrumb("WEB_START", url)
  }

  fun onBrowserProgressChanged(progress: Int) {
    _state.update { it.copy(pageProgress = progress.coerceIn(0, 100)) }
  }

  fun onBrowserPageFinished(url: String, title: String) {
    _state.update {
      it.copy(currentUrl = url, currentPageTitle = title, isPageLoading = false, pageProgress = 100)
    }
    CrashLogStore.addBreadcrumb("WEB_DONE", "$title ($url)")

    if (BrowserTaskEngine.isTurboWrongFilterUrl(url)) {
      log(LogLevel.INFO, "Filtre Instagram appliqué sur TurboAbonnés", category = LogCategory.WEB)
      _browserCommands.tryEmit(BrowserCommand.LoadUrl(TaskSite.TURBO_ABONNES.tasksUrl))
      return
    }

    val alert = BrowserTaskEngine.detectPageAlert(url, title, "")
    if (alert == PageAlertType.LOGIN_REQUIRED || alert == PageAlertType.GOOGLE_OAUTH) {
      triggerUserAlert(alert, "Connecte-toi manuellement puis appuie sur Reprendre.")
    } else if (isInspectingMyTasksStats && url.contains("/my-tasks", ignoreCase = true)) {
      val scrapeJs = """
        (function() {
          try {
            if (!window.PrTurboBridge) return;
            var text = (document.body ? (document.body.innerText || document.body.textContent || '') : '').replace(/\u00a0/g, ' ');
            window.PrTurboBridge.onDomEvent(JSON.stringify({
              event: 'my_tasks_stats_snapshot',
              url: location.href || '',
              text: text.slice(0, 6000)
            }));
          } catch (e) {}
        })();
      """.trimIndent()
      _browserCommands.tryEmit(BrowserCommand.InjectRawPrJs(scrapeJs))
    } else if (isRecoveringInProgressTask && _state.value.isRunning && !_state.value.isPaused && url.contains("/my-tasks", ignoreCase = true)) {
      emitImmediateDomScan()
    } else if (_state.value.isRunning && !_state.value.isPaused && _state.value.pendingTask == null) {
      emitImmediateDomScan()
    }
  }

  fun onIgPageStarted(url: String) {
    igPageStartedSeenForTask = true
    igPageStartedAtMsForTask = System.currentTimeMillis()
    igLastProgressLogged = -1
    _state.update { it.copy(igCurrentUrl = url, isIgPageLoading = true) }
    CrashLogStore.addBreadcrumb("IG_START", url)
    debugLog("IG Started", details = url, throttledKey = "ig_start_$url", minIntervalMs = 1_200L)
  }

  fun onIgProgressChanged(progress: Int) {
    val clamped = progress.coerceIn(0, 100)
    _state.update { it.copy(igPageProgress = clamped) }
    val tier = when {
      clamped >= 100 -> 100
      clamped >= 75 -> 75
      clamped >= 50 -> 50
      clamped >= 25 -> 25
      clamped >= 10 -> 10
      else -> -1
    }
    if (tier > igLastProgressLogged) {
      igLastProgressLogged = tier
      debugLog(
        "IG Progress: $clamped%",
        details = _state.value.igCurrentUrl,
        throttledKey = "ig_prog_$tier",
        minIntervalMs = 800L,
      )
    }
  }

  fun onIgPageFinished(url: String, title: String) {
    _state.update {
      it.copy(igCurrentUrl = url, igPageTitle = title, isIgPageLoading = false, igPageProgress = 100)
    }
    CrashLogStore.addBreadcrumb("IG_DONE", url)
    debugLog("IG Finished (100%)", details = "title='${title.take(60)}' | $url")
    val task = _state.value.pendingTask
    if (task != null && task.useInBrowser && _state.value.isRunning && !_state.value.isPaused) {
      emitImmediateInstagramScan(task.actionType, verifyOnly = igWebClickedForCurrentTask)
    }
  }

  fun onIgPageError(description: String, url: String) {
    _state.update { it.copy(isIgPageLoading = false) }
    logDomThrottled(LogLevel.WARNING, "Erreur réseau IG : $description", details = url, category = LogCategory.WEB)
    debugLog("IG Error: $description", details = url)
  }

  fun onIgHttpError(statusCode: Int, url: String, isMainFrame: Boolean) {
    if (isMainFrame) {
      logDomThrottled(LogLevel.WARNING, "HTTP IG $statusCode", details = url, category = LogCategory.WEB)
      debugLog("IG HTTP $statusCode (main)", details = url)
    } else {
      debugLog("IG HTTP $statusCode (sub)", details = url, throttledKey = "ig_http_$statusCode", minIntervalMs = 2_500L)
    }
  }

  fun onBrowserError(description: String, url: String) {
    _state.update { it.copy(isPageLoading = false) }
    incrementError("WebView: $description", details = url, category = LogCategory.WEB)
  }

  fun onBrowserSslError(url: String) {
    incrementError("Certificat SSL invalide bloqué (sécurité)", details = url, category = LogCategory.WEB)
  }

  fun onWebViewRendererCrashed(didCrash: Boolean, priority: Int): Boolean {
    val now = System.currentTimeMillis()
    while (rendererReclaimTimestamps.isNotEmpty() && now - rendererReclaimTimestamps.first() > 60_000L) {
      rendererReclaimTimestamps.removeFirst()
    }
    val recentCount = rendererReclaimTimestamps.size
    rendererReclaimTimestamps.addLast(now)

    if (didCrash) {
      val msg = "Crash renderer WebView (priority=$priority) — récupération auto"
      CrashLogStore.recordCrash(
        source = "WEBVIEW_RENDERER",
        threadName = Thread.currentThread().name,
        exceptionClass = "WebViewRendererCrash",
        message = msg,
        stackTrace = "URL: ${_state.value.currentUrl}\nPhase: ${_state.value.phase.label}\nSite: ${_state.value.activeSite.label}",
      )
      _state.update {
        it.copy(
          webViewRecoveriesCount = it.webViewRecoveriesCount + 1,
          errorsCount = it.errorsCount + 1,
          hudTelemetry = "Récupération auto du navigateur…",
        )
      }
      refreshCrashReportsInternal()
      log(LogLevel.CRASH, msg, category = LogCategory.CRASH)
      persistStats()
    } else {
      _state.update {
        it.copy(
          webViewRecoveriesCount = it.webViewRecoveriesCount + 1,
          hudTelemetry = "Navigateur rechargé après mise en veille Android",
        )
      }
      if (recentCount == 0 || (recentCount % 3 == 0)) {
        log(LogLevel.WARNING, "Mémoire navigateur libérée par Android — reprise propre", category = LogCategory.WEB)
      }
    }
    return recentCount < 3
  }

  fun onJsError(message: String, url: String) {
    log(LogLevel.WARNING, "Erreur JS : ${BrowserTaskEngine.normalizeCompactText(message, 140)}", details = url, category = LogCategory.DOM)
  }

  fun onInstantInstagramUrlFromJs(rawUrl: String, label: String) {
    val s = _state.value
    if (!s.isRunning || s.isPaused) return
    if (s.phase == AutomationPhase.VERIFYING_TASK || s.phase == AutomationPhase.NEXT_TASK || shouldCancelCurrentModal) return
    val resolved = BrowserTaskEngine.resolveInstagramDeepLink(rawUrl) ?: return
    if (!BrowserTaskEngine.isInstagramUrl(resolved)) return
    if (isTargetRecentlySkipped(resolved, "")) return
    val action = BrowserTaskEngine.inferActionFromUrlAndText(resolved, label)
    if (s.followOnlyMode && action == IgActionType.LIKE) {
      logDomThrottled(LogLevel.INFO, "Lien Like ignoré (mode Abonnements seuls)", category = LogCategory.ANTI_BOT)
      return
    }
    launchInstagramTask(resolved, action, label = label.ifBlank { "Lien IG" }, handle = extractHandleFromIgUrl(resolved))
  }

  fun onExternalUrlIntercepted(rawUrl: String): Boolean {
    val s = _state.value
    if (BrowserTaskEngine.isAllowedBrowserHost(rawUrl)) return false

    if (BrowserTaskEngine.isInstagramUrl(rawUrl)) {
      val resolved = BrowserTaskEngine.resolveInstagramDeepLink(rawUrl) ?: rawUrl
      val action = BrowserTaskEngine.inferActionFromUrlAndText(resolved, s.currentPageTitle)
      launchInstagramTask(resolved, action, label = "Lien externe IG", handle = "")
      return true
    }

    if (BrowserTaskEngine.isKnownNonInstagramExternalUrl(rawUrl)) {
      _state.update { it.copy(nonIgBlockedCount = it.nonIgBlockedCount + 1) }
      persistStats()
      log(LogLevel.WARNING, "Lien externe non-Instagram bloqué", details = rawUrl, category = LogCategory.ANTI_BOT)
      return true
    }

    log(LogLevel.WARNING, "Lien externe inconnu bloqué : ${rawUrl.take(90)}", category = LogCategory.WEB)
    return true
  }

  fun onInstagramDomEventJson(json: String) {
    runCatching {
      val obj = JSONObject(json)
      val event = obj.optString("event", "")
      val label = BrowserTaskEngine.normalizeCompactText(obj.optString("label", ""), 48)
      val reason = BrowserTaskEngine.normalizeCompactText(obj.optString("reason", ""), 120)

      // Handle one-shot pre-Revérifier Instagram verification check BEFORE requiring pendingTask
      if (reverifyCheckPendingOnIg) {
        when (event) {
          "ig_already_done" -> {
            reverifyCheckPendingOnIg = false
            reverifyCheckTimeoutJob?.cancel()
            reverifyCheckTimeoutJob = null
            log(LogLevel.SUCCESS, "Vérification IG avant Revérifier : déjà suivi ✓", category = LogCategory.ANTI_BOT)
            scheduleReverifyCountdown(detectedSec = _state.value.reverifyDelaySec, handle = _state.value.pendingTask?.handle.orEmpty())
            return@runCatching
          }
          "ig_still_not_followed", "ig_clicked" -> {
            reverifyCheckPendingOnIg = false
            reverifyCheckTimeoutJob?.cancel()
            reverifyCheckTimeoutJob = null
            val targetUrl = lastTaskIgUrl
            if (targetUrl.isNotBlank() && BrowserTaskEngine.isInstagramUrl(targetUrl)) {
              log(LogLevel.WARNING, "Vérification IG avant Revérifier : pas encore suivi — retour sur IG", details = targetUrl, category = LogCategory.ANTI_BOT)
              launchInstagramTask(targetUrl, IgActionType.FOLLOW, label = "Re-vérif IG", handle = extractHandleFromIgUrl(targetUrl))
            }
            return@runCatching
          }
          "ig_scrolling_for_heart", "ig_loading" -> return@runCatching
        }
      }

      val task = _state.value.pendingTask ?: return
      if (!task.useInBrowser) return

      val eventUrl = obj.optString("url", "")
      // STALE-PAGE GUARD: Only block early blind reads when page hasn't reached 45% / 1.5s AND URL hasn't matched target;
      // never deadlock permanently if a background tracker prevents WebView.onPageFinished()!
      if (event in setOf("ig_already_done", "ig_clicked", "ig_still_not_followed")) {
        val elapsedMs = System.currentTimeMillis() - task.startedAtMs
        val normEventUrl = normalizeUrlKey(eventUrl)
        val normTaskUrl = normalizeUrlKey(task.url)
        val eventMatchesTarget = normEventUrl.isNotBlank() && normEventUrl == normTaskUrl
        if (_state.value.isIgPageLoading && _state.value.igPageProgress < 45 && elapsedMs < 1_500L && !eventMatchesTarget) {
          debugLog(
            "Événement $event ignoré (chargement ${_state.value.igPageProgress}% @${elapsedMs}ms)",
            details = eventUrl,
            throttledKey = "ig_early_$event",
            minIntervalMs = 1_200L,
          )
          return@runCatching
        }
        val lowerEventUrl = eventUrl.lowercase()
        val isWrongHostPage = eventUrl.isNotBlank() && (
          lowerEventUrl.trimEnd('/') == "https://www.instagram.com" ||
            lowerEventUrl.trimEnd('/') == "https://instagram.com" ||
            lowerEventUrl.contains("/explore/")
          )
        if (isWrongHostPage) {
          logDomThrottled(LogLevel.WARNING, "Événement IG ignoré (accueil Instagram affiché)", category = LogCategory.ANTI_BOT)
          return@runCatching
        }
        val normLastCompleted = normalizeUrlKey(lastCompletedIgUrl)
        if (normEventUrl.isNotBlank() && normLastCompleted.isNotBlank() &&
          normEventUrl == normLastCompleted && normTaskUrl != normLastCompleted
        ) {
          logDomThrottled(
            LogLevel.WARNING,
            "Événement IG ignoré : page précédente encore affichée",
            details = normEventUrl,
            category = LogCategory.ANTI_BOT,
          )
          return@runCatching
        }
        val expectedHandle = task.handle.removePrefix("@").trim().lowercase()
        if (task.actionType == IgActionType.FOLLOW && expectedHandle.isNotBlank() && eventUrl.isNotBlank()) {
          val actualHandle = extractHandleFromIgUrl(eventUrl).removePrefix("@").lowercase()
          if (actualHandle.isNotBlank() && actualHandle != expectedHandle) {
            logDomThrottled(
              LogLevel.WARNING,
              "Événement IG ignoré : page ≠ @$expectedHandle (actuel: $actualHandle)",
              category = LogCategory.ANTI_BOT,
            )
            return@runCatching
          }
          val headerHandle = obj.optString("headerHandle", "").removePrefix("@").trim().lowercase()
          if (headerHandle.isNotBlank() && headerHandle != expectedHandle) {
            logDomThrottled(
              LogLevel.WARNING,
              "Événement IG ignoré : profil affiché @$headerHandle ≠ @$expectedHandle",
              category = LogCategory.ANTI_BOT,
            )
            return@runCatching
          }
        }
      }

      when (event) {
        "ig_popup_dismissed" -> {
          logDomThrottled(LogLevel.INFO, "Popup Instagram fermée ($label)", category = LogCategory.WEB)
        }

        "ig_login_required" -> {
          igWebLoopJob?.cancel()
          pendingTimeoutJob?.cancel()
          _state.update {
            it.copy(
              isPaused = true,
              browserPane = if (it.browserPane == BrowserPane.SPLIT) BrowserPane.SPLIT else BrowserPane.INSTAGRAM,
              activeAlert = PageAlertType.LOGIN_REQUIRED,
              alertDetail = "Connecte-toi à ton compte Instagram dans l'onglet IG puis appuie sur OK.",
              phase = AutomationPhase.WAITING_FOR_USER,
              hudTelemetry = "Connexion Instagram requise",
            )
          }
          log(LogLevel.WARNING, "Connexion Instagram requise dans le navigateur", category = LogCategory.WEB)
        }

        "ig_action_blocked" -> {
          igWebLoopJob?.cancel()
          pendingTimeoutJob?.cancel()
          pendingTimeoutJob = null
          _state.update {
            it.copy(
              isPaused = true,
              browserPane = if (it.browserPane == BrowserPane.SPLIT) BrowserPane.SPLIT else BrowserPane.INSTAGRAM,
              activeAlert = PageAlertType.CAPTCHA,
              alertDetail = reason.ifBlank { "Instagram limite temporairement les actions — pause automatique de sécurité." },
              phase = AutomationPhase.WAITING_FOR_USER,
              hudTelemetry = "Action bloquée IG — pause sécurité",
            )
          }
          log(LogLevel.WARNING, "Pause auto sécurité : $reason", category = LogCategory.ANTI_BOT)
        }

        "ig_error" -> {
          if (task.handle.isNotBlank()) markHandleSkipped(task.handle, FAILED_HANDLE_TTL_MS)
          markHandleSkipped(normalizeUrlKey(task.url), FAILED_HANDLE_TTL_MS)
          completePendingTask(IgScreenOutcome.BLOCKED_OR_ERROR, reason.ifBlank { "Page IG indisponible" })
        }

        "ig_already_done" -> {
          val visualStateStr = obj.optString("visualState", "UNKNOWN")
          val rectObj = obj.optJSONObject("rect")
          val hasChevron = obj.optBoolean("hasChevron", false)
          val visualCssState = runCatching { VisualButtonState.valueOf(visualStateStr) }.getOrDefault(VisualButtonState.UNKNOWN)

          // Reject if CSS color itself still reports bright Instagram blue on a follow action
          if (task.actionType != IgActionType.LIKE && visualCssState == VisualButtonState.BLUE_FOLLOW) {
            igStillBlueChecks++
            igWebClickedForCurrentTask = false
            igAlreadyDoneConfirmCount = 0
            igAlreadyDoneFirstSeenAtMs = 0L
            log(LogLevel.WARNING, "Bouton encore BLEU (CSS) — maintien sur Instagram", details = reason, category = LogCategory.ANTI_BOT)
            _state.update { it.copy(hudTelemetry = "Bouton encore bleu → reste sur IG") }
            return@runCatching
          }

          val nowMs = System.currentTimeMillis()
          val stickyDwellMs = _state.value.effectiveFollowStickyDwellMs
          val confirmGapMs = _state.value.effectiveFollowConfirmGapMs
          if (igWebClickedForCurrentTask && stickyDwellMs > 0L && (nowMs - igClickedAtMs) < stickyDwellMs) {
            _state.update { it.copy(hudTelemetry = "Stabilisation du suivi (${nowMs - igClickedAtMs}ms)…") }
            return@runCatching
          }
          if (confirmGapMs > 0L) {
            if (igAlreadyDoneConfirmCount == 0) {
              igAlreadyDoneConfirmCount = 1
              igAlreadyDoneFirstSeenAtMs = nowMs
              _state.update {
                it.copy(
                  hudTelemetry = if (igWebClickedForCurrentTask || igHadAttemptForCurrentTask) {
                    "Vérification anti-rebond du suivi…"
                  } else {
                    "Compte déjà suivi — double vérification…"
                  },
                )
              }
              return@runCatching
            }
            if (nowMs - igAlreadyDoneFirstSeenAtMs < confirmGapMs) {
              return@runCatching
            }
          }
          igAlreadyDoneConfirmCount++

          val finalizeConfirmed: (String) -> Unit = { confirmDetail ->
            if (_state.value.pendingTask?.startedAtMs == task.startedAtMs && !igConfirmedDoneForCurrentTask) {
              igConfirmedDoneForCurrentTask = true
              igStillBlueChecks = 0
              igAlreadyDoneConfirmCount = 0
              igAlreadyDoneFirstSeenAtMs = 0L
              val didAct = igWebClickedForCurrentTask || igHadAttemptForCurrentTask || igFollowAttempts > 0
              val finalOutcome = if (didAct) IgScreenOutcome.READY_TO_ACT else IgScreenOutcome.ALREADY_DONE
              val chevronTag = if (hasChevron) " • ⌄" else ""
              completePendingTask(finalOutcome, "$confirmDetail$chevronTag")
            }
          }

          val probe = instagramPixelProbe
          val parsedRect = rectObj?.let {
            VisualRect(
              left = it.optDouble("left", 0.0).toFloat(),
              top = it.optDouble("top", 0.0).toFloat(),
              width = it.optDouble("width", 0.0).toFloat(),
              height = it.optDouble("height", 0.0).toFloat(),
              dpr = it.optDouble("dpr", 1.0).toFloat().coerceAtLeast(0.5f),
              viewportWidth = it.optDouble("vw", 1.0).toFloat().coerceAtLeast(1f),
              viewportHeight = it.optDouble("vh", 1.0).toFloat().coerceAtLeast(1f),
            )
          }

          if (_state.value.visualColorCheckEnabled && probe != null && parsedRect != null && parsedRect.width >= 12f && parsedRect.height >= 12f) {
            val expectedTaskStart = task.startedAtMs
            probe(parsedRect, task.actionType) { pixelResult ->
              scope.launch {
                if (_state.value.pendingTask?.startedAtMs != expectedTaskStart) return@launch
                when {
                  task.actionType != IgActionType.LIKE && pixelResult.state == VisualButtonState.BLUE_FOLLOW -> {
                    igStillBlueChecks++
                    igWebClickedForCurrentTask = false
                    igAlreadyDoneConfirmCount = 0
                    igAlreadyDoneFirstSeenAtMs = 0L
                    log(
                      LogLevel.WARNING,
                      "Couleur image réelle BLEUE (${pixelResult.summary}) — maintien strict sur Instagram",
                      category = LogCategory.ANTI_BOT,
                    )
                    _state.update { it.copy(hudTelemetry = "Image BLEUE détectée → reste sur IG") }
                  }
                  task.actionType == IgActionType.LIKE && pixelResult.state == VisualButtonState.NEUTRAL_HEART_UNLIKED && visualCssState != VisualButtonState.RED_HEART_LIKED -> {
                    igStillBlueChecks++
                    igWebClickedForCurrentTask = false
                    igAlreadyDoneConfirmCount = 0
                    igAlreadyDoneFirstSeenAtMs = 0L
                    log(
                      LogLevel.WARNING,
                      "Cœur image réel non rouge (${pixelResult.summary}) — maintien strict sur Instagram",
                      category = LogCategory.ANTI_BOT,
                    )
                    _state.update { it.copy(hudTelemetry = "Cœur non rouge → reste sur IG") }
                  }
                  else -> {
                    finalizeConfirmed("Confirmé (${reason.ifBlank { "OK" }} • ${pixelResult.summary})")
                  }
                }
              }
            }
          } else {
            finalizeConfirmed("Confirmé : ${reason.ifBlank { visualCssState.name }}")
          }
        }

        "ig_still_not_followed" -> {
          igStillBlueChecks++
          igAlreadyDoneConfirmCount = 0
          igAlreadyDoneFirstSeenAtMs = 0L
          val bgState = obj.optString("visualState", "UNKNOWN")
          val elapsedSinceClick = System.currentTimeMillis() - igClickedAtMs
          _state.update {
            it.copy(
              phase = AutomationPhase.ACTING_IN_IG_WEB,
              hudTelemetry = if (task.actionType == IgActionType.LIKE) {
                "Like non confirmé ($igStillBlueChecks) — maintien sur IG"
              } else {
                "Rebond/Suivre actif ($bgState) — tentative ${igFollowAttempts}/$MAX_IG_FOLLOW_ATTEMPTS"
              },
            )
          }
          val readyForRetry = (igFollowAttempts > 0 && elapsedSinceClick >= 500L) || igStillBlueChecks >= 2
          if (readyForRetry && igFollowAttempts < MAX_IG_FOLLOW_ATTEMPTS) {
            igStillBlueChecks = 0
            igWebClickedForCurrentTask = false
            log(
              LogLevel.INFO,
              "Suivre revenu actif ('${label.ifBlank { bgState }}') — nouvel essai clic (${igFollowAttempts + 1}/$MAX_IG_FOLLOW_ATTEMPTS)",
              details = task.handle.ifBlank { task.url },
              category = LogCategory.WEB,
            )
          } else if (igFollowAttempts >= MAX_IG_FOLLOW_ATTEMPTS && (elapsedSinceClick >= 1_400L || igStillBlueChecks >= 3)) {
            if (igRecoveryReloadCount == 0 && task.useInBrowser) {
              igRecoveryReloadCount = 1
              igFollowAttempts = 0
              igStillBlueChecks = 0
              igWebClickedForCurrentTask = false
              log(
                LogLevel.WARNING,
                "Bouton Suivre bloqué après $MAX_IG_FOLLOW_ATTEMPTS essais — relance propre de la page IG",
                details = task.url,
                category = LogCategory.WEB,
              )
              _state.update {
                it.copy(
                  isIgPageLoading = true,
                  igPageProgress = 5,
                  hudTelemetry = "Bouton Suivre bloqué → relance IG…",
                )
              }
              _browserCommands.tryEmit(BrowserCommand.LoadInstagramUrl(task.url))
            } else {
              log(
                LogLevel.WARNING,
                "Bouton Suivre toujours bloqué après relance → passage propre à la tâche suivante",
                details = task.url,
                category = LogCategory.ANTI_BOT,
              )
              completePendingTask(IgScreenOutcome.BLOCKED_OR_ERROR, "Bouton Suivre bloqué après relance")
            }
          }
        }

        "ig_clicked" -> {
          igWebClickedForCurrentTask = true
          igHadAttemptForCurrentTask = true
          igClickedAtMs = System.currentTimeMillis()
          igAlreadyDoneConfirmCount = 0
          igAlreadyDoneFirstSeenAtMs = 0L
          igWebVerifyChecks = 0
          igStillBlueChecks = 0
          igFollowAttempts++
          _state.update {
            it.copy(
              phase = AutomationPhase.ACTING_IN_IG_WEB,
              hudTelemetry = "Clic '$label' (#$igFollowAttempts) — confirmation couleur…",
            )
          }
          log(
            LogLevel.INFO,
            "IG Web : clic '$label' (#$igFollowAttempts, ${obj.optString("visualState", "?")}) — attente confirmation",
            category = LogCategory.WEB,
          )
        }

        "ig_scrolling_for_heart" -> {
          _state.update {
            it.copy(hudTelemetry = reason.ifBlank { "Recherche du cœur ❤️ (scroll)…" })
          }
          debugLog("IG Like scroll", details = reason, throttledKey = "ig_like_scroll", minIntervalMs = 1_200L)
        }

        "ig_loading" -> {
          // STRICT RULE: NEVER return to PR Social on ig_loading!
          // Stay on Instagram until the button is actually confirmed Followed/Liked by text+color+image.
          igWebVerifyChecks++
          val rs = obj.optString("readyState", "?")
          val vw = obj.optInt("vw", 0)
          val vh = obj.optInt("vh", 0)
          val bodyLen = obj.optInt("bodyLen", -1)
          val btnCount = obj.optInt("btnCount", -1)
          val btnLabels = obj.optString("btnLabels", "")
          debugLog(
            "IG DOM Probe: ${reason.ifBlank { "attente" }}",
            details = "rs=$rs ${vw}x${vh} body=$bodyLen btns=$btnCount [$btnLabels] url=${eventUrl.take(70)}",
            throttledKey = "ig_dom_${reason}_${rs}_$btnCount",
            minIntervalMs = 2_000L,
          )
          _state.update {
            it.copy(hudTelemetry = reason.ifBlank { "Attente confirmation Instagram…" })
          }
        }
      }
    }.onFailure { err ->
      CrashLogStore.recordThrowable("IG_DOM_JSON", err)
    }
  }

  fun onDomEventJson(json: String) {
    runCatching {
      val obj = JSONObject(json)
      val event = obj.optString("event", "")
      val label = BrowserTaskEngine.normalizeCompactText(obj.optString("label", ""), 56)
      val handle = obj.optString("handle", "").trim().lowercase()
      val url = obj.optString("url", _state.value.currentUrl)
      val title = obj.optString("title", "")
      val bodySample = obj.optString("bodySample", "")
      val scrapedBalance = obj.optDouble("balanceUsd", -1.0)
      if (!scrapedBalance.isNaN() && scrapedBalance >= 0.0 && url.contains("pr.social", ignoreCase = true)) {
        _state.update { it.copy(liveBalanceUsd = scrapedBalance) }
        if (kotlin.math.abs(scrapedBalance - lastPersistedBalanceUsd) >= 0.0001) {
          lastPersistedBalanceUsd = scrapedBalance
          scope.launch { runCatching { repository?.saveLiveBalanceUsd(scrapedBalance) } }
        }
        if (kotlin.math.abs(scrapedBalance - lastLoggedBalanceUsd) >= 0.0001) {
          lastLoggedBalanceUsd = scrapedBalance
          log(
            LogLevel.INFO,
            String.format("Solde PR Social détecté : $%.4f", scrapedBalance),
            category = LogCategory.WEB,
          )
        }
      }

      val scrapedReward = obj.optDouble("rewardUsd", -1.0)
      if (!scrapedReward.isNaN() && scrapedReward > 0.0 && scrapedReward < 5.0 &&
        event in setOf("opening_task", "modal_cta_clicked", "ig_task_found", "clicked_verify", "verify_confirmed")
      ) {
        currentTaskRewardUsd = scrapedReward
      }

      val pageAlert = BrowserTaskEngine.detectPageAlert(url, title, bodySample)
      if (pageAlert == PageAlertType.CLOUDFLARE || pageAlert == PageAlertType.CAPTCHA ||
        pageAlert == PageAlertType.LOGIN_REQUIRED || pageAlert == PageAlertType.GOOGLE_OAUTH
      ) {
        triggerUserAlert(pageAlert, pageAlert.label)
        return
      }

      when (event) {
        "alert" -> {
          val alertName = obj.optString("alert", "")
          val type = runCatching { PageAlertType.valueOf(alertName) }.getOrDefault(PageAlertType.CAPTCHA)
          triggerUserAlert(type, "Résous la vérification dans le navigateur puis appuie sur Reprendre.")
        }

        "countdown_wait" -> {
          noTaskIdleTicks = 0
          logDomThrottled(LogLevel.INFO, "Compte à rebours TurboAbonnés…", category = LogCategory.DOM)
          _state.update { it.copy(hudTelemetry = "Prochaine tâche imminente…") }
        }

        "pr_cooldown_detected" -> {
          val minutes = obj.optInt("minutes", 15).coerceIn(1, 720)
          startCooldownWaitMs(
            reason = "Pause PR Social détectée ($minutes min)",
            durationMs = minutes * 60_000L,
            resetCycleAfter = false,
          )
        }

        "my_tasks_stats_snapshot" -> {
          isInspectingMyTasksStats = false
          val rawText = obj.optString("text", "")
          val snap = PrSocialMyTasksParser.parseFromText(rawText)
          _state.update {
            it.copy(
              myTasksSnapshot = snap,
              liveBalanceUsd = if (snap.todayEarningsUsd > 0.0 && it.liveBalanceUsd < 0.0) snap.todayEarningsUsd else it.liveBalanceUsd,
              hudTelemetry = if (it.phase == AutomationPhase.COOLING_DOWN) {
                "Pause • ${snap.verifyingCount} vérif. • ${snap.paidCount} payées • ${snap.lifetimeEarningsText}"
              } else {
                it.hudTelemetry
              },
            )
          }
          log(
            LogLevel.SUCCESS,
            "Mes tâches : ${snap.verifyingCount} en vérif. • ${snap.paidCount} payées • ${snap.rejectedCount} rejet. • Total ${snap.lifetimeEarningsText.ifBlank { "—" }}",
            category = LogCategory.WEB,
          )
          if (LicenseManager.isSupabaseConfigured()) {
            scope.launch {
              val s = _state.value
              LicenseManager.verifyOnline(
                follows = s.followsDone,
                likes = s.likesDone,
                totalTasks = s.totalCompletedTasks,
                earningsUsd = maxOf(s.reportedEarningsUsd, snap.lifetimeEarningsUsd),
                initialCheck = false,
                todayEarningsUsd = snap.todayEarningsUsd,
                last30DaysEarningsUsd = snap.last30DaysEarningsUsd,
                lifetimeEarningsUsd = snap.lifetimeEarningsUsd,
                verifyingCount = snap.verifyingCount,
                paidCount = snap.paidCount,
                rejectedCount = snap.rejectedCount,
                hasActiveWork = false,
              )
            }
          }
        }

        "places_taken" -> {
          noTaskIdleTicks = 0
          _state.update {
            it.copy(
              alreadyDoneSkipped = it.alreadyDoneSkipped + 1,
              hudTelemetry = "Places prises — passage suivant",
            )
          }
          logDomThrottled(LogLevel.INFO, "Toutes les places sont prises — tâche ignorée", category = LogCategory.ANTI_BOT)
        }

        "ig_task_found" -> {
          val curPhase = _state.value.phase
          if (curPhase == AutomationPhase.VERIFYING_TASK || curPhase == AutomationPhase.NEXT_TASK || shouldCancelCurrentModal) {
            logDomThrottled(LogLevel.INFO, "Lien IG ignoré pendant ${curPhase.label}", category = LogCategory.ANTI_BOT)
            return@runCatching
          }
          noTaskIdleTicks = 0
          modalWaitingTicks = 0
          verifyWaitingTicks = 0
          inProgressConflictCount = 0
          val taskUrl = obj.optString("taskUrl", "")
          val resolvedHandle = handle.ifBlank { extractHandleFromIgUrl(taskUrl) }
          if (isTargetRecentlySkipped(taskUrl, resolvedHandle)) {
            logDomThrottled(LogLevel.INFO, "Tâche déjà traitée ignorée ($resolvedHandle)", category = LogCategory.ANTI_BOT)
            return@runCatching
          }
          val actionStr = obj.optString("actionType", "FOLLOW")
          val action = runCatching { IgActionType.valueOf(actionStr) }.getOrDefault(IgActionType.FOLLOW)
          if (_state.value.followOnlyMode && action == IgActionType.LIKE) {
            logDomThrottled(LogLevel.INFO, "Tâche Like ignorée (mode Abonnements seuls)", category = LogCategory.ANTI_BOT)
            return@runCatching
          }
          if (taskUrl.isNotBlank() && BrowserTaskEngine.isInstagramUrl(taskUrl)) {
            launchInstagramTask(taskUrl, action, label = label, handle = resolvedHandle)
          }
        }

        "modal_cta_clicked" -> {
          noTaskIdleTicks = 0
          modalWaitingTicks = 0
          verifyWaitingTicks = 0
          val isIgLinkClick = obj.optBoolean("isIgLinkClick", false)
          if (isIgLinkClick && handle.isNotBlank() && !handle.contains("..")) {
            val cleanPending = handle.removePrefix("@").trim()
            if (igLinkClickPendingHandle == cleanPending) {
              if (tryTriggerIgLinkFallback()) return@runCatching
            } else {
              igLinkClickPendingHandle = cleanPending
              igLinkClickFallbackTicks = 0
            }
          }
          val info = if (handle.isNotBlank()) "$handle • $label" else label
          logDomThrottled(LogLevel.INFO, "Action modale : $info", category = LogCategory.DOM)
          _state.update { it.copy(hudTelemetry = "Modale : $label…") }
        }

        "modal_countdown" -> {
          noTaskIdleTicks = 0
          modalWaitingTicks = 0
          verifyWaitingTicks = 0
          verifyConfirmWaitTicks = 0
          val secs = obj.optInt("seconds", 5).coerceIn(1, 60)
          logDomThrottled(LogLevel.INFO, "Compte à rebours ($label) — attente ${secs}s", category = LogCategory.DOM)
          _state.update { it.copy(hudTelemetry = "Attente : ${label.ifBlank { "bouton gris" }} (${secs}s)…") }
        }

        "verify_too_fast" -> {
          noTaskIdleTicks = 0
          modalWaitingTicks = 0
          verifyWaitingTicks = 0
          waitingForVerifyOutcome = false
          allowClickReverifyNow = false
          if (reverifyCooldownJob?.isActive == true || reverifyCheckPendingOnIg) {
            return@runCatching
          }
          reverifyAttempts++
          if (reverifyAttempts > 3) {
            reverifyAttempts = 0
            lastReverifyAllowedAtMs = 0L
            if (handle.isNotBlank()) markHandleSkipped(handle, FAILED_HANDLE_TTL_MS)
            log(LogLevel.WARNING, "Trop de tentatives Revérifier — passage suivant", category = LogCategory.DOM)
            _state.update { it.copy(phase = AutomationPhase.SCANNING_BROWSER, hudTelemetry = "Revérifier ignoré → tâche suivante") }
            return@runCatching
          }
          val detectedSec = obj.optInt("seconds", _state.value.reverifyDelaySec).coerceIn(2, 15)
          val canCheckIgFirst = _state.value.useEmbeddedInstagram && lastTaskIgUrl.isNotBlank() && BrowserTaskEngine.isInstagramUrl(lastTaskIgUrl)
          if (canCheckIgFirst) {
            reverifyCheckPendingOnIg = true
            _state.update { it.copy(hudTelemetry = "Vérification du lien sur Instagram avant Revérifier…") }
            log(LogLevel.INFO, "Trop vite — vérification rapide sur Instagram avant Revérifier", details = lastTaskIgUrl, category = LogCategory.ANTI_BOT)
            _browserCommands.tryEmit(
              BrowserCommand.InjectInstagramScan(
                actionType = IgActionType.FOLLOW,
                stepCooldownMs = 400L,
                verifyOnly = true,
              ),
            )
            reverifyCheckTimeoutJob?.cancel()
            reverifyCheckTimeoutJob = scope.launch {
              delay(2_800L)
              if (reverifyCheckPendingOnIg) {
                reverifyCheckPendingOnIg = false
                scheduleReverifyCountdown(detectedSec, handle)
              }
            }
          } else {
            scheduleReverifyCountdown(detectedSec, handle)
          }
        }

        "verify_confirmed" -> {
          val nextClicked = obj.optBoolean("nextClicked", false)
          reverifyCooldownJob?.cancel()
          reverifyCooldownJob = null
          waitingForVerifyOutcome = false
          allowClickReverifyNow = false
          allowVerifyForCurrentTask = false
          reverifyAttempts = 0
          lastReverifyAllowedAtMs = 0L
          verifyConfirmWaitTicks = 0
          verifyAttemptsForCurrentTask = 0
          modalWaitingTicks = 0
          inProgressConflictCount = 0
          if (handle.isNotBlank()) markHandleSkipped(handle, COMPLETED_HANDLE_TTL_MS)
          // Accumulate the exact reward printed by PR Social ONCE per confirmed task
          val rewardToAdd = if (!currentTaskRewardCounted && currentTaskRewardUsd > 0.0) currentTaskRewardUsd else 0.0
          if (rewardToAdd > 0.0) {
            currentTaskRewardCounted = true
            val nextVerified = _state.value.verifiedRewardsUsd + rewardToAdd
            _state.update { it.copy(verifiedRewardsUsd = nextVerified) }
            scope.launch { runCatching { repository?.saveVerifiedRewardsUsd(nextVerified) } }
          }
          val cur = _state.value
          if (cur.cycleBreakEnabled && cur.tasksInCurrentCycle >= cur.cycleMaxTasks) {
            val breakMs = cur.effectiveCycleBreakMs
            val breakLabel = if (breakMs >= 60_000L) "${breakMs / 60_000L} min" else "${breakMs} ms"
            log(
              LogLevel.SUCCESS,
              "Cycle terminé (${cur.tasksInCurrentCycle}/${cur.cycleMaxTasks}) — pause $breakLabel",
              category = LogCategory.SYSTEM,
            )
            startCooldownWaitMs(
              reason = "Cycle ${cur.tasksInCurrentCycle}/${cur.cycleMaxTasks} atteint — pause $breakLabel",
              durationMs = breakMs,
              resetCycleAfter = true,
            )
            return@runCatching
          }
          log(
            LogLevel.SUCCESS,
            if (nextClicked) "En vérification ✓ → Tâche suivante" else "Tâche validée (${label.ifBlank { "OK" }})",
            details = handle.ifBlank { null },
            category = LogCategory.DOM,
          )
          _state.update {
            it.copy(
              phase = if (nextClicked) AutomationPhase.SCANNING_BROWSER else AutomationPhase.NEXT_TASK,
              hudTelemetry = if (nextClicked) "En vérification ✓ → prochaine tâche" else "Validée ✓ → tâche suivante",
            )
          }
        }

        "verify_failed" -> {
          reverifyCooldownJob?.cancel()
          reverifyCooldownJob = null
          waitingForVerifyOutcome = false
          allowClickReverifyNow = false
          allowVerifyForCurrentTask = false
          reverifyAttempts = 0
          lastReverifyAllowedAtMs = 0L
          verifyConfirmWaitTicks = 0
          shouldCancelCurrentModal = _state.value.activeSite == TaskSite.PR_SOCIAL
          cancelWaitingTicks = 0
          if (handle.isNotBlank()) markHandleSkipped(handle, FAILED_HANDLE_TTL_MS)
          log(LogLevel.WARNING, "Vérification non détectée (${handle.ifBlank { label }}) — libération tâche", category = LogCategory.DOM)
          _state.update {
            it.copy(
              phase = AutomationPhase.SCANNING_BROWSER,
              hudTelemetry = "Non vérifiée — annulation tâche en cours",
            )
          }
          emitImmediateDomScan()
        }

        "task_in_progress_conflict" -> {
          val action = obj.optString("action", "resume")
          val nowMs = System.currentTimeMillis()
          if (nowMs - lastInProgressConflictAtMs > 35_000L) {
            inProgressConflictCount = 0
          }
          lastInProgressConflictAtMs = nowMs
          inProgressConflictCount++
          noTaskIdleTicks = 0
          modalWaitingTicks = 0
          verifyWaitingTicks = 0
          waitingForVerifyOutcome = false
          allowClickReverifyNow = false
          logDomThrottled(
            LogLevel.INFO,
            "Tâche en cours détectée ($action • #${inProgressConflictCount})",
            details = label.ifBlank { handle.ifBlank { null } },
            category = LogCategory.DOM,
          )
          val needsMyTasksUnblock = action in setOf("stuck", "banner_no_button") ||
            (action in setOf("dismiss", "dismiss_to_cancel") && inProgressConflictCount >= 2) ||
            inProgressConflictCount >= 3
          if (needsMyTasksUnblock) {
            startMyTasksUnblockRecovery()
          } else {
            if (!shouldCancelCurrentModal && _state.value.phase != AutomationPhase.SCANNING_BROWSER) {
              _state.update {
                it.copy(
                  phase = AutomationPhase.SCANNING_BROWSER,
                  hudTelemetry = "Reprise de la tâche en cours…",
                )
              }
            }
          }
        }

        "my_tasks_unblock_step" -> {
          noTaskIdleTicks = 0
          logDomThrottled(LogLevel.INFO, "Déblocage Mes tâches : $label", category = LogCategory.WEB)
          _state.update { it.copy(hudTelemetry = "Mes tâches : $label…") }
        }

        "my_tasks_unblocked" -> {
          finishMyTasksUnblockRecovery(label.ifBlank { "Tâche en cours libérée" })
        }

        "task_already_taken" -> {
          noTaskIdleTicks = 0
          modalWaitingTicks = 0
          verifyWaitingTicks = 0
          shouldCancelCurrentModal = false
          allowVerifyForCurrentTask = false
          waitingForVerifyOutcome = false
          allowClickReverifyNow = false
          inProgressConflictCount = 0
          if (handle.isNotBlank()) markHandleSkipped(handle, FAILED_HANDLE_TTL_MS)
          _state.update {
            it.copy(
              alreadyDoneSkipped = it.alreadyDoneSkipped + 1,
              phase = AutomationPhase.SCANNING_BROWSER,
              hudTelemetry = "Tâche déjà prise — recherche suivante…",
            )
          }
          persistStats()
          logDomThrottled(
            LogLevel.INFO,
            "Vous avez déjà pris cette tâche — fermée, passage à une autre",
            details = handle.ifBlank { label.ifBlank { null } },
            category = LogCategory.ANTI_BOT,
          )
        }

        "cancel_step_clicked" -> {
          noTaskIdleTicks = 0
          modalWaitingTicks = 0
          verifyWaitingTicks = 0
          allowVerifyForCurrentTask = false
          waitingForVerifyOutcome = false
          allowClickReverifyNow = false
          shouldCancelCurrentModal = true
          cancelWaitingTicks = 0
          logDomThrottled(LogLevel.INFO, "Annulation tâche en cours (${label.ifBlank { "clic" }})", details = handle.ifBlank { null }, category = LogCategory.DOM)
          _state.update {
            it.copy(
              phase = AutomationPhase.SCANNING_BROWSER,
              hudTelemetry = "Annulation : ${label.ifBlank { "confirmation" }}…",
            )
          }
        }

        "modal_closed_error" -> {
          modalWaitingTicks = 0
          cancelWaitingTicks = 0
          shouldCancelCurrentModal = false
          allowVerifyForCurrentTask = false
          waitingForVerifyOutcome = false
          allowClickReverifyNow = false
          reverifyAttempts = 0
          lastReverifyAllowedAtMs = 0L
          reverifyCooldownJob?.cancel()
          reverifyCooldownJob = null
          inProgressConflictCount = 0
          if (handle.isNotBlank()) markHandleSkipped(handle, FAILED_HANDLE_TTL_MS)
          log(LogLevel.WARNING, "Tâche indisponible fermée (${handle.ifBlank { label }})", category = LogCategory.ANTI_BOT)
          _state.update {
            it.copy(
              phase = AutomationPhase.SCANNING_BROWSER,
              hudTelemetry = "Tâche annulée — recherche suivante",
            )
          }
        }

        "modal_waiting" -> {
          if (tryTriggerIgLinkFallback()) return@runCatching
          if (waitingForVerifyOutcome) {
            verifyConfirmWaitTicks++
            if (verifyConfirmWaitTicks >= 6) {
              waitingForVerifyOutcome = false
              verifyConfirmWaitTicks = 0
              reverifyAttempts = 0
              _state.update { it.copy(phase = AutomationPhase.NEXT_TASK, hudTelemetry = "Vérification envoyée → suivante") }
            }
          } else if (shouldCancelCurrentModal) {
            cancelWaitingTicks++
            if (cancelWaitingTicks >= 5) {
              cancelWaitingTicks = 0
              log(LogLevel.WARNING, "Annulation modale bloquée — déblocage via Mes tâches", details = obj.optString("modalSample"), category = LogCategory.WEB)
              startMyTasksUnblockRecovery()
            }
          } else if (_state.value.phase == AutomationPhase.VERIFYING_TASK) {
            verifyWaitingTicks++
            if (verifyWaitingTicks >= 8) {
              verifyWaitingTicks = 0
              allowVerifyForCurrentTask = false
              log(LogLevel.INFO, "Bouton Vérifier introuvable — reprise scan tâches", details = obj.optString("modalSample"), category = LogCategory.DOM)
              _state.update { it.copy(phase = AutomationPhase.SCANNING_BROWSER, hudTelemetry = "Reprise scan tâches…") }
            }
          } else {
            modalWaitingTicks++
            if (modalWaitingTicks >= 6) {
              modalWaitingTicks = 0
              allowVerifyForCurrentTask = false
              if (handle.isNotBlank()) markHandleSkipped(handle, FAILED_HANDLE_TTL_MS)
              shouldCancelCurrentModal = _state.value.activeSite == TaskSite.PR_SOCIAL
              cancelWaitingTicks = 0
              log(LogLevel.WARNING, "Modale bloquée — libération tâche suivante", details = obj.optString("modalSample"), category = LogCategory.DOM)
              _state.update {
                it.copy(
                  phase = if (_state.value.activeSite == TaskSite.PR_SOCIAL) AutomationPhase.SCANNING_BROWSER else AutomationPhase.NEXT_TASK,
                )
              }
            }
          }
        }

        "opening_task" -> {
          noTaskIdleTicks = 0
          modalWaitingTicks = 0
          verifyWaitingTicks = 0
          val compactCard = BrowserTaskEngine.normalizeCompactText(obj.optString("cardSample", ""), 80)
          logDomThrottled(LogLevel.INFO, "Ouverture tâche (${label.ifBlank { obj.optString("actionType") }})", details = compactCard, category = LogCategory.DOM)
          _state.update { it.copy(hudTelemetry = "Ouverture ${handle.ifBlank { "tâche IG" }}…") }
        }

        "clicked_verify" -> {
          val isReverify = obj.optBoolean("isReverify", false)
          verifyAttemptsForCurrentTask = 0
          modalWaitingTicks = 0
          verifyWaitingTicks = 0
          verifyConfirmWaitTicks = 0
          shouldCancelCurrentModal = false
          allowClickReverifyNow = false
          waitingForVerifyOutcome = true
          currentTaskRewardCounted = false
          if (handle.isNotBlank()) markHandleSkipped(handle, COMPLETED_HANDLE_TTL_MS)
          log(
            LogLevel.SUCCESS,
            if (isReverify) "Revérifier cliqué (${label.ifBlank { "OK" }})" else "Vérification cliquée (${label.ifBlank { "OK" }})",
            details = handle.ifBlank { null },
            category = LogCategory.DOM,
          )
          _state.update {
            it.copy(
              phase = AutomationPhase.VERIFYING_TASK,
              hudTelemetry = if (isReverify) "Revérification en cours…" else "Confirmation de la vérification…",
            )
          }
        }

        "clicked_next" -> {
          noTaskIdleTicks = 0
          verifyAttemptsForCurrentTask = 0
          modalWaitingTicks = 0
          verifyWaitingTicks = 0
          shouldCancelCurrentModal = false
          inProgressConflictCount = 0
          logDomThrottled(LogLevel.INFO, "Passage tâche suivante ($label)", category = LogCategory.DOM)
          _state.update {
            it.copy(
              phase = AutomationPhase.SCANNING_BROWSER,
              hudTelemetry = "Recherche prochaine tâche Instagram…",
            )
          }
        }

        "scan_idle" -> {
          if (shouldCancelCurrentModal) {
            cancelWaitingTicks++
            if (cancelWaitingTicks >= 4) {
              cancelWaitingTicks = 0
              startMyTasksUnblockRecovery()
              return@runCatching
            }
          }
          val blocked = obj.optInt("blockedCount", 0)
          if (blocked > 0) {
            _state.update { it.copy(nonIgBlockedCount = it.nonIgBlockedCount + blocked) }
            persistStats()
            log(LogLevel.INFO, "$blocked tâche(s) non-Instagram ignorée(s)", category = LogCategory.ANTI_BOT)
          }
          handleNoTaskTick(pageAlert == PageAlertType.NO_TASKS)
        }

        "fresh_start_modal" -> {
          noTaskIdleTicks = 0
          modalWaitingTicks = 0
          verifyWaitingTicks = 0
          verifyAttemptsForCurrentTask = 0
          verifyConfirmWaitTicks = 0
          waitingForVerifyOutcome = false
          allowClickReverifyNow = false
          allowVerifyForCurrentTask = false
          shouldCancelCurrentModal = false
          inProgressConflictCount = 0
          _state.update {
            it.copy(
              phase = AutomationPhase.SCANNING_BROWSER,
              hudTelemetry = "Nouvelle tâche prête → Commencer…",
            )
          }
          logDomThrottled(LogLevel.INFO, "Modale Commencer détectée → bascule rapide", details = handle.ifBlank { null }, category = LogCategory.DOM)
          emitImmediateDomScan()
        }

        "scan_heartbeat" -> {
          if (tryTriggerIgLinkFallback()) return@runCatching
          if (_state.value.phase == AutomationPhase.VERIFYING_TASK) {
            verifyAttemptsForCurrentTask++
            if (verifyAttemptsForCurrentTask >= 8) {
              verifyAttemptsForCurrentTask = 0
              _state.update { it.copy(phase = AutomationPhase.SCANNING_BROWSER, hudTelemetry = "Reprise scan tâches…") }
            }
          } else if (_state.value.phase == AutomationPhase.NEXT_TASK) {
            verifyAttemptsForCurrentTask++
            if (verifyAttemptsForCurrentTask >= 3) {
              verifyAttemptsForCurrentTask = 0
              _state.update { it.copy(phase = AutomationPhase.SCANNING_BROWSER, hudTelemetry = "Recherche prochaine tâche…") }
            }
          }
        }
      }
    }.onFailure { err ->
      CrashLogStore.recordThrowable("DOM_JSON_PARSE", err)
      log(LogLevel.ERROR, "Erreur lecture événement DOM", details = err.message, category = LogCategory.DOM)
    }
  }

  private fun tryTriggerIgLinkFallback(): Boolean {
    if (igLinkClickPendingHandle.isBlank() || _state.value.pendingTask != null || _state.value.phase != AutomationPhase.SCANNING_BROWSER) {
      return false
    }
    igLinkClickFallbackTicks++
    if (igLinkClickFallbackTicks < 2) return false
    val fallbackHandle = igLinkClickPendingHandle
    igLinkClickPendingHandle = ""
    igLinkClickFallbackTicks = 0
    val fallbackUrl = "https://www.instagram.com/$fallbackHandle/"
    if (isTargetRecentlySkipped(fallbackUrl, "@$fallbackHandle")) return false
    log(LogLevel.INFO, "Lien IG bloqué → ouverture directe de @$fallbackHandle", details = fallbackUrl, category = LogCategory.WEB)
    launchInstagramTask(fallbackUrl, IgActionType.FOLLOW, label = "Ouverture directe", handle = "@$fallbackHandle")
    return true
  }

  private fun logDomThrottled(
    level: LogLevel,
    message: String,
    details: String? = null,
    category: LogCategory = LogCategory.DOM,
  ) {
    val now = System.currentTimeMillis()
    val key = "$category:$message"
    if (key == lastDomLogKey && now - lastDomLogAtMs < 1_600L) return
    lastDomLogKey = key
    lastDomLogAtMs = now
    log(level, message, details = details, category = category)
  }

  private fun normalizeUrlKey(url: String): String =
    url.trim().lowercase().substringBefore('?').trimEnd('/')

  private fun extractHandleFromIgUrl(url: String): String {
    val clean = normalizeUrlKey(url)
    val path = clean.substringAfter("instagram.com/", "").substringAfter("instagr.am/", "")
    if (path.isBlank()) return ""
    val firstSeg = path.substringBefore('/')
    if (firstSeg in setOf("p", "reel", "reels", "tv", "stories", "explore", "accounts", "direct")) return ""
    return if (firstSeg.length in 2..32) "@$firstSeg" else ""
  }

  private fun isTargetRecentlySkipped(url: String, handle: String): Boolean {
    val now = System.currentTimeMillis()
    val urlKey = normalizeUrlKey(url)
    val cleanHandle = handle.trim().lowercase()
    synchronized(skippedHandlesUntilMs) {
      val hExp = if (cleanHandle.isNotBlank()) skippedHandlesUntilMs[cleanHandle] else null
      if (hExp != null && hExp >= now) return true
      val uExp = if (urlKey.isNotBlank()) skippedHandlesUntilMs[urlKey] else null
      if (uExp != null && uExp >= now) return true
    }
    return false
  }

  private fun markHandleSkipped(handle: String, ttlMs: Long) {
    val clean = handle.trim().lowercase()
    if (clean.isBlank()) return
    synchronized(skippedHandlesUntilMs) {
      skippedHandlesUntilMs[clean] = System.currentTimeMillis() + ttlMs
      if (skippedHandlesUntilMs.size > 80) {
        skippedHandlesUntilMs.keys.firstOrNull()?.let { skippedHandlesUntilMs.remove(it) }
      }
    }
  }

  private fun currentSkippedHandlesJson(): String {
    val now = System.currentTimeMillis()
    val arr = JSONArray()
    synchronized(skippedHandlesUntilMs) {
      val iter = skippedHandlesUntilMs.entries.iterator()
      while (iter.hasNext()) {
        val entry = iter.next()
        if (entry.value < now) iter.remove()
        else arr.put(entry.key)
      }
    }
    return arr.toString()
  }

  private fun launchInstagramTask(url: String, actionType: IgActionType, label: String, handle: String) {
    val s = _state.value
    if (!s.isRunning || s.isPaused) return

    val targetUrl = BrowserTaskEngine.normalizeInstagramTargetUrl(url)
    val now = System.currentTimeMillis()
    if (targetUrl == lastLaunchedUrl && (now - lastLaunchedAtMs) < 2_400L) return
    if (s.cycleBreakEnabled && s.tasksInCurrentCycle >= s.cycleMaxTasks) {
      val breakMs = s.effectiveCycleBreakMs
      val breakLabel = if (breakMs >= 60_000L) "${breakMs / 60_000L} min" else "${breakMs} ms"
      startCooldownWaitMs(
        reason = "Cycle ${s.tasksInCurrentCycle}/${s.cycleMaxTasks} atteint — pause $breakLabel",
        durationMs = breakMs,
        resetCycleAfter = true,
      )
      return
    }
    if (isHourlyCapReached(now)) {
      val hourlyMs = s.effectiveHourlyCooldownMs
      val hourlyLabel = if (hourlyMs >= 1_000L) "${hourlyMs / 1_000L}s" else "${hourlyMs}ms"
      startCooldownWaitMs(
        reason = "Plafond horaire atteint — pause sécurité $hourlyLabel",
        durationMs = hourlyMs,
        resetCycleAfter = false,
      )
      return
    }

    lastLaunchedUrl = targetUrl
    lastLaunchedAtMs = now
    lastTaskIgUrl = targetUrl
    igLinkClickPendingHandle = ""
    igLinkClickFallbackTicks = 0
    reverifyCheckPendingOnIg = false
    reverifyCheckTimeoutJob?.cancel()
    reverifyCheckTimeoutJob = null
    pendingTimeoutJob?.cancel()
    igWebLoopJob?.cancel()
    preVerifyDelayJob?.cancel()
    preVerifyDelayJob = null
    preVerifyBlockedUntilMs = 0L
    igWebClickedForCurrentTask = false
    igClickedAtMs = 0L
    igAlreadyDoneConfirmCount = 0
    igAlreadyDoneFirstSeenAtMs = 0L
    igWebVerifyChecks = 0
    igStillBlueChecks = 0
    igFollowAttempts = 0
    igHadAttemptForCurrentTask = false
    igConfirmedDoneForCurrentTask = false
    igRecoveryReloadCount = 0
    igPageStartedSeenForTask = false
    igPageStartedAtMsForTask = 0L
    igLastProgressLogged = -1
    igNudgedForCurrentTask = false
    igRecoveryBypassDataSaver = false
    igBlockedSampleLoggedForTask = false
    currentTaskRewardCounted = false
    allowVerifyForCurrentTask = false
    shouldCancelCurrentModal = false

    val useWeb = s.useEmbeddedInstagram
    val task = PendingIgTask(
      site = s.activeSite,
      url = targetUrl,
      actionType = actionType,
      startedAtMs = now,
      label = label,
      handle = handle,
      useInBrowser = useWeb,
    )

    if (useWeb) {
      _state.update {
        it.copy(
          pendingTask = task,
          phase = AutomationPhase.OPENING_IG_WEB,
          browserPane = if (it.browserPane == BrowserPane.SPLIT) BrowserPane.SPLIT else BrowserPane.INSTAGRAM,
          igCurrentUrl = targetUrl,
          isIgPageLoading = true,
          igPageProgress = 5,
          hudTelemetry = "Instagram Web : ${actionType.label} ${handle.ifBlank { "" }}…",
        )
      }
      log(LogLevel.INFO, "Ouverture ${actionType.label} dans l'onglet Instagram", details = targetUrl, category = LogCategory.WEB)
      debugLog(
        "IG Dispatch ${actionType.label}",
        details = "url=$targetUrl | host=${s.igHostDebugStatus} | dataSaver=${s.dataSaverEnabled} | fg=${s.isAppInForeground}",
      )
      _browserCommands.tryEmit(BrowserCommand.LoadInstagramUrl(targetUrl))
      startInBrowserInstagramLoop(task)
    } else {
      val ctx = appContext ?: return
      _state.update {
        it.copy(
          pendingTask = task,
          phase = AutomationPhase.OPENING_IG_LITE,
          hudTelemetry = "Ouverture ${actionType.label} dans IG Lite…",
        )
      }
      log(LogLevel.INFO, "Lancement ${actionType.label} dans ${s.activeInstagramPackageLabel}", details = targetUrl, category = LogCategory.IG_LITE)
      val (ok, detail) = AutomationConfig.launchInstagramUrl(ctx, targetUrl, preferLite = s.preferIgLite)
      if (!ok) {
        incrementError("Échec ouverture IG : $detail", details = targetUrl, category = LogCategory.IG_LITE)
        if (handle.isNotBlank()) markHandleSkipped(handle, FAILED_HANDLE_TTL_MS)
        _state.update { it.copy(pendingTask = null, phase = AutomationPhase.NEXT_TASK, hudTelemetry = detail) }
        return
      }
    }

    schedulePendingTimeout(task)
  }

  private fun schedulePendingTimeout(task: PendingIgTask) {
    pendingTimeoutJob?.cancel()
    val timeoutMs = _state.value.timings.igTimeoutMs
    if (timeoutMs <= 0L) {
      log(LogLevel.INFO, "Timeout IG désactivé (0 ms) — attente confirmation", details = task.url, category = LogCategory.WEB)
      return
    }
    pendingTimeoutJob = scope.launch {
      delay(timeoutMs)
      if (!_state.value.isRunning || _state.value.isPaused) return@launch
      val currentTask = _state.value.pendingTask
      if (currentTask != null && currentTask.startedAtMs == task.startedAtMs && !igConfirmedDoneForCurrentTask) {
        if (currentTask.useInBrowser && igRecoveryReloadCount == 0) {
          // NEVER abruptly stop the bot when Instagram lags or freezes: hard-reload cleanly once with DataSaver media bypass!
          igRecoveryReloadCount = 1
          igRecoveryBypassDataSaver = true
          igPageStartedSeenForTask = false
          igLastProgressLogged = -1
          igNudgedForCurrentTask = true
          igWebClickedForCurrentTask = false
          igAlreadyDoneConfirmCount = 0
          igAlreadyDoneFirstSeenAtMs = 0L
          log(
            LogLevel.WARNING,
            "Délai IG (${timeoutMs / 1000}s) — relance propre de la page IG (aucun arrêt)",
            details = currentTask.url,
            category = LogCategory.WEB,
          )
          debugLog(
            "Timeout IG (${timeoutMs}ms) → HardReload + Bypass DataSaver",
            details = "url=${currentTask.url} | prog=${_state.value.igPageProgress}% | host=${_state.value.igHostDebugStatus}",
          )
          _state.update {
            it.copy(
              isIgPageLoading = true,
              igPageProgress = 5,
              hudTelemetry = "Relance IG pour finaliser la vérification…",
            )
          }
          _browserCommands.tryEmit(BrowserCommand.HardReloadInstagram(currentTask.url))
          schedulePendingTimeout(currentTask)
          return@launch
        }
        // After reload recovery, never leave the bot crashed/paused — cleanly cancel ONLY this stuck task!
        log(
          LogLevel.WARNING,
          "Tâche IG toujours bloquée après relance → annulation propre sur PR Social",
          details = currentTask.url,
          category = LogCategory.ANTI_BOT,
        )
        debugLog(
          "Abandon IG après relance",
          details = "prog=${_state.value.igPageProgress}% started=$igPageStartedSeenForTask | host=${_state.value.igHostDebugStatus}",
        )
        completePendingTask(IgScreenOutcome.BLOCKED_OR_ERROR, "Page IG bloquée après relance")
      }
    }
  }

  private fun startInBrowserInstagramLoop(task: PendingIgTask) {
    igWebLoopJob?.cancel()
    igWebLoopJob = scope.launch {
      val initialWait = _state.value.timings.igLoadWaitMs
      if (initialWait > 0L) {
        delay(PrTurboSpeedEngine.applyJitter(initialWait, _state.value.timings.jitterPercent))
      }
      while (_state.value.isRunning && !_state.value.isPaused) {
        val stateSnap = _state.value
        val current = stateSnap.pendingTask
        if (current == null || current.startedAtMs != task.startedAtMs || !current.useInBrowser) return@launch

        val elapsedMs = System.currentTimeMillis() - task.startedAtMs
        if (elapsedMs >= 4_500L && !igNudgedForCurrentTask && (!igPageStartedSeenForTask || stateSnap.igPageProgress <= 20)) {
          igNudgedForCurrentTask = true
          debugLog(
            "Stall IG détecté @${elapsedMs}ms (started=$igPageStartedSeenForTask, prog=${stateSnap.igPageProgress}%) → HardReload",
            details = "${task.url} | host=${stateSnap.igHostDebugStatus}",
          )
          _browserCommands.tryEmit(BrowserCommand.HardReloadInstagram(task.url))
        }

        if (!stateSnap.isIgPageLoading || stateSnap.igPageProgress >= 45 || elapsedMs >= 1_500L) {
          emitImmediateInstagramScan(task.actionType, verifyOnly = igWebClickedForCurrentTask)
        } else {
          debugLog(
            "Attente démarrage IG (${stateSnap.igPageProgress}%, ${elapsedMs}ms)",
            throttledKey = "ig_loop_wait_${task.startedAtMs}",
            minIntervalMs = 2_000L,
          )
        }

        val stateNow = _state.value
        val rawPoll =
          if (igWebClickedForCurrentTask) stateNow.timings.igVerifyDelayMs
          else stateNow.timings.igPollIntervalMs
        val minSafe = if (stateNow.useCustomTimingsMs) 16L else if (igWebClickedForCurrentTask) 250L else 150L
        val pollMs = PrTurboSpeedEngine.applyJitter(rawPoll, stateNow.timings.jitterPercent).coerceAtLeast(minSafe)
        delay(pollMs)
      }
    }
  }

  private fun emitImmediateInstagramScan(actionType: IgActionType, verifyOnly: Boolean) {
    val s = _state.value
    if (!s.isRunning || s.isPaused) return
    val stepCooldown = if (s.useCustomTimingsMs) {
      (s.timings.domClickDelayMs * 2L).coerceAtLeast(0L)
    } else {
      (s.timings.domClickDelayMs * 2L).coerceIn(300L, 1_500L)
    }
    _browserCommands.tryEmit(
      BrowserCommand.InjectInstagramScan(
        actionType = actionType,
        stepCooldownMs = stepCooldown,
        verifyOnly = verifyOnly,
      ),
    )
  }

  fun onInstagramActingState(reason: String) {
    _state.update {
      if (it.phase != AutomationPhase.ACTING_IN_IG_LITE) {
        it.copy(phase = AutomationPhase.ACTING_IN_IG_LITE, hudTelemetry = reason)
      } else {
        it.copy(hudTelemetry = reason)
      }
    }
  }

  fun completePendingTask(outcome: IgScreenOutcome, reason: String) {
    pendingTimeoutJob?.cancel()
    igWebLoopJob?.cancel()
    pendingTimeoutJob = null
    igWebLoopJob = null
    val task = _state.value.pendingTask ?: return
    val latency = (System.currentTimeMillis() - task.startedAtMs).coerceAtLeast(0L)
    lastCompletedIgUrl = _state.value.igCurrentUrl.ifBlank { task.url }
    igWebClickedForCurrentTask = false
    igClickedAtMs = 0L
    igAlreadyDoneConfirmCount = 0
    igAlreadyDoneFirstSeenAtMs = 0L
    igWebVerifyChecks = 0
    igStillBlueChecks = 0
    igFollowAttempts = 0
    igHadAttemptForCurrentTask = false
    igConfirmedDoneForCurrentTask = false
    igRecoveryReloadCount = 0

    when (outcome) {
      IgScreenOutcome.READY_TO_ACT -> {
        recordTaskTimestamp(System.currentTimeMillis())
        shouldCancelCurrentModal = false
        allowVerifyForCurrentTask = true
        verifyWaitingTicks = 0
        verifyAttemptsForCurrentTask = 0
        if (task.handle.isNotBlank()) markHandleSkipped(task.handle, COMPLETED_HANDLE_TTL_MS)
        markHandleSkipped(normalizeUrlKey(task.url), COMPLETED_HANDLE_TTL_MS)
        _state.update {
          it.copy(
            followsDone = if (task.actionType == IgActionType.FOLLOW) it.followsDone + 1 else it.followsDone,
            likesDone = if (task.actionType == IgActionType.LIKE) it.likesDone + 1 else it.likesDone,
            lastTaskLatencyMs = latency,
            pendingTask = null,
            browserPane = if (it.browserPane == BrowserPane.SPLIT) BrowserPane.SPLIT else BrowserPane.TASKS,
            phase = AutomationPhase.VERIFYING_TASK,
            hudTelemetry = "${task.actionType.label} OK (${latency}ms) → vérification",
          )
        }
        log(LogLevel.SUCCESS, "${task.actionType.label} effectué (${latency}ms) — $reason", details = task.url, category = LogCategory.WEB)
      }

      IgScreenOutcome.ALREADY_DONE -> {
        shouldCancelCurrentModal = false
        allowVerifyForCurrentTask = true
        verifyWaitingTicks = 0
        verifyAttemptsForCurrentTask = 0
        if (task.handle.isNotBlank()) markHandleSkipped(task.handle, COMPLETED_HANDLE_TTL_MS)
        markHandleSkipped(normalizeUrlKey(task.url), COMPLETED_HANDLE_TTL_MS)
        _state.update {
          it.copy(
            alreadyDoneSkipped = it.alreadyDoneSkipped + 1,
            lastTaskLatencyMs = latency,
            pendingTask = null,
            browserPane = if (it.browserPane == BrowserPane.SPLIT) BrowserPane.SPLIT else BrowserPane.TASKS,
            phase = AutomationPhase.VERIFYING_TASK,
            hudTelemetry = "Déjà fait → protégé (vérification)",
          )
        }
        log(LogLevel.INFO, "Protection active : $reason", details = task.url, category = LogCategory.ANTI_BOT)
      }

      IgScreenOutcome.LOGIN_REQUIRED -> {
        allowVerifyForCurrentTask = false
        _state.update {
          it.copy(
            pendingTask = null,
            isPaused = true,
            activeAlert = PageAlertType.LOGIN_REQUIRED,
            alertDetail = "Connecte-toi à Instagram puis relance.",
            phase = AutomationPhase.WAITING_FOR_USER,
            hudTelemetry = "Connexion Instagram requise",
          )
        }
      }

      else -> {
        if (task.handle.isNotBlank()) markHandleSkipped(task.handle, FAILED_HANDLE_TTL_MS)
        markHandleSkipped(normalizeUrlKey(task.url), FAILED_HANDLE_TTL_MS)
        allowVerifyForCurrentTask = false
        shouldCancelCurrentModal = task.site == TaskSite.PR_SOCIAL
        cancelWaitingTicks = 0
        incrementError("Instagram : $reason", details = task.url, category = LogCategory.WEB)
        _state.update {
          it.copy(
            pendingTask = null,
            lastTaskLatencyMs = latency,
            browserPane = if (it.browserPane == BrowserPane.SPLIT) BrowserPane.SPLIT else BrowserPane.TASKS,
            phase = if (task.site == TaskSite.PR_SOCIAL) AutomationPhase.SCANNING_BROWSER else AutomationPhase.NEXT_TASK,
            hudTelemetry = "Tâche annulée ($reason)",
          )
        }
      }
    }
    persistStats()
    if (task.useInBrowser) {
      val settleMs = if (outcome == IgScreenOutcome.READY_TO_ACT || outcome == IgScreenOutcome.ALREADY_DONE) {
        if (_state.value.useCustomTimingsMs) _state.value.effectivePreVerifyDelayMs
        else _state.value.timings.returnToBrowserDelayMs
      } else {
        minOf(_state.value.timings.returnToBrowserDelayMs, 600L)
      }
      preVerifyDelayJob?.cancel()
      preVerifyBlockedUntilMs = System.currentTimeMillis() + settleMs
      preVerifyDelayJob = scope.launch {
        var remainingMs = settleMs
        while (remainingMs > 0L && _state.value.isRunning && !_state.value.isPaused) {
          val secs = ((remainingMs + 999L) / 1_000L).toInt().coerceAtLeast(1)
          if (outcome == IgScreenOutcome.READY_TO_ACT || outcome == IgScreenOutcome.ALREADY_DONE) {
            _state.update { it.copy(hudTelemetry = "Suivi confirmé ✓ — Vérifier dans ${secs}s…") }
          }
          val step = minOf(500L, remainingMs)
          delay(step)
          remainingMs -= step
        }
        preVerifyBlockedUntilMs = 0L
        if (_state.value.isRunning && !_state.value.isPaused) {
          emitImmediateDomScan()
        }
      }
    } else {
      appContext?.let { AutomationConfig.bringPrTurboToFront(it) }
    }
  }

  fun onReturnedToBrowser() {
    val s = _state.value
    if (!s.isRunning || s.isPaused) return
    if (s.pendingTask?.useInBrowser == false &&
      (s.phase == AutomationPhase.RETURNING_TO_BROWSER || s.phase == AutomationPhase.OPENING_IG_LITE || s.phase == AutomationPhase.ACTING_IN_IG_LITE)
    ) {
      verifyAttemptsForCurrentTask = 0
      _state.update {
        it.copy(pendingTask = null, phase = AutomationPhase.VERIFYING_TASK, hudTelemetry = "Retour navigateur → Vérification rapide")
      }
      emitImmediateDomScan()
    }
  }

  fun notifyWatchdogPulse() {
    val s = _state.value
    if (s.isRunning && !s.isPaused && s.pendingTask == null && domLoopJob?.isActive != true) {
      startDomLoop()
    }
  }

  fun triggerUserAlert(alert: PageAlertType, detail: String) {
    if (_state.value.activeAlert == alert && _state.value.isPaused) return
    domLoopJob?.cancel()
    igWebLoopJob?.cancel()
    _state.update {
      it.copy(
        isPaused = true,
        activeAlert = alert,
        alertDetail = detail,
        phase = AutomationPhase.WAITING_FOR_USER,
        hudTelemetry = alert.label,
      )
    }
    log(LogLevel.WARNING, "${alert.label} — mise en pause auto", details = detail, category = LogCategory.ANTI_BOT)
  }

  private fun handleNoTaskTick(explicitEmpty: Boolean) {
    noTaskIdleTicks++
    // Higher threshold cuts redundant PR Social full-page reloads and mobile data burn drastically
    val threshold = if (explicitEmpty) 4 else 18
    if (noTaskIdleTicks < threshold) return
    noTaskIdleTicks = 0
    val s = _state.value
    log(LogLevel.INFO, "Actualisation ${s.activeSite.label} (attente tâches)", category = LogCategory.WEB)
    _browserCommands.tryEmit(BrowserCommand.Reload)
  }

  private fun scheduleReverifyCountdown(detectedSec: Int, handle: String) {
    val waitMs = if (_state.value.useCustomTimingsMs) {
      maxOf(detectedSec * 1_000L, _state.value.effectiveReverifyDelayMs)
    } else {
      val baseSec = maxOf(detectedSec, _state.value.reverifyDelaySec)
      maxOf((baseSec * 1_000L) + (reverifyAttempts - 1) * 1_000L, 2_000L)
    }
    lastReverifyAllowedAtMs = System.currentTimeMillis() + waitMs
    log(
      LogLevel.INFO,
      "Un peu trop vite — pause ${(waitMs / 1000)}s avant Revérifier (${reverifyAttempts}/3)",
      details = handle.ifBlank { null },
      category = LogCategory.ANTI_BOT,
    )
    _state.update {
      it.copy(
        phase = AutomationPhase.VERIFYING_TASK,
        hudTelemetry = "Trop vite — Revérifier dans ${waitMs / 1000}s…",
      )
    }
    reverifyCooldownJob?.cancel()
    reverifyCooldownJob = scope.launch {
      var remainingMs = waitMs
      while (remainingMs > 0L && _state.value.isRunning && !_state.value.isPaused) {
        val secLeft = ((remainingMs + 999L) / 1_000L).toInt().coerceAtLeast(1)
        _state.update { it.copy(hudTelemetry = "Trop vite — Revérifier dans ${secLeft}s…") }
        val step = minOf(1_000L, remainingMs)
        delay(step)
        remainingMs -= step
      }
      if (_state.value.isRunning && !_state.value.isPaused) {
        lastReverifyAllowedAtMs = 0L
        allowClickReverifyNow = true
        waitingForVerifyOutcome = false
        _state.update { it.copy(hudTelemetry = "Relance Revérifier…") }
        emitImmediateDomScan()
      }
    }
  }

  private fun startLicenseHeartbeatLoop() {
    licenseHeartbeatJob?.cancel()
    if (!LicenseManager.isSupabaseConfigured()) return
    licenseHeartbeatJob = scope.launch {
      while (_state.value.isRunning) {
        val s = _state.value
        val mt = s.myTasksSnapshot
        val allowed = LicenseManager.verifyOnline(
          follows = s.followsDone,
          likes = s.likesDone,
          totalTasks = s.totalCompletedTasks,
          earningsUsd = maxOf(s.reportedEarningsUsd, mt.lifetimeEarningsUsd),
          initialCheck = false,
          todayEarningsUsd = mt.todayEarningsUsd,
          last30DaysEarningsUsd = mt.last30DaysEarningsUsd,
          lifetimeEarningsUsd = mt.lifetimeEarningsUsd,
          verifyingCount = mt.verifyingCount,
          paidCount = mt.paidCount,
          rejectedCount = mt.rejectedCount,
          hasActiveWork = s.isRunning && !s.isPaused && s.phase != AutomationPhase.COOLING_DOWN,
        )
        if (!allowed) {
          stopAutomation("Accès bloqué par le serveur (mise à jour, ban ou désactivation)")
          return@launch
        }
        delay(120_000L)
      }
    }
  }

  private fun startMyTasksUnblockRecovery() {
    if (isRecoveringInProgressTask) return
    val s = _state.value
    if (!s.isRunning || s.isPaused || s.activeSite != TaskSite.PR_SOCIAL) return
    isRecoveringInProgressTask = true
    shouldCancelCurrentModal = false
    waitingForVerifyOutcome = false
    allowClickReverifyNow = false
    _state.update {
      it.copy(
        phase = AutomationPhase.SCANNING_BROWSER,
        hudTelemetry = "Déblocage « tâche en cours » via Mes tâches…",
      )
    }
    log(LogLevel.WARNING, "Blocage « Vous avez une tâche en cours » → ouverture Mes tâches pour libérer", category = LogCategory.WEB)
    _browserCommands.tryEmit(BrowserCommand.LoadUrl("https://pr.social/my-tasks"))
    myTasksRecoveryJob?.cancel()
    myTasksRecoveryJob = scope.launch {
      delay(10_500L)
      if (isRecoveringInProgressTask) {
        finishMyTasksUnblockRecovery("Délai atteint → retour tâches")
      }
    }
  }

  private fun finishMyTasksUnblockRecovery(reason: String) {
    myTasksRecoveryJob?.cancel()
    myTasksRecoveryJob = null
    if (!isRecoveringInProgressTask) return
    isRecoveringInProgressTask = false
    inProgressConflictCount = 0
    lastInProgressConflictAtMs = 0L
    shouldCancelCurrentModal = false
    allowVerifyForCurrentTask = false
    cancelWaitingTicks = 0
    noTaskIdleTicks = 0
    _state.update {
      it.copy(
        phase = AutomationPhase.SCANNING_BROWSER,
        hudTelemetry = "$reason → retour PR Social",
      )
    }
    log(LogLevel.SUCCESS, "Mes tâches : $reason", category = LogCategory.WEB)
    if (_state.value.isRunning && !_state.value.isPaused) {
      _browserCommands.tryEmit(BrowserCommand.LoadUrl(TaskSite.PR_SOCIAL.tasksUrl))
    }
  }

  private fun emitImmediateDomScan() {
    val s = _state.value
    if (!s.isRunning || s.isPaused || s.pendingTask != null || s.isPageLoading || s.activeAlert != PageAlertType.NONE) return
    val stepCooldown = if (s.useCustomTimingsMs) {
      (s.timings.domClickDelayMs * 2L).coerceAtLeast(0L)
    } else {
      (s.timings.domClickDelayMs * 2L).coerceIn(300L, 1_800L)
    }
    if (isRecoveringInProgressTask) {
      if (s.currentUrl.contains("/my-tasks", ignoreCase = true)) {
        _browserCommands.tryEmit(BrowserCommand.InjectRawPrJs(BrowserTaskEngine.buildMyTasksUnblockScript(stepCooldown)))
      }
      return
    }
    val now = System.currentTimeMillis()
    if (preVerifyBlockedUntilMs > 0L && now < preVerifyBlockedUntilMs) return
    if (lastReverifyAllowedAtMs > 0L && now < lastReverifyAllowedAtMs) return
    _browserCommands.tryEmit(
      BrowserCommand.InjectDomScan(
        site = s.activeSite,
        phaseName = s.phase.name,
        allowOpenTask = s.phase == AutomationPhase.SCANNING_BROWSER && !shouldCancelCurrentModal && !waitingForVerifyOutcome,
        allowClickVerify = s.phase == AutomationPhase.VERIFYING_TASK && allowVerifyForCurrentTask && !shouldCancelCurrentModal,
        allowClickNext = s.phase == AutomationPhase.NEXT_TASK && !shouldCancelCurrentModal,
        skipComments = s.skipComments,
        skippedHandlesJson = currentSkippedHandlesJson(),
        stepCooldownMs = stepCooldown,
        allowCancelTask = shouldCancelCurrentModal,
        allowClickReverify = allowClickReverifyNow,
        waitingForVerifyOutcome = waitingForVerifyOutcome,
        followOnly = s.followOnlyMode,
        directTurboVerify = s.directTurboVerify,
      ),
    )
  }

  private fun startDomLoop() {
    domLoopJob?.cancel()
    domLoopJob = scope.launch {
      while (_state.value.isRunning && !_state.value.isPaused) {
        val s = _state.value
        if (s.pendingTask == null && !s.isPageLoading && s.activeAlert == PageAlertType.NONE) {
          when (s.phase) {
            AutomationPhase.SCANNING_BROWSER,
            AutomationPhase.VERIFYING_TASK,
            AutomationPhase.NEXT_TASK,
            -> emitImmediateDomScan()
            AutomationPhase.RETURNING_TO_BROWSER -> {
              _state.update { it.copy(phase = AutomationPhase.VERIFYING_TASK) }
              emitImmediateDomScan()
            }
            else -> Unit
          }
        }
        val minScan = if (s.useCustomTimingsMs) 16L else 100L
        val safeScanInterval = PrTurboSpeedEngine.applyJitter(s.timings.domScanIntervalMs, s.timings.jitterPercent).coerceAtLeast(minScan)
        delay(safeScanInterval)
      }
    }
  }

  private fun recordTaskTimestamp(nowMs: Long) {
    completedTimestampsMs.addLast(nowMs)
    pruneHourlyWindow(nowMs)
    _state.update {
      it.copy(
        tasksInLastHour = completedTimestampsMs.size,
        tasksInCurrentCycle = it.tasksInCurrentCycle + 1,
      )
    }
  }

  private fun pruneHourlyWindow(nowMs: Long) {
    val cutoff = nowMs - 3_600_000L
    while (completedTimestampsMs.isNotEmpty() && completedTimestampsMs.first() < cutoff) {
      completedTimestampsMs.removeFirst()
    }
  }

  private fun isHourlyCapReached(nowMs: Long): Boolean {
    pruneHourlyWindow(nowMs)
    return completedTimestampsMs.size >= _state.value.maxTasksPerHour
  }

  private fun startCooldownWaitMs(
    reason: String = "Pause de sécurité",
    durationMs: Long = 60_000L,
    resetCycleAfter: Boolean = false,
  ) {
    if (durationMs <= 0L) {
      _state.update {
        it.copy(
          cooldownRemainingSec = 0,
          tasksInCurrentCycle = if (resetCycleAfter) 0 else it.tasksInCurrentCycle,
          phase = AutomationPhase.SCANNING_BROWSER,
          hudTelemetry = "Pause 0 ms → cycle suivant immédiat",
        )
      }
      log(LogLevel.INFO, "$reason (0 ms — reprise immédiate)", category = LogCategory.SYSTEM)
      return
    }
    if (cooldownJob?.isActive == true) return
    val initialSec = ((durationMs + 999L) / 1_000L).toInt().coerceAtLeast(1)
    _state.update {
      it.copy(
        phase = AutomationPhase.COOLING_DOWN,
        cooldownRemainingSec = initialSec,
        hudTelemetry = reason,
      )
    }
    log(LogLevel.INFO, reason, category = LogCategory.SYSTEM)
    cooldownJob = scope.launch {
      var remainingMs = durationMs
      val inspectDuringWait = durationMs >= 20_000L && _state.value.activeSite == TaskSite.PR_SOCIAL
      if (inspectDuringWait) {
        isInspectingMyTasksStats = true
        delay(1_200L)
        if (_state.value.isRunning && !_state.value.isPaused && isInspectingMyTasksStats) {
          log(LogLevel.INFO, "Pause active → vérification automatique de Mes tâches…", category = LogCategory.WEB)
          _browserCommands.tryEmit(BrowserCommand.LoadUrl(PrSocialMyTasksParser.PR_MY_TASKS_URL))
        }
      }
      while (remainingMs > 0L && _state.value.isRunning && !_state.value.isPaused) {
        val remSec = ((remainingMs + 999L) / 1_000L).toInt().coerceAtLeast(1)
        val mm = remSec / 60
        val ss = remSec % 60
        val mt = _state.value.myTasksSnapshot
        val mtTag = if (mt.hasData) " • ${mt.verifyingCount} vérif. / ${mt.paidCount} payées" else ""
        _state.update {
          it.copy(
            cooldownRemainingSec = remSec,
            hudTelemetry = String.format("Pause • reprise %02d:%02d%s", mm, ss, mtTag),
          )
        }
        val step = minOf(1_000L, remainingMs)
        delay(step)
        remainingMs -= step
      }
      isInspectingMyTasksStats = false
      if (_state.value.isRunning && !_state.value.isPaused) {
        _state.update {
          it.copy(
            cooldownRemainingSec = 0,
            tasksInCurrentCycle = if (resetCycleAfter) 0 else it.tasksInCurrentCycle,
            phase = AutomationPhase.SCANNING_BROWSER,
            hudTelemetry = "Fin de pause — reprise rapide",
          )
        }
        if (inspectDuringWait) {
          _browserCommands.tryEmit(BrowserCommand.LoadUrl(TaskSite.PR_SOCIAL.tasksUrl))
        }
        log(LogLevel.SUCCESS, "Fin de pause — reprise automatique du cycle", category = LogCategory.SYSTEM)
      }
    }
  }

  fun dismissDonationPopup() {
    _state.update { it.copy(shouldShowDonationPopup = false) }
  }

  fun resetStats() {
    completedTimestampsMs.clear()
    synchronized(skippedHandlesUntilMs) { skippedHandlesUntilMs.clear() }
    lastPersistedBalanceUsd = -1.0
    lastLoggedBalanceUsd = -1.0
    currentTaskRewardUsd = 0.0
    currentTaskRewardCounted = false
    dataBlockedCounter.set(0)
    _state.update {
      it.copy(
        followsDone = 0,
        likesDone = 0,
        alreadyDoneSkipped = 0,
        nonIgBlockedCount = 0,
        errorsCount = 0,
        webViewRecoveriesCount = 0,
        tasksInLastHour = 0,
        tasksInCurrentCycle = 0,
        dataRequestsBlockedCount = 0,
        liveBalanceUsd = -1.0,
        verifiedRewardsUsd = 0.0,
      )
    }
    scope.launch {
      runCatching {
        repository?.resetStats()
        repository?.saveLiveBalanceUsd(-1.0)
        repository?.saveVerifiedRewardsUsd(0.0)
      }
    }
    log(LogLevel.INFO, "Compteurs réinitialisés", category = LogCategory.SYSTEM)
  }

  fun refreshCrashReports() = refreshCrashReportsInternal()

  fun clearCrashReports() {
    CrashLogStore.clearAllReports()
    refreshCrashReportsInternal()
    log(LogLevel.INFO, "Historique des crashs vidé", category = LogCategory.CRASH)
  }

  fun clearLogs() {
    CrashLogStore.clearSessionLog()
    _state.update { it.copy(logs = emptyList()) }
  }

  fun incrementError(message: String, details: String? = null, category: LogCategory = LogCategory.SYSTEM) {
    _state.update { it.copy(errorsCount = it.errorsCount + 1) }
    persistStats()
    log(LogLevel.ERROR, message, details = details, category = category)
  }

  fun log(
    level: LogLevel,
    message: String,
    details: String? = null,
    category: LogCategory = LogCategory.SYSTEM,
  ) {
    val now = System.currentTimeMillis()
    val entry = AutomationLogEntry(
      id = logCounter.getAndIncrement(),
      timestampMs = now,
      level = level,
      category = category,
      message = BrowserTaskEngine.normalizeCompactText(message, 220),
      details = details?.let { BrowserTaskEngine.normalizeCompactText(it, 260) },
    )
    CrashLogStore.addBreadcrumb("${category.name}:${level.name}", entry.message)
    CrashLogStore.appendSessionLine(level, category, entry.message, entry.details)
    _state.update { current ->
      val next = ArrayList<AutomationLogEntry>(minOf(current.logs.size + 1, MAX_LOGS))
      next.add(entry)
      next.addAll(current.logs.take(MAX_LOGS - 1))
      current.copy(logs = next)
    }
  }

  fun buildFullDiagnosticReport(): String = buildString {
    val s = _state.value
    appendLine("=== DIAGNOSTIC PR-TURBO ===")
    appendLine("Version: ${AutomationConfig.appDisplayTitle()}")
    appendLine("Android: ${s.androidRelease} (API ${s.androidSdkInt})")
    appendLine("Mode IG: ${s.activeInstagramPackageLabel} (embedded=${s.useEmbeddedInstagram})")
    appendLine("Hôte IG: ${s.igHostDebugStatus} • Foreground=${s.isAppInForeground} • Debug=${s.debugLoggingEnabled}")
    appendLine("Site actif: ${s.activeSite.label} • Mode: ${s.siteMode.label}")
    appendLine("URL Tâches: ${s.currentUrl} (loading=${s.isPageLoading}, prog=${s.pageProgress}%)")
    appendLine("URL Instagram: ${s.igCurrentUrl} (loading=${s.isIgPageLoading}, prog=${s.igPageProgress}%, dataSaver=${s.dataSaverEnabled})")
    appendLine("Pending IG: ${s.pendingTask?.let { "${it.actionType.name} ${it.url} (${System.currentTimeMillis() - it.startedAtMs}ms)" } ?: "aucun"}")
    appendLine("Vitesse: ${s.speedPercent}% (${s.timings.modeLabel}) • Jitter: ${s.humanJitterEnabled} • Plafond/h: ${s.maxTasksPerHour}")
    appendLine("Stats: Follow=${s.followsDone}, Like=${s.likesDone}, Déjà faits=${s.alreadyDoneSkipped}, Non-IG=${s.nonIgBlockedCount}, Err=${s.errorsCount}, Recoveries=${s.webViewRecoveriesCount}")
    appendLine("Crashs enregistrés: ${s.crashReports.size}")
    if (s.crashReports.isNotEmpty()) {
      appendLine("\n--- DERNIER CRASH ---")
      appendLine(CrashLogStore.formatSingleReport(s.crashReports.first()))
    }
    appendLine("\n--- JOURNAL RÉCENT (${s.logs.size}) ---")
    s.logs.take(250).forEach { e ->
      appendLine("[${CrashLogStore.formatTime(e.timestampMs)}][${e.level.name}][${e.category.shortLabel}] ${e.message}${if (!e.details.isNullOrBlank()) " | ${e.details}" else ""}")
    }
  }

  private fun refreshCrashReportsInternal() {
    val reports = CrashLogStore.loadAllReports()
    _state.update { it.copy(crashReports = reports) }
  }

  private fun persistPreferences() {
    val s = _state.value
    scope.launch {
      runCatching {
        repository?.savePreferences(
          PersistedSettings(
            siteMode = s.siteMode,
            speedPercent = s.speedPercent,
            fastRecognitionEnabled = s.fastRecognitionEnabled,
            useCustomTimingsMs = s.useCustomTimingsMs,
            customTimingsMs = s.customTimingsMs,
            customization = s.customization,
            humanJitterEnabled = s.humanJitterEnabled,
            autoSwitchOnNoTasks = s.autoSwitchOnNoTasks,
            skipComments = s.skipComments,
            followOnlyMode = s.followOnlyMode,
            directTurboVerify = s.directTurboVerify,
            keepScreenOn = s.keepScreenOn,
            cycleBreakEnabled = s.cycleBreakEnabled,
            cycleMaxTasks = s.cycleMaxTasks,
            cycleBreakMinutes = s.cycleBreakMinutes,
            preVerifyDelaySec = s.preVerifyDelaySec,
            reverifyDelaySec = s.reverifyDelaySec,
            igTimeoutSec = s.igTimeoutSec,
            strictStayOnIg = s.strictStayOnIg,
            visualColorCheckEnabled = s.visualColorCheckEnabled,
            dataSaverEnabled = s.dataSaverEnabled,
            debugLoggingEnabled = s.debugLoggingEnabled,
            useEmbeddedInstagram = s.useEmbeddedInstagram,
            preferIgLite = s.preferIgLite,
            maxTasksPerHour = s.maxTasksPerHour,
            showOverlayWhenIdle = s.showOverlayWhenIdle,
            hideOverlayInsideApp = s.hideOverlayInsideApp,
          ),
        )
      }.onFailure { err -> CrashLogStore.recordThrowable("SAVE_PREFS", err) }
    }
  }

  private fun persistStats() {
    val s = _state.value
    scope.launch {
      runCatching {
        repository?.saveStats(
          follows = s.followsDone,
          likes = s.likesDone,
          skipped = s.alreadyDoneSkipped,
          nonIgBlocked = s.nonIgBlockedCount,
          errors = s.errorsCount,
        )
      }.onFailure { err -> CrashLogStore.recordThrowable("SAVE_STATS", err) }
    }
  }

  private fun syncKeepAlive() {
    val ctx = appContext ?: return
    KeepAliveForegroundService.syncWithState(ctx, _state.value)
  }
}
