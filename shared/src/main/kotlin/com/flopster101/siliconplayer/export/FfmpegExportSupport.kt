package com.flopster101.siliconplayer.export

import com.flopster101.siliconplayer.SiliconCoreBridge
import org.json.JSONObject

internal fun ffmpegMetadataArguments(metadata: AudioExportMetadata): List<String> {
    val json = JSONObject()
        .put("title", metadata.title ?: "")
        .put("artist", metadata.artist ?: "")
        .put("album", metadata.album ?: "")
        .put("composer", metadata.composer ?: "")
        .put("genre", metadata.genre ?: "")
        .put("date", metadata.date ?: "")
        .put("copyright", metadata.copyright ?: "")
        .put("comment", metadata.comment ?: "")
    return JSONArrayStringList(
        SiliconCoreBridge.exportFfmpegMetadataArguments(json.toString())
    )
}

internal fun parseFfmpegArgumentList(raw: String): List<String> {
    val result = JSONObject(SiliconCoreBridge.exportParseFfmpegArgumentList(raw))
    require(result.optBoolean("ok", false)) { result.optString("error", "Invalid --ffmpegArgs.") }
    return JSONArrayStringList(result.optJSONArray("arguments")?.toString() ?: "[]")
}

internal fun easyFfmpegOutputArguments(codec: AudioExportCodec, bitrateBps: Int?): List<String> =
    JSONArrayStringList(
        SiliconCoreBridge.exportEasyFfmpegOutputArguments(codec.name, bitrateBps ?: -1)
    )
