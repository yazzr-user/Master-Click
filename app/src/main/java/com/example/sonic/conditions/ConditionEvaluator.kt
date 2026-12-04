package com.example.sonic.conditions

import com.example.sonic.core.ConditionGroup
import com.example.sonic.core.ConditionRule
import com.example.sonic.core.LogicalOperator
import com.example.sonic.core.NormalizedHighlight
import com.example.sonic.core.ScreenRegion
import com.example.sonic.core.TextMatchOperator
import com.example.sonic.core.WorkflowStepMode
import kotlin.math.abs

data class DetectedElement(
  val text: String,
  val leftNorm: Float,
  val topNorm: Float,
  val rightNorm: Float,
  val bottomNorm: Float,
  val containerId: String? = null,
  val source: String = "ACCESSIBILITY", // ACCESSIBILITY or OCR
  val clickable: Boolean = false,
  val viewId: String? = null
) {
  val centerXNorm: Float get() = (leftNorm + rightNorm) * 0.5f
  val centerYNorm: Float get() = (topNorm + bottomNorm) * 0.5f
}

data class RuleEvaluationResult(
  val rule: ConditionRule,
  val matched: Boolean,
  val matchedElement: DetectedElement?,
  val reason: String
)

data class GroupEvaluationResult(
  val matched: Boolean,
  val matchedRuleNames: List<String>,
  val matchedElements: List<DetectedElement>,
  val highlights: List<NormalizedHighlight>,
  val summary: String,
  val colocationPassed: Boolean,
  val branchTarget: String? = null // "THEN" or "ELSE"
)

class WorkflowStateTracker {
  private var sequentialStepIndex: Int = 0
  private var lastSignature: String? = null

  fun reset() {
    sequentialStepIndex = 0
    lastSignature = null
  }

  fun currentStepIndex(): Int = sequentialStepIndex

  fun advanceSequentialStep(totalSteps: Int) {
    if (totalSteps <= 0) return
    sequentialStepIndex = (sequentialStepIndex + 1) % totalSteps
  }

  fun checkChangedAndUpdate(signature: String): Boolean {
    val prev = lastSignature
    lastSignature = signature
    return prev != null && prev != signature
  }
}

object ConditionEvaluator {

  private val numericExtractRegex = Regex("""[-+]?\d+(?:[.,]\d+)?""")

  fun evaluateGroup(
    group: ConditionGroup,
    elements: List<DetectedElement>,
    regions: List<ScreenRegion>,
    tracker: WorkflowStateTracker? = null
  ): GroupEvaluationResult {
    val activeRules = group.rules.filter { it.enabled }
    if (activeRules.isEmpty() && group.nestedGroups.isEmpty()) {
      return GroupEvaluationResult(
        matched = false,
        matchedRuleNames = emptyList(),
        matchedElements = emptyList(),
        highlights = emptyList(),
        summary = "No enabled conditions",
        colocationPassed = true
      )
    }

    val ruleResults: List<RuleEvaluationResult> = when (group.workflowMode) {
      WorkflowStepMode.SEQUENTIAL -> {
        val idx = (tracker?.currentStepIndex() ?: 0).coerceIn(0, (activeRules.size - 1).coerceAtLeast(0))
        if (activeRules.isEmpty()) emptyList()
        else {
          // Evaluate sequentially up to current step + verify prior rules if AND
          activeRules.mapIndexed { i, rule ->
            if (i <= idx) evaluateSingleRule(rule, elements, regions)
            else RuleEvaluationResult(rule, false, null, "Waiting step ${i + 1}")
          }
        }
      }
      else -> activeRules.map { evaluateSingleRule(it, elements, regions) }
    }

    val nestedResults = group.nestedGroups.map { evaluateGroup(it, elements, regions, tracker) }

    val directBoolList = ruleResults.map { it.matched } + nestedResults.map { it.matched }
    val rawMatched = when (group.logicalOperator) {
      LogicalOperator.AND -> directBoolList.isNotEmpty() && directBoolList.all { it }
      LogicalOperator.OR -> directBoolList.any { it }
      LogicalOperator.NOT -> !directBoolList.any { it }
    }

    val matchedRuleResults = ruleResults.filter { it.matched }
    val matchedElements = (matchedRuleResults.mapNotNull { it.matchedElement } +
      nestedResults.flatMap { it.matchedElements }).distinct()

    // Container / Card Co-location check
    val colocationOk = if (group.requireSameContainer && group.logicalOperator == LogicalOperator.AND && matchedElements.size > 1) {
      verifyCoLocation(matchedElements)
    } else true

    var finalMatched = rawMatched && colocationOk

    // Handle workflow modes
    if (group.workflowMode == WorkflowStepMode.SEQUENTIAL && activeRules.isNotEmpty()) {
      val idx = (tracker?.currentStepIndex() ?: 0).coerceIn(0, activeRules.lastIndex)
      if (ruleResults.getOrNull(idx)?.matched == true && idx < activeRules.lastIndex) {
        tracker?.advanceSequentialStep(activeRules.size)
        finalMatched = false // Still progressing through intermediate steps
      } else if (finalMatched) {
        tracker?.reset()
      }
    } else if (group.workflowMode == WorkflowStepMode.STOP_ON_CHANGE && tracker != null) {
      val sig = matchedElements.joinToString("|") { it.text }
      if (tracker.checkChangedAndUpdate(sig)) {
        finalMatched = false
      }
    }

    val highlights = matchedRuleResults.mapNotNull { rr ->
      rr.matchedElement?.let { el ->
        NormalizedHighlight(
          label = "${rr.rule.name}: ${el.text.take(20)}",
          leftNorm = el.leftNorm,
          topNorm = el.topNorm,
          rightNorm = el.rightNorm,
          bottomNorm = el.bottomNorm,
          matched = finalMatched
        )
      }
    }

    val branchTarget = if (group.workflowMode == WorkflowStepMode.IF_ELSE) {
      if (finalMatched) "THEN" else "ELSE"
    } else null

    val summary = buildString {
      if (!colocationOk && rawMatched) {
        append("Blocked: matched texts belong to separate UI cards/containers")
      } else if (finalMatched) {
        append("Matched (${matchedRuleResults.joinToString { it.rule.name }})")
      } else {
        append("Pending (${ruleResults.count { it.matched }}/${activeRules.size} rules)")
      }
    }

    return GroupEvaluationResult(
      matched = finalMatched,
      matchedRuleNames = matchedRuleResults.map { it.rule.name } + nestedResults.flatMap { it.matchedRuleNames },
      matchedElements = matchedElements,
      highlights = highlights,
      summary = summary,
      colocationPassed = colocationOk,
      branchTarget = branchTarget
    )
  }

