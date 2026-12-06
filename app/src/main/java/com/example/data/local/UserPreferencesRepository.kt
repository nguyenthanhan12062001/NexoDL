package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.extractor.VideoQualityPreset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

val Context.nexoDataStore: DataStore<Preferences> by preferencesDataStore(name = "nexodl_prefs")

enum class AppLanguage(val code: String) {
  SYSTEM("system"),
  ENGLISH("en"),
  VIETNAMESE("vi"),
  INDONESIAN("id");

  companion object {
    fun fromCode(code: String?): AppLanguage =
      entries.firstOrNull { it.code == code } ?: SYSTEM
  }
}

enum class AppThemeMode(val code: String) {
  SYSTEM("system"),
  LIGHT("light"),
  DARK("dark");

  companion object {
    fun fromCode(code: String?): AppThemeMode =
      entries.firstOrNull { it.code == code } ?: SYSTEM
  }
}

enum class AutoSyncFrequency(val hours: Int) {
  OFF(0),
  EVERY_6_HOURS(6),
  EVERY_12_HOURS(12),
  DAILY(24);

  companion object {
    fun fromHours(hours: Int): AutoSyncFrequency =
      entries.firstOrNull { it.hours == hours } ?: OFF
  }
}

data class AppPreferences(
  val viewLayoutMode: ViewLayoutMode = ViewLayoutMode.GRID_2,
  val concurrentDownloads: Int = 2,
  val scanDelayMs: Long = 1000L,
  val preferHd: Boolean = true,
  val saveAudioMp3: Boolean = false,
  val folderOrganization: FolderOrganizationMode = FolderOrganizationMode.BY_CHANNEL,
  val language: AppLanguage = AppLanguage.SYSTEM,
  val hasCompletedOnboarding: Boolean = false,
  val hasCompletedDiscovery: Boolean = false,
  val autoSyncFrequency: AutoSyncFrequency = AutoSyncFrequency.OFF,
  val autoSyncWifiOnly: Boolean = true,
  val lastBackgroundSyncAt: Long = 0L,
  val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
  val skipDuplicates: Boolean = true,
  val autoCheckUpdates: Boolean = true,
  val lastUpdateCheckAt: Long = 0L,
  val skippedUpdateVersion: String = "",
  val lastNotifiedUpdateVersion: String = "",
  val customDownloadTreeUri: String = "",
  val customDownloadFolderLabel: String = "",
  val qualityPreset: VideoQualityPreset = VideoQualityPreset.BEST_AVAILABLE,
)

class UserPreferencesRepository(private val context: Context) {
  private object Keys {
    val VIEW_MODE = stringPreferencesKey("view_mode")
    val CONCURRENT_DOWNLOADS = intPreferencesKey("concurrent_downloads")
    val SCAN_DELAY_MS = longPreferencesKey("scan_delay_ms")
    val PREFER_HD = booleanPreferencesKey("prefer_hd")
    val SAVE_AUDIO_MP3 = booleanPreferencesKey("save_audio_mp3")
    val FOLDER_ORG = stringPreferencesKey("folder_org")
    val LANGUAGE = stringPreferencesKey("language")
    val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
    val DISCOVERY_DONE = booleanPreferencesKey("discovery_done")
    val AUTO_SYNC_HOURS = intPreferencesKey("auto_sync_hours")
    val AUTO_SYNC_WIFI_ONLY = booleanPreferencesKey("auto_sync_wifi_only")
    val LAST_BG_SYNC_AT = longPreferencesKey("last_bg_sync_at")
    val THEME_MODE = stringPreferencesKey("theme_mode")
    val SKIP_DUPLICATES = booleanPreferencesKey("skip_duplicates")
    val AUTO_CHECK_UPDATES = booleanPreferencesKey("auto_check_updates")
    val LAST_UPDATE_CHECK_AT = longPreferencesKey("last_update_check_at")
    val SKIPPED_UPDATE_VERSION = stringPreferencesKey("skipped_update_version")
    val LAST_NOTIFIED_UPDATE_VERSION = stringPreferencesKey("last_notified_update_version")
    val CUSTOM_DOWNLOAD_TREE_URI = stringPreferencesKey("custom_download_tree_uri")
    val CUSTOM_DOWNLOAD_FOLDER_LABEL = stringPreferencesKey("custom_download_folder_label")
    val QUALITY_PRESET = stringPreferencesKey("quality_preset")
  }

