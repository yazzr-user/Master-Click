package com.example.sonic.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.sonic.core.AutomationProfile
import com.example.sonic.core.DeviceCapabilities
import com.example.sonic.core.NotificationAlertConfig
import com.example.sonic.core.OptimizationMode
import com.example.sonic.core.TelemetrySnapshot
import com.example.sonic.ui.components.JsonTransferDialog
import com.example.sonic.ui.components.MetricPill
import com.example.sonic.ui.components.SonicCard
import com.example.sonic.ui.components.SonicOutlinedButton
import com.example.sonic.ui.components.SonicPrimaryButton
import com.example.sonic.ui.components.SonicSectionHeader
import com.example.ui.theme.LocalStudioThemeConfig
import kotlinx.coroutines.launch

@Composable
fun PermissionsScreen(
  telemetry: TelemetrySnapshot,
  onRequestMediaProjection: () -> Unit,
  onRefreshStatus: () -> Unit
) {
  val studio = LocalStudioThemeConfig.current
  val context = LocalContext.current

  val notifPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission()
  ) {
    onRefreshStatus()
  }

  Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier.fillMaxSize().widthIn(max = 840.dp),
      contentPadding = PaddingValues(studio.screenPaddingDp.dp),
      verticalArrangement = Arrangement.spacedBy(studio.cardSpacingDp.dp)
    ) {
      item {
        SonicCard {
          SonicSectionHeader("Permissions & Android Compliance", "Transparent user-consented permissions; zero root required", Icons.Default.Security, trailing = {
            SonicOutlinedButton("Refresh", onRefreshStatus)
          })
          Text(
            "Sonic Auto Clicker Max never bypasses FLAG_SECURE, app authentication, or payment confirmation.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      }

      item {
        PermissionItemCard(
          title = "1. Accessibility Service",
          description = "Reads UI node hierarchy inside selected target apps and performs ACTION_CLICK or permitted gestures.",
          granted = telemetry.accessibilityReady,
          buttonLabel = if (telemetry.accessibilityReady) "Manage in Settings" else "Enable Accessibility",
          onClick = {
            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
          }
        )
      }

      item {
        PermissionItemCard(
          title = "2. MediaProjection Screen Capture (OCR)",
          description = "Required only for OCR Only / Hybrid / Smart Adaptive when Accessibility text is unavailable.",
          granted = telemetry.mediaProjectionReady,
          buttonLabel = if (telemetry.mediaProjectionReady) "Re-authorize Capture" else "Grant Screen Capture",
          onClick = onRequestMediaProjection
        )
      }

      item {
        PermissionItemCard(
          title = "3. Floating Control Overlay",
          description = "Displays your customizable floating Start/Stop/Emergency Stop control widget over target apps.",
          granted = telemetry.overlayReady,
          buttonLabel = if (telemetry.overlayReady) "Configure Overlay" else "Allow Display Over Apps",
          onClick = {
            context.startActivity(
              Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
            )
          }
        )
      }

      item {
        PermissionItemCard(
          title = "4. Notifications & Active Indicator",
          description = "Shows persistent automation indicator and condition/thermal alerts on Android 13+.",
          granted = telemetry.notificationReady,
          buttonLabel = if (telemetry.notificationReady) "Notification Settings" else "Allow Notifications",
          onClick = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !telemetry.notificationReady) {
              notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
              val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
              }
              context.startActivity(intent)
            }
          }
        )
      }
      item { Spacer(Modifier.height(16.dp)) }
    }
  }
}

