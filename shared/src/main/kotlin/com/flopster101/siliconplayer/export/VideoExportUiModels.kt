package com.flopster101.siliconplayer.export

import com.flopster101.siliconplayer.EndFadeCurve
import com.flopster101.siliconplayer.VisualizationChannelScopeAntialiasMethod
import com.flopster101.siliconplayer.VisualizationMode
import com.flopster101.siliconplayer.VisualizationOscTriggerMode
import java.util.Calendar
import java.util.Locale
import kotlin.math.ceil
import org.json.JSONObject

internal enum class AudioExportOutputMode(val label: String) {
    Audio("Audio"),
    Video("Video")
}

internal enum class VideoExportCodec(
    val label: String,
    val shortLabel: String,
    val encoderCandidates: List<String>
) {
    H264("H.264", "H.264", listOf("libx264")),
    Hevc("HEVC · H.265", "HEVC", listOf("libx265")),
    Av1("AV1", "AV1", listOf("libsvtav1", "libaom-av1")),
    Vp9("VP9", "VP9", listOf("libvpx-vp9")),
    Vp8("VP8", "VP8", listOf("libvpx"))
}

internal enum class VideoExportContainer(
    val label: String,
    val extension: String,
    val mimeType: String,
    val ffmpegMuxer: String,
    val videoCodecs: List<VideoExportCodec>,
    val audioCodecs: List<VideoExportAudioCodec>
) {
    Mp4(
        label = "MP4",
        extension = "mp4",
        mimeType = "video/mp4",
        ffmpegMuxer = "mp4",
        videoCodecs = listOf(VideoExportCodec.H264, VideoExportCodec.Hevc, VideoExportCodec.Av1),
        audioCodecs = listOf(VideoExportAudioCodec.Aac)
    ),
    WebM(
        label = "WebM",
        extension = "webm",
        mimeType = "video/webm",
        ffmpegMuxer = "webm",
        videoCodecs = listOf(VideoExportCodec.Vp9, VideoExportCodec.Vp8),
        audioCodecs = listOf(VideoExportAudioCodec.Opus)
    ),
    Mkv(
        label = "MKV",
        extension = "mkv",
        mimeType = "video/x-matroska",
        ffmpegMuxer = "matroska",
        videoCodecs = listOf(
            VideoExportCodec.H264,
            VideoExportCodec.Hevc,
            VideoExportCodec.Av1,
            VideoExportCodec.Vp9,
            VideoExportCodec.Vp8
        ),
        audioCodecs = listOf(
            VideoExportAudioCodec.Aac,
            VideoExportAudioCodec.Opus,
            VideoExportAudioCodec.Flac
        )
    );

    fun supports(codec: VideoExportCodec): Boolean =
        exportModelBool(
            "videoContainerSupports",
            JSONObject().put("container", name).put("codec", codec.name)
        )
}

/** Length and end-fade choices, mirroring the audio export timing model. */
internal data class VideoExportTiming(
    val loopType: AudioExportLoopType = AudioExportLoopType.Duration,
    val repeatCount: Int = 1,
    val repeatMode: AudioExportRepeatMode = AudioExportRepeatMode.LoopPoint,
    val loopDurationSeconds: Double? = null,
    val durationCapSeconds: Double? = null,
    val endFadeDurationMs: Int = 0,
    val endFadeCurve: EndFadeCurve = EndFadeCurve.EaseOut,
    val endFadePlacement: AudioExportFadePlacement = AudioExportFadePlacement.Tail,
    val fadeVideo: Boolean = false
) {
    init {
        require(repeatCount in 1..MAX_VIDEO_EXPORT_REPEATS) {
            "Repeat count must be between 1 and $MAX_VIDEO_EXPORT_REPEATS."
        }
        require(durationCapSeconds == null || (durationCapSeconds.isFinite() && durationCapSeconds > 0.0)) {
            "Duration must be a positive number of seconds."
        }
        require(loopDurationSeconds == null || (loopDurationSeconds.isFinite() && loopDurationSeconds > 0.0)) {
            "Loop duration must be a positive number of seconds."
        }
        require(endFadeDurationMs == 0 || endFadeDurationMs in 100..120_000) {
            "Fade duration must be 0 or between 100 and 120000 ms."
        }
    }
}

