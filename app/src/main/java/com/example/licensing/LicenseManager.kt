package com.example.licensing

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

private val Context.licenseDataStore by preferencesDataStore(name = "prturbo_license")

data class LicenseState(
  val isConfigured: Boolean = false,
  val isChecking: Boolean = false,
  val isInitialized: Boolean = false,
  val isActivated: Boolean = false,
  val isEnabled: Boolean = true,
  val isOfflineLocked: Boolean = false,
  val isBanned: Boolean = false,
  val isPermanentlyBanned: Boolean = false,
  val isAccountDeleted: Boolean = false,
  val bannedUntil: String? = null,
  val maintenanceActive: Boolean = false,
  val maintenanceMessage: String = "",
  val updateInfo: AppUpdateInfo = AppUpdateInfo(),
  val unreadNotifications: Int = 0,
  val botPseudo: String = "",
  val activationCodeMasked: String = "",
  val bio: String = "",
  val avatarEmoji: String = "⚡",
  val themeId: String = "cyan_daylight",
  val displayStyle: String = "modern",
  val isKeystoreSecured: Boolean = false,
  val errorMessage: String? = null,
  val lockMessage: String? = null,
) {
  val isUpdateRequired: Boolean
    get() = updateInfo.isUpdateRequired()

  val requiresGate: Boolean
    get() = !(isConfigured && isActivated && isEnabled && !isOfflineLocked && !isBanned && !isPermanentlyBanned && !isAccountDeleted && !isUpdateRequired)

  val canRunBot: Boolean
    get() = isConfigured && isActivated && isEnabled && !isOfflineLocked && !isBanned && !isPermanentlyBanned && !isAccountDeleted && !maintenanceActive && !isUpdateRequired
}

sealed class ActivateResult {
  data class Success(val botToken: String, val pseudo: String, val isEnabled: Boolean) : ActivateResult()
  data class Error(val message: String) : ActivateResult()
}

sealed class HeartbeatResult {
  data class Ok(
    val isEnabled: Boolean,
    val pseudo: String,
    val message: String?,
    val isBanned: Boolean = false,
    val isPermanentlyBanned: Boolean = false,
    val bannedUntil: String? = null,
    val maintenanceActive: Boolean = false,
    val maintenanceMessage: String = "",
    val unreadNotifications: Int = 0,
    val bio: String = "",
    val avatarEmoji: String = "",
    val themeId: String = "",
    val displayStyle: String = "",
    val updateInfo: AppUpdateInfo = AppUpdateInfo(),
  ) : HeartbeatResult()

  data class Unauthorized(val message: String, val updateInfo: AppUpdateInfo = AppUpdateInfo()) : HeartbeatResult()
  data class NetworkError(val message: String) : HeartbeatResult()
}

/**
 * Online Supabase licensing & remote control manager for PR-Turbo.
 * - Encrypts bot_token with Android Keystore AES-256-GCM via PrTurboSecureVault.
 * - Uses anonymized SHA-256 device fingerprint instead of raw identifiers.
 * - Enforces HTTPS-only RPC transport with the public anon key — never embeds admin credentials.
 */
object LicenseManager {
  private val KEY_DEVICE_ID = stringPreferencesKey("device_id")
  private val KEY_BOT_TOKEN = stringPreferencesKey("bot_token")
  private val KEY_BOT_PSEUDO = stringPreferencesKey("bot_pseudo")
  private val KEY_CODE = stringPreferencesKey("activation_code")
  private val KEY_ACTIVATED = booleanPreferencesKey("is_activated")
  private val KEY_ENABLED = booleanPreferencesKey("is_enabled")
  private val KEY_LOCK_REASON = stringPreferencesKey("lock_reason")
  private val KEY_BANNED = booleanPreferencesKey("is_banned")
  private val KEY_PERM_BANNED = booleanPreferencesKey("is_permanently_banned")
  private val KEY_BANNED_UNTIL = stringPreferencesKey("banned_until")
  private val KEY_MAINTENANCE_ACTIVE = booleanPreferencesKey("maintenance_active")
  private val KEY_MAINTENANCE_MSG = stringPreferencesKey("maintenance_message")
  private val KEY_BIO = stringPreferencesKey("profile_bio")
  private val KEY_AVATAR = stringPreferencesKey("profile_avatar")
  private val KEY_THEME_ID = stringPreferencesKey("profile_theme_id")
  private val KEY_DISPLAY_STYLE = stringPreferencesKey("profile_display_style")
  private val KEY_UPDATE_ENABLED = booleanPreferencesKey("update_enabled")
  private val KEY_UPDATE_VER_NAME = stringPreferencesKey("update_ver_name")
  private val KEY_UPDATE_VER_CODE = stringPreferencesKey("update_ver_code")
  private val KEY_UPDATE_SIZE = stringPreferencesKey("update_size")
  private val KEY_UPDATE_CHANGELOG = stringPreferencesKey("update_changelog")
  private val KEY_UPDATE_URL = stringPreferencesKey("update_url")

