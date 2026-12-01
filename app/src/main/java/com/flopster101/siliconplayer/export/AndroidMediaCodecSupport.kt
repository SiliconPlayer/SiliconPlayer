package com.flopster101.siliconplayer.export

import android.media.MediaCodec
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build

internal fun detectAndroidMediaCodecEncoders(): Set<AudioExportCodec> {
    val codecs = runCatching { MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos.toList() }
        .getOrNull().orEmpty()
    return listOf(
        AudioExportCodec.Aac,
        AudioExportCodec.AmrNb,
        AudioExportCodec.Opus,
        AudioExportCodec.Flac
    ).filterTo(mutableSetOf()) { choice ->
        val mime = androidMediaCodecMime(choice)
        codecs.any { info ->
            info.isEncoder && runCatching {
                info.supportedTypes.any { it.equals(mime, ignoreCase = true) }
            }.getOrDefault(false)
        }
    }
}

internal fun androidMediaCodecMime(codec: AudioExportCodec): String = when (codec) {
    AudioExportCodec.Aac -> MediaFormat.MIMETYPE_AUDIO_AAC
    AudioExportCodec.AmrNb -> MediaFormat.MIMETYPE_AUDIO_AMR_NB
    AudioExportCodec.Opus -> MediaFormat.MIMETYPE_AUDIO_OPUS
    AudioExportCodec.Flac -> MediaFormat.MIMETYPE_AUDIO_FLAC
    else -> throw IllegalArgumentException("$codec is not a MediaCodec output")
}

internal fun detectAndroidMediaCodecVideoEncoders(): Set<VideoExportCodec> {
    val codecs = runCatching { MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos.toList() }
        .getOrNull().orEmpty()
    return listOf(VideoExportCodec.H264, VideoExportCodec.Hevc, VideoExportCodec.Av1)
        .filterTo(mutableSetOf()) { choice ->
            val mime = androidMediaCodecVideoMime(choice) ?: return@filterTo false
            codecs.any { info ->
                info.isEncoder && runCatching {
                    info.supportedTypes.any { it.equals(mime, ignoreCase = true) }
                }.getOrDefault(false)
            }
        }
}

internal fun androidMediaCodecVideoMime(codec: VideoExportCodec): String? = when (codec) {
    VideoExportCodec.H264 -> MediaFormat.MIMETYPE_VIDEO_AVC
    VideoExportCodec.Hevc -> MediaFormat.MIMETYPE_VIDEO_HEVC
    VideoExportCodec.Av1 ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) MediaFormat.MIMETYPE_VIDEO_AV1 else null
    VideoExportCodec.Vp9 -> MediaFormat.MIMETYPE_VIDEO_VP9
    VideoExportCodec.Vp8 -> MediaFormat.MIMETYPE_VIDEO_VP8
}

/**
 * Creates an encoder for [codec], preferring a vendor implementation over a
 * software one. MediaCodec's default pick is often the generic `c2.android.*`
 * encoder even when a faster vendor encoder is installed.
 */
internal fun createAndroidMediaCodecEncoder(codec: AudioExportCodec): MediaCodec =
    createAndroidMediaCodecEncoderForMime(androidMediaCodecMime(codec))

internal fun createAndroidMediaCodecVideoEncoder(codec: VideoExportCodec): MediaCodec =
    createAndroidMediaCodecEncoderForMime(
        requireNotNull(androidMediaCodecVideoMime(codec)) { "$codec is not supported on this device." }
    )

private fun createAndroidMediaCodecEncoderForMime(mime: String): MediaCodec {
    val candidates = runCatching {
        MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos
            .filter { info ->
                info.isEncoder && runCatching {
                    info.supportedTypes.any { it.equals(mime, ignoreCase = true) }
                }.getOrDefault(false)
            }
            .sortedBy { it.isSoftwareOnly }
    }.getOrDefault(emptyList())
    candidates.forEach { info ->
        runCatching { return MediaCodec.createByCodecName(info.name) }
    }
    return MediaCodec.createEncoderByType(mime)
}
