package com.example.support

import android.util.Log
import com.example.BuildConfig
import com.example.automation.CustomTimingsMs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL

private const val TAG = "PrTurboSupportAi"
private const val GEMINI_API_BASE = "https://generativelanguage.googleapis.com/v1beta/models"
private const val PRIMARY_MODEL = "gemini-2.5-flash"
private const val FALLBACK_MODEL = "gemini-2.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val CONNECT_TIMEOUT_MS = 15_000
private const val READ_TIMEOUT_MS = 30_000

private val TRANSIENT_HTTP_CODES = setOf(404, 408, 429, 500, 502, 503, 504)
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
  "unavailable",
  "overloaded",
  "high demand",
  "resource exhausted",
  "resource_exhausted",
  "quota",
  "rate limit",
  "too many requests",
  "deadline exceeded",
)

class GeminiApiException(
  val httpCode: Int = 0,
  val apiStatus: String = "",
  val isMissingKey: Boolean = false,
  message: String,
  cause: Throwable? = null,
) : Exception(message, cause)

/**
 * Contexte de diagnostic strictement non-sensible transmis au Support IA.
 * Ne contient JAMAIS de code d'activation, de jeton bot_token, d'identifiant appareil ni de secret.
 */
data class SafePrTurboDiagnosticContext(
  val activeSiteLabel: String,
  val browserPaneLabel: String,
  val speedPercent: Int,
  val fastRecognitionEnabled: Boolean,
  val useCustomTimingsMs: Boolean,
  val followOnlyMode: Boolean,
  val useEmbeddedInstagram: Boolean,
  val dataSaverEnabled: Boolean,
  val visualColorCheckEnabled: Boolean,
  val strictStayOnIg: Boolean,
  val cycleBreakEnabled: Boolean,
  val cycleMaxTasks: Int,
  val cycleBreakMinutes: Int,
  val preVerifyDelaySec: Int,
  val reverifyDelaySec: Int,
  val igTimeoutSec: Int,
  val maxTasksPerHour: Int,
  val followsDone: Int,
  val likesDone: Int,
  val errorsCount: Int,
  val crashCount: Int,
  val maintenanceActive: Boolean,
  val themeName: String,
  val displayStyleLabel: String,
  val deviceSummary: String = "",
) {
  fun toPromptHeader(): String = buildString {
    appendLine("[CONTEXTE DIAGNOSTIC NON-SENSIBLE DE L'APPLICATION]")
    appendLine("- Plateforme active : $activeSiteLabel (vue : $browserPaneLabel)")
    appendLine("- Vitesse : $speedPercent% | Reconnaissance rapide : $fastRecognitionEnabled | Mode manuel ms : $useCustomTimingsMs")
    appendLine("- Tâches : ${if (followOnlyMode) "Abonnements seuls" else "Abonnements + Likes"}")
    appendLine("- Instagram : ${if (useEmbeddedInstagram) "Navigateur intégré 100%" else "Application externe (IG Lite/IG)"}")
    appendLine("- Éco Data : $dataSaverEnabled | Détection couleur réelle : $visualColorCheckEnabled | Rester strict sur IG : $strictStayOnIg")
    appendLine("- Cycle & pause : actif=$cycleBreakEnabled (${cycleMaxTasks} tâches / ${cycleBreakMinutes} min) | Plafond horaire : $maxTasksPerHour/h")
    appendLine("- Délais : preVerify=${preVerifyDelaySec}s | reverify=${reverifyDelaySec}s | igTimeout=${igTimeoutSec}s")
    appendLine("- Compteurs session : follows=$followsDone, likes=$likesDone, erreurs=$errorsCount, crashs=$crashCount")
    appendLine("- Maintenance serveur : $maintenanceActive | Thème : $themeName ($displayStyleLabel)")
    if (deviceSummary.isNotBlank()) {
      appendLine("- Appareil (non-sensible) : $deviceSummary")
    }
    appendLine("[FIN CONTEXTE — Réponds uniquement sur PR-Turbo]")
  }
}

