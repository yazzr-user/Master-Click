package com.example.sonic.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Rule
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.sonic.core.AutomationProfile
import com.example.sonic.core.AutomationRunState
import com.example.sonic.core.DeviceCapabilities
import com.example.sonic.core.TelemetrySnapshot
import com.example.sonic.database.ActivityLogEntity
import com.example.sonic.ui.SonicRoute
import com.example.sonic.ui.components.MetricPill
import com.example.sonic.ui.components.SonicCard
import com.example.sonic.ui.components.SonicOutlinedButton
import com.example.sonic.ui.components.SonicPrimaryButton
import com.example.sonic.ui.components.SonicSectionHeader
import com.example.ui.theme.LocalStudioThemeConfig

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
  telemetry: TelemetrySnapshot,
  capabilities: DeviceCapabilities,
  activeProfile: AutomationProfile?,
  recentLogs: List<ActivityLogEntity>,
  onToggleMaster: (Boolean) -> Unit,
  onStart: () -> Unit,
  onPause: () -> Unit,
  onResume: () -> Unit,
  onEmergencyStop: () -> Unit,
  onApprovePending: () -> Unit,
  onRejectPending: () -> Unit,
  onNavigate: (SonicRoute) -> Unit
) {
  val studio = LocalStudioThemeConfig.current
  val visibleOrder = studio.cardOrder.filterNot { it in studio.hiddenCards }

  Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .widthIn(max = 840.dp),
      contentPadding = PaddingValues(studio.screenPaddingDp.dp),
      verticalArrangement = Arrangement.spacedBy(studio.cardSpacingDp.dp)
    ) {
      // Pending Consequential Action Gate Banner
      telemetry.pendingConfirmation?.let { pending ->
        item(key = "pending_confirm") {
          SonicCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Icon(Icons.Default.Warning, contentDescription = null, tint = Color(0xFFFACC15))
              Text("Action Confirmation Required", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            Text(
              "Profile requests approval for '${pending.actionName}' on ${pending.targetApp} (${pending.matchedSummary}).",
              style = MaterialTheme.typography.bodyMedium
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              SonicPrimaryButton("Approve Click", onApprovePending, modifier = Modifier.weight(1f), testTag = "approve_pending_btn")
              SonicOutlinedButton("Deny", onRejectPending, modifier = Modifier.weight(1f), testTag = "reject_pending_btn")
            }
          }
        }
      }

      items(visibleOrder, key = { it }) { cardId ->
        val isCompact = cardId in studio.compactCards
        when (cardId) {
          "hero_master" -> HeroMasterCard(
            telemetry = telemetry,
            activeProfile = activeProfile,
            compact = isCompact,
            onToggleMaster = onToggleMaster,
            onStart = onStart,
            onPause = onPause,
            onResume = onResume,
            onEmergencyStop = onEmergencyStop
          )
          "telemetry_strip" -> TelemetryStripCard(telemetry, compact = isCompact, onNavigate = onNavigate)
          "quick_modules" -> QuickModulesCard(compact = isCompact, onNavigate = onNavigate)
          "device_health" -> DeviceHealthCard(capabilities, telemetry, compact = isCompact, onNavigate = onNavigate)
          "recent_activity" -> RecentActivityCard(recentLogs, compact = isCompact, onNavigate = onNavigate)
        }
      }
      item { Spacer(Modifier.height(16.dp)) }
    }
  }
}

@Composable
private fun HeroMasterCard(
  telemetry: TelemetrySnapshot,
  activeProfile: AutomationProfile?,
  compact: Boolean,
  onToggleMaster: (Boolean) -> Unit,
  onStart: () -> Unit,
  onPause: () -> Unit,
  onResume: () -> Unit,
  onEmergencyStop: () -> Unit
) {
  val studio = LocalStudioThemeConfig.current
  val toggleOnColor = Color(studio.toggleOnHex)
  val toggleOffColor = Color(studio.toggleOffHex)

  SonicCard(compact = compact) {
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(if (compact) 118.dp else 148.dp)
        .clip(RoundedCornerShape(14.dp))
    ) {
      Image(
        painter = painterResource(id = R.drawable.img_sonic_hero),
        contentDescription = "Sonic Auto Clicker Max engine visualization",
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize()
      )
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(
            Brush.horizontalGradient(
              listOf(
                Color(0xEE080D18),
                Color(0xAA080D18),
                Color(0x33080D18)
              )
            )
          )
          .padding(14.dp)
      ) {
        Column(
          modifier = Modifier.align(Alignment.CenterStart).fillMaxWidth(0.74f),
          verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
          Text(
            "SONIC AUTO CLICKER MAX",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary
          )
          Text(
            text = if (telemetry.masterSwitchOn) telemetry.runState.label else "MASTER OFF — SAFE",
            style = MaterialTheme.typography.headlineSmall,
            color = Color.White
          )
          Text(
            text = "Profile: ${activeProfile?.name ?: "None"} • ${telemetry.activeDetectionMode.displayName}",
            style = MaterialTheme.typography.bodyMedium,
            color = Color(0xFFCBD5E1)
          )
        }
        Switch(
          checked = telemetry.masterSwitchOn,
          onCheckedChange = onToggleMaster,
          colors = SwitchDefaults.colors(
            checkedThumbColor = Color.White,
            checkedTrackColor = toggleOnColor,
            uncheckedTrackColor = toggleOffColor
          ),
          modifier = Modifier
            .align(Alignment.TopEnd)
            .testTag("master_switch")
        )
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      val running = telemetry.runState == AutomationRunState.RUNNING || telemetry.runState == AutomationRunState.IDLE_ARMED
      val paused = telemetry.runState == AutomationRunState.PAUSED
      SonicPrimaryButton(
        text = if (running) "Running" else "Start",
        icon = Icons.Default.PlayArrow,
        enabled = !running,
        onClick = onStart,
        modifier = Modifier.weight(1f),
        testTag = "dashboard_start_btn"
      )
      SonicOutlinedButton(
        text = if (paused) "Resume" else "Pause",
        icon = Icons.Default.Pause,
        onClick = { if (paused) onResume() else onPause() },
        modifier = Modifier.weight(1f),
        testTag = "dashboard_pause_btn"
      )
      Button(
        onClick = onEmergencyStop,
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626), contentColor = Color.White),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
          .weight(1f)
          .height(studio.buttonHeightDp.coerceIn(48f, 64f).dp)
          .testTag("emergency_stop_btn")
      ) {
        Icon(Icons.Default.Stop, contentDescription = "Emergency Stop", modifier = Modifier.size(18.dp))
        Text(" E-STOP", fontWeight = FontWeight.Bold)
      }
    }
  }
}

