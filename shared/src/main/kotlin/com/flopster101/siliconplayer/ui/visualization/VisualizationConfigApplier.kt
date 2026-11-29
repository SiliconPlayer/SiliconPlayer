package com.flopster101.siliconplayer.ui.visualization

import com.flopster101.siliconplayer.ui.visualization.channel.GlChannelScopeTextPalette

/**
 * Values consumed by the native visualizer option setters. Both platform
 * frame types and offline export snapshots implement this contract so the
 * same configuration is applied on every render path.
 */
interface VisualizationConfigValues {
    val mode: Int
    val primaryColorArgb: Int
    val surfaceColorArgb: Int
    val placeholderIconType: Int
    val contrastMode: Int
    val contrastScrimColorArgb: Int
    val showArtworkBackground: Boolean
    val monochromeBackdrop: Boolean
    val visualAlpha: Float
    val channelScopeAntialiasMethod: Int

    val channelLayout: Int
    val textAnchor: Int
    val vuAnchor: Int
    val vuEnabled: Boolean
    val textSizeSp: Int
    val paddingPx: Float
    val gridColorArgb: Int
    val gridWidthPx: Float
    val lineColorArgb: Int
    val lineWidthPx: Float
    val vuColorArgb: Int
    val textPalette: GlChannelScopeTextPalette
    val shadowEnabled: Boolean
    val hideWhenOverflow: Boolean
    val channelScopeWindowMs: Int
    val channelScopeGainPercent: Int
    val channelScopeDcRemovalEnabled: Boolean
    val channelScopeWaveformClippingEnabled: Boolean
    val channelScopeTriggerMode: Int
    val channelScopeTriggerAlgorithm: Int
    val channelScopeWaveRenderMode: Int

    val oscStereo: Boolean
    val oscWindowMs: Int
    val oscTriggerMode: Int
    val oscWaveColorArgb: Int
    val oscLineWidthPx: Float
    val oscGridColorArgb: Int
    val oscGridWidthPx: Float
    val oscShowCenterLine: Boolean
    val oscShowGrid: Boolean

    val barCount: Int
    val barSmoothingPercent: Int
    val barStartColorArgb: Int
    val barEndColorArgb: Int
    val barCornerRadiusPx: Float
    val barShowFrequencyGuide: Boolean
    val barGuideColorArgb: Int

    val vuStereo: Boolean
    val vuMetersAnchor: Int
    val vuSmoothingPercent: Int
    val vuFillColorArgb: Int
    val vuTrackColorArgb: Int
    val vuLabelColorArgb: Int

    val starfieldStarCount: Int
    val starfieldSpeed: Float
    val starfieldFov: Float
    val starfieldNearPlane: Float
    val starfieldStarColorArgb: Int
    val starfieldBaseSizePx: Float
    val starfieldSizeGrowth: Float
    val starfieldFarDim: Float
    val starfieldSoftness: Float
    val starfieldBeatGlow: Float
    val starfieldGlowSize: Float
    val starfieldTrailPersistence: Float
    val starfieldStreaks: Boolean
    val starfieldStreakLength: Float
    val starfieldCenterX: Float
    val starfieldCenterY: Float
    val starfieldAutoDrift: Boolean
    val starfieldBeatFollow: Boolean
    val starfieldReactSpeed: Float
    val starfieldFlash: Float
    val starfieldSquarePixels: Boolean
}

