package com.example.update

data class GitHubAsset(
  val name: String,
  val downloadUrl: String,
  val sizeBytes: Long,
  val contentType: String,
)

data class GitHubRelease(
  val tagName: String,
  val name: String,
  val body: String,
  val htmlUrl: String,
  val publishedAt: String,
  val isPrerelease: Boolean,
  val apkAsset: GitHubAsset?,
)

data class AppUpdateInfo(
  val latestVersion: String,
  val tagName: String,
  val currentVersion: String,
  val releaseTitle: String,
  val releaseNotes: String,
  val releasePageUrl: String,
  val publishedAt: String,
  val isPrerelease: Boolean,
  val apkDownloadUrl: String?,
  val apkSize: Long,
  val apkFileName: String?,
  val hasUpdate: Boolean,
)