@Composable
private fun TelemetryStripCard(
  telemetry: TelemetrySnapshot,
  compact: Boolean,
  onNavigate: (SonicRoute) -> Unit
) {
  SonicCard(compact = compact, onClick = { onNavigate(SonicRoute.LiveMonitor) }) {
    SonicSectionHeader(
      title = "Live Pipeline Telemetry",
      subtitle = telemetry.currentWorkflowStep,
      icon = Icons.Default.MonitorHeart
    )
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      MetricPill("Req / Act", "${telemetry.requestedIntervalMs}/${telemetry.actualAchievedIntervalMs}ms", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
      MetricPill("OCR / Cap", "${telemetry.ocrDurationMs}/${telemetry.captureDurationMs}ms", MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
      MetricPill("RAM", "${telemetry.ramUsedMb} MB", MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
    }
    telemetry.performanceWarning?.let { warn ->
      Text(
        "⚠ $warn",
        style = MaterialTheme.typography.labelSmall,
        color = Color(0xFFFBBF24)
      )
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickModulesCard(
  compact: Boolean,
  onNavigate: (SonicRoute) -> Unit
) {
  SonicCard(compact = compact) {
    SonicSectionHeader("All Automation Modules", "Tap any studio or engine module", Icons.Default.Apps)
    val modules = listOf(
      Triple("Profiles & Apps", Icons.Default.Build, SonicRoute.Profiles),
      Triple("Conditions", Icons.Default.Rule, SonicRoute.ConditionBuilder),
      Triple("OCR Interval", Icons.Default.Speed, SonicRoute.OcrController),
      Triple("Screen Regions", Icons.Default.CropFree, SonicRoute.RegionSelector),
      Triple("Cost Simulator", Icons.Default.Analytics, SonicRoute.CostSimulator),
      Triple("Benchmark", Icons.Default.Memory, SonicRoute.DeviceBenchmark),
      Triple("Floating Overlay", Icons.Default.PictureInPictureAlt, SonicRoute.FloatingWidget),
      Triple("UI Studio", Icons.Default.ColorLens, SonicRoute.CustomizationStudio),
      Triple("Live Monitor", Icons.Default.MonitorHeart, SonicRoute.LiveMonitor),
      Triple("Activity Logs", Icons.Default.History, SonicRoute.ActivityHistory),
      Triple("Permissions", Icons.Default.Security, SonicRoute.Permissions),
      Triple("Device & Modes", Icons.Default.Tune, SonicRoute.AdvancedSettings)
    )
    FlowRow(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
      modules.forEach { (label, icon, route) ->
        AssistChip(
          onClick = { onNavigate(route) },
          label = { Text(label, style = MaterialTheme.typography.labelMedium) },
          leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
          colors = AssistChipDefaults.assistChipColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
          ),
          modifier = Modifier.testTag("quick_mod_${route::class.simpleName}")
        )
      }
    }
  }
}

@Composable
private fun DeviceHealthCard(
  caps: DeviceCapabilities,
  telemetry: TelemetrySnapshot,
  compact: Boolean,
  onNavigate: (SonicRoute) -> Unit
) {
  SonicCard(compact = compact, onClick = { onNavigate(SonicRoute.AdvancedSettings) }) {
    SonicSectionHeader(
      title = "Adaptive Device Engine",
      subtitle = "${caps.deviceName} • ${caps.performanceTier.label}",
      icon = Icons.Default.Memory
    )
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      MetricPill("Physical RAM", "${caps.availableRamMb}/${caps.totalPhysicalRamMb}MB", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
      MetricPill("Battery", "${caps.batteryLevelPercent}% ${caps.batteryTempCelsius?.let { "${it}°C" } ?: ""}", MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
      MetricPill("Thermal", telemetry.thermalStatusLabel, MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
    }
    Text(
      "Recommended: ${caps.recommendedMode.displayName} • ${caps.recommendedOptMode.displayName} • Scale ${caps.recommendedOcrScale}x",
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant
    )
  }
}

@Composable
private fun RecentActivityCard(
  logs: List<ActivityLogEntity>,
  compact: Boolean,
  onNavigate: (SonicRoute) -> Unit
) {
  SonicCard(compact = compact, onClick = { onNavigate(SonicRoute.ActivityHistory) }) {
    SonicSectionHeader("Recent Activity Feed", "${logs.size} recorded entries", Icons.Default.History)
    if (logs.isEmpty()) {
      Text(
        "No automation events recorded yet. Arm a profile or run Test Mode.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
      )
    } else {
      logs.take(4).forEach { log ->
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text(
            "[${log.level}] ${log.message}",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
            maxLines = 1
          )
          if (log.latencyMs > 0) {
            Text("${log.latencyMs}ms", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
          }
        }
      }
    }
  }
}
