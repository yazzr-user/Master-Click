package com.example.sonic.ui

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.SonicApplication
import com.example.sonic.automation.SonicAutomationService
import com.example.sonic.benchmark.BenchmarkLiveProgress
import com.example.sonic.conditions.DetectedElement
import com.example.sonic.core.ActionConfig
import com.example.sonic.core.AppSpecificOverride
import com.example.sonic.core.AutomationProfile
import com.example.sonic.core.ConditionGroup
import com.example.sonic.core.ConditionRule
import com.example.sonic.core.DetectionMode
import com.example.sonic.core.DeviceCapabilities
import com.example.sonic.core.FloatingWidgetConfig
import com.example.sonic.core.InstalledAppInfo
import com.example.sonic.core.NotificationAlertConfig
import com.example.sonic.core.OptimizationMode
import com.example.sonic.core.ScreenRegion
import com.example.sonic.core.StudioThemeConfig
import com.example.sonic.core.TelemetrySnapshot
import com.example.sonic.database.ActivityLogEntity
import com.example.sonic.database.BenchmarkResultEntity
import com.example.sonic.database.PersistentAppSettings
import com.example.sonic.database.SonicRepository
import com.example.sonic.ocr.MediaProjectionConsentActivity
import com.example.sonic.simulator.AutomationCostSimulator
import com.example.sonic.simulator.ModeSimulationResult
import com.example.sonic.simulator.SimulationInput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

class SonicViewModel(application: Application) : AndroidViewModel(application) {

  private val sonicApp = application as SonicApplication
  private val repository = sonicApp.repository
  private val capabilityManager = sonicApp.capabilityManager
  private val coordinator = sonicApp.coordinator
  private val benchmarkEngine = sonicApp.benchmarkEngine

  val settings: StateFlow<PersistentAppSettings> = repository.settingsDataStore.settingsFlow
    .stateIn(viewModelScope, SharingStarted.Eagerly, PersistentAppSettings())

  val profiles: StateFlow<List<AutomationProfile>> = repository.profilesFlow
    .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

  val activeProfile: StateFlow<AutomationProfile?> = combine(profiles, settings) { list, st ->
    list.firstOrNull { it.id == st.activeProfileId } ?: list.firstOrNull()
  }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

  val telemetry: StateFlow<TelemetrySnapshot> = coordinator.telemetryFlow
  val logs: StateFlow<List<ActivityLogEntity>> = repository.logsFlow
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
  val benchmarks: StateFlow<List<BenchmarkResultEntity>> = repository.benchmarksFlow
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
  val themePresets: StateFlow<List<StudioThemeConfig>> = repository.themePresetsFlow
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
  val benchmarkProgress: StateFlow<BenchmarkLiveProgress> = benchmarkEngine.progressFlow

  private val _capabilities = MutableStateFlow(capabilityManager.detectCapabilities())
  val capabilities: StateFlow<DeviceCapabilities> = _capabilities.asStateFlow()

  private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
  val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

  private val _simulationDurationHours = MutableStateFlow(4.0f)
  val simulationDurationHours: StateFlow<Float> = _simulationDurationHours.asStateFlow()

  private val _modeComparisons = MutableStateFlow<List<ModeSimulationResult>>(emptyList())
  val modeComparisons: StateFlow<List<ModeSimulationResult>> = _modeComparisons.asStateFlow()

  private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
  val snackbarEvents = _snackbarEvents.asSharedFlow()

  init {
    refreshHardwareAndApps()
    viewModelScope.launch {
      combine(activeProfile, _simulationDurationHours, benchmarks, capabilities) { prof, hrs, bench, caps ->
        Triple(prof, hrs, bench) to caps
      }.collect { (triple, caps) ->
        val (prof, hrs, bench) = triple
        if (prof != null) {
          recomputeSimulation(prof, hrs, caps, bench)
        }
      }
    }
  }

  fun refreshHardwareAndApps() {
    viewModelScope.launch(Dispatchers.IO) {
      _capabilities.value = capabilityManager.detectCapabilities()
      _installedApps.value = capabilityManager.listLaunchableApps()
      coordinator.refreshPermissionAndDeviceTelemetry()
    }
  }

