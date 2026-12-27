package com.example.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.net.http.SslError
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.ByteArrayInputStream
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import com.example.automation.AutomationCoordinator
import com.example.automation.AutomationState
import com.example.automation.BrowserCommand
import com.example.automation.BrowserPane
import com.example.automation.BrowserTaskEngine
import com.example.automation.DataSaverInterceptor
import com.example.automation.IgActionType
import com.example.automation.InstagramVisualDetector
import com.example.automation.InstagramWebEngine
import com.example.automation.LogCategory
import com.example.automation.LogLevel
import com.example.automation.PageAlertType
import com.example.automation.PrTurboWebBridge
import com.example.automation.TaskSite
import com.example.automation.VisualAnalysisResult
import com.example.automation.VisualButtonState
import com.example.automation.VisualRect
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow

/**
 * Dual persistent embedded browser for 100% in-app PR Social / TurboAbonnés + Instagram Web!
 * Supports:
 * - Single tab focus (PR Social / TurboAbonnés OR Instagram)
 * - Live Split View (watch BOTH Task page and Instagram Web side-by-side / stacked)
 * - Compact PiP floating mode for multitasking while monitoring live progress
 */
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
  var taskWebViewRef by remember { mutableStateOf<WebView?>(null) }
  var igWebViewRef by remember { mutableStateOf<WebView?>(null) }
  var taskRecoveryKey by remember { mutableIntStateOf(0) }
  var igRecoveryKey by remember { mutableIntStateOf(0) }
  var taskCrashAttempts by remember { mutableIntStateOf(0) }
  var igCrashAttempts by remember { mutableIntStateOf(0) }
  var pendingTaskRebuild by remember { mutableStateOf(false) }
  var pendingIgRebuild by remember { mutableStateOf(false) }
  var taskRendererFailed by remember { mutableStateOf(false) }
  var igRendererFailed by remember { mutableStateOf(false) }
  var igWebViewMounted by remember {
    mutableStateOf(state.browserPane == BrowserPane.INSTAGRAM || state.browserPane == BrowserPane.SPLIT)
  }
  var lastTaskUrl by remember { mutableStateOf(state.currentUrl.ifBlank { state.activeSite.tasksUrl }) }
  var lastIgUrl by remember { mutableStateOf(state.igCurrentUrl.ifBlank { InstagramWebEngine.INSTAGRAM_HOME_URL }) }

  LaunchedEffect(state.browserPane) {
    if (state.browserPane == BrowserPane.INSTAGRAM || state.browserPane == BrowserPane.SPLIT) {
      igWebViewMounted = true
    }
  }

  LaunchedEffect(pendingTaskRebuild, state.isAppInForeground) {
    if (pendingTaskRebuild && state.isAppInForeground) {
      val backoffMs = (1_500L * (taskCrashAttempts.coerceAtLeast(1))).coerceAtMost(5_000L)
      delay(backoffMs)
      pendingTaskRebuild = false
      taskRendererFailed = false
      taskRecoveryKey++
    }
  }

  LaunchedEffect(pendingIgRebuild, state.isAppInForeground) {
    if (pendingIgRebuild && state.isAppInForeground) {
      val backoffMs = (1_500L * (igCrashAttempts.coerceAtLeast(1))).coerceAtMost(5_000L)
      delay(backoffMs)
      pendingIgRebuild = false
      igRendererFailed = false
      igRecoveryKey++
    }
  }

  LaunchedEffect(state.isAppInForeground, state.browserPane, taskWebViewRef, igWebViewRef) {
    if (state.isAppInForeground) {
      val showIgNow = state.browserPane == BrowserPane.INSTAGRAM
      val isSplitNow = state.browserPane == BrowserPane.SPLIT
      runCatching { taskWebViewRef?.onResume() }
      runCatching { igWebViewRef?.onResume() }
      runCatching { taskWebViewRef?.resumeTimers() }
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        runCatching {
          taskWebViewRef?.setRendererPriorityPolicy(
            if (!showIgNow || isSplitNow) WebView.RENDERER_PRIORITY_IMPORTANT else WebView.RENDERER_PRIORITY_BOUND,
            true,
          )
        }
        runCatching {
          igWebViewRef?.setRendererPriorityPolicy(
            if (showIgNow || isSplitNow) WebView.RENDERER_PRIORITY_IMPORTANT else WebView.RENDERER_PRIORITY_BOUND,
            true,
          )
        }
      }
    }
  }

  LaunchedEffect(commands, taskWebViewRef, igWebViewRef) {
    commands.collect { cmd ->
      val taskWv = taskWebViewRef
      val igWv = igWebViewRef
      when (cmd) {
        is BrowserCommand.LoadUrl -> {
          lastTaskUrl = cmd.url
          taskWv?.loadUrl(cmd.url)
        }
        is BrowserCommand.LoadInstagramUrl -> {
          lastIgUrl = cmd.url
          if (!igWebViewMounted) {
            igWebViewMounted = true
          } else {
            igWv?.loadUrl(cmd.url)
          }
        }
        BrowserCommand.Reload -> taskWv?.reload()
        BrowserCommand.ReloadInstagram -> igWv?.reload()
        BrowserCommand.GoBack -> if (taskWv?.canGoBack() == true) taskWv.goBack()
        BrowserCommand.GoBackInstagram -> if (igWv?.canGoBack() == true) igWv.goBack()
        BrowserCommand.GoForward -> if (taskWv?.canGoForward() == true) taskWv.goForward()
        BrowserCommand.GoForwardInstagram -> if (igWv?.canGoForward() == true) igWv.goForward()
        BrowserCommand.FlushCookies -> runCatching { CookieManager.getInstance().flush() }
        BrowserCommand.ClearCookiesAndReload -> {
          runCatching {
            val cm = CookieManager.getInstance()
            cm.removeAllCookies { cm.flush() }
            taskWv?.clearCache(true)
            taskWv?.clearHistory()
            igWv?.clearCache(true)
            igWv?.clearHistory()
            taskWv?.loadUrl(state.activeSite.tasksUrl)
            igWv?.loadUrl(InstagramWebEngine.INSTAGRAM_HOME_URL)
          }
        }
        is BrowserCommand.InjectDomScan -> {
          val script = BrowserTaskEngine.buildDomActionScript(
            site = cmd.site,
            phaseName = cmd.phaseName,
            allowOpenTask = cmd.allowOpenTask,
            allowClickVerify = cmd.allowClickVerify,
            allowClickNext = cmd.allowClickNext,
            skipComments = cmd.skipComments,
            skippedHandlesJson = cmd.skippedHandlesJson,
            stepCooldownMs = cmd.stepCooldownMs,
            allowCancelTask = cmd.allowCancelTask,
            allowClickReverify = cmd.allowClickReverify,
            waitingForVerifyOutcome = cmd.waitingForVerifyOutcome,
            followOnly = cmd.followOnly,
            directTurboVerify = cmd.directTurboVerify,
          )
          taskWv?.evaluateJavascript(script, null)
        }
        is BrowserCommand.InjectRawPrJs -> {
          taskWv?.evaluateJavascript(cmd.script, null)
        }
        is BrowserCommand.InjectInstagramScan -> {
          val script = InstagramWebEngine.buildInstagramActionScript(
            actionType = cmd.actionType,
            stepCooldownMs = cmd.stepCooldownMs,
            verifyOnly = cmd.verifyOnly,
          )
          igWv?.evaluateJavascript(script, null)
        }
      }
    }
  }

  DisposableEffect(igWebViewRef) {
    val mainHandler = Handler(Looper.getMainLooper())
    AutomationCoordinator.instagramPixelProbe = { cssRect, actionType, callback ->
      mainHandler.post {
        val wv = igWebViewRef
        if (wv == null || !wv.isShown || wv.width <= 0 || wv.height <= 0) {
          callback(VisualAnalysisResult(VisualButtonState.UNKNOWN, summary = "IG non visible"))
          return@post
        }
        probeWebViewRegionColor(wv, cssRect, actionType, mainHandler, callback)
      }
    }
    onDispose {
      AutomationCoordinator.instagramPixelProbe = null
    }
  }

  DisposableEffect(Unit) {
    onDispose {
      AutomationCoordinator.instagramPixelProbe = null
      runCatching { CookieManager.getInstance().flush() }
      runCatching { taskWebViewRef?.apply { stopLoading(); destroy() } }
      runCatching { igWebViewRef?.apply { stopLoading(); destroy() } }
      taskWebViewRef = null
      igWebViewRef = null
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
          // Row 1: PR Social | Instagram | Double (Split) | PiP (TurboAbonnés disabled)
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

    // Compact live status strip (visible even in PiP mode for effortless monitoring!)
    Surface(
      color = if (state.isInPipMode) PrNavy else PrSurfaceMuted,
      border = BorderStroke(0.5.dp, PrBorder),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = if (state.isInPipMode) 6.dp else 5.dp),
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

    // Persistent Dual WebView Area (Instagram lazy-mounts to prevent simultaneous renderer OOM/code -1!)
    if (state.browserPane == BrowserPane.SPLIT && !state.isInPipMode) {
      Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
          if (taskRendererFailed) {
            RendererRecoveryCard(
              title = "PR Social interrompu",
              onRetry = {
                taskCrashAttempts = 0
                taskRendererFailed = false
                taskRecoveryKey++
              },
            )
          } else {
            TaskWebViewHost(
              recoveryKey = taskRecoveryKey,
              isVisible = true,
              dataSaverEnabled = state.dataSaverEnabled,
              lastUrl = lastTaskUrl,
              onUrlUpdated = { lastTaskUrl = it },
              onWebViewReady = {
                taskWebViewRef = it
                taskCrashAttempts = 0
                taskRendererFailed = false
              },
              onRendererCrash = { shouldRebuild ->
                taskWebViewRef = null
                taskCrashAttempts++
                if (shouldRebuild && taskCrashAttempts <= 3) {
                  pendingTaskRebuild = true
                } else {
                  taskRendererFailed = true
                }
              },
            )
          }
        }
        HorizontalDivider(thickness = 3.dp, color = PrNavy)
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
          if (igRendererFailed) {
            RendererRecoveryCard(
              title = "Instagram interrompu",
              onRetry = {
                igCrashAttempts = 0
                igRendererFailed = false
                igRecoveryKey++
              },
            )
          } else {
            InstagramWebViewHost(
              recoveryKey = igRecoveryKey,
              isVisible = true,
              dataSaverEnabled = state.dataSaverEnabled,
              lastUrl = lastIgUrl,
              onUrlUpdated = { lastIgUrl = it },
              onWebViewReady = {
                igWebViewRef = it
                igCrashAttempts = 0
                igRendererFailed = false
              },
              onRendererCrash = { shouldRebuild ->
                igWebViewRef = null
                igCrashAttempts++
                if (shouldRebuild && igCrashAttempts <= 3) {
                  pendingIgRebuild = true
                } else {
                  igRendererFailed = true
                }
              },
            )
          }
        }
      }
    } else {
      val showIg = state.browserPane == BrowserPane.INSTAGRAM
      Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
        Box(
          modifier = Modifier
            .fillMaxSize()
            .zIndex(if (!showIg) 1f else 0f)
            .alpha(if (!showIg) 1f else 0f),
        ) {
          if (taskRendererFailed) {
            RendererRecoveryCard(
              title = "PR Social interrompu",
              onRetry = {
                taskCrashAttempts = 0
                taskRendererFailed = false
                taskRecoveryKey++
              },
            )
          } else {
            TaskWebViewHost(
              recoveryKey = taskRecoveryKey,
              isVisible = !showIg,
              dataSaverEnabled = state.dataSaverEnabled,
              lastUrl = lastTaskUrl,
              onUrlUpdated = { lastTaskUrl = it },
              onWebViewReady = {
                taskWebViewRef = it
                taskCrashAttempts = 0
                taskRendererFailed = false
              },
              onRendererCrash = { shouldRebuild ->
                taskWebViewRef = null
                taskCrashAttempts++
                if (shouldRebuild && taskCrashAttempts <= 3) {
                  pendingTaskRebuild = true
                } else {
                  taskRendererFailed = true
                }
              },
            )
          }
        }
        if (igWebViewMounted) {
          Box(
            modifier = Modifier
              .fillMaxSize()
              .zIndex(if (showIg) 1f else 0f)
              .alpha(if (showIg) 1f else 0f),
          ) {
            if (igRendererFailed) {
              RendererRecoveryCard(
                title = "Instagram interrompu",
                onRetry = {
                  igCrashAttempts = 0
                  igRendererFailed = false
                  igRecoveryKey++
                },
              )
            } else {
              InstagramWebViewHost(
                recoveryKey = igRecoveryKey,
                isVisible = showIg,
                dataSaverEnabled = state.dataSaverEnabled,
                lastUrl = lastIgUrl,
                onUrlUpdated = { lastIgUrl = it },
                onWebViewReady = {
                  igWebViewRef = it
                  igCrashAttempts = 0
                  igRendererFailed = false
                },
                onRendererCrash = { shouldRebuild ->
                  igWebViewRef = null
                  igCrashAttempts++
                  if (shouldRebuild && igCrashAttempts <= 3) {
                    pendingIgRebuild = true
                  } else {
                    igRendererFailed = true
                  }
                },
              )
            }
          }
        }
        val showLoadingOverlay =
          (if (showIg) state.isIgPageLoading && state.igPageProgress < 40 else state.isPageLoading && state.pageProgress < 40) &&
            !(if (showIg) igRendererFailed else taskRendererFailed)
        if (showLoadingOverlay) {
          Box(
            modifier = Modifier
              .fillMaxSize()
              .zIndex(2f)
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

@Composable
private fun TaskWebViewHost(
  recoveryKey: Int,
  isVisible: Boolean,
  dataSaverEnabled: Boolean,
  lastUrl: String,
  onUrlUpdated: (String) -> Unit,
  onWebViewReady: (WebView) -> Unit,
  onRendererCrash: (Boolean) -> Unit,
) {
  key(recoveryKey) {
    AndroidView(
      factory = { ctx ->
        createBaseWebView(ctx).apply {
          addJavascriptInterface(
            PrTurboWebBridge(
              onDomEventCallback = { json -> AutomationCoordinator.onDomEventJson(json) },
              onInstagramUrlCallback = { url, label -> AutomationCoordinator.onInstantInstagramUrlFromJs(url, label) },
              onInstagramDomEventCallback = {},
              onJsErrorCallback = { msg, url -> AutomationCoordinator.onJsError(msg, url) },
            ),
            "PrTurboBridge",
          )
          val popupHookJs = BrowserTaskEngine.buildInstantPopupHookScript()
          val mainHandler = Handler(Looper.getMainLooper())
          webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
              val reqUrl = request?.url?.toString()
              if (DataSaverInterceptor.shouldBlockTaskSiteRequest(reqUrl, AutomationCoordinator.state.value.dataSaverEnabled)) {
                AutomationCoordinator.recordDataRequestBlocked()
                return emptyWebResourceResponse()
              }
              return super.shouldInterceptRequest(view, request)
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
              if (!url.isNullOrBlank()) {
                onUrlUpdated(url)
                AutomationCoordinator.onBrowserPageStarted(url)
              }
              view?.evaluateJavascript(popupHookJs, null)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
              val safeUrl = url.orEmpty()
              if (safeUrl.isNotBlank()) onUrlUpdated(safeUrl)
              view?.evaluateJavascript(popupHookJs, null)
              runCatching { CookieManager.getInstance().flush() }
              AutomationCoordinator.onBrowserPageFinished(safeUrl, view?.title.orEmpty())
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
              val target = request?.url?.toString() ?: return false
              return AutomationCoordinator.onExternalUrlIntercepted(target)
            }

            @Deprecated("Deprecated in Java")
            override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
              if (url.isNullOrBlank()) return false
              return AutomationCoordinator.onExternalUrlIntercepted(url)
            }

            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
              if (request?.isForMainFrame == true) {
                val desc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) error?.description?.toString().orEmpty() else "Erreur chargement"
                AutomationCoordinator.onBrowserError(desc, request.url?.toString().orEmpty())
              }
            }

            override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: SslError?) {
              handler?.cancel()
              AutomationCoordinator.onBrowserSslError(error?.url.orEmpty())
            }

            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
              val didCrash = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) detail?.didCrash() == true else true
              val priority = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) detail?.rendererPriorityAtExit() ?: 0 else 0
              val shouldRebuild = AutomationCoordinator.onWebViewRendererCrashed(didCrash, priority)
              runCatching {
                (view?.parent as? ViewGroup)?.removeView(view)
                view?.destroy()
              }
              onRendererCrash(shouldRebuild)
              return true
            }
          }
          webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
              AutomationCoordinator.onBrowserProgressChanged(newProgress)
            }

            override fun onCreateWindow(
              view: WebView?,
              isDialog: Boolean,
              isUserGesture: Boolean,
              resultMsg: Message?,
            ): Boolean {
              val tempWebView = WebView(ctx)
              var destroyed = false
              val destroyTemp = {
                if (!destroyed) {
                  destroyed = true
                  runCatching { tempWebView.destroy() }
                }
              }
              mainHandler.postDelayed(destroyTemp, 3_000L)
              tempWebView.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(v: WebView?, req: WebResourceRequest?): Boolean {
                  val u = req?.url?.toString()
                  if (!u.isNullOrBlank()) {
                    val handled = AutomationCoordinator.onExternalUrlIntercepted(u)
                    if (!handled) view?.loadUrl(u)
                  }
                  destroyTemp()
                  return true
                }

                override fun onPageStarted(v: WebView?, url: String?, favicon: Bitmap?) {
                  if (!url.isNullOrBlank() && url != "about:blank") {
                    val handled = AutomationCoordinator.onExternalUrlIntercepted(url)
                    if (!handled) view?.loadUrl(url)
                    destroyTemp()
                  }
                }

                override fun onRenderProcessGone(v: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                  destroyTemp()
                  return true
                }
              }
              (resultMsg?.obj as? WebView.WebViewTransport)?.webView = tempWebView
              resultMsg?.sendToTarget()
              return true
            }

            override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
              if (consoleMessage != null && consoleMessage.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                AutomationCoordinator.log(
                  LogLevel.WARNING,
                  "Console Web: ${consoleMessage.message().take(160)}",
                  details = "${consoleMessage.sourceId()}:${consoleMessage.lineNumber()}",
                  category = LogCategory.WEB,
                )
              }
              return true
            }
          }
          loadUrl(lastUrl.ifBlank { TaskSite.PR_SOCIAL.tasksUrl })
          onWebViewReady(this)
        }
      },
      update = { wv ->
        wv.visibility = if (isVisible) View.VISIBLE else View.GONE
      },
      modifier = Modifier.fillMaxSize().testTag("prturbo_task_webview"),
    )
  }
}

