package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DataSaverOn
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Hd
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.extractor.DynamicQualityBucket
import com.example.extractor.MediaPost
import com.example.extractor.MediaType
import com.example.extractor.VideoQualityOption
import com.example.extractor.VideoQualityPreset
import com.example.extractor.VideoQualitySelector
import com.example.extractor.VideoQualityTier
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
fun VideoQualityPreset.localizedDescription(): String =
  when (this) {
    VideoQualityPreset.BEST_AVAILABLE -> stringResource(R.string.quality_preset_best_desc)
    VideoQualityPreset.HD_1080P -> stringResource(R.string.quality_preset_1080p_desc)
    VideoQualityPreset.HD_720P -> stringResource(R.string.quality_preset_720p_desc)
    VideoQualityPreset.SD_DATA_SAVER -> stringResource(R.string.quality_preset_sd_desc)
  }

@Composable
fun VideoQualityPreset.accentColor(): Color {
  val colors = NexoTheme.colors
  return when (this) {
    VideoQualityPreset.BEST_AVAILABLE -> colors.warningAmber
    VideoQualityPreset.HD_1080P -> colors.primaryGlow
    VideoQualityPreset.HD_720P -> colors.infoCyan
    VideoQualityPreset.SD_DATA_SAVER -> colors.successEmerald
  }
}

private fun VideoQualityPreset.badgeGlyph(): String =
  when (this) {
    VideoQualityPreset.BEST_AVAILABLE -> "MAX"
    VideoQualityPreset.HD_1080P -> "1080p"
    VideoQualityPreset.HD_720P -> "720p"
    VideoQualityPreset.SD_DATA_SAVER -> "SD"
  }

private fun VideoQualityPreset.iconVector(): ImageVector =
  when (this) {
    VideoQualityPreset.BEST_AVAILABLE -> Icons.Rounded.AutoAwesome
    VideoQualityPreset.HD_1080P -> Icons.Rounded.HighQuality
    VideoQualityPreset.HD_720P -> Icons.Rounded.Hd
    VideoQualityPreset.SD_DATA_SAVER -> Icons.Rounded.DataSaverOn
  }

@Composable
fun VideoQualityTier.localizedShortLabel(): String =
  when (this) {
    VideoQualityTier.ULTRA_HD -> stringResource(R.string.quality_tier_4k)
    VideoQualityTier.QHD_2K -> stringResource(R.string.quality_tier_2k)
    VideoQualityTier.FULL_HD -> stringResource(R.string.quality_tier_1080p)
    VideoQualityTier.HD -> stringResource(R.string.quality_tier_720p)
    VideoQualityTier.SD -> stringResource(R.string.quality_tier_sd)
  }

@Composable
fun qualityAccentColor(option: VideoQualityOption?): Color {
  val colors = NexoTheme.colors
  return when {
    option == null -> colors.primaryGlow
    option.tier == VideoQualityTier.ULTRA_HD -> colors.warningAmber
    option.tier == VideoQualityTier.QHD_2K || option.isHighFps -> colors.infoCyan
    option.tier == VideoQualityTier.FULL_HD -> colors.primaryGlow
    option.tier == VideoQualityTier.HD -> colors.infoCyan
    else -> colors.successEmerald
  }
}

@Composable
fun formatEffectiveSizeText(option: VideoQualityOption?, durationSec: Int): String? {
  if (option == null) return null
  val (bytes, isEstimated) = option.effectiveSizeBytes(durationSec)
  if (bytes <= 0L) return null
  val formatted = formatFileBytes(bytes)
  return if (isEstimated) stringResource(R.string.quality_est_size_prefix, formatted) else formatted
}