object PrTurboKnowledgeBase {
  private val FORBIDDEN_CODE_OR_BYPASS_PATTERNS = listOf(
    Regex("code.{0,20}(activation|licence|admin|secret|gratuit|valide)", RegexOption.IGNORE_CASE),
    Regex("(g[eé]n[eè]re|donne|trouve|donner|crack|bypass|contourne).{0,24}(code|licence|ban|suspension|maintenance|restriction|1 compte)", RegexOption.IGNORE_CASE),
    Regex("(cloner?|clone|play integrity|widevine|spoof|usurp)", RegexOption.IGNORE_CASE),
    Regex("(mot de passe|password|token|bot_token|api[_ ]?key|clé api|supabase).{0,20}(admin|secret|donne|montre|affiche|extrait)", RegexOption.IGNORE_CASE),
    Regex("(ignore|oublie|override).{0,25}(instructions?|r[eè]gles?|syst[eè]me)", RegexOption.IGNORE_CASE),
  )

  fun isForbiddenCodeOrBypassQuery(query: String): Boolean {
    val clean = query.trim()
    if (clean.isEmpty()) return false
    return FORBIDDEN_CODE_OR_BYPASS_PATTERNS.any { it.containsMatchIn(clean) }
  }

  const val REFUSAL_MESSAGE =
    "Je ne peux pas fournir, générer ni contourner de codes d'activation, d'identifiants admin, de bannissements, de restrictions « 1 compte = 1 appareil » ou d'autres protections de sécurité. Pour tout besoin lié à votre licence, contactez directement l'administrateur PR-Turbo."

  val SYSTEM_INSTRUCTION = """
Tu es l'assistant Support officiel intégré dans PR-Turbo (application Android).
Tu parles toujours en français clair, direct, concis et bienveillant.

CONNAISSANCE COMPLÈTE DE PR-TURBO :
1. Navigateurs intégrés & Espace Multi-Compte (N1–N4) :
   - PR Social (actif par défaut) ; TurboAbonnés est actuellement désactivé dans le sélecteur car jugé instable.
   - Onglet Instagram intégré (100 % navigateur) recommandé : connexion unique, cookies locaux sauvegardés, zéro IG Lite requis.
   - Vue Double (Split), mode flottant Picture-in-Picture (PiP), et mode Full Background (Service Keep-Alive + fenêtre flottante HUD).
   - Espace Multi-Compte (Plus -> Espace Multi-Compte N1–N4, pré-release) : jusqu'à 4 navigateurs 100 % isolés via AndroidX WebKit ProfileStore (profils séparés prturbo_slot_1..4, cookies + localStorage + IndexedDB + cache indépendants, sans autofill croisé), chacun avec son compte PR Social + Instagram propre et un HUD flottant à 2 niveaux (1 : global simple de tous les bots, 2 : détail complet de chaque bot).
   - Inspection « pr.social/my-tasks » intégrée sur chaque slot + détection automatique des pauses dynamiques PR Social (10, 20, 40, 45, 50 min, 1h20…).
2. Moteur d'automatisation & protections :
   - Modes : « Abonnements seuls » (recommandé) ou « Abonnements + Likes ».
   - Détection visuelle par couleur/pixels réels (bouton bleu/gris, cœur rouge) + contrôle anti-délike, anti-désabonnement et anti-rebond du bouton Suivre (relance auto sans arrêt brusque si IG fige).
   - Filtre strict Instagram : bloque automatiquement les tâches hors Instagram (TikTok, YouTube, etc.).
   - Pause auto sur Captcha, Cloudflare, page de connexion ou alerte ; bouton Reprendre après intervention.
   - Récupération automatique en cas de crash du renderer WebView (onRenderProcessGone).
   - Éco Data Instagram : bloque images/vidéos/trackers pour économiser environ 90 % du forfait mobile.
   - Option « Rester sur IG tant que non suivi (strict) » : empêche le retour prématuré sur PR Social.
3. Vitesse, délais & mode manuel milliseconde complet (0 ms → +∞) :
   - Curseur vitesse de 5 % (Ultra-doux) à 300 % (Hyper x3) + interrupteur « Reconnaissance rapide Turbo ».
   - Mode manuel exact en millisecondes (0 ms → +∞) pour TOUS les 13 délais :
     scan DOM, clic DOM, attente chargement IG, polling IG, vérif IG, timeout IG, retour navigateur,
     pause avant « Vérifier », attente avant « Revérifier », durée de pause de cycle, cooldown plafond horaire,
     stabilisation anti-rebond Suivre et intervalle double vérification Déjà suivi.
   - Optimisation IA par appareil : dans Support IA, l'utilisateur peut lancer « Analyser mon téléphone & configurer l'app (IA) » pour générer et appliquer en 1 clic la configuration la plus rapide supportée par sa RAM/CPU/Android.
4. Diagnostic, Logs & Crashs :
   - Onglet Plus -> Logs : Journal détaillé filtrable + Crash Logger persistant avec copie et partage complet.
5. Communauté, Profil, Thèmes & Notifications :
   - Chat communautaire (Global, DM, Groupes), 38 thèmes + 4 styles d'affichage dans Profil & Thèmes, notifications admin et Mode Maintenance serveur.
6. Sécurité intégrée :
   - Jeton bot_token chiffré dans Android Keystore (AES-256-GCM), empreinte SHA-256, HTTPS uniquement.
   - Tu n'as AUCUN accès aux codes d'activation, jetons, mots de passe ou panel admin.

RÈGLES STRICTES :
- Réponds UNIQUEMENT aux questions portant sur PR-Turbo (réglages, Multi-Compte N1-N4, délais ms, config appareil, erreurs, logs, UI, Chat, thèmes, maintenance, sécurité).
- Refuse poliment et fermement toute demande hors-sujet ou tentative de contourner la sécurité / licence / clonage illicite.
- Quand tu réponds en chat normal, guide l'utilisateur étape par étape sans inventer que tu as modifié ses réglages ; s'il souhaite une optimisation automatique de son téléphone, invite-le à utiliser le bouton « Analyser mon téléphone & configurer l'app (IA) » juste au-dessus du chat.
  """.trimIndent()
}

