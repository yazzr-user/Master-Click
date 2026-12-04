package com.example

import android.app.Application
import com.example.sonic.automation.AutomationCoordinator
import com.example.sonic.benchmark.BenchmarkEngine
import com.example.sonic.core.DeviceCapabilityManager
import com.example.sonic.database.SettingsDataStore
import com.example.sonic.database.SonicDatabase
import com.example.sonic.database.SonicRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class SonicApplication : Application() {

  private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  lateinit var database: SonicDatabase
    private set
  lateinit var repository: SonicRepository
    private set
  lateinit var capabilityManager: DeviceCapabilityManager
    private set
  lateinit var coordinator: AutomationCoordinator
    private set
  lateinit var benchmarkEngine: BenchmarkEngine
    private set

  override fun onCreate() {
    super.onCreate()
    database = SonicDatabase.getInstance(this)
    val dataStore = SettingsDataStore(this)
    repository = SonicRepository(this, database, dataStore)
    capabilityManager = DeviceCapabilityManager(this)
    coordinator = AutomationCoordinator(this, repository, capabilityManager)
    benchmarkEngine = BenchmarkEngine(
      context = this,
      repository = repository,
      capabilityManager = capabilityManager,
      ocrEngine = coordinator.ocrEngine,
      screenCaptureManager = coordinator.screenCaptureManager
    )

    appScope.launch {
      repository.seedInitialDataIfEmpty()
      repository.schedulePeriodicLogCleanup()
      coordinator.refreshPermissionAndDeviceTelemetry()
    }
  }
}
