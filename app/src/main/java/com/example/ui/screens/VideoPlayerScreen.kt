package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import android.view.LayoutInflater
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.DownloadedMediaEntity
import com.example.extractor.DeviceCodecSupport
import com.example.extractor.MediaType
import com.example.ui.LocaleHelper
import com.example.ui.components.LocalMediaThumbnail
import com.example.ui.components.formatDurationSec
import com.example.ui.components.formatFileBytes
import com.example.ui.components.shareMediaUri
import com.example.ui.theme.NexoSpacing
import com.example.ui.theme.NexoTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal sealed interface PlayerEntry {
  val key: String

  data class SingleMedia(val item: DownloadedMediaEntity) : PlayerEntry {
    override val key: String = item.id
  }

  data class PhotoCarousel(
    val groupKey: String,
    val slides: List<DownloadedMediaEntity>,
  ) : PlayerEntry {
    override val key: String = "carousel:$groupKey"
  }
}

internal fun buildPlayerEntries(
  playlist: List<DownloadedMediaEntity>,
  initialIndex: Int,
): Pair<List<PlayerEntry>, Pair<Int, Int>> {
  if (playlist.isEmpty()) return emptyList<PlayerEntry>() to (0 to 0)
  val clampedInitial = initialIndex.coerceIn(0, playlist.lastIndex)
  val targetItem = playlist[clampedInitial]

  val photoGroups = linkedMapOf<String, MutableList<DownloadedMediaEntity>>()
  val entries = mutableListOf<PlayerEntry>()
  val groupPositions = mutableMapOf<String, Int>()

  for (item in playlist) {
    if (item.mediaType == MediaType.PHOTO_SLIDE) {
      val gk = "${item.platformId}:${item.externalId}"
      val bucket = photoGroups[gk]
      if (bucket == null) {
        val newList = mutableListOf(item)
        photoGroups[gk] = newList
        groupPositions[gk] = entries.size
        entries.add(PlayerEntry.PhotoCarousel(gk, newList))
      } else {
        bucket.add(item)
      }
    } else {
      entries.add(PlayerEntry.SingleMedia(item))
    }
  }

  // Sort multi-slide photo carousels by PHOTO_N suffix when present so slides read in natural order
  val normalizedEntries =
    entries.map { entry ->
      if (entry is PlayerEntry.PhotoCarousel && entry.slides.size > 1) {
        val sorted =
          entry.slides.sortedBy { slide ->
            val idx = slide.id.substringAfter(":PHOTO_", "").toIntOrNull()
            idx ?: Int.MAX_VALUE
          }
        entry.copy(slides = sorted)
      } else {
        entry
      }
    }

  var initialEntryIdx = 0
  var initialSlideIdx = 0
  if (targetItem.mediaType == MediaType.PHOTO_SLIDE) {
    val gk = "${targetItem.platformId}:${targetItem.externalId}"
    initialEntryIdx = groupPositions[gk] ?: 0
    val carousel = normalizedEntries.getOrNull(initialEntryIdx) as? PlayerEntry.PhotoCarousel
    initialSlideIdx = carousel?.slides?.indexOfFirst { it.id == targetItem.id }?.coerceAtLeast(0) ?: 0
  } else {
    initialEntryIdx =
      normalizedEntries.indexOfFirst { (it as? PlayerEntry.SingleMedia)?.item?.id == targetItem.id }
        .coerceAtLeast(0)
  }

  return normalizedEntries to (initialEntryIdx to initialSlideIdx)
}

