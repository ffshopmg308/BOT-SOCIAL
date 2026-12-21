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
  val previewBypassAccepted: Boolean = false,
  val botPseudo: String = "",
  val activationCodeMasked: String = "",
  val errorMessage: String? = null,
  val lockMessage: String? = null,
) {
  val requiresGate: Boolean
    get() = when {
      !isConfigured -> !previewBypassAccepted
      !isActivated -> true
      !isEnabled -> true
      isOfflineLocked -> true
      else -> false
    }

  val canRunBot: Boolean
    get() = !isConfigured || (isActivated && isEnabled && !isOfflineLocked)
}

sealed class ActivateResult {
  data class Success(val botToken: String, val pseudo: String, val isEnabled: Boolean) : ActivateResult()
  data class Error(val message: String) : ActivateResult()
}

sealed class HeartbeatResult {
  data class Ok(val isEnabled: Boolean, val pseudo: String, val message: String?) : HeartbeatResult()
  data class Unauthorized(val message: String) : HeartbeatResult()
  data class NetworkError(val message: String) : HeartbeatResult()
}

/**
 * Online Supabase licensing & remote control manager for PR-Turbo.
 * Uses only built-in HttpURLConnection + DataStore (zero extra Gradle dependencies).
 * Calls strictly SECURITY DEFINER RPC endpoints with the public anon key — never embeds admin credentials.
 */
object LicenseManager {
  private val KEY_DEVICE_ID = stringPreferencesKey("device_id")
  private val KEY_BOT_TOKEN = stringPreferencesKey("bot_token")
  private val KEY_BOT_PSEUDO = stringPreferencesKey("bot_pseudo")
  private val KEY_CODE = stringPreferencesKey("activation_code")
  private val KEY_ACTIVATED = booleanPreferencesKey("is_activated")
  private val KEY_ENABLED = booleanPreferencesKey("is_enabled")
  private val KEY_LOCK_REASON = stringPreferencesKey("lock_reason")

  private val CODE_REGEX = Regex("^[A-Z0-9]{12}$")
  private val PSEUDO_REGEX = Regex("^[A-Za-z0-9_.-]{3,24}$")

  private val _state = MutableStateFlow(LicenseState(isConfigured = isSupabaseConfigured()))
  val state: StateFlow<LicenseState> = _state.asStateFlow()

  @Volatile private var appContext: Context? = null
  @Volatile private var cachedToken: String = ""
  @Volatile private var cachedDeviceId: String = ""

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

  fun parseHeartbeatResponse(rawJson: String): HeartbeatResult {
    return runCatching {
      val obj = JSONObject(rawJson)
      val ok = obj.optBoolean("ok", false)
      if (ok) {
        HeartbeatResult.Ok(
          isEnabled = obj.optBoolean("is_active", true),
          pseudo = obj.optString("pseudo", ""),
          message = obj.optString("message", "").takeIf { it.isNotBlank() },
        )
      } else {
        val code = obj.optString("code", "")
        val msg = obj.optString("message", "Licence invalide ou révoquée.")
        if (code == "NOT_FOUND" || code == "UNAUTHORIZED") {
          HeartbeatResult.Unauthorized(msg)
        } else {
          HeartbeatResult.Ok(isEnabled = false, pseudo = "", message = msg)
        }
      }
    }.getOrElse {
      HeartbeatResult.NetworkError("Réponse serveur invalide.")
    }
  }

  suspend fun initAndVerify(context: Context) {
    val ctx = context.applicationContext
    appContext = ctx
    val configured = isSupabaseConfigured()
    val prefs = ctx.licenseDataStore.data.first()
    var deviceId = prefs[KEY_DEVICE_ID].orEmpty()
    if (deviceId.isBlank()) {
      deviceId = UUID.randomUUID().toString()
      ctx.licenseDataStore.edit { it[KEY_DEVICE_ID] = deviceId }
    }
    cachedDeviceId = deviceId
    cachedToken = prefs[KEY_BOT_TOKEN].orEmpty()
    val pseudo = prefs[KEY_BOT_PSEUDO].orEmpty()
    val code = prefs[KEY_CODE].orEmpty()
    val activated = prefs[KEY_ACTIVATED] ?: false
    val enabled = prefs[KEY_ENABLED] ?: true
    val lockReason = prefs[KEY_LOCK_REASON]

    _state.update {
      it.copy(
        isConfigured = configured,
        isInitialized = true,
        isActivated = activated && cachedToken.isNotBlank(),
        isEnabled = enabled,
        botPseudo = pseudo,
        activationCodeMasked = maskCode(code),
        lockMessage = lockReason,
      )
    }

    if (configured && activated && cachedToken.isNotBlank()) {
      verifyOnline(follows = 0, likes = 0, totalTasks = 0, earningsUsd = 0.0, initialCheck = true)
    }
  }

