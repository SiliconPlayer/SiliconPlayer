package com.flopster101.siliconplayer.ui.xml.shell

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.ResultReceiver
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import com.flopster101.siliconplayer.samePath
import com.flopster101.siliconplayer.CorePlaybackSession
import com.flopster101.siliconplayer.RepeatMode
import com.flopster101.siliconplayer.cycleRepeatModeValue
import com.flopster101.siliconplayer.effectiveTitle
import com.flopster101.siliconplayer.resolvePlaylistEntryLocalFile
import com.flopster101.siliconplayer.REMOTE_SOURCE_CACHE_DIR
import com.flopster101.siliconplayer.data.findExistingCachedFileForSource
import com.flopster101.siliconplayer.AppDefaults
import com.flopster101.siliconplayer.BrowserNameSortMode
import com.flopster101.siliconplayer.FilePreviewKind
import com.flopster101.siliconplayer.data.FileItem
import com.flopster101.siliconplayer.data.FileRepository
import com.flopster101.siliconplayer.data.ensureArchiveMounted
import com.flopster101.siliconplayer.data.readZipEntrySizesForDirectory
import com.flopster101.siliconplayer.ui.screens.browserPreviewKindForName
import com.flopster101.siliconplayer.ui.screens.buildFolderSummary
import com.flopster101.siliconplayer.ui.screens.matchesBrowserSearchQuery
import com.flopster101.siliconplayer.AppPreferenceKeys
import com.flopster101.siliconplayer.checkStoragePermission
import com.flopster101.siliconplayer.openAllFilesAccessSettings
import com.flopster101.siliconplayer.storageRuntimePermissionsForCurrentApi
import com.flopster101.siliconplayer.DecoderArtworkHint
import com.flopster101.siliconplayer.DomainStoreDirs
import com.flopster101.siliconplayer.HomePinnedEntry
import com.flopster101.siliconplayer.MainActivity
import com.flopster101.siliconplayer.MainView
import com.flopster101.siliconplayer.NativeBridge
import com.flopster101.siliconplayer.PINNED_HOME_ENTRIES_LIMIT
import com.flopster101.siliconplayer.PlaylistTrackEntry
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.RECENT_FILES_LIMIT_DEFAULT
import com.flopster101.siliconplayer.buildUpdatedRecentPlayedTracks
import com.flopster101.siliconplayer.RECENT_FOLDERS_LIMIT_DEFAULT
import com.flopster101.siliconplayer.RecentPathEntry
import com.flopster101.siliconplayer.StoredPlaylist
import com.flopster101.siliconplayer.ThemeMode
import com.flopster101.siliconplayer.VisualizationMode
import com.flopster101.siliconplayer.buildDecoderExtensionArtworkHintMap
import com.flopster101.siliconplayer.databinding.ActivityMainShellBinding
import com.flopster101.siliconplayer.ensureRecentArtworkThumbnailCached
import com.flopster101.siliconplayer.formatByteCount
import com.flopster101.siliconplayer.inferredDisplayTitleForName
import com.flopster101.siliconplayer.inferredPrimaryExtensionForName
import com.flopster101.siliconplayer.isSupportedPlaylistFileName
import com.flopster101.siliconplayer.parseHttpSourceSpecFromInput
import com.flopster101.siliconplayer.parseSmbSourceSpecFromInput
import com.flopster101.siliconplayer.placeholderArtworkDrawableResIdForFile
import com.flopster101.siliconplayer.platform.corePreferences
import com.flopster101.siliconplayer.readPinnedHomeEntries
import com.flopster101.siliconplayer.readPlaylistLibraryState
import com.flopster101.siliconplayer.readRecentEntries
import com.flopster101.siliconplayer.resolveDecoderArtworkHintForFileName
import com.flopster101.siliconplayer.ui.xml.browser.BrowserEntryKind
import com.flopster101.siliconplayer.ui.xml.browser.BrowserEntryUiItem
import com.flopster101.siliconplayer.ui.xml.browser.BrowserTransitionDirection
import com.flopster101.siliconplayer.ui.xml.browser.FileBrowserXmlFragment
import com.flopster101.siliconplayer.ui.xml.browser.NetworkBrowserXmlFragment
import com.flopster101.siliconplayer.ui.xml.dialogs.AudioEffectsXmlDialog
import com.flopster101.siliconplayer.ui.xml.dialogs.AudioEffectsXmlState
import com.flopster101.siliconplayer.ui.xml.dialogs.AudioExportXmlDialog
import com.flopster101.siliconplayer.ui.xml.dialogs.AudioExportXmlDialogHandle
import com.flopster101.siliconplayer.ui.xml.dialogs.AudioExportRequest
import com.flopster101.siliconplayer.export.AudioExportCodec
import com.flopster101.siliconplayer.export.AudioExportContainer
import com.flopster101.siliconplayer.export.AudioExportDialogSource
import com.flopster101.siliconplayer.export.AudioExportEncoder
import com.flopster101.siliconplayer.export.AudioExportFfmpegMode
import com.flopster101.siliconplayer.export.AudioExportLoopType
import com.flopster101.siliconplayer.export.AudioExportRenderOptions
import com.flopster101.siliconplayer.export.AudioExportRepeatMode
import com.flopster101.siliconplayer.export.AudioExportSampleFormat
import com.flopster101.siliconplayer.export.AudioExportUiRequest
import com.flopster101.siliconplayer.export.AndroidAudioExportService
import com.flopster101.siliconplayer.ui.xml.dialogs.ChannelControlsXmlDialog
import com.flopster101.siliconplayer.ui.xml.dialogs.ChannelToggleState
import com.flopster101.siliconplayer.ui.xml.dialogs.DirectoryTreeXmlSheet
import com.flopster101.siliconplayer.ui.xml.dialogs.PlayWithCoreOption
import com.flopster101.siliconplayer.ui.xml.dialogs.PlayWithXmlDialog
import com.flopster101.siliconplayer.ui.xml.dialogs.PlaylistChoiceItem
import com.flopster101.siliconplayer.ui.xml.dialogs.PlaylistXmlDialogs
import com.flopster101.siliconplayer.ui.xml.dialogs.TrackInfoXmlDialog
import com.flopster101.siliconplayer.ui.xml.dialogs.UrlOrPathXmlDialog
import com.flopster101.siliconplayer.ui.xml.dialogs.VisualizationPickerXmlDialogs
import com.flopster101.siliconplayer.ui.xml.home.HomeXmlFragment
import com.flopster101.siliconplayer.ui.xml.library.LibraryXmlFragment
import com.flopster101.siliconplayer.ui.xml.player.PlayerViewController
import com.flopster101.siliconplayer.ui.xml.settings.SettingsHostXmlFragment
import com.flopster101.siliconplayer.ui.xml.theme.SiliconXmlThemeManager
import com.flopster101.siliconplayer.writePinnedHomeEntries
import com.flopster101.siliconplayer.writePlaylistLibraryState
import com.flopster101.siliconplayer.writeRecentEntries
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

private data class XmlArchiveMountInfo(
    val mountRootPath: String,
    val archiveFile: File,
    val returnTargetPath: String
)

