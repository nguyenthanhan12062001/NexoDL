package com.example.ui.screens

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Deselect
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FilterAltOff
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.ViewComfy
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.ViewLayoutMode
import com.example.extractor.MediaPost
import com.example.extractor.MediaType
import com.example.extractor.PlatformType
import com.example.extractor.ProfileSummary
import com.example.extractor.ScanMode
import com.example.extractor.VideoQualityOption
import com.example.extractor.VideoQualityPreset
import com.example.extractor.VideoQualitySelector
import com.example.ui.ScannerUiState
import com.example.ui.components.NexoEmptyState
import com.example.ui.components.StatusPillBadge
import com.example.ui.components.accentColor
import com.example.ui.components.formatCompactCount
import com.example.ui.components.formatDurationSec
import com.example.ui.components.formatEffectiveSizeText
import com.example.ui.components.formatFileBytes
import com.example.ui.components.localizedShortLabel
import com.example.ui.components.qualityAccentColor
import com.example.ui.theme.NexoSpacing
import com.example.ui.theme.NexoTheme

@Composable
fun ScannerScreen(
  state: ScannerUiState,
  viewMode: ViewLayoutMode,
  downloadedIds: Set<String>,
  isChannelSaved: Boolean,
  activeQueueCount: Int = 0,
  defaultQualityPreset: VideoQualityPreset = VideoQualityPreset.BEST_AVAILABLE,
  clipboardSuggestion: String? = null,
  onAcceptClipboard: () -> Unit = {},
  onDismissClipboard: () -> Unit = {},
  onSelectPlatform: (PlatformType) -> Unit = {},
  onInputChange: (String) -> Unit,
  onScanModeChange: (ScanMode) -> Unit,
  onStartScan: () -> Unit,
  onToggleSelect: (String) -> Unit,
  onSelectAll: () -> Unit,
  onClearSelection: () -> Unit = {},
  onSkipDownloaded: () -> Unit,
  onSelectLatest30: () -> Unit,
  onCycleViewMode: () -> Unit,
  onSaveChannel: () -> Unit,
  onOpenChannelRules: () -> Unit,
  onOpenQualityPicker: (MediaPost) -> Unit = {},
  onOpenBatchQualitySheet: () -> Unit = {},
  onDownloadSelected: () -> Unit,
  onOpenDownloads: () -> Unit = {},
  onDismissError: () -> Unit = {},
  onReportSearchBounds: (Rect) -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = NexoTheme.colors
  val context = LocalContext.current
  val focusManager = LocalFocusManager.current
  val haptic = LocalHapticFeedback.current

  Box(modifier = modifier.fillMaxSize()) {
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = NexoSpacing.md)) {
      // Swiss Index Header + Top-right Download Queue Trigger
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
            shape = RoundedCornerShape(8.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.borderSubtle),
            modifier = Modifier.size(38.dp),
          ) {
            Image(
              painter = painterResource(id = R.drawable.nexodl_icon_fg_1796484057980),
              contentDescription = stringResource(R.string.app_name),
              modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)),
            )
          }
          Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
              Box(modifier = Modifier.size(6.dp).background(colors.primary, RoundedCornerShape(1.dp)))
              Text(
                text = "01 / ${stringResource(R.string.nav_scan).uppercase()}",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textMuted,
              )
            }
            Text(
              text = stringResource(R.string.app_name),
              style = MaterialTheme.typography.headlineMedium,
              color = colors.textPrimary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }

        Box(
          modifier = Modifier.padding(top = 4.dp, end = 4.dp),
          contentAlignment = Alignment.TopEnd,
        ) {
          Surface(
            onClick = onOpenDownloads,
            shape = RoundedCornerShape(8.dp),
            color = if (activeQueueCount > 0) colors.primary.copy(alpha = 0.14f) else colors.surface,
            border =
              BorderStroke(
                1.dp,
                if (activeQueueCount > 0) colors.primary.copy(alpha = 0.65f) else colors.borderSubtle,
              ),
            modifier =
              Modifier
                .minimumInteractiveComponentSize()
                .size(44.dp)
                .testTag("scan_open_downloads_btn"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Download,
              contentDescription = stringResource(R.string.scan_open_downloads),
              tint = if (activeQueueCount > 0) colors.primary else colors.textPrimary,
              modifier = Modifier.padding(10.dp),
            )
          }

          if (activeQueueCount > 0) {
            Surface(
              shape = CircleShape,
              color = colors.primary,
              border = BorderStroke(1.5.dp, colors.background),
              modifier =
                Modifier
                  .offset(x = 6.dp, y = (-6).dp)
                  .defaultMinSize(minWidth = 20.dp, minHeight = 20.dp)
                  .testTag("scan_downloads_count_badge"),
            ) {
              Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
              ) {
                Text(
                  text = activeQueueCount.toString(),
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = FontWeight.Bold,
                  color = colors.onPrimary,
                  maxLines = 1,
                )
              }
            }
          }
        }
      }

      AnimatedVisibility(visible = !clipboardSuggestion.isNullOrBlank()) {
        Surface(
          modifier =
            Modifier
              .fillMaxWidth()
              .padding(bottom = NexoSpacing.xs)
              .testTag("clipboard_suggestion_banner"),
          shape = RoundedCornerShape(8.dp),
          color = colors.surfaceElevated,
          border = BorderStroke(1.dp, colors.primary),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.ContentPaste,
              contentDescription = null,
              tint = colors.primary,
              modifier = Modifier.size(16.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = stringResource(R.string.clipboard_detected_title),
                style = MaterialTheme.typography.labelSmall,
                color = colors.primary,
              )
              Text(
                text = clipboardSuggestion.orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            Button(
              onClick = onAcceptClipboard,
              shape = RoundedCornerShape(6.dp),
              contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
              colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
              modifier = Modifier.height(34.dp).testTag("clipboard_scan_now_btn"),
            ) {
              Text(stringResource(R.string.clipboard_scan_btn), style = MaterialTheme.typography.labelSmall)
            }
            IconButton(
              onClick = onDismissClipboard,
              modifier = Modifier.size(32.dp).testTag("clipboard_dismiss_btn"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = stringResource(R.string.action_close),
                tint = colors.textSecondary,
                modifier = Modifier.size(16.dp),
              )
            }
          }
        }
      }

      // Swiss Unified Command Box
      Surface(
        modifier =
          Modifier
            .fillMaxWidth()
            .onGloballyPositioned { onReportSearchBounds(it.boundsInRoot()) },
        shape = RoundedCornerShape(10.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.borderSubtle),
      ) {
        Column(
          modifier = Modifier.padding(10.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          // Single-line Platform Switch (left) + Scan Mode Toggle (right)
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Surface(
              shape = RoundedCornerShape(6.dp),
              color = colors.background,
              border = BorderStroke(1.dp, colors.borderSubtle),
            ) {
              Row(modifier = Modifier.padding(2.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                PlatformType.entries.filter { it.isSupported }.forEach { platform ->
                  val selected = state.selectedPlatform == platform
                  Surface(
                    onClick = { onSelectPlatform(platform) },
                    shape = RoundedCornerShape(4.dp),
                    color = if (selected) colors.textPrimary else Color.Transparent,
                    modifier = Modifier.testTag("scan_platform_${platform.id}"),
                  ) {
                    Text(
                      text = platform.displayName,
                      style = MaterialTheme.typography.labelSmall,
                      fontWeight = FontWeight.Bold,
                      color = if (selected) colors.background else colors.textSecondary,
                      modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                  }
                }
              }
            }

            Surface(
              shape = RoundedCornerShape(6.dp),
              color = colors.background,
              border = BorderStroke(1.dp, colors.borderSubtle),
            ) {
              Row(modifier = Modifier.padding(2.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                listOf(
                  ScanMode.LATEST_30 to stringResource(R.string.scan_mode_short_30),
                  ScanMode.ALL to stringResource(R.string.scan_mode_short_all),
                ).forEach { (mode, label) ->
                  val selected = state.scanMode == mode
                  Surface(
                    onClick = { onScanModeChange(mode) },
                    shape = RoundedCornerShape(4.dp),
                    color = if (selected) colors.primary else Color.Transparent,
                    modifier = Modifier.testTag("scan_mode_${mode.name.lowercase()}"),
                  ) {
                    Text(
                      text = label,
                      style = MaterialTheme.typography.labelSmall,
                      fontWeight = FontWeight.Bold,
                      color = if (selected) colors.onPrimary else colors.textSecondary,
                      modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                    )
                  }
                }
              }
            }
          }

          val hintRes =
            if (state.selectedPlatform == PlatformType.DOUYIN) R.string.scan_input_hint_douyin
            else R.string.scan_input_hint_tiktok

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            OutlinedTextField(
              value = state.inputText,
              onValueChange = onInputChange,
              placeholder = {
                Text(
                  text = stringResource(hintRes),
                  style = MaterialTheme.typography.bodyMedium,
                  color = colors.textMuted,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              },
              trailingIcon = {
                if (state.inputText.isNotEmpty()) {
                  IconButton(
                    onClick = { onInputChange("") },
                    modifier = Modifier.testTag("scan_clear_input_btn"),
                  ) {
                    Icon(
                      imageVector = Icons.Rounded.Close,
                      contentDescription = stringResource(R.string.scan_clear_input),
                      tint = colors.textSecondary,
                    )
                  }
                } else {
                  IconButton(
                    onClick = {
                      val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                      val clipText = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                      if (clipText.isNotBlank()) onInputChange(clipText.trim())
                    },
                    modifier = Modifier.testTag("scan_paste_btn"),
                  ) {
                    Icon(
                      imageVector = Icons.Rounded.ContentPaste,
                      contentDescription = stringResource(R.string.scan_paste),
                      tint = colors.textSecondary,
                    )
                  }
                }
              },
              singleLine = true,
              keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
              keyboardActions =
                KeyboardActions(
                  onSearch = {
                    if (state.inputText.isNotBlank()) {
                      focusManager.clearFocus()
                      haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                      onStartScan()
                    }
                  }
                ),
              shape = RoundedCornerShape(8.dp),
              colors =
                OutlinedTextFieldDefaults.colors(
                  focusedContainerColor = colors.background,
                  unfocusedContainerColor = colors.background,
                  focusedBorderColor = colors.primary,
                  unfocusedBorderColor = colors.borderSubtle,
                  focusedTextColor = colors.textPrimary,
                  unfocusedTextColor = colors.textPrimary,
                ),
              modifier = Modifier.weight(1f).testTag("scan_url_input"),
            )

            Button(
              onClick = {
                focusManager.clearFocus()
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onStartScan()
              },
              enabled = state.inputText.isNotBlank(),
              shape = RoundedCornerShape(8.dp),
              contentPadding = PaddingValues(horizontal = 14.dp),
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = colors.primary,
                  contentColor = colors.onPrimary,
                  disabledContainerColor = colors.surfaceVariant,
                  disabledContentColor = colors.textMuted,
                ),
              modifier = Modifier.height(54.dp).testTag("scan_start_btn"),
            ) {
              Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.scan_start), modifier = Modifier.size(20.dp))
            }
          }

          LaunchedEffect(state.errorMessage) {
            if (!state.errorMessage.isNullOrBlank()) {
              delay(6_000L)
              onDismissError()
            }
          }

          AnimatedVisibility(
            visible = !state.errorMessage.isNullOrBlank(),
            enter = fadeIn(),
            exit = fadeOut(),
          ) {
            val errMsg = state.errorMessage.orEmpty()
            key(errMsg) {
              val errDismissState =
                rememberSwipeToDismissBoxState(
                  confirmValueChange = { target ->
                    if (target != SwipeToDismissBoxValue.Settled) {
                      onDismissError()
                      true
                    } else {
                      false
                    }
                  }
                )
              SwipeToDismissBox(
                state = errDismissState,
                enableDismissFromStartToEnd = true,
                enableDismissFromEndToStart = true,
                backgroundContent = {},
              ) {
                Surface(
                  modifier = Modifier.fillMaxWidth().testTag("scan_error_banner"),
                  shape = RoundedCornerShape(6.dp),
                  color = colors.errorCoral.copy(alpha = 0.12f),
                  border = BorderStroke(1.dp, colors.errorCoral.copy(alpha = 0.4f)),
                ) {
                  Text(
                    text = errMsg,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.errorCoral,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                  )
                }
              }
            }
          }
        }
      }

      Spacer(Modifier.height(NexoSpacing.xs))

      if (state.profile == null && state.videos.isEmpty() && !state.isScanning) {
        NexoEmptyState(
          icon = Icons.Rounded.Search,
          title = stringResource(R.string.scan_empty_title),
          description = stringResource(R.string.scan_empty_desc),
          modifier = Modifier.padding(top = NexoSpacing.sm),
        )
      } else if (state.profile == null && state.videos.isEmpty() && state.isScanning) {
        Surface(
          modifier = Modifier.fillMaxWidth().padding(top = NexoSpacing.sm),
          shape = RoundedCornerShape(10.dp),
          color = colors.surface,
          border = BorderStroke(1.dp, colors.borderSubtle),
        ) {
          Column(
            modifier = Modifier.padding(NexoSpacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(NexoSpacing.sm),
          ) {
            CircularProgressIndicator(color = colors.primary, strokeWidth = 2.5.dp)
            Text(
              text = state.inputText,
              style = MaterialTheme.typography.labelSmall,
              color = colors.textSecondary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      } else {
        val bottomPad = if (state.selectedIds.isNotEmpty()) 116.dp else 108.dp
        if (viewMode == ViewLayoutMode.LIST) {
          LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = bottomPad),
          ) {
            state.profile?.let { prof ->
              item(key = "profile_header", contentType = "profile") {
                ProfileSummaryCard(
                  profile = prof,
                  videosScanned = state.videos.size,
                  isSaved = isChannelSaved,
                  onSaveChannel = onSaveChannel,
                  onOpenRules = onOpenChannelRules,
                )
              }
            }
            if (state.videos.isNotEmpty()) {
              item(key = "toolbar", contentType = "toolbar") {
                SelectionToolbar(
                  viewMode = viewMode,
                  selectedCount = state.selectedIds.size,
                  qualityChipLabel = resolveToolbarQualityLabel(state, defaultQualityPreset),
                  defaultQualityPreset = defaultQualityPreset,
                  onOpenBatchQualitySheet = onOpenBatchQualitySheet,
                  onSelectAll = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelectAll()
                  },
                  onClearSelection = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClearSelection()
                  },
                  onSkipDownloaded = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSkipDownloaded()
                  },
                  onSelectLatest30 = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelectLatest30()
                  },
                  onCycleViewMode = onCycleViewMode,
                )
              }
            }
            items(
              items = state.videos,
              key = { it.externalId },
              contentType = { "video_list_row" },
            ) { post ->
              val customQuality = state.selectedQualityByPostId[post.externalId]
              val resolvedQuality =
                customQuality
                  ?: VideoQualitySelector.pickByPreset(
                    options = post.qualityOptions,
                    preset = defaultQualityPreset,
                    preferUniversalCodec = state.preferUniversalCodec,
                  )
              VideoListRow(
                post = post,
                isSelected = state.selectedIds.contains(post.externalId),
                isDownloaded = downloadedIds.contains("${post.platform.id}:${post.externalId}") || downloadedIds.contains(post.externalId),
                qualityOption = resolvedQuality,
                isCustomQuality = customQuality != null,
                onOpenQuality = { onOpenQualityPicker(post) },
                onToggle = { onToggleSelect(post.externalId) },
              )
              HorizontalDivider(color = colors.borderSubtle, thickness = 0.5.dp)
            }
          }
        } else {
          val cols = if (viewMode == ViewLayoutMode.GRID_3) 3 else 2
          LazyVerticalGrid(
            columns = GridCells.Fixed(cols),
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = bottomPad),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            state.profile?.let { prof ->
              item(span = { GridItemSpan(cols) }, key = "profile_header", contentType = "profile") {
                ProfileSummaryCard(
                  profile = prof,
                  videosScanned = state.videos.size,
                  isSaved = isChannelSaved,
                  onSaveChannel = onSaveChannel,
                  onOpenRules = onOpenChannelRules,
                )
              }
            }
            if (state.videos.isNotEmpty()) {
              item(span = { GridItemSpan(cols) }, key = "toolbar", contentType = "toolbar") {
                SelectionToolbar(
                  viewMode = viewMode,
                  selectedCount = state.selectedIds.size,
                  qualityChipLabel = resolveToolbarQualityLabel(state, defaultQualityPreset),
                  defaultQualityPreset = defaultQualityPreset,
                  onOpenBatchQualitySheet = onOpenBatchQualitySheet,
                  onSelectAll = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelectAll()
                  },
                  onClearSelection = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClearSelection()
                  },
                  onSkipDownloaded = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSkipDownloaded()
                  },
                  onSelectLatest30 = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelectLatest30()
                  },
                  onCycleViewMode = onCycleViewMode,
                )
              }
            }
            items(
              items = state.videos,
              key = { it.externalId },
              contentType = { "video_grid_card" },
            ) { post ->
              val customQuality = state.selectedQualityByPostId[post.externalId]
              val resolvedQuality =
                customQuality
                  ?: VideoQualitySelector.pickByPreset(
                    options = post.qualityOptions,
                    preset = defaultQualityPreset,
                    preferUniversalCodec = state.preferUniversalCodec,
                  )
              VideoGridCard(
                post = post,
                compact = cols == 3,
                isSelected = state.selectedIds.contains(post.externalId),
                isDownloaded = downloadedIds.contains("${post.platform.id}:${post.externalId}") || downloadedIds.contains(post.externalId),
                qualityOption = resolvedQuality,
                isCustomQuality = customQuality != null,
                onOpenQuality = { onOpenQualityPicker(post) },
                onToggle = { onToggleSelect(post.externalId) },
              )
            }
          }
        }
      }
    }

    // Contextual Floating Action Dock for batch download
    AnimatedVisibility(
      visible = state.selectedIds.isNotEmpty(),
      enter = fadeIn(),
      exit = fadeOut(),
      modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = NexoSpacing.md, vertical = 10.dp),
    ) {
      val selectedVideos = state.videos.filter { state.selectedIds.contains(it.externalId) }
      val singleVideo = selectedVideos.singleOrNull()?.takeIf { it.mediaType == MediaType.VIDEO }
      val totalEstimatedBytes =
        remember(selectedVideos, state.selectedQualityByPostId, defaultQualityPreset, state.preferUniversalCodec) {
          var sum = 0L
          selectedVideos.forEach { post ->
            if (post.mediaType == MediaType.VIDEO) {
              val opt =
                state.selectedQualityByPostId[post.externalId]
                  ?: VideoQualitySelector.pickByPreset(
                    options = post.qualityOptions,
                    preset = defaultQualityPreset,
                    preferUniversalCodec = state.preferUniversalCodec,
                  )
              if (opt != null) {
                sum += opt.effectiveSizeBytes(post.durationSec).first
              }
            }
          }
          sum
        }
      val qualitySummaryText =
        if (singleVideo != null) {
          val resolved =
            state.selectedQualityByPostId[singleVideo.externalId]
              ?: VideoQualitySelector.pickByPreset(
                options = singleVideo.qualityOptions,
                preset = defaultQualityPreset,
                preferUniversalCodec = state.preferUniversalCodec,
              )
          resolved?.shortBadgeText ?: defaultQualityPreset.localizedShortLabel()
        } else {
          val resolvedLabels =
            selectedVideos
              .filter { it.mediaType == MediaType.VIDEO }
              .mapNotNull { post ->
                (state.selectedQualityByPostId[post.externalId]
                  ?: VideoQualitySelector.pickByPreset(
                    options = post.qualityOptions,
                    preset = defaultQualityPreset,
                    preferUniversalCodec = state.preferUniversalCodec,
                  ))?.shortBadgeText
              }
              .distinct()
          val customCount = selectedVideos.count { state.selectedQualityByPostId.containsKey(it.externalId) }
          when {
            resolvedLabels.size == 1 -> resolvedLabels.first()
            customCount > 0 -> stringResource(R.string.quality_custom_count_short, customCount)
            else -> stringResource(R.string.quality_per_video_chip)
          }
        }

      Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.surfaceElevated,
        border = BorderStroke(1.dp, colors.borderSubtle),
        shadowElevation = 6.dp,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(6.dp),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Surface(
            onClick = {
              haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              onClearSelection()
            },
            shape = RoundedCornerShape(10.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.borderSubtle),
            modifier = Modifier.height(48.dp).testTag("chip_clear_selection"),
          ) {
            Box(modifier = Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
              Icon(
                imageVector = Icons.Rounded.Deselect,
                contentDescription = stringResource(R.string.scan_clear_selection, state.selectedIds.size),
                tint = colors.errorCoral,
                modifier = Modifier.size(18.dp),
              )
            }
          }

          if (selectedVideos.any { it.mediaType == MediaType.VIDEO }) {
            Surface(
              onClick = {
                if (singleVideo != null) onOpenQualityPicker(singleVideo)
                else onOpenBatchQualitySheet()
              },
              shape = RoundedCornerShape(10.dp),
              color = colors.surface,
              border = BorderStroke(1.dp, colors.borderSubtle),
              modifier = Modifier.height(48.dp).testTag("batch_quality_btn"),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.HighQuality,
                  contentDescription = stringResource(R.string.quality_sheet_title),
                  tint = defaultQualityPreset.accentColor(),
                  modifier = Modifier.size(16.dp),
                )
                Column(verticalArrangement = Arrangement.Center) {
                  Text(
                    text = qualitySummaryText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary,
                    maxLines = 1,
                  )
                  if (totalEstimatedBytes > 0L) {
                    Text(
                      text = stringResource(R.string.quality_est_size_prefix, formatFileBytes(totalEstimatedBytes)),
                      style = MaterialTheme.typography.labelSmall,
                      color = colors.textMuted,
                      maxLines = 1,
                    )
                  }
                }
              }
            }
          }

          Button(
            onClick = {
              haptic.performHapticFeedback(HapticFeedbackType.LongPress)
              onDownloadSelected()
            },
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
            modifier = Modifier.weight(1f).height(48.dp).testTag("download_selected_cta"),
          ) {
            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(
              text = stringResource(R.string.scan_download_selected, state.selectedIds.size),
              style = MaterialTheme.typography.labelLarge,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun ProfileSummaryCard(
  profile: ProfileSummary,
  videosScanned: Int,
  isSaved: Boolean,
  onSaveChannel: () -> Unit,
  onOpenRules: () -> Unit,
) {
  val colors = NexoTheme.colors
  Surface(
    modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
    shape = RoundedCornerShape(10.dp),
    color = colors.surface,
    border = BorderStroke(1.dp, colors.borderSubtle),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      AsyncImage(
        model = profile.avatarUrl,
        contentDescription = profile.displayName,
        contentScale = ContentScale.Crop,
        modifier = Modifier.size(44.dp).clip(CircleShape).background(colors.surfaceVariant),
      )
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(
            text = profile.displayName,
            style = MaterialTheme.typography.titleSmall,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          if (profile.verified) {
            Icon(
              imageVector = Icons.Rounded.Verified,
              contentDescription = null,
              tint = colors.infoCyan,
              modifier = Modifier.size(14.dp),
            )
          }
        }
        Text(
          text = "@${profile.handle} · ${formatCompactCount(profile.followerCount)} · $videosScanned",
          style = MaterialTheme.typography.labelSmall,
          color = colors.textSecondary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Surface(
        onClick = onSaveChannel,
        shape = RoundedCornerShape(6.dp),
        color = if (isSaved) colors.successEmerald.copy(alpha = 0.14f) else colors.primary.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, if (isSaved) colors.successEmerald else colors.primary),
        modifier = Modifier.minimumInteractiveComponentSize().testTag("save_channel_btn"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Icon(
            imageVector = if (isSaved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
            contentDescription = null,
            tint = if (isSaved) colors.successEmerald else colors.primary,
            modifier = Modifier.size(15.dp),
          )
          Text(
            text = stringResource(if (isSaved) R.string.scan_channel_saved else R.string.scan_save_channel),
            style = MaterialTheme.typography.labelSmall,
            color = if (isSaved) colors.successEmerald else colors.textPrimary,
          )
        }
      }
      Surface(
        onClick = onOpenRules,
        shape = RoundedCornerShape(6.dp),
        color = colors.background,
        border = BorderStroke(1.dp, colors.borderSubtle),
        modifier = Modifier.minimumInteractiveComponentSize().testTag("scanner_channel_rules_btn"),
      ) {
        Icon(
          imageVector = Icons.Rounded.Tune,
          contentDescription = stringResource(R.string.scan_channel_rules),
          tint = colors.textSecondary,
          modifier = Modifier.padding(8.dp).size(16.dp),
        )
      }
    }
  }
}

@Composable
private fun resolveToolbarQualityLabel(
  state: com.example.ui.ScannerUiState,
  defaultQualityPreset: VideoQualityPreset,
): String {
  val selectedVideos =
    state.videos.filter { state.selectedIds.contains(it.externalId) && it.mediaType == MediaType.VIDEO }
  if (selectedVideos.isNotEmpty()) {
    val customCount = selectedVideos.count { state.selectedQualityByPostId.containsKey(it.externalId) }
    val resolvedBadges =
      selectedVideos
        .mapNotNull { post ->
          (state.selectedQualityByPostId[post.externalId]
            ?: VideoQualitySelector.pickByPreset(
              options = post.qualityOptions,
              preset = defaultQualityPreset,
              preferUniversalCodec = state.preferUniversalCodec,
            ))?.shortBadgeText
        }
        .distinct()
    return when {
      resolvedBadges.size == 1 -> resolvedBadges.first()
      customCount > 0 -> stringResource(R.string.quality_custom_count_short, customCount)
      else -> stringResource(R.string.quality_per_video_chip)
    }
  }
  return defaultQualityPreset.localizedShortLabel()
}

@Composable
private fun SelectionToolbar(
  viewMode: ViewLayoutMode,
  selectedCount: Int,
  qualityChipLabel: String,
  defaultQualityPreset: VideoQualityPreset = VideoQualityPreset.BEST_AVAILABLE,
  onOpenBatchQualitySheet: () -> Unit = {},
  onSelectAll: () -> Unit,
  onClearSelection: () -> Unit,
  onSkipDownloaded: () -> Unit,
  onSelectLatest30: () -> Unit,
  onCycleViewMode: () -> Unit,
) {
  val colors = NexoTheme.colors
  val presetAccent = defaultQualityPreset.accentColor()
  Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Row(
      modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      SwissToolChip(
        label = "$qualityChipLabel ▾",
        icon = Icons.Rounded.HighQuality,
        tint = presetAccent,
        highlighted = true,
        onClick = onOpenBatchQualitySheet,
        modifier = Modifier.testTag("toolbar_quality_preset_btn"),
      )
      SwissToolChip(
        label = stringResource(R.string.scan_select_all),
        icon = Icons.Rounded.CheckCircle,
        tint = colors.textPrimary,
        highlighted = selectedCount > 0,
        onClick = onSelectAll,
        modifier = Modifier.testTag("chip_select_all"),
      )
      SwissToolChip(
        label = stringResource(R.string.scan_skip_downloaded),
        icon = Icons.Rounded.FilterAltOff,
        tint = colors.textSecondary,
        highlighted = false,
        onClick = onSkipDownloaded,
        modifier = Modifier.testTag("chip_skip_downloaded"),
      )
      SwissToolChip(
        label = stringResource(R.string.scan_select_latest_30),
        icon = Icons.Rounded.Star,
        tint = colors.warningAmber,
        highlighted = false,
        onClick = onSelectLatest30,
        modifier = Modifier.testTag("chip_select_30"),
      )
      if (selectedCount > 0) {
        SwissToolChip(
          label = stringResource(R.string.scan_clear_selection, selectedCount),
          icon = Icons.Rounded.Close,
          tint = colors.errorCoral,
          highlighted = false,
          onClick = onClearSelection,
        )
      }
    }

    Spacer(Modifier.width(6.dp))
    val modeIcon =
      when (viewMode) {
        ViewLayoutMode.GRID_2 -> Icons.Rounded.GridView
        ViewLayoutMode.GRID_3 -> Icons.Rounded.ViewComfy
        ViewLayoutMode.LIST -> Icons.Rounded.ViewAgenda
      }
    Surface(
      onClick = onCycleViewMode,
      shape = RoundedCornerShape(6.dp),
      color = colors.surface,
      border = BorderStroke(1.dp, colors.borderSubtle),
      modifier = Modifier.minimumInteractiveComponentSize().size(36.dp).testTag("toggle_view_mode_btn"),
    ) {
      Icon(
        imageVector = modeIcon,
        contentDescription = stringResource(R.string.view_mode_grid2),
        tint = colors.textPrimary,
        modifier = Modifier.padding(8.dp).size(18.dp),
      )
    }
  }
}

@Composable
private fun SwissToolChip(
  label: String,
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  tint: Color,
  highlighted: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = NexoTheme.colors
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(6.dp),
    color = if (highlighted) colors.surfaceElevated else colors.surface,
    border = BorderStroke(1.dp, if (highlighted) tint.copy(alpha = 0.55f) else colors.borderSubtle),
    modifier = modifier.height(34.dp),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp))
      Text(text = label, style = MaterialTheme.typography.labelSmall, color = colors.textPrimary, maxLines = 1)
    }
  }
}

