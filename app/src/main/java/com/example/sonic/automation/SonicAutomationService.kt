package com.example.sonic.automation

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.SonicApplication
import com.example.sonic.overlay.FloatingControlOverlay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class SonicAutomationService : Service() {

  companion object {
    const val ACTION_SYNC_STATE = "com.example.sonic.ACTION_SYNC_STATE"
    const val ACTION_START_AUTOMATION = "com.example.sonic.ACTION_START_AUTOMATION"
    const val ACTION_PAUSE_RESUME = "com.example.sonic.ACTION_PAUSE_RESUME"
    const val ACTION_EMERGENCY_STOP = "com.example.sonic.ACTION_EMERGENCY_STOP"
    const val ACTION_MEDIA_PROJECTION_GRANTED = "com.example.sonic.ACTION_MEDIA_PROJECTION_GRANTED"
    const val EXTRA_RESULT_CODE = "extra_result_code"
    const val EXTRA_RESULT_DATA = "extra_result_data"

    fun ensureStarted(context: Context, action: String = ACTION_SYNC_STATE) {
      val intent = Intent(context, SonicAutomationService::class.java).apply {
        this.action = action
      }
      ContextCompat.startForegroundService(context, intent)
    }

    fun deliverMediaProjectionConsent(context: Context, resultCode: Int, data: Intent) {
      val intent = Intent(context, SonicAutomationService::class.java).apply {
        action = ACTION_MEDIA_PROJECTION_GRANTED
        putExtra(EXTRA_RESULT_CODE, resultCode)
        putExtra(EXTRA_RESULT_DATA, data)
      }
      ContextCompat.startForegroundService(context, intent)
    }
  }

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private lateinit var notificationHelper: NotificationHelper
  private var overlay: FloatingControlOverlay? = null
  private var hasMediaProjectionType = false

  override fun onCreate() {
    super.onCreate()
    notificationHelper = NotificationHelper(this)
    val app = application as SonicApplication
    overlay = FloatingControlOverlay(
      context = this,
      coordinator = app.coordinator,
      onSavePosition = { x, y ->
        scope.launch(Dispatchers.IO) {
          val cur = app.repository.settingsDataStore.settingsFlow
          cur.collect { s ->
            app.repository.settingsDataStore.saveFloatingWidgetConfig(
              s.floatingWidgetConfig.copy(posX = x, posY = y)
            )
            this@launch.cancel()
          }
        }
      },
      onToggleExpanded = { expanded ->
        scope.launch(Dispatchers.IO) {
          app.repository.settingsDataStore.settingsFlow.collect { s ->
            app.repository.settingsDataStore.saveFloatingWidgetConfig(
              s.floatingWidgetConfig.copy(expanded = expanded)
            )
            this@launch.cancel()
          }
        }
      }
    )

    promoteForeground(includeMediaProjection = false, title = "Sonic Auto Clicker Max", detail = "Service ready")

    scope.launch {
      combine(
        app.repository.settingsDataStore.settingsFlow,
        app.coordinator.telemetryFlow
      ) { settings, telemetry -> settings to telemetry }
        .collect { (settings, telemetry) ->
          overlay?.showOrUpdate(settings.floatingWidgetConfig, telemetry)
          val title = if (telemetry.masterSwitchOn) {
            "Sonic Active • ${telemetry.activeProfileName}"
          } else {
            "Sonic Standby • Overlay Ready"
          }
          val detail = "${telemetry.runState.label} | ${telemetry.activeDetectionMode.displayName}"
          promoteForeground(includeMediaProjection = hasMediaProjectionType, title = title, detail = detail)
        }
    }
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    val app = application as SonicApplication
    when (intent?.action) {
      ACTION_START_AUTOMATION -> app.coordinator.startAutomationLoop()
      ACTION_PAUSE_RESUME -> {
        val st = app.coordinator.telemetryFlow.value.runState
        if (st == com.example.sonic.core.AutomationRunState.PAUSED) {
          app.coordinator.resumeAutomation()
        } else {
          app.coordinator.pauseAutomation()
        }
      }
      ACTION_EMERGENCY_STOP -> {
        hasMediaProjectionType = false
        app.coordinator.emergencyStop()
        promoteForeground(includeMediaProjection = false, title = "Sonic Stopped", detail = "Emergency stop executed")
      }
      ACTION_MEDIA_PROJECTION_GRANTED -> {
        val code = intent.getIntExtra(EXTRA_RESULT_CODE, -1)
        @Suppress("DEPRECATION")
        val data = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
          intent.getParcelableExtra(EXTRA_RESULT_DATA)
        }
        if (data != null) {
          // Must promote foreground service with MEDIA_PROJECTION type BEFORE calling getMediaProjection on Android 14+
          hasMediaProjectionType = true
          promoteForeground(includeMediaProjection = true, title = "Sonic OCR Capture Ready", detail = "MediaProjection active")
          val caps = app.capabilityManager.detectCapabilities()
          app.coordinator.screenCaptureManager.onProjectionStopped = {
            hasMediaProjectionType = false
            app.coordinator.refreshPermissionAndDeviceTelemetry()
          }
          app.coordinator.screenCaptureManager.startProjection(code, data, caps.recommendedOcrScale)
          app.coordinator.refreshPermissionAndDeviceTelemetry()
        }
      }
    }
    return START_STICKY
  }

  private fun promoteForeground(includeMediaProjection: Boolean, title: String, detail: String) {
    val notification = notificationHelper.buildServiceNotification(title, detail)
    val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      if (includeMediaProjection) {
        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
      } else {
        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
      }
    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && includeMediaProjection) {
      ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
    } else 0
    ServiceCompat.startForeground(this, NotificationHelper.NOTIFICATION_ID_SERVICE, notification, type)
  }

  override fun onDestroy() {
    overlay?.hide()
    scope.cancel()
    super.onDestroy()
  }

  override fun onBind(intent: Intent?): IBinder? = null
}
