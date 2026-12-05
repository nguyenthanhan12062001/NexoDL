package com.example.update

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import com.example.BuildConfig
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

class GitHubUpdateChecker(
  private val client: OkHttpClient =
    OkHttpClient.Builder()
      .connectTimeout(15, TimeUnit.SECONDS)
      .readTimeout(20, TimeUnit.SECONDS)
      .build(),
  private val owner: String = DEFAULT_OWNER,
  private val repo: String = DEFAULT_REPO,
) {

  val releasesWebUrl: String = "https://github.com/$owner/$repo/releases"
  private val latestApiUrl: String = "https://api.github.com/repos/$owner/$repo/releases/latest"
  private val releasesListApiUrl: String = "https://api.github.com/repos/$owner/$repo/releases?per_page=10"

  suspend fun checkForUpdate(
    currentVersion: String = BuildConfig.VERSION_NAME,
    channel: String = BuildConfig.APP_CHANNEL,
  ): Result<AppUpdateInfo> =
    withContext(Dispatchers.IO) {
      runCatching {
        val includePrerelease = channel.equals("beta", ignoreCase = true)
        val release =
          if (includePrerelease) {
            fetchBestReleaseFromList(includePrerelease = true, channel = channel)
          } else {
            fetchLatestStableOrFallback(channel = channel)
          }

        if (release == null) {
          AppUpdateInfo(
            latestVersion = cleanVersion(currentVersion),
            tagName = "v${cleanVersion(currentVersion)}",
            currentVersion = currentVersion,
            releaseTitle = "",
            releaseNotes = "",
            releasePageUrl = releasesWebUrl,
            publishedAt = "",
            isPrerelease = false,
            apkDownloadUrl = null,
            apkSize = 0L,
            apkFileName = null,
            hasUpdate = false,
          )
        } else {
          val latestCleanVersion = cleanVersion(release.tagName)
          val hasUpdate = isNewerVersion(latestCleanVersion, currentVersion)

          AppUpdateInfo(
            latestVersion = latestCleanVersion.ifBlank { release.tagName },
            tagName = release.tagName.ifBlank { "v$latestCleanVersion" },
            currentVersion = currentVersion,
            releaseTitle = release.name.ifBlank { "v$latestCleanVersion" },
            releaseNotes = release.body,
            releasePageUrl = release.htmlUrl.ifBlank { releasesWebUrl },
            publishedAt = release.publishedAt,
            isPrerelease = release.isPrerelease,
            apkDownloadUrl = release.apkAsset?.downloadUrl,
            apkSize = release.apkAsset?.sizeBytes ?: 0L,
            apkFileName = release.apkAsset?.name,
            hasUpdate = hasUpdate,
          )
        }
      }
    }

  private fun fetchLatestStableOrFallback(channel: String): GitHubRelease? {
    val request =
      Request.Builder()
        .url(latestApiUrl)
        .header("Accept", "application/vnd.github+json")
        .header("User-Agent", "NexoDL-Android/${BuildConfig.VERSION_NAME}")
        .build()

    client.newCall(request).execute().use { response ->
      if (response.code == 404) {
        // Repo may have no published stable release yet (or only prereleases/empty releases)
        return fetchBestReleaseFromList(includePrerelease = false, channel = channel)
      }
      if (!response.isSuccessful) {
        throw IOException("GitHub API returned HTTP ${response.code}: ${response.message}")
      }
      val bodyString = response.body?.string().orEmpty()
      if (bodyString.isBlank()) {
        throw IOException("Empty response body from GitHub API")
      }
      return parseReleaseObject(JSONObject(bodyString), channel)
    }
  }

  private fun fetchBestReleaseFromList(
    includePrerelease: Boolean,
    channel: String,
  ): GitHubRelease? {
    val request =
      Request.Builder()
        .url(releasesListApiUrl)
        .header("Accept", "application/vnd.github+json")
        .header("User-Agent", "NexoDL-Android/${BuildConfig.VERSION_NAME}")
        .build()

    client.newCall(request).execute().use { response ->
      if (response.code == 404) {
        return null
      }
      if (!response.isSuccessful) {
        throw IOException("GitHub API returned HTTP ${response.code}: ${response.message}")
      }
      val bodyString = response.body?.string().orEmpty()
      if (bodyString.isBlank()) return null
      val array = JSONArray(bodyString)
      val candidates = mutableListOf<GitHubRelease>()
      for (i in 0 until array.length()) {
        val obj = array.optJSONObject(i) ?: continue
        if (obj.optBoolean("draft", false)) continue
        val isPre = obj.optBoolean("prerelease", false)
        if (!includePrerelease && isPre) continue
        candidates.add(parseReleaseObject(obj, channel))
      }
      if (candidates.isEmpty()) return null
      return candidates.maxWithOrNull { a, b ->
        compareVersions(cleanVersion(a.tagName), cleanVersion(b.tagName))
      }
    }
  }

  private fun parseReleaseObject(json: JSONObject, channel: String): GitHubRelease {
    val tagName = json.optString("tag_name", "").trim()
    val releaseTitle = json.optString("name", tagName).trim()
    val releaseBody = json.optString("body", "").trim()
    val htmlUrl = json.optString("html_url", releasesWebUrl).trim()
    val publishedAt = json.optString("published_at", "").trim()
    val isPrerelease = json.optBoolean("prerelease", false)

    val apkAssets = mutableListOf<GitHubAsset>()
    val assetsArray = json.optJSONArray("assets")
    if (assetsArray != null) {
      for (i in 0 until assetsArray.length()) {
        val assetObj = assetsArray.optJSONObject(i) ?: continue
        val name = assetObj.optString("name", "")
        val downloadUrl = assetObj.optString("browser_download_url", "")
        val size = assetObj.optLong("size", 0L)
        val contentType = assetObj.optString("content_type", "")

        if (
          downloadUrl.isNotBlank() &&
            (name.endsWith(".apk", ignoreCase = true) ||
              contentType.equals("application/vnd.android.package-archive", ignoreCase = true))
        ) {
          apkAssets.add(
            GitHubAsset(
              name = name,
              downloadUrl = downloadUrl,
              sizeBytes = size,
              contentType = contentType,
            )
          )
        }
      }
    }

    val preferredApk =
      apkAssets.firstOrNull { it.name.contains(channel, ignoreCase = true) }
        ?: apkAssets.firstOrNull { !it.name.contains("debug", ignoreCase = true) }
        ?: apkAssets.firstOrNull()

    return GitHubRelease(
      tagName = tagName,
      name = releaseTitle,
      body = releaseBody,
      htmlUrl = htmlUrl,
      publishedAt = publishedAt,
      isPrerelease = isPrerelease,
      apkAsset = preferredApk,
    )
  }

  companion object {
    const val DEFAULT_OWNER = "nguyenthanhan12062001"
    const val DEFAULT_REPO = "NexoDL"
    const val RELEASES_URL = "https://github.com/$DEFAULT_OWNER/$DEFAULT_REPO/releases"

    fun cleanVersion(tag: String): String {
      return tag.trim()
        .removePrefix("v")
        .removePrefix("V")
        .substringBefore("+")
        .trim()
    }

    private fun splitCoreAndPrerelease(versionStr: String): Pair<List<Int>, List<String>> {
      val clean = cleanVersion(versionStr)
      val corePart = clean.substringBefore("-")
      val prePart = if (clean.contains("-")) clean.substringAfter("-") else ""
      val coreNums = corePart.split('.', '_').mapNotNull { it.toIntOrNull() }
      val preTokens =
        if (prePart.isBlank()) emptyList()
        else prePart.split('.', '-', '_').filter { it.isNotBlank() }
      return coreNums to preTokens
    }

    fun parseVersionParts(versionStr: String): List<Int> {
      return splitCoreAndPrerelease(versionStr).first
    }

    fun compareVersions(versionA: String, versionB: String): Int {
      val (coreA, preA) = splitCoreAndPrerelease(versionA)
      val (coreB, preB) = splitCoreAndPrerelease(versionB)

      if (coreA.isEmpty() || coreB.isEmpty()) {
        val cleanA = cleanVersion(versionA)
        val cleanB = cleanVersion(versionB)
        return cleanA.compareTo(cleanB)
      }

      val maxCore = maxOf(coreA.size, coreB.size)
      for (i in 0 until maxCore) {
        val a = coreA.getOrElse(i) { 0 }
        val b = coreB.getOrElse(i) { 0 }
        if (a != b) return a.compareTo(b)
      }

      // Same core version: stable (no prerelease) > prerelease
      if (preA.isEmpty() && preB.isEmpty()) return 0
      if (preA.isEmpty()) return 1
      if (preB.isEmpty()) return -1

      val maxPre = maxOf(preA.size, preB.size)
      for (i in 0 until maxPre) {
        val tokenA = preA.getOrNull(i) ?: return -1
        val tokenB = preB.getOrNull(i) ?: return 1
        val numA = tokenA.toIntOrNull()
        val numB = tokenB.toIntOrNull()
        val cmp =
          when {
            numA != null && numB != null -> numA.compareTo(numB)
            else -> tokenA.compareTo(tokenB, ignoreCase = true)
          }
        if (cmp != 0) return cmp
      }
      return 0
    }

    fun isNewerVersion(remoteVersion: String, currentVersion: String): Boolean {
      val cleanRemote = cleanVersion(remoteVersion)
      val cleanCurrent = cleanVersion(currentVersion)
      if (cleanRemote.isBlank()) return false
      return compareVersions(cleanRemote, cleanCurrent) > 0
    }

    fun openBrowser(context: Context, url: String) {
      runCatching {
        val intent =
          Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
          }
        context.startActivity(intent)
      }
    }

    fun startDownload(
      context: Context,
      downloadUrl: String,
      fileName: String? = null,
      versionLabel: String? = null,
    ): Boolean {
      val safeName =
        (fileName?.takeIf { it.isNotBlank() } ?: "NexoDL-update.apk")
          .replace(Regex("[^A-Za-z0-9._-]"), "_")
      val enqueued =
        if (downloadUrl.endsWith(".apk", ignoreCase = true) || fileName?.endsWith(".apk", ignoreCase = true) == true) {
          runCatching {
            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
              ?: return@runCatching false
            val request =
              DownloadManager.Request(Uri.parse(downloadUrl))
                .setTitle(versionLabel?.let { "NexoDL v$it" } ?: safeName)
                .setDescription(safeName)
                .setMimeType("application/vnd.android.package-archive")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, safeName)
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(true)
            dm.enqueue(request)
            true
          }.getOrDefault(false)
        } else {
          false
        }

      if (!enqueued) {
        openBrowser(context, downloadUrl)
      }
      return enqueued
    }
  }
}