@Composable
fun VideoPlayerScreen(
  playlist: List<DownloadedMediaEntity>,
  initialIndex: Int,
  isFilePresent: (String) -> Boolean,
  onDeleteItem: (DownloadedMediaEntity) -> Unit,
  onClose: () -> Unit,
) {
  val context = LocalContext.current
  val activity = remember(context) { LocaleHelper.findActivity(context) }
  val scope = rememberCoroutineScope()

  var removedIds by remember(playlist) { mutableStateOf(emptySet<String>()) }
  val activePlaylist =
    remember(playlist, removedIds) { playlist.filterNot { removedIds.contains(it.id) } }

  if (activePlaylist.isEmpty()) {
    LaunchedEffect(Unit) { onClose() }
    return
  }

  val (entries, initialOffsets) =
    remember(activePlaylist) { buildPlayerEntries(activePlaylist, initialIndex) }
  val (initialEntryIndex, initialSlideIndex) = initialOffsets

  val pagerState =
    rememberPagerState(
      initialPage = initialEntryIndex.coerceIn(0, (entries.size - 1).coerceAtLeast(0)),
      pageCount = { entries.size },
    )

  var isLandscape by remember { mutableStateOf(false) }
  var autoAdvance by remember { mutableStateOf(true) }
  var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
  var showControls by remember { mutableStateOf(true) }
  var controlsInteractionTick by remember { mutableIntStateOf(0) }

  DisposableEffect(Unit) {
    onDispose {
      activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }
  }

  BackHandler {
    activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    onClose()
  }

  Surface(
    modifier = Modifier.fillMaxSize().testTag("video_player_screen"),
    color = Color.Black,
  ) {
    VerticalPager(
      state = pagerState,
      key = { idx -> entries[idx].key },
      flingBehavior = androidx.compose.foundation.pager.PagerDefaults.flingBehavior(
        state = pagerState,
        snapPositionalThreshold = 0.15f,
      ),
      modifier = Modifier.fillMaxSize(),
    ) { page ->
      val entry = entries[page]
      val isActivePage = pagerState.currentPage == page

      when (entry) {
        is PlayerEntry.SingleMedia -> {
          val item = entry.item
          val fileExists = remember(item.localUri) { isFilePresent(item.localUri) }
          PlayerPageContent(
            item = item,
            isActivePage = isActivePage,
            fileExists = fileExists,
            showControls = showControls,
            controlsInteractionTick = controlsInteractionTick,
            onControlsInteracted = { controlsInteractionTick++ },
            onToggleControls = {
              controlsInteractionTick++
              showControls = !showControls
            },
            onHideControls = { showControls = false },
            playbackSpeed = playbackSpeed,
            autoAdvance = autoAdvance,
            onCycleSpeed = {
              controlsInteractionTick++
              val speeds = listOf(0.5f, 1.0f, 1.25f, 1.5f, 2.0f)
              val idx = speeds.indexOf(playbackSpeed)
              playbackSpeed = speeds[(idx + 1) % speeds.size]
            },
            onToggleOrientation = {
              controlsInteractionTick++
              isLandscape = !isLandscape
              activity?.requestedOrientation =
                if (isLandscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            },
            onToggleAutoAdvance = {
              controlsInteractionTick++
              autoAdvance = !autoAdvance
            },
            onCompleted = {
              if (autoAdvance && page < entries.lastIndex) {
                scope.launch { pagerState.animateScrollToPage(page + 1) }
              }
            },
            onShare = {
              controlsInteractionTick++
              val mime =
                when (item.mediaType) {
                  MediaType.VIDEO -> "video/mp4"
                  MediaType.PHOTO_SLIDE -> "image/jpeg"
                  MediaType.AUDIO -> "audio/mpeg"
                }
              shareMediaUri(context, item.localUri, item.title, mime)
            },
            onDelete = {
              removedIds = removedIds + item.id
              onDeleteItem(item)
              if (activePlaylist.size <= 1) onClose()
            },
            onClose = {
              activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
              onClose()
            },
          )
        }

        is PlayerEntry.PhotoCarousel -> {
          PhotoCarouselPageContent(
            slides = entry.slides,
            initialSlideIndex = if (page == initialEntryIndex) initialSlideIndex else 0,
            isFilePresent = isFilePresent,
            showControls = showControls,
            onToggleControls = { showControls = !showControls },
            onHideControls = { showControls = false },
            onToggleOrientation = {
              isLandscape = !isLandscape
              activity?.requestedOrientation =
                if (isLandscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            },
            onShare = { slide ->
              shareMediaUri(context, slide.localUri, slide.title, "image/jpeg")
            },
            onDelete = { slide ->
              removedIds = removedIds + slide.id
              onDeleteItem(slide)
              if (activePlaylist.size <= 1) onClose()
            },
            onClose = {
              activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
              onClose()
            },
          )
        }
      }
    }
  }
}

@Composable
private fun PhotoCarouselPageContent(
  slides: List<DownloadedMediaEntity>,
  initialSlideIndex: Int,
  isFilePresent: (String) -> Boolean,
  showControls: Boolean,
  onToggleControls: () -> Unit,
  onHideControls: () -> Unit,
  onToggleOrientation: () -> Unit,
  onShare: (DownloadedMediaEntity) -> Unit,
  onDelete: (DownloadedMediaEntity) -> Unit,
  onClose: () -> Unit,
) {
  val colors = NexoTheme.colors
  val slidePagerState =
    rememberPagerState(
      initialPage = initialSlideIndex.coerceIn(0, (slides.size - 1).coerceAtLeast(0)),
      pageCount = { slides.size },
    )
  val currentSlide = slides.getOrNull(slidePagerState.currentPage) ?: slides.first()

  Box(
    modifier =
      Modifier
        .fillMaxSize()
        .pointerInput(slides) {
          detectTapGestures(onTap = { onToggleControls() })
        }
  ) {
    HorizontalPager(
      state = slidePagerState,
      key = { idx -> slides[idx].id },
      modifier = Modifier.fillMaxSize().testTag("photo_carousel_pager"),
    ) { slideIdx ->
      val slide = slides[slideIdx]
      val exists = remember(slide.localUri) { isFilePresent(slide.localUri) }
      if (!exists) {
        Column(
          modifier = Modifier.fillMaxSize().padding(NexoSpacing.xl),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.Center,
        ) {
          Icon(
            imageVector = Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = colors.errorCoral,
            modifier = Modifier.size(48.dp),
          )
          Spacer(Modifier.height(8.dp))
          Text(
            text = stringResource(R.string.player_file_missing),
            color = Color.White,
            style = MaterialTheme.typography.titleMedium,
          )
        }
      } else {
        AsyncImage(
          model = slide.localUri,
          contentDescription = slide.title,
          contentScale = ContentScale.Fit,
          modifier = Modifier.fillMaxSize(),
        )
      }
    }

    AnimatedVisibility(
      visible = showControls,
      enter = fadeIn(),
      exit = fadeOut(),
      modifier = Modifier.fillMaxSize(),
    ) {
      Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f))) {
        PlayerTopBar(
          onClose = onClose,
          onHideControls = onHideControls,
          onToggleOrientation = onToggleOrientation,
          onShare = { onShare(currentSlide) },
          onDelete = { onDelete(currentSlide) },
          modifier = Modifier.align(Alignment.TopCenter),
        )

        Column(
          modifier =
            Modifier
              .align(Alignment.BottomCenter)
              .fillMaxWidth()
              .navigationBarsPadding()
              .padding(NexoSpacing.md),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          if (slides.size > 1) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color.Black.copy(alpha = 0.6f),
                modifier = Modifier.testTag("photo_carousel_counter"),
              ) {
                Text(
                  text = stringResource(R.string.player_slide_counter, slidePagerState.currentPage + 1, slides.size),
                  style = MaterialTheme.typography.labelSmall,
                  color = Color.White,
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
              }
              Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                slides.indices.take(12).forEach { dotIdx ->
                  val active = dotIdx == slidePagerState.currentPage
                  Box(
                    modifier =
                      Modifier
                        .size(if (active) 8.dp else 6.dp)
                        .clip(CircleShape)
                        .background(if (active) colors.primaryGlow else Color.White.copy(alpha = 0.45f))
                  )
                }
              }
            }
          }
          Text(
            text = "@${currentSlide.channelHandle}",
            style = MaterialTheme.typography.titleMedium,
            color = Color.White,
          )
          Text(
            text = "${currentSlide.title} • ${formatFileBytes(currentSlide.fileSizeBytes)}",
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.85f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}

@OptIn(UnstableApi::class)
@Composable
private fun PlayerPageContent(
  item: DownloadedMediaEntity,
  isActivePage: Boolean,
  fileExists: Boolean,
  showControls: Boolean,
  controlsInteractionTick: Int,
  onControlsInteracted: () -> Unit,
  onToggleControls: () -> Unit,
  onHideControls: () -> Unit,
  playbackSpeed: Float,
  autoAdvance: Boolean,
  onCycleSpeed: () -> Unit,
  onToggleOrientation: () -> Unit,
  onToggleAutoAdvance: () -> Unit,
  onCompleted: () -> Unit,
  onShare: () -> Unit,
  onDelete: () -> Unit,
  onClose: () -> Unit,
) {
  val context = LocalContext.current
  val view = LocalView.current
  val haptic = LocalHapticFeedback.current
  val colors = NexoTheme.colors

  var isPlaying by remember { mutableStateOf(true) }
  var isVideoRendered by remember(item.id) { mutableStateOf(false) }
  var hasVideoDecodeError by remember(item.id, isActivePage) { mutableStateOf(false) }
  var preferSoftwareDecoder by remember(item.id, isActivePage) { mutableStateOf(false) }
  var decoderRetryNonce by remember(item.id, isActivePage) { mutableIntStateOf(0) }
  var resumePositionMs by remember(item.id) { mutableLongStateOf(0L) }
  var decodeSpecSummary by remember(item.id, isActivePage) { mutableStateOf<String?>(null) }
  var isVideoPlayabilityChecked by remember(item.id, isActivePage) {
    mutableStateOf(item.mediaType != MediaType.VIDEO)
  }
  var isVideoTrackSupported by remember(item.id, isActivePage) { mutableStateOf(true) }
  var durationMs by remember(item.id) { mutableLongStateOf(0L) }
  var positionMs by remember(item.id) { mutableLongStateOf(0L) }
  var exoPlayer by remember { mutableStateOf<ExoPlayer?>(null) }
  var isHolding2x by remember(item.id) { mutableStateOf(false) }
  var seekIndicatorText by remember(item.id) { mutableStateOf<String?>(null) }
  var seekIndicatorLeft by remember(item.id) { mutableStateOf(false) }
  var seekIndicatorTick by remember(item.id) { mutableIntStateOf(0) }

  val effectiveSpeed = if (isHolding2x) 2.0f else playbackSpeed

  // Keep screen awake while video is actively playing on the visible page
  val shouldKeepScreenOn =
    isActivePage && isPlaying && fileExists && !hasVideoDecodeError && item.mediaType == MediaType.VIDEO
  DisposableEffect(view, shouldKeepScreenOn) {
    view.keepScreenOn = shouldKeepScreenOn
    onDispose {
      view.keepScreenOn = false
    }
  }

  // Auto-hide controls after 3s during active playback
  LaunchedEffect(showControls, isActivePage, isPlaying, isHolding2x, controlsInteractionTick) {
    if (showControls && isActivePage && isPlaying && !isHolding2x && item.mediaType != MediaType.PHOTO_SLIDE) {
      delay(3000L)
      onHideControls()
    }
  }

  // Clear -10s / +10s double-tap seek indicator shortly after feedback
  LaunchedEffect(seekIndicatorTick) {
    if (seekIndicatorTick > 0) {
      delay(750L)
      seekIndicatorText = null
    }
  }

  // Pre-flight check: inspect video stream via MediaExtractor before ExoPlayer configures MediaCodec
  // so clearly unsupported 4K 10-bit HDR streams show the external-player fallback cleanly,
  // while standard <=1080p SDR streams (e.g., 720p HEVC/H.264) are allowed through to ExoPlayer + SW fallback.
  LaunchedEffect(item.id, isActivePage, fileExists) {
    if (!isActivePage || !fileExists || item.mediaType != MediaType.VIDEO) {
      isVideoPlayabilityChecked = true
      isVideoTrackSupported = true
    } else {
      isVideoPlayabilityChecked = false
      val check = withContext(Dispatchers.IO) { inspectVideoPlayability(context, Uri.parse(item.localUri)) }
      isVideoTrackSupported = check.isSupported
      decodeSpecSummary = check.specSummary
      if (!check.isSupported) {
        hasVideoDecodeError = true
        isPlaying = false
      }
      isVideoPlayabilityChecked = true
    }
  }

  // Detect audio-only / black-frame decode failure: first automatically fall back from HW to SW decoder,
  // and only show the error card if software decoding also fails to render frames.
  LaunchedEffect(
    item.id,
    isActivePage,
    isPlaying,
    isVideoRendered,
    fileExists,
    isVideoTrackSupported,
    preferSoftwareDecoder,
    decoderRetryNonce,
  ) {
    if (
      isActivePage &&
        fileExists &&
        item.mediaType == MediaType.VIDEO &&
        isVideoTrackSupported &&
        isPlaying &&
        !isVideoRendered &&
        !hasVideoDecodeError
    ) {
      val waitMs = if (!preferSoftwareDecoder) 1800L else 2800L
      delay(waitMs)
      if (!isVideoRendered) {
        val currentPlayer = exoPlayer
        val isProgressing =
          positionMs >= 350L ||
            currentPlayer?.isPlaying == true ||
            currentPlayer?.playbackState == Player.STATE_READY
        if (isProgressing) {
          if (!preferSoftwareDecoder) {
            resumePositionMs = (currentPlayer?.currentPosition ?: positionMs).coerceAtLeast(0L)
            preferSoftwareDecoder = true
          } else {
            hasVideoDecodeError = true
          }
        }
      }
    }
  }

  DisposableEffect(
    item.id,
    isActivePage,
    fileExists,
    isVideoPlayabilityChecked,
    isVideoTrackSupported,
    preferSoftwareDecoder,
    decoderRetryNonce,
  ) {
    if (
      !isActivePage ||
        !fileExists ||
        item.mediaType == MediaType.PHOTO_SLIDE ||
        !isVideoPlayabilityChecked ||
        !isVideoTrackSupported
    ) {
      if (!isActivePage) {
        isVideoRendered = false
        hasVideoDecodeError = false
        preferSoftwareDecoder = false
      }
      onDispose {}
    } else {
      val renderersFactory =
        DefaultRenderersFactory(context).apply {
          if (preferSoftwareDecoder) {
            setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
            setMediaCodecSelector(SoftwareFirstMediaCodecSelector)
          } else {
            setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
          }
          setEnableDecoderFallback(true)
        }

      val trackSelector =
        DefaultTrackSelector(context).apply {
          parameters =
            buildUponParameters()
              .setAllowVideoMixedMimeTypeAdaptiveness(true)
              .setAllowVideoNonSeamlessAdaptiveness(true)
              .setExceedVideoConstraintsIfNecessary(true)
              .setExceedRendererCapabilitiesIfNecessary(true)
              .build()
        }

      val startSeekMs = resumePositionMs.coerceAtLeast(0L)
      val player =
        ExoPlayer.Builder(context, renderersFactory)
          .setTrackSelector(trackSelector)
          .build()
          .apply {
            setAudioAttributes(
              AudioAttributes.Builder()
                .setContentType(
                  if (item.mediaType == MediaType.AUDIO) C.AUDIO_CONTENT_TYPE_MUSIC
                  else C.AUDIO_CONTENT_TYPE_MOVIE
                )
                .setUsage(C.USAGE_MEDIA)
                .build(),
              true,
            )
            repeatMode = if (autoAdvance) Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ONE
            setPlaybackSpeed(effectiveSpeed)
            setMediaItem(MediaItem.fromUri(Uri.parse(item.localUri)))
            if (startSeekMs > 0L) {
              seekTo(startSeekMs)
            }
            playWhenReady = true
          }

      val listener =
        object : Player.Listener {
          override fun onRenderedFirstFrame() {
            isVideoRendered = true
            hasVideoDecodeError = false
            resumePositionMs = 0L
          }

          override fun onTracksChanged(tracks: Tracks) {
            if (item.mediaType == MediaType.VIDEO) {
              val videoGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
              if (videoGroups.isNotEmpty() && videoGroups.none { it.isSupported }) {
                if (!preferSoftwareDecoder) {
                  resumePositionMs = player.currentPosition.coerceAtLeast(0L)
                  preferSoftwareDecoder = true
                } else {
                  hasVideoDecodeError = true
                  isPlaying = false
                  runCatching { player.pause() }
                }
              }
            }
          }

          override fun onIsPlayingChanged(playing: Boolean) {
            isPlaying = playing
          }

          override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) {
              durationMs = player.duration.coerceAtLeast(1L)
            } else if (playbackState == Player.STATE_ENDED && autoAdvance) {
              onCompleted()
            }
          }

          override fun onPlayerError(error: PlaybackException) {
            if (!preferSoftwareDecoder && item.mediaType == MediaType.VIDEO) {
              resumePositionMs = player.currentPosition.coerceAtLeast(0L)
              preferSoftwareDecoder = true
            } else {
              hasVideoDecodeError = true
              isPlaying = false
            }
          }
        }
      player.addListener(listener)
      player.prepare()
      exoPlayer = player

      onDispose {
        isHolding2x = false
        isVideoRendered = false
        player.removeListener(listener)
        runCatching {
          player.stop()
          player.release()
        }
        if (exoPlayer === player) exoPlayer = null
      }
    }
  }

  LaunchedEffect(effectiveSpeed, exoPlayer) {
    exoPlayer?.setPlaybackSpeed(effectiveSpeed)
  }

  LaunchedEffect(autoAdvance, exoPlayer) {
    exoPlayer?.repeatMode = if (autoAdvance) Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ONE
  }

  LaunchedEffect(isActivePage, exoPlayer, isPlaying) {
    while (isActivePage && exoPlayer != null) {
      val player = exoPlayer
      if (player != null && player.playbackState != Player.STATE_IDLE) {
        positionMs = player.currentPosition.coerceAtLeast(0L)
        if (player.duration > 0L) {
          durationMs = player.duration
        }
      }
      delay(200L)
    }
  }

  Box(
    modifier =
      Modifier
        .fillMaxSize()
        .pointerInput(exoPlayer, fileExists, isPlaying) {
          detectTapGestures(
            onTap = { onToggleControls() },
            onDoubleTap = { offset ->
              val player = exoPlayer ?: return@detectTapGestures
              val isLeft = offset.x < size.width / 2f
              val delta = if (isLeft) -10_000L else 10_000L
              val maxDur = durationMs.coerceAtLeast(player.duration.coerceAtLeast(1L))
              val nextPos = (player.currentPosition + delta).coerceIn(0L, maxDur)
              player.seekTo(nextPos)
              positionMs = nextPos
              seekIndicatorLeft = isLeft
              seekIndicatorText = if (isLeft) "-10s" else "+10s"
              seekIndicatorTick++
              haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            },
            onLongPress = {
              if (fileExists && item.mediaType == MediaType.VIDEO && isPlaying) {
                isHolding2x = true
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
              }
            },
            onPress = {
              try {
                tryAwaitRelease()
              } finally {
                isHolding2x = false
              }
            },
          )
        }
  ) {
    if (!fileExists) {
      Column(
        modifier = Modifier.align(Alignment.Center).padding(NexoSpacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = colors.errorCoral, modifier = Modifier.size(48.dp))
        Text(stringResource(R.string.player_file_missing), color = Color.White, style = MaterialTheme.typography.titleMedium)
      }
    } else if (item.mediaType == MediaType.AUDIO) {
      Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Surface(
          shape = RoundedCornerShape(28.dp),
          color = colors.surfaceElevated,
          modifier = Modifier.size(128.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.AudioFile,
            contentDescription = item.title,
            tint = colors.primaryGlow,
            modifier = Modifier.padding(28.dp),
          )
        }
      }
    } else {
      Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (isActivePage) {
          AndroidView(
            factory = { ctx ->
              (LayoutInflater.from(ctx).inflate(R.layout.nexo_player_view, null, false) as PlayerView).apply {
                useController = false
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                setKeepContentOnPlayerReset(false)
                player = exoPlayer
              }
            },
            update = { pv ->
              if (pv.player !== exoPlayer) {
                pv.player = exoPlayer
              }
            },
            onRelease = { pv ->
              pv.player = null
            },
            modifier = Modifier.fillMaxSize(),
          )
        }

        if (!isVideoRendered || !isActivePage) {
          LocalMediaThumbnail(
            localUri = item.localUri,
            mediaType = item.mediaType,
            contentDescription = item.title,
            modifier = Modifier.fillMaxSize(),
          )
        }

        if (hasVideoDecodeError && isActivePage) {
          Surface(
            shape = RoundedCornerShape(18.dp),
            color = Color.Black.copy(alpha = 0.82f),
            modifier =
              Modifier
                .align(Alignment.Center)
                .padding(NexoSpacing.xl)
                .testTag("player_decode_error_card"),
          ) {
            Column(
              modifier = Modifier.padding(NexoSpacing.lg),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = colors.warningAmber,
                modifier = Modifier.size(36.dp),
              )
              Text(
                text = stringResource(R.string.player_video_decode_error),
                color = Color.White,
                style = MaterialTheme.typography.bodyMedium,
              )
              if (!decodeSpecSummary.isNullOrBlank()) {
                Text(
                  text = decodeSpecSummary.orEmpty(),
                  color = Color.White.copy(alpha = 0.72f),
                  style = MaterialTheme.typography.labelSmall,
                )
              }
              Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                OutlinedButton(
                  onClick = {
                    isVideoTrackSupported = true
                    hasVideoDecodeError = false
                    isVideoRendered = false
                    preferSoftwareDecoder = !preferSoftwareDecoder
                    decoderRetryNonce++
                    isPlaying = true
                  },
                  modifier = Modifier.testTag("player_retry_decoder_btn"),
                ) {
                  Icon(Icons.Rounded.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.size(6.dp))
                  Text(
                    text = stringResource(
                      if (preferSoftwareDecoder) R.string.player_retry_playback
                      else R.string.player_try_sw_decoder
                    ),
                    color = Color.White,
                  )
                }
                Button(
                  onClick = {
                    runCatching {
                      val intent =
                        Intent(Intent.ACTION_VIEW).apply {
                          setDataAndType(Uri.parse(item.localUri), "video/mp4")
                          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                      context.startActivity(Intent.createChooser(intent, item.title))
                    }
                  },
                  colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
                  modifier = Modifier.testTag("player_open_external_btn"),
                ) {
                  Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(Modifier.size(6.dp))
                  Text(stringResource(R.string.player_open_external))
                }
              }
            }
          }
        }
      }
    }

    // Hold-to-2x speed pill indicator
    AnimatedVisibility(
      visible = isHolding2x,
      enter = fadeIn(),
      exit = fadeOut(),
      modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 16.dp),
    ) {
      Surface(
        shape = RoundedCornerShape(999.dp),
        color = Color.Black.copy(alpha = 0.72f),
        modifier = Modifier.testTag("player_2x_badge"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Icon(Icons.Rounded.Speed, contentDescription = null, tint = colors.primaryGlow, modifier = Modifier.size(16.dp))
          Text(
            text = stringResource(R.string.player_holding_2x),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
          )
        }
      }
    }

    // Double-tap -10s / +10s feedback pill
    AnimatedVisibility(
      visible = seekIndicatorText != null,
      enter = fadeIn(),
      exit = fadeOut(),
      modifier =
        Modifier
          .align(if (seekIndicatorLeft) Alignment.CenterStart else Alignment.CenterEnd)
          .padding(horizontal = 32.dp),
    ) {
      Surface(
        shape = RoundedCornerShape(999.dp),
        color = Color.Black.copy(alpha = 0.7f),
        modifier = Modifier.testTag("player_seek_badge"),
      ) {
        Text(
          text = seekIndicatorText.orEmpty(),
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          color = Color.White,
          modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
      }
    }

    AnimatedVisibility(
      visible = showControls,
      enter = fadeIn(),
      exit = fadeOut(),
      modifier = Modifier.fillMaxSize(),
    ) {
      Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f))) {
        PlayerTopBar(
          onClose = onClose,
          onHideControls = onHideControls,
          onToggleOrientation = onToggleOrientation,
          onShare = onShare,
          onDelete = onDelete,
          modifier = Modifier.align(Alignment.TopCenter),
        )

        // Center Play/Pause
        if (fileExists && item.mediaType != MediaType.PHOTO_SLIDE) {
          Surface(
            onClick = {
              onControlsInteracted()
              val player = exoPlayer ?: return@Surface
              if (player.isPlaying) {
                player.pause()
              } else {
                if (player.playbackState == Player.STATE_ENDED) {
                  player.seekTo(0L)
                }
                player.play()
              }
            },
            shape = RoundedCornerShape(999.dp),
            color = Color.Black.copy(alpha = 0.55f),
            modifier = Modifier.align(Alignment.Center).size(64.dp),
          ) {
            Icon(
              imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
              contentDescription = null,
              tint = Color.White,
              modifier = Modifier.padding(16.dp),
            )
          }
        }

        // Bottom Metadata + Scrubbing + Speed
        Column(
          modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(NexoSpacing.md),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = "@${item.channelHandle}",
              style = MaterialTheme.typography.titleMedium,
              color = Color.White,
            )
            if (!decodeSpecSummary.isNullOrBlank() && item.mediaType == MediaType.VIDEO) {
              Surface(
                shape = RoundedCornerShape(6.dp),
                color = Color.White.copy(alpha = 0.16f),
              ) {
                Text(
                  text = decodeSpecSummary.orEmpty(),
                  style = MaterialTheme.typography.labelSmall,
                  color = Color.White.copy(alpha = 0.9f),
                  maxLines = 1,
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
              }
            }
          }
          Text(
            text = "${item.title} • ${formatFileBytes(item.fileSizeBytes)}",
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.85f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          if (fileExists && item.mediaType != MediaType.PHOTO_SLIDE) {
            Spacer(Modifier.height(6.dp))
            Slider(
              value = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f,
              onValueChange = { frac ->
                onControlsInteracted()
                val target = (frac * durationMs.coerceAtLeast(1L)).toLong()
                positionMs = target
                exoPlayer?.seekTo(target)
              },
              colors = SliderDefaults.colors(thumbColor = colors.primary, activeTrackColor = colors.primary),
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "${formatDurationSec((positionMs / 1000L).toInt())} / ${formatDurationSec((durationMs / 1000L).toInt())}",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
              )
              Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (item.mediaType == MediaType.VIDEO) {
                  Surface(
                    modifier =
                      Modifier
                        .clickable {
                          onControlsInteracted()
                          resumePositionMs = (exoPlayer?.currentPosition ?: positionMs).coerceAtLeast(0L)
                          hasVideoDecodeError = false
                          isVideoRendered = false
                          preferSoftwareDecoder = !preferSoftwareDecoder
                          decoderRetryNonce++
                        }
                        .testTag("player_decoder_mode_btn"),
                    shape = RoundedCornerShape(10.dp),
                    color = if (preferSoftwareDecoder) colors.infoCyan.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.18f),
                  ) {
                    Row(
                      modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                      Icon(Icons.Rounded.Memory, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                      Text(
                        text = if (preferSoftwareDecoder) "SW" else "HW",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                      )
                    }
                  }
                }
                Surface(
                  modifier = Modifier.clickable(onClick = onCycleSpeed).testTag("player_speed_btn"),
                  shape = RoundedCornerShape(10.dp),
                  color = Color.White.copy(alpha = 0.18f),
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                  ) {
                    Icon(Icons.Rounded.Speed, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Text("${playbackSpeed}x", style = MaterialTheme.typography.labelSmall, color = Color.White)
                  }
                }
                Surface(
                  modifier = Modifier.clickable(onClick = onToggleAutoAdvance),
                  shape = RoundedCornerShape(10.dp),
                  color = if (autoAdvance) colors.primary.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.18f),
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                  ) {
                    Icon(Icons.Rounded.Repeat, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Text(
                      text = stringResource(if (autoAdvance) R.string.player_autoplay_on else R.string.player_autoplay_off),
                      style = MaterialTheme.typography.labelSmall,
                      color = Color.White,
                    )
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun PlayerTopBar(
  onClose: () -> Unit,
  onHideControls: () -> Unit,
  onToggleOrientation: () -> Unit,
  onShare: () -> Unit,
  onDelete: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = NexoTheme.colors
  Row(
    modifier = modifier.fillMaxWidth().statusBarsPadding().padding(NexoSpacing.sm),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    IconButton(onClick = onClose, modifier = Modifier.testTag("player_back_btn")) {
      Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back), tint = Color.White)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
      IconButton(onClick = onHideControls, modifier = Modifier.testTag("player_clean_mode_btn")) {
        Icon(Icons.Rounded.VisibilityOff, contentDescription = stringResource(R.string.player_clean_mode), tint = Color.White)
      }
      IconButton(onClick = onToggleOrientation, modifier = Modifier.testTag("player_rotate_btn")) {
        Icon(Icons.Rounded.ScreenRotation, contentDescription = stringResource(R.string.player_rotate), tint = Color.White)
      }
      IconButton(onClick = onShare) {
        Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.action_share), tint = Color.White)
      }
      IconButton(onClick = onDelete) {
        Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.action_delete), tint = colors.errorCoral)
      }
    }
  }
}

