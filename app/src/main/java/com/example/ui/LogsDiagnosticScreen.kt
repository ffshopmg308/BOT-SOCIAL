package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.automation.AutomationLogEntry
import com.example.automation.AutomationState
import com.example.automation.CrashLogStore
import com.example.automation.CrashReport
import com.example.automation.LogCategory
import com.example.automation.LogLevel
import com.example.ui.theme.PrAmber
import com.example.ui.theme.PrAmberSoft
import com.example.ui.theme.PrBg
import com.example.ui.theme.PrBorder
import com.example.ui.theme.PrCyan
import com.example.ui.theme.PrCyanDark
import com.example.ui.theme.PrCyanSoft
import com.example.ui.theme.PrEmerald
import com.example.ui.theme.PrEmeraldSoft
import com.example.ui.theme.PrNavy
import com.example.ui.theme.PrRed
import com.example.ui.theme.PrRedSoft
import com.example.ui.theme.PrSurface
import com.example.ui.theme.PrSurfaceMuted
import com.example.ui.theme.PrTextMuted
import com.example.ui.theme.PrTextPrimary
import com.example.ui.theme.PrTextSecondary

private enum class LogsTab { JOURNAL, CRASHES }
private enum class LogFilter(val label: String) {
  ALL("Tout"),
  DEBUG("Debug"),
  CRASH("Crash"),
  ERROR("Erreur"),
  WARNING("Alerte"),
  OK("OK"),
  DOM("DOM"),
  WEB("Web"),
  IG("IG Lite"),
}

@Composable
fun LogsDiagnosticScreen(
  state: AutomationState,
  onToggleDebugLogging: (Boolean) -> Unit,
  onCopyFullReport: () -> Unit,
  onShareFullReport: () -> Unit,
  onCopyCrash: (CrashReport) -> Unit,
  onShareCrash: (CrashReport) -> Unit,
  onClearLogs: () -> Unit,
  onClearCrashes: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var tab by remember { mutableStateOf(LogsTab.JOURNAL) }
  var filter by remember { mutableStateOf(LogFilter.ALL) }
  var selectedCrash by remember { mutableStateOf<CrashReport?>(null) }

  val filteredLogs = remember(state.logs, filter) {
    when (filter) {
      LogFilter.ALL -> state.logs
      LogFilter.DEBUG -> state.logs.filter { it.level == LogLevel.DEBUG || it.category == LogCategory.DEBUG }
      LogFilter.CRASH -> state.logs.filter { it.level == LogLevel.CRASH || it.category == LogCategory.CRASH }
      LogFilter.ERROR -> state.logs.filter { it.level == LogLevel.ERROR || it.level == LogLevel.CRASH }
      LogFilter.WARNING -> state.logs.filter { it.level == LogLevel.WARNING }
      LogFilter.OK -> state.logs.filter { it.level == LogLevel.SUCCESS }
      LogFilter.DOM -> state.logs.filter { it.category == LogCategory.DOM }
      LogFilter.WEB -> state.logs.filter { it.category == LogCategory.WEB }
      LogFilter.IG -> state.logs.filter { it.category == LogCategory.IG_LITE }
    }
  }

  Column(modifier = modifier.fillMaxSize().background(PrBg).padding(horizontal = 14.dp, vertical = 12.dp)) {
    // Top Segmented Switch: Journal vs Crashs
    Surface(
      shape = RoundedCornerShape(14.dp),
      color = PrSurfaceMuted,
      border = BorderStroke(1.dp, PrBorder),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(modifier = Modifier.fillMaxWidth().padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        SegmentTab(
          label = "Journal détaillé (${state.logs.size})",
          active = tab == LogsTab.JOURNAL,
          activeColor = PrNavy,
          onClick = { tab = LogsTab.JOURNAL },
          tag = "logs_tab_journal",
          modifier = Modifier.weight(1f),
        )
        SegmentTab(
          label = "Crashs (${state.crashReports.size})",
          active = tab == LogsTab.CRASHES,
          activeColor = if (state.crashReports.isNotEmpty()) PrRed else PrNavy,
          onClick = { tab = LogsTab.CRASHES },
          tag = "logs_tab_crashes",
          modifier = Modifier.weight(1f),
        )
      }
    }

    Spacer(Modifier.height(10.dp))

    // Global action row
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
      Button(
        onClick = onCopyFullReport,
        colors = ButtonDefaults.buttonColors(containerColor = PrCyan, contentColor = Color.White),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.weight(1f).height(44.dp).minimumInteractiveComponentSize().testTag("copy_full_log_button"),
      ) {
        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(5.dp))
        Text("Copier tout", fontSize = 12.sp, fontWeight = FontWeight.Bold)
      }
      OutlinedButton(
        onClick = onShareFullReport,
        border = BorderStroke(1.dp, PrBorder),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.weight(1f).height(44.dp).minimumInteractiveComponentSize().testTag("share_full_log_button"),
      ) {
        Icon(Icons.Rounded.Share, contentDescription = null, tint = PrTextPrimary, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(5.dp))
        Text("Partager", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PrTextPrimary)
      }
      OutlinedButton(
        onClick = { if (tab == LogsTab.JOURNAL) onClearLogs() else onClearCrashes() },
        border = BorderStroke(1.dp, PrRed.copy(alpha = 0.45f)),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.height(44.dp).minimumInteractiveComponentSize().testTag("clear_logs_button"),
      ) {
        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Vider", tint = PrRed, modifier = Modifier.size(18.dp))
      }
    }

    Spacer(Modifier.height(10.dp))

    if (tab == LogsTab.JOURNAL) {
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = PrSurface,
        border = BorderStroke(1.dp, if (state.debugLoggingEnabled) Color(0xFF7C3AED).copy(alpha = 0.45f) else PrBorder),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
              text = "Mode Debug détaillé (IG / WebView / DOM)",
              fontSize = 12.sp,
              fontWeight = FontWeight.Bold,
              color = PrTextPrimary,
            )
            Text(
              text = "Hôte IG : ${state.igHostDebugStatus}",
              fontSize = 10.sp,
              fontFamily = FontFamily.Monospace,
              color = PrTextSecondary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          Switch(
            checked = state.debugLoggingEnabled,
            onCheckedChange = onToggleDebugLogging,
            colors = SwitchDefaults.colors(
              checkedThumbColor = Color.White,
              checkedTrackColor = Color(0xFF7C3AED),
            ),
            modifier = Modifier.testTag("debug_logging_switch"),
          )
        }
      }

      Spacer(Modifier.height(8.dp))

      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        LogFilter.entries.forEach { f ->
          val active = filter == f
          Surface(
            shape = RoundedCornerShape(99.dp),
            color = if (active) PrCyanSoft else PrSurface,
            border = BorderStroke(1.dp, if (active) PrCyan else PrBorder),
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .clip(RoundedCornerShape(99.dp))
              .clickable { filter = f }
              .testTag("log_filter_${f.name.lowercase()}"),
          ) {
            Text(
              text = f.label,
              fontSize = 11.sp,
              fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
              color = if (active) PrCyanDark else PrTextSecondary,
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            )
          }
        }
      }

      Spacer(Modifier.height(8.dp))

      if (filteredLogs.isEmpty()) {
        EmptyLogPlaceholder(
          title = "Aucune entrée pour ce filtre",
          subtitle = "Les actions DOM, WebView, IG Lite et crashs apparaîtront ici en temps réel.",
        )
      } else {
        LazyColumn(
          modifier = Modifier.fillMaxSize(),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          items(filteredLogs, key = { it.id }) { entry ->
            LogEntryCard(entry)
          }
        }
      }
    } else {
      if (state.crashReports.isEmpty()) {
        EmptyLogPlaceholder(
          title = "Aucun crash enregistré",
          subtitle = "Tous les crashs (JVM, Coroutines, Renderer WebView, Accessibilité) sont sauvegardés automatiquement sur le téléphone.",
          isSuccess = true,
        )
      } else {
        LazyColumn(
          modifier = Modifier.fillMaxSize(),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          items(state.crashReports, key = { it.id }) { report ->
            CrashReportCard(
              report = report,
              onOpenDetail = { selectedCrash = report },
              onCopy = { onCopyCrash(report) },
              onShare = { onShareCrash(report) },
            )
          }
        }
      }
    }
  }

  selectedCrash?.let { report ->
    CrashDetailDialog(
      report = report,
      onCopy = { onCopyCrash(report) },
      onShare = { onShareCrash(report) },
      onDismiss = { selectedCrash = null },
    )
  }
}