@Composable
private fun VideoGridCard(
  post: MediaPost,
  compact: Boolean,
  isSelected: Boolean,
  isDownloaded: Boolean,
  qualityOption: VideoQualityOption?,
  isCustomQuality: Boolean,
  onOpenQuality: () -> Unit,
  onToggle: () -> Unit,
) {
  val colors = NexoTheme.colors
  Surface(
    modifier =
      Modifier
        .fillMaxWidth()
        .aspectRatio(0.75f)
        .clickable(onClick = onToggle)
        .testTag("video_card_${post.externalId}"),
    shape = RoundedCornerShape(6.dp),
    color = colors.surface,
    border =
      BorderStroke(
        width = if (isSelected) 2.dp else 0.5.dp,
        color = if (isSelected) colors.primary else colors.borderSubtle,
      ),
  ) {
    Box(modifier = Modifier.fillMaxSize()) {
      AsyncImage(
        model = post.thumbnailUrl,
        contentDescription = post.title,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
      )
      Box(
        modifier =
          Modifier
            .fillMaxSize()
            .background(
              Brush.verticalGradient(
                0f to Color.Transparent,
                0.6f to Color.Transparent,
                1f to Color.Black.copy(alpha = 0.78f),
              )
            )
      )

      if (post.mediaType == MediaType.VIDEO) {
        val badgeText = qualityOption?.shortBadgeText ?: stringResource(R.string.quality_choose_short)
        val badgeColor =
          when {
            qualityOption?.isUltraHd == true -> colors.primary
            qualityOption?.is2kOrHigher == true || qualityOption?.isHighFps == true -> colors.infoCyan
            isCustomQuality -> colors.primary
            else -> Color.Black.copy(alpha = 0.75f)
          }
        val textColor =
          if (qualityOption?.is2kOrHigher == true || qualityOption?.isHighFps == true) Color.Black
          else Color.White
        Surface(
          onClick = onOpenQuality,
          shape = RoundedCornerShape(4.dp),
          color = badgeColor,
          border =
            BorderStroke(
              width = 1.dp,
              color = Color.White.copy(alpha = if (isCustomQuality) 0.75f else 0.25f),
            ),
          modifier =
            Modifier
              .align(Alignment.TopStart)
              .padding(5.dp)
              .testTag("video_quality_btn_${post.externalId}"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = if (compact) 4.dp else 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
          ) {
            if (isCustomQuality) {
              Icon(
                imageVector = Icons.Rounded.Tune,
                contentDescription = null,
                tint = textColor,
                modifier = Modifier.size(10.dp),
              )
            }
            Text(
              text = "$badgeText ▾",
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.Bold,
              color = textColor,
              maxLines = 1,
            )
          }
        }
      }

      Surface(
        modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(22.dp),
        shape = RoundedCornerShape(4.dp),
        color = if (isSelected) colors.primary else Color.Black.copy(alpha = 0.55f),
        border = BorderStroke(1.5.dp, if (isSelected) colors.primary else Color.White.copy(alpha = 0.85f)),
      ) {
        if (isSelected) {
          Icon(
            imageVector = Icons.Rounded.Check,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.padding(2.dp),
          )
        }
      }

      if (isDownloaded) {
        StatusPillBadge(
          text = stringResource(R.string.scan_downloaded_badge),
          tint = colors.successEmerald,
          modifier = Modifier.align(Alignment.BottomEnd).padding(end = 5.dp, bottom = if (compact) 22.dp else 26.dp),
        )
      }

      Row(
        modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 6.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Surface(
          shape = RoundedCornerShape(3.dp),
          color = Color.Black.copy(alpha = 0.7f),
        ) {
          Text(
            text =
              if (post.mediaType == MediaType.PHOTO_SLIDE) "PHOTO"
              else formatDurationSec(post.durationSec),
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
          )
        }
        if (!compact) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Icon(Icons.Rounded.Visibility, contentDescription = null, tint = Color.White, modifier = Modifier.size(11.dp))
            Text(
              text = formatCompactCount(post.viewCount),
              style = MaterialTheme.typography.labelSmall,
              color = Color.White,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun VideoListRow(
  post: MediaPost,
  isSelected: Boolean,
  isDownloaded: Boolean,
  qualityOption: VideoQualityOption?,
  isCustomQuality: Boolean,
  onOpenQuality: () -> Unit,
  onToggle: () -> Unit,
) {
  val colors = NexoTheme.colors
  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .background(if (isSelected) colors.primary.copy(alpha = 0.08f) else colors.background)
        .clickable(onClick = onToggle)
        .padding(vertical = 8.dp, horizontal = 4.dp)
        .testTag("video_list_${post.externalId}"),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    AsyncImage(
      model = post.thumbnailUrl,
      contentDescription = post.title,
      contentScale = ContentScale.Crop,
      modifier = Modifier.size(width = 52.dp, height = 66.dp).clip(RoundedCornerShape(6.dp)),
    )
    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Text(
        text = post.title,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.SemiBold,
        color = colors.textPrimary,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
          text = "${formatDurationSec(post.durationSec)} · ${formatCompactCount(post.viewCount)}",
          style = MaterialTheme.typography.labelSmall,
          color = colors.textSecondary,
        )
        if (post.mediaType == MediaType.VIDEO) {
          val badgeText = qualityOption?.shortBadgeText ?: stringResource(R.string.quality_choose_short)
          val tint = if (isCustomQuality) colors.primary else qualityAccentColor(qualityOption)
          Surface(
            onClick = onOpenQuality,
            shape = RoundedCornerShape(4.dp),
            color = tint.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, tint.copy(alpha = 0.45f)),
            modifier = Modifier.testTag("video_quality_btn_${post.externalId}"),
          ) {
            Text(
              text = "$badgeText ▾",
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.Bold,
              color = tint,
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            )
          }
          val sizeText = formatEffectiveSizeText(qualityOption, post.durationSec)
          if (!sizeText.isNullOrBlank()) {
            Text(
              text = sizeText,
              style = MaterialTheme.typography.labelSmall,
              color = colors.textMuted,
              maxLines = 1,
            )
          }
        }
        if (isDownloaded) {
          StatusPillBadge(text = stringResource(R.string.scan_downloaded_badge), tint = colors.successEmerald)
        }
      }
    }
    Surface(
      modifier = Modifier.size(22.dp),
      shape = RoundedCornerShape(4.dp),
      color = if (isSelected) colors.primary else colors.surface,
      border = BorderStroke(1.5.dp, if (isSelected) colors.primary else colors.borderSubtle),
    ) {
      if (isSelected) {
        Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.padding(2.dp))
      }
    }
  }
}
