package com.example.ui.screens

import android.content.Intent
import android.content.pm.ActivityInfo
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.os.Build
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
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
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.DownloadedMediaEntity
import com.example.extractor.MediaType
import com.example.ui.LocaleHelper
import com.example.ui.components.LocalMediaThumbnail
import com.example.ui.components.formatDurationSec
import com.example.ui.components.formatFileBytes
import com.example.ui.components.shareMediaUri
import com.example.ui.theme.NexoSpacing
import com.example.ui.theme.NexoTheme
import kotlin.math.min
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
  var durationMs by remember(item.id) { mutableIntStateOf(0) }
  var positionMs by remember(item.id) { mutableIntStateOf(0) }
  var videoWidth by remember(item.id) { mutableIntStateOf(0) }
  var videoHeight by remember(item.id) { mutableIntStateOf(0) }
  var activeHolder by remember(item.id) { mutableStateOf<SurfaceHolder?>(null) }
  var isSurfaceReady by remember(item.id) { mutableStateOf(false) }
  var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
  var isHolding2x by remember(item.id) { mutableStateOf(false) }
  var seekIndicatorText by remember(item.id) { mutableStateOf<String?>(null) }
  var seekIndicatorLeft by remember(item.id) { mutableStateOf(false) }
  var seekIndicatorTick by remember(item.id) { mutableIntStateOf(0) }

  val effectiveSpeed = if (isHolding2x) 2.0f else playbackSpeed

  // Keep screen awake while video is actively playing on the visible page
  val shouldKeepScreenOn = isActivePage && isPlaying && fileExists && item.mediaType == MediaType.VIDEO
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

  // Detect audio-only / black-frame 4K decode failure if playback starts but zero video frames render
  LaunchedEffect(item.id, isActivePage, isPlaying, isVideoRendered, fileExists) {
    if (isActivePage && fileExists && item.mediaType == MediaType.VIDEO && isPlaying && !isVideoRendered) {
      delay(2800L)
      if (!isVideoRendered && (positionMs >= 1000 || runCatching { mediaPlayer?.isPlaying == true }.getOrDefault(false))) {
        hasVideoDecodeError = true
      }
    }
  }

  val holderReady = item.mediaType != MediaType.VIDEO || (isSurfaceReady && activeHolder != null)

  DisposableEffect(item.id, isActivePage, fileExists, holderReady) {
    if (!isActivePage || !fileExists || item.mediaType == MediaType.PHOTO_SLIDE || !holderReady) {
      if (!isActivePage) {
        isVideoRendered = false
        hasVideoDecodeError = false
      }
      onDispose {}
    } else {
      val mp =
        MediaPlayer().apply {
          runCatching {
            setDataSource(context, Uri.parse(item.localUri))
            if (item.mediaType == MediaType.VIDEO) {
              activeHolder?.let { setDisplay(it) }
              setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT)
            }
            setOnVideoSizeChangedListener { _, w, h ->
              if (w > 0 && h > 0) {
                videoWidth = w
                videoHeight = h
              }
            }
            setOnInfoListener { _, what, _ ->
              if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) {
                isVideoRendered = true
                hasVideoDecodeError = false
              }
              false
            }
            setOnPreparedListener { prepared ->
              if (item.mediaType == MediaType.VIDEO) {
                activeHolder?.let { runCatching { prepared.setDisplay(it) } }
              }
              durationMs = prepared.duration.coerceAtLeast(1)
              if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                runCatching {
                  prepared.playbackParams = PlaybackParams().setSpeed(effectiveSpeed)
                }
              }
              prepared.isLooping = !autoAdvance
              prepared.start()
              isPlaying = true
            }
            setOnCompletionListener {
              if (autoAdvance) onCompleted()
            }
            setOnErrorListener { _, _, _ ->
              hasVideoDecodeError = true
              isPlaying = false
              true
            }
            prepareAsync()
          }.onFailure {
            hasVideoDecodeError = true
          }
        }
      mediaPlayer = mp
      onDispose {
        isHolding2x = false
        isVideoRendered = false
        runCatching {
          mp.setDisplay(null)
          if (mp.isPlaying) mp.stop()
        }
        runCatching { mp.release() }
        if (mediaPlayer == mp) mediaPlayer = null
      }
    }
  }

  LaunchedEffect(effectiveSpeed, mediaPlayer) {
    val mp = mediaPlayer ?: return@LaunchedEffect
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
      runCatching { mp.playbackParams = PlaybackParams().setSpeed(effectiveSpeed) }
    }
  }

  LaunchedEffect(isActivePage, mediaPlayer, isPlaying) {
    while (isActivePage && mediaPlayer != null) {
      runCatching {
        if (mediaPlayer?.isPlaying == true) {
          positionMs = mediaPlayer?.currentPosition ?: 0
        }
      }
      delay(250L)
    }
  }

  Box(
    modifier =
      Modifier
        .fillMaxSize()
        .pointerInput(mediaPlayer, fileExists, isPlaying) {
          detectTapGestures(
            onTap = { onToggleControls() },
            onDoubleTap = { offset ->
              val mp = mediaPlayer ?: return@detectTapGestures
              val isLeft = offset.x < size.width / 2f
              val delta = if (isLeft) -10_000 else 10_000
              val nextPos = (mp.currentPosition + delta).coerceIn(0, durationMs)
              mp.seekTo(nextPos)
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
      BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
      ) {
        val boxModifier =
          if (videoWidth > 0 && videoHeight > 0 && maxWidth > 0.dp && maxHeight > 0.dp) {
            val scale = min(maxWidth.value / videoWidth.toFloat(), maxHeight.value / videoHeight.toFloat())
            Modifier.size((videoWidth * scale).dp, (videoHeight * scale).dp)
          } else {
            Modifier.fillMaxSize()
          }

        if (isActivePage) {
          AndroidView(
            factory = { ctx ->
              SurfaceView(ctx).apply {
                setZOrderOnTop(false)
                setZOrderMediaOverlay(false)
                holder.addCallback(
                  object : SurfaceHolder.Callback {
                    override fun surfaceCreated(h: SurfaceHolder) {
                      activeHolder = h
                      isSurfaceReady = true
                    }

                    override fun surfaceChanged(h: SurfaceHolder, format: Int, width: Int, height: Int) {
                      activeHolder = h
                      isSurfaceReady = true
                    }

                    override fun surfaceDestroyed(h: SurfaceHolder) {
                      isSurfaceReady = false
                      activeHolder = null
                      runCatching { mediaPlayer?.setDisplay(null) }
                    }
                  }
                )
              }
            },
            onRelease = { sv ->
              sv.visibility = View.GONE
              isSurfaceReady = false
              activeHolder = null
              runCatching { mediaPlayer?.setDisplay(null) }
            },
            modifier = boxModifier,
          )
        }

        if (!isVideoRendered || !isActivePage) {
          LocalMediaThumbnail(
            localUri = item.localUri,
            mediaType = item.mediaType,
            contentDescription = item.title,
            modifier = boxModifier,
          )
        }

        if (hasVideoDecodeError && isActivePage) {
          Surface(
            shape = RoundedCornerShape(18.dp),
            color = Color.Black.copy(alpha = 0.78f),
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
              val mp = mediaPlayer ?: return@Surface
              if (mp.isPlaying) {
                mp.pause()
                isPlaying = false
              } else {
                mp.start()
                isPlaying = true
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
          Text(
            text = "@${item.channelHandle}",
            style = MaterialTheme.typography.titleMedium,
            color = Color.White,
          )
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
              value = if (durationMs > 0) positionMs.toFloat() / durationMs.toFloat() else 0f,
              onValueChange = { frac ->
                onControlsInteracted()
                val target = (frac * durationMs).toInt()
                positionMs = target
                mediaPlayer?.seekTo(target)
              },
              colors = SliderDefaults.colors(thumbColor = colors.primary, activeTrackColor = colors.primary),
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "${formatDurationSec(positionMs / 1000)} / ${formatDurationSec(durationMs / 1000)}",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
              )
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                  modifier = Modifier.clickable(onClick = onCycleSpeed).testTag("player_speed_btn"),
                  shape = RoundedCornerShape(10.dp),
                  color = Color.White.copy(alpha = 0.18f),
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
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
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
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
