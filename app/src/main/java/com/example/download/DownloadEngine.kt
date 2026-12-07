package com.example.download

import android.content.Context
import android.content.Intent
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import java.io.File
import java.io.RandomAccessFile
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
import com.example.extractor.VideoQualityPreset
import com.example.extractor.VideoQualitySelector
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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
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

data class DownloadLiveProgress(
  val bytesDownloaded: Long,
  val totalBytes: Long,
  val speedBytesPerSec: Long,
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

  private val _liveProgress = MutableStateFlow<Map<String, DownloadLiveProgress>>(emptyMap())
  val liveProgress: StateFlow<Map<String, DownloadLiveProgress>> = _liveProgress.asStateFlow()

  private val _captchaPrompt = MutableStateFlow<CaptchaPrompt?>(null)
  val captchaPrompt: StateFlow<CaptchaPrompt?> = _captchaPrompt.asStateFlow()

  private var onCaptchaResolvedCallback: ((String) -> Unit)? = null

  fun startObserving() {
    if (!started.compareAndSet(false, true)) return
    registerNetworkCallback()
    scope.launch {
      runCatching {
        val resumableIds = taskDao.getResumableTaskIds().toSet()
        storageHelper.cleanupStaleOrOrphanedPartialFiles(resumableIds)
      }
    }
    scope.launch {
      taskDao.observeAll().collect { tasks ->
        scheduleNextWorkers(tasks)
      }
    }
    scope.launch {
      combine(taskDao.observeAll(), liveProgress) { tasks, progressMap ->
        tasks.map { t ->
          val live = progressMap[t.id]
          if (live != null && t.status == DownloadStatus.DOWNLOADING) {
            t.copy(
              bytesDownloaded = live.bytesDownloaded,
              totalBytes = live.totalBytes,
              speedBytesPerSec = live.speedBytesPerSec,
            )
          } else {
            t
          }
        }
      }.collect { merged ->
        updateLiveDownloadBanner(merged)
      }
    }
  }

  fun cleanupPartialFilesForTasks(taskIds: Collection<String>) {
    taskIds.forEach { storageHelper.deletePartialFilesForTask(it) }
    _liveProgress.update { map -> map - taskIds.toSet() }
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
      cookieVault.captureFromWebView(prompt.platform, "https://www.${prompt.platform.baseDomain}/")
      if (prompt.platform == PlatformType.DOUYIN) {
        cookieVault.captureFromWebView(prompt.platform, "https://douyin.com/")
        cookieVault.captureFromWebView(prompt.platform, "https://m.douyin.com/")
        cookieVault.captureFromWebView(prompt.platform, "https://www.iesdouyin.com/")
      }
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
        val job =
          scope.launch {
            executeTaskWithCleanup(
              initialTask = task,
              orgMode = prefs.folderOrganization,
              customTreeUri = prefs.customDownloadTreeUri,
              customFolderLabel = prefs.customDownloadFolderLabel,
            )
          }
        activeJobs[task.id] = job
      }
    }
  }

  private suspend fun executeTaskWithCleanup(
    initialTask: DownloadTaskEntity,
    orgMode: FolderOrganizationMode,
    customTreeUri: String,
    customFolderLabel: String,
  ) {
    val myJob = coroutineContext[Job]
    try {
      executeTask(initialTask, orgMode, customTreeUri, customFolderLabel)
    } finally {
      _liveProgress.update { it - initialTask.id }
      if (myJob != null) {
        activeJobs.remove(initialTask.id, myJob)
      }
    }
  }

  private suspend fun executeTask(
    initialTask: DownloadTaskEntity,
    orgMode: FolderOrganizationMode,
    customTreeUri: String,
    customFolderLabel: String,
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
            val inferredPreset =
              when {
                !task.preferHd ||
                  task.selectedQualityLabel.equals("SD", ignoreCase = true) ||
                  task.targetShortSide in 1..576 -> VideoQualityPreset.SD_DATA_SAVER
                task.targetShortSide in 577..780 ||
                  task.selectedQualityLabel.startsWith("720p", ignoreCase = true) -> VideoQualityPreset.HD_720P
                task.targetShortSide in 781..1150 ||
                  task.selectedQualityLabel.startsWith("1080p", ignoreCase = true) -> VideoQualityPreset.HD_1080P
                else -> VideoQualityPreset.BEST_AVAILABLE
              }
            val wantsHighQuality = inferredPreset != VideoQualityPreset.SD_DATA_SAVER
            val refreshed = extractor.refreshDownloadUrls(task.sourcePageUrl, wantsHighQuality)
            val matched =
              VideoQualitySelector.pickClosestMatch(
                options = refreshed.qualityOptions,
                targetHeight = task.targetShortSide,
                targetFps = task.targetFps,
                targetCodec = task.targetCodec,
                preset = inferredPreset,
              )
            task = task.copy(
              downloadUrlHd = matched?.url ?: refreshed.downloadUrlHd,
              downloadUrlSd = refreshed.downloadUrlSd,
              audioUrl = refreshed.audioUrl,
              slideImageUrlsJoined = refreshed.slideImageUrls.joinToString("\n"),
              fallbackUrlsJoined = matched?.fallbackUrls?.joinToString("\n").orEmpty(),
              selectedQualityLabel = matched?.shortBadgeText ?: task.selectedQualityLabel,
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
                partKey = "photo_${idx + 1}",
                customTreeUri = customTreeUri,
                customFolderLabel = customFolderLabel,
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
              partKey = "audio",
              customTreeUri = customTreeUri,
              customFolderLabel = customFolderLabel,
            )
            recordSavedMedia(task, saved, MediaType.AUDIO)
          }

          else -> {
            val primarySource =
              if (task.targetShortSide > 0 || task.selectedQualityLabel.isNotBlank()) {
                task.downloadUrlHd.ifBlank { task.downloadUrlSd }
              } else {
                (if (task.preferHd) task.downloadUrlHd else task.downloadUrlSd)
                  .ifBlank { task.downloadUrlSd.ifBlank { task.downloadUrlHd } }
              }
            if (primarySource.isBlank()) {
              throw ExtractorException.Permanent("Video stream unavailable or removed")
            }
            val fallbackMirrors =
              task.fallbackUrlsJoined.lines().map { it.trim() }.filter { it.startsWith("http", ignoreCase = true) }
            val allowSdFallback = task.targetShortSide in 1 until 720 || !task.preferHd
            val candidateUrls =
              (listOf(primarySource) +
                fallbackMirrors +
                if (allowSdFallback) {
                  listOfNotNull(task.downloadUrlSd.takeIf { it.startsWith("http", ignoreCase = true) && it != primarySource })
                } else {
                  emptyList()
                })
                .distinct()
            val saved =
              downloadWithMirrorFallback(
                task = task,
                candidateUrls = candidateUrls,
                fileName = "${task.externalId}_${storageHelper.sanitizeFileName(task.title)}.mp4",
                mimeType = "video/mp4",
                mediaType = MediaType.VIDEO,
                orgMode = orgMode,
                partKey = "main",
                customTreeUri = customTreeUri,
                customFolderLabel = customFolderLabel,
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
                  partKey = "audio",
                  customTreeUri = customTreeUri,
                  customFolderLabel = customFolderLabel,
                )
                recordSavedMedia(task, audioSaved, MediaType.AUDIO)
              }
            }
          }
        }

        storageHelper.deletePartialFilesForTask(task.id)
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
        storageHelper.deletePartialFilesForTask(task.id)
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

  private suspend fun downloadWithMirrorFallback(
    task: DownloadTaskEntity,
    candidateUrls: List<String>,
    fileName: String,
    mimeType: String,
    mediaType: MediaType,
    orgMode: FolderOrganizationMode,
    partKey: String = "main",
    customTreeUri: String = "",
    customFolderLabel: String = "",
  ): SavedFileResult {
    var lastError: Exception? = null
    for ((idx, candidateUrl) in candidateUrls.withIndex()) {
      try {
        return downloadBinaryToMediaStore(
          task = task,
          url = candidateUrl,
          fileName = fileName,
          mimeType = mimeType,
          mediaType = mediaType,
          orgMode = orgMode,
          partKey = partKey,
          customTreeUri = customTreeUri,
          customFolderLabel = customFolderLabel,
        )
      } catch (e: CancellationException) {
        throw e
      } catch (e: ExtractorException.NoInternet) {
        throw e
      } catch (e: ExtractorException.Permanent) {
        if (idx == candidateUrls.lastIndex) throw e
        lastError = e
      } catch (e: Exception) {
        lastError = e
        if (idx < candidateUrls.lastIndex) {
          liveBus.log(LogLevel.INFO, "Trying mirror CDN #${idx + 2} for ${task.externalId}…")
        }
      }
    }
    throw (lastError ?: ExtractorException.Retryable("All stream mirrors failed"))
  }

  private suspend fun downloadBinaryToMediaStore(
    task: DownloadTaskEntity,
    url: String,
    fileName: String,
    mimeType: String,
    mediaType: MediaType,
    orgMode: FolderOrganizationMode,
    partKey: String = "main",
    customTreeUri: String = "",
    customFolderLabel: String = "",
  ): SavedFileResult {
    val cleanUrl = url.trim()
    if (!cleanUrl.startsWith("http://", ignoreCase = true) && !cleanUrl.startsWith("https://", ignoreCase = true)) {
      throw ExtractorException.Permanent("Invalid download stream URL")
    }
    val platform = PlatformType.fromId(task.platformId)
    val cookie = cookieVault.getCookie(platform)
    val referer =
      when {
        cleanUrl.contains("tikwm.com", ignoreCase = true) -> "https://www.tikwm.com/"
        platform == PlatformType.DOUYIN -> "https://www.douyin.com/"
        else -> "https://www.tiktok.com/"
      }

    val partFile = storageHelper.getPartialFile(task.id, partKey)
    val metaFile = File(partFile.parentFile, "${partFile.name}.meta")
    val (savedUrl, savedTotalBytes) = readPartMeta(metaFile)
    if (partFile.exists() && savedUrl.isNotBlank() && savedUrl != cleanUrl) {
      // Never stitch bytes from a different mirror/quality URL onto an existing .part file
      runCatching { partFile.delete() }
      runCatching { metaFile.delete() }
    }
    val existingBytes = if (partFile.exists()) partFile.length().coerceAtLeast(0L) else 0L

    val reqBuilder =
      Request.Builder()
        .url(cleanUrl)
        .header("User-Agent", USER_AGENT)
        .header("Referer", referer)
    if (existingBytes > 0L && savedUrl == cleanUrl) {
      reqBuilder.header("Range", "bytes=$existingBytes-")
    }

    val lowerUrl = cleanUrl.lowercase()
    val shouldAttachCookie =
      when (platform) {
        PlatformType.DOUYIN ->
          lowerUrl.contains("douyin") ||
            lowerUrl.contains("iesdouyin") ||
            lowerUrl.contains("bytedance") ||
            lowerUrl.contains("bytecdn") ||
            lowerUrl.contains("snssdk") ||
            lowerUrl.contains("amemv") ||
            lowerUrl.contains("zjcdn") ||
            lowerUrl.contains("pstatp")
        PlatformType.TIKTOK ->
          !lowerUrl.contains("tikwm.com") &&
            (lowerUrl.contains("tiktok") ||
              lowerUrl.contains("byteoversea") ||
              lowerUrl.contains("muscdn") ||
              lowerUrl.contains("ibytedtos"))
        else -> false
      }
    if (cookie.isNotBlank() && shouldAttachCookie) {
      reqBuilder.header("Cookie", cookie)
    }

    val call = client.newCall(reqBuilder.build())
    val cancelHandle = coroutineContext[Job]?.invokeOnCompletion { cause ->
      if (cause != null) call.cancel()
    }

    try {
      call.execute().use { response ->
        if (response.code == 416) {
          val totalFromHeader = parseContentRangeTotal(response.header("Content-Range"))
          if (totalFromHeader != null && totalFromHeader > 0L && existingBytes == totalFromHeader && partFile.exists()) {
            if (mediaType == MediaType.VIDEO) {
              validateDownloadedVideoFile(partFile, partFile, metaFile)
            }
            _liveProgress.update {
              it + (task.id to DownloadLiveProgress(existingBytes, totalFromHeader, 0L))
            }
            taskDao.updateProgress(task.id, existingBytes, totalFromHeader, 0L)
            runCatching { metaFile.delete() }
            return storageHelper.commitPartialFileToMediaStore(
              partFile = partFile,
              fileName = fileName,
              mimeType = mimeType,
              mediaType = mediaType,
              channelHandle = task.channelHandle,
              orgMode = orgMode,
              customTreeUri = customTreeUri,
              customFolderLabel = customFolderLabel,
            )
          }
          runCatching { partFile.delete() }
          runCatching { metaFile.delete() }
          throw ExtractorException.Retryable("Partial range mismatch (HTTP 416), restarting download…")
        }

        if (response.code == 403) {
          throw ExtractorException.Retryable("Stream URL expired or blocked (HTTP 403), refreshing link…")
        }
        if (response.code == 404 || response.code == 410) {
          throw ExtractorException.Permanent("Media no longer available (HTTP ${response.code})")
        }
        if (!response.isSuccessful) {
          throw ExtractorException.Retryable("HTTP ${response.code}")
        }

        val contentType = response.header("Content-Type")?.lowercase().orEmpty()
        if (mediaType == MediaType.VIDEO && isInvalidVideoContentType(contentType)) {
          throw ExtractorException.Retryable("Unexpected stream Content-Type ($contentType)")
        }

        val body = response.body ?: throw ExtractorException.Retryable("Empty response body")
        val contentLength = body.contentLength().coerceAtLeast(0L)
        val isPartial = response.code == 206 && existingBytes > 0L && savedUrl == cleanUrl
        val startOffset = if (isPartial) existingBytes else 0L
        val totalBytes =
          if (isPartial) {
            parseContentRangeTotal(response.header("Content-Range"))
              ?: (if (contentLength > 0L) existingBytes + contentLength else 0L)
          } else {
            contentLength
          }

        if (isPartial && savedTotalBytes > 0L && totalBytes > 0L && totalBytes != savedTotalBytes) {
          runCatching { partFile.delete() }
          runCatching { metaFile.delete() }
          throw ExtractorException.Retryable("Stream size changed during resume, restarting…")
        }

        writePartMeta(metaFile, cleanUrl, totalBytes)

        if (isPartial) {
          liveBus.log(LogLevel.INFO, "Resuming ${task.externalId} via HTTP Range from ${existingBytes / 1024} KB")
        }

        val startNs = System.nanoTime()
        var lastUiUpdateMs = 0L
        var lastDbUpdateMs = 0L
        val dbWriteInFlight = AtomicBoolean(false)

        val downloadedTotal =
          storageHelper.writeStreamToPartialFile(
            inputStream = body.byteStream(),
            partFile = partFile,
            append = isPartial,
            existingOffset = startOffset,
          ) { currentTotalBytes ->
            val nowMs = System.currentTimeMillis()
            val isDone = totalBytes > 0L && currentTotalBytes >= totalBytes
            val shouldUpdateUi = nowMs - lastUiUpdateMs >= 250L || isDone
            val shouldPersistDb = nowMs - lastDbUpdateMs >= 2000L || isDone

            if (shouldUpdateUi || shouldPersistDb) {
              val elapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.1)
              val sessionBytes = (currentTotalBytes - startOffset).coerceAtLeast(0L)
              val speed = (sessionBytes / elapsedSec).toLong()
              val resolvedTotal = if (totalBytes > 0L) totalBytes else currentTotalBytes

              if (shouldUpdateUi) {
                lastUiUpdateMs = nowMs
                _liveProgress.update {
                  it + (task.id to DownloadLiveProgress(currentTotalBytes, resolvedTotal, speed))
                }
              }
              if (shouldPersistDb && (isDone || dbWriteInFlight.compareAndSet(false, true))) {
                lastDbUpdateMs = nowMs
                scope.launch {
                  try {
                    taskDao.updateProgress(task.id, currentTotalBytes, resolvedTotal, speed)
                  } finally {
                    dbWriteInFlight.set(false)
                  }
                }
              }
            }
          }

        if (totalBytes > 0L && downloadedTotal < totalBytes) {
          throw ExtractorException.Retryable("Incomplete download ($downloadedTotal/$totalBytes bytes)")
        }

        if (mediaType == MediaType.VIDEO) {
          validateDownloadedVideoFile(partFile, partFile, metaFile)
        }

        runCatching { metaFile.delete() }
        return storageHelper.commitPartialFileToMediaStore(
          partFile = partFile,
          fileName = fileName,
          mimeType = mimeType,
          mediaType = mediaType,
          channelHandle = task.channelHandle,
          orgMode = orgMode,
          customTreeUri = customTreeUri,
          customFolderLabel = customFolderLabel,
        )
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
    } finally {
      cancelHandle?.dispose()
    }
  }

  private fun isInvalidVideoContentType(contentType: String): Boolean {
    if (contentType.isBlank()) return false
    return contentType.startsWith("text/") ||
      contentType.contains("application/json") ||
      contentType.contains("application/xml") ||
      contentType.contains("mpegurl") ||
      contentType.contains("dash+xml")
  }

  private fun readPartMeta(metaFile: File): Pair<String, Long> {
    if (!metaFile.exists()) return "" to 0L
    return runCatching {
      val lines = metaFile.readLines()
      val url = lines.getOrNull(0)?.trim().orEmpty()
      val total = lines.getOrNull(1)?.trim()?.toLongOrNull() ?: 0L
      url to total
    }.getOrDefault("" to 0L)
  }

  private fun writePartMeta(metaFile: File, url: String, totalBytes: Long) {
    runCatching {
      metaFile.parentFile?.mkdirs()
      metaFile.writeText("$url\n$totalBytes")
    }
  }

  private fun validateDownloadedVideoFile(videoFile: File, partFile: File, metaFile: File) {
    if (!videoFile.exists() || videoFile.length() < 1024L) {
      runCatching { partFile.delete() }
      runCatching { metaFile.delete() }
      throw ExtractorException.Retryable("Downloaded video file is empty or truncated")
    }
    val hasValidHeader =
      runCatching {
        val header = ByteArray(16)
        RandomAccessFile(videoFile, "r").use { raf ->
          val read = raf.read(header)
          if (read < 8) return@runCatching false
          val boxType = String(header, 4, 4, Charsets.US_ASCII)
          boxType == "ftyp" || boxType == "moov" || boxType == "mdat" || boxType == "free" || boxType == "wide"
        }
      }.getOrDefault(false)
    if (!hasValidHeader) {
      runCatching { partFile.delete() }
      runCatching { metaFile.delete() }
      throw ExtractorException.Retryable("Downloaded stream is not a valid MP4 container")
    }

    val extractor = MediaExtractor()
    val hasValidVideoTrack =
      try {
        extractor.setDataSource(videoFile.absolutePath)
        var foundVideo = false
        for (i in 0 until extractor.trackCount) {
          val format = extractor.getTrackFormat(i)
          val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
          if (mime.startsWith("video/", ignoreCase = true)) {
            val w = if (format.containsKey(MediaFormat.KEY_WIDTH)) format.getInteger(MediaFormat.KEY_WIDTH) else 0
            val h = if (format.containsKey(MediaFormat.KEY_HEIGHT)) format.getInteger(MediaFormat.KEY_HEIGHT) else 0
            if (w > 0 && h > 0) {
              foundVideo = true
              break
            }
          }
        }
        foundVideo
      } catch (_: Throwable) {
        false
      } finally {
        runCatching { extractor.release() }
      }

    if (!hasValidVideoTrack) {
      runCatching { partFile.delete() }
      runCatching { metaFile.delete() }
      throw ExtractorException.Retryable("Downloaded stream missing valid video track")
    }
  }

  private fun parseContentRangeTotal(header: String?): Long? {
    if (header.isNullOrBlank()) return null
    val slashPart = header.substringAfter('/', "").trim()
    if (slashPart.isBlank() || slashPart == "*") return null
    return slashPart.toLongOrNull()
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

  private companion object {
    const val USER_AGENT =
      "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
  }
}
