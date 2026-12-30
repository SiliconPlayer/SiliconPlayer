package com.flopster101.siliconplayer.ui.xml.visualization

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import androidx.core.widget.TextViewCompat
import com.flopster101.siliconplayer.AppDefaults
import com.flopster101.siliconplayer.AppPreferenceKeys
import com.flopster101.siliconplayer.DecoderNames
import com.flopster101.siliconplayer.NativeBridge
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.ui.screens.StarfieldPrefsSupport
import com.flopster101.siliconplayer.VisualizationMode
import com.flopster101.siliconplayer.VisualizationRenderBackend
import com.flopster101.siliconplayer.isVisualizationModeSupported
import com.flopster101.siliconplayer.pluginNameForCoreName
import com.flopster101.siliconplayer.platform.AndroidAppPreferences
import com.flopster101.siliconplayer.platform.corePreferences
import com.flopster101.siliconplayer.supportsProjectM
import com.flopster101.siliconplayer.supportsVulkanRendering
import com.flopster101.siliconplayer.ui.screens.ChannelScopePrefsSupport
import com.flopster101.siliconplayer.ui.visualization.AndroidChannelScopeNameSource
import com.flopster101.siliconplayer.ui.visualization.VisualizationConfigSnapshot
import com.flopster101.siliconplayer.ui.visualization.VisualizationExportTheme
import com.flopster101.siliconplayer.ui.visualization.basic.BARS_FREQUENCY_MID_SHIFT_BIAS
import com.flopster101.siliconplayer.ui.visualization.basic.computeBarsFrequencyGuideTicks
import com.flopster101.siliconplayer.ui.visualization.basic.formatBarsFrequencyLabel
import com.flopster101.siliconplayer.ui.visualization.channel.ChannelScopeNameMaps
import com.flopster101.siliconplayer.ui.visualization.channel.loadChannelScopeNameMaps
import com.flopster101.siliconplayer.ui.visualization.channel.loadChannelScopeNameMapsWhenReady
import com.flopster101.siliconplayer.ui.visualization.deriveArtworkVisualizationColor
import com.flopster101.siliconplayer.ui.visualization.extractArtworkAccentColor
import com.flopster101.siliconplayer.ui.visualization.gl.AndroidNativeGlFramePayload
import com.flopster101.siliconplayer.ui.visualization.gl.SiliconNativeGlFrame
import com.flopster101.siliconplayer.ui.visualization.gl.SiliconVisNativeBridge
import com.flopster101.siliconplayer.ui.visualization.gl.XmlVisualizerNativeHost
import com.flopster101.siliconplayer.ui.visualization.gl.toSiliconNativeGlFrame
import com.flopster101.siliconplayer.ui.xml.common.PlayerAnimations
import com.google.android.material.color.MaterialColors
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class VisualizerXmlRenderer(
    private val context: Context,
    private val slot: FrameLayout,
    private val useTextureBackends: Boolean = false
) {
    data class Input(
        val mode: VisualizationMode,
        val decoderName: String?,
        val isPlaying: Boolean,
        val trackKey: String?,
        val artwork: Bitmap?,
        val placeholderIconRes: Int,
        val fallbackMode: VisualizationMode = VisualizationMode.Bars,
        val cornerRadiusPx: Float = 0f,
        val sampleRateHz: Int = 0,
        val channelCount: Int = 0
    )

    private var host: XmlVisualizerNativeHost? = null
    private var mountedBackend: VisualizationRenderBackend? = null
    private var effectiveBackend: VisualizationRenderBackend? = null
    private var mountedMode: VisualizationMode = VisualizationMode.Off
    private var paused = false
    private var lastFrame: SiliconNativeGlFrame? = null
    private var lastInput: Input? = null
    private var lastSnapshot: VisualizationConfigSnapshot? = null
    private var cachedArtworkBitmap: Bitmap? = null
    private var cachedArtworkAccent: Int? = null
    private var cachedArtworkVizColor: Int? = null

    private val nameLoadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var nameLoadJob: Job? = null
    private var cachedNamesKey: Pair<String?, String?>? = null
    private var cachedNameMaps: ChannelScopeNameMaps? = null

    private var barsGuideView: BarsFrequencyGridLabelView? = null

    private var fadeAnimator: ValueAnimator? = null
    private var pendingOffTeardown = false
    private var offTeardownGeneration = 0L
    private var currentVisualAlpha = 1f
    private var visualAlphaTarget = 1f
    private var starfieldPlaybackActive = true
    private var lastCornerRadiusPx = 0f
    private val starfieldPauseDelayRunnable = Runnable {
        if (mountedMode == VisualizationMode.Starfield && lastInput?.isPlaying == false) {
            starfieldPlaybackActive = false
            animateVisualAlphaTo(0f, 450L)
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var debugOverlayView: TextView? = null
    private var showDebugOverlay = false
    @Volatile private var debugDrawFps = 0
    @Volatile private var debugDrawFrameMs = 0
    @Volatile private var debugRefreshPosted = false
    private var debugVulkanDeviceLine: String? = null
    private var debugScopeCadenceLine: String? = null
    private var scopeCadenceRunning = false

    private val refreshDebugTextRunnable = Runnable {
        debugRefreshPosted = false
        updateDebugOverlayText()
    }
    private val scopeCadenceRunnable = object : Runnable {
        override fun run() {
            if (!showDebugOverlay || paused || mountedMode != VisualizationMode.ChannelScope) {
                scopeCadenceRunning = false
                debugScopeCadenceLine = null
                return
            }
            val rates = runCatching { NativeBridge.getChannelScopeCadence() }.getOrNull()
            debugScopeCadenceLine = if (rates != null && rates.size >= 5) {
                "Scope: ${rates[0]} draws/s, ${rates[1]} updates/s, " +
                    "${rates[2]}% stale, ${rates[3]}% static, ${rates[4]} rewinds/s"
            } else {
                null
            }
            updateDebugOverlayText()
            mainHandler.postDelayed(this, 350L)
        }
    }

    private val prefs: AndroidAppPreferences by lazy {
        AndroidAppPreferences(
            context.applicationContext.corePreferences(
                AppPreferenceKeys.PREFS_NAME,
                Context.MODE_PRIVATE
            )
        )
    }

    fun update(input: Input) {
        val resolvedMode = resolveMode(input)
        if (resolvedMode == VisualizationMode.Off) {
            lastInput = input
            if (host?.view is TextureView) {
                if (!pendingOffTeardown) {
                    pendingOffTeardown = true
                    val generation = ++offTeardownGeneration
                    slot.animate().cancel()
                    slot.animate()
                        .alpha(0f)
                        .setDuration(OFF_FADE_MS)
                        .setInterpolator(PlayerAnimations.LINEAR_OUT_SLOW_IN)
                        .withEndAction {
                            if (!pendingOffTeardown || generation != offTeardownGeneration) {
                                return@withEndAction
                            }
                            pendingOffTeardown = false
                            slot.alpha = 1f
                            teardown()
                        }
                        .start()
                }
            } else {
                teardown()
            }
            return
        }
        if (pendingOffTeardown) {
            pendingOffTeardown = false
            offTeardownGeneration += 1
            slot.animate().cancel()
            slot.alpha = 1f
            teardown()
        }
        val density = context.resources.displayMetrics.density
        val lineDensity = density.coerceIn(
            AppDefaults.Visualization.tracePixelsPerDpMin,
            AppDefaults.Visualization.tracePixelsPerDpMax
        )
        val artworkChanged = cachedArtworkBitmap !== input.artwork
        if (artworkChanged) {
            cachedArtworkBitmap = input.artwork
            val image = input.artwork
                ?.takeIf { !it.isRecycled }
                ?.asImageBitmap()
            cachedArtworkAccent = runCatching { extractArtworkAccentColor(image)?.toArgb() }.getOrNull()
            cachedArtworkVizColor = runCatching { deriveArtworkVisualizationColor(image)?.toArgb() }.getOrNull()
        }
        val theme = resolveTheme()
        val scopePrefs = ChannelScopePrefsSupport.from(prefs)
        val channelCount = input.channelCount.takeIf { it > 0 }
            ?: runCatching { NativeBridge.getVisualizationChannelCount() }.getOrDefault(2).coerceAtLeast(1)
        val snapshot = runCatching {
            VisualizationConfigSnapshot.fromPrefs(
                mode = resolvedMode,
                prefs = prefs,
                density = density,
                lineDensity = lineDensity,
                theme = theme,
                artworkAccentArgb = cachedArtworkAccent,
                artworkVisualizationColorArgb = cachedArtworkVizColor,
                channelCount = channelCount
            )
        }.getOrNull() ?: return

        val backend = resolveBackend(resolvedMode).let { chosen ->
            if (useTextureBackends) when (chosen) {
                VisualizationRenderBackend.VulkanSurface -> VisualizationRenderBackend.VulkanTexture
                VisualizationRenderBackend.OpenGlSurface -> VisualizationRenderBackend.OpenGlTexture
                else -> chosen
            } else chosen
        }
        val iconType = when (input.placeholderIconRes) {
            R.drawable.ic_placeholder_tracker_chip -> 2
            R.drawable.ic_placeholder_gamepad -> 3
            else -> 1
        }
        val namesKey = if (resolvedMode == VisualizationMode.ChannelScope) {
            input.trackKey to input.decoderName
        } else null
        if (namesKey != cachedNamesKey) {
            nameLoadJob?.cancel()
            nameLoadJob = null
            cachedNamesKey = namesKey
            cachedNameMaps = null
            if (namesKey != null) {
                val decoderName = input.decoderName
                val pluginName = pluginNameForCoreName(decoderName)
                nameLoadJob = nameLoadScope.launch {
                    loadChannelScopeNameMapsWhenReady(pluginName, AndroidChannelScopeNameSource)?.let { maps ->
                        withContext(Dispatchers.Main) {
                            if (cachedNamesKey == namesKey) {
                                cachedNameMaps = maps
                                applyCachedNameMapsToFrame()
                            }
                        }
                    }
                    if (decoderName.equals(DecoderNames.FLUID_SYNTH, ignoreCase = true)) {
                        while (isActive) {
                            delay(500L)
                            val maps = loadChannelScopeNameMaps(pluginName, AndroidChannelScopeNameSource)
                            withContext(Dispatchers.Main) {
                                if (cachedNamesKey == namesKey &&
                                    maps.chipNamesByChannelIndex != cachedNameMaps?.chipNamesByChannelIndex
                                ) {
                                    cachedNameMaps = maps
                                    applyCachedNameMapsToFrame()
                                }
                            }
                        }
                    }
                }
            }
        }
        val names = cachedNameMaps
        val modeChanged = mountedMode != resolvedMode
        val needsMount = host == null ||
            mountedBackend != backend ||
            modeChanged
        if (needsMount) {
            mainHandler.removeCallbacks(starfieldPauseDelayRunnable)
            fadeAnimator?.cancel()
            fadeAnimator = null
            starfieldPlaybackActive = input.isPlaying
            val initialAlpha = when (resolvedMode) {
                VisualizationMode.Bars,
                VisualizationMode.Oscilloscope,
                VisualizationMode.VuMeters,
                VisualizationMode.Starfield -> if (input.isPlaying) 1f else 0f
                else -> 1f
            }
            currentVisualAlpha = initialAlpha
            visualAlphaTarget = initialAlpha
        } else {
            syncFadeState(resolvedMode, input.isPlaying)
        }
        val effectiveMonochrome = if (resolvedMode == VisualizationMode.Starfield) {
            snapshot.monochromeBackdrop && starfieldPlaybackActive
        } else {
            snapshot.monochromeBackdrop
        }
        val frame = snapshot.toSiliconNativeGlFrame(
            trackKey = input.trackKey,
            isPlaying = input.isPlaying,
            placeholderIconType = iconType,
            payload = AndroidNativeGlFramePayload(
                artworkBitmap = input.artwork?.takeIf { !it.isRecycled },
                placeholderIconResId = input.placeholderIconRes
            ),
            channelScopePrefs = scopePrefs,
            decoderName = input.decoderName,
            instrumentNamesByIndex = names?.instrumentNamesByIndex ?: emptyMap(),
            sampleNamesByIndex = names?.sampleNamesByIndex ?: emptyMap(),
            chipNamesByChannelIndex = names?.chipNamesByChannelIndex ?: emptyMap()
        ).copy(
            visualAlpha = currentVisualAlpha,
            monochromeBackdrop = effectiveMonochrome
        )
        val cornerRadiusPx = input.cornerRadiusPx
        lastCornerRadiusPx = cornerRadiusPx

        val resolvedBackend = resolveEffectiveBackend(backend)
        if (needsMount) {
            val savedNamesKey = cachedNamesKey
            val savedNameMaps = cachedNameMaps
            val savedNameJob = nameLoadJob
            val savedAlpha = currentVisualAlpha
            val savedTarget = visualAlphaTarget
            val savedStarfieldActive = starfieldPlaybackActive
            teardown(clearNames = false)
            cachedNamesKey = savedNamesKey
            cachedNameMaps = savedNameMaps
            nameLoadJob = savedNameJob
            currentVisualAlpha = savedAlpha
            visualAlphaTarget = savedTarget
            starfieldPlaybackActive = savedStarfieldActive
            debugDrawFps = 0
            debugDrawFrameMs = 0
            debugScopeCadenceLine = null
            debugVulkanDeviceLine = if (resolvedBackend == VisualizationRenderBackend.VulkanSurface) {
                runCatching {
                    val name = SiliconVisNativeBridge.nativeVulkanGetDeviceName()
                    val tier = SiliconVisNativeBridge.nativeVulkanGetTier()
                    if (name.isNullOrBlank()) null else "$name (T$tier)"
                }.getOrNull()
            } else null
            val newHost = runCatching {
                XmlVisualizerNativeHost.create(
                    context = context,
                    backend = backend,
                    density = density,
                    cornerRadiusPx = cornerRadiusPx,
                    frame = frame,
                    onFrameStats = { fps, frameMs ->
                        debugDrawFps = fps.coerceAtLeast(0)
                        debugDrawFrameMs = frameMs.coerceAtLeast(0)
                        if (showDebugOverlay && !debugRefreshPosted) {
                            debugRefreshPosted = true
                            mainHandler.post(refreshDebugTextRunnable)
                        }
                    }
                )
            }.getOrNull() ?: return
            host = newHost
            mountedBackend = backend
            effectiveBackend = resolvedBackend
            mountedMode = resolvedMode
            slot.removeAllViews()
            val parent = newHost.view.parent as? ViewGroup
            parent?.removeView(newHost.view)
            newHost.view.layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            slot.addView(newHost.view)
            newHost.view.visibility = View.VISIBLE
            if (paused) newHost.setLifecyclePaused(true)
        } else if (lastFrame != frame) {
            host?.updateFrame(frame, cornerRadiusPx)
        }
        syncBarsFrequencyGuideOverlay(resolvedMode, snapshot, input.sampleRateHz)
        syncDebugOverlay()
        lastFrame = frame
        lastSnapshot = snapshot
        lastInput = input
    }

    private fun applyCachedNameMapsToFrame() {
        val current = lastFrame ?: return
        val names = cachedNameMaps ?: return
        val updated = current.copy(
            instrumentNamesByIndex = names.instrumentNamesByIndex,
            sampleNamesByIndex = names.sampleNamesByIndex,
            chipNamesByChannelIndex = names.chipNamesByChannelIndex
        )
        if (updated != current) {
            lastFrame = updated
            host?.updateFrame(updated, lastCornerRadiusPx)
        }
    }

    private fun syncFadeState(mode: VisualizationMode, isPlaying: Boolean) {
        when (mode) {
            VisualizationMode.Bars,
            VisualizationMode.Oscilloscope,
            VisualizationMode.VuMeters -> {
                mainHandler.removeCallbacks(starfieldPauseDelayRunnable)
                animateVisualAlphaTo(if (isPlaying) 1f else 0f, 220L)
            }
            VisualizationMode.Starfield -> {
                if (isPlaying) {
                    mainHandler.removeCallbacks(starfieldPauseDelayRunnable)
                    starfieldPlaybackActive = true
                    animateVisualAlphaTo(1f, 450L)
                } else if (starfieldPlaybackActive) {
                    mainHandler.removeCallbacks(starfieldPauseDelayRunnable)
                    mainHandler.postDelayed(starfieldPauseDelayRunnable, 700L)
                }
            }
            else -> {
                mainHandler.removeCallbacks(starfieldPauseDelayRunnable)
                fadeAnimator?.cancel()
                fadeAnimator = null
                currentVisualAlpha = 1f
                visualAlphaTarget = 1f
            }
        }
    }

    private fun animateVisualAlphaTo(target: Float, durationMs: Long) {
        if (visualAlphaTarget == target && fadeAnimator?.isRunning == true) return
        visualAlphaTarget = target
        if (currentVisualAlpha == target) {
            fadeAnimator?.cancel()
            fadeAnimator = null
            return
        }
        fadeAnimator?.cancel()
        val start = currentVisualAlpha
        fadeAnimator = ValueAnimator.ofFloat(start, target).apply {
            duration = durationMs
            addUpdateListener { anim ->
                val alpha = anim.animatedValue as Float
                currentVisualAlpha = alpha
                val frame = lastFrame ?: return@addUpdateListener
                val snapshot = lastSnapshot
                val monochrome = if (mountedMode == VisualizationMode.Starfield && snapshot != null) {
                    snapshot.monochromeBackdrop && starfieldPlaybackActive
                } else {
                    frame.monochromeBackdrop
                }
                val updated = frame.copy(visualAlpha = alpha, monochromeBackdrop = monochrome)
                lastFrame = updated
                host?.updateFrame(updated, lastCornerRadiusPx)
            }
            start()
        }
    }

    private fun syncBarsFrequencyGuideOverlay(
        mode: VisualizationMode,
        snapshot: VisualizationConfigSnapshot,
        sampleRateInput: Int
    ) {
        val visible = mode == VisualizationMode.Bars && snapshot.barShowFrequencyGuide
        if (!visible) {
            barsGuideView?.isVisible = false
            return
        }
        val sr = sampleRateInput.takeIf { it > 0 }
            ?: runCatching { NativeBridge.getTrackSampleRate() }.getOrDefault(44_100)
        val view = barsGuideView ?: BarsFrequencyGridLabelView(context).also { v ->
            barsGuideView = v
            slot.addView(
                v,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
        }
        if (view.parent !== slot) {
            (view.parent as? ViewGroup)?.removeView(view)
            slot.addView(view)
        }
        view.update(sr, snapshot.barStartColorArgb)
        view.isVisible = true
        view.bringToFront()
    }

    fun setLifecyclePaused(paused: Boolean) {
        this.paused = paused
        host?.setLifecyclePaused(paused)
        syncScopeCadencePolling()
    }

    fun release() {
        teardown()
        lastInput = null
    }

    private fun teardown(clearNames: Boolean = true) {
        pendingOffTeardown = false
        offTeardownGeneration += 1
        slot.animate().cancel()
        slot.alpha = 1f
        stopScopeCadencePolling()
        mainHandler.removeCallbacks(refreshDebugTextRunnable)
        mainHandler.removeCallbacks(starfieldPauseDelayRunnable)
        fadeAnimator?.cancel()
        fadeAnimator = null
        if (clearNames) {
            nameLoadJob?.cancel()
            nameLoadJob = null
            cachedNamesKey = null
            cachedNameMaps = null
        }
        debugRefreshPosted = false
        debugDrawFps = 0
        debugDrawFrameMs = 0
        debugVulkanDeviceLine = null
        debugScopeCadenceLine = null
        debugOverlayView = null
        barsGuideView = null
        host?.shutdown()
        host = null
        mountedBackend = null
        effectiveBackend = null
        mountedMode = VisualizationMode.Off
        lastFrame = null
        lastSnapshot = null
        slot.removeAllViews()
    }

    private fun resolveEffectiveBackend(backend: VisualizationRenderBackend): VisualizationRenderBackend {
        val supportsVulkan = runCatching { supportsVulkanRendering() }.getOrDefault(false)
        return when (backend) {
            VisualizationRenderBackend.VulkanSurface ->
                if (supportsVulkan) VisualizationRenderBackend.VulkanSurface else VisualizationRenderBackend.OpenGlSurface
            VisualizationRenderBackend.VulkanTexture ->
                if (supportsVulkan) VisualizationRenderBackend.VulkanTexture else VisualizationRenderBackend.OpenGlTexture
            VisualizationRenderBackend.Compose -> VisualizationRenderBackend.OpenGlSurface
            else -> backend
        }
    }

    private fun syncDebugOverlay() {
        val enabled = prefs.getBoolean(
            AppPreferenceKeys.VISUALIZATION_SHOW_DEBUG_INFO,
            AppDefaults.Visualization.showDebugInfo
        )
        showDebugOverlay = enabled && mountedMode != VisualizationMode.Off
        if (!showDebugOverlay) {
            debugOverlayView?.isVisible = false
            stopScopeCadencePolling()
            return
        }
        val overlay = debugOverlayView ?: createDebugOverlayView().also { view ->
            debugOverlayView = view
            slot.addView(view)
        }
        if (overlay.parent !== slot) {
            (overlay.parent as? ViewGroup)?.removeView(overlay)
            slot.addView(overlay)
        }
        overlay.isVisible = true
        overlay.bringToFront()
        syncScopeCadencePolling()
        updateDebugOverlayText()
    }

    private fun createDebugOverlayView(): TextView {
        val density = context.resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).roundToInt()
        return TextView(context).apply {
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelSmall)
            setTextColor(0xC7FFFFFF.toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 10f * density
                setColor(0x38000000)
            }
            setPadding(dp(8), dp(5), dp(8), dp(5))
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.START
            ).apply {
                marginStart = dp(10)
                topMargin = dp(10)
            }
        }
    }

    private fun updateDebugOverlayText() {
        val overlay = debugOverlayView ?: return
        if (!showDebugOverlay) return
        val backend = effectiveBackend ?: return
        val fps = debugDrawFps
        val frameMs = debugDrawFrameMs
        val interval = if (fps > 0) String.format(Locale.US, "%.2f", 1000f / fps) else "—"
        overlay.text = buildList {
            add("Mode: ${mountedMode.label}")
            add("Backend: ${backend.label}")
            add("Draw: $fps fps")
            add("Frame interval: $interval ms")
            add("Render call: $frameMs ms")
            if (backend == VisualizationRenderBackend.VulkanSurface) {
                add(debugVulkanDeviceLine ?: "unknown device")
            }
            debugScopeCadenceLine?.takeIf { it.isNotBlank() }?.let(::add)
        }.joinToString("\n")
    }

    private fun syncScopeCadencePolling() {
        val shouldPoll = showDebugOverlay && !paused && mountedMode == VisualizationMode.ChannelScope
        if (shouldPoll && !scopeCadenceRunning) {
            scopeCadenceRunning = true
            mainHandler.post(scopeCadenceRunnable)
        } else if (!shouldPoll) {
            stopScopeCadencePolling()
        }
    }

    private fun stopScopeCadencePolling() {
        scopeCadenceRunning = false
        mainHandler.removeCallbacks(scopeCadenceRunnable)
    }

    private fun resolveMode(input: Input): VisualizationMode {
        val mode = input.mode
        if (mode == VisualizationMode.Off) return VisualizationMode.Off
        val supported = when (mode) {
            VisualizationMode.ChannelScope ->
                isVisualizationModeSupported(mode, input.decoderName)
            VisualizationMode.ProjectM -> runCatching { supportsProjectM() }.getOrDefault(false)
            else -> true
        }
        if (supported) return mode
        val fallback = input.fallbackMode
        return if (fallback != VisualizationMode.Off && fallback != mode &&
            isVisualizationModeSupported(fallback, input.decoderName)
        ) fallback else VisualizationMode.Bars
    }

    private fun resolveBackend(mode: VisualizationMode): VisualizationRenderBackend {
        val defaults = AppDefaults.Visualization
        val barsDefault = AppDefaults.Visualization.Bars.renderBackend
        val oscDefault = AppDefaults.Visualization.Oscilloscope.renderBackend
        val vuDefault = AppDefaults.Visualization.Vu.renderBackend
        val scopeDefault = AppDefaults.Visualization.ChannelScope.renderBackend
        val projectMDefault = AppDefaults.Visualization.ProjectM.renderBackend
        return when (mode) {
            VisualizationMode.Bars -> VisualizationRenderBackend.fromStorage(
                prefs.getString(
                    AppPreferenceKeys.VISUALIZATION_BAR_RENDER_BACKEND,
                    barsDefault.storageValue
                ),
                barsDefault
            )
            VisualizationMode.Oscilloscope -> VisualizationRenderBackend.fromStorage(
                prefs.getString(
                    AppPreferenceKeys.VISUALIZATION_OSC_RENDER_BACKEND,
                    oscDefault.storageValue
                ),
                oscDefault
            )
            VisualizationMode.VuMeters -> VisualizationRenderBackend.fromStorage(
                prefs.getString(
                    AppPreferenceKeys.VISUALIZATION_VU_RENDER_BACKEND,
                    vuDefault.storageValue
                ),
                vuDefault
            )
            VisualizationMode.ChannelScope -> VisualizationRenderBackend.fromStorage(
                prefs.getString(
                    AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_RENDER_BACKEND,
                    scopeDefault.storageValue
                ),
                scopeDefault
            )
            VisualizationMode.Starfield -> runCatching {
                StarfieldPrefsSupport.from(prefs).renderBackend
            }.getOrDefault(AppDefaults.Visualization.Starfield.renderBackend)
            VisualizationMode.ProjectM -> VisualizationRenderBackend.fromStorage(
                prefs.getString(
                    AppPreferenceKeys.VISUALIZATION_PROJECTM_RENDER_BACKEND,
                    projectMDefault.storageValue
                ),
                projectMDefault
            )
            VisualizationMode.Off -> barsDefault
        }
    }

    private fun resolveTheme(): VisualizationExportTheme {
        val primary = MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, 0)
        val tertiary = MaterialColors.getColor(context, com.google.android.material.R.attr.colorTertiary, primary)
        val surface = MaterialColors.getColor(
            context,
            com.google.android.material.R.attr.colorSurface,
            AndroidColor.BLACK
        )
        val surfaceVariant = MaterialColors.getColor(
            context,
            com.google.android.material.R.attr.colorSurfaceVariant,
            surface
        )
        val isLight = ColorUtils.calculateLuminance(surface) > 0.5
        val dim = if (isLight) {
            blend(surface, AndroidColor.BLACK, 0.16f)
        } else {
            blend(surface, AndroidColor.BLACK, 0.32f)
        }
        val bright = blend(surface, AndroidColor.WHITE, 0.34f)
        return VisualizationExportTheme(
            primaryArgb = primary,
            tertiaryArgb = tertiary,
            surfaceArgb = surface,
            isLight = isLight,
            surfaceDimArgb = dim,
            surfaceBrightArgb = bright,
            surfaceVariantArgb = surfaceVariant
        )
    }

    private fun blend(from: Int, to: Int, fraction: Float): Int {
        return ColorUtils.blendARGB(from, to, fraction.coerceIn(0f, 1f))
    }

    companion object {
        private const val OFF_FADE_MS = 300L
    }
}

