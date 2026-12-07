package com.example

import com.example.extractor.MediaPost
import com.example.extractor.MediaType
import com.example.extractor.PlatformType
import com.example.extractor.VideoQualityOption
import com.example.extractor.VideoQualityPreset
import com.example.extractor.VideoQualitySelector
import com.example.extractor.VideoQualityTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoQualitySelectorTest {

  @Test
  fun resolveResolutionLabel_handlesStandardCroppedAndHints() {
    assertEquals("4K", VideoQualitySelector.resolveResolutionLabel(2160, 3840))
    assertEquals("2K", VideoQualitySelector.resolveResolutionLabel(1440, 2560))
    assertEquals("1080p", VideoQualitySelector.resolveResolutionLabel(1080, 1920))
    // Slightly cropped portrait video with 1920 long side
    assertEquals("1080p", VideoQualitySelector.resolveResolutionLabel(960, 1920))
    assertEquals("720p", VideoQualitySelector.resolveResolutionLabel(720, 1280))
    assertEquals("540p", VideoQualitySelector.resolveResolutionLabel(540, 960))
    assertEquals("480p", VideoQualitySelector.resolveResolutionLabel(480, 854))
    assertEquals("360p", VideoQualitySelector.resolveResolutionLabel(360, 640))

    assertEquals("4K", VideoQualitySelector.resolveResolutionLabel(0, 0, "normal_uhd_60fps"))
    assertEquals("1080p", VideoQualitySelector.resolveResolutionLabel(0, 0, "fhd_high"))
    assertEquals("720p", VideoQualitySelector.resolveResolutionLabel(0, 0, "lowest_720_fallback_sd"))
    assertEquals("SD", VideoQualitySelector.resolveResolutionLabel(0, 0, "lowest_fallback_sd"))
  }

  @Test
  fun extractFpsFromText_detectsExplicitAndTokenRates() {
    assertEquals(120, VideoQualitySelector.extractFpsFromText("bytevc1_1080p_120fps"))
    assertEquals(60, VideoQualitySelector.extractFpsFromText("normal_1080_60_hevc"))
    assertEquals(50, VideoQualitySelector.extractFpsFromText("stream_50_h264"))
    assertEquals(0, VideoQualitySelector.extractFpsFromText("normal_1080p_standard"))
  }

  @Test
  fun normalizeCodecLabel_classifiesAv1HevcAndH264() {
    assertEquals("AV1", VideoQualitySelector.normalizeCodecLabel("bytevc2", -1))
    assertEquals("AV1", VideoQualitySelector.normalizeCodecLabel("", -1, isByteVc2 = 1))
    assertEquals("HEVC", VideoQualitySelector.normalizeCodecLabel("", 1))
    assertEquals("HEVC", VideoQualitySelector.normalizeCodecLabel("h265", -1))
    assertEquals("H.264", VideoQualitySelector.normalizeCodecLabel("avc1", -1))
  }

  @Test
  fun isDirectMp4StreamUrl_rejectsDashHlsAndSegments() {
    assertTrue(VideoQualitySelector.isDirectMp4StreamUrl("https://cdn.example.com/video/4k_h264.mp4?token=abc"))
    assertFalse(VideoQualitySelector.isDirectMp4StreamUrl("https://cdn.example.com/video/master.m3u8?token=abc"))
    assertFalse(VideoQualitySelector.isDirectMp4StreamUrl("https://cdn.example.com/video/manifest.mpd"))
    assertFalse(VideoQualitySelector.isDirectMp4StreamUrl("https://cdn.example.com/video/init.m4s"))
    assertFalse(VideoQualitySelector.isDirectMp4StreamUrl("https://cdn.example.com/video/stream", formatHint = "dash_uhd"))
    assertFalse(VideoQualitySelector.isDirectMp4StreamUrl("https://cdn.example.com/video/stream", formatHint = "hls"))
    assertFalse(VideoQualitySelector.isDirectMp4StreamUrl(""))
  }

  @Test
  fun sortAndDedupe_prefersSdrAndCompatibleCodecsAtSame4kResolution() {
    val uhdAv1Hdr =
      VideoQualityOption(
        id = "4k_av1_hdr",
        resolutionLabel = "4K",
        width = 2160,
        height = 3840,
        fps = 60,
        bitrate = 12_000_000L,
        codec = "AV1",
        isHdr = true,
        hasDetailedMetadata = true,
        url = "https://cdn.example.com/4k_av1_hdr.mp4",
      )
    val uhdHevc =
      VideoQualityOption(
        id = "4k_hevc",
        resolutionLabel = "4K",
        width = 2160,
        height = 3840,
        fps = 60,
        bitrate = 10_000_000L,
        codec = "HEVC",
        isHdr = false,
        hasDetailedMetadata = true,
        url = "https://cdn.example.com/4k_hevc.mp4",
      )
    val uhdH264 =
      VideoQualityOption(
        id = "4k_h264",
        resolutionLabel = "4K",
        width = 2160,
        height = 3840,
        fps = 60,
        bitrate = 9_000_000L,
        codec = "H.264",
        isHdr = false,
        hasDetailedMetadata = true,
        url = "https://cdn.example.com/4k_h264.mp4",
      )
    val dashStream =
      VideoQualityOption(
        id = "4k_dash",
        resolutionLabel = "4K",
        width = 2160,
        height = 3840,
        fps = 60,
        codec = "H.264",
        url = "https://cdn.example.com/4k_manifest.mpd",
      )

    val result = VideoQualitySelector.sortAndDedupe(listOf(uhdAv1Hdr, uhdHevc, uhdH264, dashStream)) { true }
    assertEquals(3, result.size)
    assertEquals("4k_h264", result[0].id)
    assertEquals("4k_hevc", result[1].id)
    assertEquals("4k_av1_hdr", result[2].id)
  }

  @Test
  fun pickByPreset_skipsUnsupported4kStreamForBestCompatibleOption() {
    val uhdAv1 =
      VideoQualityOption(
        id = "4k_av1",
        resolutionLabel = "4K",
        width = 2160,
        height = 3840,
        fps = 60,
        codec = "AV1",
        hasDetailedMetadata = true,
        url = "https://cdn.example.com/4k_av1.mp4",
      )
    val uhdHdr =
      VideoQualityOption(
        id = "4k_hevc_hdr",
        resolutionLabel = "4K",
        width = 2160,
        height = 3840,
        fps = 60,
        codec = "HEVC",
        isHdr = true,
        hasDetailedMetadata = true,
        url = "https://cdn.example.com/4k_hdr.mp4",
      )
    val fhdH264 =
      VideoQualityOption(
        id = "1080_h264",
        resolutionLabel = "1080p",
        width = 1080,
        height = 1920,
        fps = 60,
        codec = "H.264",
        hasDetailedMetadata = true,
        url = "https://cdn.example.com/1080_h264.mp4",
      )

    // Device only supports non-4K H.264/HEVC SDR
    val checker: (VideoQualityOption) -> Boolean = { opt ->
      opt.shortSide <= 1080 && !opt.isHdr && opt.codec != "AV1"
    }
    val picked =
      VideoQualitySelector.pickByPreset(
        listOf(uhdAv1, uhdHdr, fhdH264),
        VideoQualityPreset.BEST_AVAILABLE,
        compatibilityChecker = checker,
      )
    assertEquals("1080_h264", picked?.id)
  }

  @Test
  fun sortAndDedupe_foldsUnlabelledSiblingIntoDetailedStreamAsFallback() {
    val detailed =
      VideoQualityOption(
        id = "1080_hevc",
        resolutionLabel = "1080p",
        width = 1080,
        height = 1920,
        fps = 60,
        bitrate = 4_200_000L,
        codec = "HEVC",
        url = "https://cdn.example.com/1080_hevc.mp4",
        hasDetailedMetadata = true,
      )
    val unlabelledDirectPlay =
      VideoQualityOption(
        id = "direct_play",
        resolutionLabel = "1080p",
        width = 1080,
        height = 1920,
        fps = 0,
        bitrate = 0L,
        codec = "",
        url = "https://cdn.example.com/direct_play.mp4",
        hasDetailedMetadata = false,
      )
    val dupMirror =
      detailed.copy(
        id = "1080_hevc_mirror",
        url = "https://cdn2.example.com/1080_hevc.mp4",
      )

    val result = VideoQualitySelector.sortAndDedupe(listOf(unlabelledDirectPlay, dupMirror, detailed)) { true }
    assertEquals(1, result.size)
    assertEquals("HEVC", result[0].codec)
    assertEquals(2, result[0].fallbackUrls.size)
    val allUrls = listOf(result[0].url) + result[0].fallbackUrls
    assertTrue(result[0].fallbackUrls.contains("https://cdn.example.com/direct_play.mp4"))
    assertTrue(allUrls.contains("https://cdn.example.com/1080_hevc.mp4"))
    assertTrue(allUrls.contains("https://cdn2.example.com/1080_hevc.mp4"))
  }

  @Test
  fun pickByPreset_picksAccurateTierIncludingSdDataSaver() {
    val opt4k = VideoQualityOption(id = "4k", resolutionLabel = "4K", width = 2160, height = 3840, url = "https://a/4k.mp4")
    val opt1080 = VideoQualityOption(id = "1080", resolutionLabel = "1080p", width = 1080, height = 1920, url = "https://a/1080.mp4")
    val opt720 = VideoQualityOption(id = "720", resolutionLabel = "720p", width = 720, height = 1280, url = "https://a/720.mp4")
    val opt360 = VideoQualityOption(id = "360", resolutionLabel = "360p", width = 360, height = 640, url = "https://a/360.mp4")
    val list = listOf(opt4k, opt1080, opt720, opt360)

    assertEquals("4k", VideoQualitySelector.pickByPreset(list, VideoQualityPreset.BEST_AVAILABLE) { true }?.id)
    assertEquals("1080", VideoQualitySelector.pickByPreset(list, VideoQualityPreset.HD_1080P) { true }?.id)
    assertEquals("720", VideoQualitySelector.pickByPreset(list, VideoQualityPreset.HD_720P) { true }?.id)
    // Should select 360p rather than wrongly picking 720p when 480p/540p is absent
    assertEquals("360", VideoQualitySelector.pickByPreset(list, VideoQualityPreset.SD_DATA_SAVER) { true }?.id)

    val opt540 = VideoQualityOption(id = "540", resolutionLabel = "540p", width = 540, height = 960, url = "https://a/540.mp4")
    val with540 = listOf(opt1080, opt720, opt540, opt360)
    assertEquals("540", VideoQualitySelector.pickByPreset(with540, VideoQualityPreset.SD_DATA_SAVER) { true }?.id)
  }

  @Test
  fun qualityTierAndEffectiveSizeBytes_workAsExpected() {
    val exact = VideoQualityOption(id = "1", resolutionLabel = "4K", width = 2160, height = 3840, dataSizeBytes = 12_000_000L, codec = "AV1", url = "https://a/1.mp4")
    assertEquals(VideoQualityTier.ULTRA_HD, exact.tier)
    assertTrue(exact.isEfficientCodec)
    val (exactSize, exactEstimated) = exact.effectiveSizeBytes(durationSec = 30)
    assertEquals(12_000_000L, exactSize)
    assertFalse(exactEstimated)

    val bitrateOnly = VideoQualityOption(id = "2", resolutionLabel = "1080p", width = 1080, height = 1920, bitrate = 4_000_000L, url = "https://a/2.mp4")
    assertEquals(VideoQualityTier.FULL_HD, bitrateOnly.tier)
    val (estSize, isEstimated) = bitrateOnly.effectiveSizeBytes(durationSec = 20)
    assertEquals(10_000_000L, estSize)
    assertTrue(isEstimated)
    assertNotNull(bitrateOnly.shortBadgeText)
  }

  @Test
  fun summarizeAvailableBuckets_reflectsOnlyActualVideoStreams() {
    val postA =
      MediaPost(
        platform = PlatformType.DOUYIN,
        externalId = "a",
        channelHandle = "u1",
        title = "A",
        thumbnailUrl = "",
        sourcePageUrl = "",
        downloadUrlHd = "",
        downloadUrlSd = "",
        audioUrl = "",
        mediaType = MediaType.VIDEO,
        qualityOptions = listOf(
          VideoQualityOption(id = "a1080", resolutionLabel = "1080p", width = 1080, height = 1920, codec = "HEVC", url = "https://a/1080.mp4"),
          VideoQualityOption(id = "a720", resolutionLabel = "720p", width = 720, height = 1280, codec = "H.264", url = "https://a/720.mp4"),
        ),
      )
    val postB =
      MediaPost(
        platform = PlatformType.DOUYIN,
        externalId = "b",
        channelHandle = "u1",
        title = "B",
        thumbnailUrl = "",
        sourcePageUrl = "",
        downloadUrlHd = "",
        downloadUrlSd = "",
        audioUrl = "",
        mediaType = MediaType.VIDEO,
        qualityOptions = listOf(
          VideoQualityOption(id = "b720", resolutionLabel = "720p", width = 720, height = 1280, codec = "H.264", url = "https://b/720.mp4"),
          VideoQualityOption(id = "b540", resolutionLabel = "540p", width = 540, height = 960, codec = "H.264", url = "https://b/540.mp4"),
        ),
      )

    val buckets = VideoQualitySelector.summarizeAvailableBuckets(listOf(postA, postB)) { true }
    assertEquals(listOf("1080p", "720p", "540p"), buckets.map { it.resolutionLabel })
    assertEquals(1, buckets[0].matchingPostCount)
    assertEquals(2, buckets[1].matchingPostCount)
    assertEquals(1, buckets[2].matchingPostCount)
    assertTrue(buckets[1].hasCompatibleH264)
  }

  @Test
  fun pickBestMatchForTarget_prefersH264WhenUniversalCodecEnabledAndFallsBackDownward() {
    val hevc1080 = VideoQualityOption(id = "1080_hevc", resolutionLabel = "1080p", width = 1080, height = 1920, codec = "HEVC", url = "https://a/1080_hevc.mp4")
    val h264720 = VideoQualityOption(id = "720_h264", resolutionLabel = "720p", width = 720, height = 1280, codec = "H.264", url = "https://a/720_h264.mp4")
    val opts = listOf(hevc1080, h264720)

    // Without universal codec filter, BEST picks 1080p HEVC
    val bestAny = VideoQualitySelector.pickByPreset(opts, VideoQualityPreset.BEST_AVAILABLE, compatibilityChecker = { true }, preferUniversalCodec = false)
    assertEquals("1080_hevc", bestAny?.id)

    // With universal codec filter, BEST skips HEVC and picks playable H.264 720p
    val bestUniversal = VideoQualitySelector.pickByPreset(opts, VideoQualityPreset.BEST_AVAILABLE, compatibilityChecker = { true }, preferUniversalCodec = true)
    assertEquals("720_h264", bestUniversal?.id)

    // Targeting 1080p when video only has 720p falls back to 720p cleanly
    val fallback720 = VideoQualitySelector.pickBestMatchForTarget(listOf(h264720), targetShortSide = 1080, compatibilityChecker = { true })
    assertEquals("720_h264", fallback720?.id)
  }
}
