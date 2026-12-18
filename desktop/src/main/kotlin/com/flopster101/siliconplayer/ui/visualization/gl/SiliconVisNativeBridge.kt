package com.flopster101.siliconplayer.ui.visualization.gl

import com.flopster101.siliconplayer.NativeBridge
import java.nio.ByteBuffer

object SiliconVisNativeBridge {
    init {
        NativeBridge
        try {
            System.loadLibrary("jawt")
        } catch (_: Throwable) {}
    }

    external fun nativeCreate(): Long
    external fun nativeDestroy(handle: Long)

    external fun nativeInitGl(handle: Long): Boolean
    external fun nativeResize(handle: Long, widthPx: Int, heightPx: Int, density: Float)
    external fun nativeReleaseGl(handle: Long)

    external fun nativeSetMode(handle: Long, mode: Int)

    external fun nativeSetArtworkPixels(handle: Long, byteBuffer: ByteBuffer?, width: Int, height: Int)
    external fun nativeClearArtwork(handle: Long)
    external fun nativeSetIconPixels(handle: Long, byteBuffer: ByteBuffer?, width: Int, height: Int)
    external fun nativeClearIcon(handle: Long)
    external fun nativeSetArtworkTheme(handle: Long, primaryArgb: Int, surfaceArgb: Int, iconType: Int)
    external fun nativeSetContrastMode(handle: Long, contrastMode: Int)
    external fun nativeSetRenderTargetFbo(handle: Long, fbo: Int)
    external fun nativeSetContrastScrim(handle: Long, argb: Int)
    external fun nativeSetShowArtworkBackground(handle: Long, show: Boolean)
    external fun nativeSetBackdropMonochrome(handle: Long, enabled: Boolean)
    external fun nativeSetVisualAlpha(handle: Long, alpha: Float)
    external fun nativeSetChannelScopeAntialiasMethod(handle: Long, method: Int)
    external fun nativeAttachProjectM(handle: Long, setIds: Array<String>, setDirs: Array<String>, startPresetKey: String?)
    external fun nativeAttachProjectMWithKeys(handle: Long, setIds: Array<String>, setDirs: Array<String>, presetKeys: Array<String>, startPresetKey: String?)
    external fun nativeDetachProjectM(handle: Long)
    external fun nativeClearProjectMLastPreset()
    external fun nativeProjectMNextPreset(smoothTransition: Boolean)
    external fun nativeProjectMPreviousPreset(smoothTransition: Boolean)
    external fun nativeProjectMSetPresetLocked(locked: Boolean)
    external fun nativeProjectMIsPresetLocked(): Boolean
    external fun nativeProjectMSetPresetDuration(seconds: Double)
    external fun nativeProjectMSetHardCutEnabled(enabled: Boolean)
    external fun nativeProjectMSetHardCutSensitivity(sensitivity: Float)
    external fun nativeProjectMSetRotationRandom(random: Boolean)
    external fun nativeProjectMSetMeshSize(size: Int)
    external fun nativeProjectMSetAspectCorrection(enabled: Boolean)
    external fun nativeProjectMSetFps(fps: Int)
    external fun nativeProjectMSetMaxResolution(maxLongEdgePx: Int)
    external fun nativeProjectMGetPresetName(): String?
    external fun nativeProjectMGetPresetKeys(): Array<String>?
    external fun nativeProjectMGetPresetSetIds(): Array<String>?
    external fun nativeProjectMGetCurrentPresetKey(): String?
    external fun nativeProjectMLoadPreset(presetKey: String, smoothTransition: Boolean)

    external fun nativeSetFontAtlas(
        handle: Long,
        byteBuffer: ByteBuffer,
        width: Int,
        height: Int,
        baseFontSizePx: Float,
        lineHeightPx: Float,
        glyphBuffer: ByteBuffer,
        glyphCount: Int
    )

