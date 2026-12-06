package com.example.network

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity

object NotificationHelper {
  const val CHANNEL_SERVICES = "am_freenet_services"
  const val CHANNEL_ALERTS = "am_freenet_alerts"

  const val NOTIF_ID_VPN = 1001
  const val NOTIF_ID_SENDER = 1002
  private var alertCounter = 2000

  fun ensureChannels(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
      val serviceChannel =
        NotificationChannel(
          CHANNEL_SERVICES,
          "Active Connections & Sharing",
          NotificationManager.IMPORTANCE_LOW,
        ).apply {
          description = "Persistent status for AM Freenet VPN and Sender sharing sessions"
        }
      val alertChannel =
        NotificationChannel(
          CHANNEL_ALERTS,
          "Quota & Connection Alerts",
          NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
          description = "Alerts for receiver connections, quota thresholds, and disconnections"
        }
      nm.createNotificationChannel(serviceChannel)
      nm.createNotificationChannel(alertChannel)
    }
  }

  fun buildServiceNotification(
    context: Context,
    title: String,
    text: String,
  ): Notification {
    ensureChannels(context)
    val pendingIntent =
      PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
      )
    return NotificationCompat.Builder(context, CHANNEL_SERVICES)
      .setSmallIcon(android.R.drawable.stat_sys_upload_done)
      .setContentTitle(title)
      .setContentText(text)
      .setContentIntent(pendingIntent)
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .build()
  }

  fun postAlert(context: Context, title: String, message: String) {
    ensureChannels(context)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      val granted =
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
          PackageManager.PERMISSION_GRANTED
      if (!granted) return
    }
    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    val notification =
      NotificationCompat.Builder(context, CHANNEL_ALERTS)
        .setSmallIcon(android.R.drawable.ic_dialog_info)
        .setContentTitle(title)
        .setContentText(message)
        .setAutoCancel(true)
        .build()
    nm.notify(++alertCounter, notification)
  }
}
