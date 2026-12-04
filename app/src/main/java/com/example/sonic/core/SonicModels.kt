package com.example.sonic.core

import kotlinx.serialization.Serializable

@Serializable
enum class DetectionMode(val displayName: String, val shortName: String, val description: String) {
  ACCESSIBILITY_ONLY(
    "Accessibility Only",
    "A11y",
    "Uses Android Accessibility node inspection & events. Lowest battery & RAM impact."
  ),
  OCR_ONLY(
    "OCR Only",
    "OCR",
    "Uses MediaProjection screen capture + ML Kit text recognition on selected regions."
  ),
  HYBRID(
    "Hybrid Mode",
    "Hybrid",
    "Checks Accessibility events first; invokes ML Kit OCR only when required text is missing."
  ),
  SMART_ADAPTIVE(
    "Smart Adaptive",
    "Smart",
    "Dynamically switches between Accessibility and OCR based on target app, thermal state, and RAM."
  ),
  MANUAL(
    "Manual Mode",
    "Manual",
    "Executes user-triggered single scans or manual coordinate actions without auto-looping."
  )
}

@Serializable
enum class OptimizationMode(val displayName: String, val description: String) {
  ECO(
    "Eco Mode",
    "Accessibility-first, reduced OCR frequency, lower OCR resolution, battery-saving scheduling."
  ),
  BALANCED(
    "Balanced Mode",
    "Accessibility events with region-scoped OCR fallback and adaptive interval scheduling."
  ),
  PERFORMANCE(
    "Performance Mode",
    "Faster scheduling targets, higher OCR resolution when supported, thermal-aware throttling."
  ),
  SMART_AUTO(
    "Smart Auto",
    "Automatically adapts interval, resolution, and engine based on RAM, thermal state, and battery."
  )
}

@Serializable
enum class DevicePerformanceTier(val label: String) {
  LOW_RAM_EFFICIENT("Low-RAM Efficient (≤4GB Physical)"),
  BALANCED_MID("Balanced Mid-Tier"),
  HIGH_PERFORMANCE("High-Performance")
}

@Serializable
enum class TextMatchOperator(val label: String, val requiresValue: Boolean = true) {
  EXACT("Exact match"),
  CONTAINS("Contains"),
  NOT_CONTAINS("Does not contain"),
  STARTS_WITH("Starts with"),
  ENDS_WITH("Ends with"),
  REGEX("Regular expression"),
  MULTI_KEYWORD("Multiple keywords (comma-separated)"),
  NUMERIC_EQ("Numeric equals (=)"),
  NUMERIC_GT("Numeric greater than (>)"),
  NUMERIC_LT("Numeric less than (<)"),
  NUMERIC_RANGE("Numeric range (min..max)")
}

@Serializable
enum class LogicalOperator(val label: String) {
  AND("AND (All must match)"),
  OR("OR (Any can match)"),
  NOT("NOT (Invert result)")
}

@Serializable
enum class WorkflowStepMode(val label: String) {
  PARALLEL("Parallel evaluation"),
  SEQUENTIAL("Sequential step-by-step"),
  IF_ELSE("If / Else conditional branch"),
  WAIT_UNTIL("Wait until condition matches"),
  STOP_ON_CHANGE("Stop when condition changes")
}

@Serializable
data class ScreenRegion(
  val id: String,
  val name: String,
  val leftNorm: Float = 0.05f,
  val topNorm: Float = 0.20f,
  val rightNorm: Float = 0.95f,
  val bottomNorm: Float = 0.45f,
  val enabled: Boolean = true,
  val customOcrIntervalMs: Long? = null,
  val assignedConditionIds: List<String> = emptyList()
) {
  val widthNorm: Float get() = (rightNorm - leftNorm).coerceIn(0.02f, 1f)
  val heightNorm: Float get() = (bottomNorm - topNorm).coerceIn(0.02f, 1f)
}

@Serializable
data class ConditionRule(
  val id: String,
  val name: String,
  val operator: TextMatchOperator = TextMatchOperator.CONTAINS,
  val targetValue: String = "",
  val rangeMaxValue: String = "",
  val caseSensitive: Boolean = false,
  val targetRegionId: String? = null,
  val negate: Boolean = false,
  val enabled: Boolean = true
)

