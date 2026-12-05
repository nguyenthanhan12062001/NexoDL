package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.BuildConfig
import com.example.R
import com.example.data.local.AutoSyncFrequency
import com.example.data.local.SavedChannelEntity
import com.example.extractor.PlatformType
import com.example.ui.components.NexoEmptyState
import com.example.ui.components.NexoScreenHeader
import com.example.ui.components.StatusPillBadge
import com.example.ui.components.formatCompactCount
import com.example.ui.theme.NexoSpacing
import com.example.ui.theme.NexoTheme
import com.example.update.AppUpdateInfo
import com.example.update.UpdateCheckStatus
import java.text.DateFormat
import java.util.Date

@Composable
fun ChannelsScreen(
  channels: List<SavedChannelEntity>,
  autoSyncFrequency: AutoSyncFrequency = AutoSyncFrequency.OFF,
  lastBackgroundSyncAt: Long = 0L,
  onSyncAllNow: () -> Unit = {},
  onCheckNew: (SavedChannelEntity) -> Unit,
  onEditRules: (SavedChannelEntity) -> Unit,
  onDeleteChannel: (String) -> Unit,
  onOpenSettings: () -> Unit,
  onReplayOnboarding: () -> Unit,
  availableUpdate: AppUpdateInfo? = null,
  isCheckingUpdate: Boolean = false,
  updateCheckStatus: UpdateCheckStatus = UpdateCheckStatus.Idle,
  onCheckUpdatesNow: () -> Unit = {},
  onOpenUpdateDialog: () -> Unit = {},
  onOpenReleasesPage: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val colors = NexoTheme.colors
  var showAboutSheet by rememberSaveable { mutableStateOf(false) }

  Column(modifier = modifier.fillMaxSize().padding(horizontal = NexoSpacing.md)) {
    NexoScreenHeader(
      title = stringResource(R.string.ch_title),
      subtitle = stringResource(R.string.ch_subtitle),
      icon = Icons.Rounded.Bookmark,
      trailingContent = {
        Row(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          BadgedBox(
            badge = {
              if (availableUpdate != null) {
                Badge()
              }
            }
          ) {
            Surface(
              onClick = { showAboutSheet = true },
              shape = RoundedCornerShape(12.dp),
              color = colors.surface,
              border = BorderStroke(1.dp, if (availableUpdate != null) colors.primary.copy(alpha = 0.5f) else colors.borderSubtle),
              modifier = Modifier.minimumInteractiveComponentSize().size(44.dp).testTag("channels_about_btn"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = stringResource(R.string.about_open_btn),
                tint = if (availableUpdate != null) colors.primaryGlow else colors.textSecondary,
                modifier = Modifier.padding(10.dp),
              )
            }
          }

          Surface(
            onClick = onOpenSettings,
            shape = RoundedCornerShape(12.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.borderSubtle),
            modifier = Modifier.minimumInteractiveComponentSize().size(44.dp).testTag("channels_settings_btn"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Settings,
              contentDescription = stringResource(R.string.settings_title),
              tint = colors.textSecondary,
              modifier = Modifier.padding(10.dp),
            )
          }
        }
      },
    )

    LazyColumn(
      modifier = Modifier.weight(1f).testTag("channels_lazy_list"),
      contentPadding = PaddingValues(bottom = 96.dp),
      verticalArrangement = Arrangement.spacedBy(NexoSpacing.sm),
    ) {
      if (availableUpdate != null) {
        item(key = "channels_update_banner") {
          Surface(
            onClick = onOpenUpdateDialog,
            shape = RoundedCornerShape(16.dp),
            color = colors.primary.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth().testTag("channels_update_banner"),
          ) {
            Row(
              modifier = Modifier.padding(NexoSpacing.sm),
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
        }
      }

      item(key = "saved_header") {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = stringResource(R.string.ch_saved_header, channels.size),
            style = MaterialTheme.typography.titleMedium,
            color = colors.textPrimary,
          )
          if (channels.isNotEmpty()) {
            OutlinedButton(
              onClick = onSyncAllNow,
              shape = RoundedCornerShape(10.dp),
              border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.5f)),
              contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
              modifier = Modifier.testTag("channels_sync_all_btn"),
            ) {
              Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(15.dp), tint = colors.primaryGlow)
              Spacer(Modifier.width(4.dp))
              Text(stringResource(R.string.ch_sync_all_now), style = MaterialTheme.typography.labelSmall)
            }
          }
        }
      }

      item(key = "autosync_status_card") {
        val autoCount = channels.count { it.autoDownloadNew }
        val freqLabel =
          when (autoSyncFrequency) {
            AutoSyncFrequency.OFF -> stringResource(R.string.settings_sync_off)
            AutoSyncFrequency.EVERY_6_HOURS -> stringResource(R.string.settings_sync_6h)
            AutoSyncFrequency.EVERY_12_HOURS -> stringResource(R.string.settings_sync_12h)
            AutoSyncFrequency.DAILY -> stringResource(R.string.settings_sync_24h)
          }
        val lastSyncLabel =
          if (lastBackgroundSyncAt > 0L) {
            DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(lastBackgroundSyncAt))
          } else {
            stringResource(R.string.ch_autosync_never)
          }
        Surface(
          shape = RoundedCornerShape(16.dp),
          color = colors.surface,
          border = BorderStroke(1.dp, colors.borderSubtle),
          modifier = Modifier.testTag("channels_autosync_card"),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(NexoSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Text(
                text = stringResource(R.string.ch_autosync_title, freqLabel),
                style = MaterialTheme.typography.labelLarge,
                color = colors.textPrimary,
              )
              Text(
                text = stringResource(R.string.ch_autosync_detail, autoCount, lastSyncLabel),
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
            }
            OutlinedButton(
              onClick = onOpenSettings,
              shape = RoundedCornerShape(10.dp),
              border = BorderStroke(1.dp, colors.borderSubtle),
              contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            ) {
              Text(stringResource(R.string.ch_autosync_config), style = MaterialTheme.typography.labelSmall)
            }
          }
        }
      }

      if (channels.isEmpty()) {
        item(key = "empty_channels") {
          NexoEmptyState(
            icon = Icons.Rounded.Bookmark,
            title = stringResource(R.string.ch_empty_title),
            description = stringResource(R.string.ch_empty_desc),
          )
        }
      } else {
        items(items = channels, key = { it.id }) { channel ->
          Surface(
            shape = RoundedCornerShape(18.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.borderSubtle),
            modifier = Modifier.testTag("saved_channel_${channel.channelHandle}"),
          ) {
            Column(modifier = Modifier.padding(NexoSpacing.sm), verticalArrangement = Arrangement.spacedBy(NexoSpacing.xs)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(NexoSpacing.sm),
              ) {
                AsyncImage(
                  model = channel.avatarUrl,
                  contentDescription = channel.displayName,
                  contentScale = ContentScale.Crop,
                  modifier = Modifier.size(48.dp).clip(CircleShape).background(colors.surfaceVariant),
                )
                Column(modifier = Modifier.weight(1f)) {
                  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(channel.displayName, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (channel.verified) {
                      Icon(Icons.Rounded.Verified, contentDescription = null, tint = colors.infoCyan, modifier = Modifier.size(15.dp))
                    }
                  }
                  val channelPlatform = PlatformType.fromId(channel.platformId)
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    StatusPillBadge(
                      text = channelPlatform.displayName,
                      tint = if (channelPlatform == PlatformType.DOUYIN) colors.warningAmber else colors.infoCyan,
                    )
                    Text(
                      text = "@${channel.channelHandle} • ${formatCompactCount(channel.followerCount)} • ${channel.totalVideoCount} videos",
                      style = MaterialTheme.typography.labelSmall,
                      color = colors.textSecondary,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                }
                IconButton(onClick = { onEditRules(channel) }, modifier = Modifier.testTag("edit_rules_${channel.channelHandle}")) {
                  Icon(Icons.Rounded.Tune, contentDescription = stringResource(R.string.rules_title), tint = colors.primaryGlow)
                }
                IconButton(onClick = { onDeleteChannel(channel.id) }) {
                  Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.action_delete), tint = colors.textMuted)
                }
              }

              Button(
                onClick = { onCheckNew(channel) },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
                modifier = Modifier.fillMaxWidth().height(44.dp).testTag("check_new_${channel.channelHandle}"),
              ) {
                Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.ch_check_new))
              }
            }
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AboutAndUpdatesSheet(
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
        shape = RoundedCornerShape(18.dp),
        color = colors.background,
        border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth().testTag("about_nexodl_card"),
      ) {
        Column(modifier = Modifier.padding(NexoSpacing.md), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Icon(Icons.Rounded.Info, contentDescription = null, tint = colors.primaryGlow)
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
          HorizontalDivider(color = colors.borderSubtle)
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
              text = "v${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE} • ${BuildConfig.APP_CHANNEL})",
              style = MaterialTheme.typography.labelSmall,
              color = colors.primaryGlow,
            )
          }
          if (availableUpdate != null) {
            Surface(
              onClick = onOpenUpdateDialog,
              shape = RoundedCornerShape(12.dp),
              color = colors.primary.copy(alpha = 0.14f),
              border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.45f)),
              modifier = Modifier.fillMaxWidth().testTag("about_update_banner"),
            ) {
              Row(
                modifier = Modifier.padding(10.dp),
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
              shape = RoundedCornerShape(10.dp),
              color = colors.successEmerald.copy(alpha = 0.12f),
              border = BorderStroke(1.dp, colors.successEmerald.copy(alpha = 0.4f)),
              modifier = Modifier.fillMaxWidth().testTag("about_update_uptodate_banner"),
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
              shape = RoundedCornerShape(10.dp),
              color = colors.errorCoral.copy(alpha = 0.12f),
              border = BorderStroke(1.dp, colors.errorCoral.copy(alpha = 0.45f)),
              modifier = Modifier.fillMaxWidth().testTag("about_update_error_banner"),
            ) {
              Text(
                text = stringResource(R.string.update_status_error, updateCheckStatus.message),
                style = MaterialTheme.typography.labelSmall,
                color = colors.errorCoral,
                modifier = Modifier.padding(10.dp),
              )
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
              shape = RoundedCornerShape(12.dp),
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = colors.primary.copy(alpha = 0.18f),
                  contentColor = colors.primaryGlow,
                ),
              modifier = Modifier.weight(1f).testTag("about_check_updates_btn"),
            ) {
              if (isCheckingUpdate) {
                CircularProgressIndicator(
                  modifier = Modifier.size(16.dp),
                  strokeWidth = 2.dp,
                  color = colors.primaryGlow,
                )
              } else {
                Icon(Icons.Rounded.SystemUpdate, contentDescription = null, modifier = Modifier.size(16.dp))
              }
              Spacer(Modifier.width(6.dp))
              Text(
                text = stringResource(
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
              shape = RoundedCornerShape(12.dp),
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
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().testTag("replay_onboarding_btn"),
          ) {
            Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.about_replay_onboarding))
          }
        }
      }

      Surface(
        shape = RoundedCornerShape(18.dp),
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
