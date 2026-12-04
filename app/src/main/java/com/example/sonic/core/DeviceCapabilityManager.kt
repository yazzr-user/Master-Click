package com.example.sonic.core

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.view.WindowManager
import java.io.File
import kotlin.math.roundToLong

data class AdaptiveTuningResult(
  val effectiveIntervalMs: Long,
  val effectiveOcrScale: Float,
  val effectiveDetectionMode: DetectionMode,
  val maxInFlightFrames: Int,
  val throttlingReason: String?
)

class DeviceCapabilityManager(private val context: Context) {

  private var lastProcessCpuMs: Long = Process.getElapsedCpuTime()
  private var lastWallClockMs: Long = System.currentTimeMillis()

  fun detectCapabilities(): DeviceCapabilities {
    val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    val memInfo = ActivityManager.MemoryInfo()
    activityManager.getMemoryInfo(memInfo)

    // Physical RAM only — explicitly excludes virtual RAM / zRAM / OEM RAM expansion
    val totalPhysicalRamMb = memInfo.totalMem / (1024L * 1024L)
    val availableRamMb = memInfo.availMem / (1024L * 1024L)
    val isLowMem = memInfo.lowMemory

    val cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
    val socModel = readSocModel()
    val cpuMaxFreqMhz = readCpuMaxFreqMhz()

    val (widthPx, heightPx, densityDpi) = readDisplayMetrics()
    val (thermalCode, thermalLabel) = readThermalStatus()
    val (batteryPct, isCharging, batteryTempC, batteryCurrentUa) = readBatteryMetrics()

    val tier = when {
      totalPhysicalRamMb <= 4600L || cpuCores <= 4 -> DevicePerformanceTier.LOW_RAM_EFFICIENT
      totalPhysicalRamMb <= 7200L -> DevicePerformanceTier.BALANCED_MID
      else -> DevicePerformanceTier.HIGH_PERFORMANCE
    }

    val (recScale, recMinMs, recMaxMs, recMode, recOpt) = when (tier) {
      DevicePerformanceTier.LOW_RAM_EFFICIENT -> listOf(
        0.50f,
        150L,
        2000L,
        DetectionMode.HYBRID,
        OptimizationMode.ECO
      )
      DevicePerformanceTier.BALANCED_MID -> listOf(
        0.70f,
        80L,
        2000L,
        DetectionMode.HYBRID,
        OptimizationMode.BALANCED
      )
      DevicePerformanceTier.HIGH_PERFORMANCE -> listOf(
        0.85f,
        50L,
        2000L,
        DetectionMode.SMART_ADAPTIVE,
        OptimizationMode.SMART_AUTO
      )
    }

    return DeviceCapabilities(
      manufacturer = Build.MANUFACTURER.orEmpty(),
      model = Build.MODEL.orEmpty(),
      deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
      androidVersionRelease = Build.VERSION.RELEASE ?: "Unknown",
      sdkInt = Build.VERSION.SDK_INT,
      socModel = socModel,
      cpuCores = cpuCores,
      cpuMaxFreqMhz = cpuMaxFreqMhz,
      totalPhysicalRamMb = totalPhysicalRamMb,
      availableRamMb = availableRamMb,
      isLowMemorySystem = isLowMem,
      screenWidthPx = widthPx,
      screenHeightPx = heightPx,
      densityDpi = densityDpi,
      thermalStatusCode = thermalCode,
      thermalStatusLabel = thermalLabel,
      batteryLevelPercent = batteryPct,
      isCharging = isCharging,
      batteryTempCelsius = batteryTempC,
      batteryCurrentMicroAmps = batteryCurrentUa,
      performanceTier = tier,
      recommendedOcrScale = recScale as Float,
      recommendedMinIntervalMs = recMinMs as Long,
      recommendedMaxIntervalMs = recMaxMs as Long,
      recommendedMode = recMode as DetectionMode,
      recommendedOptMode = recOpt as OptimizationMode,
      mediaProjectionSupported = true,
      accessibilityDispatchSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
    )
  }