@Serializable
data class ConditionGroup(
  val id: String = "root",
  val name: String = "Main Condition Group",
  val logicalOperator: LogicalOperator = LogicalOperator.AND,
  val workflowMode: WorkflowStepMode = WorkflowStepMode.PARALLEL,
  val requireSameContainer: Boolean = true,
  val rules: List<ConditionRule> = emptyList(),
  val nestedGroups: List<ConditionGroup> = emptyList(),
  val elseActionId: String? = null
)

@Serializable
enum class ClickActionType(val label: String) {
  ACCESSIBILITY_NODE_CLICK("Accessibility Node Click (Priority)"),
  OCR_TEXT_CLICK("OCR Text Bounding Box Click"),
  COORDINATE_GESTURE("Coordinate Gesture (X, Y)"),
  SEQUENTIAL_CHAIN("Sequential Multi-Action Chain")
}

@Serializable
data class ActionConfig(
  val id: String,
  val name: String,
  val type: ClickActionType = ClickActionType.ACCESSIBILITY_NODE_CLICK,
  val targetButtonText: String = "",
  val customXNorm: Float = 0.5f,
  val customYNorm: Float = 0.8f,
  val gestureDurationMs: Long = 50L,
  val delayBeforeMs: Long = 80L,
  val retryCount: Int = 1,
  val cooldownMs: Long = 1200L,
  val duplicateProtectionMs: Long = 2000L,
  val maxClicksPerMinute: Int = 20,
  val requireUserConfirmation: Boolean = true,
  val verifySuccessText: String = "",
  val stepOrder: Int = 0
)

@Serializable
data class AppSpecificOverride(
  val packageName: String,
  val enabled: Boolean = true,
  val customOcrIntervalMs: Long? = null,
  val customDetectionMode: DetectionMode? = null,
  val customOptimizationMode: OptimizationMode? = null
)

@Serializable
data class AutomationProfile(
  val id: String,
  val name: String,
  val folder: String = "General",
  val description: String = "",
  val enabled: Boolean = true,
  val isTemplate: Boolean = false,
  val targetPackages: List<String> = emptyList(),
  val appOverrides: List<AppSpecificOverride> = emptyList(),
  val detectionMode: DetectionMode = DetectionMode.HYBRID,
  val optimizationMode: OptimizationMode = OptimizationMode.SMART_AUTO,
  val ocrIntervalMs: Long = 250L,
  val ocrResolutionScale: Float = 0.75f,
  val regions: List<ScreenRegion> = emptyList(),
  val conditionGroup: ConditionGroup = ConditionGroup(),
  val actions: List<ActionConfig> = emptyList(),
  val timeoutMs: Long = 30000L,
  val maxRetries: Int = 2,
  val globalCooldownMs: Long = 1500L,
  val duplicateProtectionEnabled: Boolean = true,
  val updatedAt: Long = System.currentTimeMillis()
)

@Serializable
data class InstalledAppInfo(
  val packageName: String,
  val appName: String,
  val isSystemApp: Boolean = false
)

@Serializable
enum class ThemePreset(val label: String) {
  OBSIDIAN_CYBER("Obsidian Cyber"),
  AMOLED_PURE("AMOLED Pure Black"),
  DARK_CARBON("Dark Carbon"),
  LIGHT_CLEAN("Clean Daylight"),
  MATERIAL_DYNAMIC("Material Dynamic"),
  CUSTOM("Custom Studio")
}

@Serializable
enum class StudioFontFamily(val label: String) {
  SPACE_GROTESK("Space Grotesk"),
  PLUS_JAKARTA("Plus Jakarta Sans"),
  INTER("Inter"),
  JETBRAINS_MONO("JetBrains Mono"),
  SYSTEM_DEFAULT("System Default")
}

@Serializable
enum class ButtonShapeStyle(val label: String) {
  SQUARE("Square (4dp)"),
  ROUNDED("Rounded"),
  CIRCULAR("Circular / Pill")
}

@Serializable
enum class DashboardNavStyle(val label: String) {
  BOTTOM_BAR("Bottom Bar + Hub"),
  NAVIGATION_RAIL("Adaptive Side Rail")
}

