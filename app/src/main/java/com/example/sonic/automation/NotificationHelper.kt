package com.example.sonic.automation

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.sonic.core.NotificationAlertConfig

class NotificationHelper(private val context: Context) {

  companion object {
    const val CHANNEL_AUTOMATION = "sonic_automation_service"
    const val CHANNEL_ALERTS = "sonic_automation_alerts"
    const val NOTIFICATION_ID_SERVICE = 4101
    private var alertSeq = 4200
  }

  private val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

  fun ensureChannels() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val serviceChannel = NotificationChannel(
        CHANNEL_AUTOMATION,
        context.getString(R.string.notification_channel_automation),
        NotificationManager.IMPORTANCE_LOW
      ).apply {
        description = "Persistent indicator while Sonic Auto Clicker Max automation or overlay is active"
      }
      val alertChannel = NotificationChannel(
        CHANNEL_ALERTS,
        context.getString(R.string.notification_channel_alerts),
        NotificationManager.IMPORTANCE_DEFAULT
      ).apply {
        description = "Condition matches, action alerts, permission warnings, and thermal alerts"
      }
      mgr.createNotificationChannel(serviceChannel)
      mgr.createNotificationChannel(alertChannel)
    }
  }

  fun buildServiceNotification(statusTitle: String, statusDetail: String): Notification {
    ensureChannels()
    val openIntent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
    }
    val openPending = PendingIntent.getActivity(
      context,
      0,
      openIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    val emergencyIntent = Intent(context, SonicAutomationService::class.java).apply {
      action = SonicAutomationService.ACTION_EMERGENCY_STOP
    }
    val emergencyPending = PendingIntent.getService(
      context,
      1,
      emergencyIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    return NotificationCompat.Builder(context, CHANNEL_AUTOMATION)
      .setSmallIcon(android.R.drawable.ic_menu_mylocation)
      .setContentTitle(statusTitle)
      .setContentText(statusDetail)
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setContentIntent(openPending)
      .addAction(android.R.drawable.ic_delete, "EMERGENCY STOP", emergencyPending)
      .build()
  }

  fun canPostNotifications(): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED
    } else true
  }

  fun postAlert(title: String, body: String, config: NotificationAlertConfig) {
    ensureChannels()
    if (config.vibrationEnabled) {
      triggerVibration(config.vibrationDurationMs)
    }
    if (!canPostNotifications()) return

    val builder = NotificationCompat.Builder(context, CHANNEL_ALERTS)
      .setSmallIcon(android.R.drawable.ic_dialog_info)
      .setContentTitle(title)
      .setContentText(body)
      .setAutoCancel(true)
    if (config.soundEnabled) {
      builder.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))
    } else {
      builder.setSilent(true)
    }
    alertSeq = if (alertSeq > 4300) 4200 else alertSeq + 1
    mgr.notify(alertSeq, builder.build())
  }

  @Suppress("DEPRECATION")
  private fun triggerVibration(durationMs: Long) {
    val safeMs = durationMs.coerceIn(30L, 1000L)
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
        vm.defaultVibrator.vibrate(VibrationEffect.createOneShot(safeMs, VibrationEffect.DEFAULT_AMPLITUDE))
      } else {
        val vib = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
          vib.vibrate(VibrationEffect.createOneShot(safeMs, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
          vib.vibrate(safeMs)
        }
      }
    } catch (_: Throwable) {}
  }
}
