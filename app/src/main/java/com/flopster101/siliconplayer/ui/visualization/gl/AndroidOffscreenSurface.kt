package com.flopster101.siliconplayer.ui.visualization.gl

import android.content.Context
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.EGLExt
import android.opengl.GLES20
import android.view.Surface
import com.flopster101.siliconplayer.VisualizationChannelScopeTextFont
import com.flopster101.siliconplayer.ui.visualization.OffscreenVisualizationSurface
import java.nio.ByteBuffer

/**
 * Offscreen visualization target for video export. Without an [encoderSurface]
 * frames are read back as top-down RGBA; with one they are presented into the
 * MediaCodec input surface under explicit timestamps instead.
 */
internal class AndroidOffscreenSurface(
    private val context: Context,
    private val width: Int,
    private val height: Int,
    private val preferVulkan: Boolean,
    private val encoderSurface: Surface? = null,
    private val fps: Int = 30
) : OffscreenVisualizationSurface {
    private enum class Backend { Vulkan, Gl }

    private var backend: Backend? = null
    private var eglDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface = EGL14.EGL_NO_SURFACE
    private var sceneTarget = GlSceneTarget()
    private var sceneBlitter = GlTextureBlitter()
    private var frameIndex = 0L
    private var readbackRow = ByteBuffer.allocateDirect(0)
    private var lastWidth = 0
    private var lastHeight = 0
    private var lastDensity = Float.NaN

    private val usesEncoderSurface: Boolean
        get() = encoderSurface != null

    override fun initialize(visualizerHandle: Long): Long {
        if (usesEncoderSurface) {
            // MediaCodec consumes EGL window buffers, and only EGL can stamp
            // them with constant frame timestamps.
            if (!initEgl(pbuffer = false) || !SiliconVisNativeBridge.nativeInitGl(visualizerHandle)) {
                return 0L
            }
            backend = Backend.Gl
            return visualizerHandle
        }
        if (preferVulkan && SiliconVisNativeBridge.nativeVulkanIsSupported() &&
            SiliconVisNativeBridge.nativeInitVulkan(visualizerHandle, width, height, null)
        ) {
            backend = Backend.Vulkan
            return visualizerHandle
        }
        if (!initEgl(pbuffer = true) || !SiliconVisNativeBridge.nativeInitGl(visualizerHandle)) return 0L
        backend = Backend.Gl
        return visualizerHandle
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
                    rememberSize(width, height, density)
                }
                if (!SiliconVisNativeBridge.nativeRenderVulkan(visualizerHandle)) return false
                if (!captureOutput) {
                    true
                } else {
                    SiliconVisNativeBridge.nativeReadbackVulkan(visualizerHandle, pixels)
                }
            }
            Backend.Gl -> renderGl(visualizerHandle, width, height, density, pixels, fadeGain)
            null -> false
        }
    }

    private fun renderGl(
        visualizerHandle: Long,
        width: Int,
        height: Int,
        density: Float,
        pixels: ByteBuffer,
        fadeGain: Float
    ): Boolean {
        if (width != lastWidth || height != lastHeight || density != lastDensity) {
            SiliconVisNativeBridge.nativeResize(visualizerHandle, width, height, density)
            rememberSize(width, height, density)
        }
        if (!sceneTarget.ensure(width, height)) return false
        SiliconVisNativeBridge.nativeSetRenderTargetFbo(visualizerHandle, sceneTarget.fboId)
        sceneTarget.bind()
        SiliconVisNativeBridge.nativeRender(visualizerHandle)
        if (usesEncoderSurface) {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            if (fadeGain < 1f) {
                // The blitter blends over the encoder buffer, so it starts black.
                GLES20.glClearColor(0f, 0f, 0f, 1f)
                GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            }
            sceneBlitter.draw(sceneTarget.textureId, width, height, 0f, fadeGain)
            if (!presentToEncoder()) return false
            frameIndex += 1
            return true
        }
        // The scene texture keeps GL's bottom-left origin; RGBA consumers read
        // top-down, so rows are flipped while copying out of the framebuffer.
        pixels.clear()
        val rowBytes = width * 4
        if (readbackRow.capacity() < rowBytes) readbackRow = ByteBuffer.allocateDirect(rowBytes)
        val scratch = readbackRow
        GLES20.glReadPixels(0, 0, width, height, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pixels)
        for (row in 0 until height / 2) {
            val top = row * rowBytes
            val bottom = (height - 1 - row) * rowBytes
            scratch.clear()
            for (index in 0 until rowBytes) scratch.put(index, pixels.get(bottom + index))
            for (index in 0 until rowBytes) pixels.put(bottom + index, pixels.get(top + index))
            for (index in 0 until rowBytes) pixels.put(top + index, scratch.get(index))
        }
        pixels.rewind()
        return true
    }

    private fun presentToEncoder(): Boolean {
        val surface = encoderSurface ?: return false
        EGLExt.eglPresentationTimeANDROID(
            eglDisplay,
            eglSurface,
            frameIndex * 1_000_000_000L / fps.coerceAtLeast(1)
        )
        return EGL14.eglSwapBuffers(eglDisplay, eglSurface) &&
            surface.isValid
    }

    override fun prepareTextAtlas(
        surfaceHandle: Long,
        visualizerHandle: Long,
        font: VisualizationChannelScopeTextFont
    ): Boolean {
        val atlas = runCatching {
            GlFontAtlas(typeface = resolveTypeface(context, VISUALIZATION_MODE_CHANNEL_SCOPE, font))
                .createAtlasUploadData()
        }.getOrNull() ?: return false
        SiliconVisNativeBridge.nativeSetFontAtlas(
            handle = visualizerHandle,
            byteBuffer = atlas.pixelBuffer,
            width = atlas.width,
            height = atlas.height,
            baseFontSizePx = atlas.baseFontSizePx,
            lineHeightPx = atlas.lineHeightPx,
            glyphBuffer = atlas.glyphBuffer,
            glyphCount = atlas.glyphCount
        )
        return true
    }

    override fun close(surfaceHandle: Long, visualizerHandle: Long) {
        when (backend) {
            Backend.Vulkan -> SiliconVisNativeBridge.nativeReleaseVulkan(visualizerHandle)
            Backend.Gl -> {
                SiliconVisNativeBridge.nativeReleaseGl(visualizerHandle)
                sceneTarget.release()
                sceneBlitter.release()
                releaseEgl()
            }
            null -> Unit
        }
        backend = null
    }

    private fun rememberSize(width: Int, height: Int, density: Float) {
        lastWidth = width
        lastHeight = height
        lastDensity = density
    }

    private fun initEgl(pbuffer: Boolean): Boolean {
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (eglDisplay == EGL14.EGL_NO_DISPLAY) return false
        val version = IntArray(2)
        if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) return false

        val configAttribs = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_SURFACE_TYPE, if (pbuffer) EGL14.EGL_PBUFFER_BIT else EGL14.EGL_WINDOW_BIT,
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGLExt.EGL_RECORDABLE_ANDROID, 1,
            EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)
        if (!EGL14.eglChooseConfig(eglDisplay, configAttribs, 0, configs, 0, 1, numConfigs, 0) ||
            numConfigs[0] <= 0
        ) {
            return false
        }
        val config = configs[0] ?: return false

        val contextAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE)
        eglContext = EGL14.eglCreateContext(
            eglDisplay, config, EGL14.EGL_NO_CONTEXT, contextAttribs, 0
        )
        if (eglContext == EGL14.EGL_NO_CONTEXT) {
            val fallbackAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            eglContext = EGL14.eglCreateContext(
                eglDisplay, config, EGL14.EGL_NO_CONTEXT, fallbackAttribs, 0
            )
        }
        if (eglContext == EGL14.EGL_NO_CONTEXT) return false

        eglSurface = if (pbuffer) {
            val surfaceAttribs = intArrayOf(
                EGL14.EGL_WIDTH, width,
                EGL14.EGL_HEIGHT, height,
                EGL14.EGL_NONE
            )
            EGL14.eglCreatePbufferSurface(eglDisplay, config, surfaceAttribs, 0)
        } else {
            EGL14.eglCreateWindowSurface(
                eglDisplay, config, encoderSurface, intArrayOf(EGL14.EGL_NONE), 0
            )
        }
        if (eglSurface == EGL14.EGL_NO_SURFACE) return false
        if (!EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) return false
        EGL14.eglSwapInterval(eglDisplay, 0)
        return true
    }

    private fun releaseEgl() {
        if (eglDisplay == EGL14.EGL_NO_DISPLAY) return
        EGL14.eglMakeCurrent(
            eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT
        )
        if (eglSurface != EGL14.EGL_NO_SURFACE) {
            EGL14.eglDestroySurface(eglDisplay, eglSurface)
            eglSurface = EGL14.EGL_NO_SURFACE
        }
        if (eglContext != EGL14.EGL_NO_CONTEXT) {
            EGL14.eglDestroyContext(eglDisplay, eglContext)
            eglContext = EGL14.EGL_NO_CONTEXT
        }
        EGL14.eglTerminate(eglDisplay)
        eglDisplay = EGL14.EGL_NO_DISPLAY
    }

    private companion object {
        const val VISUALIZATION_MODE_CHANNEL_SCOPE = 4
    }
}
