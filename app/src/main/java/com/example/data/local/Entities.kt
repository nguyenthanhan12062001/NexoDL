package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.extractor.ErrorKind
import com.example.extractor.MediaType
import com.example.extractor.VideoQualityPreset

enum class DownloadStatus {
  QUEUED,
  DOWNLOADING,
  PAUSED,
  WAITING_NETWORK,
  VERIFYING,
  COMPLETED,
  FAILED,
}

enum class AudioMode {
  KEEP_ORIGINAL,
  VIDEO_PLUS_MP3,
  MP3_ONLY,
}

enum class ViewLayoutMode {
  GRID_2,
  GRID_3,
  LIST,
}

enum class FolderOrganizationMode {
  BY_CHANNEL,
  BY_YEAR_MONTH,
  BY_MEDIA_TYPE,
}

@Entity(
  tableName = "saved_channels",
  indices = [Index(value = ["platformId", "channelHandle"], unique = true)],
)
data class SavedChannelEntity(
  @PrimaryKey val id: String, // "${platformId}:${channelHandle}"
  val platformId: String,
  val channelHandle: String,
  val displayName: String,
  val avatarUrl: String,
  val followerCount: Long,
  val totalVideoCount: Int,
  val lastScannedAt: Long,
  val verified: Boolean = false,
  // Per-channel Download Rules
  val autoDownloadNew: Boolean = false,
  val minDurationSec: Int = 0,
  val minViews: Long = 0L,
  val preferHd: Boolean = true,
  val audioMode: AudioMode = AudioMode.KEEP_ORIGINAL,
  val qualityPreset: VideoQualityPreset = VideoQualityPreset.BEST_AVAILABLE,
)

@Entity(
  tableName = "download_tasks",
  indices = [Index(value = ["status", "priorityOrder"])],
)
data class DownloadTaskEntity(
  @PrimaryKey val id: String, // "${platformId}:${externalId}"
  val platformId: String,
  val externalId: String,
  val channelHandle: String,
  val title: String,
  val thumbnailUrl: String,
  val sourcePageUrl: String,
  val downloadUrlHd: String,
  val downloadUrlSd: String,
  val audioUrl: String,
  val slideImageUrlsJoined: String, // newline-separated
  val mediaType: MediaType,
  val durationSec: Int,
  val viewCount: Long,
  val status: DownloadStatus,
  val errorKind: ErrorKind = ErrorKind.NONE,
  val errorMessage: String = "",
  val retryCount: Int = 0,
  val nextRetryAt: Long = 0L,
  val bytesDownloaded: Long = 0L,
  val totalBytes: Long = 0L,
  val speedBytesPerSec: Long = 0L,
  val priorityOrder: Long = System.currentTimeMillis(),
  val createdAt: Long = System.currentTimeMillis(),
  val preferHd: Boolean = true,
  val audioMode: AudioMode = AudioMode.KEEP_ORIGINAL,
  val selectedQualityLabel: String = "",
  val targetShortSide: Int = 0,
  val targetFps: Int = 0,
  val targetCodec: String = "",
  val fallbackUrlsJoined: String = "",
)

@Entity(
  tableName = "downloaded_media",
  indices = [
    Index(value = ["platformId", "externalId"]),
    Index(value = ["channelHandle"]),
    Index(value = ["albumName"]),
  ],
)
data class DownloadedMediaEntity(
  @PrimaryKey val id: String, // "${platformId}:${externalId}:${mediaType.name}"
  val platformId: String,
  val externalId: String,
  val channelHandle: String,
  val title: String,
  val localUri: String,
  val relativePath: String,
  val albumName: String,
  val mediaType: MediaType,
  val fileSizeBytes: Long,
  val durationSec: Int,
  val viewCount: Long,
  val yearMonth: String,
  val downloadedAt: Long = System.currentTimeMillis(),
)
