package com.example.sonic.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.Rule
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.sonic.core.DashboardNavStyle
import com.example.sonic.ui.screens.ActivityHistoryScreen
import com.example.sonic.ui.screens.AdvancedSettingsScreen
import com.example.sonic.ui.screens.ConditionBuilderScreen
import com.example.sonic.ui.screens.CostSimulatorScreen
import com.example.sonic.ui.screens.CustomizationStudioScreen
import com.example.sonic.ui.screens.DashboardScreen
import com.example.sonic.ui.screens.DeviceBenchmarkScreen
import com.example.sonic.ui.screens.FloatingWidgetSettingsScreen
import com.example.sonic.ui.screens.LiveMonitorScreen
import com.example.sonic.ui.screens.OcrControllerScreen
import com.example.sonic.ui.screens.PermissionsScreen
import com.example.sonic.ui.screens.ProfilesAndAppsScreen
import com.example.sonic.ui.screens.RegionSelectorScreen
import com.example.ui.theme.SonicStudioTheme
import kotlinx.serialization.Serializable

@Serializable
sealed interface SonicRoute {
  @Serializable data object Dashboard : SonicRoute
  @Serializable data object Profiles : SonicRoute
  @Serializable data object ConditionBuilder : SonicRoute
  @Serializable data object OcrController : SonicRoute
  @Serializable data object RegionSelector : SonicRoute
  @Serializable data object FloatingWidget : SonicRoute
  @Serializable data object CustomizationStudio : SonicRoute
  @Serializable data object CostSimulator : SonicRoute
  @Serializable data object DeviceBenchmark : SonicRoute
  @Serializable data object LiveMonitor : SonicRoute
  @Serializable data object ActivityHistory : SonicRoute
  @Serializable data object Permissions : SonicRoute
  @Serializable data object AdvancedSettings : SonicRoute
}

