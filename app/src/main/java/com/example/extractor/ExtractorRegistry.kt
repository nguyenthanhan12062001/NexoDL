package com.example.extractor

class ExtractorRegistry(
  extractors: List<PlatformExtractor>,
) {
  private val byPlatform: Map<PlatformType, PlatformExtractor> =
    extractors.associateBy { it.platform }

  fun resolveExtractor(rawInput: String): PlatformExtractor? {
    val trimmed = rawInput.trim()
    if (trimmed.isBlank()) return null
    return byPlatform.values.firstOrNull { it.platform.isSupported && it.canHandle(trimmed) }
  }

  fun detectUnsupportedPlatform(rawInput: String): PlatformType? {
    val lower = rawInput.lowercase()
    return PlatformType.entries.firstOrNull { !it.isSupported && lower.contains(it.baseDomain) }
  }

  fun get(platform: PlatformType): PlatformExtractor? = byPlatform[platform]

  fun allPlatforms(): List<PlatformType> = PlatformType.entries
}
