package com.flopster101.siliconplayer.ui.xml.common

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.animation.Animation
import android.view.animation.AnimationUtils
import androidx.dynamicanimation.animation.SpringForce
import androidx.fragment.app.Fragment
import java.util.concurrent.CopyOnWriteArraySet

internal object XmlAnimationScale {
    private val listeners = CopyOnWriteArraySet<(Float) -> Unit>()
    @Volatile private var scale = 1f
    private var initialized = false

    fun get(context: Context): Float {
        ensureInitialized(context)
        return scale
    }

    fun observe(context: Context, listener: (Float) -> Unit): () -> Unit {
        ensureInitialized(context)
        listeners.add(listener)
        listener(scale)
        return { listeners.remove(listener) }
    }

    private fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val appContext = context.applicationContext
            val resolver = appContext.contentResolver
            val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    scale = readScale(appContext)
                    listeners.forEach { it(scale) }
                }
            }
            resolver.registerContentObserver(
                Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
                false,
                observer
            )
            scale = readScale(appContext)
            initialized = true
        }
    }

    private fun readScale(context: Context): Float {
        return runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
        }.getOrDefault(1f).takeIf { it.isFinite() && it >= 0f } ?: 1f
    }
}

internal class XmlAnimationTime {
    private var lastFrameTimeMs = 0L
    private var exactTimeMs = 0.0

    fun reset(frameTimeMs: Long = SystemClock.uptimeMillis()) {
        lastFrameTimeMs = frameTimeMs
        exactTimeMs = 0.0
    }

    fun elapsed(frameTimeMs: Long, scale: Float): Long {
        val deltaMs = (frameTimeMs - lastFrameTimeMs).coerceAtLeast(0L)
        lastFrameTimeMs = frameTimeMs
        exactTimeMs += deltaMs * scale
        return exactTimeMs.toLong()
    }
}

internal fun SpringForce.applyXmlAnimationScale(context: Context, baseStiffness: Float): Boolean {
    val scale = XmlAnimationScale.get(context)
    if (scale == 0f) return false
    // Spring time scales with sqrt(stiffness).
    stiffness = baseStiffness * scale * scale
    return true
}

open class XmlAnimationScaleFragment : Fragment() {
    @Suppress("DEPRECATION")
    override fun onCreateAnimation(transit: Int, enter: Boolean, nextAnim: Int): Animation? {
        if (nextAnim == 0) return null
        val currentContext = context ?: return null
        return AnimationUtils.loadAnimation(currentContext, nextAnim).apply {
            scaleCurrentDuration(XmlAnimationScale.get(currentContext))
        }
    }
}
