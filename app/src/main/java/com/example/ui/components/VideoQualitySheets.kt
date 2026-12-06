package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.extractor.MediaPost
import com.example.extractor.MediaType
import com.example.extractor.VideoQualityOption
import com.example.extractor.VideoQualityPreset
import com.example.extractor.VideoQualitySelector
import com.example.ui.theme.NexoSpacing
import com.example.ui.theme.NexoTheme
import java.util.Locale

@Composable
fun VideoQualityPreset.localizedShortLabel(): String =
  when (this) {
    VideoQualityPreset.BEST_AVAILABLE -> stringResource(R.string.quality_preset_best_short)
    VideoQualityPreset.HD_1080P -> stringResource(R.string.quality_preset_1080p_short)
    VideoQualityPreset.HD_720P -> stringResource(R.string.quality_preset_720p_short)
    VideoQualityPreset.SD_DATA_SAVER -> stringResource(R.string.quality_preset_sd_short)
  }

@Composable
fun VideoQualityPreset.localizedLabel(): String =
  when (this) {
    VideoQualityPreset.BEST_AVAILABLE -> stringResource(R.string.quality_preset_best)
    VideoQualityPreset.HD_1080P -> stringResource(R.string.quality_preset_1080p)
    VideoQualityPreset.HD_720P -> stringResource(R.string.quality_preset_720p)
    VideoQualityPreset.SD_DATA_SAVER -> stringResource(R.string.quality_preset_sd)
  }

