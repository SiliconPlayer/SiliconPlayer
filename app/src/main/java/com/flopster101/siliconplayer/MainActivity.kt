package com.flopster101.siliconplayer

import com.flopster101.siliconplayer.platform.corePreferences
import com.flopster101.siliconplayer.audio.applySpatializerConfigToNative
import com.flopster101.siliconplayer.audio.readSpatializerConfig
import com.flopster101.siliconplayer.data.findExistingCachedFileForSource

import android.app.Activity
import android.os.Bundle
import android.os.SystemClock
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import android.view.KeyEvent
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import com.flopster101.siliconplayer.ui.xml.shell.MainXmlShellHost
import com.flopster101.siliconplayer.ui.xml.theme.SiliconXmlThemeManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.material3.Switch
import androidx.compose.material3.Slider
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SdCard
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TabletAndroid
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.Public
import androidx.compose.runtime.* // Import for remember, mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.ExperimentalComposeUiApi
import com.flopster101.siliconplayer.playback.loadPlayableSiblingFilesForExternalIntent
import com.flopster101.siliconplayer.library.LibraryAlbum
import com.flopster101.siliconplayer.library.LibraryAlbumDetail
import com.flopster101.siliconplayer.library.LibraryRepository
import com.flopster101.siliconplayer.library.LibraryTrackEntity
import org.json.JSONArray
import org.json.JSONObject
import com.flopster101.siliconplayer.playback.applyTrackSelectionAction
import com.flopster101.siliconplayer.session.exportCachedFilesToTree
import com.flopster101.siliconplayer.platform.LocalAppPreferences
import com.flopster101.siliconplayer.ui.visualization.rememberVisualizationUiState
import com.flopster101.siliconplayer.ui.screens.LibrarySurfaceState
import com.flopster101.siliconplayer.ui.theme.SiliconPlayerTheme
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import android.content.Intent
import android.content.Context
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.IntentFilter
import android.provider.Settings
import android.os.Environment
import android.webkit.MimeTypeMap
import android.widget.Toast
import com.flopster101.siliconplayer.ui.dialogs.rememberBrowserPlaylistPrompt
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private const val PLAYER_ARTWORK_STOP_GRACE_MS = 180L

private data class LocalArtworkSwipeCacheEntry(
    val artwork: ImageBitmap?
)

@Composable
private fun rememberDisplayedPlayerArtwork(
    trackKey: String?,
    artwork: ImageBitmap?,
    resolvedTrackKey: String?
): ImageBitmap? {
    var displayedArtwork by remember { mutableStateOf<ImageBitmap?>(artwork) }
    val latestTrackKey by rememberUpdatedState(trackKey)
    val latestArtwork by rememberUpdatedState(artwork)
    val latestResolvedTrackKey by rememberUpdatedState(resolvedTrackKey)
    val artworkLookupPending = trackKey != null &&
        artwork == null &&
        resolvedTrackKey != trackKey

    LaunchedEffect(trackKey, artwork, resolvedTrackKey) {
        if (artwork != null) {
            displayedArtwork = artwork
            return@LaunchedEffect
        }
        if (artworkLookupPending) {
            return@LaunchedEffect
        }
        if (displayedArtwork == null) {
            return@LaunchedEffect
        }
        val expectedTrackKey = trackKey
        val expectedResolvedTrackKey = resolvedTrackKey
        val holdMs = if (trackKey == null) PLAYER_ARTWORK_STOP_GRACE_MS else 0L
        delay(holdMs)
        if (
            latestTrackKey == expectedTrackKey &&
            latestArtwork == null &&
            latestResolvedTrackKey == expectedResolvedTrackKey
        ) {
            displayedArtwork = null
        }
    }

    return displayedArtwork
}

