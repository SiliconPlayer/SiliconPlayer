package com.flopster101.siliconplayer.ui.visualization.gl

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import com.flopster101.siliconplayer.AppDefaults
import com.flopster101.siliconplayer.AppPreferenceKeys
import com.flopster101.siliconplayer.NativeBridge
import com.flopster101.siliconplayer.VisualizationChannelScopeLayout
import com.flopster101.siliconplayer.VisualizationChannelScopeTextAnchor
import com.flopster101.siliconplayer.VisualizationChannelScopeTextFont
import com.flopster101.siliconplayer.VisualizationChannelScopeVolumeFormat
import com.flopster101.siliconplayer.VisualizationNoteNameFormat
import com.flopster101.siliconplayer.VisualizationOscFpsMode
import com.flopster101.siliconplayer.VisualizationProjectMResolutionMode
import com.flopster101.siliconplayer.VisualizationRenderBackend
import com.flopster101.siliconplayer.VisualizationVuAnchor
import com.flopster101.siliconplayer.desktop.DesktopProjectMPresetSets
import com.flopster101.siliconplayer.platform.AppPreferences
import com.flopster101.siliconplayer.platform.LocalAppPreferences
import com.flopster101.siliconplayer.ui.visualization.VisualizationConfigValues
import com.flopster101.siliconplayer.ui.visualization.applyVisualizationConfig
import com.flopster101.siliconplayer.ui.visualization.channel.ChannelScopeTextFields
import com.flopster101.siliconplayer.ui.visualization.channel.ChannelScopeTextPusher
import com.flopster101.siliconplayer.ui.visualization.channel.GlChannelScopeTextPalette
import java.awt.Font
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorInfo
import org.jetbrains.skia.ColorSpace
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo

data class SiliconNativeGlFrame(
    override val mode: Int, // 1=Bars, 2=Osc, 3=VU, 4=ChannelScope, 5=Starfield, 100=projectM plugin
    val backend: VisualizationRenderBackend = VisualizationRenderBackend.OpenGlTexture,
    val isPlaying: Boolean = true,
    val trackKey: String? = null,
    val artworkImage: ImageBitmap? = null,
    val placeholderIconImage: ImageBitmap? = null,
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
    override val textPalette: GlChannelScopeTextPalette = GlChannelScopeTextPalette(),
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
    override val vuMetersAnchor: Int = 2,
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
    override val starfieldSquarePixels: Boolean = false
) : VisualizationConfigValues

