package com.flopster101.siliconplayer.ui.visualization.gl

import android.content.Context
import com.flopster101.siliconplayer.SpLog
import android.graphics.SurfaceTexture
import android.os.SystemClock
import android.view.Surface
import android.view.TextureView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

/**
 * Vulkan swapchain composited inside the window (no overlay punch hole).
 * Reuses the SurfaceView render thread: only the window differs.
 */
internal class SiliconNativeVkTextureView(
    context: Context,
    private val density: Float
) : TextureView(context), TextureView.SurfaceTextureListener {
    private var renderThread: SiliconNativeVkRenderThread? = null
    private var latestFrame: SiliconNativeGlFrame? = null
    private var lifecyclePaused: Boolean = false
    private var lastSurfaceLostRestartMs = 0L
    var onFrameStats: ((fps: Int, frameMs: Int) -> Unit)? = null

    init {
        surfaceTextureListener = this
        isOpaque = true
    }

    fun updateFrame(frame: SiliconNativeGlFrame) {
        latestFrame = frame
        renderThread?.setFrameData(frame)
    }

    fun setLifecyclePaused(paused: Boolean) {
        lifecyclePaused = paused
        if (paused) {
            stopRenderThread()
        } else if (isAvailable) {
            startRenderThread(surfaceTexture, width, height)
        }
    }

    fun shutdown() {
        stopRenderThread()
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        if (!lifecyclePaused) {
            startRenderThread(surface, width, height)
        }
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        renderThread?.setSurfaceSize(width, height)
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        stopRenderThread()
        return true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

    private fun startRenderThread(surfaceTexture: SurfaceTexture?, width: Int, height: Int) {
        if (surfaceTexture == null) return
        if (!stopRenderThread()) return
        val thread = SiliconNativeVkRenderThread(
            context = context,
            outputSurface = Surface(surfaceTexture),
            initialWidth = width.coerceAtLeast(1),
            initialHeight = height.coerceAtLeast(1),
            density = density,
            onFrameStats = { fps, frameMs ->
                post { onFrameStats?.invoke(fps, frameMs) }
            },
            onSurfaceLost = {
                post {
                    val now = SystemClock.uptimeMillis()
                    if (now - lastSurfaceLostRestartMs < 1500L) return@post
                    lastSurfaceLostRestartMs = now
                    val texture = surfaceTexture
                    if (!lifecyclePaused && isAvailable && texture != null) {
                        stopRenderThread()
                        startRenderThread(texture, width, height)
                    }
                }
            },
            ownsSurface = true
        )
        renderThread = thread
        thread.start()
        latestFrame?.let { thread.setFrameData(it) }
    }

    private fun stopRenderThread(): Boolean {
        val thread = renderThread ?: return true
        renderThread = null
        thread.requestStop()
        runCatching { thread.join(2000L) }
        if (thread.isAlive) {
            SpLog.w("SiliconVis", "Vk render thread still alive after join")
            return false
        }
        return true
    }

    override fun onDetachedFromWindow() {
        shutdown()
        super.onDetachedFromWindow()
    }
}
