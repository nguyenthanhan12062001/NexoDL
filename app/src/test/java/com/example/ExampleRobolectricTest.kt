package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppLanguage
import com.example.data.local.AppThemeMode
import com.example.data.local.AudioMode
import com.example.data.local.AutoSyncFrequency
import com.example.data.local.DownloadStatus
import com.example.data.local.DownloadedMediaEntity
import com.example.data.local.NexoDatabase
import com.example.data.local.SavedChannelEntity
import com.example.data.local.UserPreferencesRepository
import com.example.data.repository.NexoRepository
import com.example.download.DownloadEngine
import com.example.download.LiveActivityBus
import com.example.download.MediaStorageHelper
import com.example.extractor.CookieVault
import com.example.extractor.DouyinExtractor
import com.example.extractor.ExtractorException
import com.example.extractor.ExtractorRegistry
import com.example.extractor.MediaPost
import com.example.extractor.MediaType
import com.example.extractor.PlatformType
import com.example.extractor.ProfileSummary
import com.example.extractor.TikTokExtractor
import com.example.sync.ChannelRuleFilter
import com.example.ui.LocaleHelper
import com.example.ui.NexoViewModel
import com.example.ui.screens.PlayerEntry
import com.example.ui.screens.buildPlayerEntries
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  private lateinit var context: Context
  private lateinit var db: NexoDatabase
  private lateinit var repository: NexoRepository

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    db = Room.inMemoryDatabaseBuilder(context, NexoDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    repository = NexoRepository(
      channelDao = db.savedChannelDao(),
      taskDao = db.downloadTaskDao(),
      mediaDao = db.downloadedMediaDao(),
    )
  }

  @After
  fun tearDown() {
    db.close()
  }

  @Test
  fun appMetadataAndMultilingualStringsMatchNexoDl() {
    assertEquals("NexoDL", context.getString(R.string.app_name))
    assertEquals("com.an.nexo.download", context.packageName)
    assertEquals("Nguyen Thanh An", context.getString(R.string.about_author_name))

    val viContext = LocaleHelper.wrapContext(context, AppLanguage.VIETNAMESE)
    assertEquals("Quét", viContext.getString(R.string.nav_scan))
    assertEquals("Trung tâm tải xuống", viContext.getString(R.string.dl_title))
    assertEquals("Ẩn thanh điều khiển", viContext.getString(R.string.player_clean_mode))
    assertEquals("Tự kiểm tra kênh nền", viContext.getString(R.string.settings_auto_sync))
    assertEquals("Chọn tất cả", viContext.getString(R.string.lib_select_all))
    assertEquals("Chế độ giao diện", viContext.getString(R.string.settings_theme_mode))
    assertEquals("Tự động bỏ qua video đã tải", viContext.getString(R.string.settings_skip_duplicates))

    val idContext = LocaleHelper.wrapContext(context, AppLanguage.INDONESIAN)
    assertEquals("Pindai", idContext.getString(R.string.nav_scan))
    assertEquals("Pusat Unduhan", idContext.getString(R.string.dl_title))
    assertEquals("Pustaka Media", idContext.getString(R.string.lib_title))
    assertEquals("Saluran & Pengaturan", idContext.getString(R.string.ch_title))
    assertEquals("Pengaturan Lanjutan", idContext.getString(R.string.settings_title))
    assertEquals("Sembunyikan kontrol", idContext.getString(R.string.player_clean_mode))
    assertEquals("Sinkronisasi Saluran Latar", idContext.getString(R.string.settings_auto_sync))
    assertEquals("Pilih Semua", idContext.getString(R.string.lib_select_all))
    assertEquals("Mode Tema", idContext.getString(R.string.settings_theme_mode))
    assertEquals("Lewati unduhan duplikat otomatis", idContext.getString(R.string.settings_skip_duplicates))

    val enContext = LocaleHelper.wrapContext(context, AppLanguage.ENGLISH)
    assertEquals("Scan", enContext.getString(R.string.nav_scan))
    assertEquals("Hide controls", enContext.getString(R.string.player_clean_mode))
    assertEquals("Select All", enContext.getString(R.string.lib_select_all))
    assertEquals("Theme Mode", enContext.getString(R.string.settings_theme_mode))
    assertEquals("Skip duplicate downloads automatically", enContext.getString(R.string.settings_skip_duplicates))
  }

  @Test
  fun tikTokExtractorAndRegistryRouteHandlesAndFuturePlatforms() {
    val tikTok = TikTokExtractor(OkHttpClient(), CookieVault(context))
    val douyin = DouyinExtractor(OkHttpClient(), CookieVault(context))
    assertTrue(tikTok.canHandle("@anime.edits"))
    assertTrue(tikTok.canHandle("https://www.tiktok.com/@anime.edits?lang=en"))
    assertTrue(tikTok.canHandle("https://vt.tiktok.com/ZS123456/"))
    assertFalse(tikTok.canHandle("https://v.douyin.com/iRNBho4p/"))
    assertFalse(tikTok.canHandle(""))
    assertFalse(tikTok.canHandle("https://youtube.com/@mkbhd"))

    assertEquals("anime.edits", tikTok.extractHandle("@anime.edits"))
    assertEquals("anime.edits", tikTok.extractHandle("https://www.tiktok.com/@anime.edits/?is_from_webapp=1"))
    assertEquals("nexo.dl", tikTok.extractHandle("nexo.dl"))

    val registry = ExtractorRegistry(listOf(tikTok, douyin))
    assertEquals(PlatformType.TIKTOK, registry.resolveExtractor("https://www.tiktok.com/@creator/video/739001122")?.platform)
    assertEquals(PlatformType.DOUYIN, registry.resolveExtractor("https://v.douyin.com/iRNBho4p/")?.platform)
    assertNull(registry.resolveExtractor("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
    assertNull(registry.detectUnsupportedPlatform("https://v.douyin.com/xyz"))
    assertEquals(PlatformType.YOUTUBE, registry.detectUnsupportedPlatform("https://www.youtube.com/watch?v=123"))
    assertEquals(PlatformType.INSTAGRAM, registry.detectUnsupportedPlatform("https://instagram.com/reel/abc"))
    assertEquals(PlatformType.FACEBOOK, registry.detectUnsupportedPlatform("https://www.facebook.com/watch/?v=99"))
  }

  @Test
  fun tikTokExtractorNeverOpensTikwmWebAndSupportsDirectFallback() = runTest {
    fun clientReturning(code: Int, body: String): OkHttpClient =
      OkHttpClient.Builder()
        .addInterceptor(
          Interceptor { chain ->
            Response.Builder()
              .request(chain.request())
              .protocol(Protocol.HTTP_1_1)
              .code(code)
              .message("OK")
              .body(body.toResponseBody("text/html".toMediaType()))
              .build()
          }
        )
        .build()

    val htmlExtractor = TikTokExtractor(clientReturning(200, "<html><body>Webpage not available</body></html>"), CookieVault(context))
    val retryableErr = runCatching {
      htmlExtractor.executeJsonGet("https://www.tikwm.com/api/user/posts")
    }.exceptionOrNull()
    assertTrue(retryableErr is ExtractorException.Retryable)

    val cfExtractor = TikTokExtractor(clientReturning(200, "<html>Just a moment... cf-challenge</html>"), CookieVault(context))
    val cfErr = runCatching {
      cfExtractor.executeJsonGet("https://www.tikwm.com/api/user/posts")
    }.exceptionOrNull()
    assertTrue(cfErr is ExtractorException.Retryable)
    assertFalse(cfErr is ExtractorException.VerificationRequired)

    val plain403Extractor = TikTokExtractor(clientReturning(403, "Forbidden"), CookieVault(context))
    val err403 = runCatching {
      plain403Extractor.executeJsonGet("https://www.tikwm.com/api/user/posts")
    }.exceptionOrNull()
    assertTrue(err403 is ExtractorException.Retryable)

    val sampleRehydration =
      org.json.JSONObject(
        """
        {
          "__DEFAULT_SCOPE__": {
            "webapp.video-detail": {
              "itemInfo": {
                "itemStruct": {
                  "id": "7399001122",
                  "desc": "Direct Fallback Video",
                  "createTime": 1730000000,
                  "author": {"uniqueId": "anime.edits"},
                  "video": {
                    "duration": 18,
                    "playAddr": "https://cdn.example.com/play.mp4",
                    "downloadAddr": "https://cdn.example.com/dl.mp4",
                    "cover": "https://cdn.example.com/cover.jpg"
                  },
                  "music": {"playUrl": "https://cdn.example.com/music.mp3"},
                  "stats": {"playCount": 950000}
                }
              }
            }
          }
        }
        """.trimIndent()
      )
    val parsed = cfExtractor.parseUniversalVideoData(sampleRehydration, "https://www.tiktok.com/@anime.edits/video/7399001122")
    assertEquals("7399001122", parsed?.externalId)
    assertEquals("https://cdn.example.com/play.mp4", parsed?.downloadUrlHd)
    assertEquals(950000L, parsed?.viewCount)
  }

  @Test
  fun tikTok403OnTikwmFallsBackToTikTokWebViewAndParsesExtractedVideoList() = runTest {
    val hybridClient =
      OkHttpClient.Builder()
        .addInterceptor(
          Interceptor { chain ->
            val url = chain.request().url.toString()
            if (url.contains("tikwm.com")) {
              Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(403)
                .message("Forbidden")
                .body("Just a moment".toResponseBody("text/html".toMediaType()))
                .build()
            } else {
              val ssrHtml =
                """
                <html><body>
                <script id="__UNIVERSAL_DATA_FOR_REHYDRATION__">{
                  "__DEFAULT_SCOPE__": {
                    "webapp.user-detail": {
                      "userInfo": {
                        "user": {"uniqueId": "anime.edits", "nickname": "Anime Edits", "verified": true},
                        "stats": {"followerCount": 120000}
                      }
                    }
                  }
                }</script>
                </body></html>
                """.trimIndent()
              Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(ssrHtml.toResponseBody("text/html".toMediaType()))
                .build()
            }
          }
        )
        .build()

    val extractor = TikTokExtractor(hybridClient, CookieVault(context))
    val events = mutableListOf<com.example.extractor.ScanEvent>()
    extractor.resolveProfile("@anime.edits", com.example.extractor.ScanMode.LATEST_30, "0", 500L)
      .collect { events.add(it) }

    val verif = events.filterIsInstance<com.example.extractor.ScanEvent.VerificationNeeded>().firstOrNull()
    assertNotNull(verif)
    assertEquals("https://www.tiktok.com/@anime.edits", verif?.challengeUrl)
    assertTrue(events.filterIsInstance<com.example.extractor.ScanEvent.Failed>().isEmpty())

    // Now verify parsing the WebView payload returned by CaptchaVerificationDialog
    val webViewJson =
      """
      {
        "profile": {
          "uniqueId": "anime.edits",
          "nickname": "Anime Edits",
          "avatarUrl": "https://cdn.example.com/avatar.jpg",
          "followerText": "1.2M",
          "verified": true
        },
        "items": [
          {
            "id": "7400000001",
            "desc": "XHR Captured Edit",
            "createTime": 1731000000,
            "author": {"uniqueId": "anime.edits"},
            "video": {
              "duration": 22,
              "cover": "https://cdn.example.com/c1.jpg",
              "bitrateInfo": [
                {"PlayAddr": {"UrlList": ["https://cdn.example.com/hd1.mp4"]}}
              ]
            },
            "music": {"playUrl": "https://cdn.example.com/m1.mp3"},
            "stats": {"playCount": 540000}
          }
        ],
        "domItems": [
          {
            "id": "7400000001",
            "handle": "anime.edits",
            "isPhoto": false,
            "url": "https://www.tiktok.com/@anime.edits/video/7400000001",
            "thumb": "https://cdn.example.com/c1.jpg",
            "title": "Duplicate DOM item",
            "viewsText": "540K"
          },
          {
            "id": "7400000002",
            "handle": "anime.edits",
            "isPhoto": false,
            "url": "https://www.tiktok.com/@anime.edits/video/7400000002",
            "thumb": "https://cdn.example.com/c2.jpg",
            "title": "DOM Scraped Video",
            "viewsText": "12.5K"
          }
        ]
      }
      """.trimIndent()

    val parsed = extractor.parseWebViewPayload(webViewJson, "@anime.edits")
    assertNotNull(parsed)
    assertEquals("anime.edits", parsed?.first?.handle)
    assertEquals(1_200_000L, parsed?.first?.followerCount)
    assertEquals(2, parsed?.second?.size)
    assertEquals("https://cdn.example.com/hd1.mp4", parsed?.second?.get(0)?.downloadUrlHd)
    assertEquals("7400000002", parsed?.second?.get(1)?.externalId)
    assertEquals(12_500L, parsed?.second?.get(1)?.viewCount)
  }

  @Test
  fun channelRulesAndQueuePriorityReorderPersistInRoom() = runTest {
    repository.saveOrUpdateProfile(
      ProfileSummary(
        platform = PlatformType.TIKTOK,
        handle = "anime.edits",
        displayName = "Anime Edits",
        avatarUrl = "",
        followerCount = 3_200_000L,
        verified = true,
      ),
      totalScanned = 42,
    )

    val saved = repository.getChannelById("tiktok:anime.edits")!!
    repository.updateChannelRules(
      saved.copy(
        autoDownloadNew = true,
        minDurationSec = 30,
        minViews = 10_000L,
        preferHd = true,
        audioMode = AudioMode.VIDEO_PLUS_MP3,
      )
    )
    val updated = repository.getChannelById("tiktok:anime.edits")!!
    assertTrue(updated.autoDownloadNew)
    assertEquals(30, updated.minDurationSec)
    assertEquals(10_000L, updated.minViews)
    assertEquals(AudioMode.VIDEO_PLUS_MP3, updated.audioMode)

    repository.enqueuePosts(
      posts = listOf(
        samplePost("vid1", "First"),
        samplePost("vid2", "Second"),
      ),
      preferHd = true,
      audioMode = AudioMode.KEEP_ORIGINAL,
    )
    repository.moveTaskToTop("tiktok:vid2")
    val ordered = repository.downloadTasks.first()
    assertEquals(listOf("tiktok:vid2", "tiktok:vid1"), ordered.map { it.id })
    assertEquals(DownloadStatus.QUEUED, ordered.first().status)
  }

  @Test
  fun movingAlbumPreservesDownloadedExternalIdHistory() = runTest {
    repository.recordDownloadedMedia(
      DownloadedMediaEntity(
        id = "tiktok:vid777:VIDEO",
        platformId = "tiktok",
        externalId = "vid777",
        channelHandle = "anime.edits",
        title = "Sky is beautiful",
        localUri = "content://media/external/video/media/777",
        relativePath = "Movies/NexoDL/anime.edits/",
        albumName = "@anime.edits",
        mediaType = MediaType.VIDEO,
        fileSizeBytes = 12_500_000L,
        durationSec = 20,
        viewCount = 8_700_000L,
        yearMonth = "2026-12",
      )
    )

    repository.updateMediaLocationAndAlbum(
      id = "tiktok:vid777:VIDEO",
      newUri = "content://media/external/video/media/778",
      newRelativePath = "Movies/NexoDL/Favorites/",
      newAlbum = "Favorites",
    )

    val ids = repository.observeDownloadedIds(PlatformType.TIKTOK).first()
    assertEquals(listOf("vid777"), ids)
    val item = repository.downloadedMedia.first().single()
    assertEquals("Favorites", item.albumName)
    assertEquals("Movies/NexoDL/Favorites/", item.relativePath)
  }

  @Test
  fun onboardingAndFeatureDiscoveryRunOnceFlagsPersist() = runTest {
    val prefsRepo = UserPreferencesRepository(context)
    prefsRepo.resetTutorial()
    val initial = prefsRepo.preferences.first()
    assertFalse(initial.hasCompletedOnboarding)
    assertFalse(initial.hasCompletedDiscovery)

    prefsRepo.markOnboardingCompleted(true)
    prefsRepo.markDiscoveryCompleted(true)

    val after = prefsRepo.preferences.first()
    assertTrue(after.hasCompletedOnboarding)
    assertTrue(after.hasCompletedDiscovery)

    prefsRepo.resetTutorial()
    val reset = prefsRepo.preferences.first()
    assertFalse(reset.hasCompletedOnboarding)
    assertFalse(reset.hasCompletedDiscovery)
  }

  @Test
  fun videoThumbnailLoaderHandlesMissingUrisAndAppProvidesImageLoader() {
    assertNull(com.example.ui.components.loadVideoThumbnailBitmap(context, ""))
    assertNull(com.example.ui.components.loadVideoThumbnailBitmap(context, "content://media/external/video/media/99999999"))
    val app = context.applicationContext as NexoDlApp
    assertNotNull(app.newImageLoader())
  }

  @Test
  fun playerEntriesGroupPhotoSlideshowsAndPreserveInitialSlideOffset() {
    val video =
      DownloadedMediaEntity(
        id = "tiktok:v1:VIDEO",
        platformId = "tiktok",
        externalId = "v1",
        channelHandle = "creator",
        title = "Video 1",
        localUri = "content://video/1",
        relativePath = "Movies/NexoDL/creator/",
        albumName = "@creator",
        mediaType = MediaType.VIDEO,
        fileSizeBytes = 1000L,
        durationSec = 15,
        viewCount = 100L,
        yearMonth = "2026-12",
      )
    val slide2 =
      DownloadedMediaEntity(
        id = "tiktok:p99:PHOTO_2",
        platformId = "tiktok",
        externalId = "p99",
        channelHandle = "creator",
        title = "Album (2/2)",
        localUri = "content://image/2",
        relativePath = "Pictures/NexoDL/creator/",
        albumName = "@creator",
        mediaType = MediaType.PHOTO_SLIDE,
        fileSizeBytes = 500L,
        durationSec = 0,
        viewCount = 200L,
        yearMonth = "2026-12",
      )
    val slide1 = slide2.copy(id = "tiktok:p99:PHOTO_1", title = "Album (1/2)", localUri = "content://image/1")

    val (entries, offsets) = buildPlayerEntries(listOf(video, slide2, slide1), initialIndex = 1)
    assertEquals(2, entries.size)
    assertTrue(entries[0] is PlayerEntry.SingleMedia)
    val carousel = entries[1] as PlayerEntry.PhotoCarousel
    assertEquals(listOf("tiktok:p99:PHOTO_1", "tiktok:p99:PHOTO_2"), carousel.slides.map { it.id })
    // initialIndex = 1 pointed at slide2, which is sorted to index 1 inside entry 1
    assertEquals(1 to 1, offsets)
  }

  @Test
  fun autoSyncPreferencesAndChannelRuleFilterWorkEndToEnd() = runTest {
    val prefsRepo = UserPreferencesRepository(context)
    prefsRepo.setAutoSyncFrequency(AutoSyncFrequency.EVERY_6_HOURS)
    prefsRepo.setAutoSyncWifiOnly(false)
    prefsRepo.setLastBackgroundSyncAt(123456789L)
    prefsRepo.setThemeMode(AppThemeMode.LIGHT)
    prefsRepo.setSkipDuplicates(false)

    val prefs = prefsRepo.preferences.first()
    assertEquals(AutoSyncFrequency.EVERY_6_HOURS, prefs.autoSyncFrequency)
    assertFalse(prefs.autoSyncWifiOnly)
    assertEquals(123456789L, prefs.lastBackgroundSyncAt)
    assertEquals(AppThemeMode.LIGHT, prefs.themeMode)
    assertFalse(prefs.skipDuplicates)

    val rules =
      SavedChannelEntity(
        id = "tiktok:anime.edits",
        platformId = "tiktok",
        channelHandle = "anime.edits",
        displayName = "Anime Edits",
        avatarUrl = "",
        followerCount = 1000L,
        totalVideoCount = 10,
        lastScannedAt = 0L,
        autoDownloadNew = true,
        minDurationSec = 20,
        minViews = 5000L,
      )
    val posts =
      listOf(
        samplePost("dup", "Already Downloaded").copy(durationSec = 30, viewCount = 10_000L),
        samplePost("short", "Too Short").copy(durationSec = 10, viewCount = 10_000L),
        samplePost("lowview", "Low Views").copy(durationSec = 30, viewCount = 500L),
        samplePost("valid", "Matching New Post").copy(durationSec = 35, viewCount = 25_000L),
      )
    val filtered = ChannelRuleFilter.filterNewPosts(posts, rules, downloadedIds = setOf("dup"))
    assertEquals(listOf("valid"), filtered.map { it.externalId })
  }

  @Test
  fun clipboardDetectionAndDismissWorkForSupportedTikTokLinks() {
    val app = context.applicationContext as NexoDlApp
    val vm =
      NexoViewModel(
        appContext = context,
        repository = repository,
        prefsRepo = UserPreferencesRepository(context),
        extractorRegistry = app.extractorRegistry,
        downloadEngine =
          DownloadEngine(
            context = context,
            client = OkHttpClient(),
            taskDao = db.downloadTaskDao(),
            mediaDao = db.downloadedMediaDao(),
            prefsRepo = UserPreferencesRepository(context),
            storageHelper = MediaStorageHelper(context),
            extractorRegistry = app.extractorRegistry,
            cookieVault = CookieVault(context),
            liveBus = LiveActivityBus(),
          ),
        storageHelper = MediaStorageHelper(context),
        liveBus = LiveActivityBus(),
      )

    // Non-supported URL is ignored
    vm.onClipboardTextObserved("https://example.com/random")
    assertNull(vm.clipboardSuggestion.value)

    // Share text containing a TikTok link is extracted cleanly
    vm.onClipboardTextObserved("Check this out! https://vt.tiktok.com/ZS123456/ via TikTok")
    assertEquals("https://vt.tiktok.com/ZS123456/", vm.clipboardSuggestion.value)

    // Dismiss hides banner and avoids re-showing the same dismissed link
    vm.dismissClipboardSuggestion()
    assertNull(vm.clipboardSuggestion.value)
    vm.onClipboardTextObserved("https://vt.tiktok.com/ZS123456/")
    assertNull(vm.clipboardSuggestion.value)

    // A different TikTok URL triggers a new suggestion and accepts into inputText without crashing
    vm.onClipboardTextObserved("https://www.tiktok.com/@anime.edits")
    assertEquals("https://www.tiktok.com/@anime.edits", vm.clipboardSuggestion.value)
    vm.acceptClipboardSuggestion(autoScan = false)
    assertNull(vm.clipboardSuggestion.value)
    assertEquals("https://www.tiktok.com/@anime.edits", vm.scannerState.value.inputText)
  }

  @Test
  fun githubUpdateCheckerDetectsNewReleaseParsesApkAndComparesSemver() = runTest {
    assertTrue(com.example.update.GitHubUpdateChecker.isNewerVersion("v1.0.3", "1.0.2"))
    assertTrue(com.example.update.GitHubUpdateChecker.isNewerVersion("v1.1.0", "1.1.0-beta.1"))
    assertTrue(com.example.update.GitHubUpdateChecker.isNewerVersion("1.1.0-beta.2", "1.1.0-beta.1"))
    assertFalse(com.example.update.GitHubUpdateChecker.isNewerVersion("v1.0.2", "1.0.2"))
    assertFalse(com.example.update.GitHubUpdateChecker.isNewerVersion("1.0.1", "1.0.2"))

    val mockClient =
      OkHttpClient.Builder()
        .addInterceptor(
          Interceptor { chain ->
            val payload =
              """
              {
                "tag_name": "v1.0.5",
                "name": "NexoDL v1.0.5",
                "body": "- Added GitHub auto-update notifications",
                "html_url": "https://github.com/nguyenthanhan12062001/NexoDL/releases/tag/v1.0.5",
                "published_at": "2026-12-06T08:00:00Z",
                "prerelease": false,
                "assets": [
                  {
                    "name": "NexoDL-v1.0.5-stable.apk",
                    "browser_download_url": "https://github.com/nguyenthanhan12062001/NexoDL/releases/download/v1.0.5/NexoDL-v1.0.5-stable.apk",
                    "size": 15728640,
                    "content_type": "application/vnd.android.package-archive"
                  }
                ]
              }
              """.trimIndent()
            Response.Builder()
              .request(chain.request())
              .protocol(Protocol.HTTP_1_1)
              .code(200)
              .message("OK")
              .body(payload.toResponseBody("application/json".toMediaType()))
              .build()
          }
        )
        .build()

    val checker = com.example.update.GitHubUpdateChecker(client = mockClient)
    val result = checker.checkForUpdate(currentVersion = "1.0.2", channel = "stable")
    assertTrue(result.isSuccess)
    val info = result.getOrThrow()
    assertTrue(info.hasUpdate)
    assertEquals("1.0.5", info.latestVersion)
    assertEquals("NexoDL-v1.0.5-stable.apk", info.apkFileName)
    assertEquals(15728640L, info.apkSize)
    assertEquals("https://github.com/nguyenthanhan12062001/NexoDL/releases/tag/v1.0.5", info.releasePageUrl)

    // Verify 404 (no published releases yet) gracefully returns hasUpdate = false
    val emptyClient =
      OkHttpClient.Builder()
        .addInterceptor(
          Interceptor { chain ->
            val url = chain.request().url.toString()
            if (url.endsWith("/releases/latest")) {
              Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(404)
                .message("Not Found")
                .body("""{"message":"Not Found"}""".toResponseBody("application/json".toMediaType()))
                .build()
            } else {
              Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body("[]".toResponseBody("application/json".toMediaType()))
                .build()
            }
          }
        )
        .build()

    val emptyChecker = com.example.update.GitHubUpdateChecker(client = emptyClient)
    val emptyResult = emptyChecker.checkForUpdate(currentVersion = "1.0.2", channel = "stable")
    assertTrue(emptyResult.isSuccess)
    assertFalse(emptyResult.getOrThrow().hasUpdate)
  }

  @Test
  fun updatePreferencesAndNotificationChannelPersistCleanly() = runTest {
    val prefsRepo = UserPreferencesRepository(context)
    prefsRepo.setAutoCheckUpdates(false)
    prefsRepo.setSkippedUpdateVersion("1.0.3")
    prefsRepo.setLastNotifiedUpdateVersion("1.0.3")
    prefsRepo.setLastUpdateCheckAt(987654321L)

    val prefs = prefsRepo.preferences.first()
    assertFalse(prefs.autoCheckUpdates)
    assertEquals("1.0.3", prefs.skippedUpdateVersion)
    assertEquals("1.0.3", prefs.lastNotifiedUpdateVersion)
    assertEquals(987654321L, prefs.lastUpdateCheckAt)

    com.example.update.UpdateNotificationHelper.ensureChannel(context)
    val nm = context.getSystemService(android.app.NotificationManager::class.java)
    assertNotNull(nm?.getNotificationChannel(com.example.update.UpdateNotificationHelper.CHANNEL_ID))
  }

  @Test
  fun clearFailedAndRepeatedRetriesRemainStable() = runTest {
    repository.enqueuePosts(
      posts = listOf(
        samplePost("f1", "Failed Video 1"),
        samplePost("f2", "Failed Video 2"),
        samplePost("c1", "Completed Video"),
      ),
      preferHd = true,
      audioMode = AudioMode.KEEP_ORIGINAL,
    )
    val f1 = db.downloadTaskDao().getById("tiktok:f1")!!
    val f2 = db.downloadTaskDao().getById("tiktok:f2")!!
    val c1 = db.downloadTaskDao().getById("tiktok:c1")!!
    db.downloadTaskDao().upsertAll(
      listOf(
        f1.copy(status = DownloadStatus.FAILED, errorMessage = "Expired URL", retryCount = 3),
        f2.copy(status = DownloadStatus.FAILED, errorMessage = "HTTP 403", retryCount = 3),
        c1.copy(status = DownloadStatus.COMPLETED),
      )
    )

    // Repeated retries clear URLs & reset retryCount cleanly
    repeat(5) {
      val current = db.downloadTaskDao().getById("tiktok:f1")!!
      db.downloadTaskDao().upsert(current.copy(status = DownloadStatus.FAILED))
      repository.resumeOrRetryTask("tiktok:f1")
      val retried = db.downloadTaskDao().getById("tiktok:f1")!!
      assertEquals(DownloadStatus.QUEUED, retried.status)
      assertEquals(0, retried.retryCount)
      assertEquals("", retried.downloadUrlHd)
    }

    // Clear only FAILED tasks, keeping QUEUED and COMPLETED
    val beforeClear = db.downloadTaskDao().getById("tiktok:f1")!!
    db.downloadTaskDao().upsert(beforeClear.copy(status = DownloadStatus.FAILED))
    repository.clearFailed()
    val remainingIds = repository.downloadTasks.first().map { it.id }.toSet()
    assertEquals(setOf("tiktok:c1"), remainingIds)

    // LiveActivityBus produces strictly unique IDs under rapid logging
    val bus = LiveActivityBus()
    repeat(50) { idx ->
      bus.log(com.example.extractor.LogLevel.INFO, "Retry attempt $idx")
    }
    val logIds = bus.logs.value.map { it.id }
    assertEquals(logIds.size, logIds.toSet().size)
  }

  @Test
  fun douyinExtractorParsesShareLinksRenderDataAndWebViewPayloads() {
    val douyin = DouyinExtractor(OkHttpClient(), CookieVault(context))
    assertTrue(douyin.canHandle("https://www.douyin.com/user/MS4wLjABAAAA1234567890"))
    assertTrue(douyin.canHandle("4.89 复制此链接，打开Douyin https://v.douyin.com/iRNBho4p/ 直接观看"))
    assertTrue(douyin.canHandle("https://www.iesdouyin.com/share/video/739111222333/"))
    assertTrue(douyin.canHandle("douyin:MS4wLjABAAAAxyz"))

    assertEquals(
      "https://v.douyin.com/iRNBho4p/",
      douyin.extractDouyinUrlFromText("4.89 复制此链接 https://v.douyin.com/iRNBho4p/ 看看"),
    )
    assertEquals("739111222333", douyin.extractAwemeId("https://www.douyin.com/video/739111222333"))
    assertEquals("739111222999", douyin.extractAwemeId("https://www.douyin.com/note/739111222999?modal_id=739111222999"))
    assertEquals("MS4wLjABAAAA123", douyin.extractHandle("https://www.douyin.com/user/MS4wLjABAAAA123?from_tab_name=main"))
    assertEquals(125_000L, douyin.parseCompactCount("12.5万"))
    assertEquals("https://cdn.example.com/play/v.mp4", douyin.normalizeWatermarkFreeUrl("https://cdn.example.com/playwm/v.mp4"))

    val webViewJson =
      """
      {
        "profile": {
          "secUid": "MS4wLjABAAAA_creator",
          "nickname": "Douyin Creator",
          "avatarUrl": "https://p3.douyinpic.com/avatar.jpg",
          "followerText": "2.5W",
          "verified": true
        },
        "items": [
          {
            "aweme_id": "74111122223333",
            "desc": "Douyin HD Video",
            "create_time": 1732000000,
            "author": {"sec_uid": "MS4wLjABAAAA_creator"},
            "video": {
              "duration": 18500,
              "cover": {"url_list": ["https://p3.douyinpic.com/cover.jpg"]},
              "bit_rate": [
                {"bit_rate": 2500000, "play_addr": {"url_list": ["https://v26.douyinvod.com/playwm/hd.mp4"]}},
                {"bit_rate": 1000000, "play_addr": {"url_list": ["https://v26.douyinvod.com/play/sd.mp4"]}}
              ]
            },
            "music": {"play_url": {"url_list": ["https://sf3.douyinstatic.com/audio.mp3"]}},
            "statistics": {"play_count": 88000}
          },
          {
            "aweme_id": "74111122224444",
            "desc": "Douyin Photo Note",
            "author": {"sec_uid": "MS4wLjABAAAA_creator"},
            "images": [
              {"url_list": ["https://p3.douyinpic.com/slide1.jpg"]},
              {"url_list": ["https://p3.douyinpic.com/slide2.jpg"]}
            ],
            "statistics": {"digg_count": 1200}
          }
        ],
        "domItems": [
          {
            "id": "74111122225555",
            "isPhoto": false,
            "url": "https://www.douyin.com/video/74111122225555",
            "thumb": "https://p3.douyinpic.com/dom.jpg",
            "title": "DOM Douyin Item",
            "viewsText": "1.2W"
          }
        ]
      }
      """.trimIndent()

    val parsed = douyin.parseWebViewPayload(webViewJson, "https://www.douyin.com/user/MS4wLjABAAAA_creator")
    assertNotNull(parsed)
    val profile = parsed!!.first!!
    val posts = parsed.second
    assertEquals(PlatformType.DOUYIN, profile.platform)
    assertEquals(25_000L, profile.followerCount)
    assertEquals(3, posts.size)
    assertEquals("https://v26.douyinvod.com/play/hd.mp4", posts[0].downloadUrlHd)
    assertEquals(18, posts[0].durationSec)
    assertEquals(MediaType.PHOTO_SLIDE, posts[1].mediaType)
    assertEquals(2, posts[1].slideImageUrls.size)
    assertEquals(12_000L, posts[2].viewCount)
  }

  @Test
  fun partialCacheSupportsRangeAppendAndAutomaticGarbageCleanup() = runTest {
    val storage = MediaStorageHelper(context)
    val repoWithCleanup = NexoRepository(db.savedChannelDao(), db.downloadTaskDao(), db.downloadedMediaDao(), storage)

    // Write initial 5 bytes into partial cache, then append 6 more bytes (simulating HTTP 206 Range resume)
    val partFile = storage.getPartialFile("douyin:vid100", "main")
    storage.deletePartialFilesForTask("douyin:vid100")
    assertFalse(partFile.exists())

    val firstChunk = "HELLO".toByteArray().inputStream()
    val offsetAfterFirst =
      storage.writeStreamToPartialFile(firstChunk, partFile, append = false, existingOffset = 0L) {}
    assertEquals(5L, offsetAfterFirst)

    val secondChunk = "_WORLD".toByteArray().inputStream()
    val totalAfterResume =
      storage.writeStreamToPartialFile(secondChunk, partFile, append = true, existingOffset = offsetAfterFirst) {}
    assertEquals(11L, totalAfterResume)
    assertEquals("HELLO_WORLD", partFile.readText())

    // Orphan cleanup keeps resumable task's .part file and removes unreferenced orphan .part files
    val orphanPart = storage.getPartialFile("tiktok:orphan_gone", "main")
    storage.writeStreamToPartialFile("TEMP".toByteArray().inputStream(), orphanPart, append = false, existingOffset = 0L) {}
    assertTrue(orphanPart.exists())

    storage.cleanupStaleOrOrphanedPartialFiles(resumableTaskIds = setOf("douyin:vid100"))
    assertTrue(partFile.exists())
    assertFalse(orphanPart.exists())

    // Deleting or clearing failed task removes its temporary .part files automatically
    repoWithCleanup.enqueuePosts(
      posts = listOf(samplePost("vid100", "Range Test").copy(platform = PlatformType.DOUYIN)),
      preferHd = true,
      audioMode = AudioMode.KEEP_ORIGINAL,
    )
    val inserted = db.downloadTaskDao().getById("douyin:vid100")!!
    db.downloadTaskDao().upsert(inserted.copy(status = DownloadStatus.FAILED))
    repoWithCleanup.clearFailed()
    assertFalse(partFile.exists())
    assertNull(db.downloadTaskDao().getById("douyin:vid100"))
  }

  @Test
  fun platformSeparationRoutesBareIdsAndAutoSwitchesOnUrls() = runTest {
    val tikTok = TikTokExtractor(OkHttpClient(), CookieVault(context))
    val douyin = DouyinExtractor(OkHttpClient(), CookieVault(context))
    val registry = ExtractorRegistry(listOf(tikTok, douyin))

    // Bare ID routes according to selected/preferred platform
    assertEquals(
      PlatformType.TIKTOK,
      registry.resolveExtractor("@creator_123", preferredPlatform = PlatformType.TIKTOK)?.platform,
    )
    assertEquals(
      PlatformType.DOUYIN,
      registry.resolveExtractor("@creator_123", preferredPlatform = PlatformType.DOUYIN)?.platform,
    )
    assertEquals(
      PlatformType.DOUYIN,
      registry.resolveExtractor("987654321", preferredPlatform = PlatformType.DOUYIN)?.platform,
    )

    // Explicit URLs & Douyin sec_uid always override preferredPlatform
    assertEquals(
      PlatformType.TIKTOK,
      registry.resolveExtractor("https://www.tiktok.com/@creator_123", preferredPlatform = PlatformType.DOUYIN)?.platform,
    )
    assertEquals(
      PlatformType.DOUYIN,
      registry.resolveExtractor("https://v.douyin.com/iRNBho4p/", preferredPlatform = PlatformType.TIKTOK)?.platform,
    )
    assertEquals(
      PlatformType.DOUYIN,
      registry.resolveExtractor("MS4wLjABAAAA998877", preferredPlatform = PlatformType.TIKTOK)?.platform,
    )

    // Bare Douyin ID routes to Douyin WebView user search instead of failing on /user/<short_id>
    val events = mutableListOf<com.example.extractor.ScanEvent>()
    douyin.resolveProfile("987654321", com.example.extractor.ScanMode.LATEST_30, "0", 500L)
      .collect { events.add(it) }
    val verif = events.filterIsInstance<com.example.extractor.ScanEvent.VerificationNeeded>().firstOrNull()
    assertNotNull(verif)
    assertEquals("https://www.douyin.com/search/987654321?source=normal_search&type=user", verif?.challengeUrl)

    // ViewModel keeps user-selected platform for bare IDs and auto-switches when explicit URLs are pasted
    val vm =
      NexoViewModel(
        appContext = context,
        repository = repository,
        prefsRepo = UserPreferencesRepository(context),
        extractorRegistry = registry,
        downloadEngine =
          DownloadEngine(
            context = context,
            client = OkHttpClient(),
            taskDao = db.downloadTaskDao(),
            mediaDao = db.downloadedMediaDao(),
            prefsRepo = UserPreferencesRepository(context),
            storageHelper = MediaStorageHelper(context),
            extractorRegistry = registry,
            cookieVault = CookieVault(context),
            liveBus = LiveActivityBus(),
          ),
        storageHelper = MediaStorageHelper(context),
        liveBus = LiveActivityBus(),
      )

    assertEquals(PlatformType.TIKTOK, vm.scannerState.value.selectedPlatform)
    vm.selectPlatform(PlatformType.DOUYIN)
    assertEquals(PlatformType.DOUYIN, vm.scannerState.value.selectedPlatform)

    // Typing a bare ID preserves selected DOUYIN platform
    vm.updateInputText("douyin_user_88")
    assertEquals(PlatformType.DOUYIN, vm.scannerState.value.selectedPlatform)

    // Pasting a TikTok URL auto-switches to TIKTOK
    vm.updateInputText("https://www.tiktok.com/@anime.edits")
    assertEquals(PlatformType.TIKTOK, vm.scannerState.value.selectedPlatform)

    // Pasting a Douyin URL or sec_uid auto-switches to DOUYIN
    vm.updateInputText("https://v.douyin.com/iRNBho4p/")
    assertEquals(PlatformType.DOUYIN, vm.scannerState.value.selectedPlatform)
  }

  @Test
  fun douyinMobileShareAndGuestCookiePipelineExtractsVideosAndFallsBackToMobileWebView() = runTest {
    val testSecUid = "MS4wLjABAAAAfSxBYimoCmZ8PjEV0yd0ETo9gZHW9DJCHO0arjojTuQ"
    val requestedUrls = mutableListOf<String>()
    var sawMobileUa = false
    var sawGuestCookie = false
    var sawABogus = false

    val ssrClient =
      OkHttpClient.Builder()
        .addInterceptor(
          Interceptor { chain ->
            val req = chain.request()
            val url = req.url.toString()
            requestedUrls.add(url)
            when {
              url.startsWith("https://m.douyin.com/share/user/") -> {
                if (req.header("User-Agent") == DouyinExtractor.MOBILE_USER_AGENT) {
                  sawMobileUa = true
                }
                val html =
                  """
                  <html><head><script>
                  window._ROUTER_DATA = {
                    "loaderData": {
                      "user_page": {
                        "userInfo": {
                          "user": {
                            "sec_uid": "$testSecUid",
                            "nickname": "Mobile Creator",
                            "follower_count": 42000
                          }
                        },
                        "aweme_list": [
                          {
                            "aweme_id": "745000111222333",
                            "desc": "Mobile Router Video",
                            "author": {"sec_uid": "$testSecUid"},
                            "video": {
                              "duration": 15000,
                              "play_addr": {"url_list": ["https://v26.douyinvod.com/play/mobile_ssr.mp4"]}
                            },
                            "statistics": {"play_count": 9900}
                          }
                        ]
                      }
                    }
                  };
                  </script></head><body></body></html>
                  """.trimIndent()
                Response.Builder()
                  .request(req)
                  .protocol(Protocol.HTTP_1_1)
                  .code(200)
                  .message("OK")
                  .body(html.toResponseBody("text/html".toMediaType()))
                  .build()
              }
              url.startsWith("https://www.douyin.com/aweme/v1/web/aweme/post/") -> {
                val cookie = req.header("Cookie").orEmpty()
                if (cookie.contains("ttwid=guest_ttwid") && cookie.contains("msToken=guest_ms") && cookie.contains("odin_tt=guest_odin")) {
                  sawGuestCookie = true
                }
                if (url.contains("a_bogus=")) {
                  sawABogus = true
                }
                val json =
                  """
                  {
                    "status_code": 0,
                    "has_more": 0,
                    "max_cursor": 0,
                    "aweme_list": [
                      {
                        "aweme_id": "745000999888777",
                        "desc": "Signed Guest API Video",
                        "author": {"sec_uid": "$testSecUid"},
                        "video": {
                          "duration": 22000,
                          "play_addr": {"url_list": ["https://v26.douyinvod.com/play/guest_api.mp4"]}
                        }
                      }
                    ]
                  }
                  """.trimIndent()
                Response.Builder()
                  .request(req)
                  .protocol(Protocol.HTTP_1_1)
                  .code(200)
                  .message("OK")
                  .body(json.toResponseBody("application/json".toMediaType()))
                  .build()
              }
              else ->
                Response.Builder()
                  .request(req)
                  .protocol(Protocol.HTTP_1_1)
                  .code(403)
                  .message("Blocked")
                  .body("{}".toResponseBody("application/json".toMediaType()))
                  .build()
            }
          }
        )
        .build()

    val vault = CookieVault(context)
    val douyinWithGuestWarmer =
      DouyinExtractor(
        client = ssrClient,
        cookieVault = vault,
        ensureGuestCookies = { _ ->
          val guest = "ttwid=guest_ttwid; msToken=guest_ms; odin_tt=guest_odin"
          vault.saveCookie(PlatformType.DOUYIN, guest)
          guest
        },
      )

    val events = mutableListOf<com.example.extractor.ScanEvent>()
    douyinWithGuestWarmer
      .resolveProfile("https://www.douyin.com/user/$testSecUid", com.example.extractor.ScanMode.LATEST_30, "0", 0L)
      .collect { events.add(it) }

    assertTrue(requestedUrls.any { it == "https://m.douyin.com/share/user/$testSecUid" })
    assertTrue(sawMobileUa)
    assertTrue(sawGuestCookie)
    assertTrue(sawABogus)
    val loadedPosts = events.filterIsInstance<com.example.extractor.ScanEvent.PageLoaded>().flatMap { it.posts }
    assertTrue(loadedPosts.any { it.externalId == "745000111222333" })
    assertTrue(loadedPosts.any { it.externalId == "745000999888777" })

    // When all direct endpoints fail/block, VerificationNeeded must point to m.douyin.com/share/user/<sec_uid>
    val blockedClient =
      OkHttpClient.Builder()
        .addInterceptor(
          Interceptor { chain ->
            Response.Builder()
              .request(chain.request())
              .protocol(Protocol.HTTP_1_1)
              .code(403)
              .message("Blocked")
              .body("captcha_verify".toResponseBody("text/html".toMediaType()))
              .build()
          }
        )
        .build()
    val blockedDouyin = DouyinExtractor(blockedClient, vault)
    val blockedEvents = mutableListOf<com.example.extractor.ScanEvent>()
    blockedDouyin
      .resolveProfile(testSecUid, com.example.extractor.ScanMode.LATEST_30, "0", 0L)
      .collect { blockedEvents.add(it) }
    val verif = blockedEvents.filterIsInstance<com.example.extractor.ScanEvent.VerificationNeeded>().firstOrNull()
    assertNotNull(verif)
    assertEquals("https://m.douyin.com/share/user/$testSecUid", verif?.challengeUrl)

    // Bare Douyin username (e.g. CLo111o3) auto-resolves to sec_uid and loads mobile profile videos directly
    val searchAndProfileClient =
      OkHttpClient.Builder()
        .addInterceptor(
          Interceptor { chain ->
            val url = chain.request().url.toString()
            when {
              url.startsWith("https://www.douyin.com/aweme/v1/web/discover/search/") -> {
                val searchJson =
                  """
                  {
                    "status_code": 0,
                    "user_list": [
                      {
                        "user_info": {
                          "sec_uid": "$testSecUid",
                          "unique_id": "CLo111o3",
                          "nickname": "CLo Creator"
                        }
                      }
                    ]
                  }
                  """.trimIndent()
                Response.Builder()
                  .request(chain.request())
                  .protocol(Protocol.HTTP_1_1)
                  .code(200)
                  .message("OK")
                  .body(searchJson.toResponseBody("application/json".toMediaType()))
                  .build()
              }
              url == "https://m.douyin.com/share/user/$testSecUid" -> {
                val html =
                  """
                  <html><head><script>
                  window._ROUTER_DATA = {
                    "loaderData": {
                      "user_page": {
                        "aweme_list": [
                          {
                            "aweme_id": "7451234567890",
                            "desc": "Auto Resolved ID Video",
                            "author": {"sec_uid": "$testSecUid"},
                            "video": {"play_addr": {"url_list": ["https://v26.douyinvod.com/play/auto_id.mp4"]}}
                          }
                        ]
                      }
                    }
                  };
                  </script></head><body></body></html>
                  """.trimIndent()
                Response.Builder()
                  .request(chain.request())
                  .protocol(Protocol.HTTP_1_1)
                  .code(200)
                  .message("OK")
                  .body(html.toResponseBody("text/html".toMediaType()))
                  .build()
              }
              else ->
                Response.Builder()
                  .request(chain.request())
                  .protocol(Protocol.HTTP_1_1)
                  .code(403)
                  .message("Blocked")
                  .body("{}".toResponseBody("application/json".toMediaType()))
                  .build()
            }
          }
        )
        .build()

    val bareIdDouyin =
      DouyinExtractor(
        client = searchAndProfileClient,
        cookieVault = vault,
        ensureGuestCookies = { "ttwid=guest_ttwid; msToken=guest_ms; odin_tt=guest_odin" },
        resolveSecUidInBackground = { null },
      )
    val bareEvents = mutableListOf<com.example.extractor.ScanEvent>()
    bareIdDouyin
      .resolveProfile("@CLo111o3", com.example.extractor.ScanMode.LATEST_30, "0", 0L)
      .collect { bareEvents.add(it) }
    val barePosts = bareEvents.filterIsInstance<com.example.extractor.ScanEvent.PageLoaded>().flatMap { it.posts }
    assertTrue(barePosts.any { it.externalId == "7451234567890" })
    assertEquals(testSecUid, vault.getCachedDouyinSecUid("CLo111o3"))

    val mockSearchHtml =
      """
      <style>body{width:100%;}</style>
      <a href="//duckduckgo.com/l/?uddg=https%3A%2F%2Fwww.douyin.com%2Fuser%2F$testSecUid">CLo111o3 - Douyin</a>
      """.trimIndent()
    assertEquals(testSecUid, bareIdDouyin.extractSecUidFromSearchHtml(mockSearchHtml, "CLo111o3"))

    val bingUrlRaw = "https://www.douyin.com/user/$testSecUid"
    val bingEncoded = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bingUrlRaw.toByteArray())
    val mockBingHtml =
      """
      <div class="b_algo"><a href="https://www.bing.com/ck/a?!&&p=123&u=a1$bingEncoded">CLo111o3</a></div>
      """.trimIndent()
    assertTrue(bareIdDouyin.extractSecUidCandidatesFromSearchHtml(mockBingHtml).contains(testSecUid))

    val trickyRouterHtml =
      """
      <script>window._ROUTER_DATA = {"loaderData":{"user":{"sec_uid":"$testSecUid"}}};window.__extra = {a: 1};</script>
      """.trimIndent()
    assertNotNull(bareIdDouyin.extractRouterDataJson(trickyRouterHtml))
  }

  @Test
  fun githubUpdateCheckerFallsBackToWebAtomAndExpandedAssetsOnApi403() = runTest {
    val rateLimitedClient =
      OkHttpClient.Builder()
        .addInterceptor(
          Interceptor { chain ->
            val url = chain.request().url.toString()
            when {
              url.startsWith("https://api.github.com/") -> {
                Response.Builder()
                  .request(chain.request())
                  .protocol(Protocol.HTTP_1_1)
                  .code(403)
                  .message("API rate limit exceeded")
                  .body("""{"message":"API rate limit exceeded"}""".toResponseBody("application/json".toMediaType()))
                  .build()
              }
              url.endsWith("/releases.atom") -> {
                val atomXml =
                  """
                  <?xml version="1.0" encoding="UTF-8"?>
                  <feed xmlns="http://www.w3.org/2005/Atom">
                    <entry>
                      <id>tag:github.com,2008:Repository/1/v1.0.5</id>
                      <updated>2026-12-06T09:00:00Z</updated>
                      <link rel="alternate" type="text/html" href="https://github.com/nguyenthanhan12062001/NexoDL/releases/tag/v1.0.5"/>
                      <title>NexoDL 1.0.5 (Stable)</title>
                      <content type="html">&lt;p&gt;Web fallback release notes&lt;/p&gt;</content>
                    </entry>
                    <entry>
                      <id>tag:github.com,2008:Repository/1/v1.1.0-beta.2</id>
                      <updated>2026-12-06T10:00:00Z</updated>
                      <link rel="alternate" type="text/html" href="https://github.com/nguyenthanhan12062001/NexoDL/releases/tag/v1.1.0-beta.2"/>
                      <title>NexoDL 1.1.0-beta.2</title>
                      <content type="html">&lt;p&gt;Beta release&lt;/p&gt;</content>
                    </entry>
                  </feed>
                  """.trimIndent()
                Response.Builder()
                  .request(chain.request())
                  .protocol(Protocol.HTTP_1_1)
                  .code(200)
                  .message("OK")
                  .body(atomXml.toResponseBody("application/atom+xml".toMediaType()))
                  .build()
              }
              url.contains("/releases/expanded_assets/v1.0.5") -> {
                val html =
                  """
                  <ul>
                    <li><a href="/nguyenthanhan12062001/NexoDL/releases/download/v1.0.5/NexoDL-v1.0.5-stable.apk">NexoDL-v1.0.5-stable.apk</a></li>
                  </ul>
                  """.trimIndent()
                Response.Builder()
                  .request(chain.request())
                  .protocol(Protocol.HTTP_1_1)
                  .code(200)
                  .message("OK")
                  .body(html.toResponseBody("text/html".toMediaType()))
                  .build()
              }
              else -> {
                Response.Builder()
                  .request(chain.request())
                  .protocol(Protocol.HTTP_1_1)
                  .code(404)
                  .message("Not Found")
                  .body("".toResponseBody("text/html".toMediaType()))
                  .build()
              }
            }
          }
        )
        .build()

    val checker = com.example.update.GitHubUpdateChecker(client = rateLimitedClient)
    val res = checker.checkForUpdate(currentVersion = "1.0.4", channel = "stable")
    assertTrue(res.isSuccess)
    val info = res.getOrThrow()
    assertTrue(info.hasUpdate)
    assertEquals("1.0.5", info.latestVersion)
    assertEquals("v1.0.5", info.tagName)
    assertEquals("NexoDL-v1.0.5-stable.apk", info.apkFileName)
    assertEquals(
      "https://github.com/nguyenthanhan12062001/NexoDL/releases/download/v1.0.5/NexoDL-v1.0.5-stable.apk",
      info.apkDownloadUrl,
    )
    assertTrue(info.releaseNotes.contains("Web fallback release notes"))

    // Same version reports up-to-date cleanly
    val upToDate = checker.checkForUpdate(currentVersion = "1.0.5", channel = "stable").getOrThrow()
    assertFalse(upToDate.hasUpdate)
  }

  @Test
  fun customDownloadFolderPreferencesAndLabelExtractionWorkCleanly() = runTest {
    val prefsRepo = UserPreferencesRepository(context)
    val storage = MediaStorageHelper(context)

    val primaryUri =
      android.net.Uri.parse("content://com.android.externalstorage.documents/tree/primary%3ADownload%2FNexoDL")
    assertEquals("Download/NexoDL", storage.extractTreeFolderLabel(primaryUri))

    val sdUri =
      android.net.Uri.parse("content://com.android.externalstorage.documents/tree/1A2B-3C4D%3AVideos%2FSaved")
    assertEquals("1A2B-3C4D/Videos/Saved", storage.extractTreeFolderLabel(sdUri))

    prefsRepo.setCustomDownloadFolder(primaryUri.toString(), "Download/NexoDL")
    val saved = prefsRepo.preferences.first()
    assertEquals(primaryUri.toString(), saved.customDownloadTreeUri)
    assertEquals("Download/NexoDL", saved.customDownloadFolderLabel)

    prefsRepo.clearCustomDownloadFolder()
    val reset = prefsRepo.preferences.first()
    assertEquals("", reset.customDownloadTreeUri)
    assertEquals("", reset.customDownloadFolderLabel)
  }

  @Test
  fun tikTok4kAnd120fpsBitrateInfoExtractsSortsAndSelectsPerVideo() = runTest {
    val tikTok = TikTokExtractor(OkHttpClient(), CookieVault(context))
    val rehydration4k120fps =
      org.json.JSONObject(
        """
        {
          "__DEFAULT_SCOPE__": {
            "webapp.video-detail": {
              "itemInfo": {
                "itemStruct": {
                  "id": "7499990001",
                  "desc": "4K 120fps Edit",
                  "createTime": 1735000000,
                  "author": {"uniqueId": "anime.edits"},
                  "video": {
                    "duration": 24,
                    "cover": "https://cdn.example.com/cover4k.jpg",
                    "bitrateInfo": [
                      {
                        "GearName": "adapt_720p_30fps",
                        "Bitrate": 2100000,
                        "CodecType": "h264",
                        "FPS": 30,
                        "PlayAddr": {
                          "Width": 720,
                          "Height": 1280,
                          "DataSize": 6300000,
                          "UrlList": ["https://cdn.example.com/720p.mp4"]
                        }
                      },
                      {
                        "GearName": "normal_1080p_60fps",
                        "Bitrate": 6500000,
                        "CodecType": "bytevc1",
                        "FPS": 60,
                        "PlayAddr": {
                          "Width": 1080,
                          "Height": 1920,
                          "DataSize": 19500000,
                          "UrlList": ["https://cdn.example.com/1080p60.mp4"]
                        }
                      },
                      {
                        "GearName": "bytevc1_2160p_120fps",
                        "Bitrate": 24000000,
                        "CodecType": "bytevc1",
                        "is_bytevc1": 1,
                        "FPS": 120,
                        "PlayAddr": {
                          "Width": 2160,
                          "Height": 3840,
                          "DataSize": 72000000,
                          "UrlList": [
                            "https://cdn.example.com/4k120.mp4",
                            "https://cdn2.example.com/4k120.mp4"
                          ]
                        }
                      }
                    ]
                  },
                  "music": {"playUrl": "https://cdn.example.com/audio.mp3"},
                  "stats": {"playCount": 1200000}
                }
              }
            }
          }
        }
        """.trimIndent()
      )

    val post =
      tikTok.parseUniversalVideoData(
        rehydration4k120fps,
        "https://www.tiktok.com/@anime.edits/video/7499990001",
      )
    assertNotNull(post)
    val options = post!!.qualityOptions
    assertEquals(3, options.size)

    // Best stream sorted first: 4K 120fps HEVC with CDN fallback mirror
    assertEquals("4K", options[0].resolutionLabel)
    assertEquals(2160, options[0].shortSide)
    assertEquals(120, options[0].fps)
    assertEquals("HEVC", options[0].codec)
    assertEquals("4K 120fps", options[0].shortBadgeText)
    assertEquals("https://cdn.example.com/4k120.mp4", options[0].url)
    assertEquals(listOf("https://cdn2.example.com/4k120.mp4"), options[0].fallbackUrls)
    assertTrue(options[0].isUltraHd)
    assertTrue(options[0].isHighFps)

    // Preset & closest match selection
    val best = com.example.extractor.VideoQualitySelector.pickByPreset(options, com.example.extractor.VideoQualityPreset.BEST_AVAILABLE)
    val hd1080 = com.example.extractor.VideoQualitySelector.pickByPreset(options, com.example.extractor.VideoQualityPreset.HD_1080P)
    val hd720 = com.example.extractor.VideoQualitySelector.pickByPreset(options, com.example.extractor.VideoQualityPreset.HD_720P)
    assertEquals("4K 120fps", best?.shortBadgeText)
    assertEquals("1080p 60fps", hd1080?.shortBadgeText)
    assertEquals("720p", hd720?.shortBadgeText)

    val matched =
      com.example.extractor.VideoQualitySelector.pickClosestMatch(
        options = options,
        targetHeight = 1080,
        targetFps = 60,
        targetCodec = "HEVC",
      )
    assertEquals("https://cdn.example.com/1080p60.mp4", matched?.url)

    // Persist per-video quality choice into Room DownloadTaskEntity
    repository.enqueuePosts(
      posts = listOf(post),
      preferHd = true,
      audioMode = AudioMode.KEEP_ORIGINAL,
      qualityPreset = com.example.extractor.VideoQualityPreset.HD_720P,
      selectedQualityByPostId = mapOf(post.externalId to options[0]),
    )
    val savedTask = db.downloadTaskDao().getById("tiktok:7499990001")!!
    assertEquals("4K 120fps", savedTask.selectedQualityLabel)
    assertEquals(2160, savedTask.targetShortSide)
    assertEquals(120, savedTask.targetFps)
    assertEquals("HEVC", savedTask.targetCodec)
    assertEquals("https://cdn.example.com/4k120.mp4", savedTask.downloadUrlHd)
    assertEquals("https://cdn2.example.com/4k120.mp4", savedTask.fallbackUrlsJoined)

    // Quality preset preference persists in DataStore
    val prefsRepo = UserPreferencesRepository(context)
    prefsRepo.setQualityPreset(com.example.extractor.VideoQualityPreset.HD_1080P)
    assertEquals(
      com.example.extractor.VideoQualityPreset.HD_1080P,
      prefsRepo.preferences.first().qualityPreset,
    )
  }

  private fun samplePost(id: String, title: String) =
    MediaPost(
      platform = PlatformType.TIKTOK,
      externalId = id,
      channelHandle = "anime.edits",
      title = title,
      thumbnailUrl = "",
      sourcePageUrl = "https://www.tiktok.com/@anime.edits/video/$id",
      downloadUrlHd = "https://example.com/hd/$id.mp4",
      downloadUrlSd = "https://example.com/sd/$id.mp4",
      audioUrl = "https://example.com/audio/$id.mp3",
      durationSec = 45,
      viewCount = 25_000L,
    )
}
