package com.flopster101.siliconplayer.ui.dialogs

import com.flopster101.siliconplayer.EndFadeCurve
import com.flopster101.siliconplayer.NativeBridge
import com.flopster101.siliconplayer.PlaylistTrackEntry
import com.flopster101.siliconplayer.VisualizationChannelScopeAntialiasMethod
import com.flopster101.siliconplayer.VisualizationMode
import com.flopster101.siliconplayer.VisualizationOscTriggerMode
import com.flopster101.siliconplayer.applyDecoderPriorityOrder
import com.flopster101.siliconplayer.export.AudioExportDialogSource
import com.flopster101.siliconplayer.export.AudioExportEncoder
import com.flopster101.siliconplayer.export.AudioExportFadePlacement
import com.flopster101.siliconplayer.export.AudioExportLoopType
import com.flopster101.siliconplayer.export.AudioExportPlatformAdapter
import com.flopster101.siliconplayer.export.AudioExportRepeatMode
import com.flopster101.siliconplayer.export.MAX_VIDEO_EXPORT_REPEATS
import com.flopster101.siliconplayer.export.VideoExportAudioCodec
import com.flopster101.siliconplayer.export.VideoExportCodec
import com.flopster101.siliconplayer.export.VideoExportContainer
import com.flopster101.siliconplayer.export.VideoExportEncoderOption
import com.flopster101.siliconplayer.export.VideoExportSettingsSource
import com.flopster101.siliconplayer.export.VideoExportTiming
import com.flopster101.siliconplayer.export.VideoExportUiRequest
import com.flopster101.siliconplayer.export.defaultVideoExportFileName
import com.flopster101.siliconplayer.export.formatVideoExportBitrate
import com.flopster101.siliconplayer.export.formatVideoExportSizeEstimate
import com.flopster101.siliconplayer.export.parseVideoExportBitrateBps
import com.flopster101.siliconplayer.export.plannedVideoExportSeconds
import com.flopster101.siliconplayer.export.videoExportBitratePresetsBps
import com.flopster101.siliconplayer.export.videoExportResolutionPresets
import com.flopster101.siliconplayer.export.videoExportSchedule
import com.flopster101.siliconplayer.export.videoExportTrackSeconds
import com.flopster101.siliconplayer.formatTime
import com.flopster101.siliconplayer.platform.AppPreferences
import com.flopster101.siliconplayer.resolvePlaylistEntryLocalFile
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

internal data class HsvColor(val hue: Float, val saturation: Float, val value: Float)

internal fun rgbToHsv(r: Int, g: Int, b: Int): HsvColor {
    val rf = r.coerceIn(0, 255) / 255f
    val gf = g.coerceIn(0, 255) / 255f
    val bf = b.coerceIn(0, 255) / 255f
    val max = maxOf(rf, gf, bf)
    val min = minOf(rf, gf, bf)
    val delta = max - min

    val v = max
    val s = if (max == 0f) 0f else delta / max
    val h = when {
        delta == 0f -> 0f
        max == rf -> (((gf - bf) / delta) % 6f)
        max == gf -> (((bf - rf) / delta) + 2f)
        else -> (((rf - gf) / delta) + 4f)
    }
    val hue = ((h * 60f) % 360f + 360f) % 360f
    return HsvColor(hue, s, v)
}

internal fun hsvToRgb(h: Float, s: Float, v: Float): Triple<Int, Int, Int> {
    val hue = ((h % 360f) + 360f) % 360f
    val sat = s.coerceIn(0f, 1f)
    val valVal = v.coerceIn(0f, 1f)

    val c = valVal * sat
    val hPrime = hue / 60f
    val x = c * (1f - abs((hPrime % 2f) - 1f))
    val m = valVal - c

    val (r1, g1, b1) = when {
        hPrime < 1f -> Triple(c, x, 0f)
        hPrime < 2f -> Triple(x, c, 0f)
        hPrime < 3f -> Triple(0f, c, x)
        hPrime < 4f -> Triple(0f, x, c)
        hPrime < 5f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }

    val r = ((r1 + m) * 255f).roundToInt().coerceIn(0, 255)
    val g = ((g1 + m) * 255f).roundToInt().coerceIn(0, 255)
    val b = ((b1 + m) * 255f).roundToInt().coerceIn(0, 255)
    return Triple(r, g, b)
}