@Serializable
data class StudioThemeConfig(
  val id: String = "default_obsidian",
  val name: String = "Obsidian Cyber",
  val preset: ThemePreset = ThemePreset.OBSIDIAN_CYBER,
  val primaryHex: Long = 0xFF00E5FF,
  val secondaryHex: Long = 0xFF00E676,
  val backgroundHex: Long = 0xFF0A0F1C,
  val surfaceHex: Long = 0xFF131B2E,
  val textHex: Long = 0xFFF1F5F9,
  val buttonHex: Long = 0xFF00E5FF,
  val borderHex: Long = 0xFF28354F,
  val toggleOnHex: Long = 0xFF00E676,
  val toggleOffHex: Long = 0xFF475569,
  val accentHex: Long = 0xFF38BDF8,
  val floatingWidgetHex: Long = 0xFF0F172A,
  val chartPrimaryHex: Long = 0xFF00E5FF,
  val chartSecondaryHex: Long = 0xFF00E676,
  val buttonShape: ButtonShapeStyle = ButtonShapeStyle.ROUNDED,
  val cornerRadiusDp: Float = 16f,
  val borderThicknessDp: Float = 1f,
  val buttonHeightDp: Float = 48f,
  val buttonWidthFraction: Float = 1f,
  val iconSizeDp: Float = 22f,
  val fontFamily: StudioFontFamily = StudioFontFamily.PLUS_JAKARTA,
  val fontSizeScale: Float = 1.0f,
  val fontWeightBold: Boolean = false,
  val textAlignCenter: Boolean = false,
  val lineSpacingMultiplier: Float = 1.2f,
  val cardSpacingDp: Float = 12f,
  val screenPaddingDp: Float = 16f,
  val navStyle: DashboardNavStyle = DashboardNavStyle.BOTTOM_BAR,
  val cardOrder: List<String> = listOf(
    "hero_master",
    "telemetry_strip",
    "quick_modules",
    "device_health",
    "recent_activity"
  ),
  val hiddenCards: List<String> = emptyList(),
  val compactCards: List<String> = emptyList()
)

@Serializable
enum class FloatingWidgetShape(val label: String) {
  PILL("Pill"),
  ROUNDED_PANEL("Rounded Panel"),
  CIRCLE("Compact Circle"),
  SQUARE("Sharp Tactical")
}

@Serializable
enum class FloatingControlItem(val label: String) {
  MASTER_TOGGLE("Master Switch"),
  START_STOP("Start / Stop"),
  PAUSE_RESUME("Pause / Resume"),
  EMERGENCY_STOP("Emergency STOP"),
  PROFILE_BADGE("Current Profile"),
  DETECTION_STATUS("Detection Status"),
  OCR_INTERVAL("OCR Interval"),
  LAST_TEXT("Last Detected Text")
}

@Serializable
data class FloatingWidgetConfig(
  val enabled: Boolean = false,
  val shape: FloatingWidgetShape = FloatingWidgetShape.ROUNDED_PANEL,
  val colorHex: Long = 0xFF0F172A,
  val accentHex: Long = 0xFF00E5FF,
  val sizeScale: Float = 1.0f,
  val opacity: Float = 0.92f,
  val posX: Int = 24,
  val posY: Int = 180,
  val expanded: Boolean = true,
  val iconVariant: Int = 0,
  val visibleControls: List<FloatingControlItem> = FloatingControlItem.entries.toList()
)

@Serializable
data class NotificationAlertConfig(
  val onAutomationStarted: Boolean = true,
  val onAutomationStopped: Boolean = true,
  val onConditionMatched: Boolean = true,
  val onActionExecuted: Boolean = true,
  val onActionFailed: Boolean = true,
  val onOcrUnavailable: Boolean = true,
  val onAccessibilityUnavailable: Boolean = true,
  val onPermissionRevoked: Boolean = true,
  val onHighCpu: Boolean = true,
  val onHighRam: Boolean = true,
  val onBatteryWarning: Boolean = true,
  val onThermalWarning: Boolean = true,
  val soundEnabled: Boolean = true,
  val vibrationEnabled: Boolean = true,
  val vibrationDurationMs: Long = 120L
)

