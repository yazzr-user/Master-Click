package com.example

import android.content.Context
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.sonic.conditions.ConditionEvaluator
import com.example.sonic.conditions.DetectedElement
import com.example.sonic.conditions.WorkflowStateTracker
import com.example.sonic.core.ConditionGroup
import com.example.sonic.core.ConditionRule
import com.example.sonic.core.DetectionMode
import com.example.sonic.core.DeviceCapabilities
import com.example.sonic.core.DeviceCapabilityManager
import com.example.sonic.core.DevicePerformanceTier
import com.example.sonic.core.LogicalOperator
import com.example.sonic.core.OptimizationMode
import com.example.sonic.core.ScreenRegion
import com.example.sonic.core.TextMatchOperator
import com.example.sonic.core.WorkflowStepMode
import com.example.sonic.simulator.AutomationCostSimulator
import com.example.sonic.simulator.SimulationInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SonicEngineRobolectricTest {

  @get:Rule
  val composeTestRule = createAndroidComposeRule<MainActivity>()

  @Test
  fun conditionEvaluator_matchesCurrencyAndCoLocatedCard_andRejectsSplitCards() {
    val regions = listOf(
      ScreenRegion("r_all", "All", 0f, 0f, 1f, 1f, enabled = true)
    )
    val group = ConditionGroup(
      logicalOperator = LogicalOperator.AND,
      requireSameContainer = true,
      rules = listOf(
        ConditionRule("c1", "Fare <= 50", TextMatchOperator.NUMERIC_LT, "51"),
        ConditionRule("c2", "Location", TextMatchOperator.CONTAINS, "Peelamedu")
      )
    )

    // Same card container -> MUST MATCH
    val sameCard = listOf(
      DetectedElement("₹50", 0.1f, 0.30f, 0.4f, 0.35f, containerId = "card_1"),
      DetectedElement("Peelamedu", 0.1f, 0.36f, 0.8f, 0.41f, containerId = "card_1")
    )
    val matchRes = ConditionEvaluator.evaluateGroup(group, sameCard, regions)
    assertTrue("Expected co-located card elements to match", matchRes.matched)
    assertTrue(matchRes.colocationPassed)

    // Different card containers -> MUST NOT COMBINE
    val splitCards = listOf(
      DetectedElement("₹50", 0.1f, 0.20f, 0.4f, 0.25f, containerId = "card_A"),
      DetectedElement("Peelamedu", 0.1f, 0.65f, 0.8f, 0.70f, containerId = "card_B")
    )
    val splitRes = ConditionEvaluator.evaluateGroup(group, splitCards, regions)
    assertFalse("Expected separate cards to be blocked by co-location", splitRes.matched)
    assertFalse(splitRes.colocationPassed)
  }

  @Test
  fun conditionEvaluator_supportsRegexMultiKeywordRangeAndSequential() {
    val regions = listOf(ScreenRegion("r1", "Main", 0f, 0f, 1f, 1f, true))
    val rangeRule = ConditionRule("r", "Fare Range", TextMatchOperator.NUMERIC_RANGE, "40", "120")
    assertTrue(ConditionEvaluator.matchesText("Total ₹85.50", rangeRule))
    assertFalse(ConditionEvaluator.matchesText("Total ₹220", rangeRule))

    val multiRule = ConditionRule("m", "Multi", TextMatchOperator.MULTI_KEYWORD, "Accept,Confirm,Book")
    assertTrue(ConditionEvaluator.matchesText("Tap to Confirm Ride", multiRule))

    val regexRule = ConditionRule("rx", "Regex", TextMatchOperator.REGEX, """₹\s*\d{2,3}""")
    assertTrue(ConditionEvaluator.matchesText("Offer ₹ 95", regexRule))

    // Sequential workflow: Step 1 matches first, advances tracker, Step 2 completes on next pass
    val tracker = WorkflowStateTracker()
    val seqGroup = ConditionGroup(
      logicalOperator = LogicalOperator.AND,
      workflowMode = WorkflowStepMode.SEQUENTIAL,
      requireSameContainer = false,
      rules = listOf(
        ConditionRule("s1", "Step 1", TextMatchOperator.CONTAINS, "₹50"),
        ConditionRule("s2", "Step 2", TextMatchOperator.CONTAINS, "Confirm")
      )
    )
    val step1Only = listOf(DetectedElement("₹50", 0.1f, 0.2f, 0.5f, 0.3f))
    val firstPass = ConditionEvaluator.evaluateGroup(seqGroup, step1Only, regions, tracker)
    assertFalse(firstPass.matched)

    val bothSteps = step1Only + DetectedElement("Confirm", 0.1f, 0.8f, 0.5f, 0.9f)
    val secondPass = ConditionEvaluator.evaluateGroup(seqGroup, bothSteps, regions, tracker)
    assertTrue(secondPass.matched)
  }

  @Test
  fun costSimulator_comparesFourModesAndRespectsPhysicalRam() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val capMgr = DeviceCapabilityManager(context)
    val realmeLikeCaps = DeviceCapabilities(
      manufacturer = "realme",
      model = "RMX3241",
      deviceName = "realme RMX3241",
      androidVersionRelease = "13",
      sdkInt = 33,
      socModel = "MT6833 Dimensity 700",
      cpuCores = 8,
      cpuMaxFreqMhz = 2200,
      totalPhysicalRamMb = 4096L,
      availableRamMb = 1400L,
      isLowMemorySystem = false,
      screenWidthPx = 1080,
      screenHeightPx = 2400,
      densityDpi = 405,
      thermalStatusCode = 0,
      thermalStatusLabel = "Normal",
      batteryLevelPercent = 80,
      isCharging = false,
      batteryTempCelsius = 33.5f,
      batteryCurrentMicroAmps = null,
      performanceTier = DevicePerformanceTier.LOW_RAM_EFFICIENT,
      recommendedOcrScale = 0.5f,
      recommendedMinIntervalMs = 150L,
      recommendedMaxIntervalMs = 2000L,
      recommendedMode = DetectionMode.HYBRID,
      recommendedOptMode = OptimizationMode.ECO,
      mediaProjectionSupported = true,
      accessibilityDispatchSupported = true
    )

    val input = SimulationInput(
      detectionMode = DetectionMode.HYBRID,
      ocrIntervalMs = 10L,
      ocrResolutionScale = 0.75f,
      regionCount = 3,
      conditionCount = 2,
      keywordCount = 3,
      actionCount = 1,
      clickFrequencyPerMin = 10,
      expectedDurationHours = 4f,
      targetAppLabel = "Ola",
      optimizationMode = OptimizationMode.BALANCED,
      capabilities = realmeLikeCaps,
      measuredRamMb = 62L,
      measuredCpuPercent = 6.5f
    )
    val comparison = AutomationCostSimulator.compareAllFourModes(input)
    assertEquals(4, comparison.size)
    val a11y = comparison.first { it.mode == DetectionMode.ACCESSIBILITY_ONLY }
    val ocr = comparison.first { it.mode == DetectionMode.OCR_ONLY }
    assertTrue("OCR-Only should consume more battery than Accessibility-Only", ocr.battery.additionalDrainPctPerHr > a11y.battery.additionalDrainPctPerHr)
    assertTrue("10ms request on OCR-Only must predict realistic >10ms interval", ocr.performance.expectedAchievedIntervalMs > 10L)

    // Verify thermal guard clamps aggressive intervals
    val hotCaps = realmeLikeCaps.copy(thermalStatusCode = 3, thermalStatusLabel = "Severe Throttling")
    val tuning = capMgr.computeAdaptiveTuning(10L, 1.0f, DetectionMode.OCR_ONLY, OptimizationMode.PERFORMANCE, hotCaps, false, 0.75f)
    assertTrue("Severe thermal status must throttle interval >= 500ms", tuning.effectiveIntervalMs >= 500L)
    assertTrue("Severe thermal status must switch OCR_ONLY to HYBRID", tuning.effectiveDetectionMode == DetectionMode.HYBRID)
  }

  @Test
  fun dashboard_rendersAndTogglesMasterSwitch() {
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("master_switch").assertExists().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("emergency_stop_btn").assertExists().performClick()
    composeTestRule.waitForIdle()
  }
}
