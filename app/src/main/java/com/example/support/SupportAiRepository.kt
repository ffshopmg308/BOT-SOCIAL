package com.example.support

import android.util.Log
import com.example.automation.CustomTimingsMs
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "PrTurboSupportAi"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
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
   - Espace Multi-Compte (Plus -> Espace Multi-Compte N1–N4) : jusqu'à 4 navigateurs complètement isolés (:slot_n1 à :slot_n4, cookies séparés via WebView.setDataDirectorySuffix), chacun avec son compte PR Social + Instagram propre, tournant ensemble en Full Background selon la RAM du téléphone.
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

class SupportAiRepository : SupportAiClient {
  private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
    Firebase.ai.generativeModel(
      modelName = modelName,
      systemInstruction = content { text(PrTurboKnowledgeBase.SYSTEM_INSTRUCTION) },
      generationConfig = generationConfig {
        thinkingConfig = thinkingConfig {
          thinkingLevel = level
        }
      },
    )

  private val deviceConfigSchema = Schema.obj(
    properties = mapOf(
      "speedPercent" to Schema.integer(description = "Vitesse recommandée entre 5 et 300"),
      "fastRecognitionEnabled" to Schema.boolean(description = "Activer reconnaissance rapide Turbo"),
      "useCustomTimingsMs" to Schema.boolean(description = "Activer les délais ms précis calculés pour cet appareil"),
      "domScanIntervalMs" to Schema.integer(description = "Intervalle scan DOM PR Social en ms (>= 80)"),
      "domClickDelayMs" to Schema.integer(description = "Délai clic DOM en ms (>= 40)"),
      "igLoadWaitMs" to Schema.integer(description = "Attente chargement Instagram en ms (>= 250)"),
      "igPollIntervalMs" to Schema.integer(description = "Polling Instagram en ms (>= 100)"),
      "igVerifyDelayMs" to Schema.integer(description = "Délai vérif Instagram après clic en ms (>= 220)"),
      "igTimeoutMs" to Schema.integer(description = "Timeout max chargement IG en ms (>= 8000)"),
      "returnToBrowserDelayMs" to Schema.integer(description = "Délai retour navigateur en ms (>= 600)"),
      "preVerifyDelayMs" to Schema.integer(description = "Pause avant Vérifier sur PR Social en ms (>= 800)"),
      "reverifyDelayMs" to Schema.integer(description = "Attente avant Revérifier en ms (>= 2500)"),
      "followStickyDwellMs" to Schema.integer(description = "Stabilisation anti-rebond après clic Suivre en ms (>= 800)"),
      "followConfirmGapMs" to Schema.integer(description = "Intervalle double vérification Déjà suivi en ms (>= 250)"),
      "humanJitterEnabled" to Schema.boolean(description = "Variation humaine anti-bot"),
      "dataSaverEnabled" to Schema.boolean(description = "Bloquer images et vidéos Instagram (Éco Data)"),
      "strictStayOnIg" to Schema.boolean(description = "Rester strictement sur IG jusqu'à confirmation"),
      "visualColorCheckEnabled" to Schema.boolean(description = "Analyse pixels réels bouton bleu/cœur rouge"),
      "cycleBreakEnabled" to Schema.boolean(description = "Pause automatique après cycle"),
      "cycleMaxTasks" to Schema.integer(description = "Tâches par cycle (10..300)"),
      "cycleBreakMinutes" to Schema.integer(description = "Durée pause cycle en minutes (1..120)"),
      "maxTasksPerHour" to Schema.integer(description = "Plafond horaire recommandé (20..600)"),
      "recommendedMaxSlots" to Schema.integer(description = "Nombre max de navigateurs N1..N4 conseillés (1..4)"),
      "explanation" to Schema.string(description = "Explication concise en français de cette configuration optimale pour cet appareil"),
    ),
  )