  val preferences: Flow<AppPreferences> =
    context.nexoDataStore.data.map { prefs ->
      val preferHd = prefs[Keys.PREFER_HD] ?: true
      val preset =
        prefs[Keys.QUALITY_PRESET]?.let { raw ->
          runCatching { VideoQualityPreset.valueOf(raw) }.getOrNull()
        } ?: if (preferHd) VideoQualityPreset.BEST_AVAILABLE else VideoQualityPreset.SD_DATA_SAVER
      AppPreferences(
        viewLayoutMode =
          runCatching { ViewLayoutMode.valueOf(prefs[Keys.VIEW_MODE] ?: ViewLayoutMode.GRID_2.name) }
            .getOrDefault(ViewLayoutMode.GRID_2),
        concurrentDownloads = (prefs[Keys.CONCURRENT_DOWNLOADS] ?: 2).coerceIn(1, 3),
        scanDelayMs = (prefs[Keys.SCAN_DELAY_MS] ?: 1000L).coerceIn(500L, 3000L),
        preferHd = preferHd,
        saveAudioMp3 = prefs[Keys.SAVE_AUDIO_MP3] ?: false,
        folderOrganization =
          runCatching {
            FolderOrganizationMode.valueOf(
              prefs[Keys.FOLDER_ORG] ?: FolderOrganizationMode.BY_CHANNEL.name
            )
          }.getOrDefault(FolderOrganizationMode.BY_CHANNEL),
        language = AppLanguage.fromCode(prefs[Keys.LANGUAGE]),
        hasCompletedOnboarding = prefs[Keys.ONBOARDING_DONE] ?: false,
        hasCompletedDiscovery = prefs[Keys.DISCOVERY_DONE] ?: false,
        autoSyncFrequency = AutoSyncFrequency.fromHours(prefs[Keys.AUTO_SYNC_HOURS] ?: 0),
        autoSyncWifiOnly = prefs[Keys.AUTO_SYNC_WIFI_ONLY] ?: true,
        lastBackgroundSyncAt = prefs[Keys.LAST_BG_SYNC_AT] ?: 0L,
        themeMode = AppThemeMode.fromCode(prefs[Keys.THEME_MODE]),
        skipDuplicates = prefs[Keys.SKIP_DUPLICATES] ?: true,
        autoCheckUpdates = prefs[Keys.AUTO_CHECK_UPDATES] ?: true,
        lastUpdateCheckAt = prefs[Keys.LAST_UPDATE_CHECK_AT] ?: 0L,
        skippedUpdateVersion = prefs[Keys.SKIPPED_UPDATE_VERSION] ?: "",
        lastNotifiedUpdateVersion = prefs[Keys.LAST_NOTIFIED_UPDATE_VERSION] ?: "",
        customDownloadTreeUri = prefs[Keys.CUSTOM_DOWNLOAD_TREE_URI] ?: "",
        customDownloadFolderLabel = prefs[Keys.CUSTOM_DOWNLOAD_FOLDER_LABEL] ?: "",
        qualityPreset = preset,
      )
    }

  suspend fun setCustomDownloadFolder(treeUri: String, folderLabel: String) {
    context.nexoDataStore.edit {
      it[Keys.CUSTOM_DOWNLOAD_TREE_URI] = treeUri
      it[Keys.CUSTOM_DOWNLOAD_FOLDER_LABEL] = folderLabel
    }
  }

  suspend fun clearCustomDownloadFolder() {
    context.nexoDataStore.edit {
      it[Keys.CUSTOM_DOWNLOAD_TREE_URI] = ""
      it[Keys.CUSTOM_DOWNLOAD_FOLDER_LABEL] = ""
    }
  }

