package com.example.sonic.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.SonicApplication
import com.example.sonic.automation.SonicAutomationService
import com.example.sonic.core.AutomationRunState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class SonicWidgetProvider : AppWidgetProvider() {

  companion object {
    const val ACTION_WIDGET_CMD = "com.example.sonic.WIDGET_ACTION"
    const val EXTRA_CMD = "extra_cmd"
    const val CMD_START_STOP = "cmd_start_stop"
    const val CMD_PAUSE_RESUME = "cmd_pause_resume"

    fun requestWidgetRefresh(context: Context) {
      val mgr = AppWidgetManager.getInstance(context)
      val ids = mgr.getAppWidgetIds(ComponentName(context, SonicWidgetProvider::class.java))
      if (ids.isNotEmpty()) {
        val intent = Intent(context, SonicWidgetProvider::class.java).apply {
          action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
          putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
        }
        context.sendBroadcast(intent)
      }
    }
  }

  override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
    val app = context.applicationContext as? SonicApplication
    CoroutineScope(Dispatchers.IO).launch {
      val settings = app?.repository?.settingsDataStore?.settingsFlow?.first()
      val profile = settings?.let { app.repository.getProfileById(it.activeProfileId) }
      val telemetry = app?.coordinator?.telemetryFlow?.value

      for (id in appWidgetIds) {
        val views = RemoteViews(context.packageName, R.layout.sonic_widget_layout)
        val runState = telemetry?.runState ?: AutomationRunState.STOPPED
        views.setTextViewText(R.id.widget_status_badge, runState.name)
        views.setTextViewText(R.id.widget_profile_name, "Profile: ${profile?.name ?: "Default"}")
        val modeName = profile?.detectionMode?.displayName ?: "Smart Adaptive"
        val lastCond = settings?.lastMatchedConditionSummary ?: "No match yet"
        views.setTextViewText(R.id.widget_mode_condition, "$modeName • $lastCond")

        val isRunning = runState == AutomationRunState.RUNNING || runState == AutomationRunState.IDLE_ARMED
        views.setTextViewText(R.id.widget_btn_start_stop, if (isRunning) "STOP" else "START")
        views.setTextViewText(R.id.widget_btn_pause_resume, if (runState == AutomationRunState.PAUSED) "RESUME" else "PAUSE")

        views.setOnClickPendingIntent(R.id.widget_btn_start_stop, buildCmdPendingIntent(context, CMD_START_STOP, 101))
        views.setOnClickPendingIntent(R.id.widget_btn_pause_resume, buildCmdPendingIntent(context, CMD_PAUSE_RESUME, 102))

        val openIntent = Intent(context, MainActivity::class.java).apply {
          flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPending = PendingIntent.getActivity(
          context,
          103,
          openIntent,
          PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_btn_open_app, openPending)
        appWidgetManager.updateAppWidget(id, views)
      }
    }
  }

  override fun onReceive(context: Context, intent: Intent) {
    super.onReceive(context, intent)
    if (intent.action == ACTION_WIDGET_CMD) {
      val app = context.applicationContext as? SonicApplication ?: return
      when (intent.getStringExtra(EXTRA_CMD)) {
        CMD_START_STOP -> {
          val running = app.coordinator.telemetryFlow.value.masterSwitchOn
          if (running) {
            app.coordinator.setMasterSwitch(false)
          } else {
            // Respect Android 12+ background FGS restrictions: start via validated coordinator;
            // if foreground service launch is restricted, open MainActivity transparently.
            try {
              SonicAutomationService.ensureStarted(context, SonicAutomationService.ACTION_START_AUTOMATION)
            } catch (_: Throwable) {
              app.coordinator.startAutomationLoop()
              val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
              }
              context.startActivity(openIntent)
            }
          }
        }
        CMD_PAUSE_RESUME -> {
          val st = app.coordinator.telemetryFlow.value.runState
          if (st == AutomationRunState.PAUSED) {
            app.coordinator.resumeAutomation()
          } else {
            app.coordinator.pauseAutomation()
          }
        }
      }
      requestWidgetRefresh(context)
    }
  }

  private fun buildCmdPendingIntent(context: Context, cmd: String, reqCode: Int): PendingIntent {
    val intent = Intent(context, SonicWidgetProvider::class.java).apply {
      action = ACTION_WIDGET_CMD
      putExtra(EXTRA_CMD, cmd)
    }
    return PendingIntent.getBroadcast(
      context,
      reqCode,
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
  }
}
