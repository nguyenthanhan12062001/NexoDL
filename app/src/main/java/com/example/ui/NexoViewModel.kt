package com.example.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.NexoDlApp
import com.example.R
import com.example.update.AppUpdateInfo
import com.example.update.DownloadLaunchOutcome
import com.example.update.GitHubUpdateChecker
import com.example.update.UpdateCheckScheduler
import com.example.update.UpdateCheckStatus
import com.example.data.local.AppLanguage
import com.example.data.local.AppPreferences
import com.example.data.local.AppThemeMode
import com.example.data.local.AudioMode
import com.example.data.local.AutoSyncFrequency
import com.example.data.local.DownloadStatus
import com.example.data.local.DownloadTaskEntity
import com.example.data.local.DownloadedMediaEntity
import com.example.data.local.FolderOrganizationMode
import com.example.data.local.SavedChannelEntity
import com.example.data.local.UserPreferencesRepository
import com.example.data.local.ViewLayoutMode
import com.example.data.repository.NexoRepository
import com.example.download.CaptchaPrompt
import com.example.download.DownloadEngine
import com.example.download.LiveActivityBannerState
import com.example.download.LiveActivityBus
import com.example.download.LiveActivityMode
import com.example.download.MediaStorageHelper
import com.example.extractor.DynamicQualityBucket
import com.example.extractor.ErrorKind
import com.example.extractor.ExtractorRegistry
import com.example.extractor.LogLevel
import com.example.extractor.MediaPost
import com.example.extractor.MediaType
import com.example.extractor.PlatformType
import com.example.extractor.ProfileSummary
import com.example.extractor.ScanEvent
import com.example.extractor.ScanMode
import com.example.extractor.VideoQualityOption
import com.example.extractor.VideoQualityPreset
import com.example.extractor.VideoQualitySelector
import com.example.sync.ChannelRuleFilter
import com.example.sync.ChannelSyncScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

enum class MainTab(val route: String) {
  SCAN("scan"),
  LIBRARY("library"),
  SETTINGS("settings"),
}

enum class DownloadFilter {
  ALL,
  ACTIVE,
  QUEUED,
  COMPLETED,
  FAILED,
  PAUSED,
}

enum class DownloadSortOrder {
  DEFAULT,
  NAME_ASC,
  SIZE_DESC,
  PROGRESS_DESC,
  SPEED_DESC,
}

data class ScannerUiState(
  val inputText: String = "",
  val selectedPlatform: PlatformType = PlatformType.TIKTOK,
  val scanMode: ScanMode = ScanMode.LATEST_30,
  val isScanning: Boolean = false,
  val profile: ProfileSummary? = null,
  val videos: List<MediaPost> = emptyList(),
  val selectedIds: Set<String> = emptySet(),
  val selectedQualityByPostId: Map<String, VideoQualityOption> = emptyMap(),
  val probingQualityPostIds: Set<String> = emptySet(),
  val activeQualitySheetPostId: String? = null,
  val showBatchQualitySheet: Boolean = false,
  val preferUniversalCodec: Boolean = false,
  val activeBatchBucketKey: String? = null,
  val errorMessage: String? = null,
  val lastResumeCursor: String = "0",
)

data class ChannelStorageStat(
  val channelHandle: String,
  val fileCount: Int,
  val totalBytes: Long,
)

data class StorageOverviewState(
  val totalDownloadedBytes: Long = 0L,
  val totalFileCount: Int = 0,
  val deviceFreeBytes: Long = 0L,
  val deviceTotalBytes: Long = 0L,
  val byChannel: List<ChannelStorageStat> = emptyList(),
  val duplicateIds: Set<String> = emptySet(),
)

