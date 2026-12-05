package com.example.update

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.text.Html
import com.example.BuildConfig
import java.io.IOException
import java.net.URLDecoder
import java.net.URLEncoder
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
      .followRedirects(true)
      .followSslRedirects(true)
      .build(),
  private val owner: String = DEFAULT_OWNER,
  private val repo: String = DEFAULT_REPO,
) {

  val releasesWebUrl: String = "https://github.com/$owner/$repo/releases"
  private val latestWebUrl: String = "https://github.com/$owner/$repo/releases/latest"
  private val releasesAtomUrl: String = "https://github.com/$owner/$repo/releases.atom"
  private val latestApiUrl: String = "https://api.github.com/repos/$owner/$repo/releases/latest"
  private val releasesListApiUrl: String = "https://api.github.com/repos/$owner/$repo/releases?per_page=20"

  suspend fun checkForUpdate(
    currentVersion: String = BuildConfig.VERSION_NAME,
    channel: String = BuildConfig.APP_CHANNEL,
  ): Result<AppUpdateInfo> =
    withContext(Dispatchers.IO) {
      runCatching {
        val includePrerelease = channel.equals("beta", ignoreCase = true)
        val release =
          if (includePrerelease) {
            fetchBestReleaseWithWebFallback(includePrerelease = true, channel = channel)
          } else {
            fetchLatestStableWithWebFallback(channel = channel)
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

  private fun fetchLatestStableWithWebFallback(channel: String): GitHubRelease? {
    val apiResult = runCatching { fetchLatestStableOrList(channel) }
    apiResult.getOrNull()?.let { return it }

    val err = apiResult.exceptionOrNull()
    if (err == null) {
      // REST API succeeded cleanly with empty list -> genuinely no releases published yet
      return null
    }

    // REST API failed (e.g., HTTP 403 rate limit, 429, 5xx, or transient API block):
    // fall back to github.com/releases.atom + /releases/latest + /releases/expanded_assets/<tag>
    return runCatching { fetchBestReleaseFromWeb(includePrerelease = false, channel = channel) }
      .getOrElse { throw err }
  }

  private fun fetchBestReleaseWithWebFallback(
    includePrerelease: Boolean,
    channel: String,
  ): GitHubRelease? {
    val apiResult = runCatching { fetchBestReleaseFromList(includePrerelease, channel) }
    apiResult.getOrNull()?.let { return it }

    val err = apiResult.exceptionOrNull()
    if (err == null) {
      return null
    }

    return runCatching { fetchBestReleaseFromWeb(includePrerelease = includePrerelease, channel = channel) }
      .getOrElse { throw err }
  }

  private fun fetchLatestStableOrList(channel: String): GitHubRelease? {
    val request =
      Request.Builder()
        .url(latestApiUrl)
        .header("Accept", "application/vnd.github+json")
        .header("User-Agent", userAgentHeader())
        .build()

    client.newCall(request).execute().use { response ->
      if (response.code == 404) {
        return fetchBestReleaseFromList(includePrerelease = false, channel = channel)
      }
      if (!response.isSuccessful) {
        throw IOException("GitHub API returned HTTP ${response.code}: ${response.message}")
      }
      val bodyString = response.body?.string().orEmpty()
      if (bodyString.isBlank()) {
        throw IOException("Empty response body from GitHub API")
      }
      val parsed = parseReleaseObject(JSONObject(bodyString), channel)
      if (parsed.tagName.isBlank()) {
        return fetchBestReleaseFromList(includePrerelease = false, channel = channel)
      }
      return parsed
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
        .header("User-Agent", userAgentHeader())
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
      val nonBetaPrereleaseFallback = mutableListOf<GitHubRelease>()
      for (i in 0 until array.length()) {
        val obj = array.optJSONObject(i) ?: continue
        if (obj.optBoolean("draft", false)) continue
        val parsed = parseReleaseObject(obj, channel)
        val isBetaTag = isPrereleaseTag(parsed.tagName)
        val isPre = obj.optBoolean("prerelease", false)
        if (!includePrerelease) {
          if (!isPre && !isBetaTag) {
            candidates.add(parsed)
          } else if (!isBetaTag) {
            nonBetaPrereleaseFallback.add(parsed)
          }
        } else {
          candidates.add(parsed)
        }
      }
      val pool = candidates.ifEmpty { nonBetaPrereleaseFallback }
      if (pool.isEmpty()) return null
      return pool.maxWithOrNull { a, b ->
        compareVersions(cleanVersion(a.tagName), cleanVersion(b.tagName))
      }
    }
  }

  internal fun fetchBestReleaseFromWeb(
    includePrerelease: Boolean,
    channel: String,
  ): GitHubRelease? {
    val atomCandidates = fetchReleasesFromAtom(includePrerelease)
    val latestTagRelease =
      if (!includePrerelease) fetchLatestRedirectReleaseFromWeb() else null

    val merged = buildList {
      addAll(atomCandidates)
      if (latestTagRelease != null && atomCandidates.none { it.tagName.equals(latestTagRelease.tagName, ignoreCase = true) }) {
        add(latestTagRelease)
      }
    }
    if (merged.isEmpty()) return null

    val best =
      merged.maxWithOrNull { a, b ->
        compareVersions(cleanVersion(a.tagName), cleanVersion(b.tagName))
      } ?: return null

    val apkAsset = fetchApkAssetFromExpandedAssets(best.tagName, channel)
    return best.copy(apkAsset = apkAsset ?: best.apkAsset)
  }

  private fun fetchLatestRedirectReleaseFromWeb(): GitHubRelease? {
    val req =
      Request.Builder()
        .url(latestWebUrl)
        .header("User-Agent", userAgentHeader())
        .build()

    return runCatching {
      client.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) return@use null
        val finalUrl = resp.request.url.toString()
        val tagMatch = Regex("/releases/tag/([^/?#]+)").find(finalUrl)?.groupValues?.getOrNull(1)
          ?: return@use null
        val decodedTag = URLDecoder.decode(tagMatch, "UTF-8")
        if (isPrereleaseTag(decodedTag)) return@use null
        GitHubRelease(
          tagName = decodedTag,
          name = decodedTag,
          body = "",
          htmlUrl = finalUrl,
          publishedAt = "",
          isPrerelease = false,
          apkAsset = null,
        )
      }
    }.getOrNull()
  }

  internal fun fetchReleasesFromAtom(includePrerelease: Boolean): List<GitHubRelease> {
    val req =
      Request.Builder()
        .url(releasesAtomUrl)
        .header("Accept", "application/atom+xml, application/xml, text/xml")
        .header("User-Agent", userAgentHeader())
        .build()

    client.newCall(req).execute().use { response ->
      if (!response.isSuccessful) {
        throw IOException("GitHub Atom feed returned HTTP ${response.code}")
      }
      val xml = response.body?.string().orEmpty()
      return parseAtomFeed(xml, includePrerelease)
    }
  }

  internal fun parseAtomFeed(xml: String, includePrerelease: Boolean): List<GitHubRelease> {
    if (!xml.contains("<entry>", ignoreCase = true)) return emptyList()
    val entries = Regex("<entry>(.*?)</entry>", setOf(RegexOption.DOT_MATCHES_ALL)).findAll(xml)
    val results = mutableListOf<GitHubRelease>()
    for (entryMatch in entries) {
      val block = entryMatch.groupValues[1]
      val href = Regex("""<link[^>]*href="([^"]*?/releases/tag/[^"]+)"[^>]*/?>""").find(block)?.groupValues?.getOrNull(1).orEmpty()
      val tagEncoded = Regex("/releases/tag/([^\"/?#]+)").find(href)?.groupValues?.getOrNull(1).orEmpty()
      val tag = runCatching { URLDecoder.decode(tagEncoded, "UTF-8") }.getOrDefault(tagEncoded).trim()
      if (tag.isBlank()) continue
      if (!includePrerelease && isPrereleaseTag(tag)) continue

      val rawTitle = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.DOT_MATCHES_ALL)).find(block)?.groupValues?.getOrNull(1).orEmpty()
      val rawUpdated = Regex("<updated>(.*?)</updated>", setOf(RegexOption.DOT_MATCHES_ALL)).find(block)?.groupValues?.getOrNull(1).orEmpty()
      val rawContent = Regex("<content[^>]*>(.*?)</content>", setOf(RegexOption.DOT_MATCHES_ALL)).find(block)?.groupValues?.getOrNull(1).orEmpty()

      val title = decodeHtmlText(rawTitle).ifBlank { tag }
      val notes = decodeHtmlText(decodeHtmlEntities(rawContent))

      results.add(
        GitHubRelease(
          tagName = tag,
          name = title,
          body = notes,
          htmlUrl = href.ifBlank { "$releasesWebUrl/tag/$tag" },
          publishedAt = rawUpdated.trim(),
          isPrerelease = isPrereleaseTag(tag),
          apkAsset = null,
        )
      )
    }
    return results
  }

  private fun fetchApkAssetFromExpandedAssets(tag: String, channel: String): GitHubAsset? {
    val encodedTag = runCatching { URLEncoder.encode(tag, "UTF-8") }.getOrDefault(tag)
    val url = "https://github.com/$owner/$repo/releases/expanded_assets/$encodedTag"
    val req =
      Request.Builder()
        .url(url)
        .header("User-Agent", userAgentHeader())
        .build()
    return runCatching {
      client.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) return@use null
        val html = resp.body?.string().orEmpty()
        parseApkAssetsFromExpandedHtml(html, channel)
      }
    }.getOrNull()
  }

  internal fun parseApkAssetsFromExpandedHtml(html: String, channel: String): GitHubAsset? {
    if (html.isBlank()) return null
    val hrefRegex = Regex("""href="(/${Regex.escape(owner)}/${Regex.escape(repo)}/releases/download/[^"]+\.apk)"""", RegexOption.IGNORE_CASE)
    val assets =
      hrefRegex.findAll(html).map { match ->
        val path = match.groupValues[1]
        val fileName = path.substringAfterLast('/')
        GitHubAsset(
          name = fileName,
          downloadUrl = "https://github.com$path",
          sizeBytes = 0L,
          contentType = "application/vnd.android.package-archive",
        )
      }.toList()

    return assets.firstOrNull { it.name.contains(channel, ignoreCase = true) }
      ?: assets.firstOrNull { !it.name.contains("debug", ignoreCase = true) }
      ?: assets.firstOrNull()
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

  private fun userAgentHeader(): String = "NexoDL-Android/${BuildConfig.VERSION_NAME}"

  private fun isPrereleaseTag(tag: String): Boolean {
    val lower = tag.lowercase()
    return lower.contains("-beta") || lower.contains("-alpha") || lower.contains("-rc")
  }

  private fun decodeHtmlEntities(input: String): String {
    return input
      .replace("&lt;", "<")
      .replace("&gt;", ">")
      .replace("&amp;", "&")
      .replace("&quot;", "\"")
      .replace("&#39;", "'")
  }

  private fun decodeHtmlText(input: String): String {
    if (input.isBlank()) return ""
    val spanned =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
        Html.fromHtml(input, Html.FROM_HTML_MODE_COMPACT)
      } else {
        @Suppress("DEPRECATION")
        Html.fromHtml(input)
      }
    return spanned.toString().replace(Regex("\n{3,}"), "\n\n").trim()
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

    fun openBrowser(context: Context, url: String): Boolean {
      return runCatching {
        val intent =
          Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
          }
        context.startActivity(intent)
        true
      }.getOrDefault(false)
    }

    fun startDownload(
      context: Context,
      downloadUrl: String,
      fileName: String? = null,
      versionLabel: String? = null,
    ): Boolean {
      return startDownloadWithOutcome(context, downloadUrl, fileName, versionLabel) ==
        DownloadLaunchOutcome.DOWNLOAD_MANAGER
    }

    fun startDownloadWithOutcome(
      context: Context,
      downloadUrl: String,
      fileName: String? = null,
      versionLabel: String? = null,
    ): DownloadLaunchOutcome {
      val isApkUrl =
        downloadUrl.substringBefore("?").endsWith(".apk", ignoreCase = true) ||
          fileName?.endsWith(".apk", ignoreCase = true) == true

      // Android 10+ supports public Downloads destination in DownloadManager without WRITE_EXTERNAL_STORAGE.
      // On API < 29, fall back to the browser so Android downloads and prompts APK installation cleanly.
      if (isApkUrl && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val safeName =
          (fileName?.takeIf { it.isNotBlank() } ?: "NexoDL-update.apk")
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
        val enqueued =
          runCatching {
            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
              ?: return@runCatching false
            val request =
              DownloadManager.Request(Uri.parse(downloadUrl))
                .setTitle(versionLabel?.let { "NexoDL v$it" } ?: safeName)
                .setDescription(safeName)
                .setMimeType("application/vnd.android.package-archive")
                .addRequestHeader("User-Agent", "NexoDL-Android/${BuildConfig.VERSION_NAME}")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, safeName)
                .setAllowedNetworkTypes(
                  DownloadManager.Request.NETWORK_WIFI or DownloadManager.Request.NETWORK_MOBILE
                )
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(true)
            dm.enqueue(request)
            true
          }.getOrDefault(false)
        if (enqueued) {
          return DownloadLaunchOutcome.DOWNLOAD_MANAGER
        }
      }

      return if (openBrowser(context, downloadUrl)) {
        DownloadLaunchOutcome.BROWSER
      } else {
        DownloadLaunchOutcome.FAILED
      }
    }
  }
}
