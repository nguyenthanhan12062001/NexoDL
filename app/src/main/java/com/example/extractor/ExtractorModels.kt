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

enum class VideoQualityTier(val code: String, val rank: Int) {
  ULTRA_HD("4k", 5),
  QHD_2K("2k", 4),
  FULL_HD("1080p", 3),
  HD("720p", 2),
  SD("sd", 1),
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
  val isHdr: Boolean = false,
) {
  val shortSide: Int
    get() =
      when {
        width > 0 && height > 0 -> minOf(width, height)
        width > 0 -> width
        height > 0 -> height
        else -> inferredShortSideFromLabel()
      }

  val longSide: Int
    get() =
      when {
        width > 0 && height > 0 -> maxOf(width, height)
        width > 0 -> width
        height > 0 -> height
        else -> 0
      }

  val tier: VideoQualityTier
    get() =
      when {
        shortSide >= 2000 || longSide >= 3600 || resolutionLabel.equals("4K", ignoreCase = true) ->
          VideoQualityTier.ULTRA_HD
        shortSide >= 1400 || longSide >= 2400 || resolutionLabel.equals("2K", ignoreCase = true) ->
          VideoQualityTier.QHD_2K
        shortSide >= 1000 ||
          (shortSide >= 960 && longSide >= 1880) ||
          resolutionLabel.equals("1080p", ignoreCase = true) ||
          resolutionLabel.equals("HD", ignoreCase = true) ->
          VideoQualityTier.FULL_HD
        shortSide >= 700 ||
          (shortSide >= 680 && longSide >= 1240) ||
          resolutionLabel.equals("720p", ignoreCase = true) ->
          VideoQualityTier.HD
        else -> VideoQualityTier.SD
      }

  val isUltraHd: Boolean
    get() = tier == VideoQualityTier.ULTRA_HD

  val is2kOrHigher: Boolean
    get() = tier == VideoQualityTier.ULTRA_HD || tier == VideoQualityTier.QHD_2K

  val isHighFps: Boolean
    get() = fps >= 50

  val isEfficientCodec: Boolean
    get() = codec == "HEVC" || codec == "AV1"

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

  /**
   * Returns exact stream byte size if reported by the platform, otherwise estimates size
   * from bitrate and video duration. Pair.second is true when estimated.
   */
  fun effectiveSizeBytes(durationSec: Int): Pair<Long, Boolean> {
    if (dataSizeBytes > 0L) return dataSizeBytes to false
    if (bitrate > 0L && durationSec > 0) {
      val estimated = (bitrate * durationSec.toLong()) / 8L
      if (estimated > 0L) return estimated to true
    }
    return 0L to false
  }

  private fun inferredShortSideFromLabel(): Int =
    when {
      resolutionLabel.contains("4K", ignoreCase = true) || resolutionLabel.contains("2160") -> 2160
      resolutionLabel.contains("2K", ignoreCase = true) || resolutionLabel.contains("1440") -> 1440
      resolutionLabel.contains("1080") || resolutionLabel.contains("FHD", ignoreCase = true) -> 1080
      resolutionLabel.contains("720") -> 720
      resolutionLabel.contains("576") -> 576
      resolutionLabel.contains("540") -> 540
      resolutionLabel.contains("480") -> 480
      resolutionLabel.contains("360") -> 360
      resolutionLabel.contains("HD", ignoreCase = true) -> 1080
      resolutionLabel.contains("SD", ignoreCase = true) -> 540
      else -> 0
    }
}

data class DynamicQualityBucket(
  val key: String,
  val resolutionLabel: String,
  val shortSide: Int,
  val fps: Int,
  val tier: VideoQualityTier,
  val matchingPostCount: Int,
  val totalVideoCount: Int,
  val hasCompatibleH264: Boolean = false,
) {
  val badgeText: String
    get() = buildString {
      append(resolutionLabel)
      if (fps >= 50) {
        append(" ${fps}fps")
      }
    }
}

object VideoQualitySelector {
  @Volatile
  var deviceCompatibilityChecker: (VideoQualityOption) -> Boolean = { true }

