package com.flopster101.siliconplayer.ui.xml.shell

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import androidx.core.graphics.ColorUtils
import com.flopster101.siliconplayer.ui.xml.common.XmlAnimationScale
import com.flopster101.siliconplayer.ui.xml.common.XmlAnimationTime
import com.google.android.material.color.MaterialColors

class MiniMetadataSkeletonView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shimmerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shaderMatrix = Matrix()
    private var shimmerShader: LinearGradient? = null
    private val animationTime = XmlAnimationTime()
    private var stopObservingScale: (() -> Unit)? = null
    private val highlightColor: Int

    init {
        val onSurface = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface, 0)
        val surfaceVariant = MaterialColors.getColor(
            this,
            com.google.android.material.R.attr.colorSurfaceVariant,
            0
        )
        basePaint.color = ColorUtils.setAlphaComponent(surfaceVariant, (255 * 0.88f).toInt())
        highlightColor = ColorUtils.setAlphaComponent(onSurface, (255 * 0.10f).toInt())
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        isClickable = false
        isFocusable = false
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0) return
        val band = w * 0.35f
        shimmerShader = LinearGradient(
            -band,
            0f,
            band,
            0f,
            intArrayOf(Color.TRANSPARENT, highlightColor, Color.TRANSPARENT),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        shimmerPaint.shader = shimmerShader
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        if (w <= 0f) return

        val titleHeight = 11f * density
        val titleTop = 0f
        val titleRight = w * 0.72f
        val titleRadius = titleHeight / 2f

        val artistHeight = 7f * density
        val artistTop = titleHeight + 7f * density
        val artistRight = w * 0.46f
        val artistRadius = artistHeight / 2f

        drawBars(
            canvas, basePaint,
            titleTop, titleRight, titleHeight, titleRadius,
            artistTop, artistRight, artistHeight, artistRadius
        )

        val shader = shimmerShader
        if (shader != null) {
            val cycle = 1050L
            val phase = (animationTime.elapsed(
                SystemClock.uptimeMillis(),
                XmlAnimationScale.get(context)
            ) % cycle) / cycle.toFloat()
            val band = w * 0.35f
            val centerX = -band + phase * (w + band * 2f)
            shaderMatrix.setTranslate(centerX, 0f)
            shader.setLocalMatrix(shaderMatrix)
            drawBars(
                canvas, shimmerPaint,
                titleTop, titleRight, titleHeight, titleRadius,
                artistTop, artistRight, artistHeight, artistRadius
            )
        }

        if (isAttachedToWindow && XmlAnimationScale.get(context) > 0f) {
            postInvalidateOnAnimation()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        animationTime.reset()
        stopObservingScale = XmlAnimationScale.observe(context) { invalidate() }
    }

    override fun onDetachedFromWindow() {
        stopObservingScale?.invoke()
        stopObservingScale = null
        super.onDetachedFromWindow()
    }

    private fun drawBars(
        canvas: Canvas,
        paint: Paint,
        titleTop: Float,
        titleRight: Float,
        titleHeight: Float,
        titleRadius: Float,
        artistTop: Float,
        artistRight: Float,
        artistHeight: Float,
        artistRadius: Float
    ) {
        canvas.drawRoundRect(
            0f, titleTop, titleRight, titleTop + titleHeight,
            titleRadius, titleRadius, paint
        )
        canvas.drawRoundRect(
            0f, artistTop, artistRight, artistTop + artistHeight,
            artistRadius, artistRadius, paint
        )
    }
}