  fun evaluateSingleRule(
    rule: ConditionRule,
    elements: List<DetectedElement>,
    regions: List<ScreenRegion>
  ): RuleEvaluationResult {
    val region = rule.targetRegionId?.let { id -> regions.firstOrNull { it.id == id && it.enabled } }
    val scopedElements = if (region != null) {
      elements.filter { el ->
        el.centerXNorm in region.leftNorm..region.rightNorm &&
          el.centerYNorm in region.topNorm..region.bottomNorm
      }
    } else {
      val enabledRegions = regions.filter { it.enabled }
      if (enabledRegions.isEmpty()) elements
      else elements.filter { el ->
        enabledRegions.any { r ->
          el.centerXNorm in r.leftNorm..r.rightNorm && el.centerYNorm in r.topNorm..r.bottomNorm
        }
      }
    }

    var matchedEl: DetectedElement? = null
    for (el in scopedElements) {
      if (matchesText(el.text, rule)) {
        matchedEl = el
        break
      }
    }

    val rawMatch = matchedEl != null
    val effectiveMatch = if (rule.negate) !rawMatch else rawMatch
    val reason = if (effectiveMatch) {
      "Matched '${matchedEl?.text?.take(30) ?: "(negated)"}'"
    } else {
      "No match for '${rule.targetValue}'"
    }
    return RuleEvaluationResult(rule, effectiveMatch, matchedEl, reason)
  }

  fun matchesText(candidateRaw: String, rule: ConditionRule): Boolean {
    val candidate = candidateRaw.trim()
    if (candidate.isEmpty()) return false
    val pattern = rule.targetValue.trim()
    val ignoreCase = !rule.caseSensitive

    return when (rule.operator) {
      TextMatchOperator.EXACT -> candidate.equals(pattern, ignoreCase = ignoreCase)
      TextMatchOperator.CONTAINS -> candidate.contains(pattern, ignoreCase = ignoreCase)
      TextMatchOperator.NOT_CONTAINS -> !candidate.contains(pattern, ignoreCase = ignoreCase)
      TextMatchOperator.STARTS_WITH -> candidate.startsWith(pattern, ignoreCase = ignoreCase)
      TextMatchOperator.ENDS_WITH -> candidate.endsWith(pattern, ignoreCase = ignoreCase)
      TextMatchOperator.REGEX -> runCatching {
        val options = if (ignoreCase) setOf(RegexOption.IGNORE_CASE) else emptySet()
        Regex(pattern, options).containsMatchIn(candidate)
      }.getOrDefault(false)
      TextMatchOperator.MULTI_KEYWORD -> {
        val keywords = pattern.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        keywords.any { kw -> candidate.contains(kw, ignoreCase = ignoreCase) }
      }
      TextMatchOperator.NUMERIC_EQ -> {
        val target = parseFirstNumber(pattern) ?: return false
        extractAllNumbers(candidate).any { abs(it - target) < 0.0001 }
      }
      TextMatchOperator.NUMERIC_GT -> {
        val target = parseFirstNumber(pattern) ?: return false
        extractAllNumbers(candidate).any { it > target }
      }
      TextMatchOperator.NUMERIC_LT -> {
        val target = parseFirstNumber(pattern) ?: return false
        extractAllNumbers(candidate).any { it < target }
      }
      TextMatchOperator.NUMERIC_RANGE -> {
        val minVal = parseFirstNumber(pattern) ?: return false
        val maxVal = parseFirstNumber(rule.rangeMaxValue) ?: return false
        val low = minOf(minVal, maxVal)
        val high = maxOf(minVal, maxVal)
        extractAllNumbers(candidate).any { it in low..high }
      }
    }
  }

  fun extractAllNumbers(text: String): List<Double> {
    return numericExtractRegex.findAll(text).mapNotNull { match ->
      match.value.replace(",", "").toDoubleOrNull()
    }.toList()
  }

  private fun parseFirstNumber(text: String): Double? = extractAllNumbers(text).firstOrNull()

  /**
   * Ensures matched items share either a common Accessibility containerId OR fall within a compact
   * vertical UI card band (< 0.30 normalized screen height) when OCR elements lack container IDs.
   */
  fun verifyCoLocation(elements: List<DetectedElement>): Boolean {
    if (elements.size <= 1) return true
    val withContainers = elements.mapNotNull { it.containerId }
    if (withContainers.size == elements.size) {
      return withContainers.distinct().size == 1
    }
    val minTop = elements.minOf { it.topNorm }
    val maxBottom = elements.maxOf { it.bottomNorm }
    return (maxBottom - minTop) <= 0.32f
  }
}
