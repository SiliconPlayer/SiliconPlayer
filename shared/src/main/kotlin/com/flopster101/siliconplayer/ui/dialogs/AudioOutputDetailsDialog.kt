package com.flopster101.siliconplayer.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SurroundSound
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.zIndex
import com.flopster101.siliconplayer.AppPreferenceKeys
import com.flopster101.siliconplayer.AudioResamplerPreference
import com.flopster101.siliconplayer.DecoderArtworkHint
import com.flopster101.siliconplayer.NativeBridge
import com.flopster101.siliconplayer.REMOTE_SOURCE_CACHE_DIR
import com.flopster101.siliconplayer.VerticalScrollbarTrack
import com.flopster101.siliconplayer.WatchDialogContainer
import com.flopster101.siliconplayer.adaptiveDialogModifier
import com.flopster101.siliconplayer.adaptiveDialogProperties
import com.flopster101.siliconplayer.audio.EffectChain
import com.flopster101.siliconplayer.audio.SpatializerBackend
import com.flopster101.siliconplayer.audio.readSpatializerConfig
import com.flopster101.siliconplayer.audio.shouldShowSpatializerNode
import com.flopster101.siliconplayer.buildDecoderExtensionArtworkHintMap
import com.flopster101.siliconplayer.decodePercentEncodedForDisplay
import com.flopster101.siliconplayer.decoderArtworkHintForName
import com.flopster101.siliconplayer.isCachedRemoteSourceFile
import com.flopster101.siliconplayer.isWatchDevice
import com.flopster101.siliconplayer.onSizeChangedDeferred
import com.flopster101.siliconplayer.platform.AudioOutputRouteInfo
import com.flopster101.siliconplayer.platform.AudioOutputRouteType
import com.flopster101.siliconplayer.platform.BitPerfectSectionParams
import com.flopster101.siliconplayer.platform.LocalAppCacheDir
import com.flopster101.siliconplayer.platform.LocalAppPreferences
import com.flopster101.siliconplayer.platform.LocalAudioInspectorSupport
import com.flopster101.siliconplayer.rememberDialogScrollbarAlpha
import com.flopster101.siliconplayer.rememberScrollStateScrollbarDragHandler
import com.flopster101.siliconplayer.resolveDecoderArtworkHintForFileName
import com.flopster101.siliconplayer.sourceIdForCachedFileName
import com.flopster101.siliconplayer.stripRemoteCacheHashPrefix
import com.flopster101.siliconplayer.ui.icons.CableIcon
import com.flopster101.siliconplayer.ui.icons.EqualizerIcon
import com.flopster101.siliconplayer.ui.icons.HdmiIcon
import com.flopster101.siliconplayer.ui.theme.Radius
import com.flopster101.siliconplayer.ui.theme.SemanticColors
import com.flopster101.siliconplayer.ui.theme.SurfaceLadder
import java.io.File
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Eight soft lobes; the expressive counterpart of the rounded icon container. */
private object SoftBurstShape : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val path = Path()
        val center = size.minDimension / 2f
        val outer = center
        val inner = outer * 0.87f
        val steps = 96
        for (i in 0..steps) {
            val angle = (i.toFloat() / steps) * 2f * PI.toFloat()
            val radius = inner + (outer - inner) * (1f + cos(8f * angle)) / 2f
            val x = center + radius * cos(angle)
            val y = center + radius * sin(angle)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return Outline.Generic(path)
    }
}

/**
 * Material Design 3 Expressive Audio Output & Signal Chain Inspector Dialog.
 * Displays real-time audio pipeline topology:
 * (Source File) -> (Decoder) -> (Optional Resampler) -> (Optional Spatializer)
 * -> (Optional DSP effects) -> (Output Sink)
 */
