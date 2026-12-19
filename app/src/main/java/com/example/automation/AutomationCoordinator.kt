package com.example.automation

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

object AutomationCoordinator {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

  private val _state = MutableStateFlow(AutomationState())
  val state: StateFlow<AutomationState> = _state.asStateFlow()

  val recentVideoMemory = RecentVideoMemory(maxEntries = 300)
  private val hourlyLikeTimestamps = mutableListOf<Long>()
  private var likesSinceLastBreak = 0
  private var nextBreakThresholdLikes = 18

  private var appContext: Context? = null
  private var repository: AutomationRepository? = null
  private var serviceBridge: ServiceControlBridge? = null
  private var nextLogId = 1L
  private var initialized = false

  interface ServiceControlBridge {
    fun onStartRequested()
    fun onPauseToggled(paused: Boolean)
    fun onStopRequested()
    fun onOpenAFreeRequested()
    fun onRefreshOverlayRequested()
    fun onWatchdogPulse()
  }

  fun init(context: Context) {
    val appCtx = context.applicationContext
    appContext = appCtx
    refreshDeviceEnvironment(appCtx)
    if (initialized) return
    initialized = true
    val repo = AutomationRepository(appCtx)
    repository = repo
    scope.launch {
      val saved = repo.settingsFlow.first()
      recentVideoMemory.restore(saved.rememberedVideos)
      val nextOpenCount = saved.appOpenCount + 1
      repo.incrementAppOpenCount(nextOpenCount)
      val now = System.currentTimeMillis()
      val cooldownElapsed = (now - saved.lastDonationPopupAtMs) >= 6L * 60L * 60L * 1000L
      val triggerOnLaunch =
        !_state.value.isRunning &&
          ((nextOpenCount == 2 && saved.lastDonationPopupAtMs == 0L) ||
            (nextOpenCount >= 3 && nextOpenCount % 3 == 0 && cooldownElapsed))
      _state.update {
        it.copy(
          likesCount = saved.likesCount,
          alreadyLikedSkippedCount = saved.alreadyLikedSkippedCount,
          scrollsCount = saved.scrollsCount,
          failedVerifyCount = saved.failedVerifyCount,
          knownLikedMemorySize = recentVideoMemory.size(),
          likeTargetLimit = saved.likeTargetLimit,
          likeButtonXRatio = saved.likeButtonXRatio,
          likeButtonYRatio = saved.likeButtonYRatio,
          autoDetectHeartPosition = saved.autoDetectHeartPosition,
          autoRefreshOnStuck = saved.autoRefreshOnStuck,
          antiDuplicateEnabled = saved.antiDuplicateEnabled,
          showOverlayWhenIdle = saved.showOverlayWhenIdle,
          ocrEnabled = if (it.isOcrSupportedOnDevice) saved.ocrEnabled else false,
          humanModeEnabled = saved.humanModeEnabled,
          antiDetectionConfig = saved.antiDetectionConfig,
          powerLevelPercent = saved.powerLevelPercent,
          fastDetectionBoost = saved.fastDetectionBoost,
          lastDonationPopupAtMs = saved.lastDonationPopupAtMs,
          shouldShowDonationPopup = triggerOnLaunch,
        )
      }
      nextBreakThresholdLikes = AntiDetectionEngine.nextBreakThreshold(saved.antiDetectionConfig)
    }
  }

  fun refreshDeviceEnvironment(context: Context) {
    val appCtx = context.applicationContext
    val afreePkg = AutomationConfig.findAFreePackage(appCtx)
    val hw = PerformanceEngine.detectDeviceHardware(appCtx)
    _state.update { cur ->
      cur.copy(
        isAFreeInstalled = afreePkg != null,
        afreePackageName = afreePkg ?: AutomationConfig.AFREE_DEFAULT_PACKAGE,
        cpuCores = hw.cpuCores,
        totalRamGb = hw.totalRamGb,
        isLowRamDevice = hw.isLowRamDevice,
      )
    }
  }