  private fun createConfigModel(modelName: String, level: ThinkingLevel): GenerativeModel =
    Firebase.ai.generativeModel(
      modelName = modelName,
      systemInstruction = content {
        text(
          "Tu es l'ingénieur performance de PR-Turbo. Analyse les caractéristiques matérielles réelles de l'appareil Android et calcule la configuration LA PLUS RAPIDE mais stable et sans freeze/ban que cet appareil peut supporter (RAM, CPU, Android SDK, Multi-process WebView). Renvoie exclusivement un JSON conforme au schéma.",
        )
      },
      generationConfig = generationConfig {
        responseMimeType = "application/json"
        responseSchema = deviceConfigSchema
        thinkingConfig = thinkingConfig {
          thinkingLevel = level
        }
      },
    )

  // Primary: gemini-4-hydrogen with ThinkingLevel.LOW (MINIMAL rejected with HTTP 400).
  private val primaryModel by lazy {
    createModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
  }

  // Fallback: gemini-3.5-flash-lite with ThinkingLevel.MINIMAL.
  private val fallbackModel by lazy {
    createModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
  }

  private val primaryConfigModel by lazy {
    createConfigModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
  }

  private val fallbackConfigModel by lazy {
    createConfigModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
  }

  private fun isTransientAiFailure(e: Exception): Boolean {
    if (e is RequestTimeoutException || e is QuotaExceededException) {
      return true
    }
    if (e is ServerException) {
      val message = e.message.orEmpty().lowercase()
      if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
        return false
      }
      return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
        TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
    }
    return false
  }

  private suspend fun <T> runWithFallback(
    primary: GenerativeModel = primaryModel,
    fallback: GenerativeModel = fallbackModel,
    block: suspend (GenerativeModel, String) -> T,
  ): T {
    try {
      return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary, "gemini-4-hydrogen") }
    } catch (e: TimeoutCancellationException) {
      currentCoroutineContext().ensureActive()
      Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      if (!isTransientAiFailure(e)) {
        throw e
      }
      Log.w(TAG, "Primary model hit transient error; falling back", e)
    }
    return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback, "gemini-3.5-flash-lite") }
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

    val chatHistory: List<Content> = history.takeLast(14).map { msg ->
      content(if (msg.isUser) "user" else "model") { text(msg.text) }
    }

    val enrichedPrompt = buildString {
      appendLine(diagnosticContext.toPromptHeader())
      appendLine()
      append(userMessage.trim())
    }

    return runWithFallback { model, modelName ->
      val chat = model.startChat(history = chatHistory)
      val accumulated = StringBuilder()
      chat.sendMessageStream(enrichedPrompt).collect { chunk ->
        val delta = chunk.text
        if (!delta.isNullOrEmpty()) {
          accumulated.append(delta)
          onChunk(accumulated.toString(), modelName)
        }
      }
      accumulated.toString()
    }
  }

  override suspend fun analyzeAndRecommendDeviceConfig(
    diagnosticContext: SafePrTurboDiagnosticContext,
    telemetry: DeviceSpecsTelemetry,
  ): AiDeviceConfigPlan {
    val prompt = buildString {
      appendLine(telemetry.toPromptBlock())
      appendLine()
      appendLine(diagnosticContext.toPromptHeader())
      appendLine()
      appendLine(
        "Calcule la configuration optimale la plus rapide supportée de manière fiable par cet appareil pour PR Social + Instagram WebView (et indique combien de navigateurs N1-N4 ce téléphone peut faire tourner en parallèle sans crash WebView).",
      )
    }

    val (rawJson, usedModel) = runWithFallback(
      primary = primaryConfigModel,
      fallback = fallbackConfigModel,
    ) { model, modelName ->
      val sb = StringBuilder()
      model.generateContentStream(prompt).collect { chunk ->
        val delta = chunk.text
        if (!delta.isNullOrEmpty()) sb.append(delta)
      }
      sb.toString() to modelName
    }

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
}
