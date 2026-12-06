package com.example.extractor

import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URLDecoder
import java.net.URLEncoder
import java.net.UnknownHostException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

class DouyinExtractor(
  private val client: OkHttpClient,
  private val cookieVault: CookieVault,
) : PlatformExtractor {

  override val platform: PlatformType = PlatformType.DOUYIN

  override fun canHandle(rawInput: String): Boolean {
    val trimmed = rawInput.trim()
    if (trimmed.isBlank()) return false
    val lower = trimmed.lowercase()
    return lower.contains("douyin.com") ||
      lower.contains("iesdouyin.com") ||
      lower.startsWith("douyin:") ||
      (trimmed.startsWith("MS4wLjABAAAA") && !trimmed.contains(" "))
  }

  override fun canHandleBareHandle(rawInput: String): Boolean {
    val trimmed = rawInput.trim()
    if (trimmed.isBlank()) return false
    val lower = trimmed.lowercase()
    if (lower.contains("tiktok.com") || lower.startsWith("tiktok:")) return false
    return !trimmed.contains("://") &&
      !trimmed.contains("/") &&
      !trimmed.contains(":") &&
      !trimmed.contains(" ") &&
      trimmed.length in 1..100
  }

  override fun resolveProfile(
    rawInput: String,
    mode: ScanMode,
    startCursor: String,
    scanDelayMs: Long,
  ): Flow<ScanEvent> = flow {
    val trimmed = rawInput.trim()
    if (trimmed.isBlank()) {
      emit(ScanEvent.Failed(ErrorKind.PERMANENT, "Empty Douyin input", startCursor))
      return@flow
    }

    val extractedUrl = extractDouyinUrlFromText(trimmed) ?: trimmed
    val resolvedUrl =
      if (extractedUrl.contains("v.douyin.com", ignoreCase = true)) {
        emit(ScanEvent.Log(LogLevel.INFO, "Resolving Douyin short link: $extractedUrl"))
        try {
          resolveRedirect(extractedUrl)
        } catch (e: CancellationException) {
          throw e
        } catch (e: ExtractorException) {
          emit(ScanEvent.Failed(e.kind, e.message, startCursor))
          return@flow
        }
      } else {
        extractedUrl
      }

    if (isSinglePostUrl(resolvedUrl)) {
      emit(ScanEvent.Log(LogLevel.INFO, "Detected Douyin post link, fetching metadata…"))
      try {
        val post = refreshDownloadUrls(resolvedUrl, preferHd = true)
        emit(
          ScanEvent.ProfileLoaded(
            ProfileSummary(
              platform = PlatformType.DOUYIN,
              handle = post.channelHandle,
              displayName = post.channelHandle,
              avatarUrl = post.thumbnailUrl,
              followerCount = 0L,
            )
          )
        )
        emit(ScanEvent.PageLoaded(pageIndex = 1, posts = listOf(post), hasMore = false, nextCursor = "0"))
        emit(ScanEvent.Log(LogLevel.SUCCESS, "Loaded Douyin post ${post.externalId}"))
        emit(ScanEvent.Completed(1))
      } catch (e: CancellationException) {
        throw e
      } catch (e: ExtractorException.VerificationRequired) {
        emit(ScanEvent.VerificationNeeded(e.url, startCursor))
      } catch (e: ExtractorException) {
        emit(ScanEvent.Failed(e.kind, e.message, startCursor))
      }
      return@flow
    }

    val handle = extractHandle(resolvedUrl)
    if (handle.isBlank()) {
      emit(ScanEvent.Failed(ErrorKind.PERMANENT, "Could not parse Douyin user or video from '$trimmed'", startCursor))
      return@flow
    }

    val isSecUid = handle.startsWith("MS4wLjABAAAA")
    if (!isSecUid && !resolvedUrl.contains("/user/", ignoreCase = true)) {
      val encoded = URLEncoder.encode(handle, "UTF-8")
      val searchUrl = "https://www.douyin.com/search/$encoded?source=normal_search&type=user"
      emit(
        ScanEvent.Log(
          LogLevel.INFO,
          "Searching Douyin account '$handle' in WebView — open the matching profile to import videos",
        )
      )
      emit(ScanEvent.VerificationNeeded(searchUrl, startCursor))
      return@flow
    }

    val targetUrl =
      if (resolvedUrl.startsWith("http", ignoreCase = true) && resolvedUrl.contains("/user/", ignoreCase = true)) {
        resolvedUrl
      } else {
        "https://www.douyin.com/user/$handle"
      }

    emit(ScanEvent.Log(LogLevel.INFO, "Scanning Douyin profile $handle…"))
    try {
      val (profile, posts) = fetchProfileAndPostsFromSsr(targetUrl, handle)
      if (profile != null) {
        emit(ScanEvent.ProfileLoaded(profile))
        emit(ScanEvent.Log(LogLevel.SUCCESS, "Profile loaded: ${profile.displayName} (@${profile.handle})"))
      }
      if (posts.isNotEmpty()) {
        val capped = if (mode == ScanMode.LATEST_30) posts.take(30) else posts
        emit(ScanEvent.PageLoaded(pageIndex = 1, posts = capped, hasMore = false, nextCursor = "0"))
        emit(ScanEvent.Completed(capped.size))
      } else {
        emit(ScanEvent.Log(LogLevel.WARNING, "Douyin web feed requires browser session; opening WebView…"))
        emit(ScanEvent.VerificationNeeded(targetUrl, startCursor))
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: ExtractorException.VerificationRequired) {
      emit(ScanEvent.Log(LogLevel.WARNING, "Browser verification/extraction required for Douyin $handle"))
      emit(ScanEvent.VerificationNeeded(e.url, startCursor))
    } catch (e: ExtractorException) {
      emit(ScanEvent.Log(LogLevel.ERROR, "Douyin scan failed: ${e.message}"))
      emit(ScanEvent.Failed(e.kind, e.message, startCursor))
    }
  }.flowOn(Dispatchers.IO)

  override suspend fun refreshDownloadUrls(sourcePageUrl: String, preferHd: Boolean): MediaPost {
    val cleanInput = extractDouyinUrlFromText(sourcePageUrl) ?: sourcePageUrl.trim()
    val resolvedUrl =
      if (cleanInput.contains("v.douyin.com", ignoreCase = true)) {
        resolveRedirect(cleanInput)
      } else {
        if (cleanInput.startsWith("http", ignoreCase = true)) cleanInput else "https://$cleanInput"
      }

    val awemeId = extractAwemeId(resolvedUrl)
    val candidateUrls = buildList {
      if (awemeId.isNotBlank()) {
        add("https://www.iesdouyin.com/share/video/$awemeId/")
      }
      add(resolvedUrl)
    }.distinct()

    var lastVerifUrl = resolvedUrl
    for (candidate in candidateUrls) {
      try {
        val html = fetchDouyinHtml(candidate, mobileUa = candidate.contains("iesdouyin.com"))
        val parsed = extractSinglePostFromHtml(html, resolvedUrl, awemeId)
        if (parsed != null && (parsed.downloadUrlHd.isNotBlank() || parsed.downloadUrlSd.isNotBlank() || parsed.slideImageUrls.isNotEmpty())) {
          return parsed
        }
      } catch (e: ExtractorException.VerificationRequired) {
        lastVerifUrl = e.url
      } catch (e: ExtractorException.NoInternet) {
        throw e
      } catch (_: ExtractorException) {
        // Try next candidate URL before requesting WebView verification
      }
    }

    throw ExtractorException.VerificationRequired(
      lastVerifUrl,
      "Douyin media stream requires browser session verification",
    )
  }

  override fun parseWebViewPayload(
    rawJson: String,
    fallbackInput: String,
  ): Pair<ProfileSummary?, List<MediaPost>>? {
    if (rawJson.isBlank()) return null
    val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
    val fallbackHandle = extractHandle(fallbackInput).ifBlank { "douyin" }

    val profileObj = root.optJSONObject("profile")
    val profile =
      if (profileObj != null) {
        val uniqueId =
          profileObj.optString("secUid", "")
            .ifBlank { profileObj.optString("uniqueId", fallbackHandle) }
            .ifBlank { fallbackHandle }
        val followers =
          profileObj.optLong("followerCount", 0L).takeIf { it > 0L }
            ?: parseCompactCount(profileObj.optString("followerText", ""))
        ProfileSummary(
          platform = PlatformType.DOUYIN,
          handle = uniqueId,
          displayName = profileObj.optString("nickname", uniqueId).ifBlank { uniqueId },
          avatarUrl = profileObj.optString("avatarUrl", ""),
          followerCount = followers,
          verified = profileObj.optBoolean("verified", false),
        )
      } else {
        null
      }

    val postsById = linkedMapOf<String, MediaPost>()
    val itemsArr = root.optJSONArray("items")
    if (itemsArr != null) {
      for (i in 0 until itemsArr.length()) {
        val obj = itemsArr.optJSONObject(i) ?: continue
        val parsed = parseAwemeStruct(obj, profile?.handle ?: fallbackHandle) ?: continue
        postsById[parsed.externalId] = parsed
      }
    }

    val domArr = root.optJSONArray("domItems")
    if (domArr != null) {
      for (i in 0 until domArr.length()) {
        val obj = domArr.optJSONObject(i) ?: continue
        val id = obj.optString("id", "").trim()
        if (id.isBlank() || postsById.containsKey(id)) continue
        val handle = obj.optString("handle", profile?.handle ?: fallbackHandle).ifBlank { fallbackHandle }
        val isPhoto = obj.optBoolean("isPhoto", false)
        val thumb = obj.optString("thumb", "")
        val title = obj.optString("title", "").ifBlank { "Douyin $id" }
        val views = parseCompactCount(obj.optString("viewsText", ""))
        val pageUrl =
          obj.optString("url", "").takeIf { it.startsWith("http") }
            ?: "https://www.douyin.com/${if (isPhoto) "note" else "video"}/$id"

        postsById[id] =
          MediaPost(
            platform = PlatformType.DOUYIN,
            externalId = id,
            channelHandle = handle,
            title = title,
            thumbnailUrl = thumb,
            sourcePageUrl = pageUrl,
            downloadUrlHd = "",
            downloadUrlSd = "",
            audioUrl = "",
            mediaType = if (isPhoto) MediaType.PHOTO_SLIDE else MediaType.VIDEO,
            durationSec = 0,
            viewCount = views,
            createdAtEpochSec = 0L,
          )
      }
    }

    return profile to postsById.values.toList()
  }

  internal fun extractDouyinUrlFromText(raw: String): String? =
    Regex("https?://[^\\s\"'<>]*(?:douyin|iesdouyin)\\.com[^\\s\"'<>]*", RegexOption.IGNORE_CASE)
      .find(raw)
      ?.value

  internal fun isSinglePostUrl(input: String): Boolean {
    val lower = input.lowercase()
    return lower.contains("/video/") ||
      lower.contains("/note/") ||
      lower.contains("modal_id=")
  }

  internal fun extractAwemeId(url: String): String {
    val match = Regex("/(?:video|note)/(\\d+)|[?&]modal_id=(\\d+)").find(url) ?: return ""
    return match.groupValues[1].ifBlank { match.groupValues[2] }
  }

  internal fun extractHandle(input: String): String {
    val trimmed = input.trim()
    if (trimmed.startsWith("douyin:", ignoreCase = true)) {
      return trimmed.substringAfter(":").removePrefix("@").substringBefore("?").trim()
    }
    if (trimmed.startsWith("MS4wLjABAAAA") && !trimmed.contains("/")) {
      return trimmed.substringBefore("?").trim()
    }
    val userMatch = Regex("/user/([^/?#]+)").find(trimmed)
    if (userMatch != null) {
      return userMatch.groupValues[1].trim()
    }
    val atMatch = Regex("/@([^/?#]+)").find(trimmed)
    if (atMatch != null) {
      return atMatch.groupValues[1].trim()
    }
    if (!trimmed.contains("://") && !trimmed.contains("/")) {
      return trimmed.removePrefix("@").substringBefore("?").trim()
    }
    return ""
  }

  internal fun parseAwemeStruct(item: JSONObject, fallbackHandle: String): MediaPost? {
    val id =
      item.optString("aweme_id", "")
        .ifBlank { item.optString("awemeId", "") }
        .ifBlank { item.optString("id", "") }
    if (id.isBlank()) return null

    val authorObj = item.optJSONObject("author") ?: JSONObject()
    val handle =
      authorObj.optString("sec_uid", "")
        .ifBlank { authorObj.optString("secUid", "") }
        .ifBlank { authorObj.optString("unique_id", "") }
        .ifBlank { authorObj.optString("uniqueId", "") }
        .ifBlank { authorObj.optString("short_id", "") }
        .ifBlank { fallbackHandle }
        .ifBlank { "douyin" }

    val video = item.optJSONObject("video") ?: JSONObject()
    val music = item.optJSONObject("music") ?: JSONObject()
    val stats = item.optJSONObject("statistics") ?: item.optJSONObject("stats") ?: JSONObject()

    val slideUrls = mutableListOf<String>()
    val imagesArr = item.optJSONArray("images") ?: item.optJSONObject("imagePost")?.optJSONArray("images")
    if (imagesArr != null) {
      for (i in 0 until imagesArr.length()) {
        val imgObj = imagesArr.optJSONObject(i) ?: continue
        val imgUrl =
          firstUrlFromList(imgObj.optJSONArray("url_list"))
            .ifBlank { firstUrlFromList(imgObj.optJSONArray("urlList")) }
            .ifBlank { firstUrlFromList(imgObj.optJSONObject("imageURL")?.optJSONArray("urlList")) }
        if (imgUrl.startsWith("http")) slideUrls.add(imgUrl)
      }
    }

    val defaultWidth = video.optInt("width", 0)
    val defaultHeight = video.optInt("height", 0)
    val defaultFps = video.optInt("fps", video.optInt("FPS", 0))
    val defaultRatio = video.optString("ratio", "")

    val rawQualities = mutableListOf<VideoQualityOption>()
    val bitRateArr = video.optJSONArray("bit_rate") ?: video.optJSONArray("bitRate")
    if (bitRateArr != null) {
      for (i in 0 until bitRateArr.length()) {
        val br = bitRateArr.optJSONObject(i) ?: continue
        val formatStr = br.optString("format", br.optString("Format", ""))
        val rate = br.optLong("bit_rate", br.optLong("bitRate", 0L))
        val playAddr = br.optJSONObject("play_addr") ?: br.optJSONObject("playAddr")
        val urls =
          allUrlsFromUrlHolder(playAddr)
            .map { normalizeWatermarkFreeUrl(it) }
            .filter { VideoQualitySelector.isDirectMp4StreamUrl(it, formatStr) }
        if (urls.isEmpty()) continue

        val w = playAddr?.optInt("width", 0)?.takeIf { it > 0 } ?: playAddr?.optInt("Width", 0)?.takeIf { it > 0 } ?: defaultWidth
        val h = playAddr?.optInt("height", 0)?.takeIf { it > 0 } ?: playAddr?.optInt("Height", 0)?.takeIf { it > 0 } ?: defaultHeight
        val gearName = br.optString("gear_name", br.optString("GearName", ""))
        val urlKey = playAddr?.optString("url_key", playAddr.optString("UrlKey", "")).orEmpty()
        val videoExtra = br.optString("video_extra", br.optString("VideoExtra", ""))
        val fps =
          br.optInt("FPS", 0).takeIf { it > 0 }
            ?: br.optInt("fps", 0).takeIf { it > 0 }
            ?: VideoQualitySelector.extractFpsFromText(gearName).takeIf { it > 0 }
            ?: VideoQualitySelector.extractFpsFromText(urlKey).takeIf { it > 0 }
            ?: defaultFps
        val dataSize = playAddr?.optLong("data_size", 0L)?.takeIf { it > 0L } ?: playAddr?.optLong("DataSize", 0L) ?: 0L
        val codec =
          VideoQualitySelector.normalizeCodecLabel(
            rawCodec = br.optString("codec_type", br.optString("CodecType", "")),
            isByteVc1 = br.optInt("is_bytevc1", br.optInt("isByteVc1", -1)),
            hintText = "$gearName $urlKey $videoExtra",
            isByteVc2 = br.optInt("is_bytevc2", br.optInt("isByteVc2", -1)),
          )
        val hdrType = br.optInt("HDRType", br.optInt("hdr_type", 0))
        val hdrBit = br.optInt("HDRBit", br.optInt("hdr_bit", 0))
        val isHdr =
          hdrType > 0 ||
            hdrBit >= 10 ||
            gearName.contains("hdr", ignoreCase = true) ||
            urlKey.contains("hdr", ignoreCase = true) ||
            videoExtra.contains("\"hdr_type\":1", ignoreCase = true) ||
            videoExtra.contains("\"hdr_bit\":\"10", ignoreCase = true) ||
            videoExtra.contains("\"hdr_bit\":10", ignoreCase = true)
        val resLabel = VideoQualitySelector.resolveResolutionLabel(w, h, "$gearName $urlKey $defaultRatio")
        rawQualities.add(
          VideoQualityOption(
            id = "dy_br_${i}_${resLabel}_${fps}_${codec.ifBlank { "std" }}",
            resolutionLabel = resLabel,
            width = w,
            height = h,
            fps = fps,
            bitrate = rate,
            dataSizeBytes = dataSize,
            codec = codec,
            gearName = gearName,
            url = urls.first(),
            fallbackUrls = urls.drop(1),
            hasDetailedMetadata = w > 0 || h > 0 || fps > 0 || rate > 0L,
            isHdr = isHdr,
          )
        )
      }
    }

    val playAddrUrl =
      normalizeWatermarkFreeUrl(
        firstUrlFromUrlHolder(video.optJSONObject("play_addr") ?: video.optJSONObject("playAddr"))
          .ifBlank { video.optString("playAddr", "") }
      )
    val downloadAddrUrl =
      normalizeWatermarkFreeUrl(
        firstUrlFromUrlHolder(video.optJSONObject("download_addr") ?: video.optJSONObject("downloadAddr"))
          .ifBlank { video.optString("downloadAddr", "") }
      )

    if (playAddrUrl.startsWith("http") && rawQualities.none { it.url == playAddrUrl }) {
      val resLabel = VideoQualitySelector.resolveResolutionLabel(defaultWidth, defaultHeight, defaultRatio)
      rawQualities.add(
        VideoQualityOption(
          id = "dy_play_$resLabel",
          resolutionLabel = resLabel,
          width = defaultWidth,
          height = defaultHeight,
          fps = defaultFps,
          url = playAddrUrl,
          hasDetailedMetadata = defaultWidth > 0 || defaultHeight > 0 || defaultFps > 0,
        )
      )
    }

    val sortedQualities = VideoQualitySelector.sortAndDedupe(rawQualities)
    val hdUrl = sortedQualities.firstOrNull()?.url ?: playAddrUrl.ifBlank { downloadAddrUrl }
    val sdUrl =
      VideoQualitySelector.pickByPreset(sortedQualities, VideoQualityPreset.SD_DATA_SAVER)?.url
        ?: playAddrUrl.ifBlank { downloadAddrUrl }.ifBlank { hdUrl }

    val cover =
      firstUrlFromUrlHolder(video.optJSONObject("cover"))
        .ifBlank { firstUrlFromUrlHolder(video.optJSONObject("origin_cover") ?: video.optJSONObject("originCover")) }
        .ifBlank { firstUrlFromUrlHolder(video.optJSONObject("dynamic_cover") ?: video.optJSONObject("dynamicCover")) }
        .ifBlank { video.optString("cover", "") }

    val audioUrl =
      firstUrlFromUrlHolder(music.optJSONObject("play_url") ?: music.optJSONObject("playUrl"))
        .ifBlank { music.optString("playUrl", "") }

    val rawDuration = video.optInt("duration", 0)
    val durationSec = if (rawDuration > 600) rawDuration / 1000 else rawDuration

    val viewCount =
      stats.optLong("play_count", 0L).takeIf { it > 0L }
        ?: stats.optLong("playCount", 0L).takeIf { it > 0L }
        ?: stats.optLong("digg_count", 0L)

    val mediaType = if (slideUrls.isNotEmpty()) MediaType.PHOTO_SLIDE else MediaType.VIDEO
    val pageKind = if (mediaType == MediaType.PHOTO_SLIDE) "note" else "video"

    return MediaPost(
      platform = PlatformType.DOUYIN,
      externalId = id,
      channelHandle = handle,
      title = item.optString("desc", "").ifBlank { "Douyin $id" },
      thumbnailUrl = cover.ifBlank { slideUrls.firstOrNull().orEmpty() },
      sourcePageUrl = "https://www.douyin.com/$pageKind/$id",
      downloadUrlHd = hdUrl,
      downloadUrlSd = sdUrl,
      audioUrl = audioUrl,
      slideImageUrls = slideUrls,
      mediaType = mediaType,
      durationSec = durationSec,
      viewCount = viewCount,
      createdAtEpochSec = item.optLong("create_time", item.optLong("createTime", 0L)),
      qualityOptions = sortedQualities,
    )
  }

  private fun allUrlsFromUrlHolder(obj: JSONObject?): List<String> {
    if (obj == null) return emptyList()
    val arr = obj.optJSONArray("url_list") ?: obj.optJSONArray("urlList") ?: obj.optJSONArray("UrlList") ?: return emptyList()
    val result = mutableListOf<String>()
    for (i in 0 until arr.length()) {
      val s = arr.optString(i, "").trim()
      if (s.startsWith("http", ignoreCase = true)) result.add(s)
    }
    return result
  }

  private fun firstUrlFromUrlHolder(obj: JSONObject?): String {
    if (obj == null) return ""
    return firstUrlFromList(obj.optJSONArray("url_list"))
      .ifBlank { firstUrlFromList(obj.optJSONArray("urlList")) }
      .ifBlank { firstUrlFromList(obj.optJSONArray("UrlList")) }
  }

  private fun firstUrlFromList(arr: JSONArray?): String {
    if (arr == null) return ""
    for (i in 0 until arr.length()) {
      val s = arr.optString(i, "")
      if (s.startsWith("http")) return s
    }
    return ""
  }

  internal fun normalizeWatermarkFreeUrl(rawUrl: String): String {
    if (rawUrl.isBlank()) return ""
    return rawUrl.replace("/playwm/", "/play/")
  }

  private suspend fun resolveRedirect(url: String): String {
    val normalized = if (url.startsWith("http", ignoreCase = true)) url else "https://$url"
    val request =
      Request.Builder()
        .url(normalized)
        .header("User-Agent", USER_AGENT)
        .header("Referer", "https://www.douyin.com/")
        .build()
    return try {
      client.newCall(request).execute().use { response ->
        response.request.url.toString()
      }
    } catch (e: UnknownHostException) {
      throw ExtractorException.NoInternet("No internet connection while resolving Douyin link")
    } catch (e: SocketTimeoutException) {
      throw ExtractorException.Retryable("Timeout resolving Douyin short link")
    } catch (e: IOException) {
      throw ExtractorException.Retryable("Network error resolving Douyin short link: ${e.message}")
    }
  }

  private suspend fun fetchProfileAndPostsFromSsr(
    targetUrl: String,
    fallbackHandle: String,
  ): Pair<ProfileSummary?, List<MediaPost>> {
    val html = fetchDouyinHtml(targetUrl, mobileUa = false)
    val renderJson = extractRenderDataJson(html) ?: return null to emptyList()
    var foundProfile: ProfileSummary? = null
    val posts = mutableListOf<MediaPost>()

    fun walk(node: Any?, depth: Int) {
      if (node == null || depth > 6) return
      when (node) {
        is JSONObject -> {
          if (foundProfile == null) {
            val userObj =
              when {
                node.has("user") && node.optJSONObject("user") != null -> node.optJSONObject("user")
                node.has("sec_uid") && (node.has("nickname") || node.has("follower_count")) -> node
                else -> null
              }
            if (userObj != null) {
              val uid =
                userObj.optString("sec_uid", "")
                  .ifBlank { userObj.optString("unique_id", "") }
                  .ifBlank { fallbackHandle }
              val avatar =
                firstUrlFromUrlHolder(userObj.optJSONObject("avatar_larger"))
                  .ifBlank { firstUrlFromUrlHolder(userObj.optJSONObject("avatar_thumb")) }
              val nick = userObj.optString("nickname", uid).ifBlank { uid }
              val followers =
                userObj.optLong("follower_count", 0L).takeIf { it > 0L }
                  ?: userObj.optLong("mplatform_followers_count", 0L)
              if (nick.isNotBlank()) {
                foundProfile =
                  ProfileSummary(
                    platform = PlatformType.DOUYIN,
                    handle = uid,
                    displayName = nick,
                    avatarUrl = avatar,
                    followerCount = followers,
                    verified = userObj.optString("custom_verify", "").isNotBlank(),
                  )
              }
            }
          }
          if (node.has("aweme_id") || (node.has("id") && (node.has("video") || node.has("images")))) {
            parseAwemeStruct(node, foundProfile?.handle ?: fallbackHandle)?.let { posts.add(it) }
          }
          val keys = node.keys()
          while (keys.hasNext()) {
            val key = keys.next()
            walk(node.opt(key), depth + 1)
          }
        }
        is JSONArray -> {
          for (i in 0 until node.length()) {
            walk(node.opt(i), depth + 1)
          }
        }
      }
    }

    walk(renderJson, 0)
    return foundProfile to posts.distinctBy { it.externalId }
  }

  private fun extractSinglePostFromHtml(
    html: String,
    fallbackPageUrl: String,
    targetAwemeId: String,
  ): MediaPost? {
    val jsonRoots = listOfNotNull(extractRenderDataJson(html), extractRouterDataJson(html))
    val candidates = mutableListOf<MediaPost>()

    fun walk(node: Any?, depth: Int) {
      if (node == null || depth > 7) return
      when (node) {
        is JSONObject -> {
          if (node.has("aweme_id") || (node.has("id") && (node.has("video") || node.has("images")))) {
            parseAwemeStruct(node, extractHandle(fallbackPageUrl).ifBlank { "douyin" })?.let { candidates.add(it) }
          }
          val keys = node.keys()
          while (keys.hasNext()) {
            walk(node.opt(keys.next()), depth + 1)
          }
        }
        is JSONArray -> {
          for (i in 0 until node.length()) {
            walk(node.opt(i), depth + 1)
          }
        }
      }
    }

    jsonRoots.forEach { walk(it, 0) }
    if (candidates.isEmpty()) return null
    return candidates.firstOrNull {
      targetAwemeId.isBlank() || it.externalId == targetAwemeId
    } ?: candidates.first()
  }

  internal fun extractRenderDataJson(html: String): JSONObject? {
    val idx = html.indexOf("RENDER_DATA")
    if (idx < 0) return null
    val gt = html.indexOf('>', idx)
    val end = html.indexOf("</script>", gt)
    if (gt < 0 || end <= gt) return null
    val raw = html.substring(gt + 1, end).trim()
    val decoded =
      if (raw.startsWith("%")) {
        runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)
      } else {
        raw
      }
    return runCatching { JSONObject(decoded) }.getOrNull()
  }

  private fun extractRouterDataJson(html: String): JSONObject? {
    val marker = "window._ROUTER_DATA"
    val idx = html.indexOf(marker)
    if (idx < 0) return null
    val eq = html.indexOf('=', idx)
    val end = html.indexOf("</script>", eq)
    if (eq < 0 || end <= eq) return null
    val raw = html.substring(eq + 1, end).trim().trimEnd(';')
    return runCatching { JSONObject(raw) }.getOrNull()
  }

  private suspend fun fetchDouyinHtml(targetUrl: String, mobileUa: Boolean): String {
    val savedCookie = cookieVault.getCookie(PlatformType.DOUYIN)
    val reqBuilder =
      Request.Builder()
        .url(targetUrl)
        .header("User-Agent", if (mobileUa) MOBILE_USER_AGENT else USER_AGENT)
        .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
        .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
        .header("Referer", "https://www.douyin.com/")
    if (savedCookie.isNotBlank()) {
      reqBuilder.header("Cookie", savedCookie)
    }

    return try {
      client.newCall(reqBuilder.build()).execute().use { response ->
        val setCookies = response.headers("Set-Cookie")
        if (setCookies.isNotEmpty()) {
          val merged = mergeCookieStrings(savedCookie, setCookies)
          if (merged.isNotBlank()) {
            cookieVault.saveCookie(PlatformType.DOUYIN, merged)
          }
        }
        val body = response.body?.string().orEmpty()
        val lower = body.lowercase()
        val needsVerification =
          lower.contains("captcha_verify") ||
            lower.contains("verifycenter") ||
            lower.contains("_bytedance_verify") ||
            lower.contains("ttwid") && body.length < 3000
        if (needsVerification) {
          throw ExtractorException.VerificationRequired(targetUrl, "Douyin verification required")
        }
        if (response.code == 404) {
          throw ExtractorException.Permanent("Douyin page not found (HTTP 404)")
        }
        if (response.code == 403) {
          throw ExtractorException.VerificationRequired(targetUrl, "Douyin browser session required (HTTP 403)")
        }
        if (!response.isSuccessful) {
          throw ExtractorException.Retryable("Douyin HTTP ${response.code}")
        }
        body
      }
    } catch (e: ExtractorException) {
      throw e
    } catch (e: UnknownHostException) {
      throw ExtractorException.NoInternet("No internet connection")
    } catch (e: SocketTimeoutException) {
      throw ExtractorException.Retryable("Douyin connection timed out")
    } catch (e: IOException) {
      throw ExtractorException.Retryable("Douyin network error: ${e.message}")
    }
  }

  private fun mergeCookieStrings(existing: String, setCookieHeaders: List<String>): String {
    val map = linkedMapOf<String, String>()
    existing.split(";").forEach { part ->
      val eq = part.indexOf('=')
      if (eq > 0) {
        map[part.substring(0, eq).trim()] = part.substring(eq + 1).trim()
      }
    }
    setCookieHeaders.forEach { header ->
      val pair = header.substringBefore(";").trim()
      val eq = pair.indexOf('=')
      if (eq > 0) {
        map[pair.substring(0, eq).trim()] = pair.substring(eq + 1).trim()
      }
    }
    return map.entries.joinToString("; ") { "${it.key}=${it.value}" }
  }

  internal fun parseCompactCount(raw: String): Long {
    val clean = raw.trim().uppercase().replace(",", "")
    if (clean.isBlank()) return 0L
    // Support Chinese W (wan = 10,000) and Yi (100,000,000) as well as K/M/B
    val cnWan = Regex("([0-9]+(?:\\.[0-9]+)?)\\s*[W万]").find(clean)
    if (cnWan != null) {
      return ((cnWan.groupValues[1].toDoubleOrNull() ?: 0.0) * 10_000.0).toLong()
    }
    val cnYi = Regex("([0-9]+(?:\\.[0-9]+)?)\\s*亿").find(clean)
    if (cnYi != null) {
      return ((cnYi.groupValues[1].toDoubleOrNull() ?: 0.0) * 100_000_000.0).toLong()
    }
    val match = Regex("([0-9]+(?:\\.[0-9]+)?)\\s*([KMB])?").find(clean) ?: return 0L
    val num = match.groupValues[1].toDoubleOrNull() ?: return 0L
    val multiplier =
      when (match.groupValues[2]) {
        "K" -> 1_000.0
        "M" -> 1_000_000.0
        "B" -> 1_000_000_000.0
        else -> 1.0
      }
    return (num * multiplier).toLong()
  }

  companion object {
    const val USER_AGENT = TikTokExtractor.USER_AGENT
    const val MOBILE_USER_AGENT =
      "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
  }
}
