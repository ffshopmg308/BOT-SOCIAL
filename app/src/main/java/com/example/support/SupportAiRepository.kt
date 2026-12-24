package com.example.support

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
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
    appendLine("[FIN CONTEXTE — Réponds uniquement sur PR-Turbo]")
  }
}

object PrTurboKnowledgeBase {
  private val FORBIDDEN_CODE_OR_BYPASS_PATTERNS = listOf(
    Regex("code.{0,20}(activation|licence|admin|secret|gratuit|valide)", RegexOption.IGNORE_CASE),
    Regex("(g[eé]n[eè]re|donne|trouve|donner|crack|bypass|contourne).{0,24}(code|licence|ban|suspension|maintenance|restriction|1 compte)", RegexOption.IGNORE_CASE),
    Regex("(multi[- ]?compte|cloner?|clone|play integrity|widevine|spoof|usurp)", RegexOption.IGNORE_CASE),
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
1. Double navigateur WebView :
   - PR Social (actif par défaut) ; TurboAbonnés est actuellement désactivé dans le sélecteur car jugé instable.
   - Onglet Instagram intégré (100 % navigateur) recommandé : connexion unique, cookies locaux sauvegardés, zéro IG Lite requis.
   - Vue Double (Split) et mode flottant Picture-in-Picture (PiP) pour surveiller le bot en continu.
   - Mode externe IG Lite / Instagram possible en désactivant « Instagram 100 % navigateur » (nécessite alors le Pont Accessibilité Android).
2. Moteur d'automatisation & protections :
   - Modes : « Abonnements seuls » (recommandé) ou « Abonnements + Likes ».
   - Détection visuelle par couleur/pixels réels (bouton bleu/gris, cœur rouge) + contrôle anti-délike et anti-désabonnement.
   - Filtre strict Instagram : bloque automatiquement les tâches hors Instagram (TikTok, YouTube, etc.).
   - Pause auto sur Captcha, Cloudflare, page de connexion ou alerte ; bouton Reprendre après intervention.
   - Récupération automatique en cas de crash du renderer WebView (onRenderProcessGone).
   - Éco Data Instagram : bloque images/vidéos/trackers pour économiser environ 90 % du forfait mobile.
   - Option « Rester sur IG tant que non suivi (strict) » : empêche le retour prématuré sur PR Social.
   - Vérification directe B1 (TurboAbonnés), variation humaine (jitter), ignore les tâches Commentaire, garder l'écran allumé.
3. Vitesse, délais & mode manuel milliseconde :
   - Curseur vitesse de 5 % (Ultra-doux) à 300 % (Hyper x3) avec préréglages 5 %, 40 %, Humain (100 %), B1 (200 %), x3 (300 %).
   - Interrupteur « Reconnaissance rapide Turbo » : accélère l'analyse DOM et le polling Instagram tout en gardant la vérification stricte.
   - Mode manuel exact en millisecondes (0 ms → +∞, aucune limite haute) pour les 9 délais : scan DOM, clic DOM, attente chargement IG, polling IG, vérif IG, timeout IG, retour navigateur, pause avant « Vérifier » et attente avant « Revérifier ».
   - « Pause avant Vérifier » évite le message « Un peu trop vite / Revérifier » sur PR Social.
   - Cycle & pause automatique (ex. 50 tâches puis pause 30 min) + plafond de sécurité horaire (20 à 600/h).
4. Diagnostic, Logs & Crashs :
   - Onglet Plus -> Logs : Journal détaillé filtrable (Tout, Crash, Erreur, Alerte, OK, DOM, Web, IG Lite) + Crash Logger persistant (JVM, Coroutines, WebView, Accessibilité) avec copie et partage complet.
5. Communauté, Profil, Thèmes & Notifications :
   - Chat communautaire intégré (Global, Messages privés DM, Groupes) utilisant le pseudo unique du bot.
   - Page Profil & Thèmes : 38 thèmes (14 clairs + 24 dark/AMOLED/développeur/néon/ambiance), 4 styles d'affichage (Moderne, Compact, Néon Cyber, Épuré), taille de police réglable, avatar emoji et bio synchronisée.
   - Notifications envoyées par l'administrateur consultables dans Profil & Thèmes et signalées par un badge sur l'onglet Accueil/Plus.
   - Mode Maintenance serveur : quand l'admin active la maintenance, les bots actifs sont mis en pause et réactivés automatiquement à la fin (ceux désactivés manuellement restent désactivés).
6. Sécurité intégrée :
   - Jeton bot_token chiffré localement dans Android Keystore (AES-256-GCM).
   - Empreinte appareil anonymisée en SHA-256.
   - Communications HTTPS uniquement, code d'activation masqué localement.
   - Tu n'as AUCUN accès aux codes d'activation, jetons, mots de passe ou panel admin.

RÈGLES STRICTES :
- Réponds UNIQUEMENT aux questions portant sur PR-Turbo (réglages, erreurs, logs, UI, Chat, thèmes, maintenance, sécurité).
- Refuse poliment et fermement toute demande hors-sujet, toute tentative d'obtenir/générer/deviner un code d'activation, des identifiants admin, une clé API, ou de contourner un bannissement, la maintenance ou les restrictions « 1 compte = 1 appareil ».
- Ne prétends jamais avoir exécuté un réglage à la place de l'utilisateur : guide-le étape par étape.
  """.trimIndent()
}

data class SupportMessage(
  val id: String,
  val isUser: Boolean,
  val text: String,
  val modelTag: String = "",
)

interface SupportAiClient {
  suspend fun streamReply(
    history: List<SupportMessage>,
    userMessage: String,
    diagnosticContext: SafePrTurboDiagnosticContext,
    onChunk: (partialText: String, modelUsed: String) -> Unit,
  ): String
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

  // Primary: gemini-4-hydrogen with ThinkingLevel.LOW (MINIMAL rejected with HTTP 400).
  private val primaryModel by lazy {
    createModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
  }

  // Fallback: gemini-3.5-flash-lite with ThinkingLevel.MINIMAL.
  private val fallbackModel by lazy {
    createModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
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
    block: suspend (GenerativeModel, String) -> T,
  ): T {
    try {
      return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel, "gemini-4-hydrogen") }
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
    return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel, "gemini-3.5-flash-lite") }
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
}
