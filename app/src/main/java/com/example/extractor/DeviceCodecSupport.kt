package com.example.extractor

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.os.Build

/**
 * Queries Android's hardware/software MediaCodec capabilities so 4K/2K streams that cannot be
 * decoded cleanly by the current device (e.g., 4K AV1 or 10-bit HDR without HW support) are
 * deprioritized in favor of universally playable streams instead of producing a black video screen.
 */
object DeviceCodecSupport {

  private data class DecoderEntry(
    val isHardwareAccelerated: Boolean,
    val maxWidth: Int,
    val maxHeight: Int,
    val supportsTenBitProfile: Boolean,
    val videoCaps: MediaCodecInfo.VideoCapabilities?,
    val codecCaps: MediaCodecInfo.CodecCapabilities?,
  )

  private val decodersByMime: Map<String, List<DecoderEntry>> by lazy { loadDecoders() }

  fun isSupported(option: VideoQualityOption): Boolean {
    val mime = mimeForCodec(option.codec)
    val shortSide = option.shortSide
    val longSide = option.longSide

    // Standard <=1080p H.264/unlabelled streams are universally supported; only check
    // explicit AV1, HEVC HDR, or high-resolution (>1080p) streams against MediaCodecList.
    if (mime == "video/avc" && shortSide in 0..1150 && !option.isHdr) {
      return true
    }

    if (decodersByMime.isEmpty()) {
      return true // Fallback to true if MediaCodecList cannot be queried (e.g., JVM tests)
    }
    val entries = decodersByMime[mime].orEmpty()
    if (entries.isEmpty()) {
      return false
    }

    val targetW =
      when {
        option.width > 0 -> option.width
        option.tier == VideoQualityTier.ULTRA_HD -> 2160
        option.tier == VideoQualityTier.QHD_2K -> 1440
        else -> 1080
      }
    val targetH =
      when {
        option.height > 0 -> option.height
        option.tier == VideoQualityTier.ULTRA_HD -> 3840
        option.tier == VideoQualityTier.QHD_2K -> 2560
        else -> 1920
      }

    // High-resolution (>1080p) streams require a hardware-accelerated decoder whose
    // VideoCapabilities support the stream dimensions (in either portrait or landscape order);
    // software decoders for 4K AV1/HEVC routinely drop frames or output black surfaces.
    val requiresHardware = shortSide >= 1400 || longSide >= 2400 || option.codec == "AV1"

    return entries.any { entry ->
      if (requiresHardware && !entry.isHardwareAccelerated) {
        return@any false
      }
      if (option.isHdr && !entry.supportsTenBitProfile) {
        return@any false
      }
      val caps = entry.videoCaps
      if (caps == null) {
        val maxSide = maxOf(entry.maxWidth, entry.maxHeight)
        val minSide = minOf(entry.maxWidth, entry.maxHeight)
        maxSide >= maxOf(targetW, targetH) && minSide >= minOf(targetW, targetH)
      } else if (option.fps > 0) {
        val rate = option.fps.toDouble()
        caps.areSizeAndRateSupported(targetW, targetH, rate) ||
          caps.areSizeAndRateSupported(targetH, targetW, rate)
      } else {
        caps.isSizeSupported(targetW, targetH) || caps.isSizeSupported(targetH, targetW)
      }
    }
  }