@Composable
private fun SegmentTab(
  label: String,
  active: Boolean,
  activeColor: Color,
  onClick: () -> Unit,
  tag: String,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(10.dp),
    color = if (active) activeColor else Color.Transparent,
    modifier = modifier
      .minimumInteractiveComponentSize()
      .clip(RoundedCornerShape(10.dp))
      .clickable { onClick() }
      .testTag(tag),
  ) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp)) {
      Text(
        text = label,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        color = if (active) Color.White else PrTextSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun LogEntryCard(entry: AutomationLogEntry) {
  val (accent, bg) = when (entry.level) {
    LogLevel.SUCCESS -> PrEmerald to PrEmeraldSoft
    LogLevel.WARNING -> PrAmber to PrAmberSoft
    LogLevel.ERROR, LogLevel.CRASH -> PrRed to PrRedSoft
    LogLevel.DEBUG -> Color(0xFF6D28D9) to Color(0xFFF3E8FF)
    LogLevel.INFO -> PrCyanDark to PrCyanSoft
  }

  Surface(
    shape = RoundedCornerShape(12.dp),
    color = PrSurface,
    border = BorderStroke(1.dp, if (entry.level == LogLevel.CRASH) PrRed else PrBorder),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Surface(shape = RoundedCornerShape(6.dp), color = bg) {
          Text(
            text = entry.level.label.uppercase(),
            fontSize = 9.sp,
            fontWeight = FontWeight.ExtraBold,
            color = accent,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
          )
        }
        Surface(shape = RoundedCornerShape(6.dp), color = PrSurfaceMuted) {
          Text(
            text = entry.category.shortLabel,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            color = PrTextSecondary,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
          )
        }
        Spacer(Modifier.weight(1f))
        Text(
          text = CrashLogStore.formatTime(entry.timestampMs),
          fontSize = 10.sp,
          fontFamily = FontFamily.Monospace,
          color = PrTextMuted,
        )
      }
      Text(text = entry.message, fontSize = 12.sp, color = PrTextPrimary, fontWeight = FontWeight.Medium)
      if (!entry.details.isNullOrBlank()) {
        Text(
          text = entry.details,
          fontSize = 10.sp,
          fontFamily = FontFamily.Monospace,
          color = PrTextSecondary,
          maxLines = if (entry.level == LogLevel.DEBUG) 3 else 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
private fun CrashReportCard(
  report: CrashReport,
  onOpenDetail: () -> Unit,
  onCopy: () -> Unit,
  onShare: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = PrRedSoft,
    border = BorderStroke(1.dp, PrRed.copy(alpha = 0.55f)),
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(14.dp))
      .clickable { onOpenDetail() }
      .testTag("crash_report_card"),
  ) {
    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(Icons.Rounded.BugReport, contentDescription = null, tint = PrRed, modifier = Modifier.size(18.dp))
        Text(
          text = report.source,
          fontSize = 11.sp,
          fontWeight = FontWeight.ExtraBold,
          color = PrRed,
        )
        Spacer(Modifier.weight(1f))
        Text(
          text = CrashLogStore.formatDateTime(report.timestampMs),
          fontSize = 10.sp,
          fontFamily = FontFamily.Monospace,
          color = PrTextSecondary,
        )
      }
      Text(
        text = report.exceptionClass.substringAfterLast('.'),
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold,
        color = PrTextPrimary,
      )
      Text(
        text = report.message,
        fontSize = 12.sp,
        color = PrTextSecondary,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = "${report.activeSite} • ${report.activePhase}",
        fontSize = 10.sp,
        color = PrTextMuted,
      )
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
          onClick = onCopy,
          border = BorderStroke(1.dp, PrRed.copy(alpha = 0.4f)),
          shape = RoundedCornerShape(10.dp),
          modifier = Modifier.weight(1f).minimumInteractiveComponentSize(),
        ) {
          Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = PrRed, modifier = Modifier.size(14.dp))
          Spacer(Modifier.width(4.dp))
          Text("Copier", fontSize = 11.sp, color = PrRed, fontWeight = FontWeight.Bold)
        }
        OutlinedButton(
          onClick = onShare,
          border = BorderStroke(1.dp, PrRed.copy(alpha = 0.4f)),
          shape = RoundedCornerShape(10.dp),
          modifier = Modifier.weight(1f).minimumInteractiveComponentSize(),
        ) {
          Icon(Icons.Rounded.Share, contentDescription = null, tint = PrRed, modifier = Modifier.size(14.dp))
          Spacer(Modifier.width(4.dp))
          Text("Partager", fontSize = 11.sp, color = PrRed, fontWeight = FontWeight.Bold)
        }
      }
    }
  }
}

