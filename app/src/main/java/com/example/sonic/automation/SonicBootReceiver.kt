package com.example.sonic.automation

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.SonicApplication
import com.example.sonic.widget.SonicWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class SonicBootReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent?) {
    if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
    val app = context.applicationContext as? SonicApplication ?: return
    // Safety-first: never silently resume clicking after device reboot; reset active run state & refresh widget
    CoroutineScope(Dispatchers.IO).launch {
      app.repository.settingsDataStore.setMasterSwitch(false)
      app.repository.schedulePeriodicLogCleanup()
      SonicWidgetProvider.requestWidgetRefresh(context)
    }
  }
}
