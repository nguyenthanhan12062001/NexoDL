package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface SavedChannelDao {
  @Query("SELECT * FROM saved_channels ORDER BY lastScannedAt DESC")
  fun observeAll(): Flow<List<SavedChannelEntity>>

  @Query("SELECT * FROM saved_channels WHERE id = :id LIMIT 1")
  suspend fun getById(id: String): SavedChannelEntity?

  @Query("SELECT * FROM saved_channels WHERE id = :id LIMIT 1")
  fun observeById(id: String): Flow<SavedChannelEntity?>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(channel: SavedChannelEntity)

  @Query("DELETE FROM saved_channels WHERE id = :id")
  suspend fun deleteById(id: String)
}

@Dao
interface DownloadTaskDao {
  @Query("SELECT * FROM download_tasks ORDER BY priorityOrder ASC, createdAt ASC")
  fun observeAll(): Flow<List<DownloadTaskEntity>>

  @Query(
    "SELECT * FROM download_tasks WHERE status IN ('QUEUED', 'WAITING_NETWORK') ORDER BY priorityOrder ASC, createdAt ASC LIMIT :limit"
  )
  suspend fun getNextRunnableTasks(limit: Int): List<DownloadTaskEntity>

  @Query("SELECT * FROM download_tasks WHERE id = :id LIMIT 1")
  suspend fun getById(id: String): DownloadTaskEntity?

  @Query("SELECT COALESCE(MIN(priorityOrder), 0) FROM download_tasks")
  suspend fun getMinPriorityOrder(): Long

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertAll(tasks: List<DownloadTaskEntity>)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(task: DownloadTaskEntity)

  @Update
  suspend fun updateAll(tasks: List<DownloadTaskEntity>)

  @Query(
    "UPDATE download_tasks SET bytesDownloaded = :bytesDownloaded, totalBytes = :totalBytes, speedBytesPerSec = :speedBytesPerSec WHERE id = :id AND status = 'DOWNLOADING'"
  )
  suspend fun updateProgress(
    id: String,
    bytesDownloaded: Long,
    totalBytes: Long,
    speedBytesPerSec: Long,
  )

  @Query("SELECT id FROM download_tasks WHERE status = :status")
  suspend fun getIdsByStatus(status: DownloadStatus): List<String>

  @Query("SELECT id FROM download_tasks WHERE status NOT IN ('COMPLETED', 'FAILED')")
  suspend fun getResumableTaskIds(): List<String>

  @Query("UPDATE download_tasks SET status = 'PAUSED' WHERE status IN ('QUEUED', 'DOWNLOADING', 'WAITING_NETWORK')")
  suspend fun pauseAllActive()

  @Query("UPDATE download_tasks SET status = 'QUEUED', errorKind = 'NONE', errorMessage = '' WHERE status IN ('PAUSED', 'WAITING_NETWORK')")
  suspend fun resumeAllPausedOrWaiting()

  @Query(
    "UPDATE download_tasks SET status = 'QUEUED', errorKind = 'NONE', errorMessage = '', retryCount = 0, speedBytesPerSec = 0, downloadUrlHd = CASE WHEN sourcePageUrl != '' THEN '' ELSE downloadUrlHd END, downloadUrlSd = CASE WHEN sourcePageUrl != '' THEN '' ELSE downloadUrlSd END, audioUrl = CASE WHEN sourcePageUrl != '' THEN '' ELSE audioUrl END WHERE status = 'FAILED'"
  )
  suspend fun retryAllFailed()

  @Query("UPDATE download_tasks SET status = 'QUEUED', errorKind = 'NONE', errorMessage = '' WHERE status = 'WAITING_NETWORK'")
  suspend fun requeueWaitingNetwork()

  @Query(
    "UPDATE download_tasks SET status = 'QUEUED', errorKind = 'NONE', errorMessage = '', retryCount = 0, downloadUrlHd = '', downloadUrlSd = '', audioUrl = '' WHERE status = 'VERIFYING'"
  )
  suspend fun requeueVerifying()

  @Query("DELETE FROM download_tasks WHERE status = 'COMPLETED'")
  suspend fun clearCompleted()

  @Query("DELETE FROM download_tasks WHERE status = 'FAILED'")
  suspend fun clearFailed()

  @Query("DELETE FROM download_tasks WHERE id = :id")
  suspend fun deleteById(id: String)
}

@Dao
interface DownloadedMediaDao {
  @Query("SELECT * FROM downloaded_media ORDER BY downloadedAt DESC")
  fun observeAll(): Flow<List<DownloadedMediaEntity>>

  @Query("SELECT externalId FROM downloaded_media WHERE platformId = :platformId")
  fun observeDownloadedExternalIds(platformId: String): Flow<List<String>>

  @Query("SELECT DISTINCT (platformId || ':' || externalId) FROM downloaded_media")
  fun observeAllDownloadedKeys(): Flow<List<String>>

  @Query("SELECT * FROM downloaded_media WHERE id = :id LIMIT 1")
  suspend fun getById(id: String): DownloadedMediaEntity?

  @Query("SELECT * FROM downloaded_media")
  suspend fun getAllSnapshot(): List<DownloadedMediaEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(media: DownloadedMediaEntity)

  @Query("UPDATE downloaded_media SET localUri = :newUri, relativePath = :newRelativePath, albumName = :newAlbum WHERE id = :id")
  suspend fun updateLocationAndAlbum(
    id: String,
    newUri: String,
    newRelativePath: String,
    newAlbum: String,
  )

  @Query("DELETE FROM downloaded_media WHERE id IN (:ids)")
  suspend fun deleteByIds(ids: List<String>)
}