class NexoViewModel(
  private val appContext: Context,
  private val repository: NexoRepository,
  private val prefsRepo: UserPreferencesRepository,
  private val extractorRegistry: ExtractorRegistry,
  private val downloadEngine: DownloadEngine,
  private val storageHelper: MediaStorageHelper,
  private val liveBus: LiveActivityBus,
  private val updateChecker: GitHubUpdateChecker = GitHubUpdateChecker(),
) : ViewModel() {

  private val _scannerState = MutableStateFlow(ScannerUiState())
  val scannerState: StateFlow<ScannerUiState> = _scannerState.asStateFlow()

  private val _activeTab = MutableStateFlow(MainTab.SCAN)
  val activeTab: StateFlow<MainTab> = _activeTab.asStateFlow()

  private val _showDownloadsScreen = MutableStateFlow(false)
  val showDownloadsScreen: StateFlow<Boolean> = _showDownloadsScreen.asStateFlow()

  private val _downloadFilter = MutableStateFlow(DownloadFilter.ALL)
  val downloadFilter: StateFlow<DownloadFilter> = _downloadFilter.asStateFlow()

  private val _downloadSortOrder = MutableStateFlow(DownloadSortOrder.DEFAULT)
  val downloadSortOrder: StateFlow<DownloadSortOrder> = _downloadSortOrder.asStateFlow()

  private val _availableUpdate = MutableStateFlow<AppUpdateInfo?>(null)
  val availableUpdate: StateFlow<AppUpdateInfo?> = _availableUpdate.asStateFlow()

  private val _showUpdateDialog = MutableStateFlow(false)
  val showUpdateDialog: StateFlow<Boolean> = _showUpdateDialog.asStateFlow()

  private val _isCheckingUpdate = MutableStateFlow(false)
  val isCheckingUpdate: StateFlow<Boolean> = _isCheckingUpdate.asStateFlow()

  private val _updateCheckStatus = MutableStateFlow<UpdateCheckStatus>(UpdateCheckStatus.Idle)
  val updateCheckStatus: StateFlow<UpdateCheckStatus> = _updateCheckStatus.asStateFlow()

  init {
    viewModelScope.launch {
      kotlinx.coroutines.delay(1500L)
      checkForUpdates(isManual = false)
    }
  }

  private val _toastMessage = MutableStateFlow<String?>(null)
  val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

  private val _clipboardSuggestion = MutableStateFlow<String?>(null)
  val clipboardSuggestion: StateFlow<String?> = _clipboardSuggestion.asStateFlow()
  private var lastDismissedClip: String? = null

  val preferences: StateFlow<AppPreferences> =
    prefsRepo.preferences.stateIn(viewModelScope, SharingStarted.Eagerly, AppPreferences())

  val downloadTasks: StateFlow<List<DownloadTaskEntity>> =
    repository.downloadTasks
      .combine(downloadEngine.liveProgress) { tasks, progressMap ->
        if (progressMap.isEmpty()) {
          tasks
        } else {
          tasks.map { task ->
            val live = progressMap[task.id]
            if (live != null && task.status == DownloadStatus.DOWNLOADING) {
              task.copy(
                bytesDownloaded = live.bytesDownloaded,
                totalBytes = live.totalBytes,
                speedBytesPerSec = live.speedBytesPerSec,
              )
            } else {
              task
            }
          }
        }
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val downloadedMedia: StateFlow<List<DownloadedMediaEntity>> =
    repository.downloadedMedia.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val savedChannels: StateFlow<List<SavedChannelEntity>> =
    repository.savedChannels.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val downloadedMediaKeys: StateFlow<Set<String>> =
    repository.observeAllDownloadedKeys()
      .combine(MutableStateFlow(Unit)) { list, _ -> list.toSet() }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

  val liveBanner: StateFlow<LiveActivityBannerState> = liveBus.banner
  val liveLogs = liveBus.logs
  val captchaPrompt: StateFlow<CaptchaPrompt?> = downloadEngine.captchaPrompt

  val storageOverview: StateFlow<StorageOverviewState> =
    downloadedMedia
      .combine(MutableStateFlow(Unit)) { media, _ ->
        val grouped = media.groupBy { it.channelHandle }
        val channelStats =
          grouped.entries
            .map { (handle, items) ->
              ChannelStorageStat(
                channelHandle = handle,
                fileCount = items.size,
                totalBytes = items.sumOf { it.fileSizeBytes },
              )
            }
            .sortedByDescending { it.totalBytes }

        // Detect duplicates sharing the same platform+externalId+mediaType or identical channel+size+duration
        val seenKeys = mutableSetOf<String>()
        val dupes = mutableSetOf<String>()
        media.sortedByDescending { it.downloadedAt }.forEach { item ->
          val key = "${item.platformId}:${item.externalId}:${item.mediaType.name}"
          val fuzzyKey = "${item.channelHandle}:${item.fileSizeBytes}:${item.durationSec}:${item.mediaType.name}"
          if (!seenKeys.add(key) || (item.fileSizeBytes > 0 && !seenKeys.add(fuzzyKey))) {
            dupes.add(item.id)
          }
        }

        StorageOverviewState(
          totalDownloadedBytes = media.sumOf { it.fileSizeBytes },
          totalFileCount = media.size,
          deviceFreeBytes = storageHelper.getDeviceFreeBytes(),
          deviceTotalBytes = storageHelper.getDeviceTotalBytes(),
          byChannel = channelStats,
          duplicateIds = dupes,
        )
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StorageOverviewState())

  private var scanJob: Job? = null
  private var batchProbeJob: Job? = null

  fun selectTab(tab: MainTab) {
    _showDownloadsScreen.value = false
    _activeTab.value = tab
  }

  fun openDownloadsScreen() {
    _showDownloadsScreen.value = true
  }

  fun closeDownloadsScreen() {
    _showDownloadsScreen.value = false
  }

  fun dismissLiveBanner() {
    liveBus.dismissErrorBanner()
  }

  fun clearScanError() {
    _scannerState.update { it.copy(errorMessage = null) }
  }

  fun selectPlatform(platform: PlatformType) {
    if (!platform.isSupported) return
    _scannerState.update { it.copy(selectedPlatform = platform, errorMessage = null) }
  }

  private fun detectPlatformFromInput(rawInput: String): PlatformType? {
    val trimmed = rawInput.trim()
    if (trimmed.isBlank()) return null
    val lower = trimmed.lowercase()
    return when {
      lower.contains("douyin.com") ||
        lower.contains("iesdouyin.com") ||
        lower.startsWith("douyin:") ||
        (trimmed.startsWith("MS4wLjABAAAA") && !trimmed.contains(" ")) -> PlatformType.DOUYIN
      lower.contains("tiktok.com") ||
        lower.startsWith("tiktok:") -> PlatformType.TIKTOK
      else -> null
    }
  }

  fun updateInputText(text: String) {
    val detected = detectPlatformFromInput(text)
    _scannerState.update {
      it.copy(
        inputText = text,
        selectedPlatform = detected ?: it.selectedPlatform,
        errorMessage = null,
      )
    }
  }

  fun setScanMode(mode: ScanMode) {
    _scannerState.update { it.copy(scanMode = mode) }
  }

  fun extractSupportedLink(rawText: String): String? {
    val trimmed = rawText.trim()
    if (trimmed.isBlank()) return null
    val urlMatch = Regex("https?://[^\\s\"'<>]+").find(trimmed)?.value
    if (urlMatch != null && extractorRegistry.resolveExtractor(urlMatch) != null) {
      return urlMatch
    }
    val preferred = _scannerState.value.selectedPlatform
    val handleMatch = Regex("@[A-Za-z0-9._]{2,40}").find(trimmed)?.value
    if (handleMatch != null && extractorRegistry.resolveExtractor(handleMatch, preferred) != null) {
      return handleMatch
    }
    return null
  }

  fun onClipboardTextObserved(rawText: String) {
    val candidate = extractSupportedLink(rawText) ?: return
    if (candidate == lastDismissedClip) return
    if (candidate == _scannerState.value.inputText.trim()) return
    _clipboardSuggestion.value = candidate
  }

  fun acceptClipboardSuggestion(autoScan: Boolean = true) {
    val link = _clipboardSuggestion.value ?: return
    _clipboardSuggestion.value = null
    lastDismissedClip = link
    _activeTab.value = MainTab.SCAN
    val detected = detectPlatformFromInput(link)
    _scannerState.update {
      it.copy(
        inputText = link,
        selectedPlatform = detected ?: it.selectedPlatform,
        errorMessage = null,
      )
    }
    if (autoScan) {
      startScan(link, _scannerState.value.scanMode, platformOverride = detected ?: _scannerState.value.selectedPlatform)
    }
  }

  fun dismissClipboardSuggestion() {
    lastDismissedClip = _clipboardSuggestion.value
    _clipboardSuggestion.value = null
  }

  fun handleSharedLink(rawText: String) {
    val urlMatch = extractSupportedLink(rawText) ?: Regex("https?://\\S+").find(rawText)?.value ?: rawText.trim()
    if (urlMatch.isNotBlank()) {
      if (_clipboardSuggestion.value == urlMatch) {
        _clipboardSuggestion.value = null
      }
      _activeTab.value = MainTab.SCAN
      val detected = detectPlatformFromInput(urlMatch)
      _scannerState.update {
        it.copy(
          inputText = urlMatch,
          selectedPlatform = detected ?: it.selectedPlatform,
          errorMessage = null,
        )
      }
      startScan(urlMatch, _scannerState.value.scanMode, platformOverride = detected ?: _scannerState.value.selectedPlatform)
    }
  }

  fun startScan(
    inputOverride: String? = null,
    modeOverride: ScanMode? = null,
    resumeCursor: String = "0",
    autoApplyChannelRules: Boolean = false,
    platformOverride: PlatformType? = null,
  ) {
    val rawInput = (inputOverride ?: _scannerState.value.inputText).trim()
    val mode = modeOverride ?: _scannerState.value.scanMode
    if (rawInput.isBlank()) return

    val unsupported = extractorRegistry.detectUnsupportedPlatform(rawInput)
    if (unsupported != null) {
      val msg = "${unsupported.displayName} extractor is registered for upcoming expansion (TikTok & Douyin active now)."
      _scannerState.update { it.copy(errorMessage = msg) }
      liveBus.log(LogLevel.WARNING, msg)
      return
    }

    val activePlatform = platformOverride ?: detectPlatformFromInput(rawInput) ?: _scannerState.value.selectedPlatform
    val extractor = extractorRegistry.resolveExtractor(rawInput, preferredPlatform = activePlatform)
    if (extractor == null) {
      val msg =
        if (activePlatform == PlatformType.DOUYIN) {
          "Unrecognized Douyin profile/link format. Enter Douyin ID/name, MS4wLjABAAAA... UID, or a douyin.com / v.douyin.com URL."
        } else {
          "Unrecognized TikTok profile/link format. Enter @username or a tiktok.com URL."
        }
      _scannerState.update { it.copy(errorMessage = msg) }
      liveBus.log(LogLevel.ERROR, msg)
      return
    }

    scanJob?.cancel()
    if (resumeCursor == "0") {
      _scannerState.update {
        it.copy(
          inputText = rawInput,
          selectedPlatform = extractor.platform,
          scanMode = mode,
          isScanning = true,
          profile = null,
          videos = emptyList(),
          selectedIds = emptySet(),
          selectedQualityByPostId = emptyMap(),
          probingQualityPostIds = emptySet(),
          activeQualitySheetPostId = null,
          showBatchQualitySheet = false,
          activeBatchBucketKey = null,
          errorMessage = null,
          lastResumeCursor = "0",
        )
      }
    } else {
      _scannerState.update { it.copy(selectedPlatform = extractor.platform, isScanning = true, errorMessage = null) }
    }

    scanJob =
      viewModelScope.launch {
        val prefs = prefsRepo.preferences.first()
        var currentProfile: ProfileSummary? = _scannerState.value.profile
        val existingIds = downloadedMediaKeys.value
        var savedChannelRules: SavedChannelEntity? = null

        extractor
          .resolveProfile(
            rawInput = rawInput,
            mode = mode,
            startCursor = resumeCursor,
            scanDelayMs = prefs.scanDelayMs,
          )
          .catch { err ->
            if (err is kotlin.coroutines.cancellation.CancellationException) throw err
            val msg = err.message ?: "Scan failed unexpectedly"
            _scannerState.update { it.copy(isScanning = false, errorMessage = msg) }
            liveBus.log(LogLevel.ERROR, "Scan error: $msg")
            liveBus.updateBanner(
              LiveActivityBannerState(
                mode = LiveActivityMode.ERROR,
                title = "Scan stopped",
                subtitle = msg,
                canRetry = true,
              )
            )
          }
          .collect { event ->
            when (event) {
              is ScanEvent.Log -> liveBus.log(event.level, event.message)

              is ScanEvent.ProfileLoaded -> {
                currentProfile = event.profile
                savedChannelRules =
                  repository.getChannelById("${event.profile.platform.id}:${event.profile.handle}")
                _scannerState.update { it.copy(profile = event.profile) }
                liveBus.updateBanner(
                  LiveActivityBannerState(
                    mode = LiveActivityMode.SCANNING,
                    title = "Scanning @${event.profile.handle}…",
                    subtitle = event.profile.displayName,
                    progressFraction = null,
                    canStop = true,
                  )
                )
              }

              is ScanEvent.PageLoaded -> {
                val filteredByRules =
                  if (autoApplyChannelRules && savedChannelRules != null) {
                    applyRulesFilter(event.posts, savedChannelRules!!, existingIds)
                  } else {
                    emptyList()
                  }

                _scannerState.update { state ->
                  val merged = (state.videos + event.posts).distinctBy { it.externalId }
                  val newSelected =
                    when {
                      autoApplyChannelRules && savedChannelRules != null ->
                        state.selectedIds + filteredByRules.map { it.externalId }
                      state.videos.isEmpty() && event.posts.size == 1 && !event.hasMore ->
                        state.selectedIds + event.posts.first().externalId
                      else -> state.selectedIds
                    }
                  state.copy(
                    videos = merged,
                    selectedIds = newSelected,
                    lastResumeCursor = event.nextCursor,
                  )
                }

                val total = _scannerState.value.videos.size
                liveBus.updateBanner(
                  LiveActivityBannerState(
                    mode = LiveActivityMode.SCANNING,
                    title = "Page ${event.pageIndex} • $total videos found",
                    subtitle = "@${currentProfile?.handle.orEmpty()}",
                    progressFraction = null,
                    canStop = true,
                  )
                )

                if (autoApplyChannelRules && savedChannelRules?.autoDownloadNew == true && filteredByRules.isNotEmpty()) {
                  repository.enqueuePosts(
                    posts = filteredByRules,
                    preferHd = savedChannelRules!!.preferHd,
                    audioMode = savedChannelRules!!.audioMode,
                    qualityPreset = savedChannelRules!!.qualityPreset,
                  )
                  downloadEngine.kickScheduler()
                  liveBus.log(
                    LogLevel.SUCCESS,
                    "Auto-queued ${filteredByRules.size} new videos per @${savedChannelRules!!.channelHandle} rules",
                  )
                }
              }

              is ScanEvent.CoolingDown -> {
                liveBus.updateBanner(
                  LiveActivityBannerState(
                    mode = LiveActivityMode.SCANNING,
                    title = "Scanning page ${event.pageIndex} • ${event.totalFound} videos (cooldown ${event.delayMs}ms)…",
                    subtitle = "@${currentProfile?.handle.orEmpty()}",
                    progressFraction = null,
                    canStop = true,
                  )
                )
              }

              is ScanEvent.VerificationNeeded -> {
                _scannerState.update {
                  it.copy(isScanning = false, lastResumeCursor = event.resumeCursor)
                }
                downloadEngine.requestCaptchaPopup(
                  CaptchaPrompt(
                    platform = extractor.platform,
                    challengeUrl = event.challengeUrl,
                    sourceLabel = "@${currentProfile?.handle ?: rawInput}",
                  )
                ) { extractedJson ->
                  val parsed =
                    extractor.parseWebViewPayload(extractedJson, currentProfile?.handle ?: rawInput)
                  val extractedProfile = parsed?.first
                  val extractedPosts = parsed?.second.orEmpty()
                  if (extractedPosts.isNotEmpty()) {
                    viewModelScope.launch {
                      val activeProfile = extractedProfile ?: currentProfile
                      if (activeProfile != null) {
                        savedChannelRules =
                          repository.getChannelById("${activeProfile.platform.id}:${activeProfile.handle}")
                      }
                      val filteredByRules =
                        if (autoApplyChannelRules && savedChannelRules != null) {
                          applyRulesFilter(extractedPosts, savedChannelRules!!, existingIds)
                        } else {
                          emptyList()
                        }
                      _scannerState.update { state ->
                        val merged = (state.videos + extractedPosts).distinctBy { it.externalId }
                        val newSelected =
                          when {
                            autoApplyChannelRules && savedChannelRules != null ->
                              state.selectedIds + filteredByRules.map { it.externalId }
                            state.videos.isEmpty() && extractedPosts.size == 1 ->
                              state.selectedIds + extractedPosts.first().externalId
                            else -> state.selectedIds
                          }
                        state.copy(
                          isScanning = false,
                          profile = activeProfile ?: state.profile,
                          videos = merged,
                          selectedIds = newSelected,
                          errorMessage = null,
                        )
                      }
                      liveBus.clearBanner()
                      liveBus.log(
                        LogLevel.SUCCESS,
                        "Imported ${extractedPosts.size} video(s) from ${extractor.platform.displayName} WebView into scan list",
                      )
                      if (autoApplyChannelRules && savedChannelRules?.autoDownloadNew == true && filteredByRules.isNotEmpty()) {
                        repository.enqueuePosts(
                          posts = filteredByRules,
                          preferHd = savedChannelRules!!.preferHd,
                          audioMode = savedChannelRules!!.audioMode,
                          qualityPreset = savedChannelRules!!.qualityPreset,
                        )
                        downloadEngine.kickScheduler()
                      }
                    }
                  } else {
                    startScan(rawInput, mode, event.resumeCursor, autoApplyChannelRules, extractor.platform)
                  }
                }
              }

              is ScanEvent.Completed -> {
                _scannerState.update { it.copy(isScanning = false) }
                currentProfile?.let { prof ->
                  if (savedChannelRules != null) {
                    repository.saveOrUpdateProfile(prof, _scannerState.value.videos.size)
                  }
                }
                liveBus.clearBanner()
                liveBus.log(LogLevel.SUCCESS, "Scan complete: ${event.totalScanned} videos loaded")
              }

              is ScanEvent.Failed -> {
                _scannerState.update {
                  it.copy(
                    isScanning = false,
                    errorMessage = event.message,
                    lastResumeCursor = event.resumeCursor,
                  )
                }
                liveBus.updateBanner(
                  LiveActivityBannerState(
                    mode = if (event.kind == ErrorKind.NO_INTERNET) LiveActivityMode.WAITING_NETWORK else LiveActivityMode.ERROR,
                    title = "Scan stopped",
                    subtitle = event.message,
                    canRetry = event.kind != ErrorKind.PERMANENT,
                  )
                )
              }
            }
          }
      }
  }

  private fun applyRulesFilter(
    posts: List<MediaPost>,
    rules: SavedChannelEntity,
    downloadedIds: Set<String>,
  ): List<MediaPost> =
    ChannelRuleFilter.filterNewPosts(
      posts = posts,
      rules = rules,
      downloadedIds = downloadedIds,
      onSkipLog = { msg -> liveBus.log(LogLevel.WARNING, msg) },
    )

  fun stopScanOrDownload() {
    scanJob?.cancel()
    _scannerState.update { it.copy(isScanning = false) }
    viewModelScope.launch {
      repository.pauseAll()
      liveBus.clearBanner()
      liveBus.log(LogLevel.WARNING, "Stopped active scan/download operation")
    }
  }

  fun toggleVideoSelection(externalId: String) {
    _scannerState.update { state ->
      val next =
        if (state.selectedIds.contains(externalId)) state.selectedIds - externalId
        else state.selectedIds + externalId
      state.copy(selectedIds = next)
    }
  }

  fun selectAllScanned() {
    _scannerState.update { state ->
      val allIds = state.videos.map { it.externalId }.toSet()
      val next = if (state.selectedIds.size == allIds.size) emptySet() else allIds
      state.copy(selectedIds = next)
    }
  }

  fun clearScannedSelection() {
    _scannerState.update { it.copy(selectedIds = emptySet()) }
  }

  fun skipAlreadyDownloaded() {
    val downloaded = downloadedMediaKeys.value
    _scannerState.update { state ->
      val remaining =
        state.videos
          .filterNot { downloaded.contains("${it.platform.id}:${it.externalId}") }
          .map { it.externalId }
          .toSet()
      state.copy(selectedIds = remaining)
    }
  }

  fun selectLatest30New() {
    val downloaded = downloadedMediaKeys.value
    _scannerState.update { state ->
      val top30 =
        state.videos
          .filterNot { downloaded.contains("${it.platform.id}:${it.externalId}") }
          .take(30)
          .map { it.externalId }
          .toSet()
      state.copy(selectedIds = top30)
    }
  }

  fun saveCurrentChannel() {
    val state = _scannerState.value
    val prof = state.profile ?: return
    viewModelScope.launch {
      repository.saveOrUpdateProfile(prof, state.videos.size)
      liveBus.log(LogLevel.SUCCESS, "Saved channel @${prof.handle}")
    }
  }

  fun openQualityPicker(post: MediaPost) {
    _scannerState.update { it.copy(activeQualitySheetPostId = post.externalId) }
    val alreadyProbing = _scannerState.value.probingQualityPostIds.contains(post.externalId)
    if (
      post.mediaType != MediaType.VIDEO ||
      post.hasDetailedQualityMetadata ||
      post.sourcePageUrl.isBlank() ||
      alreadyProbing
    ) {
      return
    }

    val extractor = extractorRegistry.get(post.platform) ?: return
    viewModelScope.launch {
      _scannerState.update { it.copy(probingQualityPostIds = it.probingQualityPostIds + post.externalId) }
      try {
        val enriched = withContext(Dispatchers.IO) { extractor.fetchPostQualities(post) }
        if (
          enriched.qualityOptions.isNotEmpty() &&
          (enriched.hasDetailedQualityMetadata || enriched.qualityOptions.size > post.qualityOptions.size)
        ) {
          _scannerState.update { state ->
            val updatedVideos =
              state.videos.map { item ->
                if (item.externalId == post.externalId) enriched else item
              }
            state.copy(videos = updatedVideos)
          }
        }
      } catch (t: Throwable) {
        if (t is kotlin.coroutines.cancellation.CancellationException) throw t
        liveBus.log(LogLevel.WARNING, "Quality probe skipped for ${post.externalId}: ${t.message}")
      } finally {
        _scannerState.update { it.copy(probingQualityPostIds = it.probingQualityPostIds - post.externalId) }
      }
    }
  }

  fun unlockNativeQualitiesInBrowser(post: MediaPost) {
    if (post.sourcePageUrl.isBlank()) return
    val extractor = extractorRegistry.get(post.platform) ?: return
    _scannerState.update { it.copy(activeQualitySheetPostId = null) }
    downloadEngine.requestCaptchaPopup(
      CaptchaPrompt(
        platform = post.platform,
        challengeUrl = post.sourcePageUrl,
        sourceLabel = post.title.take(36).ifBlank { "@${post.channelHandle}" },
      )
    ) { extractedJson ->
      viewModelScope.launch {
        val parsed = extractor.parseWebViewPayload(extractedJson, post.sourcePageUrl)
        val matched =
          parsed?.second?.firstOrNull { it.externalId == post.externalId }
            ?: parsed?.second?.firstOrNull { it.mediaType == MediaType.VIDEO && it.qualityOptions.isNotEmpty() }
        if (matched != null && matched.qualityOptions.isNotEmpty()) {
          val mergedOptions =
            VideoQualitySelector.sortAndDedupe(matched.qualityOptions + post.qualityOptions)
          val updatedPost =
            post.copy(
              downloadUrlHd = matched.downloadUrlHd.ifBlank { post.downloadUrlHd },
              downloadUrlSd = matched.downloadUrlSd.ifBlank { post.downloadUrlSd },
              audioUrl = matched.audioUrl.ifBlank { post.audioUrl },
              qualityOptions = mergedOptions,
            )
          _scannerState.update { state ->
            state.copy(
              videos = state.videos.map { if (it.externalId == post.externalId) updatedPost else it },
              activeQualitySheetPostId = post.externalId,
            )
          }
          liveBus.log(
            LogLevel.SUCCESS,
            "Loaded ${mergedOptions.size} native stream(s) for ${post.externalId}",
          )
        } else {
          _scannerState.update { it.copy(activeQualitySheetPostId = post.externalId) }
        }
      }
    }
  }

  fun dismissQualityPicker() {
    _scannerState.update { it.copy(activeQualitySheetPostId = null) }
  }

  fun openBatchQualitySheet() {
    _scannerState.update { it.copy(showBatchQualitySheet = true) }
    probeSelectedVideosStreams()
  }

  fun dismissBatchQualitySheet() {
    batchProbeJob?.cancel()
    batchProbeJob = null
    _scannerState.update { it.copy(showBatchQualitySheet = false) }
  }

  private fun probeSelectedVideosStreams() {
    val state = _scannerState.value
    val targets =
      state.videos
        .filter {
          state.selectedIds.contains(it.externalId) &&
            it.mediaType == MediaType.VIDEO &&
            !it.hasDetailedQualityMetadata &&
            it.sourcePageUrl.isNotBlank() &&
            !state.probingQualityPostIds.contains(it.externalId)
        }
        .take(12)
    if (targets.isEmpty()) return

    batchProbeJob?.cancel()
    batchProbeJob =
      viewModelScope.launch {
        val semaphore = Semaphore(3)
        coroutineScope {
          targets.map { post ->
            async {
              semaphore.withPermit {
                val extractor = extractorRegistry.get(post.platform) ?: return@withPermit
                _scannerState.update {
                  it.copy(probingQualityPostIds = it.probingQualityPostIds + post.externalId)
                }
                try {
                  val enriched = withContext(Dispatchers.IO) { extractor.fetchPostQualities(post) }
                  if (
                    enriched.qualityOptions.isNotEmpty() &&
                    (enriched.hasDetailedQualityMetadata || enriched.qualityOptions.size > post.qualityOptions.size)
                  ) {
                    _scannerState.update { cur ->
                      val updatedVideos =
                        cur.videos.map { item ->
                          if (item.externalId == post.externalId) enriched else item
                        }
                      cur.copy(videos = updatedVideos)
                    }
                  }
                } catch (t: Throwable) {
                  if (t is kotlin.coroutines.cancellation.CancellationException) throw t
                  liveBus.log(LogLevel.WARNING, "Batch quality probe skipped for ${post.externalId}: ${t.message}")
                } finally {
                  _scannerState.update {
                    it.copy(probingQualityPostIds = it.probingQualityPostIds - post.externalId)
                  }
                }
              }
            }
          }.awaitAll()
        }
      }
  }

  fun selectPostQuality(postId: String, option: VideoQualityOption) {
    _scannerState.update { state ->
      state.copy(
        selectedQualityByPostId = state.selectedQualityByPostId + (postId to option),
        selectedIds = state.selectedIds + postId,
        activeQualitySheetPostId = null,
      )
    }
  }

  fun downloadSinglePostWithQuality(post: MediaPost, option: VideoQualityOption) {
    _scannerState.update { state ->
      state.copy(
        selectedQualityByPostId = state.selectedQualityByPostId + (post.externalId to option),
        activeQualitySheetPostId = null,
      )
    }
    viewModelScope.launch {
      val prefs = prefsRepo.preferences.first()
      val channelRule = _scannerState.value.profile?.let { repository.getChannelById("${it.platform.id}:${it.handle}") }
      val audioMode =
        channelRule?.audioMode
          ?: if (prefs.saveAudioMp3) AudioMode.VIDEO_PLUS_MP3 else AudioMode.KEEP_ORIGINAL
      val qualityPreset = prefs.qualityPreset
      val count =
        repository.enqueuePosts(
          posts = listOf(post),
          preferHd = option.shortSide >= 720 || prefs.preferHd,
          audioMode = audioMode,
          qualityPreset = qualityPreset,
          selectedQualityByPostId = mapOf(post.externalId to option),
          preferUniversalCodec = _scannerState.value.preferUniversalCodec,
        )
      downloadEngine.kickScheduler()
      liveBus.log(LogLevel.INFO, "Queued $count item (${option.shortBadgeText}) for download")
      _scannerState.update { state ->
        state.copy(
          selectedIds = state.selectedIds - post.externalId,
          selectedQualityByPostId = state.selectedQualityByPostId - post.externalId,
        )
      }
      _showDownloadsScreen.value = true
    }
  }

  fun applyBatchQualityPreset(preset: VideoQualityPreset) {
    viewModelScope.launch {
      prefsRepo.setQualityPreset(preset)
      _scannerState.update { state ->
        state.copy(
          activeBatchBucketKey = null,
          selectedQualityByPostId = state.selectedQualityByPostId - state.selectedIds,
        )
      }
    }
  }

  fun applyDynamicBucketToSelected(bucket: DynamicQualityBucket?) {
    _scannerState.update { state ->
      val selectedVideos =
        state.videos.filter {
          state.selectedIds.contains(it.externalId) && it.mediaType == MediaType.VIDEO
        }
      val updatedMap = state.selectedQualityByPostId.toMutableMap()
      selectedVideos.forEach { post ->
        val matched =
          VideoQualitySelector.pickBestMatchForTarget(
            options = post.qualityOptions,
            targetShortSide = bucket?.shortSide ?: 0,
            targetFps = bucket?.fps ?: 0,
            targetResolutionLabel = bucket?.resolutionLabel.orEmpty(),
            preferUniversalCodec = state.preferUniversalCodec,
            preset = VideoQualityPreset.BEST_AVAILABLE,
          )
        if (matched != null) {
          updatedMap[post.externalId] = matched
        } else {
          updatedMap.remove(post.externalId)
        }
      }
      state.copy(
        activeBatchBucketKey = bucket?.key ?: "BEST_PER_VIDEO",
        selectedQualityByPostId = updatedMap,
      )
    }
  }

  fun setPreferUniversalCodec(enabled: Boolean) {
    _scannerState.update { state ->
      val currentPreset = preferences.value.qualityPreset
      val selectedVideos =
        state.videos.filter {
          state.selectedIds.contains(it.externalId) && it.mediaType == MediaType.VIDEO
        }
      val allBuckets = VideoQualitySelector.summarizeAvailableBuckets(selectedVideos)
      val activeBucket =
        state.activeBatchBucketKey?.let { key -> allBuckets.firstOrNull { it.key == key } }
      val updatedMap = state.selectedQualityByPostId.toMutableMap()
      if (state.activeBatchBucketKey != null) {
        selectedVideos.forEach { post ->
          val matched =
            VideoQualitySelector.pickBestMatchForTarget(
              options = post.qualityOptions,
              targetShortSide = activeBucket?.shortSide ?: 0,
              targetFps = activeBucket?.fps ?: 0,
              targetResolutionLabel = activeBucket?.resolutionLabel.orEmpty(),
              preferUniversalCodec = enabled,
              preset = currentPreset,
            )
          if (matched != null) updatedMap[post.externalId] = matched
        }
      } else {
        // Update already-customized items only if their current resolution matches a safer H.264 stream at same res
        selectedVideos.forEach { post ->
          val existing = updatedMap[post.externalId]
          if (existing != null) {
            val matched =
              VideoQualitySelector.pickBestMatchForTarget(
                options = post.qualityOptions,
                targetShortSide = existing.shortSide,
                targetFps = existing.fps,
                targetResolutionLabel = existing.resolutionLabel,
                preferUniversalCodec = enabled,
                preset = currentPreset,
              )
            if (matched != null) updatedMap[post.externalId] = matched
          }
        }
      }
      state.copy(
        preferUniversalCodec = enabled,
        selectedQualityByPostId = updatedMap,
      )
    }
  }

  fun resetCustomQualitiesForSelected() {
    _scannerState.update { state ->
      state.copy(
        activeBatchBucketKey = null,
        selectedQualityByPostId = state.selectedQualityByPostId - state.selectedIds,
      )
    }
  }

  fun enqueueSelectedVideos() {
    val state = _scannerState.value
    val selected = state.videos.filter { state.selectedIds.contains(it.externalId) }
    if (selected.isEmpty()) return

    viewModelScope.launch {
      val prefs = prefsRepo.preferences.first()
      val channelRule = state.profile?.let { repository.getChannelById("${it.platform.id}:${it.handle}") }
      val preferHd = prefs.preferHd
      val qualityPreset = prefs.qualityPreset
      val audioMode =
        channelRule?.audioMode
          ?: if (prefs.saveAudioMp3) AudioMode.VIDEO_PLUS_MP3 else AudioMode.KEEP_ORIGINAL

      val candidatePosts = if (prefs.skipDuplicates) {
        val downloaded = downloadedMediaKeys.value
        val existingTaskIds = downloadTasks.value.map { it.id }.toSet()
        selected.filterNot {
          val key = "${it.platform.id}:${it.externalId}"
          downloaded.contains(key) || existingTaskIds.contains(key)
        }
      } else {
        selected
      }

      if (candidatePosts.isEmpty()) {
        liveBus.log(LogLevel.WARNING, "All selected videos were skipped (already downloaded or queued)")
        _scannerState.update { it.copy(selectedIds = emptySet(), activeBatchBucketKey = null) }
        _showDownloadsScreen.value = true
        return@launch
      }

      val count =
        repository.enqueuePosts(
          posts = candidatePosts,
          preferHd = preferHd,
          audioMode = audioMode,
          qualityPreset = qualityPreset,
          selectedQualityByPostId = state.selectedQualityByPostId,
          preferUniversalCodec = state.preferUniversalCodec,
        )
      if (prefs.skipDuplicates && candidatePosts.size < selected.size) {
        liveBus.log(LogLevel.INFO, "Skipped ${selected.size - candidatePosts.size} duplicate/already downloaded video(s)")
      }
      downloadEngine.kickScheduler()
      liveBus.log(LogLevel.INFO, "Queued $count media items for batch download")
      _scannerState.update {
        it.copy(
          selectedIds = emptySet(),
          activeBatchBucketKey = null,
          selectedQualityByPostId = it.selectedQualityByPostId - candidatePosts.map { p -> p.externalId }.toSet(),
        )
      }
      _showDownloadsScreen.value = true
    }
  }

  fun checkNewForChannel(channel: SavedChannelEntity) {
    val platform = PlatformType.fromId(channel.platformId)
    _showDownloadsScreen.value = false
    _activeTab.value = MainTab.SCAN
    _scannerState.update { it.copy(selectedPlatform = platform, errorMessage = null) }
    val targetInput =
      if (platform == PlatformType.DOUYIN) "douyin:${channel.channelHandle}"
      else "@${channel.channelHandle}"
    startScan(
      inputOverride = targetInput,
      modeOverride = ScanMode.LATEST_30,
      autoApplyChannelRules = true,
      platformOverride = platform,
    )
  }

  fun updateChannelRules(channel: SavedChannelEntity) {
    viewModelScope.launch {
      repository.updateChannelRules(channel)
      liveBus.log(LogLevel.SUCCESS, "Updated download rules for @${channel.channelHandle}")
    }
  }

  fun deleteChannel(id: String) {
    viewModelScope.launch { repository.deleteChannel(id) }
  }

  // Download Center controls
  fun setDownloadFilter(filter: DownloadFilter) {
    _downloadFilter.value = filter
  }

  fun setDownloadSortOrder(order: DownloadSortOrder) {
    _downloadSortOrder.value = order
  }

  fun pauseTask(id: String) {
    viewModelScope.launch { repository.pauseTask(id) }
  }

  fun resumeOrRetryTask(id: String) {
    viewModelScope.launch {
      repository.resumeOrRetryTask(id)
      downloadEngine.kickScheduler()
    }
  }

  fun moveTaskToTop(id: String) {
    viewModelScope.launch {
      repository.moveTaskToTop(id)
      downloadEngine.kickScheduler()
    }
  }

  fun reorderQueuedTasks(orderedIds: List<String>) {
    viewModelScope.launch { repository.reorderQueuedTasks(orderedIds) }
  }

  fun pauseAllDownloads() {
    viewModelScope.launch { repository.pauseAll() }
  }

  fun resumeAllDownloads() {
    viewModelScope.launch {
      repository.resumeAll()
      downloadEngine.kickScheduler()
    }
  }

  fun retryAllFailed() {
    viewModelScope.launch {
      liveBus.clearBanner()
      repository.retryAllFailed()
      downloadEngine.kickScheduler()
    }
  }

  fun clearCompletedTasks() {
    viewModelScope.launch {
      val ids = downloadTasks.value.filter { it.status == DownloadStatus.COMPLETED }.map { it.id }
      downloadEngine.cleanupPartialFilesForTasks(ids)
      repository.clearCompleted()
    }
  }

  fun clearFailedTasks() {
    viewModelScope.launch {
      val ids = downloadTasks.value.filter { it.status == DownloadStatus.FAILED }.map { it.id }
      downloadEngine.cleanupPartialFilesForTasks(ids)
      repository.clearFailed()
      liveBus.clearBanner()
    }
  }

  fun deleteTask(id: String) {
    viewModelScope.launch {
      downloadEngine.cleanupPartialFilesForTasks(listOf(id))
      repository.deleteTask(id)
    }
  }

  // Captcha
  fun onCaptchaVerified(url: String, extractedJson: String = "") =
    downloadEngine.onCaptchaVerified(url, extractedJson)
  fun dismissCaptcha() = downloadEngine.dismissCaptchaPopup()

  // Library & Storage
  fun moveMediaToAlbum(items: List<DownloadedMediaEntity>, albumName: String) {
    if (items.isEmpty() || albumName.isBlank()) return
    viewModelScope.launch {
      val currentPrefs = prefsRepo.preferences.first()
      var movedCount = 0
      withContext(Dispatchers.IO) {
        items.forEach { entity ->
          val moved =
            storageHelper.moveMediaToAlbum(
              entity = entity,
              newAlbumRaw = albumName,
              customTreeUri = currentPrefs.customDownloadTreeUri,
              customFolderLabel = currentPrefs.customDownloadFolderLabel,
            )
          if (moved != null) {
            repository.updateMediaLocationAndAlbum(
              id = entity.id,
              newUri = moved.first,
              newRelativePath = moved.second,
              newAlbum = albumName.trim(),
            )
            movedCount++
          }
        }
      }
      liveBus.log(LogLevel.SUCCESS, "Moved $movedCount item(s) to album '$albumName' (history preserved)")
    }
  }

  fun deleteMediaFiles(items: List<DownloadedMediaEntity>) {
    if (items.isEmpty()) return
    viewModelScope.launch {
      withContext(Dispatchers.IO) {
        items.forEach { item -> storageHelper.deletePhysicalMedia(item.localUri) }
      }
      repository.deleteDownloadedMediaRecords(items.map { it.id })
      liveBus.log(LogLevel.INFO, "Deleted ${items.size} media file(s) from device storage")
    }
  }

  fun cleanDuplicates() {
    val dupIds = storageOverview.value.duplicateIds
    if (dupIds.isEmpty()) return
    val targets = downloadedMedia.value.filter { dupIds.contains(it.id) }
    deleteMediaFiles(targets)
  }

  fun isMediaFilePresent(uriString: String): Boolean = storageHelper.isUriAccessible(uriString)

  // Preferences & Onboarding
  fun cycleViewMode() {
    val current = preferences.value.viewLayoutMode
    val next =
      when (current) {
        ViewLayoutMode.GRID_2 -> ViewLayoutMode.GRID_3
        ViewLayoutMode.GRID_3 -> ViewLayoutMode.LIST
        ViewLayoutMode.LIST -> ViewLayoutMode.GRID_2
      }
    viewModelScope.launch { prefsRepo.setViewLayoutMode(next) }
  }

  fun setConcurrentDownloads(count: Int) {
    viewModelScope.launch { prefsRepo.setConcurrentDownloads(count) }
  }

  fun setScanDelayMs(delayMs: Long) {
    viewModelScope.launch { prefsRepo.setScanDelayMs(delayMs) }
  }

  fun setPreferHd(enabled: Boolean) {
    viewModelScope.launch { prefsRepo.setPreferHd(enabled) }
  }

  fun setQualityPreset(preset: VideoQualityPreset) {
    viewModelScope.launch { prefsRepo.setQualityPreset(preset) }
  }

  fun setSaveAudioMp3(enabled: Boolean) {
    viewModelScope.launch { prefsRepo.setSaveAudioMp3(enabled) }
  }

  fun setFolderOrganization(mode: FolderOrganizationMode) {
    viewModelScope.launch { prefsRepo.setFolderOrganization(mode) }
  }

  fun setCustomDownloadFolder(treeUri: Uri) {
    viewModelScope.launch {
      runCatching {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        appContext.contentResolver.takePersistableUriPermission(treeUri, flags)
      }
      val label = storageHelper.extractTreeFolderLabel(treeUri)
      prefsRepo.setCustomDownloadFolder(treeUri.toString(), label)
      val localizedCtx = LocaleHelper.wrapContext(appContext, preferences.value.language)
      showToast(localizedCtx.getString(R.string.settings_folder_updated, label))
      liveBus.log(LogLevel.INFO, "Updated download folder: $label")
    }
  }

  fun resetCustomDownloadFolder() {
    viewModelScope.launch {
      prefsRepo.clearCustomDownloadFolder()
      val localizedCtx = LocaleHelper.wrapContext(appContext, preferences.value.language)
      showToast(localizedCtx.getString(R.string.settings_folder_reset))
      liveBus.log(LogLevel.INFO, "Reset download folder to default MediaStore (Movies/NexoDL)")
    }
  }

  fun setLanguage(language: AppLanguage) {
    viewModelScope.launch { prefsRepo.setLanguage(language) }
  }

  fun setThemeMode(mode: AppThemeMode) {
    viewModelScope.launch { prefsRepo.setThemeMode(mode) }
  }

  fun setSkipDuplicates(skip: Boolean) {
    viewModelScope.launch { prefsRepo.setSkipDuplicates(skip) }
  }

  fun setAutoSyncFrequency(frequency: AutoSyncFrequency) {
    viewModelScope.launch {
      prefsRepo.setAutoSyncFrequency(frequency)
      ChannelSyncScheduler.schedule(
        context = appContext,
        frequency = frequency,
        wifiOnly = preferences.value.autoSyncWifiOnly,
      )
      liveBus.log(
        LogLevel.INFO,
        if (frequency == AutoSyncFrequency.OFF) "Background channel auto-sync disabled"
        else "Background channel auto-sync scheduled every ${frequency.hours}h",
      )
    }
  }

  fun setAutoSyncWifiOnly(wifiOnly: Boolean) {
    viewModelScope.launch {
      prefsRepo.setAutoSyncWifiOnly(wifiOnly)
      val freq = preferences.value.autoSyncFrequency
      if (freq != AutoSyncFrequency.OFF) {
        ChannelSyncScheduler.schedule(
          context = appContext,
          frequency = freq,
          wifiOnly = wifiOnly,
        )
      }
    }
  }

  fun syncAllChannelsNow(message: String) {
    ChannelSyncScheduler.runNow(appContext)
    liveBus.log(LogLevel.INFO, "Triggered immediate sync for all auto-download channels")
    showToast(message)
  }

  fun completeOnboarding() {
    viewModelScope.launch { prefsRepo.markOnboardingCompleted(true) }
  }

  fun completeDiscovery() {
    viewModelScope.launch { prefsRepo.markDiscoveryCompleted(true) }
  }

  fun replayTutorial() {
    viewModelScope.launch {
      prefsRepo.resetTutorial()
      _activeTab.value = MainTab.SCAN
    }
  }

  fun exportLogs(): String = liveBus.exportLogsText()
  fun clearLogs() = liveBus.clearLogs()

  fun showToast(msg: String) {
    _toastMessage.value = msg
  }

  fun clearToast() {
    _toastMessage.value = null
  }

  fun setAutoCheckUpdates(enabled: Boolean) {
    viewModelScope.launch {
      prefsRepo.setAutoCheckUpdates(enabled)
      UpdateCheckScheduler.schedule(appContext, enabled)
    }
  }

  fun checkForUpdates(isManual: Boolean = false, showDialogIfAvailable: Boolean = true) {
    if (_isCheckingUpdate.value) return
    viewModelScope.launch {
      val currentPrefs = prefsRepo.preferences.first()
      if (!isManual && !currentPrefs.autoCheckUpdates) {
        return@launch
      }

      val now = System.currentTimeMillis()
      // Throttle auto-checks to at most once per 5 minutes; manual checks always run immediately
      if (!isManual && now - currentPrefs.lastUpdateCheckAt < 5 * 60 * 1000L) {
        return@launch
      }

      val localizedCtx = LocaleHelper.wrapContext(appContext, currentPrefs.language)
      _isCheckingUpdate.value = true
      if (isManual) {
        _updateCheckStatus.value = UpdateCheckStatus.Checking
      }
      try {
        val result = updateChecker.checkForUpdate()
        result.onSuccess { info ->
          prefsRepo.setLastUpdateCheckAt(System.currentTimeMillis())
          if (info.hasUpdate) {
            _availableUpdate.value = info
            _updateCheckStatus.value = UpdateCheckStatus.Available(info)
            liveBus.log(LogLevel.INFO, "New GitHub release found: v${info.latestVersion}")
            if (showDialogIfAvailable && (isManual || info.latestVersion != currentPrefs.skippedUpdateVersion)) {
              _showUpdateDialog.value = true
            }
          } else {
            _availableUpdate.value = null
            if (isManual) {
              _updateCheckStatus.value =
                UpdateCheckStatus.UpToDate(
                  currentVersion = info.currentVersion,
                  latestVersion = info.latestVersion,
                )
              showToast(localizedCtx.getString(R.string.update_already_latest, "v${info.currentVersion}"))
            } else {
              _updateCheckStatus.value = UpdateCheckStatus.Idle
            }
          }
        }.onFailure { err ->
          val detail = err.message?.take(120).orEmpty().ifBlank { "network error" }
          liveBus.log(LogLevel.WARNING, "Update check failed: $detail")
          if (isManual) {
            _updateCheckStatus.value = UpdateCheckStatus.Error(detail)
            showToast(localizedCtx.getString(R.string.update_check_failed))
          }
        }
      } finally {
        _isCheckingUpdate.value = false
      }
    }
  }

  fun openUpdateDialog() {
    if (_availableUpdate.value != null) {
      _showUpdateDialog.value = true
    } else {
      checkForUpdates(isManual = true)
    }
  }

  fun dismissUpdateDialog() {
    _showUpdateDialog.value = false
  }

  fun skipUpdateVersion(version: String) {
    _showUpdateDialog.value = false
    viewModelScope.launch {
      prefsRepo.setSkippedUpdateVersion(version)
    }
  }

  fun downloadUpdateApk(info: AppUpdateInfo) {
    _showUpdateDialog.value = false
    val url = info.apkDownloadUrl ?: info.releasePageUrl
    val outcome =
      GitHubUpdateChecker.startDownloadWithOutcome(
        context = appContext,
        downloadUrl = url,
        fileName = info.apkFileName,
        versionLabel = info.latestVersion,
      )
    val localizedCtx = LocaleHelper.wrapContext(appContext, preferences.value.language)
    when (outcome) {
      DownloadLaunchOutcome.DOWNLOAD_MANAGER -> {
        showToast(localizedCtx.getString(R.string.update_downloading_toast, info.latestVersion))
      }
      DownloadLaunchOutcome.BROWSER -> {
        showToast(localizedCtx.getString(R.string.update_opened_browser_toast))
      }
      DownloadLaunchOutcome.FAILED -> {
        showToast(localizedCtx.getString(R.string.update_check_failed))
      }
    }
    liveBus.log(LogLevel.INFO, "Update launch ($outcome) for v${info.latestVersion}: $url")
  }

  class Factory(private val app: NexoDlApp) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return NexoViewModel(
        appContext = app.applicationContext,
        repository = app.repository,
        prefsRepo = app.preferences,
        extractorRegistry = app.extractorRegistry,
        downloadEngine = app.downloadEngine,
        storageHelper = app.storageHelper,
        liveBus = app.liveBus,
        updateChecker = app.updateChecker,
      ) as T
    }
  }
}
