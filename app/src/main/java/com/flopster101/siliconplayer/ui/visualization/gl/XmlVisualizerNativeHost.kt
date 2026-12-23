package com.flopster101.siliconplayer.ui.visualization.gl

import android.content.Context
import android.view.View
import com.flopster101.siliconplayer.VisualizationRenderBackend
import com.flopster101.siliconplayer.supportsVulkanRendering

/**
 * View-based adapter over the native visualizer surfaces so the XML shell can
 * mount the same GL/Vulkan renderers as Compose without a ComposeView.
 */
internal class XmlVisualizerNativeHost private constructor(
    val view: View,
    private val updateFrameImpl: (SiliconNativeGlFrame, Float) -> Unit,
    private val pauseImpl: (Boolean) -> Unit,
    private val shutdownImpl: () -> Unit
) {
    fun updateFrame(frame: SiliconNativeGlFrame, cornerRadiusPx: Float) {
        updateFrameImpl(frame, cornerRadiusPx)
    }

    fun setLifecyclePaused(paused: Boolean) {
        pauseImpl(paused)
    }

    fun shutdown() {
        shutdownImpl()
    }

    companion object {
        fun create(
            context: Context,
            backend: VisualizationRenderBackend,
            density: Float,
            cornerRadiusPx: Float,
            frame: SiliconNativeGlFrame,
            onFrameStats: ((Int, Int) -> Unit)? = null
        ): XmlVisualizerNativeHost {
            val supportsVulkan = runCatching { supportsVulkanRendering() }.getOrDefault(false)
            val resolved = when (backend) {
                VisualizationRenderBackend.VulkanSurface ->
                    if (supportsVulkan) VisualizationRenderBackend.VulkanSurface else VisualizationRenderBackend.OpenGlSurface
                VisualizationRenderBackend.VulkanTexture ->
                    if (supportsVulkan) VisualizationRenderBackend.VulkanTexture else VisualizationRenderBackend.OpenGlTexture
                VisualizationRenderBackend.Compose -> VisualizationRenderBackend.OpenGlSurface
                else -> backend
            }
            return when (resolved) {
                VisualizationRenderBackend.VulkanSurface -> {
                    val v = SiliconNativeVkSurfaceView(context, density, cornerRadiusPx).apply {
                        this.onFrameStats = onFrameStats
                        updateFrame(frame)
                    }
                    XmlVisualizerNativeHost(
                        view = v,
                        updateFrameImpl = { f, radius ->
                            v.cornerRadiusPx = radius
                            v.updateFrame(f)
                        },
                        pauseImpl = { paused -> v.setLifecyclePaused(paused) },
                        shutdownImpl = { v.shutdown() }
                    )
                }
                VisualizationRenderBackend.OpenGlSurface -> {
                    val v = SiliconNativeGlSurfaceView(context, density, cornerRadiusPx).apply {
                        this.onFrameStats = onFrameStats
                        updateFrame(frame)
                    }
                    XmlVisualizerNativeHost(
                        view = v,
                        updateFrameImpl = { f, radius ->
                            v.cornerRadiusPx = radius
                            v.updateFrame(f)
                        },
                        pauseImpl = { paused -> v.setLifecyclePaused(paused) },
                        shutdownImpl = { v.shutdown() }
                    )
                }
                VisualizationRenderBackend.VulkanTexture -> {
                    val v = SiliconNativeVkTextureView(context, density).apply {
                        this.onFrameStats = onFrameStats
                        updateFrame(frame)
                    }
                    XmlVisualizerNativeHost(
                        view = v,
                        updateFrameImpl = { f, _ -> v.updateFrame(f) },
                        pauseImpl = { paused -> v.setLifecyclePaused(paused) },
                        shutdownImpl = { v.shutdown() }
                    )
                }
                else -> {
                    val v = SiliconNativeGlTextureView(context, density).apply {
                        this.onFrameStats = onFrameStats
                        updateFrame(frame)
                    }
                    XmlVisualizerNativeHost(
                        view = v,
                        updateFrameImpl = { f, _ -> v.updateFrame(f) },
                        pauseImpl = { paused -> v.setLifecyclePaused(paused) },
                        shutdownImpl = { v.shutdown() }
                    )
                }
            }
        }
    }
}
