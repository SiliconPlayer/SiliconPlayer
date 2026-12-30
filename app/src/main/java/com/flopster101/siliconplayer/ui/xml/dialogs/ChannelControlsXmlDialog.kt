package com.flopster101.siliconplayer.ui.xml.dialogs

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.graphics.ColorUtils
import androidx.core.widget.TextViewCompat
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import com.flopster101.siliconplayer.NativeBridge
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.ui.xml.common.SiliconTypeface
import com.flopster101.siliconplayer.ui.xml.common.applyXmlAnimationScale

object ChannelControlsXmlDialog {

    private data class ChannelItem(
        val name: String,
        val channelIndex: Int,
        val muted: Boolean,
        val available: Boolean = true
    )

    private class ChipHandle(
        val root: FrameLayout,
        val label: TextView,
        val bgDrawable: GradientDrawable,
        val maskDrawable: GradientDrawable,
        var currentBgColor: Int,
        var currentFgColor: Int,
        var currentCornerPx: Float,
        var currentItem: ChannelItem,
        var pressed: Boolean = false,
        var bgAnim: ValueAnimator? = null,
        var fgAnim: ValueAnimator? = null,
        val cornerSpring: SpringAnimation
    )

    private val paulaRegex = Regex("^Paula ([LR])(\\d+)$")

    private val helpPoints = listOf(
        "Tap a channel to mute or unmute it. Long press to solo it, muting every other channel.",
        "Unavailable channels stay dimmed and update while this dialog is open.",
        "A core may have its own configurable channels, or only master channels."
    )

    private fun sortForDisplay(items: List<ChannelItem>): List<ChannelItem> {
        if (items.isEmpty() || items.any { !paulaRegex.matches(it.name) }) return items
        return items.sortedWith(
            compareBy<ChannelItem> { item ->
                paulaRegex.matchEntire(item.name)?.groupValues?.get(2)?.toIntOrNull() ?: Int.MAX_VALUE
            }.thenBy { item ->
                val side = paulaRegex.matchEntire(item.name)?.groupValues?.get(1)
                if (side == "L") 0 else 1
            }
        )
    }

