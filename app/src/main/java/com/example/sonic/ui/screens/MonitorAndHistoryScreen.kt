package com.example.sonic.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.sonic.core.TelemetrySnapshot
import com.example.sonic.database.ActivityLogEntity
import com.example.sonic.ui.components.JsonTransferDialog
import com.example.sonic.ui.components.MetricPill
import com.example.sonic.ui.components.SonicCard
import com.example.sonic.ui.components.SonicOutlinedButton
import com.example.sonic.ui.components.SonicPrimaryButton
import com.example.sonic.ui.components.SonicSectionHeader
import com.example.ui.theme.LocalStudioThemeConfig
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LiveMonitorScreen(
  telemetry: TelemetrySnapshot,
  logs: List<ActivityLogEntity>,
  onToggleTestMode: (Boolean) -> Unit,
  onRunTestScan: (List<String>) -> Unit,
  onToggleMonitoringPause: () -> Unit,
  onClearLogs: () -> Unit,
  onExportDiagnostics: suspend () -> String
) {
  val studio = LocalStudioThemeConfig.current
  val scope = rememberCoroutineScope()
  var sampleTextInput by remember { mutableStateOf("Fare ₹50\nPeelamedu Pickup\nConfirm") }
  var exportPayload by remember { mutableStateOf<String?>(null) }

  Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier.fillMaxSize().widthIn(max = 840.dp),
      contentPadding = PaddingValues(studio.screenPaddingDp.dp),
      verticalArrangement = Arrangement.spacedBy(studio.cardSpacingDp.dp)
    ) {
      item {
        SonicCard {
          SonicSectionHeader(
            title = "Live Monitoring Dashboard",
            subtitle = "App: ${telemetry.foregroundPackage.ifBlank { "Home / Self" }} • Profile: ${telemetry.activeProfileName}",
            icon = Icons.Default.MonitorHeart
          )
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricPill("Mode", telemetry.activeDetectionMode.shortName, MaterialTheme.colorScheme.primary, Modifier.weight(1f))
            MetricPill("Master", if (telemetry.masterSwitchOn) "ON" else "OFF", if (telemetry.masterSwitchOn) Color(0xFF00E676) else Color(0xFF94A3B8), Modifier.weight(1f))
            MetricPill("Latency", "${telemetry.totalLatencyMs}ms", MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
          }
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricPill("CPU", telemetry.cpuLoadPercent?.let { "${String.format("%.1f", it)}%" } ?: "Idle", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
            MetricPill("RAM", "${telemetry.ramUsedMb} / ${telemetry.totalPhysicalRamMb}MB", MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
            MetricPill("Battery / Temp", "${telemetry.batteryPercent}% ${telemetry.batteryTempCelsius?.let { "${it}°C" } ?: ""}", MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
          }
          Text("Current Step: ${telemetry.currentWorkflowStep}", style = MaterialTheme.typography.bodyMedium)
          Text("Last Click: ${telemetry.lastClickAction}", style = MaterialTheme.typography.bodyMedium)
          Text("Matched Conditions: ${telemetry.matchedConditions.ifEmpty { listOf("None") }.joinToString()}", style = MaterialTheme.typography.labelMedium)
          Text("A11y Output: ${telemetry.lastAccessibilityText.ifBlank { "—" }}", style = MaterialTheme.typography.labelSmall, maxLines = 2)
          Text("OCR Output: ${telemetry.lastOcrText.ifBlank { "—" }}", style = MaterialTheme.typography.labelSmall, maxLines = 2)

          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SonicOutlinedButton(
              text = if (telemetry.monitoringPaused) "Resume Feed" else "Pause Feed",
              icon = if (telemetry.monitoringPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
              onClick = onToggleMonitoringPause,
              modifier = Modifier.weight(1f)
            )
            SonicOutlinedButton(
              text = "Export Report",
              icon = Icons.Default.Upload,
              onClick = { scope.launch { exportPayload = onExportDiagnostics() } },
              modifier = Modifier.weight(1f)
            )
          }
        }
      }

      // Module 18: Test Mode & Debugging Lab
      item {
        SonicCard {
          SonicSectionHeader("Test Mode & Debugging Lab", "Evaluates conditions & highlights targets WITHOUT executing real clicks", Icons.Default.BugReport)
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Enable Test Mode (Safe Simulation)", style = MaterialTheme.typography.titleMedium)
            Switch(checked = telemetry.isTestMode, onCheckedChange = onToggleTestMode, modifier = Modifier.testTag("test_mode_switch"))
          }
          OutlinedTextField(
            value = sampleTextInput,
            onValueChange = { sampleTextInput = it },
            label = { Text("Sample / Simulated Screen Text Lines (one per line)") },
            modifier = Modifier.fillMaxWidth(),
            minLines = 3
          )
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SonicPrimaryButton(
              text = "Test Sample Text",
              onClick = { onRunTestScan(sampleTextInput.lines().filter { it.isNotBlank() }) },
              modifier = Modifier.weight(1f),
              testTag = "test_sample_scan_btn"
            )
            SonicOutlinedButton(
              text = "Scan Live A11y",
              onClick = { onRunTestScan(emptyList()) },
              modifier = Modifier.weight(1f)
            )
          }

          if (telemetry.simulatedHighlightRects.isNotEmpty()) {
            Text("Detected Target Highlights", style = MaterialTheme.typography.labelMedium)
            Canvas(
              modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .background(Color(0xFF060B13), RoundedCornerShape(12.dp))
            ) {
              telemetry.simulatedHighlightRects.forEach { h ->
                val color = if (h.matched) Color(0xFF00E676) else Color(0xFFFBBF24)
                val tl = Offset(h.leftNorm * size.width, h.topNorm * size.height)
                val sz = Size((h.rightNorm - h.leftNorm) * size.width, (h.bottomNorm - h.topNorm) * size.height)
                drawRect(color.copy(alpha = 0.25f), tl, sz)
                drawRect(color, tl, sz, style = Stroke(width = 3f))
              }
            }
          }
        }
      }

      item {
        SonicCard {
          SonicSectionHeader("Live Activity Feed", "${logs.size} events", trailing = {
            SonicOutlinedButton("Clear", onClearLogs, icon = Icons.Default.Delete)
          })
        }
      }

      items(logs.take(30), key = { it.id }) { log ->
        LogRowCard(log)
      }
      item { Spacer(Modifier.height(16.dp)) }
    }
  }

  exportPayload?.let { payload ->
    JsonTransferDialog(
      title = "Diagnostic Report JSON",
      initialJson = payload,
      onDismiss = { exportPayload = null },
      onImport = {}
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ActivityHistoryScreen(
  logs: List<ActivityLogEntity>,
  retentionDays: Int,
  onSetRetentionDays: (Int) -> Unit,
  onClearLogs: () -> Unit,
  onExportDiagnostics: suspend () -> String
) {
  val studio = LocalStudioThemeConfig.current
  val scope = rememberCoroutineScope()
  var query by remember { mutableStateOf("") }
  var levelFilter by remember { mutableStateOf("ALL") }
  var exportJson by remember { mutableStateOf<String?>(null) }

  val filtered = remember(logs, query, levelFilter) {
    logs.filter { log ->
      (levelFilter == "ALL" || log.level == levelFilter) &&
        (query.isBlank() || log.message.contains(query, true) || log.packageName.contains(query, true) || log.profileName.contains(query, true))
    }
  }

  Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier.fillMaxSize().widthIn(max = 840.dp),
      contentPadding = PaddingValues(studio.screenPaddingDp.dp),
      verticalArrangement = Arrangement.spacedBy(studio.cardSpacingDp.dp)
    ) {
      item {
        SonicCard {
          SonicSectionHeader("Activity History & Logs", "${filtered.size} matching records", Icons.Default.History)
          OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Search by message, app, or profile") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("ALL", "INFO", "MATCH", "ACTION", "WARN", "ERROR").forEach { lvl ->
              FilterChip(selected = levelFilter == lvl, onClick = { levelFilter = lvl }, label = { Text(lvl) })
            }
          }
          Text("Log Retention Window: $retentionDays days", style = MaterialTheme.typography.labelMedium)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(3, 7, 14, 30, 90).forEach { d ->
              FilterChip(selected = retentionDays == d, onClick = { onSetRetentionDays(d) }, label = { Text("${d}d") })
            }
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SonicOutlinedButton("Export Logs", { scope.launch { exportJson = onExportDiagnostics() } }, modifier = Modifier.weight(1f), icon = Icons.Default.Upload)
            SonicOutlinedButton("Clear History", onClearLogs, modifier = Modifier.weight(1f), icon = Icons.Default.Delete)
          }
        }
      }
      items(filtered, key = { it.id }) { log ->
        LogRowCard(log)
      }
      item { Spacer(Modifier.height(16.dp)) }
    }
  }

  exportJson?.let { payload ->
    JsonTransferDialog(
      title = "Exported Activity & Diagnostics",
      initialJson = payload,
      onDismiss = { exportJson = null },
      onImport = {}
    )
  }
}

@Composable
private fun LogRowCard(log: ActivityLogEntity) {
  val fmt = remember { SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault()) }
  val badgeColor = when (log.level) {
    "MATCH" -> MaterialTheme.colorScheme.secondary
    "ACTION" -> MaterialTheme.colorScheme.primary
    "WARN" -> Color(0xFFFBBF24)
    "ERROR" -> Color(0xFFEF4444)
    else -> MaterialTheme.colorScheme.onSurfaceVariant
  }
  SonicCard(compact = true) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      Text("[${log.level}] ${log.eventType}", style = MaterialTheme.typography.labelMedium, color = badgeColor, fontWeight = FontWeight.Bold)
      Text(fmt.format(Date(log.timestamp)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Text(log.message, style = MaterialTheme.typography.bodyMedium)
    if (log.packageName.isNotBlank() || log.latencyMs > 0) {
      Text(
        "${log.profileName} • ${log.packageName.ifBlank { "System" }} • ${log.latencyMs}ms",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
      )
    }
  }
}