private data class VideoPlayabilityResult(
  val isSupported: Boolean,
  val specSummary: String? = null,
)

private fun inspectVideoPlayability(context: Context, uri: Uri): VideoPlayabilityResult {
  val extractor = MediaExtractor()
  return try {
    if (uri.scheme == "file") {
      extractor.setDataSource(uri.path.orEmpty())
    } else {
      extractor.setDataSource(context, uri, null)
    }
    for (i in 0 until extractor.trackCount) {
      val format = extractor.getTrackFormat(i)
      val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
      if (!mime.startsWith("video/", ignoreCase = true)) continue
      val width = if (format.containsKey(MediaFormat.KEY_WIDTH)) format.getInteger(MediaFormat.KEY_WIDTH) else 0
      val height = if (format.containsKey(MediaFormat.KEY_HEIGHT)) format.getInteger(MediaFormat.KEY_HEIGHT) else 0
      val fps =
        if (format.containsKey(MediaFormat.KEY_FRAME_RATE)) {
          runCatching { format.getFloat(MediaFormat.KEY_FRAME_RATE) }.getOrNull()
            ?: runCatching { format.getInteger(MediaFormat.KEY_FRAME_RATE).toFloat() }.getOrDefault(0f)
        } else {
          0f
        }
      val isHdr = isHdrVideoFormat(mime, format)
      val supported =
        DeviceCodecSupport.canDecodeVideoFormat(
          mime = mime,
          width = width,
          height = height,
          fps = fps,
          isTenBitHdr = isHdr,
          mediaFormat = format,
        )
      val codecLabel =
        when (mime.lowercase()) {
          "video/hevc" -> if (isHdr) "HEVC 10-bit HDR" else "HEVC"
          "video/av01" -> if (isHdr) "AV1 10-bit HDR" else "AV1"
          "video/avc" -> "H.264"
          else -> mime.substringAfter('/')
        }
      val spec =
        buildList {
          if (width > 0 && height > 0) add("${width}×${height}")
          if (codecLabel.isNotBlank()) add(codecLabel)
          if (fps > 1f) add("${kotlin.math.round(fps).toInt()}fps")
        }.joinToString(" • ").ifBlank { null }
      return VideoPlayabilityResult(isSupported = supported, specSummary = spec)
    }
    VideoPlayabilityResult(isSupported = false)
  } catch (_: Throwable) {
    VideoPlayabilityResult(isSupported = true)
  } finally {
    runCatching { extractor.release() }
  }
}

