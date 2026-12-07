package com.example

import android.app.Activity
import android.app.Application
import android.os.Bundle
import coil.ImageLoader
import coil.ImageLoaderFactory
import java.lang.ref.WeakReference
import com.example.data.local.NexoDatabase
import com.example.data.local.UserPreferencesRepository
import com.example.data.repository.NexoRepository
import com.example.download.DownloadEngine
import com.example.download.LiveActivityBus
import com.example.download.MediaStorageHelper
import com.example.extractor.CookieVault
import com.example.extractor.DouyinExtractor
import com.example.extractor.DouyinGuestSessionManager
import com.example.extractor.ExtractorRegistry
import com.example.extractor.TikTokExtractor
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

class NexoDlApp : Application(), ImageLoaderFactory {

  lateinit var database: NexoDatabase
    private set
  lateinit var repository: NexoRepository
    private set
  lateinit var preferences: UserPreferencesRepository
    private set
  lateinit var cookieVault: CookieVault
    private set
  lateinit var extractorRegistry: ExtractorRegistry
    private set
  lateinit var storageHelper: MediaStorageHelper
    private set
  lateinit var liveBus: LiveActivityBus
    private set
  lateinit var downloadEngine: DownloadEngine
    private set
  lateinit var updateChecker: com.example.update.GitHubUpdateChecker
    private set

  private lateinit var appHttpClient: OkHttpClient
  private var activeActivityRef: WeakReference<Activity?> = WeakReference(null)

  override fun onCreate() {
    super.onCreate()
    registerActivityLifecycleCallbacks(
      object : ActivityLifecycleCallbacks {
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
          activeActivityRef = WeakReference(activity)
        }
        override fun onActivityStarted(activity: Activity) {
          activeActivityRef = WeakReference(activity)
        }
        override fun onActivityResumed(activity: Activity) {
          activeActivityRef = WeakReference(activity)
        }
        override fun onActivityPaused(activity: Activity) {}
        override fun onActivityStopped(activity: Activity) {}
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
        override fun onActivityDestroyed(activity: Activity) {
          if (activeActivityRef.get() === activity) {
            activeActivityRef = WeakReference(null)
          }
        }
      }
    )
    com.example.extractor.VideoQualitySelector.deviceCompatibilityChecker =
      com.example.extractor.DeviceCodecSupport::isSupported
    val cookieStore = java.util.concurrent.ConcurrentHashMap<String, MutableList<okhttp3.Cookie>>()
    val cookieJar =
      object : okhttp3.CookieJar {
        override fun saveFromResponse(url: okhttp3.HttpUrl, cookies: List<okhttp3.Cookie>) {
          val host = url.host
          val bucket = cookieStore.getOrPut(host) { java.util.Collections.synchronizedList(mutableListOf()) }
          synchronized(bucket) {
            cookies.forEach { incoming ->
              bucket.removeAll { it.name == incoming.name }
              if (incoming.value.isNotBlank()) bucket.add(incoming)
            }
          }
        }

        override fun loadForRequest(url: okhttp3.HttpUrl): List<okhttp3.Cookie> {
          val now = System.currentTimeMillis()
          val host = url.host
          val result = mutableListOf<okhttp3.Cookie>()
          cookieStore.forEach { (domain, bucket) ->
            if (host == domain || host.endsWith(".$domain") || domain.endsWith(".$host")) {
              synchronized(bucket) {
                bucket.removeAll { it.expiresAt < now }
                result.addAll(bucket)
              }
            }
          }
          return result
        }
      }

    appHttpClient =
      OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    database = NexoDatabase.getInstance(this)
    storageHelper = MediaStorageHelper(this)
    repository =
      NexoRepository(
        channelDao = database.savedChannelDao(),
        taskDao = database.downloadTaskDao(),
        mediaDao = database.downloadedMediaDao(),
        storageHelper = storageHelper,
      )
    preferences = UserPreferencesRepository(this)
    cookieVault = CookieVault(this)
    val douyinGuestSession =
      DouyinGuestSessionManager(
        context = this,
        cookieVault = cookieVault,
        activeActivityProvider = { activeActivityRef.get() },
      )
    extractorRegistry =
      ExtractorRegistry(
        listOf(
          TikTokExtractor(appHttpClient, cookieVault),
          DouyinExtractor(
            client = appHttpClient,
            cookieVault = cookieVault,
            ensureGuestCookies = douyinGuestSession::ensureGuestCookies,
            resolveSecUidInBackground = douyinGuestSession::resolveSecUidBySearch,
          ),
        )
      )
    liveBus = LiveActivityBus()
    downloadEngine =
      DownloadEngine(
        context = this,
        client = appHttpClient,
        taskDao = database.downloadTaskDao(),
        mediaDao = database.downloadedMediaDao(),
        prefsRepo = preferences,
        storageHelper = storageHelper,
        extractorRegistry = extractorRegistry,
        cookieVault = cookieVault,
        liveBus = liveBus,
      )
    updateChecker = com.example.update.GitHubUpdateChecker(appHttpClient)
    downloadEngine.startObserving()
    com.example.update.UpdateNotificationHelper.ensureChannel(this)
    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
      runCatching {
        val prefs = preferences.preferences.firstOrNull()
        if (prefs?.autoCheckUpdates != false) {
          com.example.update.UpdateCheckScheduler.schedule(this@NexoDlApp, enabled = true)
        }
      }
    }
  }

  override fun newImageLoader(): ImageLoader {
    val imageClient =
      appHttpClient.newBuilder()
        .addInterceptor { chain ->
          val req = chain.request()
          val host = req.url.host.lowercase()
          val builder =
            req.newBuilder()
              .header(
                "User-Agent",
                if (host.contains("douyin") || host.contains("iesdouyin")) {
                  DouyinExtractor.MOBILE_USER_AGENT
                } else {
                  TikTokExtractor.USER_AGENT
                },
              )
          if (host.contains("tiktok") || host.contains("muscdn") || host.contains("byteoversea") || host.contains("ibytedtos")) {
            builder.header("Referer", "https://www.tiktok.com/")
          } else if (
            host.contains("douyin") ||
            host.contains("iesdouyin") ||
            host.contains("snssdk") ||
            host.contains("byteimg") ||
            host.contains("pstatp") ||
            host.contains("zjcdn")
          ) {
            builder.header("Referer", "https://m.douyin.com/")
          }
          chain.proceed(builder.build())
        }
        .build()
    return ImageLoader.Builder(this)
      .okHttpClient(imageClient)
      .crossfade(true)
      .build()
  }
}