internal const val MAX_VIDEO_EXPORT_REPEATS = 100

/** Video frames per rendered pass and in total, with the end fade measured in frames. */
internal data class VideoExportSchedule(
    val passFrames: Long,
    val totalFrames: Long,
    val fadeFrames: Long,
    /** Loop-point renders run continuously; pass boundaries never reload the track. */
    val continuousPlayback: Boolean = false
)

/** Probed loop-render length in video frames, or null when the decoder never wrapped enough. */
internal fun videoLoopPointProbeFrames(
    probedFrames: Long,
    wrapCount: Int,
    requiredWraps: Int,
    trackFrames: Long,
    sampleRateHz: Int,
    fps: Int
): Long? {
    val result = exportModelObject(
        "videoLoopPointProbeFrames",
        JSONObject()
            .put("probedFrames", probedFrames)
            .put("wrapCount", wrapCount)
            .put("requiredWraps", requiredWraps)
            .put("trackFrames", trackFrames)
            .put("sampleRateHz", sampleRateHz)
            .put("fps", fps)
    )
    require(result?.optBoolean("ok", false) == true) {
        result?.optString("error", "Sample rate and frame rate must be positive.")
            ?: "Sample rate and frame rate must be positive."
    }
    if (result!!.isNull("probedFrames")) return null
    return result.getLong("probedFrames")
}

/** Continuous schedule spanning the probed counted passes plus any next-loop fade head. */
internal fun VideoExportSchedule.withProbedLoopPoint(
    probedFrames: Long,
    timing: VideoExportTiming
): VideoExportSchedule {
    val result = exportModelObject(
        "withProbedLoopPoint",
        JSONObject()
            .put("probedFrames", probedFrames)
            .put("fadeFrames", fadeFrames)
            .put("endFadePlacement", timing.endFadePlacement.name)
    ) ?: return this
    return VideoExportSchedule(
        passFrames = result.getLong("passFrames"),
        totalFrames = result.getLong("totalFrames"),
        fadeFrames = result.getLong("fadeFrames"),
        continuousPlayback = result.optBoolean("continuousPlayback", true)
    )
}

/**
 * One pick in the video codec list: a format plus the component that encodes it.
 * [codecName] is the platform component, such as a MediaCodec `c2.*`/`OMX.*`
 * name; it stays null when the format is all the pick needs.
 */
internal data class VideoExportEncoderOption(
    val codec: VideoExportCodec,
    val label: String,
    val codecName: String? = null
)

internal fun videoEncoderLabel(codec: VideoExportCodec, codecName: String?): String {
    val name = codecName?.trim().orEmpty()
    if (name.isEmpty()) return codec.label
    val detail = androidCodecDetail(name) ?: name
    return "${codec.shortLabel} ($detail)"
}

/** Renders `c2.exynos.h264.encoder` as "Exynos C2" and `OMX.Exynos.AVC.Encoder` as "Exynos OMX". */
private fun androidCodecDetail(codecName: String): String? {
    val tokens = codecName.split('.')
    if (tokens.size < 3) return null
    val backend = when (tokens[0].lowercase(Locale.ROOT)) {
        "c2" -> "C2"
        "omx" -> "OMX"
        else -> return null
    }
    return "${codecVendorLabel(tokens[1])} $backend"
}

private fun codecVendorLabel(token: String): String =
    when (token.lowercase(Locale.ROOT)) {
        "android" -> "Android"
        "google" -> "Google"
        "exynos", "samsung", "slsi" -> "Exynos"
        "qcom", "qti", "qualcomm" -> "Qualcomm"
        "mtk", "mediatek" -> "MediaTek"
        "hisi", "hisilicon", "kirin" -> "HiSilicon"
        "nvidia", "tegra" -> "NVIDIA"
        "intel" -> "Intel"
        "amlogic" -> "Amlogic"
        "rockchip", "rk" -> "Rockchip"
        else -> token.replaceFirstChar { it.uppercase(Locale.ROOT) }
    }

