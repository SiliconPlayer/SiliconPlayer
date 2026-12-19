package com.flopster101.siliconplayer.export

import androidx.compose.runtime.staticCompositionLocalOf
import com.flopster101.siliconplayer.EndFadeCurve
import java.io.File
import org.json.JSONObject

internal enum class AudioExportEncoder(val label: String) {
    MediaCodec("MediaCodec"),
    SystemFfmpeg("System FFmpeg"),
    ExternalFfmpeg("External FFmpeg")
}

internal enum class AudioExportFfmpegMode(val label: String) {
    Easy("Easy"),
    Advanced("Advanced")
}

internal enum class AudioExportContainer(val label: String, val extension: String) {
    M4a("M4A", "m4a"),
    Adts("ADTS", "aac"),
    Amr("AMR", "amr"),
    WebM("WebM", "webm"),
    ThreeGpp("3GP", "3gp"),
    Mp3("MP3", "mp3"),
    Ogg("Ogg", "ogg"),
    Flac("FLAC", "flac"),
    Wav("WAV", "wav")
}

internal enum class AudioExportCodec(val label: String) {
    Aac("AAC"),
    AmrNb("AMR-NB"),
    Flac("FLAC"),
    Mp3("MP3"),
    Opus("Opus"),
    Pcm24("PCM 24-bit")
}

internal enum class AudioExportLoopType(val label: String) {
    Repeat("Repeat"),
    Duration("Duration")
}

internal enum class AudioExportRepeatMode(val label: String, val storageValue: String) {
    Track("Track", "track"),
    LoopPoint("Loop point", "loop_point")
}

enum class AudioExportFadePlacement(val label: String, val storageValue: String) {
    Tail("Song tail", "tail"),
    NextLoop("Next loop head", "next_loop")
}

internal data class AudioExportDialogSource(
    val sourceId: String?,
    val filePath: String?,
    val title: String,
    val artist: String,
    val decoderName: String?,
    val subtuneIndex: Int,
    val subtuneCount: Int,
    val durationSeconds: Double,
    val durationReliable: Boolean = true
)

internal data class AudioExportUiRequest(
    val source: AudioExportDialogSource,
    val encoder: AudioExportEncoder,
    val container: AudioExportContainer,
    val codec: AudioExportCodec,
    val bitrateBps: Int?,
    val ffmpegMode: AudioExportFfmpegMode,
    val ffmpegArguments: String,
    val externalBinaryLocation: String?,
    val destinationLocation: String,
    val overwriteExisting: Boolean = false,
    /** Bare file name chosen via the overwrite prompt; null keeps the suggested name. */
    val destinationName: String? = null,
    val includeMetadata: Boolean,
    val loopType: AudioExportLoopType,
    val repeatMode: AudioExportRepeatMode,
    val repeatCount: Int,
    val loopDurationSeconds: Double?,
    val renderOptions: AudioExportRenderOptions
)

internal data class AudioExportExecutionState(
    val running: Boolean = false,
    val status: String = "",
    val progress: AudioExportProgress? = null,
    val completion: AudioExportCompletion? = null,
    val isVideo: Boolean = false
)

internal interface AudioExportPlatformAdapter {
    val executionState: AudioExportExecutionState
    val encoders: List<AudioExportEncoder>
    val videoExportSupported: Boolean
        get() = false
    val supportedVideoCodecs: List<VideoExportCodec>
        get() = emptyList()
    val supportedVideoAudioCodecs: List<VideoExportAudioCodec>
        get() = emptyList()
    fun videoCodecsFor(encoder: AudioExportEncoder): List<VideoExportCodec> = supportedVideoCodecs
    fun videoEncoderOptionsFor(encoder: AudioExportEncoder): List<VideoExportEncoderOption> =
        videoCodecsFor(encoder).map { VideoExportEncoderOption(it, it.label) }
    fun videoContainersFor(encoder: AudioExportEncoder): List<VideoExportContainer> =
        VideoExportContainer.entries.filter { container ->
            videoCodecsFor(encoder).any(container::supports)
        }
    fun videoAudioCodecsFor(encoder: AudioExportEncoder): List<VideoExportAudioCodec> =
        supportedVideoAudioCodecs
    val supportedMediaCodecs: Set<AudioExportCodec>
        get() = emptySet()
    val mediaCodecSupportsWebM: Boolean
        get() = false
    val completionActions: Set<AudioExportCompletionAction>
        get() = emptySet()
    val externalBinaryLocation: String?
    val externalBinaryLabel: String?
    val externalBinaryActionLabel: String
    val destinationLocation: String?
    val destinationLabel: String?
    val destinationDescription: String?
    fun chooseExternalBinary()
    fun chooseDestination(suggestedFileName: String)
    fun resetDestination(suggestedFileName: String)
    fun setDestination(location: String)
    fun destinationConflict(): AudioExportDestinationConflict? = null
    /** Rename the destination file in place; adapters that cannot must return false. */
    fun renameDestination(newName: String): Boolean = false
    fun startExport(request: AudioExportUiRequest)
    fun startVideoExport(request: VideoExportUiRequest) = Unit
    fun cancelExport()
    fun shareCompletion(completion: AudioExportCompletion) = Unit
    fun openCompletionFolder(completion: AudioExportCompletion) = Unit
    fun playCompletion(completion: AudioExportCompletion) = Unit
    fun clearCompletion() = Unit
}

