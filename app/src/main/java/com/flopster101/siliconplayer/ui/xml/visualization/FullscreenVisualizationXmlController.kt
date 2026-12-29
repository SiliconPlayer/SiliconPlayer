package com.flopster101.siliconplayer.ui.xml.visualization

import android.app.Activity
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.RepeatMode
import com.flopster101.siliconplayer.SubtuneTransportState
import com.flopster101.siliconplayer.VisualizationFullscreenMode
import com.flopster101.siliconplayer.VisualizationMode
import com.flopster101.siliconplayer.databinding.ViewFullscreenVisualizationBinding
import com.flopster101.siliconplayer.formatBadgedTitle
import com.flopster101.siliconplayer.formatDurationWithUnknown
import com.flopster101.siliconplayer.formatTime
import com.flopster101.siliconplayer.resolveEffectiveVisualizationFullscreenMode
import com.flopster101.siliconplayer.ui.visualization.artworkNeedsBlurFill
import com.flopster101.siliconplayer.ui.xml.common.ArtworkBlurThumbnail
import com.flopster101.siliconplayer.ui.xml.common.RadialGradientDrawable
import com.flopster101.siliconplayer.ui.xml.dialogs.VisualizationPickerXmlDialogs
import com.flopster101.siliconplayer.ui.xml.player.ExpressiveSeekSliderView
import com.flopster101.siliconplayer.ui.xml.player.bindRepeatBadge
import com.google.android.material.color.MaterialColors
import kotlin.math.abs
import kotlin.math.roundToInt

