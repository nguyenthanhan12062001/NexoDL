package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.DownloadStatus
import com.example.data.local.DownloadTaskEntity
import com.example.extractor.PlatformType
import com.example.ui.DownloadFilter
import com.example.ui.DownloadSortOrder
import com.example.ui.components.NexoEmptyState
import com.example.ui.components.NexoScreenHeader
import com.example.ui.components.StatusPillBadge
import com.example.ui.components.formatFileBytes
import com.example.ui.theme.NexoSpacing
import com.example.ui.theme.NexoTheme
import java.util.Locale

@Composable
fun DownloadsScreen(
  tasks: List<DownloadTaskEntity>,
  activeFilter: DownloadFilter,
  sortOrder: DownloadSortOrder,
  onSelectFilter: (DownloadFilter) -> Unit,
  onSelectSortOrder: (DownloadSortOrder) -> Unit,
  onPauseAll: () -> Unit,
  onResumeAll: () -> Unit,
  onRetryFailed: () -> Unit,
  onClearDone: () -> Unit,
  onClearFailed: () -> Unit = {},
  onPauseTask: (String) -> Unit,
  onResumeOrRetryTask: (String) -> Unit,
  onDeleteTask: (String) -> Unit = {},
  onMoveToTop: (String) -> Unit,
  onReorderQueued: (List<String>) -> Unit,
  onOpenCompleted: (DownloadTaskEntity) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val colors = NexoTheme.colors
  val haptic = LocalHapticFeedback.current
  val dragThresholdPx = with(LocalDensity.current) { 56.dp.toPx() }

  val activeCount = tasks.count { it.status == DownloadStatus.DOWNLOADING }
  val queuedCount = tasks.count { it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.WAITING_NETWORK }
  val doneCount = tasks.count { it.status == DownloadStatus.COMPLETED }
  val failedCount = tasks.count { it.status == DownloadStatus.FAILED }
  val pausedCount = tasks.count { it.status == DownloadStatus.PAUSED }

  val filteredTasks =
    remember(tasks, activeFilter) {
      when (activeFilter) {
        DownloadFilter.ALL -> tasks
        DownloadFilter.ACTIVE -> tasks.filter { it.status == DownloadStatus.DOWNLOADING }
        DownloadFilter.QUEUED ->
          tasks.filter { it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.WAITING_NETWORK || it.status == DownloadStatus.VERIFYING }
        DownloadFilter.COMPLETED -> tasks.filter { it.status == DownloadStatus.COMPLETED }
        DownloadFilter.FAILED -> tasks.filter { it.status == DownloadStatus.FAILED }
        DownloadFilter.PAUSED -> tasks.filter { it.status == DownloadStatus.PAUSED }
      }
    }

  val sortedTasks =
    remember(filteredTasks, sortOrder) {
      when (sortOrder) {
        DownloadSortOrder.DEFAULT -> filteredTasks
        DownloadSortOrder.NAME_ASC -> filteredTasks.sortedBy { it.title }
        DownloadSortOrder.SIZE_DESC -> filteredTasks.sortedByDescending { it.totalBytes.coerceAtLeast(it.bytesDownloaded) }
        DownloadSortOrder.PROGRESS_DESC -> filteredTasks.sortedByDescending {
          if (it.totalBytes > 0) (it.bytesDownloaded.toFloat() / it.totalBytes.toFloat()).coerceIn(0f, 1f)
          else if (it.status == DownloadStatus.COMPLETED) 1f else 0f
        }
        DownloadSortOrder.SPEED_DESC -> filteredTasks.sortedByDescending { it.speedBytesPerSec }
      }
    }

  var localOrdered by remember { mutableStateOf(sortedTasks) }
  var draggedId by remember { mutableStateOf<String?>(null) }
  var dragOffsetY by remember { mutableFloatStateOf(0f) }

  LaunchedEffect(sortedTasks, draggedId) {
    if (draggedId != null && sortedTasks.none { it.id == draggedId }) {
      draggedId = null
      dragOffsetY = 0f
    }
    if (draggedId == null) {
      localOrdered = sortedTasks
    }
  }

  Column(modifier = modifier.fillMaxSize().padding(horizontal = NexoSpacing.md)) {
    NexoScreenHeader(
      title = stringResource(R.string.dl_title),
      subtitle = stringResource(R.string.dl_subtitle),
      icon = Icons.Rounded.History,
    )

    LazyColumn(
      modifier = Modifier.weight(1f),
      contentPadding = PaddingValues(bottom = 96.dp),
      verticalArrangement = Arrangement.spacedBy(NexoSpacing.xs),
    ) {
      item(key = "stats_summary", contentType = "stats") {
        // 4-Stat Summary Row (clickable to jump to filter)
        Surface(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(18.dp),
          color = colors.surface,
          border = BorderStroke(1.dp, colors.borderSubtle),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = NexoSpacing.sm, horizontal = NexoSpacing.xs),
            horizontalArrangement = Arrangement.SpaceEvenly,
          ) {
            StatBox(
              icon = Icons.Rounded.Sync,
              count = activeCount,
              label = stringResource(R.string.dl_stat_active),
              tint = colors.infoCyan,
              onClick = { onSelectFilter(DownloadFilter.ACTIVE) },
            )
            StatBox(
              icon = Icons.Rounded.Schedule,
              count = queuedCount,
              label = stringResource(R.string.dl_stat_queued),
              tint = colors.primaryGlow,
              onClick = { onSelectFilter(DownloadFilter.QUEUED) },
            )
            StatBox(
              icon = Icons.Rounded.CheckCircle,
              count = doneCount,
              label = stringResource(R.string.dl_stat_completed),
              tint = colors.successEmerald,
              onClick = { onSelectFilter(DownloadFilter.COMPLETED) },
            )
            StatBox(
              icon = Icons.Rounded.Error,
              count = failedCount,
              label = stringResource(R.string.dl_stat_failed),
              tint = colors.errorCoral,
              onClick = { onSelectFilter(DownloadFilter.FAILED) },
            )
          }
        }
      }

      item(key = "batch_controls", contentType = "batch_controls") {
        // 2x2 Batch Controls
        Column(
          modifier = Modifier.fillMaxWidth(),
          verticalArrangement = Arrangement.spacedBy(NexoSpacing.xs),
        ) {
          val hasPauseable = activeCount + queuedCount > 0
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(NexoSpacing.xs),
          ) {
            BatchActionTile(
              icon = if (hasPauseable) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
              label = stringResource(if (hasPauseable) R.string.dl_pause_all else R.string.dl_resume_all),
              onClick = if (hasPauseable) onPauseAll else onResumeAll,
              modifier = Modifier.weight(1f).testTag("dl_pause_resume_all_btn"),
            )
            BatchActionTile(
              icon = Icons.Rounded.Refresh,
              label = stringResource(R.string.dl_retry_failed),
              onClick = onRetryFailed,
              modifier = Modifier.weight(1f).testTag("dl_retry_all_btn"),
            )
          }
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(NexoSpacing.xs),
          ) {
            BatchActionTile(
              icon = Icons.Rounded.DeleteSweep,
              label = stringResource(R.string.dl_clear_done),
              onClick = onClearDone,
              modifier = Modifier.weight(1f).testTag("dl_clear_done_btn"),
            )
            BatchActionTile(
              icon = Icons.Rounded.DeleteOutline,
              label = stringResource(R.string.dl_clear_failed),
              onClick = onClearFailed,
              tint = if (failedCount > 0) colors.errorCoral else colors.primaryGlow,
              modifier = Modifier.weight(1f).testTag("dl_clear_failed_btn"),
            )
          }
        }
      }

      item(key = "filter_and_sort", contentType = "filters") {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          // 6 Status Filter Chips
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            val chipDefs =
              listOf(
                Triple(DownloadFilter.ALL, stringResource(R.string.dl_filter_all), tasks.size),
                Triple(DownloadFilter.ACTIVE, stringResource(R.string.dl_filter_active), activeCount),
                Triple(DownloadFilter.QUEUED, stringResource(R.string.dl_filter_queued), queuedCount),
                Triple(DownloadFilter.COMPLETED, stringResource(R.string.dl_filter_completed), doneCount),
                Triple(DownloadFilter.FAILED, stringResource(R.string.dl_filter_failed), failedCount),
                Triple(DownloadFilter.PAUSED, stringResource(R.string.dl_filter_paused), pausedCount),
              )
            chipDefs.forEach { (filter, label, count) ->
              val selected = activeFilter == filter
              FilterChip(
                selected = selected,
                onClick = { onSelectFilter(filter) },
                label = { Text("$label ($count)", style = MaterialTheme.typography.labelSmall) },
                colors =
                  FilterChipDefaults.filterChipColors(
                    selectedContainerColor = colors.primary,
                    selectedLabelColor = colors.onPrimary,
                    containerColor = colors.surface,
                    labelColor = colors.textSecondary,
                  ),
                modifier = Modifier.testTag("dl_filter_${filter.name.lowercase()}"),
              )
            }
          }

          // Sort Order Selection Chips
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = stringResource(R.string.dl_sort_label) + ":",
              style = MaterialTheme.typography.labelSmall,
              color = colors.textSecondary,
            )
            val sortDefs =
              listOf(
                DownloadSortOrder.DEFAULT to R.string.dl_sort_default,
                DownloadSortOrder.NAME_ASC to R.string.dl_sort_name,
                DownloadSortOrder.SIZE_DESC to R.string.dl_sort_size,
                DownloadSortOrder.PROGRESS_DESC to R.string.dl_sort_progress,
                DownloadSortOrder.SPEED_DESC to R.string.dl_sort_speed,
              )
            sortDefs.forEach { (order, labelRes) ->
              val selected = sortOrder == order
              FilterChip(
                selected = selected,
                onClick = { onSelectSortOrder(order) },
                label = { Text(stringResource(labelRes), style = MaterialTheme.typography.labelSmall) },
                colors =
                  FilterChipDefaults.filterChipColors(
                    selectedContainerColor = colors.surfaceElevated,
                    selectedLabelColor = colors.primaryGlow,
                    containerColor = colors.surface,
                    labelColor = colors.textSecondary,
                  ),
                modifier = Modifier.testTag("dl_sort_${order.name.lowercase()}"),
              )
            }
          }
        }
      }

      if (localOrdered.isEmpty()) {
        item(key = "empty_downloads", contentType = "empty") {
          NexoEmptyState(
            icon = Icons.Rounded.Download,
            title = stringResource(R.string.dl_empty_title),
            description = stringResource(R.string.dl_empty_desc),
            modifier = Modifier.padding(top = NexoSpacing.sm),
          )
        }
      } else {
        itemsIndexed(
          items = localOrdered,
          key = { _, item -> item.id },
          contentType = { _, _ -> "download_task" },
        ) { _, task ->
          val isDragging = draggedId == task.id
          val canReorder =
            task.status == DownloadStatus.QUEUED ||
              task.status == DownloadStatus.PAUSED ||
              task.status == DownloadStatus.WAITING_NETWORK

          DownloadTaskCard(
            task = task,
            canReorder = canReorder,
            isDragging = isDragging,
            dragOffsetY = if (isDragging) dragOffsetY else 0f,
            onPause = { onPauseTask(task.id) },
            onResumeOrRetry = { onResumeOrRetryTask(task.id) },
            onDelete = { onDeleteTask(task.id) },
            onMoveToTop = { onMoveToTop(task.id) },
            onOpen = { onOpenCompleted(task) },
            dragHandleModifier =
              if (canReorder) {
                Modifier.pointerInput(task.id, localOrdered.size, dragThresholdPx) {
                  detectDragGesturesAfterLongPress(
                    onDragStart = {
                      haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                      draggedId = task.id
                      dragOffsetY = 0f
                    },
                    onDrag = { change, dragAmount ->
                      change.consume()
                      dragOffsetY += dragAmount.y
                      val currentIdx = localOrdered.indexOfFirst { it.id == draggedId }
                      if (currentIdx >= 0) {
                        val targetIdx =
                          when {
                            dragOffsetY > dragThresholdPx && currentIdx < localOrdered.lastIndex -> currentIdx + 1
                            dragOffsetY < -dragThresholdPx && currentIdx > 0 -> currentIdx - 1
                            else -> -1
                          }
                        if (targetIdx >= 0) {
                          val mutable = localOrdered.toMutableList()
                          val moved = mutable.removeAt(currentIdx)
                          mutable.add(targetIdx, moved)
                          localOrdered = mutable
                          dragOffsetY = 0f
                          haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                      }
                    },
                    onDragEnd = {
                      val reorderableIds =
                        localOrdered
                          .filter {
                            it.status == DownloadStatus.QUEUED ||
                              it.status == DownloadStatus.PAUSED ||
                              it.status == DownloadStatus.WAITING_NETWORK
                          }
                          .map { it.id }
                      draggedId = null
                      dragOffsetY = 0f
                      if (reorderableIds.isNotEmpty()) {
                        onReorderQueued(reorderableIds)
                      }
                    },
                    onDragCancel = {
                      draggedId = null
                      dragOffsetY = 0f
                    },
                  )
                }
              } else {
                Modifier
              },
          )
        }
      }
    }
  }
}