    fun show(context: Context, onDismiss: () -> Unit = {}): AlertDialog {
        val palette = XmlDialogPalette(context)
        val fastOutSlowIn = FastOutSlowInInterpolator()
        val unavailableBg = ColorUtils.setAlphaComponent(
            palette.surfaceContainerLow,
            (0.45f * 255f).toInt()
        )
        val unavailableFg = ColorUtils.setAlphaComponent(
            palette.onSurfaceVariant,
            (0.70f * 255f).toInt()
        )
        val activeCornerPx = palette.dpf(20f)
        val inactiveCornerPx = palette.dpf(10f)
        val pressedCornerPx = palette.dpf(8f)

        var masterChannels = listOf(
            ChannelItem("Left", 0, false, true),
            ChannelItem("Right", 1, false, true)
        )
        var decoderChannels = emptyList<ChannelItem>()

        fun clearMasterSoloFlags() {
            masterChannels.forEach { channel ->
                runCatching { NativeBridge.setMasterChannelSolo(channel.channelIndex, false) }
            }
        }

        fun loadMasterState() {
            masterChannels = masterChannels.map { channel ->
                channel.copy(
                    muted = runCatching {
                        NativeBridge.getMasterChannelMute(channel.channelIndex)
                    }.getOrDefault(channel.muted)
                )
            }
        }

        fun loadDecoderState() {
            val names = runCatching { NativeBridge.getDecoderToggleChannelNames().toList() }
                .getOrDefault(emptyList())
            if (names.isEmpty() && decoderChannels.isNotEmpty()) return
            val availability = runCatching { NativeBridge.getDecoderToggleChannelAvailability() }
                .getOrDefault(BooleanArray(0))
            val rawItems = names.mapIndexed { index, name ->
                ChannelItem(
                    name = name,
                    channelIndex = index,
                    muted = runCatching { NativeBridge.getDecoderToggleChannelMuted(index) }
                        .getOrDefault(false),
                    available = availability.getOrElse(index) { true }
                )
            }
            decoderChannels = sortForDisplay(rawItems)
        }

        val masterContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        val decoderSection = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = palette.dp(16) }
        }
        decoderSection.addView(createDialogSectionLabel(context, palette, "Core channels", bottomPaddingDp = 8))
        val decoderScroll = MaxHeightScrollView(context).apply {
            maxHeightPx = palette.dpf(176f)
            isFillViewport = false
            isVerticalScrollBarEnabled = true
            scrollBarStyle = View.SCROLLBARS_INSIDE_OVERLAY
        }
        val decoderGrid = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        decoderScroll.addView(
            decoderGrid,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        decoderSection.addView(decoderScroll)

        var masterHandles = emptyList<ChipHandle>()
        var decoderHandles = emptyList<ChipHandle>()
        var masterSignature = emptyList<Pair<Int, String>>()
        var decoderSignature = emptyList<Pair<Int, String>>()

        fun targetBg(item: ChannelItem): Int = when {
            !item.available -> unavailableBg
            !item.muted -> palette.primaryContainer
            else -> palette.surfaceContainerLow
        }

        fun targetFg(item: ChannelItem): Int = when {
            !item.available -> unavailableFg
            !item.muted -> palette.onPrimaryContainer
            else -> palette.onSurfaceVariant
        }

        fun targetCorner(handle: ChipHandle): Float = when {
            handle.pressed && handle.currentItem.available -> pressedCornerPx
            handle.currentItem.available && !handle.currentItem.muted -> activeCornerPx
            else -> inactiveCornerPx
        }

        fun applyChipCorner(handle: ChipHandle, cornerPx: Float) {
            val clamped = cornerPx.coerceAtLeast(0f)
            handle.currentCornerPx = clamped
            handle.bgDrawable.cornerRadius = clamped
            handle.maskDrawable.cornerRadius = clamped
        }

        fun animateChipCorner(handle: ChipHandle, target: Float) {
            if (handle.cornerSpring.spring.applyXmlAnimationScale(context, CHANNEL_SPRING_STIFFNESS)) {
                handle.cornerSpring.animateToFinalPosition(target)
            } else {
                handle.cornerSpring.cancel()
                applyChipCorner(handle, target)
            }
        }

        fun applyChipState(handle: ChipHandle, item: ChannelItem, animate: Boolean) {
            val isActive = item.available && !item.muted
            handle.currentItem = item
            handle.root.isClickable = item.available
            handle.root.isLongClickable = item.available
            handle.root.isFocusable = item.available
            handle.label.text = item.name
            SiliconTypeface.applyWeight(handle.label, if (isActive) 700 else 500)

            val wantedBg = targetBg(item)
            val wantedFg = targetFg(item)
            val wantedCorner = targetCorner(handle)

            if (animate) {
                if (handle.currentBgColor != wantedBg) {
                    handle.bgAnim?.cancel()
                    val startBg = handle.currentBgColor
                    handle.bgAnim = ValueAnimator.ofArgb(startBg, wantedBg).apply {
                        duration = 200L
                        interpolator = fastOutSlowIn
                        addUpdateListener { anim ->
                            val c = anim.animatedValue as Int
                            handle.currentBgColor = c
                            handle.bgDrawable.setColor(c)
                        }
                        start()
                    }
                }
                if (handle.currentFgColor != wantedFg) {
                    handle.fgAnim?.cancel()
                    val startFg = handle.currentFgColor
                    handle.fgAnim = ValueAnimator.ofArgb(startFg, wantedFg).apply {
                        duration = 200L
                        interpolator = fastOutSlowIn
                        addUpdateListener { anim ->
                            val c = anim.animatedValue as Int
                            handle.currentFgColor = c
                            handle.label.setTextColor(c)
                        }
                        start()
                    }
                }
                animateChipCorner(handle, wantedCorner)
            } else {
                handle.bgAnim?.cancel()
                handle.fgAnim?.cancel()
                handle.cornerSpring.cancel()
                handle.currentBgColor = wantedBg
                handle.currentFgColor = wantedFg
                handle.currentCornerPx = wantedCorner
                handle.bgDrawable.setColor(wantedBg)
                handle.label.setTextColor(wantedFg)
                handle.bgDrawable.cornerRadius = wantedCorner
                handle.maskDrawable.cornerRadius = wantedCorner
            }
        }

        @SuppressLint("ClickableViewAccessibility")
        fun buildGrid(
            container: LinearLayout,
            items: List<ChannelItem>,
            onToggleMute: (ChannelItem) -> Unit,
            onSoloHold: (ChannelItem) -> Unit
        ): List<ChipHandle> {
            container.removeAllViews()
            val handles = ArrayList<ChipHandle>(items.size)
            val columns = when {
                items.size == 4 -> 2
                items.size <= 2 -> items.size.coerceAtLeast(1)
                else -> 3
            }
            val rows = items.chunked(columns)
            rows.forEachIndexed { rowIndex, rowItems ->
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply {
                        if (rowIndex > 0) topMargin = palette.dp(8)
                    }
                }
                rowItems.forEachIndexed { colIndex, item ->
                    val isActive = item.available && !item.muted
                    val initBg = targetBg(item)
                    val initFg = targetFg(item)
                    val initCorner = if (isActive) activeCornerPx else inactiveCornerPx
                    val bgDrawable = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = initCorner
                        setColor(initBg)
                    }
                    val maskDrawable = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = initCorner
                        setColor(Color.WHITE)
                    }
                    val ripple = RippleDrawable(
                        ColorStateList.valueOf(palette.rippleColor),
                        bgDrawable,
                        maskDrawable
                    )
                    val chip = FrameLayout(context).apply {
                        background = ripple
                        isClickable = item.available
                        isLongClickable = item.available
                        isFocusable = item.available
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                            if (colIndex > 0) marginStart = palette.dp(8)
                        }
                    }
                    val label = TextView(context).apply {
                        text = item.name
                        TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelLarge)
                        SiliconTypeface.applyWeight(this, if (isActive) 700 else 500)
                        setTextColor(initFg)
                        gravity = Gravity.CENTER
                        maxLines = 1
                        setPadding(palette.dp(10), palette.dp(8), palette.dp(10), palette.dp(8))
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            Gravity.CENTER
                        )
                    }
                    TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                        label, 9, 14, 1, TypedValue.COMPLEX_UNIT_SP
                    )
                    chip.addView(label)

                    val cornerHolder = FloatValueHolder(initCorner)
                    val spring = SpringAnimation(cornerHolder).apply {
                        spring = SpringForce(initCorner).apply {
                            dampingRatio = 0.65f
                            stiffness = CHANNEL_SPRING_STIFFNESS
                        }
                    }
                    val handle = ChipHandle(
                        root = chip,
                        label = label,
                        bgDrawable = bgDrawable,
                        maskDrawable = maskDrawable,
                        currentBgColor = initBg,
                        currentFgColor = initFg,
                        currentCornerPx = initCorner,
                        currentItem = item,
                        cornerSpring = spring
                    )
                    spring.addUpdateListener { _, value, _ ->
                        applyChipCorner(handle, value)
                    }

                    chip.setOnTouchListener { _, event ->
                        if (!handle.currentItem.available) return@setOnTouchListener false
                        when (event.actionMasked) {
                            MotionEvent.ACTION_DOWN -> {
                                handle.pressed = true
                                animateChipCorner(handle, pressedCornerPx)
                            }
                            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                                handle.pressed = false
                                animateChipCorner(handle, targetCorner(handle))
                            }
                        }
                        false
                    }
                    chip.setOnClickListener {
                        if (handle.currentItem.available) onToggleMute(handle.currentItem)
                    }
                    chip.setOnLongClickListener {
                        if (handle.currentItem.available) {
                            onSoloHold(handle.currentItem)
                            true
                        } else {
                            false
                        }
                    }
                    handles.add(handle)
                    row.addView(chip)
                }
                repeat(columns - rowItems.size) {
                    row.addView(
                        View(context),
                        LinearLayout.LayoutParams(0, 1, 1f).apply { marginStart = palette.dp(8) }
                    )
                }
                container.addView(row)
            }
            return handles
        }

        lateinit var syncUi: (Boolean) -> Unit

        fun toggleMasterMute(item: ChannelItem) {
            clearMasterSoloFlags()
            runCatching { NativeBridge.setMasterChannelMute(item.channelIndex, !item.muted) }
            masterChannels = masterChannels.map { existing ->
                if (existing.channelIndex == item.channelIndex) existing.copy(muted = !existing.muted)
                else existing
            }
            syncUi(true)
        }

        fun soloMasterChannel(item: ChannelItem) {
            clearMasterSoloFlags()
            val activeCount = masterChannels.count { !it.muted }
            val isOnlyActive = !item.muted && activeCount == 1
            masterChannels.forEach { channel ->
                val mute = if (isOnlyActive) false else channel.channelIndex != item.channelIndex
                runCatching { NativeBridge.setMasterChannelMute(channel.channelIndex, mute) }
            }
            masterChannels = masterChannels.map {
                it.copy(muted = if (isOnlyActive) false else it.channelIndex != item.channelIndex)
            }
            syncUi(true)
        }

        fun toggleDecoderMute(item: ChannelItem) {
            if (!item.available) return
            runCatching { NativeBridge.setDecoderToggleChannelMuted(item.channelIndex, !item.muted) }
            decoderChannels = decoderChannels.map { existing ->
                if (existing.channelIndex == item.channelIndex) existing.copy(muted = !existing.muted)
                else existing
            }
            syncUi(true)
        }

        fun soloDecoderChannel(item: ChannelItem) {
            if (!item.available) return
            val availableChannels = decoderChannels.filter { it.available }
            val activeCount = availableChannels.count { !it.muted }
            val isOnlyActive = !item.muted && activeCount == 1
            availableChannels.forEach { channel ->
                val mute = if (isOnlyActive) false else channel.channelIndex != item.channelIndex
                runCatching { NativeBridge.setDecoderToggleChannelMuted(channel.channelIndex, mute) }
            }
            decoderChannels = decoderChannels.map { channel ->
                if (!channel.available) channel
                else channel.copy(muted = if (isOnlyActive) false else channel.channelIndex != item.channelIndex)
            }
            syncUi(true)
        }

        fun unmuteAll() {
            clearMasterSoloFlags()
            masterChannels.forEach { channel ->
                runCatching { NativeBridge.setMasterChannelMute(channel.channelIndex, false) }
            }
            masterChannels = masterChannels.map { it.copy(muted = false) }
            runCatching { NativeBridge.clearDecoderToggleChannelMutes() }
            decoderChannels = decoderChannels.map { it.copy(muted = false) }
            syncUi(true)
        }

        syncUi = { animate ->
            val nextMasterSig = masterChannels.map { it.channelIndex to it.name }
            if (nextMasterSig != masterSignature) {
                masterSignature = nextMasterSig
                masterHandles = buildGrid(masterContainer, masterChannels, ::toggleMasterMute, ::soloMasterChannel)
            } else {
                masterChannels.forEachIndexed { idx, item ->
                    masterHandles.getOrNull(idx)?.let { applyChipState(it, item, animate) }
                }
            }

            decoderSection.visibility = if (decoderChannels.isEmpty()) View.GONE else View.VISIBLE
            val nextDecoderSig = decoderChannels.map { it.channelIndex to it.name }
            if (nextDecoderSig != decoderSignature) {
                decoderSignature = nextDecoderSig
                decoderHandles = buildGrid(decoderGrid, decoderChannels, ::toggleDecoderMute, ::soloDecoderChannel)
            } else {
                decoderChannels.forEachIndexed { idx, item ->
                    decoderHandles.getOrNull(idx)?.let { applyChipState(it, item, animate) }
                }
            }
        }

        val helpButton = createDialogFlatIconButton(
            context = context,
            palette = palette,
            iconRes = R.drawable.ic_info,
            contentDescription = "Help"
        ) {
            showFloatingHelpDialog(
                context = context,
                title = "Channel controls help",
                points = helpPoints
            )
        }
        val unmuteButton = createDialogFlatActionButton(
            context = context,
            palette = palette,
            text = "Unmute all",
            iconRes = R.drawable.ic_refresh
        ) { unmuteAll() }

        val handler = Handler(Looper.getMainLooper())
        var polling = false
        val dialogHandle = createFloatingXmlDialog(
            context = context,
            palette = palette,
            title = "Channel controls",
            confirmText = "Done",
            confirmIconRes = R.drawable.ic_check,
            dismissText = null,
            bodyMaxHeightDp = 460f,
            headerAction = helpButton,
            leadingFooterAction = unmuteButton,
            onConfirmClick = { it.dismiss() },
            onDismiss = {
                polling = false
                handler.removeCallbacksAndMessages(null)
                onDismiss()
            }
        )

        dialogHandle.bodyContainer.addView(
            createDialogSectionLabel(context, palette, "Master channels", bottomPaddingDp = 8)
        )
        dialogHandle.bodyContainer.addView(masterContainer)
        dialogHandle.bodyContainer.addView(decoderSection)

        loadMasterState()
        loadDecoderState()
        syncUi(false)

        val pollRunnable = object : Runnable {
            override fun run() {
                if (!polling || !dialogHandle.dialog.isShowing) return
                val beforeMaster = masterChannels
                val beforeDecoder = decoderChannels
                loadMasterState()
                loadDecoderState()
                if (beforeMaster != masterChannels || beforeDecoder != decoderChannels) {
                    syncUi(true)
                }
                handler.postDelayed(this, 500L)
            }
        }
        dialogHandle.dialog.setOnShowListener {
            polling = true
            handler.postDelayed(pollRunnable, 500L)
        }
        dialogHandle.dialog.showAdaptiveFloating()
        return dialogHandle.dialog
    }
}

private const val CHANNEL_SPRING_STIFFNESS = 420f
