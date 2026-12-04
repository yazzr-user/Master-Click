package com.example.sonic.ui.screens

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.sonic.benchmark.BenchmarkLiveProgress
import com.example.sonic.core.AutomationProfile
import com.example.sonic.core.DetectionMode
import com.example.sonic.core.DeviceCapabilities
import com.example.sonic.database.BenchmarkResultEntity
import com.example.sonic.simulator.ModeSimulationResult
import com.example.sonic.ui.components.MetricPill
import com.example.sonic.ui.components.ModeComparisonChart
import com.example.sonic.ui.components.SonicCard
import com.example.sonic.ui.components.SonicOutlinedButton
import com.example.sonic.ui.components.SonicPrimaryButton
import com.example.sonic.ui.components.SonicSectionHeader
import com.example.ui.theme.LocalStudioThemeConfig

@Composable
fun CostSimulatorScreen(
  activeProfile: AutomationProfile?,
  capabilities: DeviceCapabilities,
  durationHours: Float,
  comparisons: List<ModeSimulationResult>,
  onChangeDurationHours: (Float) -> Unit
) {
  val studio = LocalStudioThemeConfig.current
  val currentModeRes = comparisons.firstOrNull { it.mode == activeProfile?.detectionMode } ?: comparisons.firstOrNull()

  Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier.fillMaxSize().widthIn(max = 840.dp),
      contentPadding = PaddingValues(studio.screenPaddingDp.dp),
      verticalArrangement = Arrangement.spacedBy(studio.cardSpacingDp.dp)
    ) {
      item {
        SonicCard {
          SonicSectionHeader(
            "Automation Cost Simulator",
            "Pre-activation resource prediction for '${activeProfile?.name ?: "None"}'",
            Icons.Default.Analytics
          )
          Text(
            "Device: ${capabilities.deviceName} • Physical RAM: ${capabilities.totalPhysicalRamMb} MB • Target Interval: ${activeProfile?.ocrIntervalMs ?: 250}ms • Regions: ${activeProfile?.regions?.count { it.enabled } ?: 1}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
          Text("Expected Operating Duration: ${String.format("%.1f", durationHours)} hours", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
          Slider(value = durationHours, onValueChange = onChangeDurationHours, valueRange = 0.5f..12f)
        }
      }

      if (currentModeRes != null) {
        // Output A: Battery
        item {
          SonicCard {
            SonicSectionHeader("Output A — Battery Estimation", "Tier: ${currentModeRes.battery.tierLabel.label} • ${currentModeRes.battery.confidenceLabel}")
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              MetricPill("Addl / hr", "${String.format("%.1f", currentModeRes.battery.additionalDrainPctPerHr)}%", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
              MetricPill("Total / hr", "${String.format("%.1f", currentModeRes.battery.totalDrainPctPerHr)}%", MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
              MetricPill("Est. Runtime", "${String.format("%.1f", currentModeRes.battery.estimatedRemainingHours)}h", MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              MetricPill("2h Drain", "${String.format("%.0f", currentModeRes.battery.consumption2hPct)}%", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
              MetricPill("4h Drain", "${String.format("%.0f", currentModeRes.battery.consumption4hPct)}%", MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
              MetricPill("8h Drain", "${String.format("%.0f", currentModeRes.battery.consumption8hPct)}%", MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
            }
            Text(currentModeRes.battery.measurementNote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
        }

        // Output B: RAM
        item {
          SonicCard {
            SonicSectionHeader("Output B — Physical RAM Estimation", "Measured vs Estimated Overhead")
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              MetricPill("Measured Now", "${currentModeRes.ram.currentMeasuredRamMb} MB", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
              MetricPill("Est. Avg / Peak", "${currentModeRes.ram.averageRamMb.toInt()}/${currentModeRes.ram.peakRamMb.toInt()} MB", MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
              MetricPill("System Free", "${currentModeRes.ram.availableSystemRamMb} MB", MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
            }
            Text(
              "OCR Model Overhead: ~${currentModeRes.ram.ocrOverheadMb.toInt()} MB • Image Buffers: ~${currentModeRes.ram.imageBufferOverheadMb.toInt()} MB",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          }
        }

        // Output C: CPU
        item {
          SonicCard {
            SonicSectionHeader("Output C — CPU & Thermal Estimation", "Impact: ${currentModeRes.cpu.thermalImpactLabel}")
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              MetricPill("Est. CPU", "${String.format("%.1f", currentModeRes.cpu.estimatedCpuLoadPct)}%", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
              MetricPill("Peak CPU", "${String.format("%.1f", currentModeRes.cpu.peakCpuPct)}%", MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
              MetricPill("Measured", currentModeRes.cpu.measuredProcessCpuPct?.let { "${String.format("%.1f", it)}%" } ?: "Idle", MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
            }
            Text(
              "OCR Load: ${String.format("%.1f", currentModeRes.cpu.ocrProcessingLoadPct)}% • Accessibility Load: ${String.format("%.1f", currentModeRes.cpu.accessibilityLoadPct)}%",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          }
        }

        // Output D: Performance Prediction
        item {
          SonicCard {
            SonicSectionHeader("Output D — Performance Prediction", "Honest Hardware Achievability")
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              MetricPill("Target vs Achv", "${currentModeRes.performance.requestedIntervalMs} / ${currentModeRes.performance.expectedAchievedIntervalMs}ms", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
              MetricPill("Latency", "${currentModeRes.performance.estimatedDetectionLatencyMs.toInt()} ms", MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
              MetricPill("Est. Rate", "${String.format("%.1f", currentModeRes.performance.estimatedFps)} FPS", MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
            }
            Text("Bottleneck: ${currentModeRes.performance.bottleneck}", style = MaterialTheme.typography.bodyMedium)
            Text("Recommendation: ${currentModeRes.performance.recommendedSettings}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.secondary)
          }
        }
      }

      // 4-Mode Comparison Table & Visual Chart
      item {
        SonicCard {
          SonicSectionHeader("4-Mode Comparison", "Accessibility Only vs OCR Only vs Hybrid vs Smart Adaptive")
          ModeComparisonChart(results = comparisons)
          comparisons.forEach { res ->
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Text(res.mode.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1.3f))
              Text("${res.performance.expectedAchievedIntervalMs}ms", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(0.7f))
              Text("${res.ram.averageRamMb.toInt()}MB", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(0.7f))
              Text(res.battery.tierLabel.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(0.6f))
            }
          }
        }
      }
      item { Spacer(Modifier.height(16.dp)) }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeviceBenchmarkScreen(
  activeProfile: AutomationProfile?,
  progress: BenchmarkLiveProgress,
  history: List<BenchmarkResultEntity>,
  onStartBenchmark: (DetectionMode, Int) -> Unit,
  onStopBenchmark: () -> Unit,
  onClearHistory: () -> Unit,
  onApplyRecommendation: (BenchmarkResultEntity) -> Unit
) {
  val studio = LocalStudioThemeConfig.current
  var selectedMode by remember { mutableStateOf(activeProfile?.detectionMode ?: DetectionMode.HYBRID) }
  var selectedDurationSec by remember { mutableStateOf(60) }
  var customSecText by remember { mutableStateOf("60") }

  val presets = listOf(15 to "15s Quick", 60 to "1 min", 300 to "5 min", 600 to "10 min", 1800 to "30 min")

  Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier.fillMaxSize().widthIn(max = 840.dp),
      contentPadding = PaddingValues(studio.screenPaddingDp.dp),
      verticalArrangement = Arrangement.spacedBy(studio.cardSpacingDp.dp)
    ) {
      item {
        SonicCard {
          SonicSectionHeader("Real Device Benchmark Engine", "Profile: ${activeProfile?.name ?: "Default"}", Icons.Default.Memory)
          Text("Select Detection Mode to Benchmark", style = MaterialTheme.typography.labelMedium)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
              DetectionMode.ACCESSIBILITY_ONLY,
              DetectionMode.OCR_ONLY,
              DetectionMode.HYBRID,
              DetectionMode.SMART_ADAPTIVE
            ).forEach { m ->
              FilterChip(selected = selectedMode == m, onClick = { selectedMode = m }, label = { Text(m.displayName) })
            }
          }
          Text("Duration", style = MaterialTheme.typography.labelMedium)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            presets.forEach { (sec, label) ->
              FilterChip(
                selected = selectedDurationSec == sec,
                onClick = {
                  selectedDurationSec = sec
                  customSecText = sec.toString()
                },
                label = { Text(label) }
              )
            }
          }
          OutlinedTextField(
            value = customSecText,
            onValueChange = { raw ->
              val d = raw.filter(Char::isDigit)
              customSecText = d
              d.toIntOrNull()?.let { selectedDurationSec = it.coerceIn(10, 3600) }
            },
            label = { Text("Custom Duration (seconds, 10–3600)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )

          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SonicPrimaryButton(
              text = if (progress.isRunning) "Running..." else "Start Benchmark",
              icon = Icons.Default.PlayArrow,
              enabled = !progress.isRunning,
              onClick = { onStartBenchmark(selectedMode, selectedDurationSec) },
              modifier = Modifier.weight(1f),
              testTag = "start_benchmark_btn"
            )
            SonicOutlinedButton(
              text = "Stop",
              icon = Icons.Default.Stop,
              onClick = onStopBenchmark,
              modifier = Modifier.weight(1f)
            )
          }

          if (progress.isRunning || progress.framesProcessed > 0) {
            val pct = (progress.elapsedSeconds.toFloat() / progress.durationSeconds.coerceAtLeast(1)).coerceIn(0f, 1f)
            LinearProgressIndicator(progress = { pct }, modifier = Modifier.fillMaxWidth())
            Text(progress.statusMessage, style = MaterialTheme.typography.bodyMedium)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              MetricPill("RAM / Peak", "${progress.currentRamMb}/${progress.peakRamMb}MB", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
              MetricPill("OCR / Tot", "${progress.lastOcrMs}/${progress.lastTotalLatencyMs}ms", MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
              MetricPill("Thermal", progress.thermalStatus, MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
            }
          }
        }
      }

      item {
        SonicCard {
          SonicSectionHeader(
            title = "Benchmark History & Comparison",
            subtitle = "${history.size} saved runs",
            trailing = {
              if (history.isNotEmpty()) {
                TextButton(onClick = onClearHistory) { Text("Clear") }
              }
            }
          )
          if (history.isEmpty()) {
            Text("Run a benchmark above to record real device metrics and auto-optimize settings.", style = MaterialTheme.typography.bodyMedium)
          }
        }
      }

      items(history, key = { it.id }) { res ->
        SonicCard {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("${res.detectionMode} (${res.durationSeconds}s)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("${String.format("%.1f", res.actualFps)} FPS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
          }
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricPill("Avg/Peak RAM", "${res.avgRamMb.toInt()}/${res.peakRamMb}MB", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
            MetricPill("Avg OCR/Tot", "${res.avgOcrMs.toInt()}/${res.avgTotalLatencyMs.toInt()}ms", MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
            MetricPill("Bat Δ / Drop", "${res.batteryStartPct - res.batteryEndPct}% / ${res.droppedFrames}", MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
          }
          Text("Recommendation: ${res.recommendationSummary}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.secondary)
          SonicOutlinedButton("Apply Suggested Settings", { onApplyRecommendation(res) }, modifier = Modifier.fillMaxWidth())
        }
      }
      item { Spacer(Modifier.height(16.dp)) }
    }
  }
}
