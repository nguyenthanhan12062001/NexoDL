package com.example.update

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

object UpdateNotificationHelper {
  const val CHANNEL_ID = "nexodl_updates"
  const val NOTIFICATION_ID = 4201
  const val EXTRA_OPEN_UPDATE_DIALOG = "extra_open_update_dialog"

  fun ensureChannel(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val manager = context.getSystemService(NotificationManager::class.java) ?: return
      val existing = manager.getNotificationChannel(CHANNEL_ID)
      if (existing == null) {
        val channel =
          NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.update_notif_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
          ).apply {
            description = context.getString(R.string.update_notif_channel_desc)
          }
        manager.createNotificationChannel(channel)
      }
    }
  }

  fun showUpdateNotification(context: Context, updateInfo: AppUpdateInfo) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      val granted =
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
          PackageManager.PERMISSION_GRANTED
      if (!granted) return
    }

    ensureChannel(context)
    val manager = context.getSystemService(NotificationManager::class.java) ?: return

    val openAppIntent =
      Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        putExtra(EXTRA_OPEN_UPDATE_DIALOG, true)
      }
    val openAppPendingIntent =
      PendingIntent.getActivity(
        context,
        NOTIFICATION_ID,
        openAppIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val downloadTargetUrl = updateInfo.apkDownloadUrl ?: updateInfo.releasePageUrl
    val viewReleaseIntent =
      Intent(Intent.ACTION_VIEW, Uri.parse(downloadTargetUrl)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    val downloadPendingIntent =
      PendingIntent.getActivity(
        context,
        NOTIFICATION_ID + 1,
        viewReleaseIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val title = context.getString(R.string.update_notif_title, updateInfo.latestVersion)
    val summary =
      updateInfo.releaseNotes.lineSequence().firstOrNull { it.isNotBlank() }?.trim()
        ?: context.getString(R.string.update_notif_default_body, updateInfo.currentVersion, updateInfo.latestVersion)

    val notification =
      NotificationCompat.Builder(context, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_stat_nexodl)
        .setContentTitle(title)
        .setContentText(summary)
        .setStyle(NotificationCompat.BigTextStyle().bigText(summary))
        .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        .setAutoCancel(true)
        .setContentIntent(openAppPendingIntent)
        .addAction(
          R.drawable.ic_stat_nexodl,
          context.getString(
            if (updateInfo.apkDownloadUrl != null) R.string.update_action_download
            else R.string.update_action_view_github
          ),
          downloadPendingIntent,
        )
        .build()

    manager.notify(NOTIFICATION_ID, notification)
  }
}