private data class NavModuleEntry(
  val route: SonicRoute,
  val label: String,
  val icon: ImageVector
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SonicAppRoot(viewModel: SonicViewModel) {
  val settings by viewModel.settings.collectAsStateWithLifecycle()
  val profiles by viewModel.profiles.collectAsStateWithLifecycle()
  val activeProfile by viewModel.activeProfile.collectAsStateWithLifecycle()
  val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
  val capabilities by viewModel.capabilities.collectAsStateWithLifecycle()
  val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
  val logs by viewModel.logs.collectAsStateWithLifecycle()
  val benchmarks by viewModel.benchmarks.collectAsStateWithLifecycle()
  val benchProgress by viewModel.benchmarkProgress.collectAsStateWithLifecycle()
  val themePresets by viewModel.themePresets.collectAsStateWithLifecycle()
  val simHours by viewModel.simulationDurationHours.collectAsStateWithLifecycle()
  val comparisons by viewModel.modeComparisons.collectAsStateWithLifecycle()

  val snackbarHostState = remember { SnackbarHostState() }
  LaunchedEffect(Unit) {
    viewModel.snackbarEvents.collect { msg ->
      snackbarHostState.showSnackbar(msg)
    }
  }

  val navController = rememberNavController()
  val navBackStackEntry by navController.currentBackStackEntryAsState()
  val currentDest = navBackStackEntry?.destination
  var showAllModulesSheet by remember { mutableStateOf(false) }

  val primaryTabs = remember {
    listOf(
      NavModuleEntry(SonicRoute.Dashboard, "Home", Icons.Default.Dashboard),
      NavModuleEntry(SonicRoute.Profiles, "Profiles", Icons.Default.Build),
      NavModuleEntry(SonicRoute.CostSimulator, "Simulator", Icons.Default.Analytics),
      NavModuleEntry(SonicRoute.LiveMonitor, "Monitor", Icons.Default.MonitorHeart)
    )
  }

  val allModules = remember {
    listOf(
      NavModuleEntry(SonicRoute.Dashboard, "1. Dashboard", Icons.Default.Dashboard),
      NavModuleEntry(SonicRoute.Profiles, "2. Automation Profiles & Apps", Icons.Default.Build),
      NavModuleEntry(SonicRoute.ConditionBuilder, "3. Condition Builder & Clicks", Icons.Default.Rule),
      NavModuleEntry(SonicRoute.OcrController, "4. OCR Interval Controller", Icons.Default.Speed),
      NavModuleEntry(SonicRoute.RegionSelector, "5. Screen Region Selector", Icons.Default.CropFree),
      NavModuleEntry(SonicRoute.FloatingWidget, "6. Floating Widget Settings", Icons.Default.PictureInPictureAlt),
      NavModuleEntry(SonicRoute.CustomizationStudio, "7. Customization Studio", Icons.Default.ColorLens),
      NavModuleEntry(SonicRoute.CostSimulator, "8. Automation Cost Simulator", Icons.Default.Analytics),
      NavModuleEntry(SonicRoute.DeviceBenchmark, "9. Device Benchmark", Icons.Default.Memory),
      NavModuleEntry(SonicRoute.LiveMonitor, "10. Live Monitor & Test Mode", Icons.Default.MonitorHeart),
      NavModuleEntry(SonicRoute.ActivityHistory, "11. Activity History", Icons.Default.History),
      NavModuleEntry(SonicRoute.Permissions, "12. Permissions & Compliance", Icons.Default.Security),
      NavModuleEntry(SonicRoute.AdvancedSettings, "13. Advanced Settings & Device", Icons.Default.Tune)
    )
  }

  val currentTitle = allModules.firstOrNull { currentDest?.hasRoute(it.route::class) == true }?.label?.substringAfter(". ")
    ?: "Sonic Auto Clicker Max"
  val isDashboard = currentDest?.hasRoute(SonicRoute.Dashboard::class) == true

  fun navigateTo(route: SonicRoute) {
    navController.navigate(route) {
      launchSingleTop = true
    }
  }

  SonicStudioTheme(config = settings.themeConfig) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
      val useSideRail = maxWidth >= 600.dp || settings.themeConfig.navStyle == DashboardNavStyle.NAVIGATION_RAIL

      Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
          TopAppBar(
            title = {
              Column {
                Text(currentTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                  "${telemetry.runState.label} • ${activeProfile?.name ?: "No Profile"}",
                  style = MaterialTheme.typography.labelSmall,
                  color = if (telemetry.masterSwitchOn) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                )
              }
            },
            navigationIcon = {
              if (!isDashboard) {
                IconButton(onClick = { navController.popBackStack() }) {
                  Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
              } else {
                IconButton(onClick = { showAllModulesSheet = true }, modifier = Modifier.testTag("all_modules_btn")) {
                  Icon(Icons.Default.Menu, contentDescription = "All 13 Modules")
                }
              }
            },
            actions = {
              IconButton(onClick = { showAllModulesSheet = true }) {
                Icon(Icons.Default.Apps, contentDescription = "Open Module Switcher")
              }
              if (telemetry.masterSwitchOn) {
                IconButton(onClick = { viewModel.emergencyStop() }, modifier = Modifier.testTag("topbar_estop_btn")) {
                  Icon(Icons.Default.Stop, contentDescription = "Emergency Stop", tint = Color(0xFFEF4444))
                }
              }
            },
            colors = TopAppBarDefaults.topAppBarColors(
              containerColor = MaterialTheme.colorScheme.surface
            )
          )
        },
        bottomBar = {
          if (!useSideRail) {
            NavigationBar {
              primaryTabs.forEach { tab ->
                val selected = currentDest?.hasRoute(tab.route::class) == true
                NavigationBarItem(
                  selected = selected,
                  onClick = { navigateTo(tab.route) },
                  icon = { Icon(tab.icon, contentDescription = tab.label) },
                  label = { Text(tab.label) }
                )
              }
            }
          }
        }
      ) { innerPadding ->
        Row(
          modifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)
        ) {
          if (useSideRail) {
            NavigationRail {
              primaryTabs.forEach { tab ->
                val selected = currentDest?.hasRoute(tab.route::class) == true
                NavigationRailItem(
                  selected = selected,
                  onClick = { navigateTo(tab.route) },
                  icon = { Icon(tab.icon, contentDescription = tab.label) },
                  label = { Text(tab.label) }
                )
              }
            }
          }

          NavHost(
            navController = navController,
            startDestination = SonicRoute.Dashboard,
            modifier = Modifier.weight(1f)
          ) {
            composable<SonicRoute.Dashboard> {
              DashboardScreen(
                telemetry = telemetry,
                capabilities = capabilities,
                activeProfile = activeProfile,
                recentLogs = logs,
                onToggleMaster = viewModel::setMasterSwitch,
                onStart = viewModel::startAutomation,
                onPause = viewModel::pauseAutomation,
                onResume = viewModel::resumeAutomation,
                onEmergencyStop = viewModel::emergencyStop,
                onApprovePending = viewModel::approvePendingAction,
                onRejectPending = viewModel::rejectPendingAction,
                onNavigate = ::navigateTo
              )
            }
            composable<SonicRoute.Profiles> {
              ProfilesAndAppsScreen(
                profiles = profiles,
                activeProfile = activeProfile,
                installedApps = installedApps,
                onSelectProfile = viewModel::selectActiveProfile,
                onCreateProfile = viewModel::createNewProfile,
                onUpdateProfile = viewModel::updateProfile,
                onDuplicateProfile = viewModel::duplicateProfile,
                onDeleteProfile = viewModel::deleteProfile,
                onToggleTargetApp = viewModel::toggleTargetAppForActiveProfile,
                onUpsertAppOverride = viewModel::upsertAppOverride,
                onExportJson = viewModel::exportProfilesJson,
                onImportJson = viewModel::importProfilesJson,
                onRefreshApps = viewModel::refreshHardwareAndApps
              )
            }
            composable<SonicRoute.ConditionBuilder> {
              ConditionBuilderScreen(
                activeProfile = activeProfile,
                onSaveConditionGroup = viewModel::saveConditionGroup,
                onSaveActions = viewModel::saveActions
              )
            }
            composable<SonicRoute.OcrController> {
              OcrControllerScreen(
                activeProfile = activeProfile,
                telemetry = telemetry,
                onUpdateInterval = viewModel::updateOcrInterval,
                onUpdateScale = viewModel::updateOcrScale,
                onUpdateDetectionMode = viewModel::updateDetectionMode
              )
            }
            composable<SonicRoute.RegionSelector> {
              RegionSelectorScreen(
                activeProfile = activeProfile,
                onSaveRegions = viewModel::saveRegions
              )
            }
            composable<SonicRoute.FloatingWidget> {
              FloatingWidgetSettingsScreen(
                config = settings.floatingWidgetConfig,
                overlayGranted = telemetry.overlayReady,
                onSaveConfig = viewModel::saveFloatingWidgetConfig
              )
            }
            composable<SonicRoute.CustomizationStudio> {
              CustomizationStudioScreen(
                activeConfig = settings.themeConfig,
                savedPresets = themePresets,
                onApplyConfig = viewModel::saveThemeConfig,
                onSaveAsPreset = viewModel::saveThemeAsPreset,
                onResetDefault = viewModel::resetThemeToDefault,
                onExportTheme = viewModel::exportThemeJson,
                onImportTheme = viewModel::importThemeJson
              )
            }
            composable<SonicRoute.CostSimulator> {
              CostSimulatorScreen(
                activeProfile = activeProfile,
                capabilities = capabilities,
                durationHours = simHours,
                comparisons = comparisons,
                onChangeDurationHours = viewModel::setSimulationDuration
              )
            }
            composable<SonicRoute.DeviceBenchmark> {
              DeviceBenchmarkScreen(
                activeProfile = activeProfile,
                progress = benchProgress,
                history = benchmarks,
                onStartBenchmark = viewModel::startBenchmark,
                onStopBenchmark = viewModel::stopBenchmark,
                onClearHistory = viewModel::clearBenchmarks,
                onApplyRecommendation = viewModel::applyBenchmarkRecommendations
              )
            }
            composable<SonicRoute.LiveMonitor> {
              LiveMonitorScreen(
                telemetry = telemetry,
                logs = logs,
                onToggleTestMode = viewModel::setTestMode,
                onRunTestScan = viewModel::runTestScan,
                onToggleMonitoringPause = viewModel::toggleMonitoringPaused,
                onClearLogs = viewModel::clearAllLogs,
                onExportDiagnostics = viewModel::exportDiagnosticReport
              )
            }
            composable<SonicRoute.ActivityHistory> {
              ActivityHistoryScreen(
                logs = logs,
                retentionDays = settings.logRetentionDays,
                onSetRetentionDays = viewModel::setLogRetentionDays,
                onClearLogs = viewModel::clearAllLogs,
                onExportDiagnostics = viewModel::exportDiagnosticReport
              )
            }
            composable<SonicRoute.Permissions> {
              PermissionsScreen(
                telemetry = telemetry,
                onRequestMediaProjection = viewModel::requestMediaProjectionConsent,
                onRefreshStatus = viewModel::refreshHardwareAndApps
              )
            }
            composable<SonicRoute.AdvancedSettings> {
              AdvancedSettingsScreen(
                capabilities = capabilities,
                activeProfile = activeProfile,
                manualOverrideEnabled = settings.manualOverrideEnabled,
                manualOcrScale = settings.manualOcrScale,
                notifConfig = settings.notificationConfig,
                onUpdateOptimizationMode = viewModel::updateOptimizationMode,
                onSetDeviceOverride = viewModel::setDeviceOverride,
                onSaveNotifConfig = viewModel::saveNotificationConfig,
                onRefreshHardware = viewModel::refreshHardwareAndApps,
                onExportDiagnostics = viewModel::exportDiagnosticReport
              )
            }
          }
        }
      }

      if (showAllModulesSheet) {
        ModalBottomSheet(onDismissRequest = { showAllModulesSheet = false }) {
          Text(
            "Sonic Auto Clicker Max — All 13 Modules",
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
          )
          LazyColumn(
            modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
          ) {
            items(allModules) { entry ->
              val selected = currentDest?.hasRoute(entry.route::class) == true
              ListItem(
                headlineContent = {
                  Text(
                    entry.label,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                  )
                },
                leadingContent = {
                  Icon(
                    entry.icon,
                    contentDescription = null,
                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                  )
                },
                modifier = Modifier.clickable {
                  showAllModulesSheet = false
                  navigateTo(entry.route)
                }
              )
            }
          }
        }
      }
    }
  }
}
