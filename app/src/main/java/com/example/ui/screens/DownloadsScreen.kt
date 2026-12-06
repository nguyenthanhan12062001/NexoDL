package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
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
  onBack: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  BackHandler(onBack = onBack)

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
          tasks.filter {
            it.status == DownloadStatus.QUEUED ||
              it.status == DownloadStatus.WAITING_NETWORK ||
              it.status == DownloadStatus.VERIFYING
          }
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
        DownloadSortOrder.PROGRESS_DESC ->
          filteredTasks.sortedByDescending {
            if (it.totalBytes > 0) (it.bytesDownloaded.toFloat() / it.totalBytes.toFloat()).coerceIn(0f, 1f)
            else if (it.status == DownloadStatus.COMPLETED) 1f else 0f
          }
        DownloadSortOrder.SPEED_DESC -> filteredTasks.sortedByDescending { it.speedBytesPerSec }
      }
    }

  var localOrdered by remember { mutableStateOf(sortedTasks) }
  var draggedId by remember { mutableStateOf<String?>(null) }
  var dragOffsetY by remember { mutableFloatStateOf(0f) }
  var sortMenuOpen by remember { mutableStateOf(false) }

  LaunchedEffect(sortedTasks, draggedId) {
    if (draggedId != null && sortedTasks.none { it.id == draggedId }) {
      draggedId = null
      dragOffsetY = 0f
    }
    if (draggedId == null) {
      localOrdered = sortedTasks
    }
  }

  Surface(
    modifier = modifier.fillMaxSize().testTag("downloads_screen"),
    color = colors.background,
  ) {
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = NexoSpacing.md)) {
      // Swiss Header with Back button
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
            modifier = Modifier.minimumInteractiveComponentSize().size(42.dp).testTag("downloads_back_btn"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
              contentDescription = stringResource(R.string.action_back),
              tint = colors.textPrimary,
              modifier = Modifier.padding(9.dp),
            )
          }
          Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
              Box(modifier = Modifier.size(6.dp).background(colors.primary, RoundedCornerShape(1.dp)))
              Text(
                text = "QUEUE · ${tasks.size}",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textMuted,
              )
            }
            Text(
              text = stringResource(R.string.dl_title),
              style = MaterialTheme.typography.headlineMedium,
              color = colors.textPrimary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }

        // Compact Sort Menu Button
        Box {
          Surface(
            onClick = { sortMenuOpen = true },
            shape = RoundedCornerShape(8.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.borderSubtle),
            modifier = Modifier.minimumInteractiveComponentSize().size(42.dp).testTag("dl_sort_menu_btn"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Sort,
              contentDescription = stringResource(R.string.dl_sort_label),
              tint = colors.textPrimary,
              modifier = Modifier.padding(9.dp),
            )
          }
          DropdownMenu(
            expanded = sortMenuOpen,
            onDismissRequest = { sortMenuOpen = false },
            containerColor = colors.surfaceElevated,
          ) {
            listOf(
              DownloadSortOrder.DEFAULT to R.string.dl_sort_default,
              DownloadSortOrder.NAME_ASC to R.string.dl_sort_name,
              DownloadSortOrder.SIZE_DESC to R.string.dl_sort_size,
              DownloadSortOrder.PROGRESS_DESC to R.string.dl_sort_progress,
              DownloadSortOrder.SPEED_DESC to R.string.dl_sort_speed,
            ).forEach { (order, labelRes) ->
              DropdownMenuItem(
                text = {
                  Text(
                    text = stringResource(labelRes),
                    color = if (sortOrder == order) colors.primary else colors.textPrimary,
                    fontWeight = if (sortOrder == order) FontWeight.Bold else FontWeight.Normal,
                  )
                },
                onClick = {
                  onSelectSortOrder(order)
                  sortMenuOpen = false
                },
                modifier = Modifier.testTag("dl_sort_${order.name.lowercase()}"),
              )
            }
          }
        }
      }

      // 1-Line Compact Batch Action Strip
      val hasPauseable = activeCount + queuedCount > 0
      Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        BatchActionPill(
          icon = if (hasPauseable) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
          label = stringResource(if (hasPauseable) R.string.dl_pause_all else R.string.dl_resume_all),
          tint = colors.primary,
          onClick = if (hasPauseable) onPauseAll else onResumeAll,
          modifier = Modifier.testTag("dl_pause_resume_all_btn"),
        )
        BatchActionPill(
          icon = Icons.Rounded.Refresh,
          label = stringResource(R.string.dl_retry_failed),
          tint = if (failedCount > 0) colors.warningAmber else colors.textSecondary,
          onClick = onRetryFailed,
          modifier = Modifier.testTag("dl_retry_all_btn"),
        )
        BatchActionPill(
          icon = Icons.Rounded.DeleteSweep,
          label = stringResource(R.string.dl_clear_done),
          tint = colors.textSecondary,
          onClick = onClearDone,
          modifier = Modifier.testTag("dl_clear_done_btn"),
        )
        BatchActionPill(
          icon = Icons.Rounded.DeleteOutline,
          label = stringResource(R.string.dl_clear_failed),
          tint = if (failedCount > 0) colors.errorCoral else colors.textSecondary,
          onClick = onClearFailed,
          modifier = Modifier.testTag("dl_clear_failed_btn"),
        )
      }

      // Ledger Filter Tab Strip with underline indicator
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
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
          Column(
            modifier =
              Modifier
                .clickable { onSelectFilter(filter) }
                .padding(vertical = 6.dp)
                .testTag("dl_filter_${filter.name.lowercase()}"),
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            Text(
              text = "$label · $count",
              style = MaterialTheme.typography.labelSmall,
              fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
              color = if (selected) colors.textPrimary else colors.textMuted,
            )
            Spacer(Modifier.height(4.dp))
            Box(
              modifier =
                Modifier
                  .width(28.dp)
                  .height(2.dp)
                  .background(if (selected) colors.primary else Color.Transparent)
            )
          }
        }
      }
      HorizontalDivider(color = colors.borderSubtle, thickness = 0.5.dp)

      if (localOrdered.isEmpty()) {
        NexoEmptyState(
          icon = Icons.Rounded.Download,
          title = stringResource(R.string.dl_empty_title),
          description = stringResource(R.string.dl_empty_desc),
          modifier = Modifier.padding(top = NexoSpacing.lg),
        )
      } else {
        LazyColumn(
          modifier = Modifier.weight(1f),
          contentPadding = PaddingValues(bottom = 32.dp),
        ) {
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

            DownloadLedgerRow(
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
            HorizontalDivider(color = colors.borderSubtle, thickness = 0.5.dp)
          }
        }
      }
    }
  }
}