@Composable
private fun PermissionItemCard(
  title: String,
  description: String,
  granted: Boolean,
  buttonLabel: String,
  onClick: () -> Unit
) {
  SonicCard {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
      Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
      Text(
        text = if (granted) "GRANTED" else "REQUIRED",
        style = MaterialTheme.typography.labelMedium,
        color = if (granted) Color(0xFF00E676) else Color(0xFFFBBF24),
        fontWeight = FontWeight.Bold
      )
    }
    Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    SonicPrimaryButton(buttonLabel, onClick, modifier = Modifier.fillMaxWidth())
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdvancedSettingsScreen(
  capabilities: DeviceCapabilities,
  activeProfile: AutomationProfile?,
  manualOverrideEnabled: Boolean,
  manualOcrScale: Float,
  notifConfig: NotificationAlertConfig,
  onUpdateOptimizationMode: (OptimizationMode) -> Unit,
  onSetDeviceOverride: (Boolean, Float) -> Unit,
  onSaveNotifConfig: (NotificationAlertConfig) -> Unit,
  onRefreshHardware: () -> Unit,
  onExportDiagnostics: suspend () -> String
) {
  val studio = LocalStudioThemeConfig.current
  val scope = rememberCoroutineScope()
  var diagPayload by remember { mutableStateOf<String?>(null) }

  Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier.fillMaxSize().widthIn(max = 840.dp),
      contentPadding = PaddingValues(studio.screenPaddingDp.dp),
      verticalArrangement = Arrangement.spacedBy(studio.cardSpacingDp.dp)
    ) {
      item {
        SonicCard {
          SonicSectionHeader("Device Capability Manager", "Universal adaptive engine (Physical RAM only)", Icons.Default.Tune, trailing = {
            SonicOutlinedButton("Rescan", onRefreshHardware)
          })
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricPill("Model", capabilities.model, MaterialTheme.colorScheme.primary, Modifier.weight(1f))
            MetricPill("Android", "${capabilities.androidVersionRelease} (API ${capabilities.sdkInt})", MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
          }
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricPill("Physical RAM", "${capabilities.availableRamMb}/${capabilities.totalPhysicalRamMb} MB", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
            MetricPill("CPU / SoC", "${capabilities.cpuCores} cores • ${capabilities.socModel}", MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
          }
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricPill("Display", "${capabilities.screenWidthPx}x${capabilities.screenHeightPx} (${capabilities.densityDpi}dpi)", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
            MetricPill("Thermal", capabilities.thermalStatusLabel, MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
          }
          Text(
            "Detected Tier: ${capabilities.performanceTier.label} • Virtual/zRAM swap is never counted as physical RAM.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      }

      item {
        SonicCard {
          SonicSectionHeader("Resource Optimization Mode", "Profile: ${activeProfile?.name ?: "Default"}", Icons.Default.Tune)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OptimizationMode.entries.forEach { mode ->
              FilterChip(
                selected = activeProfile?.optimizationMode == mode,
                onClick = { onUpdateOptimizationMode(mode) },
                label = { Text(mode.displayName) }
              )
            }
          }
          activeProfile?.optimizationMode?.let {
            Text(it.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }

          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
              Text("Manual Hardware Override", style = MaterialTheme.typography.titleMedium)
              Text("Bypass adaptive OCR scaling caps.", style = MaterialTheme.typography.bodyMedium)
            }
            Switch(checked = manualOverrideEnabled, onCheckedChange = { onSetDeviceOverride(it, manualOcrScale) })
          }
          if (manualOverrideEnabled) {
            Text("Manual OCR Resolution Scale: ${(manualOcrScale * 100).toInt()}%")
            Slider(value = manualOcrScale, onValueChange = { onSetDeviceOverride(true, it) }, valueRange = 0.35f..1.0f)
          }
        }
      }

      item {
        SonicCard {
          SonicSectionHeader("Notifications & Alert Studio", "Customize alerts, sound & vibration", Icons.Default.Notifications)
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Text("Sound")
              Switch(checked = notifConfig.soundEnabled, onCheckedChange = { onSaveNotifConfig(notifConfig.copy(soundEnabled = it)) })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
              Text("Vibration")
              Switch(checked = notifConfig.vibrationEnabled, onCheckedChange = { onSaveNotifConfig(notifConfig.copy(vibrationEnabled = it)) })
            }
          }
          Text("Vibration Duration: ${notifConfig.vibrationDurationMs}ms")
          Slider(
            value = notifConfig.vibrationDurationMs.toFloat(),
            onValueChange = { onSaveNotifConfig(notifConfig.copy(vibrationDurationMs = it.toLong())) },
            valueRange = 40f..500f
          )
          val toggles = listOf(
            Triple("Automation Started", notifConfig.onAutomationStarted) { v: Boolean -> notifConfig.copy(onAutomationStarted = v) },
            Triple("Automation Stopped", notifConfig.onAutomationStopped) { v: Boolean -> notifConfig.copy(onAutomationStopped = v) },
            Triple("Condition Matched", notifConfig.onConditionMatched) { v: Boolean -> notifConfig.copy(onConditionMatched = v) },
            Triple("Action Executed", notifConfig.onActionExecuted) { v: Boolean -> notifConfig.copy(onActionExecuted = v) },
            Triple("Action Failed", notifConfig.onActionFailed) { v: Boolean -> notifConfig.copy(onActionFailed = v) },
            Triple("OCR Unavailable", notifConfig.onOcrUnavailable) { v: Boolean -> notifConfig.copy(onOcrUnavailable = v) },
            Triple("Accessibility Unavailable", notifConfig.onAccessibilityUnavailable) { v: Boolean -> notifConfig.copy(onAccessibilityUnavailable = v) },
            Triple("Permission Revoked", notifConfig.onPermissionRevoked) { v: Boolean -> notifConfig.copy(onPermissionRevoked = v) },
            Triple("High CPU / RAM Warnings", notifConfig.onHighCpu) { v: Boolean -> notifConfig.copy(onHighCpu = v, onHighRam = v) },
            Triple("Battery / Thermal Warnings", notifConfig.onThermalWarning) { v: Boolean -> notifConfig.copy(onThermalWarning = v, onBatteryWarning = v) }
          )
          toggles.forEach { (label, checked, updater) ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
              Text(label, style = MaterialTheme.typography.bodyMedium)
              Switch(checked = checked, onCheckedChange = { onSaveNotifConfig(updater(it)) })
            }
          }
          SonicPrimaryButton(
            text = "Export Full Diagnostic Report",
            icon = Icons.Default.Upload,
            onClick = { scope.launch { diagPayload = onExportDiagnostics() } },
            modifier = Modifier.fillMaxWidth()
          )
        }
      }
      item { Spacer(Modifier.height(16.dp)) }
    }
  }

  diagPayload?.let { payload ->
    JsonTransferDialog(
      title = "Diagnostic Report",
      initialJson = payload,
      onDismiss = { diagPayload = null },
      onImport = {}
    )
  }
}