  fun emitMessage(msg: String) {
    _snackbarEvents.tryEmit(msg)
  }

  // --- Global Automation Controls ---
  fun setMasterSwitch(enabled: Boolean) {
    if (enabled) {
      SonicAutomationService.ensureStarted(sonicApp, SonicAutomationService.ACTION_START_AUTOMATION)
    }
    coordinator.setMasterSwitch(enabled)
  }

  fun startAutomation() {
    SonicAutomationService.ensureStarted(sonicApp, SonicAutomationService.ACTION_START_AUTOMATION)
    coordinator.startAutomationLoop()
  }

  fun pauseAutomation() = coordinator.pauseAutomation()
  fun resumeAutomation() = coordinator.resumeAutomation()
  fun emergencyStop() = coordinator.emergencyStop()
  fun approvePendingAction() = coordinator.approvePendingConfirmation()
  fun rejectPendingAction() = coordinator.rejectPendingConfirmation()
  fun toggleMonitoringPaused() = coordinator.toggleMonitoringPaused()

  fun requestMediaProjectionConsent() {
    val intent = Intent(sonicApp, MediaProjectionConsentActivity::class.java).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    sonicApp.startActivity(intent)
  }

  // --- Test Mode & Manual Evaluation ---
  fun setTestMode(enabled: Boolean) {
    viewModelScope.launch {
      repository.settingsDataStore.setTestMode(enabled)
      emitMessage(if (enabled) "Test Mode ON — clicks will be simulated safely" else "Test Mode OFF")
    }
  }

  fun runTestScan(sampleTextLines: List<String> = emptyList()) {
    val prof = activeProfile.value ?: return
    viewModelScope.launch {
      val sampleElements = sampleTextLines.mapIndexed { idx, line ->
        DetectedElement(
          text = line,
          leftNorm = 0.08f,
          topNorm = (0.26f + idx * 0.16f).coerceAtMost(0.85f),
          rightNorm = 0.90f,
          bottomNorm = (0.38f + idx * 0.16f).coerceAtMost(0.95f),
          containerId = "test_card_1",
          source = "OCR",
          clickable = true
        )
      }
      coordinator.runManualOrTestEvaluation(prof, sampleElements)
      emitMessage("Scan evaluated against '${prof.name}'")
    }
  }

  // --- Profiles & Application Selector ---
  fun selectActiveProfile(profileId: String) {
    viewModelScope.launch {
      repository.settingsDataStore.setActiveProfileId(profileId)
    }
  }

  fun createNewProfile(name: String, folder: String) {
    val cleanName = name.trim().ifBlank { "Profile ${profiles.value.size + 1}" }
    val newProfile = AutomationProfile(
      id = "prof_${UUID.randomUUID().toString().take(8)}",
      name = cleanName,
      folder = folder.trim().ifBlank { "General" },
      description = "User-created automation profile",
      regions = listOf(
        ScreenRegion("reg_${UUID.randomUUID().toString().take(6)}", "Primary Region", 0.08f, 0.25f, 0.92f, 0.55f, true)
      ),
      conditionGroup = ConditionGroup(
        rules = listOf(
          ConditionRule("rule_${UUID.randomUUID().toString().take(6)}", "Contains Text", targetValue = "Confirm")
        )
      ),
      actions = listOf(
        ActionConfig("act_${UUID.randomUUID().toString().take(6)}", "Click Target", targetButtonText = "Confirm", requireUserConfirmation = true)
      )
    )
    viewModelScope.launch {
      repository.saveProfile(newProfile)
      repository.settingsDataStore.setActiveProfileId(newProfile.id)
      emitMessage("Created profile '$cleanName'")
    }
  }

  fun updateProfile(profile: AutomationProfile) {
    viewModelScope.launch {
      repository.saveProfile(profile)
    }
  }

  fun duplicateProfile(profile: AutomationProfile) {
    viewModelScope.launch {
      val copy = repository.duplicateProfile(profile)
      repository.settingsDataStore.setActiveProfileId(copy.id)
      emitMessage("Duplicated '${profile.name}'")
    }
  }