@Composable
private fun BatchActionPill(
  icon: ImageVector,
  label: String,
  tint: Color,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = NexoTheme.colors
  Surface(
    onClick = onClick,
    modifier = modifier.height(34.dp),
    shape = RoundedCornerShape(6.dp),
    color = colors.surface,
    border = BorderStroke(1.dp, colors.borderSubtle),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 10.dp),
      horizontalArrangement = Arrangement.spacedBy(5.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(15.dp))
      Text(label, style = MaterialTheme.typography.labelSmall, color = colors.textPrimary, maxLines = 1)
    }
  }
}

@Composable
private fun DownloadLedgerRow(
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
  var menuOpen by remember { mutableStateOf(false) }

  Column(
    modifier =
      Modifier
        .fillMaxWidth()
        .zIndex(if (isDragging) 10f else 0f)
        .graphicsLayer {
          translationY = dragOffsetY
          scaleX = if (isDragging) 1.01f else 1f
          scaleY = if (isDragging) 1.01f else 1f
        }
        .background(if (isDragging) colors.surfaceElevated else colors.background)
        .then(
          if (task.status == DownloadStatus.COMPLETED) Modifier.clickable(onClick = onOpen)
          else Modifier
        )
        .testTag("dl_task_${task.externalId}"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp, horizontal = 2.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      if (canReorder) {
        Icon(
          imageVector = Icons.Rounded.DragHandle,
          contentDescription = "Reorder priority",
          tint = if (isDragging) colors.primary else colors.textMuted,
          modifier = Modifier.size(18.dp).then(dragHandleModifier),
        )
      }

      AsyncImage(
        model = task.thumbnailUrl,
        contentDescription = task.title,
        contentScale = ContentScale.Crop,
        modifier = Modifier.size(width = 48.dp, height = 58.dp).clip(RoundedCornerShape(6.dp)),
      )

      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        val taskPlatform = PlatformType.fromId(task.platformId)
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
          StatusPillBadge(
            text = if (taskPlatform == PlatformType.DOUYIN) "DY" else "TT",
            tint = if (taskPlatform == PlatformType.DOUYIN) colors.warningAmber else colors.infoCyan,
          )
          if (task.selectedQualityLabel.isNotBlank()) {
            StatusPillBadge(
              text = task.selectedQualityLabel,
              tint =
                if (task.selectedQualityLabel.contains("4K", ignoreCase = true)) colors.primary
                else colors.textSecondary,
            )
          }
          Text(
            text = "@${task.channelHandle} · ${task.title}",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        when (task.status) {
          DownloadStatus.DOWNLOADING -> {
            val speedMb = String.format(Locale.US, "%.1f MB/s", task.speedBytesPerSec / (1024.0 * 1024.0))
            val infoLine =
              if (task.errorMessage.isNotBlank()) task.errorMessage
              else "${formatFileBytes(task.bytesDownloaded)} / ${formatFileBytes(task.totalBytes)} · $speedMb"
            Text(
              text = infoLine,
              style = MaterialTheme.typography.labelSmall,
              color = if (task.errorMessage.isNotBlank()) colors.warningAmber else colors.primary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          DownloadStatus.COMPLETED -> {
            Text(
              text = "DONE · ${formatFileBytes(task.totalBytes.coerceAtLeast(task.bytesDownloaded))}",
              style = MaterialTheme.typography.labelSmall,
              color = colors.successEmerald,
            )
          }
          DownloadStatus.WAITING_NETWORK -> {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
              Icon(Icons.Rounded.WifiOff, contentDescription = null, tint = colors.warningAmber, modifier = Modifier.size(13.dp))
              Text(stringResource(R.string.dl_waiting_network), style = MaterialTheme.typography.labelSmall, color = colors.warningAmber)
            }
          }
          DownloadStatus.FAILED -> {
            Text(
              text = task.errorMessage.ifBlank { "Error" },
              style = MaterialTheme.typography.labelSmall,
              color = colors.errorCoral,
              maxLines = 1,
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

      // Primary contextual button
      when (task.status) {
        DownloadStatus.DOWNLOADING -> {
          Surface(
            onClick = onPause,
            shape = RoundedCornerShape(8.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.borderSubtle),
            modifier = Modifier.minimumInteractiveComponentSize().size(38.dp),
          ) {
            Icon(Icons.Rounded.Pause, contentDescription = stringResource(R.string.action_pause), tint = colors.textPrimary, modifier = Modifier.padding(8.dp))
          }
        }
        DownloadStatus.PAUSED, DownloadStatus.QUEUED, DownloadStatus.WAITING_NETWORK, DownloadStatus.VERIFYING -> {
          Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(
              onClick = onResumeOrRetry,
              shape = RoundedCornerShape(8.dp),
              color = colors.surface,
              border = BorderStroke(1.dp, colors.borderSubtle),
              modifier = Modifier.minimumInteractiveComponentSize().size(38.dp),
            ) {
              Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.action_resume), tint = colors.primary, modifier = Modifier.padding(8.dp))
            }
            Box {
              IconButton(
                onClick = { menuOpen = true },
                modifier = Modifier.minimumInteractiveComponentSize().size(34.dp),
              ) {
                Icon(Icons.Rounded.MoreVert, contentDescription = null, tint = colors.textMuted, modifier = Modifier.size(18.dp))
              }
              DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                containerColor = colors.surfaceElevated,
              ) {
                DropdownMenuItem(
                  text = { Text(stringResource(R.string.dl_move_top), color = colors.textPrimary) },
                  leadingIcon = { Icon(Icons.Rounded.ArrowUpward, contentDescription = null, tint = colors.textSecondary) },
                  onClick = {
                    menuOpen = false
                    onMoveToTop()
                  },
                  modifier = Modifier.testTag("dl_top_${task.externalId}"),
                )
                DropdownMenuItem(
                  text = { Text(stringResource(R.string.action_delete), color = colors.errorCoral) },
                  leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = colors.errorCoral) },
                  onClick = {
                    menuOpen = false
                    onDelete()
                  },
                  modifier = Modifier.testTag("dl_delete_${task.externalId}"),
                )
              }
            }
          }
        }
        DownloadStatus.FAILED -> {
          Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(
              onClick = onDelete,
              modifier = Modifier.minimumInteractiveComponentSize().size(36.dp).testTag("dl_delete_${task.externalId}"),
            ) {
              Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.action_delete), tint = colors.textMuted, modifier = Modifier.size(18.dp))
            }
            Surface(
              onClick = onResumeOrRetry,
              shape = RoundedCornerShape(8.dp),
              color = colors.errorCoral.copy(alpha = 0.14f),
              border = BorderStroke(1.dp, colors.errorCoral),
              modifier = Modifier.minimumInteractiveComponentSize().size(38.dp).testTag("dl_retry_${task.externalId}"),
            ) {
              Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.action_retry), tint = colors.errorCoral, modifier = Modifier.padding(8.dp))
            }
          }
        }
        DownloadStatus.COMPLETED -> {
          Surface(
            onClick = onOpen,
            shape = RoundedCornerShape(8.dp),
            color = colors.successEmerald.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, colors.successEmerald),
            modifier = Modifier.minimumInteractiveComponentSize().size(38.dp).testTag("dl_open_${task.externalId}"),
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

    if (task.status == DownloadStatus.DOWNLOADING) {
      LinearProgressIndicator(
        progress = { fraction },
        modifier = Modifier.fillMaxWidth().height(2.dp),
        color = colors.primary,
        trackColor = colors.surfaceVariant,
      )
    }
  }
}