@Serializable
enum class AutomationRunState(val label: String) {
  STOPPED("STOPPED"),
  IDLE_ARMED("ARMED (WAITING TARGET APP)"),
  RUNNING("RUNNING"),
  PAUSED("PAUSED"),
  EMERGENCY_STOPPED("EMERGENCY STOPPED")
}

@Serializable
data class PendingActionConfirmation(
  val actionId: String,
  val actionName: String,
  val targetApp: String,
  val matchedSummary: String,
  val xPx: Float,
  val yPx: Float,
  val timestamp: Long = System.currentTimeMillis()
)

data class DeviceCapabilities(
  val manufacturer: String,
  val model: String,
  val deviceName: String,
  val androidVersionRelease: String,
  val sdkInt: Int,
  val socModel: String,
  val cpuCores: Int,
  val cpuMaxFreqMhz: Int?,
  val totalPhysicalRamMb: Long,
  val availableRamMb: Long,
  val isLowMemorySystem: Boolean,
  val screenWidthPx: Int,
  val screenHeightPx: Int,
  val densityDpi: Int,
  val thermalStatusCode: Int,
  val thermalStatusLabel: String,
  val batteryLevelPercent: Int,
  val isCharging: Boolean,
  val batteryTempCelsius: Float?,
  val batteryCurrentMicroAmps: Int?,
  val performanceTier: DevicePerformanceTier,
  val recommendedOcrScale: Float,
  val recommendedMinIntervalMs: Long,
  val recommendedMaxIntervalMs: Long,
  val recommendedMode: DetectionMode,
  val recommendedOptMode: OptimizationMode,
  val mediaProjectionSupported: Boolean,
  val accessibilityDispatchSupported: Boolean
)

data class TelemetrySnapshot(
  val masterSwitchOn: Boolean = false,
  val runState: AutomationRunState = AutomationRunState.STOPPED,
  val isTestMode: Boolean = false,
  val foregroundPackage: String = "",
  val foregroundAppAllowed: Boolean = false,
  val activeProfileId: String = "",
  val activeProfileName: String = "None",
  val activeDetectionMode: DetectionMode = DetectionMode.HYBRID,
  val lastScreenshotTimestamp: Long = 0L,
  val lastDetectedText: String = "",
  val lastAccessibilityText: String = "",
  val lastOcrText: String = "",
  val matchedConditions: List<String> = emptyList(),
  val currentWorkflowStep: String = "Idle",
  val lastClickAction: String = "None",
  val requestedIntervalMs: Long = 250L,
  val actualAchievedIntervalMs: Long = 0L,
  val captureDurationMs: Long = 0L,
  val ocrDurationMs: Long = 0L,
  val conditionEvalMs: Long = 0L,
  val clickDurationMs: Long = 0L,
  val totalLatencyMs: Long = 0L,
  val avgLatencyMs: Long = 0L,
  val maxLatencyMs: Long = 0L,
  val droppedFrames: Long = 0L,
  val errorCount: Long = 0L,
  val performanceWarning: String? = null,
  val cpuLoadPercent: Float? = null,
  val ramUsedMb: Long = 0L,
  val ramAvailMb: Long = 0L,
  val totalPhysicalRamMb: Long = 0L,
  val batteryPercent: Int = 100,
  val batteryTempCelsius: Float? = null,
  val estimatedBatteryDrainPctPerHr: Float = 0f,
  val thermalStatusLabel: String = "Normal",
  val accessibilityReady: Boolean = false,
  val mediaProjectionReady: Boolean = false,
  val overlayReady: Boolean = false,
  val notificationReady: Boolean = false,
  val monitoringPaused: Boolean = false,
  val pendingConfirmation: PendingActionConfirmation? = null,
  val simulatedHighlightRects: List<NormalizedHighlight> = emptyList()
)

data class NormalizedHighlight(
  val label: String,
  val leftNorm: Float,
  val topNorm: Float,
  val rightNorm: Float,
  val bottomNorm: Float,
  val matched: Boolean
)

@Serializable
data class ExportBundle(
  val version: Int = 1,
  val exportedAt: Long = System.currentTimeMillis(),
  val profiles: List<AutomationProfile> = emptyList(),
  val themes: List<StudioThemeConfig> = emptyList()
)
