package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.extractor.ErrorKind
import com.example.extractor.MediaType
import com.example.extractor.VideoQualityPreset

class NexoTypeConverters {
  @TypeConverter fun fromMediaType(value: MediaType): String = value.name
  @TypeConverter fun toMediaType(value: String): MediaType = runCatching { MediaType.valueOf(value) }.getOrDefault(MediaType.VIDEO)

  @TypeConverter fun fromDownloadStatus(value: DownloadStatus): String = value.name
  @TypeConverter fun toDownloadStatus(value: String): DownloadStatus = runCatching { DownloadStatus.valueOf(value) }.getOrDefault(DownloadStatus.QUEUED)

  @TypeConverter fun fromErrorKind(value: ErrorKind): String = value.name
  @TypeConverter fun toErrorKind(value: String): ErrorKind = runCatching { ErrorKind.valueOf(value) }.getOrDefault(ErrorKind.NONE)

  @TypeConverter fun fromAudioMode(value: AudioMode): String = value.name
  @TypeConverter fun toAudioMode(value: String): AudioMode = runCatching { AudioMode.valueOf(value) }.getOrDefault(AudioMode.KEEP_ORIGINAL)

  @TypeConverter fun fromVideoQualityPreset(value: VideoQualityPreset): String = value.name
  @TypeConverter fun toVideoQualityPreset(value: String): VideoQualityPreset =
    runCatching { VideoQualityPreset.valueOf(value) }.getOrDefault(VideoQualityPreset.BEST_AVAILABLE)
}

@Database(
  entities = [
    SavedChannelEntity::class,
    DownloadTaskEntity::class,
    DownloadedMediaEntity::class,
  ],
  version = 2,
  exportSchema = false,
)
@TypeConverters(NexoTypeConverters::class)
abstract class NexoDatabase : RoomDatabase() {
  abstract fun savedChannelDao(): SavedChannelDao
  abstract fun downloadTaskDao(): DownloadTaskDao
  abstract fun downloadedMediaDao(): DownloadedMediaDao

  companion object {
    @Volatile private var instance: NexoDatabase? = null

    val MIGRATION_1_2 =
      object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            "ALTER TABLE saved_channels ADD COLUMN qualityPreset TEXT NOT NULL DEFAULT 'BEST_AVAILABLE'"
          )
          db.execSQL(
            "ALTER TABLE download_tasks ADD COLUMN selectedQualityLabel TEXT NOT NULL DEFAULT ''"
          )
          db.execSQL(
            "ALTER TABLE download_tasks ADD COLUMN targetShortSide INTEGER NOT NULL DEFAULT 0"
          )
          db.execSQL(
            "ALTER TABLE download_tasks ADD COLUMN targetFps INTEGER NOT NULL DEFAULT 0"
          )
          db.execSQL(
            "ALTER TABLE download_tasks ADD COLUMN targetCodec TEXT NOT NULL DEFAULT ''"
          )
          db.execSQL(
            "ALTER TABLE download_tasks ADD COLUMN fallbackUrlsJoined TEXT NOT NULL DEFAULT ''"
          )
        }
      }

    fun getInstance(context: Context): NexoDatabase =
      instance
        ?: synchronized(this) {
          instance
            ?: Room.databaseBuilder(
              context.applicationContext,
              NexoDatabase::class.java,
              "nexodl.db",
            )
              .addMigrations(MIGRATION_1_2)
              .build()
              .also { instance = it }
        }
  }
}
