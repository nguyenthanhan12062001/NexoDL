package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.data.local.AppLanguage
import com.example.data.local.AppPreferences
import com.example.data.local.AppThemeMode
import com.example.data.local.AutoSyncFrequency
import com.example.data.local.FolderOrganizationMode
import com.example.data.local.SavedChannelEntity
import com.example.extractor.PlatformType
import com.example.extractor.VideoQualityPreset
import com.example.ui.components.NexoScreenHeader
import com.example.ui.components.QualityPresetCardsGrid
import com.example.ui.components.StatusPillBadge
import com.example.ui.theme.NexoSpacing
import com.example.ui.theme.NexoTheme
import com.example.update.AppUpdateInfo
import com.example.update.UpdateCheckStatus
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
  prefs: AppPreferences,
  channels: List<SavedChannelEntity>,
  onOpenSavedChannels: () -> Unit,
  onSyncAllChannelsNow: () -> Unit,
  onConcurrentChange: (Int) -> Unit,
  onDelayChange: (Long) -> Unit,
  onQualityPresetChange: (VideoQualityPreset) -> Unit,
  onSaveMp3Change: (Boolean) -> Unit,
  onSkipDuplicatesChange: (Boolean) -> Unit,
  onPickDownloadFolder: () -> Unit,
  onResetDownloadFolder: () -> Unit,
  onFolderOrgChange: (FolderOrganizationMode) -> Unit,
  onAutoSyncFrequencyChange: (AutoSyncFrequency) -> Unit,
  onAutoSyncWifiOnlyChange: (Boolean) -> Unit,
  onThemeModeChange: (AppThemeMode) -> Unit,
  onLanguageChange: (AppLanguage) -> Unit,
  onAutoCheckUpdatesChange: (Boolean) -> Unit,
  onCheckUpdatesNow: () -> Unit,
  isCheckingUpdate: Boolean,
  availableUpdate: AppUpdateInfo?,
  updateCheckStatus: UpdateCheckStatus,
  onOpenUpdateDialog: () -> Unit,
  onOpenReleasesPage: () -> Unit,
  onReplayOnboarding: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = NexoTheme.colors
  var concurrent by remember(prefs.concurrentDownloads) { mutableIntStateOf(prefs.concurrentDownloads) }
  var delayMs by remember(prefs.scanDelayMs) { mutableLongStateOf(prefs.scanDelayMs) }
  var showAboutSheet by rememberSaveable { mutableStateOf(false) }

  Column(modifier = modifier.fillMaxSize().padding(horizontal = NexoSpacing.md)) {
    NexoScreenHeader(
      title = stringResource(R.string.nav_settings),
      subtitle = "",
      icon = Icons.Rounded.Settings,
      eyebrow = "03 / ${stringResource(R.string.nav_settings).uppercase()}",
      trailingContent = {
        BadgedBox(
          badge = {
            if (availableUpdate != null) {
              Badge(containerColor = colors.primary)
            }
          }
        ) {
          Surface(
            onClick = { showAboutSheet = true },
            shape = RoundedCornerShape(8.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, if (availableUpdate != null) colors.primary else colors.borderSubtle),
            modifier = Modifier.minimumInteractiveComponentSize().size(42.dp).testTag("settings_about_btn"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Info,
              contentDescription = stringResource(R.string.about_open_btn),
              tint = if (availableUpdate != null) colors.primary else colors.textPrimary,
              modifier = Modifier.padding(10.dp),
            )
          }
        }
      },
    )

    LazyColumn(
      modifier = Modifier.weight(1f).testTag("settings_lazy_list"),
      contentPadding = PaddingValues(bottom = 112.dp),
      verticalArrangement = Arrangement.spacedBy(NexoSpacing.sm),
    ) {
      if (availableUpdate != null) {
        item(key = "settings_update_banner") {
          Surface(
            onClick = onOpenUpdateDialog,
            shape = RoundedCornerShape(10.dp),
            color = colors.surfaceElevated,
            border = BorderStroke(1.dp, colors.primary),
            modifier = Modifier.fillMaxWidth().testTag("settings_update_banner"),
          ) {
            Row(
              modifier = Modifier.padding(12.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Icon(Icons.Rounded.NewReleases, contentDescription = null, tint = colors.primary)
              Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                  text = stringResource(R.string.update_banner_title, availableUpdate.latestVersion),
                  style = MaterialTheme.typography.labelLarge,
                  color = colors.primary,
                )
                Text(
                  text = stringResource(R.string.update_banner_desc),
                  style = MaterialTheme.typography.labelSmall,
                  color = colors.textSecondary,
                )
              }
              Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = colors.textMuted)
            }
          }
        }
      }

      // Featured Card: Saved Channels inside Settings tab
      item(key = "saved_channels_feature") {
        val autoCount = channels.count { it.autoDownloadNew }
        Surface(
          onClick = onOpenSavedChannels,
          shape = RoundedCornerShape(10.dp),
          color = colors.surface,
          border = BorderStroke(1.dp, colors.borderSubtle),
          modifier = Modifier.fillMaxWidth().testTag("settings_saved_channels_card"),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(NexoSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Surface(
              shape = RoundedCornerShape(8.dp),
              color = colors.primary.copy(alpha = 0.14f),
              border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.45f)),
              modifier = Modifier.size(44.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.Bookmark,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.padding(10.dp),
              )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                  text = stringResource(R.string.settings_saved_channels_title),
                  style = MaterialTheme.typography.titleMedium,
                  color = colors.textPrimary,
                )
                StatusPillBadge(text = "${channels.size}", tint = colors.primary)
              }
              Text(
                text = stringResource(R.string.settings_saved_channels_desc, autoCount),
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            if (channels.isNotEmpty()) {
              Surface(
                onClick = onSyncAllChannelsNow,
                shape = RoundedCornerShape(6.dp),
                color = colors.background,
                border = BorderStroke(1.dp, colors.borderSubtle),
                modifier = Modifier.minimumInteractiveComponentSize().size(38.dp).testTag("settings_quick_sync_btn"),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Sync,
                  contentDescription = stringResource(R.string.ch_sync_all_now),
                  tint = colors.primary,
                  modifier = Modifier.padding(8.dp),
                )
              }
            }
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = colors.textMuted)
          }
        }
      }

      // Section 1: Downloads & Queue
      item(key = "section_downloads") {
        SwissSettingsCard(
          title = stringResource(R.string.settings_section_downloads),
          icon = Icons.Rounded.Download,
          testTag = "section_downloads_card",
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
                label = { Text("$count", style = MaterialTheme.typography.labelSmall) },
                colors = swissChipColors(),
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
                label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                colors = swissChipColors(),
              )
            }
          }

          Text(stringResource(R.string.quality_preset_title), style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
          QualityPresetCardsGrid(
            selectedPreset = prefs.qualityPreset,
            onSelectPreset = onQualityPresetChange,
            testTagPrefix = "settings_quality",
          )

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
      }

      // Section 2: Storage & Folder
      item(key = "section_storage") {
        SwissSettingsCard(
          title = stringResource(R.string.settings_section_storage),
          icon = Icons.Rounded.FolderOpen,
          testTag = "section_storage_card",
        ) {
          Text(stringResource(R.string.settings_download_location), style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
          Surface(
            shape = RoundedCornerShape(6.dp),
            color = colors.background,
            border = BorderStroke(1.dp, colors.borderSubtle),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = prefs.customDownloadFolderLabel.ifBlank { stringResource(R.string.settings_folder_default) },
              style = MaterialTheme.typography.labelSmall,
              color = if (prefs.customDownloadTreeUri.isNotBlank()) colors.primary else colors.textPrimary,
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
              shape = RoundedCornerShape(8.dp),
              contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = colors.primary.copy(alpha = 0.14f),
                  contentColor = colors.primary,
                ),
              border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.5f)),
              modifier = Modifier.weight(1f).testTag("settings_pick_folder_btn"),
            ) {
              Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(6.dp))
              Text(stringResource(R.string.settings_choose_folder), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (prefs.customDownloadTreeUri.isNotBlank()) {
              OutlinedButton(
                onClick = onResetDownloadFolder,
                shape = RoundedCornerShape(8.dp),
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
                colors = swissChipColors(),
              )
            }
          }
        }
      }

      // Section 3: Auto-Sync
      item(key = "section_sync") {
        SwissSettingsCard(
          title = stringResource(R.string.settings_section_sync),
          icon = Icons.Rounded.Sync,
          testTag = "section_sync_card",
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
                colors = swissChipColors(),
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
      }

      // Section 4: Appearance & Language
      item(key = "section_appearance") {
        SwissSettingsCard(
          title = stringResource(R.string.settings_section_appearance),
          icon = Icons.Rounded.Palette,
          testTag = "section_appearance_card",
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
                colors = swissChipColors(),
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
                colors = swissChipColors(),
                modifier = Modifier.testTag("lang_chip_${lang.code}"),
              )
            }
          }
        }
      }

      // Section 5: Updates & About
      item(key = "section_updates") {
        SwissSettingsCard(
          title = stringResource(R.string.settings_update_section),
          icon = Icons.Rounded.SystemUpdate,
          testTag = "section_updates_card",
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = stringResource(R.string.settings_current_version_label, BuildConfig.VERSION_NAME),
              style = MaterialTheme.typography.labelSmall,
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

          if (updateCheckStatus is UpdateCheckStatus.UpToDate) {
            Surface(
              shape = RoundedCornerShape(6.dp),
              color = colors.successEmerald.copy(alpha = 0.12f),
              border = BorderStroke(1.dp, colors.successEmerald.copy(alpha = 0.4f)),
              modifier = Modifier.fillMaxWidth().testTag("settings_update_uptodate_banner"),
            ) {
              Text(
                text = stringResource(R.string.update_status_up_to_date, "v${updateCheckStatus.latestVersion}"),
                style = MaterialTheme.typography.labelSmall,
                color = colors.successEmerald,
                modifier = Modifier.padding(10.dp),
              )
            }
          } else if (updateCheckStatus is UpdateCheckStatus.Error) {
            Surface(
              shape = RoundedCornerShape(6.dp),
              color = colors.errorCoral.copy(alpha = 0.12f),
              border = BorderStroke(1.dp, colors.errorCoral.copy(alpha = 0.45f)),
              modifier = Modifier.fillMaxWidth().testTag("settings_update_error_banner"),
            ) {
              Text(
                text = stringResource(R.string.update_status_error, updateCheckStatus.message),
                style = MaterialTheme.typography.labelSmall,
                color = colors.errorCoral,
                modifier = Modifier.padding(10.dp),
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

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Button(
              onClick = onCheckUpdatesNow,
              enabled = !isCheckingUpdate,
              shape = RoundedCornerShape(8.dp),
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = colors.primary.copy(alpha = 0.14f),
                  contentColor = colors.primary,
                ),
              border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.45f)),
              modifier = Modifier.weight(1f).testTag("check_updates_btn"),
            ) {
              if (isCheckingUpdate) {
                CircularProgressIndicator(
                  modifier = Modifier.size(16.dp),
                  strokeWidth = 2.dp,
                  color = colors.primary,
                )
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.settings_checking_updates), style = MaterialTheme.typography.labelSmall)
              } else {
                Icon(Icons.Rounded.SystemUpdate, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.settings_check_updates_now), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
              }
            }
          }

          OutlinedButton(
            onClick = onReplayOnboarding,
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, colors.borderSubtle),
            modifier = Modifier.fillMaxWidth().testTag("replay_onboarding_btn"),
          ) {
            Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(16.dp), tint = colors.textPrimary)
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.about_replay_onboarding), color = colors.textPrimary)
          }
        }
      }
    }
  }

  if (showAboutSheet) {
    AboutAndUpdatesSheet(
      onDismiss = { showAboutSheet = false },
      availableUpdate = availableUpdate,
      isCheckingUpdate = isCheckingUpdate,
      updateCheckStatus = updateCheckStatus,
      onCheckUpdatesNow = onCheckUpdatesNow,
      onOpenUpdateDialog = {
        showAboutSheet = false
        onOpenUpdateDialog()
      },
      onOpenReleasesPage = onOpenReleasesPage,
      onReplayOnboarding = {
        showAboutSheet = false
        onReplayOnboarding()
      },
    )
  }
}

