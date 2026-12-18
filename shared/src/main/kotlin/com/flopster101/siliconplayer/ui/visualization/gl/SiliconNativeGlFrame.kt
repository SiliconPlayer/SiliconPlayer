package com.flopster101.siliconplayer.ui.visualization.gl

import com.flopster101.siliconplayer.VisualizationChannelScopeLayout
import com.flopster101.siliconplayer.VisualizationChannelScopeTextAnchor
import com.flopster101.siliconplayer.VisualizationChannelScopeTextFont
import com.flopster101.siliconplayer.VisualizationChannelScopeVolumeFormat
import com.flopster101.siliconplayer.VisualizationNoteNameFormat
import com.flopster101.siliconplayer.VisualizationVuAnchor
import com.flopster101.siliconplayer.ui.visualization.VisualizationConfigValues
import com.flopster101.siliconplayer.ui.visualization.channel.GlChannelScopeTextPalette

/** Platform-only surface payload carried beside the shared frame. */
interface SiliconNativeGlFramePayload

/**
 * One frame config for every native surface. Platform payloads (backend,
 * artwork, placeholder icon) ride in [SiliconNativeGlFramePayload].
 */
data class SiliconNativeGlFrame(
    override val mode: Int, // 1=Bars, 2=Osc, 3=VU, 4=ChannelScope, 5=Starfield, 100=projectM plugin
    val isPlaying: Boolean = true,
    val trackKey: String? = null,
    override val showArtworkBackground: Boolean = true,
    override val monochromeBackdrop: Boolean = false,
    override val visualAlpha: Float = 1f,
    override val primaryColorArgb: Int = 0xFFFFFFFF.toInt(),
    override val surfaceColorArgb: Int = 0xFF121212.toInt(),
    override val placeholderIconType: Int = 1,
    override val contrastMode: Int = 0,
    override val contrastScrimColorArgb: Int = 0xFF000000.toInt(),
    // Channel scope options
    override val channelLayout: Int = 0,
    override val textAnchor: Int = 0,
    override val vuAnchor: Int = 0,
    val channelLayoutStrategy: VisualizationChannelScopeLayout = VisualizationChannelScopeLayout.ColumnFirst,
    val channelTextAnchor: VisualizationChannelScopeTextAnchor = VisualizationChannelScopeTextAnchor.TopLeft,
    val channelVuAnchor: VisualizationVuAnchor = VisualizationVuAnchor.Bottom,
    val channelScopeTextEnabled: Boolean = true,
    val showChannel: Boolean = true,
    val showNote: Boolean = true,
    val showVolume: Boolean = true,
    val showEffectPrimary: Boolean = true,
    val showEffectSecondary: Boolean = false,
    val showChip: Boolean = true,
    val showInstrument: Boolean = true,
    val showSample: Boolean = true,
    override val vuEnabled: Boolean = true,
    override val textSizeSp: Int = 8,
    val textFont: VisualizationChannelScopeTextFont = VisualizationChannelScopeTextFont.System,
    val noteFormat: VisualizationNoteNameFormat = VisualizationNoteNameFormat.American,
    val volumeFormat: VisualizationChannelScopeVolumeFormat = VisualizationChannelScopeVolumeFormat.Auto,
    override val paddingPx: Float = 6f,
    override val gridColorArgb: Int = 0x66FFFFFF,
    override val gridWidthPx: Float = 1f,
    override val lineColorArgb: Int = 0xFF80D8FF.toInt(),
    override val lineWidthPx: Float = 1.5f,
    override val vuColorArgb: Int = 0xFF76FF03.toInt(),
    override val textPalette: GlChannelScopeTextPalette = GlChannelScopeTextPalette(
        channelArgb = 0xFFCCCCCC.toInt(),
        noteArgb = 0xFF80D8FF.toInt(),
        volumeArgb = 0xFFB9F6CA.toInt(),
        effectArgb = 0xFFFFD180.toInt(),
        instrumentOrSampleArgb = 0xFFEA80FC.toInt(),
        separatorArgb = 0x88FFFFFF.toInt()
    ),
    val instrumentNamesByIndex: Map<Int, String> = emptyMap(),
    val sampleNamesByIndex: Map<Int, String> = emptyMap(),
    val chipNamesByChannelIndex: Map<Int, String> = emptyMap(),
    override val shadowEnabled: Boolean = true,
    override val hideWhenOverflow: Boolean = false,
    override val channelScopeWindowMs: Int = 30,
    override val channelScopeGainPercent: Int = 100,
    override val channelScopeDcRemovalEnabled: Boolean = true,
    override val channelScopeWaveformClippingEnabled: Boolean = true,
    override val channelScopeTriggerMode: Int = 0,
    override val channelScopeTriggerAlgorithm: Int = 0,
    override val channelScopeWaveRenderMode: Int = 1,
    override val channelScopeAntialiasMethod: Int = 0,
    // Track transition: 0 instant, 1 slide-fade reveal, 2 crossfade
    val channelScopeTrackTransition: Int = 1,
    // Oscilloscope options
    override val oscStereo: Boolean = false,
    override val oscWindowMs: Int = 30,
    override val oscTriggerMode: Int = 0,
    override val oscWaveColorArgb: Int = 0xFF80D8FF.toInt(),
    override val oscLineWidthPx: Float = 2f,
    override val oscGridColorArgb: Int = 0x40FFFFFF,
    override val oscGridWidthPx: Float = 1f,
    override val oscShowCenterLine: Boolean = true,
    override val oscShowGrid: Boolean = true,
    // Bars options
    override val barCount: Int = 32,
    override val barSmoothingPercent: Int = 50,
    override val barStartColorArgb: Int = 0xFF80D8FF.toInt(),
    override val barEndColorArgb: Int = 0xFF40C4FF.toInt(),
    override val barCornerRadiusPx: Float = 4f,
    override val barShowFrequencyGuide: Boolean = false,
    override val barGuideColorArgb: Int = 0x40FFFFFF,
    // VU meters options
    override val vuStereo: Boolean = true,
    override val vuMetersAnchor: Int = 2, // 0=top, 1=center, 2=bottom
    override val vuSmoothingPercent: Int = 50,
    override val vuFillColorArgb: Int = 0xFF76FF03.toInt(),
    override val vuTrackColorArgb: Int = 0x40FFFFFF,
    override val vuLabelColorArgb: Int = 0xFFCCCCCC.toInt(),
    // Starfield options
    override val starfieldStarCount: Int = 350,
    override val starfieldSpeed: Float = 0.30f,
    override val starfieldFov: Float = 1.0f,
    override val starfieldNearPlane: Float = 0.06f,
    override val starfieldStarColorArgb: Int = 0xFFFFFFFF.toInt(),
    override val starfieldBaseSizePx: Float = 6.0f,
    override val starfieldSizeGrowth: Float = 1.2f,
    override val starfieldFarDim: Float = 0.6f,
    override val starfieldSoftness: Float = 0.25f,
    override val starfieldBeatGlow: Float = 0.0f,
    override val starfieldGlowSize: Float = 3.0f,
    override val starfieldTrailPersistence: Float = 0.55f,
    override val starfieldStreaks: Boolean = false,
    override val starfieldStreakLength: Float = 1.0f,
    override val starfieldCenterX: Float = 0f,
    override val starfieldCenterY: Float = 0f,
    override val starfieldAutoDrift: Boolean = false,
    override val starfieldBeatFollow: Boolean = false,
    override val starfieldReactSpeed: Float = 0.6f,
    override val starfieldFlash: Float = 0.1f,
    override val starfieldSquarePixels: Boolean = false,
    val payload: SiliconNativeGlFramePayload? = null
) : VisualizationConfigValues
