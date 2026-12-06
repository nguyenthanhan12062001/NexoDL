package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.extractor.DeviceCodecSupport
import com.example.extractor.MediaType
import com.example.ui.theme.NexoSpacing
import com.example.ui.theme.NexoTheme
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private object LocalVideoThumbCache {
  val lru = LruCache<String, ImageBitmap>(48)
  val failedUris = LruCache<String, Boolean>(128)
}

@Composable
fun LocalMediaThumbnail(
  localUri: String,
  mediaType: MediaType,
  contentDescription: String,
  modifier: Modifier = Modifier,
) {
  val colors = NexoTheme.colors
  val context = LocalContext.current

  when (mediaType) {
    MediaType.AUDIO -> {
      Box(
        modifier = modifier.background(colors.surfaceVariant),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = Icons.Rounded.AudioFile,
          contentDescription = contentDescription,
          tint = colors.primaryGlow,
          modifier = Modifier.size(36.dp),
        )
      }
    }
    MediaType.PHOTO_SLIDE -> {
      AsyncImage(
        model = localUri,
        contentDescription = contentDescription,
        contentScale = ContentScale.Crop,
        modifier = modifier,
      )
    }
    MediaType.VIDEO -> {
      var thumbnail by remember(localUri) { mutableStateOf(LocalVideoThumbCache.lru.get(localUri)) }

      LaunchedEffect(localUri) {
        if (
          thumbnail == null &&
            localUri.isNotBlank() &&
            LocalVideoThumbCache.failedUris.get(localUri) != true
        ) {
          val bmp = withContext(Dispatchers.IO) { loadVideoThumbnailBitmap(context, localUri) }
          if (bmp != null) {
            val img = bmp.asImageBitmap()
            LocalVideoThumbCache.lru.put(localUri, img)
            thumbnail = img
          } else {
            LocalVideoThumbCache.failedUris.put(localUri, true)
          }
        }
      }

      if (thumbnail != null) {
        Image(
          bitmap = thumbnail!!,
          contentDescription = contentDescription,
          contentScale = ContentScale.Crop,
          modifier = modifier,
        )
      } else {
        Box(
          modifier = modifier.background(colors.surfaceVariant),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Rounded.VideoFile,
            contentDescription = contentDescription,
            tint = colors.textMuted,
            modifier = Modifier.size(28.dp),
          )
        }
      }
    }
  }
}

internal fun loadVideoThumbnailBitmap(context: Context, uriString: String): Bitmap? {
  if (uriString.isBlank() || LocalVideoThumbCache.failedUris.get(uriString) == true) return null
  val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null

  val hasContent =
    if (uri.scheme == "file") {
      val file = File(uri.path.orEmpty())
      file.exists() && file.length() >= 128L
    } else {
      runCatching {
        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
          afd.length != 0L
        } ?: false
      }.getOrDefault(false)
    }
  if (!hasContent) return null

  if (!canExtractDecodableVideoFrame(context, uri)) {
    return null
  }

  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && uri.scheme == "content") {
    val fastThumb =
      runCatching { context.contentResolver.loadThumbnail(uri, Size(480, 640), null) }.getOrNull()
    if (fastThumb != null) return fastThumb
  }

  val retriever = MediaMetadataRetriever()
  return try {
    if (uri.scheme == "file") {
      retriever.setDataSource(uri.path.orEmpty())
    } else {
      val setViaFd =
        runCatching {
          context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            retriever.setDataSource(pfd.fileDescriptor)
            true
          } ?: false
        }.getOrDefault(false)
      if (!setViaFd) {
        retriever.setDataSource(context, uri)
      }
    }
    if (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) != "yes") {
      return null
    }
    retriever.embeddedPicture?.let { cover ->
      BitmapFactory.decodeByteArray(cover, 0, cover.size)?.let { return it }
    }
    val durationMs =
      retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
    val targetTimeUs = if (durationMs > 1000L) 500_000L else 0L
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
      retriever.getScaledFrameAtTime(
        targetTimeUs,
        MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
        480,
        640,
      )
    } else {
      retriever.getFrameAtTime(targetTimeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
    }
  } catch (_: Throwable) {
    null
  } finally {
    runCatching { retriever.release() }
  }
}

private fun canExtractDecodableVideoFrame(context: Context, uri: Uri): Boolean {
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
      val width =
        if (format.containsKey(MediaFormat.KEY_WIDTH)) format.getInteger(MediaFormat.KEY_WIDTH)
        else 0
      val height =
        if (format.containsKey(MediaFormat.KEY_HEIGHT)) format.getInteger(MediaFormat.KEY_HEIGHT)
        else 0
      if (width <= 0 || height <= 0) return false
      val fps =
        if (format.containsKey(MediaFormat.KEY_FRAME_RATE)) {
          runCatching { format.getFloat(MediaFormat.KEY_FRAME_RATE) }.getOrNull()
            ?: runCatching { format.getInteger(MediaFormat.KEY_FRAME_RATE).toFloat() }.getOrDefault(0f)
        } else {
          0f
        }
      val isTenBitHdr = isTenBitHdrFormat(mime, format)
      return DeviceCodecSupport.canDecodeVideoFormat(
        mime = mime,
        width = width,
        height = height,
        fps = fps,
        isTenBitHdr = isTenBitHdr,
        mediaFormat = format,
      )
    }
    false
  } catch (_: Throwable) {
    false
  } finally {
    runCatching { extractor.release() }
  }
}

