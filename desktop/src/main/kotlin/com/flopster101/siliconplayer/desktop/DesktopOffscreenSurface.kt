package com.flopster101.siliconplayer.desktop

import com.flopster101.siliconplayer.VisualizationChannelScopeTextFont
import com.flopster101.siliconplayer.ui.visualization.OffscreenVisualizationSurface
import com.flopster101.siliconplayer.ui.visualization.gl.DesktopGlSurface
import com.flopster101.siliconplayer.ui.visualization.gl.SiliconVisNativeBridge
import java.nio.ByteBuffer

internal class DesktopOffscreenSurface(
    private val width: Int,
    private val height: Int,
    private val preferVulkan: Boolean
) : OffscreenVisualizationSurface {
    private enum class Backend { Vulkan, Gl }

    private var backend: Backend? = null
    private var glSurfaceHandle = 0L
    private var lastWidth = 0
    private var lastHeight = 0
    private var lastDensity = Float.NaN

    override fun initialize(visualizerHandle: Long): Long {
        if (preferVulkan && SiliconVisNativeBridge.nativeVulkanIsSupported() &&
            SiliconVisNativeBridge.nativeInitVulkan(visualizerHandle, width, height, null)
        ) {
            backend = Backend.Vulkan
            return visualizerHandle
        }
        glSurfaceHandle = DesktopGlSurface.nativeInit(visualizerHandle)
        if (glSurfaceHandle == 0L) return 0L
        backend = Backend.Gl
        return glSurfaceHandle
    }

    override fun renderFrame(
        surfaceHandle: Long,
        visualizerHandle: Long,
        width: Int,
        height: Int,
        density: Float,
        pixels: ByteBuffer,
        captureOutput: Boolean,
        asyncReadback: Boolean,
        fadeGain: Float
    ): Boolean {
        return when (backend) {
            Backend.Vulkan -> {
                if (width != lastWidth || height != lastHeight || density != lastDensity) {
                    SiliconVisNativeBridge.nativeResizeVulkan(visualizerHandle, width, height, density)
                    lastWidth = width
                    lastHeight = height
                    lastDensity = density
                }
                if (!SiliconVisNativeBridge.nativeRenderVulkan(visualizerHandle)) return false
                if (!captureOutput) return true
                SiliconVisNativeBridge.nativeReadbackVulkan(visualizerHandle, pixels)
            }
            Backend.Gl -> DesktopGlSurface.nativeRenderFrame(
                surfaceHandle, visualizerHandle, width, height, density, pixels, captureOutput, asyncReadback
            )
            null -> false
        }
    }

    override fun close(surfaceHandle: Long, visualizerHandle: Long) {
        when (backend) {
            Backend.Vulkan -> SiliconVisNativeBridge.nativeReleaseVulkan(visualizerHandle)
            Backend.Gl -> DesktopGlSurface.nativeDestroy(surfaceHandle, visualizerHandle)
            null -> Unit
        }
        backend = null
    }

    override fun prepareTextAtlas(
        surfaceHandle: Long,
        visualizerHandle: Long,
        font: VisualizationChannelScopeTextFont
    ): Boolean = DesktopGlSurface.prepareTextAtlas(surfaceHandle, visualizerHandle, font)
}
