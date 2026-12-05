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
  val apkAsset: GitHubAsset?,
)

data class AppUpdateInfo(
  val latestVersion: String,
  val currentVersion: String,
  val releaseTitle: String,
  val releaseNotes: String,
  val releasePageUrl: String,
  val apkDownloadUrl: String?,
  val apkSize: Long,
  val apkFileName: String?,
  val hasUpdate: Boolean,
)