private fun isTenBitHdrFormat(mime: String, format: MediaFormat): Boolean {
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && format.containsKey(MediaFormat.KEY_COLOR_TRANSFER)) {
    val transfer = format.getInteger(MediaFormat.KEY_COLOR_TRANSFER)
    if (
      transfer == MediaFormat.COLOR_TRANSFER_ST2084 ||
        transfer == MediaFormat.COLOR_TRANSFER_HLG
    ) {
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

fun formatCompactCount(count: Long): String =
  when {
    count >= 1_000_000L -> String.format(Locale.US, "%.1fM", count / 1_000_000.0)
    count >= 1_000L -> String.format(Locale.US, "%.1fK", count / 1_000.0)
    else -> count.toString()
  }

fun formatDurationSec(seconds: Int): String {
  if (seconds <= 0) return "00:00"
  val mins = seconds / 60
  val secs = seconds % 60
  return String.format(Locale.US, "%02d:%02d", mins, secs)
}

fun formatFileBytes(bytes: Long): String {
  if (bytes <= 0L) return "0 MB"
  val mb = bytes / (1024.0 * 1024.0)
  return if (mb >= 1024.0) {
    String.format(Locale.US, "%.2f GB", mb / 1024.0)
  } else {
    String.format(Locale.US, "%.1f MB", mb)
  }
}

fun shareMediaUri(context: Context, uriString: String, title: String, mimeType: String) {
  runCatching {
    val uri = Uri.parse(uriString)
    val intent =
      Intent(Intent.ACTION_SEND).apply {
        type = mimeType
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TEXT, title)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
    context.startActivity(Intent.createChooser(intent, title))
  }
}

fun shareTextContent(context: Context, text: String, title: String) {
  runCatching {
    val intent =
      Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
      }
    context.startActivity(Intent.createChooser(intent, title))
  }
}

@Composable
fun NexoEmptyState(
  icon: ImageVector,
  title: String,
  description: String,
  modifier: Modifier = Modifier,
) {
  val colors = NexoTheme.colors
  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = RoundedCornerShape(10.dp),
    color = colors.surface,
    border = BorderStroke(1.dp, colors.borderSubtle),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = NexoSpacing.xl, vertical = NexoSpacing.xxl),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
    ) {
      Surface(
        shape = RoundedCornerShape(8.dp),
        color = colors.surfaceElevated,
        border = BorderStroke(1.dp, colors.borderSubtle),
      ) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = colors.primary,
          modifier = Modifier.padding(14.dp).size(26.dp),
        )
      }
      Spacer(Modifier.height(NexoSpacing.md))
      Text(
        text = title,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        color = colors.textPrimary,
        textAlign = TextAlign.Center,
      )
      Spacer(Modifier.height(NexoSpacing.xs))
      Text(
        text = description,
        style = MaterialTheme.typography.bodyMedium,
        color = colors.textSecondary,
        textAlign = TextAlign.Center,
      )
    }
  }
}

@Composable
fun StatusPillBadge(
  text: String,
  tint: Color,
  icon: ImageVector? = null,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier,
    shape = RoundedCornerShape(4.dp),
    color = tint.copy(alpha = 0.12f),
    border = BorderStroke(1.dp, tint.copy(alpha = 0.42f)),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      if (icon != null) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = tint,
          modifier = Modifier.size(12.dp),
        )
      }
      Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = tint,
      )
    }
  }
}

@Composable
fun NexoScreenHeader(
  title: String,
  subtitle: String,
  icon: ImageVector,
  modifier: Modifier = Modifier,
  eyebrow: String? = null,
  trailingContent: (@Composable () -> Unit)? = null,
) {
  val colors = NexoTheme.colors
  Column(modifier = modifier.fillMaxWidth().padding(top = NexoSpacing.sm, bottom = NexoSpacing.sm)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        if (!eyebrow.isNullOrBlank()) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Box(
              modifier = Modifier.size(6.dp).background(colors.primary, RoundedCornerShape(1.dp))
            )
            Text(
              text = eyebrow.uppercase(),
              style = MaterialTheme.typography.labelSmall,
              color = colors.textMuted,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        Text(
          text = title,
          style = MaterialTheme.typography.headlineMedium,
          fontWeight = FontWeight.Bold,
          color = colors.textPrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        if (eyebrow.isNullOrBlank() && subtitle.isNotBlank()) {
          Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
      if (trailingContent != null) {
        Spacer(Modifier.width(8.dp))
        trailingContent()
      }
    }
  }
}
