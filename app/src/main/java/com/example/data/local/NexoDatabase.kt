package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import com.example.extractor.ErrorKind
import com.example.extractor.MediaType

class NexoTypeConverters {
  @TypeConverter fun fromMediaType(value: MediaType): String = value.name
  @TypeConverter fun toMediaType(value: String): MediaType = runCatching { MediaType.valueOf(value) }.getOrDefault(MediaType.VIDEO)

  @TypeConverter fun fromDownloadStatus(value: DownloadStatus): String = value.name
  @TypeConverter fun toDownloadStatus(value: String): DownloadStatus = runCatching { DownloadStatus.valueOf(value) }.getOrDefault(DownloadStatus.QUEUED)

  @TypeConverter fun fromErrorKind(value: ErrorKind): String = value.name
  @TypeConverter fun toErrorKind(value: String): ErrorKind = runCatching { ErrorKind.valueOf(value) }.getOrDefault(ErrorKind.NONE)

  @TypeConverter fun fromAudioMode(value: AudioMode): String = value.name
  @TypeConverter fun toAudioMode(value: String): AudioMode = runCatching { AudioMode.valueOf(value) }.getOrDefault(AudioMode.KEEP_ORIGINAL)
}

@Database(
  entities = [
    SavedChannelEntity::class,
    DownloadTaskEntity::class,
    DownloadedMediaEntity::class,
  ],
  version = 1,
  exportSchema = false,
)
@TypeConverters(NexoTypeConverters::class)
abstract class NexoDatabase : RoomDatabase() {
  abstract fun savedChannelDao(): SavedChannelDao
  abstract fun downloadTaskDao(): DownloadTaskDao
  abstract fun downloadedMediaDao(): DownloadedMediaDao

  companion object {
    @Volatile private var instance: NexoDatabase? = null

    fun getInstance(context: Context): NexoDatabase =
      instance
        ?: synchronized(this) {
          instance
            ?: Room.databaseBuilder(
              context.applicationContext,
              NexoDatabase::class.java,
              "nexodl.db",
            ).build().also { instance = it }
        }
  }
}
