package com.example.afree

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

private const val TAG = "SupportViewModel"

sealed interface SupportUiState {
  data object Idle : SupportUiState
  data object Loading : SupportUiState
  data class Streaming(val partialText: String) : SupportUiState
  data class Error(val message: String) : SupportUiState
}

class SupportViewModel(
  private val repository: SupportAiRepository = FirebaseSupportAiRepository(),
) : ViewModel() {

  private var nextId = 2L

  private val _messages = MutableStateFlow(
    listOf(
      SupportChatMessage(
        id = 1L,
        isUser = false,
        text = "Bonjour ! Je suis l'assistant Gemini du Support A-Free-Bot.\n" +
          "Décris ton problème (Accessibilité, Modes Shorts/Vidéos, couleur orange, réglages en ms, thèmes, chat, maintenance) : " +
          "j'analyse l'état de ton bot en direct pour t'aider. (Zéro accès aux codes d'activation par sécurité.)",
      ),
    ),
  )
  val messages: StateFlow<List<SupportChatMessage>> = _messages.asStateFlow()

  private val _uiState = MutableStateFlow<SupportUiState>(SupportUiState.Idle)
  val uiState: StateFlow<SupportUiState> = _uiState.asStateFlow()

  fun dismissError() {
    if (_uiState.value is SupportUiState.Error) {
      _uiState.value = SupportUiState.Idle
    }
  }

  fun sendQuestion(question: String, appState: AFreeState) {
    val clean = question.trim()
    if (clean.isEmpty()) return
    if (_uiState.value is SupportUiState.Loading || _uiState.value is SupportUiState.Streaming) return

    val priorHistory = _messages.value
    val userMsg = SupportChatMessage(id = nextId++, isUser = true, text = clean)
    _messages.update { it + userMsg }
    _uiState.value = SupportUiState.Loading

    val diagnostic = SafeBotDiagnosticContext.fromState(appState)
    viewModelScope.launch {
      try {
        val fullReply = repository.streamSupportReply(
          userQuestion = clean,
          history = priorHistory,
          diagnostic = diagnostic,
          onPartial = { partial ->
            _uiState.value = SupportUiState.Streaming(partial)
          },
        )
        if (fullReply.isNotBlank()) {
          _messages.update { it + SupportChatMessage(id = nextId++, isUser = false, text = fullReply) }
          _uiState.value = SupportUiState.Idle
        } else {
          _uiState.value = SupportUiState.Error("Le modèle Gemini n'a renvoyé aucune réponse.")
        }
      } catch (e: TimeoutCancellationException) {
        Log.e(TAG, "Support AI generation timed out after fallback attempt", e)
        _uiState.value = SupportUiState.Error("Délai d'attente dépassé. Vérifie ta connexion et réessaie.")
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Log.e(TAG, "Firebase AI support failed", e)
        _uiState.value = SupportUiState.Error(e.localizedMessage ?: "Erreur lors de l'appel à Gemini AI.")
      }
    }
  }
}
