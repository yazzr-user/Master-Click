package com.example.sonic.automation

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import com.example.sonic.accessibility.SonicAccessibilityService
import com.example.sonic.conditions.ConditionEvaluator
import com.example.sonic.conditions.DetectedElement
import com.example.sonic.conditions.WorkflowStateTracker
import com.example.sonic.core.AutomationProfile
import com.example.sonic.core.AutomationRunState
import com.example.sonic.core.DetectionMode
import com.example.sonic.core.DeviceCapabilityManager
import com.example.sonic.core.OptimizationMode
import com.example.sonic.core.TelemetrySnapshot
import com.example.sonic.database.PersistentAppSettings
import com.example.sonic.database.SonicRepository
import com.example.sonic.ocr.OcrEngine
import com.example.sonic.ocr.ScreenCaptureManager
import com.example.sonic.widget.SonicWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class AutomationCoordinator(
  private val context: Context,
  private val repository: SonicRepository,
  val capabilityManager: DeviceCapabilityManager
) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private val notificationHelper = NotificationHelper(context)
  private val clickEngine = ClickEngine()
  val ocrEngine = OcrEngine()
  val screenCaptureManager = ScreenCaptureManager(context)
  private val workflowTracker = WorkflowStateTracker()

  private val _telemetryFlow = MutableStateFlow(TelemetrySnapshot())
  val telemetryFlow: StateFlow<TelemetrySnapshot> = _telemetryFlow.asStateFlow()

  private var loopJob: Job? = null
  private var latestSettings = PersistentAppSettings()
  private var approvedActionId: String? = null

  private var cycleCount = 0L
  private var totalLatencyAccum = 0L
  private var maxLatencyObserved = 0L
  private var lastCycleEndWall = 0L

  init {
    scope.launch {
      repository.settingsDataStore.settingsFlow.collect { settings ->
        latestSettings = settings
        val profile = repository.getProfileById(settings.activeProfileId)
          ?: repository.getAllProfilesOnce().firstOrNull()
        updateBaseTelemetry(settings, profile)
        if (!settings.masterSwitchOn) {
          stopLoopInternal(AutomationRunState.STOPPED)
        }
      }
    }
    scope.launch {
      SonicAccessibilityService.snapshotFlow.collect { a11y ->
        _telemetryFlow.value = _telemetryFlow.value.copy(
          accessibilityReady = a11y.serviceConnected,
          foregroundPackage = a11y.foregroundPackage.ifBlank { _telemetryFlow.value.foregroundPackage }
        )
      }
    }
  }

  fun refreshPermissionAndDeviceTelemetry() {
    val caps = capabilityManager.detectCapabilities()
    val a11yReady = SonicAccessibilityService.isServiceConnected()
    val overlayReady = Settings.canDrawOverlays(context)
    val notifReady = notificationHelper.canPostNotifications()
    val ramUsed = capabilityManager.sampleAppRamUsedMb()
    val cpu = capabilityManager.sampleProcessCpuPercent()

    _telemetryFlow.value = _telemetryFlow.value.copy(
      accessibilityReady = a11yReady,
      mediaProjectionReady = screenCaptureManager.isReady,
      overlayReady = overlayReady,
      notificationReady = notifReady,
      ramUsedMb = ramUsed,
      ramAvailMb = caps.availableRamMb,
      totalPhysicalRamMb = caps.totalPhysicalRamMb,
      batteryPercent = caps.batteryLevelPercent,
      batteryTempCelsius = caps.batteryTempCelsius,
      thermalStatusLabel = caps.thermalStatusLabel,
      cpuLoadPercent = cpu ?: _telemetryFlow.value.cpuLoadPercent
    )
  }

  fun setMasterSwitch(enabled: Boolean) {
    scope.launch {
      repository.settingsDataStore.setMasterSwitch(enabled)
      val profile = repository.getProfileById(latestSettings.activeProfileId)
      if (!enabled) {
        stopLoopInternal(AutomationRunState.STOPPED)
        repository.logActivity(
          "INFO",
          "MASTER_OFF",
          _telemetryFlow.value.foregroundPackage,
          profile?.id.orEmpty(),
          profile?.name ?: "None",
          "Global master switch turned OFF — all pending actions cancelled"
        )
        if (latestSettings.notificationConfig.onAutomationStopped) {
          notificationHelper.postAlert("Automation Stopped", "Master switch turned OFF.", latestSettings.notificationConfig)
        }
      } else {
        _telemetryFlow.value = _telemetryFlow.value.copy(
          masterSwitchOn = true,
          runState = AutomationRunState.IDLE_ARMED
        )
        startAutomationLoop()
      }
      SonicWidgetProvider.requestWidgetRefresh(context)
    }
  }

  fun startAutomationLoop() {
    scope.launch {
      if (!latestSettings.masterSwitchOn) {
        repository.settingsDataStore.setMasterSwitch(true)
      }
      if (loopJob?.isActive == true) return@launch

      val profile = repository.getProfileById(latestSettings.activeProfileId)
        ?: repository.getAllProfilesOnce().firstOrNull()
      if (profile == null) {
        repository.logActivity("WARN", "NO_PROFILE", "", "", "None", "No automation profile selected")
        return@launch
      }

      workflowTracker.reset()
      clickEngine.resetProtectionState()
      approvedActionId = null
      cycleCount = 0L
      totalLatencyAccum = 0L
      maxLatencyObserved = 0L
      lastCycleEndWall = SystemClock.elapsedRealtime()

      if (latestSettings.notificationConfig.onAutomationStarted) {
        notificationHelper.postAlert(
          "Automation Armed",
          "Profile '${profile.name}' monitoring (${profile.detectionMode.displayName})",
          latestSettings.notificationConfig
        )
      }
      repository.logActivity("INFO", "START", "", profile.id, profile.name, "Started automation loop (${profile.detectionMode.displayName})")

      _telemetryFlow.value = _telemetryFlow.value.copy(
        masterSwitchOn = true,
        runState = AutomationRunState.RUNNING,
        activeProfileId = profile.id,
        activeProfileName = profile.name
      )
      SonicWidgetProvider.requestWidgetRefresh(context)

      loopJob = scope.launch {
        runHybridDetectionLoop()
      }
    }
  }

  fun pauseAutomation() {
    if (_telemetryFlow.value.runState == AutomationRunState.RUNNING) {
      _telemetryFlow.value = _telemetryFlow.value.copy(runState = AutomationRunState.PAUSED)
      SonicWidgetProvider.requestWidgetRefresh(context)
    }
  }

  fun resumeAutomation() {
    if (_telemetryFlow.value.masterSwitchOn) {
      if (loopJob?.isActive != true) {
        startAutomationLoop()
      } else {
        _telemetryFlow.value = _telemetryFlow.value.copy(runState = AutomationRunState.RUNNING)
        SonicWidgetProvider.requestWidgetRefresh(context)
      }
    }
  }

  fun emergencyStop() {
    scope.launch {
      repository.settingsDataStore.setMasterSwitch(false)
      stopLoopInternal(AutomationRunState.EMERGENCY_STOPPED)
      screenCaptureManager.stopProjection()
      repository.logActivity(
        "WARN",
        "EMERGENCY_STOP",
        _telemetryFlow.value.foregroundPackage,
        _telemetryFlow.value.activeProfileId,
        _telemetryFlow.value.activeProfileName,
        "EMERGENCY STOP triggered — capture and all actions halted immediately"
      )
      SonicWidgetProvider.requestWidgetRefresh(context)
    }
  }

  fun approvePendingConfirmation() {
    val pending = _telemetryFlow.value.pendingConfirmation ?: return
    approvedActionId = pending.actionId
    _telemetryFlow.value = _telemetryFlow.value.copy(pendingConfirmation = null)
  }

  fun rejectPendingConfirmation() {
    _telemetryFlow.value = _telemetryFlow.value.copy(
      pendingConfirmation = null,
      lastClickAction = "Rejected by user"
    )
  }

  fun toggleMonitoringPaused() {
    _telemetryFlow.value = _telemetryFlow.value.copy(
      monitoringPaused = !_telemetryFlow.value.monitoringPaused
    )
  }

  /**
   * Executes one immediate deterministic evaluation cycle (used by Manual Mode & Test Mode Lab).
   */
  suspend fun runManualOrTestEvaluation(
    profile: AutomationProfile,
    sampleElements: List<DetectedElement> = emptyList()
  ) {
    val a11ySnap = SonicAccessibilityService.instance?.refreshSnapshotNow()
      ?: SonicAccessibilityService.snapshotFlow.value
    val elements = if (sampleElements.isNotEmpty()) sampleElements else a11ySnap.elements
    val t0 = SystemClock.elapsedRealtime()
    val evalResult = ConditionEvaluator.evaluateGroup(profile.conditionGroup, elements, profile.regions, workflowTracker)
    val evalMs = (SystemClock.elapsedRealtime() - t0).coerceAtLeast(1L)

    val caps = capabilityManager.detectCapabilities()
    val clickOutcome = if (evalResult.matched) {
      clickEngine.executeActions(
        actions = profile.actions,
        matchedElements = evalResult.matchedElements,
        screenWidthPx = caps.screenWidthPx,
        screenHeightPx = caps.screenHeightPx,
        targetAppPackage = a11ySnap.foregroundPackage.ifBlank { profile.targetPackages.firstOrNull().orEmpty() },
        isMasterSwitchOn = { latestSettings.masterSwitchOn || latestSettings.testModeEnabled },
        isTestMode = latestSettings.testModeEnabled || profile.detectionMode == DetectionMode.MANUAL,
        userConfirmedActionId = approvedActionId,
        onRequestConfirmation = { pending ->
          _telemetryFlow.value = _telemetryFlow.value.copy(pendingConfirmation = pending)
        },
        onVerifySuccess = { verifyText ->
          val nextSnap = SonicAccessibilityService.instance?.refreshSnapshotNow()
          nextSnap?.elements?.any { it.text.contains(verifyText, ignoreCase = true) } == true
        }
      )
    } else null

    _telemetryFlow.value = _telemetryFlow.value.copy(
      lastAccessibilityText = elements.filter { it.source == "ACCESSIBILITY" }.joinToString(" | ") { it.text }.take(240),
      lastDetectedText = elements.joinToString(" | ") { it.text }.take(240),
      matchedConditions = evalResult.matchedRuleNames,
      currentWorkflowStep = evalResult.summary,
      conditionEvalMs = evalMs,
      clickDurationMs = clickOutcome?.clickDurationMs ?: 0L,
      lastClickAction = clickOutcome?.targetSummary ?: _telemetryFlow.value.lastClickAction,
      simulatedHighlightRects = evalResult.highlights
    )
    repository.logActivity(
      level = if (evalResult.matched) "MATCH" else "INFO",
      eventType = if (latestSettings.testModeEnabled) "TEST_SCAN" else "MANUAL_SCAN",
      packageName = a11ySnap.foregroundPackage,
      profileId = profile.id,
      profileName = profile.name,
      message = "${evalResult.summary}${clickOutcome?.let { " -> ${it.targetSummary}" }.orEmpty()}",
      latencyMs = evalMs + (clickOutcome?.clickDurationMs ?: 0L)
    )
  }

  private suspend fun runHybridDetectionLoop() {
    while (scope.isActive && latestSettings.masterSwitchOn) {
      val runState = _telemetryFlow.value.runState
      if (runState == AutomationRunState.PAUSED) {
        delay(250L)
        continue
      }
      if (runState == AutomationRunState.STOPPED || runState == AutomationRunState.EMERGENCY_STOPPED) {
        break
      }

      val profile = repository.getProfileById(latestSettings.activeProfileId)
      if (profile == null || !profile.enabled) {
        delay(400L)
        continue
      }

      val cycleStart = SystemClock.elapsedRealtime()
      val caps = capabilityManager.detectCapabilities()
      val a11ySnap = SonicAccessibilityService.instance?.refreshSnapshotNow()
        ?: SonicAccessibilityService.snapshotFlow.value
      val fgPkg = a11ySnap.foregroundPackage

      // Per-app override resolution
      val appOverride = profile.appOverrides.firstOrNull { it.packageName == fgPkg }
      if (appOverride != null && !appOverride.enabled) {
        delay(350L)
        continue
      }

      val fgAllowed = when {
        latestSettings.testModeEnabled -> true
        profile.targetPackages.isEmpty() -> false // Module 8: strictly require selected target apps outside test mode
        else -> fgPkg in profile.targetPackages
      }

      if (!fgAllowed) {
        _telemetryFlow.value = _telemetryFlow.value.copy(
          foregroundPackage = fgPkg,
          foregroundAppAllowed = false,
          runState = AutomationRunState.IDLE_ARMED,
          currentWorkflowStep = if (profile.targetPackages.isEmpty()) {
            "Select target app(s) in Profile Manager"
          } else {
            "Waiting for target app (current: ${fgPkg.ifBlank { "unknown" }})"
          }
        )
        delay(300L)
        continue
      }

      val requestedInterval = appOverride?.customOcrIntervalMs ?: profile.ocrIntervalMs
      val requestedMode = appOverride?.customDetectionMode ?: profile.detectionMode
      val requestedOpt = appOverride?.customOptimizationMode ?: profile.optimizationMode

      val tuning = capabilityManager.computeAdaptiveTuning(
        requestedIntervalMs = requestedInterval,
        requestedScale = profile.ocrResolutionScale,
        requestedMode = requestedMode,
        optimizationMode = requestedOpt,
        capabilities = caps,
        manualOverrideEnabled = latestSettings.manualOverrideEnabled,
        manualOcrScale = latestSettings.manualOcrScale
      )

      var captureMs = 0L
      var ocrMs = 0L
      var ocrText = ""
      val a11yElements = a11ySnap.elements
      val a11yText = a11yElements.joinToString(" | ") { it.text }.take(240)
      var combinedElements: List<DetectedElement> = a11yElements

      // Step 1: Accessibility evaluation (Hybrid Step 1-3)
      val evalStart = SystemClock.elapsedRealtime()
      var evalResult = if (tuning.effectiveDetectionMode != DetectionMode.OCR_ONLY) {
        ConditionEvaluator.evaluateGroup(profile.conditionGroup, a11yElements, profile.regions, workflowTracker)
      } else null

      // Step 2: Invoke OCR if OCR_ONLY or Hybrid/SmartAdaptive needs missing text
      val shouldInvokeOcr = when (tuning.effectiveDetectionMode) {
        DetectionMode.OCR_ONLY -> true
        DetectionMode.HYBRID -> evalResult?.matched != true
        DetectionMode.SMART_ADAPTIVE -> evalResult?.matched != true && caps.thermalStatusCode < 3
        DetectionMode.ACCESSIBILITY_ONLY, DetectionMode.MANUAL -> false
      }

      if (shouldInvokeOcr && screenCaptureManager.isReady) {
        val frame = screenCaptureManager.captureLatestFrame()
        if (frame == null) {
          _telemetryFlow.value = _telemetryFlow.value.copy(droppedFrames = _telemetryFlow.value.droppedFrames + 1)
        } else {
          captureMs = frame.captureDurationMs
          try {
            val ocrBatch = ocrEngine.recognizeRegions(
              fullBitmap = frame.bitmap,
              regions = profile.regions,
              scaleFactor = tuning.effectiveOcrScale
            )
            ocrMs = ocrBatch.ocrDurationMs
            ocrText = ocrBatch.fullText
            if (ocrBatch.elements.isNotEmpty()) {
              combinedElements = a11yElements + ocrBatch.elements
              evalResult = ConditionEvaluator.evaluateGroup(profile.conditionGroup, combinedElements, profile.regions, workflowTracker)
            }
          } catch (t: Throwable) {
            _telemetryFlow.value = _telemetryFlow.value.copy(errorCount = _telemetryFlow.value.errorCount + 1)
            repository.logActivity("ERROR", "OCR_ERROR", fgPkg, profile.id, profile.name, "OCR failed: ${t.message}")
          } finally {
            frame.bitmap.recycle()
          }
        }
      }

      val finalEval = evalResult ?: ConditionEvaluator.evaluateGroup(profile.conditionGroup, combinedElements, profile.regions, workflowTracker)
      val evalMs = (SystemClock.elapsedRealtime() - evalStart - ocrMs).coerceAtLeast(1L)

      var clickMs = 0L
      var lastClickMsg = _telemetryFlow.value.lastClickAction

      if (finalEval.matched && latestSettings.masterSwitchOn) {
        if (latestSettings.notificationConfig.onConditionMatched) {
          notificationHelper.postAlert("Condition Matched", finalEval.summary, latestSettings.notificationConfig)
        }
        repository.settingsDataStore.setLastConditionSummary(finalEval.summary)

        val clickOutcome = clickEngine.executeActions(
          actions = profile.actions,
          matchedElements = finalEval.matchedElements,
          screenWidthPx = caps.screenWidthPx,
          screenHeightPx = caps.screenHeightPx,
          targetAppPackage = fgPkg,
          isMasterSwitchOn = { latestSettings.masterSwitchOn },
          isTestMode = latestSettings.testModeEnabled,
          userConfirmedActionId = approvedActionId,
          onRequestConfirmation = { pending ->
            _telemetryFlow.value = _telemetryFlow.value.copy(pendingConfirmation = pending)
          },
          onVerifySuccess = { verifyText ->
            SonicAccessibilityService.instance?.refreshSnapshotNow()?.elements
              ?.any { it.text.contains(verifyText, ignoreCase = true) } == true
          }
        )
        clickMs = clickOutcome.clickDurationMs
        lastClickMsg = clickOutcome.targetSummary
        if (clickOutcome.executed || clickOutcome.simulated) {
          approvedActionId = null
          repository.logActivity("ACTION", "CLICK", fgPkg, profile.id, profile.name, clickOutcome.targetSummary, clickMs)
        } else if (clickOutcome.failureReason != null) {
          _telemetryFlow.value = _telemetryFlow.value.copy(errorCount = _telemetryFlow.value.errorCount + 1)
          repository.logActivity("ERROR", "CLICK_FAIL", fgPkg, profile.id, profile.name, clickOutcome.failureReason, clickMs)
        }
      }

      val cycleWorkMs = (SystemClock.elapsedRealtime() - cycleStart).coerceAtLeast(1L)
      val nowEnd = SystemClock.elapsedRealtime()
      val achievedInterval = if (lastCycleEndWall > 0L) (nowEnd - lastCycleEndWall).coerceAtLeast(cycleWorkMs) else cycleWorkMs
      lastCycleEndWall = nowEnd

      cycleCount++
      totalLatencyAccum += cycleWorkMs
      if (cycleWorkMs > maxLatencyObserved) maxLatencyObserved = cycleWorkMs

      val warning = buildList {
        if (cycleWorkMs > requestedInterval) {
          add("Target ${requestedInterval}ms not achievable on current workload (actual ${achievedInterval}ms)")
        }
        tuning.throttlingReason?.let { add(it) }
      }.takeIf { it.isNotEmpty() }?.joinToString(" • ")

      if (!_telemetryFlow.value.monitoringPaused) {
        val ramUsed = capabilityManager.sampleAppRamUsedMb()
        val cpuPct = capabilityManager.sampleProcessCpuPercent()
        _telemetryFlow.value = _telemetryFlow.value.copy(
          runState = AutomationRunState.RUNNING,
          foregroundPackage = fgPkg,
          foregroundAppAllowed = true,
          activeProfileId = profile.id,
          activeProfileName = profile.name,
          activeDetectionMode = tuning.effectiveDetectionMode,
          lastScreenshotTimestamp = if (captureMs > 0L) System.currentTimeMillis() else _telemetryFlow.value.lastScreenshotTimestamp,
          lastAccessibilityText = a11yText,
          lastOcrText = ocrText.take(240).ifBlank { _telemetryFlow.value.lastOcrText },
          lastDetectedText = (ocrText.ifBlank { a11yText }).take(240),
          matchedConditions = finalEval.matchedRuleNames,
          currentWorkflowStep = finalEval.summary,
          lastClickAction = lastClickMsg,
          requestedIntervalMs = requestedInterval,
          actualAchievedIntervalMs = achievedInterval,
          captureDurationMs = captureMs,
          ocrDurationMs = ocrMs,
          conditionEvalMs = evalMs,
          clickDurationMs = clickMs,
          totalLatencyMs = cycleWorkMs,
          avgLatencyMs = totalLatencyAccum / cycleCount.coerceAtLeast(1L),
          maxLatencyMs = maxLatencyObserved,
          performanceWarning = warning,
          ramUsedMb = ramUsed,
          ramAvailMb = caps.availableRamMb,
          totalPhysicalRamMb = caps.totalPhysicalRamMb,
          batteryPercent = caps.batteryLevelPercent,
          batteryTempCelsius = caps.batteryTempCelsius,
          thermalStatusLabel = caps.thermalStatusLabel,
          cpuLoadPercent = cpuPct ?: _telemetryFlow.value.cpuLoadPercent,
          simulatedHighlightRects = if (latestSettings.testModeEnabled) finalEval.highlights else emptyList()
        )
      }

      val sleepMs = (tuning.effectiveIntervalMs - cycleWorkMs).coerceAtLeast(5L)
      delay(sleepMs)
    }
  }

  private fun stopLoopInternal(newState: AutomationRunState) {
    loopJob?.cancel()
    loopJob = null
    workflowTracker.reset()
    clickEngine.resetProtectionState()
    approvedActionId = null
    _telemetryFlow.value = _telemetryFlow.value.copy(
      masterSwitchOn = false,
      runState = newState,
      pendingConfirmation = null,
      currentWorkflowStep = newState.label
    )
  }

  private fun updateBaseTelemetry(settings: PersistentAppSettings, profile: AutomationProfile?) {
    val caps = capabilityManager.detectCapabilities()
    _telemetryFlow.value = _telemetryFlow.value.copy(
      masterSwitchOn = settings.masterSwitchOn,
      isTestMode = settings.testModeEnabled,
      activeProfileId = profile?.id ?: settings.activeProfileId,
      activeProfileName = profile?.name ?: _telemetryFlow.value.activeProfileName,
      activeDetectionMode = profile?.detectionMode ?: _telemetryFlow.value.activeDetectionMode,
      requestedIntervalMs = profile?.ocrIntervalMs ?: _telemetryFlow.value.requestedIntervalMs,
      totalPhysicalRamMb = caps.totalPhysicalRamMb,
      ramAvailMb = caps.availableRamMb,
      batteryPercent = caps.batteryLevelPercent,
      batteryTempCelsius = caps.batteryTempCelsius,
      thermalStatusLabel = caps.thermalStatusLabel
    )
  }
}
