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
)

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

  fun parseWebViewPayload(
    rawJson: String,
    fallbackInput: String,
  ): Pair<ProfileSummary?, List<MediaPost>>? = null
}