  fun attachService(bridge: ServiceControlBridge) {
    serviceBridge = bridge
    _state.update {
      it.copy(
        isAccessibilityEnabled = true,
        isServiceConnected = true,
      )
    }
    log(LogLevel.INFO, "Service A-Easy-Bot connecté (${AutomationConfig.androidCompatibilitySummary()}).")
    syncKeepAliveService()
  }

  fun detachService() {
    serviceBridge = null
    _state.update {
      it.copy(
        isAccessibilityEnabled = false,
        isServiceConnected = false,
        isRunning = false,
        isPaused = false,
        phase = AutomationPhase.IDLE,
      )
    }
    syncKeepAliveService()
  }

  fun setAccessibilityEnabled(enabled: Boolean) {
    _state.update {
      it.copy(
        isAccessibilityEnabled = enabled,
        isServiceConnected = if (!enabled) false else (serviceBridge != null),
      )
    }
    syncKeepAliveService()
  }

  fun updateServiceCapabilities(
    canRetrieveWindowContent: Boolean,
    canPerformGestures: Boolean,
    canTakeScreenshot: Boolean,
  ) {
    _state.update {
      it.copy(
        canRetrieveWindowContent = canRetrieveWindowContent,
        canPerformGestures = canPerformGestures,
        canTakeScreenshotCapability = canTakeScreenshot,
      )
    }
  }

  fun setOverlayPermissionGranted(granted: Boolean) {
    val changed = _state.value.isOverlayPermissionGranted != granted
    _state.update { it.copy(isOverlayPermissionGranted = granted) }
    if (changed) serviceBridge?.onRefreshOverlayRequested()
  }

  fun setNotificationPermissionGranted(granted: Boolean) {
    _state.update { it.copy(isNotificationPermissionGranted = granted) }
  }

  fun setBatteryOptimizationIgnored(ignored: Boolean) {
    _state.update { it.copy(isBatteryOptimizationIgnored = ignored) }
  }

  fun setKeepAliveServiceActive(active: Boolean) {
    _state.update { it.copy(isKeepAliveServiceActive = active) }
  }

  fun refreshOverlay() {
    serviceBridge?.onRefreshOverlayRequested()
    syncKeepAliveService()
  }

  fun notifyWatchdogPulse() {
    serviceBridge?.onWatchdogPulse()
  }

  fun closeOverlayFromHud() {
    _state.update { it.copy(isHudClosedByUser = true, showOverlayWhenIdle = false) }
    persistPreferences()
    serviceBridge?.onRefreshOverlayRequested()
    syncKeepAliveService()
    log(LogLevel.INFO, "Fenêtre flottante fermée (réactivable depuis l'accueil).")
  }

  fun reopenOverlayFromDashboard() {
    _state.update { it.copy(isHudClosedByUser = false, showOverlayWhenIdle = true) }
    persistPreferences()
    serviceBridge?.onRefreshOverlayRequested()
    syncKeepAliveService()
  }

  fun startAutomation() {
    val current = _state.value
    if (!current.isAccessibilityEnabled) {
      log(LogLevel.WARNING, "Activez d'abord le service d'accessibilité A-Easy-Bot.")
      return
    }
    val bridge = serviceBridge
    if (bridge == null) {
      _state.update {
        it.copy(
          isRunning = false,
          isPaused = false,
          isServiceConnected = false,
          phase = AutomationPhase.ERROR,
        )
      }
      log(LogLevel.ERROR, "Service non lié — désactivez puis réactivez A-Easy-Bot dans Accessibilité.")
      return
    }
    likesSinceLastBreak = 0
    nextBreakThresholdLikes = AntiDetectionEngine.nextBreakThreshold(_state.value.antiDetectionConfig)
    _state.update {
      it.copy(
        isRunning = true,
        isPaused = false,
        isServiceConnected = true,
        isHudClosedByUser = false,
        cooldownRemainingSec = 0,
        lastCooldownReason = null,
        diagnosticTickCount = 0L,
        phase = AutomationPhase.OPENING_AFREE,
      )
    }
    log(LogLevel.INFO, "Démarrage A-Easy-Bot → ouverture d'AFree Shorts.")
    syncKeepAliveService()
    bridge.onStartRequested()
  }

