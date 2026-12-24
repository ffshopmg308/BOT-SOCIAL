package com.example.afree

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.text.TextUtils
import com.example.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

private data class VisitedVideoRecord(
  val baseKey: String,
  val thumbHash: String,
)

/**
 * Hub central d'état d'A-Free-Bot v1.0.3 :
 * - Règles strictes 0 délike + auto-récupération en cas de délike accidentel.
 * - Objectifs indépendants Shorts / Vidéos (limité ou 0 = illimité) et alternance automatique.
 * - Coffre-fort matériel Keystore AES-256-GCM, profil, thèmes, notifications & support.
 */
object AFreeCoordinator {
  private const val MAX_LOGS = 180
  private const val MAX_VISITED_VIDEOS = 220

  private val logCounter = AtomicLong(1L)
  private val likeTimestampsMs = ArrayDeque<Long>()
  private val visitedVideos = ArrayDeque<VisitedVideoRecord>()
  private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  private val _state = MutableStateFlow(AFreeState())
  val state: StateFlow<AFreeState> = _state.asStateFlow()

  @Volatile private var prefs: AFreePreferences? = null
  @Volatile private var vault: AFreeSecureVault? = null
  @Volatile private var appContext: Context? = null
  @Volatile private var initialized = false
  private var heartbeatJob: Job? = null

