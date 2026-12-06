package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.data.local.AppLanguage
import com.example.data.local.AppPreferences
import com.example.data.local.AppThemeMode
import com.example.data.local.AudioMode
import com.example.data.local.AutoSyncFrequency
import com.example.data.local.FolderOrganizationMode
import com.example.data.local.SavedChannelEntity
import com.example.extractor.VideoQualityPreset
import com.example.ui.theme.NexoSpacing
import com.example.ui.theme.NexoTheme
import com.example.update.AppUpdateInfo
import com.example.update.UpdateCheckStatus
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ChannelRulesSheet(
  channel: SavedChannelEntity,
  onDismiss: () -> Unit,
  onSave: (SavedChannelEntity) -> Unit,
) {
  val colors = NexoTheme.colors
  var autoNew by remember(channel.id) { mutableStateOf(channel.autoDownloadNew) }
  var minDurText by remember(channel.id) { mutableStateOf(channel.minDurationSec.toString()) }
  var minViewsText by remember(channel.id) { mutableStateOf(channel.minViews.toString()) }
  var preferHd by remember(channel.id) { mutableStateOf(channel.preferHd) }
  var qualityPreset by remember(channel.id) { mutableStateOf(channel.qualityPreset) }
  var audioMode by remember(channel.id) { mutableStateOf(channel.audioMode) }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    containerColor = colors.surface,
    contentColor = colors.textPrimary,
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = NexoSpacing.md)
          .padding(top = NexoSpacing.xs, bottom = NexoSpacing.xl)
          .testTag("channel_rules_sheet"),
      verticalArrangement = Arrangement.spacedBy(NexoSpacing.sm),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = colors.primary.copy(alpha = 0.14f),
          border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.3f)),
          modifier = Modifier.size(42.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.Tune,
            contentDescription = null,
            tint = colors.primaryGlow,
            modifier = Modifier.padding(9.dp),
          )
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            text = stringResource(R.string.rules_title),
            style = MaterialTheme.typography.headlineMedium,
            color = colors.textPrimary,
          )
          Text(
            text = "@${channel.channelHandle}",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.infoCyan,
          )
        }
      }
      HorizontalDivider(color = colors.borderSubtle)

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(stringResource(R.string.rules_auto_new), style = MaterialTheme.typography.bodyLarge, color = colors.textPrimary)
        Switch(checked = autoNew, onCheckedChange = { autoNew = it })
      }

      Text(stringResource(R.string.quality_preset_title), style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        VideoQualityPreset.entries.forEach { preset ->
          FilterChip(
            selected = qualityPreset == preset,
            onClick = {
              qualityPreset = preset
              preferHd = preset != VideoQualityPreset.SD_DATA_SAVER
            },
            label = { Text(preset.localizedLabel(), style = MaterialTheme.typography.labelSmall) },
            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = colors.primary),
            modifier = Modifier.testTag("rules_quality_${preset.code}"),
          )
        }
      }

      OutlinedTextField(
        value = minDurText,
        onValueChange = { minDurText = it.filter(Char::isDigit) },
        label = { Text(stringResource(R.string.rules_min_duration)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
      )

      OutlinedTextField(
        value = minViewsText,
        onValueChange = { minViewsText = it.filter(Char::isDigit) },
        label = { Text(stringResource(R.string.rules_min_views)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
      )

      Text(stringResource(R.string.rules_audio_mode), style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        listOf(
          AudioMode.KEEP_ORIGINAL to R.string.rules_audio_keep,
          AudioMode.VIDEO_PLUS_MP3 to R.string.rules_audio_plus_mp3,
          AudioMode.MP3_ONLY to R.string.rules_audio_only,
        ).forEach { (mode, labelRes) ->
          FilterChip(
            selected = audioMode == mode,
            onClick = { audioMode = mode },
            label = { Text(stringResource(labelRes), style = MaterialTheme.typography.labelSmall) },
            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = colors.primary),
          )
        }
      }

      Spacer(Modifier.height(NexoSpacing.xs))
      Button(
        onClick = {
          onSave(
            channel.copy(
              autoDownloadNew = autoNew,
              minDurationSec = minDurText.toIntOrNull() ?: 0,
              minViews = minViewsText.toLongOrNull() ?: 0L,
              preferHd = preferHd,
              qualityPreset = qualityPreset,
              audioMode = audioMode,
            )
          )
          onDismiss()
        },
        modifier = Modifier.fillMaxWidth().testTag("save_channel_rules_btn"),
      ) {
        Text(stringResource(R.string.action_save))
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AdvancedSettingsSheet(
  prefs: AppPreferences,
  onDismiss: () -> Unit,
  onConcurrentChange: (Int) -> Unit,
  onDelayChange: (Long) -> Unit,
  onPreferHdChange: (Boolean) -> Unit,
  onQualityPresetChange: (VideoQualityPreset) -> Unit = {},
  onSaveMp3Change: (Boolean) -> Unit,
  onFolderOrgChange: (FolderOrganizationMode) -> Unit,
  onLanguageChange: (AppLanguage) -> Unit,
  onAutoSyncFrequencyChange: (AutoSyncFrequency) -> Unit = {},
  onAutoSyncWifiOnlyChange: (Boolean) -> Unit = {},
  onThemeModeChange: (AppThemeMode) -> Unit = {},
  onSkipDuplicatesChange: (Boolean) -> Unit = {},
  onAutoCheckUpdatesChange: (Boolean) -> Unit = {},
  onCheckUpdatesNow: () -> Unit = {},
  isCheckingUpdate: Boolean = false,
  availableUpdate: AppUpdateInfo? = null,
  updateCheckStatus: UpdateCheckStatus = UpdateCheckStatus.Idle,
  onOpenUpdateDialog: () -> Unit = {},
  onPickDownloadFolder: () -> Unit = {},
  onResetDownloadFolder: () -> Unit = {},
) {
  val colors = NexoTheme.colors
  var concurrent by remember(prefs.concurrentDownloads) { mutableIntStateOf(prefs.concurrentDownloads) }
  var delayMs by remember(prefs.scanDelayMs) { mutableLongStateOf(prefs.scanDelayMs) }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    containerColor = colors.surface,
    contentColor = colors.textPrimary,
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = NexoSpacing.md)
          .padding(top = NexoSpacing.xs, bottom = NexoSpacing.xl)
          .testTag("advanced_settings_sheet"),
      verticalArrangement = Arrangement.spacedBy(NexoSpacing.md),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = colors.primary.copy(alpha = 0.14f),
          border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.3f)),
          modifier = Modifier.size(42.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.Settings,
            contentDescription = null,
            tint = colors.primaryGlow,
            modifier = Modifier.padding(9.dp),
          )
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            text = stringResource(R.string.settings_title),
            style = MaterialTheme.typography.headlineMedium,
            color = colors.textPrimary,
          )
          Text(
            text = stringResource(R.string.settings_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary,
          )
        }
      }

      // Section 1: Downloads & Queue
      SettingsSectionCard(
        title = stringResource(R.string.settings_section_downloads),
        icon = Icons.Rounded.Download,
      ) {
        Text(stringResource(R.string.settings_concurrent), style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          listOf(1, 2, 3).forEach { count ->
            FilterChip(
              selected = concurrent == count,
              onClick = {
                concurrent = count
                onConcurrentChange(count)
              },
              label = { Text("$count") },
              colors = FilterChipDefaults.filterChipColors(selectedContainerColor = colors.primary),
            )
          }
        }

        Text(stringResource(R.string.settings_delay), style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          listOf(500L to "0.5s", 1000L to "1.0s", 1500L to "1.5s", 2000L to "2.0s").forEach { (ms, label) ->
            FilterChip(
              selected = delayMs == ms,
              onClick = {
                delayMs = ms
                onDelayChange(ms)
              },
              label = { Text(label) },
              colors = FilterChipDefaults.filterChipColors(selectedContainerColor = colors.primary),
            )
          }
        }

        Text(stringResource(R.string.quality_preset_title), style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          VideoQualityPreset.entries.forEach { preset ->
            FilterChip(
              selected = prefs.qualityPreset == preset,
              onClick = { onQualityPresetChange(preset) },
              label = { Text(preset.localizedLabel(), style = MaterialTheme.typography.labelSmall) },
              colors = FilterChipDefaults.filterChipColors(selectedContainerColor = colors.primary),
              modifier = Modifier.testTag("settings_quality_${preset.code}"),
            )
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(stringResource(R.string.rules_audio_plus_mp3), style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary, modifier = Modifier.weight(1f))
          Switch(checked = prefs.saveAudioMp3, onCheckedChange = onSaveMp3Change)
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(stringResource(R.string.settings_skip_duplicates), style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary, modifier = Modifier.weight(1f))
          Switch(
            checked = prefs.skipDuplicates,
            onCheckedChange = onSkipDuplicatesChange,
            modifier = Modifier.testTag("skip_duplicates_switch"),
          )
        }
      }

      // Section 2: Storage & Custom Folder
      SettingsSectionCard(
        title = stringResource(R.string.settings_section_storage),
        icon = Icons.Rounded.FolderOpen,
      ) {
        Text(stringResource(R.string.settings_download_location), style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = colors.surface,
          border = BorderStroke(1.dp, colors.borderSubtle),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = prefs.customDownloadFolderLabel.ifBlank { stringResource(R.string.settings_folder_default) },
            style = MaterialTheme.typography.bodyMedium,
            color = if (prefs.customDownloadTreeUri.isNotBlank()) colors.infoCyan else colors.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
          )
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Button(
            onClick = onPickDownloadFolder,
            shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            colors =
              ButtonDefaults.buttonColors(
                containerColor = colors.primary.copy(alpha = 0.16f),
                contentColor = colors.primaryGlow,
              ),
            border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.35f)),
            modifier = Modifier.weight(1f).testTag("settings_pick_folder_btn"),
          ) {
            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.settings_choose_folder), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
          if (prefs.customDownloadTreeUri.isNotBlank()) {
            OutlinedButton(
              onClick = onResetDownloadFolder,
              shape = RoundedCornerShape(12.dp),
              contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
              border = BorderStroke(1.dp, colors.borderSubtle),
              modifier = Modifier.testTag("settings_reset_folder_btn"),
            ) {
              Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp), tint = colors.textSecondary)
              Spacer(Modifier.width(4.dp))
              Text(stringResource(R.string.settings_reset_folder), style = MaterialTheme.typography.labelMedium, color = colors.textSecondary, maxLines = 1)
            }
          }
        }

        Spacer(Modifier.height(2.dp))
        Text(stringResource(R.string.settings_folder_org), style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          listOf(
            FolderOrganizationMode.BY_CHANNEL to R.string.settings_org_channel,
            FolderOrganizationMode.BY_YEAR_MONTH to R.string.settings_org_month,
            FolderOrganizationMode.BY_MEDIA_TYPE to R.string.settings_org_type,
          ).forEach { (mode, labelRes) ->
            FilterChip(
              selected = prefs.folderOrganization == mode,
              onClick = { onFolderOrgChange(mode) },
              label = { Text(stringResource(labelRes), style = MaterialTheme.typography.labelSmall) },
              colors = FilterChipDefaults.filterChipColors(selectedContainerColor = colors.primary),
            )
          }
        }
      }

      // Section 3: Auto-Sync
      SettingsSectionCard(
        title = stringResource(R.string.settings_section_sync),
        icon = Icons.Rounded.Sync,
      ) {
        Text(stringResource(R.string.settings_auto_sync), style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          listOf(
            AutoSyncFrequency.OFF to R.string.settings_sync_off,
            AutoSyncFrequency.EVERY_6_HOURS to R.string.settings_sync_6h,
            AutoSyncFrequency.EVERY_12_HOURS to R.string.settings_sync_12h,
            AutoSyncFrequency.DAILY to R.string.settings_sync_24h,
          ).forEach { (freq, labelRes) ->
            FilterChip(
              selected = prefs.autoSyncFrequency == freq,
              onClick = { onAutoSyncFrequencyChange(freq) },
              label = { Text(stringResource(labelRes), style = MaterialTheme.typography.labelSmall) },
              colors =
                FilterChipDefaults.filterChipColors(
                  selectedContainerColor = colors.primary,
                  selectedLabelColor = colors.onPrimary,
                  containerColor = colors.surface,
                  labelColor = colors.textSecondary,
                ),
              modifier = Modifier.testTag("autosync_chip_${freq.hours}"),
            )
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(stringResource(R.string.settings_sync_wifi_only), style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary, modifier = Modifier.weight(1f))
          Switch(
            checked = prefs.autoSyncWifiOnly,
            onCheckedChange = onAutoSyncWifiOnlyChange,
            modifier = Modifier.testTag("autosync_wifi_switch"),
          )
        }
      }

      // Section 4: Appearance & Language
      SettingsSectionCard(
        title = stringResource(R.string.settings_section_appearance),
        icon = Icons.Rounded.Palette,
      ) {
        Text(stringResource(R.string.settings_theme_mode), style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          listOf(
            AppThemeMode.SYSTEM to R.string.theme_system,
            AppThemeMode.LIGHT to R.string.theme_light,
            AppThemeMode.DARK to R.string.theme_dark,
          ).forEach { (mode, labelRes) ->
            FilterChip(
              selected = prefs.themeMode == mode,
              onClick = { onThemeModeChange(mode) },
              label = { Text(stringResource(labelRes), style = MaterialTheme.typography.labelSmall) },
              colors =
                FilterChipDefaults.filterChipColors(
                  selectedContainerColor = colors.primary,
                  selectedLabelColor = colors.onPrimary,
                  containerColor = colors.surface,
                  labelColor = colors.textPrimary,
                ),
              modifier = Modifier.testTag("theme_chip_${mode.code}"),
            )
          }
        }

        Text(stringResource(R.string.settings_language), style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          listOf(
            AppLanguage.SYSTEM to R.string.settings_lang_system,
            AppLanguage.ENGLISH to R.string.settings_lang_en,
            AppLanguage.VIETNAMESE to R.string.settings_lang_vi,
            AppLanguage.INDONESIAN to R.string.settings_lang_id,
          ).forEach { (lang, labelRes) ->
            FilterChip(
              selected = prefs.language == lang,
              onClick = { onLanguageChange(lang) },
              label = { Text(stringResource(labelRes), style = MaterialTheme.typography.labelSmall) },
              colors =
                FilterChipDefaults.filterChipColors(
                  selectedContainerColor = colors.primary,
                  selectedLabelColor = colors.onPrimary,
                  containerColor = colors.surface,
                  labelColor = colors.textPrimary,
                ),
              modifier = Modifier.testTag("lang_chip_${lang.code}"),
            )
          }
        }
      }

      // Section 5: App Updates
      SettingsSectionCard(
        title = stringResource(R.string.settings_update_section),
        icon = Icons.Rounded.SystemUpdate,
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.settings_current_version_label, BuildConfig.VERSION_NAME),
            style = MaterialTheme.typography.labelMedium,
            color = colors.textSecondary,
          )
          if (prefs.lastUpdateCheckAt > 0L) {
            val checkedTime = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(prefs.lastUpdateCheckAt))
            Text(
              text = stringResource(R.string.settings_last_checked_label, checkedTime),
              style = MaterialTheme.typography.labelSmall,
              color = colors.textMuted,
            )
          }
        }

        if (availableUpdate != null) {
          Surface(
            onClick = {
              onDismiss()
              onOpenUpdateDialog()
            },
            shape = RoundedCornerShape(14.dp),
            color = colors.primary.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth().testTag("settings_update_banner"),
          ) {
            Row(
              modifier = Modifier.padding(12.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Icon(Icons.Rounded.NewReleases, contentDescription = null, tint = colors.primaryGlow)
              Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                  text = stringResource(R.string.update_banner_title, availableUpdate.latestVersion),
                  style = MaterialTheme.typography.labelLarge,
                  color = colors.primaryGlow,
                )
                Text(
                  text = stringResource(R.string.update_banner_desc),
                  style = MaterialTheme.typography.labelSmall,
                  color = colors.textSecondary,
                )
              }
            }
          }
        } else if (updateCheckStatus is UpdateCheckStatus.UpToDate) {
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = colors.successEmerald.copy(alpha = 0.12f),
            border = BorderStroke(1.dp, colors.successEmerald.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth().testTag("settings_update_uptodate_banner"),
          ) {
            Text(
              text = stringResource(R.string.update_status_up_to_date, "v${updateCheckStatus.latestVersion}"),
              style = MaterialTheme.typography.labelMedium,
              color = colors.successEmerald,
              modifier = Modifier.padding(12.dp),
            )
          }
        } else if (updateCheckStatus is UpdateCheckStatus.Error) {
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = colors.errorCoral.copy(alpha = 0.12f),
            border = BorderStroke(1.dp, colors.errorCoral.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth().testTag("settings_update_error_banner"),
          ) {
            Text(
              text = stringResource(R.string.update_status_error, updateCheckStatus.message),
              style = MaterialTheme.typography.labelSmall,
              color = colors.errorCoral,
              modifier = Modifier.padding(12.dp),
            )
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(stringResource(R.string.settings_auto_check_updates), style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary, modifier = Modifier.weight(1f))
          Switch(
            checked = prefs.autoCheckUpdates,
            onCheckedChange = onAutoCheckUpdatesChange,
            modifier = Modifier.testTag("auto_check_updates_switch"),
          )
        }

        Button(
          onClick = onCheckUpdatesNow,
          enabled = !isCheckingUpdate,
          shape = RoundedCornerShape(12.dp),
          colors =
            ButtonDefaults.buttonColors(
              containerColor = colors.primary.copy(alpha = 0.16f),
              contentColor = colors.primaryGlow,
            ),
          border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.35f)),
          modifier = Modifier.fillMaxWidth().testTag("check_updates_btn"),
        ) {
          if (isCheckingUpdate) {
            CircularProgressIndicator(
              modifier = Modifier.size(16.dp),
              strokeWidth = 2.dp,
              color = colors.primaryGlow,
            )
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.settings_checking_updates))
          } else {
            Icon(Icons.Rounded.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.settings_check_updates_now))
          }
        }
      }
    }
  }
}

@Composable
private fun SettingsSectionCard(
  title: String,
  icon: ImageVector,
  content: @Composable () -> Unit,
) {
  val colors = NexoTheme.colors
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = colors.background,
    border = BorderStroke(1.dp, colors.borderSubtle),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(NexoSpacing.md),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(icon, contentDescription = null, tint = colors.primaryGlow, modifier = Modifier.size(18.dp))
        Text(text = title, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
      }
      HorizontalDivider(color = colors.borderSubtle)
      content()
    }
  }
}