  fun togglePause() {
    val current = _state.value
    if (!current.isRunning) {
      startAutomation()
      return
    }
    val nextPaused = !current.isPaused
    _state.update {
      it.copy(
        isPaused = nextPaused,
        phase = if (nextPaused) AutomationPhase.PAUSED else AutomationPhase.ANALYZING_VIDEO,
      )
    }
    log(LogLevel.INFO, if (nextPaused) "Bot mis en pause." else "Reprise de l'auto-like AFree.")
    serviceBridge?.onPauseToggled(nextPaused)
  }

  fun pauseForTargetReached() {
    _state.update {
      it.copy(
        isPaused = true,
        phase = AutomationPhase.TARGET_REACHED,
      )
    }
    log(LogLevel.SUCCESS, "Objectif de ${_state.value.likeTargetLimit} likes atteint — bot en pause.")
    serviceBridge?.onPauseToggled(true)
  }

  fun stopAutomation() {
    val now = System.currentTimeMillis()
    _state.update { cur ->
      val canPop =
        cur.likesCount >= 25 &&
          (cur.lastDonationPopupAtMs == 0L || (now - cur.lastDonationPopupAtMs) >= 6L * 60L * 60L * 1000L)
      cur.copy(
        isRunning = false,
        isPaused = false,
        cooldownRemainingSec = 0,
        lastCooldownReason = null,
        phase = AutomationPhase.IDLE,
        shouldShowDonationPopup = cur.shouldShowDonationPopup || canPop,
      )
    }
    log(LogLevel.INFO, "Bot arrêté.")
    syncKeepAliveService()
    serviceBridge?.onStopRequested()
  }

  fun openAFreeNow() {
    val bridge = serviceBridge
    if (bridge != null) {
      bridge.onOpenAFreeRequested()
    } else {
      appContext?.let { AutomationConfig.launchAFree(it, _state.value.afreePackageName) }
    }
  }

  fun showDonationPopupNow() {
    _state.update { it.copy(shouldShowDonationPopup = true) }
  }

  fun dismissDonationPopup() {
    val now = System.currentTimeMillis()
    _state.update { it.copy(shouldShowDonationPopup = false, lastDonationPopupAtMs = now) }
    scope.launch { repository?.saveLastDonationPopupAt(now) }
  }

  fun updatePhase(phase: AutomationPhase) {
    _state.update { it.copy(phase = phase) }
  }

  fun updateHeartObservation(
    status: HeartColorStatus,
    orangeRatio: Float,
    signature: String?,
  ) {
    _state.update {
      it.copy(
        lastHeartStatus = status,
        lastHeartOrangeRatio = orangeRatio,
        lastDetectedSignature = signature ?: it.lastDetectedSignature,
      )
    }
  }

  fun updateAutoDetectedHeart(
    xRatio: Float,
    yRatio: Float,
    stackCount: Int,
    sourceLabel: String,
  ) {
    val clampedX = xRatio.coerceIn(0.75f, 0.96f)
    val clampedY = yRatio.coerceIn(0.20f, 0.80f)
    val cur = _state.value
    val dx = cur.autoDetectedHeartXRatio?.let { kotlin.math.abs(it - clampedX) } ?: 1f
    val dy = cur.autoDetectedHeartYRatio?.let { kotlin.math.abs(it - clampedY) } ?: 1f
    if (dx < 0.008f && dy < 0.006f && cur.autoDetectStackCount == stackCount && cur.autoDetectSourceLabel == sourceLabel) {
      return
    }
    _state.update {
      it.copy(
        autoDetectedHeartXRatio = clampedX,
        autoDetectedHeartYRatio = clampedY,
        autoDetectStackCount = stackCount,
        autoDetectSourceLabel = sourceLabel,
      )
    }
  }

  fun clearAutoDetectedHeart(statusLabel: String = "En attente de scan") {
    _state.update {
      it.copy(
        autoDetectedHeartXRatio = null,
        autoDetectedHeartYRatio = null,
        autoDetectStackCount = 0,
        autoDetectSourceLabel = statusLabel,
      )
    }
  }

