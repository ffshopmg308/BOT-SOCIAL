package com.example.afree

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.text.TextUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicLong

private data class VisitedVideoRecord(
  val baseKey: String,
  val thumbHash: String,
)

/**
 * Central lightweight state hub for A-Free-Bot.
 * Keeps fuzzy thumbnail-hash + metadata memory so Mode Vidéos opens every video cleanly top-to-bottom
 * and never loops back over an already-checked video.
 */
object AFreeCoordinator {
  private const val MAX_LOGS = 160
  private const val MAX_VISITED_VIDEOS = 220

  private val logCounter = AtomicLong(1L)
  private val likeTimestampsMs = ArrayDeque<Long>()
  private val visitedVideos = ArrayDeque<VisitedVideoRecord>()

  private val _state = MutableStateFlow(AFreeState())
  val state: StateFlow<AFreeState> = _state.asStateFlow()

  @Volatile private var prefs: AFreePreferences? = null
  @Volatile private var appContext: Context? = null
  @Volatile private var initialized = false

  fun init(context: Context) {
    val ctx = context.applicationContext
    appContext = ctx
    if (initialized) {
      refreshEnvironment(ctx)
      return
    }
    initialized = true
    val store = AFreePreferences(ctx)
    prefs = store
    _state.update {
      it.copy(
        mode = store.loadMode(),
        speedPercent = store.loadSpeedPercent(),
        showFloatingOverlay = store.loadShowOverlay(),
        maxLikesLimit = store.loadMaxLikes(),
        totalLikes = store.loadTotalLikes(),
        screenshotSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R,
      )
    }
    refreshEnvironment(ctx)
    log(
      LogKind.INFO,
      if (_state.value.afreeInstalled) "A-Free-Bot prêt — AFree détecté (${_state.value.afreePackage})"
      else "A-Free-Bot prêt — installe ou ouvre AFree",
    )
  }

