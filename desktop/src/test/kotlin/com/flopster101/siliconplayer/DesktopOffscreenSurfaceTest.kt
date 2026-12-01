package com.flopster101.siliconplayer

import com.flopster101.siliconplayer.desktop.DesktopOffscreenSurface
import com.flopster101.siliconplayer.ui.visualization.gl.SiliconVisNativeBridge
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import kotlin.math.sin

class DesktopOffscreenSurfaceTest {
    private val width = 320
    private val height = 180
    private val pixelBytes = width * height * 4

    @Test
    fun testVulkanSurfaceRenderAndReadback() {
        if (!SiliconVisNativeBridge.nativeVulkanIsSupported()) {
            println("Vulkan not supported on this platform, skipping.")
            return
        }

        val handle = SiliconVisNativeBridge.nativeCreate()
        assertTrue("Expected non-zero visualizer handle", handle != 0L)
        val surface = DesktopOffscreenSurface(width, height, preferVulkan = true)
        var surfaceHandle = 0L
        try {
            surfaceHandle = surface.initialize(handle)
            assertTrue("Expected non-zero surface handle", surfaceHandle != 0L)
            if (surfaceHandle != handle) {
                println("Vulkan init failed and fell back to GL, skipping.")
                return
            }

            pushScopeData(handle)
            val pixels = ByteBuffer.allocateDirect(pixelBytes)
            assertTrue(
                "Expected successful Vulkan frame",
                surface.renderFrame(surfaceHandle, handle, width, height, 1f, pixels, true, false, 1f)
            )
            assertTrue("Expected rendered geometry in framebuffer", hasRenderedPixels(pixels))

            surface.close(surfaceHandle, handle)
            surfaceHandle = 0L
            assertFalse(
                "Rendering after close should fail",
                surface.renderFrame(surfaceHandle, handle, width, height, 1f, pixels, true, false, 1f)
            )
        } finally {
            if (surfaceHandle != 0L) surface.close(surfaceHandle, handle)
            SiliconVisNativeBridge.nativeDestroy(handle)
        }
    }

    @Test
    fun testGlSurfaceRenderAndReadback() {
        val handle = SiliconVisNativeBridge.nativeCreate()
        assertTrue("Expected non-zero visualizer handle", handle != 0L)
        val surface = DesktopOffscreenSurface(width, height, preferVulkan = false)
        var surfaceHandle = 0L
        try {
            surfaceHandle = surface.initialize(handle)
            if (surfaceHandle == 0L) {
                println("Offscreen GL context unavailable, skipping.")
                return
            }

            pushScopeData(handle)
            val pixels = ByteBuffer.allocateDirect(pixelBytes)
            assertTrue(
                "Expected successful GL frame",
                surface.renderFrame(surfaceHandle, handle, width, height, 1f, pixels, true, false, 1f)
            )
            assertTrue("Expected rendered geometry in framebuffer", hasRenderedPixels(pixels))
        } finally {
            if (surfaceHandle != 0L) surface.close(surfaceHandle, handle)
            SiliconVisNativeBridge.nativeDestroy(handle)
        }
    }

    private fun pushScopeData(handle: Long) {
        SiliconVisNativeBridge.nativeSetMode(handle, 4)
        val samples = 256
        val history = FloatArray(samples) { sin(it * 0.05).toFloat() * 0.8f }
        SiliconVisNativeBridge.nativePushChannelScopeHistory(handle, 0, history, samples)
    }

    private fun hasRenderedPixels(pixels: ByteBuffer): Boolean {
        pixels.rewind()
        for (i in 0 until pixelBytes) {
            if (pixels.get(i) != 0.toByte()) return true
        }
        return false
    }
}