internal enum class VideoExportAudioCodec(val label: String, val encoderCandidates: List<String>) {
    Aac("AAC", listOf("aac")),
    Opus("Opus", listOf("libopus", "opus")),
    Flac("FLAC", listOf("flac"))
}

internal enum class VideoExportSettingsSource(val label: String) {
    AppSettings("App settings"),
    Custom("Custom")
}

internal data class VideoExportUiRequest(
    val source: AudioExportDialogSource,
    val encoder: AudioExportEncoder,
    val externalBinaryLocation: String?,
    val destinationLocation: String,
    val overwriteExisting: Boolean = false,
    /** Bare file name chosen via the overwrite prompt; null keeps the suggested name. */
    val destinationName: String? = null,
    val container: VideoExportContainer = VideoExportContainer.Mp4,
    val videoCodec: VideoExportCodec,
    /** MediaCodec component to encode with, or null to let the platform pick. */
    val videoEncoderName: String? = null,
    val fps: Int,
    val width: Int,
    val height: Int,
    val videoBitrate: String,
    val visualizer: VisualizationMode,
    val settingsSource: VideoExportSettingsSource,
    val preferVulkan: Boolean,
    val channelScopeAntialiasMethod: VisualizationChannelScopeAntialiasMethod?,
    val channelScopeTriggerMode: VisualizationOscTriggerMode?,
    val timing: VideoExportTiming,
    val audioCodec: VideoExportAudioCodec,
    val audioBitrateBps: Int?,
    val includeMetadata: Boolean,
    val useActiveGain: Boolean,
    val useActiveEffects: Boolean
)

internal val videoExportResolutionPresets: List<Pair<Int, Int>> = listOf(
    1280 to 720,
    1920 to 1080,
    2560 to 1440,
    3840 to 2160
)

internal val videoExportBitratePresetsBps: List<Long> = listOf(
    4_000_000L,
    6_000_000L,
    12_000_000L,
    20_000_000L,
    40_000_000L
)

internal fun formatVideoExportBitrate(bps: Long): String =
    exportModelString("formatVideoBitrate", JSONObject().put("bps", bps)).orEmpty()

internal fun parseVideoExportBitrateBps(text: String): Long? =
    exportModelLong("parseVideoBitrateBps", JSONObject().put("text", text))

internal fun videoExportTrackSeconds(source: AudioExportDialogSource): Double =
    (parseModelDouble("videoTrackSeconds", JSONObject().put("durationSeconds", source.durationSeconds)) ?: 0.0)

/** One pass is the loop duration, or the whole track when repeating. */
internal fun videoExportPassSeconds(trackSeconds: Double, timing: VideoExportTiming): Double {
    val track = trackSeconds.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
    return when (timing.loopType) {
        AudioExportLoopType.Duration -> timing.loopDurationSeconds ?: track
        AudioExportLoopType.Repeat -> track
    }
}

internal fun videoExportSchedule(
    trackSeconds: Double,
    timing: VideoExportTiming,
    fps: Int
): VideoExportSchedule {
    val result = exportModelObject(
        "videoSchedule",
        JSONObject()
            .put("trackSeconds", trackSeconds)
            .put("loopType", timing.loopType.name)
            .put("repeatCount", timing.repeatCount)
            .put("loopDurationSeconds", timing.loopDurationSeconds ?: JSONObject.NULL)
            .put("durationCapSeconds", timing.durationCapSeconds ?: JSONObject.NULL)
            .put("endFadeDurationMs", timing.endFadeDurationMs)
            .put("endFadePlacement", timing.endFadePlacement.name)
            .put("fps", fps)
    )
    require(result?.optBoolean("ok", false) == true) {
        result?.optString("error", "Invalid video export schedule.") ?: "Invalid video export schedule."
    }
    val schedule = result!!.getJSONObject("schedule")
    return VideoExportSchedule(
        passFrames = schedule.getLong("passFrames"),
        totalFrames = schedule.getLong("totalFrames"),
        fadeFrames = schedule.getLong("fadeFrames"),
        continuousPlayback = schedule.optBoolean("continuousPlayback", false)
    )
}

