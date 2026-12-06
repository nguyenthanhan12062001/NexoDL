package com.example

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.DownloadStatus
import com.example.data.local.DownloadedMediaEntity
import com.example.data.local.SavedChannelEntity
import com.example.ui.LocaleHelper
import com.example.ui.MainTab
import com.example.ui.NexoViewModel
import com.example.ui.components.AdvancedSettingsSheet
import com.example.ui.components.BatchQualityPickerSheet
import com.example.ui.components.CaptchaVerificationDialog
import com.example.ui.components.ChannelRulesSheet
import com.example.ui.components.FeatureDiscoverySpotlight
import com.example.ui.components.FirstLaunchOnboardingOverlay
import com.example.ui.components.LiveActivityDock
import com.example.ui.components.LiveLogBottomSheet
import com.example.ui.components.UpdateAvailableDialog
import com.example.ui.components.VideoQualityPickerSheet
import com.example.update.GitHubUpdateChecker
import com.example.update.UpdateNotificationHelper
import com.example.ui.screens.ChannelsScreen
import com.example.ui.screens.DownloadsScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.ScannerScreen
import com.example.ui.screens.StorageManagerScreen
import com.example.ui.screens.VideoPlayerScreen
import com.example.ui.theme.NexoDLTheme
import com.example.ui.theme.NexoTheme

class MainActivity : ComponentActivity() {

  private val viewModel: NexoViewModel by viewModels {
    NexoViewModel.Factory(application as NexoDlApp)
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    handleShareIntent(intent)

    setContent {
      val prefs by viewModel.preferences.collectAsStateWithLifecycle()
      val localizedContext = remember(prefs.language) {
        LocaleHelper.wrapContext(this@MainActivity, prefs.language)
      }

      CompositionLocalProvider(
        LocalContext provides localizedContext,
        LocalConfiguration provides localizedContext.resources.configuration,
        androidx.activity.compose.LocalActivityResultRegistryOwner provides this@MainActivity,
        androidx.activity.compose.LocalOnBackPressedDispatcherOwner provides this@MainActivity,
      ) {
        NexoDLTheme(themeMode = prefs.themeMode) {
          NexoRootContent(viewModel = viewModel)
        }
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    handleShareIntent(intent)
  }

  private fun handleShareIntent(intent: Intent?) {
    if (intent == null) return
    if (intent.getBooleanExtra(UpdateNotificationHelper.EXTRA_OPEN_UPDATE_DIALOG, false)) {
      viewModel.openUpdateDialog()
      return
    }
    val rawCandidate =
      when (intent.action) {
        Intent.ACTION_SEND -> {
          val text = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
          val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty()
          listOf(text, subject).firstOrNull { it.isNotBlank() }.orEmpty()
        }
        Intent.ACTION_VIEW -> intent.dataString.orEmpty()
        else -> ""
      }
    if (rawCandidate.isNotBlank()) {
      viewModel.handleSharedLink(rawCandidate)
    }
  }
}

@Composable
private fun NexoRootContent(viewModel: NexoViewModel) {
  val colors = NexoTheme.colors
  val context = LocalContext.current

  val activeTab by viewModel.activeTab.collectAsStateWithLifecycle()
  val scannerState by viewModel.scannerState.collectAsStateWithLifecycle()
  val prefs by viewModel.preferences.collectAsStateWithLifecycle()
  val tasks by viewModel.downloadTasks.collectAsStateWithLifecycle()
  val downloadFilter by viewModel.downloadFilter.collectAsStateWithLifecycle()
  val downloadSortOrder by viewModel.downloadSortOrder.collectAsStateWithLifecycle()
  val downloadedMedia by viewModel.downloadedMedia.collectAsStateWithLifecycle()
  val savedChannels by viewModel.savedChannels.collectAsStateWithLifecycle()
  val downloadedMediaKeys by viewModel.downloadedMediaKeys.collectAsStateWithLifecycle()
  val liveBanner by viewModel.liveBanner.collectAsStateWithLifecycle()
  val liveLogs by viewModel.liveLogs.collectAsStateWithLifecycle()
  val captchaPrompt by viewModel.captchaPrompt.collectAsStateWithLifecycle()
  val storageOverview by viewModel.storageOverview.collectAsStateWithLifecycle()
  val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()
  val clipboardSuggestion by viewModel.clipboardSuggestion.collectAsStateWithLifecycle()
  val availableUpdate by viewModel.availableUpdate.collectAsStateWithLifecycle()
  val showUpdateDialog by viewModel.showUpdateDialog.collectAsStateWithLifecycle()
  val isCheckingUpdate by viewModel.isCheckingUpdate.collectAsStateWithLifecycle()
  val updateCheckStatus by viewModel.updateCheckStatus.collectAsStateWithLifecycle()

  val lifecycleOwner = LocalLifecycleOwner.current
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        runCatching {
          val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
          if (cm?.hasPrimaryClip() == true) {
            val clipText = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
            if (clipText.isNotBlank()) {
              viewModel.onClipboardTextObserved(clipText)
            }
          }
        }
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  var showLogSheet by rememberSaveable { mutableStateOf(false) }
  var showSettingsSheet by rememberSaveable { mutableStateOf(false) }
  var editingChannelRules by remember { mutableStateOf<SavedChannelEntity?>(null) }
  var showStorageManager by rememberSaveable { mutableStateOf(false) }
  var playerPlaylist by remember { mutableStateOf<Pair<List<DownloadedMediaEntity>, Int>?>(null) }

  var searchBounds by remember { mutableStateOf<Rect?>(null) }
  var bottomNavBounds by remember { mutableStateOf<Rect?>(null) }

  val snackbarHostState = remember { SnackbarHostState() }
  LaunchedEffect(toastMessage) {
    toastMessage?.let {
      snackbarHostState.showSnackbar(it)
      viewModel.clearToast()
    }
  }

  // Request POST_NOTIFICATIONS cleanly on Android 13+ when starting downloads
  val notifPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
  val folderPickerLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
      if (uri != null) {
        viewModel.setCustomDownloadFolder(uri)
      }
    }
  val requestNotifIfNeeded: () -> Unit = {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      val granted =
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
          PackageManager.PERMISSION_GRANTED
      if (!granted) {
        notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
      }
    }
  }

