package com.flopster101.siliconplayer.ui.xml.common

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.TransitionDrawable
import android.view.View
import android.view.animation.PathInterpolator
import android.widget.ImageView
import android.widget.TextView

internal object PlayerAnimations {
    val LINEAR_OUT_SLOW_IN = PathInterpolator(0f, 0f, 0.2f, 1f)
    const val ARTWORK_CROSSFADE_MS = 300L

    class Token {
        private var value = 0L
        fun next(): Long = ++value
        fun matches(candidate: Long): Boolean = value == candidate
        fun invalidate() {
            value++
        }
    }

    fun cancelTextSwap(view: View, token: Token) {
        token.invalidate()
        view.animate().cancel()
        view.alpha = 1f
    }

    fun animateTextSwap(
        view: TextView,
        nextText: String,
        fadeOutMs: Long,
        fadeInMs: Long,
        fadeInDelayMs: Long,
        token: Token
    ) {
        val current = token.next()
        view.animate().cancel()
        view.animate()
            .alpha(0f)
            .setDuration(fadeOutMs)
            .withEndAction {
                if (!token.matches(current)) return@withEndAction
                view.text = nextText
                view.animate()
                    .alpha(1f)
                    .setStartDelay(fadeInDelayMs)
                    .setDuration(fadeInMs)
                    .start()
            }
            .start()
    }

    fun animateFadeVisibility(
        view: View,
        visible: Boolean,
        fadeInMs: Long,
        fadeOutMs: Long,
        animate: Boolean,
        token: Token,
        hiddenVisibility: Int = View.GONE,
        targetAlpha: Float = 1f,
        startDelayMs: Long = 0L
    ) {
        val current = token.next()
        view.animate().cancel()
        if (!animate) {
            view.alpha = targetAlpha
            view.visibility = if (visible) View.VISIBLE else hiddenVisibility
            return
        }
        if (visible) {
            if (view.visibility != View.VISIBLE) {
                view.alpha = 0f
                view.visibility = View.VISIBLE
            }
            view.animate()
                .alpha(targetAlpha)
                .setStartDelay(startDelayMs)
                .setDuration(fadeInMs)
                .start()
        } else if (view.visibility == View.VISIBLE) {
            view.animate()
                .alpha(0f)
                .setStartDelay(0L)
                .setDuration(fadeOutMs)
                .withEndAction {
                    if (!token.matches(current)) return@withEndAction
                    view.visibility = hiddenVisibility
                    view.alpha = targetAlpha
                }
                .start()
        }
    }

    fun animatePlayPauseSwap(
        iconView: ImageView,
        spinner: View,
        iconRes: Int,
        isLoading: Boolean,
        loadingChanged: Boolean,
        animate: Boolean,
        token: Token,
        iconHiddenVisibility: Int = View.GONE,
        iconTargetAlpha: Float = 1f
    ) {
        val current = token.next()
        iconView.animate().cancel()
        spinner.animate().cancel()
        if (!animate) {
            iconView.setImageResource(iconRes)
            iconView.alpha = iconTargetAlpha
            spinner.alpha = 1f
            spinner.visibility = if (isLoading) View.VISIBLE else View.GONE
            iconView.visibility = if (isLoading) iconHiddenVisibility else View.VISIBLE
            return
        }
        if (loadingChanged) {
            if (isLoading) {
                iconView.animate()
                    .alpha(0f)
                    .setDuration(120L)
                    .withEndAction {
                        if (!token.matches(current)) return@withEndAction
                        iconView.visibility = iconHiddenVisibility
                        iconView.alpha = iconTargetAlpha
                    }
                    .start()
                spinner.alpha = 0f
                spinner.visibility = View.VISIBLE
                spinner.animate().alpha(1f).setDuration(180L).start()
            } else {
                spinner.animate()
                    .alpha(0f)
                    .setDuration(120L)
                    .withEndAction {
                        if (!token.matches(current)) return@withEndAction
                        spinner.visibility = View.GONE
                        spinner.alpha = 1f
                    }
                    .start()
                iconView.setImageResource(iconRes)
                iconView.alpha = 0f
                iconView.visibility = View.VISIBLE
                iconView.animate().alpha(iconTargetAlpha).setDuration(180L).start()
            }
            return
        }
        iconView.animate()
            .alpha(0f)
            .setDuration(90L)
            .withEndAction {
                if (!token.matches(current)) return@withEndAction
                iconView.setImageResource(iconRes)
                iconView.animate().alpha(iconTargetAlpha).setDuration(120L).start()
            }
            .start()
    }

    fun crossfadeBitmap(
        imageView: ImageView,
        prevBitmap: Bitmap?,
        nextBitmap: Bitmap,
        animate: Boolean,
        hadPreviousImage: Boolean,
        durationMs: Long = ARTWORK_CROSSFADE_MS
    ) {
        val validPrev = prevBitmap?.takeUnless { it.isRecycled }
        val scaledDurationMs = (durationMs * XmlAnimationScale.get(imageView.context)).toLong()
        val canAnimate = animate && scaledDurationMs > 0L
        if (canAnimate && validPrev != null && validPrev !== nextBitmap) {
            val res = imageView.resources
            val transition = TransitionDrawable(
                arrayOf(BitmapDrawable(res, validPrev), BitmapDrawable(res, nextBitmap))
            ).apply { isCrossFadeEnabled = true }
            imageView.setImageDrawable(transition)
            imageView.alpha = 1f
            imageView.visibility = View.VISIBLE
            transition.startTransition(scaledDurationMs.toInt())
        } else {
            imageView.setImageBitmap(nextBitmap)
            if (canAnimate && !hadPreviousImage) {
                imageView.alpha = 0f
                imageView.visibility = View.VISIBLE
                imageView.animate().alpha(1f).setDuration(durationMs).start()
            } else {
                imageView.alpha = 1f
                imageView.visibility = View.VISIBLE
            }
        }
    }
}
