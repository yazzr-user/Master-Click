package com.example.sonic.automation

import android.os.SystemClock
import com.example.sonic.accessibility.SonicAccessibilityService
import com.example.sonic.conditions.DetectedElement
import com.example.sonic.core.ActionConfig
import com.example.sonic.core.ClickActionType
import com.example.sonic.core.PendingActionConfirmation
import kotlinx.coroutines.delay
import java.util.ArrayDeque

data class ClickExecutionOutcome(
  val executed: Boolean,
  val simulated: Boolean,
  val awaitingConfirmation: Boolean,
  val methodUsed: String,
  val targetSummary: String,
  val clickDurationMs: Long,
  val failureReason: String? = null
)

class ClickEngine {

  private val lastClickByAction = HashMap<String, Long>()
  private val recentClickTimestamps = ArrayDeque<Long>()

  fun resetProtectionState() {
    lastClickByAction.clear()
    recentClickTimestamps.clear()
  }

  suspend fun executeActions(
    actions: List<ActionConfig>,
    matchedElements: List<DetectedElement>,
    screenWidthPx: Int,
    screenHeightPx: Int,
    targetAppPackage: String,
    isMasterSwitchOn: () -> Boolean,
    isTestMode: Boolean,
    userConfirmedActionId: String? = null,
    onRequestConfirmation: (PendingActionConfirmation) -> Unit,
    onVerifySuccess: suspend (String) -> Boolean
  ): ClickExecutionOutcome {
    if (!isMasterSwitchOn()) {
      return ClickExecutionOutcome(false, false, false, "NONE", "Blocked: Master OFF", 0L, "Master switch is OFF")
    }
    if (actions.isEmpty()) {
      return ClickExecutionOutcome(false, isTestMode, false, "NONE", "No actions configured", 0L)
    }

    val sorted = actions.sortedBy { it.stepOrder }
    val startMs = SystemClock.elapsedRealtime()
    var lastSummary = ""
    var lastMethod = ""

    for (action in sorted) {
      if (!isMasterSwitchOn()) {
        return ClickExecutionOutcome(false, isTestMode, false, lastMethod, "Aborted (Master OFF)", SystemClock.elapsedRealtime() - startMs)
      }

      val now = System.currentTimeMillis()
      // Duplicate & cooldown protection
      val lastActionTime = lastClickByAction[action.id] ?: 0L
      val guardWindow = maxOf(action.cooldownMs, action.duplicateProtectionMs)
      if (!isTestMode && (now - lastActionTime) < guardWindow) {
        return ClickExecutionOutcome(
          executed = false,
          simulated = false,
          awaitingConfirmation = false,
          methodUsed = "COOLDOWN",
          targetSummary = "Cooldown active (${guardWindow - (now - lastActionTime)}ms left)",
          clickDurationMs = SystemClock.elapsedRealtime() - startMs
        )
      }

      // Max clicks per minute guard
      while (recentClickTimestamps.isNotEmpty() && (now - recentClickTimestamps.first) > 60_000L) {
        recentClickTimestamps.removeFirst()
      }
      if (!isTestMode && recentClickTimestamps.size >= action.maxClicksPerMinute.coerceAtLeast(1)) {
        return ClickExecutionOutcome(
          executed = false,
          simulated = false,
          awaitingConfirmation = false,
          methodUsed = "RATE_LIMIT",
          targetSummary = "Max frequency ${action.maxClicksPerMinute}/min reached",
          clickDurationMs = SystemClock.elapsedRealtime() - startMs
        )
      }

      // Resolve target coordinate & element
      val targetEl = if (action.targetButtonText.isNotBlank()) {
        matchedElements.firstOrNull { it.text.contains(action.targetButtonText, ignoreCase = true) }
          ?: matchedElements.firstOrNull()
      } else matchedElements.firstOrNull()

      val targetX = ((targetEl?.centerXNorm ?: action.customXNorm) * screenWidthPx).coerceIn(1f, screenWidthPx - 1f)
      val targetY = ((targetEl?.centerYNorm ?: action.customYNorm) * screenHeightPx).coerceIn(1f, screenHeightPx - 1f)

      // Consequential action confirmation gate
      if (!isTestMode && action.requireUserConfirmation && userConfirmedActionId != action.id) {
        onRequestConfirmation(
          PendingActionConfirmation(
            actionId = action.id,
            actionName = action.name,
            targetApp = targetAppPackage,
            matchedSummary = matchedElements.joinToString(" • ") { it.text.take(28) }.ifBlank { action.targetButtonText },
            xPx = targetX,
            yPx = targetY
          )
        )
        return ClickExecutionOutcome(
          executed = false,
          simulated = false,
          awaitingConfirmation = true,
          methodUsed = "USER_CONFIRM_GATE",
          targetSummary = "Awaiting user approval: ${action.name}",
          clickDurationMs = SystemClock.elapsedRealtime() - startMs
        )
      }

      if (action.delayBeforeMs > 0L) {
        delay(action.delayBeforeMs.coerceAtMost(5000L))
        if (!isMasterSwitchOn()) {
          return ClickExecutionOutcome(false, isTestMode, false, "ABORTED", "Stopped during pre-click delay", SystemClock.elapsedRealtime() - startMs)
        }
      }

      if (isTestMode) {
        lastMethod = "TEST_SIMULATION (${action.type.name})"
        lastSummary = "Simulated tap '${action.name}' @ (${targetX.toInt()}, ${targetY.toInt()})"
        continue
      }

      val service = SonicAccessibilityService.instance
        ?: return ClickExecutionOutcome(false, false, false, "UNAVAILABLE", "Accessibility service disconnected", SystemClock.elapsedRealtime() - startMs, "Accessibility service not connected")

      var success = false
      var attempts = 0
      val maxAttempts = (action.retryCount + 1).coerceIn(1, 5)
      while (!success && attempts < maxAttempts && isMasterSwitchOn()) {
        attempts++
        success = when (action.type) {
          ClickActionType.ACCESSIBILITY_NODE_CLICK -> {
            val nodeClicked = service.performAccessibilityNodeClick(
              targetText = action.targetButtonText,
              preferredCenterXNorm = targetEl?.centerXNorm,
              preferredCenterYNorm = targetEl?.centerYNorm
            )
            if (nodeClicked) {
              lastMethod = "ACCESSIBILITY_ACTION_CLICK"
              true
            } else {
              lastMethod = "GESTURE_FALLBACK"
              service.performGestureTap(targetX, targetY, action.gestureDurationMs)
            }
          }
          ClickActionType.OCR_TEXT_CLICK,
          ClickActionType.COORDINATE_GESTURE,
          ClickActionType.SEQUENTIAL_CHAIN -> {
            // Still prefer Accessibility ACTION_CLICK if a matching node text is supplied
            val nodeTry = if (action.type != ClickActionType.COORDINATE_GESTURE && action.targetButtonText.isNotBlank()) {
              service.performAccessibilityNodeClick(action.targetButtonText, targetEl?.centerXNorm, targetEl?.centerYNorm)
            } else false
            if (nodeTry) {
              lastMethod = "ACCESSIBILITY_ACTION_CLICK"
              true
            } else {
              lastMethod = if (action.type == ClickActionType.OCR_TEXT_CLICK) "OCR_GESTURE_TAP" else "COORDINATE_GESTURE"
              service.performGestureTap(targetX, targetY, action.gestureDurationMs)
            }
          }
        }
        if (!success && attempts < maxAttempts) delay(120L)
      }

      if (!success) {
        return ClickExecutionOutcome(
          executed = false,
          simulated = false,
          awaitingConfirmation = false,
          methodUsed = lastMethod,
          targetSummary = "Failed '${action.name}' after $attempts attempt(s)",
          clickDurationMs = SystemClock.elapsedRealtime() - startMs,
          failureReason = "Gesture/Click dispatch failed"
        )
      }

      lastClickByAction[action.id] = System.currentTimeMillis()
      recentClickTimestamps.addLast(System.currentTimeMillis())
      lastSummary = "Clicked '${action.name}' via $lastMethod @ (${targetX.toInt()}, ${targetY.toInt()})"

      if (action.verifySuccessText.isNotBlank()) {
        delay(220L)
        val verified = onVerifySuccess(action.verifySuccessText)
        if (verified) {
          lastSummary += " [Verified]"
        } else {
          lastSummary += " [Verification pending]"
        }
      }
    }

    return ClickExecutionOutcome(
      executed = !isTestMode,
      simulated = isTestMode,
      awaitingConfirmation = false,
      methodUsed = lastMethod,
      targetSummary = lastSummary,
      clickDurationMs = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
    )
  }
}