  fun acceptPreviewWithoutSupabase() {
    if (!isSupabaseConfigured()) {
      _state.update { it.copy(previewBypassAccepted = true, errorMessage = null) }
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
    if (cachedDeviceId.isBlank()) {
      cachedDeviceId = UUID.randomUUID().toString()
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
        ctx.licenseDataStore.edit {
          it[KEY_BOT_TOKEN] = parsed.botToken
          it[KEY_BOT_PSEUDO] = parsed.pseudo.ifBlank { pseudo }
          it[KEY_CODE] = code
          it[KEY_ACTIVATED] = true
          it[KEY_ENABLED] = parsed.isEnabled
          it.remove(KEY_LOCK_REASON)
        }
        _state.update {
          it.copy(
            isChecking = false,
            isActivated = true,
            isEnabled = parsed.isEnabled,
            isOfflineLocked = false,
            botPseudo = parsed.pseudo.ifBlank { pseudo },
            activationCodeMasked = maskCode(code),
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
   * Sends a lightweight heartbeat (~200-300 bytes) reporting tasks done, earnings, and checking remote enable/disable.
   * Returns true if the bot is allowed to keep running, false if remotely disabled or unauthorized.
   */
  suspend fun verifyOnline(
    follows: Int,
    likes: Int,
    totalTasks: Int,
    earningsUsd: Double,
    appVersion: String = BuildConfig.VERSION_NAME,
    initialCheck: Boolean = false,
  ): Boolean {
    if (!isSupabaseConfigured()) return true
    if (cachedToken.isBlank()) {
      _state.update { it.copy(isActivated = false, isEnabled = false) }
      return false
    }
    if (initialCheck) {
      _state.update { it.copy(isChecking = true, errorMessage = null) }
    }
    val payload = JSONObject()
      .put("p_bot_token", cachedToken)
      .put("p_follows", follows.coerceAtLeast(0))
      .put("p_likes", likes.coerceAtLeast(0))
      .put("p_total_tasks", totalTasks.coerceAtLeast(0))
      .put("p_earnings_usd", earningsUsd.coerceAtLeast(0.0))
      .put("p_app_version", appVersion)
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
        val reason = if (parsed.isEnabled) null else (parsed.message ?: "Ce bot a été désactivé par l'administrateur.")
        ctx?.licenseDataStore?.edit {
          it[KEY_ENABLED] = parsed.isEnabled
          if (parsed.pseudo.isNotBlank()) it[KEY_BOT_PSEUDO] = parsed.pseudo
          if (reason != null) it[KEY_LOCK_REASON] = reason else it.remove(KEY_LOCK_REASON)
        }
        _state.update {
          it.copy(
            isChecking = false,
            isEnabled = parsed.isEnabled,
            isOfflineLocked = false,
            botPseudo = parsed.pseudo.ifBlank { it.botPseudo },
            lockMessage = reason,
            errorMessage = null,
          )
        }
        parsed.isEnabled
      }
      is HeartbeatResult.Unauthorized -> {
        cachedToken = ""
        appContext?.licenseDataStore?.edit {
          it.remove(KEY_BOT_TOKEN)
          it[KEY_ACTIVATED] = false
          it[KEY_ENABLED] = false
        }
        _state.update {
          it.copy(
            isChecking = false,
            isActivated = false,
            isEnabled = false,
            errorMessage = parsed.message,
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
      val anonKey = BuildConfig.SUPABASE_ANON_KEY.trim()
      val endpoint = URL("$baseUrl/rest/v1/rpc/$rpcName")
      conn = (endpoint.openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        connectTimeout = 9_000
        readTimeout = 9_000
        doOutput = true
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