  Box(modifier = Modifier.fillMaxSize()) {
    Scaffold(
      containerColor = colors.background,
      contentWindowInsets = WindowInsets(0, 0, 0, 0),
      snackbarHost = { SnackbarHost(snackbarHostState) },
      bottomBar = {
        Column(modifier = Modifier.navigationBarsPadding()) {
          LiveActivityDock(
            banner = liveBanner,
            onOpenLog = { showLogSheet = true },
            onStop = viewModel::stopScanOrDownload,
            onRetry = {
              if (tasks.any { it.status == DownloadStatus.FAILED }) {
                viewModel.retryAllFailed()
              } else {
                viewModel.startScan(resumeCursor = scannerState.lastResumeCursor)
              }
            },
          )

          val activeQueueCount =
            tasks.count { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED }

          NavigationBar(
            containerColor = colors.surface,
            modifier = Modifier.onGloballyPositioned { bottomNavBounds = it.boundsInRoot() },
          ) {
            val navItems =
              listOf(
                Triple(MainTab.SCAN, R.string.nav_scan, Icons.Rounded.Search),
                Triple(MainTab.DOWNLOADS, R.string.nav_downloads, Icons.Rounded.Download),
                Triple(MainTab.LIBRARY, R.string.nav_library, Icons.Rounded.VideoLibrary),
                Triple(MainTab.CHANNELS, R.string.nav_channels, Icons.Rounded.Bookmark),
              )
            navItems.forEach { (tab, labelRes, icon) ->
              val selected = activeTab == tab
              NavigationBarItem(
                selected = selected,
                onClick = { viewModel.selectTab(tab) },
                icon = {
                  if (tab == MainTab.DOWNLOADS && activeQueueCount > 0) {
                    BadgedBox(badge = { Badge { Text("$activeQueueCount") } }) {
                      Icon(icon, contentDescription = stringResource(labelRes))
                    }
                  } else if (tab == MainTab.CHANNELS && availableUpdate != null) {
                    BadgedBox(badge = { Badge() }) {
                      Icon(icon, contentDescription = stringResource(labelRes))
                    }
                  } else {
                    Icon(icon, contentDescription = stringResource(labelRes))
                  }
                },
                label = { Text(stringResource(labelRes), maxLines = 1) },
                colors =
                  NavigationBarItemDefaults.colors(
                    selectedIconColor = colors.primaryGlow,
                    selectedTextColor = colors.primaryGlow,
                    indicatorColor = colors.primary.copy(alpha = 0.18f),
                    unselectedIconColor = colors.textMuted,
                    unselectedTextColor = colors.textMuted,
                  ),
                modifier = Modifier.testTag("nav_tab_${tab.route}"),
              )
            }
          }
        }
      },
    ) { innerPadding ->
      Box(modifier = Modifier.fillMaxSize().padding(innerPadding).statusBarsPadding()) {
        when (activeTab) {
          MainTab.SCAN -> {
            val currentChannelSaved =
              scannerState.profile?.let { prof ->
                savedChannels.any { it.id == "${prof.platform.id}:${prof.handle}" }
              } ?: false

            ScannerScreen(
              state = scannerState,
              viewMode = prefs.viewLayoutMode,
              downloadedIds = downloadedMediaKeys,
              isChannelSaved = currentChannelSaved,
              defaultQualityPreset = prefs.qualityPreset,
              clipboardSuggestion = clipboardSuggestion,
              onAcceptClipboard = { viewModel.acceptClipboardSuggestion(autoScan = true) },
              onDismissClipboard = viewModel::dismissClipboardSuggestion,
              onSelectPlatform = viewModel::selectPlatform,
              onInputChange = viewModel::updateInputText,
              onScanModeChange = viewModel::setScanMode,
              onStartScan = { viewModel.startScan() },
              onToggleSelect = viewModel::toggleVideoSelection,
              onSelectAll = viewModel::selectAllScanned,
              onClearSelection = viewModel::clearScannedSelection,
              onSkipDownloaded = viewModel::skipAlreadyDownloaded,
              onSelectLatest30 = viewModel::selectLatest30New,
              onCycleViewMode = viewModel::cycleViewMode,
              onSaveChannel = viewModel::saveCurrentChannel,
              onOpenChannelRules = {
                scannerState.profile?.let { prof ->
                  val existing =
                    savedChannels.firstOrNull { it.id == "${prof.platform.id}:${prof.handle}" }
                  if (existing != null) {
                    editingChannelRules = existing
                  } else {
                    viewModel.saveCurrentChannel()
                    editingChannelRules =
                      SavedChannelEntity(
                        id = "${prof.platform.id}:${prof.handle}",
                        platformId = prof.platform.id,
                        channelHandle = prof.handle,
                        displayName = prof.displayName,
                        avatarUrl = prof.avatarUrl,
                        followerCount = prof.followerCount,
                        totalVideoCount = scannerState.videos.size,
                        lastScannedAt = System.currentTimeMillis(),
                        verified = prof.verified,
                      )
                  }
                }
              },
              onOpenQualityPicker = viewModel::openQualityPicker,
              onOpenBatchQualitySheet = viewModel::openBatchQualitySheet,
              onDownloadSelected = {
                requestNotifIfNeeded()
                viewModel.enqueueSelectedVideos()
              },
              onOpenSettings = { showSettingsSheet = true },
              onReportSearchBounds = { searchBounds = it },
            )
          }

          MainTab.DOWNLOADS -> {
            DownloadsScreen(
              tasks = tasks,
              activeFilter = downloadFilter,
              sortOrder = downloadSortOrder,
              onSelectFilter = viewModel::setDownloadFilter,
              onSelectSortOrder = viewModel::setDownloadSortOrder,
              onPauseAll = viewModel::pauseAllDownloads,
              onResumeAll = {
                requestNotifIfNeeded()
                viewModel.resumeAllDownloads()
              },
              onRetryFailed = {
                requestNotifIfNeeded()
                viewModel.retryAllFailed()
              },
              onClearDone = viewModel::clearCompletedTasks,
              onClearFailed = viewModel::clearFailedTasks,
              onPauseTask = viewModel::pauseTask,
              onResumeOrRetryTask = { id ->
                requestNotifIfNeeded()
                viewModel.resumeOrRetryTask(id)
              },
              onDeleteTask = viewModel::deleteTask,
              onMoveToTop = viewModel::moveTaskToTop,
              onReorderQueued = viewModel::reorderQueuedTasks,
              onOpenCompleted = { task ->
                val matchIdx =
                  downloadedMedia.indexOfFirst {
                    it.platformId == task.platformId && it.externalId == task.externalId
                  }
                if (matchIdx >= 0) {
                  playerPlaylist = downloadedMedia to matchIdx
                } else {
                  viewModel.showToast(context.getString(R.string.dl_media_not_found))
                }
              },
            )
          }

          MainTab.LIBRARY -> {
            LibraryScreen(
              mediaItems = downloadedMedia,
              onOpenPlayer = { list, idx -> playerPlaylist = list to idx },
              onOpenStorageManager = { showStorageManager = true },
              onMoveToAlbum = viewModel::moveMediaToAlbum,
              onDeleteMedia = viewModel::deleteMediaFiles,
            )
          }

          MainTab.CHANNELS -> {
            val syncStartedMsg = stringResource(R.string.ch_sync_triggered)
            ChannelsScreen(
              channels = savedChannels,
              autoSyncFrequency = prefs.autoSyncFrequency,
              lastBackgroundSyncAt = prefs.lastBackgroundSyncAt,
              onSyncAllNow = {
                requestNotifIfNeeded()
                viewModel.syncAllChannelsNow(syncStartedMsg)
              },
              onCheckNew = { ch ->
                requestNotifIfNeeded()
                viewModel.checkNewForChannel(ch)
              },
              onEditRules = { editingChannelRules = it },
              onDeleteChannel = viewModel::deleteChannel,
              onOpenSettings = { showSettingsSheet = true },
              onReplayOnboarding = viewModel::replayTutorial,
              availableUpdate = availableUpdate,
              isCheckingUpdate = isCheckingUpdate,
              updateCheckStatus = updateCheckStatus,
              onCheckUpdatesNow = { viewModel.checkForUpdates(isManual = true) },
              onOpenUpdateDialog = viewModel::openUpdateDialog,
              onOpenReleasesPage = {
                GitHubUpdateChecker.openBrowser(context, GitHubUpdateChecker.RELEASES_URL)
              },
            )
          }
        }
      }
    }

    if (showStorageManager) {
      StorageManagerScreen(
        overview = storageOverview,
        mediaItems = downloadedMedia,
        onCleanDuplicates = viewModel::cleanDuplicates,
        onDeleteSelected = viewModel::deleteMediaFiles,
        onBack = { showStorageManager = false },
      )
    }

    playerPlaylist?.let { (list, startIdx) ->
      VideoPlayerScreen(
        playlist = list,
        initialIndex = startIdx,
        isFilePresent = viewModel::isMediaFilePresent,
        onDeleteItem = { item -> viewModel.deleteMediaFiles(listOf(item)) },
        onClose = { playerPlaylist = null },
      )
    }

    if (showLogSheet) {
      LiveLogBottomSheet(
        logs = liveLogs,
        onDismiss = { showLogSheet = false },
        onClear = viewModel::clearLogs,
        onCopyAll = { msg -> viewModel.showToast(msg) },
        exportText = viewModel::exportLogs,
      )
    }

    if (showSettingsSheet) {
      AdvancedSettingsSheet(
        prefs = prefs,
        onDismiss = { showSettingsSheet = false },
        onConcurrentChange = viewModel::setConcurrentDownloads,
        onDelayChange = viewModel::setScanDelayMs,
        onPreferHdChange = viewModel::setPreferHd,
        onQualityPresetChange = viewModel::setQualityPreset,
        onSaveMp3Change = viewModel::setSaveAudioMp3,
        onFolderOrgChange = viewModel::setFolderOrganization,
        onLanguageChange = viewModel::setLanguage,
        onAutoSyncFrequencyChange = viewModel::setAutoSyncFrequency,
        onAutoSyncWifiOnlyChange = viewModel::setAutoSyncWifiOnly,
        onThemeModeChange = viewModel::setThemeMode,
        onSkipDuplicatesChange = viewModel::setSkipDuplicates,
        onAutoCheckUpdatesChange = { enabled ->
          if (enabled) requestNotifIfNeeded()
          viewModel.setAutoCheckUpdates(enabled)
        },
        onCheckUpdatesNow = { viewModel.checkForUpdates(isManual = true) },
        isCheckingUpdate = isCheckingUpdate,
        availableUpdate = availableUpdate,
        updateCheckStatus = updateCheckStatus,
        onOpenUpdateDialog = viewModel::openUpdateDialog,
        onPickDownloadFolder = { folderPickerLauncher.launch(null) },
        onResetDownloadFolder = viewModel::resetCustomDownloadFolder,
      )
    }

    editingChannelRules?.let { channel ->
      ChannelRulesSheet(
        channel = channel,
        onDismiss = { editingChannelRules = null },
        onSave = viewModel::updateChannelRules,
      )
    }

    scannerState.activeQualitySheetPostId?.let { activePostId ->
      scannerState.videos.firstOrNull { it.externalId == activePostId }?.let { activePost ->
        VideoQualityPickerSheet(
          post = activePost,
          currentSelection = scannerState.selectedQualityByPostId[activePostId],
          defaultPreset = prefs.qualityPreset,
          isProbing = scannerState.probingQualityPostIds.contains(activePostId),
          onDismiss = viewModel::dismissQualityPicker,
          onUnlockNativeQualities = { viewModel.unlockNativeQualitiesInBrowser(activePost) },
          onApplyQuality = { option -> viewModel.selectPostQuality(activePostId, option) },
          onDownloadNow = { option ->
            requestNotifIfNeeded()
            viewModel.downloadSinglePostWithQuality(activePost, option)
          },
        )
      }
    }

    if (scannerState.showBatchQualitySheet) {
      val selectedPosts = scannerState.videos.filter { scannerState.selectedIds.contains(it.externalId) }
      BatchQualityPickerSheet(
        selectedPosts = selectedPosts,
        activePreset = prefs.qualityPreset,
        selectedQualityByPostId = scannerState.selectedQualityByPostId,
        onSelectPreset = viewModel::applyBatchQualityPreset,
        onEditPostQuality = { post ->
          viewModel.dismissBatchQualitySheet()
          viewModel.openQualityPicker(post)
        },
        onResetCustomQualities = viewModel::resetCustomQualitiesForSelected,
        onDownloadAll = {
          requestNotifIfNeeded()
          viewModel.dismissBatchQualitySheet()
          viewModel.enqueueSelectedVideos()
        },
        onDismiss = viewModel::dismissBatchQualitySheet,
      )
    }

    CaptchaVerificationDialog(
      prompt = captchaPrompt,
      onVerified = viewModel::onCaptchaVerified,
      onDismiss = viewModel::dismissCaptcha,
    )

    if (showUpdateDialog) {
      availableUpdate?.let { info ->
        UpdateAvailableDialog(
          updateInfo = info,
          onDismiss = viewModel::dismissUpdateDialog,
          onSkipVersion = { viewModel.skipUpdateVersion(info.latestVersion) },
          onDownloadApk = { viewModel.downloadUpdateApk(info) },
          onViewOnGitHub = {
            viewModel.dismissUpdateDialog()
            GitHubUpdateChecker.openBrowser(context, info.releasePageUrl)
          },
        )
      }
    }

    // First-Launch Onboarding -> Feature Discovery Flow
    if (!prefs.hasCompletedOnboarding) {
      FirstLaunchOnboardingOverlay(
        onCompleteOverview = viewModel::completeOnboarding,
        onSkipAll = {
          viewModel.completeOnboarding()
          viewModel.completeDiscovery()
        },
      )
    } else if (!prefs.hasCompletedDiscovery) {
      FeatureDiscoverySpotlight(
        searchBoxBounds = searchBounds,
        bottomNavBounds = bottomNavBounds,
        onStepChanged = { step ->
          when (step) {
            0 -> viewModel.selectTab(MainTab.SCAN)
            1 -> viewModel.selectTab(MainTab.DOWNLOADS)
            2 -> viewModel.selectTab(MainTab.LIBRARY)
            3 -> viewModel.selectTab(MainTab.CHANNELS)
          }
        },
        onFinish = {
          viewModel.selectTab(MainTab.SCAN)
          viewModel.completeDiscovery()
        },
      )
    }
  }
}
