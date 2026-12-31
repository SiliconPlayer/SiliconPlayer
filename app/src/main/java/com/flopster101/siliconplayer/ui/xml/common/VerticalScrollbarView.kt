package com.flopster101.siliconplayer.ui.xml.common

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.color.MaterialColors

class VerticalScrollbarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val thumbWidthPx = 4f * density
    private val minThumbHeightPx = 36f * density
    private val thumbMarginEndPx = 3f * density
    private val verticalPaddingPx = 6f * density

    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val thumbRect = RectF()
    private val trackRect = RectF()

    private var recyclerView: RecyclerView? = null
    private var thumbFraction: Float = 1f
    private var offsetFraction: Float = 0f
    private var isDragging: Boolean = false
    private var isScrollable: Boolean = false

    private val hideRunnable = Runnable {
        if (!isDragging) {
            animate().alpha(0f).setDuration(250L).start()
        }
    }

    private val scrollListener = object : RecyclerView.OnScrollListener() {
        override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
            if (!isDragging) {
                updateFromRecyclerView(rv, reveal = dy != 0)
            }
        }

        override fun onScrollStateChanged(rv: RecyclerView, newState: Int) {
            if (newState != RecyclerView.SCROLL_STATE_IDLE) {
                revealScrollbar()
            } else {
                scheduleHide()
            }
        }
    }

    init {
        alpha = 0f
        refreshColors()
    }

    fun attachToRecyclerView(rv: RecyclerView) {
        recyclerView?.removeOnScrollListener(scrollListener)
        recyclerView = rv
        rv.addOnScrollListener(scrollListener)
        rv.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            updateFromRecyclerView(rv, reveal = false)
        }
        refreshColors()
        updateFromRecyclerView(rv, reveal = false)
    }

    fun refreshColors() {
        val primary = MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary)
        val onSurfaceVariant = MaterialColors.getColor(
            this,
            com.google.android.material.R.attr.colorOnSurfaceVariant
        )
        thumbPaint.color = if (isDragging) primary else onSurfaceVariant
        thumbPaint.alpha = if (isDragging) 235 else 160
        trackPaint.color = onSurfaceVariant
        trackPaint.alpha = 40
        invalidate()
    }

    private fun updateFromRecyclerView(rv: RecyclerView, reveal: Boolean) {
        val range = rv.computeVerticalScrollRange()
        val extent = rv.computeVerticalScrollExtent()
        val offset = rv.computeVerticalScrollOffset()
        val maxScroll = (range - extent).coerceAtLeast(0)
        isScrollable = range > extent && maxScroll > 0
        if (!isScrollable) {
            thumbFraction = 1f
            offsetFraction = 0f
            removeCallbacks(hideRunnable)
            alpha = 0f
            invalidate()
            return
        }
        thumbFraction = (extent.toFloat() / range.toFloat()).coerceIn(0.05f, 1f)
        offsetFraction = (offset.toFloat() / maxScroll.toFloat()).coerceIn(0f, 1f)
        if (reveal) {
            revealScrollbar()
            scheduleHide()
        }
        invalidate()
    }

    private fun revealScrollbar() {
        if (!isScrollable) return
        removeCallbacks(hideRunnable)
        animate().cancel()
        if (alpha < 1f) {
            animate().alpha(1f).setDuration(120L).start()
        }
    }

    private fun scheduleHide() {
        removeCallbacks(hideRunnable)
        postDelayed(hideRunnable, 1100L)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!isScrollable || height <= 0) return

        val trackTop = verticalPaddingPx
        val trackBottom = (height - verticalPaddingPx).coerceAtLeast(trackTop + 1f)
        val trackHeight = trackBottom - trackTop
        val right = width - thumbMarginEndPx
        val left = right - thumbWidthPx
        val radius = thumbWidthPx / 2f

        trackRect.set(left, trackTop, right, trackBottom)
        canvas.drawRoundRect(trackRect, radius, radius, trackPaint)

        val thumbHeight = (trackHeight * thumbFraction).coerceIn(minThumbHeightPx, trackHeight)
        val travel = (trackHeight - thumbHeight).coerceAtLeast(0f)
        val thumbTop = trackTop + travel * offsetFraction
        thumbRect.set(left, thumbTop, right, thumbTop + thumbHeight)
        canvas.drawRoundRect(thumbRect, radius, radius, thumbPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isScrollable) return false
        val rv = recyclerView ?: return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                isDragging = true
                parent?.requestDisallowInterceptTouchEvent(true)
                refreshColors()
                revealScrollbar()
                scrubToY(rv, event.y)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (isDragging) {
                    scrubToY(rv, event.y)
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (isDragging) {
                    isDragging = false
                    parent?.requestDisallowInterceptTouchEvent(false)
                    refreshColors()
                    scheduleHide()
                    return true
                }
            }
        }
        return super.onTouchEvent(event)
    }

    private fun scrubToY(rv: RecyclerView, y: Float) {
        val trackTop = verticalPaddingPx
        val trackBottom = (height - verticalPaddingPx).coerceAtLeast(trackTop + 1f)
        val trackHeight = trackBottom - trackTop
        val thumbHeight = (trackHeight * thumbFraction).coerceIn(minThumbHeightPx, trackHeight)
        val travel = (trackHeight - thumbHeight).coerceAtLeast(1f)
        val fraction = ((y - trackTop - thumbHeight / 2f) / travel).coerceIn(0f, 1f)
        offsetFraction = fraction
        val itemCount = rv.adapter?.itemCount ?: 0
        if (itemCount > 1) {
            val targetPos = (fraction * (itemCount - 1)).toInt().coerceIn(0, itemCount - 1)
            val lm = rv.layoutManager as? LinearLayoutManager
            if (lm != null) {
                lm.scrollToPositionWithOffset(targetPos, 0)
            } else {
                rv.scrollToPosition(targetPos)
            }
        }
        invalidate()
    }
}