  fun updateDiagnostics(windowPkg: String, nodeCount: Int) {
    _state.update {
      it.copy(
        diagnosticWindowPkg = windowPkg.ifBlank { "Aucune" },
        diagnosticNodeCount = nodeCount,
        diagnosticTickCount = it.diagnosticTickCount + 1L,
      )
    }
  }

  fun updateReactionLatency(latencyMs: Long) {
    _state.update { it.copy(lastReactionLatencyMs = latencyMs.coerceAtLeast(1L)) }
  }

  fun recordLikeSuccess(signature: String?) {
    if (!signature.isNullOrBlank()) {
      recentVideoMemory.record(signature)
      val snap = recentVideoMemory.snapshot()
      scope.launch { repository?.saveRememberedVideos(snap) }
    }
    val now = System.currentTimeMillis()
    val hourlyCount: Int
    synchronized(hourlyLikeTimestamps) {
      hourlyLikeTimestamps.add(now)
      val pruned = AntiDetectionEngine.pruneHourlyWindow(hourlyLikeTimestamps, now)
      hourlyLikeTimestamps.clear()
      hourlyLikeTimestamps.addAll(pruned)
      hourlyCount = pruned.size
      likesSinceLastBreak++
    }
    _state.update {
      it.copy(
        likesCount = it.likesCount + 1,
        likesInLastHour = hourlyCount,
        knownLikedMemorySize = recentVideoMemory.size(),
      )
    }
    persistStats()
  }

  fun checkHourlyCapStatus(nowMs: Long = System.currentTimeMillis()): HourlyCapStatus {
    val pruned: List<Long>
    synchronized(hourlyLikeTimestamps) {
      pruned = AntiDetectionEngine.pruneHourlyWindow(hourlyLikeTimestamps, nowMs)
      hourlyLikeTimestamps.clear()
      hourlyLikeTimestamps.addAll(pruned)
    }
    val status = AntiDetectionEngine.checkHourlyCap(pruned, nowMs, _state.value.antiDetectionConfig)
    _state.update { it.copy(likesInLastHour = status.likesInWindow) }
    return status
  }

  fun consumeRestBreakIfDue(): RestBreakPlan? {
    val config = _state.value.antiDetectionConfig
    val plan =
      AntiDetectionEngine.computeRestBreakIfNeeded(
        likesSinceLastBreak = likesSinceLastBreak,
        nextThresholdLikes = nextBreakThresholdLikes,
        config = config,
      ) ?: return null
    likesSinceLastBreak = 0
    nextBreakThresholdLikes = plan.nextThresholdLikes
    _state.update { it.copy(restBreaksCount = it.restBreaksCount + 1) }
    return plan
  }

  fun recordNaturalSkip() {
    _state.update { it.copy(naturalSkipsCount = it.naturalSkipsCount + 1) }
  }

  fun updateCooldown(remainingSec: Int, reason: String?) {
    _state.update {
      it.copy(
        cooldownRemainingSec = remainingSec.coerceAtLeast(0),
        lastCooldownReason = if (remainingSec > 0) reason else null,
      )
    }
  }

  fun recordAlreadyLikedSkip(signature: String?) {
    if (!signature.isNullOrBlank()) {
      recentVideoMemory.record(signature)
    }
    _state.update {
      it.copy(
        alreadyLikedSkippedCount = it.alreadyLikedSkippedCount + 1,
        knownLikedMemorySize = recentVideoMemory.size(),
      )
    }
    persistStats()
  }

  fun recordScroll() {
    _state.update { it.copy(scrollsCount = it.scrollsCount + 1) }
    persistStats()
  }

  fun recordVerifyFailure() {
    _state.update { it.copy(failedVerifyCount = it.failedVerifyCount + 1) }
    persistStats()
  }

