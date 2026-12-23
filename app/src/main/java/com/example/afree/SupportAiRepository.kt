package com.example.afree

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

private const val TAG = "SupportAiRepo"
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
 * Contexte de diagnostic strictement isolé :
 * ne contient NI code d'activation, NI jeton, NI empreinte appareil, NI clé API.
 */
data class SafeBotDiagnosticContext(
  val mode: AFreeMode,
  val phase: BotPhase,
  val isRunning: Boolean,
  val isPaused: Boolean,
  val afreeInstalled: Boolean,
  val accessibilityEnabled: Boolean,
  val serviceConnected: Boolean,
  val overlayPermissionGranted: Boolean,
  val batteryOptimizationIgnored: Boolean,
  val screenshotSupported: Boolean,
  val speedPercent: Int,
  val useCustomTimings: Boolean,
  val customTimings: CustomTimingsMs,
  val sessionLikes: Int,
  val alreadyLikedSkipped: Int,
  val ambiguousSkips: Int,
  val maintenanceActive: Boolean,
  val remoteAllowed: Boolean,
) {
  fun toSafeDiagnosticSummary(): String = """
    |État technique actuel de l'appareil (aucune donnée sensible incluse) :
    |- Mode sélectionné : ${mode.label}
    |- Phase moteur : ${phase.label} | En cours=${isRunning} | En pause=${isPaused}
    |- AFree détecté : $afreeInstalled
    |- Service Accessibilité activé : $accessibilityEnabled | Connecté : $serviceConnected
    |- Permission superposition overlay : $overlayPermissionGranted
    |- Batterie sans restriction : $batteryOptimizationIgnored
    |- Capture pixel Android 11+ supportée : $screenshotSupported
    |- Mode vitesse : ${if (useCustomTimings) "Manuel ms (tap=${customTimings.tapDurationMs}, preVerif=${customTimings.initialVerifyDelayMs}, poll=${customTimings.verifyPollMs}, maxWait=${customTimings.verifyMaxWaitMs}, postScroll=${customTimings.scrollSettleMs}, loop=${customTimings.loopDelayMs}, swipe=${customTimings.swipeMs}, openVideo=${customTimings.videoOpenPollMs}, returnList=${customTimings.videoReturnSettleMs})" else "$speedPercent%"}
    |- Session : ${sessionLikes} likes, ${alreadyLikedSkipped} déjà likés protégés, ${ambiguousSkips} sauts ambigus
    |- Maintenance admin active : $maintenanceActive | Autorisation distante : $remoteAllowed
  """.trimMargin()

  companion object {
    fun fromState(state: AFreeState): SafeBotDiagnosticContext = SafeBotDiagnosticContext(
      mode = state.mode,
      phase = state.phase,
      isRunning = state.isRunning,
      isPaused = state.isPaused,
      afreeInstalled = state.afreeInstalled,
      accessibilityEnabled = state.accessibilityEnabled,
      serviceConnected = state.serviceConnected,
      overlayPermissionGranted = state.overlayPermissionGranted,
      batteryOptimizationIgnored = state.batteryOptimizationIgnored,
      screenshotSupported = state.screenshotSupported,
      speedPercent = state.speedPercent,
      useCustomTimings = state.useCustomTimings,
      customTimings = state.customTimings,
      sessionLikes = state.sessionLikes,
      alreadyLikedSkipped = state.alreadyLikedSkipped,
      ambiguousSkips = state.ambiguousSkips,
      maintenanceActive = state.maintenanceActive,
      remoteAllowed = state.remoteAllowed,
    )
  }
}

data class SupportChatMessage(
  val id: Long,
  val isUser: Boolean,
  val text: String,
)

interface SupportAiRepository {
  suspend fun streamSupportReply(
    userQuestion: String,
    history: List<SupportChatMessage>,
    diagnostic: SafeBotDiagnosticContext,
    onPartial: (String) -> Unit,
  ): String
}

/**
 * Base de connaissances exhaustive et règles de sécurité strictes pour l'IA Support d'A-Free-Bot.
 */