  fun isUniversalPlayableCodec(option: VideoQualityOption): Boolean {
    if (option.isHdr) return false
    return option.codec.equals("H.264", ignoreCase = true) || option.codec.isBlank()
  }

  fun isDirectMp4StreamUrl(url: String, formatHint: String = ""): Boolean {
    val trimmed = url.trim()
    if (!trimmed.startsWith("http", ignoreCase = true)) return false
    val lowerFormat = formatHint.lowercase()
    if (
      lowerFormat.contains("dash") ||
      lowerFormat.contains("mpd") ||
      lowerFormat.contains("hls") ||
      lowerFormat.contains("m3u8")
    ) {
      return false
    }
    val pathOnly = trimmed.substringBefore('?').substringBefore('#').lowercase()
    if (
      pathOnly.endsWith(".m3u8") ||
      pathOnly.endsWith(".mpd") ||
      pathOnly.endsWith(".m4s") ||
      pathOnly.endsWith(".ts")
    ) {
      return false
    }
    return true
  }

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
        shortSide >= 1000 || (shortSide >= 960 && longSide >= 1880) -> "1080p"
        shortSide >= 700 || (shortSide >= 680 && longSide >= 1240) -> "720p"
        shortSide >= 500 -> "540p"
        shortSide >= 420 -> "480p"
        else -> "360p"
      }
    }
    val lower = hintText.lowercase()
    return when {
      lower.contains("2160") || lower.contains("4k") || lower.contains("uhd") -> "4K"
      lower.contains("1440") || lower.contains("2k") || lower.contains("qhd") -> "2K"
      lower.contains("1080") || lower.contains("fhd") -> "1080p"
      lower.contains("720") -> "720p"
      lower.contains("540") || lower.contains("576") -> "540p"
      lower.contains("480") -> "480p"
      lower.contains("360") -> "360p"
      lower.contains("lowest") || Regex("(^|[^a-z])sd([^a-z]|$)").containsMatchIn(lower) -> "SD"
      else -> "HD"
    }
  }

  fun extractFpsFromText(raw: String): Int {
    if (raw.isBlank()) return 0
    val explicitFps = Regex("(?:^|[^0-9])(24|25|30|48|50|60|90|120)\\s*fps", RegexOption.IGNORE_CASE).find(raw)
    if (explicitFps != null) {
      return explicitFps.groupValues[1].toIntOrNull() ?: 0
    }
    val tokenFps = Regex("(?:^|[_-])(50|60|90|120)(?:[_-]|$)").find(raw)
    if (tokenFps != null) {
      return tokenFps.groupValues[1].toIntOrNull() ?: 0
    }
    return 0
  }

  fun normalizeCodecLabel(
    rawCodec: String,
    isByteVc1: Int = -1,
    hintText: String = "",
    isByteVc2: Int = -1,
  ): String {
    val rawLower = rawCodec.lowercase()
    val combined = "$rawLower ${hintText.lowercase()}"
    return when {
      isByteVc2 == 1 ||
        rawLower.contains("av1") ||
        rawLower.contains("bytevc2") ||
        combined.contains("bytevc2") ||
        combined.contains("av01") -> "AV1"
      isByteVc1 == 1 ||
        rawLower.contains("bytevc1") ||
        rawLower.contains("hevc") ||
        rawLower.contains("h265") ||
        rawLower.contains("h.265") ||
        combined.contains("bytevc1") ||
        combined.contains("hevc") ||
        combined.contains("h265") ||
        combined.contains("h.265") -> "HEVC"
      rawLower.contains("h264") ||
        rawLower.contains("h.264") ||
        rawLower.contains("avc") ||
        combined.contains("h264") ||
        combined.contains("h.264") ||
        combined.contains("avc") -> "H.264"
      combined.contains("av1") -> "AV1"
      else -> ""
    }
  }

  private fun codecCompatibilityRank(codec: String): Int =
    when (codec.uppercase()) {
      "H.264" -> 3
      "HEVC" -> 2
      "AV1" -> 0
      else -> 1
    }

  fun sortAndDedupe(
    options: List<VideoQualityOption>,
    compatibilityChecker: (VideoQualityOption) -> Boolean = deviceCompatibilityChecker,
  ): List<VideoQualityOption> {
    if (options.isEmpty()) return emptyList()
    val sorted =
      options
        .filter { isDirectMp4StreamUrl(it.url) }
        .sortedWith(
          compareByDescending<VideoQualityOption> { it.shortSide }
            .thenByDescending { it.fps }
            .thenByDescending { if (compatibilityChecker(it)) 1 else 0 }
            .thenByDescending { if (!it.isHdr) 1 else 0 }
            .thenByDescending { if (it.hasDetailedMetadata) 1 else 0 }
            .thenByDescending { codecCompatibilityRank(it.codec) }
            .thenByDescending { it.bitrate }
            .thenByDescending { it.dataSizeBytes }
        )
    val byBucket = linkedMapOf<String, VideoQualityOption>()
    val seenUrls = hashSetOf<String>()
    for (opt in sorted) {
      if (!seenUrls.add(opt.url)) continue
      val hdrTag = if (opt.isHdr) "hdr" else "sdr"
      val bucketKey =
        if (opt.shortSide > 0) {
          "${opt.shortSide}:${opt.fps}:${opt.codec}:$hdrTag"
        } else {
          "${opt.resolutionLabel}:${opt.fps}:${opt.codec}:$hdrTag"
        }
      val existing = byBucket[bucketKey]
      if (existing == null) {
        // Fold unlabelled directPlay fallback streams into an existing detailed stream at the same resolution & fps
        val isUnlabelledFallback = opt.codec.isBlank() && opt.bitrate == 0L
        val detailedSiblingKey =
          if (isUnlabelledFallback) {
            byBucket.keys.firstOrNull { key ->
              val sibling = byBucket[key] ?: return@firstOrNull false
              sibling.shortSide == opt.shortSide &&
                (sibling.fps == opt.fps || opt.fps == 0) &&
                (sibling.codec.isNotBlank() || sibling.bitrate > 0L)
            }
          } else {
            null
          }
        if (detailedSiblingKey != null) {
          val sibling = byBucket[detailedSiblingKey]!!
          val mergedFallbacks = (sibling.fallbackUrls + opt.url + opt.fallbackUrls).distinct().filter { it != sibling.url }
          byBucket[detailedSiblingKey] = sibling.copy(fallbackUrls = mergedFallbacks)
        } else {
          byBucket[bucketKey] = opt
        }
      } else {
        val mergedFallbacks = (existing.fallbackUrls + opt.url + opt.fallbackUrls).distinct().filter { it != existing.url }
        byBucket[bucketKey] = existing.copy(fallbackUrls = mergedFallbacks)
      }
    }
    return byBucket.values.toList()
  }

  fun pickByPreset(
    options: List<VideoQualityOption>,
    preset: VideoQualityPreset,
    preferUniversalCodec: Boolean = false,
    compatibilityChecker: (VideoQualityOption) -> Boolean = deviceCompatibilityChecker,
  ): VideoQualityOption? {
    if (options.isEmpty()) return null
    val sorted = sortAndDedupe(options, compatibilityChecker)
    val isPlayable: (VideoQualityOption) -> Boolean = { opt ->
      compatibilityChecker(opt) && (!preferUniversalCodec || isUniversalPlayableCodec(opt))
    }
    val pickFromRange: (IntRange, Boolean) -> VideoQualityOption? = { range, preferSmallest ->
      if (preferSmallest) {
        sorted.lastOrNull { it.shortSide in range && isPlayable(it) }
          ?: sorted.lastOrNull { it.shortSide in range && compatibilityChecker(it) }
          ?: sorted.lastOrNull { it.shortSide in range }
      } else {
        sorted.firstOrNull { it.shortSide in range && isPlayable(it) }
          ?: sorted.firstOrNull { it.shortSide in range && compatibilityChecker(it) }
          ?: sorted.firstOrNull { it.shortSide in range }
      }
    }
    return when (preset) {
      VideoQualityPreset.BEST_AVAILABLE ->
        sorted.firstOrNull { isPlayable(it) }
          ?: sorted.firstOrNull { compatibilityChecker(it) }
          ?: sorted.firstOrNull()
      VideoQualityPreset.HD_1080P ->
        pickFromRange(1..1150, false)
          ?: sorted.firstOrNull { isPlayable(it) }
          ?: sorted.firstOrNull { compatibilityChecker(it) }
          ?: sorted.lastOrNull()
      VideoQualityPreset.HD_720P ->
        pickFromRange(1..780, false)
          ?: sorted.firstOrNull { isPlayable(it) }
          ?: sorted.firstOrNull { compatibilityChecker(it) }
          ?: sorted.lastOrNull()
      VideoQualityPreset.SD_DATA_SAVER ->
        pickFromRange(480..576, true)
          ?: pickFromRange(1..576, true)
          ?: sorted.lastOrNull { isPlayable(it) }
          ?: sorted.lastOrNull { compatibilityChecker(it) }
          ?: sorted.lastOrNull()
    }
  }

  fun summarizeAvailableBuckets(
    posts: List<MediaPost>,
    compatibilityChecker: (VideoQualityOption) -> Boolean = deviceCompatibilityChecker,
  ): List<DynamicQualityBucket> {
    val videoPosts = posts.filter { it.mediaType == MediaType.VIDEO }
    if (videoPosts.isEmpty()) return emptyList()
    val totalVideos = videoPosts.size

    data class BucketAccumulator(
      val resolutionLabel: String,
      val shortSide: Int,
      val fps: Int,
      val tier: VideoQualityTier,
      val postIds: MutableSet<String> = linkedSetOf(),
      var hasCompatibleH264: Boolean = false,
    )

    val accumulators = linkedMapOf<String, BucketAccumulator>()
    for (post in videoPosts) {
      val opts = sortAndDedupe(post.qualityOptions, compatibilityChecker)
      for (opt in opts) {
        val normalizedFps = if (opt.fps >= 50) opt.fps else 0
        val key = "${opt.shortSide}:$normalizedFps:${opt.resolutionLabel}"
        val acc =
          accumulators.getOrPut(key) {
            BucketAccumulator(
              resolutionLabel = opt.resolutionLabel,
              shortSide = opt.shortSide,
              fps = normalizedFps,
              tier = opt.tier,
            )
          }
        acc.postIds.add(post.externalId)
        if (compatibilityChecker(opt) && opt.codec.equals("H.264", ignoreCase = true) && !opt.isHdr) {
          acc.hasCompatibleH264 = true
        }
      }
    }

    return accumulators.entries
      .map { (key, acc) ->
        DynamicQualityBucket(
          key = key,
          resolutionLabel = acc.resolutionLabel,
          shortSide = acc.shortSide,
          fps = acc.fps,
          tier = acc.tier,
          matchingPostCount = acc.postIds.size,
          totalVideoCount = totalVideos,
          hasCompatibleH264 = acc.hasCompatibleH264,
        )
      }
      .sortedWith(
        compareByDescending<DynamicQualityBucket> { it.shortSide }
          .thenByDescending { it.fps }
          .thenByDescending { it.tier.rank }
          .thenByDescending { it.matchingPostCount }
      )
  }

  fun pickBestMatchForTarget(
    options: List<VideoQualityOption>,
    targetShortSide: Int = 0,
    targetFps: Int = 0,
    targetResolutionLabel: String = "",
    preferUniversalCodec: Boolean = false,
    preset: VideoQualityPreset = VideoQualityPreset.BEST_AVAILABLE,
    compatibilityChecker: (VideoQualityOption) -> Boolean = deviceCompatibilityChecker,
  ): VideoQualityOption? {
    if (options.isEmpty()) return null
    val sorted = sortAndDedupe(options, compatibilityChecker)
    val isPlayable: (VideoQualityOption) -> Boolean = { opt ->
      compatibilityChecker(opt) && (!preferUniversalCodec || isUniversalPlayableCodec(opt))
    }

    if (targetShortSide <= 0 && targetFps <= 0 && targetResolutionLabel.isBlank()) {
      return pickByPreset(sorted, preset, preferUniversalCodec, compatibilityChecker)
    }

    val matchesResolution: (VideoQualityOption) -> Boolean = { opt ->
      when {
        targetShortSide > 0 ->
          opt.shortSide == targetShortSide ||
            (targetResolutionLabel.isNotBlank() && opt.resolutionLabel.equals(targetResolutionLabel, ignoreCase = true))
        targetResolutionLabel.isNotBlank() ->
          opt.resolutionLabel.equals(targetResolutionLabel, ignoreCase = true)
        else -> true
      }
    }
    val matchesFps: (VideoQualityOption) -> Boolean = { opt ->
      if (targetFps >= 50) opt.fps == targetFps
      else opt.fps < 50
    }

    // 1. Exact resolution + fps + preferred codec
    sorted.firstOrNull { matchesResolution(it) && matchesFps(it) && isPlayable(it) }?.let { return it }
    sorted.firstOrNull { matchesResolution(it) && matchesFps(it) && compatibilityChecker(it) }?.let { return it }
    sorted.firstOrNull { matchesResolution(it) && matchesFps(it) }?.let { return it }

    // 2. Exact resolution regardless of FPS
    sorted.firstOrNull { matchesResolution(it) && isPlayable(it) }?.let { return it }
    sorted.firstOrNull { matchesResolution(it) && compatibilityChecker(it) }?.let { return it }
    sorted.firstOrNull { matchesResolution(it) }?.let { return it }

    // 3. Closest lower-or-equal resolution
    if (targetShortSide > 0) {
      val ceiling = targetShortSide + 20
      sorted.firstOrNull { it.shortSide in 1..ceiling && isPlayable(it) }?.let { return it }
      sorted.firstOrNull { it.shortSide in 1..ceiling && compatibilityChecker(it) }?.let { return it }
      sorted.firstOrNull { it.shortSide in 1..ceiling }?.let { return it }
    }

    return pickByPreset(sorted, preset, preferUniversalCodec, compatibilityChecker)
  }

  fun pickClosestMatch(
    options: List<VideoQualityOption>,
    targetHeight: Int,
    targetFps: Int,
    targetCodec: String,
    preset: VideoQualityPreset = VideoQualityPreset.BEST_AVAILABLE,
    compatibilityChecker: (VideoQualityOption) -> Boolean = deviceCompatibilityChecker,
  ): VideoQualityOption? {
    if (options.isEmpty()) return null
    val sorted = sortAndDedupe(options, compatibilityChecker)
    val preferH264 = targetCodec.equals("H.264", ignoreCase = true)
    if (targetHeight <= 0 && targetFps <= 0 && targetCodec.isBlank()) {
      return pickByPreset(sorted, preset, preferUniversalCodec = false, compatibilityChecker = compatibilityChecker)
    }
    sorted.firstOrNull {
      (targetHeight <= 0 || it.shortSide == targetHeight) &&
        (targetFps <= 0 || it.fps == targetFps) &&
        (targetCodec.isBlank() || it.codec.equals(targetCodec, ignoreCase = true))
    }?.let { return it }

    sorted.firstOrNull {
      (targetHeight <= 0 || it.shortSide == targetHeight) &&
        (targetFps <= 0 || it.fps == targetFps) &&
        compatibilityChecker(it) &&
        (!preferH264 || isUniversalPlayableCodec(it))
    }?.let { return it }

    sorted.firstOrNull {
      (targetHeight <= 0 || it.shortSide == targetHeight) &&
        (targetFps <= 0 || it.fps == targetFps) &&
        compatibilityChecker(it)
    }?.let { return it }

    sorted.firstOrNull {
      (targetHeight <= 0 || it.shortSide == targetHeight) &&
        (targetFps <= 0 || it.fps == targetFps)
    }?.let { return it }

    if (targetHeight > 0) {
      val ceiling = targetHeight + 20
      sorted.firstOrNull {
        it.shortSide in 1..ceiling && compatibilityChecker(it) && (!preferH264 || isUniversalPlayableCodec(it))
      }?.let { return it }
      sorted.firstOrNull { it.shortSide in 1..ceiling && compatibilityChecker(it) }?.let { return it }
      sorted.firstOrNull { it.shortSide in 1..ceiling }?.let { return it }
    }
    return pickByPreset(sorted, preset, preferUniversalCodec = preferH264, compatibilityChecker = compatibilityChecker)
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