@Composable
private fun swissChipColors() =
  FilterChipDefaults.filterChipColors(
    selectedContainerColor = NexoTheme.colors.primary,
    selectedLabelColor = NexoTheme.colors.onPrimary,
    containerColor = NexoTheme.colors.background,
    labelColor = NexoTheme.colors.textSecondary,
  )

@Composable
private fun SwissSettingsCard(
  title: String,
  icon: ImageVector,
  testTag: String = "",
  content: @Composable () -> Unit,
) {
  val colors = NexoTheme.colors
  var expanded by rememberSaveable(title) { mutableStateOf(false) }
  val rotation by animateFloatAsState(
    targetValue = if (expanded) 180f else 0f,
    label = "chevron_$title"
  )

  Surface(
    shape = RoundedCornerShape(10.dp),
    color = colors.surface,
    border = BorderStroke(1.dp, colors.borderSubtle),
    modifier = Modifier.fillMaxWidth().let { if (testTag.isNotBlank()) it.testTag(testTag) else it },
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .clickable { expanded = !expanded }
          .padding(NexoSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Icon(icon, contentDescription = null, tint = colors.primary, modifier = Modifier.size(20.dp))
        Text(
          text = title,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          color = colors.textPrimary,
          modifier = Modifier.weight(1f)
        )
        Icon(
          imageVector = Icons.Rounded.ExpandMore,
          contentDescription = if (expanded) "Collapse" else "Expand",
          tint = colors.textSecondary,
          modifier = Modifier
            .size(20.dp)
            .graphicsLayer(rotationZ = rotation)
        )
      }

      AnimatedVisibility(
        visible = expanded,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = NexoSpacing.md)
            .padding(bottom = NexoSpacing.md),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          HorizontalDivider(color = colors.borderSubtle, thickness = 0.5.dp)
          Spacer(Modifier.height(2.dp))
          content()
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutAndUpdatesSheet(
  onDismiss: () -> Unit,
  availableUpdate: AppUpdateInfo?,
  isCheckingUpdate: Boolean,
  updateCheckStatus: UpdateCheckStatus,
  onCheckUpdatesNow: () -> Unit,
  onOpenUpdateDialog: () -> Unit,
  onOpenReleasesPage: () -> Unit,
  onReplayOnboarding: () -> Unit,
) {
  val colors = NexoTheme.colors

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
          .testTag("about_updates_sheet"),
      verticalArrangement = Arrangement.spacedBy(NexoSpacing.sm),
    ) {
      Surface(
        shape = RoundedCornerShape(10.dp),
        color = colors.background,
        border = BorderStroke(1.dp, colors.borderSubtle),
        modifier = Modifier.fillMaxWidth().testTag("about_nexodl_card"),
      ) {
        Column(modifier = Modifier.padding(NexoSpacing.md), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Icon(Icons.Rounded.Info, contentDescription = null, tint = colors.primary)
              Text(stringResource(R.string.about_title), style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
            }
            IconButton(
              onClick = onDismiss,
              modifier = Modifier.testTag("about_sheet_close_btn"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = stringResource(R.string.action_close),
                tint = colors.textSecondary,
              )
            }
          }
          Text(stringResource(R.string.about_desc), style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
          HorizontalDivider(color = colors.borderSubtle, thickness = 0.5.dp)
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stringResource(R.string.about_author_label), style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
            Text(stringResource(R.string.about_author_name), style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
          }
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stringResource(R.string.about_package_label), style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
            Text(BuildConfig.APPLICATION_ID, style = MaterialTheme.typography.labelSmall, color = colors.infoCyan)
          }
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stringResource(R.string.about_version_label), style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
            Text(
              text = "v${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE} · ${BuildConfig.APP_CHANNEL})",
              style = MaterialTheme.typography.labelSmall,
              color = colors.primary,
            )
          }
          if (availableUpdate != null) {
            Surface(
              onClick = onOpenUpdateDialog,
              shape = RoundedCornerShape(8.dp),
              color = colors.primary.copy(alpha = 0.14f),
              border = BorderStroke(1.dp, colors.primary),
              modifier = Modifier.fillMaxWidth().testTag("about_update_banner"),
            ) {
              Row(
                modifier = Modifier.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Icon(Icons.Rounded.NewReleases, contentDescription = null, tint = colors.primary)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                  Text(
                    text = stringResource(R.string.update_banner_title, availableUpdate.latestVersion),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.primary,
                  )
                  Text(
                    text = stringResource(R.string.update_banner_desc),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary,
                  )
                }
              }
            }
          }
          Spacer(Modifier.height(4.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Button(
              onClick = if (availableUpdate != null) onOpenUpdateDialog else onCheckUpdatesNow,
              enabled = !isCheckingUpdate,
              shape = RoundedCornerShape(8.dp),
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = colors.primary.copy(alpha = 0.16f),
                  contentColor = colors.primary,
                ),
              modifier = Modifier.weight(1f).testTag("about_check_updates_btn"),
            ) {
              if (isCheckingUpdate) {
                CircularProgressIndicator(
                  modifier = Modifier.size(16.dp),
                  strokeWidth = 2.dp,
                  color = colors.primary,
                )
              } else {
                Icon(Icons.Rounded.SystemUpdate, contentDescription = null, modifier = Modifier.size(16.dp))
              }
              Spacer(Modifier.width(6.dp))
              Text(
                text =
                  stringResource(
                    if (isCheckingUpdate) R.string.settings_checking_updates
                    else R.string.settings_check_updates_now
                  ),
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            OutlinedButton(
              onClick = onOpenReleasesPage,
              shape = RoundedCornerShape(8.dp),
              modifier = Modifier.testTag("about_releases_btn"),
            ) {
              Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(15.dp))
              Spacer(Modifier.width(4.dp))
              Text(
                text = stringResource(R.string.about_releases_btn),
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
              )
            }
          }
          OutlinedButton(
            onClick = onReplayOnboarding,
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.about_replay_onboarding))
          }
        }
      }

      Surface(
        shape = RoundedCornerShape(10.dp),
        color = colors.background,
        border = BorderStroke(1.dp, colors.borderSubtle),
        modifier = Modifier.fillMaxWidth().testTag("about_platforms_card"),
      ) {
        Column(modifier = Modifier.padding(NexoSpacing.md), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.Public, contentDescription = null, tint = colors.infoCyan)
            Text(stringResource(R.string.ch_platforms_header), style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
          }
          PlatformType.entries.forEach { platform ->
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(platform.displayName, style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary)
              StatusPillBadge(
                text = if (platform.isSupported) "Active" else stringResource(R.string.ch_platform_coming_soon),
                tint = if (platform.isSupported) colors.successEmerald else colors.textMuted,
              )
            }
          }
        }
      }
    }
  }
}