@Composable
internal fun AudioOutputDetailsDialog(
    routeInfo: AudioOutputRouteInfo,
    displayFile: File?,
    sourceId: String?,
    requestUrl: String?,
    decoderName: String?,
    trackSampleRateHz: Int,
    decoderRenderRateHz: Int = NativeBridge.getDecoderRenderSampleRateHz(),
    outputStreamRateHz: Int = NativeBridge.getOutputStreamSampleRateHz(),
    channelCount: Int,
    bitDepthLabel: String,
    decoderExtensionArtworkHints: Map<String, DecoderArtworkHint> = emptyMap(),
    isPlaying: Boolean = false,
    playbackCapabilitiesFlags: Int = 0,
    bitPerfectEnabled: Boolean = false,
    onBitPerfectToggled: (Boolean) -> Unit = {},
    onRestartTrack: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val prefs = LocalAppPreferences.current
    val inspector = LocalAudioInspectorSupport.current

    val activeResamplerPref = remember(prefs) {
        AudioResamplerPreference.fromStorage(prefs.getString(AppPreferenceKeys.AUDIO_RESAMPLER_PREFERENCE, null))
    }
    val spatializerConfig = remember(prefs) { readSpatializerConfig(prefs) }

    val cacheDir = LocalAppCacheDir.current
    val cacheRoot = remember(cacheDir) { File(cacheDir, REMOTE_SOURCE_CACHE_DIR) }
    val resolvedSourceId = remember(displayFile, sourceId, requestUrl) {
        val direct = sourceId?.trim()?.takeIf { it.isNotBlank() } ?: requestUrl?.trim()?.takeIf { it.isNotBlank() }
        if (direct != null && (direct.startsWith("smb://", ignoreCase = true) || direct.startsWith("http://", ignoreCase = true) || direct.startsWith("https://", ignoreCase = true))) {
            direct
        } else if (displayFile != null && isCachedRemoteSourceFile(displayFile)) {
            sourceIdForCachedFileName(cacheRoot, displayFile.name) ?: direct
        } else {
            direct
        }
    }

    val effectiveDecoderName = decoderName?.takeIf { it.isNotBlank() } ?: "Unknown"
    val effectiveFileName = remember(displayFile, resolvedSourceId, sourceId, requestUrl) {
        val candidate = when {
            resolvedSourceId != null && (resolvedSourceId.startsWith("smb://", ignoreCase = true) || resolvedSourceId.startsWith("http://", ignoreCase = true) || resolvedSourceId.startsWith("https://", ignoreCase = true)) -> {
                val leaf = resolvedSourceId.substringAfterLast('/').trim()
                decodePercentEncodedForDisplay(leaf) ?: leaf
            }
            displayFile != null -> {
                val stripped = stripRemoteCacheHashPrefix(displayFile.name)
                decodePercentEncodedForDisplay(stripped) ?: stripped
            }
            sourceId != null -> {
                val leaf = stripRemoteCacheHashPrefix(sourceId.substringAfterLast('/').trim())
                decodePercentEncodedForDisplay(leaf) ?: leaf
            }
            requestUrl != null -> {
                val leaf = stripRemoteCacheHashPrefix(requestUrl.substringAfterLast('/').trim())
                decodePercentEncodedForDisplay(leaf) ?: leaf
            }
            else -> "Unknown audio"
        }
        if (candidate.isBlank() || candidate == "remote") {
            val fallbackLeaf = resolvedSourceId?.substringAfterLast('/')?.trim()
            fallbackLeaf?.let { decodePercentEncodedForDisplay(it) ?: it }?.takeIf { it.isNotBlank() && it != "remote" } ?: candidate
        } else {
            candidate
        }
    }
    val effectiveDecoderRate = decoderRenderRateHz
    val effectiveOutputRate = outputStreamRateHz
    val effectiveChannels = if (channelCount > 0) channelCount else 2

    val burstFrames = remember { NativeBridge.getStreamBurstFrames() }
    val hasNativeRate = remember { NativeBridge.hasNativeSampleRate() }
    val trackBitrate = remember { NativeBridge.getTrackBitrate() }
    val isTrackVbr = remember { NativeBridge.isTrackVBR() }
    val bufferPeriodMs = if (burstFrames > 0 && outputStreamRateHz > 0) {
        burstFrames * 1000.0 / outputStreamRateHz
    } else {
        null
    }

    val isBitPerfectActive = inspector.rememberBitPerfectActive(
        bitPerfectEnabled,
        routeInfo.type == AudioOutputRouteType.Usb
    )
    val isResamplingActive = effectiveDecoderRate > 0 && effectiveOutputRate > 0 && effectiveDecoderRate != effectiveOutputRate
    val isSpatializerActive = shouldShowSpatializerNode(
        effectiveDecoderName,
        effectiveChannels,
        spatializerConfig
    )
    val activeEffectCount = EffectChain.fromJson(NativeBridge.getEffectChain())
        .nodes.count { it.enabled }
    val hasActiveDspEffects = activeEffectCount > 0
    val stageCount = 3 +
        (if (isResamplingActive) 1 else 0) +
        (if (isSpatializerActive) 1 else 0) +
        (if (hasActiveDspEffects) 1 else 0)

    val storageSourceLabel = when {
        resolvedSourceId?.startsWith("smb://", ignoreCase = true) == true ||
        sourceId?.startsWith("smb://", ignoreCase = true) == true ||
        requestUrl?.startsWith("smb://", ignoreCase = true) == true -> "SMB share"

        resolvedSourceId?.startsWith("http://", ignoreCase = true) == true ||
        resolvedSourceId?.startsWith("https://", ignoreCase = true) == true ||
        sourceId?.startsWith("http://", ignoreCase = true) == true ||
        sourceId?.startsWith("https://", ignoreCase = true) == true ||
        requestUrl?.startsWith("http://", ignoreCase = true) == true ||
        requestUrl?.startsWith("https://", ignoreCase = true) == true -> "HTTP stream"

        displayFile != null && isCachedRemoteSourceFile(displayFile) -> {
            val cachedSource = sourceIdForCachedFileName(cacheRoot, displayFile.name)
            if (cachedSource?.startsWith("smb://", ignoreCase = true) == true) "SMB share"
            else if (cachedSource?.startsWith("http://", ignoreCase = true) == true || cachedSource?.startsWith("https://", ignoreCase = true) == true) "HTTP stream"
            else "Local storage"
        }

        else -> "Local storage"
    }

    val fileFormatBadge = remember(effectiveFileName) {
        val ext = effectiveFileName.substringAfterLast('.', "").uppercase(Locale.ROOT)
        if (ext.isNotBlank() && ext.length <= 5) ext else "AUDIO"
    }
    val fileArtworkHint = remember(effectiveFileName, effectiveDecoderName, decoderExtensionArtworkHints) {
        decoderArtworkHintForName(effectiveDecoderName)
            ?: resolveDecoderArtworkHintForFileName(effectiveFileName, decoderExtensionArtworkHints)
            ?: resolveDecoderArtworkHintForFileName(effectiveFileName, buildDecoderExtensionArtworkHintMap())
    }
    val backendLabel = remember {
        val nativeBackend = NativeBridge.getAudioBackendLabel()
        if (nativeBackend.isNotBlank() && nativeBackend != "(inactive)" && nativeBackend != "Unknown") {
            nativeBackend
        } else {
            inspector.inactiveBackendLabel
        }
    }
    val showBackend = backendLabel.isNotBlank() &&
        backendLabel != inspector.inactiveBackendLabel &&
        backendLabel != "Unknown"
    val speakerBadgeText = remember(backendLabel) {
        if (backendLabel == inspector.inactiveBackendLabel) "Internal" else backendLabel
    }

    val routeIcon = when (routeInfo.type) {
        AudioOutputRouteType.Bluetooth -> Icons.Default.Bluetooth
        AudioOutputRouteType.Headphones -> Icons.Default.Headphones
        AudioOutputRouteType.Usb -> Icons.Default.Usb
        AudioOutputRouteType.Hdmi -> HdmiIcon
        AudioOutputRouteType.Spdif -> CableIcon
        AudioOutputRouteType.Speaker -> Icons.AutoMirrored.Filled.VolumeUp
    }
    val sinkBadgeText = when (routeInfo.type) {
        AudioOutputRouteType.Speaker -> speakerBadgeText
        AudioOutputRouteType.Headphones -> "Wired"
        AudioOutputRouteType.Hdmi -> "HDMI"
        AudioOutputRouteType.Spdif -> "S/PDIF"
        AudioOutputRouteType.Usb -> if (isBitPerfectActive) "Bit-Perfect" else "USB"
        AudioOutputRouteType.Bluetooth -> "A2DP"
    }
    val sinkFormatText = inspector.rememberUsbSinkFormatText()
    val rateLabel = formatSampleRateForInspector(effectiveOutputRate)

    val verdictText = if (rateLabel == "Unknown") sinkBadgeText else "$sinkBadgeText • $rateLabel"

    val fileSubtitleItems = remember(hasNativeRate, trackSampleRateHz, channelCount, bitDepthLabel, trackBitrate, isTrackVbr, storageSourceLabel) {
        val parts = mutableListOf<String>()
        if (hasNativeRate && trackSampleRateHz > 0) {
            parts.add(formatSampleRateForInspector(trackSampleRateHz))
        }
        if (channelCount > 0) parts.add("$channelCount ch")
        val cleanBitDepth = bitDepthLabel.trim().takeIf { it.isNotBlank() && !it.equals("Unknown", ignoreCase = true) }
        if (cleanBitDepth != null) {
            parts.add(if (cleanBitDepth.contains("bit", ignoreCase = true)) cleanBitDepth else "$cleanBitDepth-bit")
        }
        if (hasNativeRate && trackBitrate > 0L) {
            val formattedBitrate = formatBitrateForInspector(trackBitrate, isTrackVbr)
            if (formattedBitrate.isNotBlank()) parts.add(formattedBitrate)
        }
        if (storageSourceLabel != "Local storage") parts.add(storageSourceLabel)
        parts
    }

    if (isWatchDevice()) {
        WatchDialogContainer(
            title = "Audio output",
            onDismissRequest = onDismiss
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = routeInfo.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Backend: $backendLabel",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (effectiveOutputRate > 0) {
                    Text(
                        text = "Rate: $rateLabel",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (effectiveDecoderRate > 0) {
                    Text(
                        text = "Decoder: $effectiveDecoderName (${
                            formatSampleRateForInspector(effectiveDecoderRate)
                        })",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (isResamplingActive) {
                    Text(
                        text = "Resampling: ${formatSampleRateForInspector(effectiveDecoderRate)} -> $rateLabel",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                    shape = Radius.Control
                ) {
                    Text("Close")
                }
            }
        }
        return
    }

    val bodyScrollState = rememberScrollState()
    var bodyViewportHeightPx by remember { mutableFloatStateOf(0f) }
    val sourceRole = SemanticColors.source(MaterialTheme.colorScheme)
    val decoderRole = SemanticColors.decoder(MaterialTheme.colorScheme)
    val resamplerRole = SemanticColors.resampler(MaterialTheme.colorScheme)
    val spatializerRole = SemanticColors.spatializer(MaterialTheme.colorScheme)
    val effectsRole = SemanticColors.effects(MaterialTheme.colorScheme)
    val outputRole = SemanticColors.output(MaterialTheme.colorScheme, isBitPerfectActive)
    val badgeRole = SemanticColors.neutral(MaterialTheme.colorScheme)
    val seamsAreBitPerfect = isBitPerfectActive && !isResamplingActive &&
        !isSpatializerActive && !hasActiveDspEffects
    val seamRailColor = if (seamsAreBitPerfect) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.72f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.32f)
    }
    val seamPillContainer = if (seamsAreBitPerfect) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        SurfaceLadder.dialog(MaterialTheme.colorScheme)
    }
    val seamPillContent = if (seamsAreBitPerfect) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
    }
    val seamPillBorderColor = SurfaceLadder.dialog(MaterialTheme.colorScheme)
    val bodyThumbFraction = remember(bodyScrollState.maxValue, bodyViewportHeightPx) {
        if (bodyViewportHeightPx <= 0f) 1f else {
            val contentHeight = bodyViewportHeightPx + bodyScrollState.maxValue.toFloat()
            (bodyViewportHeightPx / contentHeight).coerceIn(0.08f, 1f)
        }
    }
    val bodyOffsetFraction = remember(bodyScrollState.value, bodyScrollState.maxValue) {
        if (bodyScrollState.maxValue <= 0) 0f else bodyScrollState.value.toFloat() / bodyScrollState.maxValue.toFloat()
    }
    val bodyScrollbarAlpha = rememberDialogScrollbarAlpha(
        enabled = true,
        scrollState = bodyScrollState,
        label = "audioOutputDetailsScrollbarAlpha"
    )
    val bodyDragToFraction = rememberScrollStateScrollbarDragHandler(bodyScrollState)

    Dialog(
        onDismissRequest = onDismiss,
        properties = adaptiveDialogProperties()
    ) {
        Surface(
            modifier = adaptiveDialogModifier(),
            shape = Radius.Sheet,
            color = SurfaceLadder.dialog(MaterialTheme.colorScheme)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {

                // Sticky header: expressive route badge, title and route verdict.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 14.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    val burstColor = if (isBitPerfectActive) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.primaryContainer
                    }
                    val burstIconColor = if (isBitPerfectActive) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    }
                    Box(modifier = Modifier.size(48.dp)) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(SoftBurstShape)
                                .background(burstColor)
                                .graphicsLayer(
                                    rotationZ = if (isBitPerfectActive) 22.5f else 0f,
                                    scaleX = if (isBitPerfectActive) 1.04f else 1f,
                                    scaleY = if (isBitPerfectActive) 1.04f else 1f
                                )
                        )
                        Icon(
                            imageVector = routeIcon,
                            contentDescription = null,
                            tint = burstIconColor,
                            modifier = Modifier
                                .size(22.dp)
                                .align(Alignment.Center)
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Audio output details",
                            style = MaterialTheme.typography.titleLarge,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = routeInfo.name,
                            style = MaterialTheme.typography.bodySmall,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutputVerdictPill(text = verdictText)
                    }
                }

                // Scrollable body.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 540.dp)
                        .onSizeChangedDeferred { bodyViewportHeightPx = it.height.toFloat() }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 10.dp)
                            .verticalScroll(bodyScrollState)
                            .padding(horizontal = 20.dp, vertical = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DialogSectionHeader(text = "Signal chain", meta = "$stageCount stages")

                        Box(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                SignalChainNodeCard(
                                    icon = { inspector.fileArtworkIcon(fileArtworkHint) },
                                    iconContainerColor = sourceRole.container,
                                    iconContentColor = sourceRole.content,
                                    title = effectiveFileName,
                                    badgeText = fileFormatBadge,
                                    badgeContainerColor = badgeRole.container,
                                    badgeContentColor = badgeRole.content,
                                    subtitleItems = fileSubtitleItems,
                                    isFirst = true,
                                    isLast = false,
                                )

                                SignalChainNodeCard(
                                    icon = { inspector.decoderNodeIcon() },
                                    iconContainerColor = decoderRole.container,
                                    iconContentColor = decoderRole.content,
                                    title = effectiveDecoderName,
                                    badgeText = "Decoder",
                                    badgeContainerColor = badgeRole.container,
                                    badgeContentColor = badgeRole.content,
                                    subtitleItems = listOfNotNull(
                                        formatSampleRateForInspector(effectiveDecoderRate).takeIf { it != "Unknown" },
                                        "32-bit Float"
                                    ),
                                    isFirst = false,
                                    isLast = false,
                                )

                                if (isResamplingActive) {
                                    val resamplerTitle = when (activeResamplerPref) {
                                        AudioResamplerPreference.Sox -> "SoX resampler"
                                        AudioResamplerPreference.BuiltIn -> "Built-in resampler"
                                    }
                                    val resamplerEngine = when (activeResamplerPref) {
                                        AudioResamplerPreference.Sox -> "SoX (libsoxr)"
                                        AudioResamplerPreference.BuiltIn -> "miniaudio linear"
                                    }
                                    SignalChainNodeCard(
                                        icon = {
                                            Icon(
                                                imageVector = Icons.Default.GraphicEq,
                                                contentDescription = null,
                                                modifier = Modifier.size(19.dp)
                                            )
                                        },
                                        iconContainerColor = resamplerRole.container,
                                        iconContentColor = resamplerRole.content,
                                        title = resamplerTitle,
                                        badgeText = "Resampler",
                                        badgeContainerColor = badgeRole.container,
                                        badgeContentColor = badgeRole.content,
                                        subtitleItems = listOf(
                                            "${formatSampleRateForInspector(effectiveDecoderRate)} → $rateLabel",
                                            resamplerEngine
                                        ),
                                        isFirst = false,
                                        isLast = false,
                                    )
                                }

                                if (isSpatializerActive) {
                                    SignalChainNodeCard(
                                        icon = {
                                            Icon(
                                                imageVector = Icons.Default.SurroundSound,
                                                contentDescription = null,
                                                modifier = Modifier.size(19.dp)
                                            )
                                        },
                                        iconContainerColor = spatializerRole.container,
                                        iconContentColor = spatializerRole.content,
                                        title = "Spatializer",
                                        badgeText = "Spatializer",
                                        badgeContainerColor = badgeRole.container,
                                        badgeContentColor = badgeRole.content,
                                        subtitleItems = listOfNotNull(
                                            rateLabel.takeIf { it != "Unknown" },
                                            when (spatializerConfig.backend) {
                                                SpatializerBackend.LibSpatialAudio -> "libspatialaudio"
                                                SpatializerBackend.SteamAudio -> "Steam Audio"
                                                SpatializerBackend.Off -> null
                                            }
                                        ),
                                        isFirst = false,
                                        isLast = false,
                                    )
                                }

                                if (hasActiveDspEffects) {
                                    SignalChainNodeCard(
                                        icon = {
                                            Icon(
                                                imageVector = EqualizerIcon,
                                                contentDescription = null,
                                                modifier = Modifier.size(19.dp)
                                            )
                                        },
                                        iconContainerColor = effectsRole.container,
                                        iconContentColor = effectsRole.content,
                                        title = "DSP effects",
                                        badgeText = "DSP",
                                        badgeContainerColor = badgeRole.container,
                                        badgeContentColor = badgeRole.content,
                                        subtitleItems = listOfNotNull(
                                            rateLabel.takeIf { it != "Unknown" },
                                            "$activeEffectCount active"
                                        ),
                                        isFirst = false,
                                        isLast = false,
                                    )
                                }

                                SignalChainNodeCard(
                                    icon = {
                                        Icon(
                                            imageVector = routeIcon,
                                            contentDescription = null,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    },
                                    iconContainerColor = outputRole.container,
                                    iconContentColor = outputRole.content,
                                    title = routeInfo.name,
                                    badgeText = sinkBadgeText,
                                    badgeContainerColor = if (isBitPerfectActive) {
                                        outputRole.container
                                    } else {
                                        badgeRole.container
                                    },
                                    badgeContentColor = if (isBitPerfectActive) {
                                        outputRole.content
                                    } else {
                                        badgeRole.content
                                    },
                                    subtitleItems = listOfNotNull(
                                        rateLabel.takeIf { it != "Unknown" },
                                        sinkFormatText
                                    ),
                                    isFirst = false,
                                    isLast = true,
                                    isOutput = true
                                )
                            }

                        // Single overlay above every card: no card can clip it.
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .zIndex(10f)
                                .drawBehind {
                                    val railX = 36.dp.toPx()
                                    val borderRadius = if (seamsAreBitPerfect) 9.dp.toPx() else 8.dp.toPx()
                                    val fillRadius = if (seamsAreBitPerfect) 7.dp.toPx() else 6.dp.toPx()
                                    val chevronHalfWidth = if (seamsAreBitPerfect) 3.dp.toPx() else 2.5.dp.toPx()
                                    val chevronStroke = if (seamsAreBitPerfect) 1.5.dp.toPx() else 1.25.dp.toPx()
                                    for (seam in 0 until stageCount - 1) {
                                        // Card bottom plus half the 4dp seam.
                                        val y = (seam + 1) * 68.dp.toPx() + seam * 4.dp.toPx() + 2.dp.toPx()
                                        drawLine(
                                            color = seamRailColor,
                                            start = Offset(railX, y - 14.dp.toPx()),
                                            end = Offset(railX, y + 14.dp.toPx()),
                                            strokeWidth = 2.dp.toPx()
                                        )
                                        drawCircle(seamPillBorderColor, borderRadius, Offset(railX, y))
                                        if (seamsAreBitPerfect) {
                                            drawCircle(seamPillContainer, fillRadius, Offset(railX, y))
                                        }
                                        val chevron = Path().apply {
                                            moveTo(railX - chevronHalfWidth, y - 2.dp.toPx())
                                            lineTo(railX, y + 2.dp.toPx())
                                            lineTo(railX + chevronHalfWidth, y - 2.dp.toPx())
                                        }
                                        drawPath(chevron, seamPillContent, style = Stroke(width = chevronStroke))
                                    }
                                }
                        )
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        DialogSectionHeader(text = "Output metrics")

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MetricBentoTile(
                                icon = Icons.Default.Memory,
                                label = "Audio engine",
                                value = "miniaudio",
                                sub = backendLabel.takeIf { showBackend },
                                modifier = Modifier.weight(1f)
                            )
                            MetricBentoTile(
                                icon = Icons.Default.Schedule,
                                label = "Buffer period",
                                value = if (bufferPeriodMs != null) {
                                    String.format(Locale.US, "%.1f ms", bufferPeriodMs)
                                } else {
                                    "Unknown"
                                },
                                sub = if (bufferPeriodMs != null) {
                                    "$burstFrames frames at ${formatSampleRateForInspector(outputStreamRateHz)}"
                                } else {
                                    null
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        if (routeInfo.type == AudioOutputRouteType.Usb) {
                            Spacer(modifier = Modifier.height(8.dp))
                            inspector.bitPerfectSection(
                                BitPerfectSectionParams(
                                    effectiveDecoderName = effectiveDecoderName,
                                    effectiveDecoderRateHz = effectiveDecoderRate,
                                    effectiveOutputRateHz = effectiveOutputRate,
                                    effectiveChannels = effectiveChannels,
                                    bitPerfectEnabled = bitPerfectEnabled,
                                    isPlaying = isPlaying,
                                    playbackCapabilitiesFlags = playbackCapabilitiesFlags,
                                    onBitPerfectToggled = onBitPerfectToggled,
                                    onRestartTrack = onRestartTrack
                                )
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    if (bodyScrollState.maxValue > 0 && bodyViewportHeightPx > 0f) {
                        VerticalScrollbarTrack(
                            thumbFraction = bodyThumbFraction,
                            offsetFraction = bodyOffsetFraction,
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .width(4.dp)
                                .fillMaxHeight()
                                .graphicsLayer(alpha = bodyScrollbarAlpha),
                            trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                            thumbColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.42f),
                            onDragFractionChanged = bodyDragToFraction
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 16.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalButton(
                        onClick = onDismiss,
                        shape = Radius.Pill,
                        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = "Close",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OutputVerdictPill(text: String) {
    Surface(
        shape = Radius.Pill,
        color = MaterialTheme.colorScheme.secondaryContainer
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSecondaryContainer
        )
    }
}

@Composable
private fun SignalChainNodeCard(
    icon: @Composable () -> Unit,
    iconContainerColor: Color,
    iconContentColor: Color,
    title: String,
    badgeText: String,
    badgeContainerColor: Color,
    badgeContentColor: Color,
    subtitleItems: List<String>,
    isFirst: Boolean,
    isLast: Boolean,
    isOutput: Boolean = false,
    modifier: Modifier = Modifier
) {
    val cardShape = RoundedCornerShape(
        topStart = if (isFirst) 22.dp else 6.dp,
        topEnd = if (isFirst) 22.dp else 6.dp,
        bottomStart = if (isLast) 22.dp else 6.dp,
        bottomEnd = if (isLast) 22.dp else 6.dp
    )
    // Plain shaped background (not Surface): the connector overhangs the card
    // edge, so it must not be clipped by a Surface graphics layer.
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(68.dp)
            .background(SurfaceLadder.card(MaterialTheme.colorScheme), cardShape)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(if (isOutput) CircleShape else Radius.ControlCompact)
                    .background(iconContainerColor),
                contentAlignment = Alignment.Center
            ) {
                CompositionLocalProvider(LocalContentColor provides iconContentColor) {
                    icon()
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(shape = Radius.Pill, color = badgeContainerColor) {
                        Text(
                            text = badgeText,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = badgeContentColor
                        )
                    }
                }
                if (subtitleItems.isNotEmpty()) {
                    Text(
                        text = subtitleItems.joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 3.dp)
                    )
                }
            }
        }

    }
}

@Composable
private fun MetricBentoTile(
    icon: ImageVector,
    label: String,
    value: String,
    sub: String?,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.heightIn(min = 88.dp),
        shape = Radius.ControlRoomy,
        color = SurfaceLadder.card(MaterialTheme.colorScheme)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 13.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column {
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!sub.isNullOrBlank()) {
                    Text(
                        text = sub,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

private fun formatBitrateForInspector(bitrateBps: Long, isVbr: Boolean): String {
    if (bitrateBps <= 0L) return ""
    val kbps = bitrateBps / 1000.0
    val prefix = if (isVbr) "~" else ""
    return when {
        kbps >= 1000 -> String.format(Locale.US, "%s%.1f Mbps", prefix, kbps / 1000.0)
        else -> String.format(Locale.US, "%s%.0f kbps", prefix, kbps)
    }
}

internal fun formatSampleRateForInspector(rateHz: Int): String {
    if (rateHz <= 0) return "Unknown"
    return if (rateHz % 1000 == 0) {
        "${rateHz / 1000}.0 kHz"
    } else {
        String.format(Locale.US, "%.1f kHz", rateHz / 1000.0)
    }
}
