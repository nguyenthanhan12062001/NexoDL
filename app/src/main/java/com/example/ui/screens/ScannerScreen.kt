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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FilterAltOff
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.ViewComfy
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
  onOpenSettings: () -> Unit,
  onReportSearchBounds: (Rect) -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = NexoTheme.colors
  val context = LocalContext.current
  val focusManager = LocalFocusManager.current
  val haptic = LocalHapticFeedback.current

  Box(modifier = modifier.fillMaxSize()) {
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = NexoSpacing.md)) {
      // Top Header
      Row(
        modifier = Modifier.fillMaxWidth().padding(top = NexoSpacing.md, bottom = NexoSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          modifier = Modifier.weight(1f),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.4f)),
            modifier = Modifier.size(46.dp),
          ) {
            Image(
              painter = painterResource(id = R.drawable.nexodl_icon_fg_1796484057980),
              contentDescription = stringResource(R.string.app_name),
              modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp)),
            )
          }
          Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
              text = stringResource(R.string.app_name),
              style = MaterialTheme.typography.headlineMedium,
              color = colors.textPrimary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = stringResource(R.string.app_tagline),
              style = MaterialTheme.typography.bodyMedium,
              color = colors.textSecondary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        Spacer(Modifier.width(8.dp))
        Surface(
          onClick = onOpenSettings,
          shape = RoundedCornerShape(12.dp),
          color = colors.surface,
          border = BorderStroke(1.dp, colors.borderSubtle),
          modifier = Modifier.minimumInteractiveComponentSize().size(44.dp).testTag("scanner_settings_btn"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Settings,
            contentDescription = stringResource(R.string.settings_title),
            tint = colors.textSecondary,
            modifier = Modifier.padding(10.dp),
          )
        }
      }

      Spacer(Modifier.height(NexoSpacing.xs))

      AnimatedVisibility(visible = !clipboardSuggestion.isNullOrBlank()) {
        Surface(
          modifier =
            Modifier
              .fillMaxWidth()
              .padding(bottom = NexoSpacing.xs)
              .testTag("clipboard_suggestion_banner"),
          shape = RoundedCornerShape(14.dp),
          color = colors.primary.copy(alpha = 0.14f),
          border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.55f)),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.ContentPaste,
              contentDescription = null,
              tint = colors.primaryGlow,
              modifier = Modifier.size(18.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = stringResource(R.string.clipboard_detected_title),
                style = MaterialTheme.typography.labelSmall,
                color = colors.primaryGlow,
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
              shape = RoundedCornerShape(10.dp),
              contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
              colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
              modifier = Modifier.testTag("clipboard_scan_now_btn"),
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

      // Input & Scan Control Card
      Surface(
        modifier =
          Modifier
            .fillMaxWidth()
            .onGloballyPositioned { onReportSearchBounds(it.boundsInRoot()) },
        shape = RoundedCornerShape(18.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.borderSubtle),
      ) {
        Column(modifier = Modifier.padding(NexoSpacing.sm)) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = stringResource(R.string.scan_platform_label),
              style = MaterialTheme.typography.labelMedium,
              color = colors.textSecondary,
            )
            PlatformType.entries.filter { it.isSupported }.forEach { platform ->
              val selected = state.selectedPlatform == platform
              FilterChip(
                selected = selected,
                onClick = { onSelectPlatform(platform) },
                label = {
                  Text(
                    text = platform.displayName,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                  )
                },
                colors =
                  FilterChipDefaults.filterChipColors(
                    selectedContainerColor =
                      if (platform == PlatformType.DOUYIN) colors.warningAmber.copy(alpha = 0.22f)
                      else colors.primary.copy(alpha = 0.24f),
                    selectedLabelColor =
                      if (platform == PlatformType.DOUYIN) colors.warningAmber
                      else colors.primaryGlow,
                    containerColor = colors.background,
                    labelColor = colors.textSecondary,
                  ),
                border =
                  FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = selected,
                    borderColor = colors.borderSubtle,
                    selectedBorderColor =
                      if (platform == PlatformType.DOUYIN) colors.warningAmber else colors.primary,
                  ),
                modifier = Modifier.testTag("scan_platform_${platform.id}"),
              )
            }
          }

          val hintRes =
            if (state.selectedPlatform == PlatformType.DOUYIN) R.string.scan_input_hint_douyin
            else R.string.scan_input_hint_tiktok

          OutlinedTextField(
            value = state.inputText,
            onValueChange = onInputChange,
            placeholder = {
              Text(
                text = stringResource(hintRes),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textMuted,
              )
            },
            leadingIcon = {
              Icon(Icons.Rounded.Link, contentDescription = null, tint = colors.textSecondary)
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
            shape = RoundedCornerShape(14.dp),
            colors =
              OutlinedTextFieldDefaults.colors(
                focusedContainerColor = colors.background,
                unfocusedContainerColor = colors.background,
                focusedBorderColor = colors.primary,
                unfocusedBorderColor = colors.borderSubtle,
                focusedTextColor = colors.textPrimary,
                unfocusedTextColor = colors.textPrimary,
              ),
            modifier = Modifier.fillMaxWidth().testTag("scan_url_input"),
          )

          Spacer(Modifier.height(NexoSpacing.xs))

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(NexoSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            OutlinedButton(
              onClick = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                val clipText = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                if (clipText.isNotBlank()) onInputChange(clipText.trim())
              },
              shape = RoundedCornerShape(14.dp),
              border = BorderStroke(1.dp, colors.borderSubtle),
              modifier = Modifier.weight(0.44f).height(48.dp).testTag("scan_paste_btn"),
            ) {
              Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(6.dp))
              Text(stringResource(R.string.scan_paste), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }

            var modeMenuOpen by remember { mutableStateOf(false) }
            Box(modifier = Modifier.weight(0.56f)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
              ) {
                Button(
                  onClick = {
                    focusManager.clearFocus()
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onStartScan()
                  },
                  enabled = state.inputText.isNotBlank(),
                  shape = RoundedCornerShape(topStart = 14.dp, bottomStart = 14.dp, topEnd = 4.dp, bottomEnd = 4.dp),
                  colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
                  modifier = Modifier.weight(1f).height(48.dp).testTag("scan_start_btn"),
                ) {
                  Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(Modifier.width(6.dp))
                  Text(
                    text =
                      "${stringResource(R.string.scan_start)} • ${
                        if (state.scanMode == ScanMode.LATEST_30) "30" else "All"
                      }",
                    maxLines = 1,
                  )
                }
                Button(
                  onClick = { modeMenuOpen = true },
                  shape = RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp, topEnd = 14.dp, bottomEnd = 14.dp),
                  colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
                  contentPadding = PaddingValues(horizontal = 10.dp),
                  modifier = Modifier.height(48.dp).testTag("scan_mode_dropdown_btn"),
                ) {
                  Icon(
                    Icons.Rounded.ExpandMore,
                    contentDescription = stringResource(R.string.scan_mode_all),
                  )
                }
              }

              DropdownMenu(
                expanded = modeMenuOpen,
                onDismissRequest = { modeMenuOpen = false },
                containerColor = colors.surfaceElevated,
              ) {
                DropdownMenuItem(
                  text = { Text(stringResource(R.string.scan_mode_latest_30), color = colors.textPrimary) },
                  onClick = {
                    onScanModeChange(ScanMode.LATEST_30)
                    modeMenuOpen = false
                  },
                )
                DropdownMenuItem(
                  text = { Text(stringResource(R.string.scan_mode_all), color = colors.textPrimary) },
                  onClick = {
                    onScanModeChange(ScanMode.ALL)
                    modeMenuOpen = false
                  },
                )
              }
            }
          }

          if (!state.errorMessage.isNullOrBlank()) {
            Spacer(Modifier.height(NexoSpacing.xs))
            Text(
              text = state.errorMessage,
              style = MaterialTheme.typography.bodyMedium,
              color = colors.errorCoral,
            )
          }
        }
      }

      Spacer(Modifier.height(NexoSpacing.sm))

      if (state.profile == null && state.videos.isEmpty() && !state.isScanning) {
        NexoEmptyState(
          icon = Icons.Rounded.Search,
          title = stringResource(R.string.scan_empty_title),
          description = stringResource(R.string.scan_empty_desc),
          modifier = Modifier.padding(top = NexoSpacing.md),
        )
      } else if (state.profile == null && state.videos.isEmpty() && state.isScanning) {
        Surface(
          modifier = Modifier.fillMaxWidth().padding(top = NexoSpacing.md),
          shape = RoundedCornerShape(20.dp),
          color = colors.surface,
          border = BorderStroke(1.dp, colors.borderSubtle),
        ) {
          Column(
            modifier = Modifier.padding(NexoSpacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(NexoSpacing.sm),
          ) {
            CircularProgressIndicator(color = colors.primaryGlow)
            Text(
              text = state.inputText,
              style = MaterialTheme.typography.titleMedium,
              color = colors.textPrimary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      } else {
        // Content Area: supports 2-Col Grid, 3-Col Grid, and List View
        val bottomPad = if (state.selectedIds.isNotEmpty()) 96.dp else 20.dp
        if (viewMode == ViewLayoutMode.LIST) {
          LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = bottomPad),
            verticalArrangement = Arrangement.spacedBy(NexoSpacing.xs),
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
                customQuality ?: VideoQualitySelector.pickByPreset(post.qualityOptions, defaultQualityPreset)
              VideoListRow(
                post = post,
                isSelected = state.selectedIds.contains(post.externalId),
                isDownloaded = downloadedIds.contains("${post.platform.id}:${post.externalId}") || downloadedIds.contains(post.externalId),
                qualityOption = resolvedQuality,
                isCustomQuality = customQuality != null,
                onOpenQuality = { onOpenQualityPicker(post) },
                onToggle = { onToggleSelect(post.externalId) },
              )
            }
          }
        } else {
          val cols = if (viewMode == ViewLayoutMode.GRID_3) 3 else 2
          LazyVerticalGrid(
            columns = GridCells.Fixed(cols),
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = bottomPad),
            horizontalArrangement = Arrangement.spacedBy(NexoSpacing.xs),
            verticalArrangement = Arrangement.spacedBy(NexoSpacing.xs),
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
                customQuality ?: VideoQualitySelector.pickByPreset(post.qualityOptions, defaultQualityPreset)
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

    // Sticky CTA for batch download + per-video/batch quality selector
    AnimatedVisibility(
      visible = state.selectedIds.isNotEmpty(),
      enter = fadeIn(),
      exit = fadeOut(),
      modifier = Modifier.align(Alignment.BottomCenter).padding(NexoSpacing.md),
    ) {
      val selectedVideos = state.videos.filter { state.selectedIds.contains(it.externalId) }
      val singleVideo = selectedVideos.singleOrNull()?.takeIf { it.mediaType == MediaType.VIDEO }
      val totalEstimatedBytes =
        remember(selectedVideos, state.selectedQualityByPostId, defaultQualityPreset) {
          var sum = 0L
          selectedVideos.forEach { post ->
            if (post.mediaType == MediaType.VIDEO) {
              val opt =
                state.selectedQualityByPostId[post.externalId]
                  ?: VideoQualitySelector.pickByPreset(post.qualityOptions, defaultQualityPreset)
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
              ?: VideoQualitySelector.pickByPreset(singleVideo.qualityOptions, defaultQualityPreset)
          resolved?.shortBadgeText ?: defaultQualityPreset.localizedShortLabel()
        } else {
          val customCount = selectedVideos.count { state.selectedQualityByPostId.containsKey(it.externalId) }
          if (customCount > 0) {
            stringResource(R.string.quality_custom_count_short, customCount)
          } else {
            defaultQualityPreset.localizedShortLabel()
          }
        }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (selectedVideos.any { it.mediaType == MediaType.VIDEO }) {
          Surface(
            onClick = {
              if (singleVideo != null) onOpenQualityPicker(singleVideo)
              else onOpenBatchQualitySheet()
            },
            shape = RoundedCornerShape(16.dp),
            color = colors.surfaceElevated,
            border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.55f)),
            modifier = Modifier.height(52.dp).testTag("batch_quality_btn"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.HighQuality,
                contentDescription = stringResource(R.string.quality_sheet_title),
                tint = defaultQualityPreset.accentColor(),
                modifier = Modifier.size(18.dp),
              )
              Column(verticalArrangement = Arrangement.Center) {
                Text(
                  text = qualitySummaryText,
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = FontWeight.SemiBold,
                  color = colors.textPrimary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                if (totalEstimatedBytes > 0L) {
                  Text(
                    text = stringResource(R.string.quality_est_size_prefix, formatFileBytes(totalEstimatedBytes)),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.infoCyan,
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
          shape = RoundedCornerShape(16.dp),
          colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
          modifier = Modifier.weight(1f).height(52.dp).testTag("download_selected_cta"),
        ) {
          Icon(Icons.Rounded.Download, contentDescription = null)
          Spacer(Modifier.width(8.dp))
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
    modifier = Modifier.fillMaxWidth().padding(bottom = NexoSpacing.xs),
    shape = RoundedCornerShape(18.dp),
    color = colors.surface,
    border = BorderStroke(1.dp, colors.borderSubtle),
  ) {
    Column(modifier = Modifier.padding(NexoSpacing.sm)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NexoSpacing.sm),
      ) {
        AsyncImage(
          model = profile.avatarUrl,
          contentDescription = profile.displayName,
          contentScale = ContentScale.Crop,
          modifier = Modifier.size(54.dp).clip(CircleShape).background(colors.surfaceVariant),
        )
        Column(modifier = Modifier.weight(1f)) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
              text = profile.displayName,
              style = MaterialTheme.typography.titleMedium,
              color = colors.textPrimary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            if (profile.verified) {
              Icon(
                imageVector = Icons.Rounded.Verified,
                contentDescription = null,
                tint = colors.infoCyan,
                modifier = Modifier.size(16.dp),
              )
            }
          }
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            StatusPillBadge(
              text = profile.platform.displayName,
              tint = if (profile.platform == PlatformType.DOUYIN) colors.warningAmber else colors.infoCyan,
            )
            Text(
              text = "@${profile.handle}",
              style = MaterialTheme.typography.bodyMedium,
              color = colors.textSecondary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        Surface(
          onClick = onSaveChannel,
          shape = RoundedCornerShape(12.dp),
          color = if (isSaved) colors.successEmerald.copy(alpha = 0.18f) else colors.primary.copy(alpha = 0.18f),
          border = BorderStroke(1.dp, if (isSaved) colors.successEmerald else colors.primary),
          modifier = Modifier.minimumInteractiveComponentSize().testTag("save_channel_btn"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Icon(
              imageVector = if (isSaved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
              contentDescription = null,
              tint = if (isSaved) colors.successEmerald else colors.primaryGlow,
              modifier = Modifier.size(16.dp),
            )
            Text(
              text = stringResource(if (isSaved) R.string.scan_channel_saved else R.string.scan_save_channel),
              style = MaterialTheme.typography.labelSmall,
              color = if (isSaved) colors.successEmerald else colors.textPrimary,
            )
          }
        }
      }

      Spacer(Modifier.height(NexoSpacing.xs))

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(horizontalArrangement = Arrangement.spacedBy(NexoSpacing.md)) {
          Column {
            Text(formatCompactCount(profile.followerCount), style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
            Text(stringResource(R.string.scan_followers), style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
          }
          Column {
            Text("$videosScanned", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
            Text(stringResource(R.string.scan_videos_found), style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
          }
        }
        OutlinedButton(
          onClick = onOpenRules,
          shape = RoundedCornerShape(12.dp),
          border = BorderStroke(1.dp, colors.borderSubtle),
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
          modifier = Modifier.testTag("scanner_channel_rules_btn"),
        ) {
          Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(6.dp))
          Text(stringResource(R.string.scan_channel_rules), style = MaterialTheme.typography.labelSmall)
        }
      }
    }
  }
}

@Composable
private fun SelectionToolbar(
  viewMode: ViewLayoutMode,
  selectedCount: Int,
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
    ) {
      if (selectedCount > 0) {
        FilterChip(
          selected = true,
          onClick = onClearSelection,
          label = { Text(stringResource(R.string.scan_clear_selection, selectedCount), style = MaterialTheme.typography.labelSmall) },
          leadingIcon = { Icon(Icons.Rounded.Deselect, contentDescription = null, modifier = Modifier.size(16.dp), tint = colors.onPrimary) },
          colors = FilterChipDefaults.filterChipColors(selectedContainerColor = colors.errorCoral, selectedLabelColor = colors.onPrimary),
          modifier = Modifier.testTag("chip_clear_selection"),
        )
      }
      FilterChip(
        selected = true,
        onClick = onOpenBatchQualitySheet,
        label = {
          Text(
            text = "${defaultQualityPreset.localizedShortLabel()} ▾",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
          )
        },
        leadingIcon = {
          Icon(
            imageVector = Icons.Rounded.HighQuality,
            contentDescription = stringResource(R.string.quality_preset_title),
            tint = presetAccent,
            modifier = Modifier.size(16.dp),
          )
        },
        colors =
          FilterChipDefaults.filterChipColors(
            selectedContainerColor = presetAccent.copy(alpha = 0.16f),
            selectedLabelColor = colors.textPrimary,
          ),
        border =
          FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = true,
            selectedBorderColor = presetAccent.copy(alpha = 0.55f),
            borderColor = colors.borderSubtle,
          ),
        modifier = Modifier.testTag("toolbar_quality_preset_btn"),
      )
      FilterChip(
        selected = false,
        onClick = onSelectAll,
        label = { Text(stringResource(R.string.scan_select_all), style = MaterialTheme.typography.labelSmall) },
        leadingIcon = { Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp), tint = colors.successEmerald) },
        colors = FilterChipDefaults.filterChipColors(containerColor = colors.surface, labelColor = colors.textPrimary),
        modifier = Modifier.testTag("chip_select_all"),
      )
      FilterChip(
        selected = false,
        onClick = onSkipDownloaded,
        label = { Text(stringResource(R.string.scan_skip_downloaded), style = MaterialTheme.typography.labelSmall) },
        leadingIcon = { Icon(Icons.Rounded.FilterAltOff, contentDescription = null, modifier = Modifier.size(16.dp), tint = colors.primaryGlow) },
        colors = FilterChipDefaults.filterChipColors(containerColor = colors.surface, labelColor = colors.textPrimary),
        modifier = Modifier.testTag("chip_skip_downloaded"),
      )
      FilterChip(
        selected = false,
        onClick = onSelectLatest30,
        label = { Text(stringResource(R.string.scan_select_latest_30), style = MaterialTheme.typography.labelSmall) },
        leadingIcon = { Icon(Icons.Rounded.Star, contentDescription = null, modifier = Modifier.size(16.dp), tint = colors.warningAmber) },
        colors = FilterChipDefaults.filterChipColors(containerColor = colors.surface, labelColor = colors.textPrimary),
        modifier = Modifier.testTag("chip_select_30"),
      )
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
      shape = RoundedCornerShape(10.dp),
      color = colors.surfaceElevated,
      border = BorderStroke(1.dp, colors.borderSubtle),
      modifier = Modifier.minimumInteractiveComponentSize().testTag("toggle_view_mode_btn"),
    ) {
      Icon(
        imageVector = modeIcon,
        contentDescription = stringResource(R.string.view_mode_grid2),
        tint = colors.primaryGlow,
        modifier = Modifier.padding(10.dp).size(20.dp),
      )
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
    shape = RoundedCornerShape(16.dp),
    color = colors.surface,
    border =
      BorderStroke(
        width = if (isSelected) 2.dp else 1.dp,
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
                0.55f to Color.Transparent,
                1f to Color.Black.copy(alpha = 0.78f),
              )
            )
      )

      if (post.mediaType == MediaType.VIDEO) {
        val badgeText = qualityOption?.shortBadgeText ?: stringResource(R.string.quality_choose_short)
        val badgeColor =
          when {
            qualityOption?.isUltraHd == true -> colors.warningAmber
            qualityOption?.is2kOrHigher == true || qualityOption?.isHighFps == true -> colors.infoCyan
            isCustomQuality -> colors.primary
            else -> Color.Black.copy(alpha = 0.72f)
          }
        val textColor =
          if (qualityOption?.isUltraHd == true || qualityOption?.is2kOrHigher == true || qualityOption?.isHighFps == true) {
            Color.Black
          } else {
            Color.White
          }
        Surface(
          onClick = onOpenQuality,
          shape = RoundedCornerShape(8.dp),
          color = badgeColor,
          border =
            BorderStroke(
              width = if (isCustomQuality) 1.5.dp else 1.dp,
              color = if (isCustomQuality) colors.primaryGlow else Color.White.copy(alpha = 0.35f),
            ),
          modifier =
            Modifier
              .align(Alignment.TopStart)
              .padding(6.dp)
              .testTag("video_quality_btn_${post.externalId}"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = if (compact) 5.dp else 7.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
          ) {
            if (isCustomQuality) {
              Icon(
                imageVector = Icons.Rounded.Tune,
                contentDescription = null,
                tint = textColor,
                modifier = Modifier.size(11.dp),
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

      // Single clean top-right checkbox (corrected from double box in mockup)
      Surface(
        modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(24.dp),
        shape = RoundedCornerShape(7.dp),
        color = if (isSelected) colors.primary else Color.Black.copy(alpha = 0.55f),
        border = BorderStroke(1.5.dp, if (isSelected) colors.primary else Color.White.copy(alpha = 0.85f)),
      ) {
        if (isSelected) {
          Icon(
            imageVector = Icons.Rounded.Check,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.padding(3.dp),
          )
        }
      }

      if (isDownloaded) {
        StatusPillBadge(
          text = stringResource(R.string.scan_downloaded_badge),
          tint = colors.successEmerald,
          modifier = Modifier.align(Alignment.BottomEnd).padding(end = 6.dp, bottom = if (compact) 24.dp else 28.dp),
        )
      }

      Row(
        modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Surface(
          shape = RoundedCornerShape(6.dp),
          color = Color.Black.copy(alpha = 0.6f),
        ) {
          Text(
            text =
              if (post.mediaType == MediaType.PHOTO_SLIDE) "PHOTO"
              else formatDurationSec(post.durationSec),
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
          )
        }
        if (!compact) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Icon(Icons.Rounded.Visibility, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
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
  Surface(
    modifier =
      Modifier
        .fillMaxWidth()
        .clickable(onClick = onToggle)
        .testTag("video_list_${post.externalId}"),
    shape = RoundedCornerShape(14.dp),
    color = colors.surface,
    border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, if (isSelected) colors.primary else colors.borderSubtle),
  ) {
    Row(
      modifier = Modifier.padding(NexoSpacing.xs),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(NexoSpacing.sm),
    ) {
      AsyncImage(
        model = post.thumbnailUrl,
        contentDescription = post.title,
        contentScale = ContentScale.Crop,
        modifier = Modifier.size(width = 64.dp, height = 80.dp).clip(RoundedCornerShape(10.dp)),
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
            text = formatDurationSec(post.durationSec),
            style = MaterialTheme.typography.labelSmall,
            color = colors.textSecondary,
          )
          Text(
            text = "• ${formatCompactCount(post.viewCount)} views",
            style = MaterialTheme.typography.labelSmall,
            color = colors.textSecondary,
          )
        }
        Row(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          if (post.mediaType == MediaType.VIDEO) {
            val badgeText = qualityOption?.shortBadgeText ?: stringResource(R.string.quality_choose_short)
            val tint = if (isCustomQuality) colors.primaryGlow else qualityAccentColor(qualityOption)
            Surface(
              onClick = onOpenQuality,
              shape = RoundedCornerShape(999.dp),
              color = tint.copy(alpha = 0.15f),
              border = BorderStroke(1.dp, tint.copy(alpha = 0.45f)),
              modifier = Modifier.testTag("video_quality_btn_${post.externalId}"),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
              ) {
                if (isCustomQuality) {
                  Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(11.dp),
                  )
                }
                Text(
                  text = "$badgeText ▾",
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = FontWeight.Bold,
                  color = tint,
                )
              }
            }
            val sizeText = formatEffectiveSizeText(qualityOption, post.durationSec)
            if (!sizeText.isNullOrBlank()) {
              Text(
                text = sizeText,
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary,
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
        modifier = Modifier.padding(end = 6.dp).size(24.dp),
        shape = RoundedCornerShape(7.dp),
        color = if (isSelected) colors.primary else colors.background,
        border = BorderStroke(1.5.dp, if (isSelected) colors.primary else colors.textMuted),
      ) {
        if (isSelected) {
          Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.padding(3.dp))
        }
      }
    }
  }
}