  fun updatePreferences(
    likeTargetLimit: Int = _state.value.likeTargetLimit,
    likeButtonXRatio: Float = _state.value.likeButtonXRatio,
    likeButtonYRatio: Float = _state.value.likeButtonYRatio,
    autoDetectHeartPosition: Boolean = _state.value.autoDetectHeartPosition,
    autoRefreshOnStuck: Boolean = _state.value.autoRefreshOnStuck,
    antiDuplicateEnabled: Boolean = _state.value.antiDuplicateEnabled,
    showOverlayWhenIdle: Boolean = _state.value.showOverlayWhenIdle,
    ocrEnabled: Boolean = _state.value.ocrEnabled,
    humanModeEnabled: Boolean = _state.value.humanModeEnabled,
    antiDetectionConfig: AntiDetectionConfig = _state.value.antiDetectionConfig,
    powerLevelPercent: Int = _state.value.powerLevelPercent,
    fastDetectionBoost: Boolean = _state.value.fastDetectionBoost,
  ) {
    val clampedPower =
      powerLevelPercent.coerceIn(PerformanceEngine.MIN_POWER_PERCENT, PerformanceEngine.MAX_POWER_PERCENT)
    val clampedAd =
      antiDetectionConfig.copy(
        maxLikesPerHour =
          antiDetectionConfig.maxLikesPerHour.coerceIn(
            AntiDetectionEngine.MIN_HOURLY_CAP,
            AntiDetectionEngine.MAX_HOURLY_CAP,
          ),
      )
    val previousLevel = _state.value.antiDetectionConfig.effectiveLevel
    _state.update {
      it.copy(
        likeTargetLimit = likeTargetLimit.coerceAtLeast(0),
        likeButtonXRatio = likeButtonXRatio.coerceIn(0.75f, 0.96f),
        likeButtonYRatio = likeButtonYRatio.coerceIn(0.20f, 0.80f),
        autoDetectHeartPosition = autoDetectHeartPosition,
        autoRefreshOnStuck = autoRefreshOnStuck,
        antiDuplicateEnabled = antiDuplicateEnabled,
        showOverlayWhenIdle = showOverlayWhenIdle,
        isHudClosedByUser = if (showOverlayWhenIdle) false else it.isHudClosedByUser,
        ocrEnabled = if (it.isOcrSupportedOnDevice) ocrEnabled else false,
        humanModeEnabled = clampedAd.enabled && humanModeEnabled,
        antiDetectionConfig = clampedAd,
        powerLevelPercent = clampedPower,
        fastDetectionBoost = fastDetectionBoost,
      )
    }
    if (clampedAd.effectiveLevel != previousLevel) {
      nextBreakThresholdLikes = AntiDetectionEngine.nextBreakThreshold(clampedAd)
    }
    persistPreferences()
  }

  fun resetCalibration() {
    updatePreferences(
      likeButtonXRatio = AFreeLikeEngine.DEFAULT_LIKE_X_RATIO,
      likeButtonYRatio = AFreeLikeEngine.DEFAULT_LIKE_Y_RATIO,
    )
    log(LogLevel.INFO, "Position du bouton cœur réinitialisée (91 %, 50 %).")
  }

  fun resetStats() {
    synchronized(hourlyLikeTimestamps) {
      hourlyLikeTimestamps.clear()
      likesSinceLastBreak = 0
    }
    _state.update {
      it.copy(
        likesCount = 0,
        alreadyLikedSkippedCount = 0,
        naturalSkipsCount = 0,
        restBreaksCount = 0,
        likesInLastHour = 0,
        scrollsCount = 0,
        failedVerifyCount = 0,
      )
    }
    scope.launch { repository?.resetStats() }
    log(LogLevel.INFO, "Compteurs réinitialisés.")
  }

  fun clearVideoMemory() {
    recentVideoMemory.clear()
    _state.update { it.copy(knownLikedMemorySize = 0) }
    scope.launch { repository?.clearRememberedVideos() }
    log(LogLevel.INFO, "Mémoire des vidéos déjà likées vidée.")
  }

  fun log(level: LogLevel, message: String) {
    val now = System.currentTimeMillis()
    _state.update { state ->
      val latest = state.logs.firstOrNull()
      if (latest != null && latest.message == message && (now - latest.timestampMs) < 3_500L) {
        state.copy(hudTelemetry = message)
      } else {
        val entry =
          AutomationLogEntry(
            id = nextLogId++,
            timestampMs = now,
            level = level,
            message = message,
          )
        val updated = (listOf(entry) + state.logs).take(250)
        state.copy(logs = updated, hudTelemetry = message)
      }
    }
  }