  fun init(context: Context) {
    val ctx = context.applicationContext
    appContext = ctx
    if (initialized) {
      refreshEnvironment(ctx)
      return
    }
    initialized = true
    val store = AFreePreferences(ctx)
    val secureVault = AFreeSecureVault(ctx)
    prefs = store
    vault = secureVault

    val token = secureVault.loadBotToken()
    val cloudConfigured = SupabaseBotClient.isConfigured
    val isActivated = token.length >= 20

    _state.update {
      it.copy(
        mode = store.loadMode(),
        taskSchedule = store.loadTaskSchedule(),
        shortsTargetLimit = store.loadShortsTargetLimit(),
        videosTargetLimit = store.loadVideosTargetLimit(),
        speedPercent = store.loadSpeedPercent(),
        useCustomTimings = store.loadUseCustomTimings(),
        customTimings = store.loadCustomTimings(),
        showFloatingOverlay = store.loadShowOverlay(),
        maxLikesLimit = store.loadMaxLikes(),
        totalLikes = store.loadTotalLikes(),
        screenshotSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R,
        customization = store.loadCustomization(),
        profile = BotProfile(
          botId = store.loadBotId(),
          pseudo = store.loadProfilePseudo(),
          bio = store.loadProfileBio(),
          avatarEmoji = store.loadProfileEmoji(),
          maskedCode = if (isActivated) secureVault.loadMaskedCode() else "MODE-LOCAL",
          isActivated = isActivated,
          cloudConfigured = cloudConfigured,
        ),
        security = SecurityStatus(
          httpsEnforced = !cloudConfigured || BuildConfig.SUPABASE_URL.trim().startsWith("https://", true),
          keystoreEncrypted = secureVault.isHardwareKeystoreReady,
          antiTamperOk = !ctx.packageName.contains("test", ignoreCase = true),
          aiCodeIsolationStrict = true,
        ),
      )
    }

    refreshEnvironment(ctx)
    log(
      LogKind.INFO,
      if (_state.value.afreeInstalled) "A-Free-Bot v1.0.3 prêt — AFree détecté (${_state.value.afreePackage})"
      else "A-Free-Bot v1.0.3 prêt — installe ou ouvre AFree",
    )

    if (cloudConfigured && isActivated) {
      startHeartbeatLoop()
    }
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

  // =====================================================================
  // Contrôle Cloud, Activation, Maintenance, Notifications & Profil
  // =====================================================================

  fun currentBotToken(): String = vault?.loadBotToken().orEmpty()

  suspend fun activateWithCode(code: String, pseudo: String): ActivationResult {
    val secureVault = vault ?: return ActivationResult(ok = false, message = "Coffre-fort non initialisé.")
    val cleanCode = code.uppercase().replace(Regex("[^A-Z0-9]"), "")
    val cleanPseudo = pseudo.trim().replace(Regex("\\s+"), "_")
    val deviceId = secureVault.computeDeviceFingerprint()
    val result = SupabaseBotClient.activate(cleanCode, cleanPseudo, deviceId, BuildConfig.VERSION_NAME)
    if (result.ok && result.botToken.isNotBlank()) {
      secureVault.saveBotToken(result.botToken)
      secureVault.saveMaskedCode(cleanCode)
      prefs?.saveProfilePseudo(result.pseudo)
      prefs?.saveBotId(result.botId)
      _state.update {
        it.copy(
          remoteAllowed = result.isActive && !result.maintenanceActive,
          maintenanceActive = result.maintenanceActive,
          maintenanceMessage = result.maintenanceMessage,
          profile = it.profile.copy(
            botId = result.botId,
            pseudo = result.pseudo,
            maskedCode = secureVault.loadMaskedCode(),
            isActivated = true,
            cloudConfigured = true,
          ),
        )
      }
      startHeartbeatLoop()
      syncProfileToServer()
      refreshNotifications()
    }
    return result
  }

  fun startHeartbeatLoop() {
    if (heartbeatJob?.isActive == true) return
    heartbeatJob = syncScope.launch {
      while (true) {
        val token = vault?.loadBotToken().orEmpty()
        if (token.isNotBlank() && SupabaseBotClient.isConfigured) {
          performHeartbeatOnce(token)
        }
        val active = _state.value.isRunning && !_state.value.isPaused
        delay(if (active) 20_000L else 45_000L)
      }
    }
  }

  suspend fun syncNow() {
    val token = vault?.loadBotToken().orEmpty()
    if (token.isNotBlank() && SupabaseBotClient.isConfigured) {
      performHeartbeatOnce(token)
      refreshNotifications()
    }
  }

  private suspend fun performHeartbeatOnce(token: String) {
    val st = _state.value
    val res = SupabaseBotClient.heartbeat(
      botToken = token,
      likes = st.totalLikes,
      totalTasks = st.totalLikes + st.alreadyLikedSkipped,
      appVersion = BuildConfig.VERSION_NAME,
    )
    if (res.unauthorized) {
      vault?.clearBotToken()
      _state.update {
        it.copy(
          profile = it.profile.copy(isActivated = false, maskedCode = "RÉVOQUÉ"),
          remoteAllowed = false,
          remoteBlockMessage = res.message.ifBlank { "Bot supprimé ou jeton invalide." },
        )
      }
      stop("Session révoquée par l'administrateur")
      return
    }
    if (!res.ok) return

    if (res.pseudo.isNotBlank()) prefs?.saveProfilePseudo(res.pseudo)
    if (res.botId.isNotBlank()) prefs?.saveBotId(res.botId)

    val wasUnread = _state.value.unreadNotifications
    val allowed = res.isActive && !res.isBanned && !res.maintenanceActive
    _state.update { cur ->
      cur.copy(
        remoteAllowed = allowed,
        maintenanceActive = res.maintenanceActive,
        maintenanceMessage = res.maintenanceMessage,
        remoteBlockMessage = if (!allowed) res.message else "",
        unreadNotifications = res.unreadNotifications,
        profile = cur.profile.copy(
          botId = res.botId.ifBlank { cur.profile.botId },
          pseudo = res.pseudo.ifBlank { cur.profile.pseudo },
        ),
      )
    }

    if (!allowed && _state.value.isRunning) {
      val reason = when {
        res.maintenanceActive -> "Arrêt automatique : maintenance en cours"
        res.isBanned -> "Arrêt automatique : bannissement temporaire"
        else -> "Arrêt automatique : bot désactivé par l'admin"
      }
      stop(reason)
    }

    if (res.unreadNotifications > wasUnread || (_state.value.notifications.isEmpty() && res.unreadNotifications > 0)) {
      refreshNotifications()
    }
  }

  suspend fun refreshNotifications() {
    val token = vault?.loadBotToken().orEmpty()
    if (token.isBlank() || !SupabaseBotClient.isConfigured) return
    val list = SupabaseBotClient.getNotifications(token)
    val unread = list.count { !it.isRead }
    _state.update { it.copy(notifications = list, unreadNotifications = unread) }
  }

  fun markAllNotificationsRead() {
    val token = vault?.loadBotToken().orEmpty()
    _state.update { cur ->
      cur.copy(
        unreadNotifications = 0,
        notifications = cur.notifications.map { it.copy(isRead = true) },
      )
    }
    if (token.isNotBlank() && SupabaseBotClient.isConfigured) {
      syncScope.launch { SupabaseBotClient.markAllNotificationsRead(token) }
    }
  }

  suspend fun rotateBotToken(): Pair<Boolean, String> {
    val token = vault?.loadBotToken().orEmpty()
    if (token.isBlank() || !SupabaseBotClient.isConfigured) {
      return false to "Disponible uniquement avec une licence cloud active."
    }
    val (ok, newToken) = SupabaseBotClient.rotateToken(token)
    if (ok && newToken.length >= 20) {
      vault?.saveBotToken(newToken)
      log(LogKind.PROTECTED, "Jeton de sécurité renouvelé avec chiffrement Keystore")
      return true to "Jeton de sécurité renouvelé !"
    }
    return false to "Échec du renouvellement du jeton."
  }

  fun updateProfile(pseudo: String? = null, bio: String, avatarEmoji: String) {
    val cleanBio = bio.trim().take(160)
    val cleanEmoji = avatarEmoji.ifBlank { "🤖" }
    prefs?.saveProfileBio(cleanBio)
    prefs?.saveProfileEmoji(cleanEmoji)

    val canEditLocalPseudo = !_state.value.profile.isActivated && !pseudo.isNullOrBlank()
    val nextPseudo = if (canEditLocalPseudo) {
      pseudo.trim().replace(Regex("\\s+"), "_").take(24).also { prefs?.saveProfilePseudo(it) }
    } else {
      _state.value.profile.pseudo
    }

    _state.update {
      it.copy(
        profile = it.profile.copy(
          pseudo = nextPseudo,
          bio = cleanBio,
          avatarEmoji = cleanEmoji,
        ),
      )
    }
    syncProfileToServer()
  }

  fun updateCustomization(customization: CustomizationSettings) {
    prefs?.saveCustomization(customization)
    _state.update { it.copy(customization = customization) }
    syncProfileToServer()
  }

  private fun syncProfileToServer() {
    val token = vault?.loadBotToken().orEmpty()
    if (token.isBlank() || !SupabaseBotClient.isConfigured) return
    val p = _state.value.profile
    val c = _state.value.customization
    syncScope.launch {
      SupabaseBotClient.updateProfile(
        botToken = token,
        bio = p.bio,
        avatarEmoji = p.avatarEmoji,
        themeId = c.themeId,
        displayStyle = c.displayStyle.id,
      )
    }
  }

  // =====================================================================
  // Mode, Planification (Alternance), Objectifs & Vitesse
  // =====================================================================

  fun setMode(mode: AFreeMode) {
    if (_state.value.mode == mode) return
    prefs?.saveMode(mode)
    clearVisitedVideos()
    _state.update {
      it.copy(
        mode = mode,
        cycleShortsDone = 0,
        cycleVideosDone = 0,
        statusText = "Mode sélectionné : ${mode.label}",
      )
    }
    log(LogKind.INFO, "Mode changé : ${mode.label}")
  }

  fun setTaskSchedule(schedule: AFreeTaskSchedule) {
    if (_state.value.taskSchedule == schedule) return
    prefs?.saveTaskSchedule(schedule)
    _state.update {
      it.copy(
        taskSchedule = schedule,
        cycleShortsDone = 0,
        cycleVideosDone = 0,
      )
    }
    log(LogKind.INFO, "Planification : ${schedule.label}")
  }

  fun setShortsTargetLimit(limit: Int) {
    val safe = limit.coerceAtLeast(0)
    prefs?.saveShortsTargetLimit(safe)
    _state.update { it.copy(shortsTargetLimit = safe) }
  }

  fun setVideosTargetLimit(limit: Int) {
    val safe = limit.coerceAtLeast(0)
    prefs?.saveVideosTargetLimit(safe)
    _state.update { it.copy(videosTargetLimit = safe) }
  }

  fun setSpeedPercent(percent: Int) {
    val safe = percent.coerceIn(SpeedProfile.MIN_SPEED_PERCENT, SpeedProfile.MAX_SPEED_PERCENT)
    prefs?.saveSpeedPercent(safe)
    val presetTimings = SpeedProfile.fromPercent(safe).toCustomTimings()
    _state.update {
      it.copy(
        speedPercent = safe,
        customTimings = if (!it.useCustomTimings) presetTimings else it.customTimings,
      )
    }
  }

  fun setSpeedPreset(preset: SpeedPreset) {
    setUseCustomTimings(false)
    setSpeedPercent(preset.percent)
    log(LogKind.INFO, "Vitesse : ${preset.label} (${preset.percent}%)")
  }

  fun setUseCustomTimings(enabled: Boolean) {
    prefs?.saveUseCustomTimings(enabled)
    _state.update { it.copy(useCustomTimings = enabled) }
    log(
      LogKind.INFO,
      if (enabled) "Réglages manuels en ms activés (vérif stricte anti-délike maintenue)"
      else "Mode palier/curseur vitesse réactivé",
    )
  }

  fun updateCustomTimings(timings: CustomTimingsMs) {
    val sanitized = CustomTimingsMs(
      tapDurationMs = timings.tapDurationMs.coerceAtLeast(0L),
      initialVerifyDelayMs = timings.initialVerifyDelayMs.coerceAtLeast(0L),
      verifyPollMs = timings.verifyPollMs.coerceAtLeast(0L),
      verifyMaxWaitMs = timings.verifyMaxWaitMs.coerceAtLeast(0L),
      scrollSettleMs = timings.scrollSettleMs.coerceAtLeast(0L),
      loopDelayMs = timings.loopDelayMs.coerceAtLeast(0L),
      swipeMs = timings.swipeMs.coerceAtLeast(0L),
      videoOpenPollMs = timings.videoOpenPollMs.coerceAtLeast(0L),
      videoReturnSettleMs = timings.videoReturnSettleMs.coerceAtLeast(0L),
    )
    prefs?.saveCustomTimings(sanitized)
    prefs?.saveUseCustomTimings(true)
    _state.update { it.copy(useCustomTimings = true, customTimings = sanitized) }
  }

  fun applyPresetToCustomTimings(percent: Int) {
    val t = SpeedProfile.fromPercent(percent).toCustomTimings()
    updateCustomTimings(t)
    log(LogKind.INFO, "Timings ms initialisés depuis ${percent}%")
  }

  fun setShowFloatingOverlay(show: Boolean) {
    prefs?.saveShowOverlay(show)
    _state.update { it.copy(showFloatingOverlay = show) }
    AFreeAccessibilityService.instance?.syncOverlayVisibility()
  }

  fun setMaxLikesLimit(limit: Int) {
    val safe = limit.coerceAtLeast(0)
    prefs?.saveMaxLikes(safe)
    _state.update { it.copy(maxLikesLimit = safe) }
  }

  // =====================================================================
  // Démarrage / Pause / Arrêt
  // =====================================================================

  fun start(launchAfree: Boolean = true) {
    val s = _state.value
    if (s.maintenanceActive) {
      log(LogKind.WARNING, "Maintenance en cours — démarrage bloqué.")
      _state.update { it.copy(phase = BotPhase.MAINTENANCE, statusText = "Maintenance en cours") }
      return
    }
    if (!s.remoteAllowed) {
      log(LogKind.ERROR, s.remoteBlockMessage.ifBlank { "Bot désactivé ou banni par l'administrateur." })
      _state.update { it.copy(phase = BotPhase.DISABLED, statusText = "Désactivé par l'admin") }
      return
    }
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
        cycleShortsDone = 0,
        cycleVideosDone = 0,
        phase = BotPhase.WAITING_AFREE,
        statusText = "Démarrage ${it.mode.label}…",
      )
    }
    val modeLabel = if (s.useCustomTimings) "ms manuels" else "${s.speedPercent}%"
    val schedLabel = if (s.taskSchedule == AFreeTaskSchedule.ALTERNATE) {
      "Alternance (S:${if (s.shortsTargetLimit == 0) "∞" else s.shortsTargetLimit} / V:${if (s.videosTargetLimit == 0) "∞" else s.videosTargetLimit})"
    } else {
      "Tâche unique"
    }
    log(LogKind.INFO, "Bot démarré (règles strictes) — ${s.mode.label} • $modeLabel • $schedLabel")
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
        phase = when {
          it.maintenanceActive -> BotPhase.MAINTENANCE
          !it.remoteAllowed -> BotPhase.DISABLED
          else -> BotPhase.IDLE
        },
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