  fun computeAdaptiveTuning(
    requestedIntervalMs: Long,
    requestedScale: Float,
    requestedMode: DetectionMode,
    optimizationMode: OptimizationMode,
    capabilities: DeviceCapabilities,
    manualOverrideEnabled: Boolean,
    manualOcrScale: Float
  ): AdaptiveTuningResult {
    val clampedRequested = requestedIntervalMs.coerceIn(10L, 2000L)
    if (manualOverrideEnabled) {
      return AdaptiveTuningResult(
        effectiveIntervalMs = clampedRequested,
        effectiveOcrScale = manualOcrScale.coerceIn(0.30f, 1.0f),
        effectiveDetectionMode = requestedMode,
        maxInFlightFrames = 1,
        throttlingReason = null
      )
    }

    var scale = requestedScale.coerceIn(0.35f, 1.0f)
    var interval = clampedRequested
    var mode = requestedMode
    val reasons = mutableListOf<String>()

    when (optimizationMode) {
      OptimizationMode.ECO -> {
        scale = minOf(scale, 0.50f)
        interval = maxOf(interval, 250L)
        if (mode == DetectionMode.OCR_ONLY) mode = DetectionMode.HYBRID
        reasons.add("Eco profile active")
      }
      OptimizationMode.BALANCED -> {
        scale = minOf(scale, capabilities.recommendedOcrScale)
        interval = maxOf(interval, if (capabilities.performanceTier == DevicePerformanceTier.LOW_RAM_EFFICIENT) 120L else 60L)
      }
      OptimizationMode.PERFORMANCE -> {
        scale = maxOf(scale, if (capabilities.performanceTier == DevicePerformanceTier.LOW_RAM_EFFICIENT) 0.65f else 0.85f)
      }
      OptimizationMode.SMART_AUTO -> {
        scale = capabilities.recommendedOcrScale
        interval = maxOf(interval, capabilities.recommendedMinIntervalMs)
        if (mode == DetectionMode.SMART_ADAPTIVE && capabilities.performanceTier == DevicePerformanceTier.LOW_RAM_EFFICIENT) {
          mode = DetectionMode.HYBRID
        }
      }
    }

    // Physical RAM guard (critical for 4GB physical RAM devices like Realme 8 5G)
    if (capabilities.isLowMemorySystem || capabilities.availableRamMb < 650L) {
      scale = minOf(scale, 0.45f)
      interval = maxOf(interval, 300L)
      reasons.add("Low physical RAM (${capabilities.availableRamMb} MB free)")
    }

    // Thermal guard (never exceed safe operating limits just to hit a target)
    if (capabilities.thermalStatusCode >= 3) { // THERMAL_STATUS_SEVERE+
      scale = minOf(scale, 0.40f)
      interval = maxOf(interval, 500L)
      if (mode == DetectionMode.OCR_ONLY) mode = DetectionMode.HYBRID
      reasons.add("Thermal throttling (${capabilities.thermalStatusLabel})")
    } else if (capabilities.thermalStatusCode == 2) { // MODERATE
      scale = minOf(scale, 0.60f)
      interval = maxOf(interval, 200L)
      reasons.add("Elevated temperature (${capabilities.thermalStatusLabel})")
    }

    // Battery guard
    if (!capabilities.isCharging && capabilities.batteryLevelPercent <= 15) {
      scale = minOf(scale, 0.45f)
      interval = maxOf(interval, 400L)
      reasons.add("Low battery (${capabilities.batteryLevelPercent}%)")
    }

    return AdaptiveTuningResult(
      effectiveIntervalMs = interval.coerceIn(10L, 2000L),
      effectiveOcrScale = scale.coerceIn(0.35f, 1.0f),
      effectiveDetectionMode = mode,
      maxInFlightFrames = 1,
      throttlingReason = reasons.takeIf { it.isNotEmpty() }?.joinToString(" • ")
    )
  }

  /**
   * Measures our own process CPU load percentage using android.os.Process.getElapsedCpuTime().
   * Returns null if delta wall time is too small.
   */
  fun sampleProcessCpuPercent(): Float? {
    val nowWall = System.currentTimeMillis()
    val nowCpu = Process.getElapsedCpuTime()
    val deltaWall = nowWall - lastWallClockMs
    val deltaCpu = nowCpu - lastProcessCpuMs
    if (deltaWall < 200L) return null
    lastWallClockMs = nowWall
    lastProcessCpuMs = nowCpu
    val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
    return ((deltaCpu.toFloat() / (deltaWall.toFloat() * cores)) * 100f).coerceIn(0f, 100f)
  }