  suspend fun setThemeMode(mode: AppThemeMode) {
    context.nexoDataStore.edit { it[Keys.THEME_MODE] = mode.code }
  }

  suspend fun setSkipDuplicates(skip: Boolean) {
    context.nexoDataStore.edit { it[Keys.SKIP_DUPLICATES] = skip }
  }

  suspend fun setAutoCheckUpdates(enabled: Boolean) {
    context.nexoDataStore.edit { it[Keys.AUTO_CHECK_UPDATES] = enabled }
  }

  suspend fun setLastUpdateCheckAt(timestamp: Long) {
    context.nexoDataStore.edit { it[Keys.LAST_UPDATE_CHECK_AT] = timestamp }
  }

  suspend fun setSkippedUpdateVersion(version: String) {
    context.nexoDataStore.edit { it[Keys.SKIPPED_UPDATE_VERSION] = version }
  }

  suspend fun setLastNotifiedUpdateVersion(version: String) {
    context.nexoDataStore.edit { it[Keys.LAST_NOTIFIED_UPDATE_VERSION] = version }
  }

  suspend fun setViewLayoutMode(mode: ViewLayoutMode) {
    context.nexoDataStore.edit { it[Keys.VIEW_MODE] = mode.name }
  }

  suspend fun setConcurrentDownloads(count: Int) {
    context.nexoDataStore.edit { it[Keys.CONCURRENT_DOWNLOADS] = count.coerceIn(1, 3) }
  }

  suspend fun setScanDelayMs(delayMs: Long) {
    context.nexoDataStore.edit { it[Keys.SCAN_DELAY_MS] = delayMs.coerceIn(500L, 3000L) }
  }

  suspend fun setPreferHd(enabled: Boolean) {
    context.nexoDataStore.edit {
      it[Keys.PREFER_HD] = enabled
      it[Keys.QUALITY_PRESET] =
        if (enabled) VideoQualityPreset.BEST_AVAILABLE.name else VideoQualityPreset.SD_DATA_SAVER.name
    }
  }

  suspend fun setQualityPreset(preset: VideoQualityPreset) {
    context.nexoDataStore.edit {
      it[Keys.QUALITY_PRESET] = preset.name
      it[Keys.PREFER_HD] = preset != VideoQualityPreset.SD_DATA_SAVER
    }
  }

  suspend fun setSaveAudioMp3(enabled: Boolean) {
    context.nexoDataStore.edit { it[Keys.SAVE_AUDIO_MP3] = enabled }
  }

  suspend fun setFolderOrganization(mode: FolderOrganizationMode) {
    context.nexoDataStore.edit { it[Keys.FOLDER_ORG] = mode.name }
  }

  suspend fun setLanguage(language: AppLanguage) {
    context.nexoDataStore.edit { it[Keys.LANGUAGE] = language.code }
  }

  suspend fun markOnboardingCompleted(done: Boolean) {
    context.nexoDataStore.edit { it[Keys.ONBOARDING_DONE] = done }
  }

  suspend fun markDiscoveryCompleted(done: Boolean) {
    context.nexoDataStore.edit { it[Keys.DISCOVERY_DONE] = done }
  }

  suspend fun setAutoSyncFrequency(frequency: AutoSyncFrequency) {
    context.nexoDataStore.edit { it[Keys.AUTO_SYNC_HOURS] = frequency.hours }
  }

  suspend fun setAutoSyncWifiOnly(wifiOnly: Boolean) {
    context.nexoDataStore.edit { it[Keys.AUTO_SYNC_WIFI_ONLY] = wifiOnly }
  }

  suspend fun setLastBackgroundSyncAt(timestampMs: Long) {
    context.nexoDataStore.edit { it[Keys.LAST_BG_SYNC_AT] = timestampMs }
  }

  suspend fun resetTutorial() {
    context.nexoDataStore.edit {
      it[Keys.ONBOARDING_DONE] = false
      it[Keys.DISCOVERY_DONE] = false
    }
  }
}