internal fun plannedVideoExportSeconds(
    trackSeconds: Double,
    timing: VideoExportTiming,
    fps: Int
): Double = videoExportSchedule(trackSeconds, timing, fps).totalFrames.toDouble() / fps

internal fun videoExportFrameCount(durationSeconds: Double, fps: Int): Long {
    val result = exportModelObject(
        "videoFrameCount",
        JSONObject().put("durationSeconds", durationSeconds).put("fps", fps)
    )
    require(result?.optBoolean("ok", false) == true) {
        result?.optString("error", "Frame rate must be positive.") ?: "Frame rate must be positive."
    }
    return result!!.getLong("frames")
}

internal fun videoExportFadeFrames(fadeDurationMs: Int, fps: Int): Long {
    if (fadeDurationMs <= 0) return 0L
    val result = exportModelObject(
        "videoFadeFrames",
        JSONObject().put("fadeDurationMs", fadeDurationMs).put("fps", fps)
    )
    require(result?.optBoolean("ok", false) == true) {
        result?.optString("error", "Frame rate must be positive.") ?: "Frame rate must be positive."
    }
    return result!!.getLong("frames")
}

internal fun formatVideoExportSizeEstimate(
    durationSeconds: Double,
    videoBitrateBps: Long?,
    audioCodec: VideoExportAudioCodec,
    audioBitrateBps: Int?
): String = exportModelString(
    "videoSizeEstimate",
    JSONObject()
        .put("durationSeconds", durationSeconds)
        .put("videoBitrateBps", videoBitrateBps ?: JSONObject.NULL)
        .put("audioCodec", audioCodec.name)
        .put("audioBitrateBps", audioBitrateBps ?: JSONObject.NULL)
).orEmpty()

internal fun isVideoExportTriggerApplicable(mode: VisualizationMode): Boolean =
    exportModelBool("isVideoExportTriggerApplicable", JSONObject().put("visualizer", mode.name))

internal fun suggestedVideoExportFileName(
    title: String,
    container: VideoExportContainer = VideoExportContainer.Mp4
): String = exportModelString(
    "suggestedVideoFileName",
    JSONObject().put("title", title).put("container", container.name)
).orEmpty()

/** "<title>[-<visualizer>]-<yyyymmdd-hhmm>.<ext>", local time. */
internal fun defaultVideoExportFileName(
    title: String,
    visualizer: VisualizationMode,
    container: VideoExportContainer,
    nowMs: Long = System.currentTimeMillis()
): String {
    return exportModelString(
        "defaultVideoFileName",
        JSONObject()
            .put("title", title)
            .put("visualizer", visualizer.storageValue)
            .put("container", container.name)
            .put("stamp", formatVideoExportTimestamp(nowMs))
    ).orEmpty()
}

/** Local "yyyymmdd-hhmm" stamp. */
internal fun formatVideoExportTimestamp(nowMs: Long): String {
    val calendar = Calendar.getInstance()
    calendar.timeInMillis = nowMs
    fun pad(value: Int) = value.toString().padStart(2, '0')
    val year = calendar.get(Calendar.YEAR).toString().padStart(4, '0')
    val month = pad(calendar.get(Calendar.MONTH) + 1)
    val day = pad(calendar.get(Calendar.DAY_OF_MONTH))
    val hour = pad(calendar.get(Calendar.HOUR_OF_DAY))
    val minute = pad(calendar.get(Calendar.MINUTE))
    return "$year$month$day-$hour$minute"
}

internal fun videoExportContainerOf(fileName: String): VideoExportContainer? =
    exportModelString("videoContainerOf", JSONObject().put("fileName", fileName))
        ?.let { name -> VideoExportContainer.entries.firstOrNull { it.name == name } }

internal fun VideoExportUiRequest.schedule(): VideoExportSchedule =
    videoExportSchedule(videoExportTrackSeconds(source), timing, fps)

internal fun VideoExportUiRequest.plannedDurationSeconds(): Double =
    schedule().totalFrames.toDouble() / fps

internal fun VideoExportUiRequest.frameCount(): Long = schedule().totalFrames