    external fun nativePushPcm(handle: Long, pcm: FloatArray, frames: Int, channels: Int, sampleRate: Int)
    external fun nativePushFft(handle: Long, fft: FloatArray, binCount: Int)
    external fun nativeSetVuLevels(handle: Long, left: Float, right: Float)
    external fun nativePushChannelScopeHistory(handle: Long, channel: Int, history: FloatArray, count: Int)
    external fun nativePushChannelScopeAllHistories(
        handle: Long,
        channelCount: Int,
        samplesPerChannel: Int,
        flatArray: FloatArray
    )

    external fun nativeSetChannelScopeOptions(
        handle: Long,
        layout: Int,
        anchor: Int,
        vuAnchor: Int,
        vuEnabled: Boolean,
        textSizeSp: Int,
        paddingPx: Float,
        gridColorArgb: Int,
        gridWidthPx: Float,
        lineColorArgb: Int,
        lineWidthPx: Float,
        vuColorArgb: Int,
        chArgb: Int,
        noteArgb: Int,
        volArgb: Int,
        effArgb: Int,
        instArgb: Int,
        sepArgb: Int,
        shadowEnabled: Boolean,
        hideWhenOverflow: Boolean,
        windowMs: Int,
        gainPercent: Int,
        dcRemovalEnabled: Boolean,
        triggerMode: Int,
        triggerAlgorithm: Int = 0,
        waveRenderMode: Int = 1,
        waveformClipping: Boolean = true
    )

    external fun nativeSetOscilloscopeOptions(
        handle: Long,
        stereo: Boolean,
        windowMs: Int,
        triggerMode: Int,
        waveColorArgb: Int,
        lineWidthPx: Float,
        gridColorArgb: Int,
        gridWidthPx: Float,
        showCenterLine: Boolean,
        showGrid: Boolean
    )

    external fun nativeSetBarsOptions(
        handle: Long,
        barCount: Int,
        smoothing: Float,
        startColorArgb: Int,
        endColorArgb: Int,
        cornerRadiusPx: Float,
        showFrequencyGuide: Boolean,
        guideColorArgb: Int
    )

    external fun nativeSetVuMetersOptions(
        handle: Long,
        stereo: Boolean,
        anchor: Int,
        smoothing: Float,
        fillColorArgb: Int,
        trackColorArgb: Int,
        labelColorArgb: Int
    )

    external fun nativeSetStarfieldOptions(
        handle: Long,
        starCount: Int,
        speed: Float,
        fov: Float,
        nearPlane: Float,
        starColorArgb: Int,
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

    external fun nativeRender(handle: Long)
    external fun nativeVulkanIsSupported(): Boolean
    external fun nativeVulkanGetTier(): Int
    external fun nativeVulkanGetApiVersion(): Int
    external fun nativeVulkanGetDeviceName(): String?
    external fun nativeInitVulkan(handle: Long, widthPx: Int, heightPx: Int, surface: Any? = null): Boolean
    external fun nativeResizeVulkan(handle: Long, widthPx: Int, heightPx: Int, density: Float)
    external fun nativeReleaseVulkan(handle: Long)
    external fun nativeRenderVulkan(handle: Long): Boolean
    external fun nativeReadbackVulkan(handle: Long, outRgbaBuffer: ByteBuffer): Boolean
    external fun nativeTakeTransitionSnapshot(handle: Long): Boolean
    external fun nativeReleaseTransitionSnapshot(handle: Long)
    external fun nativeSetTransition(handle: Long, offsetX: Float, alpha: Float)
    external fun nativeDrawTransition(handle: Long)
    external fun nativeSetChannelScopeChannelNames(handle: Long, names: String)
    external fun nativeSetChannelScopeIdentifierNames(
        handle: Long,
        instrumentNames: String,
        sampleNames: String
    )

    external fun nativeSetChannelScopeTextFields(
        handle: Long,
        showChannel: Boolean,
        showNote: Boolean,
        showVolume: Boolean,
        showEffectPrimary: Boolean,
        showEffectSecondary: Boolean,
        showChip: Boolean,
        showInstrument: Boolean,
        showSample: Boolean,
        noteFormat: Int,
        volumeFormat: Int = 0
    )

    external fun nativeSetChannelScopeTextStates(handle: Long, flatStates: IntArray)
    external fun nativeSetChannelScopeTextEnabled(handle: Long, enabled: Boolean)
}
