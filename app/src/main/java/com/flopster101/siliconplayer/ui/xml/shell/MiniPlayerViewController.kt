package com.flopster101.siliconplayer.ui.xml.shell

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.MotionEvent
import android.view.View
import androidx.core.graphics.ColorUtils
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.databinding.ViewMiniPlayerBinding
import com.flopster101.siliconplayer.ui.xml.common.SiliconTypeface
import com.google.android.material.color.MaterialColors
import com.google.android.material.shape.CornerFamily
import com.google.android.material.shape.ShapeAppearanceModel
import kotlin.math.abs
import kotlin.math.roundToInt

class MiniPlayerViewController(
    private val binding: ViewMiniPlayerBinding,
    private val callbacks: Callbacks
) {
    interface Callbacks {
        fun onExpand()
        fun onPlayPause()
        fun onStop()
        fun onPrevious(forceTrack: Boolean)
        fun onNext(forceTrack: Boolean)
        fun onDismissWhenPaused()
        fun onExpandPreviewProgress(progress: Float)
        fun onExpandPreviewCommit()
    }

    data class UiState(
        val visible: Boolean = false,
        val title: String = "",
        val artist: String = "",
        val metaLine: String = "",
        val isPlaying: Boolean = false,
        val isLoading: Boolean = false,
        val showMetadataLoading: Boolean = false,
        val canPlayPause: Boolean = true,
        val canPrevious: Boolean = false,
        val canNext: Boolean = false,
        val progressFraction: Float = 0f,
        val artwork: Bitmap? = null,
        val placeholderIconRes: Int = R.drawable.ic_placeholder_music_note,
        val artworkCornerRadiusDp: Int = 16
    )

    private var currentState = UiState()
    private var downX = 0f
    private var downY = 0f
    private var dragged = false
    private var verticalDrag = false
    private var horizontalDrag = false
    private var previewProgress = 0f
    private var previewSettling = false
    private var previewAnimator: android.animation.ValueAnimator? = null
    private var suppressNextClick = false
    private val density = binding.root.resources.displayMetrics.density
    private val expandThresholdPx = 112f * density
    private val expandPreviewDistancePx =
        binding.root.resources.displayMetrics.heightPixels * 0.72f
    private val previewLiftPx = 28f * density

    init {
        val surface = MaterialColors.getColor(binding.miniPlayerCard, com.google.android.material.R.attr.colorSurface)
        binding.miniPlayerCard.setCardBackgroundColor(ColorUtils.setAlphaComponent(surface, (0.98f * 255).roundToInt()))
        val cardRadius = binding.root.resources.getDimension(R.dimen.radius_dialog)
        binding.miniBackdropScrim.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.TRANSPARENT, Color.argb(82, 0, 0, 0))
        ).apply {
            cornerRadii = floatArrayOf(0f, 0f, 0f, 0f, cardRadius, cardRadius, cardRadius, cardRadius)
        }
        SiliconTypeface.applyWeight(binding.miniTitle, 500, "title-small", 500)
        binding.miniPlayerCard.setOnClickListener { callbacks.onExpand() }
        binding.miniBtnStop.setOnClickListener { callbacks.onStop() }
        binding.miniBtnPrev.setOnClickListener { callbacks.onPrevious(forceTrack = false) }
        binding.miniBtnPrev.setOnLongClickListener {
            callbacks.onPrevious(forceTrack = true)
            true
        }
        binding.miniBtnPlayPause.setOnClickListener { callbacks.onPlayPause() }
        binding.miniBtnNext.setOnClickListener { callbacks.onNext(forceTrack = false) }
        binding.miniBtnNext.setOnLongClickListener {
            callbacks.onNext(forceTrack = true)
            true
        }
        attachSwipeGestures()
    }

    fun render(state: UiState) {
        currentState = state
        binding.miniPlayerRoot.visibility = if (state.visible) View.VISIBLE else View.GONE
        if (!state.visible) {
            previewAnimator?.cancel()
            previewAnimator = null
            previewSettling = false
            previewProgress = 0f
            binding.miniPlayerCard.translationX = 0f
            binding.miniPlayerCard.translationY = 0f
            binding.miniPlayerCard.alpha = 1f
            binding.miniBackdropScrim.translationX = 0f
            binding.miniBackdropScrim.translationY = 0f
            binding.miniBackdropScrim.alpha = 1f
            return
        }

        binding.miniTitle.text = state.title
        binding.miniArtist.text = state.artist
        binding.miniMeta.text = state.metaLine
        binding.miniMetadataText.visibility = if (state.showMetadataLoading) View.GONE else View.VISIBLE
        binding.miniMetadataSkeleton.visibility = if (state.showMetadataLoading) View.VISIBLE else View.GONE

        if (state.artwork != null) {
            binding.miniArtworkImage.setImageBitmap(state.artwork)
            binding.miniArtworkImage.visibility = View.VISIBLE
            binding.miniArtworkPlaceholder.visibility = View.GONE
        } else {
            binding.miniArtworkImage.visibility = View.GONE
            binding.miniArtworkPlaceholder.setImageResource(state.placeholderIconRes)
            binding.miniArtworkPlaceholder.visibility = View.VISIBLE
        }
        val density = binding.root.resources.displayMetrics.density
        val cornerRatio = state.artworkCornerRadiusDp.coerceIn(0, 48) / 48f
        val cornerRadiusPx = 23f * cornerRatio * density
        binding.miniArtworkContainer.radius = cornerRadiusPx
        binding.miniArtworkImage.shapeAppearanceModel = ShapeAppearanceModel.builder()
            .setAllCorners(CornerFamily.ROUNDED, cornerRadiusPx)
            .build()

        val loading = state.isLoading
        binding.miniPlayLoading.visibility = if (loading) View.VISIBLE else View.GONE
        binding.miniBtnPlayPause.visibility = if (loading) View.INVISIBLE else View.VISIBLE
        binding.miniBtnPlayPause.setImageResource(
            if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play_arrow
        )
        binding.miniBtnPlayPause.contentDescription = if (state.isPlaying) "Pause" else "Play"
        binding.miniBtnPrev.contentDescription = "Previous track"
        binding.miniBtnNext.contentDescription = "Next track"
        binding.miniBtnStop.contentDescription = "Stop"
        val playEnabled = state.canPlayPause && !loading
        binding.miniBtnPlayPause.isEnabled = playEnabled
        binding.miniBtnPlayPause.alpha = if (playEnabled) 1f else 0.38f
        binding.miniBtnPrev.isEnabled = state.canPrevious
        binding.miniBtnPrev.alpha = if (state.canPrevious) 1f else 0.38f
        binding.miniBtnNext.isEnabled = state.canNext
        binding.miniBtnNext.alpha = if (state.canNext) 1f else 0.38f
        binding.miniProgressBar.progress = (state.progressFraction.coerceIn(0f, 1f) * 1000f).toInt()
    }

    private fun applyPreviewProgress(progress: Float) {
        val clamped = progress.coerceIn(0f, 1f)
        previewProgress = clamped
        val alpha = (1f - clamped).coerceIn(0f, 1f)
        val translationY = -previewLiftPx * clamped
        binding.miniPlayerCard.alpha = alpha
        binding.miniPlayerCard.translationY = translationY
        binding.miniBackdropScrim.alpha = alpha
        binding.miniBackdropScrim.translationY = translationY
        callbacks.onExpandPreviewProgress(clamped)
    }

    private fun resetPreviewVisuals(clearProgress: Boolean = true) {
        binding.miniPlayerCard.alpha = 1f
        binding.miniPlayerCard.translationY = 0f
        binding.miniBackdropScrim.alpha = 1f
        binding.miniBackdropScrim.translationY = 0f
        if (clearProgress) {
            previewProgress = 0f
            callbacks.onExpandPreviewProgress(0f)
        }
    }

    private fun animatePreviewTo(from: Float, to: Float, durationMs: Long, end: () -> Unit) {
        previewAnimator?.cancel()
        val animator = android.animation.ValueAnimator.ofFloat(from, to)
        animator.duration = durationMs
        animator.interpolator = android.view.animation.PathInterpolator(0f, 0f, 0.2f, 1f)
        animator.addUpdateListener { anim ->
            applyPreviewProgress((anim.animatedValue as Float))
        }
        animator.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) {
                previewAnimator = null
                end()
            }
        })
        previewAnimator = animator
        animator.start()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachSwipeGestures() {
        val slop = 8f * density
        val dismissThresholdPx = 65f * density

        binding.miniPlayerCard.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (previewSettling) return@setOnTouchListener true
                    downX = event.rawX
                    downY = event.rawY
                    dragged = false
                    verticalDrag = false
                    horizontalDrag = false
                    v.animate().cancel()
                    binding.miniBackdropScrim.animate().cancel()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (previewSettling) return@setOnTouchListener true
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (!dragged && (abs(dx) > slop || abs(dy) > slop)) {
                        dragged = true
                        verticalDrag = abs(dy) >= abs(dx)
                        horizontalDrag = !verticalDrag && !currentState.isPlaying
                        if (!verticalDrag && !horizontalDrag) {
                            dragged = false
                        }
                    }
                    if (dragged) {
                        if (verticalDrag) {
                            val upward = (downY - event.rawY).coerceAtLeast(0f)
                            if (upward > 0f || previewProgress > 0f) {
                                suppressNextClick = true
                                applyPreviewProgress(
                                    (upward / expandPreviewDistancePx).coerceIn(0f, 1f)
                                )
                            }
                        } else if (horizontalDrag) {
                            v.translationX = dx
                            binding.miniBackdropScrim.translationX = dx
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (previewSettling) return@setOnTouchListener true
                    val dy = event.rawY - downY
                    val dx = event.rawX - downX
                    if (dragged && verticalDrag) {
                        val upward = (downY - event.rawY).coerceAtLeast(0f)
                        val releaseProgress = (upward / expandPreviewDistancePx).coerceIn(0f, 1f)
                        if (upward >= expandThresholdPx) {
                            previewSettling = true
                            val remainingProgress = (1f - releaseProgress).coerceIn(0f, 1f)
                            val duration = (200f + 160f * remainingProgress).toLong()
                            animatePreviewTo(releaseProgress, 1f, duration) {
                                previewSettling = false
                                previewProgress = 0f
                                resetPreviewVisuals()
                                callbacks.onExpandPreviewCommit()
                            }
                        } else {
                            previewSettling = true
                            val duration = (200f + 160f * releaseProgress).toLong()
                            animatePreviewTo(releaseProgress, 0f, duration) {
                                previewSettling = false
                                previewProgress = 0f
                                resetPreviewVisuals()
                            }
                        }
                        dragged = false
                        return@setOnTouchListener true
                    }
                    if (!dragged) {
                        if (suppressNextClick) {
                            suppressNextClick = false
                        } else {
                            v.translationX = 0f
                            v.translationY = 0f
                            binding.miniBackdropScrim.translationX = 0f
                            binding.miniBackdropScrim.translationY = 0f
                            v.performClick()
                        }
                    } else {
                        v.animate().translationX(0f).translationY(0f).setDuration(160L).start()
                        binding.miniBackdropScrim.animate().translationX(0f).translationY(0f).setDuration(160L).start()
                        if (horizontalDrag && abs(dx) > dismissThresholdPx) {
                            callbacks.onDismissWhenPaused()
                        }
                    }
                    dragged = false
                    true
                }
                else -> true
            }
        }
    }
}
