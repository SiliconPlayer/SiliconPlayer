package com.flopster101.siliconplayer.ui.dialogs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.flopster101.siliconplayer.ui.theme.ConnectedButtonGroup
import com.flopster101.siliconplayer.ui.theme.ConnectedButtonGroupItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.flopster101.siliconplayer.EndFadeCurve
import com.flopster101.siliconplayer.VisualizationChannelScopeAntialiasMethod
import com.flopster101.siliconplayer.VisualizationMode
import com.flopster101.siliconplayer.VisualizationOscTriggerMode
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
import com.flopster101.siliconplayer.export.isVideoExportTriggerApplicable
import com.flopster101.siliconplayer.export.parseVideoExportBitrateBps
import com.flopster101.siliconplayer.export.plannedVideoExportSeconds
import com.flopster101.siliconplayer.export.suggestedVideoExportFileName
import com.flopster101.siliconplayer.export.videoExportBitratePresetsBps
import com.flopster101.siliconplayer.export.videoExportResolutionPresets
import com.flopster101.siliconplayer.export.videoExportSchedule
import com.flopster101.siliconplayer.export.videoExportTrackSeconds
import com.flopster101.siliconplayer.formatTime
import com.flopster101.siliconplayer.isVisualizationModeSupported

internal class VideoExportTabState(
    val source: AudioExportDialogSource,
    private val platform: AudioExportPlatformAdapter,
    val supportedVisualizers: List<VisualizationMode>,
    stampMs: Long? = null
) {
    var encoder by mutableStateOf(platform.encoders.first())
    var container by mutableStateOf(
        platform.videoContainersFor(platform.encoders.first()).firstOrNull()
            ?: VideoExportContainer.Mp4
    )
    var videoEncoder by mutableStateOf(
        platform.videoEncoderOptionsFor(platform.encoders.first()).firstOrNull()
            ?: VideoExportEncoderOption(VideoExportCodec.H264, VideoExportCodec.H264.label)
    )
    var resolutionPresetIndex by mutableIntStateOf(
        videoExportResolutionPresets.indexOf(1920 to 1080).takeIf { it >= 0 } ?: 0
    )
    var customResolution by mutableStateOf(false)
    var widthText by mutableStateOf("1920")
    var heightText by mutableStateOf("1080")
    var fps by mutableIntStateOf(30)
    var bitratePresetIndex by mutableIntStateOf(
        videoExportBitratePresetsBps.indexOf(12_000_000L).takeIf { it >= 0 } ?: 0
    )
    var customBitrate by mutableStateOf(false)
    var bitrateText by mutableStateOf("12M")
    var visualizer by mutableStateOf(
        supportedVisualizers.firstOrNull { it == VisualizationMode.ChannelScope }
            ?: supportedVisualizers.firstOrNull()
            ?: VisualizationMode.ChannelScope
    )
    var settingsSource by mutableStateOf(VideoExportSettingsSource.AppSettings)
    var preferVulkan by mutableStateOf(true)
    var antialiasMethod by mutableStateOf(VisualizationChannelScopeAntialiasMethod.Fast)
    var triggerMode by mutableStateOf(VisualizationOscTriggerMode.Rising)
    var loopType by mutableStateOf(
        if (source.durationReliable) AudioExportLoopType.Repeat else AudioExportLoopType.Duration
    )
    var repeatCountText by mutableStateOf("1")
    var repeatMode by mutableStateOf(AudioExportRepeatMode.LoopPoint)
    var loopDurationText by mutableStateOf(formatTime(source.durationSeconds))
    var customDuration by mutableStateOf(false)
    var durationText by mutableStateOf("60")
    var fadeDurationMs by mutableIntStateOf(0)
    var fadeCurve by mutableStateOf(EndFadeCurve.EaseOut)
    var fadePlacement by mutableStateOf(AudioExportFadePlacement.Tail)
    var fadeVideo by mutableStateOf(true)
    var audioCodec by mutableStateOf(VideoExportAudioCodec.Aac)
    var audioBitrateBps by mutableIntStateOf(192_000)
    var includeMetadata by mutableStateOf(true)
    var useActiveGain by mutableStateOf(true)
    var useActiveEffects by mutableStateOf(true)
    val exportStampMs: Long = stampMs ?: System.currentTimeMillis()
    var visualizationExpanded by mutableStateOf(false)
    var audioTrackExpanded by mutableStateOf(false)
    var timingExpanded by mutableStateOf(false)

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

@Composable
internal fun rememberVideoExportTabState(
    source: AudioExportDialogSource,
    platform: AudioExportPlatformAdapter,
    stampMs: Long
): VideoExportTabState {
    val supportedVisualizers = remember(source.sourceId, source.decoderName) {
        VisualizationMode.entries.filter {
            it != VisualizationMode.Off && isVisualizationModeSupported(it, source.decoderName)
        }
    }
    return remember(source.sourceId, stampMs) {
        VideoExportTabState(source, platform, supportedVisualizers, stampMs)
    }
}

@Composable
internal fun VideoExportTabContent(
    source: AudioExportDialogSource,
    platform: AudioExportPlatformAdapter,
    state: VideoExportTabState
) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column {
            AudioExportSectionLabel("Video")
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AudioExportDropdown(
                    label = "Encoder",
                    value = state.encoder,
                    values = platform.encoders,
                    valueLabel = { it.label },
                    onValueChange = state::changeEncoder,
                    modifier = Modifier.weight(1f)
                )
                AudioExportDropdown(
                    label = "Container",
                    value = state.container,
                    values = state.containers,
                    valueLabel = { it.label },
                    onValueChange = state::changeContainer,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        AudioExportDropdown(
            label = "Video codec",
            value = state.videoEncoder,
            values = state.videoEncoders,
            valueLabel = { it.label },
            onValueChange = { state.videoEncoder = it }
        )
        if (state.encoder == AudioExportEncoder.ExternalFfmpeg) {
            AudioExportExternalBinaryRow(platform)
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AudioExportDropdown(
                label = "Resolution",
                value = if (state.customResolution) -1 else state.resolutionPresetIndex,
                values = videoExportResolutionPresets.indices.toList() + (-1),
                valueLabel = { index ->
                    videoExportResolutionPresets.getOrNull(index)
                        ?.let { (width, height) -> "$width × $height" }
                        ?: "Custom…"
                },
                onValueChange = { index ->
                    if (index < 0) {
                        state.customResolution = true
                    } else {
                        state.customResolution = false
                        state.resolutionPresetIndex = index
                    }
                },
                modifier = Modifier.weight(1f)
            )
            AudioExportDropdown(
                label = "Frame rate",
                value = state.fps,
                values = listOf(24, 30, 60, 120),
                valueLabel = { "$it fps" },
                onValueChange = { state.fps = it },
                modifier = Modifier.weight(1f)
            )
        }
        if (state.customResolution) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AudioExportInputField(
                    label = "Width",
                    value = state.widthText,
                    onValueChange = { if (it.all(Char::isDigit)) state.widthText = it },
                    isError = state.invalidResolution,
                    modifier = Modifier.weight(1f)
                )
                AudioExportInputField(
                    label = "Height",
                    value = state.heightText,
                    onValueChange = { if (it.all(Char::isDigit)) state.heightText = it },
                    isError = state.invalidResolution,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AudioExportDropdown(
                label = "Video quality",
                value = if (state.customBitrate) -1 else state.bitratePresetIndex,
                values = videoExportBitratePresetsBps.indices.toList() + (-1),
                valueLabel = { index ->
                    videoExportBitratePresetsBps.getOrNull(index)
                        ?.let(::formatVideoExportBitrate)
                        ?: "Custom…"
                },
                onValueChange = { index ->
                    if (index < 0) {
                        state.customBitrate = true
                    } else {
                        state.customBitrate = false
                        state.bitratePresetIndex = index
                    }
                },
                modifier = Modifier.weight(1f)
            )
            if (state.customBitrate) {
                AudioExportInputField(
                    label = "Bitrate",
                    value = state.bitrateText,
                    onValueChange = { state.bitrateText = it },
                    isError = state.invalidBitrate,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        AudioExportCollapsibleSection(
            title = "Visualization",
            summary = state.visualizationSummary,
            expanded = state.visualizationExpanded,
            onToggle = { state.visualizationExpanded = !state.visualizationExpanded }
        ) {
            AudioExportDropdown(
                label = "Visualizer",
                value = state.visualizer,
                values = state.supportedVisualizers,
                valueLabel = { it.label },
                onValueChange = { state.visualizer = it }
            )
            ConnectedButtonGroup(
                items = VideoExportSettingsSource.entries.map { sourceMode ->
                    ConnectedButtonGroupItem(
                        value = sourceMode,
                        label = sourceMode.label
                    )
                },
                selectedValue = state.settingsSource,
                onSelect = { state.settingsSource = it }
            )
            if (state.settingsSource == VideoExportSettingsSource.Custom) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AudioExportDropdown(
                        label = "Renderer",
                        value = state.preferVulkan,
                        values = listOf(true, false),
                        valueLabel = { if (it) "Vulkan" else "OpenGL" },
                        onValueChange = { state.preferVulkan = it },
                        enabled = state.visualizer != VisualizationMode.ProjectM,
                        modifier = Modifier.weight(1f)
                    )
                    if (state.visualizer == VisualizationMode.ChannelScope) {
                        AudioExportDropdown(
                            label = "Antialiasing",
                            value = state.antialiasMethod,
                            values = VisualizationChannelScopeAntialiasMethod.entries.toList(),
                            valueLabel = { it.label },
                            onValueChange = { state.antialiasMethod = it },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                if (isVideoExportTriggerApplicable(state.visualizer)) {
                    AudioExportDropdown(
                        label = "Scope trigger",
                        value = state.triggerMode,
                        values = VisualizationOscTriggerMode.entries.toList(),
                        valueLabel = { it.label },
                        onValueChange = { state.triggerMode = it }
                    )
                }
                if (state.visualizer == VisualizationMode.ProjectM) {
                    Text(
                        text = "projectM renders on OpenGL only.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        AudioExportCollapsibleSection(
            title = "Audio",
            summary = state.audioTrackSummary,
            expanded = state.audioTrackExpanded,
            onToggle = { state.audioTrackExpanded = !state.audioTrackExpanded }
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AudioExportDropdown(
                    label = "Audio codec",
                    value = state.audioCodec,
                    values = state.videoAudioCodecs,
                    valueLabel = { it.label },
                    onValueChange = {
                        state.audioCodec = it
                        if (it == VideoExportAudioCodec.Aac) state.audioBitrateBps = 192_000
                    },
                    modifier = Modifier.weight(1f)
                )
                if (state.audioCodec != VideoExportAudioCodec.Flac) {
                    AudioExportDropdown(
                        label = "Quality",
                        value = state.audioBitrateBps.toLong(),
                        values = listOf(128_000L, 192_000L, 256_000L, 320_000L),
                        valueLabel = ::formatVideoExportBitrate,
                        onValueChange = { state.audioBitrateBps = it.toInt() },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            AudioExportSwitchRow(
                title = "Include metadata",
                subtitle = "Title, artist, album, and other decoder tags",
                checked = state.includeMetadata,
                onCheckedChange = { state.includeMetadata = it }
            )
            AudioExportSwitchRow(
                title = "Use active gain",
                checked = state.useActiveGain,
                onCheckedChange = { state.useActiveGain = it }
            )
            AudioExportSwitchRow(
                title = "Use active effects",
                checked = state.useActiveEffects,
                onCheckedChange = { state.useActiveEffects = it }
            )
        }

        AudioExportCollapsibleSection(
            title = "Timing and fades",
            summary = state.timingSummary,
            expanded = state.timingExpanded,
            onToggle = { state.timingExpanded = !state.timingExpanded }
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AudioExportDropdown(
                    label = "Duration",
                    value = state.customDuration,
                    values = listOf(false, true),
                    valueLabel = { if (it) "Custom…" else "Full track" },
                    onValueChange = { state.customDuration = it },
                    modifier = Modifier.weight(1f)
                )
                AudioExportDropdown(
                    label = "Loop type",
                    value = state.loopType,
                    values = AudioExportLoopType.entries,
                    valueLabel = { it.label },
                    onValueChange = { state.loopType = it },
                    modifier = Modifier.weight(1f)
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AudioExportInputField(
                    label = if (state.loopType == AudioExportLoopType.Repeat) {
                        "Repeats"
                    } else {
                        "Loop duration in seconds"
                    },
                    value = if (state.loopType == AudioExportLoopType.Repeat) {
                        state.repeatCountText
                    } else {
                        state.loopDurationText
                    },
                    onValueChange = { value ->
                        if (state.loopType == AudioExportLoopType.Repeat) {
                            if (value.all(Char::isDigit)) state.repeatCountText = value
                        } else if (value.all { it.isDigit() || it == '.' }) {
                            state.loopDurationText = value
                        }
                    },
                    isError = state.invalidRepeat || state.invalidLoopDuration,
                    modifier = Modifier.weight(1f)
                )
                AudioExportDropdown(
                    label = "Repeat mode",
                    value = state.repeatMode,
                    values = AudioExportRepeatMode.entries,
                    valueLabel = { it.label },
                    onValueChange = { state.repeatMode = it },
                    modifier = Modifier.weight(1f)
                )
            }
            if (state.customDuration) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AudioExportInputField(
                        label = "Duration in seconds",
                        value = state.durationText,
                        onValueChange = { state.durationText = it },
                        isError = state.invalidDuration,
                        modifier = Modifier.weight(1f)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        AudioExportFieldLabel("Frame count")
                        Text(
                            text = state.frameCount.toString(),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AudioExportDropdown(
                    label = "End fade",
                    value = state.fadeDurationMs,
                    values = listOf(0, 3_000, 5_000, 10_000),
                    valueLabel = { if (it == 0) "None" else "${it / 1000} seconds" },
                    onValueChange = { state.fadeDurationMs = it },
                    modifier = Modifier.weight(1f)
                )
                AudioExportDropdown(
                    label = "Fade curve",
                    value = state.fadeCurve,
                    values = EndFadeCurve.entries,
                    valueLabel = { it.label },
                    onValueChange = { state.fadeCurve = it },
                    enabled = state.fadeDurationMs > 0,
                    modifier = Modifier.weight(1f)
                )
            }
            if (state.fadeDurationMs > 0) {
                AudioExportDropdown(
                    label = "Fade placement",
                    value = state.fadePlacement,
                    values = AudioExportFadePlacement.entries,
                    valueLabel = { it.label },
                    onValueChange = { state.fadePlacement = it }
                )
                AudioExportSwitchRow(
                    title = "Fade video with audio",
                    checked = state.fadeVideo,
                    onCheckedChange = { state.fadeVideo = it }
                )
            }
        }

        AudioExportDestinationCard(
            platform = platform,
            suggestedFileName = defaultVideoExportFileName(
                title = source.title,
                visualizer = state.visualizer,
                container = state.container,
                nowMs = state.exportStampMs
            )
        )

        Row(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Estimated size",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = state.sizeEstimate,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
