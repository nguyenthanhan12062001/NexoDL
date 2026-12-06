package com.example.extractor

import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

class TikTokExtractor(
  private val client: OkHttpClient,
  private val cookieVault: CookieVault,
) : PlatformExtractor {

  override val platform: PlatformType = PlatformType.TIKTOK
  private val apiMutex = Mutex()
  private var lastApiCallAtMs: Long = 0L

  @Volatile
  private var tikwmBlockedUntilMs: Long = 0L

  override fun canHandle(rawInput: String): Boolean {
    val trimmed = rawInput.trim()
    if (trimmed.isBlank()) return false
    val lower = trimmed.lowercase()
    if (
      lower.contains("douyin.com") ||
      lower.contains("iesdouyin.com") ||
      lower.startsWith("douyin:") ||
      trimmed.startsWith("MS4wLjABAAAA")
    ) {
      return false
    }
    return lower.contains("tiktok.com") ||
      lower.startsWith("tiktok:") ||
      canHandleBareHandle(trimmed)
  }

  override fun canHandleBareHandle(rawInput: String): Boolean {
    val t = rawInput.trim()
    if (t.isBlank()) return false
    val lower = t.lowercase()
    if (
      lower.contains("douyin.com") ||
      lower.contains("iesdouyin.com") ||
      lower.startsWith("douyin:") ||
      t.startsWith("MS4wLjABAAAA")
    ) {
      return false
    }
    return !t.contains("://") &&
      !t.contains("/") &&
      !t.contains(":") &&
      !t.contains(" ") &&
      t.length in 2..40
  }

  override fun resolveProfile(
    rawInput: String,
    mode: ScanMode,
    startCursor: String,
    scanDelayMs: Long,
  ): Flow<ScanEvent> = flow {
    val trimmed = rawInput.trim()
    if (trimmed.isBlank()) {
      emit(ScanEvent.Failed(ErrorKind.PERMANENT, "Empty TikTok input", startCursor))
      return@flow
    }

    val resolvedUrl =
      if (trimmed.contains("vt.tiktok.com") || trimmed.contains("vm.tiktok.com") || trimmed.contains("/t/")) {
        emit(ScanEvent.Log(LogLevel.INFO, "Resolving short link: $trimmed"))
        try {
          resolveRedirect(trimmed)
        } catch (e: CancellationException) {
          throw e
        } catch (e: ExtractorException) {
          emit(ScanEvent.Failed(e.kind, e.message, startCursor))
          return@flow
        }
      } else {
        trimmed
      }

    // Single video URL branch
    if (isSingleVideoUrl(resolvedUrl)) {
      emit(ScanEvent.Log(LogLevel.INFO, "Detected single TikTok post link, fetching metadata…"))
      try {
        val post = refreshDownloadUrls(resolvedUrl, preferHd = true)
        emit(
          ScanEvent.ProfileLoaded(
            ProfileSummary(
              platform = PlatformType.TIKTOK,
              handle = post.channelHandle,
              displayName = post.channelHandle,
              avatarUrl = post.thumbnailUrl,
              followerCount = 0L,
            )
          )
        )
        emit(ScanEvent.PageLoaded(pageIndex = 1, posts = listOf(post), hasMore = false, nextCursor = "0"))
        emit(ScanEvent.Log(LogLevel.SUCCESS, "Loaded single post ${post.externalId}"))
        emit(ScanEvent.Completed(1))
      } catch (e: CancellationException) {
        throw e
      } catch (e: ExtractorException) {
        if (e is ExtractorException.VerificationRequired) {
          emit(ScanEvent.VerificationNeeded(e.url, startCursor))
        } else {
          emit(ScanEvent.Failed(e.kind, e.message, startCursor))
        }
      }
      return@flow
    }

    val handle = extractHandle(resolvedUrl)
    if (handle.isBlank()) {
      emit(ScanEvent.Failed(ErrorKind.PERMANENT, "Could not parse @username from '$trimmed'", startCursor))
      return@flow
    }

    if (startCursor == "0") {
      emit(ScanEvent.Log(LogLevel.INFO, "Scanning TikTok profile @$handle…"))
      try {
        val profile = fetchProfileInfo(handle)
        emit(ScanEvent.ProfileLoaded(profile))
        emit(ScanEvent.Log(LogLevel.SUCCESS, "Profile loaded: ${profile.displayName} (@${profile.handle})"))
        delay(600L)
      } catch (e: CancellationException) {
        throw e
      } catch (e: ExtractorException) {
        if (e is ExtractorException.VerificationRequired) {
          emit(ScanEvent.VerificationNeeded(e.url, startCursor))
          return@flow
        }
        emit(ScanEvent.Log(LogLevel.WARNING, "Profile header fallback (@$handle): ${e.message}"))
        emit(
          ScanEvent.ProfileLoaded(
            ProfileSummary(
              platform = PlatformType.TIKTOK,
              handle = handle,
              displayName = "@$handle",
              avatarUrl = "",
              followerCount = 0L,
            )
          )
        )
      }
    } else {
      emit(ScanEvent.Log(LogLevel.INFO, "Resuming scan for @$handle at cursor=$startCursor…"))
    }

    var cursor = startCursor.ifBlank { "0" }
    var pageIndex = 1
    var totalScanned = 0
    var hasMore = true

    while (hasMore) {
      emit(ScanEvent.Log(LogLevel.INFO, "Fetching page $pageIndex (cursor=$cursor)…"))
      try {
        val page = fetchUserPostsPage(handle, cursor)
        totalScanned += page.posts.size
        emit(
          ScanEvent.PageLoaded(
            pageIndex = pageIndex,
            posts = page.posts,
            hasMore = page.hasMore && mode == ScanMode.ALL,
            nextCursor = page.nextCursor,
          )
        )
        emit(ScanEvent.Log(LogLevel.SUCCESS, "Page $pageIndex: +${page.posts.size} videos (total $totalScanned)"))

        if (mode == ScanMode.LATEST_30 || !page.hasMore || page.posts.isEmpty()) {
          hasMore = false
        } else {
          cursor = page.nextCursor
          pageIndex++
          val safeDelay = scanDelayMs.coerceIn(500L, 5000L)
          emit(ScanEvent.CoolingDown(pageIndex, totalScanned, safeDelay))
          emit(ScanEvent.Log(LogLevel.INFO, "Cooling down ${safeDelay}ms before page $pageIndex…"))
          delay(safeDelay)
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: ExtractorException.VerificationRequired) {
        emit(ScanEvent.Log(LogLevel.WARNING, "Browser verification/extraction required for @$handle"))
        emit(ScanEvent.VerificationNeeded(e.url, cursor))
        return@flow
      } catch (e: ExtractorException) {
        emit(ScanEvent.Log(LogLevel.ERROR, "Scan failed at page $pageIndex: ${e.message}"))
        emit(ScanEvent.Failed(e.kind, e.message, cursor))
        return@flow
      }
    }

    emit(ScanEvent.Completed(totalScanned))
  }.flowOn(Dispatchers.IO)

  override suspend fun refreshDownloadUrls(sourcePageUrl: String, preferHd: Boolean): MediaPost {
    if (preferHd) {
      var directVerifError: ExtractorException.VerificationRequired? = null
      try {
        val directPost = fetchSinglePostDirectFromTikTok(sourcePageUrl)
        if (directPost.downloadUrlHd.isNotBlank() || directPost.qualityOptions.isNotEmpty() || directPost.slideImageUrls.isNotEmpty()) {
          return directPost
        }
      } catch (e: ExtractorException.NoInternet) {
        throw e
      } catch (e: ExtractorException.VerificationRequired) {
        directVerifError = e
      } catch (_: ExtractorException) {
        // Fall through to tikwm API fallback
      }

      if (System.currentTimeMillis() >= tikwmBlockedUntilMs) {
        try {
          return fetchFromTikwmSingle(sourcePageUrl, preferHd = true)
        } catch (e: ExtractorException) {
          if (e is ExtractorException.NoInternet) throw e
          if (directVerifError != null) throw directVerifError
          if (e is ExtractorException.Permanent) throw e
        }
      }
      if (directVerifError != null) throw directVerifError
    } else if (System.currentTimeMillis() >= tikwmBlockedUntilMs) {
      try {
        return fetchFromTikwmSingle(sourcePageUrl, preferHd = false)
      } catch (e: ExtractorException) {
        if (e is ExtractorException.Permanent || e is ExtractorException.NoInternet) throw e
      }
    }
    return fetchSinglePostDirectFromTikTok(sourcePageUrl)
  }

  override suspend fun fetchPostQualities(post: MediaPost): MediaPost {
    if (post.sourcePageUrl.isBlank()) return post
    var verifError: ExtractorException.VerificationRequired? = null
    try {
      val direct = fetchSinglePostDirectFromTikTok(post.sourcePageUrl)
      if (direct.qualityOptions.isNotEmpty()) {
        return post.copy(
          title = post.title.ifBlank { direct.title },
          thumbnailUrl = post.thumbnailUrl.ifBlank { direct.thumbnailUrl },
          downloadUrlHd = direct.downloadUrlHd.ifBlank { post.downloadUrlHd },
          downloadUrlSd = direct.downloadUrlSd.ifBlank { post.downloadUrlSd },
          audioUrl = direct.audioUrl.ifBlank { post.audioUrl },
          slideImageUrls = direct.slideImageUrls.ifEmpty { post.slideImageUrls },
          durationSec = if (post.durationSec > 0) post.durationSec else direct.durationSec,
          viewCount = if (post.viewCount > 0L) post.viewCount else direct.viewCount,
          qualityOptions = direct.qualityOptions,
        )
      }
    } catch (e: ExtractorException.NoInternet) {
      throw e
    } catch (e: ExtractorException.VerificationRequired) {
      verifError = e
    } catch (_: ExtractorException) {
      // Fallback to tikwm below if needed
    }

    if (post.qualityOptions.isEmpty() && System.currentTimeMillis() >= tikwmBlockedUntilMs) {
      try {
        val tikwm = fetchFromTikwmSingle(post.sourcePageUrl, preferHd = true)
        return post.copy(
          downloadUrlHd = tikwm.downloadUrlHd.ifBlank { post.downloadUrlHd },
          downloadUrlSd = tikwm.downloadUrlSd.ifBlank { post.downloadUrlSd },
          audioUrl = tikwm.audioUrl.ifBlank { post.audioUrl },
          slideImageUrls = tikwm.slideImageUrls.ifEmpty { post.slideImageUrls },
          durationSec = if (post.durationSec > 0) post.durationSec else tikwm.durationSec,
          qualityOptions = tikwm.qualityOptions,
        )
      } catch (e: ExtractorException) {
        if (e is ExtractorException.NoInternet) throw e
      }
    }

    if (post.qualityOptions.isEmpty() && verifError != null) {
      throw verifError
    }
    return post
  }

  private suspend fun fetchFromTikwmSingle(sourcePageUrl: String, preferHd: Boolean): MediaPost {
    val apiUrl =
      "https://www.tikwm.com/api/".toHttpUrl().newBuilder()
        .addQueryParameter("url", sourcePageUrl)
        .addQueryParameter("hd", if (preferHd) "1" else "0")
        .build()
    val json = executeJsonGet(apiUrl.toString())
    val data = json.optJSONObject("data")
      ?: throw ExtractorException.Permanent("Media data missing or private")
    return parsePostObject(data, fallbackHandle = data.optJSONObject("author")?.optString("unique_id").orEmpty())
  }

  private fun isSingleVideoUrl(input: String): Boolean {
    val lower = input.lowercase()
    return lower.contains("/video/") || lower.contains("/photo/")
  }

  internal fun extractHandle(input: String): String {
    val trimmed = input.trim().removePrefix("tiktok:").removePrefix("TIKTOK:")
    val cleaned = trimmed.substringBefore("?").trimEnd('/')
    val atIndex = cleaned.indexOf('@')
    if (atIndex >= 0) {
      return cleaned.substring(atIndex + 1).substringBefore('/').trim()
    }
    if (!cleaned.contains("://") && !cleaned.contains("/")) {
      return cleaned.removePrefix("@").trim()
    }
    return cleaned.substringAfterLast('/').removePrefix("@").trim()
  }

  private suspend fun resolveRedirect(url: String): String {
    val normalized = if (url.startsWith("http")) url else "https://$url"
    val request = Request.Builder()
      .url(normalized)
      .header("User-Agent", USER_AGENT)
      .build()
    return try {
      client.newCall(request).execute().use { response ->
        response.request.url.toString()
      }
    } catch (e: UnknownHostException) {
      throw ExtractorException.NoInternet("No internet connection while resolving short URL")
    } catch (e: SocketTimeoutException) {
      throw ExtractorException.Retryable("Timeout resolving short link")
    } catch (e: IOException) {
      throw ExtractorException.Retryable("Network error resolving short link: ${e.message}")
    }
  }

  private suspend fun fetchProfileInfo(handle: String): ProfileSummary {
    if (System.currentTimeMillis() >= tikwmBlockedUntilMs) {
      val url =
        "https://www.tikwm.com/api/user/info".toHttpUrl().newBuilder()
          .addQueryParameter("unique_id", handle)
          .build()
      try {
        val json = executeJsonGet(url.toString())
        val data = json.optJSONObject("data")
          ?: throw ExtractorException.Permanent("TikTok profile @$handle not found")
        val user = data.optJSONObject("user") ?: JSONObject()
        val stats = data.optJSONObject("stats") ?: JSONObject()

        return ProfileSummary(
          platform = PlatformType.TIKTOK,
          handle = user.optString("uniqueId", handle).ifBlank { handle },
          displayName = user.optString("nickname", "@$handle").ifBlank { "@$handle" },
          avatarUrl = user.optString("avatarLarger", user.optString("avatarMedium", "")),
          followerCount = stats.optLong("followerCount", 0L),
          verified = user.optBoolean("verified", false),
        )
      } catch (e: ExtractorException) {
        if (e is ExtractorException.Permanent || e is ExtractorException.NoInternet) throw e
      }
    }
    return fetchProfileDirectFromTikTok(handle)
  }

  private data class PostsPage(
    val posts: List<MediaPost>,
    val hasMore: Boolean,
    val nextCursor: String,
  )

  private suspend fun fetchUserPostsPage(handle: String, cursor: String): PostsPage {
    if (System.currentTimeMillis() >= tikwmBlockedUntilMs) {
      val url =
        "https://www.tikwm.com/api/user/posts".toHttpUrl().newBuilder()
          .addQueryParameter("unique_id", handle)
          .addQueryParameter("count", "30")
          .addQueryParameter("cursor", cursor)
          .build()
      try {
        val json =
          try {
            executeJsonGet(url.toString())
          } catch (e: ExtractorException.Retryable) {
            if (System.currentTimeMillis() < tikwmBlockedUntilMs) throw e
            executeJsonPost(
              "https://www.tikwm.com/api/user/posts",
              FormBody.Builder()
                .add("unique_id", handle)
                .add("count", "30")
                .add("cursor", cursor)
                .build(),
            )
          }
        val data = json.optJSONObject("data")
          ?: throw ExtractorException.Permanent("Profile @$handle is private or unavailable")

        val videos = data.optJSONArray("videos")
        val list = mutableListOf<MediaPost>()
        if (videos != null) {
          for (i in 0 until videos.length()) {
            val obj = videos.optJSONObject(i) ?: continue
            list.add(parsePostObject(obj, fallbackHandle = handle))
          }
        }
        val hasMore = data.optBoolean("hasMore", false)
        val nextCursor = data.optString("cursor", "0")
        return PostsPage(posts = list, hasMore = hasMore, nextCursor = nextCursor)
      } catch (e: ExtractorException) {
        if (e is ExtractorException.Permanent || e is ExtractorException.NoInternet) throw e
        // Fall through to direct TikTok extraction / WebView session when tikwm.com is blocked (e.g. HTTP 403)
      }
    }

    return fetchUserPostsDirectFromTikTok(handle)
  }

  internal suspend fun fetchProfileDirectFromTikTok(handle: String): ProfileSummary {
    val html = fetchTikTokHtml("https://www.tiktok.com/@$handle")
    val rehydration = extractScriptJson(html, "__UNIVERSAL_DATA_FOR_REHYDRATION__")
      ?: throw ExtractorException.VerificationRequired(
        "https://www.tiktok.com/@$handle",
        "TikTok profile requires WebView verification",
      )
    val scope = rehydration.optJSONObject("__DEFAULT_SCOPE__") ?: JSONObject()
    val detail = scope.optJSONObject("webapp.user-detail") ?: JSONObject()
    val userInfo = detail.optJSONObject("userInfo") ?: JSONObject()
    val user = userInfo.optJSONObject("user") ?: JSONObject()
    val stats = userInfo.optJSONObject("stats") ?: JSONObject()
    val uniqueId = user.optString("uniqueId", handle).ifBlank { handle }
    return ProfileSummary(
      platform = PlatformType.TIKTOK,
      handle = uniqueId,
      displayName = user.optString("nickname", "@$uniqueId").ifBlank { "@$uniqueId" },
      avatarUrl = user.optString("avatarLarger", user.optString("avatarMedium", "")),
      followerCount = stats.optLong("followerCount", 0L),
      verified = user.optBoolean("verified", false),
    )
  }

  private suspend fun fetchUserPostsDirectFromTikTok(handle: String): PostsPage {
    val targetUrl = "https://www.tiktok.com/@$handle"
    val html = fetchTikTokHtml(targetUrl)
    val posts = mutableListOf<MediaPost>()

    val rehydration = extractScriptJson(html, "__UNIVERSAL_DATA_FOR_REHYDRATION__")
    if (rehydration != null) {
      val itemModule = rehydration.optJSONObject("ItemModule")
      if (itemModule != null) {
        val keys = itemModule.keys()
        while (keys.hasNext()) {
          val key = keys.next()
          val itemObj = itemModule.optJSONObject(key) ?: continue
          parseUniversalItemStruct(itemObj, handle)?.let { posts.add(it) }
        }
      }
      val scope = rehydration.optJSONObject("__DEFAULT_SCOPE__")
      val userDetail = scope?.optJSONObject("webapp.user-detail")
      val itemList = userDetail?.optJSONArray("itemList")
      if (itemList != null) {
        for (i in 0 until itemList.length()) {
          val itemObj = itemList.optJSONObject(i) ?: continue
          parseUniversalItemStruct(itemObj, handle)?.let { posts.add(it) }
        }
      }
    }

    if (posts.isEmpty()) {
      val sigi = extractScriptJson(html, "SIGI_STATE")
      val itemModule = sigi?.optJSONObject("ItemModule")
      if (itemModule != null) {
        val keys = itemModule.keys()
        while (keys.hasNext()) {
          val key = keys.next()
          val itemObj = itemModule.optJSONObject(key) ?: continue
          parseUniversalItemStruct(itemObj, handle)?.let { posts.add(it) }
        }
      }
    }

    val distinct = posts.distinctBy { it.externalId }
    if (distinct.isEmpty()) {
      // TikTok channel feed is loaded client-side via JS/XHR; open WebView to render & extract the list.
      throw ExtractorException.VerificationRequired(
        targetUrl,
        "Load channel video list in TikTok WebView",
      )
    }

    return PostsPage(posts = distinct, hasMore = false, nextCursor = "0")
  }

  internal suspend fun fetchSinglePostDirectFromTikTok(pageUrl: String): MediaPost {
    val normalized = if (pageUrl.startsWith("http")) pageUrl else "https://$pageUrl"
    val html = fetchTikTokHtml(normalized)
    val rehydration = extractScriptJson(html, "__UNIVERSAL_DATA_FOR_REHYDRATION__")
    if (rehydration != null) {
      parseUniversalVideoData(rehydration, normalized)?.let { return it }
    }
    val sigi = extractScriptJson(html, "SIGI_STATE")
    val itemModule = sigi?.optJSONObject("ItemModule")
    if (itemModule != null) {
      val keys = itemModule.keys()
      while (keys.hasNext()) {
        val key = keys.next()
        val itemObj = itemModule.optJSONObject(key) ?: continue
        parseUniversalItemStruct(itemObj, extractHandle(normalized))?.let { return it }
      }
    }
    throw ExtractorException.VerificationRequired(normalized, "TikTok video stream requires verification")
  }

  internal fun parseUniversalVideoData(rehydration: JSONObject, sourcePageUrl: String): MediaPost? {
    val scope = rehydration.optJSONObject("__DEFAULT_SCOPE__") ?: return null
    val videoDetail = scope.optJSONObject("webapp.video-detail") ?: return null
    val itemInfo = videoDetail.optJSONObject("itemInfo") ?: return null
    val item = itemInfo.optJSONObject("itemStruct") ?: return null
    return parseUniversalItemStruct(item, extractHandle(sourcePageUrl))
  }

  internal fun parseUniversalItemStruct(item: JSONObject, fallbackHandle: String): MediaPost? {
    val id = item.optString("id", "").ifBlank { item.optString("aweme_id", "") }
    if (id.isBlank()) return null

    val authorObj = item.optJSONObject("author") ?: JSONObject()
    val authorStr = item.optString("author", "").takeIf { !it.startsWith("{") }.orEmpty()
    val handle =
      authorObj.optString("uniqueId", "")
        .ifBlank { authorObj.optString("unique_id", "") }
        .ifBlank { authorStr }
        .ifBlank { fallbackHandle }
        .ifBlank { "tiktok" }

    val video = item.optJSONObject("video") ?: JSONObject()
    val music = item.optJSONObject("music") ?: JSONObject()
    val stats = item.optJSONObject("stats") ?: item.optJSONObject("statistics") ?: JSONObject()

    val videoMetaFps =
      video.optInt("fps", 0).takeIf { it > 0 }
        ?: video.optInt("FPS", 0).takeIf { it > 0 }
        ?: video.optJSONObject("videoMeta")?.optInt("fps", 0)?.takeIf { it > 0 }
        ?: 0
    val defaultWidth = video.optInt("width", 0)
    val defaultHeight = video.optInt("height", 0)
    val defaultRatio = video.optString("ratio", "")

    val rawQualityOptions = mutableListOf<VideoQualityOption>()
    val bitrateInfo = video.optJSONArray("bitrateInfo") ?: video.optJSONArray("bit_rate")
    if (bitrateInfo != null && bitrateInfo.length() > 0) {
      for (i in 0 until bitrateInfo.length()) {
        val br = bitrateInfo.optJSONObject(i) ?: continue
        val formatStr = br.optString("format", br.optString("Format", ""))
        val playAddrObj = br.optJSONObject("PlayAddr") ?: br.optJSONObject("play_addr")
        val urls =
          extractUrlsFromJsonHolder(playAddrObj)
            .filter { VideoQualitySelector.isDirectMp4StreamUrl(it, formatStr) }
        if (urls.isEmpty()) continue

        val w =
          playAddrObj?.optInt("Width", 0)?.takeIf { it > 0 }
            ?: playAddrObj?.optInt("width", 0)?.takeIf { it > 0 }
            ?: defaultWidth
        val h =
          playAddrObj?.optInt("Height", 0)?.takeIf { it > 0 }
            ?: playAddrObj?.optInt("height", 0)?.takeIf { it > 0 }
            ?: defaultHeight
        val gearName = br.optString("GearName", br.optString("gear_name", ""))
        val urlKey = playAddrObj?.optString("UrlKey", playAddrObj.optString("url_key", "")).orEmpty()
        val videoExtra = br.optString("video_extra", br.optString("VideoExtra", ""))
        val fps =
          br.optInt("FPS", 0).takeIf { it > 0 }
            ?: br.optInt("fps", 0).takeIf { it > 0 }
            ?: playAddrObj?.optInt("FPS", 0)?.takeIf { it > 0 }
            ?: playAddrObj?.optInt("fps", 0)?.takeIf { it > 0 }
            ?: VideoQualitySelector.extractFpsFromText(gearName).takeIf { it > 0 }
            ?: VideoQualitySelector.extractFpsFromText(urlKey).takeIf { it > 0 }
            ?: videoMetaFps
        val bitrate = br.optLong("Bitrate", br.optLong("bit_rate", 0L))
        val dataSize =
          playAddrObj?.optLong("DataSize", 0L)?.takeIf { it > 0L }
            ?: playAddrObj?.optLong("data_size", 0L)
            ?: 0L
        val codec =
          VideoQualitySelector.normalizeCodecLabel(
            rawCodec = br.optString("CodecType", br.optString("codec_type", "")),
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
        rawQualityOptions.add(
          VideoQualityOption(
            id = "tt_br_${i}_${resLabel}_${fps}_${codec.ifBlank { "std" }}",
            resolutionLabel = resLabel,
            width = w,
            height = h,
            fps = fps,
            bitrate = bitrate,
            dataSizeBytes = dataSize,
            codec = codec,
            gearName = gearName,
            url = urls.first(),
            fallbackUrls = urls.drop(1),
            hasDetailedMetadata = true,
            isHdr = isHdr,
          )
        )
      }
    }

    val directPlayUrls = extractDirectVideoFieldUrls(video, "playAddr", "play_addr")
    val directDownloadUrls = extractDirectVideoFieldUrls(video, "downloadAddr", "download_addr")
    val directPlay = directPlayUrls.firstOrNull().orEmpty()
    val directDownload = directDownloadUrls.firstOrNull().orEmpty()

    if (directPlay.isNotBlank() && rawQualityOptions.none { it.url == directPlay }) {
      val resLabel = VideoQualitySelector.resolveResolutionLabel(defaultWidth, defaultHeight, defaultRatio)
      val size = video.optLong("size", 0L)
      rawQualityOptions.add(
        VideoQualityOption(
          id = "tt_direct_play_$resLabel",
          resolutionLabel = resLabel,
          width = defaultWidth,
          height = defaultHeight,
          fps = videoMetaFps,
          bitrate = video.optLong("bitrate", 0L),
          dataSizeBytes = size,
          codec = VideoQualitySelector.normalizeCodecLabel(video.optString("codecType", ""), -1, video.optString("format", "")),
          url = directPlay,
          fallbackUrls = directPlayUrls.drop(1),
          hasDetailedMetadata = defaultWidth > 0 || defaultHeight > 0 || videoMetaFps > 0,
        )
      )
    }
    if (rawQualityOptions.isEmpty() && directDownload.isNotBlank()) {
      val resLabel = VideoQualitySelector.resolveResolutionLabel(defaultWidth, defaultHeight, defaultRatio)
      rawQualityOptions.add(
        VideoQualityOption(
          id = "tt_direct_dl_$resLabel",
          resolutionLabel = resLabel,
          width = defaultWidth,
          height = defaultHeight,
          fps = videoMetaFps,
          url = directDownload,
          fallbackUrls = directDownloadUrls.drop(1),
          hasDetailedMetadata = defaultWidth > 0 || defaultHeight > 0 || videoMetaFps > 0,
        )
      )
    }

    val sortedQualities = VideoQualitySelector.sortAndDedupe(rawQualityOptions)
    val hdUrl = sortedQualities.firstOrNull()?.url ?: directPlay.ifBlank { directDownload }
    val sdUrl =
      VideoQualitySelector.pickByPreset(sortedQualities, VideoQualityPreset.SD_DATA_SAVER)?.url
        ?: directPlay.ifBlank { directDownload }.ifBlank { hdUrl }
    val cover =
      video.optString("cover", "")
        .ifBlank { video.optString("originCover", "") }
        .ifBlank { video.optString("dynamicCover", "") }

    val imagePost = item.optJSONObject("imagePost")
    val slideUrls = mutableListOf<String>()
    val imagesArr = imagePost?.optJSONArray("images")
    if (imagesArr != null) {
      for (i in 0 until imagesArr.length()) {
        val imgObj = imagesArr.optJSONObject(i) ?: continue
        val imgUrl =
          imgObj.optJSONObject("imageURL")?.optJSONArray("urlList")?.optString(0).orEmpty()
        if (imgUrl.startsWith("http")) slideUrls.add(imgUrl)
      }
    }

    val mediaType = if (slideUrls.isNotEmpty()) MediaType.PHOTO_SLIDE else MediaType.VIDEO
    val viewCount =
      stats.optLong("playCount", 0L).takeIf { it > 0 }
        ?: stats.optLong("play_count", 0L)

    return MediaPost(
      platform = PlatformType.TIKTOK,
      externalId = id,
      channelHandle = handle,
      title = item.optString("desc", "").ifBlank { "TikTok $id" },
      thumbnailUrl = cover.ifBlank { slideUrls.firstOrNull().orEmpty() },
      sourcePageUrl = "https://www.tiktok.com/@$handle/video/$id",
      downloadUrlHd = hdUrl,
      downloadUrlSd = sdUrl,
      audioUrl = music.optString("playUrl", ""),
      slideImageUrls = slideUrls,
      mediaType = mediaType,
      durationSec = video.optInt("duration", 0),
      viewCount = viewCount,
      createdAtEpochSec = item.optLong("createTime", 0L),
      qualityOptions = sortedQualities,
    )
  }

  private fun extractUrlsFromJsonHolder(obj: JSONObject?): List<String> {
    if (obj == null) return emptyList()
    val arr = obj.optJSONArray("UrlList") ?: obj.optJSONArray("url_list") ?: obj.optJSONArray("urlList") ?: return emptyList()
    val result = mutableListOf<String>()
    for (i in 0 until arr.length()) {
      val s = arr.optString(i, "").trim()
      if (s.startsWith("http", ignoreCase = true)) {
        result.add(s)
      }
    }
    return result
  }

  private fun extractDirectVideoFieldUrls(video: JSONObject, vararg keys: String): List<String> {
    for (key in keys) {
      val obj = video.optJSONObject(key)
      if (obj != null) {
        val urls = extractUrlsFromJsonHolder(obj)
        if (urls.isNotEmpty()) return urls
      }
      val str = video.optString(key, "").trim()
      if (str.startsWith("http", ignoreCase = true) && !str.startsWith("{")) {
        return listOf(str)
      }
    }
    return emptyList()
  }

  override fun parseWebViewPayload(
    rawJson: String,
    fallbackInput: String,
  ): Pair<ProfileSummary?, List<MediaPost>>? {
    if (rawJson.isBlank()) return null
    val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
    val fallbackHandle = extractHandle(fallbackInput).ifBlank { "tiktok" }

    val profileObj = root.optJSONObject("profile")
    val profile =
      if (profileObj != null) {
        val uniqueId = profileObj.optString("uniqueId", fallbackHandle).ifBlank { fallbackHandle }
        val followers =
          profileObj.optLong("followerCount", 0L).takeIf { it > 0L }
            ?: parseCompactCount(profileObj.optString("followerText", ""))
        ProfileSummary(
          platform = PlatformType.TIKTOK,
          handle = uniqueId,
          displayName = profileObj.optString("nickname", "@$uniqueId").ifBlank { "@$uniqueId" },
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
        val parsed = parseUniversalItemStruct(obj, profile?.handle ?: fallbackHandle) ?: continue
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
        val title = obj.optString("title", "").ifBlank { "TikTok $id" }
        val views = parseCompactCount(obj.optString("viewsText", ""))
        val pageUrl =
          obj.optString("url", "").takeIf { it.startsWith("http") }
            ?: "https://www.tiktok.com/@$handle/${if (isPhoto) "photo" else "video"}/$id"

        postsById[id] =
          MediaPost(
            platform = PlatformType.TIKTOK,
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

  internal fun parseCompactCount(raw: String): Long {
    val clean = raw.trim().uppercase().replace(",", "")
    if (clean.isBlank()) return 0L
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

  private fun extractScriptJson(html: String, scriptId: String): JSONObject? {
    val idx = html.indexOf(scriptId)
    if (idx < 0) return null
    val gt = html.indexOf('>', idx)
    val end = html.indexOf("</script>", gt)
    if (gt < 0 || end <= gt) return null
    val jsonStr = html.substring(gt + 1, end).trim()
    return runCatching { JSONObject(jsonStr) }.getOrNull()
  }

  private suspend fun fetchTikTokHtml(targetUrl: String): String {
    val savedCookie = cookieVault.getCookie(PlatformType.TIKTOK)
    val reqBuilder = Request.Builder()
      .url(targetUrl)
      .header("User-Agent", USER_AGENT)
      .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
      .header("Accept-Language", "en-US,en;q=0.9")
    if (savedCookie.isNotBlank()) {
      reqBuilder.header("Cookie", savedCookie)
    }

    return try {
      client.newCall(reqBuilder.build()).execute().use { response ->
        val setCookies = response.headers("Set-Cookie")
        if (setCookies.isNotEmpty()) {
          val merged = mergeCookieStrings(savedCookie, setCookies)
          if (merged.isNotBlank()) {
            cookieVault.saveCookie(PlatformType.TIKTOK, merged)
          }
        }
        val body = response.body?.string().orEmpty()
        val lower = body.lowercase()
        val isTikTokCaptcha =
          lower.contains("verifycenter") ||
            lower.contains("tiktok-verify") ||
            lower.contains("captcha-disable")
        if (isTikTokCaptcha) {
          throw ExtractorException.VerificationRequired(targetUrl, "TikTok verification required")
        }
        if (response.code == 404) {
          throw ExtractorException.Permanent("TikTok page not found (HTTP 404)")
        }
        if (response.code == 403) {
          throw ExtractorException.VerificationRequired(targetUrl, "TikTok browser session required (HTTP 403)")
        }
        if (!response.isSuccessful) {
          throw ExtractorException.Retryable("TikTok HTTP ${response.code}")
        }
        body
      }
    } catch (e: ExtractorException) {
      throw e
    } catch (e: UnknownHostException) {
      throw ExtractorException.NoInternet("No internet connection")
    } catch (e: SocketTimeoutException) {
      throw ExtractorException.Retryable("TikTok connection timed out")
    } catch (e: IOException) {
      throw ExtractorException.Retryable("TikTok network error: ${e.message}")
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

  private fun parsePostObject(obj: JSONObject, fallbackHandle: String): MediaPost {
    val author = obj.optJSONObject("author")
    val handle = author?.optString("unique_id")?.takeIf { it.isNotBlank() } ?: fallbackHandle
    val videoId = obj.optString("video_id", obj.optString("id", ""))
    val imagesArr = obj.optJSONArray("images")
    val slideImages = mutableListOf<String>()
    if (imagesArr != null) {
      for (i in 0 until imagesArr.length()) {
        val img = imagesArr.optString(i)
        if (img.isNotBlank()) slideImages.add(img)
      }
    }
    val mediaType = if (slideImages.isNotEmpty()) MediaType.PHOTO_SLIDE else MediaType.VIDEO
    val hdPlayUrl = obj.optString("hdplay", "").trim()
    val playUrl = obj.optString("play", "").trim()
    val hdUrl = hdPlayUrl.ifBlank { playUrl }
    val sdUrl = playUrl.ifBlank { hdUrl }
    val hdSize = obj.optLong("hd_size", 0L)
    val sdSize = obj.optLong("size", 0L)
    val tikwmQualities = buildList {
      if (hdPlayUrl.startsWith("http", ignoreCase = true)) {
        add(
          VideoQualityOption(
            id = "tikwm_hd",
            resolutionLabel = "HD",
            dataSizeBytes = hdSize,
            url = hdPlayUrl,
            hasDetailedMetadata = false,
          )
        )
      }
      if (playUrl.startsWith("http", ignoreCase = true) && playUrl != hdPlayUrl) {
        add(
          VideoQualityOption(
            id = "tikwm_sd",
            resolutionLabel = "SD",
            dataSizeBytes = sdSize,
            url = playUrl,
            hasDetailedMetadata = false,
          )
        )
      }
    }
    val musicUrl = obj.optString("music", "")
    val cover = obj.optString("cover", obj.optString("origin_cover", ""))
    val title = obj.optString("title", "").ifBlank { "TikTok $videoId" }
    val pageUrl = "https://www.tiktok.com/@$handle/video/$videoId"

    return MediaPost(
      platform = PlatformType.TIKTOK,
      externalId = videoId,
      channelHandle = handle,
      title = title,
      thumbnailUrl = cover,
      sourcePageUrl = pageUrl,
      downloadUrlHd = hdUrl,
      downloadUrlSd = sdUrl,
      audioUrl = musicUrl,
      slideImageUrls = slideImages,
      mediaType = mediaType,
      durationSec = obj.optInt("duration", 0),
      viewCount = obj.optLong("play_count", 0L),
      createdAtEpochSec = obj.optLong("create_time", 0L),
      qualityOptions = tikwmQualities,
    )
  }

  internal suspend fun executeJsonGet(apiUrl: String): JSONObject {
    val req = Request.Builder()
      .url(apiUrl)
      .header("User-Agent", USER_AGENT)
      .header("Accept", "application/json, text/plain, */*")
      .header("Origin", "https://www.tikwm.com")
      .header("Referer", "https://www.tikwm.com/")
      .build()
    return executeJsonRequest(req)
  }

  private suspend fun executeJsonPost(apiUrl: String, formBody: FormBody): JSONObject {
    val req = Request.Builder()
      .url(apiUrl)
      .post(formBody)
      .header("User-Agent", USER_AGENT)
      .header("Accept", "application/json, text/plain, */*")
      .header("Origin", "https://www.tikwm.com")
      .header("Referer", "https://www.tikwm.com/")
      .build()
    return executeJsonRequest(req)
  }

  private suspend fun executeJsonRequest(initialRequest: Request): JSONObject {
    var attempt = 0
    while (true) {
      attempt++
      try {
        apiMutex.withLock {
          val elapsed = System.currentTimeMillis() - lastApiCallAtMs
          if (lastApiCallAtMs > 0L && elapsed < 1150L) {
            delay(1150L - elapsed)
          }
          lastApiCallAtMs = System.currentTimeMillis()
        }
        client.newCall(initialRequest).execute().use { response ->
          val body = response.body?.string().orEmpty()
          val lowerBody = body.lowercase()
          // Never expose tikwm.com in WebView; treat API blocks/Cloudflare as Retryable
          // and mark cooldown so callers immediately switch to direct TikTok/WebView extraction.
          if (response.code == 403 || response.code == 429 || response.code >= 500 ||
            lowerBody.contains("cf-challenge") || lowerBody.contains("just a moment") || lowerBody.contains("cloudflare")
          ) {
            tikwmBlockedUntilMs = System.currentTimeMillis() + 60_000L
            throw ExtractorException.Retryable("API busy or blocked (HTTP ${response.code})")
          }
          if (response.code == 404) {
            throw ExtractorException.Permanent("Resource not found (HTTP 404)")
          }
          if (!response.isSuccessful) {
            throw ExtractorException.Retryable("HTTP ${response.code}")
          }
          val json =
            try {
              JSONObject(body)
            } catch (e: org.json.JSONException) {
              throw ExtractorException.Retryable("Invalid server response (non-JSON)")
            }
          val code = json.optInt("code", 0)
          val msg = json.optString("msg", "")
          if (code != 0) {
            val lowerMsg = msg.lowercase()
            when {
              lowerMsg.contains("limit") || lowerMsg.contains("1 request") || lowerMsg.contains("frequent") -> {
                if (attempt < 2) {
                  delay(1300L)
                  return@use
                }
                throw ExtractorException.Retryable(msg.ifBlank { "Rate limited ($code)" })
              }
              lowerMsg.contains("private") || lowerMsg.contains("not exist") || lowerMsg.contains("not found") ->
                throw ExtractorException.Permanent(msg.ifBlank { "Account private or unavailable" })
              else ->
                throw ExtractorException.Retryable(msg.ifBlank { "API code $code" })
            }
          }
          return json
        }
      } catch (e: ExtractorException) {
        throw e
      } catch (e: UnknownHostException) {
        throw ExtractorException.NoInternet("No internet connection")
      } catch (e: SocketTimeoutException) {
        throw ExtractorException.Retryable("Connection timed out")
      } catch (e: IOException) {
        throw ExtractorException.Retryable("Network I/O error: ${e.message}")
      }
    }
  }

  companion object {
    const val USER_AGENT =
      "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
  }
}