  fun refreshEnvironment(context: Context? = appContext) {
    val ctx = context ?: return
    val detectedPkg = detectAfreePackage(ctx)
    val a11yEnabled = isAccessibilityEnabled(ctx, AFreeAccessibilityService::class.java)
    val overlayOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) Settings.canDrawOverlays(ctx) else true
    val batteryOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
      (ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager)
        ?.isIgnoringBatteryOptimizations(ctx.packageName) == true
    } else {
      true
    }
    _state.update {
      it.copy(
        afreeInstalled = detectedPkg != null,
        afreePackage = detectedPkg ?: AFreeBotEngine.DEFAULT_AFREE_PACKAGE,
        accessibilityEnabled = a11yEnabled,
        overlayPermissionGranted = overlayOk,
        batteryOptimizationIgnored = batteryOk,
        screenshotSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R,
      )
    }
  }

  private fun detectAfreePackage(ctx: Context): String? {
    val pm = ctx.packageManager
    val direct = runCatching { pm.getPackageInfo(AFreeBotEngine.DEFAULT_AFREE_PACKAGE, 0) }.getOrNull()
    if (direct != null) return AFreeBotEngine.DEFAULT_AFREE_PACKAGE

    return runCatching {
      val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
      val list = pm.queryIntentActivities(intent, 0)
      list.firstOrNull { ri ->
        val pkg = ri.activityInfo.packageName.lowercase()
        val lbl = ri.loadLabel(pm).toString().lowercase()
        !pkg.contains("afreebot") && (pkg.contains("afree") || lbl == "afree" || lbl.contains("afree"))
      }?.activityInfo?.packageName
    }.getOrNull()
  }

  private fun isAccessibilityEnabled(ctx: Context, serviceClass: Class<*>): Boolean {
    val expected = ComponentName(ctx, serviceClass).flattenToString()
    val enabledServices = Settings.Secure.getString(
      ctx.contentResolver,
      Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
    ) ?: return false
    val splitter = TextUtils.SimpleStringSplitter(':')
    splitter.setString(enabledServices)
    while (splitter.hasNext()) {
      if (splitter.next().equals(expected, ignoreCase = true)) return true
    }
    return false
  }

  fun onServiceConnectedChanged(connected: Boolean) {
    _state.update {
      it.copy(
        serviceConnected = connected,
        accessibilityEnabled = connected || it.accessibilityEnabled,
      )
    }
    log(
      if (connected) LogKind.INFO else LogKind.WARNING,
      if (connected) "Service d'accessibilité connecté" else "Service d'accessibilité arrêté",
    )
  }

  fun setMode(mode: AFreeMode) {
    if (_state.value.mode == mode) return
    prefs?.saveMode(mode)
    clearVisitedVideos()
    _state.update {
      it.copy(
        mode = mode,
        statusText = "Mode sélectionné : ${mode.label}",
      )
    }
    log(LogKind.INFO, "Mode changé : ${mode.label}")
  }

  fun setSpeedPercent(percent: Int) {
    val safe = percent.coerceIn(SpeedProfile.MIN_SPEED_PERCENT, SpeedProfile.MAX_SPEED_PERCENT)
    prefs?.saveSpeedPercent(safe)
    _state.update { it.copy(speedPercent = safe) }
  }

  fun setSpeedPreset(preset: SpeedPreset) {
    setSpeedPercent(preset.percent)
    log(LogKind.INFO, "Vitesse : ${preset.label} (${preset.percent}%)")
  }

  fun setShowFloatingOverlay(show: Boolean) {
    prefs?.saveShowOverlay(show)
    _state.update { it.copy(showFloatingOverlay = show) }
    AFreeAccessibilityService.instance?.syncOverlayVisibility()
  }

  fun setMaxLikesLimit(limit: Int) {
    val safe = limit.coerceIn(0, 5000)
    prefs?.saveMaxLikes(safe)
    _state.update { it.copy(maxLikesLimit = safe) }
  }

  fun start(launchAfree: Boolean = true) {
    val s = _state.value
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
      log(LogKind.ERROR, "Android 11+ requis pour la vérification couleur orange anti-délike.")
      _state.update { it.copy(statusText = "Android 11+ requis (capture pixel)") }
      return
    }
    if (!s.accessibilityEnabled && !s.serviceConnected) {
      log(LogKind.WARNING, "Active d'abord l'Accessibilité pour A-Free-Bot.")
      _state.update { it.copy(statusText = "Active l'Accessibilité") }
      return
    }
    clearVisitedVideos()
    _state.update {
      it.copy(
        isRunning = true,
        isPaused = false,
        phase = BotPhase.WAITING_AFREE,
        statusText = "Démarrage ${it.mode.label}…",
      )
    }
    log(LogKind.INFO, "Bot démarré (détection auto) — ${s.mode.label} • Vitesse ${s.speedPercent}%")
    if (launchAfree) {
      openAfreeApp()
    }
    AFreeAccessibilityService.instance?.syncOverlayVisibility()
    AFreeAccessibilityService.instance?.wakeLoop()
  }

  fun togglePause() {
    val s = _state.value
    if (!s.isRunning) {
      start(launchAfree = true)
      return
    }
    val nextPaused = !s.isPaused
    _state.update {
      it.copy(
        isPaused = nextPaused,
        phase = if (nextPaused) BotPhase.PAUSED else BotPhase.SCANNING,
        statusText = if (nextPaused) "En pause" else "Reprise ${it.mode.shortLabel}…",
      )
    }
    log(LogKind.INFO, if (nextPaused) "Bot mis en pause" else "Bot repris")
    if (!nextPaused) {
      AFreeAccessibilityService.instance?.wakeLoop()
    }
    AFreeAccessibilityService.instance?.syncOverlayVisibility()
  }

  fun stop(reason: String = "Bot arrêté") {
    _state.update {
      it.copy(
        isRunning = false,
        isPaused = false,
        phase = BotPhase.IDLE,
        statusText = reason,
      )
    }
    log(LogKind.INFO, reason)
    AFreeAccessibilityService.instance?.syncOverlayVisibility()
  }

  fun openAfreeApp(): Boolean {
    val ctx = appContext ?: return false
    val pkg = _state.value.afreePackage
    val launchIntent = ctx.packageManager.getLaunchIntentForPackage(pkg)
      ?: return false
    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
    return runCatching {
      ctx.startActivity(launchIntent)
      true
    }.getOrDefault(false)
  }

  fun updatePhase(phase: BotPhase, status: String) {
    _state.update { it.copy(phase = phase, statusText = status) }
  }

  fun recordLikeSuccess(latencyMs: Long, detail: String) {
    val now = System.currentTimeMillis()
    likeTimestampsMs.addLast(now)
    pruneRateWindow(now)
    val nextSession = _state.value.sessionLikes + 1
    val nextTotal = _state.value.totalLikes + 1
    prefs?.saveTotalLikes(nextTotal)
    _state.update {
      it.copy(
        sessionLikes = nextSession,
        totalLikes = nextTotal,
        likesPerMinute = likeTimestampsMs.size,
        lastActionLatencyMs = latencyMs.coerceAtLeast(0L),
        statusText = detail,
      )
    }
    log(LogKind.LIKED, "$detail (${latencyMs}ms)")

    val cap = _state.value.maxLikesLimit
    if (cap > 0 && nextSession >= cap) {
      stop("Plafond atteint ($nextSession/$cap likes)")
    }
  }

  fun recordAlreadyLikedSkipped(detail: String) {
    _state.update {
      it.copy(
        alreadyLikedSkipped = it.alreadyLikedSkipped + 1,
        statusText = detail,
      )
    }
    log(LogKind.PROTECTED, detail)
  }

  fun recordVideoOpened() {
    _state.update { it.copy(videosOpened = it.videosOpened + 1) }
  }

  fun recordScroll() {
    _state.update { it.copy(scrollsCount = it.scrollsCount + 1) }
  }

  fun recordAmbiguousSkip(reason: String) {
    _state.update {
      it.copy(
        ambiguousSkips = it.ambiguousSkips + 1,
        statusText = reason,
      )
    }
    log(LogKind.WARNING, reason)
  }

  fun isVideoVisited(baseKey: String, thumbHash: String): Boolean = synchronized(visitedVideos) {
    visitedVideos.any { v ->
      val sameThumb = !AFreePixelDetector.isDifferentHash(thumbHash, v.thumbHash)
      if (baseKey.isNotBlank() && v.baseKey.isNotBlank()) {
        v.baseKey == baseKey && sameThumb
      } else {
        sameThumb
      }
    }
  }

  fun markVideoVisited(baseKey: String, thumbHash: String) {
    if (thumbHash.isBlank()) return
    synchronized(visitedVideos) {
      visitedVideos.addLast(VisitedVideoRecord(baseKey = baseKey, thumbHash = thumbHash))
      while (visitedVideos.size > MAX_VISITED_VIDEOS) {
        visitedVideos.removeFirst()
      }
    }
  }

  fun clearVisitedVideos() {
    synchronized(visitedVideos) { visitedVideos.clear() }
  }

  fun resetStats() {
    likeTimestampsMs.clear()
    clearVisitedVideos()
    prefs?.saveTotalLikes(0)
    _state.update {
      it.copy(
        sessionLikes = 0,
        totalLikes = 0,
        alreadyLikedSkipped = 0,
        videosOpened = 0,
        scrollsCount = 0,
        ambiguousSkips = 0,
        likesPerMinute = 0,
        lastActionLatencyMs = 0L,
      )
    }
    log(LogKind.INFO, "Compteurs remis à zéro")
  }

  fun clearLogs() {
    _state.update { it.copy(logs = emptyList()) }
  }

  fun log(kind: LogKind, message: String) {
    val entry = AFreeLogEntry(
      id = logCounter.getAndIncrement(),
      timestampMs = System.currentTimeMillis(),
      kind = kind,
      message = message.trim().take(160),
    )
    _state.update { cur ->
      val next = ArrayList<AFreeLogEntry>(minOf(cur.logs.size + 1, MAX_LOGS))
      next.add(entry)
      next.addAll(cur.logs.take(MAX_LOGS - 1))
      cur.copy(logs = next)
    }
  }

  private fun pruneRateWindow(nowMs: Long) {
    val cutoff = nowMs - 60_000L
    while (likeTimestampsMs.isNotEmpty() && likeTimestampsMs.first() < cutoff) {
      likeTimestampsMs.removeFirst()
    }
  }
}