  fun sampleAppRamUsedMb(): Long {
    val rt = Runtime.getRuntime()
    val javaUsed = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)
    val nativeUsed = android.os.Debug.getNativeHeapAllocatedSize() / (1024L * 1024L)
    return (javaUsed + nativeUsed).coerceAtLeast(1L)
  }

  fun listLaunchableApps(): List<InstalledAppInfo> {
    val pm = context.packageManager
    val launcherIntent = Intent(Intent.ACTION_MAIN, null).apply {
      addCategory(Intent.CATEGORY_LAUNCHER)
    }
    val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      pm.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0L))
    } else {
      @Suppress("DEPRECATION")
      pm.queryIntentActivities(launcherIntent, 0)
    }

    val selfPkg = context.packageName
    return resolveInfos
      .mapNotNull { info ->
        val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
        if (pkg == selfPkg) return@mapNotNull null
        val label = info.loadLabel(pm)?.toString()?.trim().takeUnless { it.isNullOrEmpty() } ?: pkg
        val isSystem = (info.activityInfo.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        InstalledAppInfo(packageName = pkg, appName = label, isSystemApp = isSystem)
      }
      .distinctBy { it.packageName }
      .sortedWith(compareBy<InstalledAppInfo> { it.isSystemApp }.thenBy { it.appName.lowercase() })
  }

  private fun readSocModel(): String {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      val soc = Build.SOC_MODEL
      if (!soc.isNullOrBlank() && soc != Build.UNKNOWN) return soc
    }
    return Build.HARDWARE.takeIf { it.isNotBlank() } ?: Build.BOARD
  }

  private fun readCpuMaxFreqMhz(): Int? {
    return try {
      val file = File("/sys/devices/system/cpu/cpu0/cpufreq/cpuinfo_max_freq")
      if (file.exists() && file.canRead()) {
        val khz = file.readText().trim().toLongOrNull() ?: return null
        (khz / 1000L).toInt()
      } else null
    } catch (_: Throwable) {
      null
    }
  }

  private fun readDisplayMetrics(): Triple<Int, Int, Int> {
    val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      val bounds = wm.currentWindowMetrics.bounds
      val density = context.resources.displayMetrics.densityDpi
      Triple(bounds.width(), bounds.height(), density)
    } else {
      val dm = context.resources.displayMetrics
      Triple(dm.widthPixels, dm.heightPixels, dm.densityDpi)
    }
  }

  private fun readThermalStatus(): Pair<Int, String> {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
      val code = pm.currentThermalStatus
      val label = when (code) {
        PowerManager.THERMAL_STATUS_NONE -> "Normal"
        PowerManager.THERMAL_STATUS_LIGHT -> "Light Warmth"
        PowerManager.THERMAL_STATUS_MODERATE -> "Moderate Heat"
        PowerManager.THERMAL_STATUS_SEVERE -> "Severe Throttling"
        PowerManager.THERMAL_STATUS_CRITICAL -> "Critical Thermal"
        PowerManager.THERMAL_STATUS_EMERGENCY -> "Emergency Thermal"
        PowerManager.THERMAL_STATUS_SHUTDOWN -> "Shutdown Risk"
        else -> "Normal"
      }
      return code to label
    }
    return 0 to "Unavailable (< Android 10)"
  }

  private data class BatteryReading(
    val percent: Int,
    val charging: Boolean,
    val tempC: Float?,
    val currentUa: Int?
  )

  private fun readBatteryMetrics(): BatteryReading {
    val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
    val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).roundToLong().toInt() else 100
    val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
    val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
    val rawTemp = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
    val tempC = if (rawTemp != Int.MIN_VALUE && rawTemp > 0) rawTemp / 10f else null

    val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
    val currentUa = try {
      val c = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
      if (c != null && c != Int.MIN_VALUE && c != 0) c else null
    } catch (_: Throwable) {
      null
    }
    return BatteryReading(pct.coerceIn(0, 100), charging, tempC, currentUa)
  }
}
