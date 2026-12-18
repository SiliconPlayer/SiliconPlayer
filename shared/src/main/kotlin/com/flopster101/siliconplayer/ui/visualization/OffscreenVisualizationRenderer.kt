package com.flopster101.siliconplayer.ui.visualization

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import com.flopster101.siliconplayer.ChannelScopeTextCapability
import com.flopster101.siliconplayer.ChannelScopeVisibleElementId
import com.flopster101.siliconplayer.VisualizationChannelScopeAntialiasMethod
import com.flopster101.siliconplayer.VisualizationChannelScopeTextFont
import com.flopster101.siliconplayer.VisualizationMode
import com.flopster101.siliconplayer.VisualizationOscTriggerMode
import com.flopster101.siliconplayer.channelScopeTextCapabilities
import com.flopster101.siliconplayer.isChannelScopeVisibleElementEnabled
import com.flopster101.siliconplayer.pluginNameForCoreName
import com.flopster101.siliconplayer.platform.AppPreferences
import com.flopster101.siliconplayer.ui.screens.ChannelScopePrefs
import com.flopster101.siliconplayer.ui.screens.ChannelScopePrefsSupport
import com.flopster101.siliconplayer.ui.visualization.channel.ChannelScopeNameSource
import com.flopster101.siliconplayer.ui.visualization.channel.ChannelScopeTextFields
import com.flopster101.siliconplayer.ui.visualization.channel.ChannelScopeTextPusher
import com.flopster101.siliconplayer.ui.visualization.channel.ChannelScopeTextSetters
import com.flopster101.siliconplayer.ui.visualization.channel.loadChannelScopeNameMaps
import java.nio.ByteBuffer

private const val EXPORT_DESIGN_HEIGHT_PX = 480f
private const val RGBA_CHANNELS = 4
private const val EXPORT_HAIRLINE_HEIGHT_PX = 1000f

