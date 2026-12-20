@file:JvmName("SharedPlayerOrchestrationKt")
package com.flopster101.siliconplayer

import java.io.File
import org.json.JSONObject

internal data class NativeTrackSnapshot(
    val decoderName: String?,
    val title: String,
    val artist: String,
    val album: String,
    val sampleRateHz: Int,
    val hasNativeSampleRate: Boolean,
    val channelCount: Int,
    val bitDepthLabel: String,
    val repeatModeCapabilitiesFlags: Int,
    val playbackCapabilitiesFlags: Int,
    val durationSeconds: Double,
    val subtuneCount: Int,
    val currentSubtuneIndex: Int
)

internal fun readNativeTrackSnapshot(trimMetadata: Boolean = false): NativeTrackSnapshot {
    val decoder = NativeBridge.getCurrentDecoderName()
    val subtuneCount = NativeBridge.getSubtuneCount()
    val index = SiliconCoreBridge.playbackSubtuneIndex(NativeBridge.getCurrentSubtuneIndex(), subtuneCount)
    val subtuneTitle = if (subtuneCount > 1) NativeBridge.getSubtuneTitle(index) else ""
    val title = NativeBridge.getTrackTitle()
    val artist = NativeBridge.getTrackArtist()
    val album = NativeBridge.getTrackAlbum()
    val raw = JSONObject()
        .put("decoderName", if (trimMetadata) decoder else decoder.trim().takeIf { it.isNotEmpty() } ?: JSONObject.NULL)
        .put("title", if (trimMetadata) title.trim() else title)
        .put("artist", if (trimMetadata) artist.trim() else artist)
        .put("album", if (trimMetadata) album.trim() else album)
        .put("sampleRateHz", NativeBridge.getTrackSampleRate())
        .put("hasNativeSampleRate", NativeBridge.hasNativeSampleRate())
        .put("channelCount", NativeBridge.getTrackChannelCount())
        .put("bitDepthLabel", NativeBridge.getTrackBitDepthLabel())
        .put("repeatModeCapabilitiesFlags", NativeBridge.getRepeatModeCapabilities())
        .put("playbackCapabilitiesFlags", NativeBridge.getPlaybackCapabilities())
        .put("durationBits", NativeBridge.getDuration().toRawBits())
        .put("subtuneCount", subtuneCount)
        .put("currentSubtuneIndex", index)
    val snapshot = JSONObject(SiliconCoreBridge.playbackTrackSnapshot(raw.toString(), subtuneTitle))
    return NativeTrackSnapshot(
        decoderName = if (snapshot.isNull("decoderName")) null else snapshot.getString("decoderName"),
        title = snapshot.getString("title"),
        artist = snapshot.getString("artist"),
        album = snapshot.getString("album"),
        sampleRateHz = snapshot.getInt("sampleRateHz"),
        hasNativeSampleRate = snapshot.getBoolean("hasNativeSampleRate"),
        channelCount = snapshot.getInt("channelCount"),
        bitDepthLabel = snapshot.getString("bitDepthLabel"),
        repeatModeCapabilitiesFlags = snapshot.getInt("repeatModeCapabilitiesFlags"),
        playbackCapabilitiesFlags = snapshot.getInt("playbackCapabilitiesFlags"),
        durationSeconds = Double.fromBits(snapshot.getLong("durationBits")),
        subtuneCount = snapshot.getInt("subtuneCount"),
        currentSubtuneIndex = snapshot.getInt("currentSubtuneIndex")
    )
}

internal fun currentTrackIndexForList(
    selectedFile: File?,
    visiblePlayableFiles: List<File>
): Int {
    val currentPath = selectedFile?.absolutePath ?: return -1
    return visiblePlayableFiles.indexOfFirst { it.absolutePath == currentPath }
}

internal fun adjacentTrackForOffset(
    selectedFile: File?,
    visiblePlayableFiles: List<File>,
    offset: Int
): File? {
    val index = currentTrackIndexForList(selectedFile, visiblePlayableFiles)
    val targetIndex = resolveAdjacentIndex(index, offset, visiblePlayableFiles.size, false) ?: return null
    return visiblePlayableFiles[targetIndex]
}

internal fun shouldRestartCurrentTrackOnPrevious(
    previousRestartsAfterThreshold: Boolean,
    hasTrackLoaded: Boolean,
    positionSeconds: Double
): Boolean {
    return SiliconCoreBridge.playbackPreviousAction(
        previousRestartsAfterThreshold, hasTrackLoaded, positionSeconds, true
    ) == PreviousTrackAction.RestartCurrent.ordinal
}

internal fun <T> List<T>.shuffledPlaybackQueue(): List<T> =
    SiliconCoreBridge.playbackShuffleIndices(size).map { this[it] }

internal enum class PreviousTrackAction {
    RestartCurrent,
    PlayPreviousTrack,
    NoAction
}

internal fun resolvePreviousTrackAction(
    previousRestartsAfterThreshold: Boolean,
    hasTrackLoaded: Boolean,
    positionSeconds: Double,
    hasPreviousTrack: Boolean
): PreviousTrackAction = PreviousTrackAction.entries[
    SiliconCoreBridge.playbackPreviousAction(
        previousRestartsAfterThreshold, hasTrackLoaded, positionSeconds, hasPreviousTrack
    )
]

internal enum class PlaybackEndEvent {
    None,
    Natural,
    PlaylistDuration,
    Suppressed
}

internal enum class PlaybackEndAction {
    Advance,
    AdvanceWrap,
    Restart,
    EngineLoop
}

internal fun RepeatMode.endAction(): PlaybackEndAction =
    PlaybackEndAction.entries[SiliconCoreBridge.playbackEndAction(storageValue)]

// Single definition of the prev/next transport decision: multi-subtune
// selections step through subtunes, plain tracks step through the queue.
internal data class SubtuneTransportState(
    val hasTrack: Boolean = false,
    val currentSubtuneIndex: Int = 0,
    val subtuneCount: Int = 0,
    val canPreviousSubtune: Boolean = false,
    val canNextSubtune: Boolean = false,
    val canPreviousTrack: Boolean = false,
    val canNextTrack: Boolean = false,
    val previousRestartsAfterThreshold: Boolean = true
) {
    private val transportFlags = SiliconCoreBridge.playbackSubtuneTransportFlags(
        hasTrack, currentSubtuneIndex, subtuneCount, canPreviousSubtune, canNextSubtune,
        canPreviousTrack, canNextTrack
    )
    val useSubtuneTransport: Boolean get() = transportFlags and 1 != 0
    val hasSubtuneBefore: Boolean get() = transportFlags and 2 != 0
    val hasSubtuneAfter: Boolean get() = transportFlags and 4 != 0
    val previousEnabled: Boolean get() = transportFlags and 8 != 0
    val nextEnabled: Boolean get() = transportFlags and 16 != 0
    fun previousWantsRestart(positionSeconds: Double): Boolean {
        return useSubtuneTransport && shouldRestartCurrentTrackOnPrevious(
            previousRestartsAfterThreshold = previousRestartsAfterThreshold,
            hasTrackLoaded = hasTrack,
            positionSeconds = positionSeconds
        )
    }
}

internal fun pluginNameForCoreName(coreName: String?): String? {
    return canonicalDecoderNameForAlias(coreName)
}

internal fun canOpenCoreSettingsForDecoder(decoderName: String?): Boolean {
    return pluginNameForCoreName(decoderName) != null
}