  fun recordAccidentalUnlikeRecovered(detail: String) {
    _state.update {
      it.copy(
        accidentalUnlikeRecoveries = it.accidentalUnlikeRecoveries + 1,
        statusText = detail,
      )
    }
    log(LogKind.PROTECTED, detail)
  }

  /**
   * Records a strictly verified Short completion (liked OR already orange).
   * Atomically updates counters, checks global cap, and handles target limit / auto-alternation.
   */
  fun recordShortCompleted(
    liked: Boolean,
    alreadyLiked: Boolean = false,
    latencyMs: Long = 0L,
    detail: String,
  ) {
    recordItemCompleted(
      modeDone = AFreeMode.SHORTS,
      liked = liked,
      alreadyLiked = alreadyLiked,
      latencyMs = latencyMs,
      detail = detail,
    )
  }

  /**
   * Records a strictly verified Vidéo completion (liked OR already orange).
   * Atomically updates counters, checks global cap, and handles target limit / auto-alternation.
   */
  fun recordVideoCompleted(
    liked: Boolean,
    alreadyLiked: Boolean = false,
    latencyMs: Long = 0L,
    detail: String,
  ) {
    recordItemCompleted(
      modeDone = AFreeMode.VIDEOS,
      liked = liked,
      alreadyLiked = alreadyLiked,
      latencyMs = latencyMs,
      detail = detail,
    )
  }

