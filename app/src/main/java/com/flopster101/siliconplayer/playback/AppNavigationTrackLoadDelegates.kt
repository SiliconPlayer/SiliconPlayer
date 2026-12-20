package com.flopster101.siliconplayer

import android.content.Context
import com.flopster101.siliconplayer.platform.CorePreferences
import com.flopster101.siliconplayer.restorePlayerStateFromSessionAndNativeAction
import com.flopster101.siliconplayer.playback.applyTrackSelectionAction
import com.flopster101.siliconplayer.data.FileRepository
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal class AppNavigationTrackLoadDelegates(
    private val appScope: CoroutineScope,
    private val context: Context,
    private val prefs: CorePreferences,
    private val repository: FileRepository,
    private val cacheRootProvider: () -> File,
    private val lastBrowserLocationIdProvider: () -> String?,
    private val isPlayingProvider: () -> Boolean,
    private val onResetPlayback: () -> Unit,
    private val onSelectedFileChanged: (File?) -> Unit,
    private val onCurrentPlaybackSourceIdChanged: (String?) -> Unit,
    private val onCurrentPlaybackRequestUrlChanged: (String?) -> Unit,
    private val onActivePlaylistChanged: (StoredPlaylist?) -> Unit,
    private val onActivePlaylistEntryIdChanged: (String?) -> Unit,
    private val onActivePlaylistShuffleActiveChanged: (Boolean) -> Unit,
    private val onPendingPlaylistSubtuneSelectionChanged: (String?, Int?) -> Unit,
    private val onVisiblePlayableFilesChanged: (List<File>) -> Unit,
    private val onPlayerSurfaceVisibleChanged: (Boolean) -> Unit,
    private val loadSongVolumeForFile: (String) -> Unit,
    private val onSongVolumeDbChanged: (Float) -> Unit,
    private val onSongGainChanged: (Float) -> Unit,
    private val onResolvedDecoderState: (String?) -> Unit,
    private val readNativeTrackSnapshot: () -> NativeTrackSnapshot,
    private val applyNativeTrackSnapshot: (NativeTrackSnapshot) -> Unit,
    private val refreshSubtuneState: () -> Unit,
    private val onPositionChanged: (Double) -> Unit,
    private val onArtworkBitmapCleared: () -> Unit,
    private val onIsPlayingChanged: (Boolean) -> Unit,
    private val refreshRepeatModeForTrack: () -> Unit,
    private val onAddRecentPlayedTrack: (String, String?, String?, String?) -> Unit,
    private val metadataTitleProvider: () -> String,
    private val metadataArtistProvider: () -> String,
    private val onStartEngine: () -> Unit,
    private val scheduleRecentTrackMetadataRefresh: (String, String?) -> Unit,
    private val onPlayerExpandedChanged: (Boolean) -> Unit,
    private val onPlaybackStartInProgressChanged: (Boolean) -> Unit,
    private val syncPlaybackService: () -> Unit,
    private val onDeferredPlaybackSeekChanged: (DeferredPlaybackSeek?) -> Unit
) {
    private var currentTrackSelectionJob: Job? = null
    private var trackSelectionRequestId: Long = 0L

    fun applyTrackSelection(
        file: File,
        autoStart: Boolean,
        expandOverride: Boolean? = null,
        sourceIdOverride: String? = null,
        locationIdOverride: String? = lastBrowserLocationIdProvider(),
        initialSeekSeconds: Double? = null,
        initialSubtuneIndex: Int? = null,
        useSongVolumeLookup: Boolean = true
    ) {
        ManualRemoteOpenCoordinator.cancelPendingOpenWork()
        trackSelectionRequestId += 1L
        val requestId = trackSelectionRequestId
        onDeferredPlaybackSeekChanged(null)
        onPlaybackStartInProgressChanged(true)
        currentTrackSelectionJob?.cancel()
        currentTrackSelectionJob = appScope.launch {
            try {
                applyTrackSelectionAction(
                    context = context,
                    file = file,
                    autoStart = autoStart,
                    wasPlayingBeforeSelection = isPlayingProvider(),
                    expandOverride = expandOverride,
                    sourceIdOverride = sourceIdOverride,
                    locationIdOverride = locationIdOverride,
                    initialSeekSeconds = initialSeekSeconds,
                    initialSubtuneIndex = initialSubtuneIndex,
                    useSongVolumeLookup = useSongVolumeLookup,
                    onResetPlayback = onResetPlayback,
                    onSelectedFileChanged = onSelectedFileChanged,
                    onCurrentPlaybackSourceIdChanged = onCurrentPlaybackSourceIdChanged,
                    onPlayerSurfaceVisibleChanged = onPlayerSurfaceVisibleChanged,
                    loadSongVolumeForFile = loadSongVolumeForFile,
                    onSongVolumeDbChanged = onSongVolumeDbChanged,
                    onSongGainChanged = onSongGainChanged,
                    onResolvedDecoderState = onResolvedDecoderState,
                    applyNativeTrackSnapshot = { snapshot -> applyNativeTrackSnapshot(snapshot) },
                    refreshSubtuneState = refreshSubtuneState,
                    onPositionChanged = onPositionChanged,
                    onArtworkBitmapCleared = onArtworkBitmapCleared,
                    refreshRepeatModeForTrack = refreshRepeatModeForTrack,
                    onAddRecentPlayedTrack = onAddRecentPlayedTrack,
                    metadataTitleProvider = metadataTitleProvider,
                    metadataArtistProvider = metadataArtistProvider,
                    onStartEngine = onStartEngine,
                    onIsPlayingChanged = onIsPlayingChanged,
                    scheduleRecentTrackMetadataRefresh = scheduleRecentTrackMetadataRefresh,
                    onPlayerExpandedChanged = onPlayerExpandedChanged,
                    syncPlaybackService = syncPlaybackService
                )
            } finally {
                if (requestId == trackSelectionRequestId) {
                    onPlaybackStartInProgressChanged(false)
                }
            }
        }
    }

    fun cancelPendingTrackSelection() {
        trackSelectionRequestId += 1L
        currentTrackSelectionJob?.cancel()
        currentTrackSelectionJob = null
        onPlaybackStartInProgressChanged(false)
    }

    suspend fun restorePlayerStateFromSessionAndNative(openExpanded: Boolean) {
        restorePlayerStateFromSessionAndNativeAction(
            context = context,
            openExpanded = openExpanded,
            prefs = prefs,
            repository = repository,
            cacheRoot = cacheRootProvider(),
            onSelectedFileChanged = onSelectedFileChanged,
            onCurrentPlaybackSourceIdChanged = onCurrentPlaybackSourceIdChanged,
            onCurrentPlaybackRequestUrlChanged = onCurrentPlaybackRequestUrlChanged,
            onActivePlaylistChanged = onActivePlaylistChanged,
            onActivePlaylistEntryIdChanged = onActivePlaylistEntryIdChanged,
            onActivePlaylistShuffleActiveChanged = onActivePlaylistShuffleActiveChanged,
            onPendingPlaylistSubtuneSelectionChanged = onPendingPlaylistSubtuneSelectionChanged,
            onVisiblePlayableFilesChanged = onVisiblePlayableFilesChanged,
            onPlayerSurfaceVisibleChanged = onPlayerSurfaceVisibleChanged,
            onPlayerExpandedChanged = onPlayerExpandedChanged,
            loadSongVolumeForFile = loadSongVolumeForFile,
            applyNativeTrackSnapshot = applyNativeTrackSnapshot,
            refreshSubtuneState = refreshSubtuneState,
            onPositionChanged = onPositionChanged,
            onIsPlayingChanged = onIsPlayingChanged,
            onArtworkBitmapCleared = onArtworkBitmapCleared,
            refreshRepeatModeForTrack = refreshRepeatModeForTrack,
            onDeferredPlaybackSeekChanged = onDeferredPlaybackSeekChanged
        )
    }
}
