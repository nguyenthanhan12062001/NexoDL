package com.example.ui.screens

import android.content.pm.ActivityInfo
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.os.Build
import android.view.Surface
import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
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
  val colors = NexoTheme.colors
  val scope = rememberCoroutineScope()

  if (playlist.isEmpty()) {
    LaunchedEffect(Unit) { onClose() }
    return
  }

  val pagerState =
    rememberPagerState(
      initialPage = initialIndex.coerceIn(0, playlist.lastIndex),
      pageCount = { playlist.size },
    )

  var isLandscape by remember { mutableStateOf(false) }
  var autoAdvance by remember { mutableStateOf(true) }
  var playbackSpeed by remember { mutableFloatStateOf(1.0f) }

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
      key = { idx -> playlist[idx].id },
      modifier = Modifier.fillMaxSize(),
    ) { page ->
      val item = playlist[page]
      val isActivePage = pagerState.currentPage == page
      val fileExists = remember(item.localUri) { isFilePresent(item.localUri) }

      PlayerPageContent(
        item = item,
        isActivePage = isActivePage,
        fileExists = fileExists,
        playbackSpeed = playbackSpeed,
        autoAdvance = autoAdvance,
        onCycleSpeed = {
          val speeds = listOf(0.5f, 1.0f, 1.25f, 1.5f, 2.0f)
          val idx = speeds.indexOf(playbackSpeed)
          playbackSpeed = speeds[(idx + 1) % speeds.size]
        },
        onToggleOrientation = {
          isLandscape = !isLandscape
          activity?.requestedOrientation =
            if (isLandscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        },
        onToggleAutoAdvance = { autoAdvance = !autoAdvance },
        onCompleted = {
          if (autoAdvance && page < playlist.lastIndex) {
            scope.launch { pagerState.animateScrollToPage(page + 1) }
          }
        },
        onShare = {
          val mime =
            when (item.mediaType) {
              MediaType.VIDEO -> "video/mp4"
              MediaType.PHOTO_SLIDE -> "image/jpeg"
              MediaType.AUDIO -> "audio/mpeg"
            }
          shareMediaUri(context, item.localUri, item.title, mime)
        },
        onDelete = {
          onDeleteItem(item)
          if (playlist.size <= 1) onClose()
        },
        onClose = {
          activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
          onClose()
        },
      )
    }
  }
}

@Composable
private fun PlayerPageContent(
  item: DownloadedMediaEntity,
  isActivePage: Boolean,
  fileExists: Boolean,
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
  val colors = NexoTheme.colors

  var showControls by remember { mutableStateOf(true) }
  var isPlaying by remember { mutableStateOf(true) }
  var isVideoRendered by remember(item.id) { mutableStateOf(false) }
  var durationMs by remember(item.id) { mutableIntStateOf(0) }
  var positionMs by remember(item.id) { mutableIntStateOf(0) }
  var videoWidth by remember(item.id) { mutableIntStateOf(0) }
  var videoHeight by remember(item.id) { mutableIntStateOf(0) }
  var activeSurface by remember(item.id) { mutableStateOf<Surface?>(null) }
  var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }

  DisposableEffect(item.id, isActivePage, fileExists) {
    if (!isActivePage || !fileExists || item.mediaType == MediaType.PHOTO_SLIDE) {
      isVideoRendered = false
      onDispose {}
    } else {
      val mp =
        MediaPlayer().apply {
          runCatching {
            setDataSource(context, Uri.parse(item.localUri))
            if (item.mediaType == MediaType.VIDEO) {
              activeSurface?.takeIf { it.isValid }?.let { setSurface(it) }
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
              }
              false
            }
            setOnPreparedListener { prepared ->
              if (item.mediaType == MediaType.VIDEO) {
                activeSurface?.takeIf { it.isValid }?.let { runCatching { prepared.setSurface(it) } }
              }
              durationMs = prepared.duration.coerceAtLeast(1)
              if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                runCatching {
                  prepared.playbackParams = PlaybackParams().setSpeed(playbackSpeed)
                }
              }
              prepared.isLooping = !autoAdvance
              prepared.start()
              isPlaying = true
              isVideoRendered = true
            }
            setOnCompletionListener {
              if (autoAdvance) onCompleted()
            }
            setOnErrorListener { _, _, _ ->
              isPlaying = false
              true
            }
            prepareAsync()
          }
        }
      mediaPlayer = mp
      onDispose {
        isVideoRendered = false
        runCatching {
          mp.setSurface(null)
          if (mp.isPlaying) mp.stop()
        }
        runCatching { mp.release() }
        if (mediaPlayer == mp) mediaPlayer = null
      }
    }
  }

  // Bind surface whenever TextureView surface becomes available or recreates
  LaunchedEffect(mediaPlayer, activeSurface, isActivePage) {
    val mp = mediaPlayer ?: return@LaunchedEffect
    if (isActivePage && item.mediaType == MediaType.VIDEO) {
      activeSurface?.takeIf { it.isValid }?.let { surface ->
        runCatching { mp.setSurface(surface) }
      }
    }
  }

  LaunchedEffect(playbackSpeed, mediaPlayer) {
    val mp = mediaPlayer ?: return@LaunchedEffect
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
      runCatching { mp.playbackParams = PlaybackParams().setSpeed(playbackSpeed) }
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
        .pointerInput(mediaPlayer) {
          detectTapGestures(
            onTap = { showControls = !showControls },
            onDoubleTap = { offset ->
              val mp = mediaPlayer ?: return@detectTapGestures
              val delta = if (offset.x < size.width / 2f) -10_000 else 10_000
              val nextPos = (mp.currentPosition + delta).coerceIn(0, durationMs)
              mp.seekTo(nextPos)
              positionMs = nextPos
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
    } else if (item.mediaType == MediaType.PHOTO_SLIDE) {
      AsyncImage(
        model = item.localUri,
        contentDescription = item.title,
        contentScale = ContentScale.Fit,
        modifier = Modifier.fillMaxSize(),
      )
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

        // TextureView composites properly inside Compose VerticalPager without SurfaceView Z-order blackouts
        AndroidView(
          factory = { ctx ->
            TextureView(ctx).apply {
              isOpaque = false
              surfaceTextureListener =
                object : TextureView.SurfaceTextureListener {
                  override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                    activeSurface?.release()
                    activeSurface = Surface(st)
                  }

                  override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {}

                  override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                    runCatching { mediaPlayer?.setSurface(null) }
                    activeSurface?.release()
                    activeSurface = null
                    return true
                  }

                  override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
                }
            }
          },
          modifier = boxModifier,
        )

        // Show decoded thumbnail frame cleanly until MediaPlayer renders first frame on the TextureView
        if (!isVideoRendered || !isActivePage) {
          LocalMediaThumbnail(
            localUri = item.localUri,
            mediaType = item.mediaType,
            contentDescription = item.title,
            modifier = boxModifier,
          )
        }
      }
    }

    AnimatedVisibility(
      visible = showControls,
      modifier = Modifier.fillMaxSize(),
    ) {
      Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f))) {
        // Top Bar
        Row(
          modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().statusBarsPadding().padding(NexoSpacing.sm),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          IconButton(onClick = onClose, modifier = Modifier.testTag("player_back_btn")) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back), tint = Color.White)
          }
          Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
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

        // Center Play/Pause
        if (fileExists && item.mediaType != MediaType.PHOTO_SLIDE) {
          Surface(
            onClick = {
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