  /**
   * Checks whether any available platform decoder can decode a frame of [mime] at [width]x[height]
   * (and optional [fps] / [mediaFormat]) before invoking MediaMetadataRetriever or ExoPlayer,
   * avoiding native BAD_VALUE / NO_EXCEEDS_CAPABILITIES / NULL videoFrame errors on unsupported streams.
   */
  fun canDecodeVideoFormat(
    mime: String,
    width: Int,
    height: Int,
    fps: Float = 0f,
    isTenBitHdr: Boolean = false,
    mediaFormat: android.media.MediaFormat? = null,
  ): Boolean {
    val lowerMime = mime.lowercase()
    if (!lowerMime.startsWith("video/") || width <= 0 || height <= 0) {
      return false
    }
    if (decodersByMime.isEmpty()) {
      return true
    }
    val entries = decodersByMime[lowerMime].orEmpty()
    if (entries.isEmpty()) {
      return false
    }
    val maxDim = maxOf(width, height)
    val minDim = minOf(width, height)
    val isStandardSdr = !isTenBitHdr && maxDim <= 1980 && minDim <= 1150

    return entries.any { entry ->
      if (isTenBitHdr && !entry.supportsTenBitProfile) {
        return@any false
      }
      val caps = entry.videoCaps
      val sizeAndRateOk =
        if (caps == null) {
          val maxSide = maxOf(entry.maxWidth, entry.maxHeight)
          val minSide = minOf(entry.maxWidth, entry.maxHeight)
          maxSide >= maxDim && minSide >= minDim
        } else if (fps > 1f && !isStandardSdr) {
          val rate = fps.toDouble()
          caps.areSizeAndRateSupported(width, height, rate) ||
            caps.areSizeAndRateSupported(height, width, rate)
        } else {
          caps.isSizeSupported(width, height) || caps.isSizeSupported(height, width)
        }
      if (!sizeAndRateOk) {
        return@any false
      }
      if (
        !isStandardSdr &&
          mediaFormat != null &&
          entry.codecCaps != null &&
          mediaFormat.containsKey(android.media.MediaFormat.KEY_LEVEL)
      ) {
        val reqLevel = mediaFormat.getInteger(android.media.MediaFormat.KEY_LEVEL)
        val maxLevel = entry.codecCaps.profileLevels?.maxOfOrNull { it.level } ?: Int.MAX_VALUE
        if (reqLevel > maxLevel) {
          return@any false
        }
      }
      true
    }
  }

  fun isHardwareAcceleratedCodecName(codecName: String): Boolean {
    val lower = codecName.lowercase()
    return !lower.startsWith("omx.google.") &&
      !lower.startsWith("c2.android.") &&
      !lower.contains(".sw.")
  }

  private fun mimeForCodec(codec: String): String =
    when (codec.uppercase()) {
      "AV1" -> "video/av01"
      "HEVC" -> "video/hevc"
      else -> "video/avc"
    }

  private fun loadDecoders(): Map<String, List<DecoderEntry>> {
    val result = mutableMapOf<String, MutableList<DecoderEntry>>()
    runCatching {
      val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
      for (info in list.codecInfos) {
        if (info.isEncoder) continue
        val isHw = isHardwareDecoder(info)
        for (type in info.supportedTypes) {
          val lowerType = type.lowercase()
          if (!lowerType.startsWith("video/")) {
            continue
          }
          val caps = runCatching { info.getCapabilitiesForType(type) }.getOrNull() ?: continue
          val videoCaps = caps.videoCapabilities
          val maxW = videoCaps?.supportedWidths?.upper ?: 0
          val maxH = videoCaps?.supportedHeights?.upper ?: 0
          val tenBit =
            caps.profileLevels?.any { pl ->
              when (lowerType) {
                "video/hevc" ->
                  pl.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10 ||
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                      (pl.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10 ||
                        (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                          pl.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10Plus)))
                "video/av01" ->
                  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    pl.profile == MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10 ||
                      pl.profile == MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10HDR10 ||
                      pl.profile == MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10HDR10Plus
                  } else {
                    false
                  }
                else -> false
              }
            } ?: false

          result.getOrPut(lowerType) { mutableListOf() }.add(
            DecoderEntry(
              isHardwareAccelerated = isHw,
              maxWidth = maxW,
              maxHeight = maxH,
              supportsTenBitProfile = tenBit,
              videoCaps = videoCaps,
              codecCaps = caps,
            )
          )
        }
      }
    }
    return result
  }

  private fun isHardwareDecoder(info: MediaCodecInfo): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      return info.isHardwareAccelerated && !info.isSoftwareOnly
    }
    val lowerName = info.name.lowercase()
    return !lowerName.startsWith("omx.google.") &&
      !lowerName.startsWith("c2.android.") &&
      !lowerName.contains(".sw.")
  }
}
