package com.example.download

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import com.example.data.local.AudioMode
import com.example.data.local.DownloadStatus
import com.example.data.local.DownloadTaskDao
import com.example.data.local.DownloadTaskEntity
import com.example.data.local.DownloadedMediaDao
import com.example.data.local.DownloadedMediaEntity
import com.example.data.local.FolderOrganizationMode
import com.example.data.local.UserPreferencesRepository
import com.example.extractor.CookieVault
import com.example.extractor.ErrorKind
import com.example.extractor.ExtractorException
import com.example.extractor.ExtractorRegistry
import com.example.extractor.LogLevel
import com.example.extractor.MediaType
import com.example.extractor.PlatformType
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Request

data class CaptchaPrompt(
  val platform: PlatformType,
  val challengeUrl: String,
  val sourceLabel: String,
)

class DownloadEngine(
  private val context: Context,
  private val client: OkHttpClient,
  private val taskDao: DownloadTaskDao,
  private val mediaDao: DownloadedMediaDao,
  private val prefsRepo: UserPreferencesRepository,
  private val storageHelper: MediaStorageHelper,
  private val extractorRegistry: ExtractorRegistry,
  private val cookieVault: CookieVault,
  val liveBus: LiveActivityBus,
) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val activeJobs = ConcurrentHashMap<String, Job>()
  private val schedulerMutex = Mutex()
  private val started = AtomicBoolean(false)

  private val _captchaPrompt = MutableStateFlow<CaptchaPrompt?>(null)
  val captchaPrompt: StateFlow<CaptchaPrompt?> = _captchaPrompt.asStateFlow()

  private var onCaptchaResolvedCallback: ((String) -> Unit)? = null

  fun startObserving() {
    if (!started.compareAndSet(false, true)) return
    registerNetworkCallback()
    scope.launch {
      taskDao.observeAll().collect { tasks ->
        scheduleNextWorkers(tasks)
        updateLiveDownloadBanner(tasks)
      }
    }
  }

  fun requestCaptchaPopup(prompt: CaptchaPrompt, onResolved: ((String) -> Unit)? = null) {
    onCaptchaResolvedCallback = onResolved
    _captchaPrompt.value = prompt
    liveBus.log(LogLevel.WARNING, "Captcha verification needed: ${prompt.challengeUrl}")
    liveBus.updateBanner(
      LiveActivityBannerState(
        mode = LiveActivityMode.CAPTCHA_REQUIRED,
        title = "Human verification required",
        subtitle = prompt.sourceLabel,
        canStop = true,
      )
    )
  }

  fun onCaptchaVerified(url: String, extractedJson: String = "") {
    val prompt = _captchaPrompt.value ?: return
    val callback = onCaptchaResolvedCallback
    onCaptchaResolvedCallback = null
    _captchaPrompt.value = null
    if (liveBus.banner.value.mode == LiveActivityMode.CAPTCHA_REQUIRED) {
      liveBus.clearBanner()
    }
    scope.launch {
      cookieVault.captureFromWebView(prompt.platform, url)
      cookieVault.captureFromWebView(prompt.platform, "https://www.tiktok.com/")
      liveBus.log(LogLevel.SUCCESS, "Saved ${prompt.platform.displayName} session cookie after verification")
      taskDao.requeueVerifying()
      if (callback != null) {
        kotlinx.coroutines.withContext(Dispatchers.Main.immediate) {
          callback.invoke(extractedJson)
        }
      }
      kickScheduler()
    }
  }

  fun dismissCaptchaPopup() {
    _captchaPrompt.value = null
    onCaptchaResolvedCallback = null
  }

  fun kickScheduler() {
    scope.launch {
      val snapshot = taskDao.observeAll().first()
      scheduleNextWorkers(snapshot)
    }
  }

  private suspend fun scheduleNextWorkers(tasks: List<DownloadTaskEntity>) {
    schedulerMutex.withLock {
      val prefs = prefsRepo.preferences.first()
      val maxConcurrent = prefs.concurrentDownloads.coerceIn(1, 3)

      // Cancel jobs for tasks no longer DOWNLOADING/QUEUED or completed jobs
      activeJobs.entries.toList().forEach { (id, job) ->
        val task = tasks.firstOrNull { it.id == id }
        if (!job.isActive || task == null || task.status == DownloadStatus.PAUSED || task.status == DownloadStatus.FAILED || task.status == DownloadStatus.COMPLETED) {
          activeJobs.remove(id, job)
          if (job.isActive && (task == null || task.status == DownloadStatus.PAUSED || task.status == DownloadStatus.FAILED)) {
            job.cancel()
          }
        }
      }

      val runningCount = activeJobs.count { it.value.isActive }
      val availableSlots = (maxConcurrent - runningCount).coerceAtLeast(0)
      if (availableSlots == 0) return

      val networkOnline = isNetworkAvailable()
      val queued = tasks.filter {
        it.status == DownloadStatus.QUEUED || (networkOnline && it.status == DownloadStatus.WAITING_NETWORK)
      }
      if (queued.isEmpty()) {
        return
      }

      if (!networkOnline) {
        queued.filter { it.status == DownloadStatus.QUEUED }.forEach { task ->
          taskDao.upsert(
            task.copy(
              status = DownloadStatus.WAITING_NETWORK,
              errorKind = ErrorKind.NO_INTERNET,
              errorMessage = "Waiting for network connection",
            )
          )
        }
        return
      }

      startForegroundService()
      queued.take(availableSlots).forEach { task ->
        if (activeJobs[task.id]?.isActive == true) return@forEach
        val job = scope.launch { executeTaskWithCleanup(task, prefs.folderOrganization) }
        activeJobs[task.id] = job
      }
    }
  }

  private suspend fun executeTaskWithCleanup(
    initialTask: DownloadTaskEntity,
    orgMode: FolderOrganizationMode,
  ) {
    val myJob = coroutineContext[Job]
    try {
      executeTask(initialTask, orgMode)
    } finally {
      if (myJob != null) {
        activeJobs.remove(initialTask.id, myJob)
      }
    }
  }

  private suspend fun executeTask(
    initialTask: DownloadTaskEntity,
    orgMode: FolderOrganizationMode,
  ) {
    var task = initialTask.copy(
      status = DownloadStatus.DOWNLOADING,
      errorKind = ErrorKind.NONE,
      errorMessage = "",
    )
    taskDao.upsert(task)

    val maxRetries = 3
    val backoffDelaysMs = listOf(2000L, 5000L, 12000L)

    while (true) {
      val latestState = taskDao.getById(task.id)
      if (latestState == null || latestState.status == DownloadStatus.PAUSED) {
        return
      }

      if (!isNetworkAvailable()) {
        liveBus.log(LogLevel.WARNING, "Network offline; pausing '${task.title}' until connection returns")
        taskDao.upsert(
          task.copy(
            status = DownloadStatus.WAITING_NETWORK,
            errorKind = ErrorKind.NO_INTERNET,
            errorMessage = "Waiting for network…",
          )
        )
        return
      }

      try {
        // Check free storage (require at least 20 MB headroom)
        val freeBytes = storageHelper.getDeviceFreeBytes()
        if (freeBytes in 1 until 20L * 1024L * 1024L) {
          throw ExtractorException.Permanent("Insufficient device storage (<20 MB free)")
        }

        // Refresh expired URLs automatically on retry or if missing
        if (task.retryCount > 0 || (task.downloadUrlHd.isBlank() && task.downloadUrlSd.isBlank() && task.audioUrl.isBlank())) {
          val extractor = extractorRegistry.get(PlatformType.fromId(task.platformId))
          if (extractor != null && task.sourcePageUrl.isNotBlank()) {
            liveBus.log(LogLevel.INFO, "Refreshing download URL for ${task.externalId}…")
            val refreshed = extractor.refreshDownloadUrls(task.sourcePageUrl, task.preferHd)
            task = task.copy(
              downloadUrlHd = refreshed.downloadUrlHd,
              downloadUrlSd = refreshed.downloadUrlSd,
              audioUrl = refreshed.audioUrl,
              slideImageUrlsJoined = refreshed.slideImageUrls.joinToString("\n"),
            )
          }
        }

        when {
          task.mediaType == MediaType.PHOTO_SLIDE && task.slideImageUrlsJoined.isNotBlank() -> {
            val urls = task.slideImageUrlsJoined.lines().filter { it.isNotBlank() }
            urls.forEachIndexed { idx, imgUrl ->
              val saved = downloadBinaryToMediaStore(
                task = task,
                url = imgUrl,
                fileName = "${task.externalId}_${idx + 1}_${storageHelper.sanitizeFileName(task.title)}.jpg",
                mimeType = "image/jpeg",
                mediaType = MediaType.PHOTO_SLIDE,
                orgMode = orgMode,
              )
              mediaDao.upsert(
                DownloadedMediaEntity(
                  id = "${task.platformId}:${task.externalId}:PHOTO_${idx + 1}",
                  platformId = task.platformId,
                  externalId = task.externalId,
                  channelHandle = task.channelHandle,
                  title = "${task.title} (${idx + 1}/${urls.size})",
                  localUri = saved.uriString,
                  relativePath = saved.relativePath,
                  albumName = saved.albumName,
                  mediaType = MediaType.PHOTO_SLIDE,
                  fileSizeBytes = saved.fileSizeBytes,
                  durationSec = 0,
                  viewCount = task.viewCount,
                  yearMonth = saved.yearMonth,
                )
              )
            }
          }

          task.audioMode == AudioMode.MP3_ONLY -> {
            val audioSource = task.audioUrl.ifBlank {
              throw ExtractorException.Permanent("No MP3 audio stream available for this post")
            }
            val saved = downloadBinaryToMediaStore(
              task = task,
              url = audioSource,
              fileName = "${task.externalId}_${storageHelper.sanitizeFileName(task.title)}.mp3",
              mimeType = "audio/mpeg",
              mediaType = MediaType.AUDIO,
              orgMode = orgMode,
            )
            recordSavedMedia(task, saved, MediaType.AUDIO)
          }

          else -> {
            val videoSource =
              (if (task.preferHd) task.downloadUrlHd else task.downloadUrlSd)
                .ifBlank { task.downloadUrlSd.ifBlank { task.downloadUrlHd } }
            if (videoSource.isBlank()) {
              throw ExtractorException.Permanent("Video stream unavailable or removed")
            }
            val saved = downloadBinaryToMediaStore(
              task = task,
              url = videoSource,
              fileName = "${task.externalId}_${storageHelper.sanitizeFileName(task.title)}.mp4",
              mimeType = "video/mp4",
              mediaType = MediaType.VIDEO,
              orgMode = orgMode,
            )
            recordSavedMedia(task, saved, MediaType.VIDEO)

            if (task.audioMode == AudioMode.VIDEO_PLUS_MP3 && task.audioUrl.isNotBlank()) {
              runCatching {
                val audioSaved = downloadBinaryToMediaStore(
                  task = task,
                  url = task.audioUrl,
                  fileName = "${task.externalId}_${storageHelper.sanitizeFileName(task.title)}.mp3",
                  mimeType = "audio/mpeg",
                  mediaType = MediaType.AUDIO,
                  orgMode = orgMode,
                )
                recordSavedMedia(task, audioSaved, MediaType.AUDIO)
              }
            }
          }
        }

        val finalDone = taskDao.getById(task.id) ?: task
        taskDao.upsert(
          finalDone.copy(
            status = DownloadStatus.COMPLETED,
            errorKind = ErrorKind.NONE,
            errorMessage = "",
            speedBytesPerSec = 0L,
          )
        )
        liveBus.log(LogLevel.SUCCESS, "Completed: ${task.title} (@${task.channelHandle})")
        return
      } catch (e: CancellationException) {
        throw e
      } catch (e: ExtractorException.VerificationRequired) {
        taskDao.upsert(
          task.copy(
            status = DownloadStatus.VERIFYING,
            errorKind = ErrorKind.VERIFICATION,
            errorMessage = e.message,
          )
        )
        requestCaptchaPopup(
          CaptchaPrompt(
            platform = PlatformType.fromId(task.platformId),
            challengeUrl = e.url,
            sourceLabel = task.title,
          )
        )
        return
      } catch (e: ExtractorException.NoInternet) {
        taskDao.upsert(
          task.copy(
            status = DownloadStatus.WAITING_NETWORK,
            errorKind = ErrorKind.NO_INTERNET,
            errorMessage = e.message,
          )
        )
        liveBus.log(LogLevel.WARNING, "Offline while downloading ${task.externalId}; queued for auto-resume")
        return
      } catch (e: ExtractorException.Permanent) {
        taskDao.upsert(
          task.copy(
            status = DownloadStatus.FAILED,
            errorKind = ErrorKind.PERMANENT,
            errorMessage = e.message,
            speedBytesPerSec = 0L,
          )
        )
        liveBus.log(LogLevel.ERROR, "Permanent error (${task.externalId}): ${e.message}")
        return
      } catch (e: Exception) {
        val nextAttempt = task.retryCount + 1
        if (nextAttempt > maxRetries) {
          taskDao.upsert(
            task.copy(
              status = DownloadStatus.FAILED,
              errorKind = ErrorKind.RETRYABLE,
              errorMessage = e.message ?: "Failed after $maxRetries retries",
              speedBytesPerSec = 0L,
            )
          )
          liveBus.log(LogLevel.ERROR, "Failed after $maxRetries retries (${task.externalId}): ${e.message}")
          return
        }

        val waitMs = backoffDelaysMs[(nextAttempt - 1).coerceIn(0, backoffDelaysMs.lastIndex)]
        val nextRetryAt = System.currentTimeMillis() + waitMs
        task =
          task.copy(
            retryCount = nextAttempt,
            nextRetryAt = nextRetryAt,
            errorKind = ErrorKind.RETRYABLE,
            errorMessage = "Retry $nextAttempt/$maxRetries in ${waitMs / 1000}s: ${e.message}",
            speedBytesPerSec = 0L,
          )
        taskDao.upsert(task)
        liveBus.log(
          LogLevel.WARNING,
          "Retry $nextAttempt/$maxRetries for ${task.externalId} in ${waitMs / 1000}s (${e.message})",
        )
        delay(waitMs)
      }
    }
  }

  private suspend fun downloadBinaryToMediaStore(
    task: DownloadTaskEntity,
    url: String,
    fileName: String,
    mimeType: String,
    mediaType: MediaType,
    orgMode: FolderOrganizationMode,
  ): SavedFileResult {
    val cleanUrl = url.trim()
    if (!cleanUrl.startsWith("http://", ignoreCase = true) && !cleanUrl.startsWith("https://", ignoreCase = true)) {
      throw ExtractorException.Permanent("Invalid download stream URL")
    }
    val platform = PlatformType.fromId(task.platformId)
    val cookie = cookieVault.getCookie(platform)
    val referer =
      if (cleanUrl.contains("tikwm.com", ignoreCase = true)) "https://www.tikwm.com/"
      else "https://www.tiktok.com/"
    val reqBuilder =
      Request.Builder()
        .url(cleanUrl)
        .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36")
        .header("Referer", referer)
    val lowerUrl = cleanUrl.lowercase()
    val isTikTokCdn =
      !lowerUrl.contains("tikwm.com") &&
        (lowerUrl.contains("tiktok") ||
          lowerUrl.contains("byteoversea") ||
          lowerUrl.contains("muscdn") ||
          lowerUrl.contains("ibytedtos"))
    if (cookie.isNotBlank() && isTikTokCdn) {
      reqBuilder.header("Cookie", cookie)
    }

    try {
      client.newCall(reqBuilder.build()).execute().use { response ->
        if (response.code == 403) {
          throw ExtractorException.Retryable("Stream URL expired or blocked (HTTP 403), refreshing link…")
        }
        if (response.code == 404 || response.code == 410) {
          throw ExtractorException.Permanent("Media no longer available (HTTP ${response.code})")
        }
        if (!response.isSuccessful) {
          throw ExtractorException.Retryable("HTTP ${response.code}")
        }
        val body = response.body ?: throw ExtractorException.Retryable("Empty response body")
        val contentLength = body.contentLength().coerceAtLeast(0L)
        val startNs = System.nanoTime()
        var lastDbUpdateMs = 0L

        return storageHelper.saveStreamToMediaStore(
          inputStream = body.byteStream(),
          fileName = fileName,
          mimeType = mimeType,
          mediaType = mediaType,
          channelHandle = task.channelHandle,
          orgMode = orgMode,
        ) { downloadedBytes ->
          val nowMs = System.currentTimeMillis()
          if (nowMs - lastDbUpdateMs >= 350L || (contentLength > 0 && downloadedBytes >= contentLength)) {
            lastDbUpdateMs = nowMs
            val elapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.1)
            val speed = (downloadedBytes / elapsedSec).toLong()
            scope.launch {
              val current = taskDao.getById(task.id)
              if (current != null && current.status == DownloadStatus.DOWNLOADING) {
                taskDao.upsert(
                  current.copy(
                    bytesDownloaded = downloadedBytes,
                    totalBytes = if (contentLength > 0) contentLength else downloadedBytes,
                    speedBytesPerSec = speed,
                  )
                )
              }
            }
          }
        }
      }
    } catch (e: ExtractorException) {
      throw e
    } catch (e: UnknownHostException) {
      throw ExtractorException.NoInternet("No internet connection")
    } catch (e: SocketTimeoutException) {
      throw ExtractorException.Retryable("Download timed out")
    } catch (e: IOException) {
      val msg = e.message.orEmpty()
      if (msg.contains("ENOSPC", ignoreCase = true) || msg.contains("No space", ignoreCase = true)) {
        throw ExtractorException.Permanent("Device storage full")
      }
      throw ExtractorException.Retryable("Stream error: $msg")
    }
  }

  private suspend fun recordSavedMedia(
    task: DownloadTaskEntity,
    saved: SavedFileResult,
    mediaType: MediaType,
  ) {
    mediaDao.upsert(
      DownloadedMediaEntity(
        id = "${task.platformId}:${task.externalId}:${mediaType.name}",
        platformId = task.platformId,
        externalId = task.externalId,
        channelHandle = task.channelHandle,
        title = task.title,
        localUri = saved.uriString,
        relativePath = saved.relativePath,
        albumName = saved.albumName,
        mediaType = mediaType,
        fileSizeBytes = saved.fileSizeBytes,
        durationSec = task.durationSec,
        viewCount = task.viewCount,
        yearMonth = saved.yearMonth,
      )
    )
  }

  private fun updateLiveDownloadBanner(tasks: List<DownloadTaskEntity>) {
    val currentMode = liveBus.banner.value.mode
    if (currentMode == LiveActivityMode.SCANNING || currentMode == LiveActivityMode.CAPTCHA_REQUIRED) {
      return
    }
    val active = tasks.filter { it.status == DownloadStatus.DOWNLOADING }
    val queued = tasks.filter { it.status == DownloadStatus.QUEUED }
    val waitingNet = tasks.filter { it.status == DownloadStatus.WAITING_NETWORK }
    val failed = tasks.filter { it.status == DownloadStatus.FAILED }

    when {
      active.isNotEmpty() -> {
        val first = active.first()
        val totalCount = active.size + queued.size + tasks.count { it.status == DownloadStatus.COMPLETED }
        val doneCount = tasks.count { it.status == DownloadStatus.COMPLETED }
        val pct =
          if (first.totalBytes > 0) ((first.bytesDownloaded * 100f) / first.totalBytes).coerceIn(0f, 100f)
          else 0f
        val speedMb = String.format(Locale.US, "%.1f MB/s", first.speedBytesPerSec / (1024.0 * 1024.0))
        liveBus.updateBanner(
          LiveActivityBannerState(
            mode = LiveActivityMode.DOWNLOADING,
            title = "Downloading ${doneCount + 1}/$totalCount • ${pct.toInt()}% • $speedMb",
            subtitle = "@${first.channelHandle} • ${first.title}",
            progressFraction = pct / 100f,
            canStop = true,
            canRetry = failed.isNotEmpty(),
          )
        )
      }
      waitingNet.isNotEmpty() -> {
        liveBus.updateBanner(
          LiveActivityBannerState(
            mode = LiveActivityMode.WAITING_NETWORK,
            title = "Waiting for network (${waitingNet.size} paused)…",
            subtitle = "Auto-resumes when Wi-Fi/4G returns",
            canStop = true,
          )
        )
      }
      failed.isNotEmpty() -> {
        liveBus.updateBanner(
          LiveActivityBannerState(
            mode = LiveActivityMode.ERROR,
            title = "${failed.size} download(s) failed",
            subtitle = failed.first().errorMessage,
            canRetry = true,
          )
        )
      }
      else -> {
        if (currentMode == LiveActivityMode.DOWNLOADING || currentMode == LiveActivityMode.WAITING_NETWORK) {
          liveBus.clearBanner()
        }
      }
    }
  }

  private fun isNetworkAvailable(): Boolean {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
    val net = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(net) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
  }

  private fun registerNetworkCallback() {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
    val request =
      NetworkRequest.Builder()
        .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        .build()
    runCatching {
      cm.registerNetworkCallback(
        request,
        object : ConnectivityManager.NetworkCallback() {
          override fun onAvailable(network: Network) {
            scope.launch {
              liveBus.log(LogLevel.INFO, "Network restored; resuming waiting tasks…")
              taskDao.requeueWaitingNetwork()
              kickScheduler()
            }
          }

          override fun onLost(network: Network) {
            liveBus.log(LogLevel.WARNING, "Network connection lost")
          }
        },
      )
    }
  }

  private fun startForegroundService() {
    runCatching {
      val intent = Intent(context, DownloadForegroundService::class.java)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.startForegroundService(intent)
      } else {
        context.startService(intent)
      }
    }
  }
}
