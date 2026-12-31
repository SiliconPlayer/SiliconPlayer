package com.flopster101.siliconplayer.ui.visualization.gl

import com.flopster101.siliconplayer.ui.visualization.VisualizationConfigSink
import kotlin.math.roundToInt

internal object SiliconVisConfigSink : VisualizationConfigSink {
    override fun setMode(handle: Long, mode: Int) =
        SiliconVisNativeBridge.nativeSetMode(handle, mode)

    override fun setTheme(handle: Long, primaryArgb: Int, surfaceArgb: Int, iconType: Int) =
        SiliconVisNativeBridge.nativeSetArtworkTheme(handle, primaryArgb, surfaceArgb, iconType)

    override fun setCommon(
        handle: Long,
        contrastMode: Int,
        contrastScrimArgb: Int,
        showArtworkBackground: Boolean,
        monochromeBackdrop: Boolean,
        visualAlpha: Float,
        antialiasMethod: Int
    ) {
        SiliconVisNativeBridge.nativeSetContrastMode(handle, contrastMode)
        val scrimAlpha = ((contrastScrimArgb ushr 24) * visualAlpha.coerceIn(0f, 1f)).roundToInt()
        val fadedScrimArgb = (contrastScrimArgb and 0x00FFFFFF) or (scrimAlpha shl 24)
        SiliconVisNativeBridge.nativeSetContrastScrim(handle, fadedScrimArgb)
        SiliconVisNativeBridge.nativeSetShowArtworkBackground(handle, showArtworkBackground)
        SiliconVisNativeBridge.nativeSetBackdropMonochrome(handle, monochromeBackdrop)
        SiliconVisNativeBridge.nativeSetVisualAlpha(handle, visualAlpha)
        SiliconVisNativeBridge.nativeSetChannelScopeAntialiasMethod(handle, antialiasMethod)
    }

    override fun setBars(
        handle: Long,
        count: Int,
        smoothing: Float,
        startArgb: Int,
        endArgb: Int,
        cornerRadiusPx: Float,
        showFrequencyGuide: Boolean,
        guideArgb: Int
    ) = SiliconVisNativeBridge.nativeSetBarsOptions(
        handle, count, smoothing, startArgb, endArgb, cornerRadiusPx, showFrequencyGuide, guideArgb
    )

    override fun setOscilloscope(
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
    ) = SiliconVisNativeBridge.nativeSetOscilloscopeOptions(
        handle, stereo, windowMs, triggerMode, waveArgb, lineWidthPx,
        gridArgb, gridWidthPx, showCenterLine, showGrid
    )

    override fun setVuMeters(
        handle: Long,
        stereo: Boolean,
        anchor: Int,
        smoothing: Float,
        fillArgb: Int,
        trackArgb: Int,
        labelArgb: Int
    ) = SiliconVisNativeBridge.nativeSetVuMetersOptions(
        handle, stereo, anchor, smoothing, fillArgb, trackArgb, labelArgb
    )

    override fun setChannelScope(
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
    ) = SiliconVisNativeBridge.nativeSetChannelScopeOptions(
        handle = handle,
        layout = layout,
        anchor = anchor,
        vuAnchor = vuAnchor,
        vuEnabled = vuEnabled,
        textSizeSp = textSizeSp,
        paddingPx = paddingPx,
        gridColorArgb = gridArgb,
        gridWidthPx = gridWidthPx,
        lineColorArgb = lineArgb,
        lineWidthPx = lineWidthPx,
        vuColorArgb = vuArgb,
        chArgb = channelArgb,
        noteArgb = noteArgb,
        volArgb = volumeArgb,
        effArgb = effectArgb,
        instArgb = instrumentArgb,
        sepArgb = separatorArgb,
        shadowEnabled = shadowEnabled,
        hideWhenOverflow = hideWhenOverflow,
        windowMs = windowMs,
        gainPercent = gainPercent,
        dcRemovalEnabled = dcRemovalEnabled,
        triggerMode = triggerMode,
        triggerAlgorithm = triggerAlgorithm,
        waveRenderMode = waveRenderMode,
        waveformClipping = waveformClipping
    )

    override fun setStarfield(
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
    ) = SiliconVisNativeBridge.nativeSetStarfieldOptions(
        handle, starCount, speed, fov, nearPlane, starArgb, baseSizePx,
        sizeGrowth, farDim, softness, beatGlow, glowSize, trailPersistence,
        streaks, streakLength, centerX, centerY, autoDrift, beatFollow,
        reactSpeed, flash, squareStars
    )
}