  fun deleteProfile(profile: AutomationProfile) {
    viewModelScope.launch {
      repository.deleteProfile(profile.id)
      emitMessage("Deleted '${profile.name}'")
    }
  }

  fun toggleTargetAppForActiveProfile(packageName: String) {
    val prof = activeProfile.value ?: return
    val current = prof.targetPackages.toMutableList()
    if (packageName in current) current.remove(packageName) else current.add(packageName)
    updateProfile(prof.copy(targetPackages = current))
  }

  fun upsertAppOverride(override: AppSpecificOverride) {
    val prof = activeProfile.value ?: return
    val list = prof.appOverrides.filterNot { it.packageName == override.packageName } + override
    updateProfile(prof.copy(appOverrides = list))
  }

  suspend fun exportProfilesJson(): String = repository.exportAllProfilesJson()

  fun importProfilesJson(raw: String) {
    viewModelScope.launch {
      val res = repository.importProfilesJson(raw)
      res.onSuccess { count -> emitMessage("Imported $count profile(s)") }
        .onFailure { err -> emitMessage("Import failed: ${err.message}") }
    }
  }

  // --- OCR Controller ---
  fun updateOcrInterval(intervalMs: Long) {
    val prof = activeProfile.value ?: return
    updateProfile(prof.copy(ocrIntervalMs = intervalMs.coerceIn(10L, 2000L)))
  }

  fun updateOcrScale(scale: Float) {
    val prof = activeProfile.value ?: return
    updateProfile(prof.copy(ocrResolutionScale = scale.coerceIn(0.35f, 1.0f)))
  }

  fun updateDetectionMode(mode: DetectionMode) {
    val prof = activeProfile.value ?: return
    updateProfile(prof.copy(detectionMode = mode))
  }

  fun updateOptimizationMode(mode: OptimizationMode) {
    val prof = activeProfile.value ?: return
    updateProfile(prof.copy(optimizationMode = mode))
  }

  // --- Screen Region Selector ---
  fun saveRegions(regions: List<ScreenRegion>) {
    val prof = activeProfile.value ?: return
    updateProfile(prof.copy(regions = regions))
  }

  // --- Condition Builder & Actions ---
  fun saveConditionGroup(group: ConditionGroup) {
    val prof = activeProfile.value ?: return
    updateProfile(prof.copy(conditionGroup = group))
  }

  fun saveActions(actions: List<ActionConfig>) {
    val prof = activeProfile.value ?: return
    updateProfile(prof.copy(actions = actions))
  }

  // --- Simulator ---
  fun setSimulationDuration(hours: Float) {
    _simulationDurationHours.value = hours.coerceIn(0.5f, 24f)
  }

  private fun recomputeSimulation(
    profile: AutomationProfile,
    hours: Float,
    caps: DeviceCapabilities,
    history: List<BenchmarkResultEntity>
  ) {
    val rules = profile.conditionGroup.rules.filter { it.enabled }
    val keywords = rules.sumOf { r -> r.targetValue.split(",").count { it.isNotBlank() }.coerceAtLeast(1) }
    val baseInput = SimulationInput(
      detectionMode = profile.detectionMode,
      ocrIntervalMs = profile.ocrIntervalMs,
      ocrResolutionScale = profile.ocrResolutionScale,
      regionCount = profile.regions.count { it.enabled }.coerceAtLeast(1),
      conditionCount = rules.size.coerceAtLeast(1),
      keywordCount = keywords.coerceAtLeast(1),
      actionCount = profile.actions.size.coerceAtLeast(1),
      clickFrequencyPerMin = profile.actions.maxOfOrNull { it.maxClicksPerMinute } ?: 10,
      expectedDurationHours = hours,
      targetAppLabel = profile.targetPackages.firstOrNull() ?: "Selected Target App",
      optimizationMode = profile.optimizationMode,
      capabilities = caps,
      measuredRamMb = capabilityManager.sampleAppRamUsedMb(),
      measuredCpuPercent = telemetry.value.cpuLoadPercent,
      historicalBenchmarks = history
    )
    _modeComparisons.value = AutomationCostSimulator.compareAllFourModes(baseInput)
  }

