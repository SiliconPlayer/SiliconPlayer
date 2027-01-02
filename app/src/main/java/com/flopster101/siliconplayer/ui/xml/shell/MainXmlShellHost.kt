package com.flopster101.siliconplayer.ui.xml.shell

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Bitmap
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.ResultReceiver
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnPreDraw
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import com.flopster101.siliconplayer.mainViewOrder
import com.flopster101.siliconplayer.samePath
import com.flopster101.siliconplayer.CorePlaybackSession
import com.flopster101.siliconplayer.CorePreferenceKeys
import com.flopster101.siliconplayer.DECODER_NOTICE_MISSING_SOUNDFONT
import com.flopster101.siliconplayer.DECODER_NOTICE_SOUNDFONT_FAILED
import com.flopster101.siliconplayer.FluidSynthConfig
import com.flopster101.siliconplayer.FluidSynthDefaults
import com.flopster101.siliconplayer.PlaylistMetadataRefresher
import com.flopster101.siliconplayer.RepeatMode
import com.flopster101.siliconplayer.cycleRepeatModeValue
import com.flopster101.siliconplayer.effectiveTitle
import com.flopster101.siliconplayer.resolvePlaylistEntryLocalFile
import com.flopster101.siliconplayer.PROGRESSIVE_REMOTE_SOURCE_CACHE_DIR
import com.flopster101.siliconplayer.REMOTE_SOURCE_CACHE_DIR
import com.flopster101.siliconplayer.clearArchiveCacheNowAction
import com.flopster101.siliconplayer.clearUrlCacheNowAction
import com.flopster101.siliconplayer.pluginNameForCoreName
import com.flopster101.siliconplayer.data.findExistingCachedFileForSource
import com.flopster101.siliconplayer.AppDefaults
import com.flopster101.siliconplayer.BrowserLaunchState
import com.flopster101.siliconplayer.BrowserNameSortMode
import com.flopster101.siliconplayer.persistRememberedBrowserLaunchState
import com.flopster101.siliconplayer.readRememberedBrowserLaunchState
import com.flopster101.siliconplayer.FilePreviewKind
import com.flopster101.siliconplayer.data.FileItem
import com.flopster101.siliconplayer.data.FileRepository
import com.flopster101.siliconplayer.data.ensureArchiveMounted
import com.flopster101.siliconplayer.data.readZipEntrySizesForDirectory
import com.flopster101.siliconplayer.extensionCandidatesForName
import com.flopster101.siliconplayer.ui.screens.isBrowserVideoExtension
import com.flopster101.siliconplayer.ui.screens.browserPreviewKindForName
import com.flopster101.siliconplayer.ui.screens.buildTrackTechnicalInfo
import com.flopster101.siliconplayer.ui.screens.formatBitrate
import com.flopster101.siliconplayer.ui.screens.formatSampleRateForDetails
import com.flopster101.siliconplayer.ui.screens.formatFileSize
import com.flopster101.siliconplayer.ui.screens.buildFolderSummary
import com.flopster101.siliconplayer.ui.screens.matchesBrowserSearchQuery
import com.flopster101.siliconplayer.AppPreferenceKeys
import com.flopster101.siliconplayer.platform.AudioOutputRouteInfo
import com.flopster101.siliconplayer.platform.AudioOutputRouteType
import com.flopster101.siliconplayer.platform.resolveCurrentAudioOutputRoute
import com.flopster101.siliconplayer.platform.AndroidAudioRouteManager
import com.flopster101.siliconplayer.platform.CorePreferences
import com.flopster101.siliconplayer.platform.AndroidPlaylistRefreshNotifier
import com.flopster101.siliconplayer.platform.DefaultTrackProbeSupport
import com.flopster101.siliconplayer.platform.androidArtworkCacheSupport
import com.flopster101.siliconplayer.formatDisplayArtist
import com.flopster101.siliconplayer.sanitizeRemoteCachedMetadataTitle
import com.flopster101.siliconplayer.stripRemoteCacheHashPrefix
import com.flopster101.siliconplayer.decodePercentEncodedForDisplay
import com.flopster101.siliconplayer.effectiveTrackMetadata
import com.flopster101.siliconplayer.resolveActivePlaylistMetadataEntry
import com.flopster101.siliconplayer.readNativeTrackSnapshot
import com.flopster101.siliconplayer.snapshotAppearsValid
import com.flopster101.siliconplayer.NativeTrackSnapshot
import com.flopster101.siliconplayer.formatTime
import com.flopster101.siliconplayer.formatTimeForMini
import com.flopster101.siliconplayer.resolveMiniPlayerTitle
import com.flopster101.siliconplayer.resolveMiniPlayerArtist
import com.flopster101.siliconplayer.subtuneBadgeText
import com.flopster101.siliconplayer.FormatLabel
import com.flopster101.siliconplayer.readCurrentFormatLabel
import com.flopster101.siliconplayer.DecoderNames
import com.flopster101.siliconplayer.FilenameDisplayMode
import com.flopster101.siliconplayer.SubtuneTransportState
import com.flopster101.siliconplayer.SubtuneEntry
import com.flopster101.siliconplayer.readSubtuneEntries
import com.flopster101.siliconplayer.resolveNextRepeatMode
import com.flopster101.siliconplayer.resolveActiveRepeatMode
import com.flopster101.siliconplayer.showRepeatModeToast
import com.flopster101.siliconplayer.PlaybackEndAction
import com.flopster101.siliconplayer.PlaybackEndEvent
import com.flopster101.siliconplayer.PlaybackService
import com.flopster101.siliconplayer.clearManualSmbSessionCredentialCache
import com.flopster101.siliconplayer.decoderFallbackMessage
import com.flopster101.siliconplayer.loadPluginConfigurations
import com.flopster101.siliconplayer.playback.syncPlaybackServiceFromUiState
import com.flopster101.siliconplayer.pushStoredCorePreferencesToNative
import com.flopster101.siliconplayer.endAction
import com.flopster101.siliconplayer.canSeekPlayback
import com.flopster101.siliconplayer.hasReliableDuration
import com.flopster101.siliconplayer.supportsLiveRepeatMode
import com.flopster101.siliconplayer.supportsChannelScopeVisualization
import com.flopster101.siliconplayer.PLAYBACK_CAP_SEEK
import com.flopster101.siliconplayer.PLAYBACK_CAP_RELIABLE_DURATION
import com.flopster101.siliconplayer.PLAYBACK_CAP_LIVE_REPEAT_MODE
import com.flopster101.siliconplayer.REPEAT_CAP_ALL
import com.flopster101.siliconplayer.isPlaylistSubtunePinned
import com.flopster101.siliconplayer.pinnedTransportSubtuneCount
import com.flopster101.siliconplayer.pinnedTransportSubtuneIndex
import com.flopster101.siliconplayer.resolvePreviousTrackAction
import com.flopster101.siliconplayer.PreviousTrackAction
import com.flopster101.siliconplayer.canOpenCoreSettingsForDecoder
import com.flopster101.siliconplayer.peekCachedArtworkBitmapForSource
import com.flopster101.siliconplayer.loadArtworkBitmapForSource
import com.flopster101.siliconplayer.saveBitmapToRecentArtworkCache
import com.flopster101.siliconplayer.ensureRecentArtworkThumbnailCached
import com.flopster101.siliconplayer.sanitizePlaylistTrackRequestUrlHint
import com.flopster101.siliconplayer.upsertFavoriteTrack
import com.flopster101.siliconplayer.readStoredPlaylistFromJson
import com.flopster101.siliconplayer.writeStoredPlaylistToJson
import com.flopster101.siliconplayer.removeFavoriteTrack
import android.os.SystemClock
import com.flopster101.siliconplayer.checkStoragePermission
import com.flopster101.siliconplayer.openAllFilesAccessSettings
import com.flopster101.siliconplayer.storageRuntimePermissionsForCurrentApi
import com.flopster101.siliconplayer.DecoderArtworkHint
import com.flopster101.siliconplayer.DomainStoreDirs
import com.flopster101.siliconplayer.HomePinnedEntry
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import com.flopster101.siliconplayer.ManualRemoteOpenResult
import com.flopster101.siliconplayer.RemoteLoadPhase
import com.flopster101.siliconplayer.RemoteLoadUiState
import com.flopster101.siliconplayer.remoteLoadProgressLabel
import com.flopster101.siliconplayer.SOURCE_CACHE_MAX_BYTES_DEFAULT
import com.flopster101.siliconplayer.SOURCE_CACHE_MAX_TRACKS_DEFAULT
import com.flopster101.siliconplayer.downloadRemoteUrlToCache
import com.flopster101.siliconplayer.downloadSmbSourceToCache
import com.flopster101.siliconplayer.executeManualRemoteOpen
import com.flopster101.siliconplayer.resolveManualSourceInput
import com.flopster101.siliconplayer.MainActivity
import com.flopster101.siliconplayer.MainView
import com.flopster101.siliconplayer.NativeBridge
import com.flopster101.siliconplayer.SiliconCoreBridge
import com.flopster101.siliconplayer.PINNED_HOME_ENTRIES_LIMIT
import com.flopster101.siliconplayer.PlaylistTrackEntry
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.RECENT_FILES_LIMIT_DEFAULT
import com.flopster101.siliconplayer.buildUpdatedRecentPlayedTracks
import com.flopster101.siliconplayer.RECENT_FOLDERS_LIMIT_DEFAULT
import com.flopster101.siliconplayer.RecentPathEntry
import com.flopster101.siliconplayer.StoredPlaylist
import com.flopster101.siliconplayer.SettingsRoute
import com.flopster101.siliconplayer.VisualizationFullscreenMode
import com.flopster101.siliconplayer.VisualizationMode
import com.flopster101.siliconplayer.isVisualizationModeSelectable
import com.flopster101.siliconplayer.playlistContainsTrack
import com.flopster101.siliconplayer.parseEnabledVisualizationModes
import com.flopster101.siliconplayer.selectableVisualizationModes
import com.flopster101.siliconplayer.ui.screens.FullscreenTickerPrefs
import com.flopster101.siliconplayer.ui.visualization.gl.SiliconVisNativeBridge
import com.flopster101.siliconplayer.ui.xml.common.PlayerAnimations
import com.flopster101.siliconplayer.ui.xml.common.XmlAnimationScale
import com.flopster101.siliconplayer.ui.xml.visualization.FullscreenVisualizationXmlController
import com.flopster101.siliconplayer.ui.xml.visualization.VisualizerXmlRenderer
import com.flopster101.siliconplayer.buildDecoderExtensionArtworkHintMap
import com.flopster101.siliconplayer.databinding.ActivityMainShellBinding
import com.flopster101.siliconplayer.databinding.ViewFullscreenVisualizationBinding
import com.flopster101.siliconplayer.databinding.ViewPlayerScreenBinding
import com.flopster101.siliconplayer.formatByteCount
import com.flopster101.siliconplayer.inferredDisplayTitleForName
import com.flopster101.siliconplayer.inferredPrimaryExtensionForName
import com.flopster101.siliconplayer.isSupportedPlaylistFile
import com.flopster101.siliconplayer.isSupportedPlaylistFileName
import com.flopster101.siliconplayer.buildImportedPlaylist
import com.flopster101.siliconplayer.parsePlaylistFileDocument
import com.flopster101.siliconplayer.resolveAdjacentIndex
import com.flopster101.siliconplayer.isRemoteQueuePlaybackSource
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
import com.flopster101.siliconplayer.ui.xml.browser.resolveXmlBrowserLocationRoot
import com.flopster101.siliconplayer.ui.xml.browser.resolveXmlBrowserUpDirectory
import com.flopster101.siliconplayer.ui.xml.browser.NetworkBrowserXmlFragment
import com.flopster101.siliconplayer.ui.xml.browser.RemoteBrowserXmlController
import com.flopster101.siliconplayer.ui.xml.dialogs.AudioEffectsXmlDialog
import com.flopster101.siliconplayer.ui.xml.dialogs.AudioEffectsXmlSession
import com.flopster101.siliconplayer.VolumeDatabase
import com.flopster101.siliconplayer.PlaylistLibraryState
import com.flopster101.siliconplayer.platform.AndroidAppPreferences
import com.flopster101.siliconplayer.readPluginVolumeForDecoder
import com.flopster101.siliconplayer.writePluginVolumeForDecoder
import com.flopster101.siliconplayer.audio.EffectChainScopeTarget
import com.flopster101.siliconplayer.audio.applyEffectChainToNative
import com.flopster101.siliconplayer.audio.applySpatializerConfigToNative
import com.flopster101.siliconplayer.audio.queryEffectDescriptors
import com.flopster101.siliconplayer.audio.readBypassAllEffects
import com.flopster101.siliconplayer.audio.readEffectChainSections
import com.flopster101.siliconplayer.audio.readEffectPresets
import com.flopster101.siliconplayer.audio.readSpatializerConfig
import com.flopster101.siliconplayer.audio.resolveEffectiveEffectChain
import com.flopster101.siliconplayer.audio.resolveEffectiveEffectChainForPrefs
import com.flopster101.siliconplayer.audio.shouldShowSpatializerNode
import com.flopster101.siliconplayer.audio.writeBypassAllEffects
import com.flopster101.siliconplayer.audio.writeCoreEffectChain
import com.flopster101.siliconplayer.audio.writeEffectPresets
import com.flopster101.siliconplayer.audio.writeGlobalEffectChain
import com.flopster101.siliconplayer.audio.writePlaylistEffectChain
import com.flopster101.siliconplayer.audio.writeSongEffectChain
import com.flopster101.siliconplayer.ui.xml.dialogs.AudioOutputDetailsXmlDialog
import com.flopster101.siliconplayer.ui.xml.dialogs.PlayerSelectorsXmlDialogs
import com.flopster101.siliconplayer.export.AudioExportDialogSource
import com.flopster101.siliconplayer.ui.xml.dialogs.AudioExportXmlDialogController
import com.flopster101.siliconplayer.platform.AndroidAudioExportSession
import com.flopster101.siliconplayer.GmeDefaults
import com.flopster101.siliconplayer.ui.xml.dialogs.AddToPlaylistSheetHandle
import com.flopster101.siliconplayer.ui.xml.dialogs.ChannelControlsXmlDialog
import com.flopster101.siliconplayer.ui.xml.dialogs.DirectoryTreeXmlSheet
import com.flopster101.siliconplayer.ui.xml.dialogs.PlayWithXmlDialog
import com.flopster101.siliconplayer.ui.xml.dialogs.PlaylistXmlDialogs
import com.flopster101.siliconplayer.appendStoredPlaylistEntries
import com.flopster101.siliconplayer.FAVORITES_PLAYLIST_ID
import com.flopster101.siliconplayer.removeStoredPlaylistEntry
import com.flopster101.siliconplayer.ui.xml.dialogs.TrackInfoXmlDialog
import com.flopster101.siliconplayer.ui.xml.dialogs.UrlOrPathXmlDialog
import com.flopster101.siliconplayer.ui.xml.dialogs.showNoSoundFontDialog
import com.flopster101.siliconplayer.ui.xml.dialogs.VisualizationPickerXmlDialogs
import com.flopster101.siliconplayer.ui.xml.home.HomeXmlFragment
import com.flopster101.siliconplayer.ui.xml.library.LibraryXmlFragment
import com.flopster101.siliconplayer.ui.xml.player.PlayerViewController
import com.flopster101.siliconplayer.ui.xml.settings.SettingsHostXmlFragment
import com.flopster101.siliconplayer.ui.xml.settings.SoundFontDownloadXmlController
import com.flopster101.siliconplayer.soundfont.SoundFontStore
import com.flopster101.siliconplayer.writePinnedHomeEntries
import com.flopster101.siliconplayer.readNetworkNodes
import com.flopster101.siliconplayer.resolveNetworkNodeHttpRootPath
import com.flopster101.siliconplayer.resolveNetworkNodeSourceId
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
    private val shellPrefs: CorePreferences by lazy {
        activity.applicationContext.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
    }
    private val shellAppPrefs: AndroidAppPreferences by lazy { AndroidAppPreferences(shellPrefs) }
    private val audioRouteManager: AndroidAudioRouteManager by lazy { AndroidAudioRouteManager(activity) }
    private var lastAppliedExtraBottomPx: Int = -1
    private var fullscreenVizWasVisible: Boolean = false
    private val cachedSupportedExtensions: Set<String> by lazy {
        runCatching {
            (activity as? MainActivity)?.getSupportedExtensions()
                ?.map { it.lowercase(Locale.ROOT) }
                ?.toSet()
                .orEmpty()
        }.getOrDefault(emptySet())
    }
    private data class DirectNavKey(
        val anchorPath: String,
        val dirPath: String?,
        val fileCount: Int,
        val wrap: Boolean
    )
    private var lastDirectNavKey: DirectNavKey? = null
    private var cachedDirectNavPrev: Boolean = false
    private var cachedDirectNavNext: Boolean = false
    private var lastSwipeKeysKey: Triple<String, String?, Int>? = null
    private var cachedSwipePrevKey: String? = null
    private var cachedSwipeNextKey: String? = null
    private var cachedBrowserFavorites: Set<String> = emptySet()
    private var activeView: MainView = MainView.Home
    private var previousNonSettingsView: MainView = MainView.Home
    private var isPlayerExpanded: Boolean = false
    private var collapseDragInProgress: Boolean = false
    private var lastBottomInsetPx: Int = 0
    private val prewarmQueue = ArrayDeque<MainView>()
    private var prewarmScheduled: Boolean = false
    private var prewarmIdleHandler: android.os.MessageQueue.IdleHandler? = null
    private val prewarmRunnable = Runnable { prewarmNextFragmentWhenIdle() }

    private var currentBrowserDir: File = Environment.getExternalStorageDirectory()
    private var browserSelectedLocationRoot: String? = null
    private var isBrowserAtLocationsHome: Boolean = false
    private var currentBrowserSearch: String = ""
    private val folderSummaryCache = HashMap<String, String>()
    private var browserLoadGeneration: Int = 0
    private var currentBrowserListingDir: String? = null
    private var currentBrowserListing: List<FileItem> = emptyList()
    private var browserListingThumbnailPreference = AppDefaults.Browser.showLocalThumbnailPreviews
    private val showLocalBrowserThumbnails: Boolean
        get() = shellPrefs.getBoolean(
            AppPreferenceKeys.BROWSER_SHOW_LOCAL_THUMBNAIL_PREVIEWS,
            AppDefaults.Browser.showLocalThumbnailPreviews
        )
    private var visiblePlayableFiles: List<File> = emptyList()
    private var visiblePlayableDirPath: String? = null
    private var playableContextGeneration: Int = 0
    private var swipePrevTrackKey: String? = null
    private var swipeNextTrackKey: String? = null
    private var swipePrevArtwork: Bitmap? = null
    private var swipeNextArtwork: Bitmap? = null
    private var swipeArtworkGeneration: Int = 0
    private var browserLoadingDirPath: String? = null
    private var browserReturnView: MainView = MainView.Home
    private val xmlArchiveMounts = HashMap<String, XmlArchiveMountInfo>()
    private val remoteBrowserController: RemoteBrowserXmlController by lazy {
        RemoteBrowserXmlController(
            activity = activity,
            fragmentProvider = ::browserFragment,
            callbacks = object : RemoteBrowserXmlController.Callbacks {
                override fun onOpenRemoteSource(
                    input: String,
                    forceCaching: Boolean,
                    title: String?,
                    forcedDecoderName: String?
                ) {
                    openRemoteTrack(
                        input = input,
                        forceCaching = forceCaching,
                        title = title,
                        forcedDecoderName = forcedDecoderName
                    )
                }

                override fun onPlayWith(name: String, onSelectCore: (String) -> Unit) {
                    showPlayWithPicker(name, localFile = null, onSelectCore = onSelectCore)
                }

                override fun onAddToPlaylist(sourceId: String, title: String) {
                    showAddToPlaylistDialog(sourceId, title, artist = null)
                }

                override fun onToggleFavorite(sourceId: String, title: String) {
                    toggleFavoriteSource(sourceId, title, artist = null)
                }

                override fun onPinHome(sourceId: String, isFolder: Boolean, title: String?) {
                    togglePinnedHomeEntry(sourceId, isFolder = isFolder, title = title)
                }

                override fun onOpenCachedArchive(archiveFile: File) {
                    remoteBrowserController.clearMode()
                    openArchiveInBrowser(archiveFile)
                }

                override fun onOpenCachedPlaylist(playlistFile: File) {
                    openLocalPlaylistFile(playlistFile)
                }

                override fun onExitRemoteBrowser() {
                    remoteBrowserController.clearMode()
                    selectDestination(browserReturnView)
                }

                override fun currentActiveSourceId(): String? = activeTrackSourceId
            }
        )
    }
    private var activeTrackPath: String? = null
    private var activeTrackTitle: String = ""
    private var activeTrackArtist: String = ""
    private var activeTrackAlbum: String = ""
    private var activeTrackDecoder: String? = null
    private var activeTrackDuration: Double = 0.0
    private var activeTrackPosition: Double = 0.0
    private var activeTrackSampleRateHz: Int = 0
    private var activeTrackChannelCount: Int = 0
    private var activeTrackBitDepthLabel: String = "Unknown"
    private var activeTrackSubtuneCount: Int = 0
    private var activeTrackCurrentSubtuneIndex: Int = 0
    private var activeTrackPlaybackCapabilities: Int =
        PLAYBACK_CAP_SEEK or PLAYBACK_CAP_RELIABLE_DURATION or PLAYBACK_CAP_LIVE_REPEAT_MODE
    private var activeTrackRepeatCapabilities: Int = REPEAT_CAP_ALL
    private var activeTrackFormatLabel: FormatLabel? = null
    private var activeTrackBitrateOrSize: String? = null
    private var activeTrackArtwork: Bitmap? = null
    private var activeTrackIsFavorited: Boolean = false
    private var activeTrackLoading: Boolean = false
    private var remoteLoadUiState: RemoteLoadUiState? = null
    private var nativeTrackActive: Boolean = false
    private var lastSnapshotPollAtMs: Long = 0L
    private var pendingSeekUi: Boolean = false
    private var lastKnownPlaying: Boolean = false
    private var optimisticPlaybackState: Boolean? = null
    private var optimisticPlaybackUntilMs: Long = 0L
    @Volatile
    private var technicalInfoGeneration: Int = 0

    @Volatile
    private var artworkGeneration: Int = 0
    private var lastPublishedMiniState: MiniPlayerViewController.UiState? = null
    private val playerSlideToken = PlayerAnimations.Token()
    private var playerSlideInProgress = false
    private val miniOverlayAnimToken = PlayerAnimations.Token()
    private var miniOverlayTargetVisible = false
    private var lastPublishedPlayerState: PlayerViewController.UiState? = null
    private var pendingHomeRefresh: Boolean = false
    private var pendingLibraryRefresh: Boolean = false
    private var playbackListRefreshRunnable: Runnable? = null
    private var lastPersistedResumeAtMs: Long = 0L
    private var lastPersistedResumeSource: String? = null
    private var lastPersistedResumePositionBucket: Int = Int.MIN_VALUE
    private var lastPersistedResumeDurationBucket: Int = Int.MIN_VALUE
    private var lastPersistedResumePlaying: Boolean? = null
    private var lastPersistedResumeTitle: String? = null
    private var lastPersistedResumeArtist: String? = null
    private var hasTrackLoaded: Boolean = false
    private var isPlayerSurfaceVisible: Boolean = false
    private var lastStoppedFile: File? = null
    private var lastStoppedSourceId: String? = null
    private var lastStoppedPlaylistResume: Pair<StoredPlaylist, String>? = null
    private var activeTrackSourceId: String? = null
    private var activeTrackSubtuneIndex: Int? = null
    private var activePlaylist: StoredPlaylist? = null
    private var activePlaylistEntryId: String? = null
    private var activePlaylistShuffleActive: Boolean = false
    private var visualizerRenderer: VisualizerXmlRenderer? = null
    private var visualizerActiveFlag: Boolean = false
    private var fullscreenVisualizationBinding: ViewFullscreenVisualizationBinding? = null
    private var fullscreenVisualizationController: FullscreenVisualizationXmlController? = null
    private var fullscreenVisualizerRenderer: VisualizerXmlRenderer? = null
    private var isVisualizationFullscreen: Boolean = false
    private var visualizerHostPaused: Boolean = false
    private var previousWindowRefreshRate: Float? = null
    private var channelScopeRequestCore: String? = null
    private val channelScopeSupportedByDecoder = HashMap<String, Boolean>()
    private var preferredRepeatMode: RepeatMode = RepeatMode.None
    private var activeRepeatMode: RepeatMode = RepeatMode.None
    private var persistRepeatMode: Boolean = true
    private var previousRestartsAfterThreshold: Boolean = true
    private var playlistWrapNavigation: Boolean = true
    private var fadePauseResume: Boolean = AppDefaults.Player.fadePauseResume
    private var keepScreenOn: Boolean = AppDefaults.Player.keepScreenOn
    private var visualizationKeepScreenOn: Boolean = AppDefaults.Visualization.keepScreenOn
    private var suppressTrackEndEventsUntilMs: Long = 0L
    private var lastServiceSyncSignature: String? = null
    private var cachedVisModesKey: Pair<String?, String?>? = null
    private var cachedVisModes: List<VisualizationMode> = listOf(VisualizationMode.Off)
    private var trackLoadJob: Job? = null
    private var togglePlayPauseJob: Job? = null
    private var playbackBroadcastReceiverRegistered: Boolean = false
    private val playbackBroadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                PlaybackService.ACTION_BROADCAST_CLEARED -> {
                    stopPlaybackPreservingTarget(sendServiceStop = false)
                }
                PlaybackService.ACTION_BROADCAST_PREVIOUS_TRACK_REQUEST -> handlePreviousTrack(false)
                PlaybackService.ACTION_BROADCAST_NEXT_TRACK_REQUEST -> handleNextTrack(false)
                PlaybackService.ACTION_BROADCAST_REPEAT_MODE_CHANGED -> {
                    val mode = RepeatMode.fromStorage(
                        intent.getStringExtra(PlaybackService.EXTRA_REPEAT_MODE)
                    )
                    preferredRepeatMode = mode
                    activeRepeatMode = mode
                    pushPlaybackUiState(lastKnownPlaying)
                }
            }
        }
    }
    private var canvasTapToSeekSeconds: Int = AppDefaults.Player.canvasTapToSeekSeconds
    private var miniExpandPreviewActive: Boolean = false
    private var miniExpandCommitInProgress: Boolean = false
    private var artworkCornerRadiusDp: Int = AppDefaults.Player.artworkCornerRadiusDp
    private var showAudioOutputRouteChip: Boolean = AppDefaults.Player.showAudioOutputRouteChip
    private var filenameDisplayMode: FilenameDisplayMode = AppDefaults.Player.filenameDisplayMode
    private var filenameOnlyWhenTitleMissing: Boolean = false
    private var playbackSession: CorePlaybackSession? = null
    private var audioEffectsDialog: androidx.appcompat.app.AlertDialog? = null
    @Volatile
    private var audioEffectsPreview: AudioEffectsPreview? = null

    private data class AudioEffectsPreview(
        val session: AudioEffectsXmlSession,
        val songPath: String?,
        val playlistId: String?
    )
    private var masterVolumeDb: Float = 0f
    private var pluginVolumeDb: Float = 0f
    private var songVolumeDb: Float = 0f
    private var ignoreCoreVolumeForSong: Boolean = false
    private val volumeDatabase by lazy { VolumeDatabase.getInstance(activity) }
    private val playerIoExecutor = Executors.newSingleThreadExecutor()
    private var currentAudioRoute: AudioOutputRouteInfo =
        AudioOutputRouteInfo(AudioOutputRouteType.Speaker, "Speaker")
    private var audioRouteReceiverRegistered: Boolean = false
    private var audioRouteDeviceCallback: AudioDeviceCallback? = null
    private val audioRouteReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshAudioRoute()
        }
    }

    private val decoderExtensionHints: Map<String, DecoderArtworkHint> by lazy {
        runCatching { buildDecoderExtensionArtworkHintMap() }.getOrDefault(emptyMap())
    }

    lateinit var miniPlayerController: MiniPlayerViewController
        private set
    lateinit var playerController: PlayerViewController
        private set
    private lateinit var expandedPlayerBinding: ViewPlayerScreenBinding
    private var playerLayoutLandscape: Boolean = false

    private val playbackTicker = object : Runnable {
        override fun run() {
            var polledPlaying: Boolean? = null
            var polledPos: Double? = null
            var polledDur: Double? = null
            if (hasTrackLoaded) {
                val main = activity as? MainActivity
                val transportError = runCatching { NativeBridge.consumeTransportErrorEvent() }.getOrDefault(false)
                if (transportError) {
                    Toast.makeText(activity, "Stream stalled, playback stopped", Toast.LENGTH_LONG).show()
                }
                runCatching { NativeBridge.consumeDecoderFallbackEvent() }.getOrNull()?.let { (unavailable, fallback) ->
                    Toast.makeText(activity, decoderFallbackMessage(unavailable, fallback), Toast.LENGTH_LONG).show()
                }
                runCatching { NativeBridge.consumeDecoderNoticeEvent() }.getOrNull()?.let { (kind, decoder) ->
                    handleDecoderNotice(kind, decoder)
                }
                if (pendingSeekUi) {
                    val stillSeeking = main?.let {
                        runCatching { it.isSeekInProgress() }.getOrDefault(false)
                    } ?: false
                    if (!stillSeeking) {
                        pendingSeekUi = false
                        playerController.markSeekFinished()
                    }
                }
                if (!pendingSeekUi) {
                    val nowMs = SystemClock.uptimeMillis()
                    val nativePlaying = runCatching { main?.isEnginePlaying() }.getOrNull() ?: lastKnownPlaying
                    val playing = resolveOptimisticPlaybackState(nativePlaying, nowMs)
                    val pos = runCatching { main?.getPosition() }.getOrNull() ?: activeTrackPosition
                    val dur = runCatching { main?.getDuration() }.getOrNull() ?: activeTrackDuration
                    polledPlaying = playing
                    polledPos = pos
                    polledDur = dur
                    val ended = main?.let { runCatching { it.consumeNaturalEndEvent() }.getOrDefault(false) } ?: false
                    val suppressEnd = SystemClock.elapsedRealtime() < suppressTrackEndEventsUntilMs
                    val endEvent = runCatching {
                        PlaybackEndEvent.entries[
                            SiliconCoreBridge.playbackObserveAndroidEnd(
                                ended, playing, suppressEnd,
                                activeTrackPath != null, false,
                                pos, Double.NaN
                            )
                        ]
                    }.getOrDefault(if (ended && !suppressEnd) PlaybackEndEvent.Natural else PlaybackEndEvent.None)
                    if (!ended && playing && (activeRepeatMode == RepeatMode.None || activeRepeatMode == RepeatMode.Playlist)) {
                        val remaining = dur - pos
                        if (dur > 0.0 && remaining in 0.0..5.0) {
                            runCatching { NativeBridge.preparePlatformHandoff(nextQueueLocalPath()) }
                        }
                    }
                    if (endEvent == PlaybackEndEvent.Natural) {
                        when (activeRepeatMode.endAction()) {
                            PlaybackEndAction.Advance -> {
                                if (!playAdjacentQueueEntry(1, wrap = false)) {
                                    stopPlaybackPreservingTarget()
                                }
                            }
                            PlaybackEndAction.AdvanceWrap -> {
                                if (!playAdjacentQueueEntry(1, wrap = true)) syncLivePlaybackUi(playing, pos, dur)
                            }
                            PlaybackEndAction.Restart -> restartCurrentTrack()
                            PlaybackEndAction.EngineLoop -> syncLivePlaybackUi(playing, pos, dur)
                        }
                    }
                }
            }
            syncLivePlaybackUi(polledPlaying, polledPos, polledDur)
            if (hasTrackLoaded && lastKnownPlaying) {
                val now = SystemClock.uptimeMillis()
                if (now - lastPersistedResumeAtMs >= 2000L) {
                    persistResumeCheckpoint()
                }
            }
            mainHandler.postDelayed(this, 250L)
        }
    }

    private val backCallback = object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
            if (isVisualizationFullscreen) {
                setVisualizationFullscreen(false)
                return
            }
            if (isPlayerExpanded) {
                setPlayerExpanded(false)
                return
            }
            val currentFragment = activity.supportFragmentManager.findFragmentByTag(tagFor(activeView))
            if (currentFragment is SettingsHostXmlFragment) {
                if (!currentFragment.popRoute()) exitSettings()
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
            if (activeView == MainView.Browser && remoteBrowserController.isActive) {
                remoteBrowserController.clearMode()
                selectDestination(browserReturnView)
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
        previousNonSettingsView = savedInstanceState?.getString(STATE_SETTINGS_RETURN_VIEW)
            ?.let { savedView -> MainView.entries.firstOrNull { it.name == savedView } }
            ?: MainView.Home
        isPlayerExpanded = savedInstanceState?.getBoolean(STATE_PLAYER_EXPANDED, false) ?: false

        playbackSession = runCatching { CorePlaybackSession() }.getOrNull()
        miniPlayerController = MiniPlayerViewController(
            binding = binding.miniPlayer,
            callbacks = miniPlayerCallbacks ?: defaultMiniCallbacks()
        )
        expandedPlayerBinding = binding.expandedPlayer
        playerLayoutLandscape =
            activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        playerController = PlayerViewController(
            binding = expandedPlayerBinding,
            callbacks = playerCallbacks ?: defaultPlayerCallbacks()
        )
        bindVisualizerRenderer()

        setupInsets()
        activity.onBackPressedDispatcher.addCallback(activity, backCallback)
        setupStoragePermissionGate()

        loadPlayerPreferences()
        applyStartupAudioEffects()
        currentAudioRoute = runCatching { resolveCurrentAudioOutputRoute(activity) }
            .getOrDefault(AudioOutputRouteInfo(AudioOutputRouteType.Speaker, "Speaker"))
        registerAudioRouteObserver()
        registerPlaybackBroadcastReceiver()
        restoreSessionPreview()
        selectDestination(activeView, animated = false)
        setPlayerExpanded(isPlayerExpanded, animated = false)
        refreshStoragePermissionGate()
        maybeRequestNotificationPermission()
        mainHandler.post(playbackTicker)
        scheduleFragmentPrewarm()
    }

    fun onPause() {
        visualizerHostPaused = true
        updateVisualizerRefreshRate(false)
        visualizerRenderer?.setLifecyclePaused(true)
        fullscreenVisualizerRenderer?.setLifecyclePaused(true)
        if (hasTrackLoaded) {
            persistResumeCheckpoint(force = true)
            persistActivePlaylistSession()
        }
    }

    fun onResume() {
        refreshStoragePermissionGate()
        loadPlayerPreferences()
        applyAudioPipelineSettingsToNative(
            activity.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
        )
        refreshAudioRoute()
        visualizerHostPaused = false
        visualizerRenderer?.setLifecyclePaused(false)
        fullscreenVisualizerRenderer?.setLifecyclePaused(false)
        updateKeepScreenOnFlag()
        if (hasTrackLoaded) {
            syncLivePlaybackUi()
        } else if (isPlayerExpanded || isPlayerSurfaceVisible) {
            pushPlaybackUiState(false)
        }
        syncChannelScopeCapture()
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
            scheduleFragmentPrewarm()
        } else if (!hasPermission) {
            updateStoragePermissionCardWidth()
        }
    }

    fun onConfigurationChanged() {
        val landscape =
            activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        if (landscape == playerLayoutLandscape) return
        playerLayoutLandscape = landscape
        reinflateExpandedPlayer()
    }

    private fun reinflateExpandedPlayer() {
        val container = binding.expandedPlayerOverlayContainer
        playerSlideToken.invalidate()
        container.animate().setUpdateListener(null).cancel()
        playerSlideInProgress = false
        collapseDragInProgress = false
        container.removeAllViews()
        val newBinding = ViewPlayerScreenBinding.inflate(
            activity.layoutInflater,
            container,
            false
        )
        container.addView(
            newBinding.root,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        if (::playerController.isInitialized) playerController.release()
        expandedPlayerBinding = newBinding
        playerController = PlayerViewController(
            binding = newBinding,
            callbacks = playerCallbacks ?: defaultPlayerCallbacks()
        )
        bindVisualizerRenderer()
        lastPublishedPlayerState = null
        container.translationY = 0f
        container.isVisible = isPlayerExpanded
        updateMainContentVisibility()
        syncMiniOverlayVisibility(animated = false)
        pushPlaybackUiState(lastKnownPlaying)
    }

    private fun bindVisualizerRenderer() {
        updateVisualizerRefreshRate(false)
        visualizerRenderer?.release()
        visualizerRenderer = VisualizerXmlRenderer(
            context = activity,
            slot = expandedPlayerBinding.playerVisualizerSurfaceSlot,
            useTextureBackends = true
        )
        visualizerActiveFlag = false
    }

    private fun ensureFullscreenVisualization(): FullscreenVisualizationXmlController {
        fullscreenVisualizationController?.let { return it }
        val inflater = LayoutInflater.from(activity)
        val fb = ViewFullscreenVisualizationBinding.inflate(inflater, binding.mainShellRoot, false)
        fb.root.isVisible = false
        binding.mainShellRoot.addView(
            fb.root,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        val controller = FullscreenVisualizationXmlController(
            activity = activity,
            binding = fb,
            callbacks = fullscreenVisualizationCallbacks()
        )
        fullscreenVisualizationBinding = fb
        fullscreenVisualizationController = controller
        fullscreenVisualizerRenderer = VisualizerXmlRenderer(
            context = activity,
            slot = fb.surfaceHost,
            inlineWidthPx = { expandedPlayerBinding.playerVisualizerSurfaceSlot.width }
        ).also {
            if (visualizerHostPaused) it.setLifecyclePaused(true)
        }
        return controller
    }

    private fun setVisualizationFullscreen(fullscreen: Boolean) {
        if (fullscreen == isVisualizationFullscreen) return
        if (fullscreen && (!isPlayerExpanded || !hasTrackLoaded)) return
        isVisualizationFullscreen = fullscreen
        if (fullscreen) ensureFullscreenVisualization()
        pushPlaybackUiState(lastKnownPlaying)
    }

    private fun fullscreenVisualizationCallbacks() = object : FullscreenVisualizationXmlController.Callbacks {
        override fun onExitFullscreen() = setVisualizationFullscreen(false)

        override fun onPlay() {
            if (!lastKnownPlaying) togglePlayPause()
        }

        override fun onPause() {
            if (lastKnownPlaying) togglePlayPause()
        }

        override fun onPreviousTrack() = handlePreviousTrack(false)

        override fun onSwipePreviousTrack() {
            playAdjacentQueueEntry(-1)
        }

        override fun onNextTrack() = handleNextTrack(true)

        override fun onPreviousSubtune() = selectSubtune(activeTrackCurrentSubtuneIndex - 1)

        override fun onNextSubtune() = selectSubtune(activeTrackCurrentSubtuneIndex + 1)

        override fun onSeek(positionSeconds: Double) = seekToSeconds(positionSeconds)

        override fun onStopAndClear() {
            stopPlaybackPreservingTarget()
        }

        override fun onCycleRepeatMode() = handleCycleRepeat()

        override fun onSelectVisualizationMode(mode: VisualizationMode) = setVisualizationModeFromUi(mode)

        override fun onVisualizerAction() = runVisualizerAction()
    }

    private fun currentVisualizationMode(): VisualizationMode {
        val prefs = audioPrefs()
        return VisualizationMode.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_MODE, VisualizationMode.Off.storageValue)
        )
    }

    private fun currentVisualizationFallbackMode(): VisualizationMode {
        val prefs = audioPrefs()
        return VisualizationMode.fromStorage(
            prefs.getString(
                AppPreferenceKeys.VISUALIZATION_ADVANCED_FALLBACK_MODE,
                VisualizationMode.Bars.storageValue
            )
        ).takeIf { it != VisualizationMode.Off } ?: VisualizationMode.Bars
    }

    private fun syncChannelScopeCapture() {
        val mode = currentVisualizationMode()
        val hasSupported = activeTrackDecoder?.let { decoder ->
            channelScopeSupportedByDecoder.getOrPut(decoder) { supportsChannelScopeVisualization(decoder) }
        } == true
        val shouldCapture = shouldCaptureXmlChannelScope(
            hasSupportedDecoder = hasSupported,
            visualizationMode = mode,
            isPlayerSurfaceVisible = isPlayerSurfaceVisible
        )
        updateChannelScopeCapture(if (shouldCapture) activeTrackDecoder else null)
    }

    private fun updateChannelScopeCapture(decoderName: String?) {
        val targetCore = decoderName?.let(::pluginNameForCoreName)
        if (targetCore == channelScopeRequestCore) return
        channelScopeRequestCore = targetCore
        channelScopeExecutor.execute {
            val next = targetCore
            val previous = appliedChannelScopeCore
            if (previous != null && previous != next) {
                NativeBridge.setCoreOption(previous, CHANNEL_SCOPE_ACTIVE_OPTION, "false")
            }
            if (next != null && next != previous) {
                NativeBridge.setCoreOption(next, CHANNEL_SCOPE_ACTIVE_OPTION, "true")
            }
            NativeBridge.setChannelScopeVisualizerActive(next != null)
            appliedChannelScopeCore = next
        }
    }

    private fun updateVisualizer(
        isPlaying: Boolean,
        placeholderIconRes: Int,
        file: File?
    ) {
        val mode = currentVisualizationMode()
        val fallback = currentVisualizationFallbackMode()
        val surfaceVisible = isPlayerExpanded || isVisualizationFullscreen
        val active = surfaceVisible && mode != VisualizationMode.Off && hasTrackLoaded && file != null
        syncChannelScopeCapture()
        val prefs = audioPrefs()
        binding.mainShellRoot.keepScreenOn = isPlayerExpanded && (
            prefs.getBoolean(AppPreferenceKeys.KEEP_SCREEN_ON, AppDefaults.Player.keepScreenOn) ||
                active && isPlaying && prefs.getBoolean(
                    AppPreferenceKeys.VISUALIZATION_KEEP_SCREEN_ON, AppDefaults.Visualization.keepScreenOn
                )
            )
        val bodyCornerRadiusPx = artworkCornerRadiusDp.coerceIn(0, 48) *
            activity.resources.displayMetrics.density
        val input = VisualizerXmlRenderer.Input(
            mode = if (active) mode else VisualizationMode.Off,
            decoderName = activeTrackDecoder,
            isPlaying = active && isPlaying && !pendingSeekUi,
            trackKey = if (active) activeTrackSourceId ?: activeTrackPath else null,
            artwork = if (active) activeTrackArtwork else null,
            placeholderIconRes = placeholderIconRes,
            fallbackMode = fallback,
            cornerRadiusPx = if (isVisualizationFullscreen) 0f else bodyCornerRadiusPx,
            sampleRateHz = activeTrackSampleRateHz,
            channelCount = activeTrackChannelCount
        )
        val offInput = input.copy(
            mode = VisualizationMode.Off,
            isPlaying = false,
            trackKey = null,
            artwork = null,
            cornerRadiusPx = 0f
        )
        if (isVisualizationFullscreen) {
            visualizerActiveFlag = false
            visualizerRenderer?.update(offInput)
            fullscreenVisualizerRenderer?.update(input)
        } else {
            visualizerActiveFlag = active
            fullscreenVisualizerRenderer?.update(offInput)
            visualizerRenderer?.update(input)
        }
        val renderer = if (isVisualizationFullscreen) fullscreenVisualizerRenderer else visualizerRenderer
        updateVisualizerRefreshRate(active && !visualizerHostPaused && renderer?.usesTextureView == true)
    }

    private fun updateVisualizerRefreshRate(requestHighRate: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        val previousRate = previousWindowRefreshRate
        if (requestHighRate == (previousRate != null)) return

        val window = activity.window
        val attributes = window.attributes
        val rate = if (requestHighRate) {
            val display = window.decorView.display ?: return
            val currentMode = display.mode
            val maxRate = display.supportedModes.asSequence()
                .filter { it.physicalWidth == currentMode.physicalWidth && it.physicalHeight == currentMode.physicalHeight }
                .maxOfOrNull { it.refreshRate } ?: return
            previousWindowRefreshRate = attributes.preferredRefreshRate
            maxRate
        } else {
            previousWindowRefreshRate = null
            previousRate ?: return
        }

        if (attributes.preferredRefreshRate != rate) {
            attributes.preferredRefreshRate = rate
            window.attributes = attributes
        }
    }

    private fun renderFullscreenVisualization(
        isPlaying: Boolean,
        displayTitle: String,
        artistAlbum: String,
        subtuneBadge: String?,
        placeholderIconRes: Int,
        transport: SubtuneTransportState,
        reliableDuration: Boolean,
        canSeek: Boolean,
        formatLabel: String
    ) {
        val controller = fullscreenVisualizationController ?: return
        val prefs = audioPrefs()
        val mode = currentVisualizationMode()
        val tickerPrefs = FullscreenTickerPrefs.from(prefs)
        controller.render(
            FullscreenVisualizationXmlController.UiState(
                isFullscreen = isVisualizationFullscreen,
                displayTitle = displayTitle,
                displayArtistAlbum = artistAlbum,
                isPlaying = isPlaying,
                subtuneBadge = subtuneBadge,
                artwork = activeTrackArtwork,
                placeholderIconRes = placeholderIconRes,
                fullscreenMode = VisualizationFullscreenMode.fromStorage(
                    prefs.getString(AppPreferenceKeys.VISUALIZATION_FULLSCREEN_MODE, null)
                ),
                transport = transport,
                positionSeconds = activeTrackPosition,
                durationSeconds = activeTrackDuration,
                hasReliableDuration = reliableDuration,
                canSeek = canSeek,
                canCycleRepeatMode = supportsLiveRepeatMode(activeTrackPlaybackCapabilities),
                repeatMode = activeRepeatMode,
                visualizationMode = mode,
                availableModes = availableVisualizationModesForCurrentTrack(),
                tickerEnabled = tickerPrefs.isEnabledFor(mode),
                tickerDurationSeconds = tickerPrefs.durationSeconds,
                tickerTrackKey = activeTrackSourceId ?: activeTrackPath,
                tickerFormatLabel = formatLabel.takeIf { it.isNotBlank() }
            )
        )
    }

    private var spaceDownConsumed: Boolean = false

    fun handleKeyEvent(event: KeyEvent): Boolean {
        val focused = activity.currentFocus
        if (focused != null && focused.onCheckIsTextEditor()) return false
        val isDown = event.action == KeyEvent.ACTION_DOWN
        if (!isDown && event.action != KeyEvent.ACTION_UP) return false
        if (event.keyCode == KeyEvent.KEYCODE_SPACE) {
            if (isDown) {
                val hasTrack = hasTrackLoaded
                spaceDownConsumed = hasTrack
                if (spaceDownConsumed) togglePlayPause()
                return spaceDownConsumed
            }
            val consumed = spaceDownConsumed
            spaceDownConsumed = false
            return consumed
        }
        if (!isDown) return false
        val inPlayer = isVisualizationFullscreen || isPlayerExpanded
        if (!inPlayer) return false
        val transport = computeTransportState()
        return when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                if (event.isCtrlPressed && transport.canPreviousSubtune) {
                    selectSubtune(activeTrackCurrentSubtuneIndex - 1)
                    true
                } else false
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (event.isCtrlPressed && transport.canNextSubtune) {
                    selectSubtune(activeTrackCurrentSubtuneIndex + 1)
                    true
                } else false
            }
            KeyEvent.KEYCODE_PAGE_UP -> {
                if (hasTrackLoaded && transport.previousEnabled) {
                    handlePreviousTrack(forceTrack = false)
                    true
                } else false
            }
            KeyEvent.KEYCODE_PAGE_DOWN -> {
                if (hasTrackLoaded && transport.nextEnabled) {
                    handleNextTrack(forceTrack = false)
                    true
                } else false
            }
            KeyEvent.KEYCODE_MOVE_HOME -> {
                if (canSeekPlayback(activeTrackPlaybackCapabilities) && activeTrackDuration > 0.0) {
                    seekToSeconds(0.0)
                    true
                } else false
            }
            KeyEvent.KEYCODE_R -> {
                if (supportsLiveRepeatMode(activeTrackPlaybackCapabilities)) {
                    handleCycleRepeat()
                    true
                } else false
            }
            KeyEvent.KEYCODE_DEL -> {
                stopPlaybackPreservingTarget()
                true
            }
            else -> false
        }
    }

    private fun soundFontDownload(): SoundFontDownloadXmlController {
        val existing = soundFontDownloadController
        if (existing != null) return existing
        return SoundFontDownloadXmlController(activity, activity.lifecycleScope)
            .also { soundFontDownloadController = it }
    }

    private fun handleDecoderNotice(kind: String, decoder: String) {
        val isSoundFontNotice = kind == DECODER_NOTICE_MISSING_SOUNDFONT ||
            kind == DECODER_NOTICE_SOUNDFONT_FAILED
        if (!isSoundFontNotice) {
            Toast.makeText(activity, "$decoder notice: $kind", Toast.LENGTH_LONG).show()
            return
        }
        val prefs = shellPrefs
        if (!prefs.getBoolean(
                CorePreferenceKeys.FLUIDSYNTH_WARN_MISSING_SOUNDFONT,
                FluidSynthDefaults.warnMissingSoundFont
            )
        ) {
            return
        }
        soundFontNoticeDialog?.dismiss()
        val message = if (kind == DECODER_NOTICE_SOUNDFONT_FAILED) {
            "The selected SoundFont could not be loaded, so this track is silent."
        } else {
            "FluidSynth needs a SoundFont to make sound. This track plays silently."
        }
        val dialog = showNoSoundFontDialog(
            context = activity,
            message = message,
            confirmText = "Download ${FluidSynthConfig.downloadLabel}",
            onConsume = {
                soundFontNoticeDialog = null
            },
            onOpenSoundFonts = {
                openSettingsRoute(SettingsRoute.SoundFont)
            },
            onDownload = {
                startPromptSoundFontDownload()
            }
        )
        soundFontNoticeDialog = dialog
    }

    private fun startPromptSoundFontDownload() {
        soundFontDownload().start { result ->
            result.onSuccess { file -> onSoundFontReadyFromPrompt(file) }
                .onFailure { error ->
                    Toast.makeText(
                        activity,
                        "Download failed: ${error.message ?: "unknown error"}",
                        Toast.LENGTH_SHORT
                    ).show()
                }
        }
    }

    private fun onSoundFontReadyFromPrompt(file: File) {
        val prefs = shellPrefs
        val path = activeTrackPath
        val wasPlaying = lastKnownPlaying ||
            (runCatching { (activity as? MainActivity)?.isEnginePlaying() }.getOrNull() == true)
        activity.lifecycleScope.launch {
            var added = false
            val reopened = withContext(Dispatchers.IO) {
                added = runCatching {
                    SoundFontStore.add(prefs, file.absolutePath)
                    SoundFontStore.pushToCore(prefs)
                }.isSuccess
                if (!added) return@withContext false
                val localFile = path?.let(::File)?.takeIf { it.isFile } ?: return@withContext false
                val isFluidSynth = runCatching { NativeBridge.getCurrentDecoderName() }.getOrNull() ==
                    DecoderNames.FLUID_SYNTH
                if (!isFluidSynth) return@withContext false
                runCatching {
                    NativeBridge.releaseCurrentDecoder()
                    NativeBridge.replaceCurrentAudio(localFile.absolutePath)
                    NativeBridge.seekTo(0.0)
                    if (wasPlaying) NativeBridge.startEngineWithPauseResumeFade()
                    true
                }.getOrDefault(false)
            }
            if (added) {
                Toast.makeText(activity, "Added ${file.name}", Toast.LENGTH_SHORT).show()
            }
            if (reopened) {
                activeTrackPosition = 0.0
                nativeTrackActive = true
                lastKnownPlaying = wasPlaying
                lastSnapshotPollAtMs = 0L
                scheduleTechnicalInfoRefresh()
                pushPlaybackUiState(wasPlaying)
                syncPlaybackService(isPlayingOverride = wasPlaying)
            }
        }
    }

    fun onSaveInstanceState(outState: Bundle) {
        outState.putString(STATE_ACTIVE_VIEW, activeView.name)
        outState.putString(STATE_SETTINGS_RETURN_VIEW, previousNonSettingsView.name)
        outState.putBoolean(STATE_PLAYER_EXPANDED, isPlayerExpanded)
    }

    fun onDestroy() {
        playerSlideToken.invalidate()
        binding.expandedPlayerOverlayContainer.animate().setUpdateListener(null).cancel()
        remoteOpenJob?.cancel()
        trackLoadJob?.cancel()
        togglePlayPauseJob?.cancel()
        cancelFragmentPrewarm()
        mainHandler.removeCallbacks(playbackTicker)
        playWithDialog?.dismiss()
        audioEffectsDialog?.dismiss()
        soundFontNoticeDialog?.dismiss()
        soundFontNoticeDialog = null
        soundFontDownloadController?.dismiss()
        soundFontDownloadController = null
        audioExportDialogController?.forceClose()
        audioExportDialogController = null
        updateChannelScopeCapture(null)
        updateVisualizerRefreshRate(false)
        visualizerRenderer?.release()
        visualizerRenderer = null
        if (::playerController.isInitialized) playerController.release()
        fullscreenVisualizationController?.release()
        fullscreenVisualizationController = null
        fullscreenVisualizerRenderer?.release()
        fullscreenVisualizerRenderer = null
        unregisterPlaybackBroadcastReceiver()
        unregisterAudioRouteObserver()
        ioExecutor.shutdownNow()
        playerIoExecutor.shutdownNow()
        backCallback.remove()
        runCatching { playbackSession?.close() }
        playbackSession = null
    }

    private fun setMiniExpandPreviewProgress(progress: Float) {
        val clamped = progress.coerceIn(0f, 1f)
        val active = clamped > 0f
        if (active && !miniExpandPreviewActive && !isPlayerExpanded) {
            playerController.resetTransientState()
            pushPlaybackUiState(lastKnownPlaying)
        }
        miniExpandPreviewActive = active && !isPlayerExpanded
        if (isPlayerExpanded) return
        val container = binding.expandedPlayerOverlayContainer
        if (miniExpandPreviewActive) {
            binding.mainContentContainer.visibility = android.view.View.VISIBLE
            container.isVisible = true
            val heightPx = binding.mainShellRoot.height.takeIf { it > 0 }?.toFloat()
                ?: container.height.takeIf { it > 0 }?.toFloat()
                ?: activity.resources.displayMetrics.heightPixels.toFloat()
            container.translationY = (1f - clamped) * heightPx
        } else if (!miniExpandCommitInProgress) {
            container.translationY = 0f
            container.isVisible = false
            setMiniOverlayVisible(isPlayerSurfaceVisible, animated = false)
        }
    }

    private fun commitMiniExpandPreview() {
        miniExpandCommitInProgress = true
        miniExpandPreviewActive = false
        binding.expandedPlayerOverlayContainer.translationY = 0f
        setPlayerExpanded(true, animated = false)
        miniExpandCommitInProgress = false
    }

    private fun setMiniOverlayVisible(visible: Boolean, animated: Boolean) {
        val container = binding.miniPlayerOverlayContainer
        if (miniOverlayTargetVisible == visible && (animated ||
                container.isVisible == visible && container.alpha == 1f && container.translationY == 0f)
        ) return
        miniOverlayTargetVisible = visible
        val token = miniOverlayAnimToken.next()
        container.animate().cancel()
        if (!animated) {
            container.alpha = 1f
            container.translationY = 0f
            container.scaleX = 1f
            container.scaleY = 1f
            container.isVisible = visible
            updateChildBottomInsets()
            return
        }
        if (visible) {
            val startEnter = {
                if (miniOverlayAnimToken.matches(token)) {
                    val shiftY = (container.height.takeIf { it > 0 } ?: (84f * activity.resources.displayMetrics.density).toInt()) / 2f
                    container.translationY = shiftY
                    container.scaleX = 0.96f
                    container.scaleY = 0.96f
                    container.alpha = 0f
                    container.animate()
                        .translationY(0f)
                        .scaleX(1f)
                        .scaleY(1f)
                        .alpha(1f)
                        .setDuration(320L)
                        .setInterpolator(PlayerAnimations.LINEAR_OUT_SLOW_IN)
                        .start()
                    updateChildBottomInsets()
                }
            }
            if (!container.isVisible || container.height == 0) {
                container.alpha = 0f
                container.isVisible = true
                container.post(startEnter)
            } else {
                startEnter()
            }
        } else if (container.isVisible) {
            val shiftY = (container.height.takeIf { it > 0 } ?: (84f * activity.resources.displayMetrics.density).toInt()) / 2f
            container.animate()
                .translationY(shiftY)
                .alpha(0f)
                .setDuration(230L)
                .setInterpolator(PlayerAnimations.LINEAR_OUT_SLOW_IN)
                .withEndAction {
                    if (!miniOverlayAnimToken.matches(token)) return@withEndAction
                    container.isVisible = false
                    container.alpha = 1f
                    container.translationY = 0f
                    container.scaleX = 1f
                    container.scaleY = 1f
                    updateChildBottomInsets()
                }
                .start()
        }
    }

    fun renderMiniPlayer(state: MiniPlayerViewController.UiState) {
        miniPlayerController.render(state)
        syncMiniOverlayVisibility(animated = true)
    }

    private fun syncMiniOverlayVisibility(animated: Boolean) {
        val handingOff = playerSlideInProgress || collapseDragInProgress
        val visible = isPlayerSurfaceVisible && (!isPlayerExpanded || handingOff)
        val mini = binding.miniPlayerOverlayContainer
        if (!handingOff || miniOverlayTargetVisible != visible || mini.isVisible != visible) {
            setMiniOverlayVisible(visible, animated = animated && !handingOff)
        }
        updateChildBottomInsets()
    }

    private fun updateMiniPlayerHandoff(playerOffset: Float, slideDistance: Float) {
        val mini = binding.miniPlayerOverlayContainer
        if (!mini.isVisible) return
        val density = activity.resources.displayMetrics.density
        val revealDistance = (mini.height.takeIf { it > 0 }?.toFloat() ?: 128f * density) + 24f * density
        val visibleFraction = (1f - (slideDistance - playerOffset) / revealDistance).coerceIn(0f, 1f)
        mini.alpha = visibleFraction
        mini.translationY = 16f * density * (1f - visibleFraction)
    }

    fun renderExpandedPlayer(state: PlayerViewController.UiState) {
        playerController.render(state)
    }

    fun setPlayerExpanded(expanded: Boolean, animated: Boolean = true) {
        if (!expanded && isVisualizationFullscreen) {
            setVisualizationFullscreen(false)
        }
        val container = binding.expandedPlayerOverlayContainer
        val token = playerSlideToken.next()
        container.animate().setUpdateListener(null).cancel()
        val animateSlide = animated && XmlAnimationScale.get(activity) != 0f &&
            (expanded || container.isVisible)
        playerSlideInProgress = animateSlide
        isPlayerExpanded = expanded
        if (expanded) {
            playerController.resetTransientState()
        } else {
            miniExpandPreviewActive = false
        }
        syncChannelScopeCapture()
        if (expanded) {
            if (hasTrackLoaded) syncLivePlaybackUi() else pushPlaybackUiState(false)
        }
        updateKeepScreenOnFlag()

        fun finishSlide() {
            playerSlideInProgress = false
            container.isVisible = expanded
            container.translationY = 0f
            updateMainContentVisibility()
            syncMiniOverlayVisibility(animated = false)
            if (!expanded && (pendingHomeRefresh || pendingLibraryRefresh)) {
                schedulePlaybackListRefresh(320L)
            }
        }
        if (!animateSlide) {
            finishSlide()
            return
        }

        updateMainContentVisibility()
        setMiniOverlayVisible(isPlayerSurfaceVisible, animated = false)
        val slideDistance = binding.mainShellRoot.height.takeIf { it > 0 }?.toFloat()
            ?: activity.resources.displayMetrics.heightPixels.toFloat()
        val needsFirstLayout = expanded && !container.isVisible
        if (needsFirstLayout) container.translationY = slideDistance
        container.isVisible = true
        updateMiniPlayerHandoff(container.translationY, slideDistance)
        val startSlide = {
            if (playerSlideToken.matches(token)) {
                container.animate()
                    .setUpdateListener { updateMiniPlayerHandoff(container.translationY, slideDistance) }
                    .translationY(if (expanded) 0f else slideDistance)
                    .setDuration(if (expanded) PLAYER_EXPAND_DURATION_MS else PLAYER_COLLAPSE_DURATION_MS)
                    .setInterpolator(FastOutSlowInInterpolator())
                    .withEndAction {
                        if (playerSlideToken.matches(token)) {
                            container.animate().setUpdateListener(null)
                            finishSlide()
                        }
                    }
                    .start()
            }
        }
        if (needsFirstLayout) container.doOnPreDraw { startSlide() } else startSlide()
    }

    private fun updateMainContentVisibility() {
        binding.mainContentContainer.visibility = if (
            shouldDrawXmlPlayerBackground(isPlayerExpanded, collapseDragInProgress || playerSlideInProgress)
        ) {
            android.view.View.VISIBLE
        } else {
            android.view.View.INVISIBLE
        }
    }

    internal fun selectDestination(view: MainView, animated: Boolean = true) {
        val previousView = activeView
        if (previousView != view) {
            clearFocusAndDismissIme()
            if (previousView == MainView.Browser) browserFragment()?.resetSearchState()
            if (previousView == MainView.Playlists) libraryFragment()?.resetSearchState()
            if (previousView == MainView.Settings) {
                loadPlayerPreferences()
                mainHandler.post {
                    if (hasTrackLoaded) syncLivePlaybackUi() else if (isPlayerExpanded) pushPlaybackUiState(false)
                }
            }
        }
        if (view == MainView.Settings && previousView != MainView.Settings) {
            previousNonSettingsView = previousView
        }
        activeView = view

        val fm = activity.supportFragmentManager
        val tx = fm.beginTransaction()
        val isBack = mainViewOrder(view) < mainViewOrder(previousView)
        val shouldAnimate = animated && previousView != view
        if (shouldAnimate) {
            if (isBack) {
                tx.setCustomAnimations(
                    R.anim.slide_in_left_quarter,
                    R.anim.slide_out_right_full
                )
            } else {
                tx.setCustomAnimations(
                    R.anim.slide_in_right_full,
                    R.anim.slide_out_left_quarter
                )
            }
            val frontTag = tagFor(if (isBack) previousView else view)
            MainView.entries.forEach { dest ->
                fm.findFragmentByTag(tagFor(dest))?.view?.translationZ =
                    if (tagFor(dest) == frontTag) 1f else 0f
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
                MainView.Browser -> {
                    if (remoteBrowserController.isActive) {
                        remoteBrowserController.ensureLoaded()
                    } else {
                        browserFragment()?.setRemoteMode(null)
                        if (isBrowserAtLocationsHome) {
                            browserFragment()?.showStorageLocations()
                        } else if (
                            currentBrowserListingDir != currentBrowserDir.absolutePath ||
                            browserFragment()?.isShowingStorageLocations() == true
                        ) {
                            loadDirectoryIntoBrowser(currentBrowserDir, restoreScroll = true)
                        } else if (browserListingThumbnailPreference != showLocalBrowserThumbnails) {
                            submitBrowserListing(
                                dir = currentBrowserDir,
                                allFiles = currentBrowserListing,
                                restoreScroll = true,
                                transition = BrowserTransitionDirection.NONE,
                                forceAppearAnimation = false
                            )
                        }
                    }
                }
                MainView.Network -> (fm.findFragmentByTag(tagFor(MainView.Network)) as? NetworkBrowserXmlFragment)?.refreshNodes()
                MainView.Playlists -> libraryFragment()?.onLibraryOpened()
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

    private fun scheduleFragmentPrewarm() {
        if (prewarmScheduled) return
        if (!runCatching { checkStoragePermission(activity) }.getOrDefault(true)) return
        val fm = activity.supportFragmentManager
        prewarmQueue.clear()
        listOf(MainView.Network, MainView.Browser, MainView.Settings, MainView.Playlists).forEach { dest ->
            if (dest != activeView && fm.findFragmentByTag(tagFor(dest)) == null) {
                prewarmQueue.addLast(dest)
            }
        }
        if (prewarmQueue.isEmpty()) return
        prewarmScheduled = true
        mainHandler.postDelayed(prewarmRunnable, 450L)
    }

    private fun prewarmNextFragmentWhenIdle() {
        if (activity.isFinishing || activity.isDestroyed || prewarmQueue.isEmpty()) {
            prewarmScheduled = false
            return
        }
        val handler = android.os.MessageQueue.IdleHandler {
            prewarmIdleHandler = null
            if (activity.isFinishing || activity.isDestroyed || prewarmQueue.isEmpty()) {
                prewarmScheduled = false
                return@IdleHandler false
            }
            val fm = activity.supportFragmentManager
            if (fm.isStateSaved) {
                prewarmScheduled = false
                return@IdleHandler false
            }
            val dest = prewarmQueue.removeFirst()
            val tag = tagFor(dest)
            if (dest != activeView && fm.findFragmentByTag(tag) == null) {
                val created = createFragmentFor(dest)
                fm.beginTransaction()
                    .add(R.id.main_content_container, created, tag)
                    .hide(created)
                    .commitNowAllowingStateLoss()
                updateChildBottomInsetsFor(created)
            }
            if (prewarmQueue.isNotEmpty()) {
                mainHandler.postDelayed(prewarmRunnable, 180L)
            } else {
                prewarmScheduled = false
            }
            false
        }
        prewarmIdleHandler = handler
        Looper.myQueue().addIdleHandler(handler)
    }

    private fun updateChildBottomInsetsFor(fragment: Fragment) {
        val extraBottom = lastAppliedExtraBottomPx
        if (extraBottom < 0) return
        when (fragment) {
            is HomeXmlFragment -> fragment.setBottomContentPaddingPx(extraBottom)
            is FileBrowserXmlFragment -> fragment.setBottomContentPaddingPx(extraBottom)
            is SettingsHostXmlFragment -> fragment.applyBottomInset(extraBottom)
            is NetworkBrowserXmlFragment -> fragment.applyBottomInset(extraBottom)
            is LibraryXmlFragment -> fragment.applyBottomInset(extraBottom)
        }
    }

    private fun cancelFragmentPrewarm() {
        mainHandler.removeCallbacks(prewarmRunnable)
        prewarmIdleHandler?.let { Looper.myQueue().removeIdleHandler(it) }
        prewarmIdleHandler = null
        prewarmQueue.clear()
        prewarmScheduled = false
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

                    override fun onOpenSettings() = openSettingsRoute(SettingsRoute.Root)
                    override fun onOpenPlayerSurface() = setPlayerExpanded(true)
                    override fun onOpenFiles() {
                        openBrowserFromFilesQuickAction()
                    }

                    override fun onOpenLibrary() = selectDestination(MainView.Playlists)
                    override fun onOpenNetwork() = selectDestination(MainView.Network)
                    override fun onOpenFolder(path: String) = openFolderPath(path)
                    override fun onPlayFile(path: String, title: String?, artist: String?) {
                        if (isRemoteQueuePlaybackSource(path)) openRemoteTrack(path, title = title, artist = artist)
                        else loadAndPlayTrack(path, title, artist)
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
                        if (remoteBrowserController.isActive) {
                            if (!remoteBrowserController.navigateUp()) {
                                remoteBrowserController.clearMode()
                                selectDestination(browserReturnView)
                            }
                            return
                        }
                        if (!navigateBrowserUp()) selectDestination(MainView.Home)
                    }

                    override fun onDirectoryTreeClick() {
                        if (remoteBrowserController.isActive) return
                        DirectoryTreeXmlSheet.show(activity, currentBrowserDir, "Browse Folders") { dir ->
                            val direction = if (dir.absolutePath.length < currentBrowserDir.absolutePath.length) {
                                BrowserTransitionDirection.BACKWARD
                            } else {
                                BrowserTransitionDirection.FORWARD
                            }
                            currentBrowserSearch = ""
                            openBrowserDirectoryInPlace(
                                dir,
                                locationId = null,
                                restoreScroll = false,
                                transition = direction,
                                persistLaunch = true
                            )
                        }
                    }

                    override fun onOpenStorageRoot(dir: File) {
                        remoteBrowserController.clearMode()
                        val locationId = browserLocationIdForRoot(dir)
                        openBrowserDirectoryInPlace(
                            dir,
                            locationId = locationId,
                            restoreScroll = false,
                            transition = BrowserTransitionDirection.FORWARD,
                            persistLaunch = true
                        )
                    }

                    override fun onRefresh() {
                        if (remoteBrowserController.isActive) {
                            remoteBrowserController.onRefresh()
                            return
                        }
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
                        if (remoteBrowserController.isActive) {
                            remoteBrowserController.onSearchQueryChanged(query)
                            return
                        }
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
                    override fun onOpenSettings() = openSettingsRoute(SettingsRoute.Root)

                    override fun onShowEntryMenu(item: BrowserEntryUiItem, anchor: android.view.View): Boolean {
                        return remoteBrowserController.onShowEntryMenu(item, anchor)
                    }

                    override fun onShowSelectionActions(items: List<BrowserEntryUiItem>, anchor: android.view.View): Boolean {
                        return remoteBrowserController.onShowSelectionActions(items, anchor)
                    }

                    override fun onOpenOrPlay(item: BrowserEntryUiItem) {
                        if (remoteBrowserController.onOpenOrPlay(item)) return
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
                            openBrowserDirectoryInPlace(
                                file,
                                locationId = browserSelectedLocationRoot,
                                restoreScroll = false,
                                transition = BrowserTransitionDirection.FORWARD,
                                persistLaunch = true
                            )
                        } else {
                            when (item.kind) {
                                BrowserEntryKind.PREVIEW_TEXT -> {
                                    if (isSupportedPlaylistFileName(item.title)) {
                                        openLocalPlaylistFile(file)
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
                        if (remoteBrowserController.onPlayWith(item)) return
                        showPlayWithDialog(item.key, item.title)
                    }

                    override fun onAddToPlaylist(item: BrowserEntryUiItem) {
                        if (remoteBrowserController.onAddToPlaylist(item)) return
                        showAddToPlaylistDialog(item.key, item.title, artist = null)
                    }

                    override fun onExportAudio(item: BrowserEntryUiItem) {
                        if (remoteBrowserController.isActive) return
                        showExportAudioDialog(item.key, item.title, artist = null)
                    }

                    override fun onToggleFavorite(item: BrowserEntryUiItem) {
                        if (remoteBrowserController.onToggleFavorite(item)) return
                        toggleFavoriteSource(item.key, item.title, artist = null)
                    }

                    override fun onPinHome(item: BrowserEntryUiItem) {
                        if (remoteBrowserController.onPinHome(item)) return
                        togglePinnedHomeEntry(item.key, isFolder = item.kind == BrowserEntryKind.DIRECTORY, title = item.title)
                    }

                    override fun onDetails(item: BrowserEntryUiItem) {
                        if (remoteBrowserController.onDetails(item)) return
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
                    override fun onOpenRemoteInput(input: String, forceCaching: Boolean) = openPathOrUrl(input, forceCaching)
                    override fun onBrowseSmbSource(input: String, sourceNodeId: Long) {
                        browserReturnView = MainView.Network
                        if (remoteBrowserController.openSmb(input, sourceNodeId, allowHostShareNavigation = true)) {
                            selectDestination(MainView.Browser)
                        }
                    }

                    override fun onBrowseHttpSource(input: String, sourceNodeId: Long, rootPath: String?) {
                        browserReturnView = MainView.Network
                        if (remoteBrowserController.openHttp(input, sourceNodeId, rootPath)) {
                            selectDestination(MainView.Browser)
                        }
                    }

                    override fun onPinsChanged() = refreshHomeFragment()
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
                    override fun onSettingsRequested() = openSettingsRoute(SettingsRoute.Library)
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
                    override fun onExitSettings() = exitSettings()

                    override fun onOpenAudioEffects() {
                        showAudioEffectsDialog()
                    }

                    override fun onClearCacheRequested(streamingOnly: Boolean) {
                        if (remoteOpenJob?.isActive == true) {
                            Toast.makeText(activity, "Try again after the track opens", Toast.LENGTH_SHORT).show()
                            return
                        }
                        val directory = if (streamingOnly) PROGRESSIVE_REMOTE_SOURCE_CACHE_DIR
                            else REMOTE_SOURCE_CACHE_DIR
                        clearUrlCacheNowAction(
                            activity, activity.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE),
                            activity.lifecycleScope, File(activity.cacheDir, directory),
                            activeTrackPath?.let(::File), ::refreshHomeFragment
                        )
                    }

                    override fun onClearArchiveCacheRequested() {
                        clearArchiveCacheNowAction(activity, activity.lifecycleScope, activity.cacheDir)
                    }

                    override fun onHomeRecentsCleared() = refreshHomeFragment()

                    override fun onPlaylistPackageImported() {
                        refreshLibraryFragment()
                        refreshHomeFragment()
                    }

                    override fun onRefreshPlaylistMetadata(localOnly: Boolean) {
                        refreshAllPlaylistMetadata(localOnly)
                    }
                }
            }
        }
    }

    private var playWithDialog: androidx.appcompat.app.AlertDialog? = null

    private fun showPlayWithPicker(
        fileName: String,
        localFile: File?,
        external: Boolean = false,
        onSelectCore: (String) -> Unit
    ) {
        playWithDialog?.dismiss()
        playWithDialog = PlayWithXmlDialog.show(
            activity, activity.lifecycleScope, fileName, localFile, shellPrefs, external, onSelectCore
        )
    }

    private fun showPlayWithDialog(path: String, title: String?, external: Boolean = false) {
        val remote = isRemoteQueuePlaybackSource(path)
        val file = if (remote) null else File(path)
        val fileName = file?.name ?: title?.takeIf { it.isNotBlank() }
            ?: File(path.substringBefore('?').substringBefore('#')).name
        showPlayWithPicker(fileName, file, external) { selectedCore ->
            if (remote) openRemoteTrack(path, title = title, forcedDecoderName = selectedCore)
            else loadAndPlayTrack(path, title, null, forcedDecoderName = selectedCore, expandPlayer = external)
        }
    }

    fun openExternalFile(file: File) {
        when {
            isSupportedPlaylistFile(file) -> openLocalPlaylistFile(file)
            shellPrefs.getBoolean(AppPreferenceKeys.PLAY_WITH_EXTERNAL_OPEN_DIALOG, true) ->
                showPlayWithDialog(file.absolutePath, title = null, external = true)
            else -> loadAndPlayTrack(file.absolutePath, null, null, expandPlayer = true)
        }
    }

    private fun showAddToPlaylistDialog(path: String, title: String?, artist: String?) {
        val effectiveTitle = title?.takeIf { it.isNotBlank() } ?: inferredDisplayTitleForName(File(path).name)
        val entry = PlaylistTrackEntry(
            source = path,
            title = effectiveTitle,
            artist = artist?.takeIf { it.isNotBlank() && it != "Unknown Artist" }
        )
        showAddToPlaylistDialog(entry)
    }

    private fun showAddToPlaylistDialog(entry: PlaylistTrackEntry) {
        showPlaylistEntriesDialog(
            entries = listOf(entry),
            dialogTitle = "Add to playlist",
            initialNewPlaylistTitle = null
        )
    }

    private fun showPlaylistEntriesDialog(
        entries: List<PlaylistTrackEntry>,
        dialogTitle: String,
        initialNewPlaylistTitle: String?
    ) {
        if (entries.isEmpty()) return
        val prefs = activity.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
        val initialState = readPlaylistLibraryState(prefs)
        var sheetHandle: AddToPlaylistSheetHandle? = null

        fun commitState(updated: PlaylistLibraryState) {
            writePlaylistLibraryState(prefs, updated)
            val currentActiveId = activePlaylist?.id
            if (currentActiveId != null) {
                updated.playlists.firstOrNull { it.id == currentActiveId }?.let { latestActive ->
                    activePlaylist = latestActive
                }
            }
            refreshLibraryFragment()
            refreshHomeFragment()
            sheetHandle?.update(updated.playlists, updated.favorites)
        }

        sheetHandle = PlaylistXmlDialogs.showAddToPlaylistSheet(
            context = activity,
            playlists = initialState.playlists,
            favorites = initialState.favorites,
            pendingSources = entries.mapTo(linkedSetOf()) { it.source },
            dialogTitle = dialogTitle,
            initialNewPlaylistTitle = initialNewPlaylistTitle,
            onConfirm = { playlistId, newTitle ->
                val latest = readPlaylistLibraryState(prefs)
                when {
                    playlistId == FAVORITES_PLAYLIST_ID -> {
                        var updated = latest
                        entries.forEach { entry ->
                            updated = upsertFavoriteTrack(updated, entry)
                        }
                        commitState(updated)
                        if (entries.any { entry ->
                                activeTrackSourceId?.let { samePath(it, entry.source) } == true ||
                                    activeTrackPath?.let { samePath(it, entry.source) } == true
                            }
                        ) {
                            activeTrackIsFavorited = true
                            pushPlaybackUiState(lastKnownPlaying)
                        }
                        Toast.makeText(activity, "Added to favorites", Toast.LENGTH_SHORT).show()
                    }
                    playlistId != null -> {
                        val targetTitle = latest.playlists.firstOrNull { it.id == playlistId }?.title ?: "playlist"
                        val updated = appendStoredPlaylistEntries(latest, playlistId, entries)
                        commitState(updated)
                        Toast.makeText(activity, "Added to $targetTitle", Toast.LENGTH_SHORT).show()
                    }
                    else -> {
                        val created = StoredPlaylist(
                            title = newTitle,
                            entries = entries,
                            updatedAtMs = System.currentTimeMillis()
                        )
                        val updated = latest.copy(playlists = latest.playlists + created)
                        commitState(updated)
                        Toast.makeText(activity, "Added to \"$newTitle\"", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onRemoveFromPlaylist = { playlistId ->
                val entry = entries.firstOrNull() ?: return@showAddToPlaylistSheet
                val latest = readPlaylistLibraryState(prefs)
                if (playlistId == FAVORITES_PLAYLIST_ID) {
                    val matchId = latest.favorites.firstOrNull {
                        (it.subtuneIndex == entry.subtuneIndex || it.subtuneIndex == null) &&
                            samePath(it.source, entry.source)
                    }?.id ?: latest.favorites.firstOrNull { samePath(it.source, entry.source) }?.id
                    if (matchId != null) {
                        val updated = removeFavoriteTrack(latest, matchId)
                        commitState(updated)
                        if (activeTrackSourceId?.let { samePath(it, entry.source) } == true ||
                            activeTrackPath?.let { samePath(it, entry.source) } == true
                        ) {
                            activeTrackIsFavorited = false
                            pushPlaybackUiState(lastKnownPlaying)
                        }
                        Toast.makeText(activity, "Removed from favorites", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    val target = latest.playlists.firstOrNull { it.id == playlistId } ?: return@showAddToPlaylistSheet
                    val matchId = target.entries.firstOrNull {
                        (it.subtuneIndex == entry.subtuneIndex || it.subtuneIndex == null) &&
                            samePath(it.source, entry.source)
                    }?.id ?: target.entries.firstOrNull { samePath(it.source, entry.source) }?.id
                    if (matchId != null) {
                        val updated = removeStoredPlaylistEntry(latest, playlistId, matchId)
                        commitState(updated)
                        Toast.makeText(activity, "Removed from ${target.title}", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )
    }

    fun onXmlAudioExportBinaryPicked(uri: android.net.Uri?) {
        uri ?: return
        audioExportSession?.onBinaryPicked(uri)
    }

    fun onXmlAudioExportDestinationPicked(uri: android.net.Uri?) {
        uri ?: return
        audioExportSession?.onDestinationPicked(uri)
    }

    private fun ensureAudioExportSession(): AndroidAudioExportSession {
        audioExportSession?.let { return it }
        return AndroidAudioExportSession(
            context = activity.applicationContext,
            prefs = shellAppPrefs,
            onToast = { message ->
                Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()
            },
            onStateChanged = { audioExportDialogController?.onStateChanged() },
            onPlayCompletion = { file ->
                loadAndPlayTrack(file.absolutePath, title = null, artist = null, expandPlayer = true)
            },
            launchBinaryPicker = {
                (activity as? MainActivity)?.launchXmlAudioExportBinaryPicker()
            },
            launchDestinationPicker = { suggestedName ->
                (activity as? MainActivity)?.launchXmlAudioExportDestinationPicker(suggestedName)
            }
        ).also { audioExportSession = it }
    }

    private fun buildAudioExportSource(
        path: String,
        title: String?,
        artist: String?
    ): AudioExportDialogSource {
        val file = File(path)
        val displayTitle = title?.takeIf { it.isNotBlank() }
            ?: inferredDisplayTitleForName(file.name)
        val isCurrent = samePath(path, activeTrackSourceId) || samePath(path, activeTrackPath)
        val reliableDuration = isCurrent &&
            hasReliableDuration(activeTrackPlaybackCapabilities) &&
            activeTrackDuration.isFinite() && activeTrackDuration > 0.0
        val decoder = if (isCurrent) {
            activeTrackDecoder?.takeIf { it.isNotBlank() }?.let { pluginNameForCoreName(it) ?: it }
        } else null
        return AudioExportDialogSource(
            sourceId = path,
            filePath = file.absolutePath,
            title = displayTitle,
            artist = artist.orEmpty(),
            decoderName = decoder,
            subtuneIndex = if (isCurrent && activeTrackSubtuneCount > 1) {
                activeTrackCurrentSubtuneIndex
            } else 0,
            subtuneCount = if (isCurrent) activeTrackSubtuneCount.coerceAtLeast(1) else 1,
            durationSeconds = if (isCurrent && activeTrackDuration.isFinite() && activeTrackDuration > 0.0) {
                activeTrackDuration
            } else {
                GmeDefaults.unknownDurationSeconds.toDouble()
            },
            durationReliable = reliableDuration
        )
    }

    private fun showExportAudioDialog(path: String, title: String?, artist: String?) {
        showAudioExportDialog(buildAudioExportSource(path, title, artist))
    }

    private fun showAudioExportDialog(source: AudioExportDialogSource) {
        val session = ensureAudioExportSession()
        audioExportDialogController?.forceClose()
        audioExportDialogController = null
        val state = session.executionState
        if (!state.running && state.completion != null) {
            session.clearCompletion()
        }
        var controllerRef: AudioExportXmlDialogController? = null
        val controller = AudioExportXmlDialogController(
            activity = activity,
            source = source,
            session = session
        ) {
            if (audioExportDialogController === controllerRef) {
                audioExportDialogController = null
            }
        }
        controllerRef = controller
        audioExportDialogController = controller
        controller.show()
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
            if (remoteBrowserController.isActive) {
                remoteBrowserController.updateFavoriteState(path, isFavorite = !exists)
            } else {
                browserFragment()?.updateFavoriteState(path, isFavorite = !exists)
            }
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
        val prefs = shellPrefs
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
        val limit = shellPrefs.getInt(AppPreferenceKeys.RECENT_PLAYED_FILES_LIMIT, RECENT_FILES_LIMIT_DEFAULT).coerceAtLeast(1)
        val configDir = DomainStoreDirs.configDir ?: activity.filesDir
        val appCtx = activity.applicationContext
        ioExecutor.execute {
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
            mainHandler.post { schedulePlaybackListRefresh() }
            val cacheKey = runCatching {
                ensureRecentArtworkThumbnailCached(appCtx, path)
            }.getOrNull()
            if (!cacheKey.isNullOrBlank() && cacheKey != existingThumb) {
                val latest = readRecentEntries(configDir, AppPreferenceKeys.RECENT_PLAYED_FILES, maxItems = limit)
                val patched = latest.map { item ->
                    if (item.path == path) item.copy(artworkThumbnailCacheKey = cacheKey) else item
                }
                writeRecentEntries(configDir, AppPreferenceKeys.RECENT_PLAYED_FILES, patched, maxItems = limit)
                mainHandler.post { schedulePlaybackListRefresh() }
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
        if (home == null) return
        if (isPlayerExpanded) {
            pendingHomeRefresh = true
            return
        }
        pendingHomeRefresh = false
        if (home.isAdded && home.view != null) {
            home.reloadFromStorage()
        }
    }

    private fun refreshLibraryPlayingRows() {
        val library = libraryFragment() ?: return
        if (isPlayerExpanded) {
            pendingLibraryRefresh = true
            return
        }
        pendingLibraryRefresh = false
        library.refreshPlayingRows()
    }

    private fun schedulePlaybackListRefresh(delayMs: Long = 350L) {
        playbackListRefreshRunnable?.let(mainHandler::removeCallbacks)
        val runnable = Runnable {
            playbackListRefreshRunnable = null
            refreshHomeFragment()
            refreshLibraryPlayingRows()
        }
        playbackListRefreshRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun refreshLibraryFragment() {
        val lib = activity.supportFragmentManager.findFragmentByTag(tagFor(MainView.Playlists)) as? LibraryXmlFragment
        if (lib != null && lib.isAdded && lib.view != null) {
            lib.refreshData()
        }
    }

    private var remoteOpenJob: Job? = null
    private var soundFontNoticeDialog: androidx.appcompat.app.AlertDialog? = null
    private var soundFontDownloadController: SoundFontDownloadXmlController? = null
    private var audioExportSession: AndroidAudioExportSession? = null
    private var audioExportDialogController: AudioExportXmlDialogController? = null
    private var lastRemoteStatusPostedMs = 0L

    private fun publishRemoteLoadStatus(status: RemoteLoadUiState) {
        val now = SystemClock.uptimeMillis()
        val phaseChanged = remoteLoadUiState?.phase != status.phase
        val percentChanged = remoteLoadUiState?.percent != status.percent
        if (!phaseChanged && !percentChanged && now - lastRemoteStatusPostedMs < 100L) return
        lastRemoteStatusPostedMs = now
        mainHandler.post {
            if (remoteOpenJob?.isActive != true) return@post
            remoteLoadUiState = status
            pushPlaybackUiState(false)
        }
    }

    private fun openRemoteTrack(
        input: String,
        forceCaching: Boolean = false,
        title: String? = null,
        artist: String? = null,
        forcedDecoderName: String? = null,
        initialSubtuneIndex: Int? = null,
        clearQueue: Boolean = true
    ) {
        val resolved = resolveManualSourceInput(input)
        if (resolved == null) {
            Toast.makeText(activity, "Invalid remote source", Toast.LENGTH_SHORT).show()
            return
        }
        val previousOpen = remoteOpenJob
        remoteOpenJob = null
        remoteOpenJob = activity.lifecycleScope.launch {
            val thisJob = currentCoroutineContext()[Job]
            try {
                previousOpen?.cancelAndJoin()
                val prefs = activity.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
                trackLoadJob?.cancel()
                clearOptimisticPlaybackState()
                clearTrackState(clearQueue)
                activeTrackPath = resolved.displayFile?.absolutePath ?: resolved.requestUrl
                activeTrackSourceId = resolved.sourceId
                activeTrackTitle = title.orEmpty()
                activeTrackArtist = artist.orEmpty()
                activeTrackLoading = true
                lastRemoteStatusPostedMs = 0L
                isPlayerSurfaceVisible = true
                remoteLoadUiState = RemoteLoadUiState(
                    sourceId = resolved.sourceId,
                    phase = RemoteLoadPhase.Connecting,
                    indeterminate = true
                )
                pushPlaybackUiState(false)
                withContext(Dispatchers.IO) {
                    runCatching { NativeBridge.cancelActiveSmbAvioHandles() }
                    runCatching { NativeBridge.releaseCurrentDecoder() }
                }
                coroutineContext.ensureActive()
                val result = executeManualRemoteOpen(
                    resolved = resolved,
                    forceCaching = forceCaching,
                    initialSubtuneIndex = initialSubtuneIndex,
                    cacheRoot = File(activity.cacheDir, REMOTE_SOURCE_CACHE_DIR),
                    selectedFileAbsolutePath = activeTrackPath,
                    urlCacheMaxTracks = prefs.getInt(AppPreferenceKeys.URL_CACHE_MAX_TRACKS, SOURCE_CACHE_MAX_TRACKS_DEFAULT),
                    urlCacheMaxBytes = prefs.getLong(AppPreferenceKeys.URL_CACHE_MAX_BYTES, SOURCE_CACHE_MAX_BYTES_DEFAULT),
                    decoderNameOverride = forcedDecoderName,
                    onStatus = { publishRemoteLoadStatus(it) },
                    downloadToCache = { source, request, onStatus ->
                        val smb = resolved.smbSpec
                        if (smb == null) downloadRemoteUrlToCache(activity, source, request, onStatus)
                        else downloadSmbSourceToCache(activity, source, smb, onStatus)
                    }
                )
                when (result) {
                    is ManualRemoteOpenResult.Success -> {
                        val opened = result.value
                        val path = if (opened.displayFile.isFile) opened.displayFile.absolutePath else opened.requestUrl
                        remoteLoadUiState = null
                        loadAndPlayTrack(
                            path = path,
                            title = title,
                            artist = artist,
                            sourceIdOverride = opened.sourceId,
                            subtuneIndex = initialSubtuneIndex,
                            clearQueue = clearQueue,
                            alreadyLoaded = true
                        )
                    }
                    is ManualRemoteOpenResult.Failed -> {
                        clearTrackState()
                        Toast.makeText(activity, "Unable to open the remote track", Toast.LENGTH_SHORT).show()
                    }
                    ManualRemoteOpenResult.DownloadCancelled -> {
                        clearTrackState()
                    }
                }
            } catch (cancelled: CancellationException) {
                if (remoteOpenJob === thisJob) clearTrackState()
                throw cancelled
            } catch (_: Exception) {
                if (remoteOpenJob === thisJob) {
                    clearTrackState()
                    Toast.makeText(activity, "Unable to open the remote track", Toast.LENGTH_SHORT).show()
                }
            } finally {
                if (remoteOpenJob === thisJob) {
                    remoteOpenJob = null
                    remoteLoadUiState = null
                    pushPlaybackUiState(false)
                }
            }
        }
    }

    private fun openPathOrUrl(input: String, forceCaching: Boolean = false) {
        val trimmed = input.trim()
        if (isRemoteQueuePlaybackSource(trimmed)) {
            openRemoteTrack(trimmed, forceCaching)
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
        if (parseSmbSourceSpecFromInput(path) != null) {
            browserReturnView = activeView
            if (remoteBrowserController.openSmb(path, sourceNodeId = null, allowHostShareNavigation = true)) {
                selectDestination(MainView.Browser)
            }
            return
        }
        if (parseHttpSourceSpecFromInput(path) != null) {
            browserReturnView = activeView
            val node = runCatching {
                readNetworkNodes(activity.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE))
                    .firstOrNull { resolveNetworkNodeSourceId(it) == path }
            }.getOrNull()
            if (remoteBrowserController.openHttp(path, node?.id, node?.let(::resolveNetworkNodeHttpRootPath))) {
                selectDestination(MainView.Browser)
            }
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
            remoteBrowserController.clearMode()
            browserReturnView = MainView.Home
            currentBrowserSearch = ""
            openBrowserDirectoryInPlace(
                dir,
                locationId = null,
                restoreScroll = false,
                transition = BrowserTransitionDirection.FORWARD,
                persistLaunch = true
            )
            selectDestination(MainView.Browser)
        } else {
            Toast.makeText(activity, "Folder unavailable: $path", Toast.LENGTH_SHORT).show()
        }
    }

    private fun browserStorageLocations(): List<com.flopster101.siliconplayer.platform.PlatformStorageLocation> =
        runCatching { com.flopster101.siliconplayer.platform.detectAndroidStorageLocations(activity) }
            .getOrDefault(emptyList())

    private fun browserStorageRoots(): List<String> {
        val detected = browserStorageLocations().map { it.directory.absolutePath }
        return if (detected.isEmpty()) listOf("/", Environment.getExternalStorageDirectory().absolutePath) else detected
    }

    private fun isRememberBrowserLocationEnabled(): Boolean =
        shellPrefs.getBoolean(AppPreferenceKeys.REMEMBER_BROWSER_LOCATION, true)

    private fun browserLocationIdForRoot(dir: File): String =
        browserStorageLocations().firstOrNull { it.directory.absolutePath == dir.absolutePath }?.id
            ?: dir.absolutePath.ifBlank { "/" }

    private fun persistBrowserLaunchLocation(dir: File, locationId: String?) {
        if (!isRememberBrowserLocationEnabled()) return
        persistRememberedBrowserLaunchState(
            shellPrefs,
            BrowserLaunchState(locationId = locationId, directoryPath = dir.absolutePath)
        )
    }

    private fun openBrowserDirectoryInPlace(
        dir: File,
        locationId: String?,
        restoreScroll: Boolean,
        transition: BrowserTransitionDirection,
        persistLaunch: Boolean
    ) {
        currentBrowserDir = dir
        isBrowserAtLocationsHome = false
        browserSelectedLocationRoot = locationId?.let { id ->
            if (browserStorageRoots().contains(id)) id else null
        } ?: resolveXmlBrowserLocationRoot(dir.absolutePath, locationId, browserStorageRoots())
            ?: browserLocationIdForRoot(dir)
        if (persistLaunch) persistBrowserLaunchLocation(dir, browserSelectedLocationRoot)
        loadDirectoryIntoBrowserIfReady(dir, restoreScroll = restoreScroll, transition = transition)
    }

    private fun loadDirectoryIntoBrowserIfReady(
        dir: File,
        restoreScroll: Boolean,
        transition: BrowserTransitionDirection = BrowserTransitionDirection.NONE
    ) {
        val fragment = browserFragment() ?: return
        if (!fragment.isAdded || fragment.view == null || activeView != MainView.Browser) return
        loadDirectoryIntoBrowser(dir, restoreScroll = restoreScroll, transition = transition)
    }

    private fun openXmlBrowserLocationsHome() {
        browserSelectedLocationRoot = null
        isBrowserAtLocationsHome = true
        browserLoadingDirPath = null
        val fragment = browserFragment()
        if (fragment != null && fragment.isAdded && fragment.view != null) {
            fragment.showStorageLocations()
        }
    }

    private fun openBrowserFromFilesQuickAction() {
        remoteBrowserController.clearMode()
        browserReturnView = MainView.Home
        currentBrowserSearch = ""

        val remembered = if (isRememberBrowserLocationEnabled()) {
            readRememberedBrowserLaunchState(shellPrefs)
        } else {
            BrowserLaunchState()
        }
        val initialLocation = remembered.locationId
            ?.let { id -> browserStorageLocations().firstOrNull { it.id == id } }
        val targetDir = remembered.directoryPath
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?.let(::File)
            ?.takeIf { it.exists() && it.isDirectory }
            ?: initialLocation?.directory

        if (targetDir == null) {
            openXmlBrowserLocationsHome()
        } else {
            val resolvedLocationId = initialLocation?.id
                ?: resolveXmlBrowserLocationRoot(targetDir.absolutePath, null, browserStorageRoots())
            openBrowserDirectoryInPlace(
                targetDir,
                locationId = resolvedLocationId,
                restoreScroll = true,
                transition = BrowserTransitionDirection.FORWARD,
                persistLaunch = false
            )
        }
        selectDestination(MainView.Browser)
    }

    private fun navigateBrowserUp(): Boolean {
        if (remoteBrowserController.isActive) {
            return remoteBrowserController.navigateUp()
        }
        val fragment = browserFragment()
        if (fragment != null && fragment.handleBack()) return true
        if (isBrowserAtLocationsHome || fragment?.isShowingStorageLocations() == true) return false
        val archiveMount = findXmlArchiveMount(currentBrowserDir)
        if (archiveMount != null) {
            val currentMountPath = normalizedMountPath(currentBrowserDir)
            if (currentMountPath != archiveMount.mountRootPath) {
                val parent = currentBrowserDir.parentFile ?: return false
                openBrowserDirectoryInPlace(
                    parent,
                    locationId = browserSelectedLocationRoot,
                    restoreScroll = true,
                    transition = BrowserTransitionDirection.BACKWARD,
                    persistLaunch = true
                )
                return true
            }
            val returnDir = File(archiveMount.returnTargetPath).takeIf { it.exists() && it.isDirectory }
            if (returnDir == null) {
                openXmlBrowserLocationsHome()
            } else {
                openBrowserDirectoryInPlace(
                    returnDir,
                    locationId = browserSelectedLocationRoot,
                    restoreScroll = true,
                    transition = BrowserTransitionDirection.BACKWARD,
                    persistLaunch = true
                )
            }
            return true
        }

        val root = browserSelectedLocationRoot
            ?: resolveXmlBrowserLocationRoot(currentBrowserDir.absolutePath, null, browserStorageRoots())
            ?: "/"
        val parentPath = resolveXmlBrowserUpDirectory(currentBrowserDir.absolutePath, root)
        if (parentPath == null) {
            openXmlBrowserLocationsHome()
            return true
        }
        val parent = File(parentPath)
        if (!parent.exists() || !parent.isDirectory) {
            openXmlBrowserLocationsHome()
            return true
        }
        openBrowserDirectoryInPlace(
            parent,
            locationId = browserSelectedLocationRoot,
            restoreScroll = true,
            transition = BrowserTransitionDirection.BACKWARD,
            persistLaunch = true
        )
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

    private fun schedulePlayableContextForAnchor(path: String) {
        val anchor = File(path)
        val parent = anchor.parentFile ?: return
        if (visiblePlayableDirPath == parent.absolutePath &&
            visiblePlayableFiles.any { samePath(it.absolutePath, anchor.absolutePath) }
        ) {
            return
        }
        if (isRemoteQueuePlaybackSource(path)) return
        if (!parent.exists() || !parent.isDirectory) return
        val generation = ++playableContextGeneration
        ioExecutor.execute {
            val repository = createLocalRepository()
            val files = runCatching {
                repository.getFiles(parent)
                    .asSequence()
                    .filter { item ->
                        !item.isDirectory &&
                            (repository.isPlayableFile(item) || isSupportedPlaylistFile(item.file))
                    }
                    .map { item -> item.file }
                    .toList()
            }.getOrElse { emptyList() }
            mainHandler.post {
                if (playableContextGeneration != generation) return@post
                visiblePlayableDirPath = parent.absolutePath
                visiblePlayableFiles = files
                if (hasTrackLoaded) syncLivePlaybackUi()
            }
        }
    }

    private fun createLocalRepository(): FileRepository {
        val prefs = activity.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
        val supportedExts = cachedSupportedExtensions
        val sortArchivesBeforeFiles = prefs.getBoolean(
            AppPreferenceKeys.BROWSER_SORT_ARCHIVES_BEFORE_FILES,
            true
        )
        val nameSortMode = BrowserNameSortMode.fromStorage(
            prefs.getString(AppPreferenceKeys.BROWSER_NAME_SORT_MODE, null)
        )
        return FileRepository(
            supportedExtensions = supportedExts,
            prefs = prefs,
            sortArchivesBeforeFiles = sortArchivesBeforeFiles,
            nameSortMode = nameSortMode
        )
    }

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
        val prefs = shellPrefs
        val supportedExts = cachedSupportedExtensions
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
        val showParentEntry = prefs.getBoolean(
            AppPreferenceKeys.BROWSER_SHOW_PARENT_DIRECTORY_ENTRY,
            AppDefaults.Browser.showParentDirectoryEntry
        )
        fragment.beginDirectoryLoad(
            pathKey = dir.absolutePath,
            title = displayInfo.title,
            showLoadingView = showLoadingView,
            exitSelection = exitSelection,
            displayPath = displayInfo.displayPath,
            storageLabelOverride = displayInfo.storageLabelOverride,
            pathIconRes = displayInfo.pathIconRes,
            transition = transition,
            showParentEntry = showParentEntry
        )

        ioExecutor.execute {
            if (archiveMountForLoad == null) {
                runCatching { recordRecentFolder(dir) }
            }
            val favorites = runCatching {
                readPlaylistLibraryState(prefs).favorites.map { it.source }.toHashSet()
            }.getOrDefault(emptySet())
            val repository = FileRepository(
                supportedExtensions = supportedExts,
                prefs = prefs,
                sortArchivesBeforeFiles = sortArchivesBeforeFiles,
                nameSortMode = nameSortMode
            )
            val listedFiles = runCatching { repository.getFiles(dir) }.getOrElse { emptyList() }
            val playableFiles = listedFiles
                .asSequence()
                .filter { item -> repository.isPlayableFile(item) }
                .map { item -> item.file }
                .toList()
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
                cachedBrowserFavorites = favorites
                currentBrowserListingDir = dir.absolutePath
                currentBrowserListing = allFiles
                visiblePlayableFiles = playableFiles
                visiblePlayableDirPath = dir.absolutePath
                submitBrowserListing(
                    dir = dir,
                    allFiles = allFiles,
                    restoreScroll = restoreScroll,
                    transition = transition,
                    forceAppearAnimation = forceAppearAnimation,
                    favorites = favorites
                )
            }
        }
    }

    private fun submitBrowserListing(
        dir: File,
        allFiles: List<FileItem>,
        restoreScroll: Boolean,
        transition: BrowserTransitionDirection,
        forceAppearAnimation: Boolean,
        favorites: Set<String> = cachedBrowserFavorites
    ) {
        val fragment = browserFragment() ?: return
        if (!fragment.isAdded || fragment.view == null) return

        val prefs = shellPrefs
        val query = currentBrowserSearch.trim()
        val filtered = if (query.isEmpty()) {
            allFiles
        } else {
            allFiles.filter { matchesBrowserSearchQuery(it.name, query) }
        }
        val showParent = prefs.getBoolean(
            AppPreferenceKeys.BROWSER_SHOW_PARENT_DIRECTORY_ENTRY,
            AppDefaults.Browser.showParentDirectoryEntry
        )
        val showChip = prefs.getBoolean(
            AppPreferenceKeys.BROWSER_SHOW_FILE_ICON_CHIP_BACKGROUND,
            AppDefaults.Browser.showFileIconChipBackground
        )
        val thumbnailLimit = if (Runtime.getRuntime().availableProcessors() <= 4 ||
            activity.packageManager.hasSystemFeature(PackageManager.FEATURE_WATCH)
        ) 72 else 180
        browserListingThumbnailPreference = showLocalBrowserThumbnails
        val showThumbnails = filtered.size <= thumbnailLimit && browserListingThumbnailPreference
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
                        isFavorite = favorites.contains(f.absolutePath),
                        thumbnailFile = f.takeIf {
                            showThumbnails && item.kind == FileItem.Kind.AudioFile && !item.isDirectory &&
                                previewKind == null && extensionCandidatesForName(f.name).none(::isBrowserVideoExtension)
                        }
                    )
                )
            }
        }

        val displayInfo = browserDisplayInfo(dir)
        fragment.submitDirectory(
            pathKey = dir.absolutePath,
            title = displayInfo.title,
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

    private fun loadPlayerPreferences() {
        val prefs = activity.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
        preferredRepeatMode = RepeatMode.fromStorage(
            prefs.getString(
                AppPreferenceKeys.PREFERRED_REPEAT_MODE,
                prefs.getString(
                    AppPreferenceKeys.SESSION_CURRENT_REPEAT_MODE,
                    RepeatMode.None.storageValue
                )
            )
        )
        persistRepeatMode = prefs.getBoolean(AppPreferenceKeys.PERSIST_REPEAT_MODE, true)
        previousRestartsAfterThreshold = prefs.getBoolean(
            AppPreferenceKeys.PREVIOUS_RESTART_AFTER_THRESHOLD,
            true
        )
        playlistWrapNavigation = prefs.getBoolean(
            AppPreferenceKeys.PLAYLIST_WRAP_NAVIGATION,
            true
        )
        fadePauseResume = prefs.getBoolean(
            AppPreferenceKeys.FADE_PAUSE_RESUME,
            AppDefaults.Player.fadePauseResume
        )
        keepScreenOn = prefs.getBoolean(
            AppPreferenceKeys.KEEP_SCREEN_ON,
            AppDefaults.Player.keepScreenOn
        )
        visualizationKeepScreenOn = prefs.getBoolean(
            AppPreferenceKeys.VISUALIZATION_KEEP_SCREEN_ON,
            AppDefaults.Visualization.keepScreenOn
        )
        canvasTapToSeekSeconds = prefs.getInt(
            AppPreferenceKeys.CANVAS_TAP_TO_SEEK_SECONDS,
            AppDefaults.Player.canvasTapToSeekSeconds
        )
        artworkCornerRadiusDp = prefs.getInt(
            AppPreferenceKeys.PLAYER_ARTWORK_CORNER_RADIUS_DP,
            AppDefaults.Player.artworkCornerRadiusDp
        )
        showAudioOutputRouteChip = prefs.getBoolean(
            AppPreferenceKeys.PLAYER_SHOW_AUDIO_OUTPUT_CHIP,
            AppDefaults.Player.showAudioOutputRouteChip
        )
        filenameDisplayMode = FilenameDisplayMode.fromStorage(
            prefs.getString(
                AppPreferenceKeys.FILENAME_DISPLAY_MODE,
                AppDefaults.Player.filenameDisplayMode.storageValue
            )
        )
        filenameOnlyWhenTitleMissing = prefs.getBoolean(
            AppPreferenceKeys.FILENAME_ONLY_WHEN_TITLE_MISSING,
            false
        )
        if (!hasTrackLoaded) {
            activeRepeatMode = preferredRepeatMode
        }
    }

    private fun registerAudioRouteObserver() {
        if (audioRouteReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            addAction(Intent.ACTION_HEADSET_PLUG)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
        }
        audioRouteReceiverRegistered = runCatching {
            ContextCompat.registerReceiver(
                activity,
                audioRouteReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            true
        }.getOrElse {
            runCatching {
                activity.registerReceiver(audioRouteReceiver, filter)
                true
            }.getOrDefault(false)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val manager = activity.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val callback = object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                    refreshAudioRoute()
                }

                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                    refreshAudioRoute()
                }
            }
            audioRouteDeviceCallback = callback
            runCatching { manager?.registerAudioDeviceCallback(callback, mainHandler) }
        }
    }

    private fun unregisterAudioRouteObserver() {
        if (audioRouteReceiverRegistered) {
            runCatching { activity.unregisterReceiver(audioRouteReceiver) }
            audioRouteReceiverRegistered = false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            audioRouteDeviceCallback?.let { callback ->
                val manager = activity.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                runCatching { manager?.unregisterAudioDeviceCallback(callback) }
            }
            audioRouteDeviceCallback = null
        }
    }

    private fun refreshAudioRoute() {
        val route = runCatching { resolveCurrentAudioOutputRoute(activity) }.getOrNull() ?: return
        if (route != currentAudioRoute) {
            currentAudioRoute = route
            pushPlaybackUiState(lastKnownPlaying)
        }
    }

    private fun registerPlaybackBroadcastReceiver() {
        if (playbackBroadcastReceiverRegistered) return
        val filter = IntentFilter(PlaybackService.ACTION_BROADCAST_CLEARED).apply {
            addAction(PlaybackService.ACTION_BROADCAST_PREVIOUS_TRACK_REQUEST)
            addAction(PlaybackService.ACTION_BROADCAST_NEXT_TRACK_REQUEST)
            addAction(PlaybackService.ACTION_BROADCAST_REPEAT_MODE_CHANGED)
        }
        playbackBroadcastReceiverRegistered = runCatching {
            ContextCompat.registerReceiver(
                activity,
                playbackBroadcastReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            true
        }.getOrDefault(false)
    }

    private fun unregisterPlaybackBroadcastReceiver() {
        if (!playbackBroadcastReceiverRegistered) return
        runCatching { activity.unregisterReceiver(playbackBroadcastReceiver) }
        playbackBroadcastReceiverRegistered = false
    }

    private fun updateKeepScreenOnFlag() {
        val window = activity.window ?: return
        val keepForViz = visualizationKeepScreenOn &&
            currentVisualizationMode() != VisualizationMode.Off &&
            lastKnownPlaying &&
            isPlayerExpanded
        if ((keepScreenOn && isPlayerExpanded) || keepForViz) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun canResumeStoppedTrack(): Boolean =
        lastStoppedPlaylistResume != null ||
            lastStoppedFile != null ||
            !lastStoppedSourceId.isNullOrBlank()

    private fun resumeLastStoppedPlayback(autoStart: Boolean): Boolean {
        val playlistResume = lastStoppedPlaylistResume
        if (playlistResume != null) {
            val (playlist, entryId) = playlistResume
            val entry = playlist.entries.firstOrNull { it.id == entryId }
            val localFile = entry?.let { resolvePlaylistEntryLocalFile(it.source) }
            if (entry != null && (localFile == null || (localFile.exists() && localFile.isFile))) {
                playStoredPlaylist(playlist, shuffle = activePlaylistShuffleActive, entryId = entry.id)
                return true
            }
            lastStoppedPlaylistResume = null
        }
        val stoppedFile = lastStoppedFile
        if (stoppedFile != null && stoppedFile.exists() && stoppedFile.isFile) {
            loadAndPlayTrack(
                path = stoppedFile.absolutePath,
                title = stoppedFile.nameWithoutExtension,
                artist = null,
                autoStart = autoStart
            )
            return true
        }
        val stoppedSource = lastStoppedSourceId?.takeIf { it.isNotBlank() }
        if (stoppedSource != null) {
            if (isRemoteQueuePlaybackSource(stoppedSource)) {
                openRemoteTrack(stoppedSource, forceCaching = false, title = null)
            } else {
                val local = File(stoppedSource)
                if (!local.exists()) {
                    lastStoppedSourceId = null
                    return false
                }
                loadAndPlayTrack(local.absolutePath, local.nameWithoutExtension, null, autoStart = autoStart)
            }
            return true
        }
        return false
    }

    private fun nextQueueLocalPath(): String? {
        val playlist = activePlaylist
        val currentId = activePlaylistEntryId
        if (playlist != null && !currentId.isNullOrBlank() && playlist.entries.isNotEmpty()) {
            val shouldWrap = activeRepeatMode == RepeatMode.Playlist || playlistWrapNavigation
            val currentIndex = playlist.entries.indexOfFirst { it.id == currentId }
            val targetIndex = resolveAdjacentIndex(currentIndex, 1, playlist.entries.size, shouldWrap)
                ?: return null
            return playlist.entries.getOrNull(targetIndex)
                ?.let { resolvePlaylistEntryLocalFile(it.source)?.absolutePath }
        }
        return swipeAdjacentFileKey(1)
    }

    private fun syncPlaybackService(isPlayingOverride: Boolean = lastKnownPlaying) {
        val file = activeTrackPath?.let(::File)
        val sourceId = activeTrackSourceId ?: activeTrackPath
        if (!hasTrackLoaded && file == null && sourceId.isNullOrBlank()) {
            lastServiceSyncSignature = null
            return
        }
        val sig = "$sourceId|$activeTrackTitle|$activeTrackArtist|$activeTrackDuration|$isPlayingOverride|" +
            "$activeRepeatMode|$activeTrackRepeatCapabilities|$activeTrackPlaybackCapabilities"
        if (sig == lastServiceSyncSignature) return
        lastServiceSyncSignature = sig
        runCatching {
            syncPlaybackServiceFromUiState(
                context = activity,
                selectedFile = file,
                currentPlaybackSourceId = sourceId,
                currentPlaybackRequestUrl = currentPlaylistMetadataEntry()?.requestUrlHint,
                metadataTitle = activeTrackTitle,
                metadataArtist = activeTrackArtist,
                durationSeconds = activeTrackDuration,
                positionSeconds = activeTrackPosition,
                isPlaying = isPlayingOverride,
                preferredRepeatMode = preferredRepeatMode,
                activeRepeatMode = activeRepeatMode,
                repeatModeCapabilitiesFlags = activeTrackRepeatCapabilities,
                playbackCapabilitiesFlags = activeTrackPlaybackCapabilities
            )
        }
    }

    private fun clearTrackState(clearQueue: Boolean = true) {
        clearOptimisticPlaybackState()
        updateChannelScopeCapture(null)
        activeTrackPath = null
        activeTrackTitle = ""
        activeTrackArtist = ""
        activeTrackAlbum = ""
        activeTrackDecoder = null
        activeTrackDuration = 0.0
        activeTrackPosition = 0.0
        activeTrackSampleRateHz = 0
        activeTrackChannelCount = 0
        activeTrackBitDepthLabel = "Unknown"
        activeTrackSubtuneCount = 0
        activeTrackCurrentSubtuneIndex = 0
        activeTrackPlaybackCapabilities =
            PLAYBACK_CAP_SEEK or PLAYBACK_CAP_RELIABLE_DURATION or PLAYBACK_CAP_LIVE_REPEAT_MODE
        activeTrackRepeatCapabilities = REPEAT_CAP_ALL
        activeTrackFormatLabel = null
        activeTrackBitrateOrSize = null
        activeTrackArtwork = null
        activeTrackIsFavorited = false
        activeTrackLoading = false
        nativeTrackActive = false
        pendingSeekUi = false
        lastKnownPlaying = false
        hasTrackLoaded = false
        activeTrackSourceId = null
        activeTrackSubtuneIndex = null
        if (clearQueue) {
            activePlaylist = null
            activePlaylistEntryId = null
            activePlaylistShuffleActive = false
        }
        applyAudioEffectsForCurrentTrack()
        technicalInfoGeneration += 1
        artworkGeneration += 1
        lastPublishedMiniState = null
        lastPublishedPlayerState = null
    }

    private fun restoreSessionPreview() {
        val prefs = activity.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
        val sourceId = prefs.getString(AppPreferenceKeys.SESSION_RESUME_SOURCE_ID, null)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: return

        activeTrackPath = sourceId
        activeTrackSourceId = sourceId
        activeTrackTitle = prefs.getString(AppPreferenceKeys.SESSION_RESUME_TITLE, null)
            ?.takeIf { it.isNotBlank() } ?: inferredDisplayTitleForName(File(sourceId).name)
        activeTrackArtist = prefs.getString(AppPreferenceKeys.SESSION_RESUME_ARTIST, null)
            ?.takeIf { it.isNotBlank() } ?: "Unknown Artist"
        activeTrackAlbum = ""
        activeTrackDecoder = runCatching { NativeBridge.getCurrentDecoderName().takeIf { it.isNotBlank() } }.getOrNull()
        activeTrackDuration = prefs.getFloat(AppPreferenceKeys.SESSION_RESUME_DURATION_SECONDS, 0f).toDouble()
        val storedPosition = prefs.getFloat(AppPreferenceKeys.SESSION_RESUME_POSITION_SECONDS, 0f).toDouble()
        activeTrackPosition = runCatching {
            SiliconCoreBridge.playbackResumePosition(storedPosition, activeTrackDuration)
        }.getOrNull()?.takeUnless { it.isNaN() }
            ?: storedPosition.coerceAtLeast(0.0)
        activeTrackPlaybackCapabilities = prefs.getInt(
            AppPreferenceKeys.SESSION_RESUME_PLAYBACK_CAPABILITIES,
            PLAYBACK_CAP_SEEK or PLAYBACK_CAP_RELIABLE_DURATION or PLAYBACK_CAP_LIVE_REPEAT_MODE
        )
        activeTrackRepeatCapabilities = prefs.getInt(
            AppPreferenceKeys.SESSION_RESUME_REPEAT_CAPABILITIES,
            REPEAT_CAP_ALL
        )
        val sessionPlaylist = readStoredPlaylistFromJson(
            prefs.getString(AppPreferenceKeys.SESSION_RESUME_ACTIVE_PLAYLIST_JSON, null)
        )
        val sessionEntryId = prefs.getString(AppPreferenceKeys.SESSION_RESUME_ACTIVE_PLAYLIST_ENTRY_ID, null)
        if (sessionPlaylist != null &&
            sessionEntryId != null &&
            sessionPlaylist.entries.any { it.id == sessionEntryId }
        ) {
            activePlaylist = sessionPlaylist
            activePlaylistEntryId = sessionEntryId
            activePlaylistShuffleActive = prefs.getBoolean(
                AppPreferenceKeys.SESSION_RESUME_ACTIVE_PLAYLIST_SHUFFLE_ACTIVE,
                false
            )
        }
        activeRepeatMode = resolveActiveRepeatMode(
            preferredRepeatMode = preferredRepeatMode,
            repeatModeCapabilitiesFlags = activeTrackRepeatCapabilities,
            includeSubtuneRepeat = false,
            includeTrackRepeat = true
        )
        activeTrackSubtuneCount = 0
        activeTrackCurrentSubtuneIndex = 0
        hasTrackLoaded = true
        isPlayerSurfaceVisible = true
        nativeTrackActive = false
        applyAudioEffectsForCurrentTrack()
        refreshFavoriteState()
        refreshArtworkForCurrentTrack()
        scheduleTechnicalInfoRefresh()
        pushPlaybackUiState(isPlaying = false)
        syncPlaybackService(isPlayingOverride = false)
    }

    private fun persistResumeCheckpoint(force: Boolean = false) {
        val sourceId = (activeTrackSourceId ?: activeTrackPath)?.takeIf { it.isNotBlank() }
        if (sourceId == null) {
            clearResumeCheckpoint()
            return
        }
        if (activeTrackDuration <= 0.0 || activeTrackPosition > activeTrackDuration + 0.5) {
            clearResumeCheckpoint()
            return
        }
        val clampedPosition = activeTrackPosition.coerceIn(0.0, activeTrackDuration)
        val positionBucket = (clampedPosition * 2.0).toInt()
        val durationBucket = (activeTrackDuration * 2.0).toInt()
        if (!force &&
            lastPersistedResumeSource == sourceId &&
            lastPersistedResumePositionBucket == positionBucket &&
            lastPersistedResumeDurationBucket == durationBucket &&
            lastPersistedResumePlaying == lastKnownPlaying &&
            lastPersistedResumeTitle == activeTrackTitle &&
            lastPersistedResumeArtist == activeTrackArtist
        ) {
            return
        }
        shellPrefs
            .edit()
            .putString(AppPreferenceKeys.SESSION_RESUME_SOURCE_ID, sourceId)
            .putFloat(AppPreferenceKeys.SESSION_RESUME_POSITION_SECONDS, clampedPosition.toFloat())
            .putFloat(AppPreferenceKeys.SESSION_RESUME_DURATION_SECONDS, activeTrackDuration.toFloat())
            .putBoolean(AppPreferenceKeys.SESSION_RESUME_WAS_PLAYING, lastKnownPlaying)
            .putString(AppPreferenceKeys.SESSION_RESUME_TITLE, activeTrackTitle)
            .putString(AppPreferenceKeys.SESSION_RESUME_ARTIST, activeTrackArtist)
            .putInt(
                AppPreferenceKeys.SESSION_RESUME_PLAYBACK_CAPABILITIES,
                activeTrackPlaybackCapabilities
            )
            .putInt(
                AppPreferenceKeys.SESSION_RESUME_REPEAT_CAPABILITIES,
                activeTrackRepeatCapabilities
            )
            .apply()
        lastPersistedResumeSource = sourceId
        lastPersistedResumePositionBucket = positionBucket
        lastPersistedResumeDurationBucket = durationBucket
        lastPersistedResumePlaying = lastKnownPlaying
        lastPersistedResumeTitle = activeTrackTitle
        lastPersistedResumeArtist = activeTrackArtist
        lastPersistedResumeAtMs = SystemClock.uptimeMillis()
    }

    private fun clearResumeCheckpoint() {
        val prefs = activity.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.contains(AppPreferenceKeys.SESSION_RESUME_SOURCE_ID)) return
        prefs.edit()
            .remove(AppPreferenceKeys.SESSION_RESUME_SOURCE_ID)
            .remove(AppPreferenceKeys.SESSION_RESUME_POSITION_SECONDS)
            .remove(AppPreferenceKeys.SESSION_RESUME_DURATION_SECONDS)
            .remove(AppPreferenceKeys.SESSION_RESUME_WAS_PLAYING)
            .remove(AppPreferenceKeys.SESSION_RESUME_TITLE)
            .remove(AppPreferenceKeys.SESSION_RESUME_ARTIST)
            .remove(AppPreferenceKeys.SESSION_RESUME_PLAYBACK_CAPABILITIES)
            .remove(AppPreferenceKeys.SESSION_RESUME_REPEAT_CAPABILITIES)
            .apply()
        lastPersistedResumeSource = null
        lastPersistedResumePositionBucket = Int.MIN_VALUE
        lastPersistedResumeDurationBucket = Int.MIN_VALUE
        lastPersistedResumePlaying = null
        lastPersistedResumeTitle = null
        lastPersistedResumeArtist = null
    }

    private fun persistActivePlaylistSession() {
        val prefs = activity.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
        val sourceId = activeTrackSourceId ?: activeTrackPath
        val playlist = activePlaylist
        val entryId = activePlaylistEntryId
        val editor = prefs.edit()
        if (sourceId != null &&
            playlist != null &&
            entryId != null &&
            playlist.entries.any { it.id == entryId }
        ) {
            editor
                .putString(AppPreferenceKeys.SESSION_RESUME_ACTIVE_PLAYLIST_SOURCE_ID, sourceId)
                .putString(
                    AppPreferenceKeys.SESSION_RESUME_ACTIVE_PLAYLIST_JSON,
                    writeStoredPlaylistToJson(playlist)
                )
                .putString(AppPreferenceKeys.SESSION_RESUME_ACTIVE_PLAYLIST_ENTRY_ID, entryId)
                .putBoolean(
                    AppPreferenceKeys.SESSION_RESUME_ACTIVE_PLAYLIST_SHUFFLE_ACTIVE,
                    activePlaylistShuffleActive
                )
        } else {
            editor
                .remove(AppPreferenceKeys.SESSION_RESUME_ACTIVE_PLAYLIST_SOURCE_ID)
                .remove(AppPreferenceKeys.SESSION_RESUME_ACTIVE_PLAYLIST_JSON)
                .remove(AppPreferenceKeys.SESSION_RESUME_ACTIVE_PLAYLIST_ENTRY_ID)
                .remove(AppPreferenceKeys.SESSION_RESUME_ACTIVE_PLAYLIST_SHUFFLE_ACTIVE)
        }
        editor.apply()
    }

    private fun loadAndPlayTrack(
        path: String,
        title: String?,
        artist: String?,
        forcedDecoderName: String? = null,
        sourceIdOverride: String? = null,
        subtuneIndex: Int? = null,
        clearQueue: Boolean = true,
        alreadyLoaded: Boolean = false,
        autoStart: Boolean = true,
        expandPlayer: Boolean = false
    ) {
        if (activity !is MainActivity) return
        if (!alreadyLoaded) remoteOpenJob?.cancel()
        val wasPlayingBefore = lastKnownPlaying
        clearOptimisticPlaybackState()
        trackLoadJob?.cancel()
        activeTrackLoading = true
        isPlayerSurfaceVisible = true
        pushPlaybackUiState(isPlaying = false)
        val prefs = shellPrefs
        val resolvedSourceId = sourceIdOverride ?: path
        if (clearQueue) {
            activePlaylist = null
            activePlaylistEntryId = null
            activePlaylistShuffleActive = false
        }
        trackLoadJob = activity.lifecycleScope.launch {
            runCatching {
                val snapshot = withContext(Dispatchers.IO) {
                    runCatching { NativeBridge.setFastTrackSwitchStartupHint(wasPlayingBefore) }
                    if (!alreadyLoaded) {
                        // Stop the live stream before opening so callbacks cannot race setUrl.
                        runCatching { NativeBridge.releaseCurrentDecoder() }
                        coroutineContext.ensureActive()
                        NativeBridge.replaceCurrentAudio(path, forcedDecoderName)
                    }
                    coroutineContext.ensureActive()
                    if (subtuneIndex != null && subtuneIndex > 0) {
                        runCatching { NativeBridge.selectSubtune(subtuneIndex) }
                    }
                    readNativeTrackSnapshot()
                }
                coroutineContext.ensureActive()
                if (forcedDecoderName != null && !snapshotAppearsValid(snapshot)) {
                    clearTrackState()
                    error("Could not open this file with $forcedDecoderName")
                }
                val loadedTitle = snapshot.title.ifBlank {
                    title?.takeIf { it.isNotBlank() } ?: inferredDisplayTitleForName(File(path).name)
                }
                val loadedArtist = snapshot.artist.ifBlank {
                    artist?.takeIf { it.isNotBlank() } ?: "Unknown Artist"
                }
                val loadedAlbum = snapshot.album
                val loadedDecoder = snapshot.decoderName?.trim()?.takeIf { it.isNotEmpty() }
                val loadedDuration = snapshot.durationSeconds.coerceAtLeast(0.0)
                val loadedSampleRate = snapshot.sampleRateHz
                val loadedChannels = snapshot.channelCount
                val loadedBitDepth = snapshot.bitDepthLabel.ifBlank { "Unknown" }
                val loadedSubtuneCount = snapshot.subtuneCount.coerceAtLeast(0)
                val loadedSubtuneIndex = snapshot.currentSubtuneIndex.coerceAtLeast(0)
                val loadedPlaybackCaps = snapshot.playbackCapabilitiesFlags
                val loadedRepeatCaps = snapshot.repeatModeCapabilitiesFlags
                lastStoppedFile = File(path)
                lastStoppedSourceId = resolvedSourceId
                activeTrackSourceId = resolvedSourceId
                activeTrackSubtuneIndex = subtuneIndex
                activeTrackPath = path
                activeTrackTitle = loadedTitle
                activeTrackArtist = loadedArtist
                activeTrackAlbum = loadedAlbum
                activeTrackDecoder = loadedDecoder
                activeTrackDuration = loadedDuration
                activeTrackPosition = 0.0
                activeTrackSampleRateHz = loadedSampleRate
                activeTrackChannelCount = loadedChannels
                activeTrackBitDepthLabel = loadedBitDepth
                activeTrackSubtuneCount = loadedSubtuneCount
                activeTrackCurrentSubtuneIndex = loadedSubtuneIndex
                activeTrackPlaybackCapabilities = loadedPlaybackCaps
                activeTrackRepeatCapabilities = loadedRepeatCaps
                nativeTrackActive = true
                lastSnapshotPollAtMs = SystemClock.uptimeMillis()
                hasTrackLoaded = true
                isPlayerSurfaceVisible = true
                val started = withContext(Dispatchers.IO) {
                    applyAudioEffectsForCurrentTrack()
                    applyResolvedRepeatModeForCurrentTrack()
                    coroutineContext.ensureActive()
                    if (!autoStart) return@withContext false
                    val canStart = prepareBitPerfectForPlayback(activity, prefs, loadedSampleRate)
                    if (!canStart) return@withContext false
                    coroutineContext.ensureActive()
                    NativeBridge.startEngine()
                    runCatching { NativeBridge.consumeNaturalEndEvent() }
                    true
                }
                coroutineContext.ensureActive()
                if (started) {
                    recordRecentPlayedFile(resolvedSourceId, activeTrackTitle, activeTrackArtist, activeTrackDecoder)
                }
                refreshFavoriteState()
                scheduleTechnicalInfoRefresh()
                refreshArtworkForCurrentTrack()
                activeTrackLoading = false
                if (expandPlayer) setPlayerExpanded(true)
                pushPlaybackUiState(isPlaying = started)
                syncPlaybackService(isPlayingOverride = started)
                persistActivePlaylistSession()
                persistResumeCheckpoint(force = true)
                schedulePlayableContextForAnchor(path)
                schedulePlaybackListRefresh()
            }.onFailure { err ->
                if (err is CancellationException) throw err
                activeTrackLoading = false
                pushPlaybackUiState(isPlaying = false)
                Toast.makeText(activity, "Playback failed: ${err.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun applyResolvedRepeatModeForCurrentTrack() {
        val resolved = resolveActiveRepeatMode(
            preferredRepeatMode = preferredRepeatMode,
            repeatModeCapabilitiesFlags = activeTrackRepeatCapabilities,
            includeSubtuneRepeat = activeTrackSubtuneCount > 1,
            includeTrackRepeat = true
        )
        activeRepeatMode = resolved
        runCatching { NativeBridge.setRepeatMode(resolved.nativeValue) }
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
        val localFile = resolvePlaylistEntryLocalFile(entry.source)
        if (localFile != null) {
            if (!localFile.exists() || !localFile.isFile) {
                Toast.makeText(activity, "Playlist entry is not available", Toast.LENGTH_SHORT).show()
                return
            }
            loadAndPlayTrack(
                path = localFile.absolutePath,
                title = entry.effectiveTitle,
                artist = entry.artist,
                sourceIdOverride = localFile.absolutePath,
                subtuneIndex = entry.subtuneIndex,
                clearQueue = false
            )
            return
        }
        val input = sanitizePlaylistTrackRequestUrlHint(entry.source, entry.requestUrlHint)
            ?: entry.source
        if (isRemoteQueuePlaybackSource(input)) {
            openRemoteTrack(
                input = input,
                title = entry.effectiveTitle,
                artist = entry.artist,
                initialSubtuneIndex = entry.subtuneIndex,
                clearQueue = false
            )
        } else {
            Toast.makeText(activity, "Playlist entry is not available", Toast.LENGTH_SHORT).show()
        }
    }

    private fun playAdjacentQueueEntry(offset: Int, wrap: Boolean? = null): Boolean {
        val playlist = activePlaylist
        val currentId = activePlaylistEntryId
        if (playlist != null && !currentId.isNullOrBlank() && playlist.entries.isNotEmpty()) {
            val shouldWrap = wrap ?: playlistWrapNavigation
            val session = playbackSession
            val navigation = session?.adjacent(currentId, offset, wrap = shouldWrap)
            val targetIndex = navigation?.first
                ?: run {
                    val currentIndex = playlist.entries.indexOfFirst { it.id == currentId }
                    resolveAdjacentIndex(currentIndex, offset, playlist.entries.size, shouldWrap)
                        ?: return false
                }
            val target = playlist.entries.getOrNull(targetIndex) ?: return false
            if (navigation?.wrapped == true) {
                Toast.makeText(
                    activity,
                    if (offset < 0) "Wrapped to last track" else "Wrapped to first track",
                    Toast.LENGTH_SHORT
                ).show()
            }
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
        return playAdjacentLocalFile(offset, wrap ?: playlistWrapNavigation)
    }

    private fun playAdjacentLocalFile(offset: Int, wrap: Boolean): Boolean {
        val anchorPath = activeTrackPath ?: return false
        val sourceId = activeTrackSourceId ?: anchorPath
        if (isRemoteQueuePlaybackSource(sourceId)) return false
        val anchorFile = File(anchorPath)
        val parentDirectory = anchorFile.parentFile
        val repository = createLocalRepository()
        val candidates = if (
            visiblePlayableDirPath == anchorFile.parentFile?.absolutePath &&
            visiblePlayableFiles.isNotEmpty() &&
            visiblePlayableFiles.any { samePath(it.absolutePath, anchorPath) }
        ) {
            visiblePlayableFiles
        } else if (parentDirectory != null && parentDirectory.exists() && parentDirectory.isDirectory) {
            runCatching {
                repository.getFiles(parentDirectory)
                    .asSequence()
                    .filter { item ->
                        !item.isDirectory &&
                            (repository.isPlayableFile(item) || isSupportedPlaylistFile(item.file))
                    }
                    .map { item -> item.file }
                    .toList()
            }.getOrElse { emptyList() }
        } else {
            listOf(anchorFile)
        }
        val filtered = candidates.filter { file ->
            samePath(file.absolutePath, anchorPath) ||
                (activePlaylist?.entries.orEmpty().none { entry ->
                    val local = resolvePlaylistEntryLocalFile(entry.source)
                    local != null && samePath(local.absolutePath, file.absolutePath)
                })
        }
        if (filtered.isEmpty()) return false
        val currentIndex = filtered.indexOfFirst { samePath(it.absolutePath, anchorPath) }
        if (currentIndex !in filtered.indices) return false
        val targetIndex = resolveAdjacentIndex(currentIndex, offset, filtered.size, wrap) ?: return false
        if (wrap && currentIndex + offset !in filtered.indices && filtered.size > 1) {
            Toast.makeText(
                activity,
                if (offset < 0) "Wrapped to last track" else "Wrapped to first track",
                Toast.LENGTH_SHORT
            ).show()
        }
        val targetFile = filtered.getOrNull(targetIndex) ?: return false
        if (isSupportedPlaylistFile(targetFile)) {
            openLocalPlaylistFile(targetFile)
        } else {
            loadAndPlayTrack(
                path = targetFile.absolutePath,
                title = targetFile.nameWithoutExtension,
                artist = null
            )
        }
        return true
    }

    private fun savePlaylistDocumentToLibrary(document: com.flopster101.siliconplayer.ParsedPlaylistDocument) {
        val prefs = activity.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
        val state = readPlaylistLibraryState(prefs)
        PlaylistXmlDialogs.showNewPlaylist(
            context = activity,
            existingTitles = state.playlists.map { it.title }.toSet(),
            initialTitle = document.title
        ) { name ->
            val latest = readPlaylistLibraryState(prefs)
            val saved = buildImportedPlaylist(document).copy(
                title = name,
                updatedAtMs = System.currentTimeMillis()
            )
            writePlaylistLibraryState(prefs, latest.copy(playlists = latest.playlists + saved))
            refreshLibraryFragment()
            Toast.makeText(activity, "Saved \"$name\"", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openLocalPlaylistFile(file: File) {
        ioExecutor.execute {
            val document = runCatching { parsePlaylistFileDocument(file, file.absolutePath) }.getOrNull()
            mainHandler.post {
                if (document == null || document.entries.isEmpty()) {
                    Toast.makeText(activity, "Unable to open playlist", Toast.LENGTH_SHORT).show()
                    return@post
                }
                val prefs = activity.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
                PlaylistXmlDialogs.showPlaylistOpenAction(
                    context = activity,
                    title = document.title,
                    entryCount = document.entries.size,
                    onPlayNow = {
                        playStoredPlaylist(buildImportedPlaylist(document), shuffle = false)
                    },
                    onBrowseEntries = {
                        PlayerSelectorsXmlDialogs.showActivePlaylist(
                            context = activity,
                            title = "Playlist",
                            subtitle = document.title,
                            shuffleActive = false,
                            entries = document.entries,
                            currentEntryId = null,
                            onSelectEntry = { entry ->
                                playStoredPlaylist(
                                    buildImportedPlaylist(document),
                                    shuffle = false,
                                    entryId = entry.id
                                )
                            },
                            onSaveAsPlaylist = { savePlaylistDocumentToLibrary(document) },
                            onEntryAddTrackToPlaylist = { entry -> showAddToPlaylistDialog(entry) },
                            onEntryToggleFavorite = { entry ->
                                toggleFavoriteSource(entry.source, entry.title, entry.artist)
                            },
                            isEntryFavorite = { entry ->
                                readPlaylistLibraryState(prefs).favorites.any { samePath(it.source, entry.source) }
                            }
                        )
                    },
                    onSaveAsPlaylist = { savePlaylistDocumentToLibrary(document) }
                )
            }
        }
    }

    private fun swipeAdjacentFileKey(offset: Int): String? {
        val anchorPath = activeTrackPath ?: return null
        val key = Triple(anchorPath, visiblePlayableDirPath, visiblePlayableFiles.size)
        if (key != lastSwipeKeysKey) {
            lastSwipeKeysKey = key
            cachedSwipePrevKey = null
            cachedSwipeNextKey = null
            if (!isRemoteQueuePlaybackSource(activeTrackSourceId ?: anchorPath) &&
                visiblePlayableDirPath == File(anchorPath).parentFile?.absolutePath &&
                visiblePlayableFiles.isNotEmpty()
            ) {
                val index = visiblePlayableFiles.indexOfFirst { samePath(it.absolutePath, anchorPath) }
                if (index >= 0) {
                    cachedSwipePrevKey = resolveAdjacentIndex(index, -1, visiblePlayableFiles.size, wrap = false)
                        ?.let { visiblePlayableFiles.getOrNull(it)?.absolutePath }
                    cachedSwipeNextKey = resolveAdjacentIndex(index, 1, visiblePlayableFiles.size, wrap = false)
                        ?.let { visiblePlayableFiles.getOrNull(it)?.absolutePath }
                }
            }
        }
        return if (offset < 0) cachedSwipePrevKey else cachedSwipeNextKey
    }

    private fun scheduleSwipeArtworkLoads(prevKey: String?, nextKey: String?) {
        if (prevKey == swipePrevTrackKey && nextKey == swipeNextTrackKey) return
        swipePrevTrackKey = prevKey
        swipeNextTrackKey = nextKey
        swipePrevArtwork = null
        swipeNextArtwork = null
        if (prevKey == null && nextKey == null) return
        val generation = ++swipeArtworkGeneration
        val prevFile = prevKey?.let(::File)
        val nextFile = nextKey?.let(::File)
        playerIoExecutor.execute {
            val prev = prevFile?.let { file ->
                runCatching {
                    loadArtworkBitmapForSource(
                        context = activity,
                        displayFile = file,
                        sourceId = file.absolutePath,
                        requestUrl = null
                    )
                }.getOrNull()
            }
            val next = nextFile?.let { file ->
                runCatching {
                    loadArtworkBitmapForSource(
                        context = activity,
                        displayFile = file,
                        sourceId = file.absolutePath,
                        requestUrl = null
                    )
                }.getOrNull()
            }
            mainHandler.post {
                if (swipeArtworkGeneration != generation) return@post
                swipePrevArtwork = prev
                swipeNextArtwork = next
                if (hasTrackLoaded) pushPlaybackUiState(lastKnownPlaying)
            }
        }
    }

    private fun directNavigationAvailable(offset: Int): Boolean {
        val playlist = activePlaylist
        if (playlist != null && !activePlaylistEntryId.isNullOrBlank() && playlist.entries.isNotEmpty()) {
            return canNavigatePlaylist(playlist, offset)
        }
        val anchorPath = activeTrackPath ?: return false
        val key = DirectNavKey(anchorPath, visiblePlayableDirPath, visiblePlayableFiles.size, playlistWrapNavigation)
        if (key != lastDirectNavKey) {
            lastDirectNavKey = key
            val sourceId = activeTrackSourceId ?: anchorPath
            if (isRemoteQueuePlaybackSource(sourceId) ||
                visiblePlayableDirPath != File(anchorPath).parentFile?.absolutePath ||
                visiblePlayableFiles.isEmpty()
            ) {
                cachedDirectNavPrev = false
                cachedDirectNavNext = false
            } else {
                val idx = visiblePlayableFiles.indexOfFirst { samePath(it.absolutePath, anchorPath) }
                cachedDirectNavPrev = if (playlistWrapNavigation) idx >= 0 && visiblePlayableFiles.size > 1 else idx > 0
                cachedDirectNavNext = if (playlistWrapNavigation) idx >= 0 && visiblePlayableFiles.size > 1 else idx in 0 until (visiblePlayableFiles.size - 1)
            }
        }
        return if (offset < 0) cachedDirectNavPrev else cachedDirectNavNext
    }

    private fun canNavigatePlaylist(playlist: StoredPlaylist, offset: Int): Boolean {
        val entries = playlist.entries
        val currentIndex = entries.indexOfFirst { it.id == activePlaylistEntryId }
        if (currentIndex < 0) return false
        return if (playlistWrapNavigation) {
            entries.size > 1
        } else {
            if (offset < 0) currentIndex > 0 else currentIndex < entries.size - 1
        }
    }

    private fun currentPlaylistMetadataEntry(): PlaylistTrackEntry? {
        return resolveActivePlaylistMetadataEntry(
            activePlaylist = activePlaylist,
            activePlaylistEntryId = activePlaylistEntryId,
            activeSourceId = activeTrackSourceId ?: activeTrackPath,
            currentSubtuneIndex = activeTrackCurrentSubtuneIndex
        )
    }

    private fun computeTransportState(): SubtuneTransportState {
        val pinnedSubtune = isPlaylistSubtunePinned(currentPlaylistMetadataEntry())
        val transportCount = pinnedTransportSubtuneCount(activeTrackSubtuneCount, pinnedSubtune)
        val transportIndex = pinnedTransportSubtuneIndex(activeTrackCurrentSubtuneIndex, pinnedSubtune)
        return SubtuneTransportState(
            hasTrack = hasTrackLoaded && activeTrackPath != null,
            currentSubtuneIndex = transportIndex,
            subtuneCount = transportCount,
            canPreviousSubtune = transportIndex > 0,
            canNextSubtune = transportIndex < transportCount - 1,
            canPreviousTrack = directNavigationAvailable(-1),
            canNextTrack = directNavigationAvailable(1),
            previousRestartsAfterThreshold = previousRestartsAfterThreshold
        )
    }

    private fun pollNativeTrackSnapshot() {
        val snapshot = runCatching { readNativeTrackSnapshot() }.getOrNull() ?: return
        if (!snapshotAppearsValid(snapshot)) return
        var metadataChanged = false
        if (snapshot.title != activeTrackTitle) {
            activeTrackTitle = snapshot.title
            metadataChanged = true
        }
        if (snapshot.artist != activeTrackArtist) {
            activeTrackArtist = snapshot.artist
            metadataChanged = true
        }
        if (snapshot.album != activeTrackAlbum) {
            activeTrackAlbum = snapshot.album
        }
        val channelCountBefore = activeTrackChannelCount
        activeTrackSampleRateHz = snapshot.sampleRateHz
        activeTrackChannelCount = snapshot.channelCount
        activeTrackBitDepthLabel = snapshot.bitDepthLabel.ifBlank { "Unknown" }
        val previousSubtuneCount = activeTrackSubtuneCount
        val previousSubtuneIndex = activeTrackCurrentSubtuneIndex
        activeTrackSubtuneCount = snapshot.subtuneCount
        activeTrackCurrentSubtuneIndex = snapshot.currentSubtuneIndex
        if (previousSubtuneCount != activeTrackSubtuneCount ||
            previousSubtuneIndex != activeTrackCurrentSubtuneIndex
        ) {
            metadataChanged = true
            refreshFavoriteState()
        }
        val decoderBefore = activeTrackDecoder
        snapshot.decoderName?.trim()?.takeIf { it.isNotEmpty() }?.let { activeTrackDecoder = it }
        if (decoderBefore != activeTrackDecoder || channelCountBefore != activeTrackChannelCount) {
            scheduleTechnicalInfoRefresh()
            applyAudioEffectsForCurrentTrack()
        }
        val repeatCapabilitiesBefore = activeTrackRepeatCapabilities
        activeTrackRepeatCapabilities = snapshot.repeatModeCapabilitiesFlags
        activeTrackPlaybackCapabilities = snapshot.playbackCapabilitiesFlags
        if (repeatCapabilitiesBefore != activeTrackRepeatCapabilities) {
            applyResolvedRepeatModeForCurrentTrack()
        }
        if (snapshot.durationSeconds > 0.0) {
            activeTrackDuration = snapshot.durationSeconds
        }
        if (metadataChanged) {
            schedulePlaybackListRefresh()
        }
    }

    private fun syncLivePlaybackUi(
        playingOverride: Boolean? = null,
        posOverride: Double? = null,
        durOverride: Double? = null
    ) {
        if (!hasTrackLoaded) return
        val main = activity as? MainActivity ?: return
        val playing = playingOverride ?: resolveOptimisticPlaybackState(
            runCatching { main.isEnginePlaying() }.getOrDefault(false),
            SystemClock.uptimeMillis()
        )
        lastKnownPlaying = playing
        if (playing) {
            if (!pendingSeekUi) {
                activeTrackPosition = posOverride
                    ?: runCatching { main.getPosition() }.getOrDefault(activeTrackPosition)
            }
            val dur = durOverride ?: runCatching { main.getDuration() }.getOrDefault(activeTrackDuration)
            if (dur > 0.0) activeTrackDuration = dur
        }
        val now = SystemClock.uptimeMillis()
        if (nativeTrackActive && (
                now - lastSnapshotPollAtMs >= 500L ||
                    activeTrackTitle.isBlank() ||
                    activeTrackArtist.isBlank()
                )
        ) {
            lastSnapshotPollAtMs = now
            pollNativeTrackSnapshot()
        }
        pushPlaybackUiState(isPlaying = playing)
    }

    private fun resolveFavoriteEntry(): PlaylistTrackEntry? {
        val sourceId = activeTrackSourceId ?: activeTrackPath ?: return null
        if (sourceId.isBlank()) return null
        val prefs = activity.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
        val favorites = readPlaylistLibraryState(prefs).favorites
        val index = activeTrackCurrentSubtuneIndex
        return favorites.firstOrNull { favorite ->
            samePath(favorite.source, sourceId) && favorite.subtuneIndex == index
        } ?: favorites.firstOrNull { favorite ->
            samePath(favorite.source, sourceId) && favorite.subtuneIndex == null
        }
    }

    private fun refreshFavoriteState() {
        activeTrackIsFavorited = resolveFavoriteEntry() != null
    }

    private fun toggleCurrentTrackFavorite() {
        val sourceId = activeTrackSourceId ?: activeTrackPath ?: return
        if (sourceId.isBlank()) return
        val prefs = activity.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
        val state = readPlaylistLibraryState(prefs)
        val existing = resolveFavoriteEntry()
        val updatedState = if (existing != null) {
            removeFavoriteTrack(state, existing.id)
        } else {
            val file = activeTrackPath?.let(::File)
            val playlistEntry = currentPlaylistMetadataEntry()
            val sanitized = sanitizeRemoteCachedMetadataTitle(activeTrackTitle, file)
            val effective = effectiveTrackMetadata(playlistEntry, sanitized, activeTrackArtist, activeTrackAlbum)
            val title = effective.title.trim().ifBlank {
                file?.nameWithoutExtension?.takeIf { it.isNotBlank() }
                    ?: sourceId.substringAfterLast('/').ifBlank { "Track" }
            }
            val artworkKey = if (activeTrackArtwork != null && !activeTrackArtwork!!.isRecycled) {
                saveBitmapToRecentArtworkCache(
                    context = activity,
                    sourceId = sourceId,
                    bitmap = activeTrackArtwork!!,
                    recycleSource = false
                )
            } else {
                ensureRecentArtworkThumbnailCached(
                    context = activity,
                    sourceId = sourceId,
                    requestUrlHint = null
                )
            }
            val reliable = hasReliableDuration(activeTrackPlaybackCapabilities)
            val track = PlaylistTrackEntry(
                source = sourceId,
                requestUrlHint = sanitizePlaylistTrackRequestUrlHint(sourceId, null),
                title = title,
                artist = effective.artist.trim().takeIf { it.isNotBlank() },
                album = effective.album.trim().takeIf { it.isNotBlank() },
                artworkThumbnailCacheKey = artworkKey,
                durationSecondsOverride = if (reliable && activeTrackDuration.isFinite() && activeTrackDuration > 0.0) {
                    activeTrackDuration
                } else {
                    null
                },
                subtuneIndex = if (activeTrackSubtuneCount > 1) activeTrackCurrentSubtuneIndex else null
            )
            upsertFavoriteTrack(state, track)
        }
        writePlaylistLibraryState(prefs, updatedState)
        activeTrackIsFavorited = existing == null
        Toast.makeText(
            activity,
            if (existing != null) "Removed from favorites" else "Added to favorites",
            Toast.LENGTH_SHORT
        ).show()
        pushPlaybackUiState(lastKnownPlaying)
        (activity.supportFragmentManager.findFragmentByTag(tagFor(MainView.Playlists)) as? LibraryXmlFragment)?.refreshData()
    }

    private fun scheduleTechnicalInfoRefresh() {
        technicalInfoGeneration += 1
        val generation = technicalInfoGeneration
        val path = activeTrackPath
        val file = path?.let(::File)
        val decoder = activeTrackDecoder
        val extensionLabel = file?.name?.let(::inferredPrimaryExtensionForName)?.uppercase(Locale.ROOT) ?: ""
        val fileSizeBytes = file?.length() ?: 0L
        val decoderName = decoder
        playerIoExecutor.execute {
            val formatLabel = if (file != null && decoderName != null) {
                runCatching { readCurrentFormatLabel(extensionLabel) }.getOrNull()
            } else null
            val bitrateOrSize: String? = when {
                file == null -> null
                decoderName.equals(DecoderNames.FFMPEG, ignoreCase = true) -> {
                    var resolved: String? = null
                    var attempt = 0
                    while (attempt < 8 && resolved == null && technicalInfoGeneration == generation) {
                        val bitrate = runCatching { NativeBridge.getTrackBitrate() }.getOrDefault(0L)
                        val isVbr = runCatching { NativeBridge.isTrackVBR() }.getOrDefault(false)
                        if (bitrate > 0L) {
                            resolved = formatBitrate(bitrate, isVbr)
                        } else if (attempt < 7) {
                            runCatching { Thread.sleep(120L) }
                        }
                        attempt += 1
                    }
                    resolved
                }
                fileSizeBytes > 0L -> formatFileSize(fileSizeBytes)
                else -> null
            }
            mainHandler.post {
                if (technicalInfoGeneration != generation) return@post
                if (activeTrackPath != path) return@post
                activeTrackFormatLabel = formatLabel
                activeTrackBitrateOrSize = bitrateOrSize
                pushPlaybackUiState(lastKnownPlaying)
            }
        }
    }

    private fun refreshArtworkForCurrentTrack() {
        artworkGeneration += 1
        val generation = artworkGeneration
        val key = activeTrackSourceId ?: activeTrackPath
        if (key == null || !hasTrackLoaded) {
            activeTrackArtwork = null
            return
        }
        val displayFile = activeTrackPath?.let(::File)
        val sourceId = activeTrackSourceId ?: activeTrackPath
        val cached = peekCachedArtworkBitmapForSource(
            displayFile = displayFile,
            sourceId = sourceId,
            requestUrl = null
        )
        if (cached != null) {
            activeTrackArtwork = cached
            return
        }
        activeTrackArtwork = null
        pushPlaybackUiState(lastKnownPlaying)
        playerIoExecutor.execute {
            val artName = sourceId?.substringAfterLast('/')
            val artUnlikely = artName != null &&
                resolveDecoderArtworkHintForFileName(artName, decoderExtensionHints) != null
            val maxAttempts = if (artUnlikely) 1 else 12
            var result: Bitmap? = null
            var attempt = 0
            while (attempt < maxAttempts && result == null && artworkGeneration == generation) {
                result = runCatching {
                    peekCachedArtworkBitmapForSource(displayFile, sourceId, null)
                        ?: loadArtworkBitmapForSource(
                            context = activity,
                            displayFile = displayFile,
                            sourceId = sourceId,
                            requestUrl = null
                        )
                }.getOrNull()
                if (result == null && attempt < maxAttempts - 1) {
                    val delayMs = (130L + attempt * 60L).coerceAtMost(500L)
                    runCatching { Thread.sleep(delayMs) }
                }
                attempt += 1
            }
            if (result == null && !artUnlikely) {
                var waited = 0L
                while (result == null && waited < 4000L && artworkGeneration == generation) {
                    runCatching { Thread.sleep(400L) }
                    waited += 400L
                    result = runCatching {
                        peekCachedArtworkBitmapForSource(displayFile, sourceId, null)
                    }.getOrNull()
                }
            }
            val resolved = result
            mainHandler.post {
                if (artworkGeneration != generation) return@post
                if ((activeTrackSourceId ?: activeTrackPath) != key) return@post
                activeTrackArtwork = resolved
                pushPlaybackUiState(lastKnownPlaying)
            }
        }
    }

    private fun pushPlaybackUiState(isPlaying: Boolean) {
        lastKnownPlaying = isPlaying
        val file = activeTrackPath?.let(::File)
        val playlistEntry = currentPlaylistMetadataEntry()
        val sanitizedTitle = sanitizeRemoteCachedMetadataTitle(activeTrackTitle, file)
        val effective = effectiveTrackMetadata(
            entry = playlistEntry,
            fallbackTitle = sanitizedTitle,
            fallbackArtist = activeTrackArtist,
            fallbackAlbum = activeTrackAlbum
        )
        val rawTitle = effective.title.trim()
        val rawAlbum = effective.album.trim()
        val displayTitle = rawTitle.ifBlank {
            when {
                file == null -> "No track loaded"
                activeTrackLoading -> ""
                else -> inferredDisplayTitleForName(file.name)
            }
        }
        val formattedArtist = formatDisplayArtist(effective.artist)
        val displayArtist = formattedArtist.ifBlank {
            if (file != null) "Unknown Artist" else "Unknown"
        }
        val artistAlbum = if (rawAlbum.isNotBlank()) "$displayArtist • $rawAlbum" else displayArtist
        val displayFilename = file?.let { f ->
            val stripped = stripRemoteCacheHashPrefix(f.name)
            decodePercentEncodedForDisplay(stripped) ?: stripped
        }.orEmpty()
        val showFilename = if (displayFilename.isBlank()) {
            false
        } else {
            when (filenameDisplayMode) {
                FilenameDisplayMode.Always -> {
                    if (filenameOnlyWhenTitleMissing) displayTitle.isBlank() else true
                }
                FilenameDisplayMode.Never -> false
                FilenameDisplayMode.TrackerOnly -> {
                    val decoder = activeTrackDecoder?.lowercase().orEmpty()
                    val isTracker = decoder.contains("openmpt") || decoder.contains("libopenmpt")
                    if (isTracker && filenameOnlyWhenTitleMissing) displayTitle.isBlank() else isTracker
                }
            }
        }
        val extensionLabel = file?.name?.let(::inferredPrimaryExtensionForName)?.uppercase(Locale.ROOT) ?: ""
        val techInfo = buildTrackTechnicalInfo(
            formatLabel = activeTrackFormatLabel,
            extensionLabel = extensionLabel,
            bitrateOrSize = activeTrackBitrateOrSize,
            sampleRateHz = activeTrackSampleRateHz,
            channelCount = activeTrackChannelCount,
            bitDepthLabel = activeTrackBitDepthLabel,
            decoderName = activeTrackDecoder,
            hasTrack = file != null
        )

        val pinnedSubtune = isPlaylistSubtunePinned(playlistEntry)
        val titleSubtuneCount = activeTrackSubtuneCount
        val subtuneBadge = subtuneBadgeText(activeTrackCurrentSubtuneIndex, titleSubtuneCount)
        val subtuneTitleClickable = !pinnedSubtune && titleSubtuneCount > 1
        val transport = computeTransportState()
        val queueNavigation = activePlaylist?.entries?.size?.let { it > 1 } == true

        val placeholderIcon = placeholderArtworkDrawableResIdForFile(
            file = file,
            decoderName = activeTrackDecoder
        )
        val canSeek = canSeekPlayback(activeTrackPlaybackCapabilities)
        val reliableDuration = hasReliableDuration(activeTrackPlaybackCapabilities)
        val progress = if (activeTrackDuration > 0.0) {
            (activeTrackPosition / activeTrackDuration).toFloat().coerceIn(0f, 1f)
        } else 0f
        val posText = formatTimeForMini(activeTrackPosition)
        val durText = if (activeTrackDuration > 0.0) {
            if (reliableDuration) formatTimeForMini(activeTrackDuration) else "${formatTimeForMini(activeTrackDuration)}?"
        } else {
            "-:--"
        }
        val formatLabel = extensionLabel.ifBlank { "EMPTY" }
        val routeLabel = if (showAudioOutputRouteChip) {
            val rawName = currentAudioRoute.name
            if (currentAudioRoute.type == AudioOutputRouteType.Usb) {
                runCatching {
                    audioRouteManager.formatUsbAudioName(rawName)
                }.getOrDefault(rawName)
            } else rawName
        } else null
        val routeIcon = when (currentAudioRoute.type) {
            AudioOutputRouteType.Bluetooth -> R.drawable.ic_bluetooth
            AudioOutputRouteType.Headphones -> R.drawable.ic_headphones
            AudioOutputRouteType.Usb -> R.drawable.ic_usb
            else -> R.drawable.ic_volume_up
        }
        val seekBusy = pendingSeekUi ||
            (runCatching { (activity as? MainActivity)?.isSeekInProgress() }.getOrNull() == true)

        val canResume = canResumeStoppedTrack()
        val loading = activeTrackLoading || remoteLoadUiState != null
        val showMetadataLoading = file != null && loading && rawTitle.isBlank()
        val miniState = MiniPlayerViewController.UiState(
            visible = isPlayerSurfaceVisible,
            title = resolveMiniPlayerTitle(rawTitle, file),
            artist = resolveMiniPlayerArtist(formattedArtist, file),
            metaLine = if (remoteLoadUiState != null) {
                remoteLoadProgressLabel(remoteLoadUiState)
            } else {
                "$formatLabel • $posText / $durText"
            },
            isPlaying = isPlaying,
            isLoading = loading,
            showMetadataLoading = showMetadataLoading,
            canPlayPause = hasTrackLoaded || canResume,
            canPrevious = transport.previousEnabled,
            canNext = transport.nextEnabled,
            progressFraction = progress,
            artwork = activeTrackArtwork,
            placeholderIconRes = placeholderIcon,
            artworkCornerRadiusDp = artworkCornerRadiusDp
        )
        if (miniState != lastPublishedMiniState) {
            lastPublishedMiniState = miniState
            renderMiniPlayer(miniState)
        } else if (isPlayerSurfaceVisible) {
            syncMiniOverlayVisibility(animated = !isPlayerExpanded)
        }
        updateKeepScreenOnFlag()
        val swipePrevKey = swipeAdjacentFileKey(-1)
        val swipeNextKey = swipeAdjacentFileKey(1)
        scheduleSwipeArtworkLoads(swipePrevKey, swipeNextKey)
        if (isPlayerExpanded || isVisualizationFullscreen || visualizerActiveFlag) {
            updateVisualizer(isPlaying, placeholderIcon, file)
        } else {
            syncChannelScopeCapture()
        }
        if (isVisualizationFullscreen || fullscreenVizWasVisible) {
            fullscreenVizWasVisible = isVisualizationFullscreen
            renderFullscreenVisualization(
                isPlaying = isPlaying,
                displayTitle = displayTitle,
                artistAlbum = artistAlbum,
                subtuneBadge = subtuneBadge,
                placeholderIconRes = placeholderIcon,
                transport = transport,
                reliableDuration = reliableDuration,
                canSeek = canSeek,
                formatLabel = extensionLabel
            )
        }
        val playerState = PlayerViewController.UiState(
            title = displayTitle,
            artistAlbum = artistAlbum,
            filenameLine = if (showFilename) displayFilename else null,
            techLines = techInfo.lines,
            subtuneBadge = subtuneBadge,
            subtuneTitleClickable = subtuneTitleClickable,
            showFavorite = !activeTrackSourceId.isNullOrBlank() || !activeTrackPath.isNullOrBlank(),
            isFavorited = activeTrackIsFavorited,
            outputRouteLabel = routeLabel,
            outputRouteIconRes = routeIcon,
            showOutputRoutePill = showAudioOutputRouteChip,
            positionSeconds = activeTrackPosition,
            durationSeconds = activeTrackDuration,
            hasReliableDuration = reliableDuration,
            canSeek = canSeek,
            isLoopPointRepeat = activeRepeatMode == RepeatMode.LoopPoint,
            isPlaying = isPlaying,
            isLoading = loading,
            loadingStatusText = remoteLoadProgressLabel(remoteLoadUiState),
            showMetadataLoading = showMetadataLoading,
            seekInProgress = seekBusy,
            hasTrack = hasTrackLoaded && file != null,
            canPlayPause = hasTrackLoaded || canResume,
            canPrevious = transport.previousEnabled,
            canNext = transport.nextEnabled,
            useSubtuneTransport = transport.useSubtuneTransport,
            canCycleRepeatMode = supportsLiveRepeatMode(activeTrackPlaybackCapabilities),
            repeatMode = activeRepeatMode,
            canOpenPlaylistSelector = activePlaylist?.entries?.isNotEmpty() == true,
            canOpenSubtunes = subtuneTitleClickable,
            canOpenDecoderSettings = canOpenCoreSettingsForDecoder(activeTrackDecoder),
            canOpenAudioExport = !(activeTrackSourceId ?: activeTrackPath).isNullOrBlank(),
            artwork = activeTrackArtwork,
            placeholderIconRes = placeholderIcon,
            visualizerActive = visualizerActiveFlag,
            visualizationMode = currentVisualizationMode(),
            availableVisualizationModes = availableVisualizationModesForCurrentTrack(),
            visualizationWorkingModes = visualizationWorkingModesForCurrentTrack(),
            canOpenVisualizationPicker = true,
            artworkCornerRadiusDp = artworkCornerRadiusDp,
            swipePrevArtwork = swipePrevArtwork,
            swipeNextArtwork = swipeNextArtwork,
            canSwipePrevious = swipePrevKey != null,
            canSwipeNext = swipeNextKey != null,
            swipeTrackKey = activeTrackSourceId ?: activeTrackPath,
            seekStepSeconds = canvasTapToSeekSeconds
        )
        if (playerState != lastPublishedPlayerState) {
            lastPublishedPlayerState = playerState
            renderExpandedPlayer(playerState)
        }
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
        val miniHeight = if (isPlayerSurfaceVisible || binding.miniPlayerOverlayContainer.isVisible) {
            (84 * activity.resources.displayMetrics.density).toInt()
        } else {
            0
        }
        val extraBottom = lastBottomInsetPx + miniHeight
        if (extraBottom == lastAppliedExtraBottomPx) return
        lastAppliedExtraBottomPx = extraBottom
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

    private fun setOptimisticPlaybackState(playing: Boolean, holdMs: Long = 1000L) {
        optimisticPlaybackState = playing
        optimisticPlaybackUntilMs = SystemClock.uptimeMillis() + holdMs
    }

    private fun clearOptimisticPlaybackState() {
        optimisticPlaybackState = null
        optimisticPlaybackUntilMs = 0L
    }

    private fun resolveOptimisticPlaybackState(nativePlaying: Boolean, nowMs: Long): Boolean {
        val target = optimisticPlaybackState ?: return nativePlaying
        if (nativePlaying == target) {
            clearOptimisticPlaybackState()
            return nativePlaying
        }
        if (nowMs < optimisticPlaybackUntilMs) return target
        clearOptimisticPlaybackState()
        return nativePlaying
    }

    private fun togglePlayPause() {
        val main = activity as? MainActivity ?: return
        val playing = optimisticPlaybackState
            ?: (lastKnownPlaying || runCatching { main.isEnginePlaying() }.getOrDefault(false))
        if (playing) {
            val shouldFade = fadePauseResume && activeTrackPosition > 0.05
            lastKnownPlaying = false
            setOptimisticPlaybackState(false)
            pushPlaybackUiState(false)
            syncPlaybackService(isPlayingOverride = false)
            persistResumeCheckpoint(force = true)
            togglePlayPauseJob?.cancel()
            togglePlayPauseJob = activity.lifecycleScope.launch(Dispatchers.IO) {
                runCatching {
                    if (shouldFade) NativeBridge.stopEngineWithPauseResumeFade()
                    else NativeBridge.stopEngine()
                }
            }
            return
        }
        if (!hasTrackLoaded) {
            resumeLastStoppedPlayback(autoStart = true)
            return
        }
        val path = activeTrackPath ?: return
        val prefs = shellPrefs
        val resumePosition = if (!nativeTrackActive) activeTrackPosition else 0.0
        val shouldFade = fadePauseResume && activeTrackPosition > 0.05 && nativeTrackActive
        lastKnownPlaying = true
        setOptimisticPlaybackState(true)
        pushPlaybackUiState(true)
        togglePlayPauseJob?.cancel()
        togglePlayPauseJob = activity.lifecycleScope.launch {
            val ok = runCatching {
                val needsLoad = !nativeTrackActive ||
                    withContext(Dispatchers.IO) { main.getDuration() <= 0.0 }
                if (needsLoad) {
                    withContext(Dispatchers.IO) {
                        NativeBridge.replaceCurrentAudio(path)
                        val sub = activeTrackSubtuneIndex
                        if (sub != null && sub > 0) {
                            runCatching { NativeBridge.selectSubtune(sub) }
                        }
                        if (resumePosition > 0.0) {
                            runCatching { main.seekTo(resumePosition) }
                        }
                        applyAudioEffectsForCurrentTrack()
                    }
                    nativeTrackActive = true
                    if (resumePosition > 0.0) {
                        activeTrackPosition = resumePosition
                    }
                    lastSnapshotPollAtMs = 0L
                    scheduleTechnicalInfoRefresh()
                    refreshArtworkForCurrentTrack()
                }
                withContext(Dispatchers.IO) {
                    val rate = activeTrackSampleRateHz.takeIf { it > 0 }
                        ?: runCatching { NativeBridge.getDecoderRenderSampleRateHz() }.getOrDefault(48000)
                    val canStart = prepareBitPerfectForPlayback(activity, prefs, rate)
                    if (!canStart) return@withContext false
                    applyResolvedRepeatModeForCurrentTrack()
                    if (shouldFade) NativeBridge.startEngineWithPauseResumeFade()
                    else NativeBridge.startEngine()
                    true
                }
            }.getOrDefault(false)
            if (ok) {
                recordRecentPlayedFile(
                    activeTrackSourceId ?: path,
                    activeTrackTitle,
                    activeTrackArtist,
                    activeTrackDecoder
                )
                pushPlaybackUiState(isPlaying = true)
            } else {
                clearOptimisticPlaybackState()
                lastKnownPlaying = false
                pushPlaybackUiState(isPlaying = false)
            }
            syncPlaybackService(isPlayingOverride = ok)
            persistResumeCheckpoint(force = true)
        }
    }

    private fun seekToSeconds(seconds: Double) {
        val main = activity as? MainActivity ?: return
        val target = seconds.coerceAtLeast(0.0)
        suppressTrackEndEventsUntilMs = SystemClock.elapsedRealtime() + 1500L
        runCatching { main.seekTo(target) }
        activeTrackPosition = target
        pendingSeekUi = true
        syncLivePlaybackUi()
        syncPlaybackService(isPlayingOverride = lastKnownPlaying)
        persistResumeCheckpoint(force = true)
    }

    private fun restartCurrentTrack() {
        val main = activity as? MainActivity ?: return
        suppressTrackEndEventsUntilMs = SystemClock.elapsedRealtime() + 1500L
        runCatching { main.seekTo(0.0) }
        activeTrackPosition = 0.0
        if (!lastKnownPlaying) {
            activity.lifecycleScope.launch(Dispatchers.IO) {
                runCatching { NativeBridge.startEngine() }
            }
        }
        syncLivePlaybackUi()
        syncPlaybackService(isPlayingOverride = true)
    }

    private fun handlePreviousTrack(forceTrack: Boolean) {
        if (!hasTrackLoaded) return
        val transport = computeTransportState()
        val hasPreviousTrack = directNavigationAvailable(-1)
        if (transport.useSubtuneTransport) {
            if (forceTrack) {
                playAdjacentQueueEntry(-1)
                return
            }
            when {
                transport.previousWantsRestart(activeTrackPosition) -> restartCurrentTrack()
                transport.hasSubtuneBefore -> selectSubtune(activeTrackCurrentSubtuneIndex - 1)
                else -> {
                    if (!playAdjacentQueueEntry(-1)) restartCurrentTrack()
                }
            }
        } else {
            val action = resolvePreviousTrackAction(
                previousRestartsAfterThreshold = previousRestartsAfterThreshold,
                hasTrackLoaded = true,
                positionSeconds = activeTrackPosition,
                hasPreviousTrack = hasPreviousTrack
            )
            when (action) {
                PreviousTrackAction.RestartCurrent -> restartCurrentTrack()
                PreviousTrackAction.PlayPreviousTrack -> {
                    if (!playAdjacentQueueEntry(-1)) restartCurrentTrack()
                }
                PreviousTrackAction.NoAction -> {
                    if (!playAdjacentQueueEntry(-1)) restartCurrentTrack()
                }
            }
        }
    }

    private fun handleNextTrack(forceTrack: Boolean) {
        if (!hasTrackLoaded) return
        val transport = computeTransportState()
        if (transport.useSubtuneTransport) {
            if (forceTrack) {
                playAdjacentQueueEntry(1)
                return
            }
            if (transport.hasSubtuneAfter) {
                selectSubtune(activeTrackCurrentSubtuneIndex + 1)
                return
            }
        }
        if (!playAdjacentQueueEntry(1)) {
            syncLivePlaybackUi()
        }
    }

    private fun selectSubtune(index: Int) {
        if (activeTrackSubtuneCount <= 1) return
        val target = index.coerceIn(0, activeTrackSubtuneCount - 1)
        val path = activeTrackPath
        val sourceId = activeTrackSourceId ?: path
        activity.lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) {
                val switched = runCatching { NativeBridge.selectSubtune(target) }.getOrDefault(false)
                if (switched) {
                    runCatching { NativeBridge.startEngine() }
                }
                switched
            }
            if (!ok) return@launch
            activeTrackCurrentSubtuneIndex = target
            activeTrackSubtuneIndex = target
            activeTrackPosition = 0.0
            pendingSeekUi = false
            lastSnapshotPollAtMs = 0L
            refreshFavoriteState()
            if (path != null && sourceId != null) {
                recordRecentPlayedFile(sourceId, activeTrackTitle, activeTrackArtist, activeTrackDecoder)
            }
            syncLivePlaybackUi()
            syncPlaybackService(isPlayingOverride = true)
            persistResumeCheckpoint(force = true)
            schedulePlaybackListRefresh()
        }
    }

    private fun handleCycleRepeat() {
        if (!supportsLiveRepeatMode(activeTrackPlaybackCapabilities) || pendingSeekUi) return
        val next = resolveNextRepeatMode(
            playbackCapabilitiesFlags = activeTrackPlaybackCapabilities,
            seekInProgress = pendingSeekUi,
            selectedFile = activeTrackPath?.let(::File),
            durationSeconds = activeTrackDuration,
            subtuneCount = activeTrackSubtuneCount,
            activeRepeatMode = activeRepeatMode,
            repeatModeCapabilitiesFlags = activeTrackRepeatCapabilities
        ) ?: return
        activeRepeatMode = next
        preferredRepeatMode = next
        if (persistRepeatMode) {
            activity.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(AppPreferenceKeys.PREFERRED_REPEAT_MODE, next.storageValue)
                .apply()
        }
        runCatching { NativeBridge.setRepeatMode(next.nativeValue) }
        showRepeatModeToast(activity, next)
        pushPlaybackUiState(lastKnownPlaying)
    }

    private fun stopPlaybackPreservingTarget(sendServiceStop: Boolean = true) {
        remoteOpenJob?.cancel()
        remoteOpenJob = null
        remoteLoadUiState = null
        trackLoadJob?.cancel()
        togglePlayPauseJob?.cancel()
        if (hasTrackLoaded && !activeTrackPath.isNullOrBlank()) {
            lastStoppedFile = activeTrackPath?.let(::File)
            lastStoppedSourceId = activeTrackSourceId ?: activeTrackPath
            lastStoppedPlaylistResume = currentPlaylistMetadataEntry()?.let { entry ->
                activePlaylist?.let { playlist -> playlist to entry.id }
            }
            runCatching { playbackSession?.retainStoppedSelection(true) }
        }
        runCatching { NativeBridge.cancelActiveSmbAvioHandles() }
        activity.lifecycleScope.launch(Dispatchers.IO) {
            runCatching { NativeBridge.releaseCurrentDecoder() }
        }
        clearTrackState()
        pushPlaybackUiState(false)
        syncMiniOverlayVisibility(animated = true)
        clearResumeCheckpoint()
        clearManualSmbSessionCredentialCache()
        lastServiceSyncSignature = null
        persistActivePlaylistSession()
        if (sendServiceStop) {
            runCatching {
                activity.startService(
                    Intent(activity, PlaybackService::class.java).setAction(PlaybackService.ACTION_STOP_CLEAR)
                )
            }
        }
        schedulePlaybackListRefresh()
    }

    private fun dismissMiniPlayerWhenPaused() {
        isPlayerSurfaceVisible = false
        setMiniOverlayVisible(false, animated = true)
        syncChannelScopeCapture()
    }

    private var playlistMetadataRefreshJob: Job? = null

    private fun refreshAllPlaylistMetadata(localOnly: Boolean) {
        if (playlistMetadataRefreshJob?.isActive == true) return
        playlistMetadataRefreshJob = activity.lifecycleScope.launch {
            stopPlaybackPreservingTarget()
            val prefs = activity.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
            val notifier = AndroidPlaylistRefreshNotifier(activity.applicationContext)
            try {
                PlaylistMetadataRefresher.refreshAllPlaylists(
                    cacheDir = activity.cacheDir,
                    artworkCache = androidArtworkCacheSupport(activity),
                    trackProbe = DefaultTrackProbeSupport,
                    notifier = notifier,
                    localOnly = localOnly,
                    onStopPlayback = {},
                    playlistLibraryStateProvider = { readPlaylistLibraryState(prefs) },
                    onPlaylistLibraryStateChanged = { writePlaylistLibraryState(prefs, it) }
                )
            } catch (error: Exception) {
                val progress = PlaylistMetadataRefresher.state.value
                notifier.update(progress.total, progress.total, null)
                PlaylistMetadataRefresher.resetState()
                if (error is CancellationException) throw error
                Toast.makeText(activity, "Metadata refresh failed", Toast.LENGTH_SHORT).show()
            } finally {
                refreshLibraryFragment()
                refreshHomeFragment()
            }
        }
    }

    private fun showSubtuneSelectorDialog() {
        if (activeTrackSubtuneCount <= 1) return
        val entries = runCatching { readSubtuneEntries(activeTrackSubtuneCount) }.getOrDefault(emptyList())
        PlayerSelectorsXmlDialogs.showSubtunes(
            context = activity,
            entries = entries,
            currentSubtuneIndex = activeTrackCurrentSubtuneIndex
        ) { index ->
            selectSubtune(index)
        }
    }

    private fun showActivePlaylistSelector() {
        val playlist = activePlaylist ?: return
        if (playlist.entries.isEmpty()) return
        val prefs = activity.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
        PlayerSelectorsXmlDialogs.showActivePlaylist(
            context = activity,
            title = "Playlist",
            subtitle = playlist.title,
            shuffleActive = activePlaylistShuffleActive,
            entries = playlist.entries,
            currentEntryId = activePlaylistEntryId,
            onSelectEntry = { entry ->
                activePlaylistEntryId = entry.id
                runCatching {
                    playbackSession?.activate(
                        playlist,
                        shuffle = activePlaylistShuffleActive,
                        entryId = entry.id,
                        reorder = false
                    )
                }
                playQueueEntry(entry)
            },
            onSaveAsPlaylist = {
                showPlaylistEntriesDialog(
                    entries = playlist.entries,
                    dialogTitle = "Save playlist",
                    initialNewPlaylistTitle = playlist.title
                )
            },
            onEntryAddTrackToPlaylist = { entry -> showAddToPlaylistDialog(entry) },
            onEntryToggleFavorite = { entry ->
                toggleFavoriteSource(entry.source, entry.title, entry.artist)
            },
            isEntryFavorite = { entry ->
                playlistContainsTrack(readPlaylistLibraryState(prefs).favorites, entry.source, entry.subtuneIndex)
            }
        )
    }

    private fun audioPrefs(): AndroidAppPreferences = shellAppPrefs

    private fun applyStartupAudioEffects() {
        runCatching {
            val appPrefs = audioPrefs()
            val prefs = activity.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
            masterVolumeDb = prefs.getFloat(AppPreferenceKeys.AUDIO_MASTER_VOLUME_DB, 0f)
            pluginVolumeDb = 0f
            songVolumeDb = 0f
            ignoreCoreVolumeForSong = false
            NativeBridge.setMasterGain(masterVolumeDb)
            NativeBridge.setPluginGain(0f)
            applyAudioPipelineSettingsToNative(prefs)
            applyEffectChainToNative(resolveEffectiveEffectChainForPrefs(appPrefs))
            applySpatializerConfigToNative(readSpatializerConfig(appPrefs))
            pushStoredCorePreferencesToNative(appPrefs)
            activity.lifecycleScope.launch(Dispatchers.IO) {
                runCatching { loadPluginConfigurations(prefs) }
            }
        }
    }

    private fun loadAudioEffectsFields() {
        runCatching {
            val appPrefs = audioPrefs()
            val prefs = activity.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
            masterVolumeDb = prefs.getFloat(AppPreferenceKeys.AUDIO_MASTER_VOLUME_DB, 0f)
            val coreName = activeTrackDecoder?.takeIf { it.isNotBlank() }
            pluginVolumeDb = readPluginVolumeForDecoder(appPrefs, coreName)
            val songPath = activeTrackPath
            if (songPath != null) {
                songVolumeDb = volumeDatabase.getSongVolume(songPath) ?: 0f
                ignoreCoreVolumeForSong = volumeDatabase.getSongIgnoreCoreVolume(songPath)
            } else {
                songVolumeDb = 0f
                ignoreCoreVolumeForSong = false
            }
        }
    }

    private fun applyAudioEffectsForCurrentTrack() {
        if (applyAudioEffectsPreview()) return
        runCatching {
            loadAudioEffectsFields()
            val appPrefs = audioPrefs()
            val playlistState = readPlaylistLibraryState(appPrefs)
            NativeBridge.setMasterGain(masterVolumeDb)
            NativeBridge.setPluginGain(if (ignoreCoreVolumeForSong) 0f else pluginVolumeDb)
            NativeBridge.setSongGain(songVolumeDb)
            applyEffectChainToNative(
                resolveEffectiveEffectChainForPrefs(
                    prefs = appPrefs,
                    coreName = activeTrackDecoder?.takeIf { it.isNotBlank() },
                    playlist = activePlaylist,
                    playlistState = playlistState,
                    songVolumeStore = volumeDatabase,
                    songPath = activeTrackPath
                )
            )
        }
    }

    private fun applyAudioEffectsPreview(): Boolean {
        val preview = audioEffectsPreview ?: return false
        if (preview.session.currentCoreName != activeTrackDecoder?.takeIf { it.isNotBlank() } ||
            preview.songPath != activeTrackPath || preview.playlistId != activePlaylist?.id
        ) return false
        applyAudioEffectsSessionToNative(preview.session)
        return true
    }

    private fun applyAudioEffectsSessionToNative(session: AudioEffectsXmlSession) {
        runCatching {
            NativeBridge.setMasterGain(session.masterVolumeDb)
            NativeBridge.setPluginGain(
                if (session.ignoreCoreVolumeForSong) 0f else session.pluginVolumeDb
            )
            NativeBridge.setSongGain(session.songVolumeDb)
            applyEffectChainToNative(
                resolveEffectiveEffectChain(
                    sections = session.sections,
                    bypassAll = session.bypassAllEffects
                )
            )
        }
    }

    private fun persistAudioEffectsSession(
        session: AudioEffectsXmlSession,
        initial: AudioEffectsXmlSession,
        playlistId: String?,
        songPath: String?
    ) {
        runCatching {
            val appPrefs = audioPrefs()
            val prefs = activity.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
            val coreName = session.currentCoreName
            appPrefs.edit().apply {
                putFloat(AppPreferenceKeys.AUDIO_MASTER_VOLUME_DB, session.masterVolumeDb)
                putString(AppPreferenceKeys.AUDIO_DSP_EDITOR_NAMESPACE, session.selectedScope.storageKey)
                writeBypassAllEffects(this, session.bypassAllEffects)
                writeEffectPresets(this, session.presets)
                session.sections[EffectChainScopeTarget.Global]?.let { writeGlobalEffectChain(this, it) }
                val core = session.sections[EffectChainScopeTarget.Core]
                if (coreName != null && core != null && core != initial.sections[EffectChainScopeTarget.Core]) {
                    writeCoreEffectChain(this, coreName, core)
                }
            }.apply()
            if (session.pluginVolumeDb != initial.pluginVolumeDb) {
                writePluginVolumeForDecoder(appPrefs, coreName, session.pluginVolumeDb)
            }
            val playlistSection = session.sections[EffectChainScopeTarget.Playlist]
            if (playlistId != null && playlistSection != null &&
                playlistSection != initial.sections[EffectChainScopeTarget.Playlist]
            ) {
                val state = readPlaylistLibraryState(appPrefs)
                val updated = writePlaylistEffectChain(state, playlistId, playlistSection)
                if (updated != state) writePlaylistLibraryState(prefs, updated)
                activePlaylist?.takeIf { it.id == playlistId }?.let { playlist ->
                    activePlaylist = playlist.copy(effectChain = playlistSection.toJson())
                }
            }
            if (songPath != null) {
                if (session.songVolumeDb != initial.songVolumeDb) {
                    volumeDatabase.setSongVolume(songPath, session.songVolumeDb)
                }
                if (session.ignoreCoreVolumeForSong != initial.ignoreCoreVolumeForSong) {
                    volumeDatabase.setSongIgnoreCoreVolume(songPath, session.ignoreCoreVolumeForSong)
                }
                val song = session.sections[EffectChainScopeTarget.Song]
                if (song != null && song != initial.sections[EffectChainScopeTarget.Song]) {
                    writeSongEffectChain(volumeDatabase, songPath, song)
                }
            }
        }
        applyAudioEffectsForCurrentTrack()
    }

    private fun showAudioEffectsDialog() {
        if (audioEffectsDialog?.isShowing == true) return
        val appPrefs = audioPrefs()
        val coreName = activeTrackDecoder?.takeIf { it.isNotBlank() }
        val songPath = activeTrackPath
        val playlist = activePlaylist
        val spatializerConfig = runCatching { readSpatializerConfig(appPrefs) }
            .getOrDefault(com.flopster101.siliconplayer.audio.SpatializerConfig())
        val playlistState = runCatching { readPlaylistLibraryState(appPrefs) }
            .getOrDefault(PlaylistLibraryState())
        val session = AudioEffectsXmlSession(
            hasActiveCore = coreName != null,
            hasActiveSong = songPath != null,
            currentCoreName = coreName,
            currentPlaylistName = playlist?.title,
            currentSongName = songPath?.let { File(it).name },
            selectedScope = EffectChainScopeTarget.fromStorageKey(
                appPrefs.getString(AppPreferenceKeys.AUDIO_DSP_EDITOR_NAMESPACE, null)
            ),
            masterVolumeDb = masterVolumeDb,
            pluginVolumeDb = pluginVolumeDb,
            songVolumeDb = songVolumeDb,
            ignoreCoreVolumeForSong = ignoreCoreVolumeForSong,
            sections = readEffectChainSections(
                prefs = appPrefs,
                coreName = coreName,
                playlist = playlist,
                playlistState = playlistState,
                songVolumeStore = volumeDatabase,
                songPath = songPath
            ),
            availableEffects = runCatching { queryEffectDescriptors() }.getOrDefault(emptyList()),
            bypassAllEffects = runCatching { readBypassAllEffects(appPrefs) }.getOrDefault(false),
            presets = runCatching { readEffectPresets(appPrefs) }.getOrDefault(emptyList()),
            showSpatializer = coreName != null && runCatching {
                shouldShowSpatializerNode(coreName, activeTrackChannelCount, spatializerConfig)
            }.getOrDefault(false),
            spatializerConfig = spatializerConfig
        )
        audioEffectsDialog = AudioEffectsXmlDialog.show(
            context = activity,
            initial = session,
            onPreviewChanged = { temp ->
                audioEffectsPreview = AudioEffectsPreview(temp, songPath, playlist?.id)
                applyAudioEffectsPreview()
            },
            onConfirm = { temp ->
                audioEffectsDialog = null
                audioEffectsPreview = null
                persistAudioEffectsSession(temp, session, playlist?.id, songPath)
            },
            onCancel = {
                audioEffectsDialog = null
                audioEffectsPreview = null
                applyAudioEffectsForCurrentTrack()
            }
        )
    }

    private fun showChannelControlsDialog() {
        ChannelControlsXmlDialog.show(context = activity)
    }

    private fun showAudioOutputDetailsDialog() {
        val routeName = if (currentAudioRoute.type == AudioOutputRouteType.Usb) {
            runCatching { AndroidAudioRouteManager(activity).formatUsbAudioName(currentAudioRoute.name) }
                .getOrDefault(currentAudioRoute.name)
        } else currentAudioRoute.name
        val routeInfo = currentAudioRoute.copy(name = routeName)
        val prefs = audioPrefs()
        AudioOutputDetailsXmlDialog.show(
            context = activity,
            params = AudioOutputDetailsXmlDialog.Params(
                routeInfo = routeInfo,
                displayFile = activeTrackPath?.let(::File),
                sourceId = activeTrackSourceId,
                requestUrl = activeTrackSourceId,
                decoderName = activeTrackDecoder,
                trackSampleRateHz = activeTrackSampleRateHz,
                channelCount = activeTrackChannelCount,
                bitDepthLabel = activeTrackBitDepthLabel,
                isPlaying = lastKnownPlaying,
                playbackCapabilitiesFlags = activeTrackPlaybackCapabilities,
                bitPerfectEnabled = prefs.getBoolean(AppPreferenceKeys.BIT_PERFECT_USB_AUDIO, false),
                onBitPerfectToggled = { enabled ->
                    prefs.edit().putBoolean(AppPreferenceKeys.BIT_PERFECT_USB_AUDIO, enabled).apply()
                    PlaybackService.refreshSettings(activity)
                },
                onRestartTrack = { restartCurrentTrack() }
            )
        )
    }

    private fun enabledVisualizationModesFromPrefs(): Set<VisualizationMode> =
        parseEnabledVisualizationModes(
            audioPrefs().getString(AppPreferenceKeys.VISUALIZATION_ENABLED_MODES, null)
        )

    private fun availableVisualizationModesForCurrentTrack(): List<VisualizationMode> {
        val rawEnabled = audioPrefs().getString(AppPreferenceKeys.VISUALIZATION_ENABLED_MODES, null)
        val key = rawEnabled to activeTrackDecoder
        if (key == cachedVisModesKey) return cachedVisModes
        val enabled = parseEnabledVisualizationModes(rawEnabled)
        val resolved = listOf(VisualizationMode.Off) + selectableVisualizationModes.filter { mode ->
            isVisualizationModeSelectable(mode, enabled, activeTrackDecoder)
        }
        cachedVisModesKey = key
        cachedVisModes = resolved
        return resolved
    }

    private fun visualizationWorkingModesForCurrentTrack(): List<VisualizationMode> =
        listOf(VisualizationMode.ChannelScope, VisualizationMode.ProjectM)

    private fun setVisualizationModeFromUi(mode: VisualizationMode) {
        val prefs = audioPrefs()
        if (!availableVisualizationModesForCurrentTrack().contains(mode)) return
        prefs.edit()
            .putString(AppPreferenceKeys.VISUALIZATION_MODE, mode.storageValue)
            .putString(AppPreferenceKeys.VISUALIZATION_REQUESTED_MODE, mode.storageValue)
            .apply()
        syncLivePlaybackUi()
    }

    private fun runVisualizerAction() {
        when (currentVisualizationMode()) {
            VisualizationMode.ProjectM -> runCatching {
                SiliconVisNativeBridge.nativeProjectMNextPreset(true)
            }
            VisualizationMode.ChannelScope -> {
                val prefs = audioPrefs()
                val key = AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TEXT_ENABLED
                prefs.edit()
                    .putBoolean(
                        key,
                        !prefs.getBoolean(key, AppDefaults.Visualization.ChannelScope.textEnabled)
                    )
                    .apply()
                syncLivePlaybackUi()
            }
            else -> Unit
        }
    }

    private fun showVisualizationPickerDialog() {
        val prefs = activity.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
        val currentMode = currentVisualizationMode()
        val keepScreenOn = prefs.getBoolean(
            AppPreferenceKeys.VISUALIZATION_KEEP_SCREEN_ON,
            AppDefaults.Visualization.keepScreenOn
        )
        val availableModes = availableVisualizationModesForCurrentTrack()
        VisualizationPickerXmlDialogs.showOptionsSheet(
            context = activity,
            currentMode = currentMode,
            availableModes = availableModes,
            keepScreenOn = keepScreenOn,
            onSelectMode = { mode -> setVisualizationModeFromUi(mode) },
            onKeepScreenOnChanged = { enabled ->
                prefs.edit()
                    .putBoolean(AppPreferenceKeys.VISUALIZATION_KEEP_SCREEN_ON, enabled)
                    .apply()
            },
            onOpenOptions = {
                openSettingsRoute(
                    when (currentVisualizationMode()) {
                        VisualizationMode.ChannelScope -> SettingsRoute.VisualizationAdvancedChannelScope
                        VisualizationMode.ProjectM -> SettingsRoute.VisualizationAdvancedProjectM
                        VisualizationMode.Starfield -> SettingsRoute.VisualizationAdvancedStarfield
                        else -> SettingsRoute.Visualization
                    }
                )
            },
            onOpenSelectedSettings = { mode -> openSelectedVisualizationSettings(mode) },
            onOpenSettings = { openSettingsRoute(SettingsRoute.Visualization) }
        )
    }

    private fun exitSettings() {
        selectDestination(previousNonSettingsView.takeUnless { it == MainView.Settings } ?: MainView.Home)
    }

    private fun openSettingsRoute(route: SettingsRoute, coreName: String? = null) {
        setPlayerExpanded(false)
        val fm = activity.supportFragmentManager
        val existing = fm.findFragmentByTag(tagFor(MainView.Settings)) as? SettingsHostXmlFragment
        if (existing != null) {
            selectDestination(MainView.Settings)
            existing.navigateTo(route, coreName, resetHistory = true)
            return
        }
        selectDestination(MainView.Settings)
        mainHandler.post {
            val settings = fm.findFragmentByTag(tagFor(MainView.Settings)) as? SettingsHostXmlFragment
            if (settings != null) {
                settings.navigateTo(route, coreName, resetHistory = true)
            } else {
                mainHandler.postDelayed({
                    (fm.findFragmentByTag(tagFor(MainView.Settings)) as? SettingsHostXmlFragment)
                        ?.navigateTo(route, coreName, resetHistory = true)
                }, 80L)
            }
        }
    }

    private fun openSelectedVisualizationSettings(mode: VisualizationMode) {
        val route = when (mode) {
            VisualizationMode.Bars -> SettingsRoute.VisualizationBasicBars
            VisualizationMode.Oscilloscope -> SettingsRoute.VisualizationBasicOscilloscope
            VisualizationMode.VuMeters -> SettingsRoute.VisualizationBasicVuMeters
            VisualizationMode.ChannelScope -> SettingsRoute.VisualizationAdvancedChannelScope
            VisualizationMode.Starfield -> SettingsRoute.VisualizationAdvancedStarfield
            VisualizationMode.ProjectM -> SettingsRoute.VisualizationAdvancedProjectM
            VisualizationMode.Off -> SettingsRoute.Visualization
        }
        openSettingsRoute(route)
    }

    private fun defaultMiniCallbacks() = object : MiniPlayerViewController.Callbacks {
        override fun onExpand() = setPlayerExpanded(true)
        override fun onPlayPause() = togglePlayPause()
        override fun onStop() = stopPlaybackPreservingTarget()
        override fun onPrevious(forceTrack: Boolean) = handlePreviousTrack(forceTrack)
        override fun onNext(forceTrack: Boolean) = handleNextTrack(forceTrack)
        override fun onDismissWhenPaused() = dismissMiniPlayerWhenPaused()
        override fun onExpandPreviewProgress(progress: Float) =
            setMiniExpandPreviewProgress(progress)
        override fun onExpandPreviewCommit() = commitMiniExpandPreview()
    }

    private fun defaultPlayerCallbacks() = object : PlayerViewController.Callbacks {
        override fun onCollapse() = setPlayerExpanded(false)
        override fun onCollapseFromSwipe() = setPlayerExpanded(false, animated = false)
        override fun onCollapseDragProgressChanged(inProgress: Boolean) {
            collapseDragInProgress = inProgress
            updateMainContentVisibility()
            if (inProgress) {
                setMiniOverlayVisible(isPlayerSurfaceVisible, animated = false)
            } else {
                syncMiniOverlayVisibility(animated = false)
            }
        }
        override fun onCollapseDragOffsetChanged(offset: Float, height: Float) {
            updateMiniPlayerHandoff(offset, height)
        }
        override fun onOutputRouteClick() = showAudioOutputDetailsDialog()
        override fun onOpenPlaylist() = showActivePlaylistSelector()
        override fun onToggleFavorite() = toggleCurrentTrackFavorite()
        override fun onSubtuneClick() = showSubtuneSelectorDialog()

        override fun onAddToPlaylist() {
            val source = activeTrackSourceId?.takeIf { it.isNotBlank() } ?: activeTrackPath ?: return
            val effectiveTitle = activeTrackTitle.takeIf { it.isNotBlank() }
                ?: inferredDisplayTitleForName(File(source).name)
            val entry = PlaylistTrackEntry(
                source = source,
                title = effectiveTitle,
                artist = activeTrackArtist.takeIf { it.isNotBlank() && it != "Unknown Artist" },
                album = activeTrackAlbum.takeIf { it.isNotBlank() },
                durationSecondsOverride = activeTrackDuration.takeIf { it.isFinite() && it > 0.0 },
                subtuneIndex = activeTrackCurrentSubtuneIndex.takeIf { activeTrackSubtuneCount > 1 },
                requestUrlHint = currentPlaylistMetadataEntry()?.requestUrlHint
            )
            showAddToPlaylistDialog(entry)
        }

        override fun onAudioEffects() = showAudioEffectsDialog()

        override fun onChannelControls() = showChannelControlsDialog()

        override fun onVisualizations() = showVisualizationPickerDialog()

        override fun onSelectVisualizationMode(mode: VisualizationMode) =
            setVisualizationModeFromUi(mode)

        override fun onVisualizerAction() = runVisualizerAction()

        override fun onOpenVisualizationPicker() = showVisualizationPickerDialog()

        override fun onTrackInfo() {
            val main = activity as? MainActivity
            val sr = activeTrackSampleRateHz.takeIf { it > 0 }
                ?: main?.let { runCatching { it.getTrackSampleRate() }.getOrDefault(0) } ?: 0
            val ch = activeTrackChannelCount.takeIf { it > 0 }
                ?: main?.let { runCatching { it.getTrackChannelCount() }.getOrDefault(0) } ?: 0
            val source = activeTrackSourceId ?: activeTrackPath
            val playbackSourceLabel = com.flopster101.siliconplayer.resolvePlaybackSourceLabel(
                selectedFile = activeTrackPath?.let(::File),
                sourceId = source
            )
            val playlist = activePlaylist
            TrackInfoXmlDialog.showTrackInfo(
                context = activity,
                file = activeTrackPath?.let(::File),
                title = activeTrackTitle,
                artist = activeTrackArtist,
                decoderName = activeTrackDecoder,
                playbackSourceLabel = playbackSourceLabel,
                pathOrUrl = source,
                playbackSourceId = source,
                playlistTitle = playlist?.title,
                playlistFormatLabel = playlist?.format?.label,
                playlistTrackCount = playlist?.entries?.size ?: 0,
                playlistPathOrUrl = playlist?.sourceIdHint,
                sampleRateHz = sr,
                channelCount = ch,
                bitDepthLabel = activeTrackBitDepthLabel,
                durationSeconds = activeTrackDuration,
                hasReliableDuration = hasReliableDuration(activeTrackPlaybackCapabilities)
            )
        }

        override fun onDecoderSettings() {
            val coreName = pluginNameForCoreName(activeTrackDecoder) ?: return
            openSettingsRoute(SettingsRoute.PluginDetail, coreName)
        }

        override fun onExportAudio() {
            val path = activeTrackSourceId ?: activeTrackPath ?: return
            showExportAudioDialog(path, activeTrackTitle, activeTrackArtist)
        }

        override fun onSeekToSeconds(seconds: Double) = seekToSeconds(seconds)
        override fun onStop() = stopPlaybackPreservingTarget()
        override fun onPrevious(forceTrack: Boolean) = handlePreviousTrack(forceTrack)
        override fun onPlayPause() = togglePlayPause()
        override fun onNext(forceTrack: Boolean) = handleNextTrack(forceTrack)
        override fun onCycleRepeat() = handleCycleRepeat()
        override fun onEnterFullscreen() = setVisualizationFullscreen(true)
        override fun onSwipePreviousTrack() {
            if (hasTrackLoaded) playAdjacentQueueEntry(-1, wrap = false)
        }
        override fun onSwipeNextTrack() {
            if (hasTrackLoaded) playAdjacentQueueEntry(1, wrap = false)
        }
    }

    private fun tagFor(view: MainView): String = "xml_shell_${view.name.lowercase()}"

    private fun formatClock(seconds: Double): String {
        val total = seconds.toLong().coerceAtLeast(0L)
        return String.format(Locale.US, "%02d:%02d", total / 60L, total % 60L)
    }

    companion object {
        private const val PLAYER_EXPAND_DURATION_MS = 420L
        private const val PLAYER_COLLAPSE_DURATION_MS = 380L
        private const val CHANNEL_SCOPE_ACTIVE_OPTION = "visualization.channel_scope_active"
        private val channelScopeExecutor = Executors.newSingleThreadExecutor()
        private var appliedChannelScopeCore: String? = null
        private const val STATE_ACTIVE_VIEW = "xml_shell_active_view"
        private const val STATE_SETTINGS_RETURN_VIEW = "xml_shell_settings_return_view"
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