class MainXmlShellHost(
    private val activity: AppCompatActivity,
    private val playerCallbacks: PlayerViewController.Callbacks? = null,
    private val miniPlayerCallbacks: MiniPlayerViewController.Callbacks? = null
) {
    private val binding: ActivityMainShellBinding =
        ActivityMainShellBinding.inflate(activity.layoutInflater)

    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newSingleThreadExecutor()
    private var activeView: MainView = MainView.Home
    private var previousNonSettingsView: MainView = MainView.Home
    private var isPlayerExpanded: Boolean = false
    private var lastBottomInsetPx: Int = 0

    private var currentBrowserDir: File = Environment.getExternalStorageDirectory()
    private var currentBrowserSearch: String = ""
    private val folderSummaryCache = HashMap<String, String>()
    private var browserLoadGeneration: Int = 0
    private var currentBrowserListingDir: String? = null
    private var currentBrowserListing: List<FileItem> = emptyList()
    private var browserLoadingDirPath: String? = null
    private val xmlArchiveMounts = HashMap<String, XmlArchiveMountInfo>()
    private var activeTrackPath: String? = null
    private var activeTrackTitle: String = ""
    private var activeTrackArtist: String = ""
    private var activeTrackDecoder: String? = null
    private var activeTrackDuration: Double = 0.0
    private var activeTrackPosition: Double = 0.0
    private var hasTrackLoaded: Boolean = false
    private var activeTrackSourceId: String? = null
    private var activeTrackSubtuneIndex: Int? = null
    private var activePlaylist: StoredPlaylist? = null
    private var activePlaylistEntryId: String? = null
    private var activePlaylistShuffleActive: Boolean = false
    private var activeRepeatMode: RepeatMode = RepeatMode.None
    private var playbackSession: CorePlaybackSession? = null

    private val decoderExtensionHints: Map<String, DecoderArtworkHint> by lazy {
        runCatching { buildDecoderExtensionArtworkHintMap() }.getOrDefault(emptyMap())
    }

    lateinit var miniPlayerController: MiniPlayerViewController
        private set
    lateinit var playerController: PlayerViewController
        private set

    private val playbackTicker = object : Runnable {
        override fun run() {
            if (hasTrackLoaded) {
                val main = activity as? MainActivity
                val ended = main?.let { runCatching { it.consumeNaturalEndEvent() }.getOrDefault(false) } ?: false
                if (ended) {
                    val pos = runCatching { main?.getPosition() }.getOrNull() ?: activeTrackPosition
                    val dur = runCatching { main?.getDuration() }.getOrNull() ?: activeTrackDuration
                    val nearEnd = dur > 0.0 && pos >= dur - 1.5
                    if (nearEnd && !playAdjacentQueueEntry(1)) {
                        syncLivePlaybackUi()
                    }
                }
            }
            syncLivePlaybackUi()
            mainHandler.postDelayed(this, 250L)
        }
    }

    private val backCallback = object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
            if (isPlayerExpanded) {
                setPlayerExpanded(false)
                return
            }
            val currentFragment = activity.supportFragmentManager.findFragmentByTag(tagFor(activeView))
            if (currentFragment is SettingsHostXmlFragment && currentFragment.popRoute()) {
                return
            }
            if (currentFragment is NetworkBrowserXmlFragment && currentFragment.handleBack()) {
                return
            }
            if (currentFragment is LibraryXmlFragment && currentFragment.handleBack()) {
                return
            }
            if (currentFragment is FileBrowserXmlFragment && currentFragment.handleBack()) {
                return
            }
            if (activeView == MainView.Browser && navigateBrowserUp()) {
                return
            }
            if (activeView != MainView.Home) {
                selectDestination(MainView.Home)
                return
            }
            isEnabled = false
            activity.onBackPressedDispatcher.onBackPressed()
            isEnabled = true
        }
    }

    fun attach(savedInstanceState: Bundle?) {
        activity.setContentView(binding.root)
        activeView = savedInstanceState?.getString(STATE_ACTIVE_VIEW)
            ?.let { runCatching { MainView.valueOf(it) }.getOrNull() }
            ?: MainView.Home
        isPlayerExpanded = savedInstanceState?.getBoolean(STATE_PLAYER_EXPANDED, false) ?: false

        playbackSession = runCatching { CorePlaybackSession() }.getOrNull()
        miniPlayerController = MiniPlayerViewController(
            binding = binding.miniPlayer,
            callbacks = miniPlayerCallbacks ?: defaultMiniCallbacks()
        )
        playerController = PlayerViewController(
            binding = binding.expandedPlayer,
            callbacks = playerCallbacks ?: defaultPlayerCallbacks()
        )

        setupInsets()
        activity.onBackPressedDispatcher.addCallback(activity, backCallback)
        setupStoragePermissionGate()

        restoreSessionPreview()
        selectDestination(activeView, animated = false)
        setPlayerExpanded(isPlayerExpanded, animated = false)
        refreshStoragePermissionGate()
        maybeRequestNotificationPermission()
        mainHandler.post(playbackTicker)
    }

    fun onResume() {
        refreshStoragePermissionGate()
    }

    fun onRequestPermissionsResult(requestCode: Int) {
        if (requestCode == REQUEST_STORAGE_PERMISSION) refreshStoragePermissionGate()
    }

    private fun maybeRequestNotificationPermission() {
        if (Build.VERSION.SDK_INT < 33) return
        val granted = ContextCompat.checkSelfPermission(
            activity,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) return
        runCatching {
            ActivityCompat.requestPermissions(
                activity,
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                REQUEST_NOTIFICATION_PERMISSION
            )
        }
    }

    private fun setupStoragePermissionGate() {
        val isTvDevice = activity.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
        val isWatchDevice = activity.packageManager.hasSystemFeature(PackageManager.FEATURE_WATCH)
        val showsSettingsFlow = isTvDevice && Build.VERSION.SDK_INT >= 30
        val bodyText = when {
            showsSettingsFlow ->
                "Grant file access so Silicon Player can scan and play your audio library. " +
                    "On some Android TV versions, this opens App settings instead of a popup."
            isWatchDevice -> "Grant storage access to scan and play audio files."
            else -> "Grant file access so Silicon Player can scan and play your audio library."
        }
        binding.tvStoragePermissionBody!!.text = bodyText
        binding.tvStoragePermissionHint!!.isVisible = showsSettingsFlow
        binding.btnGrantStoragePermission!!.text =
            if (showsSettingsFlow) "Open permission settings" else "Grant permission"
        binding.btnGrantStoragePermission!!.setOnClickListener {
            requestStoragePermissionFromGate()
        }
        binding.storagePermissionOverlay!!.post { updateStoragePermissionCardWidth() }
    }

    private fun updateStoragePermissionCardWidth() {
        val width = activity.resources.displayMetrics.widthPixels
        val density = activity.resources.displayMetrics.density
        val landscape = width > activity.resources.displayMetrics.heightPixels
        val lp = binding.storagePermissionCard!!.layoutParams
        lp.width = if (landscape) {
            ((width * 0.62f).coerceIn(380f * density, 680f * density)).toInt()
        } else {
            width - (40f * density).toInt()
        }
        binding.storagePermissionCard!!.layoutParams = lp
        val container = binding.storagePermissionContainer!!
        container.setPadding(
            if (landscape) (32f * density).toInt() else (20f * density).toInt(),
            container.paddingTop,
            if (landscape) (32f * density).toInt() else (20f * density).toInt(),
            container.paddingBottom
        )
    }

    private fun requestStoragePermissionFromGate() {
        if (Build.VERSION.SDK_INT >= 30) {
            val launchedSettings = runCatching { openAllFilesAccessSettings(activity) }.getOrDefault(false)
            if (!launchedSettings) {
                ActivityCompat.requestPermissions(
                    activity,
                    storageRuntimePermissionsForCurrentApi(),
                    REQUEST_STORAGE_PERMISSION
                )
            }
        } else {
            ActivityCompat.requestPermissions(
                activity,
                storageRuntimePermissionsForCurrentApi(),
                REQUEST_STORAGE_PERMISSION
            )
        }
    }

    private fun refreshStoragePermissionGate() {
        val hasPermission = runCatching { checkStoragePermission(activity) }.getOrDefault(true)
        val overlay = binding.storagePermissionOverlay!!
        val wasVisible = overlay.isVisible
        overlay.isVisible = !hasPermission
        if (wasVisible && hasPermission) {
            updateStoragePermissionCardWidth()
            selectDestination(activeView, animated = false)
        } else if (!hasPermission) {
            updateStoragePermissionCardWidth()
        }
    }

    fun onSaveInstanceState(outState: Bundle) {
        outState.putString(STATE_ACTIVE_VIEW, activeView.name)
        outState.putBoolean(STATE_PLAYER_EXPANDED, isPlayerExpanded)
    }

    fun onDestroy() {
        mainHandler.removeCallbacks(playbackTicker)
        ioExecutor.shutdownNow()
        backCallback.remove()
        runCatching { playbackSession?.close() }
        playbackSession = null
    }

    fun renderMiniPlayer(state: MiniPlayerViewController.UiState) {
        miniPlayerController.render(state)
        binding.miniPlayerOverlayContainer.isVisible = state.visible && !isPlayerExpanded
        updateChildBottomInsets()
    }

    fun renderExpandedPlayer(state: PlayerViewController.UiState) {
        playerController.render(state)
    }

    fun setPlayerExpanded(expanded: Boolean, animated: Boolean = true) {
        isPlayerExpanded = expanded
        val container = binding.expandedPlayerOverlayContainer
        if (!animated) {
            container.isVisible = expanded
            container.translationY = 0f
            binding.miniPlayerOverlayContainer.isVisible = !expanded && hasTrackLoaded
            updateChildBottomInsets()
            return
        }
        if (expanded) {
            container.isVisible = true
            container.translationY = container.height.takeIf { it > 0 }?.toFloat() ?: 900f
            container.animate().translationY(0f).setDuration(240L).start()
            binding.miniPlayerOverlayContainer.isVisible = false
        } else {
            val targetY = container.height.takeIf { it > 0 }?.toFloat() ?: 900f
            container.animate().translationY(targetY).setDuration(200L).withEndAction {
                container.isVisible = false
                container.translationY = 0f
                binding.miniPlayerOverlayContainer.isVisible = hasTrackLoaded
                updateChildBottomInsets()
            }.start()
        }
    }

    internal fun selectDestination(view: MainView, animated: Boolean = true) {
        val previousView = activeView
        if (previousView != view) {
            clearFocusAndDismissIme()
            if (previousView == MainView.Browser) browserFragment()?.resetSearchState()
            if (previousView == MainView.Playlists) libraryFragment()?.resetSearchState()
        }
        if (view == MainView.Settings && previousView != MainView.Settings) {
            previousNonSettingsView = previousView
        }
        activeView = view

        val fm = activity.supportFragmentManager
        val tx = fm.beginTransaction()
        if (animated && previousView != view) {
            val isBack = view == MainView.Home ||
                (previousView == MainView.Settings && view == previousNonSettingsView)
            if (isBack) {
                tx.setCustomAnimations(
                    R.anim.slide_in_left_quarter,
                    R.anim.slide_out_right_quarter
                )
            } else {
                tx.setCustomAnimations(
                    R.anim.slide_in_right_full,
                    R.anim.slide_out_left_quarter
                )
            }
        }
        MainView.entries.forEach { dest ->
            val tag = tagFor(dest)
            val existing = fm.findFragmentByTag(tag)
            if (dest == view) {
                if (existing == null) {
                    val created = createFragmentFor(dest)
                    tx.add(R.id.main_content_container, created, tag)
                } else {
                    wireFragmentHost(existing)
                    tx.show(existing)
                }
            } else if (existing != null && !existing.isHidden) {
                tx.hide(existing)
            }
        }
        val postNavigate: () -> Unit = {
            when (activeView) {
                MainView.Home -> refreshHomeFragment()
                MainView.Browser -> loadDirectoryIntoBrowser(currentBrowserDir, restoreScroll = false)
                MainView.Network -> (fm.findFragmentByTag(tagFor(MainView.Network)) as? NetworkBrowserXmlFragment)?.refreshNodes()
                MainView.Playlists -> (fm.findFragmentByTag(tagFor(MainView.Playlists)) as? LibraryXmlFragment)?.refreshData()
                MainView.Settings -> Unit
            }
            updateChildBottomInsets()
        }
        if (animated && previousView != view) {
            tx.commitAllowingStateLoss()
            mainHandler.post(postNavigate)
        } else {
            tx.commitNowAllowingStateLoss()
            postNavigate()
        }
    }

    private fun clearFocusAndDismissIme() {
        val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        activity.currentFocus?.let { focused ->
            imm?.hideSoftInputFromWindow(focused.windowToken, 0)
            focused.clearFocus()
        }
        activity.window?.decorView?.let { decor ->
            imm?.hideSoftInputFromWindow(decor.windowToken, 0)
        }
    }

    fun openLibraryOverlay() {
        val fm = activity.supportFragmentManager
        val existing = fm.findFragmentByTag(TAG_LIBRARY) ?: LibraryXmlFragment()
        fm.beginTransaction()
            .replace(R.id.main_content_container, existing, TAG_LIBRARY)
            .addToBackStack(TAG_LIBRARY)
            .commit()
    }

    private fun createFragmentFor(view: MainView): Fragment = when (view) {
        MainView.Home -> HomeXmlFragment().also { wireFragmentHost(it) }
        MainView.Playlists -> LibraryXmlFragment().also { wireFragmentHost(it) }
        MainView.Network -> NetworkBrowserXmlFragment().also { wireFragmentHost(it) }
        MainView.Browser -> FileBrowserXmlFragment().also { wireFragmentHost(it) }
        MainView.Settings -> SettingsHostXmlFragment().also { wireFragmentHost(it) }
    }

    private fun wireFragmentHost(fragment: Fragment) {
        when (fragment) {
            is HomeXmlFragment -> {
                fragment.host = object : HomeXmlFragment.Host {
                    override fun isCurrentTrack(path: String, subtuneIndex: Int?) =
                        this@MainXmlShellHost.isCurrentTrack(path, subtuneIndex)

                    override fun onOpenUrlOrPath() {
                        UrlOrPathXmlDialog.show(activity) { input -> openPathOrUrl(input) }
                    }

                    override fun onOpenSettings() = selectDestination(MainView.Settings)
                    override fun onOpenPlayerSurface() = setPlayerExpanded(true)
                    override fun onOpenFiles() {
                        currentBrowserDir = Environment.getExternalStorageDirectory()
                        selectDestination(MainView.Browser)
                    }

                    override fun onOpenLibrary() = selectDestination(MainView.Playlists)
                    override fun onOpenNetwork() = selectDestination(MainView.Network)
                    override fun onOpenFolder(path: String) = openFolderPath(path)
                    override fun onPlayFile(path: String, title: String?, artist: String?) {
                        loadAndPlayTrack(path, title, artist)
                    }

                    override fun onPlayWithFile(path: String, title: String?) {
                        showPlayWithDialog(path, title)
                    }

                    override fun onAddFileToPlaylist(path: String, title: String?) {
                        showAddToPlaylistDialog(path, title, artist = null)
                    }

                    override fun onExportAudioFile(path: String, title: String?) {
                        showExportAudioDialog(path, title, artist = null)
                    }

                    override fun onToggleFavoriteFile(path: String, title: String?) {
                        toggleFavoriteSource(path, title, artist = null)
                    }

                    override fun currentPlaybackMetadata(): Pair<String, String>? {
                        if (!hasTrackLoaded) return null
                        return activeTrackTitle.trim() to activeTrackArtist.trim()
                    }

                    override fun onPersistRecentFileMetadata(
                        path: String,
                        locationId: String?,
                        sourceNodeId: Long?,
                        isPlaylist: Boolean,
                        title: String,
                        artist: String
                    ) {
                        val main = activity as? MainActivity ?: return
                        val playing = runCatching { main.isEnginePlaying() }.getOrDefault(false)
                        if (!playing) return
                        persistRecentFileMetadata(path, locationId, sourceNodeId, isPlaylist, title, artist)
                    }

                    override fun onOpenFileLocation(path: String) {
                        val parent = File(path).parentFile
                        if (parent != null && parent.isDirectory) {
                            openFolderPath(parent.absolutePath)
                        }
                    }
                }
            }

            is FileBrowserXmlFragment -> {
                fragment.host = object : FileBrowserXmlFragment.Host {
                    override fun onNavigateUp() {
                        if (browserFragment()?.handleBack() == true) return
                        if (!navigateBrowserUp()) selectDestination(MainView.Home)
                    }

                    override fun onDirectoryTreeClick() {
                        DirectoryTreeXmlSheet.show(activity, currentBrowserDir, "Browse Folders") { dir ->
                            val direction = if (dir.absolutePath.length < currentBrowserDir.absolutePath.length) {
                                BrowserTransitionDirection.BACKWARD
                            } else {
                                BrowserTransitionDirection.FORWARD
                            }
                            currentBrowserDir = dir
                            currentBrowserSearch = ""
                            loadDirectoryIntoBrowser(dir, restoreScroll = false, transition = direction)
                        }
                    }

                    override fun onOpenStorageRoot(dir: File) {
                        currentBrowserDir = dir
                        loadDirectoryIntoBrowser(
                            dir,
                            restoreScroll = false,
                            transition = BrowserTransitionDirection.FORWARD
                        )
                    }

                    override fun onRefresh() {
                        folderSummaryCache.clear()
                        loadDirectoryIntoBrowser(
                            currentBrowserDir,
                            restoreScroll = true,
                            transition = BrowserTransitionDirection.NONE,
                            forceAppearAnimation = true,
                            showLoadingView = false,
                            exitSelection = false
                        )
                    }

                    override fun onSearchQueryChanged(query: String) {
                        currentBrowserSearch = query
                        val dir = currentBrowserDir
                        if (currentBrowserListingDir == dir.absolutePath && browserLoadingDirPath == null) {
                            submitBrowserListing(
                                dir = dir,
                                allFiles = currentBrowserListing,
                                restoreScroll = false,
                                transition = BrowserTransitionDirection.NONE,
                                forceAppearAnimation = false
                            )
                        } else if (browserLoadingDirPath == null) {
                            loadDirectoryIntoBrowser(
                                dir,
                                restoreScroll = false,
                                transition = BrowserTransitionDirection.NONE,
                                showLoadingView = false,
                                exitSelection = false
                            )
                        }
                    }

                    override fun onGoHome() = selectDestination(MainView.Home)
                    override fun onOpenUrlOrPath() {
                        UrlOrPathXmlDialog.show(activity) { input -> openPathOrUrl(input) }
                    }
                    override fun onOpenSettings() = selectDestination(MainView.Settings)
                    override fun onBreadcrumbClick(path: String) {
                        val target = File(path)
                        if (target.isDirectory) {
                            val direction = if (target.absolutePath.length < currentBrowserDir.absolutePath.length) {
                                BrowserTransitionDirection.BACKWARD
                            } else {
                                BrowserTransitionDirection.FORWARD
                            }
                            currentBrowserDir = target
                            loadDirectoryIntoBrowser(target, restoreScroll = false, transition = direction)
                        }
                    }

                    override fun onOpenOrPlay(item: BrowserEntryUiItem) {
                        if (item.kind == BrowserEntryKind.PARENT_DIRECTORY) {
                            if (!navigateBrowserUp()) selectDestination(MainView.Home)
                            return
                        }
                        val file = File(item.key)
                        if (item.kind == BrowserEntryKind.ARCHIVE) {
                            openArchiveInBrowser(file)
                            return
                        }
                        if (file.isDirectory) {
                            currentBrowserDir = file
                            loadDirectoryIntoBrowser(
                                file,
                                restoreScroll = false,
                                transition = BrowserTransitionDirection.FORWARD
                            )
                        } else {
                            when (item.kind) {
                                BrowserEntryKind.PREVIEW_TEXT -> {
                                    if (isSupportedPlaylistFileName(item.title)) {
                                        loadAndPlayTrack(file.absolutePath, item.title, null)
                                    } else {
                                        browserFragment()?.openTextPreview(item)
                                    }
                                }
                                BrowserEntryKind.PREVIEW_IMAGE -> {
                                    browserFragment()?.openImagePreview(item)
                                }
                                BrowserEntryKind.UNSUPPORTED -> {
                                    showPlayWithDialog(file.absolutePath, item.title)
                                }
                                else -> {
                                    loadAndPlayTrack(file.absolutePath, item.title, null)
                                }
                            }
                        }
                    }

                    override fun onPlayWith(item: BrowserEntryUiItem) {
                        showPlayWithDialog(item.key, item.title)
                    }

                    override fun onAddToPlaylist(item: BrowserEntryUiItem) {
                        showAddToPlaylistDialog(item.key, item.title, artist = null)
                    }

                    override fun onExportAudio(item: BrowserEntryUiItem) {
                        showExportAudioDialog(item.key, item.title, artist = null)
                    }

                    override fun onToggleFavorite(item: BrowserEntryUiItem) {
                        toggleFavoriteSource(item.key, item.title, artist = null)
                    }

                    override fun onPinHome(item: BrowserEntryUiItem) {
                        togglePinnedHomeEntry(item.key, isFolder = item.kind == BrowserEntryKind.DIRECTORY, title = item.title)
                    }

                    override fun onDetails(item: BrowserEntryUiItem) {
                        showFileDetailsDialog(item.key, item.title)
                    }

                    override fun onSelect(item: BrowserEntryUiItem) {
                        Toast.makeText(activity, "Selected ${item.title}", Toast.LENGTH_SHORT).show()
                    }

                    override fun onDeleteSelectedFiles(paths: List<String>) {
                        if (paths.isEmpty()) return
                        ioExecutor.execute {
                            var deleted = 0
                            paths.forEach { path ->
                                val file = File(path)
                                val ok = runCatching {
                                    file.exists() && file.isFile && file.delete()
                                }.getOrDefault(false)
                                if (ok) deleted++
                            }
                            val failed = paths.size - deleted
                            mainHandler.post {
                                folderSummaryCache.clear()
                                val message = "Deleted $deleted file(s)" +
                                    if (failed > 0) " ($failed failed)" else ""
                                Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()
                                loadDirectoryIntoBrowser(currentBrowserDir, restoreScroll = true)
                            }
                        }
                    }

                    override fun onDelete(item: BrowserEntryUiItem) {
                        val file = File(item.key)
                        PlaylistXmlDialogs.showDeleteConfirm(
                            context = activity,
                            title = if (file.isDirectory) "Delete folder?" else "Delete file?",
                            message = "Permanently delete \"${item.title}\"?"
                        ) {
                            val deleted = runCatching {
                                if (file.isDirectory) file.deleteRecursively() else file.delete()
                            }.getOrDefault(false)
                            if (deleted) {
                                folderSummaryCache.clear()
                                Toast.makeText(activity, "Deleted ${item.title}", Toast.LENGTH_SHORT).show()
                                loadDirectoryIntoBrowser(currentBrowserDir, restoreScroll = true)
                            } else {
                                Toast.makeText(activity, "Unable to delete ${item.title}", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
            }

            is NetworkBrowserXmlFragment -> {
                fragment.host = object : NetworkBrowserXmlFragment.Host {
                    override fun onNavigateBack() = selectDestination(MainView.Home)
                    override fun onOpenRemoteInput(input: String) = openPathOrUrl(input)
                }
            }

            is LibraryXmlFragment -> {
                fragment.callbacks = object : LibraryXmlFragment.Callbacks {
                    override fun isCurrentTrack(path: String, subtuneIndex: Int?) =
                        this@MainXmlShellHost.isCurrentTrack(path, subtuneIndex)

                    override fun onAddToPlaylist(path: String, title: String?, artist: String?) =
                        showAddToPlaylistDialog(path, title, artist)

                    override fun onToggleFavorite(path: String, title: String?, artist: String?) =
                        toggleFavoriteSource(path, title, artist)

                    override fun onToggleTrackPin(path: String, title: String?, isFolder: Boolean) =
                        togglePinnedHomeEntry(path, isFolder, title)

                    override fun onNavigateBack() = selectDestination(MainView.Home)
                    override fun onSettingsRequested() = selectDestination(MainView.Settings)
                    override fun onPlayTrack(path: String, title: String?, artist: String?) {
                        loadAndPlayTrack(path, title, artist)
                    }

                    override fun onPlayQueue(playlist: StoredPlaylist, shuffle: Boolean, entryId: String?) {
                        playStoredPlaylist(playlist, shuffle, entryId)
                    }

                    override fun isActivePlaylist(playlistId: String): Boolean =
                        activePlaylist?.id == playlistId

                    override fun currentTrackEntry(): PlaylistTrackEntry? {
                        if (!hasTrackLoaded) return null
                        val source = activeTrackSourceId ?: activeTrackPath ?: return null
                        val artist = activeTrackArtist.takeUnless { it.isBlank() || it == "Unknown Artist" }
                        return PlaylistTrackEntry(
                            source = source,
                            title = activeTrackTitle.ifBlank { inferredDisplayTitleForName(File(source).name) },
                            artist = artist,
                            subtuneIndex = activeTrackSubtuneIndex
                        )
                    }

                    override fun onPlayWithTrack(path: String, title: String?) {
                        showPlayWithDialog(path, title)
                    }

                    override fun onExportTrack(path: String, title: String?) {
                        showExportAudioDialog(path, title, artist = null)
                    }

                    override fun onOpenLocation(path: String) {
                        val parent = File(path).parentFile
                        if (parent != null && parent.isDirectory) {
                            openFolderPath(parent.absolutePath)
                        }
                    }
                }
            }

            is SettingsHostXmlFragment -> {
                fragment.hostBridge = object : SettingsHostXmlFragment.HostBridge {
                    override fun onExitSettings() {
                        val target = if (previousNonSettingsView == MainView.Settings) {
                            MainView.Home
                        } else {
                            previousNonSettingsView
                        }
                        selectDestination(target)
                    }

                    override fun onOpenAudioEffects() {
                        AudioEffectsXmlDialog.show(activity, AudioEffectsXmlState(), onStateChanged = {})
                    }

                    override fun onThemePreferencesChanged(
                        mode: ThemeMode,
                        useMonet: Boolean,
                        amoledDark: Boolean
                    ) {
                        val hostActivity = this@MainXmlShellHost.activity
                        SiliconXmlThemeManager.applyBeforeSuperOnCreate(hostActivity, mode, useMonet, amoledDark)
                        SiliconXmlThemeManager.persistResolvedPaletteForExport(hostActivity)
                        hostActivity.recreate()
                    }
                }
            }
        }
    }

    private fun showPlayWithDialog(path: String, title: String?) {
        val fileName = File(path).name.ifBlank { title ?: path }
        val claimants = runCatching { NativeBridge.getDecoderClaimantsForFile(path).toList() }.getOrDefault(emptyList())
        val supporters = runCatching { NativeBridge.getDecoderExtensionSupportersForFile(path).toList() }.getOrDefault(emptyList())
        val registered = runCatching { NativeBridge.getRegisteredDecoderNames().toList() }.getOrDefault(emptyList())
        val ordered = (claimants + supporters + registered).distinct()
        val defaultCore = claimants.firstOrNull() ?: supporters.firstOrNull()
        val options = ordered.map { core ->
            val desc = when {
                core in claimants -> if (core == defaultCore) "Recommended • Default" else "Claims file"
                core in supporters -> "Supports extension"
                else -> "Installed core"
            }
            PlayWithCoreOption(
                coreName = core,
                description = desc,
                isDefault = core == defaultCore
            )
        }
        if (options.isEmpty()) {
            loadAndPlayTrack(path, title, null)
            return
        }
        PlayWithXmlDialog.show(activity, fileName, options) { selectedCore ->
            loadAndPlayTrack(path, title, null, forcedDecoderName = selectedCore)
        }
    }

    private fun showAddToPlaylistDialog(path: String, title: String?, artist: String?) {
        val prefs = activity.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
        val state = readPlaylistLibraryState(prefs)
        val effectiveTitle = title?.takeIf { it.isNotBlank() } ?: inferredDisplayTitleForName(File(path).name)
        val choices = state.playlists.map { pl ->
            PlaylistChoiceItem(
                id = pl.id,
                name = pl.title,
                subtitle = if (pl.entries.size == 1) "1 track" else "${pl.entries.size} tracks"
            )
        }
        val entry = PlaylistTrackEntry(
            source = path,
            title = effectiveTitle,
            artist = artist
        )
        PlaylistXmlDialogs.showAddToPlaylistSheet(
            context = activity,
            trackTitle = effectiveTitle,
            playlists = choices,
            onSelectPlaylist = { playlistId ->
                val latest = readPlaylistLibraryState(prefs)
                val updated = latest.copy(
                    playlists = latest.playlists.map { pl ->
                        if (pl.id == playlistId) {
                            pl.copy(
                                entries = pl.entries + entry,
                                updatedAtMs = System.currentTimeMillis()
                            )
                        } else {
                            pl
                        }
                    }
                )
                writePlaylistLibraryState(prefs, updated)
                refreshLibraryFragment()
                Toast.makeText(activity, "Added to playlist", Toast.LENGTH_SHORT).show()
            },
            onCreateNewPlaylist = {
                PlaylistXmlDialogs.showNameInput(
                    context = activity,
                    title = "New playlist",
                    hint = "Playlist name",
                    positiveLabel = "Create"
                ) { name ->
                    val latest = readPlaylistLibraryState(prefs)
                    val created = StoredPlaylist(
                        title = name,
                        entries = listOf(entry),
                        updatedAtMs = System.currentTimeMillis()
                    )
                    writePlaylistLibraryState(prefs, latest.copy(playlists = latest.playlists + created))
                    refreshLibraryFragment()
                    Toast.makeText(activity, "Added to \"$name\"", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    private fun showExportAudioDialog(path: String, title: String?, artist: String?) {
        val file = File(path)
        val displayTitle = title?.takeIf { it.isNotBlank() } ?: inferredDisplayTitleForName(file.name)
        val baseName = file.nameWithoutExtension.ifBlank { displayTitle }
        AudioExportXmlDialog.show(
            context = activity,
            sourceTitle = displayTitle,
            suggestedBaseName = baseName,
            sourceMeta = artist ?: file.parentFile?.name.orEmpty(),
            durationText = if (path == activeTrackPath && activeTrackDuration > 0.0) formatClock(activeTrackDuration) else ""
        ) { request, handle ->
            startXmlAudioExport(request, handle, path, displayTitle, artist)
        }
    }

    private fun startXmlAudioExport(
        request: AudioExportRequest,
        handle: AudioExportXmlDialogHandle,
        path: String,
        title: String,
        artist: String?
    ) {
        val file = File(path)
        if (!file.isFile) {
            handle.dismiss()
            Toast.makeText(activity, "Audio export requires a local file", Toast.LENGTH_SHORT).show()
            return
        }
        val container = when (request.format) {
            com.flopster101.siliconplayer.ui.xml.dialogs.AudioExportFormatOption.M4A -> AudioExportContainer.M4a
            com.flopster101.siliconplayer.ui.xml.dialogs.AudioExportFormatOption.WAV -> AudioExportContainer.Wav
            com.flopster101.siliconplayer.ui.xml.dialogs.AudioExportFormatOption.FLAC -> AudioExportContainer.Flac
            com.flopster101.siliconplayer.ui.xml.dialogs.AudioExportFormatOption.MP3 -> AudioExportContainer.Mp3
            com.flopster101.siliconplayer.ui.xml.dialogs.AudioExportFormatOption.OPUS -> AudioExportContainer.Ogg
            com.flopster101.siliconplayer.ui.xml.dialogs.AudioExportFormatOption.MP4 -> AudioExportContainer.M4a
        }
        val codec = when (request.format) {
            com.flopster101.siliconplayer.ui.xml.dialogs.AudioExportFormatOption.M4A,
            com.flopster101.siliconplayer.ui.xml.dialogs.AudioExportFormatOption.MP4 -> AudioExportCodec.Aac
            com.flopster101.siliconplayer.ui.xml.dialogs.AudioExportFormatOption.WAV -> AudioExportCodec.Pcm24
            com.flopster101.siliconplayer.ui.xml.dialogs.AudioExportFormatOption.FLAC -> AudioExportCodec.Flac
            com.flopster101.siliconplayer.ui.xml.dialogs.AudioExportFormatOption.MP3 -> AudioExportCodec.Mp3
            com.flopster101.siliconplayer.ui.xml.dialogs.AudioExportFormatOption.OPUS -> AudioExportCodec.Opus
        }
        val bitrate = request.quality.substringBefore(' ').toIntOrNull()?.let { it * 1000 }
        val baseName = request.outputBaseName.ifBlank { file.nameWithoutExtension }
        val isCurrent = samePath(path, activeTrackPath)
        val receiver = object : ResultReceiver(Handler(Looper.getMainLooper())) {
            override fun onReceiveResult(resultCode: Int, resultData: Bundle?) {
                val data = resultData ?: Bundle.EMPTY
                when (resultCode) {
                    AndroidAudioExportService.RESULT_PROGRESS -> {
                        val rendered = data.getLong("renderedFrames")
                        val total = data.getLong("totalFrames")
                        val percent = if (total > 0L) ((rendered * 100L) / total).toInt() else 0
                        handle.updateProgress(percent, "Encoding audio…")
                    }
                    AndroidAudioExportService.RESULT_COMPLETE -> {
                        val outputName = data.getString("outputName") ?: baseName
                        handle.updateProgress(100, "Done")
                        handle.dismiss()
                        Toast.makeText(activity, "Exported $outputName", Toast.LENGTH_SHORT).show()
                    }
                    AndroidAudioExportService.RESULT_CANCELLED -> {
                        handle.dismiss()
                        Toast.makeText(activity, "Audio export cancelled", Toast.LENGTH_SHORT).show()
                    }
                    AndroidAudioExportService.RESULT_ERROR -> {
                        handle.dismiss()
                        Toast.makeText(
                            activity,
                            data.getString("error") ?: "Audio export failed",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        }
        val exportRequest = AudioExportUiRequest(
            source = AudioExportDialogSource(
                sourceId = path,
                filePath = file.absolutePath,
                title = title,
                artist = artist.orEmpty(),
                decoderName = if (isCurrent) activeTrackDecoder else null,
                subtuneIndex = 0,
                subtuneCount = 1,
                durationSeconds = if (isCurrent) activeTrackDuration else 0.0,
                durationReliable = true
            ),
            encoder = AudioExportEncoder.MediaCodec,
            container = container,
            codec = codec,
            bitrateBps = bitrate,
            ffmpegMode = AudioExportFfmpegMode.Easy,
            ffmpegArguments = "",
            externalBinaryLocation = null,
            destinationLocation = AndroidAudioExportService.DESTINATION_MUSIC,
            overwriteExisting = false,
            destinationName = "$baseName.${container.extension}",
            includeMetadata = true,
            loopType = AudioExportLoopType.Repeat,
            repeatMode = AudioExportRepeatMode.Track,
            repeatCount = 1,
            loopDurationSeconds = null,
            renderOptions = AudioExportRenderOptions(
                sampleRateHz = request.sampleRateHz,
                sampleFormat = AudioExportSampleFormat.Pcm24,
                endFadeDurationMs = null,
                endFadeCurve = null,
                useActiveGain = true,
                useActiveEffects = request.includeEffects
            )
        )
        handle.updateProgress(0, "Starting export…")
        try {
            AndroidAudioExportService.start(activity.applicationContext, exportRequest, receiver)
        } catch (error: Exception) {
            handle.dismiss()
            Toast.makeText(
                activity,
                error.message ?: "Could not start audio export",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun toggleFavoriteSource(path: String, title: String?, artist: String?) {
        val prefs = activity.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
        val state = readPlaylistLibraryState(prefs)
        val exists = state.favorites.any { it.source == path }
        val updatedFavorites = if (exists) {
            state.favorites.filterNot { it.source == path }
        } else {
            val effectiveTitle = title?.takeIf { it.isNotBlank() } ?: inferredDisplayTitleForName(File(path).name)
            state.favorites + PlaylistTrackEntry(source = path, title = effectiveTitle, artist = artist)
        }
        writePlaylistLibraryState(prefs, state.copy(favorites = updatedFavorites))
        refreshHomeFragment()
        refreshLibraryFragment()
        if (activeView == MainView.Browser) {
            browserFragment()?.updateFavoriteState(path, isFavorite = !exists)
        }
        Toast.makeText(
            activity,
            if (exists) "Removed from favorites" else "Added to favorites",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun togglePinnedHomeEntry(path: String, isFolder: Boolean, title: String?) {
        val configDir = DomainStoreDirs.configDir ?: activity.filesDir
        val existing = readPinnedHomeEntries(configDir, maxItems = PINNED_HOME_ENTRIES_LIMIT)
        val alreadyPinned = existing.any { it.path == path && it.isFolder == isFolder }
        val updated = if (alreadyPinned) {
            existing.filterNot { it.path == path && it.isFolder == isFolder }
        } else {
            val entry = HomePinnedEntry(
                path = path,
                isFolder = isFolder,
                locationId = null,
                title = title?.takeIf { it.isNotBlank() } ?: File(path).name
            )
            (listOf(entry) + existing).take(PINNED_HOME_ENTRIES_LIMIT)
        }
        writePinnedHomeEntries(configDir, updated, maxItems = PINNED_HOME_ENTRIES_LIMIT)
        refreshHomeFragment()
        Toast.makeText(
            activity,
            if (alreadyPinned) "Unpinned from Home" else "Pinned to Home",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun showFileDetailsDialog(path: String, title: String?) {
        val file = File(path)
        val ext = inferredPrimaryExtensionForName(file.name)?.uppercase(Locale.ROOT) ?: "Unknown"
        val modified = if (file.exists() && file.lastModified() > 0L) {
            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(file.lastModified()))
        } else {
            "Unknown"
        }
        val rows = mutableListOf(
            "Name" to (file.name.ifBlank { title ?: path }),
            "Path" to file.absolutePath,
            "Type" to if (file.isDirectory) "Folder" else ext
        )
        if (file.isFile) {
            rows.add("Size" to formatByteCount(file.length()))
            val claimants = runCatching { NativeBridge.getDecoderClaimantsForFile(path).toList() }.getOrDefault(emptyList())
            if (claimants.isNotEmpty()) {
                rows.add("Decoder" to claimants.joinToString(", "))
            }
        } else if (file.isDirectory) {
            val count = runCatching { file.listFiles()?.size ?: 0 }.getOrDefault(0)
            rows.add("Items" to "$count")
        }
        rows.add("Modified" to modified)
        TrackInfoXmlDialog.show(
            activity,
            listOf(TrackInfoXmlDialog.InfoSection("Details", rows)),
            title = "Info"
        )
    }

    private fun recordRecentFolder(dir: File) {
        val rootPath = Environment.getExternalStorageDirectory().absolutePath
        if (dir.absolutePath == rootPath) return
        val prefs = activity.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
        val limit = prefs.getInt(AppPreferenceKeys.RECENT_FOLDERS_LIMIT, RECENT_FOLDERS_LIMIT_DEFAULT).coerceAtLeast(1)
        val configDir = DomainStoreDirs.configDir ?: activity.filesDir
        val existing = readRecentEntries(configDir, AppPreferenceKeys.RECENT_FOLDERS, maxItems = limit)
        val entry = RecentPathEntry(
            path = dir.absolutePath,
            locationId = null,
            title = dir.name.ifBlank { dir.absolutePath }
        )
        val updated = (listOf(entry) + existing.filterNot { it.path == dir.absolutePath }).take(limit)
        writeRecentEntries(configDir, AppPreferenceKeys.RECENT_FOLDERS, updated, maxItems = limit)
    }

    private fun persistRecentFileMetadata(
        path: String,
        locationId: String?,
        sourceNodeId: Long?,
        isPlaylist: Boolean,
        title: String,
        artist: String
    ) {
        val prefs = activity.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
        val limit = prefs.getInt(AppPreferenceKeys.RECENT_PLAYED_FILES_LIMIT, RECENT_FILES_LIMIT_DEFAULT).coerceAtLeast(1)
        val perSubtuneRows = prefs.getBoolean(AppPreferenceKeys.RECENTS_PER_SUBTUNE_ROWS, false)
        val configDir = DomainStoreDirs.configDir ?: activity.filesDir
        val current = readRecentEntries(
            configDir,
            AppPreferenceKeys.RECENT_PLAYED_FILES,
            maxItems = limit,
            perSubtuneRows = perSubtuneRows
        )
        val decoderName = runCatching {
            NativeBridge.getCurrentDecoderName().trim().takeIf { it.isNotEmpty() }
        }.getOrNull()
        val updated = buildUpdatedRecentPlayedTracks(
            current = current,
            newPath = path,
            locationId = locationId,
            sourceNodeId = sourceNodeId,
            title = title,
            artist = artist,
            decoderName = decoderName,
            isPlaylist = isPlaylist,
            perSubtuneRows = perSubtuneRows,
            clearBlankMetadataOnUpdate = true,
            limit = limit
        )
        writeRecentEntries(
            configDir,
            AppPreferenceKeys.RECENT_PLAYED_FILES,
            updated,
            maxItems = limit,
            perSubtuneRows = perSubtuneRows
        )
    }

    private fun recordRecentPlayedFile(
        path: String,
        title: String?,
        artist: String?,
        decoderName: String?
    ) {
        val prefs = activity.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
        val limit = prefs.getInt(AppPreferenceKeys.RECENT_PLAYED_FILES_LIMIT, RECENT_FILES_LIMIT_DEFAULT).coerceAtLeast(1)
        val configDir = DomainStoreDirs.configDir ?: activity.filesDir
        val existing = readRecentEntries(configDir, AppPreferenceKeys.RECENT_PLAYED_FILES, maxItems = limit)
        val existingThumb = existing.firstOrNull { it.path == path }?.artworkThumbnailCacheKey
        val entry = RecentPathEntry(
            path = path,
            locationId = null,
            title = title?.takeIf { it.isNotBlank() },
            artist = artist?.takeIf { it.isNotBlank() && it != "Unknown Artist" },
            decoderName = decoderName?.takeIf { it.isNotBlank() },
            artworkThumbnailCacheKey = existingThumb
        )
        val updated = (listOf(entry) + existing.filterNot { it.path == path }).take(limit)
        writeRecentEntries(configDir, AppPreferenceKeys.RECENT_PLAYED_FILES, updated, maxItems = limit)
        refreshHomeFragment()

        val appCtx = activity.applicationContext
        ioExecutor.execute {
            val cacheKey = runCatching {
                ensureRecentArtworkThumbnailCached(appCtx, path)
            }.getOrNull()
            if (!cacheKey.isNullOrBlank() && cacheKey != existingThumb) {
                val latest = readRecentEntries(configDir, AppPreferenceKeys.RECENT_PLAYED_FILES, maxItems = limit)
                val patched = latest.map { item ->
                    if (item.path == path) item.copy(artworkThumbnailCacheKey = cacheKey) else item
                }
                writeRecentEntries(configDir, AppPreferenceKeys.RECENT_PLAYED_FILES, patched, maxItems = limit)
                mainHandler.post { refreshHomeFragment() }
            }
        }
    }

    private fun isCurrentTrack(path: String, subtuneIndex: Int?): Boolean {
        val source = activeTrackSourceId
        val matches = if (source != null) samePath(source, path) else samePath(activeTrackPath, path)
        if (!matches) return false
        if (subtuneIndex == null) return true
        val currentIndex = activeTrackSubtuneIndex
            ?: NativeBridge.getCurrentSubtuneIndex().coerceAtLeast(0)
        return subtuneIndex == currentIndex
    }

    private fun libraryFragment(): LibraryXmlFragment? =
        activity.supportFragmentManager.findFragmentByTag(tagFor(MainView.Playlists)) as? LibraryXmlFragment

    private fun refreshHomeFragment() {
        val home = activity.supportFragmentManager.findFragmentByTag(tagFor(MainView.Home)) as? HomeXmlFragment
        if (home != null && home.isAdded && home.view != null) {
            home.reloadFromStorage()
        }
    }

    private fun refreshLibraryFragment() {
        val lib = activity.supportFragmentManager.findFragmentByTag(tagFor(MainView.Playlists)) as? LibraryXmlFragment
        if (lib != null && lib.isAdded && lib.view != null) {
            lib.refreshData()
        }
    }

    private fun openPathOrUrl(input: String) {
        val trimmed = input.trim()
        if (parseSmbSourceSpecFromInput(trimmed) != null || parseHttpSourceSpecFromInput(trimmed) != null) {
            selectDestination(MainView.Network)
            return
        }
        val file = File(trimmed)
        when {
            file.isDirectory -> openFolderPath(file.absolutePath)
            file.isFile -> loadAndPlayTrack(file.absolutePath, null, null)
            else -> Toast.makeText(activity, "Path not found: $trimmed", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openFolderPath(path: String) {
        if (parseSmbSourceSpecFromInput(path) != null || parseHttpSourceSpecFromInput(path) != null) {
            selectDestination(MainView.Network)
            return
        }
        if (path.startsWith("playlist://")) {
            val playlistId = path.removePrefix("playlist://")
            selectDestination(MainView.Playlists)
            mainHandler.post { libraryFragment()?.openPlaylistDetail(playlistId) }
            return
        }
        val dir = File(path)
        if (dir.isDirectory) {
            currentBrowserDir = dir
            currentBrowserSearch = ""
            selectDestination(MainView.Browser)
        } else {
            Toast.makeText(activity, "Folder unavailable: $path", Toast.LENGTH_SHORT).show()
        }
    }

    private fun navigateBrowserUp(): Boolean {
        val archiveMount = findXmlArchiveMount(currentBrowserDir)
        if (archiveMount != null) {
            val currentMountPath = normalizedMountPath(currentBrowserDir)
            if (currentMountPath != archiveMount.mountRootPath) {
                val parent = currentBrowserDir.parentFile ?: return false
                currentBrowserDir = parent
                loadDirectoryIntoBrowser(parent, restoreScroll = true, transition = BrowserTransitionDirection.BACKWARD)
                return true
            }
            val returnDir = File(archiveMount.returnTargetPath)
            currentBrowserDir = if (returnDir.exists() && returnDir.isDirectory) {
                returnDir
            } else {
                Environment.getExternalStorageDirectory()
            }
            loadDirectoryIntoBrowser(
                currentBrowserDir,
                restoreScroll = true,
                transition = BrowserTransitionDirection.BACKWARD
            )
            return true
        }
        val root = Environment.getExternalStorageDirectory()
        if (currentBrowserDir.absolutePath == root.absolutePath) {
            val fragment = activity.supportFragmentManager.findFragmentByTag(tagFor(MainView.Browser))
                as? FileBrowserXmlFragment
            if (fragment != null && fragment.isAdded && !fragment.isShowingStorageLocations()) {
                fragment.showStorageLocations()
                return true
            }
            return false
        }
        val parent = currentBrowserDir.parentFile ?: return false
        currentBrowserDir = parent
        loadDirectoryIntoBrowser(parent, restoreScroll = true, transition = BrowserTransitionDirection.BACKWARD)
        return true
    }

    private data class BrowserDisplayInfo(
        val title: String,
        val displayPath: String,
        val storageLabelOverride: String?,
        val pathIconRes: Int?
    )

    private fun normalizedMountPath(dir: File): String =
        runCatching { dir.canonicalPath }
            .getOrElse { dir.absolutePath }
            .replace('\\', '/')
            .trimEnd('/')
            .ifBlank { "/" }

    private fun findXmlArchiveMount(dir: File): XmlArchiveMountInfo? {
        val path = normalizedMountPath(dir)
        return xmlArchiveMounts.values
            .filter { path == it.mountRootPath || path.startsWith("${it.mountRootPath}/") }
            .maxByOrNull { it.mountRootPath.length }
    }

    private fun archiveDisplayPath(mount: XmlArchiveMountInfo, dir: File): String {
        val path = normalizedMountPath(dir)
        val relative = if (path == mount.mountRootPath) {
            ""
        } else {
            path.removePrefix("${mount.mountRootPath}/")
        }
        return if (relative.isBlank()) {
            mount.archiveFile.absolutePath
        } else {
            "${mount.archiveFile.absolutePath}/$relative"
        }
    }

    private fun archiveStorageLabel(archiveFile: File): String {
        val internalRoot = Environment.getExternalStorageDirectory().absolutePath
        return when {
            archiveFile.absolutePath.startsWith(internalRoot) -> "Internal storage"
            archiveFile.parentFile?.absolutePath == "/" -> "Root"
            else -> archiveFile.parentFile?.name ?: "Storage"
        }
    }

    private fun browserDisplayInfo(dir: File): BrowserDisplayInfo {
        val archiveMount = findXmlArchiveMount(dir)
        return if (archiveMount != null) {
            BrowserDisplayInfo(
                title = archiveMount.archiveFile.name,
                displayPath = archiveDisplayPath(archiveMount, dir),
                storageLabelOverride = archiveStorageLabel(archiveMount.archiveFile),
                pathIconRes = R.drawable.ic_folder_zip
            )
        } else {
            BrowserDisplayInfo(
                title = dir.name.ifBlank { "Storage" },
                displayPath = dir.absolutePath,
                storageLabelOverride = null,
                pathIconRes = null
            )
        }
    }

    private fun openArchiveInBrowser(archiveFile: File) {
        val fragment = browserFragment() ?: return
        if (!fragment.isAdded || fragment.view == null) return
        val generation = ++browserLoadGeneration
        browserLoadingDirPath = archiveFile.absolutePath
        val parentDir = currentBrowserDir
        val cacheDir = activity.cacheDir
        val showParentEntry = activity.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(
                AppPreferenceKeys.BROWSER_SHOW_PARENT_DIRECTORY_ENTRY,
                AppDefaults.Browser.showParentDirectoryEntry
            )
        fragment.beginDirectoryLoad(
            pathKey = archiveFile.absolutePath,
            title = archiveFile.name,
            breadcrumbs = buildBreadcrumbs(parentDir),
            showLoadingView = true,
            exitSelection = true,
            displayPath = archiveFile.absolutePath,
            storageLabelOverride = archiveStorageLabel(archiveFile),
            pathIconRes = R.drawable.ic_folder_zip,
            transition = BrowserTransitionDirection.FORWARD,
            showParentEntry = showParentEntry
        )
        ioExecutor.execute {
            val mountDir = runCatching { ensureArchiveMounted(cacheDir, archiveFile) }.getOrNull()
            mainHandler.post {
                if (browserLoadGeneration != generation) return@post
                if (mountDir == null) {
                    browserLoadingDirPath = null
                    Toast.makeText(activity, "Unable to open archive", Toast.LENGTH_SHORT).show()
                    loadDirectoryIntoBrowser(
                        parentDir,
                        restoreScroll = true,
                        transition = BrowserTransitionDirection.NONE
                    )
                    return@post
                }
                val mountRoot = normalizedMountPath(mountDir)
                xmlArchiveMounts[mountRoot] = XmlArchiveMountInfo(
                    mountRootPath = mountRoot,
                    archiveFile = archiveFile,
                    returnTargetPath = parentDir.absolutePath
                )
                currentBrowserDir = mountDir
                loadDirectoryIntoBrowser(
                    mountDir,
                    restoreScroll = false,
                    transition = BrowserTransitionDirection.FORWARD
                )
            }
        }
    }

    private fun browserFragment(): FileBrowserXmlFragment? =
        activity.supportFragmentManager.findFragmentByTag(tagFor(MainView.Browser)) as? FileBrowserXmlFragment

    private fun loadDirectoryIntoBrowser(
        dir: File,
        restoreScroll: Boolean,
        transition: BrowserTransitionDirection = BrowserTransitionDirection.NONE,
        forceAppearAnimation: Boolean = false,
        showLoadingView: Boolean = true,
        exitSelection: Boolean = true
    ) {
        val fragment = browserFragment() ?: return
        if (!fragment.isAdded || fragment.view == null) return

        val archiveMount = findXmlArchiveMount(dir)
        if (archiveMount == null) {
            recordRecentFolder(dir)
        }

        val prefs = activity.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
        val supportedExts = runCatching {
            (activity as? MainActivity)?.getSupportedExtensions()?.map { it.lowercase(Locale.ROOT) }?.toSet().orEmpty()
        }.getOrDefault(emptySet())
        val sortArchivesBeforeFiles = prefs.getBoolean(
            AppPreferenceKeys.BROWSER_SORT_ARCHIVES_BEFORE_FILES,
            true
        )
        val nameSortMode = BrowserNameSortMode.fromStorage(
            prefs.getString(AppPreferenceKeys.BROWSER_NAME_SORT_MODE, null)
        )
        val generation = ++browserLoadGeneration
        browserLoadingDirPath = dir.absolutePath
        val cacheDir = activity.cacheDir
        val archiveMountForLoad = archiveMount
        val displayInfo = browserDisplayInfo(dir)
        val showParentEntry = activity.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(
                AppPreferenceKeys.BROWSER_SHOW_PARENT_DIRECTORY_ENTRY,
                AppDefaults.Browser.showParentDirectoryEntry
            )
        fragment.beginDirectoryLoad(
            pathKey = dir.absolutePath,
            title = displayInfo.title,
            breadcrumbs = buildBreadcrumbs(dir),
            showLoadingView = showLoadingView,
            exitSelection = exitSelection,
            displayPath = displayInfo.displayPath,
            storageLabelOverride = displayInfo.storageLabelOverride,
            pathIconRes = displayInfo.pathIconRes,
            transition = transition,
            showParentEntry = showParentEntry
        )

        ioExecutor.execute {
            val repository = FileRepository(
                supportedExtensions = supportedExts,
                prefs = prefs,
                sortArchivesBeforeFiles = sortArchivesBeforeFiles,
                nameSortMode = nameSortMode
            )
            val listedFiles = runCatching { repository.getFiles(dir) }.getOrElse { emptyList() }
            val allFiles = if (archiveMountForLoad == null) {
                listedFiles
            } else {
                val normalizedDir = normalizedMountPath(dir)
                val relativeDirectory = if (normalizedDir == archiveMountForLoad.mountRootPath) {
                    ""
                } else {
                    normalizedDir.removePrefix("${archiveMountForLoad.mountRootPath}/").trim('/')
                }
                val zipSizes = readZipEntrySizesForDirectory(
                    cacheDir = cacheDir,
                    archivePath = archiveMountForLoad.archiveFile.absolutePath,
                    relativeDirectory = relativeDirectory
                )
                if (zipSizes.isEmpty()) {
                    listedFiles
                } else {
                    listedFiles.map { item ->
                        if (!item.isDirectory) {
                            zipSizes[item.name]?.let { resolvedSize -> item.copy(size = resolvedSize) } ?: item
                        } else {
                            item
                        }
                    }
                }
            }
            mainHandler.post {
                if (browserLoadGeneration != generation) return@post
                val currentFragment = browserFragment() ?: return@post
                if (!currentFragment.isAdded || currentFragment.view == null) return@post
                browserLoadingDirPath = null
                currentBrowserListingDir = dir.absolutePath
                currentBrowserListing = allFiles
                submitBrowserListing(
                    dir = dir,
                    allFiles = allFiles,
                    restoreScroll = restoreScroll,
                    transition = transition,
                    forceAppearAnimation = forceAppearAnimation
                )
            }
        }
    }

    private fun submitBrowserListing(
        dir: File,
        allFiles: List<FileItem>,
        restoreScroll: Boolean,
        transition: BrowserTransitionDirection,
        forceAppearAnimation: Boolean
    ) {
        val fragment = browserFragment() ?: return
        if (!fragment.isAdded || fragment.view == null) return

        val prefs = activity.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
        val query = currentBrowserSearch.trim()
        val filtered = if (query.isEmpty()) {
            allFiles
        } else {
            allFiles.filter { matchesBrowserSearchQuery(it.name, query) }
        }
        val favorites = readPlaylistLibraryState(prefs).favorites.map { it.source }.toHashSet()
        val showParent = prefs.getBoolean(
            AppPreferenceKeys.BROWSER_SHOW_PARENT_DIRECTORY_ENTRY,
            AppDefaults.Browser.showParentDirectoryEntry
        )
        val showChip = prefs.getBoolean(
            AppPreferenceKeys.BROWSER_SHOW_FILE_ICON_CHIP_BACKGROUND,
            AppDefaults.Browser.showFileIconChipBackground
        )
        val generation = browserLoadGeneration

        val items = buildList {
            if (showParent) {
                val parent = dir.parentFile
                add(
                    BrowserEntryUiItem(
                        key = parent?.absolutePath ?: dir.absolutePath,
                        title = "..",
                        subtitle = "Parent directory",
                        kind = BrowserEntryKind.PARENT_DIRECTORY
                    )
                )
            }
            if (query.isNotEmpty() && filtered.isEmpty()) {
                add(
                    BrowserEntryUiItem(
                        key = "search-empty",
                        title = "No results",
                        subtitle = "No entries match \"$query\"",
                        kind = BrowserEntryKind.SEARCH_EMPTY
                    )
                )
            }
            filtered.forEach { item ->
                val f = item.file
                val hint = if (item.isDirectory) {
                    null
                } else {
                    resolveDecoderArtworkHintForFileName(f.name, decoderExtensionHints)
                }
                val previewKind = if (item.isDirectory) null else browserPreviewKindForName(f.name)
                val kind = when {
                    item.kind == FileItem.Kind.Directory -> BrowserEntryKind.DIRECTORY
                    item.kind == FileItem.Kind.ArchiveZip -> BrowserEntryKind.ARCHIVE
                    hint == DecoderArtworkHint.TrackedFile -> BrowserEntryKind.TRACKED
                    hint == DecoderArtworkHint.GameFile -> BrowserEntryKind.GAME
                    previewKind == FilePreviewKind.Text -> BrowserEntryKind.PREVIEW_TEXT
                    previewKind == FilePreviewKind.Image -> BrowserEntryKind.PREVIEW_IMAGE
                    item.kind == FileItem.Kind.AudioFile -> BrowserEntryKind.AUDIO
                    else -> BrowserEntryKind.UNSUPPORTED
                }
                val subtitle = when {
                    item.kind == FileItem.Kind.Directory ->
                        folderSummaryCache[f.absolutePath] ?: "Loading..."
                    item.kind == FileItem.Kind.ArchiveZip ->
                        "ZIP archive \u2022 ${formatByteCount(item.size)}"
                    else -> {
                        val extUpper = inferredPrimaryExtensionForName(f.name)?.uppercase(Locale.ROOT) ?: "UNKNOWN"
                        "$extUpper \u2022 ${formatByteCount(item.size)}"
                    }
                }
                add(
                    BrowserEntryUiItem(
                        key = f.absolutePath,
                        title = f.name,
                        subtitle = subtitle,
                        kind = kind,
                        isPlaying = activeTrackPath == f.absolutePath,
                        isFavorite = favorites.contains(f.absolutePath)
                    )
                )
            }
        }

        val crumbs = buildBreadcrumbs(dir)
        val displayInfo = browserDisplayInfo(dir)
        fragment.submitDirectory(
            pathKey = dir.absolutePath,
            title = displayInfo.title,
            breadcrumbs = crumbs,
            entries = items,
            restoreScroll = restoreScroll,
            transition = transition,
            forceAppearAnimation = forceAppearAnimation,
            showFileIconChipBackground = showChip,
            displayPath = displayInfo.displayPath,
            storageLabelOverride = displayInfo.storageLabelOverride,
            pathIconRes = displayInfo.pathIconRes
        )

        val missingSummaries = filtered
            .filter { it.kind == FileItem.Kind.Directory }
            .filter { !folderSummaryCache.containsKey(it.file.absolutePath) }
        if (missingSummaries.isNotEmpty()) {
            ioExecutor.execute {
                val computed = LinkedHashMap<String, String>()
                missingSummaries.forEach { item ->
                    computed[item.file.absolutePath] = runCatching { buildFolderSummary(item.file) }
                        .getOrDefault("0 files")
                }
                mainHandler.post {
                    if (browserLoadGeneration != generation) return@post
                    folderSummaryCache.putAll(computed)
                    val current = browserFragment()
                    if (current != null && current.isAdded) {
                        current.updateFolderSummaries(computed)
                    }
                }
            }
        }
    }

    private fun buildBreadcrumbs(dir: File): List<Pair<String, String>> {
        val rootPath = Environment.getExternalStorageDirectory().absolutePath
        val result = mutableListOf<Pair<String, String>>()
        var cursor: File? = dir
        while (cursor != null) {
            val label = if (cursor.absolutePath == rootPath) "Internal" else cursor.name.ifBlank { "/" }
            result.add(0, label to cursor.absolutePath)
            if (cursor.absolutePath == rootPath) break
            cursor = cursor.parentFile
        }
        return result
    }

    private fun restoreSessionPreview() {
        val prefs = activity.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
        val sourceId = prefs.getString(AppPreferenceKeys.SESSION_RESUME_SOURCE_ID, null)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: return

        activeTrackPath = sourceId
        val fallbackTitle = inferredDisplayTitleForName(File(sourceId).name)
        activeTrackTitle = prefs.getString(AppPreferenceKeys.SESSION_RESUME_TITLE, null)
            ?.takeIf { it.isNotBlank() } ?: fallbackTitle
        activeTrackArtist = prefs.getString(AppPreferenceKeys.SESSION_RESUME_ARTIST, null)
            ?.takeIf { it.isNotBlank() } ?: "Unknown Artist"
        activeTrackDecoder = runCatching { NativeBridge.getCurrentDecoderName().takeIf { it.isNotBlank() } }.getOrNull()
        activeTrackPosition = prefs.getFloat(AppPreferenceKeys.SESSION_RESUME_POSITION_SECONDS, 0f).toDouble()
        activeTrackDuration = prefs.getFloat(AppPreferenceKeys.SESSION_RESUME_DURATION_SECONDS, 0f).toDouble()
        hasTrackLoaded = true
        pushPlaybackUiState(isPlaying = false)
    }

    private fun loadAndPlayTrack(
        path: String,
        title: String?,
        artist: String?,
        forcedDecoderName: String? = null,
        sourceIdOverride: String? = null,
        subtuneIndex: Int? = null,
        clearQueue: Boolean = true
    ) {
        val main = activity as? MainActivity ?: return
        runCatching {
            if (!forcedDecoderName.isNullOrBlank()) {
                NativeBridge.loadAudioWithDecoder(path, forcedDecoderName)
            } else {
                main.loadAudio(path)
            }
            if (subtuneIndex != null && subtuneIndex > 0) {
                runCatching { NativeBridge.selectSubtune(subtuneIndex) }
            }
            main.startEngine()
            runCatching { main.consumeNaturalEndEvent() }
            if (clearQueue) {
                activePlaylist = null
                activePlaylistEntryId = null
                activePlaylistShuffleActive = false
            }
            activeTrackSourceId = sourceIdOverride ?: path
            activeTrackSubtuneIndex = subtuneIndex
            activeTrackPath = path
            activeTrackTitle = main.getTrackTitle().ifBlank {
                title?.takeIf { it.isNotBlank() } ?: inferredDisplayTitleForName(File(path).name)
            }
            activeTrackArtist = main.getTrackArtist().ifBlank {
                artist?.takeIf { it.isNotBlank() } ?: "Unknown Artist"
            }
            activeTrackDecoder = forcedDecoderName?.takeIf { it.isNotBlank() }
                ?: runCatching { NativeBridge.getCurrentDecoderName().takeIf { it.isNotBlank() } }.getOrNull()
            activeTrackDuration = main.getDuration().coerceAtLeast(0.0)
            activeTrackPosition = 0.0
            hasTrackLoaded = true
            pushPlaybackUiState(isPlaying = true)
            recordRecentPlayedFile(path, activeTrackTitle, activeTrackArtist, activeTrackDecoder)
            (activity.supportFragmentManager.findFragmentByTag(tagFor(MainView.Playlists)) as? LibraryXmlFragment)?.refreshPlayingRows()
        }.onFailure { err ->
            Toast.makeText(activity, "Playback failed: ${err.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun playStoredPlaylist(playlist: StoredPlaylist, shuffle: Boolean, entryId: String? = null) {
        if (playlist.entries.isEmpty()) {
            Toast.makeText(activity, "No tracks in playlist", Toast.LENGTH_SHORT).show()
            return
        }
        val session = playbackSession
        val activated = runCatching {
            if (shuffle) {
                session?.activate(playlist, shuffle = true)
                    ?: playlist.copy(entries = playlist.entries.shuffled())
            } else {
                val targetId = entryId ?: playlist.entries.first().id
                session?.activate(playlist, shuffle = false, entryId = targetId, reorder = false) ?: playlist
            }
        }.getOrElse {
            if (shuffle) playlist.copy(entries = playlist.entries.shuffled()) else playlist
        }
        val target = if (shuffle) {
            activated.entries.firstOrNull()
        } else {
            activated.entries.firstOrNull { it.id == (entryId ?: playlist.entries.first().id) }
                ?: activated.entries.firstOrNull()
        } ?: return
        activePlaylist = activated
        activePlaylistEntryId = target.id
        activePlaylistShuffleActive = shuffle
        playQueueEntry(target)
    }

    private fun playQueueEntry(entry: PlaylistTrackEntry) {
        val resolvedLocal = resolvePlaylistEntryLocalFile(entry.source)
        val localFile = resolvedLocal?.takeIf { it.exists() && it.isFile }
        val cachedFile = if (localFile == null) {
            val cacheRoot = File(activity.cacheDir, REMOTE_SOURCE_CACHE_DIR)
            (findExistingCachedFileForSource(cacheRoot, entry.source)
                ?: entry.requestUrlHint?.let { findExistingCachedFileForSource(cacheRoot, it) })
                ?.takeIf { it.exists() && it.isFile }
        } else null
        val playable = localFile ?: cachedFile
        if (playable == null && resolvedLocal != null) {
            Toast.makeText(activity, "Playlist entry is not available", Toast.LENGTH_SHORT).show()
            return
        }
        loadAndPlayTrack(
            path = playable?.absolutePath ?: entry.source,
            title = entry.effectiveTitle,
            artist = entry.artist,
            sourceIdOverride = entry.source,
            subtuneIndex = entry.subtuneIndex,
            clearQueue = false
        )
    }

    private fun playAdjacentQueueEntry(offset: Int): Boolean {
        val playlist = activePlaylist ?: return false
        val currentId = activePlaylistEntryId ?: return false
        val entries = playlist.entries
        if (entries.isEmpty()) return false
        val session = playbackSession
        val targetIndex = session?.adjacent(currentId, offset, wrap = true)?.first
            ?: run {
                val currentIndex = entries.indexOfFirst { it.id == currentId }
                if (currentIndex < 0) return false
                (currentIndex + offset + entries.size) % entries.size
            }
        val target = entries.getOrNull(targetIndex) ?: return false
        activePlaylistEntryId = target.id
        runCatching {
            session?.activate(
                playlist,
                shuffle = activePlaylistShuffleActive,
                entryId = target.id,
                reorder = false
            )
        }
        playQueueEntry(target)
        return true
    }

    private fun syncLivePlaybackUi() {
        if (!hasTrackLoaded) return
        val main = activity as? MainActivity ?: return
        val playing = runCatching { main.isEnginePlaying() }.getOrDefault(false)
        if (playing) {
            activeTrackPosition = runCatching { main.getPosition() }.getOrDefault(activeTrackPosition)
            val dur = runCatching { main.getDuration() }.getOrDefault(activeTrackDuration)
            if (dur > 0.0) activeTrackDuration = dur
        }
        val liveTitle = runCatching { main.getTrackTitle() }.getOrDefault("").trim()
        val liveArtist = runCatching { main.getTrackArtist() }.getOrDefault("").trim()
        var metadataChanged = false
        if (liveTitle.isNotBlank() && liveTitle != activeTrackTitle) {
            activeTrackTitle = liveTitle
            metadataChanged = true
        }
        if (liveArtist.isNotBlank() && liveArtist != activeTrackArtist) {
            activeTrackArtist = liveArtist
            metadataChanged = true
        }
        if (metadataChanged) refreshHomeFragment()
        pushPlaybackUiState(isPlaying = playing)
    }

    private fun pushPlaybackUiState(isPlaying: Boolean) {
        val ext = activeTrackPath?.let { inferredPrimaryExtensionForName(File(it).name) }
            ?.uppercase(Locale.ROOT)
            ?: "AUDIO"
        val posText = formatClock(activeTrackPosition)
        val durText = if (activeTrackDuration > 0.0) formatClock(activeTrackDuration) else "--:--"
        val progress = if (activeTrackDuration > 0.0) {
            (activeTrackPosition / activeTrackDuration).toFloat().coerceIn(0f, 1f)
        } else {
            0f
        }
        val placeholderIcon = placeholderArtworkDrawableResIdForFile(
            file = activeTrackPath?.let(::File),
            decoderName = activeTrackDecoder
        )

        renderMiniPlayer(
            MiniPlayerViewController.UiState(
                visible = hasTrackLoaded,
                title = activeTrackTitle,
                artist = activeTrackArtist,
                metaLine = "$ext • $posText / $durText",
                isPlaying = isPlaying,
                progressFraction = progress,
                placeholderIconRes = placeholderIcon
            )
        )
        renderExpandedPlayer(
            PlayerViewController.UiState(
                title = activeTrackTitle,
                artistAlbum = activeTrackArtist,
                techSummary = activeTrackDecoder?.takeIf { it.isNotBlank() }?.let { "$it • $ext" } ?: ext,
                positionSeconds = activeTrackPosition,
                durationSeconds = activeTrackDuration,
                isPlaying = isPlaying,
                repeatBadge = when (activeRepeatMode) {
                    RepeatMode.None -> null
                    RepeatMode.Track -> "1"
                    RepeatMode.Playlist -> "All"
                    RepeatMode.Subtune -> "S"
                    RepeatMode.LoopPoint -> "L"
                },
                placeholderIconRes = placeholderIcon
            )
        )
    }

    private fun setupInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.mainShellRoot) { _, insets ->
            val sysBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            lastBottomInsetPx = sysBars.bottom
            (binding.miniPlayerOverlayContainer.layoutParams as? FrameLayout.LayoutParams)?.let { lp ->
                lp.bottomMargin = sysBars.bottom
                binding.miniPlayerOverlayContainer.layoutParams = lp
            }
            updateChildBottomInsets()
            insets
        }
    }

    private fun updateChildBottomInsets() {
        val miniHeight = if (binding.miniPlayerOverlayContainer.isVisible) {
            (84 * activity.resources.displayMetrics.density).toInt()
        } else {
            0
        }
        val extraBottom = lastBottomInsetPx + miniHeight
        activity.supportFragmentManager.fragments.forEach { fragment ->
            when (fragment) {
                is HomeXmlFragment -> fragment.setBottomContentPaddingPx(extraBottom)
                is FileBrowserXmlFragment -> fragment.setBottomContentPaddingPx(extraBottom)
                is SettingsHostXmlFragment -> fragment.applyBottomInset(extraBottom)
                is NetworkBrowserXmlFragment -> fragment.applyBottomInset(extraBottom)
                is LibraryXmlFragment -> fragment.applyBottomInset(extraBottom)
            }
        }
    }

    private fun defaultMiniCallbacks() = object : MiniPlayerViewController.Callbacks {
        override fun onExpand() = setPlayerExpanded(true)
        override fun onPlayPause() {
            val main = activity as? MainActivity ?: return
            val playing = runCatching { main.isEnginePlaying() }.getOrDefault(false)
            if (playing) {
                main.stopEngine()
            } else {
                activeTrackPath?.let { path ->
                    runCatching {
                        if (main.getDuration() <= 0.0) main.loadAudio(path)
                        main.startEngine()
                    }
                }
            }
            syncLivePlaybackUi()
        }

        override fun onStop() {
            (activity as? MainActivity)?.stopEngine()
            hasTrackLoaded = false
            activeTrackPath = null
            activeTrackSourceId = null
            activeTrackSubtuneIndex = null
            activePlaylist = null
            activePlaylistEntryId = null
            activePlaylistShuffleActive = false
            refreshHomeFragment()
            (activity.supportFragmentManager.findFragmentByTag(tagFor(MainView.Playlists)) as? LibraryXmlFragment)?.refreshPlayingRows()
            binding.miniPlayerOverlayContainer.isVisible = false
            updateChildBottomInsets()
        }

        override fun onPrevious() { playAdjacentQueueEntry(-1) }
        override fun onNext() { playAdjacentQueueEntry(1) }
        override fun onDismissWhenPaused() = onStop()
    }

    private fun defaultPlayerCallbacks() = object : PlayerViewController.Callbacks {
        override fun onCollapse() = setPlayerExpanded(false)
        override fun onOutputRouteClick() = Unit
        override fun onOpenPlaylist() {
            setPlayerExpanded(false)
            selectDestination(MainView.Playlists)
        }

        override fun onAddToPlaylist() {
            val path = activeTrackPath ?: return
            showAddToPlaylistDialog(path, activeTrackTitle, activeTrackArtist)
        }

        override fun onAudioEffects() {
            AudioEffectsXmlDialog.show(activity, AudioEffectsXmlState(), onStateChanged = {})
        }

        override fun onChannelControls() {
            val chCount = (activity as? MainActivity)?.let { runCatching { it.getTrackChannelCount() }.getOrDefault(2) } ?: 2
            val coreCh = (1..chCount.coerceAtLeast(1)).map { ChannelToggleState("ch_$it", "Channel $it") }
            ChannelControlsXmlDialog.show(activity, coreChannels = coreCh, onToggleMaster = { _, _ -> }, onToggleCore = { _, _ -> }, onUnmuteAll = {})
        }

        override fun onVisualizations() {
            VisualizationPickerXmlDialogs.showOptionsSheet(
                context = activity,
                currentMode = VisualizationMode.Bars,
                onOpenSettings = {
                    setPlayerExpanded(false)
                    selectDestination(MainView.Settings)
                }
            )
        }

        override fun onTrackInfo() {
            val main = activity as? MainActivity
            val sr = main?.let { runCatching { it.getTrackSampleRate() }.getOrDefault(0) } ?: 0
            val ch = main?.let { runCatching { it.getTrackChannelCount() }.getOrDefault(0) } ?: 0
            val rows = listOf(
                "Filename" to (activeTrackPath?.let { File(it).name } ?: "Unknown"),
                "Title" to activeTrackTitle,
                "Artist" to activeTrackArtist,
                "Decoder" to (activeTrackDecoder ?: "Unknown"),
                "Sample rate" to if (sr > 0) "$sr Hz" else "Unknown",
                "Channels" to if (ch > 0) "$ch ch" else "Unknown",
                "Length" to if (activeTrackDuration > 0.0) formatClock(activeTrackDuration) else "Unknown"
            )
            TrackInfoXmlDialog.show(activity, listOf(TrackInfoXmlDialog.InfoSection("Track and decoder info", rows)))
        }

        override fun onDecoderSettings() {
            setPlayerExpanded(false)
            selectDestination(MainView.Settings)
        }

        override fun onExportAudio() {
            val path = activeTrackPath
            if (path != null) {
                showExportAudioDialog(path, activeTrackTitle, activeTrackArtist)
            } else {
                AudioExportXmlDialog.show(
                    context = activity,
                    sourceTitle = activeTrackTitle.ifBlank { "Track" },
                    suggestedBaseName = activeTrackTitle.ifBlank { "export" },
                    sourceMeta = activeTrackArtist,
                    durationText = if (activeTrackDuration > 0.0) formatClock(activeTrackDuration) else ""
                ) { _, handle ->
                    handle.dismiss()
                    Toast.makeText(activity, "Export queued", Toast.LENGTH_SHORT).show()
                }
            }
        }

        override fun onSubtuneClick() = Unit
        override fun onSeekToSeconds(seconds: Double) {
            (activity as? MainActivity)?.seekTo(seconds)
            activeTrackPosition = seconds
            syncLivePlaybackUi()
        }

        override fun onStop() {
            setPlayerExpanded(false)
            defaultMiniCallbacks().onStop()
        }

        override fun onPrevious(forceTrack: Boolean) {
            if (!forceTrack && activeTrackPosition > 3.0) {
                (activity as? MainActivity)?.seekTo(0.0)
                activeTrackPosition = 0.0
                syncLivePlaybackUi()
            } else {
                playAdjacentQueueEntry(-1)
            }
        }
        override fun onPlayPause() = defaultMiniCallbacks().onPlayPause()
        override fun onNext(forceTrack: Boolean) {
            playAdjacentQueueEntry(1)
        }
        override fun onCycleRepeat() {
            val main = activity as? MainActivity ?: return
            val flags = runCatching { main.getRepeatModeCapabilities() }.getOrDefault(0)
            val next = cycleRepeatModeValue(activeRepeatMode, flags) ?: return
            activeRepeatMode = next
            runCatching { main.setRepeatMode(next.nativeValue) }
            syncLivePlaybackUi()
        }
    }

    private fun tagFor(view: MainView): String = "xml_shell_${view.name.lowercase()}"

    private fun formatClock(seconds: Double): String {
        val total = seconds.toLong().coerceAtLeast(0L)
        return String.format(Locale.US, "%02d:%02d", total / 60L, total % 60L)
    }

    companion object {
        private const val STATE_ACTIVE_VIEW = "xml_shell_active_view"
        private const val STATE_PLAYER_EXPANDED = "xml_shell_player_expanded"
        private const val TAG_LIBRARY = "xml_shell_library"
        private const val REQUEST_STORAGE_PERMISSION = 9001
        private const val REQUEST_NOTIFICATION_PERMISSION = 9002

        fun isXmlUiEnabled(context: Context): Boolean {
            return context.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean("ui_use_xml_views", true)
        }
    }
}
