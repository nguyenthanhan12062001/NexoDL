package com.example.extractor

enum class PlatformType(
  val id: String,
  val displayName: String,
  val isSupported: Boolean,
  val baseDomain: String,
) {
  TIKTOK(
    id = "tiktok",
    displayName = "TikTok",
    isSupported = true,
    baseDomain = "tiktok.com",
  ),
  DOUYIN(
    id = "douyin",
    displayName = "Douyin",
    isSupported = false,
    baseDomain = "douyin.com",
  ),
  INSTAGRAM(
    id = "instagram",
    displayName = "Instagram",
    isSupported = false,
    baseDomain = "instagram.com",
  ),
  YOUTUBE(
    id = "youtube",
    displayName = "YouTube",
    isSupported = false,
    baseDomain = "youtube.com",
  ),
  FACEBOOK(
    id = "facebook",
    displayName = "Facebook",
    isSupported = false,
    baseDomain = "facebook.com",
  );

  companion object {
    fun fromId(id: String): PlatformType =
      entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: TIKTOK
  }
}
