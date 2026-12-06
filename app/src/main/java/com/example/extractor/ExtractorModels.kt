package com.example.extractor

import kotlinx.coroutines.flow.Flow

enum class MediaType {
  VIDEO,
  PHOTO_SLIDE,
  AUDIO,
}

enum class ScanMode {
  LATEST_30,
  ALL,
}

enum class ErrorKind {
  NONE,
  NO_INTERNET,
  RETRYABLE,
  VERIFICATION,
  PERMANENT,
}

enum class VideoQualityPreset(val code: String) {
  BEST_AVAILABLE("best"),
  HD_1080P("1080p"),
  HD_720P("720p"),
  SD_DATA_SAVER("sd");

  companion object {
    fun fromCode(code: String?): VideoQualityPreset =
      entries.firstOrNull { it.code == code } ?: BEST_AVAILABLE
  }
}

data class VideoQualityOption(
  val id: String,
  val resolutionLabel: String,
  val width: Int = 0,
  val height: Int = 0,
  val fps: Int = 0,
  val bitrate: Long = 0L,
  val dataSizeBytes: Long = 0L,
  val codec: String = "",
  val gearName: String = "",
  val url: String,
  val fallbackUrls: List<String> = emptyList(),
  val hasDetailedMetadata: Boolean = false,
) {
  val shortSide: Int
    get() =
      when {
        width > 0 && height > 0 -> minOf(width, height)
        width > 0 -> width
        height > 0 -> height
        else -> inferredShortSideFromLabel()
      }

  val isUltraHd: Boolean
    get() = shortSide >= 2000 || resolutionLabel == "4K"

  val is2kOrHigher: Boolean
    get() = shortSide >= 1400 || resolutionLabel == "4K" || resolutionLabel == "2K"

  val isHighFps: Boolean
    get() = fps >= 50

  val shortBadgeText: String
    get() = buildString {
      append(resolutionLabel)
      if (fps >= 50) {
        append(" ${fps}fps")
      }
    }

  val displayLabel: String
    get() = buildList {
      add(
        when (resolutionLabel) {
          "4K" -> "4K (2160p)"
          "2K" -> "2K (1440p)"
          else -> resolutionLabel
        }
      )
      if (fps > 0) add("${fps}fps")
      if (codec.isNotBlank()) add(codec)
    }.joinToString(" • ")

  private fun inferredShortSideFromLabel(): Int =
    when {
      resolutionLabel.contains("4K", ignoreCase = true) || resolutionLabel.contains("2160") -> 2160
      resolutionLabel.contains("2K", ignoreCase = true) || resolutionLabel.contains("1440") -> 1440
      resolutionLabel.contains("1080") -> 1080
      resolutionLabel.contains("720") -> 720
      resolutionLabel.contains("540") -> 540
      resolutionLabel.contains("480") -> 480
      resolutionLabel.contains("360") -> 360
      resolutionLabel.contains("HD", ignoreCase = true) -> 1080
      resolutionLabel.contains("SD", ignoreCase = true) -> 540
      else -> 0
    }
}

object VideoQualitySelector {
  fun resolveResolutionLabel(width: Int, height: Int, hintText: String = ""): String {
    val shortSide =
      when {
        width > 0 && height > 0 -> minOf(width, height)
        width > 0 -> width
        height > 0 -> height
        else -> 0
      }
    val longSide = maxOf(width, height)
    if (shortSide > 0) {
      return when {
        shortSide >= 2000 || longSide >= 3600 -> "4K"
        shortSide >= 1400 || longSide >= 2400 -> "2K"
        shortSide >= 1000 -> "1080p"
        shortSide >= 700 -> "720p"
        shortSide >= 500 -> "540p"
        shortSide >= 420 -> "480p"
        else -> "360p"
      }
    }
    val lower = hintText.lowercase()
    return when {
      lower.contains("2160") || lower.contains("4k") -> "4K"
      lower.contains("1440") || lower.contains("2k") -> "2K"
      lower.contains("1080") -> "1080p"
      lower.contains("720") -> "720p"
      lower.contains("540") || lower.contains("576") -> "540p"
      lower.contains("480") -> "480p"
      lower.contains("360") -> "360p"
      else -> "HD"
    }
  }

