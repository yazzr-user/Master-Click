package com.example.sonic.benchmark

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import com.example.sonic.accessibility.SonicAccessibilityService
import com.example.sonic.conditions.ConditionEvaluator
import com.example.sonic.core.AutomationProfile
import com.example.sonic.core.DetectionMode
import com.example.sonic.core.DeviceCapabilityManager
import com.example.sonic.database.BenchmarkResultEntity
import com.example.sonic.database.SonicRepository
import com.example.sonic.ocr.OcrEngine
import com.example.sonic.ocr.ScreenCaptureManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class BenchmarkLiveProgress(
  val isRunning: Boolean = false,
  val profileName: String = "",
  val mode: DetectionMode = DetectionMode.HYBRID,
  val durationSeconds: Int = 60,
  val elapsedSeconds: Int = 0,
  val framesProcessed: Int = 0,
  val droppedFrames: Int = 0,
  val currentRamMb: Long = 0L,
  val peakRamMb: Long = 0L,
  val currentCpuPct: Float? = null,
  val lastOcrMs: Long = 0L,
  val lastTotalLatencyMs: Long = 0L,
  val batteryTempC: Float? = null,
  val thermalStatus: String = "Normal",
  val statusMessage: String = "Ready to benchmark"
)

class BenchmarkEngine(
  private val context: Context,
  private val repository: SonicRepository,
  private val capabilityManager: DeviceCapabilityManager,
  private val ocrEngine: OcrEngine,
  private val screenCaptureManager: ScreenCaptureManager
) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private val _progressFlow = MutableStateFlow(BenchmarkLiveProgress())
  val progressFlow: StateFlow<BenchmarkLiveProgress> = _progressFlow.asStateFlow()

  private var benchJob: Job? = null

  fun startBenchmark(profile: AutomationProfile, mode: DetectionMode, durationSeconds: Int) {
    stopBenchmark()
    val safeDuration = durationSeconds.coerceIn(10, 3600)
    benchJob = scope.launch {
      val startCaps = capabilityManager.detectCapabilities()
      val batteryStart = startCaps.batteryLevelPercent
      val tempStart = startCaps.batteryTempCelsius
      val startWallMs = SystemClock.elapsedRealtime()
      val endWallMs = startWallMs + safeDuration * 1000L

      val ramSamples = mutableListOf<Long>()
      val cpuSamples = mutableListOf<Float>()
      val ocrSamples = mutableListOf<Long>()
      val captureSamples = mutableListOf<Long>()
      val latencySamples = mutableListOf<Long>()
      var frames = 0
      var dropped = 0
      var peakRam = 0L
      var thermalThrottled = false

      // Reusable test frame when MediaProjection isn't active during benchmark
      val fallbackBitmap = createBenchmarkTestBitmap(
        width = (startCaps.screenWidthPx * 0.5f).toInt().coerceIn(360, 720),
        height = (startCaps.screenHeightPx * 0.5f).toInt().coerceIn(640, 1280)
      )

      _progressFlow.value = BenchmarkLiveProgress(
        isRunning = true,
        profileName = profile.name,
        mode = mode,
        durationSeconds = safeDuration,
        statusMessage = "Benchmarking ${mode.displayName}..."
      )

      try {
        while (isActive && SystemClock.elapsedRealtime() < endWallMs) {
          val cycleStart = SystemClock.elapsedRealtime()
          val caps = capabilityManager.detectCapabilities()
          if (caps.thermalStatusCode >= 3) thermalThrottled = true

          val ramMb = capabilityManager.sampleAppRamUsedMb()
          ramSamples.add(ramMb)
          if (ramMb > peakRam) peakRam = ramMb

          capabilityManager.sampleProcessCpuPercent()?.let { cpuSamples.add(it) }

          var capMs = 0L
          var ocrMs = 0L

          val a11yElements = if (mode != DetectionMode.OCR_ONLY) {
            SonicAccessibilityService.instance?.refreshSnapshotNow()?.elements ?: emptyList()
          } else emptyList()

          if (mode == DetectionMode.OCR_ONLY || mode == DetectionMode.HYBRID || mode == DetectionMode.SMART_ADAPTIVE) {
            val liveFrame = if (screenCaptureManager.isReady) screenCaptureManager.captureLatestFrame() else null
            if (liveFrame != null) {
              capMs = liveFrame.captureDurationMs
              captureSamples.add(capMs)
              try {
                val res = ocrEngine.recognizeRegions(
                  fullBitmap = liveFrame.bitmap,
                  regions = profile.regions,
                  scaleFactor = profile.ocrResolutionScale,
                  forceScanIfUnchanged = true
                )
                ocrMs = res.ocrDurationMs
                ocrSamples.add(ocrMs)
              } finally {
                liveFrame.bitmap.recycle()
              }
            } else {
              // Run genuine ML Kit OCR against a device-scaled test canvas so real SoC ML Kit speed is measured
              val tCap0 = SystemClock.elapsedRealtime()
              val copy = fallbackBitmap.copy(Bitmap.Config.ARGB_8888, false)
              capMs = (SystemClock.elapsedRealtime() - tCap0).coerceAtLeast(1L)
              captureSamples.add(capMs)
              try {
                val res = ocrEngine.recognizeRegions(
                  fullBitmap = copy,
                  regions = profile.regions,
                  scaleFactor = profile.ocrResolutionScale,
                  forceScanIfUnchanged = true
                )
                ocrMs = res.ocrDurationMs
                ocrSamples.add(ocrMs)
              } finally {
                copy.recycle()
              }
            }
          }

          ConditionEvaluator.evaluateGroup(profile.conditionGroup, a11yElements, profile.regions)

          val cycleLatency = (SystemClock.elapsedRealtime() - cycleStart).coerceAtLeast(1L)
          latencySamples.add(cycleLatency)
          frames++
          if (cycleLatency > profile.ocrIntervalMs * 1.5f) {
            dropped++
          }

          val elapsedSec = ((SystemClock.elapsedRealtime() - startWallMs) / 1000L).toInt()
          _progressFlow.value = BenchmarkLiveProgress(
            isRunning = true,
            profileName = profile.name,
            mode = mode,
            durationSeconds = safeDuration,
            elapsedSeconds = elapsedSec.coerceAtMost(safeDuration),
            framesProcessed = frames,
            droppedFrames = dropped,
            currentRamMb = ramMb,
            peakRamMb = peakRam,
            currentCpuPct = cpuSamples.lastOrNull(),
            lastOcrMs = ocrMs,
            lastTotalLatencyMs = cycleLatency,
            batteryTempC = caps.batteryTempCelsius,
            thermalStatus = caps.thermalStatusLabel,
            statusMessage = "Running (${elapsedSec}s / ${safeDuration}s) • ${frames} cycles"
          )

          val remaining = (profile.ocrIntervalMs - cycleLatency).coerceAtLeast(15L)
          delay(remaining)
        }

        val endCaps = capabilityManager.detectCapabilities()
        val actualElapsedSec = ((SystemClock.elapsedRealtime() - startWallMs) / 1000f).coerceAtLeast(1f)
        val avgRam = ramSamples.average().toFloat()
        val avgCpu = if (cpuSamples.isNotEmpty()) cpuSamples.average().toFloat() else null
        val avgOcr = if (ocrSamples.isNotEmpty()) ocrSamples.average().toFloat() else 0f
        val avgCap = if (captureSamples.isNotEmpty()) captureSamples.average().toFloat() else 0f
        val avgTotal = if (latencySamples.isNotEmpty()) latencySamples.average().toFloat() else 0f
        val fps = frames / actualElapsedSec

        val recSummary = buildRecommendation(
          requestedInterval = profile.ocrIntervalMs,
          avgLatencyMs = avgTotal,
          peakRamMb = peakRam,
          availRamMb = endCaps.availableRamMb,
          thermalThrottled = thermalThrottled,
          mode = mode
        )

        repository.saveBenchmarkResult(
          BenchmarkResultEntity(
            profileId = profile.id,
            profileName = profile.name,
            detectionMode = mode.name,
            durationSeconds = actualElapsedSec.toInt(),
            avgRamMb = avgRam,
            peakRamMb = peakRam,
            avgCpuPercent = avgCpu,
            avgOcrMs = avgOcr,
            avgCaptureMs = avgCap,
            avgTotalLatencyMs = avgTotal,
            actualFps = fps,
            batteryStartPct = batteryStart,
            batteryEndPct = endCaps.batteryLevelPercent,
            tempStartC = tempStart,
            tempEndC = endCaps.batteryTempCelsius,
            thermalThrottled = thermalThrottled,
            frameCount = frames,
            droppedFrames = dropped,
            recommendationSummary = recSummary
          )
        )

        _progressFlow.value = _progressFlow.value.copy(
          isRunning = false,
          elapsedSeconds = safeDuration,
          statusMessage = "Completed: $frames cycles • Avg ${avgTotal.toInt()}ms • $recSummary"
        )
      } finally {
        fallbackBitmap.recycle()
      }
    }
  }

  fun stopBenchmark() {
    benchJob?.cancel()
    benchJob = null
    if (_progressFlow.value.isRunning) {
      _progressFlow.value = _progressFlow.value.copy(
        isRunning = false,
        statusMessage = "Benchmark stopped"
      )
    }
  }

  private fun buildRecommendation(
    requestedInterval: Long,
    avgLatencyMs: Float,
    peakRamMb: Long,
    availRamMb: Long,
    thermalThrottled: Boolean,
    mode: DetectionMode
  ): String {
    val notes = mutableListOf<String>()
    if (avgLatencyMs > requestedInterval) {
      notes.add("Raise interval from ${requestedInterval}ms to ${(avgLatencyMs * 1.2f).toInt()}ms for zero frame drops")
    }
    if (thermalThrottled) {
      notes.add("Thermal throttling observed; switch to Hybrid or Eco Mode")
    }
    if (peakRamMb > availRamMb * 0.4f) {
      notes.add("Reduce OCR resolution scale to 0.50x to preserve physical RAM")
    }
    if (mode == DetectionMode.OCR_ONLY && avgLatencyMs > 45f) {
      notes.add("Hybrid Mode recommended over OCR-Only to cut continuous ML Kit load")
    }
    return if (notes.isEmpty()) "Optimal configuration verified on this hardware." else notes.joinToString(" • ")
  }

  private fun createBenchmarkTestBitmap(width: Int, height: Int): Bitmap {
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    canvas.drawColor(Color.parseColor("#0F172A"))
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.WHITE
      textSize = 36f
    }
    canvas.drawText("Fare ₹50 • Peelamedu Pickup", 40f, height * 0.35f, paint)
    canvas.drawText("Confirm Ride Offer", 40f, height * 0.82f, paint)
    return bmp
  }
}
