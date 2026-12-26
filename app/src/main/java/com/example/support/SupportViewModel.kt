package com.example.support

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

sealed interface SupportUiState {
  data object Idle : SupportUiState
  data object Loading : SupportUiState
  data class Streaming(val partialText: String, val modelTag: String) : SupportUiState
  data class Error(val message: String) : SupportUiState
}

class SupportViewModel(
  private val repository: SupportAiClient = SupportAiRepository(),
) : ViewModel() {

  private val _messages = MutableStateFlow(
    listOf(
      SupportMessage(
        id = "welcome",
        isUser = false,
        text = "Bonjour ! Je suis le Support IA PR-Turbo. Pose-moi une question sur les réglages vitesse/ms, Instagram intégré, Éco Data, les erreurs ou les logs — je ne peux pas traiter les codes d'activation ni contourner les restrictions.",
        modelTag = "PR-Turbo Support",
      ),
    ),
  )
  val messages: StateFlow<List<SupportMessage>> = _messages.asStateFlow()

  private val _uiState = MutableStateFlow<SupportUiState>(SupportUiState.Idle)
  val uiState: StateFlow<SupportUiState> = _uiState.asStateFlow()

  fun sendQuestion(question: String, context: SafePrTurboDiagnosticContext) {
    val clean = question.trim()
    if (clean.isEmpty()) return
    if (_uiState.value is SupportUiState.Loading || _uiState.value is SupportUiState.Streaming) return

    val previousHistory = _messages.value.filter { it.id != "welcome" }
    val userMsg = SupportMessage(
      id = UUID.randomUUID().toString(),
      isUser = true,
      text = clean,
    )
    _messages.update { it + userMsg }
    _uiState.value = SupportUiState.Loading

    viewModelScope.launch {
      try {
        var lastModel = ""
        val reply = repository.streamReply(
          history = previousHistory,
          userMessage = clean,
          diagnosticContext = context,
        ) { partial, modelUsed ->
          lastModel = modelUsed
          if (partial.isNotEmpty()) {
            _uiState.value = SupportUiState.Streaming(partial, modelUsed)
          }
        }
        if (reply.isNotBlank()) {
          _messages.update {
            it + SupportMessage(
              id = UUID.randomUUID().toString(),
              isUser = false,
              text = reply.trim(),
              modelTag = lastModel,
            )
          }
          _uiState.value = SupportUiState.Idle
        } else {
          _uiState.value = SupportUiState.Error("Le modèle n'a renvoyé aucune réponse.")
        }
      } catch (e: TimeoutCancellationException) {
        Log.e(TAG, "Support AI timed out after fallback attempt", e)
        _uiState.value = SupportUiState.Error("Délai dépassé. Vérifie ta connexion et réessaie.")
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Log.e(TAG, "Support AI generation failed", e)
        _uiState.value = SupportUiState.Error(formatSupportError(e))
      }
    }
  }

  fun analyzeAndOptimizeForDevice(
    context: SafePrTurboDiagnosticContext,
    telemetry: DeviceSpecsTelemetry,
  ) {
    if (_uiState.value is SupportUiState.Loading || _uiState.value is SupportUiState.Streaming) return

    val userMsg = SupportMessage(
      id = UUID.randomUUID().toString(),
      isUser = true,
      text = "Analyse mon téléphone (${telemetry.toShortSummary()}) et propose la configuration PR-Turbo la plus rapide supportée.",
    )
    _messages.update { it + userMsg }
    _uiState.value = SupportUiState.Loading

    viewModelScope.launch {
      try {
        val plan = repository.analyzeAndRecommendDeviceConfig(context, telemetry)
        val t = plan.customTimingsMs
        val summaryText = buildString {
          appendLine("Configuration optimale calculée pour ton appareil :")
          appendLine("• Vitesse : ${plan.speedPercent}% (${if (plan.fastRecognitionEnabled) "Reconnaissance Turbo ⚡" else "Standard"})")
          appendLine("• Multi-Compte N1–N4 : max ${plan.recommendedMaxSlots} navigateur(s) en parallèle")
          appendLine("• Délais ms : Scan ${t.domScanIntervalMs}ms • Clic ${t.domClickDelayMs}ms • IG ${t.igLoadWaitMs}ms • Anti-rebond ${t.followStickyDwellMs}ms • Pré-vérif ${t.preVerifyDelayMs}ms")
          appendLine("• Protections : Éco Data ${if (plan.dataSaverEnabled) "ON" else "OFF"} • Strict IG ${if (plan.strictStayOnIg) "ON" else "OFF"} • Cycle ${plan.cycleMaxTasks} tâches / ${plan.cycleBreakMinutes} min")
          appendLine()
          append(plan.explanation)
        }
        _messages.update {
          it + SupportMessage(
            id = UUID.randomUUID().toString(),
            isUser = false,
            text = summaryText,
            modelTag = plan.modelTag,
            recommendedPlan = plan,
          )
        }
        _uiState.value = SupportUiState.Idle
      } catch (e: TimeoutCancellationException) {
        Log.e(TAG, "Device config AI timed out", e)
        _uiState.value = SupportUiState.Error("Délai dépassé lors de l'analyse appareil. Réessaie.")
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Log.e(TAG, "Device config AI failed", e)
        _uiState.value = SupportUiState.Error(formatSupportError(e))
      }
    }
  }

  fun markPlanApplied(messageId: String) {
    _messages.update { list ->
      list.map { msg ->
        val plan = msg.recommendedPlan
        if (msg.id == messageId && plan != null) {
          msg.copy(recommendedPlan = plan.copy(applied = true))
        } else {
          msg
        }
      }
    }
  }

  private fun formatSupportError(e: Exception): String {
    val rawMsg = e.localizedMessage.orEmpty()
    return when {
      rawMsg.contains("Default FirebaseApp is not initialized", ignoreCase = true) ->
        com.example.licensing.AppCheckInitStatus.diagnosticError
          ?: "Firebase n'est pas initialisé dans cet APK (app/google-services.json manquant lors du build). Recompile la dernière version via GitHub Actions."
      !com.example.licensing.AppCheckInitStatus.isAppCheckConfigured &&
        com.example.licensing.AppCheckInitStatus.diagnosticError != null ->
        com.example.licensing.AppCheckInitStatus.diagnosticError!!
      rawMsg.contains("app check", ignoreCase = true) ->
        rawMsg + com.example.licensing.AppCheckInitStatus.formatAppCheckDiagnosticSuffix()
      rawMsg.isNotBlank() -> rawMsg
      else -> "Impossible de contacter l'assistant Support IA (vérifie App Check et la connexion)."
    }
  }

  fun dismissError() {
    if (_uiState.value is SupportUiState.Error) {
      _uiState.value = SupportUiState.Idle
    }
  }

  fun clearConversation() {
    if (_uiState.value is SupportUiState.Loading || _uiState.value is SupportUiState.Streaming) return
    _messages.value = _messages.value.take(1)
    _uiState.value = SupportUiState.Idle
  }

  companion object {
    private const val TAG = "SupportViewModel"
  }
}