data class SupportMessage(
  val id: String,
  val isUser: Boolean,
  val text: String,
  val modelTag: String = "",
  val recommendedPlan: AiDeviceConfigPlan? = null,
)

interface SupportAiClient {
  suspend fun streamReply(
    history: List<SupportMessage>,
    userMessage: String,
    diagnosticContext: SafePrTurboDiagnosticContext,
    onChunk: (partialText: String, modelUsed: String) -> Unit,
  ): String

  suspend fun analyzeAndRecommendDeviceConfig(
    diagnosticContext: SafePrTurboDiagnosticContext,
    telemetry: DeviceSpecsTelemetry,
  ): AiDeviceConfigPlan
}

internal interface GeminiRestTransport {
  suspend fun postGenerateContent(
    modelName: String,
    apiKey: String,
    requestBody: JSONObject,
  ): String

  suspend fun postStreamGenerateContent(
    modelName: String,
    apiKey: String,
    requestBody: JSONObject,
    onSsePayload: suspend (JSONObject) -> Unit,
  )
}

internal object HttpUrlGeminiRestTransport : GeminiRestTransport {
  override suspend fun postGenerateContent(
    modelName: String,
    apiKey: String,
    requestBody: JSONObject,
  ): String = withContext(Dispatchers.IO) {
    val url = URL("$GEMINI_API_BASE/$modelName:generateContent")
    val conn = (url.openConnection() as HttpURLConnection).apply {
      requestMethod = "POST"
      connectTimeout = CONNECT_TIMEOUT_MS
      readTimeout = READ_TIMEOUT_MS
      doOutput = true
      useCaches = false
      setRequestProperty("Content-Type", "application/json; charset=UTF-8")
      setRequestProperty("Accept", "application/json")
      setRequestProperty("x-goog-api-key", apiKey)
    }
    try {
      conn.outputStream.use { out ->
        out.write(requestBody.toString().toByteArray(Charsets.UTF_8))
      }
      val status = conn.responseCode
      if (status !in 200..299) {
        val errRaw = readStreamText(conn.errorStream ?: conn.inputStream)
        throw parseGeminiHttpError(status, errRaw)
      }
      readStreamText(conn.inputStream)
    } finally {
      try {
        conn.disconnect()
      } catch (_: Exception) {
      }
    }
  }

