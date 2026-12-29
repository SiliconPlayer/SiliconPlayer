package com.flopster101.siliconplayer.ui.xml.visualization

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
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
import com.flopster101.siliconplayer.ui.visualization.channel.loadChannelScopeNameMaps
import com.flopster101.siliconplayer.ui.visualization.deriveArtworkVisualizationColor
import com.flopster101.siliconplayer.ui.visualization.extractArtworkAccentColor
import com.flopster101.siliconplayer.ui.visualization.gl.AndroidNativeGlFramePayload
import com.flopster101.siliconplayer.ui.visualization.gl.SiliconNativeGlFrame
import com.flopster101.siliconplayer.ui.visualization.gl.SiliconVisNativeBridge
import com.flopster101.siliconplayer.ui.visualization.gl.XmlVisualizerNativeHost
import com.flopster101.siliconplayer.ui.visualization.gl.toSiliconNativeGlFrame
import com.google.android.material.color.MaterialColors
import java.util.Locale
import kotlin.math.roundToInt

/**
 * XML-side visualizer slot renderer. Reuses the shared preference snapshot and
 * the native GL/Vulkan surface views from the Compose player so both shells
 * render the same scene.
 */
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
        val cornerRadiusPx: Float = 0f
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
            teardown()
            lastInput = input
            return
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
        val snapshot = runCatching {
            VisualizationConfigSnapshot.fromPrefs(
                mode = resolvedMode,
                prefs = prefs,
                density = density,
                lineDensity = lineDensity,
                theme = theme,
                artworkAccentArgb = cachedArtworkAccent,
                artworkVisualizationColorArgb = cachedArtworkVizColor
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
        val names = if (resolvedMode == VisualizationMode.ChannelScope) {
            runCatching {
                loadChannelScopeNameMaps(
                    pluginNameForCoreName(input.decoderName),
                    AndroidChannelScopeNameSource
                )
            }.getOrNull()
        } else null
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
        )
        val cornerRadiusPx = input.cornerRadiusPx

        val resolvedBackend = resolveEffectiveBackend(backend)
        val needsMount = host == null ||
            mountedBackend != backend ||
            mountedMode != resolvedMode
        if (needsMount) {
            teardown()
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
        syncDebugOverlay()
        lastFrame = frame
        lastSnapshot = snapshot
        lastInput = input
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

    private fun teardown() {
        stopScopeCadencePolling()
        mainHandler.removeCallbacks(refreshDebugTextRunnable)
        debugRefreshPosted = false
        debugDrawFps = 0
        debugDrawFrameMs = 0
        debugVulkanDeviceLine = null
        debugScopeCadenceLine = null
        debugOverlayView = null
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
            surfaceBrightArgb = bright
        )
    }

    private fun blend(from: Int, to: Int, fraction: Float): Int {
        return ColorUtils.blendARGB(from, to, fraction.coerceIn(0f, 1f))
    }
}
