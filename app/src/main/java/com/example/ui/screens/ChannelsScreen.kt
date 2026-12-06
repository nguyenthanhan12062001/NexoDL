package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.AutoSyncFrequency
import com.example.data.local.SavedChannelEntity
import com.example.extractor.PlatformType
import com.example.ui.components.NexoEmptyState
import com.example.ui.components.StatusPillBadge
import com.example.ui.components.formatCompactCount
import com.example.ui.theme.NexoSpacing
import com.example.ui.theme.NexoTheme
import java.text.DateFormat
import java.util.Date

@Composable
fun SavedChannelsScreen(
  channels: List<SavedChannelEntity>,
  autoSyncFrequency: AutoSyncFrequency = AutoSyncFrequency.OFF,
  lastBackgroundSyncAt: Long = 0L,
  onSyncAllNow: () -> Unit = {},
  onCheckNew: (SavedChannelEntity) -> Unit,
  onEditRules: (SavedChannelEntity) -> Unit,
  onDeleteChannel: (String) -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  BackHandler(onBack = onBack)
  val colors = NexoTheme.colors

  Surface(
    modifier = modifier.fillMaxSize().testTag("saved_channels_screen"),
    color = colors.background,
  ) {
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = NexoSpacing.md)) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(top = NexoSpacing.sm, bottom = NexoSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          modifier = Modifier.weight(1f),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Surface(
            onClick = onBack,
            shape = RoundedCornerShape(8.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.borderSubtle),
            modifier = Modifier.minimumInteractiveComponentSize().size(42.dp).testTag("saved_channels_back_btn"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
              contentDescription = stringResource(R.string.action_back),
              tint = colors.textPrimary,
              modifier = Modifier.padding(9.dp),
            )
          }
          Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
              Box(modifier = Modifier.size(6.dp).background(colors.primary, RoundedCornerShape(1.dp)))
              Text(
                text = "DIRECTORY · ${channels.size}",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textMuted,
              )
            }
            Text(
              text = stringResource(R.string.settings_saved_channels_title),
              style = MaterialTheme.typography.headlineMedium,
              color = colors.textPrimary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }

        if (channels.isNotEmpty()) {
          OutlinedButton(
            onClick = onSyncAllNow,
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, colors.primary),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            modifier = Modifier.testTag("channels_sync_all_btn"),
          ) {
            Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(15.dp), tint = colors.primary)
            Spacer(Modifier.width(4.dp))
            Text(stringResource(R.string.ch_sync_all_now), style = MaterialTheme.typography.labelSmall, color = colors.textPrimary)
          }
        }
      }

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
        shape = RoundedCornerShape(8.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.borderSubtle),
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag("channels_autosync_card"),
      ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            text = stringResource(R.string.ch_autosync_title, freqLabel),
            style = MaterialTheme.typography.labelLarge,
            color = colors.textPrimary,
          )
          Text(
            text = stringResource(R.string.ch_autosync_detail, autoCount, lastSyncLabel),
            style = MaterialTheme.typography.labelSmall,
            color = colors.textSecondary,
          )
        }
      }

      if (channels.isEmpty()) {
        NexoEmptyState(
          icon = Icons.Rounded.Bookmark,
          title = stringResource(R.string.ch_empty_title),
          description = stringResource(R.string.ch_empty_desc),
          modifier = Modifier.padding(top = NexoSpacing.md),
        )
      } else {
        LazyColumn(
          modifier = Modifier.weight(1f).testTag("channels_lazy_list"),
          contentPadding = PaddingValues(bottom = 32.dp),
        ) {
          items(items = channels, key = { it.id }) { channel ->
            Column(
              modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp).testTag("saved_channel_${channel.channelHandle}"),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                AsyncImage(
                  model = channel.avatarUrl,
                  contentDescription = channel.displayName,
                  contentScale = ContentScale.Crop,
                  modifier = Modifier.size(44.dp).clip(CircleShape).background(colors.surfaceVariant),
                )
                Column(modifier = Modifier.weight(1f)) {
                  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(channel.displayName, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (channel.verified) {
                      Icon(Icons.Rounded.Verified, contentDescription = null, tint = colors.infoCyan, modifier = Modifier.size(14.dp))
                    }
                  }
                  val channelPlatform = PlatformType.fromId(channel.platformId)
                  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatusPillBadge(
                      text = channelPlatform.displayName,
                      tint = if (channelPlatform == PlatformType.DOUYIN) colors.warningAmber else colors.infoCyan,
                    )
                    Text(
                      text = "@${channel.channelHandle} · ${formatCompactCount(channel.followerCount)}",
                      style = MaterialTheme.typography.labelSmall,
                      color = colors.textSecondary,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                }
                IconButton(onClick = { onEditRules(channel) }, modifier = Modifier.testTag("edit_rules_${channel.channelHandle}")) {
                  Icon(Icons.Rounded.Tune, contentDescription = stringResource(R.string.rules_title), tint = colors.primary)
                }
                IconButton(onClick = { onDeleteChannel(channel.id) }) {
                  Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.action_delete), tint = colors.textMuted)
                }
              }

              Button(
                onClick = { onCheckNew(channel) },
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
                modifier = Modifier.fillMaxWidth().height(42.dp).testTag("check_new_${channel.channelHandle}"),
              ) {
                Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.ch_check_new), style = MaterialTheme.typography.labelLarge)
              }
            }
            HorizontalDivider(color = colors.borderSubtle, thickness = 0.5.dp)
          }
        }
      }
    }
  }
}
