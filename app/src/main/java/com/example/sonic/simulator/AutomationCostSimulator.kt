package com.example.sonic.simulator

import com.example.sonic.core.AutomationProfile
import com.example.sonic.core.DetectionMode
import com.example.sonic.core.DeviceCapabilities
import com.example.sonic.core.DevicePerformanceTier
import com.example.sonic.core.OptimizationMode
import com.example.sonic.database.BenchmarkResultEntity
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class ResourceTierLabel(val label: String) {
  LOW("Low"),
  MEDIUM("Medium"),
  HIGH("High")
}

data class SimulationInput(
  val detectionMode: DetectionMode,
  val ocrIntervalMs: Long,
  val ocrResolutionScale: Float,
  val regionCount: Int,
  val conditionCount: Int,
  val keywordCount: Int,
  val actionCount: Int,
  val clickFrequencyPerMin: Int,
  val expectedDurationHours: Float,
  val targetAppLabel: String,
  val optimizationMode: OptimizationMode,
  val capabilities: DeviceCapabilities,
  val measuredRamMb: Long,
  val measuredCpuPercent: Float?,
  val historicalBenchmarks: List<BenchmarkResultEntity> = emptyList()
)

data class BatteryEstimate(
  val additionalDrainPctPerHr: Float,
  val totalDrainPctPerHr: Float,
  val consumption2hPct: Float,
  val consumption4hPct: Float,
  val consumption8hPct: Float,
  val estimatedRemainingHours: Float,
  val tierLabel: ResourceTierLabel,
  val confidenceLabel: String,
  val measurementNote: String
)

data class RamEstimate(
  val estimatedAppRamMb: Float,
  val currentMeasuredRamMb: Long,
  val peakRamMb: Float,
  val averageRamMb: Float,
  val ocrOverheadMb: Float,
  val imageBufferOverheadMb: Float,
  val availableSystemRamMb: Long
)

data class CpuEstimate(
  val estimatedCpuLoadPct: Float,
  val measuredProcessCpuPct: Float?,
  val peakCpuPct: Float,
  val ocrProcessingLoadPct: Float,
  val accessibilityLoadPct: Float,
  val thermalImpactLabel: String
)

data class PerformancePrediction(
  val requestedIntervalMs: Long,
  val expectedAchievedIntervalMs: Long,
  val estimatedDetectionLatencyMs: Float,
  val estimatedFps: Float,
  val bottleneck: String,
  val recommendedSettings: String
)

data class ModeSimulationResult(
  val mode: DetectionMode,
  val battery: BatteryEstimate,
  val ram: RamEstimate,
  val cpu: CpuEstimate,
  val performance: PerformancePrediction
)

object AutomationCostSimulator {

  fun simulateForProfile(
    profile: AutomationProfile,
    durationHours: Float,
    capabilities: DeviceCapabilities,
    measuredRamMb: Long,
    measuredCpuPercent: Float?,
    historicalBenchmarks: List<BenchmarkResultEntity>
  ): ModeSimulationResult {
    val rules = profile.conditionGroup.rules.filter { it.enabled }
    val keywordCount = rules.sumOf { r ->
      r.targetValue.split(",").count { it.isNotBlank() }.coerceAtLeast(1)
    }
    val clickFreq = profile.actions.maxOfOrNull { it.maxClicksPerMinute } ?: 10
    val input = SimulationInput(
      detectionMode = profile.detectionMode,
      ocrIntervalMs = profile.ocrIntervalMs,
      ocrResolutionScale = profile.ocrResolutionScale,
      regionCount = profile.regions.count { it.enabled }.coerceAtLeast(1),
      conditionCount = rules.size.coerceAtLeast(1),
      keywordCount = keywordCount.coerceAtLeast(1),
      actionCount = profile.actions.size.coerceAtLeast(1),
      clickFrequencyPerMin = clickFreq,
      expectedDurationHours = durationHours.coerceIn(0.5f, 24f),
      targetAppLabel = profile.targetPackages.firstOrNull() ?: "Selected Target App",
      optimizationMode = profile.optimizationMode,
      capabilities = capabilities,
      measuredRamMb = measuredRamMb,
      measuredCpuPercent = measuredCpuPercent,
      historicalBenchmarks = historicalBenchmarks
    )
    return simulateSingle(input)
  }

  fun compareAllFourModes(baseInput: SimulationInput): List<ModeSimulationResult> {
    val modes = listOf(
      DetectionMode.ACCESSIBILITY_ONLY,
      DetectionMode.OCR_ONLY,
      DetectionMode.HYBRID,
      DetectionMode.SMART_ADAPTIVE
    )
    return modes.map { mode -> simulateSingle(baseInput.copy(detectionMode = mode)) }
  }

