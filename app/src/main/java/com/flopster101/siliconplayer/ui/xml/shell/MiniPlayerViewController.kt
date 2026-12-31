package com.flopster101.siliconplayer.ui.xml.shell

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.MotionEvent
import android.view.View
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.databinding.ViewMiniPlayerBinding
import kotlin.math.abs

class MiniPlayerViewController(
    private val binding: ViewMiniPlayerBinding,
    private val callbacks: Callbacks
) {
    interface Callbacks {
        fun onExpand()
        fun onPlayPause()
        fun onStop()
        fun onPrevious()
        fun onNext()
        fun onDismissWhenPaused()
    }

    data class UiState(
        val visible: Boolean = false,
        val title: String = "",
        val artist: String = "",
        val metaLine: String = "",
        val isPlaying: Boolean = false,
        val isLoading: Boolean = false,
        val progressFraction: Float = 0f,
        val artwork: Bitmap? = null,
        val placeholderIconRes: Int = R.drawable.ic_placeholder_music_note
    )

    private var currentState = UiState()
    private var downX = 0f
    private var downY = 0f

    init {
        binding.miniBackdropScrim.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.TRANSPARENT, Color.argb(82, 0, 0, 0))
        )
        binding.miniPlayerCard.setOnClickListener { callbacks.onExpand() }
        binding.miniBtnStop.setOnClickListener { callbacks.onStop() }
        binding.miniBtnPrev.setOnClickListener { callbacks.onPrevious() }
        binding.miniBtnPlayPause.setOnClickListener { callbacks.onPlayPause() }
        binding.miniBtnNext.setOnClickListener { callbacks.onNext() }
        attachSwipeGestures()
    }

    fun render(state: UiState) {
        currentState = state
        binding.miniPlayerRoot.visibility = if (state.visible) View.VISIBLE else View.GONE
        if (!state.visible) return

        binding.miniTitle.text = state.title
        binding.miniArtist.text = state.artist
        binding.miniArtist.visibility = if (state.artist.isNotBlank()) View.VISIBLE else View.GONE
        binding.miniMeta.text = state.metaLine

        if (state.artwork != null) {
            binding.miniArtworkImage.setImageBitmap(state.artwork)
            binding.miniArtworkImage.visibility = View.VISIBLE
            binding.miniArtworkPlaceholder.visibility = View.GONE
        } else {
            binding.miniArtworkImage.visibility = View.GONE
            binding.miniArtworkPlaceholder.setImageResource(state.placeholderIconRes)
            binding.miniArtworkPlaceholder.visibility = View.VISIBLE
        }

        binding.miniPlayLoading.visibility = if (state.isLoading) View.VISIBLE else View.GONE
        binding.miniBtnPlayPause.visibility = if (state.isLoading) View.INVISIBLE else View.VISIBLE
        binding.miniBtnPlayPause.setImageResource(
            if (state.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        )
        binding.miniProgressBar.progress = (state.progressFraction.coerceIn(0f, 1f) * 1000f).toInt()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachSwipeGestures() {
        val density = binding.root.resources.displayMetrics.density
        val expandThresholdPx = 112f * density
        val dismissThresholdPx = 65f * density

        binding.miniPlayerCard.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (abs(dy) > abs(dx) && dy < 0f) {
                        v.translationY = dy.coerceAtLeast(-expandThresholdPx)
                        true
                    } else if (!currentState.isPlaying && abs(dx) > abs(dy)) {
                        v.translationX = dx
                        true
                    } else {
                        false
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val dy = event.rawY - downY
                    val dx = event.rawX - downX
                    v.animate().translationX(0f).translationY(0f).setDuration(160L).start()
                    when {
                        dy < -expandThresholdPx * 0.5f -> {
                            callbacks.onExpand()
                            true
                        }
                        !currentState.isPlaying && abs(dx) > dismissThresholdPx -> {
                            callbacks.onDismissWhenPaused()
                            true
                        }
                        else -> false
                    }
                }
                else -> false
            }
        }
    }
}