  // --- Benchmark Engine ---
  fun startBenchmark(mode: DetectionMode, durationSeconds: Int) {
    val prof = activeProfile.value ?: return
    benchmarkEngine.startBenchmark(prof, mode, durationSeconds)
  }

  fun stopBenchmark() = benchmarkEngine.stopBenchmark()

  fun clearBenchmarks() {
    viewModelScope.launch { repository.clearBenchmarks() }
  }

  fun applyBenchmarkRecommendations(result: BenchmarkResultEntity) {
    val prof = activeProfile.value ?: return
    val safeInterval = (result.avgTotalLatencyMs * 1.25f).toLong().coerceIn(50L, 2000L)
    val nextMode = if (result.thermalThrottled) DetectionMode.HYBRID else prof.detectionMode
    val nextOpt = if (result.thermalThrottled) OptimizationMode.ECO else OptimizationMode.SMART_AUTO
    updateProfile(
      prof.copy(
        ocrIntervalMs = safeInterval,
        detectionMode = nextMode,
        optimizationMode = nextOpt
      )
    )
    emitMessage("Applied optimized settings (${safeInterval}ms, ${nextOpt.displayName})")
  }

  // --- Floating Widget & Customization Studio ---
  fun saveFloatingWidgetConfig(config: FloatingWidgetConfig) {
    viewModelScope.launch {
      repository.settingsDataStore.saveFloatingWidgetConfig(config)
      if (config.enabled) {
        SonicAutomationService.ensureStarted(sonicApp)
      }
    }
  }

  fun saveThemeConfig(config: StudioThemeConfig) {
    viewModelScope.launch {
      repository.settingsDataStore.saveThemeConfig(config)
    }
  }

  fun saveThemeAsPreset(config: StudioThemeConfig, presetName: String) {
    viewModelScope.launch {
      val named = config.copy(
        id = "theme_${UUID.randomUUID().toString().take(8)}",
        name = presetName.trim().ifBlank { "Custom Theme" }
      )
      repository.saveThemePreset(named)
      emitMessage("Saved theme '${named.name}'")
    }
  }

  fun resetThemeToDefault() {
    viewModelScope.launch {
      val def = SonicRepository.defaultThemePresets().first()
      repository.settingsDataStore.saveThemeConfig(def)
      emitMessage("Reset theme to Obsidian Cyber")
    }
  }

  suspend fun exportThemeJson(): String = repository.exportThemeJson(settings.value.themeConfig)

  fun importThemeJson(raw: String) {
    viewModelScope.launch {
      repository.importThemeJson(raw)
        .onSuccess { emitMessage("Imported theme '${it.name}'") }
        .onFailure { emitMessage("Theme import failed: ${it.message}") }
    }
  }

  // --- Notifications, Logs & Device Overrides ---
  fun saveNotificationConfig(config: NotificationAlertConfig) {
    viewModelScope.launch {
      repository.settingsDataStore.saveNotificationConfig(config)
    }
  }

  fun setDeviceOverride(enabled: Boolean, ocrScale: Float) {
    viewModelScope.launch {
      repository.settingsDataStore.setDeviceOverride(enabled, ocrScale)
    }
  }

  fun setLogRetentionDays(days: Int) {
    viewModelScope.launch {
      repository.settingsDataStore.setLogRetentionDays(days)
      repository.pruneExpiredLogs(days)
    }
  }

  fun clearAllLogs() {
    viewModelScope.launch {
      repository.clearLogs()
      emitMessage("Activity history cleared")
    }
  }

  suspend fun exportDiagnosticReport(): String {
    val caps = _capabilities.value
    val summary = "${caps.deviceName} | Android ${caps.androidVersionRelease} | Physical RAM ${caps.totalPhysicalRamMb}MB | SoC ${caps.socModel}"
    return repository.exportDiagnosticReportJson(summary)
  }
}