@Composable
private fun InstagramWebViewHost(
  recoveryKey: Int,
  isVisible: Boolean,
  dataSaverEnabled: Boolean,
  lastUrl: String,
  onUrlUpdated: (String) -> Unit,
  onWebViewReady: (WebView) -> Unit,
  onRendererCrash: (Boolean) -> Unit,
) {
  key(recoveryKey) {
    AndroidView(
      factory = { ctx ->
        createBaseWebView(ctx).apply {
          // Keep loadsImagesAutomatically=true and blockNetworkImage=false so reCAPTCHA/hCaptcha/Meta
          // challenge images render normally! DataSaverInterceptor.shouldInterceptRequest blocks
          // Instagram profile/post photos, videos, audio, fonts, and trackers selectively.
          settings.loadsImagesAutomatically = true
          settings.blockNetworkImage = false
          addJavascriptInterface(
            PrTurboWebBridge(
              onDomEventCallback = {},
              onInstagramUrlCallback = { url, _ -> loadUrl(url) },
              onInstagramDomEventCallback = { json -> AutomationCoordinator.onInstagramDomEventJson(json) },
              onJsErrorCallback = { msg, url -> AutomationCoordinator.onJsError(msg, url) },
            ),
            "PrTurboBridge",
          )
          webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
              val reqUrl = request?.url?.toString()
              val igState = AutomationCoordinator.state.value
              if (DataSaverInterceptor.shouldBlockInstagramRequest(reqUrl, igState.dataSaverEnabled, igState.igCurrentUrl)) {
                AutomationCoordinator.recordDataRequestBlocked()
                return emptyWebResourceResponse()
              }
              return super.shouldInterceptRequest(view, request)
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
              if (!url.isNullOrBlank()) {
                onUrlUpdated(url)
                AutomationCoordinator.onIgPageStarted(url)
              }
              view?.evaluateJavascript(
                DataSaverInterceptor.buildInstagramMediaKillerScript(AutomationCoordinator.state.value.dataSaverEnabled),
                null,
              )
            }

            override fun onPageFinished(view: WebView?, url: String?) {
              val safeUrl = url.orEmpty()
              if (safeUrl.isNotBlank()) onUrlUpdated(safeUrl)
              view?.evaluateJavascript(
                DataSaverInterceptor.buildInstagramMediaKillerScript(AutomationCoordinator.state.value.dataSaverEnabled),
                null,
              )
              runCatching { CookieManager.getInstance().flush() }
              AutomationCoordinator.onIgPageFinished(safeUrl, view?.title.orEmpty())
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
              val target = request?.url?.toString() ?: return false
              val lower = target.lowercase()
              // Block Instagram from kicking the user out to Play Store or IG Lite app!
              if (lower.startsWith("intent://") || lower.startsWith("instagram://") || lower.startsWith("market://")) {
                val extracted = BrowserTaskEngine.extractInstagramUrlFromIntentUri(target)
                if (extracted != null) view?.loadUrl(extracted)
                return true
              }
              return false
            }

            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
              if (request?.isForMainFrame == true) {
                val desc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) error?.description?.toString().orEmpty() else "Erreur réseau IG"
                AutomationCoordinator.onIgPageError(desc, request.url?.toString().orEmpty())
              }
            }

            override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: SslError?) {
              handler?.cancel()
              AutomationCoordinator.onBrowserSslError(error?.url.orEmpty())
            }

            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
              val didCrash = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) detail?.didCrash() == true else true
              val priority = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) detail?.rendererPriorityAtExit() ?: 0 else 0
              val shouldRebuild = AutomationCoordinator.onWebViewRendererCrashed(didCrash, priority)
              runCatching {
                (view?.parent as? ViewGroup)?.removeView(view)
                view?.destroy()
              }
              onRendererCrash(shouldRebuild)
              return true
            }
          }
          webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
              AutomationCoordinator.onIgProgressChanged(newProgress)
            }
          }
          loadUrl(lastUrl.ifBlank { InstagramWebEngine.INSTAGRAM_HOME_URL })
          onWebViewReady(this)
        }
      },
      update = { wv ->
        wv.visibility = if (isVisible) View.VISIBLE else View.GONE
        wv.settings.loadsImagesAutomatically = true
        wv.settings.blockNetworkImage = false
      },
      modifier = Modifier.fillMaxSize().testTag("prturbo_instagram_webview"),
    )
  }
}