  private val CODE_REGEX = Regex("^[A-Z0-9]{12}$")
  private val PSEUDO_REGEX = Regex("^[A-Za-z0-9_.-]{3,24}$")

  private val _state = MutableStateFlow(LicenseState(isConfigured = isSupabaseConfigured()))
  val state: StateFlow<LicenseState> = _state.asStateFlow()

  @Volatile private var appContext: Context? = null
  @Volatile private var secureVault: PrTurboSecureVault? = null
  @Volatile private var cachedToken: String = ""
  @Volatile private var cachedDeviceId: String = ""

  internal fun currentBotToken(): String = cachedToken
  internal fun currentDeviceId(): String = cachedDeviceId

  internal fun updateProfileSnapshot(bio: String, avatarEmoji: String, themeId: String, displayStyle: String) {
    _state.update {
      it.copy(
        bio = bio,
        avatarEmoji = avatarEmoji.ifBlank { it.avatarEmoji },
        themeId = themeId.ifBlank { it.themeId },
        displayStyle = displayStyle.ifBlank { it.displayStyle },
      )
    }
  }

  internal fun updateUnreadNotifications(count: Int) {
    _state.update { it.copy(unreadNotifications = count.coerceAtLeast(0)) }
  }

  internal suspend fun postAuthorizedRpc(rpcName: String, jsonBody: String): Pair<Int, String> =
    postRpc(rpcName, jsonBody)

  fun isSupabaseConfigured(): Boolean {
    val url = BuildConfig.SUPABASE_URL.trim()
    val key = BuildConfig.SUPABASE_ANON_KEY.trim()
    return url.startsWith("https://") && key.length > 20
  }