@Composable
private fun rememberLocalArtworkSwipePreviewState(
    selectedFile: File?,
    currentPlaybackSourceId: String?,
    visiblePlayableFiles: List<File>
): ArtworkSwipePreviewState {
    val artworkCache = remember { mutableStateMapOf<String, LocalArtworkSwipeCacheEntry>() }
    val isLocalSwipeEligible = remember(
        selectedFile?.absolutePath,
        currentPlaybackSourceId,
        visiblePlayableFiles
    ) {
        val localFile = selectedFile
        if (localFile == null || !localFile.exists() || !localFile.isFile) {
            return@remember false
        }
        if (currentTrackIndexForList(localFile, visiblePlayableFiles) < 0) {
            return@remember false
        }
        currentPlaybackSourceId.isNullOrBlank() || samePath(currentPlaybackSourceId, localFile.absolutePath)
    }
    val currentTrackKey = if (isLocalSwipeEligible) selectedFile?.absolutePath else null
    val previousFile = remember(
        isLocalSwipeEligible,
        selectedFile?.absolutePath,
        visiblePlayableFiles
    ) {
        if (!isLocalSwipeEligible) {
            null
        } else {
            adjacentTrackForOffset(
                selectedFile = selectedFile,
                visiblePlayableFiles = visiblePlayableFiles,
                offset = -1
            )
        }
    }
    val nextFile = remember(
        isLocalSwipeEligible,
        selectedFile?.absolutePath,
        visiblePlayableFiles
    ) {
        if (!isLocalSwipeEligible) {
            null
        } else {
            adjacentTrackForOffset(
                selectedFile = selectedFile,
                visiblePlayableFiles = visiblePlayableFiles,
                offset = 1
            )
        }
    }
    LaunchedEffect(isLocalSwipeEligible, previousFile?.absolutePath, nextFile?.absolutePath, selectedFile?.absolutePath) {
        listOfNotNull(
            if (isLocalSwipeEligible) selectedFile else null,
            previousFile,
            nextFile
        ).forEach { file ->
            val key = file.absolutePath
            if (artworkCache.containsKey(key)) return@forEach
            val artwork = withContext(Dispatchers.IO) {
                loadArtworkForFile(file)
            }
            artworkCache[key] = LocalArtworkSwipeCacheEntry(artwork = artwork)
        }
    }

    val currentArtworkEntry = currentTrackKey?.let { artworkCache[it] }
    val previousTrackKey = previousFile?.absolutePath
    val nextTrackKey = nextFile?.absolutePath
    val previousArtworkEntry = previousTrackKey?.let { artworkCache[it] }
    val nextArtworkEntry = nextTrackKey?.let { artworkCache[it] }
    val currentPlaceholderIcon = if (isLocalSwipeEligible) {
        placeholderArtworkIconForFile(
            file = selectedFile,
            decoderName = null,
            allowCurrentDecoderFallback = false
        )
    } else {
        Icons.Default.MusicNote
    }
    val previousPlaceholderIcon = placeholderArtworkIconForFile(
        file = previousFile,
        decoderName = null,
        allowCurrentDecoderFallback = false
    )
    val nextPlaceholderIcon = placeholderArtworkIconForFile(
        file = nextFile,
        decoderName = null,
        allowCurrentDecoderFallback = false
    )

    return remember(
        currentTrackKey,
        currentArtworkEntry,
        currentPlaceholderIcon,
        previousTrackKey,
        nextTrackKey,
        previousArtworkEntry,
        nextArtworkEntry,
        previousPlaceholderIcon,
        nextPlaceholderIcon
    ) {
        ArtworkSwipePreviewState(
            currentTrackKey = currentTrackKey,
            currentArtworkResolved = currentTrackKey != null && currentArtworkEntry != null,
            currentArtwork = currentArtworkEntry?.artwork,
            currentPlaceholderIcon = currentPlaceholderIcon,
            previousTrackKey = previousTrackKey,
            nextTrackKey = nextTrackKey,
            canSwipePrevious = previousTrackKey != null && previousArtworkEntry != null,
            canSwipeNext = nextTrackKey != null && nextArtworkEntry != null,
            previousArtwork = previousArtworkEntry?.artwork,
            nextArtwork = nextArtworkEntry?.artwork,
            previousPlaceholderIcon = previousPlaceholderIcon,
            nextPlaceholderIcon = nextPlaceholderIcon
        )
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(java.util.Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format(java.util.Locale.US, "%.1f MB", mb)
    val gb = mb / 1024.0
    return String.format(java.util.Locale.US, "%.2f GB", gb)
}

class MainActivity : AppCompatActivity() {
    private var initialFileToOpen: File? = null
    private var initialFileFromExternalIntent: Boolean = false
    private var xmlShellHost: MainXmlShellHost? = null
    private val xmlAudioExportBinaryPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> xmlShellHost?.onXmlAudioExportBinaryPicked(uri) }
    private val xmlAudioExportDestinationPicker = registerForActivityResult(
        ActivityResultContracts.CreateDocument("*/*")
    ) { uri -> xmlShellHost?.onXmlAudioExportDestinationPicked(uri) }

    override fun onCreate(savedInstanceState: Bundle?) {
        val bootPrefs = corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
        val bootThemeMode = ThemeMode.fromStorage(
            bootPrefs.getString(AppPreferenceKeys.THEME_MODE, ThemeMode.Auto.storageValue)
        )
        val bootUseMonet = supportsMonetTheming() && bootPrefs.getBoolean(
            AppPreferenceKeys.THEME_USE_MONET,
            defaultUseMonetForCurrentApi()
        )
        val bootAmoled = bootPrefs.getBoolean("theme_amoled_dark", false)
        SiliconXmlThemeManager.applyBeforeSuperOnCreate(
            activity = this,
            themeMode = bootThemeMode,
            useMonet = bootUseMonet,
            amoledDark = bootAmoled
        )
        super.onCreate(savedInstanceState)
        SiliconXmlThemeManager.applySystemBars(this)
        SiliconXmlThemeManager.persistResolvedPaletteForExport(this)
        // Warm the process-cached GPU capability probes off the main thread
        // so the first visualization switch never enumerates devices on it.
        Thread {
            supportsVulkanRendering()
            com.flopster101.siliconplayer.ui.visualization.gl.GpuDeviceDetector.isXclipse()
        }.also { it.isDaemon = true; it.start() }
        NativeBridge.installContext(applicationContext)
        runCatching {
            com.flopster101.siliconplayer.SiliconCoreBridge.healthCheck()
        }.onFailure { t ->
            android.util.Log.e("SiliconCore", "Rust core health check failed", t)
        }
        NetworkCredentialStore.preferencesProvider = {
            com.flopster101.siliconplayer.platform.AndroidPreferencesProvider(applicationContext)
                .getPreferences(AppPreferenceKeys.PREFS_NAME)
        }
        NetworkCredentialStore.configDirProvider = { applicationContext.filesDir }
        DomainStoreDirs.configDir = applicationContext.filesDir
        com.flopster101.siliconplayer.settings.porting.PortingVersionProvider.appVersion = BuildConfig.VERSION_NAME
        com.flopster101.siliconplayer.settings.porting.PortingPlatformInfo.runningPlatform =
            com.flopster101.siliconplayer.settings.porting.PortingPlatformFamily.Android
        pushStoredCoreOptionsToNative(
            com.flopster101.siliconplayer.platform.AndroidPreferencesProvider(applicationContext)
                .getPreferences(AppPreferenceKeys.PREFS_NAME)
        )
        applyRemoteSourceCachePolicyOnLaunch(this, cacheDir)
        applyStreamingSourceCachePolicyOnLaunch(this, cacheDir)
        applyArchiveMountCachePolicyOnLaunch(this, cacheDir)
        if (shouldOpenPlayerFromNotification(intent)) {
            notificationOpenPlayerSignal++
        }
        resolveInitialFileToOpen(this, intent)?.let { file ->
            initialFileToOpen = file
            initialFileFromExternalIntent = true
        }
        if (MainXmlShellHost.isXmlUiEnabled(this)) {
            xmlShellHost = MainXmlShellHost(this).also { host ->
                host.attach(savedInstanceState)
                if (savedInstanceState == null) initialFileToOpen?.let(host::openExternalFile)
            }
            return
        }
        setContent {
            val prefs = remember {
                corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
            }
            var themeMode by remember {
                mutableStateOf(
                    ThemeMode.fromStorage(
                        prefs.getString(AppPreferenceKeys.THEME_MODE, ThemeMode.Auto.storageValue)
                    )
                )
            }
            val monetAvailable = remember { supportsMonetTheming() }
            var useMonet by remember {
                mutableStateOf(
                    monetAvailable && prefs.getBoolean(
                        AppPreferenceKeys.THEME_USE_MONET,
                        defaultUseMonetForCurrentApi()
                    )
                )
            }
            val systemDarkTheme = isSystemInDarkTheme()
            val darkTheme = when (themeMode) {
                ThemeMode.Auto -> resolveAutoDarkThemePreference(this@MainActivity, systemDarkTheme)
                ThemeMode.Light -> false
                ThemeMode.Dark -> true
            }
            SiliconPlayerTheme(
                darkTheme = darkTheme,
                dynamicColor = monetAvailable && useMonet
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxSize()
                        .consumeWindowInsets(
                            WindowInsets.systemBars.union(WindowInsets.displayCutout)
                        ),
                    color = MaterialTheme.colorScheme.background
                ) {
                    AppNavigation(
                        themeMode = themeMode,
                        useMonet = useMonet,
                        monetAvailable = monetAvailable,
                        onThemeModeChanged = { mode ->
                            themeMode = mode
                            prefs.edit()
                                .putString(AppPreferenceKeys.THEME_MODE, mode.storageValue)
                                .apply()
                        },
                        onUseMonetChanged = { enabled ->
                            val effectiveEnabled = monetAvailable && enabled
                            useMonet = effectiveEnabled
                            prefs.edit()
                                .putBoolean(AppPreferenceKeys.THEME_USE_MONET, effectiveEnabled)
                                .apply()
                        },
                        initialFileToOpen = initialFileToOpen,
                        initialFileFromExternalIntent = initialFileFromExternalIntent
                    )
                }
            }
        }
    }

    fun launchXmlAudioExportBinaryPicker() {
        xmlAudioExportBinaryPicker.launch(arrayOf("*/*"))
    }

    fun launchXmlAudioExportDestinationPicker(suggestedName: String) {
        xmlAudioExportDestinationPicker.launch(suggestedName)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (xmlShellHost?.handleKeyEvent(event) == true) return true
        return super.dispatchKeyEvent(event)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        xmlShellHost?.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        xmlShellHost?.onDestroy()
        xmlShellHost = null
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (shouldOpenPlayerFromNotification(intent)) {
            notificationOpenPlayerSignal++
        }
        resolveInitialFileToOpen(this, intent)?.let { file ->
            initialFileToOpen = file
            initialFileFromExternalIntent = true
            val host = xmlShellHost
            if (host != null) {
                host.openExternalFile(file)
            } else {
                externalFileToOpen = file
                externalFileSignal++
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // Activity lifecycle is the source of truth for fg/bg state; service
        // liveness can lag behind it across pause+background cycles.
        NativeBridge.setBackgroundPlaybackMode(false)
    }

    override fun onStop() {
        NativeBridge.setBackgroundPlaybackMode(true)
        com.flopster101.siliconplayer.platform.RustAppPreferences.flushPendingWrites()
        super.onStop()
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        xmlShellHost?.onConfigurationChanged()
    }

    override fun onPause() {
        xmlShellHost?.onPause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        xmlShellHost?.onResume()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        xmlShellHost?.onRequestPermissionsResult(requestCode)
    }

    external fun getStringFromJNI(): String
    external fun startEngine()
    external fun stopEngine()
    external fun isEnginePlaying(): Boolean
    external fun loadAudio(path: String)
    external fun getSupportedExtensions(): Array<String>
    external fun getDuration(): Double
    external fun getPosition(): Double
    external fun consumeNaturalEndEvent(): Boolean
    external fun seekTo(seconds: Double)
    external fun isSeekInProgress(): Boolean
    external fun setLooping(enabled: Boolean)
    external fun setRepeatMode(mode: Int)
    external fun getTrackTitle(): String
    external fun getTrackArtist(): String
    external fun getTrackSampleRate(): Int
    external fun hasNativeSampleRate(): Boolean
    external fun getTrackChannelCount(): Int
    external fun getTrackBitDepth(): Int
    external fun getTrackBitDepthLabel(): String
    external fun getRepeatModeCapabilities(): Int
    external fun getPlaybackCapabilities(): Int
    external fun getTimelineMode(): Int
    external fun getCoreCapabilities(coreName: String): Int
    external fun getCoreRepeatModeCapabilities(coreName: String): Int
    external fun getCoreTimelineMode(coreName: String): Int
    external fun getCoreOptionApplyPolicy(coreName: String, optionName: String): Int
    external fun getCoreFixedSampleRateHz(coreName: String): Int
    external fun setCoreOutputSampleRate(coreName: String, sampleRateHz: Int)
    external fun setCoreOption(coreName: String, optionName: String, optionValue: String)
    external fun setAudioPipelineConfig(
        backendPreference: Int,
        performanceMode: Int,
        bufferPreset: Int,
        resamplerPreference: Int,
        allowFallback: Boolean
    )

    companion object {
        var notificationOpenPlayerSignal by mutableIntStateOf(0)

        // singleTop VIEW intents arrive in onNewIntent after composition
        // consumed the onCreate fields; push the file through here.
        var externalFileSignal by mutableIntStateOf(0)
        var externalFileToOpen: File? = null

        init {
            System.loadLibrary("siliconplayer")
        }
    }
}

private fun resolveAutoDarkThemePreference(context: Context, systemDarkTheme: Boolean): Boolean {
    val isTvDevice = context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    return if (isTvDevice) true else systemDarkTheme
}

private const val HOME_BACK_EXIT_TIMEOUT_MS = 2_000L

internal data class PendingPlaylistSubtuneSelection(
    val sourceId: String,
    val subtuneIndex: Int
)

private fun resolvePendingPlaylistEntry(
    activePlaylist: StoredPlaylist?,
    pendingPlaylistSubtuneSelection: PendingPlaylistSubtuneSelection?
): PlaylistTrackEntry? {
    val playlist = activePlaylist ?: return null
    val pendingSelection = pendingPlaylistSubtuneSelection ?: return null
    return playlist.entries.firstOrNull { entry ->
        samePath(entry.source, pendingSelection.sourceId) &&
            entry.subtuneIndex == pendingSelection.subtuneIndex
    }
}

private data class LastStoppedPlaylistResume(
    val playlist: StoredPlaylist,
    val entryId: String
)

private fun buildFavoritesPlaybackPlaylist(entries: List<PlaylistTrackEntry>): StoredPlaylist {
    return StoredPlaylist(
        id = "__favorites__",
        title = "Favorites",
        format = PlaylistStoredFormat.Internal,
        entries = entries,
        updatedAtMs = 0L
    )
}

internal fun parsePlaylistFileDocument(
    file: File,
    sourceIdHint: String?
): ParsedPlaylistDocument? {
    return runCatching {
        parsePlaylistDocument(
            file = file,
            sourceIdHint = sourceIdHint
        )
    }.getOrNull()
}

internal fun openPlaylistEntry(
    context: Context,
    entry: PlaylistTrackEntry,
    playlist: StoredPlaylist?,
    trackLoadDelegates: AppNavigationTrackLoadDelegates,
    manualOpenDelegates: AppNavigationManualOpenDelegates,
    autoPlayOnTrackSelect: Boolean,
    openPlayerOnTrackSelect: Boolean,
    expandOverride: Boolean? = openPlayerOnTrackSelect,
    onActivePlaylistChanged: (StoredPlaylist?) -> Unit,
    onActivePlaylistEntryIdChanged: (String?) -> Unit,
    onPendingPlaylistSubtuneSelectionChanged: (PendingPlaylistSubtuneSelection?) -> Unit
) {
    onActivePlaylistChanged(playlist)
    onActivePlaylistEntryIdChanged(entry.id)
    onPendingPlaylistSubtuneSelectionChanged(
        entry.subtuneIndex?.let { PendingPlaylistSubtuneSelection(entry.source, it) }
    )
    val localFile = resolvePlaylistEntryLocalFile(entry.source)
    if (localFile != null) {
        if (!localFile.exists() || !localFile.isFile) {
            onPendingPlaylistSubtuneSelectionChanged(null)
            Toast.makeText(context, "Playlist entry is not available", Toast.LENGTH_SHORT).show()
            return
        }
        trackLoadDelegates.applyTrackSelection(
            file = localFile,
            autoStart = autoPlayOnTrackSelect,
            expandOverride = expandOverride,
            sourceIdOverride = localFile.absolutePath,
            initialSubtuneIndex = entry.subtuneIndex
        )
    } else {
        manualOpenDelegates.applyManualInputSelection(
            rawInput = sanitizePlaylistTrackRequestUrlHint(entry.source, entry.requestUrlHint)
                ?: entry.source,
            options = ManualSourceOpenOptions(initialSubtuneIndex = entry.subtuneIndex),
            expandOverride = expandOverride
        )
    }
}

internal fun playAdjacentPlaylistEntry(
    context: Context,
    corePlaybackSession: CorePlaybackSession,
    activePlaylist: StoredPlaylist?,
    currentEntryId: String?,
    offset: Int,
    wrapOverride: Boolean?,
    playlistWrapNavigation: Boolean,
    notifyWrap: Boolean,
    expandOverride: Boolean?,
    trackLoadDelegates: AppNavigationTrackLoadDelegates,
    manualOpenDelegates: AppNavigationManualOpenDelegates,
    autoPlayOnTrackSelect: Boolean,
    openPlayerOnTrackSelect: Boolean,
    onActivePlaylistChanged: (StoredPlaylist?) -> Unit,
    onActivePlaylistEntryIdChanged: (String?) -> Unit,
    onPendingPlaylistSubtuneSelectionChanged: (PendingPlaylistSubtuneSelection?) -> Unit
): Boolean {
    val playlist = activePlaylist ?: return false
    val entries = playlist.entries
    if (entries.isEmpty() || currentEntryId.isNullOrBlank()) return false
    val shouldWrap = wrapOverride ?: playlistWrapNavigation
    val navigation = corePlaybackSession.adjacent(currentEntryId, offset, shouldWrap) ?: return false
    val targetIndex = navigation.first
    if (navigation.wrapped && notifyWrap) {
        val message = if (offset < 0) {
            "Wrapped to last track"
        } else {
            "Wrapped to first track"
        }
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }
    val targetEntry = entries.getOrNull(targetIndex) ?: return false
    openPlaylistEntry(
        context = context,
        entry = targetEntry,
        playlist = playlist,
        trackLoadDelegates = trackLoadDelegates,
        manualOpenDelegates = manualOpenDelegates,
        autoPlayOnTrackSelect = autoPlayOnTrackSelect,
        openPlayerOnTrackSelect = openPlayerOnTrackSelect,
        expandOverride = expandOverride,
        onActivePlaylistChanged = onActivePlaylistChanged,
        onActivePlaylistEntryIdChanged = onActivePlaylistEntryIdChanged,
        onPendingPlaylistSubtuneSelectionChanged = onPendingPlaylistSubtuneSelectionChanged
    )
    return true
}

internal fun openPlaylistDocument(
    context: Context,
    document: ParsedPlaylistDocument,
    trackLoadDelegates: AppNavigationTrackLoadDelegates,
    manualOpenDelegates: AppNavigationManualOpenDelegates,
    autoPlayOnTrackSelect: Boolean,
    openPlayerOnTrackSelect: Boolean,
    autoStart: Boolean = autoPlayOnTrackSelect,
    expandOverride: Boolean? = openPlayerOnTrackSelect,
    onActivePlaylistChanged: (StoredPlaylist?) -> Unit,
    onActivePlaylistEntryIdChanged: (String?) -> Unit,
    onShowPlaylistSelectorDialogChanged: (Boolean) -> Unit,
    onPendingPlaylistSubtuneSelectionChanged: (PendingPlaylistSubtuneSelection?) -> Unit,
    selectedEntryId: String? = null
) {
    if (document.entries.isEmpty()) {
        Toast.makeText(context, "Unable to open playlist", Toast.LENGTH_SHORT).show()
        return
    }
    val transientPlaylist = buildImportedPlaylist(document)
    onShowPlaylistSelectorDialogChanged(false)
    val entryToOpen = transientPlaylist.entries.firstOrNull { it.id == selectedEntryId }
        ?: transientPlaylist.entries.firstOrNull()
        ?: return
    openPlaylistEntry(
        context = context,
        entry = entryToOpen,
        playlist = transientPlaylist,
        trackLoadDelegates = trackLoadDelegates,
        manualOpenDelegates = manualOpenDelegates,
        autoPlayOnTrackSelect = autoStart,
        openPlayerOnTrackSelect = openPlayerOnTrackSelect,
        expandOverride = expandOverride,
        onActivePlaylistChanged = onActivePlaylistChanged,
        onActivePlaylistEntryIdChanged = onActivePlaylistEntryIdChanged,
        onPendingPlaylistSubtuneSelectionChanged = onPendingPlaylistSubtuneSelectionChanged
    )
}

internal fun playAdjacentBrowserFileFromAnchor(
    context: Context,
    anchorPath: String?,
    offset: Int,
    wrapOverride: Boolean?,
    playlistWrapNavigation: Boolean,
    notifyWrap: Boolean,
    activePlaylist: StoredPlaylist?,
    repository: com.flopster101.siliconplayer.data.FileRepository,
    visiblePlayableFiles: List<File>,
    playlistLibraryState: PlaylistLibraryState,
    trackLoadDelegates: AppNavigationTrackLoadDelegates,
    manualOpenDelegates: AppNavigationManualOpenDelegates,
    openPlayerOnTrackSelect: Boolean,
    expandOverride: Boolean?,
    onPlaylistLibraryStateChanged: (PlaylistLibraryState) -> Unit,
    onActivePlaylistChanged: (StoredPlaylist?) -> Unit,
    onActivePlaylistEntryIdChanged: (String?) -> Unit,
    onShowPlaylistSelectorDialogChanged: (Boolean) -> Unit,
    onPendingPlaylistSubtuneSelectionChanged: (PendingPlaylistSubtuneSelection?) -> Unit
): Boolean {
    val normalizedAnchorPath = anchorPath?.takeIf { it.isNotBlank() } ?: return false
    val referencedLocalSources = activePlaylist
        ?.entries
        ?.mapNotNull { entry -> resolvePlaylistEntryLocalFile(entry.source)?.absolutePath }
        .orEmpty()
    val anchorFile = File(normalizedAnchorPath)
    val parentDirectory = anchorFile.parentFile
    // The browser already holds this directory: re-listing it here would redo
    // disk (or network) IO on the navigation tap. Only list live when the
    // cached files do not cover the anchor directory.
    val cachedCoversAnchor = parentDirectory != null && visiblePlayableFiles.isNotEmpty() &&
        visiblePlayableFiles.all { samePath(it.parent, parentDirectory.absolutePath) }
    val browserContinuationFiles = if (!cachedCoversAnchor && parentDirectory != null && parentDirectory.exists() && parentDirectory.isDirectory) {
        repository.getFiles(parentDirectory)
            .asSequence()
            .filter { item ->
                !item.isDirectory &&
                    (repository.isPlayableFile(item.file) || isSupportedPlaylistFile(item.file))
            }
            .map { item -> item.file }
            .toList()
    } else {
        visiblePlayableFiles
    }
        .filter { file ->
            samePath(file.absolutePath, normalizedAnchorPath) ||
                referencedLocalSources.none { sourcePath ->
                    samePath(file.absolutePath, sourcePath)
                }
        }
    if (browserContinuationFiles.isEmpty()) return false
    val currentIndex = browserContinuationFiles.indexOfFirst { file ->
        samePath(file.absolutePath, normalizedAnchorPath)
    }
    if (currentIndex !in browserContinuationFiles.indices) return false
    val shouldWrap = wrapOverride ?: playlistWrapNavigation
    val targetIndex = resolveAdjacentIndex(currentIndex, offset, browserContinuationFiles.size, shouldWrap)
        ?: return false
    if (shouldWrap && targetIndex != currentIndex + offset && notifyWrap) {
        val message = if (offset < 0) "Wrapped to last track" else "Wrapped to first track"
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }
    val targetFile = browserContinuationFiles.getOrNull(targetIndex) ?: return false
    if (isSupportedPlaylistFile(targetFile)) {
        val parsed = parsePlaylistFileDocument(targetFile, targetFile.absolutePath) ?: return false
        openPlaylistDocument(
            context = context,
            document = parsed,
            trackLoadDelegates = trackLoadDelegates,
            manualOpenDelegates = manualOpenDelegates,
            autoPlayOnTrackSelect = true,
            openPlayerOnTrackSelect = openPlayerOnTrackSelect,
            autoStart = true,
            expandOverride = expandOverride,
            onActivePlaylistChanged = onActivePlaylistChanged,
            onActivePlaylistEntryIdChanged = onActivePlaylistEntryIdChanged,
            onShowPlaylistSelectorDialogChanged = onShowPlaylistSelectorDialogChanged,
            onPendingPlaylistSubtuneSelectionChanged = onPendingPlaylistSubtuneSelectionChanged
        )
    } else {
        trackLoadDelegates.applyTrackSelection(
            file = targetFile,
            autoStart = true,
            expandOverride = expandOverride
        )
    }
    return true
}

private fun resolveFavoriteEntryForPlayback(
    playlistLibraryState: PlaylistLibraryState,
    activeSourceId: String?,
    currentSubtuneIndex: Int
): PlaylistTrackEntry? {
    if (activeSourceId.isNullOrBlank()) return null
    return playlistLibraryState.favorites.firstOrNull { entry ->
        samePath(entry.source, activeSourceId) && entry.subtuneIndex == currentSubtuneIndex
    } ?: playlistLibraryState.favorites.firstOrNull { entry ->
        samePath(entry.source, activeSourceId) && entry.subtuneIndex == null
    }
}

private fun buildFavoriteEntryForSource(
    context: Context,
    sourceId: String,
    requestUrlHint: String?,
    fallbackFile: File?,
    metadataTitle: String,
    metadataArtist: String,
    metadataAlbum: String,
    durationSecondsOverride: Double?,
    subtuneCount: Int,
    currentSubtuneIndex: Int,
    artworkBitmap: Bitmap? = null
): PlaylistTrackEntry {
    val derivedTitle = metadataTitle.trim().ifBlank {
        fallbackFile
            ?.nameWithoutExtension
            ?.takeIf { it.isNotBlank() }
            ?: sourceId.substringAfterLast('/').ifBlank { "Track" }
    }
    val artworkKey = if (artworkBitmap != null && !artworkBitmap.isRecycled) {
        saveBitmapToRecentArtworkCache(
            context = context,
            sourceId = sourceId,
            bitmap = artworkBitmap,
            recycleSource = false
        )
    } else {
        ensureRecentArtworkThumbnailCached(
            context = context,
            sourceId = sourceId,
            requestUrlHint = requestUrlHint
        )
    }
    return PlaylistTrackEntry(
        source = sourceId,
        requestUrlHint = sanitizePlaylistTrackRequestUrlHint(sourceId, requestUrlHint),
        title = derivedTitle,
        artist = metadataArtist.trim().takeIf { it.isNotBlank() },
        album = metadataAlbum.trim().takeIf { it.isNotBlank() },
        artworkThumbnailCacheKey = artworkKey,
        durationSecondsOverride = durationSecondsOverride
            ?.takeIf { it.isFinite() && it > 0.0 },
        subtuneIndex = if (subtuneCount > 1) currentSubtuneIndex else null
    )
}

private fun toggleCurrentTrackFavorite(
    context: Context,
    playlistLibraryState: PlaylistLibraryState,
    currentPlaybackSourceId: String?,
    currentPlaybackRequestUrl: String?,
    selectedFile: File?,
    metadataTitle: String,
    metadataArtist: String,
    metadataAlbum: String,
    durationSecondsOverride: Double?,
    subtuneCount: Int,
    currentSubtuneIndex: Int,
    artworkBitmap: Bitmap? = null,
    onPlaylistLibraryStateChanged: (PlaylistLibraryState) -> Unit
) {
    val sourceId = currentPlaybackSourceId ?: selectedFile?.absolutePath
    if (sourceId.isNullOrBlank()) return
    val existingFavorite = resolveFavoriteEntryForPlayback(
        playlistLibraryState = playlistLibraryState,
        activeSourceId = sourceId,
        currentSubtuneIndex = currentSubtuneIndex
    )
    if (existingFavorite != null) {
        onPlaylistLibraryStateChanged(removeFavoriteTrack(playlistLibraryState, existingFavorite.id))
        Toast.makeText(context, "Removed from favorites", Toast.LENGTH_SHORT).show()
        return
    }
    onPlaylistLibraryStateChanged(
        upsertFavoriteTrack(
            state = playlistLibraryState,
            track = buildFavoriteEntryForSource(
                context = context,
                sourceId = sourceId,
                requestUrlHint = currentPlaybackRequestUrl,
                fallbackFile = selectedFile,
                metadataTitle = metadataTitle,
                metadataArtist = metadataArtist,
                metadataAlbum = metadataAlbum,
                durationSecondsOverride = durationSecondsOverride,
                subtuneCount = subtuneCount,
                currentSubtuneIndex = currentSubtuneIndex,
                artworkBitmap = artworkBitmap
            )
        )
    )
    Toast.makeText(context, "Added to favorites", Toast.LENGTH_SHORT).show()
}

internal fun toggleFavoriteForSource(
    context: Context,
    playlistLibraryState: PlaylistLibraryState,
    source: String,
    title: String,
    onPlaylistLibraryStateChanged: (PlaylistLibraryState) -> Unit
) {
    val cleanSource = stripCredentialsFromUri(source)
    val matchingFavorites = playlistLibraryState.favorites.filter { entry ->
        (samePath(entry.source, source) || samePath(entry.source, cleanSource)) && entry.subtuneIndex == null
    }
    if (matchingFavorites.isNotEmpty()) {
        onPlaylistLibraryStateChanged(
            playlistLibraryState.copy(
                favorites = playlistLibraryState.favorites.filterNot { entry ->
                    matchingFavorites.any { existing -> existing.id == entry.id }
                }
            )
        )
        Toast.makeText(context, "Removed from favorites", Toast.LENGTH_SHORT).show()
        return
    }
    onPlaylistLibraryStateChanged(
        upsertFavoriteTrack(
            state = playlistLibraryState,
            track = PlaylistTrackEntry(
                source = cleanSource,
                title = title,
                artist = null,
                album = null,
                artworkThumbnailCacheKey = null,
                subtuneIndex = null
            )
        )
    )
    Toast.makeText(context, "Added to favorites", Toast.LENGTH_SHORT).show()
}

internal fun playlistTrackEntryForBrowserSource(
    source: String,
    title: String
): PlaylistTrackEntry {
    return PlaylistTrackEntry(
        source = stripCredentialsFromUri(source),
        title = title,
        artist = null,
        album = null,
        artworkThumbnailCacheKey = null,
        subtuneIndex = null
    )
}

internal fun toggleFavoriteForFile(
    context: Context,
    playlistLibraryState: PlaylistLibraryState,
    file: File,
    onPlaylistLibraryStateChanged: (PlaylistLibraryState) -> Unit
) {
    val matchingFileLevelFavorites = playlistLibraryState.favorites.filter { entry ->
        samePath(entry.source, file.absolutePath) && entry.subtuneIndex == null
    }
    if (matchingFileLevelFavorites.isNotEmpty()) {
        onPlaylistLibraryStateChanged(
            playlistLibraryState.copy(
                favorites = playlistLibraryState.favorites.filterNot { entry ->
                    matchingFileLevelFavorites.any { existing -> existing.id == entry.id }
                }
            )
        )
        Toast.makeText(context, "Removed from favorites", Toast.LENGTH_SHORT).show()
        return
    }
    onPlaylistLibraryStateChanged(
        upsertFavoriteTrack(
            state = playlistLibraryState,
            track = PlaylistTrackEntry(
                source = file.absolutePath,
                title = inferredDisplayTitleForName(file.name),
                artist = null,
                album = null,
                artworkThumbnailCacheKey = ensureRecentArtworkThumbnailCached(
                    context = context,
                    sourceId = file.absolutePath
                ),
                subtuneIndex = null
            )
        )
    )
    Toast.makeText(context, "Added to favorites", Toast.LENGTH_SHORT).show()
}

private fun buildLibraryFavoriteEntries(
    context: Context,
    tracks: List<LibraryTrackEntity>
): List<PlaylistTrackEntry> = tracks.map { track ->
    track.toPlaylistTrackEntry().copy(
        artworkThumbnailCacheKey = ensureRecentArtworkThumbnailCached(
            context = context,
            sourceId = track.path
        )
    )
}

private fun applyLibraryAddToFavorites(
    context: Context,
    tracks: List<LibraryTrackEntity>,
    entries: List<PlaylistTrackEntry>,
    playlistLibraryState: PlaylistLibraryState,
    onPlaylistLibraryStateChanged: (PlaylistLibraryState) -> Unit
) {
    onPlaylistLibraryStateChanged(upsertFavoriteTracks(playlistLibraryState, entries))
    Toast.makeText(
        context,
        if (tracks.size == 1) "Added to favorites" else "Added ${tracks.size} tracks to favorites",
        Toast.LENGTH_SHORT
    ).show()
}

internal fun applyLibraryAddToPlaylist(
    context: Context,
    tracks: List<LibraryTrackEntity>,
    entries: List<PlaylistTrackEntry>,
    playlistId: String?,
    newTitle: String,
    playlistLibraryState: PlaylistLibraryState,
    onPlaylistLibraryStateChanged: (PlaylistLibraryState) -> Unit
) {
    if (playlistId == FAVORITES_PLAYLIST_ID) {
        onPlaylistLibraryStateChanged(upsertFavoriteTracks(playlistLibraryState, entries))
        Toast.makeText(
            context,
            if (entries.size == 1) "Added to favorites" else "Added ${entries.size} tracks to favorites",
            Toast.LENGTH_SHORT
        ).show()
        return
    }
    val updatedState = if (playlistId != null) {
        val playlist = playlistLibraryState.playlists.firstOrNull { it.id == playlistId }
        if (playlist != null) {
            upsertStoredPlaylist(
                playlistLibraryState,
                playlist.copy(entries = playlist.entries + entries)
            )
        } else {
            playlistLibraryState
        }
    } else {
        upsertStoredPlaylist(
            playlistLibraryState,
            StoredPlaylist(
                title = newTitle.ifBlank { "New playlist" },
                format = PlaylistStoredFormat.Internal,
                entries = entries
            )
        )
    }
    onPlaylistLibraryStateChanged(updatedState)
    Toast.makeText(
        context,
        if (playlistId != null) "Added to playlist" else "Created playlist",
        Toast.LENGTH_SHORT
    ).show()
}

internal fun removeLibraryFavoriteTracks(
    state: PlaylistLibraryState,
    tracks: List<LibraryTrackEntity>
): PlaylistLibraryState {
    val paths = tracks.map { it.path }
    val remaining = state.favorites.filterNot { favorite ->
        paths.any { path -> samePath(favorite.source, path) }
    }
    return if (remaining.size == state.favorites.size) state else state.copy(favorites = remaining)
}

private class LibraryDetailState {
    var selectedAlbumName by mutableStateOf<String?>(null)
    var selectedArtistName by mutableStateOf<String?>(null)
    var albumDetail by mutableStateOf<LibraryAlbumDetail?>(null)
    var artistAlbums by mutableStateOf<List<LibraryAlbum>?>(null)
}

@Composable
private fun rememberLibraryDetailState(context: Context): LibraryDetailState {
    val state = remember { LibraryDetailState() }
    LaunchedEffect(state.selectedAlbumName) {
        state.albumDetail = state.selectedAlbumName?.let { LibraryRepository.albumDetail(context, it) }
    }
    LaunchedEffect(state.selectedArtistName) {
        state.artistAlbums = state.selectedArtistName?.let { LibraryRepository.artistAlbums(context, it) }
    }
    return state
}

private class LibraryActionHandlers(
    val onPlay: (List<LibraryTrackEntity>, Int, String) -> Unit,
    val onShuffle: (List<LibraryTrackEntity>, String) -> Unit,
    val onAddFavorites: (List<LibraryTrackEntity>) -> Unit,
    val onRemoveFavorites: (List<LibraryTrackEntity>) -> Unit,
    val onAddToPlaylist: (List<LibraryTrackEntity>, String?, String) -> Unit
)

private fun createLibraryActionHandlers(
    corePlaybackSession: CorePlaybackSession,
    context: Context,
    appScope: CoroutineScope,
    trackLoadDelegates: AppNavigationTrackLoadDelegates,
    manualOpenDelegates: AppNavigationManualOpenDelegates,
    openPlayerOnTrackSelectProvider: () -> Boolean,
    activePlaylistState: (StoredPlaylist?) -> Unit,
    activePlaylistEntryIdState: (String?) -> Unit,
    activePlaylistShuffleState: (Boolean) -> Unit,
    playlistStateProvider: () -> PlaylistLibraryState,
    onPlaylistLibraryStateChanged: (PlaylistLibraryState) -> Unit,
    onPendingPlaylistSubtuneSelectionChanged: (PendingPlaylistSubtuneSelection?) -> Unit
): LibraryActionHandlers {
    fun openQueue(entry: PlaylistTrackEntry, queue: StoredPlaylist, shuffleActive: Boolean) {
        corePlaybackSession.activate(queue, shuffle = shuffleActive, entryId = entry.id, reorder = false)
        openPlaylistEntry(
            context = context,
            entry = entry,
            playlist = queue,
            trackLoadDelegates = trackLoadDelegates,
            manualOpenDelegates = manualOpenDelegates,
            autoPlayOnTrackSelect = true,
            openPlayerOnTrackSelect = openPlayerOnTrackSelectProvider(),
            onActivePlaylistChanged = {
                activePlaylistState(it)
                activePlaylistShuffleState(shuffleActive)
            },
            onActivePlaylistEntryIdChanged = { activePlaylistEntryIdState(it) },
            onPendingPlaylistSubtuneSelectionChanged = onPendingPlaylistSubtuneSelectionChanged
        )
    }
    return LibraryActionHandlers(
        onPlay = { tracks, startIndex, title ->
            val entries = tracks.map { it.toPlaylistTrackEntry() }
            entries.getOrNull(startIndex)?.let { startEntry ->
                openQueue(
                    startEntry,
                    StoredPlaylist(title = title, format = PlaylistStoredFormat.Internal, entries = entries),
                    false
                )
            }
        },
        onShuffle = { tracks, title ->
            val entries = tracks.map { it.toPlaylistTrackEntry() }
            if (entries.isNotEmpty()) {
                val queue = corePlaybackSession.activate(
                    StoredPlaylist(title = title, format = PlaylistStoredFormat.Internal, entries = entries),
                    shuffle = true
                )
                queue.entries.firstOrNull()?.let { openQueue(it, queue, true) }
            }
        },
        onAddFavorites = { tracks ->
            if (tracks.isNotEmpty()) {
                appScope.launch {
                    val entries = withContext(Dispatchers.IO) { buildLibraryFavoriteEntries(context, tracks) }
                    applyLibraryAddToFavorites(context, tracks, entries, playlistStateProvider(), onPlaylistLibraryStateChanged)
                }
            }
        },
        onRemoveFavorites = { tracks ->
            if (tracks.isNotEmpty()) {
                onPlaylistLibraryStateChanged(removeLibraryFavoriteTracks(playlistStateProvider(), tracks))
                Toast.makeText(
                    context,
                    if (tracks.size == 1) "Removed from favorites" else "Removed ${tracks.size} tracks from favorites",
                    Toast.LENGTH_SHORT
                ).show()
            }
        },
        onAddToPlaylist = { tracks, playlistId, newTitle ->
            if (tracks.isNotEmpty()) {
                appScope.launch {
                    val entries = withContext(Dispatchers.IO) { buildLibraryFavoriteEntries(context, tracks) }
                    applyLibraryAddToPlaylist(
                        context, tracks, entries, playlistId, newTitle, playlistStateProvider(), onPlaylistLibraryStateChanged
                    )
                }
            }
        }
    )
}

@Composable
private fun AppNavigationPlaylistEffects(
    pendingFileToOpen: File?,
    pendingFileFromExternalIntent: Boolean,
    currentPlaybackSourceId: String?,
    selectedFile: File?,
    currentSubtuneIndex: Int,
    activePlaylist: StoredPlaylist?,
    activePlaylistEntryId: String?,
    pendingPlaylistSubtuneSelection: PendingPlaylistSubtuneSelection?,
    subtuneCount: Int,
    onPendingFileToOpenChanged: (File?) -> Unit,
    onPendingFileFromExternalIntentChanged: (Boolean) -> Unit,
    onActivePlaylistEntryIdChanged: (String?) -> Unit,
    onPendingPlaylistSubtuneSelectionChanged: (PendingPlaylistSubtuneSelection?) -> Unit,
    onHandlePlaylistFileSelection: (File, String?) -> Unit,
    onSelectSubtune: (Int) -> Unit
) {
    LaunchedEffect(pendingFileToOpen?.absolutePath, pendingFileFromExternalIntent) {
        val pendingFile = pendingFileToOpen ?: return@LaunchedEffect
        if (!isSupportedPlaylistFile(pendingFile)) return@LaunchedEffect
        onHandlePlaylistFileSelection(
            pendingFile,
            pendingFile.absolutePath
        )
        onPendingFileToOpenChanged(null)
        onPendingFileFromExternalIntentChanged(false)
    }

    LaunchedEffect(
        currentPlaybackSourceId,
        selectedFile?.absolutePath,
        currentSubtuneIndex,
        pendingPlaylistSubtuneSelection?.sourceId,
        pendingPlaylistSubtuneSelection?.subtuneIndex,
        activePlaylist?.id,
        activePlaylist?.sourceIdHint
    ) {
        val pendingEntry = resolvePendingPlaylistEntry(
            activePlaylist = activePlaylist,
            pendingPlaylistSubtuneSelection = pendingPlaylistSubtuneSelection
        )
        if (pendingEntry != null) {
            if (pendingEntry.id != activePlaylistEntryId) {
                onActivePlaylistEntryIdChanged(pendingEntry.id)
            }
            return@LaunchedEffect
        }
        val activeSourceId = currentPlaybackSourceId ?: selectedFile?.absolutePath ?: return@LaunchedEffect
        val currentEntry = activePlaylist?.entries?.firstOrNull { it.id == activePlaylistEntryId }
        if (currentEntry != null && playlistEntryMatchesPlayback(currentEntry, activeSourceId, currentSubtuneIndex)) {
            return@LaunchedEffect
        }
        val playbackMatchedEntry = matchPlaylistEntryForPlayback(
            playlist = activePlaylist,
            activeSourceId = activeSourceId,
            currentSubtuneIndex = currentSubtuneIndex
        )
        if (playbackMatchedEntry != null && playbackMatchedEntry.id != activePlaylistEntryId) {
            onActivePlaylistEntryIdChanged(playbackMatchedEntry.id)
        }
    }

    LaunchedEffect(
        pendingPlaylistSubtuneSelection?.sourceId,
        pendingPlaylistSubtuneSelection?.subtuneIndex,
        currentPlaybackSourceId,
        selectedFile?.absolutePath,
        subtuneCount
    ) {
        val pendingSelection = pendingPlaylistSubtuneSelection ?: return@LaunchedEffect
        val activeSourceId = currentPlaybackSourceId ?: selectedFile?.absolutePath ?: return@LaunchedEffect
        if (!samePath(pendingSelection.sourceId, activeSourceId)) return@LaunchedEffect
        if (subtuneCount <= 0) return@LaunchedEffect
        if (pendingSelection.subtuneIndex !in 0 until subtuneCount) {
            onPendingPlaylistSubtuneSelectionChanged(null)
            return@LaunchedEffect
        }
        if (currentSubtuneIndex != pendingSelection.subtuneIndex) {
            onSelectSubtune(pendingSelection.subtuneIndex)
        }
        onPendingPlaylistSubtuneSelectionChanged(null)
    }
}

@Composable
private fun AppNavigationBackHandlers(
    context: Context,
    currentView: MainView,
    isPlayerExpanded: Boolean,
    isPlayerSurfaceVisible: Boolean,
    showUrlOrPathDialog: Boolean,
    showMiniPlayerFocusHighlight: Boolean,
    pressBackTwiceToExit: Boolean,
    onRestoreMiniPlayerFocusOnCollapseChanged: (Boolean) -> Unit,
    onPlayerExpandedChanged: (Boolean) -> Unit,
    onCollapseDragInProgressChanged: (Boolean) -> Unit,
    onExpandedOverlaySettledVisibleChanged: (Boolean) -> Unit,
    popSettingsRoute: () -> Boolean,
    exitSettingsToReturnView: () -> Unit,
    onCurrentViewChanged: (MainView) -> Unit
) {
    BackHandler(enabled = isPlayerExpanded || currentView == MainView.Settings) {
        handleAppNavigationBackAction(
            isPlayerExpanded = isPlayerExpanded,
            currentView = currentView,
            onPlayerExpandedChanged = { expanded ->
                if (
                    isPlayerExpanded &&
                    !expanded &&
                    isPlayerSurfaceVisible &&
                    showMiniPlayerFocusHighlight
                ) {
                    onRestoreMiniPlayerFocusOnCollapseChanged(true)
                }
                onPlayerExpandedChanged(expanded)
                if (!expanded) {
                    onCollapseDragInProgressChanged(false)
                    onExpandedOverlaySettledVisibleChanged(false)
                }
            },
            popSettingsRoute = popSettingsRoute,
            exitSettingsToReturnView = exitSettingsToReturnView
        )
    }
    BackHandler(enabled = !isPlayerExpanded && currentView == MainView.Playlists) {
        onCurrentViewChanged(MainView.Home)
    }
    HomeExitBackHandler(
        context = context,
        currentView = currentView,
        isPlayerExpanded = isPlayerExpanded,
        showUrlOrPathDialog = showUrlOrPathDialog,
        pressBackTwiceToExit = pressBackTwiceToExit
    )
}

private fun openAudioEffectsDialogFromSettings(
    masterVolumeDb: Float,
    pluginVolumeDb: Float,
    songVolumeDb: Float,
    ignoreCoreVolumeForSong: Boolean,
    forceMono: Boolean,
    onTempMasterVolumeDbChanged: (Float) -> Unit,
    onTempPluginVolumeDbChanged: (Float) -> Unit,
    onTempSongVolumeDbChanged: (Float) -> Unit,
    onTempIgnoreCoreVolumeForSongChanged: (Boolean) -> Unit,
    onTempForceMonoChanged: (Boolean) -> Unit,
    onShowAudioEffectsDialogChanged: (Boolean) -> Unit
) {
    onTempMasterVolumeDbChanged(masterVolumeDb)
    onTempPluginVolumeDbChanged(pluginVolumeDb)
    onTempSongVolumeDbChanged(songVolumeDb)
    onTempIgnoreCoreVolumeForSongChanged(ignoreCoreVolumeForSong)
    onTempForceMonoChanged(forceMono)
    onShowAudioEffectsDialogChanged(true)
}



@Composable
private fun HomeExitBackHandler(
    context: Context,
    currentView: MainView,
    isPlayerExpanded: Boolean,
    showUrlOrPathDialog: Boolean,
    pressBackTwiceToExit: Boolean
) {
    val hostActivity = context as? Activity
    var lastHomeBackPressedAtMs by remember { mutableLongStateOf(0L) }

    BackHandler(
        enabled = pressBackTwiceToExit &&
            currentView == MainView.Home &&
            !isPlayerExpanded &&
            !showUrlOrPathDialog
    ) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastHomeBackPressedAtMs <= HOME_BACK_EXIT_TIMEOUT_MS) {
            hostActivity?.finish()
        } else {
            lastHomeBackPressedAtMs = now
            Toast.makeText(context, "Press back again to exit app", Toast.LENGTH_SHORT).show()
        }
    }
    LaunchedEffect(currentView) {
        if (currentView != MainView.Home) {
            lastHomeBackPressedAtMs = 0L
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
private fun AppNavigation(
    themeMode: ThemeMode,
    useMonet: Boolean,
    monetAvailable: Boolean,
    onThemeModeChanged: (ThemeMode) -> Unit,
    onUseMonetChanged: (Boolean) -> Unit,
    initialFileToOpen: File?,
    initialFileFromExternalIntent: Boolean
) {
    val seekUiBusyThresholdMs = 300L
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember(context) {
        context.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
    }
    val defaultScopeTextSizeSp = remember(context) { defaultChannelScopeTextSizeSp(context) }
    val volumeDatabase = remember(context) {
        VolumeDatabase.getInstance(context)
    }

    androidx.compose.runtime.LaunchedEffect(Unit) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            try { com.flopster101.siliconplayer.ui.visualization.gl.ProjectMPresetSets.preloadIndex(context) } catch (_: Throwable) {}
        }
    }

    // Audio effects state
    var masterVolumeDb by remember { mutableFloatStateOf(0f) }
    var pluginVolumeDb by remember { mutableFloatStateOf(0f) }
    var songVolumeDb by remember { mutableFloatStateOf(0f) }
    var ignoreCoreVolumeForSong by remember { mutableStateOf(false) }
    var forceMono by remember { mutableStateOf(false) }
    var showAudioEffectsDialog by remember { mutableStateOf(false) }

    // Temporary state for dialog (to support Cancel)
    var tempMasterVolumeDb by remember { mutableFloatStateOf(0f) }
    var tempPluginVolumeDb by remember { mutableFloatStateOf(0f) }
    var tempSongVolumeDb by remember { mutableFloatStateOf(0f) }
    var tempIgnoreCoreVolumeForSong by remember { mutableStateOf(false) }
    var tempForceMono by remember { mutableStateOf(false) }

    var currentView by remember { mutableStateOf(MainView.Home) }
    val focusManager = LocalFocusManager.current
    var browserFocusRestoreRequestToken by remember { mutableIntStateOf(0) }
    var showMiniPlayerFocusHighlight by remember { mutableStateOf(false) }
    val miniPlayerFocusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
    val mainContentFocusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
    var settingsRoute by remember { mutableStateOf(SettingsRoute.Root) }
    var settingsRouteHistory by remember { mutableStateOf<List<SettingsRoute>>(emptyList()) }
    var selectedPluginName by remember { mutableStateOf<String?>(null) }
    var settingsReturnView by remember { mutableStateOf(MainView.Home) }
    val corePlaybackSession = rememberCorePlaybackSession()
    var selectedFile by corePlaybackSession.localFile
    var lastStoppedFile by corePlaybackSession.stoppedFile
    var lastStoppedSourceId by corePlaybackSession.stoppedSourceId
    var duration by remember { mutableDoubleStateOf(0.0) }
    // Pass to overlays as a stable State reference so AppNavigation's body
    // does not subscribe to the playback poll.
    val positionState = remember { mutableDoubleStateOf(0.0) }
    var position by positionState
    var deferredPlaybackSeek by remember { mutableStateOf<DeferredPlaybackSeek?>(null) }
    var isPlaying by corePlaybackSession.playing
    var seekInProgress by remember { mutableStateOf(false) }
    var seekUiBusy by remember { mutableStateOf(false) }
    var playbackStartInProgress by corePlaybackSession.starting
    var seekStartedAtMs by remember { mutableLongStateOf(0L) }
    var seekRequestedAtMs by remember { mutableLongStateOf(0L) }
    var isPlayerExpanded by remember { mutableStateOf(false) }
    val playerTransition = remember { PlayerTransitionStateHolder() }
    playerTransition.DriveTapTransition(isPlayerExpanded = isPlayerExpanded)
    var isPlayerSurfaceVisible by remember { mutableStateOf(false) }
    var restoreMiniPlayerFocusOnCollapse by remember { mutableStateOf(false) }
    var preferredRepeatMode by remember {
        mutableStateOf(
            RepeatMode.fromStorage(
                prefs.getString(
                    AppPreferenceKeys.PREFERRED_REPEAT_MODE,
                    prefs.getString(
                        AppPreferenceKeys.SESSION_CURRENT_REPEAT_MODE,
                        RepeatMode.None.storageValue
                    )
                )
            )
        )
    }
    var persistRepeatMode by remember {
        mutableStateOf(
            prefs.getBoolean(AppPreferenceKeys.PERSIST_REPEAT_MODE, true)
        )
    }
    var activeRepeatMode by corePlaybackSession.repeatMode
    var metadataTitle by remember { mutableStateOf("") }
    var metadataArtist by remember { mutableStateOf("") }
    var metadataAlbum by remember { mutableStateOf("") }
    var metadataSampleRate by remember { mutableIntStateOf(0) }
    var metadataChannelCount by remember { mutableIntStateOf(0) }
    var metadataBitDepthLabel by remember { mutableStateOf("Unknown") }
    var subtuneCount by corePlaybackSession.subtuneCount
    var currentSubtuneIndex by corePlaybackSession.subtuneIndex
    var lastUsedCoreName by remember { mutableStateOf<String?>(null) }
    var subtuneEntries by remember { mutableStateOf<List<SubtuneEntry>>(emptyList()) }
    var showSubtuneSelectorDialog by remember { mutableStateOf(false) }
    var showPlaylistSelectorDialog by remember { mutableStateOf(false) }
    var repeatModeCapabilitiesFlags by remember { mutableIntStateOf(REPEAT_CAP_ALL) }
    var playbackCapabilitiesFlags by remember {
        mutableIntStateOf(
            PLAYBACK_CAP_SEEK or
                PLAYBACK_CAP_RELIABLE_DURATION or
                PLAYBACK_CAP_LIVE_REPEAT_MODE
        )
    }
    var artworkBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var artworkResolvedTrackKey by remember { mutableStateOf<String?>(null) }
    var artworkReloadToken by remember { mutableIntStateOf(0) }
    var visiblePlayableFiles by remember { mutableStateOf<List<File>>(emptyList()) }
    val browserNavigator = remember { BrowserNavigatorState() }
    var networkCurrentFolderId by remember { mutableStateOf<Long?>(null) }
    val storageDescriptors = remember(context) { detectStorageDescriptors(context) }
    val appScope = rememberCoroutineScope()

    var ffmpegCapabilities by remember { mutableIntStateOf(0) }
    var openMptCapabilities by remember { mutableIntStateOf(0) }
    var vgmPlayCapabilities by remember { mutableIntStateOf(0) }

    var recentFoldersLimit by remember {
        mutableIntStateOf(
            prefs.getInt(AppPreferenceKeys.RECENT_FOLDERS_LIMIT, RECENT_FOLDERS_LIMIT_DEFAULT)
                .coerceIn(1, RECENTS_LIMIT_MAX)
        )
    }
    var recentFilesLimit by remember {
        mutableIntStateOf(
            prefs.getInt(AppPreferenceKeys.RECENT_PLAYED_FILES_LIMIT, RECENT_FILES_LIMIT_DEFAULT)
                .coerceIn(1, RECENTS_LIMIT_MAX)
        )
    }
    var pressBackTwiceToExit by remember {
        mutableStateOf(
            prefs.getBoolean(
                AppPreferenceKeys.PRESS_BACK_TWICE_TO_EXIT,
                AppDefaults.Home.pressBackTwiceToExit
            )
        )
    }
    var recentFolders by remember {
        mutableStateOf(readRecentEntries(prefs, AppPreferenceKeys.RECENT_FOLDERS, recentFoldersLimit))
    }
    var recentPlayedFiles by remember {
        mutableStateOf(
            readRecentEntries(
                prefs,
                AppPreferenceKeys.RECENT_PLAYED_FILES,
                recentFilesLimit,
                prefs.getBoolean(AppPreferenceKeys.RECENTS_PER_SUBTUNE_ROWS, false)
            )
        )
    }
    var playlistLibraryState by remember {
        mutableStateOf(readPlaylistLibraryState(prefs))
    }
    var favoritesSortMode by remember {
        mutableStateOf(
            PlaylistEntrySortMode.fromStorage(
                prefs.getString(AppPreferenceKeys.FAVORITES_SORT_MODE, null)
            )
        )
    }
    var externalTrackInfoDialogRequestToken by remember { mutableIntStateOf(0) }
    var activePlaylist by corePlaybackSession.playlist
    var activePlaylistEntryId by corePlaybackSession.entryId
    val libraryDetail = rememberLibraryDetailState(context)
    val librarySurfaceState = remember { LibrarySurfaceState() }
    var activePlaylistShuffleActive by corePlaybackSession.shuffle
    var lastStoppedPlaylistResume by remember(corePlaybackSession) {
        corePlaybackSession.stoppedPlaylist<LastStoppedPlaylistResume?>(null) { resume ->
            resume?.let {
                JSONObject().put("playlist", JSONObject(writeStoredPlaylistToJson(it.playlist)))
                    .put("entryId", it.entryId)
            }
        }
    }
    var pendingPlaylistSubtuneSelection by remember(corePlaybackSession) {
        corePlaybackSession.pendingSubtune<PendingPlaylistSubtuneSelection?>(null) { pending ->
            pending?.let { JSONObject().put("sourceId", it.sourceId).put("subtuneIndex", it.subtuneIndex) }
        }
    }
    var networkNodes by remember {
        mutableStateOf(readNetworkNodes(prefs))
    }
    val onPlaylistLibraryStateChanged: (PlaylistLibraryState) -> Unit = { updated ->
        playlistLibraryState = updated
        writePlaylistLibraryState(prefs, updated)
    }
    val applyNetworkSourceMetadata: (String, String?, String?) -> Unit = { sourceId, title, artist ->
        val updated = mergeNetworkSourceMetadata(
            nodes = networkNodes,
            sourceId = sourceId,
            title = title,
            artist = artist
        )
        if (updated != networkNodes) {
            networkNodes = updated
            writeNetworkNodes(prefs, updated)
        }
    }
    val rememberNetworkSmbCredentials: (Long?, String, String?, String?) -> Unit = { sourceNodeId, _, username, password ->
        sourceNodeId
            ?.let { id -> networkNodes.firstOrNull { it.id == id } }
            ?.let(::resolveNetworkNodeSmbSpec)
            ?.let { spec ->
                NetworkCredentialStore.remember(spec, username, password)
            }
    }
    val rememberNetworkHttpCredentials: (Long?, String, String?, String?) -> Unit = { sourceNodeId, _, username, password ->
        sourceNodeId
            ?.let { id -> networkNodes.firstOrNull { it.id == id } }
            ?.let(::resolveNetworkNodeHttpSpec)
            ?.let { spec ->
                NetworkCredentialStore.remember(spec, username, password)
            }
    }
    AppNavigationStartupEffects(
        prefs = prefs,
        defaultScopeTextSizeSp = defaultScopeTextSizeSp,
        recentFoldersLimit = recentFoldersLimit,
        recentFilesLimit = recentFilesLimit,
        recentFolders = recentFolders,
        recentPlayedFiles = recentPlayedFiles,
        onFfmpegCapabilitiesChanged = { ffmpegCapabilities = it },
        onOpenMptCapabilitiesChanged = { openMptCapabilities = it },
        onVgmPlayCapabilitiesChanged = { vgmPlayCapabilities = it },
        onMasterVolumeDbChanged = { masterVolumeDb = it },
        onPluginVolumeDbChanged = { pluginVolumeDb = it },
        onForceMonoChanged = { forceMono = it },
        onRecentFoldersLimitChanged = { recentFoldersLimit = it },
        onRecentFilesLimitChanged = { recentFilesLimit = it },
        onRecentFoldersChanged = { recentFolders = it },
        onRecentPlayedFilesChanged = { recentPlayedFiles = it }
    )
    var autoPlayOnTrackSelect by remember {
        mutableStateOf(
            prefs.getBoolean(AppPreferenceKeys.AUTO_PLAY_ON_TRACK_SELECT, true)
        )
    }
    var openPlayerOnTrackSelect by remember {
        mutableStateOf(
            prefs.getBoolean(AppPreferenceKeys.OPEN_PLAYER_ON_TRACK_SELECT, true)
        )
    }
    var autoPlayNextTrackOnEnd by remember {
        mutableStateOf(
            prefs.getBoolean(AppPreferenceKeys.AUTO_PLAY_NEXT_TRACK_ON_END, true)
        )
    }
    var preloadNextCachedRemoteTrack by remember {
        mutableStateOf(
            prefs.getBoolean(
                AppPreferenceKeys.PRELOAD_NEXT_CACHED_REMOTE_TRACK,
                AppDefaults.Player.preloadNextCachedRemoteTrack
            )
        )
    }
    var playlistWrapNavigation by remember {
        mutableStateOf(
            prefs.getBoolean(AppPreferenceKeys.PLAYLIST_WRAP_NAVIGATION, true)
        )
    }
    var previousRestartsAfterThreshold by remember {
        mutableStateOf(
            prefs.getBoolean(AppPreferenceKeys.PREVIOUS_RESTART_AFTER_THRESHOLD, true)
        )
    }
    var fadePauseResume by remember {
        mutableStateOf(
            prefs.getBoolean(AppPreferenceKeys.FADE_PAUSE_RESUME, AppDefaults.Player.fadePauseResume)
        )
    }
    val startEngineWithPauseResumeFade = remember(fadePauseResume) {
        {
            val currentPositionSeconds = position
            val shouldFade = fadePauseResume && currentPositionSeconds > 0.05
            if (!shouldFade) {
                NativeBridge.startEngine()
            } else {
                NativeBridge.startEngineWithPauseResumeFade()
            }
        }
    }
    val pauseEngineWithPauseResumeFade = remember(fadePauseResume) {
        { onPaused: () -> Unit ->
            val currentPositionSeconds = position
            val shouldFade = fadePauseResume && currentPositionSeconds > 0.05
            if (!shouldFade) {
                NativeBridge.stopEngine()
                onPaused()
            } else {
                NativeBridge.stopEngineWithPauseResumeFade()
                // Keep UI responsive and update state immediately; native fade completes asynchronously.
                onPaused()
            }
        }
    }
    var rememberBrowserLocation by remember {
        mutableStateOf(
            prefs.getBoolean(AppPreferenceKeys.REMEMBER_BROWSER_LOCATION, true)
        )
    }
    var showParentDirectoryEntry by remember {
        mutableStateOf(
            prefs.getBoolean(
                AppPreferenceKeys.BROWSER_SHOW_PARENT_DIRECTORY_ENTRY,
                AppDefaults.Browser.showParentDirectoryEntry
            )
        )
    }
    var showFileIconChipBackground by remember {
        mutableStateOf(
            prefs.getBoolean(
                AppPreferenceKeys.BROWSER_SHOW_FILE_ICON_CHIP_BACKGROUND,
                AppDefaults.Browser.showFileIconChipBackground
            )
        )
    }
    var sortArchivesBeforeFiles by remember {
        mutableStateOf(
            prefs.getBoolean(AppPreferenceKeys.BROWSER_SORT_ARCHIVES_BEFORE_FILES, false)
        )
    }
    var browserNameSortMode by remember {
        mutableStateOf(
            BrowserNameSortMode.fromStorage(
                prefs.getString(
                    AppPreferenceKeys.BROWSER_NAME_SORT_MODE,
                    AppDefaults.Browser.nameSortMode.storageValue
                )
            )
        )
    }
    val persistedRememberedBrowserState = remember {
        readRememberedBrowserLaunchState(prefs)
    }
    var lastBrowserLocationId by remember {
        mutableStateOf(persistedRememberedBrowserState.locationId)
    }
    var lastBrowserDirectoryPath by remember {
        mutableStateOf(persistedRememberedBrowserState.directoryPath)
    }
    var keepScreenOn by remember {
        mutableStateOf(
            prefs.getBoolean(AppPreferenceKeys.KEEP_SCREEN_ON, AppDefaults.Player.keepScreenOn)
        )
    }
    var visualizationKeepScreenOn by remember {
        mutableStateOf(
            prefs.getBoolean(AppPreferenceKeys.VISUALIZATION_KEEP_SCREEN_ON, AppDefaults.Visualization.keepScreenOn)
        )
    }
    var decoderIconHintsVersion by remember { mutableIntStateOf(0) }

    androidx.compose.runtime.DisposableEffect(prefs) {
        val listener = com.flopster101.siliconplayer.platform.AppPreferences.OnChangeListener { _, key ->
            if (key == AppPreferenceKeys.VISUALIZATION_KEEP_SCREEN_ON) {
                visualizationKeepScreenOn = prefs.getBoolean(key, AppDefaults.Visualization.keepScreenOn)
            } else if (key == AppPreferenceKeys.PLAYLIST_LIBRARY_JSON) {
                val updated = readPlaylistLibraryState(prefs)
                if (updated != playlistLibraryState) {
                    playlistLibraryState = updated
                }
            } else if (key != null && key.startsWith("decoder_") && key.endsWith("_priority")) {
                // Reorders move extension winners; refresh the icon hints.
                decoderIconHintsVersion++
            }
        }
        prefs.addListener(listener)
        onDispose { prefs.removeListener(listener) }
    }
    var playerArtworkCornerRadiusDp by remember {
        mutableIntStateOf(
            prefs.getInt(
                AppPreferenceKeys.PLAYER_ARTWORK_CORNER_RADIUS_DP,
                AppDefaults.Player.artworkCornerRadiusDp
            ).coerceIn(0, 48)
        )
    }
    var audioFocusInterrupt by remember {
        mutableStateOf(
            prefs.getBoolean(AppPreferenceKeys.AUDIO_FOCUS_INTERRUPT, true)
        )
    }
    var showAudioOutputRouteChip by remember {
        mutableStateOf(
            prefs.getBoolean(
                AppPreferenceKeys.PLAYER_SHOW_AUDIO_OUTPUT_CHIP,
                AppDefaults.Player.showAudioOutputRouteChip
            )
        )
    }
    var canvasTapToSeekSeconds by remember {
        mutableIntStateOf(
            prefs.getInt(
                AppPreferenceKeys.CANVAS_TAP_TO_SEEK_SECONDS,
                AppDefaults.Player.canvasTapToSeekSeconds
            ).coerceAtLeast(0)
        )
    }
    var audioDucking by remember {
        mutableStateOf(
            prefs.getBoolean(AppPreferenceKeys.AUDIO_DUCKING, true)
        )
    }
    var filenameDisplayMode by remember {
        mutableStateOf(
            FilenameDisplayMode.fromStorage(
                prefs.getString(
                    AppPreferenceKeys.FILENAME_DISPLAY_MODE,
                    AppDefaults.Player.filenameDisplayMode.storageValue
                )
            )
        )
    }
    var filenameOnlyWhenTitleMissing by remember {
        mutableStateOf(
            prefs.getBoolean(AppPreferenceKeys.FILENAME_ONLY_WHEN_TITLE_MISSING, false)
        )
    }
    var unknownTrackDurationSeconds by remember {
        mutableIntStateOf(
            prefs.getInt(
                AppPreferenceKeys.UNKNOWN_TRACK_DURATION_SECONDS,
                GmeDefaults.unknownDurationSeconds
            ).coerceIn(1, 86400)
        )
    }
    var endFadeApplyToAllTracks by remember {
        mutableStateOf(
            prefs.getBoolean(
                AppPreferenceKeys.END_FADE_APPLY_TO_ALL_TRACKS,
                AppDefaults.Player.endFadeApplyToAllTracks
            )
        )
    }
    var endFadeDurationMs by remember {
        mutableIntStateOf(
            prefs.getInt(
                AppPreferenceKeys.END_FADE_DURATION_MS,
                AppDefaults.Player.endFadeDurationMs
            ).coerceIn(100, 120000)
        )
    }
    var endFadeCurve by remember {
        mutableStateOf(
            EndFadeCurve.fromStorage(
                prefs.getString(
                    AppPreferenceKeys.END_FADE_CURVE,
                    AppDefaults.Player.endFadeCurve.storageValue
                )
            )
        )
    }
    var visualizationPerformanceMode by remember {
        mutableStateOf(
            VisualizationPerformanceMode.fromStorage(
                prefs.getString(
                    AppPreferenceKeys.VISUALIZATION_PERFORMANCE_MODE,
                    AppDefaults.Visualization.performanceMode.storageValue
                )
            )
        )
    }
    var visualizationShowDebugInfo by remember {
        mutableStateOf(AppDefaults.Visualization.showDebugInfo)
    }
    var visualizationBarCount by remember {
        mutableIntStateOf(
            prefs.getInt(
                AppPreferenceKeys.VISUALIZATION_BAR_COUNT,
                AppDefaults.Visualization.Bars.count
            ).coerceIn(AppDefaults.Visualization.Bars.countRange.first, AppDefaults.Visualization.Bars.countRange.last)
        )
    }
    var visualizationBarSmoothingPercent by remember {
        mutableIntStateOf(
            prefs.getInt(
                AppPreferenceKeys.VISUALIZATION_BAR_SMOOTHING_PERCENT,
                AppDefaults.Visualization.Bars.smoothingPercent
            ).coerceIn(
                AppDefaults.Visualization.Bars.smoothingRange.first,
                AppDefaults.Visualization.Bars.smoothingRange.last
            )
        )
    }
    var visualizationBarRoundnessDp by remember {
        mutableIntStateOf(
            prefs.getInt(
                AppPreferenceKeys.VISUALIZATION_BAR_ROUNDNESS_DP,
                AppDefaults.Visualization.Bars.roundnessDp
            ).coerceIn(
                AppDefaults.Visualization.Bars.roundnessRange.first,
                AppDefaults.Visualization.Bars.roundnessRange.last
            )
        )
    }
    var visualizationBarOverlayArtwork by remember {
        mutableStateOf(
            prefs.getBoolean(
                AppPreferenceKeys.VISUALIZATION_BAR_OVERLAY_ARTWORK,
                AppDefaults.Visualization.Bars.overlayArtwork
            )
        )
    }
    var visualizationBarUseThemeColor by remember {
        mutableStateOf(
            prefs.getBoolean(
                AppPreferenceKeys.VISUALIZATION_BAR_USE_THEME_COLOR,
                AppDefaults.Visualization.Bars.useThemeColor
            )
        )
    }
    var visualizationBarRenderBackend by remember {
        mutableStateOf(
            VisualizationRenderBackend.fromStorage(
                prefs.getString(
                    AppPreferenceKeys.VISUALIZATION_BAR_RENDER_BACKEND,
                    AppDefaults.Visualization.Bars.renderBackend.storageValue
                ),
                AppDefaults.Visualization.Bars.renderBackend
            )
        )
    }
    var visualizationOscStereo by remember {
        mutableStateOf(
            prefs.getBoolean(
                AppPreferenceKeys.VISUALIZATION_OSC_STEREO,
                AppDefaults.Visualization.Oscilloscope.stereo
            )
        )
    }
    var visualizationVuAnchor by remember {
        mutableStateOf(
            VisualizationVuAnchor.fromStorage(
                prefs.getString(
                    AppPreferenceKeys.VISUALIZATION_VU_ANCHOR,
                    AppDefaults.Visualization.Vu.anchor.storageValue
                )
            )
        )
    }
    var visualizationVuUseThemeColor by remember {
        mutableStateOf(
            prefs.getBoolean(
                AppPreferenceKeys.VISUALIZATION_VU_USE_THEME_COLOR,
                AppDefaults.Visualization.Vu.useThemeColor
            )
        )
    }
    var visualizationVuSmoothingPercent by remember {
        mutableIntStateOf(
            prefs.getInt(
                AppPreferenceKeys.VISUALIZATION_VU_SMOOTHING_PERCENT,
                AppDefaults.Visualization.Vu.smoothingPercent
            ).coerceIn(
                AppDefaults.Visualization.Vu.smoothingRange.first,
                AppDefaults.Visualization.Vu.smoothingRange.last
            )
        )
    }
    var visualizationVuRenderBackend by remember {
        mutableStateOf(
            VisualizationRenderBackend.fromStorage(
                prefs.getString(
                    AppPreferenceKeys.VISUALIZATION_VU_RENDER_BACKEND,
                    AppDefaults.Visualization.Vu.renderBackend.storageValue
                ),
                AppDefaults.Visualization.Vu.renderBackend
            )
        )
    }

    val settingsStates = rememberAppNavigationSettingsStates(prefs, corePlaybackSession)
    androidx.compose.runtime.DisposableEffect(prefs) {
        val listener = com.flopster101.siliconplayer.platform.AppPreferences.OnChangeListener { _, key ->
            if (key == AppPreferenceKeys.AUDIO_SPATIALIZER_CONFIG) {
                val config = readSpatializerConfig(
                    com.flopster101.siliconplayer.platform.AndroidAppPreferences(prefs)
                )
                settingsStates.spatializerConfig.value = config
                applySpatializerConfigToNative(config)
            }
        }
        prefs.addListener(listener)
        onDispose { prefs.removeListener(listener) }
    }


























    var currentPlaybackRequestUrl by remember(corePlaybackSession) {
        corePlaybackSession.requestUrl.apply {
            value = prefs.getString(AppPreferenceKeys.SESSION_CURRENT_REQUEST_URL, null)
        }
    }
    fun persistSessionRemotePlayableSourceIds(sourceIds: List<String>) {
        val normalized = sourceIds
            .mapNotNull { it.trim().takeIf { trimmed -> trimmed.isNotBlank() } }
            .distinct()
        if (normalized.isEmpty()) {
            prefs.edit().remove(AppPreferenceKeys.SESSION_REMOTE_PLAYABLE_SOURCE_IDS_JSON).apply()
            return
        }
        val json = JSONArray().apply {
            normalized.forEach { put(it) }
        }.toString()
        prefs.edit()
            .putString(AppPreferenceKeys.SESSION_REMOTE_PLAYABLE_SOURCE_IDS_JSON, json)
            .apply()
    }
    fun readSessionRemotePlayableSourceIds(): List<String> {
        val raw = prefs.getString(AppPreferenceKeys.SESSION_REMOTE_PLAYABLE_SOURCE_IDS_JSON, null)
            ?.trim()
            .takeUnless { it.isNullOrBlank() }
            ?: return emptyList()
        return try {
            val json = JSONArray(raw)
            buildList {
                repeat(json.length()) { index ->
                    json.optString(index)
                        ?.trim()
                        ?.takeIf { it.isNotBlank() }
                        ?.let(::add)
                }
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }
    fun updateCurrentPlaybackSource(sourceId: String?) {
        val preserveRequestUrl =
            !sourceId.isNullOrBlank() &&
                !currentPlaybackRequestUrl.isNullOrBlank() &&
                samePath(sourceId, currentPlaybackRequestUrl)
        settingsStates.currentPlaybackSourceId.value = sourceId
        if (!preserveRequestUrl) {
            currentPlaybackRequestUrl = null
        }
    }
    val currentTrackPathOrUrl = settingsStates.currentPlaybackSourceId.value ?: selectedFile?.absolutePath
    val pendingPlaylistEntry = resolvePendingPlaylistEntry(
        activePlaylist = activePlaylist,
        pendingPlaylistSubtuneSelection = pendingPlaylistSubtuneSelection
    )
    val activePlaylistMetadataEntry = resolveActivePlaylistMetadataEntry(
        activePlaylist = activePlaylist,
        activePlaylistEntryId = activePlaylistEntryId,
        activeSourceId = currentTrackPathOrUrl,
        currentSubtuneIndex = currentSubtuneIndex
    ) ?: pendingPlaylistEntry
    val currentFavoriteEntry = resolveFavoriteEntryForPlayback(
        playlistLibraryState = playlistLibraryState,
        activeSourceId = currentTrackPathOrUrl,
        currentSubtuneIndex = currentSubtuneIndex
    )
    val isCurrentTrackFavorited = currentFavoriteEntry != null
    val currentPlaylistNavigationEntryId = remember(
        activePlaylist, activePlaylistEntryId, pendingPlaylistSubtuneSelection, currentTrackPathOrUrl, currentSubtuneIndex
    ) {
        corePlaybackSession.navigationEntry(currentTrackPathOrUrl, currentSubtuneIndex)
    }
    LaunchedEffect(
        activePlaylist,
        currentPlaylistNavigationEntryId,
        activePlaylistShuffleActive,
        currentTrackPathOrUrl
    ) {
        val sourceId = currentTrackPathOrUrl?.trim().takeUnless { it.isNullOrBlank() }
        val playlist = activePlaylist
        val entryId = currentPlaylistNavigationEntryId?.trim().takeUnless { it.isNullOrBlank() }
        if (
            sourceId != null &&
            playlist != null &&
            entryId != null &&
            playlist.entries.any { it.id == entryId }
        ) {
            prefs.edit()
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
                .apply()
        } else if (
            sourceId != null ||
                playlist != null ||
                entryId != null
        ) {
            prefs.edit()
                .remove(AppPreferenceKeys.SESSION_RESUME_ACTIVE_PLAYLIST_SOURCE_ID)
                .remove(AppPreferenceKeys.SESSION_RESUME_ACTIVE_PLAYLIST_JSON)
                .remove(AppPreferenceKeys.SESSION_RESUME_ACTIVE_PLAYLIST_ENTRY_ID)
                .remove(AppPreferenceKeys.SESSION_RESUME_ACTIVE_PLAYLIST_SHUFFLE_ACTIVE)
                .apply()
        }
    }
    fun currentEffectiveEntry(): PlaylistTrackEntry? {
        return resolveActivePlaylistMetadataEntry(
            activePlaylist = activePlaylist,
            activePlaylistEntryId = activePlaylistEntryId,
            activeSourceId = settingsStates.currentPlaybackSourceId.value ?: selectedFile?.absolutePath,
            currentSubtuneIndex = currentSubtuneIndex
        ) ?: pendingPlaylistEntry
    }
    fun currentEffectiveTitle(): String {
        return effectiveTrackMetadata(currentEffectiveEntry(), metadataTitle, metadataArtist, metadataAlbum).title
    }
    fun currentEffectiveArtist(): String {
        return effectiveTrackMetadata(currentEffectiveEntry(), metadataTitle, metadataArtist, metadataAlbum).artist
    }
    fun currentEffectiveAlbum(): String {
        return effectiveTrackMetadata(currentEffectiveEntry(), metadataTitle, metadataArtist, metadataAlbum).album
    }
    fun currentEffectiveDuration(): Double {
        val entry = resolveActivePlaylistMetadataEntry(
            activePlaylist = activePlaylist,
            activePlaylistEntryId = activePlaylistEntryId,
            activeSourceId = settingsStates.currentPlaybackSourceId.value ?: selectedFile?.absolutePath,
            currentSubtuneIndex = currentSubtuneIndex
        ) ?: pendingPlaylistEntry
        return entry?.durationSecondsOverride?.takeIf { it.isFinite() && it > 0.0 } ?: duration
    }
    val effectiveMetadataTitle = currentEffectiveTitle()
    val effectiveMetadataArtist = currentEffectiveArtist()
    val effectiveMetadataAlbum = currentEffectiveAlbum()
    val playlistDurationOverride = playlistEntryDurationOverride(activePlaylistMetadataEntry)
    val effectiveDuration = currentEffectiveDuration()
    val pinnedPlaylistSubtune = isPlaylistSubtunePinned(activePlaylistMetadataEntry)
    val titleSubtuneCount = subtuneCount
    val titleCurrentSubtuneIndex = currentSubtuneIndex
    val subtuneTitleClickable = !pinnedPlaylistSubtune && subtuneCount > 1
    val transportSubtuneCount = pinnedTransportSubtuneCount(subtuneCount, pinnedPlaylistSubtune)
    val transportCurrentSubtuneIndex = pinnedTransportSubtuneIndex(currentSubtuneIndex, pinnedPlaylistSubtune)
    val activePlaylistBrowserFile = playingPlaylistBrowserFile(activePlaylist, activePlaylistMetadataEntry)
    val activePlaylistInfo = activePlaylist.takeIf { activePlaylistMetadataEntry != null }
    val trackInfoPlaylistTitle = activePlaylistInfo
        ?.title
        ?.trim()
        ?.ifBlank { "Playlist" }
    val trackInfoPlaylistFormatLabel = activePlaylistInfo?.format?.label
    val trackInfoPlaylistTrackCount = activePlaylistInfo?.entries?.size ?: 0
    val trackInfoPlaylistPathOrUrl = activePlaylistInfo
        ?.takeIf { it.format != PlaylistStoredFormat.Internal }
        ?.sourceIdHint
        ?.trim()
        ?.takeIf { it.isNotBlank() }
    val usesSelfContainedPlaylistQueue = activePlaylistMetadataEntry != null && (
        activePlaylist?.format == PlaylistStoredFormat.Internal ||
            (activePlaylist?.entries?.size ?: 0) > 1 ||
            activePlaylistBrowserFile == null
    )
    val effectivePlaybackCapabilitiesFlags =
        if (playlistDurationOverride != null) {
            playbackCapabilitiesFlags or PLAYBACK_CAP_RELIABLE_DURATION
        } else {
            playbackCapabilitiesFlags
        }
    val displayTrackPathOrUrl = remember(currentTrackPathOrUrl, networkNodes) {
        formatSourceIdForDisplay(currentTrackPathOrUrl, networkNodes)
    }
    val displayTrackInfoPlaylistPathOrUrl = remember(trackInfoPlaylistPathOrUrl, networkNodes) {
        trackInfoPlaylistPathOrUrl?.let { formatSourceIdForDisplay(it, networkNodes) }
    }
    val playbackSourceLabel = remember(selectedFile, settingsStates.currentPlaybackSourceId.value, networkNodes) {
        resolvePlaybackSourceLabel(selectedFile, settingsStates.currentPlaybackSourceId.value, networkNodes)
    }

    LaunchedEffect(
        isPlaying,
        currentTrackPathOrUrl,
        currentSubtuneIndex,
        effectiveMetadataTitle,
        effectiveMetadataArtist,
        effectiveMetadataAlbum,
        effectiveDuration,
        artworkBitmap
    ) {
        if (!isPlaying) return@LaunchedEffect
        val sourceId = currentTrackPathOrUrl ?: return@LaunchedEffect
        val resolvedArtist = effectiveMetadataArtist.trim().ifBlank {
            currentFavoriteEntry?.artist?.trim()?.takeUnless { it.isBlank() } ?: "Unknown artist"
        }
        val artworkCacheKey = withContext(Dispatchers.IO) {
            val currentBitmap = artworkBitmap?.asAndroidBitmap()
            if (currentBitmap != null && !currentBitmap.isRecycled) {
                saveBitmapToRecentArtworkCache(
                    context = context,
                    sourceId = sourceId,
                    bitmap = currentBitmap,
                    recycleSource = false
                )
            } else {
                ensureRecentArtworkThumbnailCached(
                    context = context,
                    sourceId = sourceId,
                    requestUrlHint = currentPlaybackRequestUrl
                )
            }
        }
        val isDurationReliable = hasReliableDuration(playbackCapabilitiesFlags)
        val updatedState = mergeTrackPlaybackMetadata(
            state = playlistLibraryState,
            activeSourceId = sourceId,
            currentSubtuneIndex = currentSubtuneIndex,
            title = effectiveMetadataTitle,
            artist = resolvedArtist,
            album = effectiveMetadataAlbum,
            artworkThumbnailCacheKey = artworkCacheKey,
            durationSecondsOverride = effectiveDuration.takeIf { isDurationReliable && it.isFinite() && it > 0.0 },
            clearDurationIfUnreliable = !isDurationReliable,
            requestUrlHint = currentPlaybackRequestUrl
        )
        if (updatedState != playlistLibraryState) {
            onPlaylistLibraryStateChanged(updatedState)
        }
    }

    // Get supported extensions from JNI
    val supportedExtensions = remember { NativeBridge.getSupportedExtensions().toSet() }
    val repository = remember(supportedExtensions, sortArchivesBeforeFiles, browserNameSortMode) {
        com.flopster101.siliconplayer.data.FileRepository(
            supportedExtensions = supportedExtensions,
            prefs = prefs,
            sortArchivesBeforeFiles = sortArchivesBeforeFiles,
            nameSortMode = browserNameSortMode
        )
    }
    val decoderExtensionArtworkHints by produceState<Map<String, DecoderArtworkHint>>(
        initialValue = emptyMap(),
        key1 = decoderIconHintsVersion
    ) {
        value = withContext(Dispatchers.Default) {
            buildDecoderExtensionArtworkHintMap()
        }
    }

    // Handle pending file from intent
    var pendingFileToOpen by remember { mutableStateOf<File?>(initialFileToOpen) }
    var pendingFileFromExternalIntent by remember { mutableStateOf(initialFileFromExternalIntent) }

    val exportedPlaybackFile = com.flopster101.siliconplayer.export.AudioExportPlaybackRequests.pendingFile
    LaunchedEffect(exportedPlaybackFile) {
        if (exportedPlaybackFile != null) {
            com.flopster101.siliconplayer.export.AudioExportPlaybackRequests.consume()
            pendingFileFromExternalIntent = false
            pendingFileToOpen = exportedPlaybackFile
        }
    }

    val loadSongVolumeForFile = buildLoadSongVolumeForFileDelegate(
        volumeDatabase = volumeDatabase,
        onSongVolumeDbChanged = { songVolumeDb = it },
        onSongGainChanged = { NativeBridge.setSongGain(it) },
        onIgnoreCoreVolumeForSongChanged = { ignoreCoreVolumeForSong = it }
    )

    val isLocalPlayableFile = buildIsLocalPlayableFileDelegate()

    val refreshCachedSourceFiles = buildRefreshCachedSourceFilesDelegate(
        appScope = appScope,
        cacheRoot = File(context.cacheDir, REMOTE_SOURCE_CACHE_DIR),
        onCachedSourceFilesChanged = { settingsStates.cachedSourceFiles.value = it }
    )

    val refreshStreamingCachedSourceFiles = buildRefreshCachedSourceFilesDelegate(
        appScope = appScope,
        cacheRoot = File(context.cacheDir, PROGRESSIVE_REMOTE_SOURCE_CACHE_DIR),
        onCachedSourceFilesChanged = { settingsStates.streamingCachedSourceFiles.value = it }
    )

    val cacheExportDirectoryLauncher = rememberCacheExportDirectoryLauncher(
        context = context,
        appScope = appScope,
        pendingPathsProvider = { settingsStates.pendingCacheExportPaths.value },
        onClearPendingPaths = { settingsStates.pendingCacheExportPaths.value = emptyList() }
    )

    var decoderNotice by remember { mutableStateOf<Pair<String, String>?>(null) }

    AppNavigationPendingOpenEffects(
        currentView = currentView,
        settingsRoute = settingsRoute,
        pendingFileToOpen = pendingFileToOpen,
        pendingFileFromExternalIntent = pendingFileFromExternalIntent,
        autoPlayOnTrackSelect = autoPlayOnTrackSelect,
        openPlayerOnTrackSelect = openPlayerOnTrackSelect,
        supportedExtensions = supportedExtensions,
        onRefreshCachedSourceFiles = refreshCachedSourceFiles,
        onRefreshStreamingCachedSourceFiles = refreshStreamingCachedSourceFiles,
        onSelectedFileChanged = { selectedFile = it },
        onLoadSongVolumeForFile = loadSongVolumeForFile,
        onApplyRepeatModeToNative = { applyRepeatModeToNative(activeRepeatMode) },
        onStartEngine = { NativeBridge.startEngine() },
        onIsPlayingChanged = { isPlaying = it },
        onIsPlayerExpandedChanged = { isPlayerExpanded = it },
        onIsPlayerSurfaceVisibleChanged = { isPlayerSurfaceVisible = it },
        onVisiblePlayableFilesChanged = { visiblePlayableFiles = it },
        onPendingFileToOpenChanged = { pendingFileToOpen = it },
        onPendingFileFromExternalIntentChanged = { pendingFileFromExternalIntent = it },
        loadPlayableSiblingFiles = { file ->
            loadPlayableSiblingFilesForExternalIntent(repository = repository, file = file)
        }
    )

    val storagePermissionState = rememberStoragePermissionState(context)

    val runtimeDelegates = buildAppNavigationRuntimeDelegates(
        context = context,
        prefs = prefs,
        appScope = appScope,
        recentFoldersProvider = { recentFolders },
        recentFoldersLimitProvider = { recentFoldersLimit },
        onRecentFoldersChanged = { recentFolders = it },
        recentPlayedFilesProvider = { recentPlayedFiles },
        recentFilesLimitProvider = { recentFilesLimit },
        onRecentPlayedChanged = { recentPlayedFiles = it },
        selectedFileProvider = { selectedFile },
        currentPlaybackSourceIdProvider = { settingsStates.currentPlaybackSourceId.value },
        currentPlaybackRequestUrlProvider = { currentPlaybackRequestUrl },
        metadataTitleProvider = { currentEffectiveTitle() },
        metadataArtistProvider = { currentEffectiveArtist() },
        durationProvider = { currentEffectiveDuration() },
        positionProvider = { position },
        isPlayingProvider = { isPlaying },
        subtuneCountProvider = { subtuneCount },
        onSubtuneCountChanged = { subtuneCount = it },
        onCurrentSubtuneIndexChanged = { currentSubtuneIndex = it },
        onSubtuneEntriesChanged = { subtuneEntries = it },
        onShowSubtuneSelectorDialogChanged = { showSubtuneSelectorDialog = it },
        preferredRepeatModeProvider = { preferredRepeatMode },
        activeRepeatModeProvider = { activeRepeatMode },
        repeatModeCapabilitiesFlagsProvider = { repeatModeCapabilitiesFlags },
        playbackCapabilitiesFlagsProvider = { playbackCapabilitiesFlags },
        seekInProgressProvider = { seekInProgress },
        onPreferredRepeatModeChanged = { preferredRepeatMode = it },
        onActiveRepeatModeChanged = { activeRepeatMode = it },
        applyRepeatModeToNative = { mode -> applyRepeatModeToNative(mode) }
    )
    fun currentExternalPlaylistRecentOverride(): ExternalPlaylistRecentOverride? {
        val playlist = activePlaylist ?: return null
        val locationId = playlist.sourceIdHint
            ?.let(::resolvePlaylistEntryLocalFile)
            ?.takeIf { it.exists() && it.isFile && isSupportedPlaylistFile(it) }
            ?.let { lastBrowserLocationId }
        return externalPlaylistRecentOverride(playlist, activePlaylistEntryId, locationId)
    }

    val addRecentPlayedTrackFromPlaybackContext: (String, String?, String?, String?) -> Unit =
        { path, locationId, title, artist ->
            val playlistOverride = currentExternalPlaylistRecentOverride()
            if (playlistOverride != null) {
                val updatedRecentPlayed = buildUpdatedRecentPlayedTracks(
                    current = recentPlayedFiles,
                    newPath = playlistOverride.playlistPath,
                    locationId = playlistOverride.locationId ?: locationId,
                    title = null,
                    artist = null,
                    decoderName = lastUsedCoreName?.trim()?.takeIf { it.isNotEmpty() },
                    isPlaylist = true,
                    playlistSourceHint = playlistOverride.sourceHint,
                    perSubtuneRows = prefs.getBoolean(AppPreferenceKeys.RECENTS_PER_SUBTUNE_ROWS, false),
                    limit = recentFilesLimit
                )
                    .filterNot { entry ->
                        !entry.isPlaylist &&
                            playlistOverride.referencedSources.any { referenced -> samePath(entry.path, referenced) }
                    }
                recentPlayedFiles = updatedRecentPlayed
                writeRecentEntries(
                    prefs,
                    AppPreferenceKeys.RECENT_PLAYED_FILES,
                    updatedRecentPlayed,
                    recentFilesLimit,
                    prefs.getBoolean(AppPreferenceKeys.RECENTS_PER_SUBTUNE_ROWS, false)
                )
            } else {
                runtimeDelegates.addRecentPlayedTrack(
                    path,
                    locationId,
                    title,
                    artist,
                    false,
                    null
                )
            }
        }
    val scheduleRecentTrackMetadataRefreshFromPlaybackContext: (String, String?) -> Unit =
        { sourceId, locationId ->
            if (currentExternalPlaylistRecentOverride() == null) {
                runtimeDelegates.scheduleRecentTrackMetadataRefresh(sourceId, locationId)
            }
        }

    LaunchedEffect(recentPlayedFiles, recentFilesLimit) {
        runtimeDelegates.scheduleRecentPlayedMetadataBackfill()
    }

    LaunchedEffect(
        settingsStates.currentPlaybackSourceId.value,
        selectedFile?.absolutePath,
        metadataTitle,
        metadataArtist,
        lastBrowserLocationId,
        isPlaying,
        subtuneCount,
        currentSubtuneIndex
    ) {
        if (!isPlaying) return@LaunchedEffect
        val sourceId = settingsStates.currentPlaybackSourceId.value ?: selectedFile?.absolutePath ?: return@LaunchedEffect
        val normalizedTitle = metadataTitle.trim()
        val normalizedArtist = metadataArtist.trim()
        val decoderName = lastUsedCoreName?.trim()?.takeIf { it.isNotEmpty() }
        val playlistOverride = currentExternalPlaylistRecentOverride()
        val recentEntryPath = playlistOverride?.playlistPath ?: sourceId
        val recentEntryLocationId = if (playlistOverride != null) {
            playlistOverride.locationId
        } else if (isLocalPlayableFile(selectedFile)) {
            lastBrowserLocationId
        } else {
            null
        }
        var updatedRecentPlayed = buildUpdatedRecentPlayedTracks(
            current = recentPlayedFiles,
            newPath = recentEntryPath,
            locationId = recentEntryLocationId,
            title = if (playlistOverride != null) null else normalizedTitle,
            artist = if (playlistOverride != null) null else normalizedArtist,
            decoderName = decoderName,
            isPlaylist = playlistOverride != null,
            playlistSourceHint = playlistOverride?.sourceHint,
            subtuneIndex = if (playlistOverride == null && subtuneCount > 1) currentSubtuneIndex else null,
            perSubtuneRows = prefs.getBoolean(AppPreferenceKeys.RECENTS_PER_SUBTUNE_ROWS, false),
            clearBlankMetadataOnUpdate = true,
            limit = recentFilesLimit
        )
        if (playlistOverride != null && playlistOverride.referencedSources.isNotEmpty()) {
            updatedRecentPlayed = updatedRecentPlayed.filterNot { entry ->
                !entry.isPlaylist &&
                    playlistOverride.referencedSources.any { referenced -> samePath(entry.path, referenced) }
            }
        }
        recentPlayedFiles = updatedRecentPlayed
        writeRecentEntries(
            prefs,
            AppPreferenceKeys.RECENT_PLAYED_FILES,
            updatedRecentPlayed,
            recentFilesLimit,
            prefs.getBoolean(AppPreferenceKeys.RECENTS_PER_SUBTUNE_ROWS, false)
        )
    }

    LaunchedEffect(selectedFile?.absolutePath, settingsStates.currentPlaybackSourceId.value) {
        val activeSourceId = settingsStates.currentPlaybackSourceId.value ?: selectedFile?.absolutePath
        if (deferredPlaybackSeek?.sourceId != activeSourceId) {
            deferredPlaybackSeek = null
        }
    }
    val displayedArtworkBitmap = rememberDisplayedPlayerArtwork(
        trackKey = settingsStates.currentPlaybackSourceId.value ?: selectedFile?.absolutePath,
        artwork = artworkBitmap,
        resolvedTrackKey = artworkResolvedTrackKey
    )
    val artworkSwipePreviewState = rememberLocalArtworkSwipePreviewState(
        selectedFile = selectedFile,
        currentPlaybackSourceId = settingsStates.currentPlaybackSourceId.value,
        visiblePlayableFiles = visiblePlayableFiles
    )
    LaunchedEffect(isPlayerExpanded, isPlayerSurfaceVisible, restoreMiniPlayerFocusOnCollapse) {
        if (!isPlayerExpanded && restoreMiniPlayerFocusOnCollapse && isPlayerSurfaceVisible) {
            withFrameNanos { }
            miniPlayerFocusRequester.requestFocus()
            restoreMiniPlayerFocusOnCollapse = false
        } else if (!isPlayerSurfaceVisible && restoreMiniPlayerFocusOnCollapse) {
            restoreMiniPlayerFocusOnCollapse = false
        }
    }

    LaunchedEffect(settingsStates.currentPlaybackSourceId.value, RemotePlayableSourceIdsHolder.current) {
        val activeSourceId = settingsStates.currentPlaybackSourceId.value?.trim().takeUnless { it.isNullOrBlank() }
            ?: return@LaunchedEffect
        val resolvedQueue = RemotePlayableSourceIdsHolder.resolvedCurrentOrLastForSource(activeSourceId)
        if (resolvedQueue.isNotEmpty()) {
            persistSessionRemotePlayableSourceIds(resolvedQueue)
        }
    }

    LaunchedEffect(settingsStates.currentPlaybackSourceId.value) {
        val activeSourceId = settingsStates.currentPlaybackSourceId.value?.trim().takeUnless { it.isNullOrBlank() }
            ?: return@LaunchedEffect
        if (RemotePlayableSourceIdsHolder.resolvedCurrentOrLastForSource(activeSourceId).isNotEmpty()) {
            return@LaunchedEffect
        }
        val restoredQueue = readSessionRemotePlayableSourceIds()
        if (restoredQueue.any { samePath(it, activeSourceId) }) {
            RemotePlayableSourceIdsHolder.current = restoredQueue
        }
    }

    val (
        playbackStateDelegates,
        trackLoadDelegates,
        playbackSessionCoordinator,
        manualOpenDelegates
    ) = buildAppNavigationPlaybackDelegatesBundle(
        context = context,
        prefs = prefs,
        appScope = appScope,
        repository = repository,
        storageDescriptors = storageDescriptors,
        runtimeDelegates = runtimeDelegates,
        selectedFileProvider = { selectedFile },
        onSelectedFileChanged = { selectedFile = it },
        currentPlaybackSourceIdProvider = { settingsStates.currentPlaybackSourceId.value },
        onCurrentPlaybackSourceIdChanged = { updateCurrentPlaybackSource(it) },
        onCurrentPlaybackRequestUrlChanged = { currentPlaybackRequestUrl = it },
        isPlayingProvider = { isPlaying },
        onIsPlayingChanged = { isPlaying = it },
        lastBrowserLocationIdProvider = { lastBrowserLocationId },
        isLocalPlayableFile = isLocalPlayableFile,
        metadataTitleProvider = { currentEffectiveTitle() },
        metadataArtistProvider = { currentEffectiveArtist() },
        readNativeTrackSnapshot = { readNativeTrackSnapshot() },
        ignoreCoreVolumeForCurrentSongProvider = {
            if (showAudioEffectsDialog) tempIgnoreCoreVolumeForSong else ignoreCoreVolumeForSong
        },
        onLastUsedCoreNameChanged = { lastUsedCoreName = it },
        onPluginVolumeDbChanged = { pluginVolumeDb = it },
        onDurationChanged = { duration = it },
        onPositionChanged = { position = it },
        onSeekInProgressChanged = {
            seekInProgress = it
            if (!it) deferredPlaybackSeek = null
        },
        onSeekUiBusyChanged = { seekUiBusy = it },
        onSeekStartedAtMsChanged = { seekStartedAtMs = it },
        onSeekRequestedAtMsChanged = { seekRequestedAtMs = it },
        onMetadataTitleChanged = { metadataTitle = it },
        onMetadataArtistChanged = { metadataArtist = it },
        onMetadataAlbumChanged = { metadataAlbum = it },
        onMetadataSampleRateChanged = { metadataSampleRate = it },
        onMetadataChannelCountChanged = { metadataChannelCount = it },
        onMetadataBitDepthLabelChanged = { metadataBitDepthLabel = it },
        onSubtuneCountChanged = { subtuneCount = it },
        onCurrentSubtuneIndexChanged = { currentSubtuneIndex = it },
        onSubtuneEntriesCleared = { subtuneEntries = emptyList() },
        onShowSubtuneSelectorDialogChanged = { showSubtuneSelectorDialog = it },
        onRepeatModeCapabilitiesFlagsChanged = { repeatModeCapabilitiesFlags = it },
        onPlaybackCapabilitiesFlagsChanged = { playbackCapabilitiesFlags = it },
        onArtworkCleared = {
            artworkBitmap = null
            artworkResolvedTrackKey = null
            artworkReloadToken += 1
        },
        onIgnoreCoreVolumeForSongChanged = { ignoreCoreVolumeForSong = it },
        retainStoppedSelection = { keep -> corePlaybackSession.retainStoppedSelection(keep) },
        addRecentPlayedTrackFromPlaybackContext = { path, locationId, title, artist ->
            addRecentPlayedTrackFromPlaybackContext(path, locationId, title, artist)
        },
        scheduleRecentTrackMetadataRefreshFromPlaybackContext = { sourceId, locationId ->
            scheduleRecentTrackMetadataRefreshFromPlaybackContext(sourceId, locationId)
        },
        loadSongVolumeForFile = loadSongVolumeForFile,
        onSongVolumeDbChanged = { songVolumeDb = it },
        activePlaylistProvider = { activePlaylist },
        playlistLibraryStateProvider = { playlistLibraryState },
        onActivePlaylistChanged = { activePlaylist = it },
        onActivePlaylistEntryIdChanged = { activePlaylistEntryId = it },
        onActivePlaylistShuffleActiveChanged = { activePlaylistShuffleActive = it },
        onPendingPlaylistSubtuneSelectionChanged = { sourceId, subtuneIndex ->
            pendingPlaylistSubtuneSelection =
                if (!sourceId.isNullOrBlank() && subtuneIndex != null) {
                    PendingPlaylistSubtuneSelection(sourceId, subtuneIndex)
                } else {
                    null
                }
        },
        onVisiblePlayableFilesChanged = { visiblePlayableFiles = it },
        onPlayerSurfaceVisibleChanged = { isPlayerSurfaceVisible = it },
        isPlayerExpandedProvider = { isPlayerExpanded },
        onPlayerExpandedChanged = { isPlayerExpanded = it },
        onPlaybackStartInProgressChanged = { playbackStartInProgress = it },
        onDeferredPlaybackSeekChanged = { deferredPlaybackSeek = it },
        openPlayerOnTrackSelectProvider = { openPlayerOnTrackSelect },
        activeRepeatModeProvider = { activeRepeatMode },
        urlCacheMaxTracksProvider = { settingsStates.urlCacheMaxTracks.value },
        urlCacheMaxBytesProvider = { settingsStates.urlCacheMaxBytes.value },
        currentRemoteLoadJobProvider = { settingsStates.remoteLoadJob.value },
        onRemoteLoadUiStateChanged = { settingsStates.remoteLoadUiState.value = it },
        onRemoteLoadJobChanged = { settingsStates.remoteLoadJob.value = it },
        applyRepeatModeToNative = { mode -> applyRepeatModeToNative(mode) },
        browserNavigator = browserNavigator,
        onCurrentViewChanged = { currentView = it }
    )

    val libraryActions = createLibraryActionHandlers(
        corePlaybackSession = corePlaybackSession,
        context = context,
        appScope = appScope,
        trackLoadDelegates = trackLoadDelegates,
        manualOpenDelegates = manualOpenDelegates,
        openPlayerOnTrackSelectProvider = { openPlayerOnTrackSelect },
        activePlaylistState = { activePlaylist = it },
        activePlaylistEntryIdState = { activePlaylistEntryId = it },
        activePlaylistShuffleState = { activePlaylistShuffleActive = it },
        playlistStateProvider = { playlistLibraryState },
        onPlaylistLibraryStateChanged = onPlaylistLibraryStateChanged,
        onPendingPlaylistSubtuneSelectionChanged = { pendingPlaylistSubtuneSelection = it }
    )

    val onPlayLibraryTracksAction = libraryActions.onPlay
    val onShuffleLibraryTracksAction = libraryActions.onShuffle

    val playlistActionHandlers = buildAppNavigationPlaylistActionHandlers(
        context = context,
        appScope = appScope,
        trackLoadDelegates = trackLoadDelegates,
        manualOpenDelegates = manualOpenDelegates,
        autoPlayOnTrackSelect = autoPlayOnTrackSelect,
        openPlayerOnTrackSelect = openPlayerOnTrackSelect,
        onActivePlaylistChanged = { activePlaylist = it },
        onActivePlaylistEntryIdChanged = { activePlaylistEntryId = it },
        onActivePlaylistShuffleActiveChanged = { activePlaylistShuffleActive = it },
        onShowPlaylistSelectorDialogChanged = { showPlaylistSelectorDialog = it },
        onPendingPlaylistSubtuneSelectionChanged = { pendingPlaylistSubtuneSelection = it }
    )
    // Shared M3U tap flow; the prompt owns its document and dialog flags.
    val browserPlaylistPrompt = rememberBrowserPlaylistPrompt(
        toast = { message ->
            appScope.launch(Dispatchers.Main) {
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            }
        },
        onOpenDocument = { document, entryId ->
            playlistActionHandlers.openParsedPlaylistDocument(document, entryId)
        }
    )
    val openPlaylistFileImmediatelyAction = playlistActionHandlers.openPlaylistFileImmediately
    val playPlaylistEntryAction = playlistActionHandlers.playPlaylistEntry

    val onAddLibraryTracksToFavoritesAction = libraryActions.onAddFavorites
    val onRemoveLibraryTracksFromFavoritesAction = libraryActions.onRemoveFavorites
    val onAddLibraryTracksToPlaylistAction = libraryActions.onAddToPlaylist
    val toggleCurrentTrackFavoriteAction: () -> Unit = {
        val isDurationReliable = hasReliableDuration(playbackCapabilitiesFlags)
        toggleCurrentTrackFavorite(
            context = context,
            playlistLibraryState = playlistLibraryState,
            currentPlaybackSourceId = settingsStates.currentPlaybackSourceId.value,
            currentPlaybackRequestUrl = currentPlaybackRequestUrl,
            selectedFile = selectedFile,
            metadataTitle = effectiveMetadataTitle,
            metadataArtist = effectiveMetadataArtist,
            metadataAlbum = effectiveMetadataAlbum,
            durationSecondsOverride = if (isDurationReliable) {
                effectiveDuration.takeIf { it.isFinite() && it > 0.0 }
            } else {
                null
            },
            subtuneCount = subtuneCount,
            currentSubtuneIndex = currentSubtuneIndex,
            artworkBitmap = displayedArtworkBitmap?.asAndroidBitmap(),
            onPlaylistLibraryStateChanged = onPlaylistLibraryStateChanged
        )
    }
    AppNavigationPlaylistEffects(
        pendingFileToOpen = pendingFileToOpen,
        pendingFileFromExternalIntent = pendingFileFromExternalIntent,
        currentPlaybackSourceId = settingsStates.currentPlaybackSourceId.value,
        selectedFile = selectedFile,
        currentSubtuneIndex = currentSubtuneIndex,
        activePlaylist = activePlaylist,
        activePlaylistEntryId = activePlaylistEntryId,
        pendingPlaylistSubtuneSelection = pendingPlaylistSubtuneSelection,
        subtuneCount = subtuneCount,
        onPendingFileToOpenChanged = { pendingFileToOpen = it },
        onPendingFileFromExternalIntentChanged = { pendingFileFromExternalIntent = it },
        onActivePlaylistEntryIdChanged = { activePlaylistEntryId = it },
        onPendingPlaylistSubtuneSelectionChanged = { pendingPlaylistSubtuneSelection = it },
        onHandlePlaylistFileSelection = openPlaylistFileImmediatelyAction,
        onSelectSubtune = { appScope.launch { playbackStateDelegates.selectSubtune(it) } }
    )

    val trackNavDelegates = com.flopster101.siliconplayer.playback.AppNavigationTrackNavDelegates(
        lastStoppedFileProvider = { lastStoppedFile },
        lastStoppedSourceIdProvider = { lastStoppedSourceId },
        onLastStoppedCleared = {
            lastStoppedFile = null
            lastStoppedSourceId = null
        },
        isPlayerExpandedProvider = { isPlayerExpanded },
        selectedFileProvider = { selectedFile },
        currentPlaybackSourceIdProvider = { settingsStates.currentPlaybackSourceId.value },
        visiblePlayableFilesProvider = { visiblePlayableFiles },
        visiblePlayableSourceIdsProvider = { RemotePlayableSourceIdsHolder.current },
        playlistWrapNavigationProvider = { playlistWrapNavigation },
        previousRestartsAfterThresholdProvider = { previousRestartsAfterThreshold },
        positionSecondsProvider = { position },
        onPositionChanged = { position = it },
        onSyncPlaybackService = playbackSessionCoordinator.syncPlaybackService,
        onPlaylistWrapped = { offset ->
            val message = if (offset < 0) {
                "Wrapped to last track"
            } else {
                "Wrapped to first track"
            }
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        },
        onApplyTrackSelection = { file, autoStart, expand ->
            trackLoadDelegates.applyTrackSelection(file = file, autoStart = autoStart, expandOverride = expand)
        },
        onApplyManualInputSelection = { rawInput, options, expandOverride ->
            manualOpenDelegates.applyManualInputSelection(rawInput, options, expandOverride)
        }
    )
    val playbackNavActions = buildAppNavigationPlaybackNavigationActions(
        corePlaybackSession = corePlaybackSession,
        context = context,
        appScope = appScope,
        activeRepeatModeProvider = { activeRepeatMode },
        activePlaylistProvider = { activePlaylist },
        currentPlaylistNavigationEntryIdProvider = { currentPlaylistNavigationEntryId },
        usesSelfContainedPlaylistQueueProvider = { usesSelfContainedPlaylistQueue },
        playlistWrapNavigationProvider = { playlistWrapNavigation },
        previousRestartsAfterThresholdProvider = { previousRestartsAfterThreshold },
        selectedFileProvider = { selectedFile },
        visiblePlayableFilesProvider = { visiblePlayableFiles },
        positionProvider = { position },
        onPositionChanged = { position = it },
        repository = repository,
        playlistLibraryStateProvider = { playlistLibraryState },
        onPlaylistLibraryStateChanged = onPlaylistLibraryStateChanged,
        onActivePlaylistChanged = { activePlaylist = it },
        onActivePlaylistEntryIdChanged = { activePlaylistEntryId = it },
        onShowPlaylistSelectorDialogChanged = { showPlaylistSelectorDialog = it },
        onPendingPlaylistSubtuneSelectionChanged = { pendingPlaylistSubtuneSelection = it },
        trackLoadDelegates = trackLoadDelegates,
        manualOpenDelegates = manualOpenDelegates,
        trackNavDelegates = trackNavDelegates,
        playbackStateDelegates = playbackStateDelegates,
        syncPlaybackService = playbackSessionCoordinator.syncPlaybackService,
        autoPlayOnTrackSelect = autoPlayOnTrackSelect,
        openPlayerOnTrackSelect = openPlayerOnTrackSelect,
        isPlayerExpandedProvider = { isPlayerExpanded },
        currentPlaybackSourceIdProvider = { settingsStates.currentPlaybackSourceId.value }
    )
    val playAdjacentActivePlaylistEntryAction = playbackNavActions.playAdjacentActivePlaylistEntry
    val playAdjacentTrackFromUiAction = playbackNavActions.playAdjacentTrackFromUi
    val playPreviousTrackFromUiAction = playbackNavActions.playPreviousTrackFromUi
    val nextPlatformHandoffPath = playbackNavActions.nextPlatformHandoffPath

    val cancelRemoteNextTrackPreload = rememberRemoteNextTrackPreloadCanceller(
        context = context,
        isPlaying,
        selectedFile = selectedFile,
        currentPlaybackSourceId = settingsStates.currentPlaybackSourceId.value,
        currentPlaybackRequestUrl = currentPlaybackRequestUrl,
        activeRepeatMode = activeRepeatMode,
        preloadNextCachedRemoteTrack = preloadNextCachedRemoteTrack,
        playlistWrapNavigation = playlistWrapNavigation,
        urlOrPathForceCaching = settingsStates.urlOrPathForceCaching.value,
        visiblePlayableFiles = visiblePlayableFiles,
        visiblePlayableSourceIds = RemotePlayableSourceIdsHolder.current
    )

    AppNavigationCombinedPlaybackRuntimeEffects(
        context = context,
        prefs = prefs,
        appScope = appScope,
        settingsStates = settingsStates,
        runtimeDelegates = runtimeDelegates,
        playbackStateDelegates = playbackStateDelegates,
        playbackSessionCoordinator = playbackSessionCoordinator,
        selectedFile = selectedFile,
        currentPlaybackRequestUrl = currentPlaybackRequestUrl,
        isPlaying = isPlaying,
        playerTransitionIsAnyAnimating = playerTransition.isAnyAnimating,
        deferredPlaybackSeek = deferredPlaybackSeek,
        seekInProgress = seekInProgress,
        seekStartedAtMs = seekStartedAtMs,
        seekRequestedAtMs = seekRequestedAtMs,
        seekUiBusyThresholdMs = seekUiBusyThresholdMs,
        effectiveDuration = effectiveDuration,
        playlistDurationOverride = playlistDurationOverride,
        subtuneCount = subtuneCount,
        currentSubtuneIndex = currentSubtuneIndex,
        activeRepeatMode = activeRepeatMode,
        preferredRepeatMode = preferredRepeatMode,
        persistRepeatMode = persistRepeatMode,
        nextPlatformHandoffPath = nextPlatformHandoffPath,
        metadataTitle = metadataTitle,
        metadataArtist = metadataArtist,
        metadataAlbum = metadataAlbum,
        effectiveMetadataTitle = effectiveMetadataTitle,
        effectiveMetadataArtist = effectiveMetadataArtist,
        lastBrowserLocationId = lastBrowserLocationId,
        isLocalPlayableFile = isLocalPlayableFile,
        isPlayerSurfaceVisible = isPlayerSurfaceVisible,
        autoPlayOnTrackSelect = autoPlayOnTrackSelect,
        openPlayerOnTrackSelect = openPlayerOnTrackSelect,
        autoPlayNextTrackOnEnd = autoPlayNextTrackOnEnd,
        preloadNextCachedRemoteTrack = preloadNextCachedRemoteTrack,
        playlistWrapNavigation = playlistWrapNavigation,
        previousRestartsAfterThreshold = previousRestartsAfterThreshold,
        fadePauseResume = fadePauseResume,
        pressBackTwiceToExit = pressBackTwiceToExit,
        rememberBrowserLocation = rememberBrowserLocation,
        showParentDirectoryEntry = showParentDirectoryEntry,
        showFileIconChipBackground = showFileIconChipBackground,
        sortArchivesBeforeFiles = sortArchivesBeforeFiles,
        browserNameSortMode = browserNameSortMode,
        artworkReloadToken = artworkReloadToken,
        unknownTrackDurationSeconds = unknownTrackDurationSeconds,
        notificationOpenSignal = MainActivity.notificationOpenPlayerSignal,
        readNativeTrackSnapshot = { readNativeTrackSnapshot() },
        addRecentPlayedTrackFromPlaybackContext = { path, locationId, title, artist ->
            addRecentPlayedTrackFromPlaybackContext(path, locationId, title, artist)
        },
        playAdjacentActivePlaylistEntryAction = { offset, wrapOverride, notifyWrap ->
            playAdjacentActivePlaylistEntryAction(offset, wrapOverride, notifyWrap)
        },
        applyNetworkSourceMetadata = { sourceId, title, artist ->
            applyNetworkSourceMetadata(sourceId, title, artist)
        },
        onSeekInProgressChanged = { seekInProgress = it },
        onDeferredPlaybackSeekCleared = { deferredPlaybackSeek = null },
        onSeekStartedAtMsChanged = { seekStartedAtMs = it },
        onSeekRequestedAtMsChanged = { seekRequestedAtMs = it },
        onSeekUiBusyChanged = { seekUiBusy = it },
        onDurationChanged = { duration = it },
        onPositionChanged = { position = it },
        onIsPlayingChanged = { isPlaying = it },
        onMetadataTitleChanged = { metadataTitle = it },
        onMetadataArtistChanged = { metadataArtist = it },
        onMetadataAlbumChanged = { metadataAlbum = it },
        onMetadataSampleRateChanged = { metadataSampleRate = it },
        onMetadataChannelCountChanged = { metadataChannelCount = it },
        onMetadataBitDepthLabelChanged = { metadataBitDepthLabel = it },
        onLastUsedCoreNameChanged = { lastUsedCoreName = it },
        onSubtuneCountChanged = { subtuneCount = it },
        onCurrentSubtuneIndexChanged = { currentSubtuneIndex = it },
        onRepeatModeCapabilitiesFlagsChanged = { repeatModeCapabilitiesFlags = it },
        onPlaybackCapabilitiesFlagsChanged = { playbackCapabilitiesFlags = it },
        onArtworkBitmapChanged = { artworkBitmap = it },
        onArtworkResolvedTrackKeyChanged = { artworkResolvedTrackKey = it },
        resetSubtuneUiState = {
            subtuneCount = 0
            currentSubtuneIndex = 0
            subtuneEntries = emptyList()
            showSubtuneSelectorDialog = false
            showPlaylistSelectorDialog = false
            pendingPlaylistSubtuneSelection = null
            browserPlaylistPrompt.dismiss()
        },
        onRememberBrowserLocationCleared = {
            lastBrowserLocationId = null
            lastBrowserDirectoryPath = null
        },
        onDecoderNotice = { kind, decoder -> decoderNotice = kind to decoder }
    )

    if (!storagePermissionState.hasPermission) {
        StoragePermissionRequiredScreen(
            onRequestPermission = storagePermissionState.requestPermission
        )
        return
    }

    @Composable
    fun AppNavigationMainContent() {
    val miniPlayerListInset = rememberMiniPlayerListInset(
        currentView = currentView,
        isPlayerSurfaceVisible = isPlayerSurfaceVisible
    )
    val screenHeightPx = with(LocalDensity.current) { LocalConfiguration.current.screenHeightDp.dp.toPx() }
    val miniPreviewLiftPx = with(LocalDensity.current) { 28.dp.toPx() }
    val stopAndEmptyTrackBase = buildStopAndEmptyTrackDelegate(
        context = context,
        playbackStateDelegates = playbackStateDelegates
    )
    val stopAndEmptyTrack: () -> Unit = {
        lastStoppedPlaylistResume = activePlaylistMetadataEntry
            ?.let { entry ->
                activePlaylist?.let { playlist ->
                    LastStoppedPlaylistResume(
                        playlist = playlist,
                        entryId = entry.id
                    )
                }
            }
        trackLoadDelegates.cancelPendingTrackSelection()
        manualOpenDelegates.cancelPendingManualInputSelection()
        deferredPlaybackSeek = null
        cancelRemoteNextTrackPreload()
        settingsStates.remoteLoadJob.value?.cancel()
        settingsStates.remoteLoadJob.value = null
        settingsStates.remoteLoadUiState.value = null
        stopAndEmptyTrackBase()
    }
    val activeCoreNameForUi = lastUsedCoreName
    val canOpenCurrentCoreSettings = canOpenCoreSettingsForDecoder(activeCoreNameForUi)
    val visualizationUiState = rememberVisualizationUiState(
        prefs = LocalAppPreferences.current,
        activeCoreName = activeCoreNameForUi,
        isPlayerSurfaceVisible = isPlayerSurfaceVisible
    )
    val visualizationMode = visualizationUiState.mode
    var showProjectMPlaybackPrompt by remember { mutableStateOf(false) }
    var playbackDownloadingId by remember { mutableStateOf<String?>(null) }
    var playbackDownloadProgressBytes by remember { mutableStateOf(0L) }
    var playbackDownloadTotalBytes by remember { mutableStateOf<Long?>(null) }
    var playbackDownloadSpeedBps by remember { mutableStateOf<Long?>(null) }
    var playbackDownloadJob by remember { mutableStateOf<Job?>(null) }
    var showPlaybackDownloadProgress by remember { mutableStateOf(false) }
    var playbackDownloadError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(isPlaying, visualizationMode) {
        val dismissed = prefs.getBoolean(com.flopster101.siliconplayer.ui.visualization.gl.ProjectMPresetDownloader.PREF_DOWNLOAD_PROMPT_DISMISSED, false)
        if (!dismissed && isPlaying && visualizationMode == VisualizationMode.ProjectM && !com.flopster101.siliconplayer.ui.visualization.gl.ProjectMPresetDownloader.isAnyDownloaded(context)) {
            showProjectMPlaybackPrompt = true
        }
    }
    val enabledVisualizationModes = visualizationUiState.enabledModes
    val availableVisualizationModes = visualizationUiState.availableModes
    val cycleVisualizationMode = visualizationUiState.onCycleMode
    val setVisualizationMode = visualizationUiState.onSelectMode
    val setEnabledVisualizationModes = visualizationUiState.onSetEnabledModes
    val settingsNavigationCoordinator = buildSettingsNavigationCoordinator(
        currentView = currentView,
        settingsRoute = settingsRoute,
        settingsRouteHistory = settingsRouteHistory,
        settingsReturnView = settingsReturnView,
        lastUsedCoreName = lastUsedCoreName,
        setSettingsRoute = { settingsRoute = it },
        setSettingsRouteHistory = { settingsRouteHistory = it },
        setSettingsReturnView = { settingsReturnView = it },
        setCurrentView = { currentView = it },
        setSelectedPluginName = { selectedPluginName = it },
        setPlayerExpanded = { isPlayerExpanded = it }
    )
    val openSettingsRoute = settingsNavigationCoordinator.openSettingsRoute

    AppNavigationDecoderNoticeEffects(
        notice = decoderNotice,
        onNoticeConsumed = { decoderNotice = null },
        onOpenSoundFonts = { openSettingsRoute(SettingsRoute.SoundFont, false) },
        onSoundFontReady = {
            // The core only reads its SoundFont list on open, so the track has
            // to be reopened for the freshly downloaded one to be heard. Start
            // it over: everything played so far was silent.
            val file = selectedFile
            if (file != null && file.isFile &&
                NativeBridge.getCurrentDecoderName() == DecoderNames.FLUID_SYNTH
            ) {
                val wasPlaying = isPlaying
                appScope.launch(Dispatchers.IO) {
                    NativeBridge.replaceCurrentAudio(file.absolutePath)
                    NativeBridge.seekTo(0.0)
                    if (wasPlaying) NativeBridge.startEngineWithPauseResumeFade()
                }
            }
        }
    )
    val popSettingsRoute = settingsNavigationCoordinator.popSettingsRoute
    val exitSettingsToReturnView = settingsNavigationCoordinator.exitSettingsToReturnView
    val openCurrentCoreSettings = settingsNavigationCoordinator.openCurrentCoreSettings
    val openVisualizationSettings = settingsNavigationCoordinator.openVisualizationSettings
    val openSelectedVisualizationSettings: () -> Unit = {
        settingsNavigationCoordinator.openSelectedVisualizationSettings(visualizationMode)
    }
    if (showProjectMPlaybackPrompt) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showProjectMPlaybackPrompt = false },
            title = { androidx.compose.material3.Text("Download MilkDrop presets?") },
            text = { androidx.compose.material3.Text("projectM ships with 37 test presets.\n\nDownload the original MilkDrop collection + textures (~80 MB) from GitHub into internal storage?\n\nYou can download more packs in settings.") },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    showProjectMPlaybackPrompt = false
                    val pack = com.flopster101.siliconplayer.ui.visualization.gl.ProjectMPresetDownloader.PACKS.first { it.id == "downloaded_milkdrop_original" }
                    playbackDownloadingId = pack.id
                    playbackDownloadError = null
                    playbackDownloadProgressBytes = 0L
                    playbackDownloadTotalBytes = null
                    playbackDownloadSpeedBps = null
                    showPlaybackDownloadProgress = true
                    var lastBytes = 0L
                    var lastTime = System.currentTimeMillis()
                    val job = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                        val tex = com.flopster101.siliconplayer.ui.visualization.gl.ProjectMPresetDownloader.PACKS.first { it.id == "downloaded_textures" }
                        if (!com.flopster101.siliconplayer.ui.visualization.gl.ProjectMPresetDownloader.isDownloaded(context, tex.id)) {
                            val rTex = com.flopster101.siliconplayer.ui.visualization.gl.ProjectMPresetDownloader.download(context, tex) { dl, tot ->
                                playbackDownloadProgressBytes = dl
                                playbackDownloadTotalBytes = tot
                                val now = System.currentTimeMillis()
                                val dt = now - lastTime
                                if (dt >= 500) {
                                    val dBytes = dl - lastBytes
                                    playbackDownloadSpeedBps = if (dt > 0) (dBytes * 1000 / dt) else null
                                    lastBytes = dl
                                    lastTime = now
                                }
                            }
                            if (rTex.isFailure && rTex.exceptionOrNull() !is kotlinx.coroutines.CancellationException) {
                                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                                    playbackDownloadError = rTex.exceptionOrNull()?.message ?: "Texture download failed"
                                    playbackDownloadingId = null
                                    showPlaybackDownloadProgress = false
                                }
                                return@launch
                            }
                        }
                        val res = com.flopster101.siliconplayer.ui.visualization.gl.ProjectMPresetDownloader.download(context, pack) { dl, tot ->
                            playbackDownloadProgressBytes = dl
                            playbackDownloadTotalBytes = tot
                            val now = System.currentTimeMillis()
                            val dt = now - lastTime
                            if (dt >= 500) {
                                val dBytes = dl - lastBytes
                                playbackDownloadSpeedBps = if (dt > 0) (dBytes * 1000 / dt) else null
                                lastBytes = dl
                                lastTime = now
                            }
                        }
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                            if (res.isSuccess) {
                                com.flopster101.siliconplayer.ui.visualization.gl.ProjectMPresetDownloader.ensureTexturesForPack(context, pack.id)
                                val prefs = context.corePreferences("silicon_player_settings", Context.MODE_PRIVATE)
                                com.flopster101.siliconplayer.ui.visualization.gl.ProjectMPresetSets.setEnabled(prefs, pack.id, true)
                                try { com.flopster101.siliconplayer.ui.visualization.gl.ProjectMPresetSets.reindex(context, prefs) } catch (_: Throwable) {}
                            } else if (res.exceptionOrNull() !is kotlinx.coroutines.CancellationException) {
                                playbackDownloadError = res.exceptionOrNull()?.message ?: "Download failed"
                            }
                            playbackDownloadingId = null
                            showPlaybackDownloadProgress = false
                            playbackDownloadJob = null
                        }
                    }
                    playbackDownloadJob = job
                    job.invokeOnCompletion { playbackDownloadJob = null }
                }) { androidx.compose.material3.Text("Download") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = {
                    prefs.edit().putBoolean(com.flopster101.siliconplayer.ui.visualization.gl.ProjectMPresetDownloader.PREF_DOWNLOAD_PROMPT_DISMISSED, true).apply()
                    showProjectMPlaybackPrompt = false
                }) { androidx.compose.material3.Text("Not now") }
            }
        )
    }
    if (showPlaybackDownloadProgress && playbackDownloadingId != null) {
        val title = com.flopster101.siliconplayer.ui.visualization.gl.ProjectMPresetDownloader.PACKS.firstOrNull { it.id == playbackDownloadingId }?.label ?: "Downloading"
        val progressFraction = if (playbackDownloadTotalBytes != null && playbackDownloadTotalBytes!! > 0) playbackDownloadProgressBytes.toFloat() / playbackDownloadTotalBytes!!.toFloat() else null
        androidx.compose.material3.AlertDialog(
            onDismissRequest = {},
            title = { androidx.compose.material3.Text(title) },
            text = {
                androidx.compose.foundation.layout.Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    androidx.compose.material3.Text(text = if (playbackDownloadTotalBytes != null && playbackDownloadTotalBytes!! > 0) "Downloading…" else "Connecting…", modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    if (progressFraction != null) {
                        androidx.compose.material3.LinearProgressIndicator(progress = { progressFraction }, modifier = Modifier.fillMaxWidth())
                    } else {
                        androidx.compose.material3.LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    val sizeLabel = playbackDownloadTotalBytes?.let { tot -> "${formatBytes(playbackDownloadProgressBytes)} / ${formatBytes(tot)}" } ?: formatBytes(playbackDownloadProgressBytes)
                    androidx.compose.material3.Text(text = sizeLabel, style = androidx.compose.material3.MaterialTheme.typography.bodyMedium, modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    playbackDownloadTotalBytes?.let { tot -> if (tot > 0) androidx.compose.material3.Text(text = "${(playbackDownloadProgressBytes * 100 / tot).toInt()}%", style = androidx.compose.material3.MaterialTheme.typography.bodyMedium, modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                    playbackDownloadSpeedBps?.takeIf { it > 0 }?.let { speed -> androidx.compose.material3.Text(text = "${formatBytes(speed)}/s", style = androidx.compose.material3.MaterialTheme.typography.bodyMedium, modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                    playbackDownloadError?.let { err -> androidx.compose.material3.Text(text = err, color = androidx.compose.material3.MaterialTheme.colorScheme.error, style = androidx.compose.material3.MaterialTheme.typography.bodySmall, modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    playbackDownloadJob?.cancel()
                    playbackDownloadJob = null
                    playbackDownloadingId = null
                    showPlaybackDownloadProgress = false
                }) { androidx.compose.material3.Text("Cancel") }
            }
        )
    }

    AppNavigationUiEffects(
        context = context,
        prefs = prefs,
        keepScreenOn = keepScreenOn,
        visualizationKeepScreenOn = visualizationKeepScreenOn,
        visualizationMode = visualizationMode,
        isPlaying = isPlaying,
        isPlayerExpanded = isPlayerExpanded,
        playerArtworkCornerRadiusDp = playerArtworkCornerRadiusDp,
        onPlayerArtworkCornerRadiusChanged = { playerArtworkCornerRadiusDp = it },
        onMiniExpandPreviewProgressChanged = { playerTransition.miniExpandPreviewProgress = it },
        onExpandFromMiniDragChanged = { playerTransition.expandFromMiniDrag = it },
        onCollapseFromSwipeChanged = { playerTransition.collapseFromSwipe = it }
    )
    LaunchedEffect(
        playerTransition.expandedOverlaySettledVisible,
        isPlayerExpanded,
        playerTransition.expandFromMiniDrag
    ) {
        if (
            playerTransition.expandedOverlaySettledVisible &&
            isPlayerExpanded &&
            playerTransition.expandFromMiniDrag
        ) {
            playerTransition.expandFromMiniDrag = false
        }
    }

    val hidePlayerSurface = buildHidePlayerSurfaceDelegate(
        onPlayerExpandedChanged = { isPlayerExpanded = it },
        onPlayerSurfaceVisibleChanged = { isPlayerSurfaceVisible = it }
    )
    RegisterPlaybackBroadcastReceiver(
        context = context,
        onCleared = {
            trackLoadDelegates.cancelPendingTrackSelection()
            deferredPlaybackSeek = null
            playbackStateDelegates.resetAndOptionallyKeepLastTrack(keepLastTrack = true)
        },
        onPreviousTrackRequested = { playPreviousTrackFromUiAction() },
        onNextTrackRequested = { playAdjacentTrackFromUiAction(1, true) },
        onRepeatModeChanged = { mode ->
            preferredRepeatMode = mode
            activeRepeatMode = mode
        }
    )

    AppNavigationBackHandlers(
        context = context,
        currentView = currentView,
        isPlayerExpanded = isPlayerExpanded,
        isPlayerSurfaceVisible = isPlayerSurfaceVisible,
        showUrlOrPathDialog = settingsStates.showUrlOrPathDialog.value,
        showMiniPlayerFocusHighlight = showMiniPlayerFocusHighlight,
        pressBackTwiceToExit = pressBackTwiceToExit,
        onRestoreMiniPlayerFocusOnCollapseChanged = { restoreMiniPlayerFocusOnCollapse = it },
        onPlayerExpandedChanged = { isPlayerExpanded = it },
        onCollapseDragInProgressChanged = { playerTransition.collapseDragInProgress = it },
        onExpandedOverlaySettledVisibleChanged = { playerTransition.expandedOverlaySettledVisible = it },
        popSettingsRoute = popSettingsRoute,
        exitSettingsToReturnView = exitSettingsToReturnView,
        onCurrentViewChanged = { currentView = it }
    )

    @Composable
    fun BoxScope.PlayerOverlayAndDialogsSection() {
        val resumeLastStoppedPlayback: (Boolean) -> Boolean = { autoStart ->
            val playlistResume = lastStoppedPlaylistResume
            val resumedFromPlaylist = if (playlistResume != null) {
                val playlistEntry = playlistResume.playlist.entries.firstOrNull { it.id == playlistResume.entryId }
                val localFile = playlistEntry?.let { resolvePlaylistEntryLocalFile(it.source) }
                when {
                    playlistEntry == null -> {
                        lastStoppedPlaylistResume = null
                        false
                    }

                    localFile != null && (!localFile.exists() || !localFile.isFile) -> {
                        lastStoppedPlaylistResume = null
                        false
                    }

                    else -> {
                        openPlaylistEntry(
                            context = context,
                            entry = playlistEntry,
                            playlist = playlistResume.playlist,
                            trackLoadDelegates = trackLoadDelegates,
                            manualOpenDelegates = manualOpenDelegates,
                            autoPlayOnTrackSelect = autoStart,
                            openPlayerOnTrackSelect = openPlayerOnTrackSelect,
                            expandOverride = isPlayerExpanded,
                            onActivePlaylistChanged = { activePlaylist = it },
                            onActivePlaylistEntryIdChanged = { activePlaylistEntryId = it },
                            onPendingPlaylistSubtuneSelectionChanged = { pendingPlaylistSubtuneSelection = it }
                        )
                        true
                    }
                }
            } else {
                false
            }
            if (resumedFromPlaylist) {
                true
            } else {
                trackNavDelegates.resumeLastStoppedTrack(autoStart = autoStart)
            }
        }
        val canResumeStoppedTrack = lastStoppedPlaylistResume != null ||
            lastStoppedFile?.exists() == true ||
            !lastStoppedSourceId.isNullOrBlank()
        val startPlaybackFromSurface = buildStartPlaybackFromSurfaceAction(
            selectedFileProvider = { selectedFile },
            currentPlaybackSourceIdProvider = { settingsStates.currentPlaybackSourceId.value },
            lastBrowserLocationIdProvider = { lastBrowserLocationId },
            metadataTitleProvider = { currentEffectiveTitle() },
            metadataArtistProvider = { currentEffectiveArtist() },
            activeRepeatModeProvider = { activeRepeatMode },
            isLocalPlayableFile = isLocalPlayableFile,
            addRecentPlayedTrack = { path, locationId, title, artist ->
                addRecentPlayedTrackFromPlaybackContext(path, locationId, title, artist)
            },
            applyRepeatModeToNative = { mode -> applyRepeatModeToNative(mode) },
            startEngine = { startEngineWithPauseResumeFade() },
            onPlayingStateChanged = { isPlaying = it },
            scheduleRecentTrackMetadataRefresh = { sourceId, locationId ->
                scheduleRecentTrackMetadataRefreshFromPlaybackContext(sourceId, locationId)
            },
            syncPlaybackService = playbackSessionCoordinator.syncPlaybackService,
            resumeLastStoppedTrack = { autoStart ->
                resumeLastStoppedPlayback(autoStart)
            }
        )
        val startPlaybackFromSurfaceWithDeferredSeek: () -> Unit = {
            val activeSelectedFile = selectedFile
            val activeSourceId = settingsStates.currentPlaybackSourceId.value ?: activeSelectedFile?.absolutePath
            val pendingSeek = deferredPlaybackSeek
            if (
                activeSelectedFile != null &&
                pendingSeek != null &&
                activeSourceId == pendingSeek.sourceId
            ) {
                val maxDuration = duration.coerceAtLeast(0.0)
                val clampedSeekSeconds = if (maxDuration > 0.0) {
                    pendingSeek.positionSeconds.coerceIn(0.0, maxDuration)
                } else {
                    pendingSeek.positionSeconds.coerceAtLeast(0.0)
                }
                deferredPlaybackSeek = null
                if (metadataSampleRate <= 0) {
                    trackLoadDelegates.applyTrackSelection(
                        file = activeSelectedFile,
                        autoStart = true,
                        sourceIdOverride = activeSourceId,
                        initialSeekSeconds = clampedSeekSeconds
                    )
                } else {
                    position = clampedSeekSeconds
                    if (clampedSeekSeconds > 0.0) {
                        appScope.launch {
                            withContext(Dispatchers.PlaybackIo) {
                                NativeBridge.seekTo(clampedSeekSeconds)
                            }
                        }
                    }
                    startPlaybackFromSurface()
                }
            } else {
                startPlaybackFromSurface()
            }
        }
        val openAudioEffectsDialog = buildOpenAudioEffectsDialogAction(
            masterVolumeDbProvider = { masterVolumeDb },
            pluginVolumeDbProvider = { pluginVolumeDb },
            songVolumeDbProvider = { songVolumeDb },
            ignoreCoreVolumeForSongProvider = { ignoreCoreVolumeForSong },
            forceMonoProvider = { forceMono },
            onTempMasterVolumeChanged = { tempMasterVolumeDb = it },
            onTempPluginVolumeChanged = { tempPluginVolumeDb = it },
            onTempSongVolumeChanged = { tempSongVolumeDb = it },
            onTempIgnoreCoreVolumeForSongChanged = { tempIgnoreCoreVolumeForSong = it },
            onTempForceMonoChanged = { tempForceMono = it },
            onShowAudioEffectsDialogChanged = { showAudioEffectsDialog = it }
        )
        AppNavigationPlayerOverlaysSection(
            miniPlayerFocusRequester = miniPlayerFocusRequester,
            isPlayerSurfaceVisible = isPlayerSurfaceVisible,
            isPlayerExpanded = isPlayerExpanded,
            // Provider, not value: reading the float in composition would
            // recompose the activity on every pointer move of the drag.
            miniExpandPreviewProgressProvider = { playerTransition.miniExpandPreviewProgress },
            onMiniExpandPreviewProgressChanged = { playerTransition.miniExpandPreviewProgress = it },
            miniExpandPreviewActive = playerTransition.miniExpandPreviewActive,
            onMiniExpandPreviewActiveChanged = { playerTransition.miniExpandPreviewActive = it },
            expandFromMiniDrag = playerTransition.expandFromMiniDrag,
            onExpandFromMiniDragChanged = { playerTransition.expandFromMiniDrag = it },
            collapseFromSwipe = playerTransition.collapseFromSwipe,
            onCollapseFromSwipeChanged = { playerTransition.collapseFromSwipe = it },
            onCollapseDragProgressChanged = { playerTransition.collapseDragInProgress = it },
            onExpandedOverlayCurrentVisibleChanged = { playerTransition.expandedOverlayCurrentVisible = it },
            onExpandedOverlaySettledVisibleChanged = { playerTransition.expandedOverlaySettledVisible = it },
            onPlayerExpandedChanged = { expanded ->
                if (
                    isPlayerExpanded &&
                    !expanded &&
                    isPlayerSurfaceVisible &&
                    showMiniPlayerFocusHighlight
                ) {
                    restoreMiniPlayerFocusOnCollapse = true
                }
                isPlayerExpanded = expanded
                if (!expanded) {
                    playerTransition.collapseDragInProgress = false
                    playerTransition.expandedOverlaySettledVisible = false
                }
            },
            screenHeightPx = screenHeightPx,
            miniPreviewLiftPx = miniPreviewLiftPx,
            selectedFile = selectedFile,
            isPlaying = isPlaying,
            playbackStartInProgress = playbackStartInProgress,
            seekUiBusy = seekUiBusy,
            durationSeconds = effectiveDuration,
            positionSecondsState = positionState,
            metadataTitle = effectiveMetadataTitle,
            metadataArtist = effectiveMetadataArtist,
            metadataAlbum = effectiveMetadataAlbum,
            metadataSampleRate = metadataSampleRate,
            metadataChannelCount = metadataChannelCount,
            metadataBitDepthLabel = metadataBitDepthLabel,
            decoderName = activeCoreNameForUi,
            playbackSourceLabel = playbackSourceLabel,
            pathOrUrl = displayTrackPathOrUrl,
            playbackSourceId = currentTrackPathOrUrl,
            playlistTitle = trackInfoPlaylistTitle,
            playlistFormatLabel = trackInfoPlaylistFormatLabel,
            playlistTrackCount = trackInfoPlaylistTrackCount,
            playlistPathOrUrl = displayTrackInfoPlaylistPathOrUrl,
            artworkBitmap = displayedArtworkBitmap,
            artworkSwipePreviewState = artworkSwipePreviewState,
            isCurrentTrackFavorited = isCurrentTrackFavorited,
            activeRepeatMode = activeRepeatMode,
            playbackCapabilitiesFlags = effectivePlaybackCapabilitiesFlags,
            canOpenCurrentCoreSettings = canOpenCurrentCoreSettings,
            openCurrentCoreSettings = openCurrentCoreSettings,
            visualizationMode = visualizationMode,
            availableVisualizationModes = availableVisualizationModes,
            cycleVisualizationMode = cycleVisualizationMode,
            setVisualizationMode = setVisualizationMode,
            openVisualizationSettings = openVisualizationSettings,
            openSelectedVisualizationSettings = openSelectedVisualizationSettings,
            visualizationBarCount = visualizationBarCount,
            visualizationBarSmoothingPercent = visualizationBarSmoothingPercent,
            visualizationBarRoundnessDp = visualizationBarRoundnessDp,
            visualizationBarOverlayArtwork = visualizationBarOverlayArtwork,
            visualizationBarUseThemeColor = visualizationBarUseThemeColor,
            visualizationBarRenderBackend = visualizationBarRenderBackend,
            visualizationOscStereo = visualizationOscStereo,
            visualizationVuAnchor = visualizationVuAnchor,
            visualizationVuUseThemeColor = visualizationVuUseThemeColor,
            visualizationVuSmoothingPercent = visualizationVuSmoothingPercent,
            visualizationVuRenderBackend = visualizationVuRenderBackend,
            visualizationPerformanceMode = visualizationPerformanceMode,
            visualizationShowDebugInfo = visualizationShowDebugInfo,
            playerArtworkCornerRadiusDp = playerArtworkCornerRadiusDp,
            showAudioOutputRouteChip = showAudioOutputRouteChip,
            canvasTapToSeekSeconds = canvasTapToSeekSeconds,
            filenameDisplayMode = filenameDisplayMode,
            filenameOnlyWhenTitleMissing = filenameOnlyWhenTitleMissing,
            externalTrackInfoDialogRequestToken = externalTrackInfoDialogRequestToken,
            bitPerfectUsbAudio = settingsStates.bitPerfectUsbAudio.value,
            onBitPerfectUsbAudioChanged = { settingsStates.bitPerfectUsbAudio.value = it },
            showMiniPlayerFocusHighlight = showMiniPlayerFocusHighlight,
            onHardwareNavigationInput = { showMiniPlayerFocusHighlight = true },
            onTouchInteraction = {
                showMiniPlayerFocusHighlight = false
                focusManager.clearFocus(force = true)
            },
            onMiniPlayerNavigateUpRequested = {
                if (currentView == MainView.Browser) {
                    mainContentFocusRequester.requestFocus()
                    browserFocusRestoreRequestToken += 1
                    return@AppNavigationPlayerOverlaysSection
                }
                mainContentFocusRequester.requestFocus()
                val restored = mainContentFocusRequester.restoreFocusedChild()
                if (!restored) {
                    val moved = focusManager.moveFocus(FocusDirection.Up)
                    if (!moved) {
                        focusManager.moveFocus(FocusDirection.Up)
                    }
                }
            },
            onMiniPlayerExpandRequested = { restoreMiniPlayerFocusOnCollapse = true },
            canResumeStoppedTrack = canResumeStoppedTrack,
            onHidePlayerSurface = { hidePlayerSurface() },
            onPreviousTrack = { playPreviousTrackFromUiAction() },
            onForcePreviousTrack = { playAdjacentTrackFromUiAction(-1, false) },
            onNextTrack = { playAdjacentTrackFromUiAction(1, true) },
            onPlayPause = {
                if (selectedFile == null) {
                    resumeLastStoppedPlayback(true)
                } else if (isPlaying) {
                    pauseEngineWithPauseResumeFade {
                        isPlaying = false
                        playbackSessionCoordinator.syncPlaybackService()
                    }
                } else {
                    startPlaybackFromSurfaceWithDeferredSeek()
                }
            },
            onPlay = startPlaybackFromSurfaceWithDeferredSeek,
            onStopAndClear = stopAndEmptyTrack,
            onToggleFavoriteTrack = toggleCurrentTrackFavoriteAction,
            onOpenAudioEffects = openAudioEffectsDialog,
            playlists = playlistLibraryState.playlists,
            onAddToPlaylist = { playlistId, newTitle ->
                val activeSourceId = settingsStates.currentPlaybackSourceId.value?.takeIf { it.isNotBlank() }
                    ?: selectedFile?.absolutePath
                if (!activeSourceId.isNullOrBlank()) {
                    val isDurationReliable = hasReliableDuration(playbackCapabilitiesFlags)
                    val entry = buildFavoriteEntryForSource(
                        context = context,
                        sourceId = activeSourceId,
                        requestUrlHint = currentPlaybackRequestUrl,
                        fallbackFile = selectedFile,
                        metadataTitle = effectiveMetadataTitle,
                        metadataArtist = effectiveMetadataArtist,
                        metadataAlbum = effectiveMetadataAlbum,
                        durationSecondsOverride = if (isDurationReliable) {
                            effectiveDuration.takeIf { it.isFinite() && it > 0.0 }
                        } else {
                            null
                        },
                        subtuneCount = subtuneCount,
                        currentSubtuneIndex = currentSubtuneIndex,
                        artworkBitmap = displayedArtworkBitmap?.asAndroidBitmap()
                    )
                    applyLibraryAddToPlaylist(
                        context,
                        emptyList(),
                        listOf(entry),
                        playlistId,
                        newTitle,
                        playlistLibraryState,
                        onPlaylistLibraryStateChanged
                    )
                }
            },
            onRemoveFromPlaylist = { playlistId ->
                val activeSourceId = settingsStates.currentPlaybackSourceId.value?.takeIf { it.isNotBlank() }
                    ?: selectedFile?.absolutePath
                if (!activeSourceId.isNullOrBlank()) {
                    if (playlistId == FAVORITES_PLAYLIST_ID) {
                        val matching = playlistLibraryState.favorites.filter { entry ->
                            (entry.subtuneIndex == currentSubtuneIndex.takeIf { subtuneCount > 1 } || entry.subtuneIndex == null) &&
                                samePath(entry.source, activeSourceId)
                        }.ifEmpty {
                            playlistLibraryState.favorites.filter { entry ->
                                samePath(entry.source, activeSourceId)
                            }
                        }
                        if (matching.isNotEmpty()) {
                            onPlaylistLibraryStateChanged(
                                playlistLibraryState.copy(
                                    favorites = playlistLibraryState.favorites.filterNot { entry ->
                                        matching.any { it.id == entry.id }
                                    }
                                )
                            )
                            Toast.makeText(context, "Removed from favorites", Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        val target = playlistLibraryState.playlists.firstOrNull { it.id == playlistId }
                        val entryId = target?.entries?.firstOrNull { entry ->
                            (entry.subtuneIndex == currentSubtuneIndex.takeIf { subtuneCount > 1 } || entry.subtuneIndex == null) &&
                                samePath(entry.source, activeSourceId)
                        }?.id ?: target?.entries?.firstOrNull { entry ->
                            samePath(entry.source, activeSourceId)
                        }?.id
                        if (entryId != null) {
                            onPlaylistLibraryStateChanged(
                                removeStoredPlaylistEntry(playlistLibraryState, playlistId, entryId)
                            )
                            Toast.makeText(context, "Removed from playlist", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            },
            onPause = {
                pauseEngineWithPauseResumeFade {
                    isPlaying = false
                    playbackSessionCoordinator.syncPlaybackService()
                }
            },
            canPreviousTrack = selectedFile != null,
            canNextTrack = selectedFile != null,
            previousRestartsAfterThreshold = previousRestartsAfterThreshold,
            onSeek = { seconds ->
                val activeSourceId = settingsStates.currentPlaybackSourceId.value ?: selectedFile?.absolutePath
                val maxDuration = duration.coerceAtLeast(0.0)
                val clamped = if (maxDuration > 0.0) {
                    seconds.coerceIn(0.0, maxDuration)
                } else {
                    seconds.coerceAtLeast(0.0)
                }
                val targetDeferred = DeferredPlaybackSeek(
                    sourceId = activeSourceId.orEmpty(),
                    positionSeconds = clamped
                )
                deferredPlaybackSeek = targetDeferred
                position = clamped
                playbackSessionCoordinator.syncPlaybackService()

                seekInProgress = true
                seekRequestedAtMs = SystemClock.elapsedRealtime()
                seekUiBusy = false
                appScope.launch {
                    withContext(Dispatchers.PlaybackIo) {
                        NativeBridge.seekTo(clamped)
                    }
                }
                appScope.launch {
                    delay(seekUiBusyThresholdMs)
                    if (seekInProgress) {
                        seekUiBusy = true
                    }
                }
            },
            onPreviousSubtune = {
                val target = (currentSubtuneIndex - 1).coerceAtLeast(0)
                if (target != currentSubtuneIndex) {
                    appScope.launch { playbackStateDelegates.selectSubtune(target) }
                }
            },
            onNextSubtune = {
                val maxIndex = (subtuneCount - 1).coerceAtLeast(0)
                val target = (currentSubtuneIndex + 1).coerceAtMost(maxIndex)
                if (target != currentSubtuneIndex) {
                    appScope.launch { playbackStateDelegates.selectSubtune(target) }
                }
            },
            onOpenSubtuneSelector = {
                if (subtuneCount > 1) {
                    runtimeDelegates.refreshSubtuneEntries()
                    showSubtuneSelectorDialog = true
                } else {
                    Toast.makeText(context, "No subtunes available", Toast.LENGTH_SHORT).show()
                }
            },
            canPreviousSubtune = transportSubtuneCount > 1 && transportCurrentSubtuneIndex > 0,
            canNextSubtune = transportSubtuneCount > 1 && transportCurrentSubtuneIndex < (transportSubtuneCount - 1),
            canOpenSubtuneSelector = transportSubtuneCount > 1,
            canOpenPlaylistSelector = activePlaylist?.entries?.isNotEmpty() == true,
            onOpenPlaylistSelector = { showPlaylistSelectorDialog = true },
            currentSubtuneIndex = transportCurrentSubtuneIndex,
            subtuneCount = transportSubtuneCount,
            titleCurrentSubtuneIndex = titleCurrentSubtuneIndex,
            titleSubtuneCount = titleSubtuneCount,
            subtuneTitleClickable = subtuneTitleClickable,
            onCycleRepeatMode = { runtimeDelegates.cycleRepeatMode() },
        )
        AppNavigationPlaybackDialogsSection(
            prefs = prefs,
            volumeDatabase = volumeDatabase,
            selectedFile = selectedFile,
            lastUsedCoreName = lastUsedCoreName,
            metadataChannelCount = metadataChannelCount,
            manualOpenDelegates = manualOpenDelegates,
            playbackStateDelegates = playbackStateDelegates,
            onCancelRemoteLoadJob = {
                manualOpenDelegates.cancelPendingManualInputSelection()
                settingsStates.remoteLoadJob.value?.cancel()
            },
            showUrlOrPathDialog = settingsStates.showUrlOrPathDialog.value,
            urlOrPathInput = settingsStates.urlOrPathInput.value,
            urlOrPathForceCaching = settingsStates.urlOrPathForceCaching.value,
            onUrlOrPathInputChanged = { settingsStates.urlOrPathInput.value = it },
            onUrlOrPathForceCachingChanged = { settingsStates.urlOrPathForceCaching.value = it },
            onShowUrlOrPathDialogChanged = { settingsStates.showUrlOrPathDialog.value = it },
            remoteLoadUiState = settingsStates.remoteLoadUiState.value,
            onRemoteLoadUiStateChanged = { settingsStates.remoteLoadUiState.value = it },
            showSoxExperimentalDialog = settingsStates.showSoxExperimentalDialog.value,
            onShowSoxExperimentalDialogChanged = { settingsStates.showSoxExperimentalDialog.value = it },
            showSubtuneSelectorDialog = showSubtuneSelectorDialog,
            subtuneEntries = subtuneEntries,
            currentSubtuneIndex = currentSubtuneIndex,
            onShowSubtuneSelectorDialogChanged = { showSubtuneSelectorDialog = it },
            showPlaylistSelectorDialog = showPlaylistSelectorDialog,
            playlistDialogTitle = "Playlist",
            playlistDialogSubtitle = activePlaylist?.title,
            playlistDialogShuffleActive = activePlaylistShuffleActive,
            playlistEntries = activePlaylist?.entries.orEmpty(),
            currentPlaylistEntryId = activePlaylistEntryId,
            onShowPlaylistSelectorDialogChanged = { showPlaylistSelectorDialog = it },
            onSelectPlaylistEntry = { playPlaylistEntryAction(it, activePlaylist, isPlayerExpanded) },
            playlistLibraryState = playlistLibraryState,
            onPlaylistLibraryStateChanged = onPlaylistLibraryStateChanged,
            activePlaylist = activePlaylist,
            onActivePlaylistChanged = { activePlaylist = it },
            browserPlaylistPrompt = browserPlaylistPrompt,
            showAudioEffectsDialog = showAudioEffectsDialog,
            tempMasterVolumeDb = tempMasterVolumeDb,
            tempPluginVolumeDb = tempPluginVolumeDb,
            tempSongVolumeDb = tempSongVolumeDb,
            tempIgnoreCoreVolumeForSong = tempIgnoreCoreVolumeForSong,
            tempForceMono = tempForceMono,
            masterVolumeDb = masterVolumeDb,
            songVolumeDb = songVolumeDb,
            ignoreCoreVolumeForSong = ignoreCoreVolumeForSong,
            forceMono = forceMono,
            onTempMasterVolumeDbChanged = { tempMasterVolumeDb = it },
            onTempPluginVolumeDbChanged = { tempPluginVolumeDb = it },
            onTempSongVolumeDbChanged = { tempSongVolumeDb = it },
            onTempIgnoreCoreVolumeForSongChanged = { tempIgnoreCoreVolumeForSong = it },
            onTempForceMonoChanged = { tempForceMono = it },
            onMasterVolumeDbChanged = { masterVolumeDb = it },
            onPluginVolumeDbChanged = { pluginVolumeDb = it },
            onSongVolumeDbChanged = { songVolumeDb = it },
            onIgnoreCoreVolumeForSongChanged = { ignoreCoreVolumeForSong = it },
            onForceMonoChanged = { forceMono = it },
            onShowAudioEffectsDialogChanged = { showAudioEffectsDialog = it }
        )
    }

    val settingsPluginCoreActions = buildSettingsPluginCoreActionsFromStateHolders(
        settingsStates = settingsStates,
        onOpenVgmPlayChipSettings = {
            openSettingsRoute(SettingsRoute.PluginVgmPlayChipSettings, false)
        },
        onOpenSoundFonts = {
            openSettingsRoute(SettingsRoute.SoundFont, false)
        },
        onPluginSelected = { pluginName ->
            selectedPluginName = pluginName
            openSettingsRoute(SettingsRoute.PluginDetail, false)
        },
        onPluginEnabledChanged = { pluginName, enabled ->
            NativeBridge.setDecoderEnabled(pluginName, enabled)
            savePluginConfiguration(prefs, pluginName)
            decoderIconHintsVersion++
        },
        onPluginPriorityChanged = { pluginName, priority ->
            NativeBridge.setDecoderPriority(pluginName, priority)
            normalizeDecoderPriorityValues()
            persistAllPluginConfigurations(prefs)
            decoderIconHintsVersion++
        },
        onPluginPriorityOrderChanged = { orderedPluginNames ->
            applyDecoderPriorityOrder(orderedPluginNames, prefs)
            decoderIconHintsVersion++
        },
        onPluginExtensionsChanged = { pluginName, extensions ->
            NativeBridge.setDecoderEnabledExtensions(pluginName, extensions)
            savePluginConfiguration(prefs, pluginName)
            decoderIconHintsVersion++
        }
    )
    val settingsScreenActions = buildMainActivitySettingsScreenActions(
        context = context,
        prefs = prefs,
        appScope = appScope,
        volumeDatabase = volumeDatabase,
        settingsStates = settingsStates,
        settingsPluginCoreActions = settingsPluginCoreActions,
        onBack = {
            if (!popSettingsRoute()) {
                exitSettingsToReturnView()
            }
        },
        openSettingsRoute = openSettingsRoute,
        onOpenAudioEffects = {
            openAudioEffectsDialogFromSettings(
                masterVolumeDb = masterVolumeDb,
                pluginVolumeDb = pluginVolumeDb,
                songVolumeDb = songVolumeDb,
                ignoreCoreVolumeForSong = ignoreCoreVolumeForSong,
                forceMono = forceMono,
                onTempMasterVolumeDbChanged = { tempMasterVolumeDb = it },
                onTempPluginVolumeDbChanged = { tempPluginVolumeDb = it },
                onTempSongVolumeDbChanged = { tempSongVolumeDb = it },
                onTempIgnoreCoreVolumeForSongChanged = { tempIgnoreCoreVolumeForSong = it },
                onTempForceMonoChanged = { tempForceMono = it },
                onShowAudioEffectsDialogChanged = { showAudioEffectsDialog = it }
            )
        },
        masterVolumeDb = masterVolumeDb,
        onMasterVolumeDbChanged = { masterVolumeDb = it },
        pluginVolumeDb = pluginVolumeDb,
        onPluginVolumeDbChanged = { pluginVolumeDb = it },
        songVolumeDb = songVolumeDb,
        onSongVolumeDbChanged = { songVolumeDb = it },
        ignoreCoreVolumeForSong = ignoreCoreVolumeForSong,
        onIgnoreCoreVolumeForSongChanged = { ignoreCoreVolumeForSong = it },
        forceMono = forceMono,
        onForceMonoChanged = { forceMono = it },
        refreshCachedSourceFiles = refreshCachedSourceFiles,
        refreshStreamingCachedSourceFiles = refreshStreamingCachedSourceFiles,
        launchCacheExportDirectoryPicker = { cacheExportDirectoryLauncher.launch(null) },
        selectedFile = selectedFile,
        activePlaylist = activePlaylist,
        playlistLibraryState = playlistLibraryState,
        onAutoPlayOnTrackSelectChanged = { autoPlayOnTrackSelect = it },
        onOpenPlayerOnTrackSelectChanged = { openPlayerOnTrackSelect = it },
        onAutoPlayNextTrackOnEndChanged = { autoPlayNextTrackOnEnd = it },
        onPreloadNextCachedRemoteTrackChanged = { preloadNextCachedRemoteTrack = it },
        onPlaylistWrapNavigationChanged = { playlistWrapNavigation = it },
        onPreviousRestartsAfterThresholdChanged = { previousRestartsAfterThreshold = it },
        onFadePauseResumeChanged = { fadePauseResume = it },
        onAudioFocusInterruptChanged = { audioFocusInterrupt = it },
        onAudioDuckingChanged = { audioDucking = it },
        onPersistRepeatModeChanged = { persistRepeatMode = it },
        themeMode = themeMode,
        onThemeModeChanged = onThemeModeChanged,
        onUseMonetChanged = onUseMonetChanged,
        rememberBrowserLocation = rememberBrowserLocation,
        onRememberBrowserLocationChanged = { rememberBrowserLocation = it },
        onShowParentDirectoryEntryChanged = { showParentDirectoryEntry = it },
        onShowFileIconChipBackgroundChanged = { showFileIconChipBackground = it },
        onSortArchivesBeforeFilesChanged = { sortArchivesBeforeFiles = it },
        onBrowserNameSortModeChanged = { browserNameSortMode = it },
        onRecentFoldersLimitChanged = { recentFoldersLimit = it },
        onRecentFilesLimitChanged = { recentFilesLimit = it },
        onPressBackTwiceToExitChanged = { pressBackTwiceToExit = it },
        onKeepScreenOnChanged = { keepScreenOn = it },
        onPlayerArtworkCornerRadiusDpChanged = { playerArtworkCornerRadiusDp = it },
        onShowAudioOutputRouteChipChanged = { showAudioOutputRouteChip = it },
        onCanvasTapToSeekSecondsChanged = { canvasTapToSeekSeconds = it },
        onFilenameDisplayModeChanged = { filenameDisplayMode = it },
        onFilenameOnlyWhenTitleMissingChanged = { filenameOnlyWhenTitleMissing = it },
        onUnknownTrackDurationSecondsChanged = { unknownTrackDurationSeconds = it },
        onEndFadeApplyToAllTracksChanged = { endFadeApplyToAllTracks = it },
        onEndFadeDurationMsChanged = { endFadeDurationMs = it },
        onEndFadeCurveChanged = { endFadeCurve = it },
        onVisualizationModeChanged = { setVisualizationMode(it) },
        onEnabledVisualizationModesChanged = { setEnabledVisualizationModes(it) },
        onVisualizationPerformanceModeChanged = { visualizationPerformanceMode = it },
        onVisualizationShowDebugInfoChanged = { visualizationShowDebugInfo = it },
        onVisualizationKeepScreenOnChanged = { visualizationKeepScreenOn = it },
        onVisualizationBarCountChanged = { visualizationBarCount = it },
        onVisualizationBarSmoothingPercentChanged = { visualizationBarSmoothingPercent = it },
        onVisualizationBarRoundnessDpChanged = { visualizationBarRoundnessDp = it },
        onVisualizationBarOverlayArtworkChanged = { visualizationBarOverlayArtwork = it },
        onVisualizationBarUseThemeColorChanged = { visualizationBarUseThemeColor = it },
        onVisualizationBarRenderBackendChanged = { visualizationBarRenderBackend = it },
        onVisualizationOscStereoChanged = { visualizationOscStereo = it },
        onVisualizationVuAnchorChanged = { visualizationVuAnchor = it },
        onVisualizationVuUseThemeColorChanged = { visualizationVuUseThemeColor = it },
        onVisualizationVuSmoothingPercentChanged = { visualizationVuSmoothingPercent = it },
        onVisualizationVuRenderBackendChanged = { visualizationVuRenderBackend = it },
        defaultScopeTextSizeSp = defaultScopeTextSizeSp,
        onRecentFoldersChanged = { recentFolders = it },
        onRecentPlayedFilesChanged = { recentPlayedFiles = it },
        onNetworkNodesChanged = { networkNodes = it },
        preferredRepeatMode = preferredRepeatMode,
        onPreferredRepeatModeChanged = { preferredRepeatMode = it },
        lastBrowserLocationId = lastBrowserLocationId,
        onLastBrowserLocationIdChanged = { lastBrowserLocationId = it },
        lastBrowserDirectoryPath = lastBrowserDirectoryPath,
        onLastBrowserDirectoryPathChanged = { lastBrowserDirectoryPath = it }
    )
    val settingsRouteContent: @Composable (androidx.compose.foundation.layout.PaddingValues) -> Unit = { mainPadding ->
        MainSettingsRouteSection(
            mainPadding = mainPadding,
            route = settingsRoute,
            bottomContentPadding = miniPlayerListInset,
            state = buildSettingsScreenStateFromStateHolders(
                selectedPluginName = selectedPluginName,
                autoPlayOnTrackSelect = autoPlayOnTrackSelect,
                openPlayerOnTrackSelect = openPlayerOnTrackSelect,
                autoPlayNextTrackOnEnd = autoPlayNextTrackOnEnd,
                preloadNextCachedRemoteTrack = preloadNextCachedRemoteTrack,
                playlistWrapNavigation = playlistWrapNavigation,
                previousRestartsAfterThreshold = previousRestartsAfterThreshold,
                fadePauseResume = fadePauseResume,
                audioFocusInterrupt = audioFocusInterrupt,
                audioDucking = audioDucking,
                persistRepeatMode = persistRepeatMode,
                themeMode = themeMode,
                useMonet = useMonet,
                monetAvailable = monetAvailable,
                rememberBrowserLocation = rememberBrowserLocation,
                showParentDirectoryEntry = showParentDirectoryEntry,
                showFileIconChipBackground = showFileIconChipBackground,
                sortArchivesBeforeFiles = sortArchivesBeforeFiles,
                browserNameSortMode = browserNameSortMode,
                recentFoldersLimit = recentFoldersLimit,
                recentFilesLimit = recentFilesLimit,
                pressBackTwiceToExit = pressBackTwiceToExit,
                keepScreenOn = keepScreenOn,
                playerArtworkCornerRadiusDp = playerArtworkCornerRadiusDp,
                showAudioOutputRouteChip = showAudioOutputRouteChip,
                canvasTapToSeekSeconds = canvasTapToSeekSeconds,
                filenameDisplayMode = filenameDisplayMode,
                filenameOnlyWhenTitleMissing = filenameOnlyWhenTitleMissing,
                unknownTrackDurationSeconds = unknownTrackDurationSeconds,
                endFadeApplyToAllTracks = endFadeApplyToAllTracks,
                endFadeDurationMs = endFadeDurationMs,
                endFadeCurve = endFadeCurve,
                visualizationMode = visualizationMode,
                enabledVisualizationModes = enabledVisualizationModes,
                visualizationPerformanceMode = visualizationPerformanceMode,
                visualizationShowDebugInfo = visualizationShowDebugInfo,
                visualizationKeepScreenOn = visualizationKeepScreenOn,
                visualizationBarCount = visualizationBarCount,
                visualizationBarSmoothingPercent = visualizationBarSmoothingPercent,
                visualizationBarRoundnessDp = visualizationBarRoundnessDp,
                visualizationBarOverlayArtwork = visualizationBarOverlayArtwork,
                visualizationBarUseThemeColor = visualizationBarUseThemeColor,
                visualizationBarRenderBackend = visualizationBarRenderBackend,
                visualizationOscStereo = visualizationOscStereo,
                visualizationVuAnchor = visualizationVuAnchor,
                visualizationVuUseThemeColor = visualizationVuUseThemeColor,
                visualizationVuSmoothingPercent = visualizationVuSmoothingPercent,
                visualizationVuRenderBackend = visualizationVuRenderBackend,
                ffmpegCapabilities = ffmpegCapabilities,
                openMptCapabilities = openMptCapabilities,
                vgmPlayCapabilities = vgmPlayCapabilities,
                settingsStates = settingsStates
            ),
            actions = settingsScreenActions
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        val browserLaunchState = browserNavigator.launchState
        val browserLaunchDirectory = browserLaunchState.directoryPath.orEmpty()
        val keepRemoteBrowserComposed =
            currentView == MainView.Browser &&
                (
                    browserLaunchState.smbSourceNodeId != null ||
                        browserLaunchState.httpSourceNodeId != null ||
                        browserLaunchDirectory.startsWith("smb://", ignoreCase = true) ||
                        browserLaunchDirectory.startsWith("http://", ignoreCase = true) ||
                        browserLaunchDirectory.startsWith("https://", ignoreCase = true)
                    )
        // Keep home mounted for the whole expanded session: (re)mounting it
        // at drag/exit start drops frames mid-gesture.
        val shouldComposeBackgroundContent =
            keepRemoteBrowserComposed ||
                isPlayerExpanded ||
                playerTransition.collapseDragInProgress ||
                !playerTransition.expandedOverlayCurrentVisible ||
                !playerTransition.expandedOverlaySettledVisible
        val backgroundContentStateHolder = rememberSaveableStateHolder()
        val openBrowser: (BrowserOpenRequest) -> Unit = { request ->
            browserNavigator.open(
                request = request,
                keepHistory = currentView == MainView.Browser
            )
        }
        val openPlayerSurfaceAction: () -> Unit = {
            isPlayerSurfaceVisible = true
            isPlayerExpanded = true
            playerTransition.collapseFromSwipe = false
            playerTransition.collapseDragInProgress = false
            playerTransition.expandedOverlayCurrentVisible = false
            playerTransition.expandedOverlaySettledVisible = false
            playerTransition.expandFromMiniDrag = false
            playerTransition.miniExpandPreviewProgress = 0f
            playerTransition.miniExpandPreviewActive = false
        }
        val sortedFavoriteEntries = remember(playlistLibraryState.favorites, favoritesSortMode) {
            sortPlaylistEntries(
                entries = playlistLibraryState.favorites,
                sortMode = favoritesSortMode
            )
        }
        val favoritesPlaybackPlaylist = remember(sortedFavoriteEntries) {
            buildFavoritesPlaybackPlaylist(sortedFavoriteEntries)
        }
        val syncActiveFavoritesContextAfterMutation: (List<PlaylistTrackEntry>) -> Unit = { favorites ->
            val sortedFavorites = sortPlaylistEntries(
                entries = favorites,
                sortMode = favoritesSortMode
            )
            if (activePlaylist?.id == "__favorites__") {
                if (sortedFavorites.isEmpty()) {
                    activePlaylist = null
                    activePlaylistEntryId = null
                    activePlaylistShuffleActive = false
                    pendingPlaylistSubtuneSelection = null
                } else if (!activePlaylistShuffleActive) {
                    activePlaylist = buildFavoritesPlaybackPlaylist(sortedFavorites)
                    val retainedEntry = activePlaylistEntryId?.let { currentId ->
                        sortedFavorites.firstOrNull { it.id == currentId }
                    }
                    val retainedMatches = retainedEntry != null && playlistEntryMatchesPlayback(
                        entry = retainedEntry,
                        activeSourceId = currentTrackPathOrUrl,
                        currentSubtuneIndex = currentSubtuneIndex
                    )
                    activePlaylistEntryId = if (retainedMatches) {
                        retainedEntry?.id
                    } else {
                        val playbackMatchedEntryId = sortedFavorites.firstOrNull { entry ->
                            playlistEntryMatchesPlayback(
                                entry = entry,
                                activeSourceId = currentTrackPathOrUrl,
                                currentSubtuneIndex = currentSubtuneIndex
                            )
                        }?.id
                        playbackMatchedEntryId ?: retainedEntry?.id ?: sortedFavorites.first().id
                    }
                }
            }
        }
        LaunchedEffect(favoritesSortMode, playlistLibraryState.favorites, activePlaylist?.id) {
            syncActiveFavoritesContextAfterMutation(playlistLibraryState.favorites)
        }
        val syncActiveStoredPlaylistContextAfterMutation: (String) -> Unit = { playlistId ->
            val updatedPlaylist = playlistLibraryState.playlists.firstOrNull { it.id == playlistId }
            if (activePlaylist?.id == playlistId && activePlaylistShuffleActive && updatedPlaylist != null) {
                activePlaylist = activePlaylist?.copy(effectChain = updatedPlaylist.effectChain)
            } else if (activePlaylist?.id == playlistId && !activePlaylistShuffleActive) {
                if (updatedPlaylist == null || updatedPlaylist.entries.isEmpty()) {
                    activePlaylist = null
                    activePlaylistEntryId = null
                    activePlaylistShuffleActive = false
                    pendingPlaylistSubtuneSelection = null
                } else {
                    activePlaylist = updatedPlaylist
                    val retainedEntry = activePlaylistEntryId?.let { currentId ->
                        updatedPlaylist.entries.firstOrNull { it.id == currentId }
                    }
                    val retainedMatches = retainedEntry != null && playlistEntryMatchesPlayback(
                        entry = retainedEntry,
                        activeSourceId = currentTrackPathOrUrl,
                        currentSubtuneIndex = currentSubtuneIndex
                    )
                    activePlaylistEntryId = if (retainedMatches) {
                        retainedEntry?.id
                    } else {
                        val playbackMatchedEntryId = updatedPlaylist.entries.firstOrNull { entry ->
                            playlistEntryMatchesPlayback(
                                entry = entry,
                                activeSourceId = currentTrackPathOrUrl,
                                currentSubtuneIndex = currentSubtuneIndex
                            )
                        }?.id
                        playbackMatchedEntryId ?: retainedEntry?.id ?: updatedPlaylist.entries.first().id
                    }
                }
            }
        }
        if (shouldComposeBackgroundContent) {
            backgroundContentStateHolder.SaveableStateProvider("main_background_content") {
                Box(modifier = Modifier.fillMaxSize()) {
                    AppNavigationMainContentHost(
                        currentView = currentView,
                        mainContentFocusRequester = mainContentFocusRequester,
                        canFocusMiniPlayer = isPlayerSurfaceVisible && !isPlayerExpanded,
                        requestMiniPlayerFocus = { miniPlayerFocusRequester.requestFocus() },
                        onHardwareNavigationInput = { showMiniPlayerFocusHighlight = true },
                        onTouchInteraction = { showMiniPlayerFocusHighlight = false },
                        onOpenPlayerSurface = openPlayerSurfaceAction,
                        onHomeRequested = { currentView = MainView.Home },
                        onSettingsRequested = {
                            settingsReturnView =
                                (if (currentView == MainView.Settings) settingsReturnView else currentView)
                                    .takeUnless { it == MainView.Settings }
                                    ?: MainView.Home
                            openSettingsRoute(SettingsRoute.Root, true)
                            currentView = MainView.Settings
                        },
                        onOpenLibrarySettings = {
                            settingsReturnView =
                                (if (currentView == MainView.Settings) settingsReturnView else currentView)
                                    .takeUnless { it == MainView.Settings }
                                    ?: MainView.Home
                            openSettingsRoute(SettingsRoute.Library, true)
                            currentView = MainView.Settings
                        },
                        context = context,
                        prefs = prefs,
                        currentPlaybackSourceId = settingsStates.currentPlaybackSourceId.value,
                        currentPlaybackRequestUrl = currentPlaybackRequestUrl,
                        selectedFile = selectedFile,
                        playingPlaylistFile = activePlaylistBrowserFile,
                        metadataTitle = effectiveMetadataTitle,
                        metadataArtist = effectiveMetadataArtist,
                        isPlaying = isPlaying,
                        currentSubtuneIndex = currentSubtuneIndex,
                        recentFolders = recentFolders,
                        recentPlayedFiles = recentPlayedFiles,
                        recentFoldersLimit = recentFoldersLimit,
                        recentFilesLimit = recentFilesLimit,
                        playlistLibraryState = playlistLibraryState,
                        libraryAlbumDetail = libraryDetail.albumDetail,
                        libraryArtistAlbums = libraryDetail.artistAlbums,
                        selectedArtistName = libraryDetail.selectedArtistName,
                        surfaceState = librarySurfaceState,
                        activePlaylist = activePlaylist,
                        activePlaylistEntryId = activePlaylistEntryId,
                        favoritesSortMode = favoritesSortMode,
                        onOpenLibraryAlbum = { albumName, _ ->
                            libraryDetail.selectedAlbumName = albumName
                        },
                        onOpenLibraryArtist = { artistName ->
                            libraryDetail.selectedArtistName = artistName
                        },
                        onPlayLibraryTracks = onPlayLibraryTracksAction,
                        onShuffleLibraryTracks = onShuffleLibraryTracksAction,
                        onAddLibraryTracksToFavorites = onAddLibraryTracksToFavoritesAction,
                        onRemoveLibraryTracksFromFavorites = onRemoveLibraryTracksFromFavoritesAction,
                        onAddLibraryTracksToPlaylist = onAddLibraryTracksToPlaylistAction,
                        networkNodes = networkNodes,
                        storageDescriptors = storageDescriptors,
                        miniPlayerListInset = miniPlayerListInset,
                        openPlayerOnTrackSelect = openPlayerOnTrackSelect,
                        autoPlayOnTrackSelect = autoPlayOnTrackSelect,
                        trackLoadDelegates = trackLoadDelegates,
                        manualOpenDelegates = manualOpenDelegates,
                        runtimeDelegates = runtimeDelegates,
                        onRecentFoldersChanged = { recentFolders = it },
                        onRecentPlayedFilesChanged = { recentPlayedFiles = it },
                        onPlaylistLibraryStateChanged = onPlaylistLibraryStateChanged,
                        onFavoritesSortModeChange = { mode ->
                            favoritesSortMode = mode
                            prefs.edit().putString(AppPreferenceKeys.FAVORITES_SORT_MODE, mode.storageValue).apply()
                        },
                        onOpenFavorite = { entry ->
                            openPlaylistEntry(
                                context = context,
                                entry = entry,
                                playlist = favoritesPlaybackPlaylist,
                                trackLoadDelegates = trackLoadDelegates,
                                manualOpenDelegates = manualOpenDelegates,
                                autoPlayOnTrackSelect = true,
                                openPlayerOnTrackSelect = openPlayerOnTrackSelect,
                                onActivePlaylistChanged = {
                                    activePlaylist = it
                                    activePlaylistShuffleActive = false
                                },
                                onActivePlaylistEntryIdChanged = { activePlaylistEntryId = it },
                                onPendingPlaylistSubtuneSelectionChanged = { pendingPlaylistSubtuneSelection = it }
                            )
                        },
                onPlayStoredPlaylist = { playlist ->
                    corePlaybackSession.activate(playlist, shuffle = false)
                    playlist.entries.firstOrNull()?.let { entry ->
                        playPlaylistEntryAction(entry, playlist, null)
                    }
                },
                onShuffleStoredPlaylist = { playlist ->
                    val shuffledPlaylist = corePlaybackSession.activate(playlist, shuffle = true)
                    shuffledPlaylist.entries.firstOrNull()?.let { entry ->
                        playPlaylistEntryAction(entry, shuffledPlaylist, null)
                    }
                },
                onOpenStoredPlaylistEntry = { entry, playlist ->
                    corePlaybackSession.activate(playlist, shuffle = false, entryId = entry.id)
                    playPlaylistEntryAction(entry, playlist, null)
                },
                onPlayFavoritePlaylist = {
                    val firstEntry = sortedFavoriteEntries.firstOrNull()
                    if (firstEntry == null) {
                        Toast.makeText(context, "Favorites is empty", Toast.LENGTH_SHORT).show()
                    } else {
                        openPlaylistEntry(
                            context = context,
                            entry = firstEntry,
                            playlist = favoritesPlaybackPlaylist,
                            trackLoadDelegates = trackLoadDelegates,
                            manualOpenDelegates = manualOpenDelegates,
                            autoPlayOnTrackSelect = true,
                            openPlayerOnTrackSelect = openPlayerOnTrackSelect,
                            onActivePlaylistChanged = {
                                activePlaylist = it
                                activePlaylistShuffleActive = false
                            },
                            onActivePlaylistEntryIdChanged = { activePlaylistEntryId = it },
                            onPendingPlaylistSubtuneSelectionChanged = { pendingPlaylistSubtuneSelection = it }
                        )
                    }
                },
                onShuffleFavoritePlaylist = {
                    val shuffledPlaylist = corePlaybackSession.activate(
                        buildFavoritesPlaybackPlaylist(sortedFavoriteEntries), shuffle = true
                    )
                    shuffledPlaylist.entries.firstOrNull()?.let { entry ->
                        openPlaylistEntry(
                            context = context,
                            entry = entry,
                            playlist = shuffledPlaylist,
                            trackLoadDelegates = trackLoadDelegates,
                            manualOpenDelegates = manualOpenDelegates,
                            autoPlayOnTrackSelect = true,
                            openPlayerOnTrackSelect = openPlayerOnTrackSelect,
                            onActivePlaylistChanged = { activePlaylist = it },
                            onActivePlaylistEntryIdChanged = { activePlaylistEntryId = it },
                            onPendingPlaylistSubtuneSelectionChanged = { pendingPlaylistSubtuneSelection = it }
                        )
                    }
                },
                onDeleteAllFavorites = {
                    if (playlistLibraryState.favorites.isNotEmpty()) {
                        val updatedState = playlistLibraryState.copy(favorites = emptyList())
                        onPlaylistLibraryStateChanged(updatedState)
                        syncActiveFavoritesContextAfterMutation(updatedState.favorites)
                        Toast.makeText(context, "Favorites cleared", Toast.LENGTH_SHORT).show()
                    }
                },
                onDeleteFavoriteTrack = { entry ->
                    val updatedState = removeFavoriteTrack(playlistLibraryState, entry.id)
                    if (updatedState != playlistLibraryState) {
                        onPlaylistLibraryStateChanged(updatedState)
                        syncActiveFavoritesContextAfterMutation(updatedState.favorites)
                        Toast.makeText(context, "Removed from favorites", Toast.LENGTH_SHORT).show()
                    }
                },
                onDeleteFavoriteTracks = { entryIds ->
                    if (entryIds.isNotEmpty()) {
                        val updatedState = removeFavoriteTracks(playlistLibraryState, entryIds)
                        if (updatedState != playlistLibraryState) {
                            onPlaylistLibraryStateChanged(updatedState)
                            syncActiveFavoritesContextAfterMutation(updatedState.favorites)
                            val msg = if (entryIds.size == 1) "Removed track from favorites" else "Removed ${entryIds.size} tracks from favorites"
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                onMoveFavoriteTrack = { entry, offset ->
                    val updatedState = moveFavoriteTrack(playlistLibraryState, entry.id, offset)
                    if (updatedState != playlistLibraryState) {
                        onPlaylistLibraryStateChanged(updatedState)
                        syncActiveFavoritesContextAfterMutation(updatedState.favorites)
                    }
                },
                onCreatePlaylist = { title ->
                    val playlist = StoredPlaylist(
                        id = java.util.UUID.randomUUID().toString(),
                        title = title,
                        format = PlaylistStoredFormat.Internal,
                        sourceIdHint = null,
                        entries = emptyList(),
                        updatedAtMs = System.currentTimeMillis()
                    )
                    onPlaylistLibraryStateChanged(
                        playlistLibraryState.copy(playlists = listOf(playlist) + playlistLibraryState.playlists)
                    )
                    Toast.makeText(context, "Playlist created", Toast.LENGTH_SHORT).show()
                    playlist.id
                },
                onDeleteStoredPlaylist = { playlistId ->
                    val updatedState = removeStoredPlaylist(playlistLibraryState, playlistId)
                    if (updatedState != playlistLibraryState) {
                        onPlaylistLibraryStateChanged(updatedState)
                        if (activePlaylist?.id == playlistId) {
                            activePlaylist = null
                            activePlaylistEntryId = null
                            activePlaylistShuffleActive = false
                            pendingPlaylistSubtuneSelection = null
                        }
                        Toast.makeText(context, "Playlist deleted", Toast.LENGTH_SHORT).show()
                    }
                },
                onRenameStoredPlaylist = { playlistId, newTitle ->
                    val updatedState = renameStoredPlaylist(playlistLibraryState, playlistId, newTitle)
                    if (updatedState != playlistLibraryState) {
                        onPlaylistLibraryStateChanged(updatedState)
                        if (activePlaylist?.id == playlistId) {
                            activePlaylist = activePlaylist?.copy(
                                title = newTitle.trim(),
                                updatedAtMs = System.currentTimeMillis()
                            )
                        }
                        Toast.makeText(context, "Playlist renamed", Toast.LENGTH_SHORT).show()
                    }
                },
                onTogglePinStoredPlaylist = { playlistId ->
                    val target = playlistLibraryState.playlists.firstOrNull { it.id == playlistId }
                    if (target != null) {
                        val newPinned = !target.isPinned
                        val updatedState = setStoredPlaylistPinned(playlistLibraryState, playlistId, newPinned)
                        if (updatedState != playlistLibraryState) {
                            onPlaylistLibraryStateChanged(updatedState)
                            if (activePlaylist?.id == playlistId) {
                                activePlaylist = activePlaylist?.copy(
                                    isPinned = newPinned,
                                    updatedAtMs = System.currentTimeMillis()
                                )
                            }
                            Toast.makeText(
                                context,
                                if (newPinned) "Pinned to top" else "Unpinned from top",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                },
                onDeleteStoredPlaylistEntry = { entry, playlistId ->
                    val updatedState = removeStoredPlaylistEntry(playlistLibraryState, playlistId, entry.id)
                    if (updatedState != playlistLibraryState) {
                        onPlaylistLibraryStateChanged(updatedState)
                        syncActiveStoredPlaylistContextAfterMutation(playlistId)
                        Toast.makeText(context, "Removed from playlist", Toast.LENGTH_SHORT).show()
                    }
                },
                onDeleteStoredPlaylistEntries = { playlistId, entryIds ->
                    if (entryIds.isNotEmpty()) {
                        val updatedState = removeStoredPlaylistEntries(playlistLibraryState, playlistId, entryIds)
                        if (updatedState != playlistLibraryState) {
                            onPlaylistLibraryStateChanged(updatedState)
                            syncActiveStoredPlaylistContextAfterMutation(playlistId)
                            val msg = if (entryIds.size == 1) "Removed track from playlist" else "Removed ${entryIds.size} tracks from playlist"
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                onMoveStoredPlaylistEntry = { entry, playlistId, offset ->
                    val updatedState = moveStoredPlaylistEntry(playlistLibraryState, playlistId, entry.id, offset)
                    if (updatedState != playlistLibraryState) {
                        onPlaylistLibraryStateChanged(updatedState)
                        syncActiveStoredPlaylistContextAfterMutation(playlistId)
                    }
                },
                onDeleteAllStoredPlaylistEntries = { playlistId ->
                    val target = playlistLibraryState.playlists.firstOrNull { it.id == playlistId }
                    if (target != null && target.entries.isNotEmpty()) {
                        val updatedState = clearStoredPlaylistEntries(playlistLibraryState, playlistId)
                        onPlaylistLibraryStateChanged(updatedState)
                        syncActiveStoredPlaylistContextAfterMutation(playlistId)
                        Toast.makeText(context, "Playlist cleared", Toast.LENGTH_SHORT).show()
                    }
                },
                onAppendStoredPlaylistEntries = { playlistId, newEntries ->
                    if (newEntries.isNotEmpty()) {
                        val target = playlistLibraryState.playlists.firstOrNull { it.id == playlistId }
                        if (target != null) {
                            val updatedState = appendStoredPlaylistEntries(playlistLibraryState, playlistId, newEntries)
                            onPlaylistLibraryStateChanged(updatedState)
                            syncActiveStoredPlaylistContextAfterMutation(playlistId)
                            Toast.makeText(
                                context,
                                if (newEntries.size == 1) "Added track to playlist" else "Added ${newEntries.size} tracks to playlist",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                },
                onPlayFavoriteTrackAsCached = { entry ->
                    val normalizedSource = normalizeSourceIdentity(entry.source) ?: entry.source
                    val cachedFile = findExistingCachedFileForSource(
                        cacheRoot = File(context.cacheDir, REMOTE_SOURCE_CACHE_DIR),
                        url = normalizedSource
                    )?.takeIf { it.exists() && it.isFile }
                    if (cachedFile == null) {
                        Toast.makeText(context, "No cached file available", Toast.LENGTH_SHORT).show()
                    } else {
                        activePlaylist = favoritesPlaybackPlaylist
                        activePlaylistEntryId = entry.id
                        activePlaylistShuffleActive = false
                        pendingPlaylistSubtuneSelection =
                            entry.subtuneIndex?.let { PendingPlaylistSubtuneSelection(entry.source, it) }
                        trackLoadDelegates.applyTrackSelection(
                            file = cachedFile,
                            autoStart = true,
                            expandOverride = openPlayerOnTrackSelect,
                            sourceIdOverride = entry.source,
                            initialSubtuneIndex = entry.subtuneIndex
                        )
                    }
                },
                onRemoveSourceFromPlaylist = { source, playlistId ->
                    if (playlistId == FAVORITES_PLAYLIST_ID) {
                        val matching = playlistLibraryState.favorites.filter { entry ->
                            entry.subtuneIndex == null && samePath(entry.source, source)
                        }
                        if (matching.isNotEmpty()) {
                            val updatedState = playlistLibraryState.copy(
                                favorites = playlistLibraryState.favorites.filterNot { entry ->
                                    matching.any { it.id == entry.id }
                                }
                            )
                            onPlaylistLibraryStateChanged(updatedState)
                            syncActiveFavoritesContextAfterMutation(updatedState.favorites)
                            Toast.makeText(context, "Removed from favorites", Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        val target = playlistLibraryState.playlists.firstOrNull { it.id == playlistId }
                        val entryId = target?.entries?.firstOrNull { entry ->
                            entry.subtuneIndex == null && samePath(entry.source, source)
                        }?.id
                        if (entryId != null) {
                            val updatedState = removeStoredPlaylistEntry(playlistLibraryState, playlistId, entryId)
                            onPlaylistLibraryStateChanged(updatedState)
                            syncActiveStoredPlaylistContextAfterMutation(playlistId)
                            Toast.makeText(context, "Removed from playlist", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                onPlayStoredPlaylistTrackAsCached = { entry, playlist ->
                    val normalizedSource = normalizeSourceIdentity(entry.source) ?: entry.source
                    val cachedFile = findExistingCachedFileForSource(
                        cacheRoot = File(context.cacheDir, REMOTE_SOURCE_CACHE_DIR),
                        url = normalizedSource
                    )?.takeIf { it.exists() && it.isFile }
                    if (cachedFile == null) {
                        Toast.makeText(context, "No cached file available", Toast.LENGTH_SHORT).show()
                    } else {
                        activePlaylist = playlist
                        activePlaylistEntryId = entry.id
                        activePlaylistShuffleActive = false
                        pendingPlaylistSubtuneSelection =
                            entry.subtuneIndex?.let { PendingPlaylistSubtuneSelection(entry.source, it) }
                        trackLoadDelegates.applyTrackSelection(
                            file = cachedFile,
                            autoStart = true,
                            expandOverride = openPlayerOnTrackSelect,
                            sourceIdOverride = entry.source,
                            initialSubtuneIndex = entry.subtuneIndex
                        )
                    }
                },
                onOpenFavoriteTrackLocation = { entry ->
                    val localFile = resolvePlaylistEntryLocalFile(entry.source)
                        ?.takeIf { it.exists() && it.isFile }
                    if (localFile == null) {
                        Toast.makeText(context, "Location is only available for local files", Toast.LENGTH_SHORT).show()
                    } else {
                        val parentDirectory = localFile.parentFile
                        if (parentDirectory == null || !parentDirectory.exists()) {
                            Toast.makeText(context, "Unable to resolve file location", Toast.LENGTH_SHORT).show()
                        } else {
                            val locationId = resolveStorageLocationForPath(
                                path = parentDirectory.absolutePath,
                                descriptors = storageDescriptors
                            )
                            openBrowser(
                                browserOpenRequest(
                                    locationId = locationId,
                                    directoryPath = parentDirectory.absolutePath
                                )
                            )
                            currentView = MainView.Browser
                        }
                    }
                },
                onShareFavoriteTrack = { entry ->
                    val localFile = resolvePlaylistEntryLocalFile(entry.source)
                        ?.takeIf { it.exists() && it.isFile }
                    if (localFile == null) {
                        Toast.makeText(context, "Share is only available for local files", Toast.LENGTH_SHORT).show()
                    } else {
                        try {
                            val uri = FileProvider.getUriForFile(
                                context,
                                "${context.packageName}.fileprovider",
                                localFile
                            )
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = guessMimeTypeFromFilename(localFile.name)
                                putExtra(Intent.EXTRA_STREAM, uri)
                                clipData = ClipData.newRawUri(localFile.name, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            val chooser = Intent.createChooser(intent, "Share file").apply {
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(chooser)
                        } catch (_: Throwable) {
                            Toast.makeText(context, "Unable to share file", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                onCopyFavoriteTrackSource = { entry ->
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("URL or path", entry.source))
                    Toast.makeText(context, "Copied URL/path", Toast.LENGTH_SHORT).show()
                },
                onOpenFavoriteTrackInfo = { entry ->
                    openPlayerSurfaceAction()
                    val playingSameEntry = playlistEntryMatchesPlayback(
                        entry = entry,
                        activeSourceId = currentTrackPathOrUrl,
                        currentSubtuneIndex = currentSubtuneIndex
                    )
                    if (playingSameEntry) {
                        externalTrackInfoDialogRequestToken += 1
                    } else {
                        openPlaylistEntry(
                            context = context,
                            entry = entry,
                            playlist = favoritesPlaybackPlaylist,
                            trackLoadDelegates = trackLoadDelegates,
                            manualOpenDelegates = manualOpenDelegates,
                            autoPlayOnTrackSelect = false,
                            openPlayerOnTrackSelect = true,
                            expandOverride = true,
                            onActivePlaylistChanged = {
                                activePlaylist = it
                                activePlaylistShuffleActive = false
                            },
                            onActivePlaylistEntryIdChanged = { activePlaylistEntryId = it },
                            onPendingPlaylistSubtuneSelectionChanged = { pendingPlaylistSubtuneSelection = it }
                        )
                        appScope.launch {
                            delay(140)
                            externalTrackInfoDialogRequestToken += 1
                        }
                    }
                },
                onOpenBrowser = openBrowser,
                onCurrentViewChanged = { currentView = it },
                onOpenUrlOrPathDialog = {
                    settingsStates.urlOrPathInput.value = ""
                    settingsStates.showUrlOrPathDialog.value = true
                },
                isPlayerExpanded = isPlayerExpanded,
                networkCurrentFolderId = networkCurrentFolderId,
                onNetworkCurrentFolderIdChanged = { networkCurrentFolderId = it },
                onNetworkNodesChanged = { updatedNodes ->
                    networkNodes = updatedNodes
                    writeNetworkNodes(prefs, updatedNodes)
                },
                onResolveRemoteSourceMetadata = { sourceId, onSettled ->
                    scheduleNetworkSourceMetadataBackfill(
                        scope = appScope,
                        context = context.applicationContext,
                        sourceId = sourceId,
                        onResolved = { resolvedSource, resolvedTitle, resolvedArtist ->
                            applyNetworkSourceMetadata(resolvedSource, resolvedTitle, resolvedArtist)
                        },
                        onSettled = { onSettled() }
                    )
                },
                onCancelPendingMetadataBackfill = {
                    cancelPendingNetworkSourceMetadataBackfillJobs()
                },
                repository = repository,
                decoderExtensionArtworkHints = decoderExtensionArtworkHints,
                rememberBrowserLocation = rememberBrowserLocation,
                lastBrowserLocationId = lastBrowserLocationId,
                lastBrowserDirectoryPath = lastBrowserDirectoryPath,
                browserLaunchState = browserLaunchState,
                browserFocusRestoreRequestToken = browserFocusRestoreRequestToken,
                showParentDirectoryEntry = showParentDirectoryEntry,
                showFileIconChipBackground = showFileIconChipBackground,
                onVisiblePlayableFilesChanged = { files -> visiblePlayableFiles = files },
                onBrowserLaunchStateChanged = { browserNavigator.updateLaunchState(it) },
                onReturnToNetworkOnBrowserExitChanged = { browserNavigator.updateReturnTarget(it) },
                returnToNetworkOnBrowserExit = browserNavigator.returnToNetworkOnExit,
                onLastBrowserLocationIdChanged = { lastBrowserLocationId = it },
                onLastBrowserDirectoryPathChanged = { lastBrowserDirectoryPath = it },
                onBrowserLocationChanged = { launchState ->
                    val update = buildBrowserLocationChangedUpdate(
                        launchState = launchState,
                        rememberBrowserLocation = rememberBrowserLocation,
                        networkNodes = networkNodes
                    )
                    update.recentFolderUpdate?.let { recent ->
                        runtimeDelegates.addRecentFolderWithTitle(
                            recent.path,
                            recent.locationId,
                            recent.sourceNodeId,
                            recent.title
                        )
                    }
                    browserNavigator.updateLaunchState(
                        launchState.copy(
                            locationId = update.launchLocationId,
                            directoryPath = update.launchDirectoryPath
                        )
                    )
                    if (update.shouldPersistRememberedLocation) {
                        lastBrowserLocationId = update.rememberedLocationId
                        lastBrowserDirectoryPath = update.rememberedDirectoryPath
                        persistRememberedBrowserLaunchState(
                            prefs = prefs,
                            state = BrowserLaunchState(
                                locationId = update.rememberedLocationId,
                                directoryPath = update.rememberedDirectoryPath
                            )
                        )
                    }
                },
                onClearActivePlaylistContext = {
                    activePlaylist = null
                    activePlaylistEntryId = null
                    activePlaylistShuffleActive = false
                    lastStoppedPlaylistResume = null
                    pendingPlaylistSubtuneSelection = null
                    showPlaylistSelectorDialog = false
                },
                onPlaylistFileSelected = { file, hint -> browserPlaylistPrompt.onPlaylistFileSelected(file, hint) },
                onRememberSmbCredentials = { sourceNodeId, sourceId, username, password ->
                    rememberNetworkSmbCredentials(sourceNodeId, sourceId, username, password)
                },
                onRememberHttpCredentials = { sourceNodeId, sourceId, username, password ->
                    rememberNetworkHttpCredentials(sourceNodeId, sourceId, username, password)
                },
                settingsContent = settingsRouteContent
                    )
                }
            }
        }
        PlayerOverlayAndDialogsSection()
    }
    }

    AppNavigationMainContent()
}
