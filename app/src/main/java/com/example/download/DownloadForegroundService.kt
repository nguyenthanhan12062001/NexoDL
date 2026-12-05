package com.example.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.NexoDlApp
import com.example.R
import com.example.data.local.DownloadStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class DownloadForegroundService : Service() {

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private var observerJob: Job? = null
  private var pendingStopJob: Job? = null

  override fun onCreate() {
    super.onCreate()
    ensureChannel()
    startForeground(NOTIFICATION_ID, buildNotification("NexoDL", "Preparing batch downloads…", 0, 0, true))

    val app = applicationContext as? NexoDlApp ?: return
    observerJob =
      scope.launch {
        combine(app.repository.downloadTasks, app.downloadEngine.liveProgress) { tasks, progressMap ->
          tasks.map { task ->
            val live = progressMap[task.id]
            if (live != null && task.status == DownloadStatus.DOWNLOADING) {
              task.copy(
                bytesDownloaded = live.bytesDownloaded,
                totalBytes = live.totalBytes,
                speedBytesPerSec = live.speedBytesPerSec,
              )
            } else {
              task
            }
          }
        }.collect { tasks ->
          val active = tasks.count { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED }
          val done = tasks.count { it.status == DownloadStatus.COMPLETED }
          val total = active + done
          if (active == 0) {
            if (pendingStopJob?.isActive != true) {
              pendingStopJob =
                scope.launch {
                  // Grace delay avoids startForegroundService/stopSelf race on rapid retries
                  delay(700L)
                  stopForeground(STOP_FOREGROUND_REMOVE)
                  stopSelf()
                }
            }
          } else {
            pendingStopJob?.cancel()
            pendingStopJob = null
            val current = tasks.firstOrNull { it.status == DownloadStatus.DOWNLOADING }
            val pct =
              if (current != null && current.totalBytes > 0)
                ((current.bytesDownloaded * 100) / current.totalBytes).toInt().coerceIn(0, 100)
              else 0
            val manager = getSystemService(NotificationManager::class.java)
            manager?.notify(
              NOTIFICATION_ID,
              buildNotification(
                title = "NexoDL • ${done}/$total",
                text = current?.let { "@${it.channelHandle}: ${it.title}" } ?: "Queued: $active",
                progress = pct,
                max = 100,
                indeterminate = current == null || current.totalBytes <= 0,
              ),
            )
          }
        }
      }
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    pendingStopJob?.cancel()
    pendingStopJob = null
    ensureChannel()
    startForeground(NOTIFICATION_ID, buildNotification("NexoDL", "Preparing batch downloads…", 0, 0, true))
    return START_NOT_STICKY
  }

  override fun onDestroy() {
    pendingStopJob?.cancel()
    observerJob?.cancel()
    scope.cancel()
    super.onDestroy()
  }

  override fun onBind(intent: Intent?): IBinder? = null

  private fun ensureChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val channel =
        NotificationChannel(
          CHANNEL_ID,
          "NexoDL Downloads",
          NotificationManager.IMPORTANCE_LOW,
        )
      getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }
  }

  private fun buildNotification(
    title: String,
    text: String,
    progress: Int,
    max: Int,
    indeterminate: Boolean,
  ): Notification =
    NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_stat_nexodl)
      .setContentTitle(title)
      .setContentText(text)
      .setOnlyAlertOnce(true)
      .setOngoing(true)
      .setProgress(max, progress, indeterminate)
      .build()

  private companion object {
    const val CHANNEL_ID = "nexodl_downloads"
    const val NOTIFICATION_ID = 4102
  }
}