@Composable
private fun CrashDetailDialog(
  report: CrashReport,
  onCopy: () -> Unit,
  onShare: () -> Unit,
  onDismiss: () -> Unit,
) {
  val fullText = remember(report) { CrashLogStore.formatSingleReport(report) }
  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      shape = RoundedCornerShape(22.dp),
      color = PrSurface,
      border = BorderStroke(1.dp, PrBorder),
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 24.dp),
    ) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Détail du crash", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, color = PrRed)
          IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Rounded.Close, contentDescription = "Fermer", tint = PrTextSecondary)
          }
        }

        Surface(
          shape = RoundedCornerShape(12.dp),
          color = PrNavy,
          modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp),
        ) {
          Text(
            text = fullText,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            color = Color(0xFFE2E8F0),
            lineHeight = 14.sp,
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(12.dp),
          )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
          Button(
            onClick = onCopy,
            colors = ButtonDefaults.buttonColors(containerColor = PrCyan, contentColor = Color.White),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.weight(1f).height(48.dp).minimumInteractiveComponentSize(),
          ) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Copier", fontWeight = FontWeight.Bold)
          }
          OutlinedButton(
            onClick = onShare,
            border = BorderStroke(1.dp, PrBorder),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.weight(1f).height(48.dp).minimumInteractiveComponentSize(),
          ) {
            Icon(Icons.Rounded.Share, contentDescription = null, tint = PrTextPrimary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Partager", color = PrTextPrimary, fontWeight = FontWeight.Bold)
          }
        }
      }
    }
  }
}

@Composable
private fun EmptyLogPlaceholder(title: String, subtitle: String, isSuccess: Boolean = false) {
  Box(modifier = Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Icon(
        imageVector = if (isSuccess) Icons.Rounded.CheckCircle else Icons.Rounded.BugReport,
        contentDescription = null,
        tint = if (isSuccess) PrEmerald else PrTextMuted,
        modifier = Modifier.size(38.dp),
      )
      Text(title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = PrTextPrimary)
      Text(subtitle, fontSize = 12.sp, color = PrTextSecondary)
    }
  }
}