  fun normalizeActivationCode(raw: String): String =
    raw.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }.take(12)

  fun isValidActivationCode(raw: String): Boolean =
    CODE_REGEX.matches(normalizeActivationCode(raw))

  fun normalizePseudo(raw: String): String =
    raw.trim().replace(Regex("\\s+"), "_")

  fun isValidPseudo(raw: String): Boolean =
    PSEUDO_REGEX.matches(normalizePseudo(raw))

  fun maskCode(raw: String): String {
    val c = normalizeActivationCode(raw)
    if (c.length < 8) return c
    return "${c.take(4)}-****-${c.takeLast(4)}"
  }

  fun parseActivateResponse(rawJson: String): ActivateResult {
    return runCatching {
      val obj = JSONObject(rawJson)
      val ok = obj.optBoolean("ok", false)
      if (ok) {
        val token = obj.optString("bot_token", "").trim()
        val pseudo = obj.optString("pseudo", "").trim()
        val isActive = obj.optBoolean("is_active", true)
        if (token.isBlank()) {
          ActivateResult.Error("Réponse serveur invalide (jeton manquant).")
        } else {
          ActivateResult.Success(token, pseudo, isActive)
        }
      } else {
        ActivateResult.Error(obj.optString("message", "Code d'activation invalide."))
      }
    }.getOrElse {
      ActivateResult.Error("Réponse serveur illisible.")
    }
  }

  fun parseUpdateInfo(obj: JSONObject?): AppUpdateInfo {
    if (obj == null) return AppUpdateInfo()
    val uObj = obj.optJSONObject("update") ?: obj
    val enabled = uObj.optBoolean("update_required", uObj.optBoolean("enabled", false))
    val vName = uObj.optString("latest_version_name", uObj.optString("version_name", "")).trim()
    val vCode = uObj.optInt("latest_version_code", uObj.optInt("version_code", 0)).coerceAtLeast(0)
    val sizeText = uObj.optString("update_apk_size", uObj.optString("apk_size", "")).trim()
    val changelog = uObj.optString("update_changelog", uObj.optString("changelog", "")).trim()
    val url = uObj.optString("update_download_url", uObj.optString("download_url", "")).trim()
    val force = uObj.optBoolean("force_update", true)
    return AppUpdateInfo(
      enabled = enabled,
      latestVersionName = vName,
      latestVersionCode = vCode,
      apkSizeText = sizeText,
      changelog = changelog,
      downloadUrl = url,
      forceUpdate = force,
    )
  }

  fun parseHeartbeatResponse(rawJson: String): HeartbeatResult {
    return runCatching {
      val obj = JSONObject(rawJson)
      val ok = obj.optBoolean("ok", false)
      val updateInfo = parseUpdateInfo(obj)
      if (ok) {
        HeartbeatResult.Ok(
          isEnabled = obj.optBoolean("is_active", true),
          pseudo = obj.optString("pseudo", ""),
          message = obj.optString("message", "").takeIf { it.isNotBlank() },
          isBanned = obj.optBoolean("is_banned", false),
          isPermanentlyBanned = obj.optBoolean("is_permanently_banned", false),
          bannedUntil = obj.optString("banned_until", "").takeIf { it.isNotBlank() && it != "null" },
          maintenanceActive = obj.optBoolean("maintenance_active", false),
          maintenanceMessage = obj.optString("maintenance_message", ""),
          unreadNotifications = obj.optInt("unread_notifications", 0).coerceAtLeast(0),
          bio = obj.optString("bio", ""),
          avatarEmoji = obj.optString("avatar_emoji", ""),
          themeId = obj.optString("theme_id", ""),
          displayStyle = obj.optString("display_style", ""),
          updateInfo = updateInfo,
        )
      } else {
        val code = obj.optString("code", "")
        val msg = obj.optString("message", "Licence invalide ou supprimée. Un nouveau code est requis.")
        if (code == "NOT_FOUND" || code == "UNAUTHORIZED") {
          HeartbeatResult.Unauthorized(msg, updateInfo)
        } else {
          HeartbeatResult.Ok(isEnabled = false, pseudo = "", message = msg, updateInfo = updateInfo)
        }
      }
    }.getOrElse {
      HeartbeatResult.NetworkError("Réponse serveur invalide.")
    }
  }

  suspend fun initAndVerify(context: Context) {
    val ctx = context.applicationContext
    appContext = ctx
    val vault = secureVault ?: PrTurboSecureVault(ctx).also { secureVault = it }
    val keystoreReady = vault.isHardwareKeystoreReady
    val configured = isSupabaseConfigured()
    val prefs = ctx.licenseDataStore.data.first()

    var deviceId = prefs[KEY_DEVICE_ID].orEmpty()
    if (deviceId.isBlank()) {
      deviceId = runCatching { vault.computeDeviceFingerprint() }
        .getOrElse { UUID.randomUUID().toString() }
        .ifBlank { UUID.randomUUID().toString() }
      ctx.licenseDataStore.edit { it[KEY_DEVICE_ID] = deviceId }
    }
    cachedDeviceId = deviceId

    // Migrate legacy plaintext bot_token into Android Keystore AES-256-GCM vault if available
    val vaultToken = vault.loadBotToken()
    val legacyToken = prefs[KEY_BOT_TOKEN].orEmpty()
    val resolvedToken = when {
      vaultToken.isNotBlank() -> {
        if (legacyToken.isNotBlank()) {
          ctx.licenseDataStore.edit { it.remove(KEY_BOT_TOKEN) }
        }
        vaultToken
      }
      legacyToken.isNotBlank() -> {
        if (keystoreReady) {
          vault.saveBotToken(legacyToken)
          if (vault.loadBotToken().isNotBlank()) {
            ctx.licenseDataStore.edit { it.remove(KEY_BOT_TOKEN) }
          }
        }
        legacyToken
      }
      else -> ""
    }
    cachedToken = resolvedToken

    val pseudo = prefs[KEY_BOT_PSEUDO].orEmpty()
    val rawCode = prefs[KEY_CODE].orEmpty()
    val maskedCode = vault.loadMaskedCode().ifBlank {
      val m = maskCode(rawCode)
      if (rawCode.isNotBlank()) {
        vault.saveMaskedCode(rawCode)
        ctx.licenseDataStore.edit { it.remove(KEY_CODE) }
      }
      m
    }
    val activated = prefs[KEY_ACTIVATED] ?: false
    val enabled = prefs[KEY_ENABLED] ?: true
    val lockReason = prefs[KEY_LOCK_REASON]
    val banned = prefs[KEY_BANNED] ?: false
    val permBanned = prefs[KEY_PERM_BANNED] ?: false
    val bannedUntil = prefs[KEY_BANNED_UNTIL]
    val maintenanceActive = prefs[KEY_MAINTENANCE_ACTIVE] ?: false
    val maintenanceMsg = prefs[KEY_MAINTENANCE_MSG].orEmpty()
    val savedUpdate = AppUpdateInfo(
      enabled = prefs[KEY_UPDATE_ENABLED] ?: false,
      latestVersionName = prefs[KEY_UPDATE_VER_NAME].orEmpty(),
      latestVersionCode = prefs[KEY_UPDATE_VER_CODE]?.toIntOrNull() ?: 0,
      apkSizeText = prefs[KEY_UPDATE_SIZE].orEmpty(),
      changelog = prefs[KEY_UPDATE_CHANGELOG].orEmpty(),
      downloadUrl = prefs[KEY_UPDATE_URL].orEmpty(),
    )

    _state.update {
      it.copy(
        isConfigured = configured,
        isInitialized = true,
        isActivated = activated && cachedToken.isNotBlank() && !permBanned,
        isEnabled = enabled && !permBanned,
        isBanned = banned,
        isPermanentlyBanned = permBanned,
        bannedUntil = bannedUntil,
        maintenanceActive = maintenanceActive,
        maintenanceMessage = maintenanceMsg,
        updateInfo = savedUpdate,
        botPseudo = pseudo,
        activationCodeMasked = maskedCode,
        bio = prefs[KEY_BIO].orEmpty(),
        avatarEmoji = prefs[KEY_AVATAR].orEmpty().ifBlank { "⚡" },
        themeId = prefs[KEY_THEME_ID].orEmpty().ifBlank { "cyan_daylight" },
        displayStyle = prefs[KEY_DISPLAY_STYLE].orEmpty().ifBlank { "modern" },
        isKeystoreSecured = keystoreReady,
        lockMessage = lockReason,
      )
    }

    if (configured) {
      checkUpdateOnly()
      if (activated && cachedToken.isNotBlank()) {
        verifyOnline(follows = 0, likes = 0, totalTasks = 0, earningsUsd = 0.0, initialCheck = true)
      }
    }
  }

  /**
   * Checks whether a mandatory update is active even when the user is unactivated, deleted,
   * or permanently banned, so outdated APKs are blocked before re-activation.
   */
  suspend fun checkUpdateOnly(): AppUpdateInfo? {
    if (!isSupabaseConfigured()) return null
    val (status, body) = postRpc("public_get_update_info", "{}")
    if (status !in 200..299 || body.isBlank()) return null
    val parsed = runCatching { parseUpdateInfo(JSONObject(body)) }.getOrNull() ?: return null
    persistUpdateInfo(parsed)
    _state.update { it.copy(updateInfo = parsed) }
    return parsed
  }

  suspend fun clearDeletedOrBannedForNewCode() {
    cachedToken = ""
    secureVault?.clearBotToken()
    appContext?.licenseDataStore?.edit {
      it.remove(KEY_BOT_TOKEN)
      it[KEY_ACTIVATED] = false
      it[KEY_ENABLED] = true
      it[KEY_BANNED] = false
      it[KEY_PERM_BANNED] = false
      it.remove(KEY_BANNED_UNTIL)
      it.remove(KEY_LOCK_REASON)
    }
    _state.update {
      it.copy(
        isActivated = false,
        isEnabled = true,
        isBanned = false,
        isPermanentlyBanned = false,
        isAccountDeleted = false,
        bannedUntil = null,
        errorMessage = null,
        lockMessage = null,
      )
    }
  }

  private suspend fun persistUpdateInfo(info: AppUpdateInfo) {
    appContext?.licenseDataStore?.edit {
      it[KEY_UPDATE_ENABLED] = info.enabled
      it[KEY_UPDATE_VER_NAME] = info.latestVersionName
      it[KEY_UPDATE_VER_CODE] = info.latestVersionCode.toString()
      it[KEY_UPDATE_SIZE] = info.apkSizeText
      it[KEY_UPDATE_CHANGELOG] = info.changelog
      it[KEY_UPDATE_URL] = info.downloadUrl
    }
  }

  suspend fun activate(rawCode: String, rawPseudo: String, appVersion: String): Boolean {
    val code = normalizeActivationCode(rawCode)
    val pseudo = normalizePseudo(rawPseudo)
    if (!CODE_REGEX.matches(code)) {
      _state.update { it.copy(errorMessage = "Le code doit contenir exactement 12 lettres et chiffres.") }
      return false
    }
    if (!PSEUDO_REGEX.matches(pseudo)) {
      _state.update { it.copy(errorMessage = "Pseudo unique : 3 à 24 caractères (lettres, chiffres, _ . -).") }
      return false
    }
    if (!isSupabaseConfigured()) {
      _state.update { it.copy(errorMessage = "Supabase n'est pas encore configuré (SUPABASE_URL / SUPABASE_ANON_KEY).") }
      return false
    }
    val ctx = appContext ?: return false
    val vault = secureVault ?: PrTurboSecureVault(ctx).also { secureVault = it }
    if (cachedDeviceId.isBlank()) {
      cachedDeviceId = runCatching { vault.computeDeviceFingerprint() }
        .getOrElse { UUID.randomUUID().toString() }
        .ifBlank { UUID.randomUUID().toString() }
      ctx.licenseDataStore.edit { it[KEY_DEVICE_ID] = cachedDeviceId }
    }

    _state.update { it.copy(isChecking = true, errorMessage = null, lockMessage = null) }

    val payload = JSONObject()
      .put("p_code", code)
      .put("p_pseudo", pseudo)
      .put("p_device_id", cachedDeviceId)
      .put("p_app_version", appVersion)
      .toString()

    val result = postRpc("activate_bot_code", payload)
    if (result.first !in 200..299) {
      val msg = parseSupabaseHttpError(result.second)
      _state.update { it.copy(isChecking = false, errorMessage = msg) }
      return false
    }

    return when (val parsed = parseActivateResponse(result.second)) {
      is ActivateResult.Success -> {
        cachedToken = parsed.botToken
        val keystoreReady = vault.isHardwareKeystoreReady
        if (keystoreReady) {
          vault.saveBotToken(parsed.botToken)
        }
        vault.saveMaskedCode(code)
        ctx.licenseDataStore.edit {
          if (keystoreReady) it.remove(KEY_BOT_TOKEN) else it[KEY_BOT_TOKEN] = parsed.botToken
          it.remove(KEY_CODE)
          it[KEY_BOT_PSEUDO] = parsed.pseudo.ifBlank { pseudo }
          it[KEY_ACTIVATED] = true
          it[KEY_ENABLED] = parsed.isEnabled
          it[KEY_BANNED] = false
          it[KEY_PERM_BANNED] = false
          it.remove(KEY_BANNED_UNTIL)
          it.remove(KEY_LOCK_REASON)
        }
        _state.update {
          it.copy(
            isChecking = false,
            isActivated = true,
            isEnabled = parsed.isEnabled,
            isOfflineLocked = false,
            isBanned = false,
            isPermanentlyBanned = false,
            isAccountDeleted = false,
            bannedUntil = null,
            botPseudo = parsed.pseudo.ifBlank { pseudo },
            activationCodeMasked = maskCode(code),
            isKeystoreSecured = keystoreReady,
            errorMessage = null,
            lockMessage = if (parsed.isEnabled) null else "Ce bot a été désactivé par l'administrateur.",
          )
        }
        parsed.isEnabled
      }
      is ActivateResult.Error -> {
        _state.update { it.copy(isChecking = false, errorMessage = parsed.message) }
        false
      }
    }
  }

  /**
   * Sends a lightweight heartbeat reporting tasks done, earnings, ban state, maintenance state,
   * unread admin notifications, and remote enable/disable.
   */
  suspend fun verifyOnline(
    follows: Int,
    likes: Int,
    totalTasks: Int,
    earningsUsd: Double,
    appVersion: String = BuildConfig.VERSION_NAME,
    initialCheck: Boolean = false,
    todayEarningsUsd: Double = 0.0,
    last30DaysEarningsUsd: Double = 0.0,
    lifetimeEarningsUsd: Double = 0.0,
    verifyingCount: Int = 0,
    paidCount: Int = 0,
    rejectedCount: Int = 0,
    hasActiveWork: Boolean = false,
  ): Boolean {
    if (!isSupabaseConfigured()) return true
    if (cachedToken.isBlank()) {
      _state.update { it.copy(isActivated = false, isEnabled = false) }
      return false
    }
    if (initialCheck) {
      _state.update { it.copy(isChecking = true, errorMessage = null) }
    }
    val effectiveLifetime = maxOf(earningsUsd, lifetimeEarningsUsd).coerceAtLeast(0.0)
    val payload = JSONObject()
      .put("p_bot_token", cachedToken)
      .put("p_follows", follows.coerceAtLeast(0))
      .put("p_likes", likes.coerceAtLeast(0))
      .put("p_total_tasks", totalTasks.coerceAtLeast(0))
      .put("p_earnings_usd", effectiveLifetime)
      .put("p_app_version", appVersion)
      .put("p_today_earnings_usd", todayEarningsUsd.coerceAtLeast(0.0))
      .put("p_last_30d_earnings_usd", last30DaysEarningsUsd.coerceAtLeast(0.0))
      .put("p_lifetime_earnings_usd", effectiveLifetime)
      .put("p_verifying_tasks", verifyingCount.coerceAtLeast(0))
      .put("p_paid_tasks", paidCount.coerceAtLeast(0))
      .put("p_rejected_tasks", rejectedCount.coerceAtLeast(0))
      .put("p_has_active_work", hasActiveWork)
      .toString()

    val (code, body) = postRpc("bot_heartbeat", payload)
    if (code == -1) {
      if (initialCheck) {
        _state.update {
          it.copy(
            isChecking = false,
            isOfflineLocked = true,
            lockMessage = "Connexion Internet requise pour vérifier la licence du bot.",
          )
        }
      }
      return !initialCheck
    }
    if (code !in 200..299) {
      if (initialCheck) {
        _state.update {
          it.copy(
            isChecking = false,
            isOfflineLocked = true,
            lockMessage = parseSupabaseHttpError(body),
          )
        }
      }
      return !initialCheck
    }

    return when (val parsed = parseHeartbeatResponse(body)) {
      is HeartbeatResult.Ok -> {
        val ctx = appContext
        persistUpdateInfo(parsed.updateInfo)
        val updateNeeded = parsed.updateInfo.isUpdateRequired()
        val blocked = !parsed.isEnabled || parsed.isBanned || parsed.isPermanentlyBanned || updateNeeded
        val reason = when {
          updateNeeded -> "Mise à jour obligatoire v${parsed.updateInfo.latestVersionName} requise."
          parsed.isPermanentlyBanned -> parsed.message ?: "Compte banni définitivement après inactivité prolongée. Un nouveau code est requis."
          parsed.isBanned -> parsed.message ?: "Ce bot est temporairement suspendu par l'administrateur."
          parsed.maintenanceActive && !parsed.isEnabled ->
            parsed.maintenanceMessage.ifBlank { parsed.message ?: "Maintenance en cours. Réactivation automatique ensuite." }
          !parsed.isEnabled -> parsed.message ?: "Ce bot a été désactivé (admin ou inactivité ≥ 2 jours)."
          else -> null
        }
        ctx?.licenseDataStore?.edit {
          it[KEY_ENABLED] = parsed.isEnabled && !parsed.isPermanentlyBanned
          it[KEY_BANNED] = parsed.isBanned
          it[KEY_PERM_BANNED] = parsed.isPermanentlyBanned
          if (parsed.bannedUntil != null) it[KEY_BANNED_UNTIL] = parsed.bannedUntil else it.remove(KEY_BANNED_UNTIL)
          it[KEY_MAINTENANCE_ACTIVE] = parsed.maintenanceActive
          it[KEY_MAINTENANCE_MSG] = parsed.maintenanceMessage
          if (parsed.pseudo.isNotBlank()) it[KEY_BOT_PSEUDO] = parsed.pseudo
          if (parsed.bio.isNotBlank()) it[KEY_BIO] = parsed.bio
          if (parsed.avatarEmoji.isNotBlank()) it[KEY_AVATAR] = parsed.avatarEmoji
          if (parsed.themeId.isNotBlank()) it[KEY_THEME_ID] = parsed.themeId
          if (parsed.displayStyle.isNotBlank()) it[KEY_DISPLAY_STYLE] = parsed.displayStyle
          if (reason != null) it[KEY_LOCK_REASON] = reason else it.remove(KEY_LOCK_REASON)
        }
        _state.update {
          it.copy(
            isChecking = false,
            isEnabled = parsed.isEnabled && !parsed.isPermanentlyBanned,
            isOfflineLocked = false,
            isBanned = parsed.isBanned,
            isPermanentlyBanned = parsed.isPermanentlyBanned,
            isAccountDeleted = false,
            bannedUntil = parsed.bannedUntil,
            maintenanceActive = parsed.maintenanceActive,
            maintenanceMessage = parsed.maintenanceMessage,
            updateInfo = parsed.updateInfo,
            unreadNotifications = parsed.unreadNotifications,
            botPseudo = parsed.pseudo.ifBlank { it.botPseudo },
            bio = parsed.bio.ifBlank { it.bio },
            avatarEmoji = parsed.avatarEmoji.ifBlank { it.avatarEmoji },
            themeId = parsed.themeId.ifBlank { it.themeId },
            displayStyle = parsed.displayStyle.ifBlank { it.displayStyle },
            lockMessage = reason,
            errorMessage = null,
          )
        }
        !blocked
      }
      is HeartbeatResult.Unauthorized -> {
        cachedToken = ""
        secureVault?.clearBotToken()
        if (parsed.updateInfo.enabled) {
          persistUpdateInfo(parsed.updateInfo)
        }
        appContext?.licenseDataStore?.edit {
          it.remove(KEY_BOT_TOKEN)
          it[KEY_ACTIVATED] = false
          it[KEY_ENABLED] = false
          it[KEY_BANNED] = false
          it[KEY_PERM_BANNED] = false
          it.remove(KEY_BANNED_UNTIL)
        }
        _state.update {
          it.copy(
            isChecking = false,
            isActivated = false,
            isEnabled = false,
            isBanned = false,
            isPermanentlyBanned = false,
            isAccountDeleted = true,
            bannedUntil = null,
            updateInfo = if (parsed.updateInfo.enabled) parsed.updateInfo else it.updateInfo,
            errorMessage = parsed.message,
            lockMessage = "Compte supprimé ou révoqué. Entre un nouveau code d'activation après mise à jour.",
          )
        }
        false
      }
      is HeartbeatResult.NetworkError -> {
        if (initialCheck) {
          _state.update {
            it.copy(isChecking = false, isOfflineLocked = true, lockMessage = parsed.message)
          }
        }
        !initialCheck
      }
    }
  }

  private fun parseSupabaseHttpError(body: String): String {
    return runCatching {
      val obj = JSONObject(body)
      obj.optString("message", obj.optString("hint", "Erreur serveur Supabase."))
    }.getOrElse { "Impossible de joindre le serveur d'activation." }
  }

  private suspend fun postRpc(rpcName: String, jsonBody: String): Pair<Int, String> = withContext(Dispatchers.IO) {
    var conn: HttpURLConnection? = null
    try {
      val baseUrl = BuildConfig.SUPABASE_URL.trim().trimEnd('/')
      if (!baseUrl.startsWith("https://")) {
        return@withContext -1 to ""
      }
      val anonKey = BuildConfig.SUPABASE_ANON_KEY.trim()
      val endpoint = URL("$baseUrl/rest/v1/rpc/$rpcName")
      conn = (endpoint.openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        connectTimeout = 9_000
        readTimeout = 9_000
        doOutput = true
        instanceFollowRedirects = false
        setRequestProperty("Content-Type", "application/json")
        setRequestProperty("apikey", anonKey)
        setRequestProperty("Authorization", "Bearer $anonKey")
      }
      OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
        writer.write(jsonBody)
        writer.flush()
      }
      val status = conn.responseCode
      val stream = if (status in 200..299) conn.inputStream else conn.errorStream
      val text = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() } }.orEmpty()
      status to text
    } catch (_: Exception) {
      -1 to ""
    } finally {
      conn?.disconnect()
    }
  }
}
