package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.automation.AutomationLogEntry
import com.example.automation.LogLevel
import com.example.ui.theme.AFreeBorder
import com.example.ui.theme.AFreeGreen
import com.example.ui.theme.AFreeOrange
import com.example.ui.theme.AFreeRed
import com.example.ui.theme.AFreeSurface
import com.example.ui.theme.AFreeSurfaceMuted
import com.example.ui.theme.AFreeTextPrimary
import com.example.ui.theme.AFreeTextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LogsDiagnosticScreen(
  logs: List<AutomationLogEntry>,
  onCopyReport: () -> Unit,
  onClearLogs: () -> Unit,
) {
  var selectedFilter by remember { mutableStateOf<LogLevel?>(null) }
  val timeFormat = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

  val filteredLogs =
    remember(logs, selectedFilter) {
      if (selectedFilter == null) logs else logs.filter { it.level == selectedFilter }
    }

  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      OutlinedButton(
        onClick = onCopyReport,
        border = BorderStroke(1.dp, AFreeBorder),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("copy_logs_button"),
      ) {
        Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = AFreeOrange, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text("Copier diagnostic", color = AFreeTextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
      }
      OutlinedButton(
        onClick = onClearLogs,
        border = BorderStroke(1.dp, AFreeBorder),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.minimumInteractiveComponentSize().testTag("clear_logs_button"),
      ) {
        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Vider", tint = AFreeTextSecondary, modifier = Modifier.size(18.dp))
      }
    }

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      listOf(null to "Tout", LogLevel.SUCCESS to "OK", LogLevel.INFO to "Info", LogLevel.WARNING to "Alerte", LogLevel.ERROR to "Erreur").forEach { (level, label) ->
        val selected = selectedFilter == level
        FilterChip(
          selected = selected,
          onClick = { selectedFilter = level },
          label = { Text(label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) },
          colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = AFreeOrange,
            selectedLabelColor = Color.White,
            containerColor = AFreeSurface,
            labelColor = AFreeTextSecondary,
          ),
          border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = AFreeBorder,
            selectedBorderColor = AFreeOrange,
          ),
          modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("log_filter_${label.lowercase()}"),
        )
      }
    }

    if (filteredLogs.isEmpty()) {
      Surface(
        shape = RoundedCornerShape(20.dp),
        color = AFreeSurface,
        border = BorderStroke(1.dp, AFreeBorder),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.padding(28.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(Icons.Rounded.ReceiptLong, contentDescription = null, tint = AFreeOrange, modifier = Modifier.size(34.dp))
          Text("Aucune activité enregistrée", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = AFreeTextPrimary)
          Text("Lance A-Easy-Bot sur AFree Shorts pour voir les likes et scrolls ici.", style = MaterialTheme.typography.bodySmall, color = AFreeTextSecondary)
        }
      }
    } else {
      Surface(
        shape = RoundedCornerShape(20.dp),
        color = AFreeSurface,
        border = BorderStroke(1.dp, AFreeBorder),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          filteredLogs.take(80).forEach { entry ->
            val dotColor =
              when (entry.level) {
                LogLevel.SUCCESS -> AFreeGreen
                LogLevel.INFO -> AFreeOrange
                LogLevel.WARNING -> Color(0xFFD97706)
                LogLevel.ERROR -> AFreeRed
              }
            Row(
              modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(AFreeSurfaceMuted.copy(alpha = 0.7f)).padding(horizontal = 10.dp, vertical = 8.dp),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.Top,
            ) {
              Box(modifier = Modifier.padding(top = 5.dp).size(8.dp).clip(CircleShape).background(dotColor))
              Column(modifier = Modifier.weight(1f)) {
                Text(entry.message, style = MaterialTheme.typography.bodySmall, color = AFreeTextPrimary)
                Text(timeFormat.format(Date(entry.timestampMs)), style = MaterialTheme.typography.labelSmall, color = AFreeTextSecondary)
              }
            }
          }
        }
      }
    }
  }
}
