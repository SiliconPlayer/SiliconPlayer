package com.flopster101.siliconplayer.ui.xml.dialogs

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.widget.TextViewCompat
import com.flopster101.siliconplayer.NativeBridge
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder

object ChannelControlsXmlDialog {

    private data class ChannelItem(
        val name: String,
        val channelIndex: Int,
        val muted: Boolean,
        val available: Boolean = true
    )

    private val paulaRegex = Regex("^Paula ([LR])(\\d+)$")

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

    private class MaxHeightScrollView(context: Context) : ScrollView(context) {
        var maxHeightPx: Int = Int.MAX_VALUE
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            super.onMeasure(
                widthMeasureSpec,
                MeasureSpec.makeMeasureSpec(maxHeightPx, MeasureSpec.AT_MOST)
            )
        }
    }

    fun show(context: Context, onDismiss: () -> Unit = {}): AlertDialog {
        val density = context.resources.displayMetrics.density
        val dp = { value: Int -> (value * density).toInt() }

        val primaryContainer = MaterialColors.getColor(
            context, com.google.android.material.R.attr.colorPrimaryContainer, 0
        )
        val onPrimaryContainer = MaterialColors.getColor(
            context, com.google.android.material.R.attr.colorOnPrimaryContainer, 0
        )
        val surfaceContainerLow = runCatching {
            MaterialColors.getColor(context, com.google.android.material.R.attr.colorSurfaceContainerLow, 0)
        }.getOrDefault(
            MaterialColors.getColor(context, com.google.android.material.R.attr.colorSurfaceVariant, 0)
        )
        val onSurfaceVariant = MaterialColors.getColor(
            context, com.google.android.material.R.attr.colorOnSurfaceVariant, 0
        )
        val alphaLowSurface = (surfaceContainerLow and 0x00FFFFFF) or (0x73 shl 24)
        val alphaDimContent = (onSurfaceVariant and 0x00FFFFFF) or (0xB3 shl 24)

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(8))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val masterContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        val decoderSection = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        root.addView(sectionLabel(context, dp, "Master channels"))
        root.addView(masterContainer, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) })

        root.addView(decoderSection, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(14) })
        decoderSection.addView(sectionLabel(context, dp, "Core channels"))
        val decoderScroll = MaxHeightScrollView(context).apply {
            maxHeightPx = dp(176)
            isFillViewport = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }
        val decoderGrid = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        decoderScroll.addView(decoderGrid, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        decoderSection.addView(decoderScroll)

        val actionsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(14), 0, 0)
        }
        val btnUnmuteAll = MaterialButton(
            context, null, com.google.android.material.R.style.Widget_Material3_Button_TextButton
        ).apply {
            text = "Unmute all"
            insetTop = 0
            insetBottom = 0
        }
        val btnHelp = MaterialButton(
            context, null, com.google.android.material.R.style.Widget_Material3_Button_TextButton
        ).apply {
            text = "Help"
            insetTop = 0
            insetBottom = 0
        }
        actionsRow.addView(btnUnmuteAll)
        actionsRow.addView(btnHelp)
        root.addView(actionsRow)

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

        lateinit var rebuild: () -> Unit

        fun buildGrid(
            container: LinearLayout,
            items: List<ChannelItem>,
            onToggleMute: (ChannelItem) -> Unit,
            onSoloHold: (ChannelItem) -> Unit
        ) {
            container.removeAllViews()
            val columns = when {
                items.size == 4 -> 2
                items.size <= 2 -> items.size.coerceAtLeast(1)
                else -> 3
            }
            items.chunked(columns).forEach { rowItems ->
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(8) }
                }
                rowItems.forEachIndexed { index, item ->
                    val isActive = item.available && !item.muted
                    val bg = when {
                        !item.available -> alphaLowSurface
                        isActive -> primaryContainer
                        else -> surfaceContainerLow
                    }
                    val fg = when {
                        !item.available -> alphaDimContent
                        isActive -> onPrimaryContainer
                        else -> onSurfaceVariant
                    }
                    val corner = dp(if (isActive) 20 else 10)
                    val card = MaterialCardView(context).apply {
                        radius = corner.toFloat()
                        cardElevation = 0f
                        strokeWidth = 0
                        setCardBackgroundColor(bg)
                        isClickable = item.available
                        isFocusable = item.available
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                            if (index > 0) marginStart = dp(8)
                        }
                    }
                    val label = TextView(context).apply {
                        text = item.name
                        gravity = Gravity.CENTER
                        setTextColor(fg)
                        setTypeface(typeface, if (isActive) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
                        maxLines = 1
                        setPadding(dp(10), dp(8), dp(10), dp(8))
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        )
                    }
                    TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                        label, 9, 14, 1, TypedValue.COMPLEX_UNIT_SP
                    )
                    card.addView(label)
                    if (item.available) {
                        card.setOnClickListener { onToggleMute(item) }
                        card.setOnLongClickListener {
                            onSoloHold(item)
                            true
                        }
                    }
                    row.addView(card)
                }
                repeat(columns - rowItems.size) {
                    row.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
                }
                container.addView(row)
            }
        }

        fun toggleMasterMute(item: ChannelItem) {
            clearMasterSoloFlags()
            runCatching { NativeBridge.setMasterChannelMute(item.channelIndex, !item.muted) }
            masterChannels = masterChannels.map { existing ->
                if (existing.channelIndex == item.channelIndex) existing.copy(muted = !existing.muted)
                else existing
            }
            rebuild()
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
            rebuild()
        }

        fun toggleDecoderMute(item: ChannelItem) {
            if (!item.available) return
            runCatching { NativeBridge.setDecoderToggleChannelMuted(item.channelIndex, !item.muted) }
            decoderChannels = decoderChannels.map { existing ->
                if (existing.channelIndex == item.channelIndex) existing.copy(muted = !existing.muted)
                else existing
            }
            rebuild()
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
            rebuild()
        }

        fun unmuteAll() {
            clearMasterSoloFlags()
            masterChannels.forEach { channel ->
                runCatching { NativeBridge.setMasterChannelMute(channel.channelIndex, false) }
            }
            masterChannels = masterChannels.map { it.copy(muted = false) }
            runCatching { NativeBridge.clearDecoderToggleChannelMutes() }
            decoderChannels = decoderChannels.map { it.copy(muted = false) }
            rebuild()
        }

        rebuild = {
            buildGrid(masterContainer, masterChannels, ::toggleMasterMute, ::soloMasterChannel)
            decoderSection.visibility = if (decoderChannels.isEmpty()) View.GONE else View.VISIBLE
            buildGrid(decoderGrid, decoderChannels, ::toggleDecoderMute, ::soloDecoderChannel)
        }

        loadMasterState()
        loadDecoderState()
        rebuild()

        btnUnmuteAll.setOnClickListener { unmuteAll() }
        btnHelp.setOnClickListener {
            showHelp(context)
        }

        val titleView = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(24), dp(20), dp(12), dp(4))
        }
        titleView.addView(TextView(context).apply {
            text = "Channel controls"
            androidx.core.widget.TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_HeadlineSmall)
            setTextColor(MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurface, 0))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        val titleHelp = MaterialButton(
            context, null, com.google.android.material.R.style.Widget_Material3_Button_IconButton
        ).apply {
            setIconResource(com.flopster101.siliconplayer.R.drawable.ic_info)
            contentDescription = "Help"
            insetTop = 0
            insetBottom = 0
        }
        titleView.addView(titleHelp)

        val dialog = MaterialAlertDialogBuilder(context)
            .setCustomTitle(titleView)
            .setView(root)
            .setPositiveButton("Done", null)
            .create()

        val handler = Handler(Looper.getMainLooper())
        var polling = false
        val pollRunnable = object : Runnable {
            override fun run() {
                if (!polling || !dialog.isShowing) return
                val beforeMaster = masterChannels
                val beforeDecoder = decoderChannels
                loadMasterState()
                loadDecoderState()
                if (beforeMaster != masterChannels || beforeDecoder != decoderChannels) {
                    rebuild()
                }
                handler.postDelayed(this, 500L)
            }
        }

        titleHelp.setOnClickListener { showHelp(context) }

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                dialog.dismiss()
            }
            polling = true
            handler.postDelayed(pollRunnable, 500L)
        }
        dialog.setOnDismissListener {
            polling = false
            handler.removeCallbacksAndMessages(null)
            onDismiss()
        }
        dialog.show()
        return dialog
    }

    private fun sectionLabel(context: Context, dp: (Int) -> Int, text: String): TextView =
        TextView(context).apply {
            this.text = text
            androidx.core.widget.TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_TitleSmall)
            setTextColor(
                MaterialColors.getColor(
                    context, com.google.android.material.R.attr.colorOnSurface, 0
                )
            )
        }

    private fun showHelp(context: Context) {
        MaterialAlertDialogBuilder(context)
            .setTitle("Channel controls help")
            .setMessage(
                listOf(
                    "Tap a channel to mute or unmute it. Long press to solo it, muting every other channel.",
                    "Unavailable channels stay dimmed and update while this dialog is open.",
                    "A core may have its own configurable channels, or only master channels."
                ).joinToString("\n\n") { "• $it" }
            )
            .setPositiveButton("OK", null)
            .show()
    }
}
