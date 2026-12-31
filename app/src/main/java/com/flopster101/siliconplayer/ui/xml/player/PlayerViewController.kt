package com.flopster101.siliconplayer.ui.xml.player

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import com.flopster101.siliconplayer.ui.xml.common.SiliconPopupMenu
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.databinding.ViewPlayerScreenBinding
import com.google.android.material.slider.Slider

class PlayerViewController(
    private val binding: ViewPlayerScreenBinding,
    private val callbacks: Callbacks
) {
    interface Callbacks {
        fun onCollapse()
        fun onOutputRouteClick()
        fun onOpenPlaylist()
        fun onAddToPlaylist()
        fun onAudioEffects()
        fun onChannelControls()
        fun onVisualizations()
        fun onTrackInfo()
        fun onDecoderSettings()
        fun onExportAudio()
        fun onSubtuneClick()
        fun onSeekToSeconds(seconds: Double)
        fun onStop()
        fun onPrevious(forceTrack: Boolean)
        fun onPlayPause()
        fun onNext(forceTrack: Boolean)
        fun onCycleRepeat()
    }

    data class UiState(
        val title: String = "",
        val artistAlbum: String = "",
        val techSummary: String = "",
        val subtuneBadge: String? = null,
        val outputRouteLabel: String = "",
        val showOutputRoutePill: Boolean = true,
        val positionSeconds: Double = 0.0,
        val durationSeconds: Double = 0.0,
        val hasReliableDuration: Boolean = true,
        val isPlaying: Boolean = false,
        val isLoading: Boolean = false,
        val repeatBadge: String? = null,
        val artwork: Bitmap? = null,
    val placeholderIconRes: Int = R.drawable.ic_placeholder_music_note,
        val visualizerActive: Boolean = false
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private var currentState = UiState()
    private var isScrubbing = false
    private var showRemainingTime = false
    private var pendingSeekBusyRunnable: Runnable? = null

    val visualizerSurfaceSlot: FrameLayout
        get() = binding.playerVisualizerSurfaceSlot

    init {
        binding.playerTitle.isSelected = true
        binding.playerBtnCollapse.setOnClickListener { callbacks.onCollapse() }
        binding.playerOutputRoutePill.setOnClickListener { callbacks.onOutputRouteClick() }
        binding.playerBtnPlaylist.setOnClickListener { callbacks.onOpenPlaylist() }
        binding.playerBtnOverflow.setOnClickListener { showOverflowMenu(it) }
        binding.playerSubtuneChip.setOnClickListener { callbacks.onSubtuneClick() }
        binding.playerTotalTime.setOnClickListener {
            showRemainingTime = !showRemainingTime
            updateTimeLabels(currentState.positionSeconds)
        }

        binding.playerBtnStop.setOnClickListener { callbacks.onStop() }
        binding.playerBtnPrev.setOnClickListener { callbacks.onPrevious(forceTrack = false) }
        binding.playerBtnPrev.setOnLongClickListener {
            callbacks.onPrevious(forceTrack = true)
            true
        }
        binding.playerBtnPlayPause.setOnClickListener { callbacks.onPlayPause() }
        binding.playerBtnNext.setOnClickListener { callbacks.onNext(forceTrack = false) }
        binding.playerBtnNext.setOnLongClickListener {
            callbacks.onNext(forceTrack = true)
            true
        }
        binding.playerBtnRepeat.setOnClickListener { callbacks.onCycleRepeat() }

        wireSeekSlider()
    }

    fun render(state: UiState) {
        currentState = state
        binding.playerTitle.text = state.title
        binding.playerArtistAlbum.text = state.artistAlbum
        binding.playerTechSummary.text = state.techSummary
        binding.playerTechSummary.visibility = if (state.techSummary.isNotBlank()) View.VISIBLE else View.GONE

        binding.playerSubtuneChip.visibility = if (state.subtuneBadge != null) View.VISIBLE else View.GONE
        binding.playerSubtuneChip.text = state.subtuneBadge.orEmpty()

        binding.playerOutputRoutePill.visibility =
            if (state.showOutputRoutePill && state.outputRouteLabel.isNotBlank()) View.VISIBLE else View.GONE
        binding.playerOutputRouteLabel.text = state.outputRouteLabel

        if (state.artwork != null && !state.visualizerActive) {
            binding.playerArtworkImage.setImageBitmap(state.artwork)
            binding.playerArtworkImage.visibility = View.VISIBLE
            binding.playerArtworkPlaceholder.visibility = View.GONE
        } else if (!state.visualizerActive) {
            binding.playerArtworkImage.visibility = View.GONE
            binding.playerArtworkPlaceholder.visibility = View.VISIBLE
        } else {
            binding.playerArtworkImage.visibility = View.GONE
            binding.playerArtworkPlaceholder.visibility = View.GONE
        }

        binding.playerPlayLoading.visibility = if (state.isLoading) View.VISIBLE else View.GONE
        binding.playerBtnPlayPause.setIconResource(
            if (state.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        )

        binding.playerRepeatBadge.visibility = if (state.repeatBadge != null) View.VISIBLE else View.GONE
        binding.playerRepeatBadge.text = state.repeatBadge.orEmpty()

        if (!isScrubbing) {
            val maxSec = state.durationSeconds.coerceAtLeast(1.0).toFloat()
            if (binding.playerSeekSlider.valueTo != maxSec) {
                binding.playerSeekSlider.valueTo = maxSec
            }
            binding.playerSeekSlider.value = state.positionSeconds.toFloat().coerceIn(0f, maxSec)
            updateTimeLabels(state.positionSeconds)
        }
    }

    fun markSeekFinished() {
        pendingSeekBusyRunnable?.let(mainHandler::removeCallbacks)
        pendingSeekBusyRunnable = null
        updateTimeLabels(currentState.positionSeconds)
    }

    private fun wireSeekSlider() {
        binding.playerSeekSlider.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(slider: Slider) {
                isScrubbing = true
            }

            override fun onStopTrackingTouch(slider: Slider) {
                isScrubbing = false
                val target = slider.value.toDouble()
                scheduleSeekBusyLabel()
                callbacks.onSeekToSeconds(target)
            }
        })
        binding.playerSeekSlider.addOnChangeListener { _, value, fromUser ->
            if (fromUser) updateTimeLabels(value.toDouble())
        }
        binding.playerSeekSlider.setOnKeyListener { _, keyCode, event ->
            if (event.action != KeyEvent.ACTION_DOWN) return@setOnKeyListener false
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    val target = (currentState.positionSeconds - 5.0).coerceAtLeast(0.0)
                    scheduleSeekBusyLabel()
                    callbacks.onSeekToSeconds(target)
                    true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    val target = (currentState.positionSeconds + 5.0)
                        .coerceAtMost(currentState.durationSeconds.coerceAtLeast(0.0))
                    scheduleSeekBusyLabel()
                    callbacks.onSeekToSeconds(target)
                    true
                }
                else -> false
            }
        }
    }

    // Delays the "Seeking…" label by 250ms so fast seeks never flash.
    private fun scheduleSeekBusyLabel() {
        pendingSeekBusyRunnable?.let(mainHandler::removeCallbacks)
        val runnable = Runnable { binding.playerElapsedTime.text = "Seeking…" }
        pendingSeekBusyRunnable = runnable
        mainHandler.postDelayed(runnable, SEEK_BUSY_DELAY_MS)
    }

    private fun updateTimeLabels(elapsedSeconds: Double) {
        binding.playerElapsedTime.text = formatTime(elapsedSeconds)
        val total = currentState.durationSeconds.coerceAtLeast(0.0)
        val suffix = if (currentState.hasReliableDuration) "" else "?"
        binding.playerTotalTime.text = if (showRemainingTime && total > 0.0) {
            "-${formatTime((total - elapsedSeconds).coerceAtLeast(0.0))}$suffix"
        } else {
            "${formatTime(total)}$suffix"
        }
    }

    private fun showOverflowMenu(anchor: View) {
        SiliconPopupMenu.show(
            anchor,
            listOf(
                SiliconPopupMenu.Entry.Action("Add to playlist…", iconRes = R.drawable.ic_playlist_add) {
                    callbacks.onAddToPlaylist()
                },
                SiliconPopupMenu.Entry.Divider,
                SiliconPopupMenu.Entry.Action("Audio effects", iconRes = R.drawable.ic_tune) {
                    callbacks.onAudioEffects()
                },
                SiliconPopupMenu.Entry.Action("Channel controls", iconRes = R.drawable.ic_airwave) {
                    callbacks.onChannelControls()
                },
                SiliconPopupMenu.Entry.Divider,
                SiliconPopupMenu.Entry.Action("Visualizations", iconRes = R.drawable.ic_graphic_eq) {
                    callbacks.onVisualizations()
                },
                SiliconPopupMenu.Entry.Action("Track and decoder info", iconRes = R.drawable.ic_info) {
                    callbacks.onTrackInfo()
                },
                SiliconPopupMenu.Entry.Action("Decoder settings", iconRes = R.drawable.ic_settings_applications) {
                    callbacks.onDecoderSettings()
                },
                SiliconPopupMenu.Entry.Divider,
                SiliconPopupMenu.Entry.Action(
                    label = "More",
                    iconRes = R.drawable.ic_more_horiz,
                    trailingIconRes = R.drawable.ic_chevron_right
                ) {
                    showOverflowMoreSubmenu(anchor)
                }
            )
        )
    }

    private fun showOverflowMoreSubmenu(anchor: View) {
        SiliconPopupMenu.show(
            anchor,
            listOf(
                SiliconPopupMenu.Entry.Action("More", iconRes = R.drawable.ic_arrow_back) {
                    showOverflowMenu(anchor)
                },
                SiliconPopupMenu.Entry.Divider,
                SiliconPopupMenu.Entry.Action("Export audio…", iconRes = R.drawable.ic_file_download) {
                    callbacks.onExportAudio()
                }
            )
        )
    }

    private fun formatTime(seconds: Double): String {
        val totalSec = seconds.toLong().coerceAtLeast(0L)
        val hrs = totalSec / 3600
        val mins = (totalSec % 3600) / 60
        val secs = totalSec % 60
        return if (hrs > 0) "%d:%02d:%02d".format(hrs, mins, secs) else "%d:%02d".format(mins, secs)
    }

    companion object {
        private const val SEEK_BUSY_DELAY_MS = 250L
    }
}
