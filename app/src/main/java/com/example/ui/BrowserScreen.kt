package com.example.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.widget.FrameLayout
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Splitscreen
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.automation.AutomationState
import com.example.automation.BrowserCommand
import com.example.automation.BrowserPane
import com.example.automation.PageAlertType
import com.example.automation.SoloWebViewHost
import com.example.automation.TaskSite
import com.example.ui.theme.PrAmber
import com.example.ui.theme.PrAmberSoft
import com.example.ui.theme.PrBorder
import com.example.ui.theme.PrCyan
import com.example.ui.theme.PrCyanSoft
import com.example.ui.theme.PrEmerald
import com.example.ui.theme.PrNavy
import com.example.ui.theme.PrSurface
import com.example.ui.theme.PrSurfaceMuted
import com.example.ui.theme.PrTextMuted
import com.example.ui.theme.PrTextPrimary
import com.example.ui.theme.PrTextSecondary
import kotlinx.coroutines.flow.SharedFlow

/**
 * Dual persistent embedded browser for 100% in-app PR Social + Instagram Web.
 * WebView instances live in [SoloWebViewHost] so they remain fully active across tab switches
 * and seamlessly migrate to [KeepAliveForegroundService]'s offscreen Presentation when backgrounded.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun BrowserScreen(
  state: AutomationState,
  commands: SharedFlow<BrowserCommand>,
  onSwitchSite: (TaskSite) -> Unit,
  onSelectPane: (BrowserPane) -> Unit,
  onBack: () -> Unit,
  onForward: () -> Unit,
  onReload: () -> Unit,
  onOpenTasksHome: () -> Unit,
  onClearCookies: () -> Unit,
  onResumeAfterAlert: () -> Unit,
  onEnterPipMode: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val hostUiState by SoloWebViewHost.uiState.collectAsStateWithLifecycle()

  val taskContainer = remember(context) {
    FrameLayout(context).apply {
      setBackgroundColor(android.graphics.Color.parseColor("#0B1120"))
    }
  }
  val igContainer = remember(context) {
    FrameLayout(context).apply {
      setBackgroundColor(android.graphics.Color.parseColor("#0B1120"))
    }
  }

  LaunchedEffect(context, taskContainer, igContainer, state.isAppInForeground) {
    if (state.isAppInForeground) {
      SoloWebViewHost.attachForeground(
        activityContext = context,
        taskContainer = taskContainer,
        igContainer = igContainer,
        windowProvider = { context.findHostActivity()?.window },
      )
    }
  }

  DisposableEffect(taskContainer, igContainer) {
    onDispose {
      SoloWebViewHost.detachForeground(taskContainer, igContainer)
    }
  }

  val activeUrlLabel =
    if (state.browserPane == BrowserPane.INSTAGRAM) state.igCurrentUrl
    else state.currentUrl

  val activeLoading =
    if (state.browserPane == BrowserPane.INSTAGRAM) state.isIgPageLoading
    else state.isPageLoading

  val activeProgress =
    if (state.browserPane == BrowserPane.INSTAGRAM) state.igPageProgress
    else state.pageProgress

  Column(modifier = modifier.fillMaxSize().background(PrSurface)) {
    // Hide chrome cleanly in Picture-in-Picture floating mode so the live view stays super crisp
    if (!state.isInPipMode) {
      Surface(color = PrNavy, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
          // Row 1: PR Social | Instagram | Double (Split) | PiP
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            PaneChip(
              label = "PR Social",
              selected = state.browserPane == BrowserPane.TASKS,
              activeColor = PrCyan,
              onClick = {
                onSelectPane(BrowserPane.TASKS)
                onSwitchSite(TaskSite.PR_SOCIAL)
              },
              tag = "switch_site_pr_social",
              modifier = Modifier.weight(1.25f),
            )
            PaneChip(
              label = "Instagram",
              selected = state.browserPane == BrowserPane.INSTAGRAM,
              activeColor = Color(0xFFE1306C),
              onClick = { onSelectPane(BrowserPane.INSTAGRAM) },
              tag = "switch_pane_instagram",
              modifier = Modifier.weight(1f),
            )
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = if (state.browserPane == BrowserPane.SPLIT) PrEmerald else Color(0xFF1E293B),
              modifier = Modifier
                .height(38.dp)
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(10.dp))
                .clickable {
                  onSelectPane(if (state.browserPane == BrowserPane.SPLIT) BrowserPane.TASKS else BrowserPane.SPLIT)
                }
                .testTag("toggle_split_view_button"),
            ) {
              Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                Icon(Icons.Rounded.Splitscreen, contentDescription = "Vue double", tint = Color.White, modifier = Modifier.size(18.dp))
              }
            }
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = Color(0xFF334155),
              modifier = Modifier
                .height(38.dp)
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(10.dp))
                .clickable { onEnterPipMode() }
                .testTag("enter_pip_mode_button"),
            ) {
              Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                Icon(Icons.Rounded.PictureInPictureAlt, contentDescription = "Mode flottant", tint = Color.White, modifier = Modifier.size(18.dp))
              }
            }
          }

          Spacer(Modifier.height(4.dp))

          // Row 2: Compact navigation controls
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
          ) {
            IconButton(onClick = onBack, modifier = Modifier.size(44.dp).minimumInteractiveComponentSize().testTag("browser_back_button")) {
              Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Précédent", tint = Color.White, modifier = Modifier.size(19.dp))
            }
            IconButton(onClick = onForward, modifier = Modifier.size(44.dp).minimumInteractiveComponentSize().testTag("browser_forward_button")) {
              Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "Suivant", tint = Color.White, modifier = Modifier.size(19.dp))
            }
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = Color(0xFF1E293B),
              modifier = Modifier.weight(1f).height(34.dp),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
              ) {
                Icon(Icons.Rounded.Lock, contentDescription = null, tint = PrEmerald, modifier = Modifier.size(12.dp))
                Text(
                  text = activeUrlLabel.removePrefix("https://").removePrefix("http://"),
                  color = Color(0xFFE2E8F0),
                  fontSize = 11.sp,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
            IconButton(onClick = onReload, modifier = Modifier.size(44.dp).minimumInteractiveComponentSize().testTag("browser_reload_button")) {
              Icon(Icons.Rounded.Refresh, contentDescription = "Actualiser", tint = Color.White, modifier = Modifier.size(19.dp))
            }
            IconButton(onClick = onOpenTasksHome, modifier = Modifier.size(44.dp).minimumInteractiveComponentSize().testTag("browser_tasks_home_button")) {
              Icon(Icons.Rounded.Home, contentDescription = "Accueil onglet", tint = PrCyan, modifier = Modifier.size(19.dp))
            }
            IconButton(onClick = onClearCookies, modifier = Modifier.size(44.dp).minimumInteractiveComponentSize().testTag("browser_clear_cookies_button")) {
              Icon(Icons.Rounded.DeleteSweep, contentDescription = "Effacer cookies", tint = PrTextMuted, modifier = Modifier.size(19.dp))
            }
          }
        }
      }

      if (activeLoading && activeProgress in 1..99) {
        LinearProgressIndicator(
          progress = { activeProgress / 100f },
          color = if (state.browserPane == BrowserPane.INSTAGRAM) Color(0xFFE1306C) else PrCyan,
          trackColor = PrCyanSoft,
          modifier = Modifier.fillMaxWidth().height(3.dp),
        )
      }

      AnimatedVisibility(visible = state.activeAlert != PageAlertType.NONE) {
        Surface(
          color = PrAmberSoft,
          border = BorderStroke(1.dp, PrAmber),
          modifier = Modifier.fillMaxWidth().padding(8.dp).testTag("browser_alert_banner"),
          shape = RoundedCornerShape(14.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(Icons.Rounded.Warning, contentDescription = null, tint = PrAmber, modifier = Modifier.size(22.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(text = state.activeAlert.label, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = PrTextPrimary)
              Text(
                text = state.alertDetail ?: "Effectue l'action dans la page puis appuie sur OK.",
                fontSize = 11.sp,
                color = PrTextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
            }
            Button(
              onClick = onResumeAfterAlert,
              colors = ButtonDefaults.buttonColors(containerColor = PrAmber, contentColor = Color.White),
              shape = RoundedCornerShape(10.dp),
              modifier = Modifier.minimumInteractiveComponentSize().testTag("browser_resume_alert_button"),
            ) {
              Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("OK", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
          }
        }
      }
    }

    // Compact live status strip
    Surface(
      color = if (state.isInPipMode) PrNavy else PrSurfaceMuted,
      border = BorderStroke(0.5.dp, PrBorder),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(
          horizontal = if (state.isInPipMode) 6.dp else 10.dp,
          vertical = if (state.isInPipMode) 3.dp else 5.dp,
        ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        val stripText = if (
          state.hudTelemetry.startsWith(state.phase.label, ignoreCase = true) ||
          state.hudTelemetry.isBlank()
        ) {
          state.hudTelemetry.ifBlank { state.phase.label }
        } else {
          "${state.phase.label} • ${state.hudTelemetry}"
        }
        Text(
          text = stripText,
          fontSize = 10.sp,
          fontWeight = FontWeight.SemiBold,
          color = if (state.isInPipMode) Color.White else PrTextPrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        Text(
          text = if (state.cooldownRemainingSec > 0) {
            "Pause ${state.formattedCooldown}"
          } else {
            val cycleTag = if (state.cycleBreakEnabled) " • ${state.tasksInCurrentCycle}/${state.cycleMaxTasks}" else ""
            "${state.followsDone} ab. • ${state.likesDone} lk$cycleTag • ${state.speedPercent}%"
          },
          fontSize = 10.sp,
          fontWeight = FontWeight.Bold,
          color = if (state.cooldownRemainingSec > 0) PrAmber else PrEmerald,
        )
      }
    }

    // Both containers remain full-size & View.VISIBLE (layered via zIndex + opaque backdrop)
    // so Chromium ALWAYS computes real mobile viewport geometry for both PR Social and Instagram.
    if (state.browserPane == BrowserPane.SPLIT && !state.isInPipMode) {
      Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
          if (hostUiState.taskRendererFailed) {
            RendererRecoveryCard(title = "PR Social interrompu", onRetry = { SoloWebViewHost.retryTaskWebView() })
          } else {
            AndroidView(
              factory = { taskContainer },
              modifier = Modifier.fillMaxSize().testTag("prturbo_task_webview"),
            )
          }
        }
        HorizontalDivider(thickness = 3.dp, color = PrNavy)
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
          if (hostUiState.igRendererFailed) {
            RendererRecoveryCard(title = "Instagram interrompu", onRetry = { SoloWebViewHost.retryIgWebView() })
          } else {
            AndroidView(
              factory = { igContainer },
              modifier = Modifier.fillMaxSize().testTag("prturbo_instagram_webview"),
            )
          }
        }
      }
    } else {
      val showIg = state.browserPane == BrowserPane.INSTAGRAM
      BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
        // In Picture-in-Picture (floating mode), Android shrinks the window to ~175dp wide at normal DPI.
        // Scale a virtual 420.dp mobile viewport cleanly inside the PiP window so PR Social & IG render full screens.
        val targetPipVirtualWidth = 420.dp
        val pipScale = if (state.isInPipMode && maxWidth < targetPipVirtualWidth && maxWidth > 0.dp) {
          (maxWidth / targetPipVirtualWidth).coerceIn(0.28f, 1f)
        } else {
          1f
        }
        val viewportModifier = if (pipScale < 0.99f) {
          val virtualW = maxWidth / pipScale
          val virtualH = maxHeight / pipScale
          Modifier
            .requiredSize(width = virtualW, height = virtualH)
            .graphicsLayer {
              scaleX = pipScale
              scaleY = pipScale
              transformOrigin = TransformOrigin.Center
            }
        } else {
          Modifier.fillMaxSize()
        }

        Box(
          modifier = Modifier.fillMaxSize().clipToBounds(),
          contentAlignment = Alignment.Center,
        ) {
          Box(modifier = viewportModifier) {
            Box(modifier = Modifier.fillMaxSize().zIndex(if (!showIg) 2f else 0f)) {
              if (hostUiState.taskRendererFailed) {
                RendererRecoveryCard(title = "PR Social interrompu", onRetry = { SoloWebViewHost.retryTaskWebView() })
              } else {
                AndroidView(
                  factory = { taskContainer },
                  modifier = Modifier.fillMaxSize().testTag("prturbo_task_webview"),
                )
              }
            }
            // Opaque backdrop hides inactive WebView and blocks touches without setting View.GONE or 0x0 size
            Box(
              modifier = Modifier
                .fillMaxSize()
                .zIndex(1f)
                .background(Color(0xFF0B1120)),
            )
            Box(modifier = Modifier.fillMaxSize().zIndex(if (showIg) 2f else 0f)) {
              if (hostUiState.igRendererFailed) {
                RendererRecoveryCard(title = "Instagram interrompu", onRetry = { SoloWebViewHost.retryIgWebView() })
              } else {
                AndroidView(
                  factory = { igContainer },
                  modifier = Modifier.fillMaxSize().testTag("prturbo_instagram_webview"),
                )
              }
            }

            val showLoadingOverlay =
              (if (showIg) state.isIgPageLoading && state.igPageProgress < 40 else state.isPageLoading && state.pageProgress < 40) &&
                !(if (showIg) hostUiState.igRendererFailed else hostUiState.taskRendererFailed)
            if (showLoadingOverlay) {
              Box(
                modifier = Modifier
                  .fillMaxSize()
                  .zIndex(3f)
                  .background(Color(0xFF0B1120).copy(alpha = 0.88f)),
                contentAlignment = Alignment.Center,
              ) {
                Column(
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                  CircularProgressIndicator(
                    color = if (showIg) Color(0xFFE1306C) else PrCyan,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(34.dp),
                  )
                  Text(
                    text = if (showIg) "Chargement Instagram…" else "Chargement PR Social…",
                    color = Color(0xFFE2E8F0),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                  )
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun RendererRecoveryCard(
  title: String,
  onRetry: () -> Unit,
) {
  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(Color(0xFF0B1120))
      .padding(24.dp),
    contentAlignment = Alignment.Center,
  ) {
    Surface(
      shape = RoundedCornerShape(18.dp),
      color = Color(0xFF111B2E),
      border = BorderStroke(1.dp, Color(0xFF223250)),
    ) {
      Column(
        modifier = Modifier.padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Icon(Icons.Rounded.Warning, contentDescription = null, tint = PrAmber, modifier = Modifier.size(28.dp))
        Text(text = title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Text(
          text = "Le moteur WebView a été libéré par Android (mémoire faible). Appuie ci-dessous pour relancer proprement.",
          color = Color(0xFFCBD5E1),
          fontSize = 12.sp,
        )
        Button(
          onClick = onRetry,
          colors = ButtonDefaults.buttonColors(containerColor = PrCyan, contentColor = Color.White),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.height(48.dp).minimumInteractiveComponentSize().testTag("webview_retry_button"),
        ) {
          Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text("Recharger le navigateur", fontWeight = FontWeight.Bold)
        }
      }
    }
  }
}

@Composable
private fun PaneChip(
  label: String,
  selected: Boolean,
  activeColor: Color,
  onClick: () -> Unit,
  tag: String,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(10.dp),
    color = if (selected) activeColor else Color(0xFF1E293B),
    modifier = modifier
      .height(38.dp)
      .minimumInteractiveComponentSize()
      .clip(RoundedCornerShape(10.dp))
      .clickable { onClick() }
      .testTag(tag),
  ) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
      Text(
        text = label,
        color = Color.White,
        fontSize = 11.sp,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

private fun Context.findHostActivity(): Activity? {
  var cur: Context? = this
  while (cur is ContextWrapper) {
    if (cur is Activity) return cur
    cur = cur.baseContext
  }
  return null
}
