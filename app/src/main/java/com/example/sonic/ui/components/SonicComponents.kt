package com.example.sonic.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.sonic.core.ButtonShapeStyle
import com.example.sonic.simulator.ModeSimulationResult
import com.example.ui.theme.LocalStudioThemeConfig

@Composable
fun SonicCard(
  modifier: Modifier = Modifier,
  compact: Boolean = false,
  onClick: (() -> Unit)? = null,
  content: @Composable ColumnScope.() -> Unit
) {
  val studio = LocalStudioThemeConfig.current
  val corner = studio.cornerRadiusDp.coerceIn(4f, 28f).dp
  val shape = RoundedCornerShape(corner)
  val borderStroke = BorderStroke(
    width = studio.borderThicknessDp.coerceIn(0.5f, 4f).dp,
    color = Color(studio.borderHex)
  )
  val cardModifier = modifier
    .fillMaxWidth()
    .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)

  Card(
    modifier = cardModifier,
    shape = shape,
    colors = CardDefaults.cardColors(
      containerColor = MaterialTheme.colorScheme.surface
    ),
    border = borderStroke,
    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(if (compact) 12.dp else 16.dp),
      verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 10.dp),
      content = content
    )
  }
}

@Composable
fun SonicPrimaryButton(
  text: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  icon: ImageVector? = null,
  enabled: Boolean = true,
  containerColor: Color? = null,
  contentColor: Color? = null,
  testTag: String? = null
) {
  val studio = LocalStudioThemeConfig.current
  val radius = when (studio.buttonShape) {
    ButtonShapeStyle.SQUARE -> 4.dp
    ButtonShapeStyle.ROUNDED -> studio.cornerRadiusDp.coerceIn(6f, 24f).dp
    ButtonShapeStyle.CIRCULAR -> 50.dp
  }
  val h = studio.buttonHeightDp.coerceIn(48f, 64f).dp
  Button(
    onClick = onClick,
    enabled = enabled,
    shape = RoundedCornerShape(radius),
    colors = ButtonDefaults.buttonColors(
      containerColor = containerColor ?: Color(studio.buttonHex),
      contentColor = contentColor ?: MaterialTheme.colorScheme.onPrimary
    ),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
    modifier = modifier
      .heightIn(min = h)
      .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
  ) {
    if (icon != null) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        modifier = Modifier.size(studio.iconSizeDp.coerceIn(16f, 28f).dp)
      )
      Spacer(Modifier.width(8.dp))
    }
    Text(
      text = text,
      style = MaterialTheme.typography.titleMedium,
      textAlign = if (studio.textAlignCenter) TextAlign.Center else TextAlign.Start,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis
    )
  }
}

@Composable
fun SonicOutlinedButton(
  text: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  icon: ImageVector? = null,
  testTag: String? = null
) {
  val studio = LocalStudioThemeConfig.current
  val radius = when (studio.buttonShape) {
    ButtonShapeStyle.SQUARE -> 4.dp
    ButtonShapeStyle.ROUNDED -> studio.cornerRadiusDp.coerceIn(6f, 24f).dp
    ButtonShapeStyle.CIRCULAR -> 50.dp
  }
  OutlinedButton(
    onClick = onClick,
    shape = RoundedCornerShape(radius),
    border = BorderStroke(studio.borderThicknessDp.coerceIn(1f, 3f).dp, Color(studio.borderHex)),
    modifier = modifier
      .heightIn(min = 48.dp)
      .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
  ) {
    if (icon != null) {
      Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
      Spacer(Modifier.width(6.dp))
    }
    Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

@Composable
fun SonicSectionHeader(
  title: String,
  subtitle: String? = null,
  icon: ImageVector? = null,
  trailing: @Composable (() -> Unit)? = null
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween
  ) {
    Row(
      modifier = Modifier.weight(1f),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      if (icon != null) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(22.dp)
        )
      }
      Column {
        Text(
          text = title,
          style = MaterialTheme.typography.titleLarge,
          color = MaterialTheme.colorScheme.onBackground
        )
        if (!subtitle.isNullOrBlank()) {
          Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      }
    }
    if (trailing != null) trailing()
  }
}