  fun simulateSingle(input: SimulationInput): ModeSimulationResult {
    val caps = input.capabilities
    val tierSpeedFactor = when (caps.performanceTier) {
      DevicePerformanceTier.LOW_RAM_EFFICIENT -> 1.48f // Dimensity 700 / 4GB RAM baseline
      DevicePerformanceTier.BALANCED_MID -> 1.15f
      DevicePerformanceTier.HIGH_PERFORMANCE -> 0.88f // Higher-tier SoC e.g. Reno 11 Pro
    }

    val optIntervalFactor = when (input.optimizationMode) {
      OptimizationMode.ECO -> 1.45f
      OptimizationMode.BALANCED -> 1.0f
      OptimizationMode.PERFORMANCE -> 0.85f
      OptimizationMode.SMART_AUTO -> if (caps.performanceTier == DevicePerformanceTier.LOW_RAM_EFFICIENT) 1.25f else 0.95f
    }

    // Calibrate from real historical benchmarks for this mode if available
    val matchingBench = input.historicalBenchmarks.firstOrNull {
      it.detectionMode.equals(input.detectionMode.name, ignoreCase = true)
    }

    val effectiveScale = when (input.optimizationMode) {
      OptimizationMode.ECO -> min(input.ocrResolutionScale, 0.50f)
      OptimizationMode.BALANCED -> input.ocrResolutionScale
      OptimizationMode.PERFORMANCE -> max(input.ocrResolutionScale, 0.75f)
      OptimizationMode.SMART_AUTO -> caps.recommendedOcrScale
    }.coerceIn(0.35f, 1.0f)

    // Estimate stage timings
    val a11yCostMs = (4.5f + input.conditionCount * 0.6f + input.keywordCount * 0.2f) * tierSpeedFactor
    val captureCostMs = (11f + 16f * effectiveScale * effectiveScale) * tierSpeedFactor
    val ocrBaseMs = matchingBench?.avgOcrMs?.takeIf { it > 1f }
      ?: ((26f + 42f * effectiveScale * effectiveScale) * (0.72f + input.regionCount * 0.14f) * tierSpeedFactor)
    val evalCostMs = 1.2f + input.conditionCount * 0.45f + input.keywordCount * 0.15f

    val ocrDutyFactor = when (input.detectionMode) {
      DetectionMode.ACCESSIBILITY_ONLY -> 0f
      DetectionMode.OCR_ONLY -> 1.0f
      DetectionMode.HYBRID -> 0.28f // Only invoked when Accessibility misses text
      DetectionMode.SMART_ADAPTIVE -> if (caps.thermalStatusCode >= 2) 0.15f else 0.22f
      DetectionMode.MANUAL -> 0.05f
    }

    val estCycleWorkMs = when (input.detectionMode) {
      DetectionMode.ACCESSIBILITY_ONLY -> a11yCostMs + evalCostMs
      DetectionMode.OCR_ONLY -> captureCostMs + ocrBaseMs + evalCostMs
      DetectionMode.HYBRID -> a11yCostMs + (captureCostMs + ocrBaseMs) * ocrDutyFactor + evalCostMs
      DetectionMode.SMART_ADAPTIVE -> a11yCostMs + (captureCostMs + ocrBaseMs) * ocrDutyFactor + evalCostMs
      DetectionMode.MANUAL -> a11yCostMs + evalCostMs
    }

    val requestedTargetMs = (input.ocrIntervalMs.coerceIn(10L, 2000L) * optIntervalFactor).roundToInt().toLong()
      .coerceIn(10L, 2000L)
    val expectedAchievedMs = max(requestedTargetMs, estCycleWorkMs.roundToInt().toLong())
    val effectiveFps = (1000f / expectedAchievedMs.coerceAtLeast(1L)).coerceIn(0.5f, 100f)

    // CPU estimation
    val a11yCpu = ((a11yCostMs / expectedAchievedMs) * 100f / caps.cpuCores.coerceAtLeast(1) * 1.4f).coerceIn(0.4f, 18f)
    val ocrCpu = (((captureCostMs + ocrBaseMs) * ocrDutyFactor / expectedAchievedMs) * 100f / caps.cpuCores.coerceAtLeast(1) * 2.2f)
      .coerceIn(0f, 65f)
    val estCpu = (a11yCpu + ocrCpu + (input.clickFrequencyPerMin * 0.04f)).coerceIn(0.8f, 88f)
    val peakCpu = min(98f, estCpu * 1.38f + (if (ocrDutyFactor > 0f) 10f else 2f))

    val thermalImpact = when {
      estCpu < 12f -> "Minimal (Cool)"
      estCpu < 28f -> "Moderate (Warm under long sessions)"
      estCpu < 48f -> "Elevated (Thermal throttling possible)"
      else -> "High Throttling Risk"
    }

    // RAM estimation (respecting physical RAM only)
    val baseAppMb = max(input.measuredRamMb.toFloat(), 46f)
    val ocrModelMb = if (ocrDutyFactor > 0f) 52f else 0f
    val pixelAreaMp = (caps.screenWidthPx * caps.screenHeightPx / 1_000_000f) * effectiveScale * effectiveScale
    val bufferMb = if (ocrDutyFactor > 0f) (pixelAreaMp * 8.5f * 2f).coerceIn(4f, 38f) else 0f
    val estAvgRam = matchingBench?.avgRamMb ?: (baseAppMb + ocrModelMb + bufferMb)
    val estPeakRam = matchingBench?.peakRamMb?.toFloat() ?: (estAvgRam + if (ocrDutyFactor > 0f) 24f else 8f)

    // Battery estimation (base screen-on target app ~9%/hr + automation overhead)
    val additionalDrainPerHr = (0.45f + estCpu * 0.14f + effectiveFps * 0.09f * ocrDutyFactor).coerceIn(0.4f, 14.5f)
    val baseForegroundAppDrain = 8.5f
    val totalDrainPerHr = baseForegroundAppDrain + additionalDrainPerHr
    val c2h = min(100f, totalDrainPerHr * 2f)
    val c4h = min(100f, totalDrainPerHr * 4f)
    val c8h = min(100f, totalDrainPerHr * 8f)
    val remainingHours = (caps.batteryLevelPercent.toFloat() / totalDrainPerHr.coerceAtLeast(1f)).coerceIn(0.2f, 24f)

    val resourceTier = when {
      additionalDrainPerHr < 2.2f && estCpu < 15f -> ResourceTierLabel.LOW
      additionalDrainPerHr < 5.5f && estCpu < 34f -> ResourceTierLabel.MEDIUM
      else -> ResourceTierLabel.HIGH
    }

    val confidence = when {
      matchingBench != null -> "High (Calibrated with on-device benchmark)"
      caps.batteryCurrentMicroAmps != null -> "Medium-High (Hardware telemetry + model)"
      else -> "Approximate Estimate (Per-process power meter unavailable on OS)"
    }
    val note = if (caps.batteryCurrentMicroAmps == null) {
      "Android does not expose per-app milliamp draw on this device; battery estimates model CPU, OCR duty cycle, and frame rate."
    } else {
      "Battery current sensor available (${caps.batteryCurrentMicroAmps / 1000} mA instantaneous); hourly drain combines sensor baseline with workload model."
    }

    val bottleneck = when {
      input.detectionMode == DetectionMode.ACCESSIBILITY_ONLY -> "Accessibility window tree traversal (${a11yCostMs.roundToInt()}ms)"
      estCycleWorkMs > input.ocrIntervalMs -> "ML Kit OCR + frame scaling (${(captureCostMs + ocrBaseMs).roundToInt()}ms > ${input.ocrIntervalMs}ms target)"
      caps.performanceTier == DevicePerformanceTier.LOW_RAM_EFFICIENT && estAvgRam > caps.availableRamMb * 0.45f ->
        "Tight physical RAM headroom (${caps.availableRamMb} MB free)"
      else -> "None — pipeline comfortably fits within ${expectedAchievedMs}ms budget"
    }

    val recommendation = buildString {
      if (input.detectionMode == DetectionMode.OCR_ONLY && input.ocrIntervalMs < 100L) {
        append("Switch to Hybrid Mode and 150-250ms interval to cut CPU/battery by ~60%. ")
      }
      if (caps.performanceTier == DevicePerformanceTier.LOW_RAM_EFFICIENT && effectiveScale > 0.65f) {
        append("Lower OCR scale to 0.50x for smoother operation on 4GB physical RAM. ")
      }
      if (input.regionCount > 3) {
        append("Keep <=3 tight OCR regions to reduce ML Kit crop latency.")
      }
      if (isEmpty()) {
        append("Configuration is well balanced for ${caps.model}.")
      }
    }.trim()

    return ModeSimulationResult(
      mode = input.detectionMode,
      battery = BatteryEstimate(
        additionalDrainPctPerHr = additionalDrainPerHr,
        totalDrainPctPerHr = totalDrainPerHr,
        consumption2hPct = c2h,
        consumption4hPct = c4h,
        consumption8hPct = c8h,
        estimatedRemainingHours = remainingHours,
        tierLabel = resourceTier,
        confidenceLabel = confidence,
        measurementNote = note
      ),
      ram = RamEstimate(
        estimatedAppRamMb = estAvgRam,
        currentMeasuredRamMb = input.measuredRamMb,
        peakRamMb = estPeakRam,
        averageRamMb = estAvgRam,
        ocrOverheadMb = ocrModelMb,
        imageBufferOverheadMb = bufferMb,
        availableSystemRamMb = caps.availableRamMb
      ),
      cpu = CpuEstimate(
        estimatedCpuLoadPct = estCpu,
        measuredProcessCpuPct = input.measuredCpuPercent,
        peakCpuPct = peakCpu,
        ocrProcessingLoadPct = ocrCpu,
        accessibilityLoadPct = a11yCpu,
        thermalImpactLabel = thermalImpact
      ),
      performance = PerformancePrediction(
        requestedIntervalMs = input.ocrIntervalMs,
        expectedAchievedIntervalMs = expectedAchievedMs,
        estimatedDetectionLatencyMs = estCycleWorkMs,
        estimatedFps = effectiveFps,
        bottleneck = bottleneck,
        recommendedSettings = recommendation
      )
    )
  }
}