  fun clearLogs() {
    _state.update { it.copy(logs = emptyList()) }
    log(LogLevel.INFO, "Journal vidé.")
  }

  fun buildDiagnosticReport(): String {
    val s = _state.value
    val fmt = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault())
    return buildString {
      appendLine("=== DIAGNOSTIC ${AutomationConfig.appDisplayTitle()} ===")
      appendLine("Android: ${s.androidRelease} (API ${s.androidSdkInt}) • ${s.formattedHardwareSummary}")
      appendLine("AFree installé: ${s.isAFreeInstalled} (${s.afreePackageName})")
      appendLine("Accessibilité: ${s.isAccessibilityEnabled} • Service lié: ${s.isServiceConnected}")
      appendLine("Capture écran: ${s.canTakeScreenshotCapability} • Gestes: ${s.canPerformGestures} • OCR: ${s.effectiveOcrEnabled}")
      appendLine("Overlay: ${s.isOverlayPermissionGranted} • Batterie libre: ${s.isBatteryOptimizationIgnored}")
      val autoPos =
        if (s.autoDetectedHeartXRatio != null && s.autoDetectedHeartYRatio != null) {
          "X=${(s.autoDetectedHeartXRatio * 100).toInt()}%, Y=${(s.autoDetectedHeartYRatio * 100).toInt()}% (${s.autoDetectSourceLabel})"
        } else {
          "en attente de scan"
        }
      appendLine("Détection cœur: auto=${s.autoDetectHeartPosition} • $autoPos • manuel=X=${(s.likeButtonXRatio * 100).toInt()}%, Y=${(s.likeButtonYRatio * 100).toInt()}%")
      appendLine("Puissance: ${s.powerLevelPercent}% (${s.performanceProfile.modeLabel}) • Boost: ${s.fastDetectionBoost}")
      appendLine("Anti-détection: ${s.antiDetectionConfig.effectiveLevel.label} (${s.stealthScore.scorePercent}% ${s.stealthScore.label}) • 1h=${s.likesInLastHour}/${s.antiDetectionConfig.maxLikesPerHour} • sauts=${s.naturalSkipsCount} • pauses=${s.restBreaksCount}")
      appendLine("Stats: likés=${s.likesCount}, déjàLikés=${s.alreadyLikedSkippedCount}, scrolls=${s.scrollsCount}, échecsVérif=${s.failedVerifyCount}, mémoire=${s.knownLikedMemorySize}")
      appendLine("Dernier cœur: ${s.lastHeartStatus.label} (${(s.lastHeartOrangeRatio * 100).toInt()}% orange)")
      appendLine("=== JOURNAUX (${s.logs.size}) ===")
      s.logs.forEach { entry ->
        appendLine("[${fmt.format(java.util.Date(entry.timestampMs))}][${entry.level.name}] ${entry.message}")
      }
    }
  }

  private fun syncKeepAliveService() {
    val ctx = appContext ?: return
    KeepAliveForegroundService.syncWithState(ctx, _state.value)
  }

  private fun persistPreferences() {
    val s = _state.value
    scope.launch {
      repository?.savePreferences(
        likeTargetLimit = s.likeTargetLimit,
        likeButtonXRatio = s.likeButtonXRatio,
        likeButtonYRatio = s.likeButtonYRatio,
        autoDetectHeartPosition = s.autoDetectHeartPosition,
        autoRefreshOnStuck = s.autoRefreshOnStuck,
        antiDuplicateEnabled = s.antiDuplicateEnabled,
        showOverlayWhenIdle = s.showOverlayWhenIdle,
        ocrEnabled = s.ocrEnabled,
        humanModeEnabled = s.humanModeEnabled,
        antiDetectionConfig = s.antiDetectionConfig,
        powerLevelPercent = s.powerLevelPercent,
        fastDetectionBoost = s.fastDetectionBoost,
      )
    }
  }

  private fun persistStats() {
    val s = _state.value
    scope.launch {
      repository?.saveStats(
        likesCount = s.likesCount,
        alreadyLikedSkippedCount = s.alreadyLikedSkippedCount,
        scrollsCount = s.scrollsCount,
        failedVerifyCount = s.failedVerifyCount,
      )
    }
  }
}
