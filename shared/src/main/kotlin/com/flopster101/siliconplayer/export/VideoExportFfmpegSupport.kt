package com.flopster101.siliconplayer.export

import java.io.File
import java.util.concurrent.TimeUnit

internal fun probeFfmpegEncoders(executable: String): Set<String>? = runCatching {
    val process = ProcessBuilder(executable, "-hide_banner", "-encoders")
        .redirectErrorStream(true)
        .start()
    val output = process.inputStream.bufferedReader().use { it.readText() }
    if (!process.waitFor(20, TimeUnit.SECONDS)) {
        process.destroyForcibly()
        return@runCatching null
    }
    if (process.exitValue() != 0) return@runCatching null
    parseFfmpegEncoderNames(output)
}.getOrNull()

internal fun parseFfmpegEncoderNames(output: String): Set<String> =
    output.lineSequence()
        .mapNotNull { line ->
            val match = Regex("^ ([VA])([.A-Z]{5}) +([^ ]+)").find(line) ?: return@mapNotNull null
            val name = match.groupValues[3]
            if (name == "=" || name.startsWith("-")) null else name
        }
        .toSet()

internal fun availableVideoCodecs(encoders: Set<String>): List<VideoExportCodec> =
    VideoExportCodec.entries.filter { codec -> codec.encoderCandidates.any { it in encoders } }

internal fun availableVideoAudioCodecs(encoders: Set<String>): List<VideoExportAudioCodec> =
    VideoExportAudioCodec.entries.filter { codec -> codec.encoderCandidates.any { it in encoders } }

internal fun resolveVideoEncoder(codec: VideoExportCodec, encoders: Set<String>): String =
    requireNotNull(codec.encoderCandidates.firstOrNull { it in encoders }) {
        "FFmpeg has no ${codec.label} encoder (need " +
            codec.encoderCandidates.joinToString(" or ") + ")."
    }

internal fun resolveVideoAudioEncoder(codec: VideoExportAudioCodec, encoders: Set<String>): String =
    requireNotNull(codec.encoderCandidates.firstOrNull { it in encoders }) {
        "FFmpeg has no ${codec.label} audio encoder."
    }

internal fun buildFfmpegVideoArguments(
    executable: String,
    audioFile: File,
    output: File,
    width: Int,
    height: Int,
    fps: Int,
    audioSampleRateHz: Int,
    videoBitrate: String,
    videoEncoder: String,
    audioEncoder: String,
    audioCodec: VideoExportAudioCodec,
    audioBitrateBps: Int?,
    metadata: AudioExportMetadata?,
    container: VideoExportContainer = VideoExportContainer.Mp4
): List<String> {
    val command = mutableListOf(
        executable, "-hide_banner", "-loglevel", "warning", "-y",
        "-f", "rawvideo", "-pixel_format", "rgba",
        "-video_size", "${width}x${height}",
        "-framerate", fps.toString(), "-i", "pipe:0",
        "-f", "f32le", "-ar", audioSampleRateHz.toString(),
        "-ac", "2", "-i", audioFile.absolutePath,
        "-map", "0:v:0", "-map", "1:a:0",
        "-c:v", videoEncoder
    )
    command += videoEncoderPresetArguments(videoEncoder)
    command += listOf("-b:v", videoBitrate, "-pix_fmt", "yuv420p")
    if (videoEncoder == "libx265" && container == VideoExportContainer.Mp4) {
        command += listOf("-tag:v", "hvc1")
    }
    command += listOf("-c:a", audioEncoder)
    if (audioCodec != VideoExportAudioCodec.Flac) {
        val bitrate = audioBitrateBps ?: 192_000
        command += listOf("-b:a", "${bitrate / 1000}k")
    }
    if (metadata != null) {
        command += ffmpegMetadataArguments(metadata)
    }
    command += listOf("-shortest")
    if (container == VideoExportContainer.Mp4) {
        command += listOf("-movflags", "+faststart")
    }
    command += listOf("-f", container.ffmpegMuxer, output.absolutePath)
    return command
}

internal fun videoEncoderPresetArguments(encoder: String): List<String> = when (encoder) {
    "libx264", "libx265" -> listOf("-preset", "veryfast")
    "libvpx", "libvpx-vp9" -> listOf("-deadline", "good", "-cpu-used", "5")
    "libsvtav1" -> listOf("-preset", "10")
    else -> emptyList()
}