/** Platform-specific native setters behind one contract. */
interface VisualizationConfigSink {
    fun setMode(handle: Long, mode: Int)
    fun setTheme(handle: Long, primaryArgb: Int, surfaceArgb: Int, iconType: Int)
    fun setCommon(
        handle: Long,
        contrastMode: Int,
        contrastScrimArgb: Int,
        showArtworkBackground: Boolean,
        monochromeBackdrop: Boolean,
        visualAlpha: Float,
        antialiasMethod: Int
    )
    fun setBars(
        handle: Long,
        count: Int,
        smoothing: Float,
        startArgb: Int,
        endArgb: Int,
        cornerRadiusPx: Float,
        showFrequencyGuide: Boolean,
        guideArgb: Int
    )
    fun setOscilloscope(
        handle: Long,
        stereo: Boolean,
        windowMs: Int,
        triggerMode: Int,
        waveArgb: Int,
        lineWidthPx: Float,
        gridArgb: Int,
        gridWidthPx: Float,
        showCenterLine: Boolean,
        showGrid: Boolean
    )
    fun setVuMeters(
        handle: Long,
        stereo: Boolean,
        anchor: Int,
        smoothing: Float,
        fillArgb: Int,
        trackArgb: Int,
        labelArgb: Int
    )
    fun setChannelScope(
        handle: Long,
        layout: Int,
        anchor: Int,
        vuAnchor: Int,
        vuEnabled: Boolean,
        textSizeSp: Int,
        paddingPx: Float,
        gridArgb: Int,
        gridWidthPx: Float,
        lineArgb: Int,
        lineWidthPx: Float,
        vuArgb: Int,
        channelArgb: Int,
        noteArgb: Int,
        volumeArgb: Int,
        effectArgb: Int,
        instrumentArgb: Int,
        separatorArgb: Int,
        shadowEnabled: Boolean,
        hideWhenOverflow: Boolean,
        windowMs: Int,
        gainPercent: Int,
        dcRemovalEnabled: Boolean,
        triggerMode: Int,
        triggerAlgorithm: Int,
        waveRenderMode: Int,
        waveformClipping: Boolean
    )
    fun setStarfield(
        handle: Long,
        starCount: Int,
        speed: Float,
        fov: Float,
        nearPlane: Float,
        starArgb: Int,
        baseSizePx: Float,
        sizeGrowth: Float,
        farDim: Float,
        softness: Float,
        beatGlow: Float,
        glowSize: Float,
        trailPersistence: Float,
        streaks: Boolean,
        streakLength: Float,
        centerX: Float,
        centerY: Float,
        autoDrift: Boolean,
        beatFollow: Boolean,
        reactSpeed: Float,
        flash: Float,
        squareStars: Boolean
    )
}

fun applyVisualizationConfig(
    sink: VisualizationConfigSink,
    handle: Long,
    values: VisualizationConfigValues
) {
    sink.setMode(handle, values.mode)
    sink.setTheme(
        handle,
        values.primaryColorArgb,
        values.surfaceColorArgb,
        values.placeholderIconType
    )
    sink.setCommon(
        handle,
        values.contrastMode,
        values.contrastScrimColorArgb,
        values.showArtworkBackground,
        values.monochromeBackdrop,
        values.visualAlpha,
        values.channelScopeAntialiasMethod
    )
    when (values.mode) {
        1 -> sink.setBars(
            handle,
            values.barCount,
            values.barSmoothingPercent / 100f,
            values.barStartColorArgb,
            values.barEndColorArgb,
            values.barCornerRadiusPx,
            values.barShowFrequencyGuide,
            values.barGuideColorArgb
        )
        2 -> sink.setOscilloscope(
            handle,
            values.oscStereo,
            values.oscWindowMs,
            values.oscTriggerMode,
            values.oscWaveColorArgb,
            values.oscLineWidthPx,
            values.oscGridColorArgb,
            values.oscGridWidthPx,
            values.oscShowCenterLine,
            values.oscShowGrid
        )
        3 -> sink.setVuMeters(
            handle,
            values.vuStereo,
            values.vuMetersAnchor,
            values.vuSmoothingPercent / 100f,
            values.vuFillColorArgb,
            values.vuTrackColorArgb,
            values.vuLabelColorArgb
        )
        4 -> sink.setChannelScope(
            handle,
            values.channelLayout,
            values.textAnchor,
            values.vuAnchor,
            values.vuEnabled,
            values.textSizeSp,
            values.paddingPx,
            values.gridColorArgb,
            values.gridWidthPx,
            values.lineColorArgb,
            values.lineWidthPx,
            values.vuColorArgb,
            values.textPalette.channelArgb,
            values.textPalette.noteArgb,
            values.textPalette.volumeArgb,
            values.textPalette.effectArgb,
            values.textPalette.instrumentOrSampleArgb,
            values.textPalette.separatorArgb,
            values.shadowEnabled,
            values.hideWhenOverflow,
            values.channelScopeWindowMs,
            values.channelScopeGainPercent,
            values.channelScopeDcRemovalEnabled,
            values.channelScopeTriggerMode,
            values.channelScopeTriggerAlgorithm,
            values.channelScopeWaveRenderMode,
            values.channelScopeWaveformClippingEnabled
        )
        5 -> sink.setStarfield(
            handle,
            values.starfieldStarCount,
            values.starfieldSpeed,
            values.starfieldFov,
            values.starfieldNearPlane,
            values.starfieldStarColorArgb,
            values.starfieldBaseSizePx,
            values.starfieldSizeGrowth,
            values.starfieldFarDim,
            values.starfieldSoftness,
            values.starfieldBeatGlow,
            values.starfieldGlowSize,
            values.starfieldTrailPersistence,
            values.starfieldStreaks,
            values.starfieldStreakLength,
            values.starfieldCenterX,
            values.starfieldCenterY,
            values.starfieldAutoDrift,
            values.starfieldBeatFollow,
            values.starfieldReactSpeed,
            values.starfieldFlash,
            values.starfieldSquarePixels
        )
    }
}
