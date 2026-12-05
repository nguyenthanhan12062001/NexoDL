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

enum class DownloadLaunchOutcome {
  DOWNLOAD_MANAGER,
  BROWSER,
  FAILED,
}

sealed interface UpdateCheckStatus {
  data object Idle : UpdateCheckStatus
  data object Checking : UpdateCheckStatus
  data class UpToDate(val currentVersion: String, val latestVersion: String) : UpdateCheckStatus
  data class Available(val info: AppUpdateInfo) : UpdateCheckStatus
  data class Error(val message: String) : UpdateCheckStatus
}
