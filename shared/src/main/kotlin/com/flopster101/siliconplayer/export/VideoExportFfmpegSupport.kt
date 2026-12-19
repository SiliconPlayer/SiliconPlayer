package com.flopster101.siliconplayer.export

import com.flopster101.siliconplayer.SiliconCoreBridge
import java.io.File
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.json.JSONObject

internal fun JSONArrayStringList(raw: String): List<String> {
    val array = org.json.JSONArray(raw)
    return (0 until array.length()).map { array.optString(it) }
}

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
    JSONArrayStringList(SiliconCoreBridge.exportParseFfmpegEncoderNames(output)).toSet()

internal fun videoCodecsJson(encoders: Set<String>): String =
    JSONArray().apply { encoders.sorted().forEach { put(it) } }.toString()

internal fun availableVideoCodecs(encoders: Set<String>): List<VideoExportCodec> {
    val names = JSONArrayStringList(SiliconCoreBridge.exportAvailableVideoCodecs(videoCodecsJson(encoders)))
    return names.mapNotNull { name -> VideoExportCodec.entries.firstOrNull { it.name == name } }
}

internal fun availableVideoAudioCodecs(encoders: Set<String>): List<VideoExportAudioCodec> {
    val names = JSONArrayStringList(SiliconCoreBridge.exportAvailableVideoAudioCodecs(videoCodecsJson(encoders)))
    return names.mapNotNull { name -> VideoExportAudioCodec.entries.firstOrNull { it.name == name } }
}

internal fun resolveVideoEncoder(codec: VideoExportCodec, encoders: Set<String>): String {
    val result = JSONObject(
        SiliconCoreBridge.exportResolveVideoEncoder(codec.name, videoCodecsJson(encoders))
    )
    require(result.optBoolean("ok", false)) { result.optString("error", "No encoder for ${codec.label}.") }
    return result.getString("encoder")
}

internal fun resolveVideoAudioEncoder(codec: VideoExportAudioCodec, encoders: Set<String>): String {
    val result = JSONObject(
        SiliconCoreBridge.exportResolveVideoAudioEncoder(codec.name, videoCodecsJson(encoders))
    )
    require(result.optBoolean("ok", false)) { result.optString("error", "No audio encoder for ${codec.label}.") }
    return result.getString("encoder")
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
    val params = JSONObject()
        .put("executable", executable)
        .put("audioFile", audioFile.absolutePath)
        .put("output", output.absolutePath)
        .put("width", width)
        .put("height", height)
        .put("fps", fps)
        .put("audioSampleRateHz", audioSampleRateHz)
        .put("videoBitrate", videoBitrate)
        .put("videoEncoder", videoEncoder)
        .put("audioEncoder", audioEncoder)
        .put("audioCodec", audioCodec.name)
        .put("audioBitrateBps", audioBitrateBps ?: JSONObject.NULL)
        .put("container", container.name)
    if (metadata != null) {
        params.put(
            "metadata",
            JSONObject()
                .put("title", metadata.title ?: "")
                .put("artist", metadata.artist ?: "")
                .put("album", metadata.album ?: "")
                .put("composer", metadata.composer ?: "")
                .put("genre", metadata.genre ?: "")
                .put("date", metadata.date ?: "")
                .put("copyright", metadata.copyright ?: "")
                .put("comment", metadata.comment ?: "")
        )
    }
    return JSONArrayStringList(
        SiliconCoreBridge.exportBuildFfmpegVideoArguments(params.toString())
    )
}

internal fun videoEncoderPresetArguments(encoder: String): List<String> =
    JSONArrayStringList(SiliconCoreBridge.exportVideoEncoderPresetArguments(encoder))