object AFreeBotKnowledgeBase {
  const val SYSTEM_INSTRUCTION = """
Tu es l'assistant officiel de Support technique de l'application Android « A-Free-Bot ».

RÈGLES DE SÉCURITÉ ABSOLUES (NE JAMAIS TRANSGRESSER) :
1. SUJET STRICT : Tu réponds UNIQUEMENT aux questions, pannes, réglages et explications concernant A-Free-Bot. Si l'utilisateur pose une question hors-sujet (cuisine, code général, devoirs, politique, autres apps sans lien, etc.), refuse poliment en une phrase et invite-le à poser une question sur A-Free-Bot.
2. ZÉRO ACCÈS LICENCES / CODES : Tu n'as AUCUN accès aux codes d'activation (12 caractères), ni aux jetons (bot_token), ni à la base Supabase, ni aux identifiants admin. Tu ne peux NI lire, NI écrire, NI générer, NI vérifier, NI contourner un code d'activation, un bannissement, une désactivation à distance ou la maintenance. En cas de demande liée à un code/ban/contournement, refuse fermement et dis à l'utilisateur de contacter directement son administrateur.
3. LANGUE & STYLE : Réponds en français clair, structuré par étapes numérotées concises, en t'appuyant sur les valeurs techniques exactes du diagnostic de l'appareil fourni avec le message.

DOCUMENTATION TECHNIQUE EXHAUSTIVE D'A-FREE-BOT (TOUTES FONCTIONNALITÉS) :

1. Architecture & Rôle :
   - A-Free-Bot automatise les « J'aime » sur l'application AFree (package `com.arround.afree` ou variantes détectées automatiquement) via `AFreeAccessibilityService` (Accessibilité Android) et `AccessibilityService.takeScreenshot()` (Android 11+ / API 30+).
   - L'app ne nécessite aucune coordonnée manuelle : toute la détection UI + pixels est automatique.

2. Protection Zéro Délike (Anti-Unlike) :
   - Avant chaque clic, `AFreePixelDetector` inspecte les pixels du cœur (Shorts) ou de la pilule J'aime (Vidéos).
   - Si du orange est déjà détecté ou si l'état est ambigu, le bot N'EFFECTUE AUCUN CLIC pour ne jamais déliker une vidéo déjà aimée, et incrémente le compteur « Protégés (déjà ♥) ».
   - Après le clic, une boucle de vérification sonde la couleur jusqu'à `verifyMaxWaitMs` toutes les `verifyPollMs` ms pour confirmer le passage à l'orange avant de passer à la vidéo suivante.

3. Deux Modes d'automatisation (onglet Bot) :
   - Mode SHORTS (`AFreeMode.SHORTS`) :
     * Repère le cœur à droite de l'écran, vérifie qu'il n'est pas orange, tape une fois, attend l'orange, puis exécute un swipe vers le haut vers le Short suivant.
     * Si un Short est non éligible, ambigu ou déjà liké, il est zappé sans être liké/déliké.
   - Mode VIDÉOS (`AFreeMode.VIDEOS`) :
     * Détecte visuellement chaque vignette vidéo dans la liste (sans jamais cliquer sur les textes/descriptions en dessous).
     * Clique au centre de la vignette pour ouvrir `VIDEO_DETAIL`, attend l'ouverture (`videoOpenPollMs`), repère la pilule « J'aime », vérifie qu'elle n'est pas déjà orange, clique, confirme l'orange, clique sur le bouton Fermer en haut à droite, attend `videoReturnSettleMs`, puis calcule dynamiquement la distance exacte de défilement jusqu'à la prochaine vignette non visitée en dessous (`computeNextVideoScrollPlan`).

4. Sécurité Applications récentes / Arrière-plan :
   - Dès que la fenêtre active n'est plus AFree (ex : utilisateur ouvre Applications récentes, l'écran d'accueil, ou A-Free-Bot), le moteur bloque tout clic et tout swipe et passe en phase « En attente d'AFree ».
   - Conseiller d'activer « Batterie sans restriction » pour éviter qu'Android ne tue le service en arrière-plan.

5. Onglet Vitesse & Réglages manuels en millisecondes (`0` à `+∞` ms) :
   - Mode Curseur : de `50%` (Prudent) à `300%` (Ultra Max), avec 4 paliers rapides : Prudent (`75%`), Rapide (`140%`), Éclair (`220%`), Ultra Max (`300%`).
   - Mode Réglages manuels exacts en millisecondes (`useCustomTimings`) : saisie clavier libre de `0` ms à `+∞` sur 9 paramètres :
     1. `Tap (ms)` (`tapDurationMs`) : durée d'appui du doigt (minimum matériel Android 10ms lors du dispatch).
     2. `Pré-vérif (ms)` (`initialVerifyDelayMs`) : pause après le tap avant la première lecture pixel orange.
     3. `Poll ♥ (ms)` (`verifyPollMs`) : intervalle entre deux captures d'écran de vérification orange.
     4. `Attente max ♥ (ms)` (`verifyMaxWaitMs`) : durée maximale d'attente du passage à l'orange (augmenter sur connexion lente ou animations lentes).
     5. `Post-scroll (ms)` (`scrollSettleMs`) : pause après un scroll/swipe pour laisser le flux se stabiliser.
     6. `Inter-boucle (ms)` (`loopDelayMs`) : pause entre deux cycles complets.
     7. `Swipe (ms)` (`swipeMs`) : durée du geste de balayage (minimum matériel 40ms).
     8. `Ouvrir vidéo (ms)` (`videoOpenPollMs`) : attente entre sondages lors de l'ouverture d'une vidéo.
     9. `Retour liste (ms)` (`videoReturnSettleMs`) : pause après fermeture d'une vidéo avant de rescanner la liste.
   - Bouton `0 ms Extrême` pour passer instantanément aux délais minimums.
   - Contrôle flottant : pilule compacte draggables placée en haut à gauche (hors zone cœur/fermer) permettant de changer de mode, mettre en pause ou fermer.
   - Plafond de likes (`maxLikesLimit`) : `0` = illimité, sinon arrêt automatique une fois le quota session atteint.

6. Onglet Chat communautaire :
   - Chaque utilisateur y apparaît sous le **pseudo de son bot** et son **avatar emoji** (nécessite une licence activée + config Supabase).
   - 3 canaux : **Global** (tous les utilisateurs), **Individuel / DM** (liste et recherche des bots + statut en ligne), **Groupes** (créer un groupe, inviter des membres, rejoindre des groupes existants). Anti-spam : max 8 messages / 15s.

7. Onglet Profil & Studio Thèmes :
   - Profil utilisateur : choix parmi 24 emojis d'avatar, bio éditable (160 car.), rang progressif selon le total de likes, rotation du jeton de sécurité Keystore.
   - **36 thèmes complets** : 18 thèmes Dark Mode (Obsidian Braise, AMOLED Noir Pur, Océan Minuit, Cyberpunk 2077, Terminal Matrix, etc.) + 18 thèmes Clairs (Lumière Jour, AFree Soleil, Neige Nordique, Brise Menthe, etc.).
   - **4 styles d'affichage** (`Moderne`, `Compact`, `Néon Cyber`, `Épuré`), arrondi des cartes (`6..28 dp`), taille de police (`85%..125%`), fond dégradé et retour haptique.

8. Notifications Admin, Maintenance & Sécurité :
   - Notifications Admin : cloche en haut de l'onglet Bot avec badge non-lu et niveaux (`info`, `success`, `warning`, `urgent`), envoyées à tous, à un bot ou à une sélection.
   - Mode Maintenance : mis en pause à distance automatique de tous les bots actifs pendant une maintenance admin, puis réactivation automatique exacte à la fin (uniquement ceux pausés par la maintenance).
   - Sécurité client/serveur : jeton chiffré matériellement via Android Keystore AES-256-GCM, RPC Supabase HTTPS-only avec RLS strict, anti-bruteforce et audit serveur.
"""

