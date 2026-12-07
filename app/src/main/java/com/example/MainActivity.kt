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
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import com.example.ui.components.BatchQualityPickerSheet
import com.example.ui.components.CaptchaVerificationDialog
import com.example.ui.components.ChannelRulesSheet
import com.example.ui.components.FeatureDiscoverySpotlight
import com.example.ui.components.FirstLaunchOnboardingOverlay
import com.example.ui.components.LiveActivityDock
import com.example.ui.components.LiveLogBottomSheet
import com.example.ui.components.UpdateAvailableDialog
import com.example.ui.components.VideoQualityPickerSheet
import com.example.ui.screens.DownloadsScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.SavedChannelsScreen
import com.example.ui.screens.ScannerScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.StorageManagerScreen
import com.example.ui.screens.VideoPlayerScreen
import com.example.ui.theme.NexoDLTheme
import com.example.ui.theme.NexoSpacing
import com.example.ui.theme.NexoTheme
import com.example.update.GitHubUpdateChecker
import com.example.update.UpdateNotificationHelper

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
  val showDownloadsScreen by viewModel.showDownloadsScreen.collectAsStateWithLifecycle()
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
  var showSavedChannels by rememberSaveable { mutableStateOf(false) }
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

  val activeQueueCount =
    tasks.count {
      it.status == DownloadStatus.DOWNLOADING ||
        it.status == DownloadStatus.QUEUED ||
        it.status == DownloadStatus.WAITING_NETWORK ||
        it.status == DownloadStatus.VERIFYING
    }

  Box(modifier = Modifier.fillMaxSize()) {
    Scaffold(
      containerColor = colors.background,
      contentWindowInsets = WindowInsets(0, 0, 0, 0),
      snackbarHost = { SnackbarHost(snackbarHostState) },
      bottomBar = {
        Column(
          modifier =
            Modifier
              .fillMaxWidth()
              .navigationBarsPadding()
              .padding(horizontal = NexoSpacing.md)
              .padding(bottom = 10.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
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
            onDismiss = viewModel::dismissLiveBanner,
          )

          SwissFloatingCapsuleDock(
            activeTab = activeTab,
            hasAvailableUpdate = availableUpdate != null,
            onSelectTab = { tab ->
              showSavedChannels = false
              viewModel.selectTab(tab)
            },
            modifier = Modifier.onGloballyPositioned { bottomNavBounds = it.boundsInRoot() },
          )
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
              activeQueueCount = activeQueueCount,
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
              onOpenDownloads = viewModel::openDownloadsScreen,
              onDismissError = viewModel::clearScanError,
              onReportSearchBounds = { searchBounds = it },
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

          MainTab.SETTINGS -> {
            val syncStartedMsg = stringResource(R.string.ch_sync_triggered)
            SettingsScreen(
              prefs = prefs,
              channels = savedChannels,
              onOpenSavedChannels = { showSavedChannels = true },
              onSyncAllChannelsNow = {
                requestNotifIfNeeded()
                viewModel.syncAllChannelsNow(syncStartedMsg)
              },
              onConcurrentChange = viewModel::setConcurrentDownloads,
              onDelayChange = viewModel::setScanDelayMs,
              onQualityPresetChange = viewModel::setQualityPreset,
              onSaveMp3Change = viewModel::setSaveAudioMp3,
              onSkipDuplicatesChange = viewModel::setSkipDuplicates,
              onPickDownloadFolder = { folderPickerLauncher.launch(null) },
              onResetDownloadFolder = viewModel::resetCustomDownloadFolder,
              onFolderOrgChange = viewModel::setFolderOrganization,
              onAutoSyncFrequencyChange = viewModel::setAutoSyncFrequency,
              onAutoSyncWifiOnlyChange = viewModel::setAutoSyncWifiOnly,
              onThemeModeChange = viewModel::setThemeMode,
              onLanguageChange = viewModel::setLanguage,
              onAutoCheckUpdatesChange = { enabled ->
                if (enabled) requestNotifIfNeeded()
                viewModel.setAutoCheckUpdates(enabled)
              },
              onCheckUpdatesNow = { viewModel.checkForUpdates(isManual = true) },
              isCheckingUpdate = isCheckingUpdate,
              availableUpdate = availableUpdate,
              updateCheckStatus = updateCheckStatus,
              onOpenUpdateDialog = viewModel::openUpdateDialog,
              onOpenReleasesPage = {
                GitHubUpdateChecker.openBrowser(context, GitHubUpdateChecker.RELEASES_URL)
              },
              onReplayOnboarding = viewModel::replayTutorial,
            )
          }
        }
      }
    }

    if (showSavedChannels) {
      val syncStartedMsg = stringResource(R.string.ch_sync_triggered)
      Box(
        modifier =
          Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
      ) {
        SavedChannelsScreen(
          channels = savedChannels,
          autoSyncFrequency = prefs.autoSyncFrequency,
          lastBackgroundSyncAt = prefs.lastBackgroundSyncAt,
          onSyncAllNow = {
            requestNotifIfNeeded()
            viewModel.syncAllChannelsNow(syncStartedMsg)
          },
          onCheckNew = { ch ->
            showSavedChannels = false
            requestNotifIfNeeded()
            viewModel.checkNewForChannel(ch)
          },
          onEditRules = { editingChannelRules = it },
          onDeleteChannel = viewModel::deleteChannel,
          onBack = { showSavedChannels = false },
        )
      }
    }

    if (showDownloadsScreen) {
      Box(
        modifier =
          Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
      ) {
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
          onBack = viewModel::closeDownloadsScreen,
        )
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
          preferUniversalCodec = scannerState.preferUniversalCodec,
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
        activeBucketKey = scannerState.activeBatchBucketKey,
        probingCount = scannerState.probingQualityPostIds.count { scannerState.selectedIds.contains(it) },
        preferUniversalCodec = scannerState.preferUniversalCodec,
        onTogglePreferUniversalCodec = viewModel::setPreferUniversalCodec,
        onApplyDynamicBucket = viewModel::applyDynamicBucketToSelected,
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
          showSavedChannels = false
          when (step) {
            0, 1 -> viewModel.selectTab(MainTab.SCAN)
            2 -> viewModel.selectTab(MainTab.LIBRARY)
            3 -> viewModel.selectTab(MainTab.SETTINGS)
          }
        },
        onFinish = {
          showSavedChannels = false
          viewModel.selectTab(MainTab.SCAN)
          viewModel.completeDiscovery()
        },
      )
    }
  }
}

