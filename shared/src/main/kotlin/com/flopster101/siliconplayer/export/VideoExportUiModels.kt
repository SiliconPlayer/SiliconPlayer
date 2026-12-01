package com.flopster101.siliconplayer.export

import com.flopster101.siliconplayer.VisualizationChannelScopeAntialiasMethod
import com.flopster101.siliconplayer.VisualizationMode
import com.flopster101.siliconplayer.VisualizationOscTriggerMode
import com.flopster101.siliconplayer.formatByteCount
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToLong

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

    fun supports(codec: VideoExportCodec): Boolean = codec in videoCodecs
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
    val durationCapSeconds: Double?,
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

internal fun formatVideoExportBitrate(bps: Long): String {
    val mbps = bps / 1_000_000.0
    return if (mbps >= 1.0) {
        String.format(Locale.ROOT, "%.0f Mbps", mbps)
    } else {
        String.format(Locale.ROOT, "%.0f kbps", bps / 1000.0)
    }
}

internal fun parseVideoExportBitrateBps(text: String): Long? {
    val match = Regex("^([0-9]+(?:\\.[0-9]+)?)([kKmM]?)$").find(text.trim()) ?: return null
    val value = match.groupValues[1].toDoubleOrNull() ?: return null
    val scale = when (match.groupValues[2].lowercase(Locale.ROOT)) {
        "k" -> 1_000.0
        "m" -> 1_000_000.0
        else -> 1.0
    }
    val bps = value * scale
    if (!bps.isFinite() || bps < 1.0) return null
    return bps.roundToLong()
}

internal fun plannedVideoExportSeconds(
    source: AudioExportDialogSource,
    durationCapSeconds: Double?
): Double {
    val track = source.durationSeconds.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
    return durationCapSeconds?.let { minOf(it, track) } ?: track
}

internal fun videoExportFrameCount(durationSeconds: Double, fps: Int): Long =
    ceil(durationSeconds * fps).toLong()

internal fun formatVideoExportSizeEstimate(
    durationSeconds: Double,
    videoBitrateBps: Long?,
    audioCodec: VideoExportAudioCodec,
    audioBitrateBps: Int?
): String {
    if (videoBitrateBps == null) return "Size depends on quality"
    if (durationSeconds <= 0.0 || !durationSeconds.isFinite()) return "Size depends on duration"
    val audioBps = if (audioCodec == VideoExportAudioCodec.Flac) {
        0L
    } else {
        (audioBitrateBps ?: 192_000).toLong()
    }
    val bytes = durationSeconds * (videoBitrateBps + audioBps) / 8.0
    val suffix = if (audioCodec == VideoExportAudioCodec.Flac) " · lossless audio" else ""
    return "≈ ${formatByteCount(bytes.roundToLong())}$suffix"
}

internal fun isVideoExportTriggerApplicable(mode: VisualizationMode): Boolean =
    mode == VisualizationMode.ChannelScope || mode == VisualizationMode.Oscilloscope

internal fun suggestedVideoExportFileName(
    title: String,
    container: VideoExportContainer = VideoExportContainer.Mp4
): String {
    val base = title.trim()
        .replace(Regex("[\\\\/:*?\"<>|]"), "_")
        .ifBlank { "video-export" }
    return "$base.${container.extension}"
}

internal fun videoExportContainerOf(fileName: String): VideoExportContainer? {
    val extension = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
    return VideoExportContainer.entries.firstOrNull { it.extension == extension }
}

internal fun VideoExportUiRequest.plannedDurationSeconds(): Double =
    plannedVideoExportSeconds(source, durationCapSeconds)

internal fun VideoExportUiRequest.frameCount(): Long =
    videoExportFrameCount(plannedDurationSeconds(), fps)
