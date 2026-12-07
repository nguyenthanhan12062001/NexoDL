package com.example.extractor

import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URLDecoder
import java.net.URLEncoder
import java.net.UnknownHostException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
  private val ensureGuestCookies: (suspend (forceRefresh: Boolean) -> String)? = null,
  private val resolveSecUidInBackground: (suspend (queryHandle: String) -> String?)? = null,
) : PlatformExtractor {

  override val platform: PlatformType = PlatformType.DOUYIN

  override val defaultOriginUrl: String
    get() = "https://m.douyin.com/"

  internal data class DouyinApiPage(
    val profile: ProfileSummary?,
    val posts: List<MediaPost>,
    val hasMore: Boolean,
    val nextCursor: String,
  )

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

    val rawHandle = extractHandle(resolvedUrl)
    if (rawHandle.isBlank()) {
      emit(ScanEvent.Failed(ErrorKind.PERMANENT, "Could not parse Douyin user or video from '$trimmed'", startCursor))
      return@flow
    }

    var handle = rawHandle
    val isExplicitUserUrl = resolvedUrl.contains("/user/", ignoreCase = true)
    if (!handle.startsWith("MS4wLjABAAAA") && !isExplicitUserUrl) {
      val cachedSecUid = cookieVault.getCachedDouyinSecUid(handle)
      val autoSecUid =
        if (cachedSecUid != null) {
          emit(ScanEvent.Log(LogLevel.INFO, "Matched cached Douyin sec_uid for '$handle'"))
          cachedSecUid
        } else if (resolveSecUidInBackground != null) {
          emit(ScanEvent.Log(LogLevel.INFO, "Looking up Douyin sec_uid for '$handle'…"))
          val currentCookie = cookieVault.getCookie(PlatformType.DOUYIN)
          val activeCookie =
            if (hasGuestIdentityCookies(currentCookie)) currentCookie
            else runCatching { ensureGuestCookies?.invoke(false) }.getOrNull().orEmpty().ifBlank { currentCookie }

          val apiSecUid = searchSecUidViaApi(handle, activeCookie)
          val webEngineSecUid =
            if (apiSecUid.isNullOrBlank()) searchSecUidViaWebSearchEngine(handle) else null
          val resolved =
            when {
              !apiSecUid.isNullOrBlank() -> apiSecUid
              !webEngineSecUid.isNullOrBlank() -> webEngineSecUid
              else -> runCatching { resolveSecUidInBackground.invoke(handle) }.getOrNull()
            }
          if (!resolved.isNullOrBlank() && resolved.startsWith("MS4wLjABAAAA")) {
            cookieVault.saveDouyinSecUid(handle, resolved)
            resolved
          } else {
            null
          }
        } else {
          null
        }

      if (!autoSecUid.isNullOrBlank()) {
        emit(ScanEvent.Log(LogLevel.SUCCESS, "Resolved Douyin '$handle' → $autoSecUid"))
        handle = autoSecUid
      } else {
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
    }

    val initialCookie = cookieVault.getCookie(PlatformType.DOUYIN)
    val isLoggedIn = hasLoggedInSessionCookie(initialCookie)
    val desktopUserUrl = buildDesktopUserUrl(handle)
    val mobileShareUrl = buildMobileShareUserUrl(handle)
    val iesShareUrl = buildIesShareUserUrl(handle)
    val preferredWebViewUrl = if (isLoggedIn) desktopUserUrl else mobileShareUrl

    val ssrCandidates = buildList {
      if (resolvedUrl.startsWith("http", ignoreCase = true) &&
        (resolvedUrl.contains("m.douyin.com/share/user/", ignoreCase = true) ||
          resolvedUrl.contains("iesdouyin.com/share/user/", ignoreCase = true))
      ) {
        add(resolvedUrl)
      }
      add(mobileShareUrl)
      add(iesShareUrl)
    }.distinct()

    emit(
      ScanEvent.Log(
        LogLevel.INFO,
        if (isLoggedIn) "Scanning Douyin profile $handle (Logged-in Desktop mode)…"
        else "Scanning Douyin profile $handle via Mobile Web & Guest API…",
      )
    )

    var emittedProfile: ProfileSummary? = null
    val collectedIds = linkedSetOf<String>()
    var pageIndex = 0
    var currentCursor = startCursor.ifBlank { "0" }
    var guestWarmupAttempted = false

    suspend fun ensureGuestSessionIfNeeded(forceRefresh: Boolean): String {
      val currentCookie = cookieVault.getCookie(PlatformType.DOUYIN)
      if (!forceRefresh && (hasLoggedInSessionCookie(currentCookie) || hasGuestIdentityCookies(currentCookie))) {
        return currentCookie
      }
      if (ensureGuestCookies == null || (guestWarmupAttempted && !forceRefresh)) {
        return currentCookie
      }
      guestWarmupAttempted = true
      emit(ScanEvent.Log(LogLevel.INFO, "Initializing Douyin guest cookies (ttwid, msToken, odin_tt)…"))
      return runCatching { ensureGuestCookies.invoke(forceRefresh) }.getOrDefault(currentCookie)
    }

    try {
      ensureGuestSessionIfNeeded(forceRefresh = false)

      var hasMore = false
      var firstPageSucceeded = false

      // 1) Initial page (cursor == "0"): try Mobile Share SSR (RENDER_DATA / _ROUTER_DATA) first, then Mobile API, then Signed Guest API.
      if (currentCursor == "0") {
        var ssrPosts: List<MediaPost> = emptyList()
        for (ssrUrl in ssrCandidates) {
          try {
            val (prof, posts) = fetchProfileAndPostsFromMobileSsr(ssrUrl, handle)
            if (prof != null && emittedProfile == null) {
              emittedProfile = prof
              emit(ScanEvent.ProfileLoaded(prof))
              emit(ScanEvent.Log(LogLevel.SUCCESS, "Profile loaded: ${prof.displayName} (@${prof.handle})"))
            }
            if (posts.isNotEmpty()) {
              ssrPosts = posts
              emit(ScanEvent.Log(LogLevel.INFO, "Extracted ${posts.size} videos from Mobile Web SSR ($ssrUrl)"))
              break
            }
          } catch (e: CancellationException) {
            throw e
          } catch (e: ExtractorException.NoInternet) {
            throw e
          } catch (_: ExtractorException) {
            // Fall through to next mobile share host or API endpoint
          }
        }

        // Query Mobile API / Signed Guest API for cursor pagination metadata + full quality streams
        val apiPage =
          if (mode == ScanMode.LATEST_30 && ssrPosts.size >= 30) {
            null
          } else {
            try {
              fetchDouyinPageWithFallback(
                secUid = handle,
                cursor = "0",
                mobileShareReferer = mobileShareUrl,
                allowGuestRefresh = { ensureGuestSessionIfNeeded(forceRefresh = true) },
              )
            } catch (e: CancellationException) {
              throw e
            } catch (e: ExtractorException.NoInternet) {
              if (ssrPosts.isNotEmpty()) null else throw e
            } catch (_: ExtractorException) {
              null
            }
          }

        if (apiPage?.profile != null && emittedProfile == null) {
          emittedProfile = apiPage.profile
          emit(ScanEvent.ProfileLoaded(apiPage.profile))
          emit(ScanEvent.Log(LogLevel.SUCCESS, "Profile loaded: ${apiPage.profile.displayName}"))
        }

        val combinedPage1 =
          mergePostsPreferRich(primary = apiPage?.posts.orEmpty(), secondary = ssrPosts)
            .let { list ->
              if (mode == ScanMode.LATEST_30) list.take(30) else list
            }

        if (combinedPage1.isNotEmpty()) {
          if (emittedProfile == null) {
            val inferred = inferProfileFromPosts(combinedPage1, handle)
            if (inferred != null) {
              emittedProfile = inferred
              emit(ScanEvent.ProfileLoaded(inferred))
            }
          }
          pageIndex = 1
          combinedPage1.forEach { collectedIds.add(it.externalId) }
          hasMore = apiPage?.hasMore == true && apiPage.nextCursor.isNotBlank() && apiPage.nextCursor != "0"
          currentCursor = apiPage?.nextCursor?.takeIf { it.isNotBlank() } ?: "0"
          firstPageSucceeded = true
          emit(
            ScanEvent.PageLoaded(
              pageIndex = pageIndex,
              posts = combinedPage1,
              hasMore = hasMore,
              nextCursor = currentCursor,
            )
          )
        }
      }

      // 2) Subsequent pages (max_cursor > 0) or resumed cursor
      val maxTarget = if (mode == ScanMode.LATEST_30) 30 else Int.MAX_VALUE
      while ((currentCursor != "0" && (hasMore || !firstPageSucceeded)) && collectedIds.size < maxTarget) {
        if (firstPageSucceeded && scanDelayMs > 0L) {
          emit(ScanEvent.CoolingDown(pageIndex, collectedIds.size, scanDelayMs))
          delay(scanDelayMs)
        }

        val nextPage =
          try {
            fetchDouyinPageWithFallback(
              secUid = handle,
              cursor = currentCursor,
              mobileShareReferer = mobileShareUrl,
              allowGuestRefresh = { ensureGuestSessionIfNeeded(forceRefresh = true) },
            )
          } catch (e: CancellationException) {
            throw e
          } catch (e: ExtractorException.NoInternet) {
            throw e
          } catch (e: ExtractorException.VerificationRequired) {
            if (firstPageSucceeded && mode == ScanMode.LATEST_30) {
              emit(
                ScanEvent.Log(
                  LogLevel.WARNING,
                  "Guest session reached cursor limit after ${collectedIds.size} videos; finishing initial batch",
                )
              )
              hasMore = false
              null
            } else {
              throw e
            }
          }

        if (nextPage == null || nextPage.posts.isEmpty()) {
          if (!firstPageSucceeded) {
            break
          }
          if (mode == ScanMode.ALL && hasMore) {
            emit(
              ScanEvent.Log(
                LogLevel.WARNING,
                "Douyin throttled pagination at cursor $currentCursor; opening WebView to load more",
              )
            )
            emit(ScanEvent.VerificationNeeded(preferredWebViewUrl, currentCursor))
            return@flow
          }
          break
        }

        if (nextPage.profile != null && emittedProfile == null) {
          emittedProfile = nextPage.profile
          emit(ScanEvent.ProfileLoaded(nextPage.profile))
        }

        val fresh =
          nextPage.posts
            .filter { collectedIds.add(it.externalId) }
            .let { list ->
              val remaining = maxTarget - (collectedIds.size - list.size)
              if (mode == ScanMode.LATEST_30 && remaining >= 0) list.take(remaining) else list
            }

        if (fresh.isEmpty()) {
          break
        }

        pageIndex++
        firstPageSucceeded = true
        val advanced = nextPage.nextCursor.isNotBlank() && nextPage.nextCursor != currentCursor
        currentCursor = if (nextPage.nextCursor.isNotBlank()) nextPage.nextCursor else "0"
        hasMore = nextPage.hasMore && advanced && currentCursor != "0" && collectedIds.size < maxTarget

        emit(
          ScanEvent.PageLoaded(
            pageIndex = pageIndex,
            posts = fresh,
            hasMore = hasMore,
            nextCursor = currentCursor,
          )
        )
        if (!hasMore) break
      }

      if (collectedIds.isNotEmpty()) {
        emit(ScanEvent.Log(LogLevel.SUCCESS, "Loaded ${collectedIds.size} Douyin post(s) via Mobile/Guest pipeline"))
        emit(ScanEvent.Completed(collectedIds.size))
      } else {
        emit(ScanEvent.Log(LogLevel.WARNING, "Douyin feed requires interactive WebView session; opening browser…"))
        emit(ScanEvent.VerificationNeeded(preferredWebViewUrl, startCursor))
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: ExtractorException.VerificationRequired) {
      emit(ScanEvent.Log(LogLevel.WARNING, "WebView verification required for Douyin $handle"))
      emit(ScanEvent.VerificationNeeded(preferredWebViewUrl, currentCursor))
    } catch (e: ExtractorException) {
      emit(ScanEvent.Log(LogLevel.ERROR, "Douyin scan failed: ${e.message}"))
      emit(ScanEvent.Failed(e.kind, e.message, currentCursor))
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
    val savedCookie = cookieVault.getCookie(PlatformType.DOUYIN)
    val isLoggedIn = hasLoggedInSessionCookie(savedCookie)
    val candidateUrls = buildList {
      if (awemeId.isNotBlank()) {
        add("https://www.iesdouyin.com/share/video/$awemeId/")
        add("https://m.douyin.com/share/video/$awemeId/")
      }
      add(resolvedUrl)
    }.distinct()

    var lastVerifUrl =
      if (!isLoggedIn && awemeId.isNotBlank()) "https://m.douyin.com/share/video/$awemeId/"
      else resolvedUrl
    for (candidate in candidateUrls) {
      try {
        val html =
          fetchDouyinHtml(
            targetUrl = candidate,
            mobileUa = candidate.contains("iesdouyin.com") || candidate.contains("m.douyin.com"),
          )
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
            ?: "https://m.douyin.com/share/${if (isPhoto) "note" else "video"}/$id"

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

  internal fun buildMobileShareUserUrl(secUid: String): String =
    "https://m.douyin.com/share/user/$secUid"

  internal fun buildIesShareUserUrl(secUid: String): String =
    "https://www.iesdouyin.com/share/user/$secUid"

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
    val userMatch = Regex("/(?:share/)?user/([^/?#]+)").find(trimmed)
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
      sourcePageUrl = "https://m.douyin.com/share/$pageKind/$id",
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
        .header("User-Agent", MOBILE_USER_AGENT)
        .header("Referer", "https://m.douyin.com/")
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

  private suspend fun fetchProfileAndPostsFromMobileSsr(
    targetUrl: String,
    fallbackHandle: String,
  ): Pair<ProfileSummary?, List<MediaPost>> {
    val html = fetchDouyinHtml(targetUrl, mobileUa = true)
    return extractProfileAndPostsFromHtml(html, fallbackHandle)
  }

  internal fun extractProfileAndPostsFromHtml(
    html: String,
    fallbackHandle: String,
  ): Pair<ProfileSummary?, List<MediaPost>> {
    val jsonRoots = listOfNotNull(extractRenderDataJson(html), extractRouterDataJson(html))
    if (jsonRoots.isEmpty()) return null to emptyList()
    var foundProfile: ProfileSummary? = null
    val posts = mutableListOf<MediaPost>()

    fun walk(node: Any?, depth: Int) {
      if (node == null || depth > 8) return
      when (node) {
        is JSONObject -> {
          if (foundProfile == null) {
            val userObj =
              when {
                node.optJSONObject("user") != null -> node.optJSONObject("user")
                node.optJSONObject("userInfo")?.optJSONObject("user") != null ->
                  node.optJSONObject("userInfo")?.optJSONObject("user")
                node.optJSONObject("user_info") != null -> node.optJSONObject("user_info")
                (node.has("sec_uid") || node.has("secUid")) &&
                  (node.has("nickname") || node.has("follower_count") || node.has("followerCount")) -> node
                else -> null
              }
            if (userObj != null) {
              parseProfileFromUserJson(userObj, fallbackHandle)?.let { foundProfile = it }
            }
          }
          if (node.has("aweme_id") || node.has("awemeId") ||
            (node.has("id") && (node.has("video") || node.has("images") || node.has("imagePost")))
          ) {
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

    jsonRoots.forEach { walk(it, 0) }
    return foundProfile to posts.distinctBy { it.externalId }
  }

  private fun parseProfileFromUserJson(
    userObj: JSONObject,
    fallbackHandle: String,
  ): ProfileSummary? {
    val uid =
      userObj.optString("sec_uid", "")
        .ifBlank { userObj.optString("secUid", "") }
        .ifBlank { userObj.optString("unique_id", "") }
        .ifBlank { userObj.optString("uniqueId", "") }
        .ifBlank { fallbackHandle }
    val avatar =
      firstUrlFromUrlHolder(userObj.optJSONObject("avatar_larger"))
        .ifBlank { firstUrlFromUrlHolder(userObj.optJSONObject("avatar_medium")) }
        .ifBlank { firstUrlFromUrlHolder(userObj.optJSONObject("avatar_thumb")) }
        .ifBlank { userObj.optString("avatarLarger", "") }
    val nick = userObj.optString("nickname", uid).ifBlank { uid }
    val followers =
      userObj.optLong("follower_count", 0L).takeIf { it > 0L }
        ?: userObj.optLong("followerCount", 0L).takeIf { it > 0L }
        ?: userObj.optLong("mplatform_followers_count", 0L)
    if (nick.isBlank()) return null
    return ProfileSummary(
      platform = PlatformType.DOUYIN,
      handle = uid,
      displayName = nick,
      avatarUrl = avatar,
      followerCount = followers,
      verified = userObj.optString("custom_verify", "").isNotBlank() || userObj.optBoolean("verified", false),
    )
  }

  internal fun buildDesktopUserUrl(secUid: String): String =
    "https://www.douyin.com/user/$secUid"

  internal fun searchSecUidViaApi(
    queryHandle: String,
    cookieHeader: String,
  ): String? {
    val cleanQuery = queryHandle.trim().removePrefix("@")
    if (cleanQuery.isBlank()) return null
    val msToken =
      DouyinABogus.extractCookieValue(cookieHeader, "msToken")
        .ifBlank { DouyinABogus.generateMsToken() }
    val params = linkedMapOf(
      "device_platform" to "webapp",
      "aid" to "6383",
      "channel" to "channel_pc_web",
      "search_channel" to "aweme_user_web",
      "keyword" to cleanQuery,
      "search_source" to "normal_search",
      "query_correct_type" to "1",
      "is_filter_search" to "0",
      "offset" to "0",
      "count" to "10",
      "cookie_enabled" to "true",
      "platform" to "PC",
      "msToken" to msToken,
    )
    val signedUrl =
      DouyinABogus.buildSignedQueryUrl(
        baseUrl = "https://www.douyin.com/aweme/v1/web/discover/search/",
        params = params,
        userAgent = USER_AGENT,
      )
    val encodedKeyword = runCatching { URLEncoder.encode(cleanQuery, "UTF-8") }.getOrDefault(cleanQuery)
    val reqBuilder =
      Request.Builder()
        .url(signedUrl)
        .header("User-Agent", USER_AGENT)
        .header("Accept", "application/json, text/plain, */*")
        .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
        .header("Referer", "https://www.douyin.com/search/$encodedKeyword?source=normal_search&type=user")
        .header("Origin", "https://www.douyin.com")
    if (cookieHeader.isNotBlank()) {
      reqBuilder.header("Cookie", cookieHeader)
    }

    return runCatching {
      client.newCall(reqBuilder.build()).execute().use { response ->
        val body = response.body?.string().orEmpty()
        if (!response.isSuccessful || body.isBlank()) return@use null
        extractMatchingSecUidFromSearchJson(body, cleanQuery)
      }
    }.getOrNull()
  }

  internal suspend fun searchSecUidViaWebSearchEngine(queryHandle: String): String? {
    val cleanQuery = queryHandle.trim().removePrefix("@")
    if (cleanQuery.isBlank()) return null
    val queries =
      listOf(
        "site:douyin.com \"$cleanQuery\"",
        "site:douyin.com $cleanQuery",
      )
    val candidatesToVerify = linkedSetOf<String>()

    for (rawQ in queries) {
      val encodedQuery = runCatching { URLEncoder.encode(rawQ, "UTF-8") }.getOrNull() ?: continue
      val searchUrls =
        listOf(
          "https://lite.duckduckgo.com/lite/?q=$encodedQuery",
          "https://html.duckduckgo.com/html/?q=$encodedQuery",
          "https://www.bing.com/search?q=$encodedQuery",
        )
      for (searchUrl in searchUrls) {
        val html =
          runCatching {
            val req =
              Request.Builder()
                .url(searchUrl)
                .header("User-Agent", USER_AGENT)
                .header("Accept-Language", "en-US,en;q=0.9,zh-CN;q=0.8")
                .build()
            client.newCall(req).execute().use { resp ->
              if (resp.isSuccessful) resp.body?.string().orEmpty() else ""
            }
          }.getOrDefault("")
        if (html.isBlank()) continue
        val directMatch = extractSecUidFromSearchHtml(html, cleanQuery)
        if (!directMatch.isNullOrBlank()) return directMatch
        extractSecUidCandidatesFromSearchHtml(html).forEach { candidatesToVerify.add(it) }
      }
      if (candidatesToVerify.isNotEmpty()) break
    }

    // Verify top search candidates against mobile SSR profile metadata
    val lowerTarget = cleanQuery.lowercase()
    for (candidateSecUid in candidatesToVerify.take(2)) {
      val (prof, _) =
        runCatching { fetchProfileAndPostsFromMobileSsr(buildMobileShareUserUrl(candidateSecUid), candidateSecUid) }
          .getOrDefault(null to emptyList())
      if (prof != null) {
        val nick = prof.displayName.trim().lowercase()
        val handle = prof.handle.trim().lowercase()
        if (handle == lowerTarget || nick == lowerTarget || nick.contains(lowerTarget)) {
          return candidateSecUid
        }
      }
    }
    return null
  }

  internal fun extractSecUidFromSearchHtml(
    html: String,
    queryHandle: String,
  ): String? {
    if (html.isBlank()) return null
    val cleanQuery = queryHandle.trim().removePrefix("@").lowercase()
    if (cleanQuery.isBlank()) return null
    val normalizedHtml = normalizeSearchHtmlForUrlMatch(html)
    val regex = Regex("(?:douyin|iesdouyin)\\.com/(?:share/)?user/(MS4wLjABAAAA[A-Za-z0-9_-]{12,})", RegexOption.IGNORE_CASE)
    val candidates = regex.findAll(normalizedHtml).toList()
    if (candidates.isEmpty()) return null
    for (m in candidates) {
      val start = (m.range.first - 400).coerceAtLeast(0)
      val end = (m.range.last + 400).coerceAtMost(normalizedHtml.length)
      val contextWindow = normalizedHtml.substring(start, end).lowercase()
      if (contextWindow.contains(cleanQuery)) {
        return m.groupValues[1]
      }
    }
    return null
  }

  internal fun extractSecUidCandidatesFromSearchHtml(html: String): List<String> {
    if (html.isBlank()) return emptyList()
    val normalizedHtml = normalizeSearchHtmlForUrlMatch(html)
    val regex = Regex("(?:douyin|iesdouyin)\\.com/(?:share/)?user/(MS4wLjABAAAA[A-Za-z0-9_-]{12,})", RegexOption.IGNORE_CASE)
    return regex.findAll(normalizedHtml).map { it.groupValues[1] }.distinct().toList()
  }

  private fun normalizeSearchHtmlForUrlMatch(html: String): String {
    val unescaped =
      html
        .replace("\\/", "/")
        .replace("%2F", "/", ignoreCase = true)
        .replace("%3A", ":", ignoreCase = true)
        .replace("%3F", "?", ignoreCase = true)
        .replace("%3D", "=", ignoreCase = true)
        .replace("%26", "&", ignoreCase = true)
    // Decode Bing tracking links (&u=a1<base64url>) so actual douyin.com/user/MS4w... URLs become visible
    val bingRegex = Regex("[?&]u=a1([A-Za-z0-9_-]{16,})")
    val decodedBingUrls =
      bingRegex.findAll(unescaped)
        .mapNotNull { decodeBase64UrlToUtf8(it.groupValues[1]) }
        .filter { it.contains("douyin.com", ignoreCase = true) }
        .joinToString("\n")
    return if (decodedBingUrls.isBlank()) unescaped else "$unescaped\n$decodedBingUrls"
  }

  private fun decodeBase64UrlToUtf8(raw: String): String? {
    val clean = raw.trim().replace('-', '+').replace('_', '/')
    val padded =
      when (clean.length % 4) {
        2 -> "$clean=="
        3 -> "$clean="
        else -> clean
      }
    val table = IntArray(256) { -1 }
    "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".forEachIndexed { idx, c ->
      table[c.code] = idx
    }
    val out = java.io.ByteArrayOutputStream()
    var buf = 0
    var bits = 0
    for (ch in padded) {
      if (ch == '=') break
      val code = ch.code
      val v = if (code in 0..255) table[code] else -1
      if (v < 0) return null
      buf = (buf shl 6) or v
      bits += 6
      if (bits >= 8) {
        bits -= 8
        out.write((buf ushr bits) and 0xFF)
      }
    }
    return runCatching { out.toString("UTF-8") }.getOrNull()
  }

  internal fun extractMatchingSecUidFromSearchJson(
    rawJson: String,
    queryHandle: String,
  ): String? {
    val cleanQuery = queryHandle.trim().removePrefix("@").lowercase()
    if (cleanQuery.isBlank()) return null
    val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null

    fun matchList(arr: JSONArray?): String? {
      if (arr == null) return null
      var nicknameFallback: String? = null
      for (i in 0 until arr.length()) {
        val entry = arr.optJSONObject(i) ?: continue
        val u = entry.optJSONObject("user_info") ?: entry.optJSONObject("userInfo") ?: entry
        val secUid = u.optString("sec_uid", "").ifBlank { u.optString("secUid", "") }
        if (!secUid.startsWith("MS4wLjABAAAA")) continue
        val uid = u.optString("unique_id", "").ifBlank { u.optString("uniqueId", "") }.trim().lowercase()
        val sid = u.optString("short_id", "").ifBlank { u.optString("shortId", "") }.trim().lowercase()
        if (uid == cleanQuery || sid == cleanQuery) {
          return secUid
        }
        val nick = u.optString("nickname", "").trim().lowercase()
        if (nicknameFallback == null && nick == cleanQuery) {
          nicknameFallback = secUid
        }
      }
      return nicknameFallback
    }

    matchList(root.optJSONArray("user_list"))?.let { return it }
    val dataArr = root.optJSONArray("data")
    if (dataArr != null) {
      for (i in 0 until dataArr.length()) {
        val block = dataArr.optJSONObject(i) ?: continue
        matchList(block.optJSONArray("user_list"))?.let { return it }
      }
    }
    return null
  }

  private suspend fun fetchDouyinPageWithFallback(
    secUid: String,
    cursor: String,
    mobileShareReferer: String,
    allowGuestRefresh: suspend () -> String,
  ): DouyinApiPage? {
    var cookieHeader = cookieVault.getCookie(PlatformType.DOUYIN)
    val isLoggedIn = hasLoggedInSessionCookie(cookieHeader)

    // Logged-in sessions prefer Desktop Web API first for deep full-channel pagination
    if (isLoggedIn) {
      val loggedInDesktopPage =
        fetchSignedWebPostPage(
          secUid = secUid,
          cursor = cursor,
          cookieHeader = cookieHeader,
        )
      if (loggedInDesktopPage != null && loggedInDesktopPage.posts.isNotEmpty()) {
        return loggedInDesktopPage
      }
    }

    // Mobile Web share endpoint (m.douyin.com & iesdouyin.com)
    val mobileHosts = listOf("https://m.douyin.com", "https://www.iesdouyin.com")
    for (host in mobileHosts) {
      val mobileApiUrl =
        "$host/web/api/v2/aweme/post/?sec_uid=${URLEncoder.encode(secUid, "UTF-8")}" +
          "&count=21&max_cursor=${URLEncoder.encode(cursor, "UTF-8")}&aid=1128&cookie_enabled=true"
      val page =
        runCatching {
          fetchApiPostPage(
            requestUrl = mobileApiUrl,
            userAgent = MOBILE_USER_AGENT,
            referer = mobileShareReferer,
            origin = host,
            fallbackHandle = secUid,
          )
        }.getOrElse { err ->
          if (err is ExtractorException.NoInternet) throw err
          null
        }
      if (page != null && page.posts.isNotEmpty()) {
        return page
      }
    }

    if (!isLoggedIn) {
      // Guest Web API (`www.douyin.com/aweme/v1/web/aweme/post/`) with guest cookies (`ttwid`, `msToken`, `odin_tt`) + `a_bogus`
      if (!hasGuestIdentityCookies(cookieHeader)) {
        cookieHeader = allowGuestRefresh()
      }
      var signedPage =
        fetchSignedWebPostPage(
          secUid = secUid,
          cursor = cursor,
          cookieHeader = cookieHeader,
        )
      if (signedPage == null && cookieHeader.isBlank()) {
        val refreshedCookie = allowGuestRefresh()
        if (refreshedCookie.isNotBlank() && refreshedCookie != cookieHeader) {
          signedPage =
            fetchSignedWebPostPage(
              secUid = secUid,
              cursor = cursor,
              cookieHeader = refreshedCookie,
            )
        }
      }
      return signedPage
    }
    return null
  }

  private suspend fun fetchSignedWebPostPage(
    secUid: String,
    cursor: String,
    cookieHeader: String,
  ): DouyinApiPage? {
    val msToken =
      DouyinABogus.extractCookieValue(cookieHeader, "msToken")
        .ifBlank { DouyinABogus.generateMsToken() }
    val params = linkedMapOf(
      "device_platform" to "webapp",
      "aid" to "6383",
      "channel" to "channel_pc_web",
      "sec_user_id" to secUid,
      "max_cursor" to cursor,
      "locate_query" to "false",
      "show_live_replay_strategy" to "1",
      "need_time_list" to "1",
      "time_list_query" to "0",
      "whale_cut_token" to "",
      "cut_version" to "1",
      "count" to "18",
      "publish_video_strategy_type" to "2",
      "pc_client_type" to "1",
      "version_code" to "170400",
      "version_name" to "17.4.0",
      "cookie_enabled" to "true",
      "platform" to "PC",
      "downlink" to "10",
      "msToken" to msToken,
    )
    val signedUrl =
      DouyinABogus.buildSignedQueryUrl(
        baseUrl = "https://www.douyin.com/aweme/v1/web/aweme/post/",
        params = params,
        userAgent = USER_AGENT,
      )
    return runCatching {
      fetchApiPostPage(
        requestUrl = signedUrl,
        userAgent = USER_AGENT,
        referer = "https://www.douyin.com/user/$secUid",
        origin = "https://www.douyin.com",
        fallbackHandle = secUid,
        overrideCookie = cookieHeader,
      )
    }.getOrElse { err ->
      if (err is ExtractorException.NoInternet) throw err
      null
    }
  }

  private suspend fun fetchApiPostPage(
    requestUrl: String,
    userAgent: String,
    referer: String,
    origin: String,
    fallbackHandle: String,
    overrideCookie: String? = null,
  ): DouyinApiPage? {
    val savedCookie = overrideCookie ?: cookieVault.getCookie(PlatformType.DOUYIN)
    val reqBuilder =
      Request.Builder()
        .url(requestUrl)
        .header("User-Agent", userAgent)
        .header("Accept", "application/json, text/plain, */*")
        .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
        .header("Referer", referer)
        .header("Origin", origin)
    if (savedCookie.isNotBlank()) {
      reqBuilder.header("Cookie", savedCookie)
    }

    return try {
      client.newCall(reqBuilder.build()).execute().use { response ->
        val setCookies = response.headers("Set-Cookie")
        if (setCookies.isNotEmpty()) {
          val merged = DouyinABogus.mergeCookieStrings(savedCookie, setCookies)
          if (merged.isNotBlank()) {
            cookieVault.saveCookie(PlatformType.DOUYIN, merged)
          }
        }
        val body = response.body?.string().orEmpty()
        if (!response.isSuccessful || body.isBlank()) {
          return@use null
        }
        parseAwemePostApiJson(body, fallbackHandle)
      }
    } catch (e: UnknownHostException) {
      throw ExtractorException.NoInternet("No internet connection")
    } catch (_: IOException) {
      null
    }
  }

  internal fun parseAwemePostApiJson(
    rawJson: String,
    fallbackHandle: String,
  ): DouyinApiPage? {
    val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
    val statusCode = root.optInt("status_code", 0)
    if (statusCode != 0 && !root.has("aweme_list")) {
      return null
    }
    val arr = root.optJSONArray("aweme_list") ?: root.optJSONArray("awemeList") ?: JSONArray()
    val posts = mutableListOf<MediaPost>()
    var profile: ProfileSummary? = null

    for (i in 0 until arr.length()) {
      val item = arr.optJSONObject(i) ?: continue
      if (profile == null) {
        val author = item.optJSONObject("author")
        if (author != null) {
          profile = parseProfileFromUserJson(author, fallbackHandle)
        }
      }
      parseAwemeStruct(item, profile?.handle ?: fallbackHandle)?.let { posts.add(it) }
    }

    val hasMoreRaw =
      when {
        root.has("has_more") -> root.opt("has_more")
        root.has("hasMore") -> root.opt("hasMore")
        else -> 0
      }
    val hasMore =
      when (hasMoreRaw) {
        is Boolean -> hasMoreRaw
        is Number -> hasMoreRaw.toInt() == 1
        is String -> hasMoreRaw == "1" || hasMoreRaw.equals("true", ignoreCase = true)
        else -> false
      }
    val nextCursor =
      root.optString("max_cursor", "")
        .ifBlank { root.optString("maxCursor", "") }
        .ifBlank { root.optLong("max_cursor", 0L).takeIf { it > 0L }?.toString().orEmpty() }
        .ifBlank { "0" }

    return DouyinApiPage(
      profile = profile,
      posts = posts.distinctBy { it.externalId },
      hasMore = hasMore,
      nextCursor = nextCursor,
    )
  }

  private fun mergePostsPreferRich(
    primary: List<MediaPost>,
    secondary: List<MediaPost>,
  ): List<MediaPost> {
    if (primary.isEmpty()) return secondary
    if (secondary.isEmpty()) return primary
    val byId = linkedMapOf<String, MediaPost>()
    primary.forEach { byId[it.externalId] = it }
    secondary.forEach { post ->
      val existing = byId[post.externalId]
      if (existing == null) {
        byId[post.externalId] = post
      } else if (existing.downloadUrlHd.isBlank() && post.downloadUrlHd.isNotBlank()) {
        byId[post.externalId] = post
      }
    }
    return byId.values.toList()
  }

  private fun inferProfileFromPosts(
    posts: List<MediaPost>,
    fallbackHandle: String,
  ): ProfileSummary? {
    val first = posts.firstOrNull() ?: return null
    val handle = first.channelHandle.ifBlank { fallbackHandle }
    return ProfileSummary(
      platform = PlatformType.DOUYIN,
      handle = handle,
      displayName = handle,
      avatarUrl = first.thumbnailUrl,
      followerCount = 0L,
    )
  }

  private fun extractSinglePostFromHtml(
    html: String,
    fallbackPageUrl: String,
    targetAwemeId: String,
  ): MediaPost? {
    val jsonRoots = listOfNotNull(extractRenderDataJson(html), extractRouterDataJson(html))
    val candidates = mutableListOf<MediaPost>()

    fun walk(node: Any?, depth: Int) {
      if (node == null || depth > 8) return
      when (node) {
        is JSONObject -> {
          if (node.has("aweme_id") || node.has("awemeId") ||
            (node.has("id") && (node.has("video") || node.has("images") || node.has("imagePost")))
          ) {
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

  internal fun extractRouterDataJson(html: String): JSONObject? {
    val marker = "window._ROUTER_DATA"
    val idx = html.indexOf(marker)
    if (idx < 0) return null
    val eq = html.indexOf('=', idx)
    if (eq < 0) return null
    val startBrace = html.indexOf('{', eq)
    if (startBrace < 0) return null
    val balanced = extractBalancedJsonObject(html, startBrace) ?: return null
    return runCatching { JSONObject(balanced) }.getOrNull()
  }

  private fun extractBalancedJsonObject(text: String, openBraceIdx: Int): String? {
    if (openBraceIdx < 0 || openBraceIdx >= text.length || text[openBraceIdx] != '{') return null
    var depth = 0
    var inString = false
    var escaped = false
    for (i in openBraceIdx until text.length) {
      val c = text[i]
      if (inString) {
        if (escaped) {
          escaped = false
        } else if (c == '\\') {
          escaped = true
        } else if (c == '"') {
          inString = false
        }
      } else {
        when (c) {
          '"' -> inString = true
          '{' -> depth++
          '}' -> {
            depth--
            if (depth == 0) {
              return text.substring(openBraceIdx, i + 1)
            }
          }
        }
      }
    }
    return null
  }

  private suspend fun fetchDouyinHtml(targetUrl: String, mobileUa: Boolean): String {
    val savedCookie = cookieVault.getCookie(PlatformType.DOUYIN)
    val referer = if (mobileUa) "https://m.douyin.com/" else "https://www.douyin.com/"
    val reqBuilder =
      Request.Builder()
        .url(targetUrl)
        .header("User-Agent", if (mobileUa) MOBILE_USER_AGENT else USER_AGENT)
        .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
        .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
        .header("Referer", referer)
    if (savedCookie.isNotBlank()) {
      reqBuilder.header("Cookie", savedCookie)
    }

    return try {
      client.newCall(reqBuilder.build()).execute().use { response ->
        val setCookies = response.headers("Set-Cookie")
        if (setCookies.isNotEmpty()) {
          val merged = DouyinABogus.mergeCookieStrings(savedCookie, setCookies)
          if (merged.isNotBlank()) {
            cookieVault.saveCookie(PlatformType.DOUYIN, merged)
          }
        }
        val body = response.body?.string().orEmpty()
        val lower = body.lowercase()
        val hasEmbeddedData = body.contains("RENDER_DATA") || body.contains("_ROUTER_DATA")
        val needsVerification =
          !hasEmbeddedData && (
            lower.contains("captcha_verify") ||
              lower.contains("verifycenter") ||
              lower.contains("_bytedance_verify") ||
              (lower.contains("ttwid") && body.length < 3000)
          )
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
      "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1"

    fun hasGuestIdentityCookies(cookieHeader: String): Boolean {
      if (cookieHeader.isBlank()) return false
      val hasTtwid = DouyinABogus.extractCookieValue(cookieHeader, "ttwid").isNotBlank()
      val hasMsToken = DouyinABogus.extractCookieValue(cookieHeader, "msToken").isNotBlank()
      val hasOdin = DouyinABogus.extractCookieValue(cookieHeader, "odin_tt").isNotBlank()
      return hasTtwid && (hasMsToken || hasOdin)
    }

    fun hasLoggedInSessionCookie(cookieHeader: String): Boolean {
      if (cookieHeader.isBlank()) return false
      return DouyinABogus.extractCookieValue(cookieHeader, "sessionid").isNotBlank() ||
        DouyinABogus.extractCookieValue(cookieHeader, "sessionid_ss").isNotBlank()
    }

    fun resolveProfileTargetUrl(secUid: String, cookieHeader: String): String =
      if (hasLoggedInSessionCookie(cookieHeader)) {
        "https://www.douyin.com/user/$secUid"
      } else {
        "https://m.douyin.com/share/user/$secUid"
      }
  }
}