private fun isHdrVideoFormat(mime: String, format: MediaFormat): Boolean {
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && format.containsKey(MediaFormat.KEY_COLOR_TRANSFER)) {
    val transfer = format.getInteger(MediaFormat.KEY_COLOR_TRANSFER)
    if (transfer == MediaFormat.COLOR_TRANSFER_ST2084 || transfer == MediaFormat.COLOR_TRANSFER_HLG) {
      return true
    }
  }
  if (format.containsKey(MediaFormat.KEY_PROFILE)) {
    val profile = format.getInteger(MediaFormat.KEY_PROFILE)
    val lowerMime = mime.lowercase()
    if (
      lowerMime == "video/hevc" &&
        (profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10 ||
          (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
            (profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10 ||
              (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10Plus))))
    ) {
      return true
    }
    if (
      lowerMime == "video/av01" &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
        (profile == MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10 ||
          profile == MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10HDR10 ||
          profile == MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10HDR10Plus)
    ) {
      return true
    }
  }
  return false
}

@OptIn(UnstableApi::class)
private val SoftwareFirstMediaCodecSelector =
  MediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
    val defaults =
      MediaCodecSelector.DEFAULT.getDecoderInfos(
        mimeType,
        requiresSecureDecoder,
        requiresTunnelingDecoder,
      )
    val software =
      defaults.filter { info ->
        info.softwareOnly ||
          !info.hardwareAccelerated ||
          !DeviceCodecSupport.isHardwareAcceleratedCodecName(info.name)
      }
    val hardware = defaults.filterNot { it in software }
    if (software.isNotEmpty()) software + hardware else defaults
  }

