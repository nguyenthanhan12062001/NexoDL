package com.example.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.NexoDlApp
import com.example.data.local.AutoSyncFrequency
import com.example.data.local.SavedChannelEntity
import com.example.extractor.LogLevel
import com.example.extractor.MediaPost
import com.example.extractor.PlatformType
import com.example.extractor.ScanEvent
import com.example.extractor.ScanMode
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first

object ChannelRuleFilter {
  fun filterNewPosts(
    posts: List<MediaPost>,
    rules: SavedChannelEntity,
    downloadedIds: Set<String>,
    onSkipLog: ((String) -> Unit)? = null,
  ): List<MediaPost> {
    val accepted = mutableListOf<MediaPost>()
    for (post in posts) {
      if (downloadedIds.contains(post.externalId) || downloadedIds.contains("${post.platform.id}:${post.externalId}")) {
        onSkipLog?.invoke("Skipped duplicate: ${post.title}")
        continue
      }
      if (rules.minDurationSec > 0 && post.durationSec in 1 until rules.minDurationSec) {
        onSkipLog?.invoke(
          "Skipped by rule (${post.durationSec}s < ${rules.minDurationSec}s): ${post.title}",
        )
        continue
      }
      if (rules.minViews > 0 && post.viewCount < rules.minViews) {
        onSkipLog?.invoke(
          "Skipped by rule (${post.viewCount} views < ${rules.minViews}): ${post.title}",
        )
        continue
      }
      accepted.add(post)
    }
    return accepted
  }
}

object ChannelSyncScheduler {
  const val UNIQUE_PERIODIC_WORK = "nexodl_channel_auto_sync"
  const val UNIQUE_IMMEDIATE_WORK = "nexodl_channel_sync_now"

  fun schedule(
    context: Context,
    frequency: AutoSyncFrequency,
    wifiOnly: Boolean,
  ) {
    val wm = WorkManager.getInstance(context.applicationContext)
    if (frequency == AutoSyncFrequency.OFF || frequency.hours <= 0) {
      wm.cancelUniqueWork(UNIQUE_PERIODIC_WORK)
      return
    }
    val constraints =
      Constraints.Builder()
        .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
        .setRequiresBatteryNotLow(true)
        .build()

    val request =
      PeriodicWorkRequestBuilder<ChannelAutoSyncWorker>(
        frequency.hours.toLong(),
        TimeUnit.HOURS,
      )
        .setConstraints(constraints)
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
        .build()

    wm.enqueueUniquePeriodicWork(
      UNIQUE_PERIODIC_WORK,
      ExistingPeriodicWorkPolicy.UPDATE,
      request,
    )
  }

  fun runNow(context: Context) {
    val wm = WorkManager.getInstance(context.applicationContext)
    val constraints =
      Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()
    val request =
      OneTimeWorkRequestBuilder<ChannelAutoSyncWorker>()
        .setConstraints(constraints)
        .build()
    wm.enqueueUniqueWork(
      UNIQUE_IMMEDIATE_WORK,
      ExistingWorkPolicy.REPLACE,
      request,
    )
  }
}

class ChannelAutoSyncWorker(
  appContext: Context,
  params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

  override suspend fun doWork(): Result {
    val app = applicationContext as? NexoDlApp ?: return Result.failure()
    val prefs = app.preferences.preferences.first()
    val channels = app.repository.savedChannels.first().filter { it.autoDownloadNew }
    if (channels.isEmpty()) {
      app.preferences.setLastBackgroundSyncAt(System.currentTimeMillis())
      return Result.success()
    }

    app.liveBus.log(LogLevel.INFO, "Auto-sync started for ${channels.size} channel(s)")
    var totalQueued = 0
    var hadTransientFailure = false

    for (channel in channels) {
      val platform = PlatformType.fromId(channel.platformId)
      val extractor = app.extractorRegistry.get(platform) ?: continue
      val downloadedIds = app.repository.observeDownloadedIds(platform).first().toSet()
      val discoveredPosts = mutableListOf<MediaPost>()
      var latestProfile = null as com.example.extractor.ProfileSummary?

      val syncInput =
        if (platform == PlatformType.DOUYIN) "douyin:${channel.channelHandle}"
        else "@${channel.channelHandle}"
      runCatching {
        extractor
          .resolveProfile(
            rawInput = syncInput,
            mode = ScanMode.LATEST_30,
            startCursor = "0",
            scanDelayMs = prefs.scanDelayMs,
          )
          .collect { event ->
            when (event) {
              is ScanEvent.ProfileLoaded -> latestProfile = event.profile
              is ScanEvent.PageLoaded -> discoveredPosts.addAll(event.posts)
              is ScanEvent.VerificationNeeded -> {
                app.liveBus.log(
                  LogLevel.WARNING,
                  "Auto-sync skipped @${channel.channelHandle}: interactive verification needed",
                )
              }
              is ScanEvent.Failed -> {
                hadTransientFailure = true
                app.liveBus.log(
                  LogLevel.WARNING,
                  "Auto-sync error for @${channel.channelHandle}: ${event.message}",
                )
              }
              else -> Unit
            }
          }
      }.onFailure {
        hadTransientFailure = true
      }

      val distinct = discoveredPosts.distinctBy { it.externalId }
      if (distinct.isNotEmpty()) {
        val filtered = ChannelRuleFilter.filterNewPosts(distinct, channel, downloadedIds)
        if (filtered.isNotEmpty()) {
          val queued =
            app.repository.enqueuePosts(
              posts = filtered,
              preferHd = channel.preferHd,
              audioMode = channel.audioMode,
              qualityPreset = channel.qualityPreset,
            )
          totalQueued += queued
        }
        latestProfile?.let { prof ->
          app.repository.saveOrUpdateProfile(prof, maxOf(channel.totalVideoCount, distinct.size))
        }
      }
    }

    if (totalQueued > 0) {
      app.downloadEngine.kickScheduler()
      app.liveBus.log(LogLevel.SUCCESS, "Auto-sync queued $totalQueued new item(s) across saved channels")
    } else {
      app.liveBus.log(LogLevel.INFO, "Auto-sync complete: no new matching posts found")
    }

    app.preferences.setLastBackgroundSyncAt(System.currentTimeMillis())
    return if (hadTransientFailure && totalQueued == 0 && runAttemptCount < 2) {
      Result.retry()
    } else {
      Result.success()
    }
  }
}
