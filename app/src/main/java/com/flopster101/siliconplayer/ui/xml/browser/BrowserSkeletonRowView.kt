package com.flopster101.siliconplayer.ui.xml.browser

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
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import com.flopster101.siliconplayer.ui.xml.common.XmlAnimationScale
import com.flopster101.siliconplayer.ui.xml.common.XmlAnimationTime
import com.flopster101.siliconplayer.R
import com.google.android.material.color.MaterialColors

class BrowserSkeletonRowView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var rowIndex: Int = 0

    private val density = resources.displayMetrics.density
    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shimmerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shaderMatrix = Matrix()
    private var shimmerShader: LinearGradient? = null
    private val animationTime = XmlAnimationTime()
    private var stopObservingScale: (() -> Unit)? = null
    private val highlightColor: Int
    private val folderDrawable = ContextCompat.getDrawable(context, R.drawable.ic_folder)?.mutate()

    init {
        val onSurface = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface, 0)
        basePaint.color = ColorUtils.setAlphaComponent(onSurface, (255 * 0.09f).toInt())
        highlightColor = ColorUtils.setAlphaComponent(onSurface, (255 * 0.22f).toInt())
        val primary = MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary, 0)
        folderDrawable?.setTint(ColorUtils.setAlphaComponent(primary, (255 * 0.26f).toInt()))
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
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val padStart = 16f * density
        val padEnd = 16f * density
        val chipSize = 38f * density
        val chipLeft = padStart
        val chipTop = (h - chipSize) / 2f
        val chipRight = chipLeft + chipSize
        val chipBottom = chipTop + chipSize
        val chipRadius = 11f * density

        val titleLeft = chipRight + 16f * density
        val titleWidth = (w * 0.46f)
            .coerceAtMost(w - titleLeft - padEnd - 36f * density)
            .coerceAtLeast(40f * density)
        val titleHeight = 14f * density
        val titleTop = h / 2f - titleHeight - 3f * density
        val titleBottom = titleTop + titleHeight
        val subtitleTop = h / 2f + 3f * density
        val subtitleHeight = 10f * density
        val subtitleWidth = titleWidth * 0.62f
        val subtitleBottom = subtitleTop + subtitleHeight

        drawShapes(
            canvas, basePaint,
            chipLeft, chipTop, chipRight, chipBottom, chipRadius,
            titleLeft, titleTop, titleLeft + titleWidth, titleBottom,
            titleLeft, subtitleTop, titleLeft + subtitleWidth, subtitleBottom
        )

        folderDrawable?.let { icon ->
            val iconSize = (24f * density).toInt()
            val iconLeft = (chipLeft + (chipSize - iconSize) / 2f).toInt()
            val iconTop = (chipTop + (chipSize - iconSize) / 2f).toInt()
            icon.setBounds(iconLeft, iconTop, iconLeft + iconSize, iconTop + iconSize)
            icon.draw(canvas)
        }

        val shader = shimmerShader
        if (shader != null) {
            val cycle = 1200L
            val phase = ((animationTime.elapsed(
                SystemClock.uptimeMillis(),
                XmlAnimationScale.get(context)
            ) % cycle) / cycle.toFloat() + rowIndex * 0.07f) % 1f
            val band = w * 0.35f
            val centerX = -band + phase * (w + band * 2f)
            shaderMatrix.setTranslate(centerX, 0f)
            shader.setLocalMatrix(shaderMatrix)
            drawShapes(
                canvas, shimmerPaint,
                chipLeft, chipTop, chipRight, chipBottom, chipRadius,
                titleLeft, titleTop, titleLeft + titleWidth, titleBottom,
                titleLeft, subtitleTop, titleLeft + subtitleWidth, subtitleBottom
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

    private fun drawShapes(
        canvas: Canvas,
        paint: Paint,
        chipLeft: Float,
        chipTop: Float,
        chipRight: Float,
        chipBottom: Float,
        chipRadius: Float,
        titleLeft: Float,
        titleTop: Float,
        titleRight: Float,
        titleBottom: Float,
        subtitleLeft: Float,
        subtitleTop: Float,
        subtitleRight: Float,
        subtitleBottom: Float
    ) {
        canvas.drawRoundRect(chipLeft, chipTop, chipRight, chipBottom, chipRadius, chipRadius, paint)
        val barRadius = 5f * density
        canvas.drawRoundRect(titleLeft, titleTop, titleRight, titleBottom, barRadius, barRadius, paint)
        canvas.drawRoundRect(subtitleLeft, subtitleTop, subtitleRight, subtitleBottom, barRadius, barRadius, paint)
    }
}