  fun extractFpsFromText(raw: String): Int {
    if (raw.isBlank()) return 0
    val explicitFps = Regex("(?:^|[^0-9])(24|25|30|48|50|60|90|120)\\s*fps", RegexOption.IGNORE_CASE).find(raw)
    if (explicitFps != null) {
      return explicitFps.groupValues[1].toIntOrNull() ?: 0
    }
    val tokenFps = Regex("(?:^|[_-])(60|90|120)(?:[_-]|$)").find(raw)
    if (tokenFps != null) {
      return tokenFps.groupValues[1].toIntOrNull() ?: 0
    }
    return 0
  }

  fun normalizeCodecLabel(rawCodec: String, isByteVc1: Int = -1, hintText: String = ""): String {
    val combined = "$rawCodec $hintText".lowercase()
    return when {
      isByteVc1 == 1 || combined.contains("bytevc1") || combined.contains("hevc") || combined.contains("h265") || combined.contains("h.265") -> "HEVC"
      combined.contains("bytevc2") || combined.contains("av1") -> "AV1"
      combined.contains("h264") || combined.contains("h.264") || combined.contains("avc") -> "H.264"
      else -> ""
    }
  }

  fun sortAndDedupe(options: List<VideoQualityOption>): List<VideoQualityOption> {
    if (options.isEmpty()) return emptyList()
    val sorted =
      options
        .filter { it.url.startsWith("http", ignoreCase = true) }
        .sortedWith(
          compareByDescending<VideoQualityOption> { it.shortSide }
            .thenByDescending { it.fps }
            .thenByDescending { it.bitrate }
            .thenByDescending { it.dataSizeBytes }
            .thenByDescending { if (it.codec == "HEVC" || it.codec == "AV1") 1 else 0 }
        )
    val byBucket = linkedMapOf<String, VideoQualityOption>()
    val seenUrls = hashSetOf<String>()
    for (opt in sorted) {
      if (!seenUrls.add(opt.url)) continue
      val bucketKey =
        if (opt.shortSide > 0) {
          "${opt.shortSide}:${opt.fps}:${opt.codec}"
        } else {
          "${opt.resolutionLabel}:${opt.fps}:${opt.codec}"
        }
      if (!byBucket.containsKey(bucketKey)) {
        byBucket[bucketKey] = opt
      }
    }
    return byBucket.values.toList()
  }

  fun pickByPreset(options: List<VideoQualityOption>, preset: VideoQualityPreset): VideoQualityOption? {
    if (options.isEmpty()) return null
    val sorted = sortAndDedupe(options)
    return when (preset) {
      VideoQualityPreset.BEST_AVAILABLE -> sorted.firstOrNull()
      VideoQualityPreset.HD_1080P ->
        sorted.firstOrNull { it.shortSide in 1..1080 } ?: sorted.lastOrNull()
      VideoQualityPreset.HD_720P ->
        sorted.firstOrNull { it.shortSide in 1..720 } ?: sorted.lastOrNull()
      VideoQualityPreset.SD_DATA_SAVER ->
        sorted.lastOrNull { it.shortSide >= 480 } ?: sorted.lastOrNull()
    }
  }

  fun pickClosestMatch(
    options: List<VideoQualityOption>,
    targetHeight: Int,
    targetFps: Int,
    targetCodec: String,
    preset: VideoQualityPreset = VideoQualityPreset.BEST_AVAILABLE,
  ): VideoQualityOption? {
    if (options.isEmpty()) return null
    val sorted = sortAndDedupe(options)
    if (targetHeight <= 0 && targetFps <= 0 && targetCodec.isBlank()) {
      return pickByPreset(sorted, preset)
    }
    sorted.firstOrNull {
      (targetHeight <= 0 || it.shortSide == targetHeight) &&
        (targetFps <= 0 || it.fps == targetFps) &&
        (targetCodec.isBlank() || it.codec.equals(targetCodec, ignoreCase = true))
    }?.let { return it }

    sorted.firstOrNull {
      (targetHeight <= 0 || it.shortSide == targetHeight) &&
        (targetFps <= 0 || it.fps == targetFps)
    }?.let { return it }

    if (targetHeight > 0) {
      sorted.firstOrNull { it.shortSide in 1..targetHeight }?.let { return it }
    }
    return pickByPreset(sorted, preset)
  }
}