@Composable
fun MetricPill(
  label: String,
  value: String,
  accentColor: Color = MaterialTheme.colorScheme.primary,
  modifier: Modifier = Modifier
) {
  Column(
    modifier = modifier
      .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
      .border(1.dp, accentColor.copy(alpha = 0.28f), RoundedCornerShape(12.dp))
      .padding(horizontal = 12.dp, vertical = 8.dp)
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis
    )
    Text(
      text = value,
      style = MaterialTheme.typography.titleMedium,
      fontWeight = FontWeight.Bold,
      color = accentColor,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis
    )
  }
}

@Composable
fun ModeComparisonChart(
  results: List<ModeSimulationResult>,
  modifier: Modifier = Modifier
) {
  val studio = LocalStudioThemeConfig.current
  val primaryChart = Color(studio.chartPrimaryHex)
  val secondaryChart = Color(studio.chartSecondaryHex)

  if (results.isEmpty()) return

  Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(10.dp).background(primaryChart, RoundedCornerShape(2.dp)))
        Text("Addl. Battery %/hr", style = MaterialTheme.typography.labelSmall)
      }
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(10.dp).background(secondaryChart, RoundedCornerShape(2.dp)))
        Text("Est. CPU Load %", style = MaterialTheme.typography.labelSmall)
      }
    }

    val maxBattery = results.maxOf { it.battery.additionalDrainPctPerHr }.coerceAtLeast(10f)
    val maxCpu = results.maxOf { it.cpu.estimatedCpuLoadPct }.coerceAtLeast(40f)

    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(148.dp)
        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
        .padding(12.dp)
    ) {
      val groupW = size.width / results.size.coerceAtLeast(1)
      val barW = (groupW * 0.28f).coerceAtMost(36f)
      val chartH = size.height - 8f

      results.forEachIndexed { idx, res ->
        val cx = idx * groupW + groupW * 0.5f
        val batRatio = (res.battery.additionalDrainPctPerHr / maxBattery).coerceIn(0.05f, 1f)
        val cpuRatio = (res.cpu.estimatedCpuLoadPct / maxCpu).coerceIn(0.05f, 1f)

        val batH = chartH * batRatio
        val cpuH = chartH * cpuRatio

        drawRect(
          color = primaryChart,
          topLeft = Offset(cx - barW - 4f, chartH - batH),
          size = Size(barW, batH)
        )
        drawRect(
          color = secondaryChart,
          topLeft = Offset(cx + 4f, chartH - cpuH),
          size = Size(barW, cpuH)
        )
      }
    }

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
      results.forEach { res ->
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Text(res.mode.shortName, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
          Text(
            "${String.format("%.1f", res.battery.additionalDrainPctPerHr)}%/h • ${res.cpu.estimatedCpuLoadPct.toInt()}%",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      }
    }
  }
}

@Composable
fun JsonTransferDialog(
  title: String,
  initialJson: String,
  onDismiss: () -> Unit,
  onImport: (String) -> Unit
) {
  var text by remember(initialJson) { mutableStateOf(initialJson) }
  val clipboard = LocalClipboardManager.current

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          "Copy exported JSON or paste a valid JSON payload to import.",
          style = MaterialTheme.typography.bodyMedium
        )
        OutlinedTextField(
          value = text,
          onValueChange = { text = it },
          modifier = Modifier
            .fillMaxWidth()
            .height(210.dp),
          textStyle = MaterialTheme.typography.labelSmall
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          TextButton(onClick = { clipboard.setText(AnnotatedString(text)) }) {
            Text("Copy JSON")
          }
          TextButton(onClick = { text = clipboard.getText()?.text ?: text }) {
            Text("Paste Clipboard")
          }
        }
      }
    },
    confirmButton = {
      Button(onClick = {
        onImport(text)
        onDismiss()
      }) {
        Text("Import")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Close") }
    }
  )
}