class OffscreenVisualizationRenderer(
    private val mode: VisualizationMode,
    private val prefs: AppPreferences,
    private val decoderName: String,
    private val width: Int,
    private val height: Int,
    private val surface: OffscreenVisualizationSurface,
    private val bridge: OffscreenVisualizationBridge,
    private val themeProvider: VisualizationExportThemeProvider,
    private val nameSource: ChannelScopeNameSource? = null,
    private val artwork: ImageBitmap? = null,
    channelScopeAntialiasMethod: VisualizationChannelScopeAntialiasMethod? = null,
    channelScopeTriggerMode: VisualizationOscTriggerMode? = null,
    private val asyncReadback: Boolean = false
) : AutoCloseable {
    private val density = (height / EXPORT_DESIGN_HEIGHT_PX).coerceAtLeast(1f)
    private val lineDensity = (height / EXPORT_HAIRLINE_HEIGHT_PX).coerceIn(0.5f, 1f)
    private val channelScopePrefs = ChannelScopePrefsSupport.from(prefs).let {
        val withAntialias = channelScopeAntialiasMethod?.let { method -> it.copy(antialiasMethod = method) } ?: it
        channelScopeTriggerMode?.let { mode -> withAntialias.copy(triggerModeNative = mode.nativeValue) }
            ?: withAntialias
    }
    private val nameMaps by lazy {
        loadChannelScopeNameMaps(pluginNameForCoreName(decoderName), requireNotNull(nameSource))
    }
    private var visualizerHandle = 0L
    private var surfaceHandle = 0L
    private var textPusher: ChannelScopeTextPusher? = null

    init {
        try {
            bridge.setVisualizationActive(mode, decoderName, true)
            visualizerHandle = bridge.createVisualizer()
            check(visualizerHandle != 0L) { "Could not create the visualizer." }
            bridge.attachAudioEngine(visualizerHandle)
            bridge.configureVisualization(
                visualizerHandle,
                mode,
                prefs,
                channelScopePrefs,
                density,
                lineDensity,
                themeProvider,
                artworkAccentArgb = extractArtworkAccentColor(artwork)?.toArgb(),
                artworkVisualizationColorArgb = deriveArtworkVisualizationColor(artwork)?.toArgb()
            )
            surfaceHandle = surface.initialize(visualizerHandle)
            check(surfaceHandle != 0L) { "Could not initialize an offscreen visualization surface." }
            bridge.uploadArtwork(visualizerHandle, artwork)
            bridge.prepareVisualizationMode(visualizerHandle, mode, prefs)
            if (mode == VisualizationMode.ChannelScope && channelScopePrefs.textEnabled) {
                check(surface.prepareTextAtlas(surfaceHandle, visualizerHandle, channelScopePrefs.textFont)) {
                    "Could not prepare the visualization text atlas."
                }
                textPusher = ChannelScopeTextPusher(bridge.channelScopeTextSetters(visualizerHandle))
            }
        } catch (error: Throwable) {
            close()
            throw error
        }
    }

    fun renderFrame(
        pixels: ByteBuffer,
        captureOutput: Boolean = true,
        fadeGain: Float = 1f
    ): Boolean {
        if (mode == VisualizationMode.ChannelScope) updateChannelScopeText()
        pixels.clear()
        val rendered = surface.renderFrame(
            surfaceHandle, visualizerHandle, width, height, density, pixels,
            captureOutput, asyncReadback, fadeGain
        )
        if (rendered && captureOutput && fadeGain < 1f) applyFrameFade(pixels, fadeGain)
        return rendered
    }

    /** Surface-pinned frames fade in the present pass; readback frames fade here. */
    private fun applyFrameFade(pixels: ByteBuffer, fadeGain: Float) {
        val gain = fadeGain.coerceIn(0f, 1f)
        val end = width * height * RGBA_CHANNELS
        var index = 0
        while (index < end) {
            val alpha = pixels.get(index + 3).toInt() and 0xFF
            pixels.put(index, ((pixels.get(index).toInt() and 0xFF) * gain).toInt().toByte())
            pixels.put(index + 1, ((pixels.get(index + 1).toInt() and 0xFF) * gain).toInt().toByte())
            pixels.put(index + 2, ((pixels.get(index + 2).toInt() and 0xFF) * gain).toInt().toByte())
            pixels.put(index + 3, alpha.toByte())
            index += RGBA_CHANNELS
        }
    }

    override fun close() {
        if (surfaceHandle != 0L && visualizerHandle != 0L) {
            surface.close(surfaceHandle, visualizerHandle)
            surfaceHandle = 0L
        }
        if (visualizerHandle != 0L) {
            bridge.destroyVisualizer(visualizerHandle)
            visualizerHandle = 0L
        }
        bridge.setVisualizationActive(mode, decoderName, false)
    }

    private fun updateChannelScopeText() {
        val pusher = textPusher ?: return
        val capabilities = channelScopeTextCapabilities(decoderName)
        pusher.pushText(
            enabled = channelScopePrefs.textEnabled,
            fields = ChannelScopeTextFields(
                showChannel = channelScopePrefs.textShowChannel,
                showNote = channelScopePrefs.textShowNote && capabilities and ChannelScopeTextCapability.NOTE != 0,
                showVolume = isChannelScopeVisibleElementEnabled(
                    channelScopePrefs.textVisibleElementSelection, decoderName, ChannelScopeVisibleElementId.Volume
                ),
                showEffectPrimary = isChannelScopeVisibleElementEnabled(
                    channelScopePrefs.textVisibleElementSelection, decoderName, ChannelScopeVisibleElementId.EffectPrimary
                ),
                showEffectSecondary = isChannelScopeVisibleElementEnabled(
                    channelScopePrefs.textVisibleElementSelection, decoderName, ChannelScopeVisibleElementId.EffectSecondary
                ),
                showChip = isChannelScopeVisibleElementEnabled(
                    channelScopePrefs.textVisibleElementSelection, decoderName, ChannelScopeVisibleElementId.Chip
                ),
                showInstrument = isChannelScopeVisibleElementEnabled(
                    channelScopePrefs.textVisibleElementSelection, decoderName, ChannelScopeVisibleElementId.Instrument
                ),
                showSample = isChannelScopeVisibleElementEnabled(
                    channelScopePrefs.textVisibleElementSelection, decoderName, ChannelScopeVisibleElementId.Sample
                ),
                noteFormat = channelScopePrefs.textNoteFormat,
                volumeFormat = channelScopePrefs.textVolumeFormat
            ),
            channelNamesByIndex = nameMaps.chipNamesByChannelIndex,
            instrumentNamesByIndex = nameMaps.instrumentNamesByIndex,
            sampleNamesByIndex = nameMaps.sampleNamesByIndex
        )
        if (channelScopePrefs.textEnabled) pusher.pushStates(bridge.getChannelScopeTextState(64))
    }
}

