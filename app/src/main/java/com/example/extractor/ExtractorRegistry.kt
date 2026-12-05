package com.example.extractor

class ExtractorRegistry(
  extractors: List<PlatformExtractor>,
) {
  private val byPlatform: Map<PlatformType, PlatformExtractor> =
    extractors.associateBy { it.platform }

  fun resolveExtractor(
    rawInput: String,
    preferredPlatform: PlatformType? = null,
  ): PlatformExtractor? {
    val trimmed = rawInput.trim()
    if (trimmed.isBlank()) return null
    if (detectUnsupportedPlatform(trimmed) != null) return null

    if (trimmed.startsWith("MS4wLjABAAAA")) {
      return byPlatform[PlatformType.DOUYIN]?.takeIf { it.platform.isSupported }
    }

    val explicit = byPlatform.values.firstOrNull { it.platform.isSupported && it.canHandle(trimmed) }
    val looksLikeUrlOrPrefix =
      trimmed.contains("://") ||
        trimmed.contains(".com", ignoreCase = true) ||
        trimmed.startsWith("tiktok:", ignoreCase = true) ||
        trimmed.startsWith("douyin:", ignoreCase = true)
    if (looksLikeUrlOrPrefix) {
      return explicit
    }

    if (preferredPlatform != null) {
      val preferred = byPlatform[preferredPlatform]
      if (preferred != null && preferred.platform.isSupported && preferred.canHandleBareHandle(trimmed)) {
        return preferred
      }
    }

    return explicit
  }

  fun detectUnsupportedPlatform(rawInput: String): PlatformType? {
    val lower = rawInput.lowercase()
    return PlatformType.entries.firstOrNull { !it.isSupported && lower.contains(it.baseDomain) }
  }

  fun get(platform: PlatformType): PlatformExtractor? = byPlatform[platform]

  fun allPlatforms(): List<PlatformType> = PlatformType.entries
}