internal class FullscreenVisualizationXmlController(
    private val activity: Activity,
    private val binding: ViewFullscreenVisualizationBinding,
    private val callbacks: Callbacks
) {
    interface Callbacks {
        fun onExitFullscreen()
        fun onPlay()
        fun onPause()
        fun onPreviousTrack()
        fun onSwipePreviousTrack()
        fun onNextTrack()
        fun onPreviousSubtune()
        fun onNextSubtune()
        fun onSeek(positionSeconds: Double)
        fun onStopAndClear()
        fun onCycleRepeatMode()
        fun onSelectVisualizationMode(mode: VisualizationMode)
        fun onVisualizerAction()
    }

    data class UiState(
        val isFullscreen: Boolean = false,
        val displayTitle: String = "",
        val displayArtistAlbum: String = "",
        val subtuneBadge: String? = null,
        val artwork: Bitmap? = null,
        val placeholderIconRes: Int = 0,
        val isPlaying: Boolean = false,
        val fullscreenMode: VisualizationFullscreenMode = VisualizationFullscreenMode.Complete,
        val transport: SubtuneTransportState = SubtuneTransportState(),
        val positionSeconds: Double = 0.0,
        val durationSeconds: Double = 0.0,
        val hasReliableDuration: Boolean = true,
        val canSeek: Boolean = true,
        val canCycleRepeatMode: Boolean = false,
        val repeatMode: RepeatMode = RepeatMode.None,
        val visualizationMode: VisualizationMode = VisualizationMode.Off,
        val availableModes: List<VisualizationMode> = emptyList(),
        val tickerEnabled: Boolean = true,
        val tickerDurationSeconds: Int = 5,
        val tickerTrackKey: String? = null,
        val tickerFormatLabel: String? = null
    )

    private val handler = Handler(Looper.getMainLooper())
    private var controlsVisible = true
    private var isSeeking = false
    private var lastTicker: Pair<String, Int>? = null
    private var laidOutMode: VisualizationFullscreenMode? = null
    private var laidOutInLandscape = false
    private var dragX = 0f
    private val artworkBlurThumbnail = ArtworkBlurThumbnail()
    private var renderedArtwork: Bitmap? = null
    private val isWatch = activity.packageManager.hasSystemFeature(PackageManager.FEATURE_WATCH)
    private val density get() = activity.resources.displayMetrics.density

    private fun dp(value: Int) = (value * density).roundToInt()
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
            override fun onDown(e: MotionEvent): Boolean {
                dragX = 0f
                return true
            }

            override fun onSingleTapUp(e: MotionEvent): Boolean =
                binding.fullscreenRoot.performClick()

            override fun onScroll(
                e1: MotionEvent?,
                e2: MotionEvent,
                distanceX: Float,
                distanceY: Float
            ): Boolean {
                val start = e1 ?: return false
                val dx = e2.x - start.x
                if (abs(dx) > abs(e2.y - start.y)) dragX = dx
                return true
            }
        }
    ).apply { setIsLongpressEnabled(false) }

    init {
        val primary = MaterialColors.getColor(binding.root, androidx.appcompat.R.attr.colorPrimary)
        val surfaceVariant = MaterialColors.getColor(binding.root, com.google.android.material.R.attr.colorSurfaceVariant)
        binding.artworkFallback.background = RadialGradientDrawable(
            ColorUtils.setAlphaComponent(primary, 71), surfaceVariant
        )
        binding.artworkPlaceholder.background = roundedBackground(
            ColorUtils.setAlphaComponent(primary, 36), dp(60).toFloat()
        )
        binding.artworkFallback.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            updateArtworkBlur()
        }
        binding.seekSlider.setTrackColors(Color.WHITE, 0x4DFFFFFF)
        binding.tickerFormatBadge.background = roundedBackground(0x29FFFFFF, dp(6).toFloat())
        binding.repeatBadge.background = roundedBackground(Color.WHITE, dp(100).toFloat())
        val buttonColors = arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf())
        val disabledWhite = ColorStateList(buttonColors, intArrayOf(0x61FFFFFF, Color.WHITE))
        for (button in listOf(binding.btnPrevious, binding.btnNext)) {
            button.backgroundTintList = ColorStateList(buttonColors, intArrayOf(0x14FFFFFF, 0x24FFFFFF))
            button.iconTint = disabledWhite
        }
        setupInsets()
        setupListeners()
    }

    private fun roundedBackground(color: Int, radius: Float) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius
    }

    private fun setupInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.fullscreenRoot) { _, insets ->
            val statusBarTop = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            for (view in listOf(binding.tickerCard, binding.btnExitFullscreen)) {
                val lp = view.layoutParams as FrameLayout.LayoutParams
                lp.topMargin = statusBarTop + dp(12)
                view.layoutParams = lp
            }
            applyChromePadding(insets)
            insets
        }
    }

    private fun applyChromePadding(insets: WindowInsetsCompat?) {
        val safe = insets?.getInsets(WindowInsetsCompat.Type.navigationBars())
        val minimal = laidOutMode == VisualizationFullscreenMode.SuperCompact
        val horizontal = dp(if (minimal) 12 else 16)
        val vertical = dp(if (minimal) 10 else 12)
        binding.bottomChrome.updatePadding(
            left = (safe?.left ?: 0) + horizontal,
            top = vertical,
            right = (safe?.right ?: 0) + horizontal,
            bottom = (safe?.bottom ?: 0) + vertical
        )
        val maxTickerTextWidth = minOf(
            dp(420),
            binding.fullscreenRoot.width.takeIf { it > 0 } ?: activity.resources.displayMetrics.widthPixels
        ) - dp(28)
        for (text in listOf(binding.tickerTitle, binding.tickerArtistAlbum)) {
            text.maxWidth = maxTickerTextWidth.coerceAtLeast(0)
        }
    }

    private fun setupListeners() {
        binding.fullscreenRoot.setOnClickListener {
            setControlsVisible(!controlsVisible, animated = true)
        }
        binding.fullscreenRoot.setOnTouchListener { _, event ->
            gestureDetector.onTouchEvent(event)
            if (event.actionMasked == MotionEvent.ACTION_UP) {
                val transport = currentState?.transport
                val threshold = binding.fullscreenRoot.width * 0.32f
                when {
                    dragX < -threshold && transport?.canNextTrack == true -> callbacks.onNextTrack()
                    dragX > threshold && transport?.canPreviousTrack == true -> callbacks.onSwipePreviousTrack()
                }
            }
            true
        }
        binding.btnExitFullscreen.setOnClickListener { callbacks.onExitFullscreen() }
        binding.btnPlayPause.setOnClickListener {
            bumpAutoHide()
            if (currentState?.isPlaying == true) callbacks.onPause() else callbacks.onPlay()
        }
        binding.btnPrevious.setOnClickListener {
            bumpAutoHide()
            val state = currentState ?: return@setOnClickListener
            when {
                state.transport.previousWantsRestart(state.positionSeconds) -> callbacks.onSeek(0.0)
                state.transport.hasSubtuneBefore -> callbacks.onPreviousSubtune()
                else -> callbacks.onPreviousTrack()
            }
        }
        binding.btnNext.setOnClickListener {
            bumpAutoHide()
            if (currentState?.transport?.hasSubtuneAfter == true) callbacks.onNextSubtune() else callbacks.onNextTrack()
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
            if (laidOutMode == VisualizationFullscreenMode.Compact) stepVisualizationMode(1)
            else callbacks.onVisualizerAction()
        }
        binding.btnVisModeAction.setOnLongClickListener {
            bumpAutoHide()
            if (laidOutMode == VisualizationFullscreenMode.Compact) callbacks.onVisualizerAction()
            true
        }
        binding.seekSlider.listener = object : ExpressiveSeekSliderView.Listener {
            override fun onStartTrackingTouch(slider: ExpressiveSeekSliderView) {
                isSeeking = true
                handler.removeCallbacks(hideChromeRunnable)
            }

            override fun onValueChanged(slider: ExpressiveSeekSliderView, value: Float, fromUser: Boolean) {
                if (fromUser) binding.tvPositionTime.text = formatTime(value.toDouble())
            }

            override fun onStopTrackingTouch(slider: ExpressiveSeekSliderView) {
                isSeeking = false
                callbacks.onSeek(slider.value.toDouble())
                bumpAutoHide()
            }
        }
    }

    private fun layoutControls(mode: VisualizationFullscreenMode) {
        val landscape = activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        if (mode == laidOutMode && landscape == laidOutInLandscape) return
        laidOutMode = mode
        laidOutInLandscape = landscape
        val complete = mode == VisualizationFullscreenMode.Complete
        val compact = mode == VisualizationFullscreenMode.Compact
        val wide = complete && landscape
        val startAligned = wide || compact

        val b = binding
        for (view in listOf(b.metadata, b.transportRow, b.readOnlyProgress)) {
            (view.parent as ViewGroup).removeView(view)
        }
        b.landscapeRow.isVisible = wide
        setTopMargin(b.landscapeRow, dp(8))
        setTopMargin(b.seekRow, if (wide) 0 else dp(8))
        if (wide) {
            b.landscapeRow.addView(b.metadata, LinearLayout.LayoutParams(0, -2, 1f).apply {
                marginEnd = dp(16)
            })
            b.landscapeRow.addView(b.transportRow, LinearLayout.LayoutParams(-2, -2))
            b.bottomChrome.addView(b.readOnlyProgress, b.bottomChrome.indexOfChild(b.landscapeRow))
        } else {
            b.bottomChrome.addView(b.metadata, b.bottomChrome.indexOfChild(b.seekRow))
            b.bottomChrome.addView(b.transportRow, LinearLayout.LayoutParams(-2, -2).apply {
                topMargin = if (complete || compact) dp(8) else 0
            })
            val progressIndex = if (compact) b.bottomChrome.childCount
                else b.bottomChrome.indexOfChild(b.transportRow)
            b.bottomChrome.addView(b.readOnlyProgress, progressIndex)
        }
        if (!wide) b.metadata.layoutParams = LinearLayout.LayoutParams(-1, -2)
        b.tvTrackTitle.gravity = if (startAligned) Gravity.START else Gravity.CENTER
        b.tvTrackTitle.setTextAppearanceCompat(
            if (compact) com.google.android.material.R.attr.textAppearanceTitleSmall else com.google.android.material.R.attr.textAppearanceTitleMedium
        )
        b.tvArtistAlbum.gravity = b.tvTrackTitle.gravity
        b.metadata.isVisible = complete || compact
        b.btnStop.isVisible = complete
        b.repeatContainer.isVisible = complete

        val switcher = b.modeSwitcherPill
        switcher.isVisible = complete || compact
        (switcher.layoutParams as LinearLayout.LayoutParams).apply {
            gravity = if (startAligned) Gravity.START else Gravity.CENTER_HORIZONTAL
            switcher.layoutParams = this
        }
        switcher.setCardBackgroundColor(if (compact) Color.TRANSPARENT else 0x47000000)
        b.btnPrevVisMode.isVisible = complete
        b.btnNextVisMode.isVisible = complete
        b.tvVisModeLabel.isVisible = complete
        b.btnVisModeAction.contentDescription = if (compact) "Visualization mode" else null
        b.btnVisModeAction.updatePadding(
            left = dp(if (compact) 9 else 6),
            top = dp(if (compact) 9 else 8),
            right = dp(if (compact) 9 else 6),
            bottom = dp(if (compact) 9 else 8)
        )
        val iconSize = dp(if (compact) 22 else 18)
        b.ivVisModeIcon.layoutParams = b.ivVisModeIcon.layoutParams.apply {
            width = iconSize
            height = iconSize
        }
        applyChromePadding(ViewCompat.getRootWindowInsets(b.fullscreenRoot))
    }

    private fun setTopMargin(view: View, margin: Int) {
        val params = view.layoutParams as LinearLayout.LayoutParams
        if (params.topMargin != margin) {
            params.topMargin = margin
            view.layoutParams = params
        }
    }

    private fun TextView.setTextAppearanceCompat(attr: Int) {
        val appearance = context.obtainStyledAttributes(intArrayOf(attr))
        androidx.core.widget.TextViewCompat.setTextAppearance(this, appearance.getResourceId(0, 0))
        appearance.recycle()
        setTextColor(Color.WHITE)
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

        val mode = resolveEffectiveVisualizationFullscreenMode(state.fullscreenMode, isWatch)
        layoutControls(mode)
        val compact = mode == VisualizationFullscreenMode.Compact
        val complete = mode == VisualizationFullscreenMode.Complete
        val title = if (compact && state.displayArtistAlbum.isNotBlank()) {
            "${state.displayArtistAlbum} — ${state.displayTitle}"
        } else state.displayTitle

        val b = binding
        b.artworkFallback.isVisible = state.visualizationMode == VisualizationMode.Off
        if (b.artworkFallback.isVisible) {
            val artwork = state.artwork?.takeUnless { it.isRecycled }
            if (artwork !== renderedArtwork) {
                renderedArtwork = artwork
                b.artwork.setImageBitmap(artwork)
                updateArtworkBlur()
            }
            b.artwork.isVisible = artwork != null
            b.artworkPlaceholder.isVisible = artwork == null
            if (artwork == null) b.artworkPlaceholderIcon.setImageResource(state.placeholderIconRes)
        }
        b.tvTrackTitle.text = badgedTitle(title, state.subtuneBadge)
        b.tvArtistAlbum.text = state.displayArtistAlbum
        b.tvArtistAlbum.isVisible = complete && state.displayArtistAlbum.isNotBlank()
        b.tvVisModeLabel.text = state.visualizationMode.label
        b.ivVisModeIcon.setImageResource(VisualizationPickerXmlDialogs.modeIconRes(state.visualizationMode))

        b.btnPlayPause.setIconResource(if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play_arrow)
        b.btnPlayPause.contentDescription = if (state.isPlaying) "Pause" else "Play"
        val subtunes = state.transport.useSubtuneTransport
        b.btnPrevious.setIconResource(if (subtunes) R.drawable.ic_keyboard_double_arrow_left else R.drawable.ic_skip_previous)
        b.btnNext.setIconResource(if (subtunes) R.drawable.ic_keyboard_double_arrow_right else R.drawable.ic_skip_next)
        b.btnPrevious.contentDescription = if (subtunes) "Previous subtune" else "Previous track"
        b.btnNext.contentDescription = if (subtunes) "Next subtune" else "Next track"
        b.btnPrevious.isEnabled = state.transport.previousEnabled
        b.btnNext.isEnabled = state.transport.nextEnabled

        val durationLabel = formatDurationWithUnknown(state.durationSeconds, state.hasReliableDuration)
        b.seekRow.isVisible = complete && state.canSeek && state.durationSeconds > 0
        b.readOnlyProgress.isVisible = state.durationSeconds > 0 && (compact || complete && !state.canSeek)
        if (b.seekRow.isVisible && !isSeeking) {
            b.tvPositionTime.text = formatTime(state.positionSeconds)
            b.tvDurationTime.text = durationLabel
            b.seekSlider.valueTo = state.durationSeconds.toFloat()
            b.seekSlider.value = state.positionSeconds.toFloat()
        }
        if (b.readOnlyProgress.isVisible) {
            val progress = (state.positionSeconds / state.durationSeconds).coerceIn(0.0, 1.0)
            b.readOnlyProgress.setProgressCompat((progress * b.readOnlyProgress.max).roundToInt(), false)
        }
        setTopMargin(b.readOnlyProgress, dp(if (compact) 12 else if (laidOutInLandscape) 8 else 16))
        val progressParams = b.readOnlyProgress.layoutParams as LinearLayout.LayoutParams
        val progressBottom = if (compact) 0 else dp(8)
        if (progressParams.bottomMargin != progressBottom) {
            progressParams.bottomMargin = progressBottom
            b.readOnlyProgress.layoutParams = progressParams
        }
        if (complete && !laidOutInLandscape) {
            setTopMargin(b.transportRow, dp(if (state.durationSeconds > 0) 8 else 16))
        }

        bindRepeatBadge(state.repeatMode, b.repeatBadge, b.tvRepeatBadge, b.ivRepeatBadge)
        b.btnRepeat.isEnabled = state.canCycleRepeatMode
        b.btnRepeat.iconTint = ColorStateList.valueOf(
            if (state.repeatMode != RepeatMode.None && state.canCycleRepeatMode) Color.WHITE else 0x61FFFFFF
        )

        val ticker = state.tickerTrackKey?.takeIf { state.tickerEnabled && !isWatch }
            ?.let { it to state.tickerDurationSeconds }
        if (ticker != lastTicker) {
            lastTicker = ticker
            if (ticker == null) hideTicker() else showTicker(state.tickerDurationSeconds)
        }
        if (ticker != null && b.tickerCard.isVisible) updateTicker(state, durationLabel)
    }

    private fun updateArtworkBlur() {
        val fallback = binding.artworkFallback
        val artwork = renderedArtwork
        val thumbnail = artwork?.takeIf {
            fallback.width > 0 && fallback.height > 0 && artworkNeedsBlurFill(
                it.width, it.height, fallback.width.toFloat(), fallback.height.toFloat()
            )
        }?.let(artworkBlurThumbnail::forArtwork)
        binding.artworkBlurFill.setImageBitmap(thumbnail)
        binding.artworkBlurFill.isVisible = thumbnail != null
    }

    private fun badgedTitle(title: String, badge: String?): CharSequence {
        if (badge == null) return title
        return SpannableString(formatBadgedTitle(title, badge)).apply {
            val start = title.length + 1
            setSpan(RelativeSizeSpan(0.8f), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(ForegroundColorSpan(0x9EFFFFFF.toInt()), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    private fun updateTicker(state: UiState, durationLabel: String) {
        binding.tickerTitle.text = badgedTitle(state.displayTitle, state.subtuneBadge)
        binding.tickerArtistAlbum.text = state.displayArtistAlbum
        binding.tickerArtistAlbum.isVisible = state.displayArtistAlbum.isNotBlank()
        val hasFormat = !state.tickerFormatLabel.isNullOrBlank()
        val hasDuration = state.durationSeconds > 0 || !state.hasReliableDuration
        binding.tickerFormatBadge.isVisible = hasFormat
        binding.tickerFormatBadge.text = state.tickerFormatLabel.orEmpty()
        binding.tickerDuration.isVisible = hasDuration
        binding.tickerDuration.text = durationLabel
        binding.tickerMetaRow.isVisible = hasFormat || hasDuration
        val params = binding.tickerDuration.layoutParams as LinearLayout.LayoutParams
        val gap = if (hasFormat) dp(6) else 0
        if (params.marginStart != gap) {
            params.marginStart = gap
            binding.tickerDuration.layoutParams = params
        }
    }

    private fun showTicker(duration: Int) {
        handler.removeCallbacks(hideTickerRunnable)
        val ticker = binding.tickerCard
        ticker.animate().cancel()
        ticker.alpha = 0f
        ticker.isVisible = true
        ticker.post {
            if (lastTicker != null && ticker.isVisible) {
                ticker.translationY = -ticker.height / 2f
                ticker.animate().alpha(1f).translationY(0f).setDuration(200L).start()
            }
        }
        handler.postDelayed(hideTickerRunnable, duration.coerceIn(2, 15) * 1000L)
    }

    private fun hideTicker() {
        handler.removeCallbacks(hideTickerRunnable)
        binding.tickerCard.animate().cancel()
        binding.tickerCard.isVisible = false
    }

    private fun stepVisualizationMode(delta: Int) {
        val state = currentState ?: return
        val modes = state.availableModes.ifEmpty { VisualizationMode.entries }
        val current = modes.indexOf(state.visualizationMode)
        val next = if (current < 0) {
            if (delta < 0) modes.lastIndex else 0
        } else (current + delta + modes.size) % modes.size
        callbacks.onSelectVisualizationMode(modes[next])
    }

    private fun setControlsVisible(visible: Boolean, animated: Boolean) {
        controlsVisible = visible
        handler.removeCallbacks(hideChromeRunnable)
        val targetAlpha = if (visible) 1f else 0f
        binding.bottomChrome.animate().cancel()
        binding.btnExitFullscreen.animate().cancel()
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
        if (controlsVisible && !isSeeking) handler.postDelayed(hideChromeRunnable, 3000L)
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
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val attrs = window.attributes
                attrs.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
                window.attributes = attrs
            }
            WindowCompat.setDecorFitsSystemWindows(window, true)
            controller.show(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
            window.decorView.requestLayout()
            window.decorView.post { window.decorView.requestApplyInsets() }
        }
        window.decorView.requestApplyInsets()
    }

    fun release() {
        handler.removeCallbacksAndMessages(null)
        isSeeking = false
        renderedArtwork = null
        binding.artwork.setImageDrawable(null)
        binding.artworkBlurFill.setImageDrawable(null)
        lastTicker = null
        hideTicker()
        binding.bottomChrome.animate().cancel()
        binding.btnExitFullscreen.animate().cancel()
    }
}
