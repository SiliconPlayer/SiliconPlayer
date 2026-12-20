package com.flopster101.siliconplayer

import android.content.Context
import com.flopster101.siliconplayer.platform.CorePreferences
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class AppNavigationPlaybackStateDelegates(
    private val context: Context,
    private val prefs: CorePreferences,
    private val selectedFileProvider: () -> File?,
    private val onSelectedFileChanged: (File?) -> Unit,
    private val currentPlaybackSourceIdProvider: () -> String?,
    private val currentPlaybackRequestUrlProvider: () -> String?,
    private val onCurrentPlaybackSourceIdChanged: (String?) -> Unit,
    private val isPlayingProvider: () -> Boolean,
    private val lastBrowserLocationIdProvider: () -> String?,
    private val isLocalPlayableFile: (File?) -> Boolean,
    private val metadataTitleProvider: () -> String,
    private val metadataArtistProvider: () -> String,
    private val refreshRepeatModeForTrack: () -> Unit,
    private val refreshSubtuneState: () -> Unit,
    private val addRecentPlayedTrack: (String, String?, String?, String?) -> Unit,
    private val syncPlaybackService: () -> Unit,
    private val readNativeTrackSnapshot: () -> NativeTrackSnapshot,
    private val ignoreCoreVolumeForCurrentSongProvider: () -> Boolean,
    private val onLastUsedCoreNameChanged: (String?) -> Unit,
    private val onPluginVolumeDbChanged: (Float) -> Unit,
    private val onPluginGainChanged: (Float) -> Unit,
    private val onDurationChanged: (Double) -> Unit,
    private val onPositionChanged: (Double) -> Unit,
    private val onIsPlayingChanged: (Boolean) -> Unit,
    private val onSeekInProgressChanged: (Boolean) -> Unit,
    private val onSeekUiBusyChanged: (Boolean) -> Unit,
    private val onSeekStartedAtMsChanged: (Long) -> Unit,
    private val onSeekRequestedAtMsChanged: (Long) -> Unit,
    private val onMetadataTitleChanged: (String) -> Unit,
    private val onMetadataArtistChanged: (String) -> Unit,
    private val onMetadataAlbumChanged: (String) -> Unit,
    private val onMetadataSampleRateChanged: (Int) -> Unit,
    private val onMetadataChannelCountChanged: (Int) -> Unit,
    private val onMetadataBitDepthLabelChanged: (String) -> Unit,
    private val onSubtuneCountChanged: (Int) -> Unit,
    private val onCurrentSubtuneIndexChanged: (Int) -> Unit,
    private val onSubtuneEntriesCleared: () -> Unit,
    private val onShowSubtuneSelectorDialogChanged: (Boolean) -> Unit,
    private val onRepeatModeCapabilitiesFlagsChanged: (Int) -> Unit,
    private val onPlaybackCapabilitiesFlagsChanged: (Int) -> Unit,
    private val onArtworkBitmapCleared: () -> Unit,
    private val onIgnoreCoreVolumeForSongChanged: (Boolean) -> Unit,
    private val onLastStoppedChanged: (File?, String?) -> Unit,
    private val onStopEngine: () -> Unit,
    private val activePlaylistProvider: () -> StoredPlaylist? = { null },
    private val playlistLibraryStateProvider: () -> PlaylistLibraryState? = { null }
) {
    fun applyCoreOptionWithPolicy(
        coreName: String,
        optionName: String,
        optionValue: String,
        policy: CoreOptionApplyPolicy,
        optionLabel: String? = null
    ) {
        applyCoreOptionWithPolicyAction(
            context,
            coreName = coreName,
            optionName = optionName,
            optionValue = optionValue,
            policy = policy,
            optionLabel = optionLabel,
            selectedFile = selectedFileProvider(),
            isPlaying = isPlayingProvider()
        )
    }

    fun applyNativeTrackSnapshot(snapshot: NativeTrackSnapshot) {
        applyNativeTrackSnapshotAction(
            snapshot = snapshot,
            selectedFile = selectedFileProvider(),
            prefs = prefs,
            ignoreCoreVolumeForCurrentSong = ignoreCoreVolumeForCurrentSongProvider(),
            onLastUsedCoreNameChanged = onLastUsedCoreNameChanged,
            onPluginVolumeDbChanged = onPluginVolumeDbChanged,
            onPluginGainChanged = onPluginGainChanged,
            onMetadataTitleChanged = onMetadataTitleChanged,
            onMetadataArtistChanged = onMetadataArtistChanged,
            onMetadataAlbumChanged = onMetadataAlbumChanged,
            onMetadataSampleRateChanged = onMetadataSampleRateChanged,
            onMetadataChannelCountChanged = onMetadataChannelCountChanged,
            onMetadataBitDepthLabelChanged = onMetadataBitDepthLabelChanged,
            onSubtuneCountChanged = onSubtuneCountChanged,
            onCurrentSubtuneIndexChanged = onCurrentSubtuneIndexChanged,
            onRepeatModeCapabilitiesFlagsChanged = onRepeatModeCapabilitiesFlagsChanged,
            onPlaybackCapabilitiesFlagsChanged = onPlaybackCapabilitiesFlagsChanged,
            onDurationChanged = onDurationChanged,
            activePlaylist = activePlaylistProvider(),
            playlistLibraryState = playlistLibraryStateProvider(),
            songVolumeStore = VolumeDatabase.getInstance(context)
        )
    }

    fun applyResolvedDecoderState(decoderName: String?) {
        applyResolvedDecoderStateAction(
            decoderName = decoderName,
            prefs = prefs,
            ignoreCoreVolumeForCurrentSong = ignoreCoreVolumeForCurrentSongProvider(),
            onLastUsedCoreNameChanged = { onLastUsedCoreNameChanged(it) },
            onPluginVolumeDbChanged = onPluginVolumeDbChanged,
            onPluginGainChanged = onPluginGainChanged,
            activePlaylist = activePlaylistProvider(),
            playlistLibraryState = playlistLibraryStateProvider(),
            songVolumeStore = VolumeDatabase.getInstance(context),
            songPath = selectedFileProvider()?.absolutePath
        )
    }

    // Subsong switches re-probe the decoder; the blocking part runs off
    // the tap and the UI application resumes on the caller thread.
    suspend fun selectSubtune(index: Int): Boolean {
        val activePlaylist = activePlaylistProvider()
        val result = withContext(Dispatchers.IO) {
            selectSubtuneAndReadState(
                index = index,
                selectedFile = selectedFileProvider(),
                currentPlaybackSourceId = currentPlaybackSourceIdProvider(),
                activePlaylist = activePlaylist
            )
        }
        return applySubtuneSelectionResult(
            context = context,
            result = result,
            selectedFile = selectedFileProvider(),
            currentPlaybackSourceId = currentPlaybackSourceIdProvider(),
            lastBrowserLocationId = lastBrowserLocationIdProvider(),
            isLocalPlayableFile = isLocalPlayableFile,
            metadataTitleProvider = metadataTitleProvider,
            metadataArtistProvider = metadataArtistProvider,
            applyNativeTrackSnapshot = { applyNativeTrackSnapshot(readNativeTrackSnapshot()) },
            refreshRepeatModeForTrack = refreshRepeatModeForTrack,
            refreshSubtuneState = refreshSubtuneState,
            onDurationChanged = onDurationChanged,
            onPositionChanged = onPositionChanged,
            onIsPlayingChanged = onIsPlayingChanged,
            onAddRecentPlayedTrack = addRecentPlayedTrack,
            syncPlaybackService = syncPlaybackService
        )
    }

    fun clearPlaybackMetadataState() {
        clearPlaybackMetadataStateAction(
            onSelectedFileChanged = onSelectedFileChanged,
            onCurrentPlaybackSourceIdChanged = onCurrentPlaybackSourceIdChanged,
            onDurationChanged = onDurationChanged,
            onPositionChanged = onPositionChanged,
            onIsPlayingChanged = onIsPlayingChanged,
            onSeekInProgressChanged = onSeekInProgressChanged,
            onSeekUiBusyChanged = onSeekUiBusyChanged,
            onSeekStartedAtMsChanged = onSeekStartedAtMsChanged,
            onSeekRequestedAtMsChanged = onSeekRequestedAtMsChanged,
            onMetadataTitleChanged = onMetadataTitleChanged,
            onMetadataArtistChanged = onMetadataArtistChanged,
            onMetadataAlbumChanged = onMetadataAlbumChanged,
            onMetadataSampleRateChanged = onMetadataSampleRateChanged,
            onMetadataChannelCountChanged = onMetadataChannelCountChanged,
            onMetadataBitDepthLabelChanged = onMetadataBitDepthLabelChanged,
            onSubtuneCountChanged = onSubtuneCountChanged,
            onCurrentSubtuneIndexChanged = onCurrentSubtuneIndexChanged,
            onSubtuneEntriesCleared = onSubtuneEntriesCleared,
            onShowSubtuneSelectorDialogChanged = onShowSubtuneSelectorDialogChanged,
            onRepeatModeCapabilitiesFlagsChanged = onRepeatModeCapabilitiesFlagsChanged,
            onPlaybackCapabilitiesFlagsChanged = onPlaybackCapabilitiesFlagsChanged,
            onArtworkBitmapCleared = onArtworkBitmapCleared,
            onIgnoreCoreVolumeForSongChanged = onIgnoreCoreVolumeForSongChanged
        )
    }

    fun resetAndOptionallyKeepLastTrack(keepLastTrack: Boolean) {
        resetAndOptionallyKeepLastTrackAction(
            keepLastTrack = keepLastTrack,
            selectedFile = selectedFileProvider(),
            currentPlaybackSourceId = currentPlaybackSourceIdProvider(),
            currentPlaybackRequestUrl = currentPlaybackRequestUrlProvider(),
            onLastStoppedChanged = onLastStoppedChanged,
            onStopEngine = onStopEngine,
            clearPlaybackMetadataState = ::clearPlaybackMetadataState
        )
    }
}
