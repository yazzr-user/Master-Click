package com.example.sonic.database

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.sonic.core.ActionConfig
import com.example.sonic.core.AutomationProfile
import com.example.sonic.core.ClickActionType
import com.example.sonic.core.ConditionGroup
import com.example.sonic.core.ConditionRule
import com.example.sonic.core.DetectionMode
import com.example.sonic.core.ExportBundle
import com.example.sonic.core.LogicalOperator
import com.example.sonic.core.OptimizationMode
import com.example.sonic.core.ScreenRegion
import com.example.sonic.core.StudioThemeConfig
import com.example.sonic.core.TextMatchOperator
import com.example.sonic.core.ThemePreset
import com.example.sonic.core.WorkflowStepMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import java.util.UUID
import java.util.concurrent.TimeUnit

class SonicRepository(
  private val context: Context,
  private val db: SonicDatabase,
  val settingsDataStore: SettingsDataStore
) {
  private val json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    prettyPrint = true
  }

  val profilesFlow: Flow<List<AutomationProfile>> = db.profileDao().observeAll().map { entities ->
    entities.mapNotNull { runCatching { json.decodeFromString<AutomationProfile>(it.profileJson) }.getOrNull() }
  }

  val logsFlow: Flow<List<ActivityLogEntity>> = db.activityLogDao().observeRecent()
  val benchmarksFlow: Flow<List<BenchmarkResultEntity>> = db.benchmarkDao().observeAll()
  val themePresetsFlow: Flow<List<StudioThemeConfig>> = db.themePresetDao().observeAll().map { list ->
    list.mapNotNull { runCatching { json.decodeFromString<StudioThemeConfig>(it.configJson) }.getOrNull() }
  }

  suspend fun seedInitialDataIfEmpty() {
    if (db.profileDao().count() == 0) {
      val templates = buildStarterTemplates()
      val entities = templates.map { profile ->
        ProfileEntity(
          id = profile.id,
          name = profile.name,
          folder = profile.folder,
          enabled = profile.enabled,
          isTemplate = profile.isTemplate,
          profileJson = json.encodeToString(profile),
          updatedAt = profile.updatedAt
        )
      }
      db.profileDao().upsertAll(entities)
    }

    // Ensure default theme presets exist
    val existingThemes = db.themePresetDao().observeAll().first()
    if (existingThemes.isEmpty()) {
      defaultThemePresets().forEach { theme ->
        db.themePresetDao().upsert(
          ThemePresetEntity(
            id = theme.id,
            name = theme.name,
            configJson = json.encodeToString(theme),
            isActive = theme.id == "default_obsidian",
            updatedAt = System.currentTimeMillis()
          )
        )
      }
    }
  }

  suspend fun saveProfile(profile: AutomationProfile) {
    val updated = profile.copy(updatedAt = System.currentTimeMillis())
    db.profileDao().upsert(
      ProfileEntity(
        id = updated.id,
        name = updated.name,
        folder = updated.folder,
        enabled = updated.enabled,
        isTemplate = updated.isTemplate,
        profileJson = json.encodeToString(updated),
        updatedAt = updated.updatedAt
      )
    )
  }

  suspend fun duplicateProfile(source: AutomationProfile): AutomationProfile {
    val copy = source.copy(
      id = "prof_${UUID.randomUUID().toString().take(8)}",
      name = "${source.name} (Copy)",
      isTemplate = false,
      updatedAt = System.currentTimeMillis()
    )
    saveProfile(copy)
    return copy
  }

  suspend fun deleteProfile(id: String) {
    db.profileDao().deleteById(id)
  }

  suspend fun getAllProfilesOnce(): List<AutomationProfile> {
    return db.profileDao().getAllOnce().mapNotNull {
      runCatching { json.decodeFromString<AutomationProfile>(it.profileJson) }.getOrNull()
    }
  }

  suspend fun getProfileById(id: String): AutomationProfile? {
    val entity = db.profileDao().getById(id) ?: return null
    return runCatching { json.decodeFromString<AutomationProfile>(entity.profileJson) }.getOrNull()
  }

  suspend fun logActivity(
    level: String,
    eventType: String,
    packageName: String,
    profileId: String,
    profileName: String,
    message: String,
    latencyMs: Long = 0L
  ) {
    db.activityLogDao().insert(
      ActivityLogEntity(
        level = level,
        eventType = eventType,
        packageName = packageName,
        profileId = profileId,
        profileName = profileName,
        message = message,
        latencyMs = latencyMs
      )
    )
  }

  suspend fun clearLogs() = db.activityLogDao().clearAll()

  suspend fun pruneExpiredLogs(retentionDays: Int) {
    val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(retentionDays.toLong())
    db.activityLogDao().deleteOlderThan(cutoff)
  }

  suspend fun saveBenchmarkResult(result: BenchmarkResultEntity) {
    db.benchmarkDao().insert(result)
  }

  suspend fun getRecentBenchmarks(): List<BenchmarkResultEntity> = db.benchmarkDao().getRecentOnce()

  suspend fun clearBenchmarks() = db.benchmarkDao().clearAll()

  suspend fun saveThemePreset(theme: StudioThemeConfig) {
    db.themePresetDao().upsert(
      ThemePresetEntity(
        id = theme.id,
        name = theme.name,
        configJson = json.encodeToString(theme),
        isActive = true,
        updatedAt = System.currentTimeMillis()
      )
    )
    settingsDataStore.saveThemeConfig(theme)
  }

  suspend fun exportAllProfilesJson(): String {
    val profiles = getAllProfilesOnce()
    val currentTheme = settingsDataStore.settingsFlow.first().themeConfig
    return json.encodeToString(ExportBundle(profiles = profiles, themes = listOf(currentTheme)))
  }

  suspend fun importProfilesJson(rawJson: String): Result<Int> {
    return runCatching {
      val trimmed = rawJson.trim()
      val importedProfiles = if (trimmed.startsWith("[")) {
        json.decodeFromString<List<AutomationProfile>>(trimmed)
      } else if (trimmed.contains("\"profiles\"")) {
        val bundle = json.decodeFromString<ExportBundle>(trimmed)
        bundle.themes.forEach { saveThemePreset(it) }
        bundle.profiles
      } else {
        listOf(json.decodeFromString<AutomationProfile>(trimmed))
      }
      importedProfiles.forEach { profile ->
        saveProfile(profile.copy(isTemplate = false))
      }
      importedProfiles.size
    }
  }

  suspend fun exportThemeJson(theme: StudioThemeConfig): String = json.encodeToString(theme)

  suspend fun importThemeJson(rawJson: String): Result<StudioThemeConfig> {
    return runCatching {
      val theme = json.decodeFromString<StudioThemeConfig>(rawJson.trim())
      saveThemePreset(theme)
      theme
    }
  }

  suspend fun exportDiagnosticReportJson(deviceSummary: String): String {
    val logs = db.activityLogDao().getAllOnce().take(150)
    val benchmarks = db.benchmarkDao().getRecentOnce().take(10)
    val profiles = getAllProfilesOnce()
    return buildString {
      appendLine("{")
      appendLine("  \"app\": \"Sonic Auto Clicker Max\",")
      appendLine("  \"generatedAt\": ${System.currentTimeMillis()},")
      appendLine("  \"device\": ${json.encodeToString(deviceSummary)},")
      appendLine("  \"profileCount\": ${profiles.size},")
      appendLine("  \"benchmarkCount\": ${benchmarks.size},")
      appendLine("  \"recentLogs\": [")
      logs.forEachIndexed { idx, log ->
        val comma = if (idx < logs.lastIndex) "," else ""
        appendLine("    {\"ts\": ${log.timestamp}, \"level\": ${json.encodeToString(log.level)}, \"pkg\": ${json.encodeToString(log.packageName)}, \"msg\": ${json.encodeToString(log.message)}, \"latencyMs\": ${log.latencyMs}}$comma")
      }
      appendLine("  ]")
      appendLine("}")
    }
  }

  fun schedulePeriodicLogCleanup() {
    runCatching {
      val request = PeriodicWorkRequestBuilder<LogCleanupWorker>(24, TimeUnit.HOURS).build()
      WorkManager.getInstance(context).enqueueUniquePeriodicWork(
        "sonic_log_retention_cleanup",
        ExistingPeriodicWorkPolicy.KEEP,
        request
      )
    }
  }

  companion object {
    fun buildStarterTemplates(): List<AutomationProfile> = listOf(
      AutomationProfile(
        id = "tpl_ola_fare",
        name = "Ola Fare Monitor",
        folder = "Ride Monitors",
        description = "Co-located card verification for fare <= ₹150 and pickup locality before requesting user confirmation.",
        enabled = true,
        isTemplate = true,
        targetPackages = listOf("com.olacabs.customer"),
        detectionMode = DetectionMode.HYBRID,
        optimizationMode = OptimizationMode.BALANCED,
        ocrIntervalMs = 200L,
        ocrResolutionScale = 0.75f,
        regions = listOf(
          ScreenRegion("reg_ola_fare", "Fare Amount", 0.05f, 0.45f, 0.48f, 0.62f, true),
          ScreenRegion("reg_ola_pickup", "Pickup Location", 0.05f, 0.25f, 0.95f, 0.44f, true),
          ScreenRegion("reg_ola_confirm", "Confirm Button", 0.10f, 0.80f, 0.90f, 0.94f, true)
        ),
        conditionGroup = ConditionGroup(
          id = "grp_ola",
          name = "Fare & Pickup Match",
          logicalOperator = LogicalOperator.AND,
          workflowMode = WorkflowStepMode.SEQUENTIAL,
          requireSameContainer = true,
          rules = listOf(
            ConditionRule("r_ola_1", "Fare <= 150", TextMatchOperator.NUMERIC_LT, "151", targetRegionId = "reg_ola_fare"),
            ConditionRule("r_ola_2", "Pickup Keyword", TextMatchOperator.CONTAINS, "Peelamedu", caseSensitive = false, targetRegionId = "reg_ola_pickup")
          )
        ),
        actions = listOf(
          ActionConfig(
            id = "act_ola_confirm",
            name = "Prompt & Click Confirm",
            type = ClickActionType.ACCESSIBILITY_NODE_CLICK,
            targetButtonText = "Confirm",
            customXNorm = 0.5f,
            customYNorm = 0.87f,
            requireUserConfirmation = true,
            cooldownMs = 2500L
          )
        )
      ),
      AutomationProfile(
        id = "tpl_uber_fare",
        name = "Uber Fare Monitor",
        folder = "Ride Monitors",
        description = "Monitors ride offer fare range and pickup drop card with Hybrid Accessibility + OCR fallback.",
        enabled = true,
        isTemplate = true,
        targetPackages = listOf("com.ubercab"),
        detectionMode = DetectionMode.HYBRID,
        optimizationMode = OptimizationMode.SMART_AUTO,
        ocrIntervalMs = 250L,
        ocrResolutionScale = 0.70f,
        regions = listOf(
          ScreenRegion("reg_uber_fare", "Fare Card", 0.05f, 0.52f, 0.95f, 0.75f, true),
          ScreenRegion("reg_uber_btn", "Choose / Confirm", 0.08f, 0.82f, 0.92f, 0.95f, true)
        ),
        conditionGroup = ConditionGroup(
          id = "grp_uber",
          name = "Uber Offer Range",
          logicalOperator = LogicalOperator.AND,
          requireSameContainer = true,
          rules = listOf(
            ConditionRule("r_uber_1", "Fare Range ₹40..₹180", TextMatchOperator.NUMERIC_RANGE, "40", "180", targetRegionId = "reg_uber_fare"),
            ConditionRule("r_uber_2", "Action Available", TextMatchOperator.MULTI_KEYWORD, "Choose,Confirm,Request", targetRegionId = "reg_uber_btn")
          )
        ),
        actions = listOf(
          ActionConfig(
            id = "act_uber_confirm",
            name = "Confirm Ride Selection",
            type = ClickActionType.ACCESSIBILITY_NODE_CLICK,
            targetButtonText = "Confirm",
            requireUserConfirmation = true
          )
        )
      ),
      AutomationProfile(
        id = "tpl_general_text",
        name = "General Text Detector",
        folder = "Templates",
        description = "Lightweight Accessibility-first keyword detector for notifications, status labels, and screen changes.",
        enabled = true,
        isTemplate = true,
        targetPackages = emptyList(),
        detectionMode = DetectionMode.ACCESSIBILITY_ONLY,
        optimizationMode = OptimizationMode.ECO,
        ocrIntervalMs = 500L,
        ocrResolutionScale = 0.55f,
        regions = listOf(
          ScreenRegion("reg_gen_main", "Primary Viewport", 0.05f, 0.15f, 0.95f, 0.85f, true)
        ),
        conditionGroup = ConditionGroup(
          id = "grp_gen",
          name = "Keyword Match",
          logicalOperator = LogicalOperator.OR,
          rules = listOf(
            ConditionRule("r_gen_1", "Available / Ready", TextMatchOperator.MULTI_KEYWORD, "Available,Ready,In Stock")
          )
        ),
        actions = listOf(
          ActionConfig(
            id = "act_gen_tap",
            name = "Tap Detected Node",
            type = ClickActionType.ACCESSIBILITY_NODE_CLICK,
            targetButtonText = "Continue",
            requireUserConfirmation = false
          )
        )
      ),
      AutomationProfile(
        id = "tpl_button_clicker",
        name = "Conditional Button Clicker",
        folder = "Templates",
        description = "Waits until target button text appears and taps with duplicate-click and cooldown protection.",
        enabled = true,
        isTemplate = true,
        targetPackages = emptyList(),
        detectionMode = DetectionMode.SMART_ADAPTIVE,
        optimizationMode = OptimizationMode.BALANCED,
        ocrIntervalMs = 150L,
        ocrResolutionScale = 0.70f,
        regions = listOf(
          ScreenRegion("reg_btn_zone", "Bottom Action Zone", 0.10f, 0.72f, 0.90f, 0.94f, true)
        ),
        conditionGroup = ConditionGroup(
          id = "grp_btn",
          name = "Button Ready",
          workflowMode = WorkflowStepMode.WAIT_UNTIL,
          rules = listOf(
            ConditionRule("r_btn_1", "Button Label", TextMatchOperator.EXACT, "Accept", targetRegionId = "reg_btn_zone")
          )
        ),
        actions = listOf(
          ActionConfig(
            id = "act_btn_click",
            name = "Click Target Button",
            type = ClickActionType.ACCESSIBILITY_NODE_CLICK,
            targetButtonText = "Accept",
            cooldownMs = 1500L,
            duplicateProtectionMs = 2500L,
            requireUserConfirmation = false
          )
        )
      ),
      AutomationProfile(
        id = "tpl_custom_app",
        name = "Custom Application Automation",
        folder = "Custom",
        description = "Blank multi-region, multi-step automation template ready for custom app workflows.",
        enabled = true,
        isTemplate = true,
        targetPackages = emptyList(),
        detectionMode = DetectionMode.HYBRID,
        optimizationMode = OptimizationMode.SMART_AUTO,
        ocrIntervalMs = 250L,
        ocrResolutionScale = 0.75f,
        regions = listOf(
          ScreenRegion("reg_cust_1", "Region 1", 0.08f, 0.20f, 0.92f, 0.45f, true),
          ScreenRegion("reg_cust_2", "Region 2", 0.08f, 0.70f, 0.92f, 0.90f, true)
        ),
        conditionGroup = ConditionGroup(
          id = "grp_cust",
          name = "Custom Rule Group",
          rules = listOf(
            ConditionRule("r_cust_1", "Regex Pattern", TextMatchOperator.REGEX, "\\d+", targetRegionId = "reg_cust_1")
          )
        ),
        actions = listOf(
          ActionConfig(
            id = "act_cust_1",
            name = "Custom Coordinate Action",
            type = ClickActionType.COORDINATE_GESTURE,
            customXNorm = 0.5f,
            customYNorm = 0.8f,
            requireUserConfirmation = false
          )
        )
      )
    )

    fun defaultThemePresets(): List<StudioThemeConfig> = listOf(
      StudioThemeConfig(
        id = "default_obsidian",
        name = "Obsidian Cyber",
        preset = ThemePreset.OBSIDIAN_CYBER
      ),
      StudioThemeConfig(
        id = "amoled_pure",
        name = "AMOLED Pure Black",
        preset = ThemePreset.AMOLED_PURE,
        primaryHex = 0xFF00E676,
        secondaryHex = 0xFF00E5FF,
        backgroundHex = 0xFF000000,
        surfaceHex = 0xFF0A0D12,
        textHex = 0xFFF8FAFC,
        buttonHex = 0xFF00E676,
        borderHex = 0xFF1E293B,
        accentHex = 0xFF22D3EE,
        floatingWidgetHex = 0xFF05070A
      ),
      StudioThemeConfig(
        id = "dark_carbon",
        name = "Dark Carbon Amber",
        preset = ThemePreset.DARK_CARBON,
        primaryHex = 0xFFFFB300,
        secondaryHex = 0xFF38BDF8,
        backgroundHex = 0xFF111318,
        surfaceHex = 0xFF1C2028,
        textHex = 0xFFF1F5F9,
        buttonHex = 0xFFFFB300,
        borderHex = 0xFF333A48,
        toggleOnHex = 0xFFFFB300,
        accentHex = 0xFFFB923C,
        floatingWidgetHex = 0xFF181B22,
        chartPrimaryHex = 0xFFFFB300,
        chartSecondaryHex = 0xFF38BDF8
      ),
      StudioThemeConfig(
        id = "light_clean",
        name = "Clean Daylight",
        preset = ThemePreset.LIGHT_CLEAN,
        primaryHex = 0xFF0284C7,
        secondaryHex = 0xFF059669,
        backgroundHex = 0xFFF8FAFC,
        surfaceHex = 0xFFFFFFFF,
        textHex = 0xFF0F172A,
        buttonHex = 0xFF0284C7,
        borderHex = 0xFFCBD5E1,
        toggleOnHex = 0xFF059669,
        toggleOffHex = 0xFF94A3B8,
        accentHex = 0xFF0EA5E9,
        floatingWidgetHex = 0xFFFFFFFF,
        chartPrimaryHex = 0xFF0284C7,
        chartSecondaryHex = 0xFF059669
      )
    )
  }
}

class LogCleanupWorker(
  appContext: Context,
  params: WorkerParameters
) : CoroutineWorker(appContext, params) {
  override suspend fun doWork(): Result {
    return try {
      val db = SonicDatabase.getInstance(applicationContext)
      val settings = SettingsDataStore(applicationContext).settingsFlow.first()
      val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(settings.logRetentionDays.toLong())
      db.activityLogDao().deleteOlderThan(cutoff)
      Result.success()
    } catch (_: Throwable) {
      Result.retry()
    }
  }
}
