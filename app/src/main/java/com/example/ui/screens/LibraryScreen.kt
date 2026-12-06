package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Deselect
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.DownloadedMediaEntity
import com.example.extractor.MediaType
import com.example.ui.components.LocalMediaThumbnail
import com.example.ui.components.NexoEmptyState
import com.example.ui.components.NexoScreenHeader
import com.example.ui.components.formatDurationSec
import com.example.ui.components.formatFileBytes
import com.example.ui.components.shareMediaUri
import com.example.ui.components.shareTextContent
import com.example.ui.theme.NexoSpacing
import com.example.ui.theme.NexoTheme

private enum class LibraryGroupMode {
  ALL,
  CHANNEL,
  MONTH,
  ALBUM,
}

private enum class LibrarySortOrder {
  NEWEST,
  LARGEST,
  LONGEST,
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
  mediaItems: List<DownloadedMediaEntity>,
  onOpenPlayer: (List<DownloadedMediaEntity>, Int) -> Unit,
  onOpenStorageManager: () -> Unit,
  onMoveToAlbum: (List<DownloadedMediaEntity>, String) -> Unit,
  onDeleteMedia: (List<DownloadedMediaEntity>) -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = NexoTheme.colors
  val context = LocalContext.current

  var searchQuery by remember { mutableStateOf("") }
  var typeFilter by remember { mutableStateOf<MediaType?>(null) }
  var groupMode by remember { mutableStateOf(LibraryGroupMode.ALL) }
  var sortOrder by remember { mutableStateOf(LibrarySortOrder.NEWEST) }
  var selectedGroupBucket by remember { mutableStateOf<String?>(null) }
  var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
  var showAlbumDialog by remember { mutableStateOf(false) }
  var showDeleteDialog by remember { mutableStateOf(false) }
  var sortMenuOpen by remember { mutableStateOf(false) }
  var targetAlbumText by remember { mutableStateOf("") }

  BackHandler(enabled = selectedIds.isNotEmpty() || selectedGroupBucket != null) {
    if (selectedIds.isNotEmpty()) {
      selectedIds = emptySet()
    } else {
      selectedGroupBucket = null
    }
  }

  val filteredItems =
    remember(mediaItems, searchQuery, typeFilter, groupMode, selectedGroupBucket, sortOrder) {
      val filtered =
        mediaItems.filter { item ->
          val matchesType = typeFilter == null || item.mediaType == typeFilter
          val matchesQuery =
            searchQuery.isBlank() ||
              item.title.contains(searchQuery, ignoreCase = true) ||
              item.channelHandle.contains(searchQuery, ignoreCase = true) ||
              item.albumName.contains(searchQuery, ignoreCase = true)
          val matchesBucket =
            selectedGroupBucket == null ||
              when (groupMode) {
                LibraryGroupMode.CHANNEL -> "@${item.channelHandle}" == selectedGroupBucket
                LibraryGroupMode.MONTH -> item.yearMonth == selectedGroupBucket
                LibraryGroupMode.ALBUM -> item.albumName == selectedGroupBucket
                LibraryGroupMode.ALL -> true
              }
          matchesType && matchesQuery && matchesBucket
        }
      when (sortOrder) {
        LibrarySortOrder.NEWEST -> filtered.sortedByDescending { it.downloadedAt }
        LibrarySortOrder.LARGEST -> filtered.sortedByDescending { it.fileSizeBytes }
        LibrarySortOrder.LONGEST -> filtered.sortedByDescending { it.durationSec }
      }
    }

  val buckets =
    remember(mediaItems, groupMode) {
      when (groupMode) {
        LibraryGroupMode.ALL -> emptyList()
        LibraryGroupMode.CHANNEL ->
          mediaItems.groupBy { "@${it.channelHandle}" }.entries.map { it.key to it.value.size }
        LibraryGroupMode.MONTH ->
          mediaItems.groupBy { it.yearMonth }.entries.map { it.key to it.value.size }
        LibraryGroupMode.ALBUM ->
          mediaItems.groupBy { it.albumName }.entries.map { it.key to it.value.size }
      }
    }

