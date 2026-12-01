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

/**
 * Lists every installed video encoder instead of only the supported formats, so
 * the export dialog can pick between the vendor encoders and the software ones.
 */
internal fun detectAndroidMediaCodecVideoEncoderOptions(): List<VideoExportEncoderOption> {
    val codecs = runCatching { MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos.toList() }
        .getOrNull().orEmpty()
    return codecs.asSequence()
        .filter { it.isEncoder }
        .filter { info ->
            // Aliases only repeat a component under another name.
            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || !info.isAlias
        }
        .withIndex()
        .flatMap { (index, info) ->
            VideoExportCodec.entries.asSequence()
                .mapNotNull { choice ->
                    val mime = androidMediaCodecVideoMime(choice) ?: return@mapNotNull null
                    val supported = runCatching {
                        info.supportedTypes.any { it.equals(mime, ignoreCase = true) }
                    }.getOrDefault(false)
                    if (!supported) return@mapNotNull null
                    IndexedValue(
                        index,
                        VideoExportEncoderOption(
                            codec = choice,
                            label = videoEncoderLabel(choice, info.name),
                            codecName = info.name
                        )
                    )
                }
        }
        // Hardware encoders stay on top, then the formats in declaration order.
        .sortedWith(
            compareBy({ isSoftwareCodec(it.value.codecName.orEmpty()) }, { it.value.codec.ordinal }, { it.index })
        )
        .map { it.value }
        // A component can back more than one format, so keep it once per format.
        .distinct()
        .toList()
}

private fun isSoftwareCodec(codecName: String): Boolean =
    codecName.startsWith("c2.android.", ignoreCase = true) ||
        codecName.startsWith("OMX.google.", ignoreCase = true)

internal fun androidMediaCodecVideoMime(codec: VideoExportCodec): String? = when (codec) {
    VideoExportCodec.H264 -> MediaFormat.MIMETYPE_VIDEO_AVC
    VideoExportCodec.Hevc -> MediaFormat.MIMETYPE_VIDEO_HEVC
    VideoExportCodec.Av1 ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) MediaFormat.MIMETYPE_VIDEO_AV1 else null
    VideoExportCodec.Vp9 -> MediaFormat.MIMETYPE_VIDEO_VP9
    VideoExportCodec.Vp8 -> MediaFormat.MIMETYPE_VIDEO_VP8
}

/**
 * Containers MediaMuxer can write here. MP4 takes the AVC/HEVC/AV1 encoders;
 * WebM needs a VP9/VP8 encoder and the Opus encoder for its audio track.
 */
internal fun androidMediaCodecVideoContainers(
    videoEncoders: List<VideoExportEncoderOption>,
    audioCodecs: Set<AudioExportCodec>
): List<VideoExportContainer> {
    val webm = videoEncoders.any {
        it.codec == VideoExportCodec.Vp9 || it.codec == VideoExportCodec.Vp8
    } && AudioExportCodec.Opus in audioCodecs
    return listOfNotNull(VideoExportContainer.Mp4, VideoExportContainer.WebM.takeIf { webm })
}

/**
 * Creates an encoder for [codec], preferring a vendor implementation over a
 * software one. MediaCodec's default pick is often the generic `c2.android.*`
 * encoder even when a faster vendor encoder is installed.
 */
internal fun createAndroidMediaCodecEncoder(codec: AudioExportCodec): MediaCodec =
    createAndroidMediaCodecEncoderForMime(androidMediaCodecMime(codec))

internal fun createAndroidMediaCodecVideoEncoder(
    codec: VideoExportCodec,
    codecName: String? = null
): MediaCodec {
    val mime = requireNotNull(androidMediaCodecVideoMime(codec)) {
        "$codec is not supported on this device."
    }
    if (codecName != null) {
        val exists = runCatching {
            MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos.any { info ->
                info.isEncoder && info.name == codecName && runCatching {
                    info.supportedTypes.any { it.equals(mime, ignoreCase = true) }
                }.getOrDefault(false)
            }
        }.getOrDefault(false)
        check(exists) { "$codecName cannot encode ${codec.label} on this device." }
        return MediaCodec.createByCodecName(codecName)
    }
    return createAndroidMediaCodecEncoderForMime(mime)
}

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
