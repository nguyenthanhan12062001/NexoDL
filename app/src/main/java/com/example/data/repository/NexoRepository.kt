package com.example.data.repository

import com.example.data.local.AudioMode
import com.example.data.local.DownloadStatus
import com.example.data.local.DownloadTaskDao
import com.example.data.local.DownloadTaskEntity
import com.example.data.local.DownloadedMediaDao
import com.example.data.local.DownloadedMediaEntity
import com.example.data.local.SavedChannelDao
import com.example.data.local.SavedChannelEntity
import com.example.extractor.ErrorKind
import com.example.extractor.MediaPost
import com.example.extractor.PlatformType
import com.example.extractor.ProfileSummary
import kotlinx.coroutines.flow.Flow

class NexoRepository(
  private val channelDao: SavedChannelDao,
  private val taskDao: DownloadTaskDao,
  private val mediaDao: DownloadedMediaDao,
) {
  val savedChannels: Flow<List<SavedChannelEntity>> = channelDao.observeAll()
  val downloadTasks: Flow<List<DownloadTaskEntity>> = taskDao.observeAll()
  val downloadedMedia: Flow<List<DownloadedMediaEntity>> = mediaDao.observeAll()

  fun observeDownloadedIds(platform: PlatformType): Flow<List<String>> =
    mediaDao.observeDownloadedExternalIds(platform.id)

  fun observeChannel(platform: PlatformType, handle: String): Flow<SavedChannelEntity?> =
    channelDao.observeById("${platform.id}:$handle")

  suspend fun saveOrUpdateProfile(profile: ProfileSummary, totalScanned: Int) {
    val id = "${profile.platform.id}:${profile.handle}"
    val existing = channelDao.getById(id)
    val entity =
      SavedChannelEntity(
        id = id,
        platformId = profile.platform.id,
        channelHandle = profile.handle,
        displayName = profile.displayName,
        avatarUrl = profile.avatarUrl.ifBlank { existing?.avatarUrl.orEmpty() },
        followerCount = if (profile.followerCount > 0) profile.followerCount else existing?.followerCount ?: 0L,
        totalVideoCount = maxOf(totalScanned, existing?.totalVideoCount ?: 0),
        lastScannedAt = System.currentTimeMillis(),
        verified = profile.verified || (existing?.verified ?: false),
        autoDownloadNew = existing?.autoDownloadNew ?: false,
        minDurationSec = existing?.minDurationSec ?: 0,
        minViews = existing?.minViews ?: 0L,
        preferHd = existing?.preferHd ?: true,
        audioMode = existing?.audioMode ?: AudioMode.KEEP_ORIGINAL,
      )
    channelDao.upsert(entity)
  }

  suspend fun updateChannelRules(channel: SavedChannelEntity) {
    channelDao.upsert(channel)
  }

  suspend fun deleteChannel(id: String) {
    channelDao.deleteById(id)
  }

  suspend fun getChannelById(id: String): SavedChannelEntity? = channelDao.getById(id)

  suspend fun enqueuePosts(
    posts: List<MediaPost>,
    preferHd: Boolean,
    audioMode: AudioMode,
  ): Int {
    if (posts.isEmpty()) return 0
    val baseOrder = System.currentTimeMillis()
    val entities =
      posts.mapIndexed { idx, post ->
        DownloadTaskEntity(
          id = "${post.platform.id}:${post.externalId}",
          platformId = post.platform.id,
          externalId = post.externalId,
          channelHandle = post.channelHandle,
          title = post.title,
          thumbnailUrl = post.thumbnailUrl,
          sourcePageUrl = post.sourcePageUrl,
          downloadUrlHd = post.downloadUrlHd,
          downloadUrlSd = post.downloadUrlSd,
          audioUrl = post.audioUrl,
          slideImageUrlsJoined = post.slideImageUrls.joinToString("\n"),
          mediaType = post.mediaType,
          durationSec = post.durationSec,
          viewCount = post.viewCount,
          status = DownloadStatus.QUEUED,
          errorKind = ErrorKind.NONE,
          errorMessage = "",
          retryCount = 0,
          priorityOrder = baseOrder + idx,
          preferHd = preferHd,
          audioMode = audioMode,
        )
      }
    taskDao.upsertAll(entities)
    return entities.size
  }

  suspend fun moveTaskToTop(taskId: String) {
    val task = taskDao.getById(taskId) ?: return
    val minOrder = taskDao.getMinPriorityOrder()
    taskDao.upsert(task.copy(priorityOrder = minOrder - 1L))
  }

  suspend fun reorderQueuedTasks(orderedIds: List<String>) {
    val all = orderedIds.mapIndexedNotNull { index, id ->
      taskDao.getById(id)?.copy(priorityOrder = index.toLong() + 1L)
    }
    if (all.isNotEmpty()) {
      taskDao.updateAll(all)
    }
  }

  suspend fun pauseTask(id: String) {
    val task = taskDao.getById(id) ?: return
    taskDao.upsert(task.copy(status = DownloadStatus.PAUSED))
  }

  suspend fun resumeOrRetryTask(id: String) {
    val task = taskDao.getById(id) ?: return
    taskDao.upsert(
      task.copy(
        status = DownloadStatus.QUEUED,
        errorKind = ErrorKind.NONE,
        errorMessage = "",
        retryCount = 0,
      )
    )
  }

  suspend fun pauseAll() = taskDao.pauseAllActive()
  suspend fun resumeAll() = taskDao.resumeAllPausedOrWaiting()
  suspend fun retryAllFailed() = taskDao.retryAllFailed()
  suspend fun clearCompleted() = taskDao.clearCompleted()
  suspend fun deleteTask(id: String) = taskDao.deleteById(id)

  suspend fun recordDownloadedMedia(media: DownloadedMediaEntity) {
    mediaDao.upsert(media)
  }

  suspend fun updateMediaLocationAndAlbum(
    id: String,
    newUri: String,
    newRelativePath: String,
    newAlbum: String,
  ) {
    mediaDao.updateLocationAndAlbum(id, newUri, newRelativePath, newAlbum)
  }

  suspend fun deleteDownloadedMediaRecords(ids: List<String>) {
    if (ids.isNotEmpty()) mediaDao.deleteByIds(ids)
  }
}
