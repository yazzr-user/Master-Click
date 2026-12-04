package com.example.sonic.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.sonic.core.AutomationProfile
import com.example.sonic.core.DetectionMode
import com.example.sonic.core.ScreenRegion
import com.example.sonic.core.TelemetrySnapshot
import com.example.sonic.ui.components.MetricPill
import com.example.sonic.ui.components.SonicCard
import com.example.sonic.ui.components.SonicPrimaryButton
import com.example.sonic.ui.components.SonicSectionHeader
import com.example.ui.theme.LocalStudioThemeConfig
import java.util.UUID
import kotlin.math.roundToLong

private val OCR_PRESETS = listOf(10L, 20L, 30L, 40L, 50L, 75L, 100L, 150L, 200L, 250L, 500L, 750L, 1000L, 1500L, 2000L)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OcrControllerScreen(
  activeProfile: AutomationProfile?,
  telemetry: TelemetrySnapshot,
  onUpdateInterval: (Long) -> Unit,
  onUpdateScale: (Float) -> Unit,
  onUpdateDetectionMode: (DetectionMode) -> Unit
) {
  val studio = LocalStudioThemeConfig.current
  val intervalMs = activeProfile?.ocrIntervalMs ?: telemetry.requestedIntervalMs
  var numericInput by remember(intervalMs) { mutableStateOf(intervalMs.toString()) }

  Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier.fillMaxSize().widthIn(max = 840.dp),
      contentPadding = PaddingValues(studio.screenPaddingDp.dp),
      verticalArrangement = Arrangement.spacedBy(studio.cardSpacingDp.dp)
    ) {
      item {
        SonicCard {
          SonicSectionHeader(
            "OCR Interval Controller",
            "Configurable target 10ms–2000ms with adaptive backpressure",
            Icons.Default.Speed
          )
          Text(
            "Note: 10ms is a scheduling target, not a guaranteed full screenshot+OCR hardware cycle. Stale frames are skipped rather than queued.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
          Text("Target Scheduling Interval: ${intervalMs} ms", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
          Slider(
            value = intervalMs.toFloat(),
            onValueChange = {
              val v = it.roundToLong().coerceIn(10L, 2000L)
              numericInput = v.toString()
              onUpdateInterval(v)
            },
            valueRange = 10f..2000f,
            modifier = Modifier.testTag("ocr_interval_slider")
          )
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
              value = numericInput,
              onValueChange = { raw ->
                val digits = raw.filter(Char::isDigit)
                numericInput = digits
                digits.toLongOrNull()?.let { parsed ->
                  if (parsed in 10L..2000L) onUpdateInterval(parsed)
                }
              },
              label = { Text("Custom ms (10-2000)") },
              singleLine = true,
              modifier = Modifier.weight(1f)
            )
            Text(
              "OCR Scale: ${((activeProfile?.ocrResolutionScale ?: 0.75f) * 100).toInt()}%",
              style = MaterialTheme.typography.labelMedium
            )
          }
          Slider(
            value = activeProfile?.ocrResolutionScale ?: 0.75f,
            onValueChange = onUpdateScale,
            valueRange = 0.35f..1.0f
          )
          Text("Quick Interval Presets", style = MaterialTheme.typography.labelMedium)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            OCR_PRESETS.forEach { preset ->
              FilterChip(
                selected = intervalMs == preset,
                onClick = {
                  numericInput = preset.toString()
                  onUpdateInterval(preset)
                },
                label = { Text("${preset}ms") }
              )
            }
          }
        }
      }

      item {
        SonicCard {
          SonicSectionHeader("Detection Engine Mode", activeProfile?.name ?: "Active Profile", Icons.Default.Speed)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DetectionMode.entries.forEach { mode ->
              FilterChip(
                selected = activeProfile?.detectionMode == mode,
                onClick = { onUpdateDetectionMode(mode) },
                label = { Text(mode.displayName) }
              )
            }
          }
          activeProfile?.detectionMode?.let {
            Text(it.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
        }
      }

      item {
        SonicCard {
          SonicSectionHeader("Live Timing & Latency Breakdown", "Measured stage timings", Icons.Default.Speed)
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricPill("Requested", "${telemetry.requestedIntervalMs} ms", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
            MetricPill("Actual", "${telemetry.actualAchievedIntervalMs} ms", MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
            MetricPill("End-to-End", "${telemetry.totalLatencyMs} ms", MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
          }
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricPill("Capture", "${telemetry.captureDurationMs} ms", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
            MetricPill("ML Kit OCR", "${telemetry.ocrDurationMs} ms", MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
            MetricPill("Cond / Click", "${telemetry.conditionEvalMs}/${telemetry.clickDurationMs} ms", MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
          }
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricPill("Avg / Max", "${telemetry.avgLatencyMs}/${telemetry.maxLatencyMs} ms", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
            MetricPill("Dropped", "${telemetry.droppedFrames}", Color(0xFFFBBF24), Modifier.weight(1f))
            MetricPill("Errors", "${telemetry.errorCount}", Color(0xFFEF4444), Modifier.weight(1f))
          }
          telemetry.performanceWarning?.let { warn ->
            Text("⚠ Performance Warning: $warn", style = MaterialTheme.typography.bodyMedium, color = Color(0xFFFBBF24))
          }
        }
      }
      item { Spacer(Modifier.height(16.dp)) }
    }
  }
}

@Composable
fun RegionSelectorScreen(
  activeProfile: AutomationProfile?,
  onSaveRegions: (List<ScreenRegion>) -> Unit
) {
  val studio = LocalStudioThemeConfig.current
  if (activeProfile == null) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("No active profile selected") }
    return
  }

  val regions = activeProfile.regions
  var selectedRegionId by remember(activeProfile.id, regions.size) {
    mutableStateOf(regions.firstOrNull()?.id)
  }

  Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier.fillMaxSize().widthIn(max = 840.dp),
      contentPadding = PaddingValues(studio.screenPaddingDp.dp),
      verticalArrangement = Arrangement.spacedBy(studio.cardSpacingDp.dp)
    ) {
      item {
        SonicCard {
          SonicSectionHeader(
            "Visual Screen Region Selector",
            "Drag inside preview canvas to reposition active region; use sliders for precision resize",
            Icons.Default.CropFree
          )
          // Interactive Live Region Preview Canvas (9:16 scaled viewport)
          val primaryColor = MaterialTheme.colorScheme.primary
          val secondaryColor = MaterialTheme.colorScheme.secondary
          Box(
            modifier = Modifier
              .fillMaxWidth(0.65f)
              .align(Alignment.CenterHorizontally)
              .aspectRatio(9f / 16f)
              .background(Color(0xFF060B14), RoundedCornerShape(16.dp))
              .pointerInput(selectedRegionId, regions) {
                detectDragGestures { change, dragAmount ->
                  change.consume()
                  val curId = selectedRegionId ?: return@detectDragGestures
                  val idx = regions.indexOfFirst { it.id == curId }
                  if (idx < 0) return@detectDragGestures
                  val r = regions[idx]
                  val dx = dragAmount.x / size.width.toFloat().coerceAtLeast(1f)
                  val dy = dragAmount.y / size.height.toFloat().coerceAtLeast(1f)
                  val w = r.widthNorm
                  val h = r.heightNorm
                  val newLeft = (r.leftNorm + dx).coerceIn(0f, 1f - w)
                  val newTop = (r.topNorm + dy).coerceIn(0f, 1f - h)
                  val updated = regions.toMutableList().apply {
                    set(idx, r.copy(leftNorm = newLeft, topNorm = newTop, rightNorm = newLeft + w, bottomNorm = newTop + h))
                  }
                  onSaveRegions(updated)
                }
              }
          ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
              // Subtle alignment grid
              for (i in 1..3) {
                val x = size.width * (i / 4f)
                val y = size.height * (i / 4f)
                drawLine(Color.White.copy(alpha = 0.08f), Offset(x, 0f), Offset(x, size.height))
                drawLine(Color.White.copy(alpha = 0.08f), Offset(0f, y), Offset(size.width, y))
              }
              regions.forEach { reg ->
                val color = if (!reg.enabled) Color.Gray else if (reg.id == selectedRegionId) primaryColor else secondaryColor
                val topLeft = Offset(reg.leftNorm * size.width, reg.topNorm * size.height)
                val rectSize = Size(reg.widthNorm * size.width, reg.heightNorm * size.height)
                drawRect(color.copy(alpha = if (reg.id == selectedRegionId) 0.25f else 0.12f), topLeft, rectSize)
                drawRect(color, topLeft, rectSize, style = Stroke(width = if (reg.id == selectedRegionId) 5f else 2.5f))
              }
            }
          }

          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SonicPrimaryButton(
              text = "Add Region",
              icon = Icons.Default.Add,
              onClick = {
                val reg = ScreenRegion(
                  id = "reg_${UUID.randomUUID().toString().take(6)}",
                  name = "Region ${regions.size + 1}",
                  leftNorm = 0.10f,
                  topNorm = 0.30f,
                  rightNorm = 0.90f,
                  bottomNorm = 0.50f,
                  enabled = true
                )
                onSaveRegions(regions + reg)
                selectedRegionId = reg.id
              },
              modifier = Modifier.weight(1f),
              testTag = "add_region_btn"
            )
            SonicPrimaryButton(
              text = "Full Screen",
              onClick = {
                val full = ScreenRegion("reg_full", "Full Screen", 0f, 0f, 1f, 1f, true)
                onSaveRegions(listOf(full))
                selectedRegionId = full.id
              },
              modifier = Modifier.weight(1f)
            )
          }
        }
      }

      itemsIndexed(regions, key = { _, r -> r.id }) { idx, reg ->
        SonicCard(onClick = { selectedRegionId = reg.id }) {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(
              text = "${reg.name}${if (reg.id == selectedRegionId) " (Selected)" else ""}",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
              Switch(
                checked = reg.enabled,
                onCheckedChange = { v ->
                  onSaveRegions(regions.toMutableList().apply { set(idx, reg.copy(enabled = v)) })
                }
              )
              IconButton(onClick = { onSaveRegions(regions.filterNot { it.id == reg.id }) }) {
                Icon(Icons.Default.Delete, contentDescription = "Delete region")
              }
            }
          }
          OutlinedTextField(
            value = reg.name,
            onValueChange = { v -> onSaveRegions(regions.toMutableList().apply { set(idx, reg.copy(name = v)) }) },
            label = { Text("Region Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )
          Text("Width ${(reg.widthNorm * 100).toInt()}% • Height ${(reg.heightNorm * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
              Text("Right Edge", style = MaterialTheme.typography.labelSmall)
              Slider(
                value = reg.rightNorm,
                onValueChange = { v ->
                  onSaveRegions(regions.toMutableList().apply {
                    set(idx, reg.copy(rightNorm = v.coerceIn(reg.leftNorm + 0.08f, 1f)))
                  })
                },
                valueRange = 0.1f..1f
              )
            }
            Column(Modifier.weight(1f)) {
              Text("Bottom Edge", style = MaterialTheme.typography.labelSmall)
              Slider(
                value = reg.bottomNorm,
                onValueChange = { v ->
                  onSaveRegions(regions.toMutableList().apply {
                    set(idx, reg.copy(bottomNorm = v.coerceIn(reg.topNorm + 0.06f, 1f)))
                  })
                },
                valueRange = 0.1f..1f
              )
            }
          }
          OutlinedTextField(
            value = reg.customOcrIntervalMs?.toString().orEmpty(),
            onValueChange = { raw ->
              val v = raw.filter(Char::isDigit).toLongOrNull()?.coerceIn(10L, 2000L)
              onSaveRegions(regions.toMutableList().apply { set(idx, reg.copy(customOcrIntervalMs = v)) })
            },
            label = { Text("Region Custom OCR Interval (ms, optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )
        }
      }
      item { Spacer(Modifier.height(16.dp)) }
    }
  }
}