  private fun recordItemCompleted(
    modeDone: AFreeMode,
    liked: Boolean,
    alreadyLiked: Boolean,
    latencyMs: Long,
    detail: String,
  ) {
    val now = System.currentTimeMillis()
    if (liked) {
      likeTimestampsMs.addLast(now)
      pruneRateWindow(now)
    }

    var shouldStopReason: String? = null
    var switchLog: String? = null

    _state.update { cur ->
      val nextSession = cur.sessionLikes + if (liked) 1 else 0
      val nextTotal = cur.totalLikes + if (liked) 1 else 0
      if (liked) prefs?.saveTotalLikes(nextTotal)

      val nextSkipped = cur.alreadyLikedSkipped + if (alreadyLiked) 1 else 0
      val nextShortsLikes = cur.shortsLikesDone + if (liked && modeDone == AFreeMode.SHORTS) 1 else 0
      val nextVideosLikes = cur.videosLikesDone + if (liked && modeDone == AFreeMode.VIDEOS) 1 else 0
      val nextCycleShorts = cur.cycleShortsDone + if (modeDone == AFreeMode.SHORTS) 1 else 0
      val nextCycleVideos = cur.cycleVideosDone + if (modeDone == AFreeMode.VIDEOS) 1 else 0

      val cap = cur.maxLikesLimit
      if (liked && cap > 0 && nextSession >= cap) {
        shouldStopReason = "Plafond global atteint ($nextSession/$cap likes)"
      }

      var nextMode = cur.mode
      var outCycleShorts = nextCycleShorts
      var outCycleVideos = nextCycleVideos
      var outStatus = detail

      if (shouldStopReason == null && cur.mode == modeDone) {
        val target = if (modeDone == AFreeMode.SHORTS) cur.shortsTargetLimit else cur.videosTargetLimit
        val done = if (modeDone == AFreeMode.SHORTS) nextCycleShorts else nextCycleVideos
        if (target > 0 && done >= target) {
          if (cur.taskSchedule == AFreeTaskSchedule.ALTERNATE) {
            nextMode = if (modeDone == AFreeMode.SHORTS) AFreeMode.VIDEOS else AFreeMode.SHORTS
            outCycleShorts = 0
            outCycleVideos = 0
            outStatus = "Objectif ${modeDone.shortLabel} ($done/$target) → bascule ${nextMode.shortLabel}"
            switchLog = "Objectif ${modeDone.label} atteint ($done/$target) → bascule automatique vers ${nextMode.label}"
          } else {
            shouldStopReason = "Objectif ${modeDone.label} atteint ($done/$target)"
          }
        }
      }

      cur.copy(
        mode = nextMode,
        sessionLikes = nextSession,
        totalLikes = nextTotal,
        alreadyLikedSkipped = nextSkipped,
        shortsLikesDone = nextShortsLikes,
        videosLikesDone = nextVideosLikes,
        cycleShortsDone = outCycleShorts,
        cycleVideosDone = outCycleVideos,
        likesPerMinute = likeTimestampsMs.size,
        lastActionLatencyMs = if (liked) latencyMs.coerceAtLeast(0L) else cur.lastActionLatencyMs,
        statusText = outStatus,
      )
    }

    if (liked) {
      log(LogKind.LIKED, "$detail (${latencyMs}ms)")
    } else if (alreadyLiked) {
      log(LogKind.PROTECTED, detail)
    } else {
      log(LogKind.INFO, detail)
    }

    val logSwitch = switchLog
    if (logSwitch != null) {
      val nextMode = _state.value.mode
      prefs?.saveMode(nextMode)
      clearVisitedVideos()
      log(LogKind.INFO, logSwitch)
    }

    val stopReason = shouldStopReason
    if (stopReason != null) {
      stop(stopReason)
    }
  }

  fun recordLikeSuccess(latencyMs: Long, detail: String) {
    val activeMode = _state.value.mode
    if (activeMode == AFreeMode.SHORTS) {
      recordShortCompleted(liked = true, latencyMs = latencyMs, detail = detail)
    } else {
      recordVideoCompleted(liked = true, latencyMs = latencyMs, detail = detail)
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
      val strict = baseKey.isBlank() || v.baseKey.isBlank()
      val sameThumb = !AFreePixelDetector.isDifferentHash(thumbHash, v.thumbHash, strictMatch = strict)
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
        shortsLikesDone = 0,
        videosLikesDone = 0,
        cycleShortsDone = 0,
        cycleVideosDone = 0,
        accidentalUnlikeRecoveries = 0,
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
      message = message.trim().take(180),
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