@Composable
private fun SwissFloatingCapsuleDock(
  activeTab: MainTab,
  hasAvailableUpdate: Boolean,
  onSelectTab: (MainTab) -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = NexoTheme.colors
  val navItems =
    listOf(
      Triple(MainTab.SCAN, R.string.nav_scan, Icons.Rounded.Search),
      Triple(MainTab.LIBRARY, R.string.nav_library, Icons.Rounded.VideoLibrary),
      Triple(MainTab.SETTINGS, R.string.nav_settings, Icons.Rounded.Settings),
    )

  Surface(
    shape = RoundedCornerShape(999.dp),
    color = colors.surfaceElevated,
    border = BorderStroke(1.dp, colors.borderSubtle),
    shadowElevation = 6.dp,
    modifier = modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(5.dp),
      horizontalArrangement = Arrangement.spacedBy(4.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      navItems.forEach { (tab, labelRes, icon) ->
        val selected = activeTab == tab
        val pillColor by
          animateColorAsState(
            targetValue = if (selected) colors.primary else Color.Transparent,
            label = "capsule_pill_${tab.route}",
          )
        val contentColor by
          animateColorAsState(
            targetValue = if (selected) colors.onPrimary else colors.textMuted,
            label = "capsule_content_${tab.route}",
          )

        Surface(
          onClick = { onSelectTab(tab) },
          shape = RoundedCornerShape(999.dp),
          color = pillColor,
          modifier =
            Modifier
              .weight(1f)
              .minimumInteractiveComponentSize()
              .testTag("nav_tab_${tab.route}"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Box {
              Icon(
                imageVector = icon,
                contentDescription = stringResource(labelRes),
                tint = contentColor,
                modifier = Modifier.size(18.dp),
              )
              if (tab == MainTab.SETTINGS && hasAvailableUpdate) {
                Box(
                  modifier =
                    Modifier
                      .align(Alignment.TopEnd)
                      .size(7.dp)
                      .background(if (selected) Color.White else colors.primary, CircleShape)
                )
              }
            }
            Text(
              text = stringResource(labelRes),
              style = MaterialTheme.typography.labelMedium,
              fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
              color = contentColor,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    }
  }
}
