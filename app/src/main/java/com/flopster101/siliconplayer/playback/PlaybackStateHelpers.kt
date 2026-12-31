package com.flopster101.siliconplayer

import com.flopster101.siliconplayer.playback.ClearedPlaybackState
import java.io.File

internal fun clearPlaybackMetadataStateAction(
    onSelectedFileChanged: (File?) -> Unit,
    onCurrentPlaybackSourceIdChanged: (String?) -> Unit,
    onDurationChanged: (Double) -> Unit,
    onPositionChanged: (Double) -> Unit,
    onIsPlayingChanged: (Boolean) -> Unit,
    onSeekInProgressChanged: (Boolean) -> Unit,
    onSeekUiBusyChanged: (Boolean) -> Unit,
    onSeekStartedAtMsChanged: (Long) -> Unit,
    onSeekRequestedAtMsChanged: (Long) -> Unit,
    onMetadataTitleChanged: (String) -> Unit,
    onMetadataArtistChanged: (String) -> Unit,
    onMetadataAlbumChanged: (String) -> Unit,
    onMetadataSampleRateChanged: (Int) -> Unit,
    onMetadataChannelCountChanged: (Int) -> Unit,
    onMetadataBitDepthLabelChanged: (String) -> Unit,
    onSubtuneCountChanged: (Int) -> Unit,
    onCurrentSubtuneIndexChanged: (Int) -> Unit,
    onSubtuneEntriesCleared: () -> Unit,
    onShowSubtuneSelectorDialogChanged: (Boolean) -> Unit,
    onRepeatModeCapabilitiesFlagsChanged: (Int) -> Unit,
    onPlaybackCapabilitiesFlagsChanged: (Int) -> Unit,
    onArtworkBitmapCleared: () -> Unit,
    onIgnoreCoreVolumeForSongChanged: (Boolean) -> Unit
) {
    val cleared = ClearedPlaybackState()
    onSelectedFileChanged(null)
    onCurrentPlaybackSourceIdChanged(null)
    onDurationChanged(cleared.duration)
    onPositionChanged(cleared.position)
    onIsPlayingChanged(cleared.isPlaying)
    onSeekInProgressChanged(cleared.seekInProgress)
    onSeekUiBusyChanged(cleared.seekUiBusy)
    onSeekStartedAtMsChanged(cleared.seekStartedAtMs)
    onSeekRequestedAtMsChanged(cleared.seekRequestedAtMs)
    onMetadataTitleChanged(cleared.metadataTitle)
    onMetadataArtistChanged(cleared.metadataArtist)
    onMetadataAlbumChanged(cleared.metadataAlbum)
    onMetadataSampleRateChanged(cleared.metadataSampleRate)
    onMetadataChannelCountChanged(cleared.metadataChannelCount)
    onMetadataBitDepthLabelChanged(cleared.metadataBitDepthLabel)
    onSubtuneCountChanged(cleared.subtuneCount)
    onCurrentSubtuneIndexChanged(cleared.currentSubtuneIndex)
    onSubtuneEntriesCleared()
    onShowSubtuneSelectorDialogChanged(false)
    onRepeatModeCapabilitiesFlagsChanged(cleared.repeatModeCapabilitiesFlags)
    onPlaybackCapabilitiesFlagsChanged(cleared.playbackCapabilitiesFlags)
    onArtworkBitmapCleared()
    onIgnoreCoreVolumeForSongChanged(false)
}
