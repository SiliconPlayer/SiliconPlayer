package com.flopster101.siliconplayer.ui.xml.visualization

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.SurfaceView
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.RepeatMode
import com.flopster101.siliconplayer.VisualizationMode
import com.flopster101.siliconplayer.databinding.ViewFullscreenVisualizationBinding
import com.flopster101.siliconplayer.ui.xml.dialogs.VisualizationPickerXmlDialogs
import com.google.android.material.slider.Slider
import java.util.Locale
import kotlin.math.abs

class FullscreenVisualizationXmlController(
    private val activity: Activity,
    private val binding: ViewFullscreenVisualizationBinding,
    private val callbacks: Callbacks
) {
    interface Callbacks {
        fun onExitFullscreen()
        fun onPlay()
        fun onPause()
        fun onPreviousTrack()
        fun onNextTrack()
        fun onPreviousSubtune()
        fun onNextSubtune()
        fun onSeek(positionSeconds: Double)
        fun onStopAndClear()
        fun onCycleRepeatMode()
        fun onCycleVisualizationMode()
        fun onSelectVisualizationMode(mode: VisualizationMode)
        fun onVisualizerAction()
    }

    data class UiState(
        val isFullscreen: Boolean = false,
        val displayTitle: String = "",
        val displayArtistAlbum: String = "",
        val isPlaying: Boolean = false,
        val canPrevious: Boolean = true,
        val canNext: Boolean = true,
        val hasSubtuneBefore: Boolean = false,
        val hasSubtuneAfter: Boolean = false,
        val positionSeconds: Double = 0.0,
        val durationSeconds: Double = 0.0,
        val hasReliableDuration: Boolean = true,
        val canSeek: Boolean = true,
        val repeatMode: RepeatMode = RepeatMode.None,
        val visualizationMode: VisualizationMode = VisualizationMode.Off,
        val availableModes: List<VisualizationMode> = emptyList(),
        val tickerEnabled: Boolean = true,
        val tickerDurationSeconds: Int = 5,
        val tickerTrackKey: String? = null,
        val tickerFormatLabel: String? = null
    )

    val surfaceView: SurfaceView get() = binding.visualizationSurface

    private val handler = Handler(Looper.getMainLooper())
    private var controlsVisible = true
    private var isSeeking = false
    private var lastTrackKey: String? = null
    private var currentState: UiState? = null
    private var appliedFullscreen = false

    private val hideChromeRunnable = Runnable { setControlsVisible(false, animated = true) }
    private val hideTickerRunnable = Runnable {
        binding.tickerCard.animate().alpha(0f).setDuration(220L).withEndAction {
            binding.tickerCard.isVisible = false
        }.start()
    }

    private val gestureDetector = GestureDetector(
        activity,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapUp(e: MotionEvent): Boolean {
                setControlsVisible(!controlsVisible, animated = true)
                return true
            }

            override fun onFling(
                e1: MotionEvent?,
                e2: MotionEvent,
                velocityX: Float,
                velocityY: Float
            ): Boolean {
                val start = e1 ?: return false
                val dx = e2.x - start.x
                val dy = e2.y - start.y
                val threshold = activity.resources.displayMetrics.widthPixels * 0.30f
                val state = currentState ?: return false
                if (abs(dx) > abs(dy) && abs(dx) >= threshold) {
                    if (dx < 0 && state.canNext) {
                        callbacks.onNextTrack()
                        return true
                    } else if (dx > 0 && state.canPrevious) {
                        callbacks.onPreviousTrack()
                        return true
                    }
                }
                return false
            }
        }
    )

    init {
        binding.bottomChrome.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.TRANSPARENT, Color.argb(100, 0, 0, 0), Color.argb(172, 0, 0, 0))
        )
        setupInsets()
        setupListeners()
    }

    private fun setupInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.fullscreenRoot) { _, insets ->
            val safe = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val dp12 = (12 * activity.resources.displayMetrics.density).toInt()
            val dp16 = (16 * activity.resources.displayMetrics.density).toInt()

            (binding.tickerCard.layoutParams as? FrameLayout.LayoutParams)?.let { lp ->
                lp.topMargin = safe.top + dp12
                lp.marginStart = safe.left + dp12
                binding.tickerCard.layoutParams = lp
            }
            (binding.btnExitFullscreen.layoutParams as? FrameLayout.LayoutParams)?.let { lp ->
                lp.topMargin = safe.top + dp12
                lp.marginEnd = safe.right + dp12
                binding.btnExitFullscreen.layoutParams = lp
            }
            binding.bottomChrome.updatePadding(
                left = safe.left + dp16,
                right = safe.right + dp16,
                bottom = safe.bottom + dp12
            )
            insets
        }
    }

    private fun setupListeners() {
        binding.fullscreenRoot.setOnTouchListener { _, event ->
            gestureDetector.onTouchEvent(event)
            true
        }
        binding.btnExitFullscreen.setOnClickListener { callbacks.onExitFullscreen() }
        binding.btnPlayPause.setOnClickListener {
            bumpAutoHide()
            if (currentState?.isPlaying == true) callbacks.onPause() else callbacks.onPlay()
        }
        binding.btnPrevious.setOnClickListener {
            bumpAutoHide()
            if (currentState?.hasSubtuneBefore == true) callbacks.onPreviousSubtune() else callbacks.onPreviousTrack()
        }
        binding.btnNext.setOnClickListener {
            bumpAutoHide()
            if (currentState?.hasSubtuneAfter == true) callbacks.onNextSubtune() else callbacks.onNextTrack()
        }
        binding.btnStop.setOnClickListener {
            bumpAutoHide()
            callbacks.onStopAndClear()
        }
        binding.btnRepeat.setOnClickListener {
            bumpAutoHide()
            callbacks.onCycleRepeatMode()
        }
        binding.btnPrevVisMode.setOnClickListener {
            bumpAutoHide()
            stepVisualizationMode(-1)
        }
        binding.btnNextVisMode.setOnClickListener {
            bumpAutoHide()
            stepVisualizationMode(1)
        }
        binding.btnVisModeAction.setOnClickListener {
            bumpAutoHide()
            callbacks.onVisualizerAction()
        }
        binding.btnVisModeAction.setOnLongClickListener {
            bumpAutoHide()
            callbacks.onCycleVisualizationMode()
            true
        }
        binding.seekSlider.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                isSeeking = true
                bumpAutoHide()
                binding.tvPositionTime.text = formatClock(value.toDouble())
            }
        }
        binding.seekSlider.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(slider: Slider) {
                isSeeking = true
                handler.removeCallbacks(hideChromeRunnable)
            }

            override fun onStopTrackingTouch(slider: Slider) {
                isSeeking = false
                callbacks.onSeek(slider.value.toDouble())
                bumpAutoHide()
            }
        })
    }

    fun render(state: UiState) {
        currentState = state
        binding.fullscreenRoot.isVisible = state.isFullscreen
        if (state.isFullscreen != appliedFullscreen) {
            appliedFullscreen = state.isFullscreen
            applyImmersiveBars(state.isFullscreen)
            if (state.isFullscreen) {
                setControlsVisible(true, animated = false)
                bumpAutoHide()
            } else {
                release()
                return
            }
        }
        if (!state.isFullscreen) return

        binding.tvTrackTitle.text = state.displayTitle
        binding.tvArtistAlbum.text = state.displayArtistAlbum
        binding.tvArtistAlbum.isVisible = state.displayArtistAlbum.isNotBlank()
        binding.tvVisModeLabel.text = state.visualizationMode.label
        binding.ivVisModeIcon.setImageResource(
            VisualizationPickerXmlDialogs.modeIconRes(state.visualizationMode)
        )

        binding.btnPlayPause.setIconResource(
            if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play_arrow
        )
        binding.btnPrevious.isEnabled = state.canPrevious || state.hasSubtuneBefore
        binding.btnNext.isEnabled = state.canNext || state.hasSubtuneAfter

        val durationLabel = if (state.durationSeconds > 0.0) {
            val base = formatClock(state.durationSeconds)
            if (state.hasReliableDuration) base else "$base?"
        } else {
            "--:--?"
        }
        binding.tvDurationTime.text = durationLabel
        if (!isSeeking) {
            binding.tvPositionTime.text = formatClock(state.positionSeconds)
            val maxSec = state.durationSeconds.coerceAtLeast(1.0).toFloat()
            val posSec = state.positionSeconds.toFloat().coerceIn(0f, maxSec)
            binding.seekSlider.isVisible = state.canSeek && state.durationSeconds > 0.0
            binding.readOnlyProgress.isVisible = !binding.seekSlider.isVisible
            if (binding.seekSlider.isVisible) {
                binding.seekSlider.valueFrom = 0f
                binding.seekSlider.valueTo = maxSec
                binding.seekSlider.value = posSec
            } else {
                binding.readOnlyProgress.max = 1000
                binding.readOnlyProgress.setProgressCompat(((posSec / maxSec) * 1000f).toInt(), false)
            }
        }

        val badge = when (state.repeatMode) {
            RepeatMode.Track -> "1"
            RepeatMode.Subtune -> "S"
            RepeatMode.Playlist -> "P"
            else -> null
        }
        binding.tvRepeatBadge.isVisible = badge != null
        binding.tvRepeatBadge.text = badge.orEmpty()
        binding.btnRepeat.alpha = if (state.repeatMode == RepeatMode.None) 0.55f else 1f

        if (state.tickerEnabled && state.tickerTrackKey != null && state.tickerTrackKey != lastTrackKey) {
            lastTrackKey = state.tickerTrackKey
            showTicker(state, durationLabel)
        }
    }

    private fun showTicker(state: UiState, durationLabel: String) {
        handler.removeCallbacks(hideTickerRunnable)
        binding.tickerTitle.text = state.displayTitle
        binding.tickerArtistAlbum.text = state.displayArtistAlbum
        binding.tickerArtistAlbum.isVisible = state.displayArtistAlbum.isNotBlank()
        val hasFormat = !state.tickerFormatLabel.isNullOrBlank()
        binding.tickerFormatBadge.isVisible = hasFormat
        binding.tickerFormatBadge.text = state.tickerFormatLabel.orEmpty()
        binding.tickerDuration.isVisible = durationLabel.isNotBlank()
        binding.tickerDuration.text = durationLabel
        binding.tickerMetaRow.isVisible = hasFormat || durationLabel.isNotBlank()

        binding.tickerCard.alpha = 0f
        binding.tickerCard.isVisible = true
        binding.tickerCard.animate().alpha(1f).setDuration(200L).start()
        handler.postDelayed(hideTickerRunnable, state.tickerDurationSeconds.coerceIn(2, 15) * 1000L)
    }

    private fun stepVisualizationMode(delta: Int) {
        val state = currentState ?: return
        val modes = state.availableModes.filter { it != VisualizationMode.Off }
        if (modes.isEmpty()) return
        val idx = modes.indexOf(state.visualizationMode)
        val nextIdx = if (idx < 0) 0 else (idx + delta + modes.size) % modes.size
        callbacks.onSelectVisualizationMode(modes[nextIdx])
    }

    private fun setControlsVisible(visible: Boolean, animated: Boolean) {
        controlsVisible = visible
        handler.removeCallbacks(hideChromeRunnable)
        val targetAlpha = if (visible) 1f else 0f
        if (animated) {
            if (visible) {
                binding.bottomChrome.isVisible = true
                binding.btnExitFullscreen.isVisible = true
            }
            binding.bottomChrome.animate().alpha(targetAlpha).setDuration(180L).withEndAction {
                if (!visible) binding.bottomChrome.isVisible = false
            }.start()
            binding.btnExitFullscreen.animate().alpha(targetAlpha).setDuration(180L).withEndAction {
                if (!visible) binding.btnExitFullscreen.isVisible = false
            }.start()
        } else {
            binding.bottomChrome.alpha = targetAlpha
            binding.bottomChrome.isVisible = visible
            binding.btnExitFullscreen.alpha = targetAlpha
            binding.btnExitFullscreen.isVisible = visible
        }
        if (visible) bumpAutoHide()
    }

    private fun bumpAutoHide() {
        handler.removeCallbacks(hideChromeRunnable)
        handler.postDelayed(hideChromeRunnable, 4000L)
    }

    private fun applyImmersiveBars(fullscreen: Boolean) {
        val window = activity.window
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (fullscreen) {
            WindowCompat.setDecorFitsSystemWindows(window, false)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val attrs = window.attributes
                attrs.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                window.attributes = attrs
            }
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val attrs = window.attributes
                attrs.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
                window.attributes = attrs
            }
            WindowCompat.setDecorFitsSystemWindows(window, true)
            controller.show(WindowInsetsCompat.Type.systemBars())
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        window.decorView.requestApplyInsets()
    }

    fun release() {
        handler.removeCallbacksAndMessages(null)
    }

    private fun formatClock(seconds: Double): String {
        val total = seconds.toLong().coerceAtLeast(0L)
        val mins = total / 60L
        val secs = total % 60L
        return String.format(Locale.US, "%d:%02d", mins, secs)
    }
}
