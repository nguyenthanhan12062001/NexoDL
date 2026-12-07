package com.example.data.repository

import com.example.data.local.AudioMode
import com.example.data.local.DownloadStatus
import com.example.data.local.DownloadTaskDao
import com.example.data.local.DownloadTaskEntity
import com.example.data.local.DownloadedMediaDao
import com.example.data.local.DownloadedMediaEntity
import com.example.data.local.SavedChannelDao
import com.example.data.local.SavedChannelEntity
import com.example.download.MediaStorageHelper
import com.example.extractor.ErrorKind
import com.example.extractor.MediaPost
import com.example.extractor.MediaType
import com.example.extractor.PlatformType
import com.example.extractor.ProfileSummary
import com.example.extractor.VideoQualityOption
import com.example.extractor.VideoQualityPreset
import com.example.extractor.VideoQualitySelector
import kotlinx.coroutines.flow.Flow

class NexoRepository(
  private val channelDao: SavedChannelDao,
  private val taskDao: DownloadTaskDao,
  private val mediaDao: DownloadedMediaDao,
  private val storageHelper: MediaStorageHelper? = null,
) {
  val savedChannels: Flow<List<SavedChannelEntity>> = channelDao.observeAll()
  val downloadTasks: Flow<List<DownloadTaskEntity>> = taskDao.observeAll()
  val downloadedMedia: Flow<List<DownloadedMediaEntity>> = mediaDao.observeAll()

  fun observeDownloadedIds(platform: PlatformType): Flow<List<String>> =
    mediaDao.observeDownloadedExternalIds(platform.id)

  fun observeAllDownloadedKeys(): Flow<List<String>> =
    mediaDao.observeAllDownloadedKeys()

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
        qualityPreset = existing?.qualityPreset ?: VideoQualityPreset.BEST_AVAILABLE,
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
    qualityPreset: VideoQualityPreset = if (preferHd) VideoQualityPreset.BEST_AVAILABLE else VideoQualityPreset.SD_DATA_SAVER,
    selectedQualityByPostId: Map<String, VideoQualityOption> = emptyMap(),
    preferUniversalCodec: Boolean = false,
  ): Int {
    if (posts.isEmpty()) return 0
    val baseOrder = System.currentTimeMillis()
    val entities =
      posts.mapIndexed { idx, post ->
        val chosen =
          selectedQualityByPostId[post.externalId]
            ?: VideoQualitySelector.pickByPreset(
              options = post.qualityOptions,
              preset = qualityPreset,
              preferUniversalCodec = preferUniversalCodec,
            )
        val effectivePreferHd =
          when {
            chosen != null -> chosen.shortSide >= 720 || chosen.shortSide == 0 && preferHd
            qualityPreset == VideoQualityPreset.SD_DATA_SAVER -> false
            else -> preferHd || qualityPreset != VideoQualityPreset.SD_DATA_SAVER
          }
        val hdUrl = chosen?.url?.takeIf { it.isNotBlank() } ?: post.downloadUrlHd
        val sdUrl = post.downloadUrlSd.ifBlank { hdUrl }
        val fallbackTargetShortSide =
          when (qualityPreset) {
            VideoQualityPreset.HD_1080P -> 1080
            VideoQualityPreset.HD_720P -> 720
            VideoQualityPreset.SD_DATA_SAVER -> 540
            VideoQualityPreset.BEST_AVAILABLE -> 0
          }
        val qualityLabel =
          when {
            post.mediaType == MediaType.PHOTO_SLIDE -> "HD"
            audioMode == AudioMode.MP3_ONLY -> "MP3"
            chosen != null -> chosen.shortBadgeText
            else ->
              when (qualityPreset) {
                VideoQualityPreset.BEST_AVAILABLE -> "MAX"
                VideoQualityPreset.HD_1080P -> "1080p"
                VideoQualityPreset.HD_720P -> "720p"
                VideoQualityPreset.SD_DATA_SAVER -> "SD"
              }
          }
        DownloadTaskEntity(
          id = "${post.platform.id}:${post.externalId}",
          platformId = post.platform.id,
          externalId = post.externalId,
          channelHandle = post.channelHandle,
          title = post.title,
          thumbnailUrl = post.thumbnailUrl,
          sourcePageUrl = post.sourcePageUrl,
          downloadUrlHd = hdUrl,
          downloadUrlSd = sdUrl,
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
          preferHd = effectivePreferHd,
          audioMode = audioMode,
          selectedQualityLabel = qualityLabel,
          targetShortSide = chosen?.shortSide ?: fallbackTargetShortSide,
          targetFps = chosen?.fps ?: 0,
          targetCodec = chosen?.codec?.takeIf { it.isNotBlank() } ?: if (preferUniversalCodec) "H.264" else "",
          fallbackUrlsJoined = chosen?.fallbackUrls?.joinToString("\n").orEmpty(),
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
    val isFailedRetry = task.status == DownloadStatus.FAILED
    val shouldClearUrls = isFailedRetry && task.sourcePageUrl.isNotBlank()
    taskDao.upsert(
      task.copy(
        status = DownloadStatus.QUEUED,
        errorKind = ErrorKind.NONE,
        errorMessage = "",
        retryCount = 0,
        speedBytesPerSec = 0L,
        downloadUrlHd = if (shouldClearUrls) "" else task.downloadUrlHd,
        downloadUrlSd = if (shouldClearUrls) "" else task.downloadUrlSd,
        audioUrl = if (shouldClearUrls) "" else task.audioUrl,
        fallbackUrlsJoined = if (shouldClearUrls) "" else task.fallbackUrlsJoined,
      )
    )
  }

  suspend fun pauseAll() = taskDao.pauseAllActive()
  suspend fun resumeAll() = taskDao.resumeAllPausedOrWaiting()
  suspend fun retryAllFailed() = taskDao.retryAllFailed()

  suspend fun clearCompleted() {
    val completedIds = taskDao.getIdsByStatus(DownloadStatus.COMPLETED)
    completedIds.forEach { storageHelper?.deletePartialFilesForTask(it) }
    taskDao.clearCompleted()
  }

  suspend fun clearFailed() {
    val failedIds = taskDao.getIdsByStatus(DownloadStatus.FAILED)
    failedIds.forEach { storageHelper?.deletePartialFilesForTask(it) }
    taskDao.clearFailed()
  }

  suspend fun deleteTask(id: String) {
    storageHelper?.deletePartialFilesForTask(id)
    taskDao.deleteById(id)
  }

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