data class ProfileSummary(
  val platform: PlatformType,
  val handle: String,
  val displayName: String,
  val avatarUrl: String,
  val followerCount: Long,
  val verified: Boolean = false,
)

data class MediaPost(
  val platform: PlatformType,
  val externalId: String,
  val channelHandle: String,
  val title: String,
  val thumbnailUrl: String,
  val sourcePageUrl: String,
  val downloadUrlHd: String,
  val downloadUrlSd: String,
  val audioUrl: String,
  val slideImageUrls: List<String> = emptyList(),
  val mediaType: MediaType = MediaType.VIDEO,
  val durationSec: Int = 0,
  val viewCount: Long = 0L,
  val createdAtEpochSec: Long = 0L,
  val qualityOptions: List<VideoQualityOption> = emptyList(),
) {
  val bestQualityOption: VideoQualityOption?
    get() = qualityOptions.firstOrNull()

  val hasDetailedQualityMetadata: Boolean
    get() = qualityOptions.any { it.hasDetailedMetadata }
}

sealed class ExtractorException(
  val kind: ErrorKind,
  override val message: String,
  val challengeUrl: String? = null,
) : Exception(message) {
  class NoInternet(msg: String = "No network connection") :
    ExtractorException(ErrorKind.NO_INTERNET, msg)

  class Retryable(msg: String) : ExtractorException(ErrorKind.RETRYABLE, msg)

  class VerificationRequired(val url: String, msg: String = "Captcha or verification required") :
    ExtractorException(ErrorKind.VERIFICATION, msg, url)

  class Permanent(msg: String) : ExtractorException(ErrorKind.PERMANENT, msg)
}

sealed interface ScanEvent {
  data class Log(val level: LogLevel, val message: String) : ScanEvent
  data class ProfileLoaded(val profile: ProfileSummary) : ScanEvent
  data class PageLoaded(
    val pageIndex: Int,
    val posts: List<MediaPost>,
    val hasMore: Boolean,
    val nextCursor: String,
  ) : ScanEvent

  data class CoolingDown(val pageIndex: Int, val totalFound: Int, val delayMs: Long) : ScanEvent
  data class VerificationNeeded(val challengeUrl: String, val resumeCursor: String) : ScanEvent
  data class Completed(val totalScanned: Int) : ScanEvent
  data class Failed(val kind: ErrorKind, val message: String, val resumeCursor: String) : ScanEvent
}

enum class LogLevel {
  INFO,
  SUCCESS,
  WARNING,
  ERROR,
}

interface PlatformExtractor {
  val platform: PlatformType

  val defaultOriginUrl: String
    get() = "https://www.${platform.baseDomain}/"

  fun canHandle(rawInput: String): Boolean

  fun canHandleBareHandle(rawInput: String): Boolean = false

  fun resolveProfile(
    rawInput: String,
    mode: ScanMode,
    startCursor: String = "0",
    scanDelayMs: Long = 1000L,
  ): Flow<ScanEvent>

  suspend fun refreshDownloadUrls(
    sourcePageUrl: String,
    preferHd: Boolean,
  ): MediaPost

  suspend fun fetchPostQualities(post: MediaPost): MediaPost =
    if (post.sourcePageUrl.isBlank()) post
    else refreshDownloadUrls(post.sourcePageUrl, preferHd = true)

  fun parseWebViewPayload(
    rawJson: String,
    fallbackInput: String,
  ): Pair<ProfileSummary?, List<MediaPost>>? = null
}
