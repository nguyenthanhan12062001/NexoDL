package com.example.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.BuildConfig
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

class GitHubUpdateChecker(
  private val client: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(20, TimeUnit.SECONDS)
    .build(),
  private val owner: String = "nguyenthanhan12062001",
  private val repo: String = "NexoDL",
) {

  val releasesWebUrl: String = "https://github.com/$owner/$repo/releases"
  private val latestApiUrl: String = "https://api.github.com/repos/$owner/$repo/releases/latest"

  suspend fun checkForUpdate(currentVersion: String = BuildConfig.VERSION_NAME): Result<AppUpdateInfo> =
    withContext(Dispatchers.IO) {
      runCatching {
        val request =
          Request.Builder()
            .url(latestApiUrl)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "NexoDL-Android/$currentVersion")
            .build()

        client.newCall(request).execute().use { response ->
          if (!response.isSuccessful) {
            throw IOException("GitHub API returned HTTP ${response.code}: ${response.message}")
          }
          val bodyString = response.body?.string().orEmpty()
          if (bodyString.isBlank()) {
            throw IOException("Empty response body from GitHub API")
          }

          val json = JSONObject(bodyString)
          val tagName = json.optString("tag_name", "").trim()
          val releaseTitle = json.optString("name", tagName).trim()
          val releaseBody = json.optString("body", "").trim()
          val htmlUrl = json.optString("html_url", releasesWebUrl)

          var apkAsset: GitHubAsset? = null
          val assetsArray = json.optJSONArray("assets")
          if (assetsArray != null) {
            for (i in 0 until assetsArray.length()) {
              val assetObj = assetsArray.optJSONObject(i) ?: continue
              val name = assetObj.optString("name", "")
              val downloadUrl = assetObj.optString("browser_download_url", "")
              val size = assetObj.optLong("size", 0L)
              val contentType = assetObj.optString("content_type", "")

              if (name.endsWith(".apk", ignoreCase = true) ||
                  contentType.equals("application/vnd.android.package-archive", ignoreCase = true)) {
                apkAsset = GitHubAsset(
                  name = name,
                  downloadUrl = downloadUrl,
                  sizeBytes = size,
                  contentType = contentType,
                )
                break
              }
            }
          }

          val latestCleanVersion = cleanVersion(tagName)
          val hasUpdate = isNewerVersion(latestCleanVersion, currentVersion)

          AppUpdateInfo(
            latestVersion = latestCleanVersion.ifBlank { tagName },
            currentVersion = currentVersion,
            releaseTitle = releaseTitle.ifBlank { "v$latestCleanVersion" },
            releaseNotes = releaseBody,
            releasePageUrl = htmlUrl,
            apkDownloadUrl = apkAsset?.downloadUrl,
            apkSize = apkAsset?.sizeBytes ?: 0L,
            apkFileName = apkAsset?.name,
            hasUpdate = hasUpdate,
          )
        }
      }
    }

  companion object {
    fun cleanVersion(tag: String): String {
      return tag.trim()
        .removePrefix("v")
        .removePrefix("V")
        .substringBefore("-") // Ignore build metadata or prerelease suffixes if standard semver
        .trim()
    }

    fun parseVersionParts(versionStr: String): List<Int> {
      val clean = versionStr.trim().removePrefix("v").removePrefix("V")
      return clean.split('.', '-', '_')
        .mapNotNull { it.toIntOrNull() }
    }

    fun isNewerVersion(remoteVersion: String, currentVersion: String): Boolean {
      val remoteParts = parseVersionParts(remoteVersion)
      val currentParts = parseVersionParts(currentVersion)
      if (remoteParts.isEmpty() || currentParts.isEmpty()) {
        return remoteVersion.isNotBlank() && remoteVersion != currentVersion
      }

      val maxLen = maxOf(remoteParts.size, currentParts.size)
      for (i in 0 until maxLen) {
        val r = remoteParts.getOrElse(i) { 0 }
        val c = currentParts.getOrElse(i) { 0 }
        if (r > c) return true
        if (r < c) return false
      }
      return false
    }

    fun openBrowser(context: Context, url: String) {
      runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
      }
    }

    fun startDownload(context: Context, downloadUrl: String) {
      openBrowser(context, downloadUrl)
    }
  }
}