@Composable
fun qualityAccentColor(option: VideoQualityOption?): Color {
  val colors = NexoTheme.colors
  return when {
    option == null -> colors.primaryGlow
    option.isUltraHd -> colors.warningAmber
    option.is2kOrHigher || option.isHighFps -> colors.infoCyan
    option.shortSide >= 1000 -> colors.primaryGlow
    else -> colors.textSecondary
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoQualityPickerSheet(
  post: MediaPost,
  currentSelection: VideoQualityOption?,
  defaultPreset: VideoQualityPreset,
  isProbing: Boolean,
  onDismiss: () -> Unit,
  onUnlockNativeQualities: () -> Unit,
  onApplyQuality: (VideoQualityOption) -> Unit,
  onDownloadNow: (VideoQualityOption) -> Unit,
) {
  val colors = NexoTheme.colors
  val options = remember(post.qualityOptions) { VideoQualitySelector.sortAndDedupe(post.qualityOptions) }
  val initialOption =
    remember(post.externalId, options, currentSelection, defaultPreset) {
      currentSelection
        ?: VideoQualitySelector.pickByPreset(options, defaultPreset)
        ?: options.firstOrNull()
    }
  var selectedOption by remember(post.externalId, options, currentSelection) {
    mutableStateOf(initialOption)
  }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    containerColor = colors.surface,
    contentColor = colors.textPrimary,
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .padding(horizontal = NexoSpacing.md)
          .padding(bottom = NexoSpacing.lg)
          .testTag("video_quality_picker_sheet"),
      verticalArrangement = Arrangement.spacedBy(NexoSpacing.sm),
    ) {
      // Video header
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        if (post.thumbnailUrl.isNotBlank()) {
          AsyncImage(
            model = post.thumbnailUrl,
            contentDescription = post.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(width = 52.dp, height = 66.dp).clip(RoundedCornerShape(10.dp)),
          )
        } else {
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = colors.primary.copy(alpha = 0.16f),
            modifier = Modifier.size(width = 52.dp, height = 66.dp),
          ) {
            Icon(Icons.Rounded.HighQuality, contentDescription = null, tint = colors.primaryGlow, modifier = Modifier.padding(12.dp))
          }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            text = stringResource(R.string.quality_sheet_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = colors.textPrimary,
          )
          Text(
            text = post.title.ifBlank { "@${post.channelHandle}" },
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          if (post.durationSec > 0) {
            Text(
              text = "@${post.channelHandle} • ${formatDurationSec(post.durationSec)}",
              style = MaterialTheme.typography.labelSmall,
              color = colors.textMuted,
            )
          }
        }
        IconButton(
          onClick = onDismiss,
          modifier = Modifier.testTag("quality_sheet_close_btn"),
        ) {
          Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close), tint = colors.textSecondary)
        }
      }

      if (isProbing) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = colors.primary.copy(alpha = 0.12f),
          border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.35f)),
          modifier = Modifier.fillMaxWidth().testTag("quality_probing_banner"),
        ) {
          Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
              text = stringResource(R.string.quality_probing_streams),
              style = MaterialTheme.typography.labelMedium,
              color = colors.primaryGlow,
            )
            LinearProgressIndicator(
              modifier = Modifier.fillMaxWidth().height(4.dp),
              color = colors.primaryGlow,
              trackColor = colors.surfaceVariant,
            )
          }
        }
      } else if (!post.hasDetailedQualityMetadata && post.mediaType == MediaType.VIDEO && post.sourcePageUrl.isNotBlank()) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = colors.surfaceVariant.copy(alpha = 0.7f),
          border = BorderStroke(1.dp, colors.borderSubtle),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = stringResource(R.string.quality_native_hint),
              style = MaterialTheme.typography.labelSmall,
              color = colors.textSecondary,
            )
            OutlinedButton(
              onClick = onUnlockNativeQualities,
              shape = RoundedCornerShape(10.dp),
              border = BorderStroke(1.dp, colors.infoCyan.copy(alpha = 0.55f)),
              contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
              modifier = Modifier.fillMaxWidth().testTag("quality_unlock_native_btn"),
            ) {
              Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, tint = colors.infoCyan, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(6.dp))
              Text(
                text = stringResource(R.string.quality_load_native_browser),
                style = MaterialTheme.typography.labelMedium,
                color = colors.infoCyan,
              )
            }
          }
        }
      }

      HorizontalDivider(color = colors.borderSubtle)

      if (options.isEmpty()) {
        Surface(
          shape = RoundedCornerShape(14.dp),
          color = colors.background,
          border = BorderStroke(1.dp, colors.borderSubtle),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = stringResource(R.string.quality_no_streams_yet),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary,
            modifier = Modifier.padding(16.dp),
          )
        }
      } else {
        LazyColumn(
          modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          itemsIndexed(options, key = { _, opt -> opt.id + opt.url }) { idx, opt ->
            val isSelected = selectedOption?.id == opt.id && selectedOption?.url == opt.url
            val accent = qualityAccentColor(opt)
            Surface(
              shape = RoundedCornerShape(14.dp),
              color = if (isSelected) colors.primary.copy(alpha = 0.14f) else colors.background,
              border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, if (isSelected) colors.primary else colors.borderSubtle),
              modifier =
                Modifier
                  .fillMaxWidth()
                  .clip(RoundedCornerShape(14.dp))
                  .clickable { selectedOption = opt }
                  .testTag("quality_option_$idx"),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Icon(
                  imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                  contentDescription = null,
                  tint = if (isSelected) colors.primaryGlow else colors.textMuted,
                  modifier = Modifier.size(22.dp),
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    StatusPillBadge(
                      text = opt.resolutionLabel,
                      tint = accent,
                    )
                    if (opt.fps > 0) {
                      StatusPillBadge(
                        text = "${opt.fps}fps",
                        tint = if (opt.isHighFps) colors.infoCyan else colors.textSecondary,
                      )
                    }
                    if (opt.codec.isNotBlank()) {
                      StatusPillBadge(
                        text = opt.codec,
                        tint = colors.primaryGlow,
                      )
                    }
                  }
                  val metaParts = buildList {
                    if (opt.width > 0 && opt.height > 0) {
                      add("${opt.width}×${opt.height}")
                    }
                    if (opt.bitrate > 0L) {
                      add(String.format(Locale.US, "%.1f Mbps", opt.bitrate / 1_000_000.0))
                    }
                    if (opt.dataSizeBytes > 0L) {
                      add(formatFileBytes(opt.dataSizeBytes))
                    }
                  }
                  if (metaParts.isNotEmpty()) {
                    Text(
                      text = metaParts.joinToString(" • "),
                      style = MaterialTheme.typography.labelSmall,
                      color = colors.textSecondary,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                }
              }
            }
          }
        }
      }

      if (selectedOption != null) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          OutlinedButton(
            onClick = { selectedOption?.let(onApplyQuality) },
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, colors.borderSubtle),
            modifier = Modifier.weight(0.45f).height(48.dp).testTag("quality_apply_btn"),
          ) {
            Text(stringResource(R.string.quality_apply_choice), maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
          Button(
            onClick = { selectedOption?.let(onDownloadNow) },
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
            modifier = Modifier.weight(0.55f).height(48.dp).testTag("quality_download_now_btn"),
          ) {
            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.quality_download_now), maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BatchQualityPickerSheet(
  selectedPosts: List<MediaPost>,
  activePreset: VideoQualityPreset,
  selectedQualityByPostId: Map<String, VideoQualityOption>,
  onSelectPreset: (VideoQualityPreset) -> Unit,
  onEditPostQuality: (MediaPost) -> Unit,
  onDismiss: () -> Unit,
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
          .padding(horizontal = NexoSpacing.md)
          .padding(bottom = NexoSpacing.lg)
          .testTag("batch_quality_picker_sheet"),
      verticalArrangement = Arrangement.spacedBy(NexoSpacing.sm),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          Icon(Icons.Rounded.Tune, contentDescription = null, tint = colors.primaryGlow)
          Column {
            Text(
              text = stringResource(R.string.batch_quality_title),
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
              color = colors.textPrimary,
            )
            Text(
              text = stringResource(R.string.batch_quality_subtitle, selectedPosts.size),
              style = MaterialTheme.typography.labelSmall,
              color = colors.textSecondary,
            )
          }
        }
        IconButton(onClick = onDismiss) {
          Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close), tint = colors.textSecondary)
        }
      }

      Text(
        text = stringResource(R.string.quality_preset_title),
        style = MaterialTheme.typography.labelLarge,
        color = colors.textSecondary,
      )
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        VideoQualityPreset.entries.forEach { preset ->
          FilterChip(
            selected = activePreset == preset,
            onClick = { onSelectPreset(preset) },
            label = { Text(preset.localizedLabel(), style = MaterialTheme.typography.labelSmall) },
            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = colors.primary),
            modifier = Modifier.testTag("batch_preset_${preset.code}"),
          )
        }
      }

      HorizontalDivider(color = colors.borderSubtle)

      Text(
        text = stringResource(R.string.batch_quality_per_video_hint),
        style = MaterialTheme.typography.labelSmall,
        color = colors.textMuted,
      )

      LazyColumn(
        modifier = Modifier.fillMaxWidth().heightIn(max = 300.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        itemsIndexed(selectedPosts, key = { _, post -> post.externalId }) { _, post ->
          val customOpt = selectedQualityByPostId[post.externalId]
          val resolvedOpt =
            customOpt ?: VideoQualitySelector.pickByPreset(post.qualityOptions, activePreset)
          val badgeLabel =
            if (post.mediaType == MediaType.PHOTO_SLIDE) "PHOTO"
            else resolvedOpt?.shortBadgeText ?: activePreset.localizedShortLabel()

          Surface(
            shape = RoundedCornerShape(12.dp),
            color = colors.background,
            border = BorderStroke(1.dp, if (customOpt != null) colors.primary.copy(alpha = 0.6f) else colors.borderSubtle),
            modifier =
              Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(enabled = post.mediaType == MediaType.VIDEO) { onEditPostQuality(post) }
                .testTag("batch_video_row_${post.externalId}"),
          ) {
            Row(
              modifier = Modifier.padding(10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              if (post.thumbnailUrl.isNotBlank()) {
                AsyncImage(
                  model = post.thumbnailUrl,
                  contentDescription = post.title,
                  contentScale = ContentScale.Crop,
                  modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)),
                )
              }
              Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                  text = post.title.ifBlank { "@${post.channelHandle}" },
                  style = MaterialTheme.typography.bodyMedium,
                  color = colors.textPrimary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text =
                    if (customOpt != null) stringResource(R.string.batch_quality_customized)
                    else stringResource(R.string.batch_quality_using_preset),
                  style = MaterialTheme.typography.labelSmall,
                  color = if (customOpt != null) colors.primaryGlow else colors.textMuted,
                )
              }
              StatusPillBadge(
                text = badgeLabel,
                tint = qualityAccentColor(resolvedOpt),
              )
            }
          }
        }
      }

      Button(
        onClick = onDismiss,
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("batch_quality_done_btn"),
      ) {
        Text(stringResource(R.string.action_done))
      }
    }
  }
}
