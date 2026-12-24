package com.flopster101.siliconplayer.ui.xml.player

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.SystemClock
import android.os.Looper
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.RepeatMode
import com.flopster101.siliconplayer.VisualizationMode
import com.flopster101.siliconplayer.databinding.ViewPlayerScreenBinding
import com.flopster101.siliconplayer.formatTime
import com.flopster101.siliconplayer.ui.xml.common.RadialGradientDrawable
import com.flopster101.siliconplayer.ui.xml.common.SiliconPopupMenu
import com.flopster101.siliconplayer.ui.xml.common.SiliconTypeface
import com.google.android.material.color.MaterialColors
import com.google.android.material.slider.Slider
import kotlin.math.roundToInt

class PlayerViewController(
    private val binding: ViewPlayerScreenBinding,
    private val callbacks: Callbacks
) {
    interface Callbacks {
        fun onCollapse()
        fun onCollapseFromSwipe()
        fun onOutputRouteClick()
        fun onOpenPlaylist()
        fun onToggleFavorite()
        fun onSubtuneClick()
        fun onAddToPlaylist()
        fun onAudioEffects()
        fun onChannelControls()
        fun onVisualizations()
        fun onTrackInfo()
        fun onDecoderSettings()
        fun onExportAudio()
        fun onSeekToSeconds(seconds: Double)
        fun onStop()
        fun onPrevious(forceTrack: Boolean)
        fun onPlayPause()
        fun onNext(forceTrack: Boolean)
        fun onCycleRepeat()
        fun onEnterFullscreen()
        fun onSwipePreviousTrack()
        fun onSwipeNextTrack()
        fun onSelectVisualizationMode(mode: VisualizationMode)
        fun onVisualizerAction()
        fun onOpenVisualizationPicker()
    }

    data class UiState(
        val title: String = "No track loaded",
        val artistAlbum: String = "Unknown",
        val filenameLine: String? = null,
        val techLines: List<String> = emptyList(),
        val subtuneBadge: String? = null,
        val subtuneTitleClickable: Boolean = false,
        val showFavorite: Boolean = false,
        val isFavorited: Boolean = false,
        val outputRouteLabel: String? = null,
        val outputRouteIconRes: Int = R.drawable.ic_volume_up,
        val showOutputRoutePill: Boolean = true,
        val positionSeconds: Double = 0.0,
        val durationSeconds: Double = 0.0,
        val hasReliableDuration: Boolean = true,
        val canSeek: Boolean = false,
        val isLoopPointRepeat: Boolean = false,
        val isPlaying: Boolean = false,
        val isLoading: Boolean = false,
        val seekInProgress: Boolean = false,
        val canPlayPause: Boolean = false,
        val canPrevious: Boolean = false,
        val canNext: Boolean = false,
        val useSubtuneTransport: Boolean = false,
        val canCycleRepeatMode: Boolean = true,
        val repeatMode: RepeatMode = RepeatMode.None,
        val canOpenPlaylistSelector: Boolean = false,
        val canOpenSubtunes: Boolean = false,
        val canOpenDecoderSettings: Boolean = false,
        val artwork: Bitmap? = null,
        val placeholderIconRes: Int = R.drawable.ic_placeholder_music_note,
        val visualizerActive: Boolean = false,
        val visualizationMode: VisualizationMode = VisualizationMode.Off,
        val availableVisualizationModes: List<VisualizationMode> = emptyList(),
        val visualizationWorkingModes: List<VisualizationMode> = emptyList(),
        val canOpenVisualizationPicker: Boolean = false,
        val artworkCornerRadiusDp: Int = 16,
        val swipePrevArtwork: Bitmap? = null,
        val swipeNextArtwork: Bitmap? = null,
        val canSwipePrevious: Boolean = false,
        val canSwipeNext: Boolean = false,
        val swipeTrackKey: String? = null,
        val seekStepSeconds: Int = 10
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private var currentState = UiState()
    private var isScrubbing = false
    private var showRemainingTime = false
    private var pendingSeekBusyRunnable: Runnable? = null
    private var seekingUiShown = false

    private val density = binding.root.resources.displayMetrics.density
    private val primaryColor = MaterialColors.getColor(
        binding.root,
        androidx.appcompat.R.attr.colorPrimary
    )
    private val onSurfaceVariantColor = MaterialColors.getColor(
        binding.root,
        com.google.android.material.R.attr.colorOnSurfaceVariant
    )
    private val surfaceVariantColor = MaterialColors.getColor(
        binding.root,
        com.google.android.material.R.attr.colorSurfaceVariant
    )

    private var dragStartY = 0f
    private var tapDownX = 0f
    private var tapDownY = 0f
    private var tapCandidate = false
    private var tapMoved = false
    private var draggingDown = false
    private var dragTranslation = 0f
    private var fullscreenAffordanceVisible = false
    private val hideFullscreenAffordanceRunnable = Runnable { setFullscreenAffordance(false) }
    private var swipeOffsetPx = 0f
    private var pendingSwipeOffsetPx = 0f
    private var swipeHoriz = false
    private var swipeTracking = false
    private var swipeAnimating = false
    private var swipeTrackKey: String? = null
    private var canvasTapToSeekSeconds: Int = 10
    private var accumulatedSeekSeconds: Int = 0
    private var activeSeekTargetPosition: Double? = null
    private var lastTapSideForward: Boolean? = null
    private var lastTapTimestampMs: Long = 0L
    private var pendingSingleTapRunnable: Runnable? = null
    private var seekFeedbackRunnable: Runnable? = null
    private var feedbackToken: Long = 0L

    val visualizerSurfaceSlot: FrameLayout
        get() = binding.playerVisualizerSurfaceSlot

    init {
        binding.playerTitle.isSelected = true
        binding.playerRoot.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            applyPortraitTypography()
        }
        binding.playerTitleCluster.setOnClickListener {
            val state = currentState
            if (state.subtuneTitleClickable && state.canOpenSubtunes) {
                callbacks.onSubtuneClick()
            }
        }
        binding.playerBtnFavorite.setOnClickListener { callbacks.onToggleFavorite() }
        binding.playerBtnCollapse.setOnClickListener { callbacks.onCollapse() }
        binding.playerOutputRoutePill.setOnClickListener { callbacks.onOutputRouteClick() }
        binding.playerBtnPlaylist.setOnClickListener { callbacks.onOpenPlaylist() }
        binding.playerBtnOverflow.setOnClickListener { showOverflowMenu(it) }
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
        binding.playerBtnFullscreen.setOnClickListener {
            setFullscreenAffordance(false)
            callbacks.onEnterFullscreen()
        }
        wireVisualizerSwitcher()

        applyArtworkBackground()
        wireSeekSlider()
        attachCollapseDrag()
    }

    fun render(state: UiState) {
        currentState = state
        applyPortraitTypography()

        binding.playerTitle.text = state.title
        binding.playerArtistAlbum.text = state.artistAlbum
        binding.playerFilenameLine.text = state.filenameLine.orEmpty()
        binding.playerFilenameLine.visibility =
            if (state.filenameLine.isNullOrBlank()) View.GONE else View.VISIBLE
        binding.playerFilenameLine.alpha = 0.86f

        binding.playerTechSummary.alpha = 0.7f
        val techText = resolveTechLine(state.techLines)
        binding.playerTechSummary.text = techText
        binding.playerTechSummary.visibility =
            if (techText.isNotBlank()) View.VISIBLE else View.GONE

        val badge = state.subtuneBadge
        binding.playerSubtuneBadge.visibility = if (badge != null) View.VISIBLE else View.GONE
        binding.playerSubtuneBadge.text = badge.orEmpty()
        binding.playerSubtuneBadge.setTextColor(
            ColorUtils.setAlphaComponent(onSurfaceVariantColor, (0.72f * 255f).roundToInt())
        )
        binding.playerTitleCluster.isClickable = state.subtuneTitleClickable && state.canOpenSubtunes
        binding.playerTitleCluster.isFocusable = state.subtuneTitleClickable && state.canOpenSubtunes
        binding.playerTitleCluster.setPadding(
            binding.playerTitleCluster.paddingLeft,
            binding.playerTitleCluster.paddingTop,
            if (badge != null) Math.round(6f * density) else 0,
            binding.playerTitleCluster.paddingBottom
        )

        configureSwipePreview(state)
        if (state.seekStepSeconds > 0) canvasTapToSeekSeconds = state.seekStepSeconds
        if (swipeTrackKey != state.swipeTrackKey) clearSeekFeedback()
        renderVisualizerSwitcher(state)
        if (!state.visualizerActive) {
            setFullscreenAffordance(false)
        }
        binding.playerBtnFavorite.visibility = if (state.showFavorite) View.VISIBLE else View.GONE
        binding.playerBtnFavorite.setImageResource(
            if (state.isFavorited) R.drawable.ic_star_filled else R.drawable.ic_star_outline
        )
        binding.playerBtnFavorite.imageTintList = android.content.res.ColorStateList.valueOf(
            if (state.isFavorited) primaryColor else onSurfaceVariantColor
        )
        binding.playerBtnFavorite.contentDescription =
            if (state.isFavorited) "Remove from favorites" else "Add to favorites"

        val routeLabel = state.outputRouteLabel?.trim().orEmpty()
        val showPill = state.showOutputRoutePill && routeLabel.isNotEmpty()
        binding.playerOutputRoutePill.visibility = if (showPill) View.VISIBLE else View.GONE
        binding.playerOutputRouteLabel.text = routeLabel
        binding.playerOutputRouteIcon.setImageResource(state.outputRouteIconRes)

        binding.playerBtnPlaylist.isEnabled = state.canOpenPlaylistSelector
        binding.playerBtnPlaylist.alpha = if (state.canOpenPlaylistSelector) 1f else 0.38f
        binding.playerBtnPlaylist.contentDescription = "Open current playlist"

        if (state.visualizerActive) {
            binding.playerArtworkImage.visibility = View.GONE
            binding.playerArtworkPlaceholder.visibility = View.GONE
        } else if (state.artwork != null) {
            binding.playerArtworkImage.setImageBitmap(state.artwork)
            binding.playerArtworkImage.visibility = View.VISIBLE
            binding.playerArtworkPlaceholder.visibility = View.GONE
        } else {
            binding.playerArtworkImage.visibility = View.GONE
            binding.playerArtworkPlaceholderIcon.setImageResource(state.placeholderIconRes)
            binding.playerArtworkPlaceholder.visibility = View.VISIBLE
        }
        binding.playerArtworkCard.radius = state.artworkCornerRadiusDp.coerceIn(0, 48) * density

        val controlsBusy = state.seekInProgress || state.isLoading
        val playEnabled = state.canPlayPause && !controlsBusy
        binding.playerBtnPlayPause.isEnabled = playEnabled
        binding.playerBtnPlayPause.alpha = if (playEnabled) 1f else 0.38f
        binding.playerBtnPlayPause.radius = if (state.isPlaying) 24f * density else 41f * density
        binding.playerBtnPlayPause.contentDescription =
            if (state.isPlaying) "Pause" else "Play"
        binding.playerPlayLoading.visibility = if (state.isLoading) View.VISIBLE else View.GONE
        binding.playerBtnPlayPauseIcon.visibility = if (state.isLoading) View.GONE else View.VISIBLE
        binding.playerBtnPlayPauseIcon.setImageResource(
            if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play_arrow
        )

        val prevIcon = if (state.useSubtuneTransport) {
            R.drawable.ic_keyboard_double_arrow_left
        } else {
            R.drawable.ic_skip_previous
        }
        val nextIcon = if (state.useSubtuneTransport) {
            R.drawable.ic_keyboard_double_arrow_right
        } else {
            R.drawable.ic_skip_next
        }
        binding.playerBtnPrev.setIconResource(prevIcon)
        binding.playerBtnPrev.isEnabled = state.canPrevious
        binding.playerBtnPrev.alpha = if (state.canPrevious) 1f else 0.38f
        binding.playerBtnPrev.contentDescription =
            if (state.useSubtuneTransport) "Previous subtune" else "Previous track"
        binding.playerBtnNext.setIconResource(nextIcon)
        binding.playerBtnNext.isEnabled = state.canNext
        binding.playerBtnNext.alpha = if (state.canNext) 1f else 0.38f
        binding.playerBtnNext.contentDescription =
            if (state.useSubtuneTransport) "Next subtune" else "Next track"

        val repeatActive = state.repeatMode != RepeatMode.None
        val repeatEnabled = state.canCycleRepeatMode && !controlsBusy
        binding.playerBtnRepeat.isEnabled = repeatEnabled
        binding.playerBtnRepeat.contentDescription = "Repeat mode: ${state.repeatMode.label}"
        binding.playerBtnRepeat.alpha = if (repeatEnabled) 1f else 0.38f
        binding.playerBtnRepeat.imageTintList = android.content.res.ColorStateList.valueOf(
            if (repeatActive) primaryColor else onSurfaceVariantColor
        )
        renderRepeatBadge(state.repeatMode)

        if (!isScrubbing) {
            val maxSec = state.durationSeconds.coerceAtLeast(0.0).toFloat()
            val rangeEnd = if (maxSec > 0f) maxSec else 1f
            if (binding.playerSeekSlider.valueTo != rangeEnd) {
                binding.playerSeekSlider.valueTo = rangeEnd
            }
            binding.playerSeekSlider.value = state.positionSeconds.toFloat().coerceIn(0f, rangeEnd)
            binding.playerSeekSlider.isEnabled = state.canSeek && state.durationSeconds > 0.0
            updateTimeLabels(state.positionSeconds)
        }
    }

    fun markSeekFinished() {
        pendingSeekBusyRunnable?.let(mainHandler::removeCallbacks)
        pendingSeekBusyRunnable = null
        seekingUiShown = false
        binding.playerElapsedTime.text = formatTime(currentState.positionSeconds)
        binding.playerElapsedTime.setTextColor(onSurfaceVariantColor)
        updateTotalTimeLabel(currentState.positionSeconds)
    }

    fun resetTransientState() {
        binding.playerRoot.animate().cancel()
        binding.playerRoot.translationY = 0f
        draggingDown = false
        dragTranslation = 0f
        setFullscreenAffordance(false)
    }

    fun release() {
        clearSeekFeedback()
        mainHandler.removeCallbacksAndMessages(null)
        binding.playerBtnFullscreen.animate().cancel()
    }

    private fun clearSeekFeedback() {
        pendingSingleTapRunnable?.let(mainHandler::removeCallbacks)
        pendingSingleTapRunnable = null
        seekFeedbackRunnable?.let(mainHandler::removeCallbacks)
        seekFeedbackRunnable = null
        accumulatedSeekSeconds = 0
        activeSeekTargetPosition = null
        lastTapSideForward = null
        lastTapTimestampMs = 0L
        binding.playerSeekFeedbackBackward.isVisible = false
        binding.playerSeekFeedbackForward.isVisible = false
    }

    private fun showSeekFeedback(forward: Boolean, accumulated: Int) {
        val backwardPill = binding.playerSeekFeedbackBackward
        val forwardPill = binding.playerSeekFeedbackForward
        if (backwardPill == null || forwardPill == null) return
        backwardPill.isVisible = !forward
        forwardPill.isVisible = forward
        if (forward) {
            binding.playerSeekFeedbackForwardText.text = "+${accumulated}s"
        } else {
            binding.playerSeekFeedbackBackwardText.text = "-${accumulated}s"
        }
    }

    private fun handleArtworkTapSeek(rawX: Float) {
        val state = currentState
        val card = binding.playerArtworkCard
        val width = card.width
        if (width <= 0) return
        val loc = IntArray(2)
        card.getLocationOnScreen(loc)
        val fraction = (rawX - loc[0]) / width
        val step = canvasTapToSeekSeconds
        val seekAvailable = state.canSeek && step > 0 && state.durationSeconds > 0.0
        if (!seekAvailable) {
            pendingSingleTapRunnable?.let(mainHandler::removeCallbacks)
            pendingSingleTapRunnable = null
            lastTapSideForward = null
            lastTapTimestampMs = 0L
            clearSeekFeedback()
            if (state.visualizerActive) setFullscreenAffordance(true)
            return
        }
        if (fraction in 0.35f..0.65f) {
            pendingSingleTapRunnable?.let(mainHandler::removeCallbacks)
            pendingSingleTapRunnable = null
            lastTapSideForward = null
            lastTapTimestampMs = 0L
            clearSeekFeedback()
            if (state.visualizerActive) setFullscreenAffordance(true)
            return
        }
        val forward = fraction > 0.65f
        val now = SystemClock.uptimeMillis()
        val isMultiTap = (lastTapSideForward == forward && now - lastTapTimestampMs <= 400L) ||
            (binding.playerSeekFeedbackBackward.isVisible && !forward && now - lastTapTimestampMs <= 750L) ||
            (binding.playerSeekFeedbackForward.isVisible && forward && now - lastTapTimestampMs <= 750L)
        if (isMultiTap) {
            pendingSingleTapRunnable?.let(mainHandler::removeCallbacks)
            pendingSingleTapRunnable = null
            setFullscreenAffordance(false)
            lastTapTimestampMs = now
            accumulatedSeekSeconds = if (accumulatedSeekSeconds <= 0) step else accumulatedSeekSeconds + step
            val delta = if (forward) step.toDouble() else -step.toDouble()
            val basePos = activeSeekTargetPosition ?: state.positionSeconds
            val maxDuration = state.durationSeconds.coerceAtLeast(0.0)
            val target = (basePos + delta).coerceIn(0.0, maxDuration)
            activeSeekTargetPosition = target
            callbacks.onSeekToSeconds(target)
            showSeekFeedback(forward, accumulatedSeekSeconds)
            val token = ++feedbackToken
            seekFeedbackRunnable?.let(mainHandler::removeCallbacks)
            val runnable = Runnable {
                if (feedbackToken == token) {
                    accumulatedSeekSeconds = 0
                    activeSeekTargetPosition = null
                    lastTapSideForward = null
                    lastTapTimestampMs = 0L
                    clearSeekFeedback()
                }
            }
            seekFeedbackRunnable = runnable
            mainHandler.postDelayed(runnable, 700L)
        } else {
            pendingSingleTapRunnable?.let(mainHandler::removeCallbacks)
            lastTapSideForward = forward
            lastTapTimestampMs = now
            accumulatedSeekSeconds = 0
            activeSeekTargetPosition = null
            val runnable = Runnable {
                if (currentState.visualizerActive) setFullscreenAffordance(true)
                lastTapSideForward = null
                lastTapTimestampMs = 0L
                accumulatedSeekSeconds = 0
                activeSeekTargetPosition = null
            }
            pendingSingleTapRunnable = runnable
            mainHandler.postDelayed(runnable, 280L)
        }
    }

    private fun setFullscreenAffordance(visible: Boolean) {
        mainHandler.removeCallbacks(hideFullscreenAffordanceRunnable)
        val view = binding.playerBtnFullscreen
        val switcher = binding.playerVisualizerSwitcher
        if (fullscreenAffordanceVisible == visible && (view.visibility == View.VISIBLE) == visible) {
            if (visible) {
                scheduleHideFullscreenAffordance()
            }
            return
        }
        fullscreenAffordanceVisible = visible
        view.animate().cancel()
        switcher.animate().cancel()
        if (visible) {
            view.alpha = 0f
            view.visibility = View.VISIBLE
            view.animate().alpha(1f).setDuration(160L).start()
            switcher.alpha = 0f
            switcher.visibility = View.VISIBLE
            switcher.animate().alpha(1f).setDuration(160L).start()
            scheduleHideFullscreenAffordance()
        } else {
            view.animate().alpha(0f).setDuration(140L).withEndAction {
                if (!fullscreenAffordanceVisible) view.visibility = View.GONE
            }.start()
            switcher.animate().alpha(0f).setDuration(140L).withEndAction {
                if (!fullscreenAffordanceVisible) switcher.visibility = View.GONE
            }.start()
        }
    }

    private fun scheduleHideFullscreenAffordance() {
        mainHandler.removeCallbacks(hideFullscreenAffordanceRunnable)
        mainHandler.postDelayed(hideFullscreenAffordanceRunnable, 2500L)
    }

    private fun handleSwitcherInteraction() {
        if (fullscreenAffordanceVisible) scheduleHideFullscreenAffordance()
    }

    private fun wireVisualizerSwitcher() {
        val switcher = binding.playerVisualizerSwitcher
        binding.playerSwitcherPrev.setOnClickListener {
            handleSwitcherInteraction()
            stepVisualizerMode(-1)
        }
        binding.playerSwitcherNext.setOnClickListener {
            handleSwitcherInteraction()
            stepVisualizerMode(1)
        }
        val actionGestureDetector = android.view.GestureDetector(
            binding.root.context,
            object : android.view.GestureDetector.SimpleOnGestureListener() {
                override fun onDown(e: MotionEvent): Boolean = true
                override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                    handleSwitcherInteraction()
                    callbacks.onVisualizerAction()
                    scheduleHideFullscreenAffordance()
                    return true
                }
                override fun onLongPress(e: MotionEvent) {
                    handleSwitcherInteraction()
                    if (currentState.canOpenVisualizationPicker) {
                        callbacks.onOpenVisualizationPicker()
                    }
                    scheduleHideFullscreenAffordance()
                }
            }
        )
        binding.playerSwitcherAction.setOnTouchListener { v, event ->
            actionGestureDetector.onTouchEvent(event)
            true
        }
    }

    private fun switcherModes(): List<VisualizationMode> {
        val state = currentState
        return if (state.availableVisualizationModes.isNotEmpty()) {
            state.availableVisualizationModes
        } else {
            VisualizationMode.entries.toList()
        }
    }

    private fun stepVisualizerMode(delta: Int) {
        val modes = switcherModes()
        if (modes.isEmpty()) return
        val currentIndex = modes.indexOf(currentState.visualizationMode)
        val nextIndex = when {
            currentIndex < 0 -> if (delta > 0) 0 else modes.size - 1
            delta > 0 -> (currentIndex + 1) % modes.size
            else -> if (currentIndex <= 0) modes.size - 1 else currentIndex - 1
        }
        callbacks.onSelectVisualizationMode(modes[nextIndex])
    }

    private fun renderVisualizerSwitcher(state: UiState) {
        val switcher = binding.playerVisualizerSwitcher
        binding.playerSwitcherLabel.text = state.visualizationMode.label
        binding.playerSwitcherIcon.setImageResource(visualizerModeIconRes(state.visualizationMode))
        val actionable = state.visualizationWorkingModes.contains(state.visualizationMode)
        binding.playerSwitcherAction.isEnabled = actionable
        binding.playerSwitcherAction.alpha = if (actionable) 1f else 0.5f
        val hasPicker = state.canOpenVisualizationPicker && state.availableVisualizationModes.size > 1
        val hasPrevNext = switcherModes().size > 1
        binding.playerSwitcherPrev.isVisible = hasPrevNext
        binding.playerSwitcherNext.isVisible = hasPrevNext
        switcher.contentDescription = if (hasPicker) {
            "${state.visualizationMode.label} visualization. Long press to choose a mode."
        } else {
            "${state.visualizationMode.label} visualization"
        }
    }

    private fun visualizerModeIconRes(mode: VisualizationMode): Int = when (mode) {
        VisualizationMode.Off -> R.drawable.ic_visibility_off
        VisualizationMode.Bars -> R.drawable.ic_graphic_eq
        VisualizationMode.Oscilloscope -> R.drawable.ic_monitor_heart
        VisualizationMode.VuMeters -> R.drawable.ic_equalizer
        VisualizationMode.ChannelScope -> R.drawable.ic_monitor_heart
        VisualizationMode.Starfield -> R.drawable.ic_star_filled
        VisualizationMode.ProjectM -> R.drawable.ic_auto_awesome
    }

    private fun isInArtworkCard(rawX: Float, rawY: Float): Boolean {
        val card = binding.playerArtworkCard
        val loc = IntArray(2)
        card.getLocationOnScreen(loc)
        return rawX >= loc[0] && rawX <= loc[0] + card.width &&
            rawY >= loc[1] && rawY <= loc[1] + card.height
    }

    private fun resolveTechLine(lines: List<String>): String {
        if (lines.isEmpty()) return ""
        val width = binding.playerTechSummary.width
        if (width > 0) {
            val paint = binding.playerTechSummary.paint
            val preferred = lines.dropLast(1).firstOrNull { line ->
                paint.measureText(line) <= width
            }
            if (preferred != null) return preferred
        }
        return lines.lastOrNull().orEmpty()
    }

    private fun renderRepeatBadge(mode: RepeatMode) {
        val badgeText = when (mode) {
            RepeatMode.None -> ""
            RepeatMode.Track -> "1"
            RepeatMode.Subtune -> "ST"
            RepeatMode.Playlist -> ""
            RepeatMode.LoopPoint -> "LP"
        }
        val showIcon = mode == RepeatMode.Playlist
        val visible = mode != RepeatMode.None
        val badge = binding.playerRepeatBadge
        badge.visibility = if (visible) View.VISIBLE else View.GONE
        if (!visible) return
        badge.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 999f * density
            setColor(primaryColor)
        }
        binding.playerRepeatBadgeText.visibility =
            if (showIcon) View.GONE else View.VISIBLE
        binding.playerRepeatBadgeIcon.visibility =
            if (showIcon) View.VISIBLE else View.GONE
        if (showIcon) {
            val pad = (3f * density).roundToInt()
            badge.setPadding(pad, pad, pad, pad)
        } else {
            binding.playerRepeatBadgeText.text = badgeText
            val hPad = (4f * density).roundToInt()
            val vPad = (1f * density).roundToInt()
            badge.setPadding(hPad, vPad, hPad, vPad)
        }
    }

    private fun applyPortraitTypography() {
        val width = binding.playerRoot.width
        val height = binding.playerRoot.height
        if (width <= 0 || height <= 0) return
        val widthDp = width / density
        val heightDp = height / density
        val landscape = width > height
        val layoutScale: Float
        val titleBoost: Float
        val supportingBoost: Float
        if (landscape) {
            val widthScale = ((widthDp - 640f) / (1280f - 640f)).coerceIn(0f, 1f)
            val heightScale = ((heightDp - 320f) / (720f - 320f)).coerceIn(0f, 1f)
            layoutScale = (heightScale * 0.65f + widthScale * 0.35f).coerceIn(0f, 1f)
            titleBoost = 2f + (4f - 2f) * layoutScale
            supportingBoost = 1f + (2.2f - 1f) * layoutScale
        } else {
            val widthScale = ((widthDp - 320f) / (840f - 320f)).coerceIn(0f, 1f)
            val heightScale = ((heightDp - 560f) / (1100f - 560f)).coerceIn(0f, 1f)
            layoutScale = (heightScale * 0.7f + widthScale * 0.3f).coerceIn(0f, 1f)
            titleBoost = 0f
            supportingBoost = 0f
        }

        fun lerp(start: Float, end: Float): Float = start + (end - start) * layoutScale
        binding.playerTitle.setTextSize(
            android.util.TypedValue.COMPLEX_UNIT_SP,
            lerp(20f, 28f) + titleBoost
        )
        binding.playerArtistAlbum.setTextSize(
            android.util.TypedValue.COMPLEX_UNIT_SP,
            lerp(12.5f, 15f) + supportingBoost
        )
        binding.playerFilenameLine.setTextSize(
            android.util.TypedValue.COMPLEX_UNIT_SP,
            lerp(11f, 14f) + supportingBoost
        )
        binding.playerTechSummary.setTextSize(
            android.util.TypedValue.COMPLEX_UNIT_SP,
            lerp(10.5f, 13f) + supportingBoost
        )
        SiliconTypeface.applyWeight(binding.playerTitle, 700, "headline-small", 700)
    }

    private fun applyArtworkBackground() {
        val centerColor = ColorUtils.setAlphaComponent(primaryColor, (0.28f * 255f).roundToInt())
        binding.playerArtworkBackground.background =
            RadialGradientDrawable(centerColor, surfaceVariantColor)
        binding.playerArtworkPlaceholder.setCardBackgroundColor(
            ColorUtils.setAlphaComponent(primaryColor, (0.14f * 255f).roundToInt())
        )
    }

    private fun alignSliderTrackToContent(slider: Slider) {
        // Material Slider insets its track by trackSidePadding (16dp min +
        // half the track thickness delta + thumb overhang) inside the view.
        // Bleed the view out by that inset so the track ends line up with the
        // time labels, which sit on the root content padding.
        val metrics = slider.resources.displayMetrics
        val minSide = 16f * metrics.density
        // Mirrors the slider's own resolved style dims.
        val trackThickness = 12f * metrics.density // slider_track_height
        val defaultTrack = 4f * metrics.density // mtrl_slider_track_height
        val defaultThumbRadius = 10f * metrics.density // mtrl_slider_thumb_radius
        val thumbWidth = 4f * metrics.density // m3_comp_slider_active_handle_width
        val extra = Math.max(
            0f,
            Math.max(
                (thumbWidth / 2f) - defaultThumbRadius,
                (trackThickness - defaultTrack) / 2f
            )
        )
        val trackSidePadding = minSide + extra
        val lp = slider.layoutParams
        if (lp is android.view.ViewGroup.MarginLayoutParams) {
            // The parent already applies the content padding, so bleed the
            // slider out by its own internal track inset only.
            val margin = -trackSidePadding.toInt()
            if (lp.leftMargin != margin || lp.rightMargin != margin) {
                lp.leftMargin = margin
                lp.rightMargin = margin
                slider.layoutParams = lp
                slider.requestLayout()
            }
        }
    }

    private fun wireSeekSlider() {
        alignSliderTrackToContent(binding.playerSeekSlider)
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
            val duration = currentState.durationSeconds.coerceAtLeast(0.0)
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    val target = (currentState.positionSeconds - 5.0).coerceAtLeast(0.0)
                    scheduleSeekBusyLabel()
                    callbacks.onSeekToSeconds(target)
                    true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    val target = (currentState.positionSeconds + 5.0).coerceAtMost(duration)
                    scheduleSeekBusyLabel()
                    callbacks.onSeekToSeconds(target)
                    true
                }
                else -> false
            }
        }
    }

    // Delays the "Seeking..." label by 250ms so fast seeks never flash.
    private fun scheduleSeekBusyLabel() {
        pendingSeekBusyRunnable?.let(mainHandler::removeCallbacks)
        val runnable = Runnable {
            seekingUiShown = true
            binding.playerElapsedTime.text = "Seeking..."
            binding.playerElapsedTime.setTextColor(primaryColor)
        }
        pendingSeekBusyRunnable = runnable
        mainHandler.postDelayed(runnable, SEEK_BUSY_DELAY_MS)
    }

    private fun updateTimeLabels(elapsedSeconds: Double) {
        if (!seekingUiShown) {
            binding.playerElapsedTime.text = formatTime(elapsedSeconds)
            binding.playerElapsedTime.setTextColor(onSurfaceVariantColor)
        }
        updateTotalTimeLabel(elapsedSeconds)
    }

    private fun updateTotalTimeLabel(elapsedSeconds: Double) {
        val total = currentState.durationSeconds.coerceAtLeast(0.0)
        val reliable = currentState.hasReliableDuration
        binding.playerTotalTime.text = if (showRemainingTime) {
            when {
                total <= 0.0 || elapsedSeconds > total -> "-:--"
                else -> {
                    val remaining = formatTime(total - elapsedSeconds)
                    if (reliable) "-$remaining" else "-$remaining?"
                }
            }
        } else {
            when {
                total > 0.0 -> if (reliable) formatTime(total) else "${formatTime(total)}?"
                else -> "-:--"
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachCollapseDrag() {
        val slop = 8f * density
        val decisionThreshold = 96f * density
        binding.playerRoot.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dragStartY = event.rawY
                    tapDownX = event.rawX
                    tapDownY = event.rawY
                    tapMoved = false
                    swipeHoriz = false
                    swipeTracking = false
                    pendingSwipeOffsetPx = 0f
                    tapCandidate = (currentState.visualizerActive ||
                        (currentState.canSeek && canvasTapToSeekSeconds > 0)) &&
                        isInArtworkCard(event.rawX, event.rawY)
                    draggingDown = false
                    dragTranslation = 0f
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - tapDownX
                    val dy = event.rawY - dragStartY
                    if (kotlin.math.abs(dx) > slop || kotlin.math.abs(dy) > slop) {
                        tapMoved = true
                    }
                    if (!swipeTracking && !swipeAnimating &&
                        (currentState.canSwipePrevious || currentState.canSwipeNext) &&
                        kotlin.math.abs(dx) > slop && kotlin.math.abs(dx) > kotlin.math.abs(dy) &&
                        isInArtworkCard(tapDownX, tapDownY)
                    ) {
                        swipeTracking = true
                        swipeHoriz = true
                    }
                    if (swipeTracking) {
                        val cardWidth = binding.playerArtworkCard.width.coerceAtLeast(1)
                        val pageOffset = cardWidth * 1.32f
                        val minOffset = if (currentState.canSwipeNext) -pageOffset else 0f
                        val maxOffset = if (currentState.canSwipePrevious) pageOffset else 0f
                        val clamped = if (currentState.canSwipePrevious || currentState.canSwipeNext) {
                            ((event.rawX - tapDownX)).coerceIn(minOffset, maxOffset)
                        } else 0f
                        swipeOffsetPx = clamped
                        binding.playerArtworkSwipePrevCard?.translationX = swipeOffsetPx - pageOffset
                        binding.playerArtworkSwipeNextCard?.translationX = swipeOffsetPx + pageOffset
                        binding.playerArtworkCard.translationX = swipeOffsetPx
                        return@setOnTouchListener true
                    }
                    if (!draggingDown && dy > slop) {
                        draggingDown = true
                    }
                    if (draggingDown) {
                        dragTranslation = dy.coerceAtLeast(0f)
                        v.translationY = dragTranslation
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (swipeHoriz) {
                        swipeTracking = false
                        swipeHoriz = false
                        val cardWidth = binding.playerArtworkCard.width.coerceAtLeast(1)
                        val pageOffset = cardWidth * 1.32f
                        val threshold = cardWidth * 0.24f
                        val commitDirection = when {
                            swipeOffsetPx <= -threshold && currentState.canSwipeNext -> 1
                            swipeOffsetPx >= threshold && currentState.canSwipePrevious -> -1
                            else -> 0
                        }
                        swipeAnimating = true
                        val target = when (commitDirection) {
                            1 -> -pageOffset
                            -1 -> pageOffset
                            else -> 0f
                        }
                        val duration = if (commitDirection == 0) 210L else 240L
                        binding.playerArtworkCard.animate().cancel()
                        val animator = android.animation.ValueAnimator.ofFloat(swipeOffsetPx, target)
                        animator.duration = duration
                        animator.addUpdateListener { anim ->
                            swipeOffsetPx = anim.animatedValue as Float
                            binding.playerArtworkSwipePrevCard?.translationX = swipeOffsetPx - pageOffset
                            binding.playerArtworkSwipeNextCard?.translationX = swipeOffsetPx + pageOffset
                            binding.playerArtworkCard.translationX = swipeOffsetPx
                        }
                        animator.addListener(object : android.animation.AnimatorListenerAdapter() {
                            override fun onAnimationEnd(animation: android.animation.Animator) {
                                if (commitDirection == -1) callbacks.onSwipePreviousTrack()
                                if (commitDirection == 1) callbacks.onSwipeNextTrack()
                                swipeOffsetPx = 0f
                                pendingSwipeOffsetPx = 0f
                                binding.playerArtworkSwipePrevCard?.translationX = -pageOffset
                                binding.playerArtworkSwipeNextCard?.translationX = pageOffset
                                binding.playerArtworkCard.translationX = 0f
                                swipeAnimating = false
                            }
                        })
                        animator.start()
                        return@setOnTouchListener true
                    }
                    if (event.actionMasked == MotionEvent.ACTION_UP &&
                        !draggingDown && tapCandidate && !tapMoved
                    ) {
                        handleArtworkTapSeek(event.rawX)
                    }
                    tapCandidate = false
                    if (draggingDown) {
                        val rootHeight = v.height.coerceAtLeast(1)
                        if (dragTranslation >= decisionThreshold) {
                            val remaining = (rootHeight - dragTranslation).coerceAtLeast(0f)
                            val duration = (130f + 190f * (remaining / rootHeight)).toLong()
                            v.animate()
                                .translationY(rootHeight.toFloat())
                                .setDuration(duration)
                                .withEndAction {
                                    callbacks.onCollapseFromSwipe()
                                    v.translationY = 0f
                                }
                                .start()
                        } else {
                            val duration = (190f + 170f * (dragTranslation / decisionThreshold)
                                .coerceIn(0f, 1f)).toLong()
                            v.animate()
                                .translationY(0f)
                                .setDuration(duration)
                                .start()
                        }
                    }
                    draggingDown = false
                    dragTranslation = 0f
                    true
                }
                else -> true
            }
        }
    }

    private fun configureSwipePreview(state: UiState) {
        val prevCard = binding.playerArtworkSwipePrevCard
        val nextCard = binding.playerArtworkSwipeNextCard
        val prevImage = binding.playerArtworkSwipePrevImage
        val nextImage = binding.playerArtworkSwipeNextImage
        if (prevCard == null || nextCard == null) return
        val density = binding.root.resources.displayMetrics.density
        val radiusPx = state.artworkCornerRadiusDp.coerceIn(0, 48) * density
        prevCard.radius = radiusPx
        nextCard.radius = radiusPx
        if (swipeTrackKey != state.swipeTrackKey && !swipeAnimating) {
            swipeTrackKey = state.swipeTrackKey
            swipeOffsetPx = 0f
            pendingSwipeOffsetPx = 0f
            binding.playerArtworkCard.translationX = 0f
        }
        prevCard.isVisible = state.canSwipePrevious
        nextCard.isVisible = state.canSwipeNext
        if (state.canSwipePrevious) {
            val artwork = state.swipePrevArtwork
            if (artwork != null) {
                prevImage.setImageBitmap(artwork)
                prevImage.imageTintList = null
            } else {
                prevImage.setImageResource(state.placeholderIconRes)
                prevImage.imageTintList = android.content.res.ColorStateList.valueOf(primaryColor)
            }
        }
        if (state.canSwipeNext) {
            val artwork = state.swipeNextArtwork
            if (artwork != null) {
                nextImage.setImageBitmap(artwork)
                nextImage.imageTintList = null
            } else {
                nextImage.setImageResource(state.placeholderIconRes)
                nextImage.imageTintList = android.content.res.ColorStateList.valueOf(primaryColor)
            }
        }
        val cardWidth = binding.playerArtworkCard.width.takeIf { it > 0 }
            ?: binding.playerArtworkCard.layoutParams?.width ?: 0
        if (cardWidth > 0) {
            val pageOffset = cardWidth.toFloat() * 1.32f
            prevCard.translationX = swipeOffsetPx - pageOffset
            nextCard.translationX = swipeOffsetPx + pageOffset
            binding.playerArtworkCard.translationX = swipeOffsetPx
        }
    }

    private fun showOverflowMenu(anchor: View) {
        val state = currentState
        SiliconPopupMenu.show(
            anchor,
            listOf(
                SiliconPopupMenu.Entry.Action("Add to playlist...", iconRes = R.drawable.ic_playlist_add) {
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
                SiliconPopupMenu.Entry.Action(
                    label = "Decoder settings",
                    iconRes = R.drawable.ic_settings_applications,
                    enabled = state.canOpenDecoderSettings
                ) {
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
                SiliconPopupMenu.Entry.Action("Export audio...", iconRes = R.drawable.ic_file_download) {
                    callbacks.onExportAudio()
                }
            )
        )
    }

    companion object {
        private const val SEEK_BUSY_DELAY_MS = 250L
    }
}
