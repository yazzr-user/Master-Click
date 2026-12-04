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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Rule
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.sonic.core.ActionConfig
import com.example.sonic.core.AutomationProfile
import com.example.sonic.core.ClickActionType
import com.example.sonic.core.ConditionGroup
import com.example.sonic.core.ConditionRule
import com.example.sonic.core.LogicalOperator
import com.example.sonic.core.TextMatchOperator
import com.example.sonic.core.WorkflowStepMode
import com.example.sonic.ui.components.SonicCard
import com.example.sonic.ui.components.SonicPrimaryButton
import com.example.sonic.ui.components.SonicSectionHeader
import com.example.ui.theme.LocalStudioThemeConfig
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConditionBuilderScreen(
  activeProfile: AutomationProfile?,
  onSaveConditionGroup: (ConditionGroup) -> Unit,
  onSaveActions: (List<ActionConfig>) -> Unit
) {
  val studio = LocalStudioThemeConfig.current
  if (activeProfile == null) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
      Text("Select or create an Automation Profile first.")
    }
    return
  }

  val group = activeProfile.conditionGroup
  val actions = activeProfile.actions

  Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier.fillMaxSize().widthIn(max = 840.dp),
      contentPadding = PaddingValues(studio.screenPaddingDp.dp),
      verticalArrangement = Arrangement.spacedBy(studio.cardSpacingDp.dp)
    ) {
      item {
        SonicCard {
          SonicSectionHeader(
            "Visual Condition Builder",
            "Profile: ${activeProfile.name} • Co-located Card Matching",
            Icons.Default.Rule
          )
          Text("Logical Operator", style = MaterialTheme.typography.labelMedium)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LogicalOperator.entries.forEach { op ->
              FilterChip(
                selected = group.logicalOperator == op,
                onClick = { onSaveConditionGroup(group.copy(logicalOperator = op)) },
                label = { Text(op.label) }
              )
            }
          }
          Text("Workflow Execution Mode", style = MaterialTheme.typography.labelMedium)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WorkflowStepMode.entries.forEach { wf ->
              FilterChip(
                selected = group.workflowMode == wf,
                onClick = { onSaveConditionGroup(group.copy(workflowMode = wf)) },
                label = { Text(wf.label) }
              )
            }
          }
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
              Text("Require Same Card / Container", style = MaterialTheme.typography.titleMedium)
              Text(
                "Prevents combining fare and location from unrelated cards on screen.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
            Switch(
              checked = group.requireSameContainer,
              onCheckedChange = { onSaveConditionGroup(group.copy(requireSameContainer = it)) }
            )
          }
          SonicPrimaryButton(
            text = "Add Condition Rule",
            icon = Icons.Default.Add,
            onClick = {
              val newRule = ConditionRule(
                id = "rule_${UUID.randomUUID().toString().take(6)}",
                name = "Condition ${group.rules.size + 1}",
                operator = TextMatchOperator.CONTAINS,
                targetValue = "Confirm"
              )
              onSaveConditionGroup(group.copy(rules = group.rules + newRule))
            },
            modifier = Modifier.fillMaxWidth(),
            testTag = "add_condition_rule_btn"
          )
        }
      }

      itemsIndexed(group.rules, key = { _, r -> r.id }) { idx, rule ->
        SonicCard {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Rule ${idx + 1}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically) {
              Switch(
                checked = rule.enabled,
                onCheckedChange = { checked ->
                  val updated = group.rules.toMutableList().apply { set(idx, rule.copy(enabled = checked)) }
                  onSaveConditionGroup(group.copy(rules = updated))
                }
              )
              IconButton(onClick = {
                val updated = group.rules.filterNot { it.id == rule.id }
                onSaveConditionGroup(group.copy(rules = updated))
              }) {
                Icon(Icons.Default.Delete, contentDescription = "Delete condition")
              }
            }
          }
          OutlinedTextField(
            value = rule.name,
            onValueChange = { v ->
              val updated = group.rules.toMutableList().apply { set(idx, rule.copy(name = v)) }
              onSaveConditionGroup(group.copy(rules = updated))
            },
            label = { Text("Rule Label") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TextMatchOperator.entries.forEach { op ->
              FilterChip(
                selected = rule.operator == op,
                onClick = {
                  val updated = group.rules.toMutableList().apply { set(idx, rule.copy(operator = op)) }
                  onSaveConditionGroup(group.copy(rules = updated))
                },
                label = { Text(op.label) }
              )
            }
          }
          OutlinedTextField(
            value = rule.targetValue,
            onValueChange = { v ->
              val updated = group.rules.toMutableList().apply { set(idx, rule.copy(targetValue = v)) }
              onSaveConditionGroup(group.copy(rules = updated))
            },
            label = {
              Text(
                if (rule.operator == TextMatchOperator.NUMERIC_RANGE) "Min Value"
                else if (rule.operator == TextMatchOperator.MULTI_KEYWORD) "Keywords (comma-separated)"
                else "Target Value / Pattern"
              )
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )
          if (rule.operator == TextMatchOperator.NUMERIC_RANGE) {
            OutlinedTextField(
              value = rule.rangeMaxValue,
              onValueChange = { v ->
                val updated = group.rules.toMutableList().apply { set(idx, rule.copy(rangeMaxValue = v)) }
                onSaveConditionGroup(group.copy(rules = updated))
              },
              label = { Text("Max Value") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth()
            )
          }
          if (activeProfile.regions.isNotEmpty()) {
            Text("Assigned Screen Region", style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              FilterChip(
                selected = rule.targetRegionId == null,
                onClick = {
                  val updated = group.rules.toMutableList().apply { set(idx, rule.copy(targetRegionId = null)) }
                  onSaveConditionGroup(group.copy(rules = updated))
                },
                label = { Text("All Enabled Regions") }
              )
              activeProfile.regions.forEach { reg ->
                FilterChip(
                  selected = rule.targetRegionId == reg.id,
                  onClick = {
                    val updated = group.rules.toMutableList().apply { set(idx, rule.copy(targetRegionId = reg.id)) }
                    onSaveConditionGroup(group.copy(rules = updated))
                  },
                  label = { Text(reg.name) }
                )
              }
            }
          }
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Text("Case Sensitive", style = MaterialTheme.typography.bodyMedium)
              Switch(
                checked = rule.caseSensitive,
                onCheckedChange = { v ->
                  val updated = group.rules.toMutableList().apply { set(idx, rule.copy(caseSensitive = v)) }
                  onSaveConditionGroup(group.copy(rules = updated))
                }
              )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
              Text("Invert (NOT)", style = MaterialTheme.typography.bodyMedium)
              Switch(
                checked = rule.negate,
                onCheckedChange = { v ->
                  val updated = group.rules.toMutableList().apply { set(idx, rule.copy(negate = v)) }
                  onSaveConditionGroup(group.copy(rules = updated))
                }
              )
            }
          }
        }
      }

      // Click Action Engine Configuration (Module 6)
      item {
        SonicCard {
          SonicSectionHeader(
            "Click Action Engine",
            "Prioritizes AccessibilityNodeInfo.ACTION_CLICK with gesture fallback",
            Icons.Default.TouchApp
          )
          SonicPrimaryButton(
            text = "Add Click Action",
            icon = Icons.Default.Add,
            onClick = {
              val act = ActionConfig(
                id = "act_${UUID.randomUUID().toString().take(6)}",
                name = "Action ${actions.size + 1}",
                stepOrder = actions.size
              )
              onSaveActions(actions + act)
            },
            modifier = Modifier.fillMaxWidth()
          )
        }
      }

      itemsIndexed(actions, key = { _, a -> a.id }) { idx, action ->
        SonicCard {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Action ${idx + 1}: ${action.name}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            IconButton(onClick = { onSaveActions(actions.filterNot { it.id == action.id }) }) {
              Icon(Icons.Default.Delete, contentDescription = "Delete action")
            }
          }
          OutlinedTextField(
            value = action.name,
            onValueChange = { v -> onSaveActions(actions.toMutableList().apply { set(idx, action.copy(name = v)) }) },
            label = { Text("Action Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ClickActionType.entries.forEach { t ->
              FilterChip(
                selected = action.type == t,
                onClick = { onSaveActions(actions.toMutableList().apply { set(idx, action.copy(type = t)) }) },
                label = { Text(t.label) }
              )
            }
          }
          OutlinedTextField(
            value = action.targetButtonText,
            onValueChange = { v -> onSaveActions(actions.toMutableList().apply { set(idx, action.copy(targetButtonText = v)) }) },
            label = { Text("Target Button / Node Text") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )
          Text("Manual Coordinates: X=${(action.customXNorm * 100).toInt()}%, Y=${(action.customYNorm * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
          Slider(
            value = action.customXNorm,
            onValueChange = { v -> onSaveActions(actions.toMutableList().apply { set(idx, action.copy(customXNorm = v)) }) }
          )
          Slider(
            value = action.customYNorm,
            onValueChange = { v -> onSaveActions(actions.toMutableList().apply { set(idx, action.copy(customYNorm = v)) }) }
          )
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
              value = action.cooldownMs.toString(),
              onValueChange = { v ->
                onSaveActions(actions.toMutableList().apply {
                  set(idx, action.copy(cooldownMs = (v.filter(Char::isDigit).toLongOrNull() ?: 1200L)))
                })
              },
              label = { Text("Cooldown (ms)") },
              singleLine = true,
              modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
              value = action.maxClicksPerMinute.toString(),
              onValueChange = { v ->
                onSaveActions(actions.toMutableList().apply {
                  set(idx, action.copy(maxClicksPerMinute = (v.filter(Char::isDigit).toIntOrNull() ?: 10).coerceIn(1, 120)))
                })
              },
              label = { Text("Max / min") },
              singleLine = true,
              modifier = Modifier.weight(1f)
            )
          }
          OutlinedTextField(
            value = action.verifySuccessText,
            onValueChange = { v -> onSaveActions(actions.toMutableList().apply { set(idx, action.copy(verifySuccessText = v)) }) },
            label = { Text("Post-Click Verification Text (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
              Text("Require User Confirmation", style = MaterialTheme.typography.bodyLarge)
              Text("Recommended for ride acceptance, bookings, or payments.", style = MaterialTheme.typography.labelSmall)
            }
            Switch(
              checked = action.requireUserConfirmation,
              onCheckedChange = { v -> onSaveActions(actions.toMutableList().apply { set(idx, action.copy(requireUserConfirmation = v)) }) }
            )
          }
        }
      }
      item { Spacer(Modifier.height(16.dp)) }
    }
  }
}
