package com.flopster101.siliconplayer.desktop

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import com.flopster101.siliconplayer.AppDefaults
import com.flopster101.siliconplayer.AppPreferenceKeys
import com.flopster101.siliconplayer.NativeBridge
import com.flopster101.siliconplayer.VisualizationMode
import com.flopster101.siliconplayer.VisualizationOscFpsMode
import com.flopster101.siliconplayer.VisualizationProjectMResolutionMode
import com.flopster101.siliconplayer.platform.AppPreferences
import com.flopster101.siliconplayer.ui.visualization.OffscreenVisualizationBridge
import com.flopster101.siliconplayer.ui.visualization.VisualizationConfigSink
import com.flopster101.siliconplayer.ui.visualization.channel.ChannelScopeTextSetters
import com.flopster101.siliconplayer.ui.visualization.gl.DesktopChannelScopeTextSetters
import com.flopster101.siliconplayer.ui.visualization.gl.SiliconVisConfigSink
import com.flopster101.siliconplayer.ui.visualization.gl.SiliconVisNativeBridge
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal object DesktopOffscreenVisualizationBridge : OffscreenVisualizationBridge {
    override fun setVisualizationActive(
        mode: VisualizationMode,
        decoderName: String,
        active: Boolean
    ) {
        if (mode != VisualizationMode.ChannelScope) return
        NativeBridge.setCoreOption(
            com.flopster101.siliconplayer.pluginNameForCoreName(decoderName) ?: decoderName,
            "visualization.channel_scope_active",
            active.toString()
        )
        NativeBridge.setChannelScopeVisualizerActive(active)
    }

    override fun createVisualizer(): Long = SiliconVisNativeBridge.nativeCreate()

    override fun attachAudioEngine(visualizerHandle: Long) {
        NativeBridge.attachAudioEngineToVisualizer(visualizerHandle)
    }

    override fun configSink(): VisualizationConfigSink = SiliconVisConfigSink

    override fun uploadArtwork(visualizerHandle: Long, artwork: ImageBitmap?) {
        if (artwork == null) {
            SiliconVisNativeBridge.nativeClearArtwork(visualizerHandle)
            return
        }
        try {
            val pixels = artwork.toPixelMap()
            val buffer = ByteBuffer.allocateDirect(pixels.width * pixels.height * 4)
                .order(ByteOrder.nativeOrder())
            for (argb in pixels.buffer) {
                buffer.put((argb ushr 16 and 0xFF).toByte())
                buffer.put((argb ushr 8 and 0xFF).toByte())
                buffer.put((argb and 0xFF).toByte())
                buffer.put((argb ushr 24 and 0xFF).toByte())
            }
            buffer.flip()
            SiliconVisNativeBridge.nativeSetArtworkPixels(
                visualizerHandle, buffer, pixels.width, pixels.height
            )
        } catch (_: Throwable) {
            SiliconVisNativeBridge.nativeClearArtwork(visualizerHandle)
        }
    }

    override fun prepareVisualizationMode(
        visualizerHandle: Long,
        mode: VisualizationMode,
        prefs: AppPreferences
    ) {
        if (mode != VisualizationMode.ProjectM) return
        val enabledSets = DesktopProjectMPresetSets.enabledSets(prefs)
        if (enabledSets.isEmpty()) return
        val setIds = enabledSets.map { it.id }.toTypedArray()
        val setDirs = enabledSets.map { it.dir }.toTypedArray()
        val (presetKeys, _) = try {
            DesktopProjectMPresetSets.indexedPresetKeys(prefs)
        } catch (_: Throwable) {
            emptyList<String>() to emptyList()
        }
        val savedPreset = prefs.getString(AppPreferenceKeys.VISUALIZATION_PROJECTM_PRESET, null)
        val randomStart = prefs.getBoolean(AppPreferenceKeys.VISUALIZATION_PROJECTM_RANDOM_START, true)
        val startPreset = if (randomStart && presetKeys.isNotEmpty()) {
            try { SiliconVisNativeBridge.nativeClearProjectMLastPreset() } catch (_: Throwable) {}
            presetKeys.random()
        } else {
            savedPreset
        }
        if (presetKeys.isNotEmpty()) {
            SiliconVisNativeBridge.nativeAttachProjectMWithKeys(
                visualizerHandle, setIds, setDirs, presetKeys.toTypedArray(), startPreset
            )
        } else {
            SiliconVisNativeBridge.nativeAttachProjectM(visualizerHandle, setIds, setDirs, startPreset)
        }
        try {
            val duration = prefs.getString(
                AppPreferenceKeys.VISUALIZATION_PROJECTM_PRESET_DURATION_SECONDS,
                AppDefaults.Visualization.ProjectM.presetDurationSeconds.toString()
            )?.toDoubleOrNull() ?: AppDefaults.Visualization.ProjectM.presetDurationSeconds
            SiliconVisNativeBridge.nativeProjectMSetPresetDuration(duration)
            SiliconVisNativeBridge.nativeProjectMSetHardCutEnabled(
                prefs.getBoolean(
                    AppPreferenceKeys.VISUALIZATION_PROJECTM_HARD_CUT_ENABLED,
                    AppDefaults.Visualization.ProjectM.hardCutEnabled
                )
            )
            SiliconVisNativeBridge.nativeProjectMSetHardCutSensitivity(
                prefs.getFloat(
                    AppPreferenceKeys.VISUALIZATION_PROJECTM_HARD_CUT_SENSITIVITY,
                    AppDefaults.Visualization.ProjectM.hardCutSensitivity
                )
            )
            SiliconVisNativeBridge.nativeProjectMSetRotationRandom(
                prefs.getBoolean(
                    AppPreferenceKeys.VISUALIZATION_PROJECTM_ROTATION_RANDOM,
                    AppDefaults.Visualization.ProjectM.rotationRandom
                )
            )
            SiliconVisNativeBridge.nativeProjectMSetMeshSize(
                prefs.getInt(
                    AppPreferenceKeys.VISUALIZATION_PROJECTM_MESH_SIZE,
                    AppDefaults.Visualization.ProjectM.meshSize
                )
            )
            SiliconVisNativeBridge.nativeProjectMSetAspectCorrection(
                prefs.getBoolean(
                    AppPreferenceKeys.VISUALIZATION_PROJECTM_ASPECT_CORRECTION,
                    AppDefaults.Visualization.ProjectM.aspectCorrection
                )
            )
            SiliconVisNativeBridge.nativeProjectMSetMaxResolution(
                VisualizationProjectMResolutionMode.fromStorage(
                    prefs.getString(
                        AppPreferenceKeys.VISUALIZATION_PROJECTM_RENDER_RESOLUTION,
                        AppDefaults.Visualization.ProjectM.renderResolution.storageValue
                    )
                ).maxLongEdgePx
            )
            val fps = when (
                VisualizationOscFpsMode.fromStorage(
                    prefs.getString(
                        AppPreferenceKeys.VISUALIZATION_PROJECTM_FPS_MODE,
                        AppDefaults.Visualization.ProjectM.fpsMode.storageValue
                    )
                )
            ) {
                VisualizationOscFpsMode.Default -> 30
                VisualizationOscFpsMode.Fps60 -> 60
                VisualizationOscFpsMode.NativeRefresh -> 0
            }
            SiliconVisNativeBridge.nativeProjectMSetFps(fps)
        } catch (_: Throwable) {}
    }

    override fun getChannelScopeTextState(maxChannels: Int): IntArray =
        NativeBridge.getChannelScopeTextState(maxChannels)

    override fun channelScopeTextSetters(visualizerHandle: Long): ChannelScopeTextSetters =
        DesktopChannelScopeTextSetters().also { it.handle = visualizerHandle }

    override fun destroyVisualizer(visualizerHandle: Long) {
        try { SiliconVisNativeBridge.nativeDetachProjectM(visualizerHandle) } catch (_: Throwable) {}
        SiliconVisNativeBridge.nativeDestroy(visualizerHandle)
    }
}
