package com.example.update

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.NexoDlApp
import com.example.extractor.LogLevel
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first

object UpdateCheckScheduler {
  const val UNIQUE_UPDATE_CHECK_WORK = "nexodl_github_update_check"

  fun schedule(context: Context, enabled: Boolean) {
    runCatching {
      val wm = WorkManager.getInstance(context.applicationContext)
      if (!enabled) {
        wm.cancelUniqueWork(UNIQUE_UPDATE_CHECK_WORK)
        return
      }
      val constraints =
        Constraints.Builder()
          .setRequiredNetworkType(NetworkType.CONNECTED)
          .build()

      val request =
        PeriodicWorkRequestBuilder<UpdateCheckWorker>(12, TimeUnit.HOURS)
          .setConstraints(constraints)
          .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
          .build()

      wm.enqueueUniquePeriodicWork(
        UNIQUE_UPDATE_CHECK_WORK,
        ExistingPeriodicWorkPolicy.KEEP,
        request,
      )
    }
  }
}

class UpdateCheckWorker(
  appContext: Context,
  params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

  override suspend fun doWork(): Result {
    val app = applicationContext as? NexoDlApp ?: return Result.failure()
    val prefs = app.preferences.preferences.first()
    if (!prefs.autoCheckUpdates) {
      return Result.success()
    }

    val result = app.updateChecker.checkForUpdate()
    app.preferences.setLastUpdateCheckAt(System.currentTimeMillis())

    return result.fold(
      onSuccess = { info ->
        if (
          info.hasUpdate &&
            info.latestVersion != prefs.skippedUpdateVersion &&
            info.latestVersion != prefs.lastNotifiedUpdateVersion
        ) {
          UpdateNotificationHelper.showUpdateNotification(app, info)
          app.preferences.setLastNotifiedUpdateVersion(info.latestVersion)
          app.liveBus.log(
            LogLevel.INFO,
            "New GitHub release detected: v${info.latestVersion} (${info.releasePageUrl})",
          )
        }
        Result.success()
      },
      onFailure = {
        if (runAttemptCount < 2) Result.retry() else Result.success()
      },
    )
  }
}