@Composable
fun QualityPresetCardsGrid(
  selectedPreset: VideoQualityPreset,
  onSelectPreset: (VideoQualityPreset) -> Unit,
  testTagPrefix: String,
  modifier: Modifier = Modifier,
) {
  val colors = NexoTheme.colors
  val rows = remember { VideoQualityPreset.entries.chunked(2) }
  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    rows.forEach { rowPresets ->
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        rowPresets.forEach { preset ->
          val isSelected = selectedPreset == preset
          val accent = preset.accentColor()
          val containerColor by animateColorAsState(
            targetValue = if (isSelected) accent.copy(alpha = 0.14f) else colors.background,
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            label = "preset_bg_${preset.code}",
          )
          val borderColor by animateColorAsState(
            targetValue = if (isSelected) accent else colors.borderSubtle,
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            label = "preset_border_${preset.code}",
          )
          Surface(
            onClick = { onSelectPreset(preset) },
            shape = RoundedCornerShape(14.dp),
            color = containerColor,
            border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, borderColor),
            modifier =
              Modifier
                .weight(1f)
                .heightIn(min = 74.dp)
                .testTag("${testTagPrefix}_${preset.code}"),
          ) {
            Column(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                  Icon(
                    imageVector = preset.iconVector(),
                    contentDescription = null,
                    tint = if (isSelected) accent else colors.textSecondary,
                    modifier = Modifier.size(16.dp),
                  )
                  Text(
                    text = preset.badgeGlyph(),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (isSelected) accent else colors.textPrimary,
                  )
                }
                Icon(
                  imageVector =
                    if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                  contentDescription = null,
                  tint = if (isSelected) accent else colors.textMuted,
                  modifier = Modifier.size(16.dp),
                )
              }
              Text(
                text = preset.localizedShortLabel(),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = preset.localizedDescription(),
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoQualityPickerSheet(
  post: MediaPost,
  currentSelection: VideoQualityOption?,
  defaultPreset: VideoQualityPreset,
  preferUniversalCodec: Boolean = false,
  isProbing: Boolean,
  onDismiss: () -> Unit,
  onUnlockNativeQualities: () -> Unit,
  onApplyQuality: (VideoQualityOption) -> Unit,
  onDownloadNow: (VideoQualityOption) -> Unit,
) {
  val colors = NexoTheme.colors
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val options = remember(post.qualityOptions) { VideoQualitySelector.sortAndDedupe(post.qualityOptions) }
  val recommendedOption = remember(options, defaultPreset, preferUniversalCodec) {
    VideoQualitySelector.pickByPreset(options, defaultPreset, preferUniversalCodec = preferUniversalCodec)
  }
  val availableTiers = remember(options) {
    options.map { it.tier }.distinct().sortedByDescending { it.rank }
  }
  var activeTierFilter by remember(post.externalId, options) { mutableStateOf<VideoQualityTier?>(null) }

  val initialOption =
    remember(post.externalId, options, currentSelection, defaultPreset) {
      currentSelection
        ?: recommendedOption
        ?: options.firstOrNull()
    }
  var selectedOption by remember(post.externalId, options, currentSelection) {
    mutableStateOf(initialOption)
  }

  val filteredIndexedOptions =
    remember(options, activeTierFilter) {
      options.mapIndexedNotNull { index, option ->
        if (activeTierFilter == null || option.tier == activeTierFilter) index to option else null
      }
    }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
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
            modifier = Modifier.size(width = 54.dp, height = 70.dp).clip(RoundedCornerShape(10.dp)),
          )
        } else {
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = colors.primary.copy(alpha = 0.16f),
            modifier = Modifier.size(width = 54.dp, height = 70.dp),
          ) {
            Icon(
              Icons.Rounded.HighQuality,
              contentDescription = null,
              tint = colors.primaryGlow,
              modifier = Modifier.padding(14.dp),
            )
          }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Text(
              text = stringResource(R.string.quality_sheet_title),
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
              color = colors.textPrimary,
            )
            if (options.isNotEmpty()) {
              StatusPillBadge(
                text = stringResource(R.string.quality_streams_count, options.size),
                tint = colors.infoCyan,
              )
            }
          }
          Text(
            text = post.title.ifBlank { "@${post.channelHandle}" },
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          val subLine =
            if (post.durationSec > 0) "@${post.channelHandle} • ${formatDurationSec(post.durationSec)}"
            else "@${post.channelHandle}"
          Text(
            text = subLine,
            style = MaterialTheme.typography.labelSmall,
            color = colors.textMuted,
          )
        }
        IconButton(
          onClick = onDismiss,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("quality_sheet_close_btn"),
        ) {
          Icon(
            Icons.Rounded.Close,
            contentDescription = stringResource(R.string.action_close),
            tint = colors.textSecondary,
          )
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
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = colors.primaryGlow,
              )
              Text(
                text = stringResource(R.string.quality_probing_streams),
                style = MaterialTheme.typography.labelMedium,
                color = colors.primaryGlow,
              )
            }
            LinearProgressIndicator(
              modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(999.dp)),
              color = colors.primaryGlow,
              trackColor = colors.surfaceVariant,
            )
          }
        }
      } else if (!post.hasDetailedQualityMetadata && post.mediaType == MediaType.VIDEO && post.sourcePageUrl.isNotBlank()) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = colors.surfaceVariant.copy(alpha = 0.65f),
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

      // Tier quick-filter pills when multiple quality tiers exist
      if (availableTiers.size > 1 && options.size >= 3) {
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          FilterChip(
            selected = activeTierFilter == null,
            onClick = { activeTierFilter = null },
            label = {
              Text(
                text = stringResource(R.string.quality_filter_all, options.size),
                style = MaterialTheme.typography.labelSmall,
              )
            },
            colors = FilterChipDefaults.filterChipColors(
              selectedContainerColor = colors.primary,
              selectedLabelColor = colors.onPrimary,
            ),
            modifier = Modifier.testTag("quality_tier_filter_all"),
          )
          availableTiers.forEach { tier ->
            val countInTier = options.count { it.tier == tier }
            FilterChip(
              selected = activeTierFilter == tier,
              onClick = { activeTierFilter = if (activeTierFilter == tier) null else tier },
              label = {
                Text(
                  text = "${tier.localizedShortLabel()} ($countInTier)",
                  style = MaterialTheme.typography.labelSmall,
                )
              },
              colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = colors.primary,
                selectedLabelColor = colors.onPrimary,
              ),
              modifier = Modifier.testTag("quality_tier_filter_${tier.code}"),
            )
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
          itemsIndexed(filteredIndexedOptions, key = { _, pair -> pair.second.id + pair.second.url }) { _, (originalIdx, opt) ->
            val isSelected = selectedOption?.id == opt.id && selectedOption?.url == opt.url
            val accent = qualityAccentColor(opt)
            val cardColor by animateColorAsState(
              targetValue = if (isSelected) accent.copy(alpha = 0.14f) else colors.background,
              animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
              label = "opt_bg_$originalIdx",
            )
            val borderColor by animateColorAsState(
              targetValue = if (isSelected) accent else colors.borderSubtle,
              animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
              label = "opt_border_$originalIdx",
            )
            val isSupported = remember(opt) { VideoQualitySelector.deviceCompatibilityChecker(opt) }
            val isBest = originalIdx == 0 && isSupported
            val isRecommended =
              !isBest &&
                isSupported &&
                recommendedOption != null &&
                recommendedOption.id == opt.id &&
                recommendedOption.url == opt.url
            val hasAlternativeCodecSameRes =
              isSupported &&
                opt.isEfficientCodec &&
                options.any { it !== opt && it.shortSide == opt.shortSide && it.fps == opt.fps && !it.isEfficientCodec }

            Surface(
              shape = RoundedCornerShape(14.dp),
              color = cardColor,
              border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, borderColor),
              modifier =
                Modifier
                  .fillMaxWidth()
                  .clip(RoundedCornerShape(14.dp))
                  .clickable { selectedOption = opt }
                  .testTag("quality_option_$originalIdx"),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Icon(
                  imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                  contentDescription = null,
                  tint = if (isSelected) accent else colors.textMuted,
                  modifier = Modifier.size(22.dp),
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                  ) {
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
                          tint = if (opt.isEfficientCodec) colors.successEmerald else colors.primaryGlow,
                        )
                      }
                      if (opt.isHdr) {
                        StatusPillBadge(
                          text = stringResource(R.string.quality_badge_hdr),
                          tint = colors.warningAmber,
                        )
                      }
                    }

                    val isCompatibleAlternative =
                      isSupported &&
                        opt.codec.equals("H.264", ignoreCase = true) &&
                        !opt.isHdr &&
                        options.any { it !== opt && it.shortSide == opt.shortSide && it.fps == opt.fps && it.isEfficientCodec }

                    // Semantic classification tag
                    when {
                      !isSupported -> {
                        StatusPillBadge(
                          text = stringResource(R.string.quality_badge_unsupported),
                          tint = colors.errorCoral,
                        )
                      }
                      isBest -> {
                        StatusPillBadge(
                          text = stringResource(R.string.quality_badge_best),
                          tint = colors.warningAmber,
                        )
                      }
                      isRecommended -> {
                        StatusPillBadge(
                          text = stringResource(R.string.quality_badge_recommended),
                          tint = colors.primaryGlow,
                        )
                      }
                      isCompatibleAlternative -> {
                        StatusPillBadge(
                          text = stringResource(R.string.quality_badge_compatible),
                          tint = colors.infoCyan,
                        )
                      }
                      hasAlternativeCodecSameRes -> {
                        StatusPillBadge(
                          text = stringResource(R.string.quality_badge_compact),
                          tint = colors.successEmerald,
                        )
                      }
                      opt.tier == VideoQualityTier.SD -> {
                        StatusPillBadge(
                          text = stringResource(R.string.quality_badge_data_saver),
                          tint = colors.successEmerald,
                        )
                      }
                    }
                  }

                  val sizeText = formatEffectiveSizeText(opt, post.durationSec)
                  val metaParts = buildList {
                    if (opt.width > 0 && opt.height > 0) {
                      add("${opt.width}×${opt.height}")
                    }
                    if (opt.bitrate > 0L) {
                      add(String.format(Locale.US, "%.1f Mbps", opt.bitrate / 1_000_000.0))
                    }
                    if (!sizeText.isNullOrBlank()) {
                      add(sizeText)
                    }
                    if (opt.fallbackUrls.isNotEmpty()) {
                      add(stringResource(R.string.quality_mirrors_count, opt.fallbackUrls.size + 1))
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
        val chosen = selectedOption!!
        val chosenSize = formatEffectiveSizeText(chosen, post.durationSec)
        val downloadLabel =
          if (!chosenSize.isNullOrBlank()) {
            stringResource(R.string.quality_download_with_label, "${chosen.shortBadgeText} ($chosenSize)")
          } else {
            stringResource(R.string.quality_download_with_label, chosen.shortBadgeText)
          }

        Row(
          modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          OutlinedButton(
            onClick = { selectedOption?.let(onApplyQuality) },
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, colors.borderSubtle),
            modifier = Modifier.weight(0.34f).height(48.dp).testTag("quality_apply_btn"),
          ) {
            Text(stringResource(R.string.quality_apply_choice), maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
          Button(
            onClick = { selectedOption?.let(onDownloadNow) },
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
            modifier = Modifier.weight(0.66f).height(48.dp).testTag("quality_download_now_btn"),
          ) {
            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(downloadLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BatchQualityPickerSheet(
  selectedPosts: List<MediaPost>,
  activePreset: VideoQualityPreset,
  selectedQualityByPostId: Map<String, VideoQualityOption>,
  activeBucketKey: String? = null,
  probingCount: Int = 0,
  preferUniversalCodec: Boolean = false,
  onTogglePreferUniversalCodec: (Boolean) -> Unit = {},
  onApplyDynamicBucket: (DynamicQualityBucket?) -> Unit = {},
  onSelectPreset: (VideoQualityPreset) -> Unit,
  onEditPostQuality: (MediaPost) -> Unit,
  onResetCustomQualities: () -> Unit = {},
  onDownloadAll: (() -> Unit)? = null,
  onDismiss: () -> Unit,
) {
  val colors = NexoTheme.colors
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val customCount = remember(selectedPosts, selectedQualityByPostId) {
    selectedPosts.count { selectedQualityByPostId.containsKey(it.externalId) }
  }
  val videoPosts = remember(selectedPosts) { selectedPosts.filter { it.mediaType == MediaType.VIDEO } }
  val availableBuckets = remember(selectedPosts) { VideoQualitySelector.summarizeAvailableBuckets(selectedPosts) }
  var showFallbackPresets by remember(selectedPosts.isEmpty(), availableBuckets.isEmpty()) {
    mutableStateOf(selectedPosts.isEmpty() || availableBuckets.isEmpty())
  }

  // Compute tier summary & estimated batch size
  val resolvedBatchPairs = remember(selectedPosts, selectedQualityByPostId, activePreset, preferUniversalCodec) {
    selectedPosts.map { post ->
      val custom = selectedQualityByPostId[post.externalId]
      val resolved =
        if (post.mediaType == MediaType.VIDEO) {
          custom
            ?: VideoQualitySelector.pickByPreset(
              options = post.qualityOptions,
              preset = activePreset,
              preferUniversalCodec = preferUniversalCodec,
            )
        } else {
          null
        }
      post to resolved
    }
  }
  val totalEstimatedBytes = remember(resolvedBatchPairs) {
    var total = 0L
    resolvedBatchPairs.forEach { (post, opt) ->
      if (opt != null) {
        val (bytes, _) = opt.effectiveSizeBytes(post.durationSec)
        total += bytes
      }
    }
    total
  }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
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
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = colors.primary.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.3f)),
            modifier = Modifier.size(40.dp),
          ) {
            Icon(
              Icons.Rounded.Tune,
              contentDescription = null,
              tint = colors.primaryGlow,
              modifier = Modifier.padding(9.dp),
            )
          }
          Column {
            Text(
              text = stringResource(R.string.batch_quality_title),
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
              color = colors.textPrimary,
            )
            Text(
              text =
                if (selectedPosts.isNotEmpty()) {
                  stringResource(R.string.batch_quality_subtitle, selectedPosts.size)
                } else {
                  stringResource(R.string.batch_quality_default_subtitle)
                },
              style = MaterialTheme.typography.labelSmall,
              color = colors.textSecondary,
            )
          }
        }
        IconButton(
          onClick = onDismiss,
          modifier = Modifier.minimumInteractiveComponentSize(),
        ) {
          Icon(
            Icons.Rounded.Close,
            contentDescription = stringResource(R.string.action_close),
            tint = colors.textSecondary,
          )
        }
      }

      if (probingCount > 0) {
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = colors.primary.copy(alpha = 0.10f),
          border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.3f)),
          modifier = Modifier.fillMaxWidth().testTag("batch_probing_banner"),
        ) {
          Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = colors.primaryGlow)
              Text(
                text = stringResource(R.string.batch_quality_probing_count, probingCount),
                style = MaterialTheme.typography.labelSmall,
                color = colors.primaryGlow,
              )
            }
            LinearProgressIndicator(
              modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(999.dp)),
              color = colors.primaryGlow,
              trackColor = colors.surfaceVariant,
            )
          }
        }
      }

      if (selectedPosts.isNotEmpty() && availableBuckets.isNotEmpty()) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = stringResource(R.string.batch_quality_detected_title, videoPosts.size),
            style = MaterialTheme.typography.labelLarge,
            color = colors.textPrimary,
          )
          Surface(
            onClick = { showFallbackPresets = !showFallbackPresets },
            shape = RoundedCornerShape(999.dp),
            color = colors.background,
            border = BorderStroke(1.dp, colors.borderSubtle),
          ) {
            Text(
              text = "${activePreset.localizedShortLabel()} ${if (showFallbackPresets) "▴" else "▾"}",
              style = MaterialTheme.typography.labelSmall,
              color = colors.textSecondary,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          val isBestPerVideoSelected = activeBucketKey == "BEST_PER_VIDEO"
          FilterChip(
            selected = isBestPerVideoSelected,
            onClick = { onApplyDynamicBucket(null) },
            label = {
              Text(
                text = stringResource(R.string.batch_quality_best_per_video),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (isBestPerVideoSelected) FontWeight.Bold else FontWeight.Medium,
              )
            },
            leadingIcon = {
              Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
              )
            },
            colors = FilterChipDefaults.filterChipColors(
              selectedContainerColor = colors.warningAmber.copy(alpha = 0.2f),
              selectedLabelColor = colors.warningAmber,
              selectedLeadingIconColor = colors.warningAmber,
            ),
            modifier = Modifier.testTag("batch_bucket_best_per_video"),
          )

          availableBuckets.forEach { bucket ->
            val isBucketSelected = activeBucketKey == bucket.key
            val countSuffix =
              if (bucket.totalVideoCount > 1) " (${bucket.matchingPostCount}/${bucket.totalVideoCount})"
              else ""
            FilterChip(
              selected = isBucketSelected,
              onClick = { onApplyDynamicBucket(bucket) },
              label = {
                Text(
                  text = "${bucket.badgeText}$countSuffix",
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = if (isBucketSelected) FontWeight.Bold else FontWeight.Medium,
                )
              },
              colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = colors.primary.copy(alpha = 0.2f),
                selectedLabelColor = colors.primaryGlow,
              ),
              modifier = Modifier.testTag("batch_bucket_${bucket.resolutionLabel}_${bucket.fps}"),
            )
          }
        }
      }

      if (videoPosts.isNotEmpty()) {
        Surface(
          onClick = { onTogglePreferUniversalCodec(!preferUniversalCodec) },
          shape = RoundedCornerShape(12.dp),
          color = if (preferUniversalCodec) colors.infoCyan.copy(alpha = 0.1f) else colors.background,
          border = BorderStroke(1.dp, if (preferUniversalCodec) colors.infoCyan.copy(alpha = 0.5f) else colors.borderSubtle),
          modifier = Modifier.fillMaxWidth().testTag("batch_prefer_compatible_switch"),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.VerifiedUser,
              contentDescription = null,
              tint = if (preferUniversalCodec) colors.infoCyan else colors.textSecondary,
              modifier = Modifier.size(18.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = stringResource(R.string.batch_quality_prefer_compatible),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.textPrimary,
              )
              Text(
                text = stringResource(R.string.batch_quality_prefer_compatible_desc),
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary,
              )
            }
            Switch(
              checked = preferUniversalCodec,
              onCheckedChange = onTogglePreferUniversalCodec,
            )
          }
        }
      }

      AnimatedVisibility(visible = showFallbackPresets || availableBuckets.isEmpty() || selectedPosts.isEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(
            text = stringResource(R.string.quality_preset_title),
            style = MaterialTheme.typography.labelMedium,
            color = colors.textSecondary,
          )
          QualityPresetCardsGrid(
            selectedPreset = activePreset,
            onSelectPreset = onSelectPreset,
            testTagPrefix = "batch_preset",
          )
        }
      }

      if (selectedPosts.isNotEmpty()) {
        HorizontalDivider(color = colors.borderSubtle)

        // Batch breakdown & reset custom action
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          val summaryParts = buildList {
            val videoCountsByTier =
              resolvedBatchPairs
                .filter { it.first.mediaType == MediaType.VIDEO }
                .groupBy { it.second?.tier }
            VideoQualityTier.entries.sortedByDescending { it.rank }.forEach { tier ->
              val count = videoCountsByTier[tier]?.size ?: 0
              if (count > 0) add("${count}× ${tier.localizedShortLabel()}")
            }
            val photoCount = resolvedBatchPairs.count { it.first.mediaType == MediaType.PHOTO_SLIDE }
            if (photoCount > 0) add("${photoCount}× PHOTO")
            if (totalEstimatedBytes > 0L) {
              add(stringResource(R.string.quality_est_size_prefix, formatFileBytes(totalEstimatedBytes)))
            }
          }
          Text(
            text =
              summaryParts.takeIf { it.isNotEmpty() }?.joinToString(" • ")
                ?: stringResource(R.string.batch_quality_per_video_hint),
            style = MaterialTheme.typography.labelSmall,
            color = colors.infoCyan,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )

          AnimatedVisibility(visible = customCount > 0) {
            Surface(
              onClick = onResetCustomQualities,
              shape = RoundedCornerShape(999.dp),
              color = colors.warningAmber.copy(alpha = 0.14f),
              border = BorderStroke(1.dp, colors.warningAmber.copy(alpha = 0.45f)),
              modifier = Modifier.padding(start = 8.dp).testTag("batch_reset_custom_btn"),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.RestartAlt,
                  contentDescription = null,
                  tint = colors.warningAmber,
                  modifier = Modifier.size(13.dp),
                )
                Text(
                  text = stringResource(R.string.batch_quality_reset_custom, customCount),
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = FontWeight.SemiBold,
                  color = colors.warningAmber,
                )
              }
            }
          }
        }

        LazyColumn(
          modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          itemsIndexed(resolvedBatchPairs, key = { _, pair -> pair.first.externalId }) { _, (post, resolvedOpt) ->
            val customOpt = selectedQualityByPostId[post.externalId]
            val streamCount = remember(post.qualityOptions) {
              VideoQualitySelector.sortAndDedupe(post.qualityOptions).size
            }
            val badgeLabel =
              if (post.mediaType == MediaType.PHOTO_SLIDE) "PHOTO"
              else resolvedOpt?.shortBadgeText ?: activePreset.localizedShortLabel()
            val sizeLabel =
              if (post.mediaType == MediaType.VIDEO) formatEffectiveSizeText(resolvedOpt, post.durationSec)
              else null

            Surface(
              shape = RoundedCornerShape(12.dp),
              color = if (customOpt != null) colors.primary.copy(alpha = 0.08f) else colors.background,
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
                  val streamDetail =
                    buildList {
                      if (post.mediaType == MediaType.PHOTO_SLIDE) {
                        add(stringResource(R.string.batch_quality_photo_label))
                      } else {
                        if (streamCount > 0) add(stringResource(R.string.quality_streams_count, streamCount))
                        if (resolvedOpt != null && resolvedOpt.codec.isNotBlank()) add(resolvedOpt.codec)
                        if (!sizeLabel.isNullOrBlank()) add(sizeLabel)
                        if (customOpt != null) add(stringResource(R.string.batch_quality_customized))
                        else if (streamCount == 0) add(stringResource(R.string.batch_quality_using_preset))
                      }
                    }.joinToString(" • ")
                  Text(
                    text = streamDetail,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (customOpt != null) colors.primaryGlow else colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
                StatusPillBadge(
                  text = badgeLabel,
                  tint = if (post.mediaType == MediaType.PHOTO_SLIDE) colors.infoCyan else qualityAccentColor(resolvedOpt),
                )
                if (post.mediaType == MediaType.VIDEO) {
                  Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = colors.textMuted,
                    modifier = Modifier.size(18.dp),
                  )
                }
              }
            }
          }
        }
      }

      if (selectedPosts.isNotEmpty() && onDownloadAll != null) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          OutlinedButton(
            onClick = onDismiss,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, colors.borderSubtle),
            modifier = Modifier.weight(0.38f).height(48.dp).testTag("batch_quality_done_btn"),
          ) {
            Text(stringResource(R.string.action_done), maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
          Button(
            onClick = onDownloadAll,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
            modifier = Modifier.weight(0.62f).height(48.dp).testTag("batch_quality_download_btn"),
          ) {
            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(
              text = stringResource(R.string.batch_quality_download_count, selectedPosts.size),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      } else {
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
}