  val totalBytes = remember(mediaItems) { mediaItems.sumOf { it.fileSizeBytes } }

  Box(modifier = modifier.fillMaxSize()) {
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = NexoSpacing.md)) {
      NexoScreenHeader(
        title = stringResource(R.string.lib_title),
        subtitle = "",
        icon = Icons.Rounded.VideoLibrary,
        eyebrow = "02 / ${stringResource(R.string.nav_library).uppercase()} · ${mediaItems.size}",
        trailingContent = {
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(
              onClick = {
                val exportText = filteredItems.joinToString("\n\n") { item ->
                  "Title: ${item.title}\nChannel: @${item.channelHandle}\nType: ${item.mediaType}\nDuration: ${item.durationSec}s\nSize: ${item.fileSizeBytes} bytes\nURI: ${item.localUri}"
                }
                shareTextContent(context, exportText.ifBlank { "No media items in library." }, "NexoDL Media List")
              },
              shape = RoundedCornerShape(8.dp),
              color = colors.surface,
              border = BorderStroke(1.dp, colors.borderSubtle),
              modifier = Modifier.minimumInteractiveComponentSize().size(42.dp).testTag("export_media_list_btn"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Share,
                contentDescription = stringResource(R.string.lib_export_list),
                tint = colors.textPrimary,
                modifier = Modifier.padding(10.dp),
              )
            }

            Surface(
              onClick = onOpenStorageManager,
              shape = RoundedCornerShape(8.dp),
              color = colors.surface,
              border = BorderStroke(1.dp, colors.borderSubtle),
              modifier = Modifier.height(42.dp).testTag("open_storage_manager_btn"),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
              ) {
                Icon(Icons.Rounded.Storage, contentDescription = null, modifier = Modifier.size(16.dp), tint = colors.primary)
                Text(
                  text = if (totalBytes > 0L) formatFileBytes(totalBytes) else stringResource(R.string.lib_storage_btn),
                  style = MaterialTheme.typography.labelSmall,
                  color = colors.textPrimary,
                )
              }
            }
          }
        },
      )

      // Compact Search + Sort row
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        OutlinedTextField(
          value = searchQuery,
          onValueChange = { searchQuery = it },
          placeholder = {
            Text(
              stringResource(R.string.lib_search_hint),
              style = MaterialTheme.typography.bodyMedium,
              color = colors.textMuted,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          },
          leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = colors.textSecondary) },
          trailingIcon = {
            if (searchQuery.isNotBlank()) {
              IconButton(onClick = { searchQuery = "" }) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close))
              }
            }
          },
          singleLine = true,
          shape = RoundedCornerShape(8.dp),
          colors =
            OutlinedTextFieldDefaults.colors(
              focusedContainerColor = colors.surface,
              unfocusedContainerColor = colors.surface,
              focusedBorderColor = colors.primary,
              unfocusedBorderColor = colors.borderSubtle,
            ),
          modifier = Modifier.weight(1f).testTag("lib_search_input"),
        )

        Box {
          Surface(
            onClick = { sortMenuOpen = true },
            shape = RoundedCornerShape(8.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.borderSubtle),
            modifier = Modifier.minimumInteractiveComponentSize().size(52.dp).testTag("lib_sort_menu_btn"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Sort,
              contentDescription = stringResource(R.string.dl_sort_label),
              tint = colors.textPrimary,
              modifier = Modifier.padding(14.dp),
            )
          }
          DropdownMenu(
            expanded = sortMenuOpen,
            onDismissRequest = { sortMenuOpen = false },
            containerColor = colors.surfaceElevated,
          ) {
            listOf(
              LibrarySortOrder.NEWEST to R.string.lib_sort_newest,
              LibrarySortOrder.LARGEST to R.string.lib_sort_largest,
              LibrarySortOrder.LONGEST to R.string.lib_sort_longest,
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
                  sortOrder = order
                  sortMenuOpen = false
                },
                modifier = Modifier.testTag("lib_sort_${order.name.lowercase()}"),
              )
            }
          }
        }
      }

      Spacer(Modifier.height(8.dp))

      // Single compact sticky strip combining Type & Group filters
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        listOf(
          null to R.string.lib_filter_all,
          MediaType.VIDEO to R.string.lib_filter_video,
          MediaType.PHOTO_SLIDE to R.string.lib_filter_photo,
          MediaType.AUDIO to R.string.lib_filter_audio,
        ).forEach { (type, labelRes) ->
          val active = typeFilter == type
          Surface(
            onClick = { typeFilter = type },
            shape = RoundedCornerShape(6.dp),
            color = if (active) colors.textPrimary else colors.surface,
            border = BorderStroke(1.dp, if (active) colors.textPrimary else colors.borderSubtle),
          ) {
            Text(
              text = stringResource(labelRes),
              style = MaterialTheme.typography.labelSmall,
              fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
              color = if (active) colors.background else colors.textSecondary,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            )
          }
        }

        Box(modifier = Modifier.width(1.dp).height(18.dp).background(colors.borderSubtle))

        listOf(
          LibraryGroupMode.ALL to R.string.lib_group_all,
          LibraryGroupMode.CHANNEL to R.string.lib_group_channel,
          LibraryGroupMode.MONTH to R.string.lib_group_month,
          LibraryGroupMode.ALBUM to R.string.lib_group_album,
        ).forEach { (mode, labelRes) ->
          val active = groupMode == mode
          Surface(
            onClick = {
              groupMode = mode
              selectedGroupBucket = null
            },
            shape = RoundedCornerShape(6.dp),
            color = if (active) colors.primary.copy(alpha = 0.16f) else colors.surface,
            border = BorderStroke(1.dp, if (active) colors.primary else colors.borderSubtle),
          ) {
            Text(
              text = stringResource(labelRes),
              style = MaterialTheme.typography.labelSmall,
              fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
              color = if (active) colors.primary else colors.textSecondary,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            )
          }
        }
      }

      Spacer(Modifier.height(8.dp))

      if (groupMode != LibraryGroupMode.ALL && selectedGroupBucket == null && buckets.isNotEmpty()) {
        LazyColumn(
          modifier = Modifier.weight(1f),
          contentPadding = PaddingValues(bottom = 108.dp),
        ) {
          items(items = buckets, key = { it.first }) { (bucketName, count) ->
            Row(
              modifier =
                Modifier
                  .fillMaxWidth()
                  .combinedClickable(onClick = { selectedGroupBucket = bucketName })
                  .padding(vertical = 14.dp, horizontal = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.Folder, contentDescription = null, tint = colors.primary, modifier = Modifier.size(20.dp))
                Text(bucketName, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
              }
              Text("$count", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
            }
            HorizontalDivider(color = colors.borderSubtle, thickness = 0.5.dp)
          }
        }
      } else if (filteredItems.isEmpty()) {
        NexoEmptyState(
          icon = Icons.Rounded.VideoLibrary,
          title = stringResource(R.string.lib_empty_title),
          description = stringResource(R.string.lib_empty_desc),
          modifier = Modifier.padding(top = NexoSpacing.md),
        )
      } else {
        if (selectedGroupBucket != null) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(selectedGroupBucket!!, style = MaterialTheme.typography.titleSmall, color = colors.primary)
            TextButton(onClick = { selectedGroupBucket = null }) {
              Text(stringResource(R.string.action_back))
            }
          }
        }

        val allFilteredIds = remember(filteredItems) { filteredItems.map { it.id }.toSet() }
        val allSelected = allFilteredIds.isNotEmpty() && selectedIds.containsAll(allFilteredIds)

        Row(
          modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text =
              if (selectedIds.isNotEmpty()) {
                stringResource(R.string.lib_selected_count, selectedIds.size, filteredItems.size)
              } else {
                stringResource(R.string.lib_items_count, filteredItems.size)
              },
            style = MaterialTheme.typography.labelSmall,
            color = if (selectedIds.isNotEmpty()) colors.primary else colors.textMuted,
          )

          Surface(
            onClick = { selectedIds = if (allSelected) emptySet() else allFilteredIds },
            shape = RoundedCornerShape(6.dp),
            color = if (allSelected) colors.primary.copy(alpha = 0.14f) else colors.surface,
            border = BorderStroke(1.dp, if (allSelected) colors.primary else colors.borderSubtle),
            modifier = Modifier.testTag("lib_select_all_btn"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Icon(
                imageVector = if (allSelected) Icons.Rounded.CheckCircle else Icons.Rounded.SelectAll,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = if (allSelected) colors.primary else colors.textSecondary,
              )
              Text(
                text = stringResource(if (allSelected) R.string.lib_deselect_all else R.string.lib_select_all),
                style = MaterialTheme.typography.labelSmall,
                color = if (allSelected) colors.primary else colors.textPrimary,
              )
            }
          }
        }

        // Architectural tight editorial grid
        LazyVerticalGrid(
          columns = GridCells.Fixed(3),
          modifier = Modifier.weight(1f),
          contentPadding = PaddingValues(bottom = 112.dp),
          horizontalArrangement = Arrangement.spacedBy(3.dp),
          verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
          items(items = filteredItems, key = { it.id }, contentType = { "lib_media_item" }) { item ->
            val isSelected = selectedIds.contains(item.id)
            Surface(
              modifier =
                Modifier
                  .fillMaxWidth()
                  .aspectRatio(0.72f)
                  .combinedClickable(
                    onClick = {
                      if (selectedIds.isNotEmpty()) {
                        selectedIds = if (isSelected) selectedIds - item.id else selectedIds + item.id
                      } else {
                        val startIdx = filteredItems.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
                        onOpenPlayer(filteredItems, startIdx)
                      }
                    },
                    onLongClick = {
                      selectedIds = if (isSelected) selectedIds - item.id else selectedIds + item.id
                    },
                  )
                  .testTag("lib_item_${item.externalId}"),
              shape = RoundedCornerShape(4.dp),
              color = colors.surface,
              border = BorderStroke(if (isSelected) 2.dp else 0.5.dp, if (isSelected) colors.primary else colors.borderSubtle),
            ) {
              Box(modifier = Modifier.fillMaxSize()) {
                LocalMediaThumbnail(
                  localUri = item.localUri,
                  mediaType = item.mediaType,
                  contentDescription = item.title,
                  modifier = Modifier.fillMaxSize(),
                )

                Box(
                  modifier =
                    Modifier
                      .fillMaxSize()
                      .background(
                        Brush.verticalGradient(
                          0f to Color.Transparent,
                          0.62f to Color.Transparent,
                          1f to Color.Black.copy(alpha = 0.78f),
                        )
                      )
                )

                if (item.mediaType == MediaType.VIDEO) {
                  Icon(
                    Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.9f),
                    modifier = Modifier.align(Alignment.TopStart).padding(5.dp).size(16.dp),
                  )
                } else if (item.mediaType == MediaType.PHOTO_SLIDE) {
                  Icon(
                    Icons.Rounded.Image,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.9f),
                    modifier = Modifier.align(Alignment.TopStart).padding(5.dp).size(15.dp),
                  )
                }

                if (selectedIds.isNotEmpty()) {
                  Surface(
                    modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).size(20.dp),
                    shape = RoundedCornerShape(4.dp),
                    color = if (isSelected) colors.primary else Color.Black.copy(alpha = 0.55f),
                    border = BorderStroke(1.5.dp, Color.White),
                  ) {
                    if (isSelected) {
                      Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.padding(2.dp))
                    }
                  }
                }

                Row(
                  modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 5.dp, vertical = 4.dp),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Surface(
                    shape = RoundedCornerShape(3.dp),
                    color = Color.Black.copy(alpha = 0.72f),
                  ) {
                    Text(
                      text =
                        when (item.mediaType) {
                          MediaType.PHOTO_SLIDE -> "SLIDE"
                          MediaType.AUDIO -> "MP3"
                          MediaType.VIDEO -> formatDurationSec(item.durationSec)
                        },
                      style = MaterialTheme.typography.labelSmall,
                      color = Color.White,
                      modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                    )
                  }
                  Text(
                    text = formatFileBytes(item.fileSizeBytes),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.85f),
                    maxLines = 1,
                  )
                }
              }
            }
          }
        }
      }
    }

    // Multi-select batch action bar
    AnimatedVisibility(
      visible = selectedIds.isNotEmpty(),
      modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = NexoSpacing.md, vertical = 12.dp),
    ) {
      val selectedEntities = filteredItems.filter { selectedIds.contains(it.id) }
      Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.surfaceElevated,
        border = BorderStroke(1.dp, colors.primary),
        shadowElevation = 6.dp,
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
          horizontalArrangement = Arrangement.SpaceEvenly,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("${selectedEntities.size}", style = MaterialTheme.typography.titleMedium, color = colors.primary)
          IconButton(
            onClick = {
              val allFilteredIds = filteredItems.map { it.id }.toSet()
              selectedIds = if (selectedIds.size == allFilteredIds.size) emptySet() else allFilteredIds
            },
            modifier = Modifier.testTag("lib_bar_select_all_btn"),
          ) {
            val allSelectedInBar = filteredItems.isNotEmpty() && selectedIds.size == filteredItems.size
            Icon(
              imageVector = if (allSelectedInBar) Icons.Rounded.Deselect else Icons.Rounded.SelectAll,
              contentDescription = stringResource(if (allSelectedInBar) R.string.lib_deselect_all else R.string.lib_select_all),
              tint = colors.primary,
            )
          }
          IconButton(onClick = { showAlbumDialog = true }) {
            Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = stringResource(R.string.lib_move_album), tint = colors.infoCyan)
          }
          IconButton(
            onClick = {
              selectedEntities.firstOrNull()?.let { first ->
                val mime =
                  when (first.mediaType) {
                    MediaType.VIDEO -> "video/mp4"
                    MediaType.PHOTO_SLIDE -> "image/jpeg"
                    MediaType.AUDIO -> "audio/mpeg"
                  }
                shareMediaUri(context, first.localUri, first.title, mime)
              }
            }
          ) {
            Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.action_share), tint = colors.textPrimary)
          }
          IconButton(onClick = { showDeleteDialog = true }) {
            Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.action_delete), tint = colors.errorCoral)
          }
          IconButton(onClick = { selectedIds = emptySet() }) {
            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_cancel), tint = colors.textSecondary)
          }
        }
      }
    }
  }

  if (showAlbumDialog) {
    AlertDialog(
      onDismissRequest = { showAlbumDialog = false },
      containerColor = colors.surfaceElevated,
      title = { Text(stringResource(R.string.lib_move_album), color = colors.textPrimary) },
      text = {
        OutlinedTextField(
          value = targetAlbumText,
          onValueChange = { targetAlbumText = it },
          placeholder = { Text(stringResource(R.string.lib_album_hint)) },
          singleLine = true,
        )
      },
      confirmButton = {
        Button(
          onClick = {
            val targets = filteredItems.filter { selectedIds.contains(it.id) }
            onMoveToAlbum(targets, targetAlbumText.trim())
            selectedIds = emptySet()
            targetAlbumText = ""
            showAlbumDialog = false
          }
        ) { Text(stringResource(R.string.action_confirm)) }
      },
      dismissButton = {
        TextButton(onClick = { showAlbumDialog = false }) { Text(stringResource(R.string.action_cancel)) }
      },
    )
  }

  if (showDeleteDialog) {
    val targets = filteredItems.filter { selectedIds.contains(it.id) }
    AlertDialog(
      onDismissRequest = { showDeleteDialog = false },
      containerColor = colors.surfaceElevated,
      title = { Text(stringResource(R.string.action_delete), color = colors.textPrimary) },
      text = {
        Text(
          text = stringResource(R.string.storage_confirm_delete, targets.size),
          color = colors.textSecondary,
        )
      },
      confirmButton = {
        Button(
          colors = ButtonDefaults.buttonColors(containerColor = colors.errorCoral),
          onClick = {
            onDeleteMedia(targets)
            selectedIds = emptySet()
            showDeleteDialog = false
          },
        ) { Text(stringResource(R.string.action_delete)) }
      },
      dismissButton = {
        TextButton(onClick = { showDeleteDialog = false }) { Text(stringResource(R.string.action_cancel)) }
      },
    )
  }
}
