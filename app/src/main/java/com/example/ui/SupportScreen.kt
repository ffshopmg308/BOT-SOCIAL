package com.example.ui

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.automation.AutomationState
import com.example.licensing.LicenseState
import com.example.support.AiDeviceConfigPlan
import com.example.support.DeviceConfigAdvisor
import com.example.support.DeviceSpecsTelemetry
import com.example.support.SafePrTurboDiagnosticContext
import com.example.support.SupportMessage
import com.example.support.SupportUiState
import com.example.support.SupportViewModel
import com.example.ui.theme.LocalPrTurboCustomization
import com.example.ui.theme.LocalPrTurboTheme
import com.example.ui.theme.PrTurboThemes

private val QUICK_PROMPTS = listOf(
  "Comment configurer Espace Multi-Compte N1-N4 ?",
  "Pourquoi PR Social dit « Un peu trop vite » ?",
  "Comment régler le mode manuel ms (0 ms → +∞) ?",
  "Comment activer Éco Data et la détection couleur ?",
  "Différence entre Instagram intégré et IG Lite ?",
  "Comment lire mes logs et crashs WebView ?",
  "Que fait le mode Maintenance serveur ?",
)

@Composable
fun SupportScreen(
  supportViewModel: SupportViewModel,
  automationState: AutomationState,
  licenseState: LicenseState,
  onBack: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val palette = LocalPrTurboTheme.current
  val customization = LocalPrTurboCustomization.current
  val messages by supportViewModel.messages.collectAsStateWithLifecycle()
  val uiState by supportViewModel.uiState.collectAsStateWithLifecycle()
  var input by rememberSaveable { mutableStateOf("") }
  val listState = rememberLazyListState()

  val isBusy = uiState is SupportUiState.Loading || uiState is SupportUiState.Streaming
  val deviceTelemetry = remember(
    automationState.isBatteryOptimizationIgnored,
    automationState.isOverlayPermissionGranted,
  ) {
    DeviceSpecsTelemetry.collect(context, automationState)
  }

  val diagnosticContext = SafePrTurboDiagnosticContext(
    activeSiteLabel = automationState.activeSite.label,
    browserPaneLabel = automationState.browserPane.label,
    speedPercent = automationState.speedPercent,
    fastRecognitionEnabled = automationState.fastRecognitionEnabled,
    useCustomTimingsMs = automationState.useCustomTimingsMs,
    followOnlyMode = automationState.followOnlyMode,
    useEmbeddedInstagram = automationState.useEmbeddedInstagram,
    dataSaverEnabled = automationState.dataSaverEnabled,
    visualColorCheckEnabled = automationState.visualColorCheckEnabled,
    strictStayOnIg = automationState.strictStayOnIg,
    cycleBreakEnabled = automationState.cycleBreakEnabled,
    cycleMaxTasks = automationState.cycleMaxTasks,
    cycleBreakMinutes = automationState.cycleBreakMinutes,
    preVerifyDelaySec = automationState.preVerifyDelaySec,
    reverifyDelaySec = automationState.reverifyDelaySec,
    igTimeoutSec = automationState.igTimeoutSec,
    maxTasksPerHour = automationState.maxTasksPerHour,
    followsDone = automationState.followsDone,
    likesDone = automationState.likesDone,
    errorsCount = automationState.errorsCount,
    crashCount = automationState.crashReports.size,
    maintenanceActive = licenseState.maintenanceActive,
    themeName = PrTurboThemes.byId(customization.themeId).name,
    displayStyleLabel = customization.displayStyle.label,
    deviceSummary = deviceTelemetry.toShortSummary(),
  )

  LaunchedEffect(messages.size, (uiState as? SupportUiState.Streaming)?.partialText?.length) {
    val target = messages.size + (if (isBusy) 1 else 0)
    if (target > 0) {
      listState.animateScrollToItem(target - 1)
    }
  }

  Column(
    modifier = modifier
      .fillMaxSize()
      .background(palette.bg),
  ) {
    // Header
    Surface(
      color = palette.surface,
      border = BorderStroke(1.dp, palette.border),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        if (onBack != null) {
          IconButton(
            onClick = onBack,
            modifier = Modifier.size(48.dp).testTag("support_back_button"),
          ) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Retour", tint = palette.textPrimary)
          }
        } else {
          Spacer(Modifier.width(8.dp))
        }
        Box(
          modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(palette.primarySoft),
          contentAlignment = Alignment.Center,
        ) {
          Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = palette.primary, modifier = Modifier.size(20.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
              text = "Support IA",
              fontSize = 16.sp,
              fontWeight = FontWeight.ExtraBold,
              color = palette.textPrimary,
            )
            Surface(shape = RoundedCornerShape(99.dp), color = palette.primarySoft) {
              Text(
                text = "PR-TURBO IA",
                fontSize = 9.sp,
                fontWeight = FontWeight.ExtraBold,
                color = palette.primary,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
              )
            }
          }
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(Icons.Rounded.Shield, contentDescription = null, tint = palette.secondary, modifier = Modifier.size(12.dp))
            Text(
              text = "Isolé des codes, jetons et données privées",
              fontSize = 10.sp,
              color = palette.textSecondary,
            )
          }
        }
        IconButton(
          onClick = { supportViewModel.clearConversation() },
          enabled = !isBusy && messages.size > 1,
          modifier = Modifier.size(48.dp).testTag("support_clear_button"),
        ) {
          Icon(Icons.Rounded.DeleteSweep, contentDescription = "Effacer", tint = palette.textSecondary)
        }
      }
    }

    // One-tap AI Device Analyzer card
    Surface(
      shape = RoundedCornerShape(16.dp),
      color = palette.primarySoft,
      border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.65f)),
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 6.dp)
        .minimumInteractiveComponentSize()
        .clip(RoundedCornerShape(16.dp))
        .clickable(enabled = !isBusy) {
          supportViewModel.analyzeAndOptimizeForDevice(diagnosticContext, deviceTelemetry)
        }
        .testTag("support_analyze_device_button"),
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Box(
          modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(palette.primary.copy(alpha = 0.16f)),
          contentAlignment = Alignment.Center,
        ) {
          Icon(Icons.Rounded.Bolt, contentDescription = null, tint = palette.primary, modifier = Modifier.size(20.dp))
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            text = "Analyser mon téléphone & configurer l'app (IA)",
            fontSize = 12.sp,
            fontWeight = FontWeight.ExtraBold,
            color = palette.textPrimary,
          )
          Text(
            text = deviceTelemetry.toShortSummary(),
            fontSize = 10.sp,
            color = palette.textSecondary,
            maxLines = 2,
          )
        }
        Surface(shape = RoundedCornerShape(99.dp), color = palette.primary) {
          Text(
            text = if (isBusy) "…" else "Optimiser",
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = palette.onPrimary,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
          )
        }
      }
    }

    // Quick suggestion chips
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState())
        .padding(horizontal = 12.dp, vertical = 4.dp),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      QUICK_PROMPTS.forEachIndexed { idx, prompt ->
        Surface(
          shape = RoundedCornerShape(99.dp),
          color = palette.surface,
          border = BorderStroke(1.dp, palette.border),
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(99.dp))
            .clickable(enabled = !isBusy) {
              supportViewModel.sendQuestion(prompt, diagnosticContext)
            }
            .testTag("support_chip_$idx"),
        ) {
          Text(
            text = prompt,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = palette.textPrimary,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
          )
        }
      }
    }

    // Error banner
    if (uiState is SupportUiState.Error) {
      val errMsg = (uiState as SupportUiState.Error).message
      val isAppCheckErr = errMsg.contains("app check", ignoreCase = true) ||
        errMsg.contains("attestation", ignoreCase = true)
      Surface(
        shape = RoundedCornerShape(14.dp),
        color = palette.dangerSoft,
        border = BorderStroke(1.dp, palette.danger.copy(alpha = 0.6f)),
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 12.dp, vertical = 4.dp),
      ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = palette.danger, modifier = Modifier.size(18.dp))
            Text(
              text = errMsg,
              fontSize = 12.sp,
              color = palette.textPrimary,
              modifier = Modifier.weight(1f),
            )
            IconButton(
              onClick = supportViewModel::dismissError,
              modifier = Modifier.size(48.dp).testTag("support_dismiss_error_button"),
            ) {
              Icon(Icons.Rounded.Close, contentDescription = "Fermer l'erreur", tint = palette.danger)
            }
          }
          if (isAppCheckErr) {
            androidx.compose.material3.OutlinedButton(
              onClick = {
                val sha = com.example.licensing.AppCheckInitStatus.signingSha256
                val clipText = buildString {
                  appendLine("Package: ${context.packageName}")
                  if (sha.isNotBlank()) appendLine("SHA-256 APK: $sha")
                  appendLine("Error: $errMsg")
                }.trim()
                val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                cm?.setPrimaryClip(android.content.ClipData.newPlainText("PR-Turbo App Check Diagnostic", clipText))
                Toast.makeText(context, "Diagnostic & SHA-256 copiés", Toast.LENGTH_SHORT).show()
              },
              border = BorderStroke(1.dp, palette.danger.copy(alpha = 0.65f)),
              shape = RoundedCornerShape(10.dp),
              modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .minimumInteractiveComponentSize()
                .testTag("support_copy_appcheck_diag_button"),
            ) {
              Text(
                text = "Copier SHA-256 & diagnostic App Check",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = palette.danger,
              )
            }
          }
        }
      }
    }

    // Messages list
    LazyColumn(
      state = listState,
      modifier = Modifier.weight(1f).fillMaxWidth(),
      contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      items(messages, key = { it.id }) { msg ->
        SupportBubble(
          msg = msg,
          onApplyPlan = { plan ->
            DeviceConfigAdvisor.applyPlanToCoordinator(plan)
            supportViewModel.markPlanApplied(msg.id)
            Toast.makeText(
              context,
              "Configuration IA appliquée (${plan.speedPercent}% • ${plan.recommendedMaxSlots} nav. max)",
              Toast.LENGTH_SHORT,
            ).show()
          },
        )
      }
      when (val s = uiState) {
        is SupportUiState.Loading -> item(key = "loading_bubble") {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Start,
          ) {
            Surface(
              shape = RoundedCornerShape(16.dp),
              color = palette.surface,
              border = BorderStroke(1.dp, palette.border),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                CircularProgressIndicator(
                  color = palette.primary,
                  strokeWidth = 2.dp,
                  modifier = Modifier.size(14.dp),
                )
                Text("Analyse en cours…", fontSize = 12.sp, color = palette.textSecondary)
              }
            }
          }
        }
        is SupportUiState.Streaming -> item(key = "streaming_bubble") {
          SupportBubble(
            SupportMessage(
              id = "streaming",
              isUser = false,
              text = s.partialText,
              modelTag = s.modelTag,
            ),
          )
        }
        else -> Unit
      }
    }

    // Input bar
    Surface(
      color = palette.surface,
      border = BorderStroke(1.dp, palette.border),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedTextField(
          value = input,
          onValueChange = { if (it.length <= 600) input = it },
          placeholder = { Text("Pose une question sur PR-Turbo…", fontSize = 13.sp, color = palette.textMuted) },
          maxLines = 3,
          shape = RoundedCornerShape(16.dp),
          colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = palette.textPrimary,
            unfocusedTextColor = palette.textPrimary,
            focusedBorderColor = palette.primary,
            unfocusedBorderColor = palette.border,
            cursorColor = palette.primary,
            focusedContainerColor = palette.surfaceHigh,
            unfocusedContainerColor = palette.surfaceHigh,
          ),
          modifier = Modifier.weight(1f).testTag("support_question_input"),
        )
        Surface(
          shape = CircleShape,
          color = if (input.isNotBlank() && !isBusy) palette.primary else palette.surfaceHigh,
          modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(enabled = input.isNotBlank() && !isBusy) {
              val q = input
              input = ""
              supportViewModel.sendQuestion(q, diagnosticContext)
            }
            .testTag("support_send_button"),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.Send,
              contentDescription = "Envoyer",
              tint = if (input.isNotBlank() && !isBusy) palette.onPrimary else palette.textMuted,
              modifier = Modifier.size(20.dp),
            )
          }
        }
      }
    }
  }
}

