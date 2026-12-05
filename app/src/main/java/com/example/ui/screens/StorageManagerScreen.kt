package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.DownloadedMediaEntity
import com.example.ui.StorageOverviewState
import com.example.ui.components.LocalMediaThumbnail
import com.example.ui.components.formatFileBytes
import com.example.ui.theme.NexoSpacing
import com.example.ui.theme.NexoTheme

@Composable
fun StorageManagerScreen(
  overview: StorageOverviewState,
  mediaItems: List<DownloadedMediaEntity>,
  onCleanDuplicates: () -> Unit,
  onDeleteSelected: (List<DownloadedMediaEntity>) -> Unit,
  onBack: () -> Unit,
) {
  val colors = NexoTheme.colors
  var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
  var channelFilter by remember { mutableStateOf<String?>(null) }
  var showConfirmDelete by remember { mutableStateOf(false) }

  BackHandler {
    if (selectedIds.isNotEmpty()) selectedIds = emptySet() else onBack()
  }

  val displayedMedia =
    remember(mediaItems, channelFilter) {
      val list =
        if (channelFilter == null) mediaItems
        else mediaItems.filter { it.channelHandle == channelFilter }
      list.sortedByDescending { it.fileSizeBytes }
    }

  val selectedItems = displayedMedia.filter { selectedIds.contains(it.id) }
  val selectedBytes = selectedItems.sumOf { it.fileSizeBytes }

  Surface(
    modifier = Modifier.fillMaxSize().testTag("storage_manager_screen"),
    color = colors.background,
  ) {
    Box(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
      Column(modifier = Modifier.fillMaxSize().padding(horizontal = NexoSpacing.md)) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(vertical = NexoSpacing.sm),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          IconButton(onClick = onBack, modifier = Modifier.testTag("storage_back_btn")) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back), tint = colors.textPrimary)
          }
          Text(stringResource(R.string.storage_title), style = MaterialTheme.typography.headlineMedium, color = colors.textPrimary)
        }

        LazyColumn(
          modifier = Modifier.weight(1f),
          contentPadding = PaddingValues(bottom = if (selectedIds.isNotEmpty()) 88.dp else 20.dp),
          verticalArrangement = Arrangement.spacedBy(NexoSpacing.sm),
        ) {
          item(key = "overview") {
            Surface(
              shape = RoundedCornerShape(18.dp),
              color = colors.surface,
              border = BorderStroke(1.dp, colors.borderSubtle),
            ) {
              Column(modifier = Modifier.padding(NexoSpacing.md), verticalArrangement = Arrangement.spacedBy(NexoSpacing.sm)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                  Column {
                    Text(formatFileBytes(overview.totalDownloadedBytes), style = MaterialTheme.typography.headlineMedium, color = colors.primaryGlow)
                    Text(stringResource(R.string.storage_total_used), style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                  }
                  Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${overview.totalFileCount}", style = MaterialTheme.typography.headlineMedium, color = colors.textPrimary)
                    Text(stringResource(R.string.storage_total_files), style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                  }
                  Column(horizontalAlignment = Alignment.End) {
                    Text(formatFileBytes(overview.deviceFreeBytes), style = MaterialTheme.typography.headlineMedium, color = colors.successEmerald)
                    Text(stringResource(R.string.storage_device_free), style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                  }
                }
                val usedRatio =
                  if (overview.deviceTotalBytes > 0)
                    ((overview.deviceTotalBytes - overview.deviceFreeBytes).toFloat() / overview.deviceTotalBytes.toFloat()).coerceIn(0f, 1f)
                  else 0f
                LinearProgressIndicator(
                  progress = { usedRatio },
                  modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp)),
                  color = colors.infoCyan,
                  trackColor = colors.surfaceVariant,
                )
              }
            }
          }

          if (overview.duplicateIds.isNotEmpty()) {
            item(key = "duplicates") {
              Surface(
                shape = RoundedCornerShape(16.dp),
                color = colors.warningAmber.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, colors.warningAmber.copy(alpha = 0.6f)),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth().padding(NexoSpacing.sm),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.CleaningServices, contentDescription = null, tint = colors.warningAmber)
                    Text(
                      text = stringResource(R.string.storage_duplicates, overview.duplicateIds.size),
                      style = MaterialTheme.typography.labelLarge,
                      color = colors.textPrimary,
                    )
                  }
                  OutlinedButton(onClick = onCleanDuplicates, modifier = Modifier.testTag("clean_duplicates_btn")) {
                    Text(stringResource(R.string.storage_clean_duplicates), style = MaterialTheme.typography.labelSmall)
                  }
                }
              }
            }
          }

          if (overview.byChannel.isNotEmpty()) {
            item(key = "channel_header") {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(stringResource(R.string.storage_by_channel), style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                if (channelFilter != null) {
                  TextButton(onClick = { channelFilter = null }) { Text(stringResource(R.string.dl_filter_all)) }
                }
              }
            }

            items(items = overview.byChannel, key = { "ch_${it.channelHandle}" }) { stat ->
              val share =
                if (overview.totalDownloadedBytes > 0)
                  (stat.totalBytes.toFloat() / overview.totalDownloadedBytes.toFloat()).coerceIn(0f, 1f)
                else 0f
              Surface(
                onClick = {
                  channelFilter = if (channelFilter == stat.channelHandle) null else stat.channelHandle
                },
                shape = RoundedCornerShape(14.dp),
                color = if (channelFilter == stat.channelHandle) colors.surfaceElevated else colors.surface,
                border = BorderStroke(1.dp, if (channelFilter == stat.channelHandle) colors.primary else colors.borderSubtle),
              ) {
                Column(modifier = Modifier.fillMaxWidth().padding(NexoSpacing.sm), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                  Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("@${stat.channelHandle} (${stat.fileCount})", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                    Text(formatFileBytes(stat.totalBytes), style = MaterialTheme.typography.labelSmall, color = colors.infoCyan)
                  }
                  LinearProgressIndicator(
                    progress = { share },
                    modifier = Modifier.fillMaxWidth().height(4.dp),
                    color = colors.primary,
                    trackColor = colors.surfaceVariant,
                  )
                }
              }
            }
          }

          items(items = displayedMedia, key = { it.id }) { item ->
            val checked = selectedIds.contains(item.id)
            Surface(
              modifier = Modifier.fillMaxWidth().clickable {
                selectedIds = if (checked) selectedIds - item.id else selectedIds + item.id
              },
              shape = RoundedCornerShape(14.dp),
              color = colors.surface,
              border = BorderStroke(1.dp, if (checked) colors.errorCoral else colors.borderSubtle),
            ) {
              Row(
                modifier = Modifier.padding(NexoSpacing.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(NexoSpacing.sm),
              ) {
                LocalMediaThumbnail(
                  localUri = item.localUri,
                  mediaType = item.mediaType,
                  contentDescription = item.title,
                  modifier = Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)),
                )
                Column(modifier = Modifier.weight(1f)) {
                  Text(item.title, style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                  Text("@${item.channelHandle} • ${formatFileBytes(item.fileSizeBytes)}", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                }
                Surface(
                  modifier = Modifier.padding(end = 6.dp).size(24.dp),
                  shape = RoundedCornerShape(7.dp),
                  color = if (checked) colors.errorCoral else colors.background,
                  border = BorderStroke(1.5.dp, if (checked) colors.errorCoral else colors.textMuted),
                ) {
                  if (checked) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.padding(3.dp))
                  }
                }
              }
            }
          }
        }
      }

      AnimatedVisibility(
        visible = selectedIds.isNotEmpty(),
        modifier = Modifier.align(Alignment.BottomCenter).padding(NexoSpacing.md),
      ) {
        Button(
          onClick = { showConfirmDelete = true },
          colors = ButtonDefaults.buttonColors(containerColor = colors.errorCoral),
          shape = RoundedCornerShape(16.dp),
          modifier = Modifier.fillMaxWidth().height(52.dp).testTag("storage_delete_batch_btn"),
        ) {
          Icon(Icons.Rounded.Delete, contentDescription = null)
          Spacer(Modifier.width(8.dp))
          Text(stringResource(R.string.storage_delete_selected, selectedItems.size, formatFileBytes(selectedBytes)))
        }
      }
    }
  }

  if (showConfirmDelete) {
    AlertDialog(
      onDismissRequest = { showConfirmDelete = false },
      containerColor = colors.surfaceElevated,
      title = { Text(stringResource(R.string.action_delete), color = colors.textPrimary) },
      text = { Text(stringResource(R.string.storage_confirm_delete, selectedItems.size), color = colors.textSecondary) },
      confirmButton = {
        Button(
          colors = ButtonDefaults.buttonColors(containerColor = colors.errorCoral),
          onClick = {
            onDeleteSelected(selectedItems)
            selectedIds = emptySet()
            showConfirmDelete = false
          },
        ) { Text(stringResource(R.string.action_delete)) }
      },
      dismissButton = {
        TextButton(onClick = { showConfirmDelete = false }) { Text(stringResource(R.string.action_cancel)) }
      },
    )
  }
}