/** Existing file at the export destination; renameAvailable mirrors adapter rename support. */
internal data class AudioExportDestinationConflict(
    val fileName: String,
    val displayLocation: String?,
    val renameAvailable: Boolean
)

/** " (2)" suffix used when a rename is confirmed; supports further bumps. */
internal fun exportDestinationRenamedFileName(fileName: String): String? =
    exportModelString("renamedDestinationFileName", JSONObject().put("fileName", fileName))

/** True when [name] is a usable bare file name distinct from [currentName]. */
internal fun isExportDestinationNameValid(name: String, currentName: String): Boolean =
    exportModelBool(
        "isDestinationNameValid",
        JSONObject().put("name", name).put("currentName", currentName)
    )

internal val LocalAudioExportPlatformAdapter = staticCompositionLocalOf<AudioExportPlatformAdapter?> { null }

internal fun AudioExportContainer.impliedCodec(): AudioExportCodec =
    exportModelString("impliedCodec", JSONObject().put("container", name))
        ?.let { value -> AudioExportCodec.entries.firstOrNull { it.name == value } }
        ?: throw IllegalStateException("Unknown codec for $this")

internal fun AudioExportCodec.impliedContainer(): AudioExportContainer =
    exportModelString("impliedContainer", JSONObject().put("codec", name))
        ?.let { value -> AudioExportContainer.entries.firstOrNull { it.name == value } }
        ?: throw IllegalStateException("Unknown container for $this")

internal fun audioExportDestinationWithExtension(location: String, container: AudioExportContainer): String? =
    exportModelString(
        "audioDestinationWithExtension",
        JSONObject().put("location", location).put("container", container.name)
    )

internal fun suggestedAudioExportFileName(title: String, container: AudioExportContainer): String =
    exportModelString(
        "suggestedAudioFileName",
        JSONObject().put("title", title).put("container", container.name)
    ).orEmpty()

internal fun formatAudioExportSizeEstimate(
    durationSeconds: Double,
    container: AudioExportContainer,
    codec: AudioExportCodec,
    sampleRateHz: Int,
    bitrateBps: Int?
): String = exportModelString(
    "audioSizeEstimate",
    JSONObject()
        .put("durationSeconds", durationSeconds)
        .put("container", container.name)
        .put("codec", codec.name)
        .put("sampleRateHz", sampleRateHz)
        .put("bitrateBps", bitrateBps ?: JSONObject.NULL)
).orEmpty()

internal fun audioExportSubtuneLabel(subtuneIndex: Int, subtuneCount: Int): String? =
    exportModelString(
        "audioSubtuneLabel",
        JSONObject().put("subtuneIndex", subtuneIndex).put("subtuneCount", subtuneCount)
    )

internal fun supportedAudioExportContainers(
    codec: AudioExportCodec,
    encoder: AudioExportEncoder
): List<AudioExportContainer> {
    val containerNames = exportModelStringList(
        "supportedContainers",
        JSONObject().put("codec", codec.name).put("encoder", encoder.name)
    )
    return containerNames.mapNotNull { name -> AudioExportContainer.entries.firstOrNull { it.name == name } }
}

internal fun AudioExportCodec.mediaCodecContainer(): AudioExportContainer =
    supportedAudioExportContainers(this, AudioExportEncoder.MediaCodec).first()

internal fun audioExportBitrates(codec: AudioExportCodec): List<Int> =
    exportModelLongList("audioBitrates", JSONObject().put("codec", codec.name))
        .map { it.toInt() }

internal fun defaultAudioExportBitrate(codec: AudioExportCodec): Int? =
    exportModelLong("defaultAudioBitrate", JSONObject().put("codec", codec.name))
        ?.toInt()

internal fun formatAudioExportBitrate(bitrateBps: Int): String =
    exportModelString("formatAudioBitrate", JSONObject().put("bitrateBps", bitrateBps)).orEmpty()