@Composable
private fun SupportBubble(
  msg: SupportMessage,
  onApplyPlan: (AiDeviceConfigPlan) -> Unit = {},
) {
  val palette = LocalPrTurboTheme.current
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = if (msg.isUser) Arrangement.End else Arrangement.Start,
  ) {
    Surface(
      shape = RoundedCornerShape(
        topStart = 18.dp,
        topEnd = 18.dp,
        bottomStart = if (msg.isUser) 18.dp else 4.dp,
        bottomEnd = if (msg.isUser) 4.dp else 18.dp,
      ),
      color = if (msg.isUser) palette.primary else palette.surface,
      border = if (msg.isUser) null else BorderStroke(1.dp, palette.border),
      modifier = Modifier.widthIn(max = 315.dp),
    ) {
      Column(
        modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Text(
          text = msg.text,
          fontSize = 13.sp,
          lineHeight = 19.sp,
          color = if (msg.isUser) palette.onPrimary else palette.textPrimary,
        )
        val plan = msg.recommendedPlan
        if (!msg.isUser && plan != null) {
          Button(
            onClick = { onApplyPlan(plan) },
            enabled = !plan.applied,
            colors = ButtonDefaults.buttonColors(
              containerColor = if (plan.applied) palette.secondarySoft else palette.primary,
              contentColor = if (plan.applied) palette.secondary else palette.onPrimary,
              disabledContainerColor = palette.secondarySoft,
              disabledContentColor = palette.secondary,
            ),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .minimumInteractiveComponentSize()
              .testTag("support_apply_plan_button_${msg.id}"),
          ) {
            Icon(
              imageVector = if (plan.applied) Icons.Rounded.CheckCircle else Icons.Rounded.Bolt,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
              text = if (plan.applied) "Configuration appliquée ✓" else "Appliquer cette config sur PR-Turbo",
              fontSize = 12.sp,
              fontWeight = FontWeight.Bold,
              maxLines = 1,
            )
          }
        }
        if (!msg.isUser && msg.modelTag.isNotBlank()) {
          Text(
            text = msg.modelTag,
            fontSize = 9.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.textMuted,
          )
        }
      }
    }
  }
}