private class BarsFrequencyGridLabelView(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val minGapPx = 3f * density
    private val labelPadPx = 2f * density
    private val labelTopPx = 3f * density
    private val labelRadiusPx = 4f * density
    private val baselineOffsetPx = 8f * density
    private val rowGapPx = 2f * density
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x4D000000
        style = Paint.Style.FILL
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 9f, resources.displayMetrics)
        style = Paint.Style.FILL
        setShadowLayer(2f, 0f, 1f, 0x7A000000)
    }
    private val rect = RectF()
    private var sampleRateHz = 44_100
    private var textColorArgb = AndroidColor.WHITE

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun update(sampleRateHz: Int, textColorArgb: Int) {
        val nextColor = ColorUtils.setAlphaComponent(textColorArgb, 235)
        if (this.sampleRateHz == sampleRateHz && this.textColorArgb == nextColor) return
        this.sampleRateHz = sampleRateHz
        this.textColorArgb = nextColor
        textPaint.color = nextColor
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val widthPx = width.toFloat().coerceAtLeast(1f)
        if (widthPx <= 1f) return
        val ticks = computeBarsFrequencyGuideTicks(
            sampleRateHz = sampleRateHz,
            sourceSize = 256,
            midShiftBias = BARS_FREQUENCY_MID_SHIFT_BIAS,
            minimumSpacingFraction = 0f
        )
        if (ticks.isEmpty()) return
        val rowCount = 2
        val lastRightByRow = FloatArray(rowCount) { Float.NEGATIVE_INFINITY }
        val boxHeight = baselineOffsetPx + labelPadPx
        for (tick in ticks) {
            val label = formatBarsFrequencyLabel(tick.frequencyHz)
            val textWidth = textPaint.measureText(label)
            if (textWidth <= 0f) continue
            val boxWidth = (textWidth + labelPadPx * 2f).coerceAtLeast(1f)
            val idealLeft = tick.xFraction * widthPx - boxWidth * 0.5f
            val maxLeft = (widthPx - boxWidth).coerceAtLeast(0f)
            val anchoredLeft = idealLeft.coerceIn(0f, maxLeft)
            var placed = false
            for (row in 0 until rowCount) {
                val left = max(anchoredLeft, lastRightByRow[row] + minGapPx).coerceAtMost(maxLeft)
                if (left < lastRightByRow[row] + minGapPx) continue
                lastRightByRow[row] = left + boxWidth
                val top = labelTopPx + row * (boxHeight + rowGapPx)
                rect.set(left, top, left + boxWidth, top + boxHeight)
                canvas.drawRoundRect(rect, labelRadiusPx, labelRadiusPx, bgPaint)
                canvas.drawText(label, left + labelPadPx, top + baselineOffsetPx, textPaint)
                placed = true
                break
            }
            if (!placed) return
        }
    }
}
