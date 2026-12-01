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

internal enum class VideoExportCodec(val label: String, val encoderCandidates: List<String>) {
    H264("H.264", listOf("libx264")),
    Hevc("HEVC · H.265", listOf("libx265")),
    Av1("AV1", listOf("libsvtav1", "libaom-av1"))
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
    val videoCodec: VideoExportCodec,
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

internal fun suggestedVideoExportFileName(title: String): String {
    val base = title.trim()
        .replace(Regex("[\\\\/:*?\"<>|]"), "_")
        .ifBlank { "video-export" }
    return "$base.mp4"
}

internal fun VideoExportUiRequest.plannedDurationSeconds(): Double =
    plannedVideoExportSeconds(source, durationCapSeconds)

internal fun VideoExportUiRequest.frameCount(): Long =
    videoExportFrameCount(plannedDurationSeconds(), fps)