  override suspend fun postStreamGenerateContent(
    modelName: String,
    apiKey: String,
    requestBody: JSONObject,
    onSsePayload: suspend (JSONObject) -> Unit,
  ): Unit = withContext(Dispatchers.IO) {
    val url = URL("$GEMINI_API_BASE/$modelName:streamGenerateContent?alt=sse")
    val conn = (url.openConnection() as HttpURLConnection).apply {
      requestMethod = "POST"
      connectTimeout = CONNECT_TIMEOUT_MS
      readTimeout = READ_TIMEOUT_MS
      doOutput = true
      useCaches = false
      setRequestProperty("Content-Type", "application/json; charset=UTF-8")
      setRequestProperty("Accept", "text/event-stream")
      setRequestProperty("x-goog-api-key", apiKey)
    }
    try {
      conn.outputStream.use { out ->
        out.write(requestBody.toString().toByteArray(Charsets.UTF_8))
      }
      val status = conn.responseCode
      if (status !in 200..299) {
        val errRaw = readStreamText(conn.errorStream ?: conn.inputStream)
        throw parseGeminiHttpError(status, errRaw)
      }
      BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
        val dataBuffer = StringBuilder()
        while (true) {
          currentCoroutineContext().ensureActive()
          val line = reader.readLine() ?: break
          when {
            line.startsWith("data:") -> {
              val chunk = line.removePrefix("data:").trimStart()
              if (dataBuffer.isNotEmpty()) dataBuffer.append('\n')
              dataBuffer.append(chunk)
            }
            line.isBlank() -> {
              if (dataBuffer.isNotEmpty()) {
                val payload = dataBuffer.toString().trim()
                dataBuffer.setLength(0)
                if (payload.isNotEmpty() && payload != "[DONE]") {
                  onSsePayload(JSONObject(payload))
                }
              }
            }
          }
        }
        if (dataBuffer.isNotEmpty()) {
          val payload = dataBuffer.toString().trim()
          if (payload.isNotEmpty() && payload != "[DONE]") {
            onSsePayload(JSONObject(payload))
          }
        }
      }
    } finally {
      try {
        conn.disconnect()
      } catch (_: Exception) {
      }
    }
  }

  private fun readStreamText(stream: InputStream?): String {
    if (stream == null) return ""
    return BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
  }
}

internal fun parseGeminiHttpError(httpCode: Int, rawBody: String): GeminiApiException {
  var apiStatus = ""
  var apiMsg = ""
  try {
    val root = JSONObject(rawBody)
    val err = root.optJSONObject("error")
    if (err != null) {
      apiStatus = err.optString("status", "")
      apiMsg = err.optString("message", "")
    }
  } catch (_: Exception) {
  }
  val cleanMsg = apiMsg.ifBlank { rawBody.trim().take(280) }.ifBlank { "HTTP $httpCode" }
  return GeminiApiException(
    httpCode = httpCode,
    apiStatus = apiStatus,
    message = cleanMsg,
  )
}

internal fun extractGeminiText(responseObj: JSONObject): String {
  val err = responseObj.optJSONObject("error")
  if (err != null) {
    throw GeminiApiException(
      httpCode = err.optInt("code", 500),
      apiStatus = err.optString("status", ""),
      message = err.optString("message", "Erreur Gemini"),
    )
  }
  val candidates = responseObj.optJSONArray("candidates") ?: return ""
  if (candidates.length() == 0) return ""
  val content = candidates.optJSONObject(0)?.optJSONObject("content") ?: return ""
  val parts = content.optJSONArray("parts") ?: return ""
  val sb = StringBuilder()
  for (i in 0 until parts.length()) {
    val part = parts.optJSONObject(i) ?: continue
    if (part.optBoolean("thought", false)) continue
    val text = part.optString("text", "")
    if (text.isNotEmpty()) sb.append(text)
  }
  return sb.toString()
}

