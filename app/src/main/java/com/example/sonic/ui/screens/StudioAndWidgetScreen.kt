package com.example.sonic.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.sonic.core.ButtonShapeStyle
import com.example.sonic.core.DashboardNavStyle
import com.example.sonic.core.FloatingControlItem
import com.example.sonic.core.FloatingWidgetConfig
import com.example.sonic.core.FloatingWidgetShape
import com.example.sonic.core.StudioFontFamily
import com.example.sonic.core.StudioThemeConfig
import com.example.sonic.core.ThemePreset
import com.example.sonic.database.SonicRepository
import com.example.sonic.ui.components.JsonTransferDialog
import com.example.sonic.ui.components.SonicCard
import com.example.sonic.ui.components.SonicOutlinedButton
import com.example.sonic.ui.components.SonicPrimaryButton
import com.example.sonic.ui.components.SonicSectionHeader
import com.example.ui.theme.LocalStudioThemeConfig
import com.example.ui.theme.SonicStudioTheme
import kotlinx.coroutines.launch

private val STUDIO_COLOR_PALETTE = listOf(
  0xFF00E5FF, 0xFF00E676, 0xFF38BDF8, 0xFFFFB300,
  0xFFEF4444, 0xFFA855F7, 0xFFF43F5E, 0xFF10B981,
  0xFF0A0F1C, 0xFF000000, 0xFF131B2E, 0xFF1C2028,
  0xFFF8FAFC, 0xFFFFFFFF, 0xFFF1F5F9, 0xFF0F172A,
  0xFF28354F, 0xFF475569, 0xFFCBD5E1, 0xFF0284C7
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FloatingWidgetSettingsScreen(
  config: FloatingWidgetConfig,
  overlayGranted: Boolean,
  onSaveConfig: (FloatingWidgetConfig) -> Unit
) {
  val studio = LocalStudioThemeConfig.current
  val context = LocalContext.current

  Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier.fillMaxSize().widthIn(max = 840.dp),
      contentPadding = PaddingValues(studio.screenPaddingDp.dp),
      verticalArrangement = Arrangement.spacedBy(studio.cardSpacingDp.dp)
    ) {
      item {
        SonicCard {
          SonicSectionHeader("Floating Control Overlay", "Movable, customizable system overlay widget", Icons.Default.PictureInPictureAlt)
          if (!overlayGranted) {
            Text(
              "Display-over-other-apps permission is required to show the floating panel outside Sonic Auto Clicker Max.",
              style = MaterialTheme.typography.bodyMedium,
              color = Color(0xFFFBBF24)
            )
            SonicPrimaryButton("Grant Overlay Permission", {
              val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
              context.startActivity(intent)
            }, modifier = Modifier.fillMaxWidth())
          }
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Enable Floating Control Panel", style = MaterialTheme.typography.titleMedium)
            Switch(
              checked = config.enabled,
              onCheckedChange = { onSaveConfig(config.copy(enabled = it)) }
            )
          }
        }
      }

      // Live Floating Overlay Preview
      item {
        SonicCard {
          Text("Live Floating Panel Preview", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
          val shapeCorner = when (config.shape) {
            FloatingWidgetShape.PILL -> 28.dp
            FloatingWidgetShape.ROUNDED_PANEL -> 16.dp
            FloatingWidgetShape.CIRCLE -> 64.dp
            FloatingWidgetShape.SQUARE -> 4.dp
          }
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .background(Color(0xFF060B13), RoundedCornerShape(12.dp))
              .padding(18.dp),
            contentAlignment = Alignment.Center
          ) {
            Column(
              modifier = Modifier
                .alpha(config.opacity.coerceIn(0.35f, 1.0f))
                .background(Color(config.colorHex), RoundedCornerShape(shapeCorner))
                .border(1.5.dp, Color(config.accentHex), RoundedCornerShape(shapeCorner))
                .padding((12 * config.sizeScale).dp),
              verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
              val glyph = when (config.iconVariant) { 1 -> "⌖"; 2 -> "◈"; else -> "⚡" }
              Text("$glyph SONIC OVERLAY", color = Color(config.accentHex), fontWeight = FontWeight.Bold)
              if (FloatingControlItem.PROFILE_BADGE in config.visibleControls) {
                Text("Ola Fare Monitor", color = Color.White, style = MaterialTheme.typography.bodyMedium)
              }
              if (FloatingControlItem.OCR_INTERVAL in config.visibleControls) {
                Text("OCR: 200ms • Hybrid", color = Color(0xFFCBD5E1), style = MaterialTheme.typography.labelSmall)
              }
              Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (FloatingControlItem.MASTER_TOGGLE in config.visibleControls) {
                  Box(Modifier.background(Color(0xFF00E676), RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 4.dp)) {
                    Text("MASTER", color = Color.Black, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                  }
                }
                if (FloatingControlItem.EMERGENCY_STOP in config.visibleControls) {
                  Box(Modifier.background(Color(0xFFDC2626), RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 4.dp)) {
                    Text("E-STOP", color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                  }
                }
              }
            }
          }
        }
      }

      item {
        SonicCard {
          Text("Shape & Icon Style", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FloatingWidgetShape.entries.forEach { sh ->
              FilterChip(selected = config.shape == sh, onClick = { onSaveConfig(config.copy(shape = sh)) }, label = { Text(sh.label) })
            }
          }
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0 to "⚡ Bolt", 1 to "⌖ Reticle", 2 to "◈ Matrix").forEach { (idx, label) ->
              FilterChip(selected = config.iconVariant == idx, onClick = { onSaveConfig(config.copy(iconVariant = idx)) }, label = { Text(label) })
            }
          }
          Text("Size Scale: ${(config.sizeScale * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
          Slider(value = config.sizeScale, onValueChange = { onSaveConfig(config.copy(sizeScale = it)) }, valueRange = 0.75f..1.4f)
          Text("Opacity: ${(config.opacity * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
          Slider(value = config.opacity, onValueChange = { onSaveConfig(config.copy(opacity = it)) }, valueRange = 0.35f..1.0f)

          Text("Background Color", style = MaterialTheme.typography.labelMedium)
          ColorSwatchRow(selectedHex = config.colorHex) { hex -> onSaveConfig(config.copy(colorHex = hex)) }
          Text("Accent / Border Color", style = MaterialTheme.typography.labelMedium)
          ColorSwatchRow(selectedHex = config.accentHex) { hex -> onSaveConfig(config.copy(accentHex = hex)) }

          Text("Visible Overlay Controls", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
          FloatingControlItem.entries.forEach { ctrl ->
            val checked = ctrl in config.visibleControls
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
              Checkbox(
                checked = checked,
                onCheckedChange = { inc ->
                  val next = if (inc) (config.visibleControls + ctrl).distinct() else config.visibleControls - ctrl
                  onSaveConfig(config.copy(visibleControls = next))
                }
              )
              Text(ctrl.label, style = MaterialTheme.typography.bodyLarge)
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
fun CustomizationStudioScreen(
  activeConfig: StudioThemeConfig,
  savedPresets: List<StudioThemeConfig>,
  onApplyConfig: (StudioThemeConfig) -> Unit,
  onSaveAsPreset: (StudioThemeConfig, String) -> Unit,
  onResetDefault: () -> Unit,
  onExportTheme: suspend () -> String,
  onImportTheme: (String) -> Unit
) {
  val scope = rememberCoroutineScope()
  // Live draft state so users see live preview BEFORE applying!
  var draft by remember(activeConfig) { mutableStateOf(activeConfig) }
  var activeColorSlot by remember { mutableStateOf("Primary") }
  var showSaveDialog by remember { mutableStateOf(false) }
  var jsonDialogPayload by remember { mutableStateOf<String?>(null) }

  val colorSlots = listOf(
    "Primary", "Secondary", "Background", "Surface", "Text",
    "Button", "Border", "Toggle ON", "Toggle OFF", "Accent",
    "Floating", "Chart 1", "Chart 2"
  )

  fun selectedHexForSlot(slot: String): Long = when (slot) {
    "Primary" -> draft.primaryHex
    "Secondary" -> draft.secondaryHex
    "Background" -> draft.backgroundHex
    "Surface" -> draft.surfaceHex
    "Text" -> draft.textHex
    "Button" -> draft.buttonHex
    "Border" -> draft.borderHex
    "Toggle ON" -> draft.toggleOnHex
    "Toggle OFF" -> draft.toggleOffHex
    "Accent" -> draft.accentHex
    "Floating" -> draft.floatingWidgetHex
    "Chart 1" -> draft.chartPrimaryHex
    else -> draft.chartSecondaryHex
  }

  fun updateSlotColor(slot: String, hex: Long): StudioThemeConfig = when (slot) {
    "Primary" -> draft.copy(primaryHex = hex, preset = ThemePreset.CUSTOM)
    "Secondary" -> draft.copy(secondaryHex = hex, preset = ThemePreset.CUSTOM)
    "Background" -> draft.copy(backgroundHex = hex, preset = ThemePreset.CUSTOM)
    "Surface" -> draft.copy(surfaceHex = hex, preset = ThemePreset.CUSTOM)
    "Text" -> draft.copy(textHex = hex, preset = ThemePreset.CUSTOM)
    "Button" -> draft.copy(buttonHex = hex, preset = ThemePreset.CUSTOM)
    "Border" -> draft.copy(borderHex = hex, preset = ThemePreset.CUSTOM)
    "Toggle ON" -> draft.copy(toggleOnHex = hex, preset = ThemePreset.CUSTOM)
    "Toggle OFF" -> draft.copy(toggleOffHex = hex, preset = ThemePreset.CUSTOM)
    "Accent" -> draft.copy(accentHex = hex, preset = ThemePreset.CUSTOM)
    "Floating" -> draft.copy(floatingWidgetHex = hex, preset = ThemePreset.CUSTOM)
    "Chart 1" -> draft.copy(chartPrimaryHex = hex, preset = ThemePreset.CUSTOM)
    else -> draft.copy(chartSecondaryHex = hex, preset = ThemePreset.CUSTOM)
  }

  Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier.fillMaxSize().widthIn(max = 840.dp),
      contentPadding = PaddingValues(activeConfig.screenPaddingDp.dp),
      verticalArrangement = Arrangement.spacedBy(activeConfig.cardSpacingDp.dp)
    ) {
      // Live Preview Card rendered inside its own SonicStudioTheme(draft)!
      item {
        SonicCard {
          SonicSectionHeader("UI Customization Studio", "Live Preview — Apply or Save when ready", Icons.Default.ColorLens)
          SonicStudioTheme(config = draft) {
            SonicCard {
              Text("Live Studio Preview (${draft.name})", style = MaterialTheme.typography.titleLarge)
              Text(
                "Sample telemetry & typography preview with ${draft.fontFamily.label} at ${(draft.fontSizeScale * 100).toInt()}% scale.",
                style = MaterialTheme.typography.bodyMedium
              )
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                SonicPrimaryButton("Primary Action", {}, modifier = Modifier.weight(1f))
                Switch(checked = true, onCheckedChange = {})
              }
            }
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SonicPrimaryButton("Apply Changes", { onApplyConfig(draft) }, modifier = Modifier.weight(1f), icon = Icons.Default.Save)
            SonicOutlinedButton("Save Preset", { showSaveDialog = true }, modifier = Modifier.weight(1f))
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SonicOutlinedButton("Export / Import", {
              scope.launch { jsonDialogPayload = onExportTheme() }
            }, modifier = Modifier.weight(1f), icon = Icons.Default.Upload)
            SonicOutlinedButton("Reset", {
              onResetDefault()
              draft = SonicRepository.defaultThemePresets().first()
            }, modifier = Modifier.weight(1f), icon = Icons.Default.RestartAlt)
          }
        }
      }

      // E. Themes & Presets
      item {
        SonicCard {
          Text("Themes & Saved Presets", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (SonicRepository.defaultThemePresets() + savedPresets).distinctBy { it.id }.forEach { preset ->
              FilterChip(
                selected = draft.id == preset.id,
                onClick = { draft = preset },
                label = { Text(preset.name) }
              )
            }
            FilterChip(
              selected = draft.preset == ThemePreset.MATERIAL_DYNAMIC,
              onClick = { draft = draft.copy(preset = ThemePreset.MATERIAL_DYNAMIC, name = "Material Dynamic") },
              label = { Text("Material Dynamic") }
            )
          }
        }
      }

      // A. Colors
      item {
        SonicCard {
          Text("A. Studio Colors (13 Slots)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            colorSlots.forEach { slot ->
              FilterChip(
                selected = activeColorSlot == slot,
                onClick = { activeColorSlot = slot },
                label = { Text(slot) }
              )
            }
          }
          ColorSwatchRow(selectedHex = selectedHexForSlot(activeColorSlot)) { hex ->
            draft = updateSlotColor(activeColorSlot, hex)
          }
        }
      }

      // B. Shapes
      item {
        SonicCard {
          Text("B. Shapes & Geometry", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ButtonShapeStyle.entries.forEach { st ->
              FilterChip(
                selected = draft.buttonShape == st,
                onClick = { draft = draft.copy(buttonShape = st) },
                label = { Text(st.label) }
              )
            }
          }
          Text("Corner Radius: ${draft.cornerRadiusDp.toInt()} dp")
          Slider(value = draft.cornerRadiusDp, onValueChange = { draft = draft.copy(cornerRadiusDp = it) }, valueRange = 4f..28f)
          Text("Border Thickness: ${String.format("%.1f", draft.borderThicknessDp)} dp")
          Slider(value = draft.borderThicknessDp, onValueChange = { draft = draft.copy(borderThicknessDp = it) }, valueRange = 0.5f..4f)
          Text("Button Height: ${draft.buttonHeightDp.toInt()} dp")
          Slider(value = draft.buttonHeightDp, onValueChange = { draft = draft.copy(buttonHeightDp = it) }, valueRange = 48f..64f)
          Text("Icon Size: ${draft.iconSizeDp.toInt()} dp")
          Slider(value = draft.iconSizeDp, onValueChange = { draft = draft.copy(iconSizeDp = it) }, valueRange = 16f..28f)
        }
      }

      // C. Typography
      item {
        SonicCard {
          Text("C. Typography", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StudioFontFamily.entries.forEach { ff ->
              FilterChip(
                selected = draft.fontFamily == ff,
                onClick = { draft = draft.copy(fontFamily = ff) },
                label = { Text(ff.label) }
              )
            }
          }
          Text("Font Scale: ${(draft.fontSizeScale * 100).toInt()}%")
          Slider(value = draft.fontSizeScale, onValueChange = { draft = draft.copy(fontSizeScale = it) }, valueRange = 0.85f..1.30f)
          Text("Line Spacing: ${String.format("%.2f", draft.lineSpacingMultiplier)}x")
          Slider(value = draft.lineSpacingMultiplier, onValueChange = { draft = draft.copy(lineSpacingMultiplier = it) }, valueRange = 1.0f..1.55f)
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Text("Bold Body")
              Switch(checked = draft.fontWeightBold, onCheckedChange = { draft = draft.copy(fontWeightBold = it) })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
              Text("Center Button Text")
              Switch(checked = draft.textAlignCenter, onCheckedChange = { draft = draft.copy(textAlignCenter = it) })
            }
          }
        }
      }

      // D. Layout & Card Arrangement
      item {
        SonicCard {
          Text("D. Dashboard Layout & Cards", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DashboardNavStyle.entries.forEach { nav ->
              FilterChip(
                selected = draft.navStyle == nav,
                onClick = { draft = draft.copy(navStyle = nav) },
                label = { Text(nav.label) }
              )
            }
          }
          Text("Card Spacing: ${draft.cardSpacingDp.toInt()} dp | Screen Padding: ${draft.screenPaddingDp.toInt()} dp")
          Slider(value = draft.cardSpacingDp, onValueChange = { draft = draft.copy(cardSpacingDp = it) }, valueRange = 6f..24f)
          Slider(value = draft.screenPaddingDp, onValueChange = { draft = draft.copy(screenPaddingDp = it) }, valueRange = 8f..24f)

          Text("Reorder, Hide & Resize Dashboard Cards", style = MaterialTheme.typography.labelMedium)
          val labels = mapOf(
            "hero_master" to "Hero & Master Switch",
            "telemetry_strip" to "Live Pipeline Telemetry",
            "quick_modules" to "Quick Module Launchers",
            "device_health" to "Adaptive Device Health",
            "recent_activity" to "Recent Activity Feed"
          )
          draft.cardOrder.forEachIndexed { idx, cardId ->
            val hidden = cardId in draft.hiddenCards
            val compact = cardId in draft.compactCards
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
              Checkbox(
                checked = !hidden,
                onCheckedChange = { show ->
                  val nextHidden = if (show) draft.hiddenCards - cardId else draft.hiddenCards + cardId
                  draft = draft.copy(hiddenCards = nextHidden.distinct())
                }
              )
              Text(labels[cardId] ?: cardId, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
              TextButton(onClick = {
                val nextCompact = if (compact) draft.compactCards - cardId else draft.compactCards + cardId
                draft = draft.copy(compactCards = nextCompact.distinct())
              }) {
                Text(if (compact) "Compact" else "Full")
              }
              IconButton(
                enabled = idx > 0,
                onClick = {
                  val list = draft.cardOrder.toMutableList()
                  val item = list.removeAt(idx)
                  list.add(idx - 1, item)
                  draft = draft.copy(cardOrder = list)
                }
              ) { Icon(Icons.Default.ArrowUpward, contentDescription = "Move card up") }
              IconButton(
                enabled = idx < draft.cardOrder.lastIndex,
                onClick = {
                  val list = draft.cardOrder.toMutableList()
                  val item = list.removeAt(idx)
                  list.add(idx + 1, item)
                  draft = draft.copy(cardOrder = list)
                }
              ) { Icon(Icons.Default.ArrowDownward, contentDescription = "Move card down") }
            }
          }
        }
      }
      item { Spacer(Modifier.height(16.dp)) }
    }
  }

  if (showSaveDialog) {
    var presetName by remember { mutableStateOf("My Studio Theme") }
    AlertDialog(
      onDismissRequest = { showSaveDialog = false },
      title = { Text("Save Theme Preset") },
      text = { OutlinedTextField(value = presetName, onValueChange = { presetName = it }, label = { Text("Theme Name") }, singleLine = true) },
      confirmButton = {
        Button(onClick = {
          onSaveAsPreset(draft, presetName)
          showSaveDialog = false
        }) { Text("Save") }
      },
      dismissButton = { TextButton(onClick = { showSaveDialog = false }) { Text("Cancel") } }
    )
  }

  jsonDialogPayload?.let { payload ->
    JsonTransferDialog(
      title = "Theme Export & Import",
      initialJson = payload,
      onDismiss = { jsonDialogPayload = null },
      onImport = onImportTheme
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorSwatchRow(
  selectedHex: Long,
  onPick: (Long) -> Unit
) {
  FlowRow(
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp)
  ) {
    STUDIO_COLOR_PALETTE.forEach { hex ->
      val selected = hex == selectedHex
      Box(
        modifier = Modifier
          .size(34.dp)
          .clip(CircleShape)
          .background(Color(hex))
          .border(if (selected) 3.dp else 1.dp, if (selected) Color.White else Color.Gray.copy(alpha = 0.5f), CircleShape)
          .clickable { onPick(hex) }
      )
    }
  }
}