fun interface OffscreenVisualizationRendererFactory {
    fun create(
        mode: VisualizationMode,
        prefs: AppPreferences,
        decoderName: String,
        width: Int,
        height: Int,
        channelScopeAntialiasMethod: VisualizationChannelScopeAntialiasMethod?,
        channelScopeTriggerMode: VisualizationOscTriggerMode?,
        artwork: ImageBitmap?,
        preferVulkan: Boolean
    ): OffscreenVisualizationRenderer
}

interface OffscreenVisualizationSurface {
    fun initialize(visualizerHandle: Long): Long
    fun renderFrame(
        surfaceHandle: Long,
        visualizerHandle: Long,
        width: Int,
        height: Int,
        density: Float,
        pixels: ByteBuffer,
        captureOutput: Boolean,
        asyncReadback: Boolean,
        fadeGain: Float
    ): Boolean

    fun close(surfaceHandle: Long, visualizerHandle: Long)
    fun prepareTextAtlas(
        surfaceHandle: Long,
        visualizerHandle: Long,
        font: VisualizationChannelScopeTextFont
    ): Boolean
}

interface OffscreenVisualizationBridge {
    fun setVisualizationActive(mode: VisualizationMode, decoderName: String, active: Boolean)
    fun createVisualizer(): Long
    fun attachAudioEngine(visualizerHandle: Long)
    fun configSink(): VisualizationConfigSink
    fun uploadArtwork(visualizerHandle: Long, artwork: ImageBitmap?) = Unit
    fun prepareVisualizationMode(
        visualizerHandle: Long,
        mode: VisualizationMode,
        prefs: AppPreferences
    ) = Unit

    fun configureVisualization(
        visualizerHandle: Long,
        mode: VisualizationMode,
        prefs: AppPreferences,
        channelScopePrefs: ChannelScopePrefs,
        density: Float,
        lineDensity: Float,
        themeProvider: VisualizationExportThemeProvider,
        artworkAccentArgb: Int? = null,
        artworkVisualizationColorArgb: Int? = null
    ) {
        val snapshot = VisualizationConfigSnapshot.fromPrefs(
            mode = mode,
            prefs = prefs,
            density = density,
            lineDensity = lineDensity,
            theme = themeProvider.currentTheme(),
            artworkAccentArgb = artworkAccentArgb,
            artworkVisualizationColorArgb = artworkVisualizationColorArgb
        ).copy(
            channelScopeAntialiasMethod = channelScopePrefs.antialiasMethod.nativeValue,
            channelScopeTriggerMode = channelScopePrefs.triggerModeNative,
            channelScopeTriggerAlgorithm = channelScopePrefs.triggerAlgorithmNative,
            channelScopeWaveRenderMode = channelScopePrefs.waveRenderMode.nativeValue,
            channelScopeWaveformClippingEnabled = channelScopePrefs.waveformClippingEnabled
        )
        applyVisualizationConfig(configSink(), visualizerHandle, snapshot)
    }

    fun getChannelScopeTextState(maxChannels: Int): IntArray
    fun channelScopeTextSetters(visualizerHandle: Long): ChannelScopeTextSetters
    fun destroyVisualizer(visualizerHandle: Long)
}