@Composable
private fun StatBox(
  icon: ImageVector,
  count: Int,
  label: String,
  tint: Color,
  onClick: () -> Unit,
) {
  Column(
    modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
    Spacer(Modifier.height(4.dp))
    Text("$count", style = MaterialTheme.typography.titleLarge, color = NexoTheme.colors.textPrimary)
    Text(label, style = MaterialTheme.typography.labelSmall, color = NexoTheme.colors.textSecondary)
  }
}

@Composable
private fun BatchActionTile(
  icon: ImageVector,
  label: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  tint: Color = NexoTheme.colors.primaryGlow,
) {
  val colors = NexoTheme.colors
  Surface(
    onClick = onClick,
    modifier = modifier.height(54.dp),
    shape = RoundedCornerShape(14.dp),
    color = colors.surface,
    border = BorderStroke(1.dp, colors.borderSubtle),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
      horizontalArrangement = Arrangement.Center,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(17.dp))
      Spacer(Modifier.width(6.dp))
      Text(label, style = MaterialTheme.typography.labelSmall, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}

@Composable
private fun DownloadTaskCard(
  task: DownloadTaskEntity,
  canReorder: Boolean,
  isDragging: Boolean,
  dragOffsetY: Float,
  onPause: () -> Unit,
  onResumeOrRetry: () -> Unit,
  onDelete: () -> Unit,
  onMoveToTop: () -> Unit,
  onOpen: () -> Unit,
  dragHandleModifier: Modifier,
) {
  val colors = NexoTheme.colors
  val fraction =
    if (task.totalBytes > 0) (task.bytesDownloaded.toFloat() / task.totalBytes.toFloat()).coerceIn(0f, 1f)
    else if (task.status == DownloadStatus.COMPLETED) 1f else 0f

  Surface(
    modifier =
      Modifier
        .fillMaxWidth()
        .zIndex(if (isDragging) 10f else 0f)
        .graphicsLayer {
          translationY = dragOffsetY
          scaleX = if (isDragging) 1.02f else 1f
          scaleY = if (isDragging) 1.02f else 1f
        }
        .clip(RoundedCornerShape(16.dp))
        .then(
          if (task.status == DownloadStatus.COMPLETED) {
            Modifier.clickable(onClick = onOpen)
          } else {
            Modifier
          }
        )
        .testTag("dl_task_${task.externalId}"),
    shape = RoundedCornerShape(16.dp),
    color = if (isDragging) colors.surfaceElevated else colors.surface,
    border = BorderStroke(1.dp, if (isDragging) colors.primary else colors.borderSubtle),
  ) {
    Row(
      modifier = Modifier.padding(NexoSpacing.sm),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(NexoSpacing.sm),
    ) {
      if (canReorder) {
        Icon(
          imageVector = Icons.Rounded.DragHandle,
          contentDescription = "Reorder priority",
          tint = if (isDragging) colors.primary else colors.textMuted,
          modifier = Modifier.size(22.dp).then(dragHandleModifier),
        )
      }

      AsyncImage(
        model = task.thumbnailUrl,
        contentDescription = task.title,
        contentScale = ContentScale.Crop,
        modifier = Modifier.size(54.dp).clip(RoundedCornerShape(12.dp)),
      )

      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val taskPlatform = PlatformType.fromId(task.platformId)
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          StatusPillBadge(
            text = taskPlatform.displayName,
            tint = if (taskPlatform == PlatformType.DOUYIN) colors.warningAmber else colors.infoCyan,
          )
          if (task.selectedQualityLabel.isNotBlank()) {
            val qualityTint =
              when {
                task.selectedQualityLabel.contains("4K", ignoreCase = true) -> colors.warningAmber
                task.selectedQualityLabel.contains("2K", ignoreCase = true) ||
                  task.selectedQualityLabel.contains("120fps", ignoreCase = true) ||
                  task.selectedQualityLabel.contains("60fps", ignoreCase = true) -> colors.infoCyan
                else -> colors.primaryGlow
              }
            StatusPillBadge(
              text = task.selectedQualityLabel,
              tint = qualityTint,
            )
          }
          Text(
            text = "@${task.channelHandle} • ${task.title}",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        when (task.status) {
          DownloadStatus.DOWNLOADING -> {
            LinearProgressIndicator(
              progress = { fraction },
              modifier = Modifier.fillMaxWidth().height(5.dp),
              color = colors.primary,
              trackColor = colors.surfaceVariant,
            )
            val speedMb = String.format(Locale.US, "%.1f MB/s", task.speedBytesPerSec / (1024.0 * 1024.0))
            val infoLine =
              if (task.errorMessage.isNotBlank()) task.errorMessage
              else "${formatFileBytes(task.bytesDownloaded)} / ${formatFileBytes(task.totalBytes)} • $speedMb"
            Text(
              text = infoLine,
              style = MaterialTheme.typography.labelSmall,
              color = if (task.errorMessage.isNotBlank()) colors.warningAmber else colors.textSecondary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          DownloadStatus.COMPLETED -> {
            Text(
              text = "✓ ${formatFileBytes(task.totalBytes.coerceAtLeast(task.bytesDownloaded))}",
              style = MaterialTheme.typography.labelSmall,
              color = colors.successEmerald,
            )
          }
          DownloadStatus.WAITING_NETWORK -> {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
              Icon(Icons.Rounded.WifiOff, contentDescription = null, tint = colors.warningAmber, modifier = Modifier.size(14.dp))
              Text(stringResource(R.string.dl_waiting_network), style = MaterialTheme.typography.labelSmall, color = colors.warningAmber)
            }
          }
          DownloadStatus.FAILED -> {
            Text(
              text = task.errorMessage.ifBlank { "Error" },
              style = MaterialTheme.typography.labelSmall,
              color = colors.errorCoral,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
          DownloadStatus.PAUSED -> {
            Text(stringResource(R.string.dl_filter_paused), style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
          }
          DownloadStatus.QUEUED, DownloadStatus.VERIFYING -> {
            Text(stringResource(R.string.dl_filter_queued), style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
          }
        }
      }

      if (canReorder) {
        IconButton(
          onClick = onMoveToTop,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("dl_top_${task.externalId}"),
        ) {
          Icon(
            imageVector = Icons.Rounded.ArrowUpward,
            contentDescription = stringResource(R.string.dl_move_top),
            tint = colors.textSecondary,
          )
        }
      }

      // Single smart contextual button based on actual task state
      when (task.status) {
        DownloadStatus.DOWNLOADING -> {
          Surface(
            onClick = onPause,
            shape = CircleShape,
            color = colors.surfaceElevated,
            border = BorderStroke(1.dp, colors.borderSubtle),
            modifier = Modifier.size(40.dp),
          ) {
            Icon(Icons.Rounded.Pause, contentDescription = stringResource(R.string.action_pause), tint = colors.textPrimary, modifier = Modifier.padding(8.dp))
          }
        }
        DownloadStatus.PAUSED, DownloadStatus.QUEUED, DownloadStatus.WAITING_NETWORK, DownloadStatus.VERIFYING -> {
          Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            IconButton(
              onClick = onDelete,
              modifier = Modifier.minimumInteractiveComponentSize().size(38.dp).testTag("dl_delete_${task.externalId}"),
            ) {
              Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = stringResource(R.string.action_delete),
                tint = colors.textMuted,
              )
            }
            Surface(
              onClick = onResumeOrRetry,
              shape = CircleShape,
              color = colors.surfaceElevated,
              border = BorderStroke(1.dp, colors.borderSubtle),
              modifier = Modifier.size(40.dp),
            ) {
              Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.action_resume), tint = colors.primaryGlow, modifier = Modifier.padding(8.dp))
            }
          }
        }
        DownloadStatus.FAILED -> {
          Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            IconButton(
              onClick = onDelete,
              modifier = Modifier.minimumInteractiveComponentSize().size(40.dp).testTag("dl_delete_${task.externalId}"),
            ) {
              Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = stringResource(R.string.action_delete),
                tint = colors.textMuted,
              )
            }
            Surface(
              onClick = onResumeOrRetry,
              shape = CircleShape,
              color = colors.errorCoral.copy(alpha = 0.16f),
              border = BorderStroke(1.dp, colors.errorCoral),
              modifier = Modifier.size(40.dp).testTag("dl_retry_${task.externalId}"),
            ) {
              Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.action_retry), tint = colors.errorCoral, modifier = Modifier.padding(8.dp))
            }
          }
        }
        DownloadStatus.COMPLETED -> {
          Surface(
            onClick = onOpen,
            shape = CircleShape,
            color = colors.successEmerald.copy(alpha = 0.16f),
            border = BorderStroke(1.dp, colors.successEmerald),
            modifier = Modifier.minimumInteractiveComponentSize().size(40.dp).testTag("dl_open_${task.externalId}"),
          ) {
            Icon(
              imageVector = Icons.Rounded.PlayArrow,
              contentDescription = stringResource(R.string.dl_open_media),
              tint = colors.successEmerald,
              modifier = Modifier.padding(8.dp),
            )
          }
        }
      }
    }
  }
}
