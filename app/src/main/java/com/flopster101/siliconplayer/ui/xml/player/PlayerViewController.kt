package com.flopster101.siliconplayer.ui.xml.player

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.SystemClock
import android.os.Looper
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.widget.TextViewCompat
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.RepeatMode
import com.flopster101.siliconplayer.VisualizationMode
import com.flopster101.siliconplayer.databinding.ViewPlayerScreenBinding
import com.flopster101.siliconplayer.formatTime
import com.flopster101.siliconplayer.ui.visualization.artworkNeedsBlurFill
import com.flopster101.siliconplayer.ui.xml.common.ArtworkBlurThumbnail
import com.flopster101.siliconplayer.ui.xml.common.RadialGradientDrawable
import com.flopster101.siliconplayer.ui.xml.common.SiliconPopupMenu
import com.flopster101.siliconplayer.ui.xml.common.SiliconTypeface
import com.flopster101.siliconplayer.ui.xml.dialogs.VisualizationPickerXmlDialogs
import com.google.android.material.color.MaterialColors
import com.google.android.material.shape.CornerFamily
import com.google.android.material.shape.ShapeAppearanceModel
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
        val loadingStatusText: String = "Loading track...",
        val showMetadataLoading: Boolean = false,
        val seekInProgress: Boolean = false,
        val hasTrack: Boolean = false,
        val canPlayPause: Boolean = false,
        val canPrevious: Boolean = false,
        val canNext: Boolean = false,
        val useSubtuneTransport: Boolean = false,
        val canCycleRepeatMode: Boolean = true,
        val repeatMode: RepeatMode = RepeatMode.None,
        val canOpenPlaylistSelector: Boolean = false,
        val canOpenSubtunes: Boolean = false,
        val canOpenDecoderSettings: Boolean = false,
        val canOpenAudioExport: Boolean = true,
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
    private val backgroundColor = MaterialColors.getColor(
        binding.root,
        android.R.attr.colorBackground
    )
    private val surfaceColor = MaterialColors.getColor(
        binding.root,
        com.google.android.material.R.attr.colorSurface
    )
    private val onSurfaceColor = MaterialColors.getColor(
        binding.root,
        com.google.android.material.R.attr.colorOnSurface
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

    private var lastTypographyWidth = -1
    private var lastTypographyHeight = -1
    private var titleTypefaceApplied = false
    private var playPauseCornerAnimator: ValueAnimator? = null
    private var playPauseCornerTargetDp = -1f
    private var playPausePressed = false
    private var prevPressed = false
    private var nextPressed = false
    private var prevCornerAnimator: ValueAnimator? = null
    private var nextCornerAnimator: ValueAnimator? = null
    private val artworkBlurThumbnail = ArtworkBlurThumbnail()
    private var lastFlashedSubtuneKey: String? = null
    private var subtuneFlashAnimator: ValueAnimator? = null

    val visualizerSurfaceSlot: FrameLayout
        get() = binding.playerVisualizerSurfaceSlot

    init {
        binding.playerRoot.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                backgroundColor,
                ColorUtils.blendARGB(backgroundColor, surfaceColor, 0.95f)
            )
        )
        binding.playerTitle.setTextColor(onSurfaceColor)
        binding.playerTitle.setTypeface(SiliconTypeface.resolve(700, "headline-small", 700))
        SiliconTypeface.applyWeight(binding.playerOutputRouteLabel, 500)
        SiliconTypeface.applyWeight(binding.playerElapsedTime, 500)
        SiliconTypeface.applyWeight(binding.playerTotalTime, 500)
        SiliconTypeface.applyWeight(binding.playerSwitcherLabel, 500)
        SiliconTypeface.applyWeight(binding.playerLoadingStatus, 500, plainFamily = "monospace")
        SiliconTypeface.applyWeight(binding.playerRepeatBadgeText, 700)
        SiliconTypeface.applyWeight(binding.playerSeekFeedbackBackwardText, 700)
        SiliconTypeface.applyWeight(binding.playerSeekFeedbackForwardText, 700)
        titleTypefaceApplied = true
        binding.playerRoot.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            applyResponsiveLayout()
        }
        binding.playerArtworkCard.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            updateArtworkBlurFill(currentState.artwork)
            updatePlaceholderSizing()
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

        attachCornerMorphOnPress(binding.playerBtnPrev) { pressed ->
            prevPressed = pressed
            animateButtonCorners(
                view = binding.playerBtnPrev,
                targetDp = if (pressed) 16f else 28f,
                current = prevCornerAnimator
            ).also { prevCornerAnimator = it }
        }
        attachCornerMorphOnPress(binding.playerBtnNext) { pressed ->
            nextPressed = pressed
            animateButtonCorners(
                view = binding.playerBtnNext,
                targetDp = if (pressed) 16f else 28f,
                current = nextCornerAnimator
            ).also { nextCornerAnimator = it }
        }
        attachCornerMorphOnPress(binding.playerBtnPlayPause) { pressed ->
            playPausePressed = pressed
            updatePlayPauseCornerRadius(currentState.isPlaying, animate = true)
        }
        applyArtworkBackground()
        wireSeekSlider()
        attachCollapseDrag()
    }

    fun render(state: UiState) {
        currentState = state
        applyResponsiveLayout()

        val showMetadataSkeleton = state.showMetadataLoading
        binding.playerMetadataText.isVisible = !showMetadataSkeleton
        binding.playerMetadataSkeleton.isVisible = showMetadataSkeleton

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
        val subtuneClickable = state.subtuneTitleClickable && state.canOpenSubtunes
        binding.playerTitleCluster.isClickable = subtuneClickable
        binding.playerTitleCluster.isFocusable = subtuneClickable
        val desiredEndPad = if (badge != null) (6f * density).roundToInt() else 0
        val desiredVertPad = if (badge != null) (3f * density).roundToInt() else 0
        if (binding.playerTitleCluster.paddingRight != desiredEndPad ||
            binding.playerTitleCluster.paddingTop != desiredVertPad ||
            binding.playerTitleCluster.paddingBottom != desiredVertPad
        ) {
            binding.playerTitleCluster.setPadding(
                0,
                desiredVertPad,
                desiredEndPad,
                desiredVertPad
            )
        }
        updateSubtuneTitleFlash(state, subtuneClickable)

        if (swipeTrackKey != state.swipeTrackKey) clearSeekFeedback()
        configureSwipePreview(state)
        if (state.seekStepSeconds > 0) canvasTapToSeekSeconds = state.seekStepSeconds
        renderVisualizerSwitcher(state)
        if (!state.hasTrack) {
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
            binding.playerArtworkBlurFill.visibility = View.GONE
            binding.playerArtworkPlaceholder.visibility = View.GONE
        } else if (state.artwork != null) {
            binding.playerArtworkImage.setImageBitmap(state.artwork)
            binding.playerArtworkImage.visibility = View.VISIBLE
            updateArtworkBlurFill(state.artwork)
            binding.playerArtworkPlaceholder.visibility = View.GONE
        } else {
            binding.playerArtworkImage.visibility = View.GONE
            binding.playerArtworkBlurFill.visibility = View.GONE
            binding.playerArtworkPlaceholderIcon.setImageResource(state.placeholderIconRes)
            binding.playerArtworkPlaceholder.visibility = View.VISIBLE
            updatePlaceholderSizing()
        }
        binding.playerArtworkCard.radius = state.artworkCornerRadiusDp.coerceIn(0, 48) * density

        val controlsBusy = state.seekInProgress || state.isLoading
        val playEnabled = state.canPlayPause && !controlsBusy
        binding.playerBtnPlayPause.isEnabled = playEnabled
        binding.playerBtnPlayPause.alpha = if (playEnabled) 1f else 0.38f
        updatePlayPauseCornerRadius(state.isPlaying, animate = true)
        binding.playerBtnPlayPause.contentDescription =
            if (state.isPlaying) "Pause" else "Play"
        binding.playerPlayLoading.visibility = if (state.isLoading) View.VISIBLE else View.GONE
        binding.playerBtnPlayPauseIcon.visibility = if (state.isLoading) View.GONE else View.VISIBLE
        binding.playerBtnPlayPauseIcon.setImageResource(
            if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play_arrow
        )
        binding.playerLoadingStatus.isVisible = state.isLoading
        if (state.isLoading) {
            binding.playerLoadingStatus.text = state.loadingStatusText
        }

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
            binding.playerSeekSlider.valueTo = rangeEnd
            binding.playerSeekSlider.value = state.positionSeconds.toFloat().coerceIn(0f, rangeEnd)
            binding.playerSeekSlider.isEnabled = state.canSeek && state.durationSeconds > 0.0
            val elapsedForLabel = if (state.isLoopPointRepeat) {
                state.positionSeconds.coerceAtLeast(0.0)
            } else {
                state.positionSeconds.coerceIn(0.0, state.durationSeconds.coerceAtLeast(0.0))
            }
            updateTimeLabels(elapsedForLabel)
        }
    }

    fun markSeekFinished() {
        pendingSeekBusyRunnable?.let(mainHandler::removeCallbacks)
        pendingSeekBusyRunnable = null
        seekingUiShown = false
        binding.playerElapsedTime.text = formatTime(currentState.positionSeconds)
        binding.playerElapsedTime.setTextColor(onSurfaceColor)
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
        playPauseCornerAnimator?.cancel()
        prevCornerAnimator?.cancel()
        nextCornerAnimator?.cancel()
        subtuneFlashAnimator?.cancel()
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
            if (state.hasTrack) setFullscreenAffordance(true)
            return
        }
        if (fraction in 0.35f..0.65f) {
            pendingSingleTapRunnable?.let(mainHandler::removeCallbacks)
            pendingSingleTapRunnable = null
            lastTapSideForward = null
            lastTapTimestampMs = 0L
            clearSeekFeedback()
            if (state.hasTrack) setFullscreenAffordance(true)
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
                if (currentState.hasTrack) setFullscreenAffordance(true)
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
        binding.playerSwitcherAction.setOnClickListener {
            handleSwitcherInteraction()
            callbacks.onVisualizerAction()
            scheduleHideFullscreenAffordance()
        }
        binding.playerSwitcherAction.setOnLongClickListener {
            handleSwitcherInteraction()
            if (currentState.canOpenVisualizationPicker) {
                callbacks.onOpenVisualizationPicker()
            }
            scheduleHideFullscreenAffordance()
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
        binding.playerSwitcherIcon.setImageResource(
            VisualizationPickerXmlDialogs.modeIconRes(state.visualizationMode)
        )
        binding.playerSwitcherAction.alpha = 1f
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
        val badge = binding.playerRepeatBadge
        bindRepeatBadge(mode, badge, binding.playerRepeatBadgeText, binding.playerRepeatBadgeIcon)
        if (mode == RepeatMode.None) return
        val buttonSizeDp = 48f
        val textSizeSp = (buttonSizeDp * 0.18f).coerceIn(8f, 10f)
        val iconSizePx = ((textSizeSp + 2f) * density).roundToInt()
        val hPad = ((buttonSizeDp * 0.08f).coerceIn(3f, 5f) * density).roundToInt()
        val vPad = ((buttonSizeDp * 0.03f).coerceIn(1f, 2f) * density).roundToInt()
        badge.translationX = buttonSizeDp * 0.22f * density
        badge.translationY = buttonSizeDp * -0.20f * density
        badge.setPadding(hPad, vPad, hPad, vPad)
        badge.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 999f * density
            setColor(primaryColor)
        }
        if (mode == RepeatMode.Playlist) {
            val lp = binding.playerRepeatBadgeIcon.layoutParams
            if (lp.width != iconSizePx || lp.height != iconSizePx) {
                lp.width = iconSizePx
                lp.height = iconSizePx
                binding.playerRepeatBadgeIcon.layoutParams = lp
            }
        } else {
            binding.playerRepeatBadgeText.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp)
            TextViewCompat.setLineHeight(
                binding.playerRepeatBadgeText,
                TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_SP,
                    textSizeSp,
                    binding.root.resources.displayMetrics
                ).roundToInt()
            )
        }
    }

    private fun applyResponsiveLayout() {
        val width = binding.playerRoot.width
        val height = binding.playerRoot.height
        if (width <= 0 || height <= 0) return
        if (width == lastTypographyWidth && height == lastTypographyHeight) return
        lastTypographyWidth = width
        lastTypographyHeight = height
        val widthDp = width / density
        val heightDp = height / density
        val landscape = width > height
        val layoutScale: Float
        val titleBoost: Float
        val supportingBoost: Float

        if (landscape) {
            val widthScale = ((widthDp - 640f) / (1280f - 640f)).coerceIn(0f, 1f)
            val tablet = binding.root.resources.configuration.smallestScreenWidthDp >= 600
            val headerHeight = if (tablet) 52 else 38
            val navSize = if (tablet) 32 else 28
            val headerSide = if (tablet) 9 else 7
            binding.playerTopBar.updateLayoutParams { this.height = (headerHeight * density).roundToInt() }
            binding.playerTopBar.setPadding(
                (headerSide * density).roundToInt(),
                ((if (tablet) 14 else 10) * density).roundToInt(),
                (headerSide * density).roundToInt(),
                0
            )
            for (button in listOf(binding.playerBtnCollapse, binding.playerBtnPlaylist, binding.playerBtnOverflow)) {
                val size = (navSize * density).roundToInt()
                val padding = ((if (tablet) 4 else 3) * density).roundToInt()
                button.updateLayoutParams {
                    this.width = size
                    this.height = size
                }
                button.setPadding(padding, padding, padding, padding)
            }
            val pillHeight = ((if (tablet) 28 else 26) * density).roundToInt()
            binding.playerOutputRoutePill.updateLayoutParams { this.height = pillHeight }
            binding.playerOutputRoutePill.radius = pillHeight / 2f
            val routeIconSize = ((if (tablet) 15 else 14) * density).roundToInt()
            binding.playerOutputRouteIcon.updateLayoutParams {
                this.width = routeIconSize
                this.height = routeIconSize
            }
            val bodyHeightDp = heightDp - headerHeight
            val heightScale = ((bodyHeightDp - 320f) / (720f - 320f)).coerceIn(0f, 1f)
            layoutScale = (heightScale * 0.65f + widthScale * 0.35f).coerceIn(0f, 1f)
            titleBoost = 2f + 2f * layoutScale
            supportingBoost = 1f + 1.2f * layoutScale
        } else {
            val widthScale = ((widthDp - 320f) / (840f - 320f)).coerceIn(0f, 1f)
            val heightScale = ((heightDp - 560f) / (1100f - 560f)).coerceIn(0f, 1f)
            layoutScale = (heightScale * 0.7f + widthScale * 0.3f).coerceIn(0f, 1f)
            titleBoost = 0f
            supportingBoost = 0f
        }

        fun lerp(start: Float, end: Float, t: Float = layoutScale): Float =
            start + (end - start) * t.coerceIn(0f, 1f)

        if (landscape) {
            val hPad = (lerp(10f, 16f) * density).roundToInt()
            val vPad = (lerp(6f, 12f) * density).roundToInt()
            binding.playerBodyContent.setPadding(hPad, vPad, hPad, vPad)
            val paneGap = (lerp(16f, 32f) * density).roundToInt()
            val artWeight = lerp(0.38f, 0.48f)
            binding.playerArtworkStage.updateLayoutParams<LinearLayout.LayoutParams> {
                marginEnd = paneGap
                weight = artWeight
            }
            binding.playerLandscapeControls?.let { controls ->
                controls.updateLayoutParams<LinearLayout.LayoutParams> { weight = 1f - artWeight }
                val paneWidth = (width - 2 * hPad - paneGap) * (1f - artWeight)
                val excessWidth = (paneWidth - 480f * density).coerceAtLeast(0f)
                val inset = (32f * density + excessWidth / 2f).roundToInt()
                controls.setPadding(inset, 0, inset, 0)
            }
            val artPad = (lerp(24f, 32f) * density).roundToInt()
            binding.playerArtworkStage.setPadding(artPad, artPad, artPad, artPad)
            setTopMargin(binding.playerSeekSlider, (lerp(12f, 16f) * density).roundToInt())
            setTopMargin(binding.playerTransportDock, (lerp(16f, 20f) * density).roundToInt())
            val timeAppearance = if (layoutScale < 0.35f) com.google.android.material.R.attr.textAppearanceLabelSmall
                else com.google.android.material.R.attr.textAppearanceLabelMedium
            val attrs = binding.root.context.obtainStyledAttributes(intArrayOf(timeAppearance))
            val style = attrs.getResourceId(0, 0)
            attrs.recycle()
            TextViewCompat.setTextAppearance(binding.playerElapsedTime, style)
            TextViewCompat.setTextAppearance(binding.playerTotalTime, style)
            SiliconTypeface.applyWeight(binding.playerElapsedTime, 500)
            SiliconTypeface.applyWeight(binding.playerTotalTime, 500)
            binding.playerElapsedTime.fontFeatureSettings = "tnum"
            binding.playerTotalTime.fontFeatureSettings = "tnum"
        } else {
            val hPad = (lerp(16f, 20f) * density).roundToInt()
            val vPad = (lerp(8f, 12f) * density).roundToInt()
            val availDp = (heightDp - 52f - lerp(8f, 12f) * 2f).coerceAtLeast(lerp(128f, 240f))
            val contentScale = ((availDp - 300f) / (620f - 300f)).coerceIn(0f, 1f)
            val sectionSpacingScale = (layoutScale * 0.55f + contentScale * 0.45f).coerceIn(0f, 1f)
            val bottomSectionPad = (lerp(16f, 20f, sectionSpacingScale) * density).roundToInt()
            binding.playerBodyContent.setPadding(hPad, vPad, hPad, vPad + bottomSectionPad)
            val shortHeader = heightDp / widthDp < 1.9f || heightDp < 640f
            val topBarH = ((if (shortHeader) 44f else 52f) * density).roundToInt()
            val topInset = ((if (shortHeader) 10f else 14f) * density).roundToInt()
            val sideInset = ((if (shortHeader) 7f else 9f) * density).roundToInt()
            val topBarLp = binding.playerTopBar.layoutParams
            topBarLp.height = topBarH
            binding.playerTopBar.layoutParams = topBarLp
            binding.playerTopBar.setPadding(sideInset, topInset, sideInset, 0)
            setTopMargin(binding.playerSeekSlider, (12f * density).roundToInt())
            setTopMargin(
                binding.playerTransportDock,
                (lerp(12f, 16f, sectionSpacingScale) * density).roundToInt()
            )
        }

        val titleSizeSp = lerp(20f, 28f) + titleBoost
        val titleLineHeightSp = lerp(25f, 34f) + titleBoost * 1.25f
        binding.playerTitle.setTextSizeSp(titleSizeSp)
        binding.playerTitle.setLineHeightSp(titleLineHeightSp)
        binding.playerTitleRow.minimumHeight = (TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP,
            titleLineHeightSp,
            binding.root.resources.displayMetrics
        ) + 6f * density).roundToInt()
        binding.playerArtistAlbum.setTextSize(
            TypedValue.COMPLEX_UNIT_SP,
            lerp(12.5f, 15f) + supportingBoost
        )
        binding.playerFilenameLine.setTextSize(
            TypedValue.COMPLEX_UNIT_SP,
            lerp(11f, 14f) + supportingBoost
        )
        binding.playerTechSummary.setTextSize(
            TypedValue.COMPLEX_UNIT_SP,
            lerp(10.5f, 13f) + supportingBoost
        )
        if (landscape) {
            val metrics = binding.root.resources.displayMetrics
            val supportingLineBoost = supportingBoost * 1.33f
            TextViewCompat.setLineHeight(binding.playerArtistAlbum, TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, lerp(15f, 19f) + supportingLineBoost, metrics
            ).roundToInt())
            TextViewCompat.setLineHeight(binding.playerFilenameLine, TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, lerp(14f, 18f) + supportingLineBoost, metrics
            ).roundToInt())
            TextViewCompat.setLineHeight(binding.playerTechSummary, TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, lerp(13f, 17f) + supportingLineBoost, metrics
            ).roundToInt())
        }
        setTopMargin(binding.playerArtistAlbum, (lerp(2f, 5f) * density).roundToInt())
        setTopMargin(binding.playerFilenameLine, (lerp(2f, 4f) * density).roundToInt())
        setTopMargin(binding.playerTechSummary, (lerp(2f, 4f) * density).roundToInt())
        if (!titleTypefaceApplied) {
            binding.playerTitle.setTypeface(SiliconTypeface.resolve(700, "headline-small", 700))
            titleTypefaceApplied = true
        }
    }

    private fun setTopMargin(view: View, topPx: Int) {
        val lp = view.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        if (lp.topMargin != topPx) {
            lp.topMargin = topPx
            view.layoutParams = lp
        }
    }

    private fun applyArtworkBackground() {
        val centerColor = ColorUtils.setAlphaComponent(primaryColor, (0.28f * 255f).roundToInt())
        val discColor = ColorUtils.setAlphaComponent(primaryColor, (0.14f * 255f).roundToInt())
        binding.playerArtworkBackground.background =
            RadialGradientDrawable(centerColor, surfaceVariantColor)
        binding.playerArtworkPlaceholder.setCardBackgroundColor(discColor)
        binding.playerArtworkSwipePrevBg.background =
            RadialGradientDrawable(centerColor, surfaceVariantColor)
        binding.playerArtworkSwipeNextBg.background =
            RadialGradientDrawable(centerColor, surfaceVariantColor)
        binding.playerArtworkSwipePrevPlaceholder.setCardBackgroundColor(discColor)
        binding.playerArtworkSwipeNextPlaceholder.setCardBackgroundColor(discColor)
    }

    private fun updateArtworkBlurFill(artwork: Bitmap?) {
        val blurView = binding.playerArtworkBlurFill
        if (artwork == null || artwork.isRecycled) {
            blurView.visibility = View.GONE
            return
        }
        val cw = binding.playerArtworkCard.width.toFloat()
        val ch = binding.playerArtworkCard.height.toFloat()
        if (cw <= 0f || ch <= 0f || !artworkNeedsBlurFill(artwork.width, artwork.height, cw, ch)) {
            blurView.visibility = View.GONE
            return
        }
        val thumb = artworkBlurThumbnail.forArtwork(artwork)
        if (thumb != null) {
            blurView.setImageBitmap(thumb)
            blurView.visibility = View.VISIBLE
        } else {
            blurView.visibility = View.GONE
        }
    }

    private fun updatePlaceholderSizing() {
        val minDimPx = minOf(binding.playerArtworkCard.width, binding.playerArtworkCard.height)
        if (minDimPx <= 0) return
        val radiusPx = minOf(60f * density, minDimPx * 0.35f)
        val diameterPx = (radiusPx * 2f).roundToInt()
        val iconSizePx = minOf(64f * density, radiusPx * (64f / 60f)).roundToInt()
        listOf(
            binding.playerArtworkPlaceholder to binding.playerArtworkPlaceholderIcon,
            binding.playerArtworkSwipePrevPlaceholder to binding.playerArtworkSwipePrevPlaceholderIcon,
            binding.playerArtworkSwipeNextPlaceholder to binding.playerArtworkSwipeNextPlaceholderIcon
        ).forEach { (disc, icon) ->
            val dlp = disc.layoutParams
            if (dlp.width != diameterPx || dlp.height != diameterPx) {
                dlp.width = diameterPx
                dlp.height = diameterPx
                disc.layoutParams = dlp
                disc.radius = radiusPx
            }
            val ilp = icon.layoutParams
            if (ilp.width != iconSizePx || ilp.height != iconSizePx) {
                ilp.width = iconSizePx
                ilp.height = iconSizePx
                icon.layoutParams = ilp
            }
        }
    }

    private fun updatePlayPauseCornerRadius(isPlaying: Boolean, animate: Boolean) {
        val targetDp = when {
            playPausePressed -> 18f
            isPlaying -> 24f
            else -> 41f
        }
        if (targetDp == playPauseCornerTargetDp) return
        val startPx = binding.playerBtnPlayPause.radius
        val endPx = targetDp * density
        playPauseCornerTargetDp = targetDp
        playPauseCornerAnimator?.cancel()
        if (!animate || !binding.playerBtnPlayPause.isAttachedToWindow) {
            binding.playerBtnPlayPause.radius = endPx
            return
        }
        playPauseCornerAnimator = ValueAnimator.ofFloat(startPx, endPx).apply {
            duration = 160L
            interpolator = FastOutSlowInInterpolator()
            addUpdateListener { binding.playerBtnPlayPause.radius = it.animatedValue as Float }
            start()
        }
    }

    private fun animateButtonCorners(
        view: com.google.android.material.button.MaterialButton,
        targetDp: Float,
        current: ValueAnimator?
    ): ValueAnimator {
        current?.cancel()
        val startPx = view.shapeAppearanceModel.topLeftCornerSize.getCornerSize(
            android.graphics.RectF(0f, 0f, view.width.toFloat(), view.height.toFloat())
        )
        val endPx = targetDp * density
        return ValueAnimator.ofFloat(startPx, endPx).apply {
            duration = 140L
            interpolator = FastOutSlowInInterpolator()
            addUpdateListener {
                val r = it.animatedValue as Float
                view.shapeAppearanceModel = ShapeAppearanceModel.builder()
                    .setAllCorners(CornerFamily.ROUNDED, r)
                    .build()
            }
            start()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachCornerMorphOnPress(view: View, onPressed: (Boolean) -> Unit) {
        view.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> onPressed(true)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> onPressed(false)
            }
            false
        }
    }

    private fun updateSubtuneTitleFlash(state: UiState, clickable: Boolean) {
        if (!clickable) {
            lastFlashedSubtuneKey = null
            subtuneFlashAnimator?.cancel()
            binding.playerTitleCluster.background = null
            return
        }
        val key = state.filenameLine ?: state.swipeTrackKey ?: state.title
        if (key == lastFlashedSubtuneKey) return
        lastFlashedSubtuneKey = key
        subtuneFlashAnimator?.cancel()
        val bg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 16f * density
            setColor(ColorUtils.setAlphaComponent(primaryColor, 0))
        }
        binding.playerTitleCluster.background = bg
        subtuneFlashAnimator = ValueAnimator.ofFloat(0f, 0.18f, 0f, 0f, 0.18f, 0f).apply {
            duration = 1380L
            addUpdateListener {
                val alpha = ((it.animatedValue as Float) * 255f).roundToInt()
                bg.setColor(ColorUtils.setAlphaComponent(primaryColor, alpha))
            }
            start()
        }
    }

    private fun wireSeekSlider() {
        binding.playerSeekSlider.listener = object : ExpressiveSeekSliderView.Listener {
            override fun onStartTrackingTouch(slider: ExpressiveSeekSliderView) {
                isScrubbing = true
            }

            override fun onValueChanged(
                slider: ExpressiveSeekSliderView,
                value: Float,
                fromUser: Boolean
            ) {
                if (fromUser) updateTimeLabels(value.toDouble())
            }

            override fun onStopTrackingTouch(slider: ExpressiveSeekSliderView) {
                isScrubbing = false
                scheduleSeekBusyLabel()
                callbacks.onSeekToSeconds(slider.value.toDouble())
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
            binding.playerElapsedTime.setTextColor(onSurfaceColor)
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
                    tapCandidate = currentState.hasTrack &&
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
            bindSwipePreviewSlot(
                artwork = state.swipePrevArtwork,
                placeholderIconRes = state.placeholderIconRes,
                imageView = prevImage,
                placeholderView = binding.playerArtworkSwipePrevPlaceholder,
                placeholderIconView = binding.playerArtworkSwipePrevPlaceholderIcon
            )
        }
        if (state.canSwipeNext) {
            bindSwipePreviewSlot(
                artwork = state.swipeNextArtwork,
                placeholderIconRes = state.placeholderIconRes,
                imageView = nextImage,
                placeholderView = binding.playerArtworkSwipeNextPlaceholder,
                placeholderIconView = binding.playerArtworkSwipeNextPlaceholderIcon
            )
        }
        updatePlaceholderSizing()
        val cardWidth = binding.playerArtworkCard.width.takeIf { it > 0 }
            ?: binding.playerArtworkCard.layoutParams?.width ?: 0
        if (cardWidth > 0) {
            val pageOffset = cardWidth.toFloat() * 1.32f
            prevCard.translationX = swipeOffsetPx - pageOffset
            nextCard.translationX = swipeOffsetPx + pageOffset
            binding.playerArtworkCard.translationX = swipeOffsetPx
        }
    }

    private fun bindSwipePreviewSlot(
        artwork: Bitmap?,
        placeholderIconRes: Int,
        imageView: ImageView,
        placeholderView: View,
        placeholderIconView: ImageView
    ) {
        if (artwork != null) {
            imageView.setImageBitmap(artwork)
            imageView.visibility = View.VISIBLE
            placeholderView.visibility = View.GONE
        } else {
            imageView.visibility = View.GONE
            placeholderIconView.setImageResource(placeholderIconRes)
            placeholderView.visibility = View.VISIBLE
        }
    }

    private fun showOverflowMenu(anchor: View) {
        val state = currentState
        val entries = mutableListOf<SiliconPopupMenu.Entry>(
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
            }
        )
        if (state.canOpenAudioExport) {
            entries.add(SiliconPopupMenu.Entry.Divider)
            entries.add(
                SiliconPopupMenu.Entry.Action(
                    label = "More",
                    iconRes = R.drawable.ic_more_horiz,
                    trailingIconRes = R.drawable.ic_chevron_right
                ) {
                    showOverflowMoreSubmenu(anchor)
                }
            )
        }
        SiliconPopupMenu.show(anchor, entries)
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
