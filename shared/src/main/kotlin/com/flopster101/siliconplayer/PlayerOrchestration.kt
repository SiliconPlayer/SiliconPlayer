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
    if (index < 0) return null
    val targetIndex = index + offset
    if (targetIndex !in visiblePlayableFiles.indices) return null
    return visiblePlayableFiles[targetIndex]
}

internal fun shouldRestartCurrentTrackOnPrevious(
    previousRestartsAfterThreshold: Boolean,
    hasTrackLoaded: Boolean,
    positionSeconds: Double
): Boolean {
    return previousRestartsAfterThreshold &&
        hasTrackLoaded &&
        positionSeconds > PREVIOUS_RESTART_THRESHOLD_SECONDS
}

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
    val useSubtuneTransport: Boolean get() = subtuneCount > 1
    val hasSubtuneBefore: Boolean
        get() = useSubtuneTransport && currentSubtuneIndex > 0 && canPreviousSubtune
    val hasSubtuneAfter: Boolean
        get() = useSubtuneTransport && currentSubtuneIndex < subtuneCount - 1 && canNextSubtune
    val previousEnabled: Boolean
        get() = if (useSubtuneTransport) hasTrack else hasTrack && canPreviousTrack
    val nextEnabled: Boolean
        get() = if (useSubtuneTransport) hasTrack else hasTrack && canNextTrack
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