private class SiliconNativeDesktopRenderThread(
    private val prefs: AppPreferences,
    private val density: Float,
    private val onFrameAvailable: (ImageBitmap) -> Unit,
    private val onFrameStats: ((fps: Int, frameMs: Int) -> Unit)?
) : Thread(null, null, "SiliconNativeDesktopRenderThread", 8L * 1024 * 1024) {

    @Volatile
    private var running = true

    @Volatile
    private var targetDisplayHz = 0
    private val lock = Any()
    private var currentFrame: SiliconNativeGlFrame? = null
    private var targetWidth = 256
    private var targetHeight = 256

    fun updateSize(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        synchronized(lock) {
            targetWidth = width
            targetHeight = height
        }
    }

    fun updateDisplayHz(hz: Int) {
        targetDisplayHz = hz
    }

    fun updateFrame(frame: SiliconNativeGlFrame) {
        synchronized(lock) {
            currentFrame = frame
        }
    }

    fun requestStop() {
        running = false
        interrupt()
    }

    // Resource font backing the scope quad emitter UVs. Both atlas
    // upload sites must use it or glyphs sample wrong cells.
    private fun scopeFontResourcePath(font: VisualizationChannelScopeTextFont): String? {
        return when (font) {
            VisualizationChannelScopeTextFont.System -> null
            VisualizationChannelScopeTextFont.RaccoonSerif -> "/font/raccoon_serif_base.ttf"
            VisualizationChannelScopeTextFont.RaccoonMono -> "/font/raccoon_serif_mono.ttf"
            VisualizationChannelScopeTextFont.RetroCuteMono -> "/font/retro_pixel_cute_mono.ttf"
            VisualizationChannelScopeTextFont.RetroThick -> "/font/retro_pixel_thick.ttf"
            VisualizationChannelScopeTextFont.Tiny5Mono -> "/font/tiny5_mono.ttf"
            VisualizationChannelScopeTextFont.Tiny5Code -> "/font/tiny5_code.ttf"
            VisualizationChannelScopeTextFont.Fairfax -> "/font/fairfax.ttf"
            VisualizationChannelScopeTextFont.FairfaxSm -> "/font/fairfax_sm.ttf"
            VisualizationChannelScopeTextFont.FairfaxHax -> "/font/fairfax_hax.ttf"
            VisualizationChannelScopeTextFont.FairfaxSerif -> "/font/fairfax_serif.ttf"
            VisualizationChannelScopeTextFont.Scientifica -> "/font/scientifica.ttf"
            VisualizationChannelScopeTextFont.ScientificaBold -> "/font/scientifica_bold.ttf"
        }
    }

    override fun run() {
        val visHandle = SiliconVisNativeBridge.nativeCreate()
        if (visHandle == 0L) return

        NativeBridge.attachAudioEngineToVisualizer(visHandle)

        var hostHandle = 0L
        var vulkanActive = false

        var lastFrameTimeNs = System.nanoTime()
        var fpsFrameCount = 0
        var fpsTimerNs = System.nanoTime()
        var lastHudPublishNs = 0L
        var latestDrawFps = 0

        var lastArtwork: ImageBitmap? = null
        var lastPlaceholderIcon: ImageBitmap? = null
        var lastTextFontKey = ""
        var lastScopeFontKey = ""
        val scopeTextSetters = DesktopChannelScopeTextSetters()
        val scopeTextPusher = ChannelScopeTextPusher(scopeTextSetters)
        var scopeTextStates: IntArray = IntArray(0)
        var lastScopePollNs = 0L

        var projectMAttached = false
        var projectMSawStopped = false
        var projectMStoppedTrackEmpty = false
        var projectMTargetFps = 30

        var pausedFrameRendered = false
        var forceRenderUntilNs = 0L
        var lastRenderedTrackKey: String? = null
        var lastDataAlivePollNs = 0L
        var textCaps = 0
        var dataChannelsAlive = false
        var dataSerial = -1L
        var capturedSerial = -1L
        var pendingDataSerial = -1L
        var scopeSceneHasLiveData = false
        var transitionActive = false
        var transitionPending = false
        var transitionStartNs = 0L
        var transitionPendingSinceNs = 0L
        var hasRenderedAtLeastOneFrame = false

        var currentBufW = 0
        var currentBufH = 0
        var directBuffer: ByteBuffer? = null
        var pixelByteArray: ByteArray? = null
        // Double-buffered presenting bitmaps, allocated once per size. The UI
        // draws one slot while the render thread fills the other, so frames
        // never tear and no native image is allocated per frame.
        val skiaBitmaps = arrayOfNulls<Bitmap>(2)
        val composeBitmaps = arrayOfNulls<ImageBitmap>(2)
        var backSlot = 0

        val supportsVulkan = SiliconVisNativeBridge.nativeVulkanIsSupported()
        try {
            while (running) {
                val frameStartNs = System.nanoTime()
                val (w, h, frame) = synchronized(lock) {
                    Triple(targetWidth.coerceAtLeast(16), targetHeight.coerceAtLeast(16), currentFrame)
                }
                // Measured vsync rate of the monitor hosting the window; 60 until known.
                val displayFrameTimeNs = if (targetDisplayHz in 30..240) {
                    1_000_000_000L / targetDisplayHz
                } else {
                    16_666_667L
                }

                val isVulkanRequested = frame?.backend == VisualizationRenderBackend.VulkanSurface &&
                    supportsVulkan &&
                    (frame?.mode == 1 || frame?.mode == 2 || frame?.mode == 3 || frame?.mode == 4 || frame?.mode == 5)

                if (isVulkanRequested) {
                    if (hostHandle != 0L) {
                        if (transitionActive || transitionPending) {
                            transitionActive = false
                            transitionPending = false
                            if (visHandle != 0L) {
                                try {
                                    SiliconVisNativeBridge.nativeReleaseTransitionSnapshot(visHandle)
                                } catch (_: Throwable) {}
                            }
                        }
                        DesktopGlSurface.nativeDestroy(hostHandle, visHandle)
                        hostHandle = 0L
                        lastTextFontKey = ""
                        lastScopeFontKey = ""
                    }
                    if (!vulkanActive) {
                        vulkanActive = SiliconVisNativeBridge.nativeInitVulkan(visHandle, w, h, null)
                        if (vulkanActive) {
                            lastTextFontKey = ""
                            lastScopeFontKey = ""
                        }
                    }
                    if (!vulkanActive && hostHandle == 0L) {
                        hostHandle = DesktopGlSurface.nativeInit(visHandle)
                        lastTextFontKey = ""
                        lastScopeFontKey = ""
                    }
                } else {
                    if (vulkanActive) {
                        SiliconVisNativeBridge.nativeReleaseVulkan(visHandle)
                        vulkanActive = false
                        lastTextFontKey = ""
                        lastScopeFontKey = ""
                    }
                    if (hostHandle == 0L) {
                        hostHandle = DesktopGlSurface.nativeInit(visHandle)
                        lastTextFontKey = ""
                        lastScopeFontKey = ""
                    }
                }

                if (!vulkanActive && hostHandle == 0L) {
                    try {
                        sleep(16)
                    } catch (_: InterruptedException) {
                        if (!running) break
                    }
                    continue
                }

                val surfaceSizeChanged = currentBufW != w || currentBufH != h || directBuffer == null
                if (surfaceSizeChanged) {
                    if (vulkanActive) {
                        SiliconVisNativeBridge.nativeResizeVulkan(visHandle, w, h, density)
                    }
                    if (transitionActive || transitionPending) {
                        transitionActive = false
                        transitionPending = false
                        capturedSerial = dataSerial
                        if (visHandle != 0L) {
                            try {
                                SiliconVisNativeBridge.nativeReleaseTransitionSnapshot(visHandle)
                            } catch (_: Throwable) {}
                        }
                    }
                    currentBufW = w
                    currentBufH = h
                    directBuffer = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())
                    pixelByteArray = ByteArray(w * h * 4)
                    val info = ImageInfo(
                        ColorInfo(ColorType.RGBA_8888, ColorAlphaType.PREMUL, ColorSpace.sRGB),
                        w,
                        h
                    )
                    for (slot in 0..1) {
                        val bitmap = Bitmap().also { it.allocPixels(info) }
                        skiaBitmaps[slot] = bitmap
                        composeBitmaps[slot] = bitmap.asImageBitmap()
                    }
                }

                val frameTrackKey = frame?.trackKey
                val trackDetectNowNs = System.nanoTime()
                if (frame?.mode == 4) {
                    dataSerial = NativeBridge.getChannelScopeDataSerial()
                    if (trackDetectNowNs - lastDataAlivePollNs >= 30_000_000L) {
                        lastDataAlivePollNs = trackDetectNowNs
                        val currentCore = runCatching { NativeBridge.getCurrentDecoderName() }.getOrDefault("")
                        textCaps = if (currentCore.isNotEmpty()) {
                            runCatching { NativeBridge.getChannelScopeTextCapabilities(currentCore) }.getOrDefault(0)
                        } else 0
                        dataChannelsAlive = if (textCaps != 0) {
                            runCatching {
                                NativeBridge.getChannelScopeTextState(1).isNotEmpty()
                            }.getOrDefault(false)
                        } else {
                            dataSerial > 0L
                        }
                    }
                } else {
                    scopeSceneHasLiveData = false
                }
                val uiTrackFlipped = frameTrackKey != lastRenderedTrackKey
                val hadRenderedTrack = lastRenderedTrackKey != null
                if (uiTrackFlipped) {
                    if (frameTrackKey != null) {
                        lastRenderedTrackKey = frameTrackKey
                    }
                    if (frameTrackKey != null && hadRenderedTrack) {
                        forceRenderUntilNs = trackDetectNowNs + 1_600_000_000L
                    }
                }

                if (
                    frame?.mode == 4 &&
                    frame.channelScopeTrackTransition != 0 &&
                    hasRenderedAtLeastOneFrame
                ) {
                    if (!transitionActive && !transitionPending && frameTrackKey != null) {
                        val dataFlipped = capturedSerial >= 0L && dataSerial != capturedSerial
                        if ((dataFlipped || (uiTrackFlipped && hadRenderedTrack)) && scopeSceneHasLiveData) {
                            transitionPending = true
                            transitionPendingSinceNs = trackDetectNowNs
                            pendingDataSerial = capturedSerial
                            forceRenderUntilNs = trackDetectNowNs + 1_600_000_000L
                            if (visHandle != 0L) {
                                try {
                                    SiliconVisNativeBridge.nativeTakeTransitionSnapshot(visHandle)
                                } catch (_: Throwable) {}
                            }
                        }
                    }
                    if (transitionPending) {
                        val newDataAlive = dataSerial != pendingDataSerial && dataChannelsAlive
                        if (newDataAlive) {
                            transitionPending = false
                            transitionActive = true
                            transitionStartNs = trackDetectNowNs
                        } else if (trackDetectNowNs - transitionPendingSinceNs > 250_000_000L) {
                            transitionPending = false
                            if (visHandle != 0L) {
                                try {
                                    SiliconVisNativeBridge.nativeReleaseTransitionSnapshot(visHandle)
                                } catch (_: Throwable) {}
                            }
                            capturedSerial = dataSerial
                        }
                    }
                }

                if (frame != null && !frame.isPlaying) {
                    val isFadeMode = frame.mode == 1 || frame.mode == 2 || frame.mode == 3 || frame.mode == 5
                    val fadeSettled = !isFadeMode || frame.visualAlpha <= 0.001f
                    val transitionRendering =
                        System.nanoTime() < forceRenderUntilNs || transitionActive || transitionPending
                    if (pausedFrameRendered && !surfaceSizeChanged && fadeSettled && !transitionRendering) {
                        val targetFrameTimeNs = if (frame.mode == 100 && projectMTargetFps > 0) {
                            1_000_000_000L / projectMTargetFps
                        } else {
                            displayFrameTimeNs
                        }
                        val elapsedNs = System.nanoTime() - frameStartNs
                        val sleepNs = (targetFrameTimeNs - elapsedNs).coerceAtLeast(10_000_000L)
                        try {
                            sleep(sleepNs / 1_000_000L, (sleepNs % 1_000_000L).toInt())
                        } catch (_: InterruptedException) {
                            if (!running) break
                        }
                        continue
                    }
                    pausedFrameRendered = true
                } else {
                    pausedFrameRendered = false
                }

                if (frame != null) {
                    val fontKey = if (frame.mode == 3) "vumeters_sans" else "scope_${frame.textFont.storageValue}"
                    if (fontKey != lastTextFontKey) {
                        lastTextFontKey = fontKey
                        try {
                            val uploadData = if (frame.mode == 3) {
                                DesktopGlFontAtlas.createAtlasUploadData(
                                    fontName = Font.SANS_SERIF,
                                    fontResourcePath = "/font/roboto_medium.ttf",
                                    baseFontSizePx = 32f,
                                    bold = false
                                )
                            } else {
                                DesktopGlFontAtlas.createAtlasUploadData(
                                    fontName = Font.SANS_SERIF,
                                    fontResourcePath = scopeFontResourcePath(frame.textFont),
                                    baseFontSizePx = 32f
                                )
                            }
                            SiliconVisNativeBridge.nativeSetFontAtlas(
                                handle = visHandle,
                                byteBuffer = uploadData.pixelBuffer,
                                width = uploadData.width,
                                height = uploadData.height,
                                baseFontSizePx = uploadData.baseFontSizePx,
                                lineHeightPx = uploadData.lineHeightPx,
                                glyphBuffer = uploadData.glyphBuffer,
                                glyphCount = uploadData.glyphCount
                            )
                        } catch (_: Throwable) {}
                    }

                    if (frame.artworkImage !== lastArtwork) {
                        lastArtwork = frame.artworkImage
                        val art = frame.artworkImage
                        if (art != null) {
                            try {
                                val pixelMap = art.toPixelMap()
                                val artW = pixelMap.width
                                val artH = pixelMap.height
                                val intBuf = pixelMap.buffer
                                val buf = ByteBuffer.allocateDirect(artW * artH * 4).order(ByteOrder.nativeOrder())
                                for (pixel in intBuf) {
                                    buf.put((pixel ushr 16 and 0xFF).toByte())
                                    buf.put((pixel ushr 8 and 0xFF).toByte())
                                    buf.put((pixel and 0xFF).toByte())
                                    buf.put((pixel ushr 24 and 0xFF).toByte())
                                }
                                buf.flip()
                                SiliconVisNativeBridge.nativeSetArtworkPixels(visHandle, buf, artW, artH)
                            } catch (_: Throwable) {
                                SiliconVisNativeBridge.nativeClearArtwork(visHandle)
                            }
                        } else {
                            SiliconVisNativeBridge.nativeClearArtwork(visHandle)
                        }
                    }

                    if (frame.placeholderIconImage !== lastPlaceholderIcon) {
                        lastPlaceholderIcon = frame.placeholderIconImage
                        val icon = frame.placeholderIconImage
                        if (icon != null) {
                            try {
                                val pixelMap = icon.toPixelMap()
                                val iconW = pixelMap.width
                                val iconH = pixelMap.height
                                val intBuf = pixelMap.buffer
                                val buf = ByteBuffer.allocateDirect(iconW * iconH * 4).order(ByteOrder.nativeOrder())
                                for (pixel in intBuf) {
                                    buf.put((pixel ushr 16 and 0xFF).toByte())
                                    buf.put((pixel ushr 8 and 0xFF).toByte())
                                    buf.put((pixel and 0xFF).toByte())
                                    buf.put((pixel ushr 24 and 0xFF).toByte())
                                }
                                buf.flip()
                                SiliconVisNativeBridge.nativeSetIconPixels(visHandle, buf, iconW, iconH)
                            } catch (_: Throwable) {
                                SiliconVisNativeBridge.nativeClearIcon(visHandle)
                            }
                        } else {
                            SiliconVisNativeBridge.nativeClearIcon(visHandle)
                        }
                    }

                    if (frame.mode == 100 && !projectMAttached) {
                        val enabledSets = DesktopProjectMPresetSets.enabledSets(prefs)
                        if (enabledSets.isNotEmpty()) {
                            val setIds = enabledSets.map { it.id }.toTypedArray()
                            val setDirs = enabledSets.map { it.dir }.toTypedArray()
                            val randomStart = prefs.getBoolean(AppPreferenceKeys.VISUALIZATION_PROJECTM_RANDOM_START, true)
                            val (presetKeys, _) = try {
                                DesktopProjectMPresetSets.indexedPresetKeys(prefs)
                            } catch (_: Throwable) {
                                emptyList<String>() to emptyList()
                            }
                            val savedPreset = prefs.getString(AppPreferenceKeys.VISUALIZATION_PROJECTM_PRESET, null)
                            val startPreset = if (randomStart && presetKeys.isNotEmpty()) {
                                try { SiliconVisNativeBridge.nativeClearProjectMLastPreset() } catch (_: Throwable) {}
                                presetKeys.random()
                            } else savedPreset
                            if (presetKeys.isNotEmpty()) {
                                SiliconVisNativeBridge.nativeAttachProjectMWithKeys(
                                    visHandle, setIds, setDirs, presetKeys.toTypedArray(), startPreset
                                )
                            } else {
                                SiliconVisNativeBridge.nativeAttachProjectM(visHandle, setIds, setDirs, startPreset)
                            }
                            projectMAttached = true
                            projectMSawStopped = false
                            projectMStoppedTrackEmpty = false
                            try {
                                val duration = prefs.getString(AppPreferenceKeys.VISUALIZATION_PROJECTM_PRESET_DURATION_SECONDS, AppDefaults.Visualization.ProjectM.presetDurationSeconds.toString())?.toDoubleOrNull() ?: AppDefaults.Visualization.ProjectM.presetDurationSeconds
                                SiliconVisNativeBridge.nativeProjectMSetPresetDuration(duration)
                                SiliconVisNativeBridge.nativeProjectMSetHardCutEnabled(prefs.getBoolean(AppPreferenceKeys.VISUALIZATION_PROJECTM_HARD_CUT_ENABLED, AppDefaults.Visualization.ProjectM.hardCutEnabled))
                                SiliconVisNativeBridge.nativeProjectMSetHardCutSensitivity(prefs.getFloat(AppPreferenceKeys.VISUALIZATION_PROJECTM_HARD_CUT_SENSITIVITY, AppDefaults.Visualization.ProjectM.hardCutSensitivity))
                                SiliconVisNativeBridge.nativeProjectMSetRotationRandom(prefs.getBoolean(AppPreferenceKeys.VISUALIZATION_PROJECTM_ROTATION_RANDOM, AppDefaults.Visualization.ProjectM.rotationRandom))
                                SiliconVisNativeBridge.nativeProjectMSetMeshSize(prefs.getInt(AppPreferenceKeys.VISUALIZATION_PROJECTM_MESH_SIZE, AppDefaults.Visualization.ProjectM.meshSize))
                                SiliconVisNativeBridge.nativeProjectMSetAspectCorrection(prefs.getBoolean(AppPreferenceKeys.VISUALIZATION_PROJECTM_ASPECT_CORRECTION, AppDefaults.Visualization.ProjectM.aspectCorrection))
                                SiliconVisNativeBridge.nativeProjectMSetMaxResolution(
                                    VisualizationProjectMResolutionMode.fromStorage(prefs.getString(AppPreferenceKeys.VISUALIZATION_PROJECTM_RENDER_RESOLUTION, AppDefaults.Visualization.ProjectM.renderResolution.storageValue)).maxLongEdgePx
                                )
                                val fpsMode = VisualizationOscFpsMode.fromStorage(prefs.getString(AppPreferenceKeys.VISUALIZATION_PROJECTM_FPS_MODE, AppDefaults.Visualization.ProjectM.fpsMode.storageValue))
                                val fps = when (fpsMode) {
                                    VisualizationOscFpsMode.Default -> 30
                                    VisualizationOscFpsMode.Fps60 -> 60
                                    VisualizationOscFpsMode.NativeRefresh -> 0
                                }
                                projectMTargetFps = fps
                                SiliconVisNativeBridge.nativeProjectMSetFps(fps)
                            } catch (_: Throwable) {}
                        }
                    } else if (frame.mode != 100 && projectMAttached) {
                        try {
                            SiliconVisNativeBridge.nativeDetachProjectM(visHandle)
                        } catch (_: Throwable) {}
                        projectMAttached = false
                    }

                    if (frame.mode == 100) {
                        if (!frame.isPlaying) {
                            projectMSawStopped = true
                            projectMStoppedTrackEmpty = frame.trackKey == null
                        } else if (projectMSawStopped && projectMAttached) {
                            projectMSawStopped = false
                            val wasStoppedEmpty = projectMStoppedTrackEmpty
                            projectMStoppedTrackEmpty = false
                            if (wasStoppedEmpty) {
                                if (prefs.getBoolean(AppPreferenceKeys.VISUALIZATION_PROJECTM_RANDOM_START, true)) {
                                    val presetKeys = try {
                                        DesktopProjectMPresetSets.indexedPresetKeys(prefs).first
                                    } catch (_: Throwable) {
                                        emptyList<String>()
                                    }
                                    if (presetKeys.isNotEmpty()) {
                                        try { SiliconVisNativeBridge.nativeClearProjectMLastPreset() } catch (_: Throwable) {}
                                        SiliconVisNativeBridge.nativeProjectMLoadPreset(presetKeys.random(), true)
                                    }
                                }
                            }
                        }
                    }

                    applyVisualizationConfig(SiliconVisConfigSink, visHandle, frame)

                    if (frame.mode == 4) {
                        val overlayKey = "scope_" + frame.textFont.storageValue
                        if (overlayKey != lastScopeFontKey) {
                            lastScopeFontKey = overlayKey
                            try {
                                val uploadData = DesktopGlFontAtlas.createAtlasUploadData(
                                    fontName = Font.SANS_SERIF,
                                    fontResourcePath = scopeFontResourcePath(frame.textFont),
                                    baseFontSizePx = 32f
                                )
                                SiliconVisNativeBridge.nativeSetFontAtlas(
                                    handle = visHandle,
                                    byteBuffer = uploadData.pixelBuffer,
                                    width = uploadData.width,
                                    height = uploadData.height,
                                    baseFontSizePx = uploadData.baseFontSizePx,
                                    lineHeightPx = uploadData.lineHeightPx,
                                    glyphBuffer = uploadData.glyphBuffer,
                                    glyphCount = uploadData.glyphCount
                                )
                            } catch (_: Throwable) {}
                        }
                        if (scopeTextSetters.handle != visHandle) {
                            scopeTextSetters.handle = visHandle
                            scopeTextPusher.reset()
                        }
                        scopeTextPusher.pushText(
                            enabled = frame.channelScopeTextEnabled,
                            fields = ChannelScopeTextFields(
                                showChannel = frame.showChannel,
                                showNote = frame.showNote,
                                showVolume = frame.showVolume,
                                showEffectPrimary = frame.showEffectPrimary,
                                showEffectSecondary = frame.showEffectSecondary,
                                showChip = frame.showChip,
                                showInstrument = frame.showInstrument,
                                showSample = frame.showSample,
                                noteFormat = frame.noteFormat,
                                volumeFormat = frame.volumeFormat
                            ),
                            channelNamesByIndex = frame.chipNamesByChannelIndex,
                            instrumentNamesByIndex = frame.instrumentNamesByIndex,
                            sampleNamesByIndex = frame.sampleNamesByIndex
                        )
                        val nowNs = System.nanoTime()
                        if (frame.channelScopeTextEnabled && textCaps != 0 && nowNs - lastScopePollNs >= 20_000_000L) {
                            lastScopePollNs = nowNs
                            val raw = runCatching { NativeBridge.getChannelScopeTextState(64) }.getOrDefault(IntArray(0))
                            // Empty polls keep the previous rows so the labels stop blinking.
                            if (raw.isNotEmpty()) scopeTextStates = raw
                        }
                        if (scopeTextStates.isNotEmpty()) scopeTextPusher.pushStates(scopeTextStates)
                    }
                }

                var transitionOffsetX = 0f
                var transitionAlpha = 0f
                if (frame?.mode == 4 && frame.channelScopeTrackTransition != 0) {
                    if (transitionActive) {
                        val p = ((System.nanoTime() - transitionStartNs) / 750_000_000f).coerceIn(0f, 1f)
                        if (p >= 1f) {
                            transitionActive = false
                            capturedSerial = dataSerial
                            if (visHandle != 0L) {
                                try {
                                    SiliconVisNativeBridge.nativeReleaseTransitionSnapshot(visHandle)
                                } catch (_: Throwable) {}
                            }
                        } else {
                            val eased = p * p * (3f - 2f * p)
                            transitionOffsetX = if (frame.channelScopeTrackTransition == 1) {
                                -eased * w.toFloat()
                            } else {
                                0f
                            }
                            transitionAlpha = 1f - eased
                        }
                    } else if (transitionPending) {
                        transitionOffsetX = 0f
                        transitionAlpha = 1f
                    } else {
                        if (frameTrackKey != null) {
                            capturedSerial = dataSerial
                            scopeSceneHasLiveData = dataChannelsAlive
                        }
                    }
                } else if (transitionActive || transitionPending) {
                    transitionActive = false
                    transitionPending = false
                    capturedSerial = dataSerial
                    if (visHandle != 0L) {
                        try {
                            SiliconVisNativeBridge.nativeReleaseTransitionSnapshot(visHandle)
                        } catch (_: Throwable) {}
                    }
                }

                directBuffer.clear()
                val ok = if (vulkanActive) {
                    SiliconVisNativeBridge.nativeSetTransition(visHandle, transitionOffsetX, transitionAlpha)
                    SiliconVisNativeBridge.nativeRenderVulkan(visHandle)
                    SiliconVisNativeBridge.nativeReadbackVulkan(visHandle, directBuffer)
                } else if (hostHandle != 0L) {
                    SiliconVisNativeBridge.nativeSetTransition(
                        visHandle,
                        transitionOffsetX,
                        transitionAlpha
                    )
                    DesktopGlSurface.nativeRenderFrame(
                        hostHandle,
                        visHandle,
                        w,
                        h,
                        density,
                        directBuffer,
                        true,
                        false
                    )
                } else {
                    false
                }
                if (ok) {
                    hasRenderedAtLeastOneFrame = true
                }

                val target = skiaBitmaps[backSlot]
                val ready = composeBitmaps[backSlot]
                if (ok && pixelByteArray != null && target != null && ready != null) {
                    directBuffer.position(0)
                    directBuffer.get(pixelByteArray)
                    val info = ImageInfo(
                        ColorInfo(
                            ColorType.RGBA_8888,
                            ColorAlphaType.PREMUL,
                            ColorSpace.sRGB
                        ),
                        w,
                        h
                    )
                    // The raster owns fresh native pixels per frame; copy into
                    // the reused slot bitmap and release synchronously so
                    // nothing waits on GC cleaners (that lag ballooned RSS
                    // into the gigabytes at 60 fps).
                    Image.makeRaster(info, pixelByteArray, w * 4).use { raster ->
                        raster.readPixels(target)
                    }
                    backSlot = backSlot xor 1
                    onFrameAvailable(ready)
                }

                val frameElapsedNs = System.nanoTime() - frameStartNs
                val targetFrameTimeNs = if (frame?.mode == 100 && projectMTargetFps > 0) {
                    1_000_000_000L / projectMTargetFps
                } else {
                    displayFrameTimeNs
                }
                val sleepNs = targetFrameTimeNs - frameElapsedNs
                if (sleepNs > 1_000_000L) {
                    try {
                        sleep(sleepNs / 1_000_000L, (sleepNs % 1_000_000L).toInt())
                    } catch (_: InterruptedException) {
                        if (!running) break
                    }
                }

                val renderMs = (frameElapsedNs / 1_000_000L).toInt().coerceAtLeast(0)
                fpsFrameCount++
                val nowNs = System.nanoTime()
                if (nowNs - fpsTimerNs >= 1_000_000_000L) {
                    val elapsedSec = (nowNs - fpsTimerNs).toDouble() / 1_000_000_000.0
                    latestDrawFps = if (elapsedSec > 0.0) ((fpsFrameCount.toDouble() / elapsedSec).toInt().coerceAtLeast(0)) else fpsFrameCount
                    fpsFrameCount = 0
                    fpsTimerNs = nowNs
                }
                if (nowNs - lastHudPublishNs >= 350_000_000L) {
                    onFrameStats?.invoke(latestDrawFps, renderMs)
                    lastHudPublishNs = nowNs
                }
                lastFrameTimeNs = nowNs
            }
        } finally {
            if (projectMAttached) {
                try {
                    SiliconVisNativeBridge.nativeDetachProjectM(visHandle)
                } catch (_: Throwable) {}
            }
            if (vulkanActive) {
                try {
                    SiliconVisNativeBridge.nativeReleaseTransitionSnapshot(visHandle)
                } catch (_: Throwable) {}
                try {
                    SiliconVisNativeBridge.nativeReleaseVulkan(visHandle)
                } catch (_: Throwable) {}
                vulkanActive = false
            }
            if (hostHandle != 0L) {
                DesktopGlSurface.nativeDestroy(hostHandle, visHandle)
                hostHandle = 0L
            }
            SiliconVisNativeBridge.nativeDestroy(visHandle)
        }
    }
}