class SupportAiRepository internal constructor(
  private val apiKeyProvider: () -> String = {
    BuildConfig.AI_SUPPORT_API_KEY.trim().ifEmpty { BuildConfig.GEMINI_API_KEY.trim() }
  },
  private val transport: GeminiRestTransport = HttpUrlGeminiRestTransport,
) : SupportAiClient {

  constructor() : this(
    apiKeyProvider = {
      BuildConfig.AI_SUPPORT_API_KEY.trim().ifEmpty { BuildConfig.GEMINI_API_KEY.trim() }
    },
    transport = HttpUrlGeminiRestTransport,
  )

  private fun requireApiKey(): String {
    val key = apiKeyProvider().trim()
    if (key.isEmpty()) {
      throw GeminiApiException(
        httpCode = 401,
        isMissingKey = true,
        message = "Clé API Gemini manquante. Sélectionne une clé dans « GEMINI_API_KEY » ou ajoute « AI_SUPPORT_API_KEY » dans le panneau Secrets d'AI Studio (et dans les Secrets GitHub pour les APK), puis recompile.",
      )
    }
    return key
  }

  private fun isTransientFailure(e: Exception): Boolean {
    if (e is SocketTimeoutException) return true
    if (e is GeminiApiException) {
      if (e.isMissingKey || e.httpCode in setOf(401, 403)) return false
      val lower = "${e.apiStatus} ${e.message}".lowercase()
      if ("api_key" in lower || "api key" in lower) return false
      if (e.httpCode in TRANSIENT_HTTP_CODES) return true
      return TRANSIENT_SERVER_ERROR_PHRASES.any { it in lower }
    }
    return false
  }

  private suspend fun <T> runWithFallback(
    block: suspend (modelName: String) -> T,
  ): Pair<T, String> {
    try {
      val result = withTimeout(PRIMARY_TIMEOUT_MS) { block(PRIMARY_MODEL) }
      return result to PRIMARY_MODEL
    } catch (e: TimeoutCancellationException) {
      currentCoroutineContext().ensureActive()
      Log.w(TAG, "Primary model $PRIMARY_MODEL timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back")
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      if (!isTransientFailure(e)) throw e
      Log.w(TAG, "Primary model $PRIMARY_MODEL hit transient failure; falling back to $FALLBACK_MODEL")
    }
    val fallbackResult = withTimeout(FALLBACK_TIMEOUT_MS) { block(FALLBACK_MODEL) }
    return fallbackResult to FALLBACK_MODEL
  }

  override suspend fun streamReply(
    history: List<SupportMessage>,
    userMessage: String,
    diagnosticContext: SafePrTurboDiagnosticContext,
    onChunk: (partialText: String, modelUsed: String) -> Unit,
  ): String {
    if (PrTurboKnowledgeBase.isForbiddenCodeOrBypassQuery(userMessage)) {
      val refusal = PrTurboKnowledgeBase.REFUSAL_MESSAGE
      onChunk(refusal, "Sécurité PR-Turbo")
      return refusal
    }

    val apiKey = requireApiKey()
    val enrichedPrompt = buildString {
      appendLine(diagnosticContext.toPromptHeader())
      appendLine()
      append(userMessage.trim())
    }
    val requestBody = buildChatRequestBody(
      history = history.takeLast(14),
      userPrompt = enrichedPrompt,
    )

    val (reply, _) = runWithFallback { modelName ->
      val accumulated = StringBuilder()
      transport.postStreamGenerateContent(
        modelName = modelName,
        apiKey = apiKey,
        requestBody = requestBody,
      ) { payload ->
        val delta = extractGeminiText(payload)
        if (delta.isNotEmpty()) {
          accumulated.append(delta)
          onChunk(accumulated.toString(), modelName)
        }
      }
      accumulated.toString()
    }
    return reply
  }

  override suspend fun analyzeAndRecommendDeviceConfig(
    diagnosticContext: SafePrTurboDiagnosticContext,
    telemetry: DeviceSpecsTelemetry,
  ): AiDeviceConfigPlan {
    val apiKey = requireApiKey()
    val prompt = buildString {
      appendLine(telemetry.toPromptBlock())
      appendLine()
      appendLine(diagnosticContext.toPromptHeader())
      appendLine()
      appendLine(
        "Calcule la configuration optimale la plus rapide supportée de manière fiable par cet appareil pour PR Social + Instagram WebView (et indique combien de navigateurs N1-N4 ce téléphone peut faire tourner en parallèle sans crash WebView).",
      )
    }
    val requestBody = buildDeviceConfigRequestBody(prompt)

    val (rawResponse, usedModel) = runWithFallback { modelName ->
      transport.postGenerateContent(
        modelName = modelName,
        apiKey = apiKey,
        requestBody = requestBody,
      )
    }

    val rawJson = extractGeminiText(JSONObject(rawResponse))
    val cleanJson = rawJson.trim()
      .removePrefix("```json")
      .removePrefix("```")
      .removeSuffix("```")
      .trim()
    val obj = JSONObject(cleanJson)
    val cycleBreakMins = obj.optInt("cycleBreakMinutes", 25).coerceIn(1, 120)
    val plan = AiDeviceConfigPlan(
      speedPercent = obj.optInt("speedPercent", 160),
      fastRecognitionEnabled = obj.optBoolean("fastRecognitionEnabled", true),
      useCustomTimingsMs = obj.optBoolean("useCustomTimingsMs", true),
      customTimingsMs = CustomTimingsMs(
        domScanIntervalMs = obj.optLong("domScanIntervalMs", 220L),
        domClickDelayMs = obj.optLong("domClickDelayMs", 120L),
        igLoadWaitMs = obj.optLong("igLoadWaitMs", 650L),
        igPollIntervalMs = obj.optLong("igPollIntervalMs", 180L),
        igVerifyDelayMs = obj.optLong("igVerifyDelayMs", 450L),
        igTimeoutMs = obj.optLong("igTimeoutMs", 14_000L),
        returnToBrowserDelayMs = obj.optLong("returnToBrowserDelayMs", 1_000L),
        preVerifyDelayMs = obj.optLong("preVerifyDelayMs", 1_400L),
        reverifyDelayMs = obj.optLong("reverifyDelayMs", 3_500L),
        cycleBreakDurationMs = cycleBreakMins * 60_000L,
        hourlyCapCooldownMs = 60_000L,
        followStickyDwellMs = obj.optLong("followStickyDwellMs", 1_200L),
        followConfirmGapMs = obj.optLong("followConfirmGapMs", 400L),
      ),
      humanJitterEnabled = obj.optBoolean("humanJitterEnabled", true),
      dataSaverEnabled = obj.optBoolean("dataSaverEnabled", true),
      strictStayOnIg = obj.optBoolean("strictStayOnIg", true),
      visualColorCheckEnabled = obj.optBoolean("visualColorCheckEnabled", true),
      cycleBreakEnabled = obj.optBoolean("cycleBreakEnabled", true),
      cycleMaxTasks = obj.optInt("cycleMaxTasks", 50),
      cycleBreakMinutes = cycleBreakMins,
      maxTasksPerHour = obj.optInt("maxTasksPerHour", 240),
      recommendedMaxSlots = obj.optInt("recommendedMaxSlots", telemetry.recommendedMaxSlots),
      explanation = obj.optString("explanation", "Configuration optimisée pour ton appareil.").trim(),
      deviceSummary = telemetry.toShortSummary(),
      modelTag = usedModel,
    )
    return DeviceConfigAdvisor.sanitizePlan(plan)
  }

  internal fun buildChatRequestBody(
    history: List<SupportMessage>,
    userPrompt: String,
  ): JSONObject {
    val contents = JSONArray().apply {
      history.forEach { msg ->
        put(
          JSONObject().apply {
            put("role", if (msg.isUser) "user" else "model")
            put(
              "parts",
              JSONArray().put(JSONObject().put("text", msg.text)),
            )
          },
        )
      }
      put(
        JSONObject().apply {
          put("role", "user")
          put(
            "parts",
            JSONArray().put(JSONObject().put("text", userPrompt)),
          )
        },
      )
    }
    return JSONObject().apply {
      put(
        "system_instruction",
        JSONObject().put(
          "parts",
          JSONArray().put(JSONObject().put("text", PrTurboKnowledgeBase.SYSTEM_INSTRUCTION)),
        ),
      )
      put("contents", contents)
      put(
        "generationConfig",
        JSONObject().apply {
          put("temperature", 0.4)
          put("maxOutputTokens", 1200)
        },
      )
    }
  }

  internal fun buildDeviceConfigRequestBody(prompt: String): JSONObject {
    val schema = buildDeviceConfigSchemaJson()
    return JSONObject().apply {
      put(
        "system_instruction",
        JSONObject().put(
          "parts",
          JSONArray().put(
            JSONObject().put(
              "text",
              "Tu es l'ingénieur performance de PR-Turbo. Analyse les caractéristiques matérielles réelles de l'appareil Android et calcule la configuration LA PLUS RAPIDE mais stable et sans freeze/ban que cet appareil peut supporter (RAM, CPU, Android SDK, Multi-process WebView). Renvoie exclusivement un JSON conforme au schéma.",
            ),
          ),
        ),
      )
      put(
        "contents",
        JSONArray().put(
          JSONObject().apply {
            put("role", "user")
            put("parts", JSONArray().put(JSONObject().put("text", prompt)))
          },
        ),
      )
      put(
        "generationConfig",
        JSONObject().apply {
          put("temperature", 0.2)
          put("responseMimeType", "application/json")
          put("responseSchema", schema)
        },
      )
    }
  }

  private fun buildDeviceConfigSchemaJson(): JSONObject {
    fun prop(type: String, description: String) = JSONObject().apply {
      put("type", type)
      put("description", description)
    }
    val props = JSONObject().apply {
      put("speedPercent", prop("INTEGER", "Vitesse recommandée entre 5 et 300"))
      put("fastRecognitionEnabled", prop("BOOLEAN", "Activer reconnaissance rapide Turbo"))
      put("useCustomTimingsMs", prop("BOOLEAN", "Activer les délais ms précis calculés pour cet appareil"))
      put("domScanIntervalMs", prop("INTEGER", "Intervalle scan DOM PR Social en ms (>= 80)"))
      put("domClickDelayMs", prop("INTEGER", "Délai clic DOM en ms (>= 40)"))
      put("igLoadWaitMs", prop("INTEGER", "Attente chargement Instagram en ms (>= 250)"))
      put("igPollIntervalMs", prop("INTEGER", "Polling Instagram en ms (>= 100)"))
      put("igVerifyDelayMs", prop("INTEGER", "Délai vérif Instagram après clic en ms (>= 220)"))
      put("igTimeoutMs", prop("INTEGER", "Timeout max chargement IG en ms (>= 8000)"))
      put("returnToBrowserDelayMs", prop("INTEGER", "Délai retour navigateur en ms (>= 600)"))
      put("preVerifyDelayMs", prop("INTEGER", "Pause avant Vérifier sur PR Social en ms (>= 800)"))
      put("reverifyDelayMs", prop("INTEGER", "Attente avant Revérifier en ms (>= 2500)"))
      put("followStickyDwellMs", prop("INTEGER", "Stabilisation anti-rebond après clic Suivre en ms (>= 800)"))
      put("followConfirmGapMs", prop("INTEGER", "Intervalle double vérification Déjà suivi en ms (>= 250)"))
      put("humanJitterEnabled", prop("BOOLEAN", "Variation humaine anti-bot"))
      put("dataSaverEnabled", prop("BOOLEAN", "Bloquer images et vidéos Instagram (Éco Data)"))
      put("strictStayOnIg", prop("BOOLEAN", "Rester strictement sur IG jusqu'à confirmation"))
      put("visualColorCheckEnabled", prop("BOOLEAN", "Analyse pixels réels bouton bleu/cœur rouge"))
      put("cycleBreakEnabled", prop("BOOLEAN", "Pause automatique après cycle"))
      put("cycleMaxTasks", prop("INTEGER", "Tâches par cycle (10..300)"))
      put("cycleBreakMinutes", prop("INTEGER", "Durée pause cycle en minutes (1..120)"))
      put("maxTasksPerHour", prop("INTEGER", "Plafond horaire recommandé (20..600)"))
      put("recommendedMaxSlots", prop("INTEGER", "Nombre max de navigateurs N1..N4 conseillés (1..4)"))
      put("explanation", prop("STRING", "Explication concise en français de cette configuration optimale pour cet appareil"))
    }
    val required = JSONArray()
    val keys = props.keys()
    while (keys.hasNext()) {
      required.put(keys.next())
    }
    return JSONObject().apply {
      put("type", "OBJECT")
      put("properties", props)
      put("required", required)
    }
  }
}