private fun emptyWebResourceResponse(): WebResourceResponse =
  WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))

@SuppressLint("SetJavaScriptEnabled")
private fun createBaseWebView(context: Context): WebView {
  val wv = WebView(context)
  wv.setBackgroundColor(android.graphics.Color.parseColor("#0B1120"))
  wv.layoutParams = ViewGroup.LayoutParams(
    ViewGroup.LayoutParams.MATCH_PARENT,
    ViewGroup.LayoutParams.MATCH_PARENT,
  )
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
    runCatching {
      wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_BOUND, true)
    }
  }
  val s = wv.settings
  s.javaScriptEnabled = true
  s.domStorageEnabled = true
  s.loadsImagesAutomatically = true
  s.mediaPlaybackRequiresUserGesture = true
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
    s.offscreenPreRaster = false
  }
  s.useWideViewPort = false
  s.loadWithOverviewMode = false
  s.builtInZoomControls = true
  s.displayZoomControls = false
  s.setSupportMultipleWindows(true)
  s.javaScriptCanOpenWindowsAutomatically = true
  s.cacheMode = WebSettings.LOAD_DEFAULT
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
    s.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
  }
  s.userAgentString = BrowserTaskEngine.cleanChromeUserAgent(s.userAgentString.orEmpty())

  val cm = CookieManager.getInstance()
  cm.setAcceptCookie(true)
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
    cm.setAcceptThirdPartyCookies(wv, true)
  }
  return wv
}