internal fun parseHexColor(input: String): Int? {
    val clean = input.trim().removePrefix("#").trim()
    return when (clean.length) {
        3 -> {
            val r = clean.substring(0, 1).toIntOrNull(16) ?: return null
            val g = clean.substring(1, 2).toIntOrNull(16) ?: return null
            val b = clean.substring(2, 3).toIntOrNull(16) ?: return null
            (0xFF shl 24) or (r * 0x11 shl 16) or (g * 0x11 shl 8) or (b * 0x11)
        }
        6 -> {
            val num = clean.toLongOrNull(16) ?: return null
            (0xFF shl 24) or num.toInt()
        }
        8 -> {
            val num = clean.toLongOrNull(16) ?: return null
            (0xFF shl 24) or (num.toInt() and 0x00FFFFFF)
        }
        else -> null
    }
}

internal fun formatHexRgb(r: Int, g: Int, b: Int): String {
    return String.format(Locale.US, "#%02X%02X%02X", r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
}

internal fun asArgbInt(r: Int, g: Int, b: Int): Int {
    return (0xFF shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)
}


internal data class PlayWithNativeChoices(
    val claimants: List<String>,
    val disabledSupporters: List<String>,
    val allEnabled: List<String>
)

internal fun readPlayWithNativeChoices(path: String, showDisabled: Boolean): PlayWithNativeChoices {
    val claimants = NativeBridge.getDecoderClaimantsForFile(path).toList()
    val disabled = if (showDisabled) {
        NativeBridge.getDecoderExtensionSupportersForFile(path).filter { it !in claimants }
    } else emptyList()
    return PlayWithNativeChoices(
        claimants,
        disabled,
        NativeBridge.getRegisteredDecoderNames().filter(NativeBridge::isDecoderEnabled)
    )
}

internal fun promoteDecoderForFile(file: File, selected: String, prefs: AppPreferences): Boolean {
    val winner = NativeBridge.getDecoderClaimantsForFile(file.absolutePath).firstOrNull() ?: return false
    if (selected == winner) return false
    val order = NativeBridge.getRegisteredDecoderNames().toMutableList()
    if (!order.remove(selected)) return false
    val winnerIndex = order.indexOf(winner)
    if (winnerIndex < 0) return false
    order.add(winnerIndex, selected)
    applyDecoderPriorityOrder(order, prefs)
    return true
}


internal fun playlistSelectorSubtitle(entry: PlaylistTrackEntry): String {
    val details = buildList {
        entry.artist
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let(::add)
        entry.subtuneIndex?.let { add("Subtune ${it + 1}") }
        entry.album
            ?.trim()
            ?.takeIf { it.isNotEmpty() && !contains(it) }
            ?.let(::add)
    }
    if (details.isNotEmpty()) {
        return details.joinToString(" • ")
    }
    return resolvePlaylistEntryLocalFile(entry.source)?.name ?: entry.source
}


internal fun formatSampleRateForInspector(rateHz: Int): String {
    if (rateHz <= 0) return "Unknown"
    return if (rateHz % 1000 == 0) {
        "${rateHz / 1000}.0 kHz"
    } else {
        String.format(Locale.US, "%.1f kHz", rateHz / 1000.0)
    }
}


internal class VideoExportTabState(
    val source: AudioExportDialogSource,
    private val platform: AudioExportPlatformAdapter,
    val supportedVisualizers: List<VisualizationMode>,
    stampMs: Long? = null
) {
    var encoder =(platform.encoders.first())
    var container =(
        platform.videoContainersFor(platform.encoders.first()).firstOrNull()
            ?: VideoExportContainer.Mp4
    )
    var videoEncoder =(
        platform.videoEncoderOptionsFor(platform.encoders.first()).firstOrNull()
            ?: VideoExportEncoderOption(VideoExportCodec.H264, VideoExportCodec.H264.label)
    )
    var resolutionPresetIndex =(
        videoExportResolutionPresets.indexOf(1920 to 1080).takeIf { it >= 0 } ?: 0
    )
    var customResolution =(false)
    var widthText =("1920")
    var heightText =("1080")
    var fps =(30)
    var bitratePresetIndex =(
        videoExportBitratePresetsBps.indexOf(12_000_000L).takeIf { it >= 0 } ?: 0
    )
    var customBitrate =(false)
    var bitrateText =("12M")
    var visualizer =(
        supportedVisualizers.firstOrNull { it == VisualizationMode.ChannelScope }
            ?: supportedVisualizers.firstOrNull()
            ?: VisualizationMode.ChannelScope
    )
    var settingsSource =(VideoExportSettingsSource.AppSettings)
    var preferVulkan =(true)
    var antialiasMethod =(VisualizationChannelScopeAntialiasMethod.Fast)
    var triggerMode =(VisualizationOscTriggerMode.Rising)
    var loopType =(
        if (source.durationReliable) AudioExportLoopType.Repeat else AudioExportLoopType.Duration
    )
    var repeatCountText =("1")
    var repeatMode =(AudioExportRepeatMode.LoopPoint)
    var loopDurationText =(formatTime(source.durationSeconds))
    var customDuration =(false)
    var durationText =("60")
    var fadeDurationMs =(0)
    var fadeCurve =(EndFadeCurve.EaseOut)
    var fadePlacement =(AudioExportFadePlacement.Tail)
    var fadeVideo =(true)
    var audioCodec =(VideoExportAudioCodec.Aac)
    var audioBitrateBps =(192_000)
    var includeMetadata =(true)
    var useActiveGain =(true)
    var useActiveEffects =(true)
    val exportStampMs: Long = stampMs ?: System.currentTimeMillis()
    var visualizationExpanded =(false)
    var audioTrackExpanded =(false)
    var timingExpanded =(false)

    val resolution: Pair<Int, Int>?
        get() = if (customResolution) {
            val width = widthText.toIntOrNull()
            val height = heightText.toIntOrNull()
            if (width != null && height != null) width to height else null
        } else {
            videoExportResolutionPresets.getOrNull(resolutionPresetIndex)
        }

    val invalidResolution: Boolean
        get() {
            val (width, height) = resolution ?: return true
            return width !in 16..7680 || height !in 16..4320 ||
                width % 2 != 0 || height % 2 != 0
        }

    val bitrateTextValue: String
        get() = if (customBitrate) {
            bitrateText
        } else {
            val bps = videoExportBitratePresetsBps.getOrNull(bitratePresetIndex) ?: 12_000_000L
            "${bps / 1_000_000}M"
        }

    val bitrateBps: Long?
        get() = parseVideoExportBitrateBps(bitrateTextValue)

    val invalidBitrate: Boolean
        get() = bitrateBps == null

    val durationCapSeconds: Double?
        get() = if (customDuration) durationText.toDoubleOrNull() else null

    val invalidDuration: Boolean
        get() = customDuration && (durationCapSeconds == null || durationCapSeconds!! <= 0.0)

    val repeatCount: Int?
        get() = repeatCountText.toIntOrNull()?.takeIf { it in 1..MAX_VIDEO_EXPORT_REPEATS }

    val loopDurationSeconds: Double?
        get() = loopDurationText.toDoubleOrNull()?.takeIf { it > 0.0 }

    val invalidRepeat: Boolean
        get() = loopType == AudioExportLoopType.Repeat && repeatCount == null

    val invalidLoopDuration: Boolean
        get() = loopType == AudioExportLoopType.Duration && loopDurationSeconds == null

    val timing: VideoExportTiming
        get() = VideoExportTiming(
            loopType = loopType,
            repeatCount = repeatCount ?: 1,
            repeatMode = repeatMode,
            loopDurationSeconds = if (loopType == AudioExportLoopType.Duration) {
                loopDurationSeconds ?: videoExportTrackSeconds(source).takeIf { it > 0.0 }
            } else {
                null
            },
            durationCapSeconds = durationCapSeconds,
            endFadeDurationMs = fadeDurationMs,
            endFadeCurve = fadeCurve,
            endFadePlacement = fadePlacement,
            fadeVideo = fadeVideo
        )

    val externalBinaryMissing: Boolean
        get() = encoder == AudioExportEncoder.ExternalFfmpeg && platform.externalBinaryLocation == null

    val plannedSeconds: Double
        get() = plannedVideoExportSeconds(videoExportTrackSeconds(source), timing, fps)

    val frameCount: Long
        get() = videoExportSchedule(videoExportTrackSeconds(source), timing, fps).totalFrames

    val containers: List<VideoExportContainer>
        get() = platform.videoContainersFor(encoder)

    val videoEncoders: List<VideoExportEncoderOption>
        get() = platform.videoEncoderOptionsFor(encoder).filter { container.supports(it.codec) }

    val videoAudioCodecs: List<VideoExportAudioCodec>
        get() = platform.videoAudioCodecsFor(encoder).filter { it in container.audioCodecs }

    val canExport: Boolean
        get() = !invalidResolution && !invalidBitrate && !invalidDuration &&
            !invalidRepeat && !invalidLoopDuration && !externalBinaryMissing &&
            container in containers &&
            videoEncoder in videoEncoders &&
            audioCodec in videoAudioCodecs &&
            visualizer in supportedVisualizers &&
            frameCount in 1..Int.MAX_VALUE.toLong()

    fun changeEncoder(choice: AudioExportEncoder) {
        encoder = choice
        if (container !in containers) {
            container = containers.firstOrNull() ?: container
        }
        val options = videoEncoders
        if (videoEncoder !in options) {
            // Keep the format when the new encoder offers it; only the component changes.
            videoEncoder = options.firstOrNull { it.codec == videoEncoder.codec }
                ?: options.firstOrNull()
                ?: videoEncoder
        }
        if (audioCodec !in videoAudioCodecs) videoAudioCodecs.firstOrNull()?.let { audioCodec = it }
    }

    fun changeContainer(choice: VideoExportContainer) {
        container = choice
        val options = videoEncoders
        if (videoEncoder !in options) {
            videoEncoder = options.firstOrNull()
                ?: VideoExportEncoderOption(VideoExportCodec.H264, VideoExportCodec.H264.label)
        }
        if (audioCodec !in videoAudioCodecs) videoAudioCodecs.firstOrNull()?.let { audioCodec = it }
        platform.resetDestination(
            defaultVideoExportFileName(source.title, visualizer, container, exportStampMs)
        )
    }

    val visualizationSummary: String
        get() = "${visualizer.label} · " +
            if (settingsSource == VideoExportSettingsSource.AppSettings) "app settings" else "custom"

    val audioTrackSummary: String
        get() {
            val quality = if (audioCodec == VideoExportAudioCodec.Flac) {
                audioCodec.label
            } else {
                "${audioCodec.label} ${formatVideoExportBitrate(audioBitrateBps.toLong())}"
            }
            return "$quality · gain ${if (useActiveGain) "on" else "off"} · " +
                "effects ${if (useActiveEffects) "on" else "off"}"
        }

    val timingSummary: String
        get() = "${formatTime(plannedSeconds)} · $frameCount frames"

    val sizeEstimate: String
        get() = formatVideoExportSizeEstimate(
            durationSeconds = plannedSeconds,
            videoBitrateBps = bitrateBps,
            audioCodec = audioCodec,
            audioBitrateBps = audioBitrateBps.takeIf { audioCodec != VideoExportAudioCodec.Flac }
        )

    fun buildRequest(
        destinationLocation: String,
        overwriteExisting: Boolean = false,
        destinationName: String? = null
    ): VideoExportUiRequest {
        val (width, height) = requireNotNull(resolution)
        val custom = settingsSource == VideoExportSettingsSource.Custom
        return VideoExportUiRequest(
            source = source,
            encoder = encoder,
            externalBinaryLocation = platform.externalBinaryLocation,
            destinationLocation = destinationLocation,
            overwriteExisting = overwriteExisting,
            destinationName = destinationName ?: defaultVideoExportFileName(
                source.title, visualizer, container, exportStampMs
            ),
            container = container,
            videoCodec = videoEncoder.codec,
            videoEncoderName = videoEncoder.codecName,
            fps = fps,
            width = width,
            height = height,
            videoBitrate = bitrateTextValue,
            visualizer = visualizer,
            settingsSource = settingsSource,
            preferVulkan = if (custom) preferVulkan else true,
            channelScopeAntialiasMethod = if (custom) antialiasMethod else null,
            channelScopeTriggerMode = if (custom) triggerMode else null,
            timing = timing,
            audioCodec = audioCodec,
            audioBitrateBps = audioBitrateBps.takeIf { audioCodec != VideoExportAudioCodec.Flac },
            includeMetadata = includeMetadata,
            useActiveGain = useActiveGain,
            useActiveEffects = useActiveEffects
        )
    }
}
