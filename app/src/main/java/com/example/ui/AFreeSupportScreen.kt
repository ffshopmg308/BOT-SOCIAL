package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.afree.AFreeState
import com.example.afree.SupportUiState
import com.example.afree.SupportViewModel
import com.example.ui.theme.LocalAFreeTheme

private val QUICK_SUPPORT_QUESTIONS = listOf(
  "Pourquoi le bot zappe certains Shorts ?",
  "Quels réglages ms pour mon appareil ?",
  "L'accessibilité ne démarre pas",
  "Mode Vidéos & détection vignettes",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AFreeSupportScreen(
  state: AFreeState,
  supportViewModel: SupportViewModel = viewModel(),
) {
  val theme = LocalAFreeTheme.current
  val messages by supportViewModel.messages.collectAsStateWithLifecycle()
  val uiState by supportViewModel.uiState.collectAsStateWithLifecycle()
  var input by remember { mutableStateOf("") }
  val listState = rememberLazyListState()

  val isBusy = uiState is SupportUiState.Loading || uiState is SupportUiState.Streaming
  val streamingText = (uiState as? SupportUiState.Streaming)?.partialText

  LaunchedEffect(messages.size, streamingText) {
    val targetIdx = (messages.size + if (streamingText != null) 1 else 0) - 1
    if (targetIdx >= 0) listState.animateScrollToItem(targetIdx)
  }

  fun submitQuestion(question: String) {
    val clean = question.trim()
    if (clean.isEmpty() || isBusy) return
    input = ""
    supportViewModel.sendQuestion(clean, state)
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .padding(horizontal = 16.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      Icon(Icons.Rounded.SupportAgent, contentDescription = null, tint = theme.primary, modifier = Modifier.size(24.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text("Support IA A-Free-Bot", color = theme.textPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
        Text("Diagnostic en direct • Zéro accès codes", color = theme.secondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
      }
      ThemedStatusPill(text = "GEMINI IA", color = theme.secondary)
    }

    (uiState as? SupportUiState.Error)?.let { err ->
      ThemedCard(highlighted = true, accentColor = theme.danger) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = theme.danger, modifier = Modifier.size(20.dp))
          Text(err.message, color = theme.textPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f))
          TextButton(
            onClick = { supportViewModel.dismissError() },
            modifier = Modifier.minimumInteractiveComponentSize(),
          ) {
            Text("OK", color = theme.danger, fontWeight = FontWeight.Bold)
          }
        }
      }
    }

    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      QUICK_SUPPORT_QUESTIONS.forEach { q ->
        Surface(
          shape = RoundedCornerShape(999.dp),
          color = theme.surface,
          border = BorderStroke(1.dp, theme.border),
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(999.dp))
            .clickable(enabled = !isBusy) { submitQuestion(q) },
        ) {
          Text(
            q,
            color = theme.textSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
          )
        }
      }
    }

    LazyColumn(
      state = listState,
      modifier = Modifier.weight(1f).fillMaxWidth(),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      items(messages, key = { it.id }) { msg ->
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = if (msg.isUser) Arrangement.End else Arrangement.Start,
        ) {
          Surface(
            shape = RoundedCornerShape(16.dp),
            color = if (msg.isUser) theme.primarySoft else theme.surface,
            border = BorderStroke(1.dp, if (msg.isUser) theme.primary else theme.border),
            modifier = Modifier.widthIn(max = 320.dp),
          ) {
            Text(
              text = msg.text,
              color = theme.textPrimary,
              fontSize = 12.5.sp,
              lineHeight = 18.sp,
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            )
          }
        }
      }

      if (streamingText != null) {
        item(key = "streaming_reply") {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
            Surface(
              shape = RoundedCornerShape(16.dp),
              color = theme.surface,
              border = BorderStroke(1.dp, theme.primary.copy(alpha = 0.6f)),
              modifier = Modifier.widthIn(max = 320.dp),
            ) {
              Text(
                text = streamingText,
                color = theme.textPrimary,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
              )
            }
          }
        }
      }

      if (uiState is SupportUiState.Loading) {
        item(key = "loading_indicator") {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CircularProgressIndicator(color = theme.primary, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = theme.primaryLight, modifier = Modifier.size(16.dp))
            Text("Analyse Gemini en cours…", color = theme.textMuted, fontSize = 12.sp)
          }
        }
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      OutlinedTextField(
        value = input,
        onValueChange = { input = it.take(400) },
        placeholder = { Text("Pose une question sur le bot…", color = theme.textMuted) },
        maxLines = 3,
        colors = themedTextFieldColors(),
        modifier = Modifier.weight(1f).testTag("support_question_input"),
      )
      Button(
        onClick = { submitQuestion(input) },
        enabled = !isBusy && input.isNotBlank(),
        colors = ButtonDefaults.buttonColors(containerColor = theme.primary, contentColor = theme.onPrimary),
        contentPadding = PaddingValues(0.dp),
        modifier = Modifier.size(52.dp).testTag("support_send_button"),
      ) {
        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Envoyer au support")
      }
    }
  }
}