@Composable
fun SiliconNativeGlDesktopVisualization(
    frame: SiliconNativeGlFrame,
    modifier: Modifier = Modifier,
    onFrameStats: ((fps: Int, frameMs: Int) -> Unit)? = null
) {
    val prefs = LocalAppPreferences.current
    val density = LocalDensity.current.density
    var surfaceSize by remember { mutableStateOf(IntSize.Zero) }
    var renderedBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    // The thread hands back reused bitmap instances, which never compare as
    // changed on their own; the tick forces a redraw of their new pixels.
    var frameTick by remember { mutableIntStateOf(0) }
    val currentOnFrameStats by rememberUpdatedState(onFrameStats)

    val renderThread = remember(prefs) {
        SiliconNativeDesktopRenderThread(
            prefs = prefs,
            density = density,
            onFrameAvailable = { bmp ->
                renderedBitmap = bmp
                frameTick++
            },
            onFrameStats = { fps, frameMs -> currentOnFrameStats?.invoke(fps, frameMs) }
        ).also { it.start() }
    }

    DisposableEffect(renderThread) {
        onDispose {
            renderThread.requestStop()
        }
    }

    LaunchedEffect(frame, surfaceSize) {
        renderThread.updateSize(surfaceSize.width, surfaceSize.height)
        renderThread.updateFrame(frame)
    }

    // The window's monitor is the only vsync that matters, and Compose already
    // ticks on it: derive the pace from real frame intervals, on any backend.
    var displayHz by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        val deltas = ArrayDeque<Long>(256)
        var lastNs = 0L
        var sinceReport = 0
        while (true) {
            withFrameNanos { nowNs ->
                if (lastNs != 0L) {
                    deltas.addLast(nowNs - lastNs)
                    if (deltas.size > 240) deltas.removeFirst()
                    if (++sinceReport >= 60 && deltas.size >= 60) {
                        sinceReport = 0
                        val sorted = deltas.sorted()
                        val hz = (1_000_000_000.0 / sorted[sorted.size / 2]).roundToInt().coerceIn(30, 240)
                        if (hz != displayHz) {
                            displayHz = hz
                        }
                    }
                }
                lastNs = nowNs
            }
        }
    }
    LaunchedEffect(displayHz) {
        renderThread.updateDisplayHz(displayHz)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { surfaceSize = it }
    ) {
        val bmp = renderedBitmap
        if (bmp != null) {
            key(frameTick) {
                Image(
                    bitmap = bmp,
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}