  val FORBIDDEN_KEYWORDS = listOf(
    "code d'activation", "activation code", "clé d'activation", "cle d'activation",
    "generer code", "générer un code", "donne un code", "donner un code", "mon code",
    "contourner", "bypass", "crack", "pirater", "hack", "bot_token", "admin password",
    "mot de passe admin", "débannir", "debannir", "enlever le ban", "supabase_url",
    "anon_key", "service_role", "lire le code", "écrire un code", "ecrire un code",
  )

  fun isForbiddenCodeOrBypassQuery(question: String): Boolean {
    val q = question.trim().lowercase()
    return FORBIDDEN_KEYWORDS.any { q.contains(it) }
  }
}

class FirebaseSupportAiRepository : SupportAiRepository {

  private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
    Firebase.ai.generativeModel(
      modelName = modelName,
      generationConfig = generationConfig {
        thinkingConfig = thinkingConfig {
          thinkingLevel = level
        }
      },
      systemInstruction = content {
        text(AFreeBotKnowledgeBase.SYSTEM_INSTRUCTION)
      },
    )

  private val primaryModel by lazy {
    // gemini-4-hydrogen defaults to HIGH and rejects MINIMAL with HTTP 400; LOW minimizes latency safely.
    createModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
  }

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
    block: suspend (GenerativeModel) -> T,
  ): T {
    try {
      return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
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
    return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
  }

  override suspend fun streamSupportReply(
    userQuestion: String,
    history: List<SupportChatMessage>,
    diagnostic: SafeBotDiagnosticContext,
    onPartial: (String) -> Unit,
  ): String {
    if (AFreeBotKnowledgeBase.isForbiddenCodeOrBypassQuery(userQuestion)) {
      val refusal = "Refus sécurité : le Support IA d'A-Free-Bot n'a aucun accès aux codes d'activation, jetons ou contournements. " +
        "Contacte directement ton administrateur pour toute question liée à ta licence ou à un bannissement."
      onPartial(refusal)
      return refusal
    }

    val sdkHistory: List<Content> = history
      .filter { it.text.isNotBlank() }
      .takeLast(10)
      .map { msg ->
        content(role = if (msg.isUser) "user" else "model") {
          text(msg.text)
        }
      }

    val enrichedTurn = """
      |${diagnostic.toSafeDiagnosticSummary()}
      |
      |Question de l'utilisateur :
      |$userQuestion
    """.trimMargin()

    return runWithFallback { model ->
      val chat = model.startChat(history = sdkHistory)
      val accumulated = StringBuilder()
      chat.sendMessageStream(enrichedTurn).collect { chunk ->
        val delta = chunk.text
        if (!delta.isNullOrEmpty()) {
          accumulated.append(delta)
          onPartial(accumulated.toString())
        }
      }
      accumulated.toString()
    }
  }
}