private fun Context.findHostActivity(): Activity? {
  var cur: Context? = this
  while (cur is ContextWrapper) {
    if (cur is Activity) return cur
    cur = cur.baseContext
  }
  return null
}

/**
 * Captures the actual rendered screen pixels of the Instagram Follow button or Like heart
 * using PixelCopy (API 26+) with a Canvas crop fallback, then runs InstagramVisualDetector.
 */
private fun probeWebViewRegionColor(
  webView: WebView,
  cssRect: VisualRect,
  actionType: IgActionType,
  handler: Handler,
  callback: (VisualAnalysisResult) -> Unit,
) {
  runCatching {
    val scaleX = webView.width.toFloat() / cssRect.viewportWidth.coerceAtLeast(1f)
    val scaleY = webView.height.toFloat() / cssRect.viewportHeight.coerceAtLeast(1f)
    val viewLeft = (cssRect.left * scaleX).toInt().coerceIn(0, (webView.width - 2).coerceAtLeast(0))
    val viewTop = (cssRect.top * scaleY).toInt().coerceIn(0, (webView.height - 2).coerceAtLeast(0))
    val cropW = (cssRect.width * scaleX).toInt().coerceIn(8, (webView.width - viewLeft).coerceAtLeast(8))
    val cropH = (cssRect.height * scaleY).toInt().coerceIn(8, (webView.height - viewTop).coerceAtLeast(8))

    val targetW = cropW.coerceAtMost(96)
    val targetH = cropH.coerceAtMost(48)
    val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)

    fun analyzeAndRecycle(sourceBmp: Bitmap) {
      val result = runCatching { InstagramVisualDetector.classifyBitmap(sourceBmp, actionType) }
        .getOrElse { VisualAnalysisResult(VisualButtonState.UNKNOWN, summary = "Erreur analyse image") }
      runCatching { sourceBmp.recycle() }
      callback(result)
    }

    val canvasFallback = {
      runCatching {
        val c = Canvas(bmp)
        c.scale(targetW.toFloat() / cropW.toFloat(), targetH.toFloat() / cropH.toFloat())
        c.translate(-viewLeft.toFloat(), -viewTop.toFloat())
        webView.draw(c)
        analyzeAndRecycle(bmp)
      }.onFailure {
        runCatching { bmp.recycle() }
        callback(VisualAnalysisResult(VisualButtonState.UNKNOWN, summary = "Capture indisponible"))
      }
    }

    val window = webView.context.findHostActivity()?.window
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && window != null) {
      val loc = IntArray(2)
      webView.getLocationInWindow(loc)
      val winRect = Rect(
        loc[0] + viewLeft,
        loc[1] + viewTop,
        loc[0] + viewLeft + cropW,
        loc[1] + viewTop + cropH,
      )
      runCatching {
        PixelCopy.request(
          window,
          winRect,
          bmp,
          { copyResult ->
            if (copyResult == PixelCopy.SUCCESS) {
              analyzeAndRecycle(bmp)
            } else {
              canvasFallback()
            }
          },
          handler,
        )
      }.onFailure {
        canvasFallback()
      }
    } else {
      canvasFallback()
    }
  }.onFailure {
    callback(VisualAnalysisResult(VisualButtonState.UNKNOWN, summary = "Erreur sonde visuelle"))
  }
}
