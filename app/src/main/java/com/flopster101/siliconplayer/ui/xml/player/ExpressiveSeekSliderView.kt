package com.flopster101.siliconplayer.ui.xml.player

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.SeekBar
import androidx.core.graphics.ColorUtils
import com.google.android.material.color.MaterialColors
import kotlin.math.min
import kotlin.math.roundToInt

class ExpressiveSeekSliderView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    interface Listener {
        fun onStartTrackingTouch(slider: ExpressiveSeekSliderView)
        fun onValueChanged(slider: ExpressiveSeekSliderView, value: Float, fromUser: Boolean)
        fun onStopTrackingTouch(slider: ExpressiveSeekSliderView)
    }

    private val density = resources.displayMetrics.density
    private val trackHeightPx = 12f * density
    private val outerCornerPx = trackHeightPx / 2f
    private val innerCornerPx = 2f * density
    private val gapPx = 8f * density
    private val thumbWidthPx = 4f * density
    private val thumbPressedWidthPx = 2f * density
    private val thumbHeightPx = 44f * density
    private val touchHeightPx = (44f * density).roundToInt()

    private val activePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val inactivePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val segmentPath = Path()
    private val segmentRect = RectF()
    private val thumbRect = RectF()
    private val radii = FloatArray(8)

    private var activeColor = MaterialColors.getColor(
        this,
        androidx.appcompat.R.attr.colorPrimary
    )
    private var inactiveColor = MaterialColors.getColor(
        this,
        com.google.android.material.R.attr.colorSurfaceVariant
    )
    private var thumbColor = activeColor
    private val onSurfaceColor = MaterialColors.getColor(
        this,
        com.google.android.material.R.attr.colorOnSurface
    )

    var valueFrom: Float = 0f
        set(value) {
            if (field == value) return
            field = value
            internalValue = internalValue.coerceIn(field, valueTo.coerceAtLeast(field))
            invalidate()
        }

    var valueTo: Float = 1f
        set(value) {
            val coerced = value.coerceAtLeast(valueFrom)
            if (field == coerced) return
            field = coerced
            internalValue = internalValue.coerceIn(valueFrom, field)
            invalidate()
        }

    private var internalValue: Float = 0f
    var value: Float
        get() = internalValue
        set(newValue) {
            val clamped = newValue.coerceIn(valueFrom, valueTo.coerceAtLeast(valueFrom))
            if (internalValue == clamped) return
            internalValue = clamped
            invalidate()
        }

    var keyStep: Float = 5f
    var listener: Listener? = null
    private var isDragging = false

    init {
        isFocusable = true
        isClickable = true
    }

    fun setTrackColors(active: Int, inactive: Int, thumb: Int = active) {
        activeColor = active
        inactiveColor = inactive
        thumbColor = thumb
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredW = suggestedMinimumWidth + paddingLeft + paddingRight
        val desiredH = touchHeightPx + paddingTop + paddingBottom
        setMeasuredDimension(
            resolveSize(desiredW, widthMeasureSpec),
            resolveSize(desiredH, heightMeasureSpec)
        )
    }

    override fun setEnabled(enabled: Boolean) {
        if (isEnabled == enabled) return
        super.setEnabled(enabled)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val availW = (width - paddingLeft - paddingRight).toFloat()
        if (availW <= 0f) return
        val startX = paddingLeft.toFloat()
        val edgeInset = thumbWidthPx / 2f
        val thumbStart = startX + edgeInset
        val thumbSpan = (availW - edgeInset * 2f).coerceAtLeast(0f)
        val centerY = paddingTop + (height - paddingTop - paddingBottom) / 2f
        val trackTop = centerY - trackHeightPx / 2f
        val trackBottom = centerY + trackHeightPx / 2f
        val span = valueTo - valueFrom
        val ratio = if (span > 0f) ((internalValue - valueFrom) / span).coerceIn(0f, 1f) else 0f
        val thumbX = thumbStart + thumbSpan * ratio

        activePaint.color = if (isEnabled) {
            activeColor
        } else {
            ColorUtils.setAlphaComponent(onSurfaceColor, (0.38f * 255f).roundToInt())
        }
        inactivePaint.color = if (isEnabled) {
            inactiveColor
        } else {
            ColorUtils.setAlphaComponent(onSurfaceColor, (0.12f * 255f).roundToInt())
        }
        thumbPaint.color = if (isEnabled) thumbColor else activePaint.color

        drawTrackSegment(
            canvas = canvas,
            left = startX,
            right = thumbX - gapPx,
            top = trackTop,
            bottom = trackBottom,
            startRadius = outerCornerPx,
            endRadius = innerCornerPx,
            paint = activePaint
        )
        drawTrackSegment(
            canvas = canvas,
            left = thumbX + gapPx,
            right = startX + availW,
            top = trackTop,
            bottom = trackBottom,
            startRadius = innerCornerPx,
            endRadius = outerCornerPx,
            paint = inactivePaint
        )

        val currentThumbW = if (isDragging && isEnabled) thumbPressedWidthPx else thumbWidthPx
        val halfThumbW = currentThumbW / 2f
        val halfThumbH = min(thumbHeightPx / 2f, (height - paddingTop - paddingBottom) / 2f)
        thumbRect.set(thumbX - halfThumbW, centerY - halfThumbH, thumbX + halfThumbW, centerY + halfThumbH)
        canvas.drawRoundRect(thumbRect, halfThumbW, halfThumbW, thumbPaint)
    }

    private fun drawTrackSegment(
        canvas: Canvas,
        left: Float,
        right: Float,
        top: Float,
        bottom: Float,
        startRadius: Float,
        endRadius: Float,
        paint: Paint
    ) {
        val segWidth = right - left
        if (segWidth <= 0f) return
        val maxRadius = segWidth / 2f
        val rStart = min(startRadius, maxRadius)
        val rEnd = min(endRadius, maxRadius)
        radii[0] = rStart
        radii[1] = rStart
        radii[2] = rEnd
        radii[3] = rEnd
        radii[4] = rEnd
        radii[5] = rEnd
        radii[6] = rStart
        radii[7] = rStart
        segmentRect.set(left, top, right, bottom)
        segmentPath.reset()
        segmentPath.addRoundRect(segmentRect, radii, Path.Direction.CW)
        canvas.drawPath(segmentPath, paint)
    }

    private fun updateFromTouchX(x: Float): Boolean {
        val availW = (width - paddingLeft - paddingRight).toFloat()
        if (availW <= 0f) return false
        val edgeInset = thumbWidthPx / 2f
        val thumbStart = paddingLeft + edgeInset
        val thumbSpan = (availW - edgeInset * 2f).coerceAtLeast(0f)
        val fraction = if (thumbSpan > 0f) ((x - thumbStart) / thumbSpan).coerceIn(0f, 1f) else 0f
        val next = valueFrom + fraction * (valueTo - valueFrom)
        val changed = next != internalValue
        internalValue = next
        invalidate()
        return changed
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                isDragging = true
                listener?.onStartTrackingTouch(this)
                if (updateFromTouchX(event.x)) {
                    listener?.onValueChanged(this, internalValue, true)
                }
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (isDragging) {
                    if (updateFromTouchX(event.x)) {
                        listener?.onValueChanged(this, internalValue, true)
                    }
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (isDragging) {
                    if (event.actionMasked == MotionEvent.ACTION_UP && updateFromTouchX(event.x)) {
                        listener?.onValueChanged(this, internalValue, true)
                    }
                    isDragging = false
                    parent?.requestDisallowInterceptTouchEvent(false)
                    listener?.onStopTrackingTouch(this)
                    invalidate()
                    return true
                }
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (!isEnabled || valueTo <= valueFrom) return super.onKeyDown(keyCode, event)
        return when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                val next = (internalValue - keyStep).coerceIn(valueFrom, valueTo)
                if (next != internalValue) {
                    internalValue = next
                    invalidate()
                    listener?.onValueChanged(this, internalValue, true)
                    listener?.onStopTrackingTouch(this)
                }
                true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                val next = (internalValue + keyStep).coerceIn(valueFrom, valueTo)
                if (next != internalValue) {
                    internalValue = next
                    invalidate()
                    listener?.onValueChanged(this, internalValue, true)
                    listener?.onStopTrackingTouch(this)
                }
                true
            }
            else -> super.onKeyDown(keyCode, event)
        }
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = SeekBar::class.java.name
        info.rangeInfo = AccessibilityNodeInfo.RangeInfo.obtain(
            AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_FLOAT,
            valueFrom,
            valueTo,
            internalValue
        )
    }
}
