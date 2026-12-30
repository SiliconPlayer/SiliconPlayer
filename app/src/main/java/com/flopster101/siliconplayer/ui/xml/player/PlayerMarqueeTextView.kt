package com.flopster101.siliconplayer.ui.xml.player

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.text.TextPaint
import android.util.AttributeSet
import android.util.TypedValue
import android.view.View
import androidx.core.graphics.ColorUtils
import com.flopster101.siliconplayer.ui.xml.common.XmlAnimationScale
import com.flopster101.siliconplayer.ui.xml.common.XmlAnimationTime
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt

class PlayerMarqueeTextView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val scaledDensity = resources.displayMetrics.scaledDensity
    private val trailingGapPx = (TRAILING_GAP_DP * density).roundToInt()
    private val edgeFadePx = EDGE_FADE_DP * density
    private val speedPxPerSec = (SPEED_DP_PER_SEC * density).coerceAtLeast(1f)

    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 22f * scaledDensity
    }
    private val fadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    }

    private var textValue: String = ""
    private var textWidthPx: Float = 0f
    private var overflowPx: Float = 0f
    private var travelDistancePx: Float = 0f
    private var travelDurationMs: Long = 0L
    private var cycleDurationMs: Long = 0L
    private val animationTime = XmlAnimationTime()
    private var animationStarted = false
    private var isTicking: Boolean = false
    private var stopObservingScale: (() -> Unit)? = null
    private var lineHeightPx: Float? = null

    private var lastFadeWidth = -1f
    private var lastFadeAlpha = -1f
    private var leftFadeShader: LinearGradient? = null
    private var rightFadeShader: LinearGradient? = null

    private val tickRunnable = object : Runnable {
        override fun run() {
            if (!isAttachedToWindow || visibility != VISIBLE || overflowPx <= 0f) {
                isTicking = false
                return
            }
            invalidate()
            postOnAnimation(this)
        }
    }

    var text: String
        get() = textValue
        set(value) {
            if (textValue == value) return
            textValue = value
            recomputeMetrics(resetAnimation = true)
            requestLayout()
            invalidate()
        }

    fun setTextColor(color: Int) {
        if (textPaint.color == color) return
        textPaint.color = color
        invalidate()
    }

    fun setTextSizeSp(sizeSp: Float) {
        val nextPx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP,
            sizeSp,
            resources.displayMetrics
        )
        if (textPaint.textSize == nextPx) return
        textPaint.textSize = nextPx
        recomputeMetrics(resetAnimation = true)
        requestLayout()
        invalidate()
    }

    fun setLineHeightSp(lineHeightSp: Float) {
        val nextPx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP,
            lineHeightSp,
            resources.displayMetrics
        )
        if (lineHeightPx == nextPx) return
        lineHeightPx = nextPx
        requestLayout()
        invalidate()
    }

    fun setTypeface(typeface: Typeface?) {
        if (textPaint.typeface == typeface) return
        textPaint.typeface = typeface
        recomputeMetrics(resetAnimation = true)
        requestLayout()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val fm = textPaint.fontMetrics
        val naturalHeight = ceil((fm.descent - fm.ascent).toDouble()).toInt()
        val contentHeight = maxOf(
            naturalHeight,
            ceil((lineHeightPx ?: 0f).toDouble()).toInt()
        )
        val desiredW = ceil(textWidthPx.toDouble()).toInt() + paddingLeft + paddingRight
        val desiredH = contentHeight + paddingTop + paddingBottom
        setMeasuredDimension(
            resolveSize(desiredW, widthMeasureSpec),
            resolveSize(desiredH, heightMeasureSpec)
        )
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w != oldw) {
            recomputeMetrics(resetAnimation = false)
            updateTickerState()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        stopObservingScale = XmlAnimationScale.observe(context) { scale ->
            if (scale > 0f) updateTickerState() else stopTicker()
            invalidate()
        }
        if (overflowPx > 0f && !animationStarted) {
            animationTime.reset()
            animationStarted = true
        }
        updateTickerState()
    }

    override fun onDetachedFromWindow() {
        stopObservingScale?.invoke()
        stopObservingScale = null
        stopTicker()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        updateTickerState()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (textValue.isEmpty()) return
        val availW = (width - paddingLeft - paddingRight).toFloat()
        if (availW <= 0f) return
        val viewHeight = height.toFloat()
        val fm = textPaint.fontMetrics
        val baseline = paddingTop + (viewHeight - paddingTop - paddingBottom - (fm.descent + fm.ascent)) / 2f

        var offsetX = 0f
        var fadeAlpha = 0f
        if (overflowPx > 0f && cycleDurationMs > 0L && animationStarted) {
            val elapsed = animationTime.elapsed(
                SystemClock.uptimeMillis(),
                XmlAnimationScale.get(context)
            )
            val cyclePos = elapsed % cycleDurationMs
            val targetOffset = -travelDistancePx
            when {
                cyclePos < START_PAUSE_MS -> {
                    offsetX = 0f
                    fadeAlpha = 0f
                }
                cyclePos < START_PAUSE_MS + travelDurationMs -> {
                    val segElapsed = cyclePos - START_PAUSE_MS
                    val progress = (segElapsed.toFloat() / travelDurationMs).coerceIn(0f, 1f)
                    offsetX = targetOffset * progress
                    fadeAlpha = motionFadeAlpha(segElapsed, travelDurationMs)
                }
                cyclePos < START_PAUSE_MS + travelDurationMs + TURNAROUND_PAUSE_MS -> {
                    offsetX = targetOffset
                    fadeAlpha = 0f
                }
                cyclePos < START_PAUSE_MS + travelDurationMs * 2L + TURNAROUND_PAUSE_MS -> {
                    val segElapsed = cyclePos - START_PAUSE_MS - travelDurationMs - TURNAROUND_PAUSE_MS
                    val progress = (segElapsed.toFloat() / travelDurationMs).coerceIn(0f, 1f)
                    offsetX = targetOffset * (1f - progress)
                    fadeAlpha = motionFadeAlpha(segElapsed, travelDurationMs)
                }
                else -> {
                    offsetX = 0f
                    fadeAlpha = 0f
                }
            }
        }

        val saveCount = if (overflowPx > 0f && fadeAlpha > 0f) {
            canvas.saveLayer(
                paddingLeft.toFloat(),
                0f,
                paddingLeft + availW,
                viewHeight,
                null
            )
        } else {
            canvas.save()
        }
        canvas.clipRect(paddingLeft.toFloat(), 0f, paddingLeft + availW, viewHeight)
        canvas.drawText(textValue, paddingLeft + offsetX, baseline, textPaint)

        if (overflowPx > 0f && fadeAlpha > 0f) {
            val fadeW = min(edgeFadePx, availW / 2f)
            if (fadeW > 0f) {
                ensureFadeShaders(fadeW, fadeAlpha)
                val left = paddingLeft.toFloat()
                val right = left + availW
                fadePaint.shader = leftFadeShader
                canvas.save()
                canvas.translate(left, 0f)
                canvas.drawRect(0f, 0f, fadeW, viewHeight, fadePaint)
                canvas.restore()

                fadePaint.shader = rightFadeShader
                canvas.save()
                canvas.translate(right - fadeW, 0f)
                canvas.drawRect(0f, 0f, fadeW, viewHeight, fadePaint)
                canvas.restore()
            }
        }
        canvas.restoreToCount(saveCount)
    }

    private fun ensureFadeShaders(fadeWidth: Float, fadeAlpha: Float) {
        if (fadeWidth == lastFadeWidth && fadeAlpha == lastFadeAlpha) return
        lastFadeWidth = fadeWidth
        lastFadeAlpha = fadeAlpha
        val transparentMask = ColorUtils.setAlphaComponent(Color.BLACK, ((1f - fadeAlpha) * 255f).roundToInt())
        leftFadeShader = LinearGradient(
            0f, 0f, fadeWidth, 0f,
            transparentMask, Color.BLACK,
            Shader.TileMode.CLAMP
        )
        rightFadeShader = LinearGradient(
            0f, 0f, fadeWidth, 0f,
            Color.BLACK, transparentMask,
            Shader.TileMode.CLAMP
        )
    }

    private fun motionFadeAlpha(elapsedMs: Long, segmentDurationMs: Long): Float {
        if (segmentDurationMs <= 0L) return 0f
        val fadeIn = (elapsedMs.toFloat() / FADE_IN_MS).coerceIn(0f, 1f)
        val fadeOut = ((segmentDurationMs - elapsedMs).toFloat() / FADE_OUT_MS).coerceIn(0f, 1f)
        return min(fadeIn, fadeOut)
    }

    private fun recomputeMetrics(resetAnimation: Boolean) {
        textWidthPx = if (textValue.isEmpty()) 0f else textPaint.measureText(textValue)
        val availW = (width - paddingLeft - paddingRight).coerceAtLeast(1)
        val nextOverflow = if (width > 0) (textWidthPx - availW).coerceAtLeast(0f) else 0f
        val overflowChanged = (nextOverflow > 0f) != (overflowPx > 0f)
        overflowPx = nextOverflow
        if (overflowPx > 0f) {
            travelDistancePx = overflowPx + trailingGapPx
            travelDurationMs = ((travelDistancePx / speedPxPerSec) * 1000f).toLong().coerceAtLeast(1L)
            cycleDurationMs = START_PAUSE_MS + travelDurationMs * 2L + TURNAROUND_PAUSE_MS + RESET_PAUSE_MS
            if (resetAnimation || overflowChanged || !animationStarted) {
                animationTime.reset()
                animationStarted = true
            }
        } else {
            travelDistancePx = 0f
            travelDurationMs = 0L
            cycleDurationMs = 0L
        }
        updateTickerState()
    }

    private fun updateTickerState() {
        val shouldTick = isAttachedToWindow && visibility == VISIBLE && overflowPx > 0f &&
            XmlAnimationScale.get(context) > 0f
        if (shouldTick && !isTicking) {
            isTicking = true
            postOnAnimation(tickRunnable)
        } else if (!shouldTick && isTicking) {
            stopTicker()
        }
    }

    private fun stopTicker() {
        if (!isTicking) return
        removeCallbacks(tickRunnable)
        isTicking = false
    }

    companion object {
        private const val START_PAUSE_MS = 1450L
        private const val TURNAROUND_PAUSE_MS = 1050L
        private const val RESET_PAUSE_MS = 1850L
        private const val FADE_IN_MS = 180L
        private const val FADE_OUT_MS = 260L
        private const val TRAILING_GAP_DP = 18f
        private const val EDGE_FADE_DP = 14f
        private const val SPEED_DP_PER_SEC = 56f
    }
}
