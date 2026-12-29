package com.flopster101.siliconplayer.ui.xml.dialogs

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.VisualizationMode
import com.flopster101.siliconplayer.databinding.ItemVisualizationModeCardBinding
import com.flopster101.siliconplayer.databinding.SheetVisualizationOptionsBinding
import com.flopster101.siliconplayer.ui.xml.common.SiliconTypeface
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder

object VisualizationPickerXmlDialogs {

    private data class ModeCardSpec(
        val mode: VisualizationMode,
        val label: String,
        val iconRes: Int
    )

    internal fun modeIconRes(mode: VisualizationMode): Int = when (mode) {
        VisualizationMode.Off -> R.drawable.ic_visibility_off
        VisualizationMode.Bars -> R.drawable.ic_graphic_eq
        VisualizationMode.Oscilloscope -> R.drawable.ic_monitor_heart
        VisualizationMode.VuMeters -> R.drawable.ic_equalizer
        VisualizationMode.ChannelScope -> R.drawable.ic_monitor_heart
        VisualizationMode.ProjectM -> R.drawable.ic_auto_awesome
        VisualizationMode.Starfield -> R.drawable.ic_star_filled
    }

    private val universalModes = listOf(
        ModeCardSpec(VisualizationMode.Off, "Off", modeIconRes(VisualizationMode.Off)),
        ModeCardSpec(VisualizationMode.Bars, "Bars", modeIconRes(VisualizationMode.Bars)),
        ModeCardSpec(VisualizationMode.Oscilloscope, "Oscilloscope", modeIconRes(VisualizationMode.Oscilloscope)),
        ModeCardSpec(VisualizationMode.VuMeters, "VU meters", modeIconRes(VisualizationMode.VuMeters))
    )

    private val advancedModes = listOf(
        ModeCardSpec(VisualizationMode.ChannelScope, "Channel scope", modeIconRes(VisualizationMode.ChannelScope)),
        ModeCardSpec(VisualizationMode.ProjectM, "projectM", modeIconRes(VisualizationMode.ProjectM)),
        ModeCardSpec(VisualizationMode.Starfield, "Starfield", modeIconRes(VisualizationMode.Starfield))
    )

    fun showModePicker(
        context: Context,
        modes: List<VisualizationMode>,
        currentMode: VisualizationMode,
        onSelectMode: (VisualizationMode) -> Unit
    ): AlertDialog {
        val labels = modes.map { it.label }.toTypedArray()
        val checked = modes.indexOf(currentMode).coerceAtLeast(0)
        return MaterialAlertDialogBuilder(context)
            .setTitle("Visualization mode")
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                modes.getOrNull(which)?.let(onSelectMode)
                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    fun showOptionsSheet(
        context: Context,
        currentMode: VisualizationMode,
        availableModes: List<VisualizationMode>,
        keepScreenOn: Boolean = false,
        onSelectMode: (VisualizationMode) -> Unit = {},
        onKeepScreenOnChanged: (Boolean) -> Unit = {},
        onOpenOptions: () -> Unit = {},
        onOpenSelectedSettings: (VisualizationMode) -> Unit = {},
        onOpenSettings: () -> Unit = {}
    ): BottomSheetDialog {
        val binding = SheetVisualizationOptionsBinding.inflate(LayoutInflater.from(context))
        val sheet = BottomSheetDialog(context)
        val inflater = LayoutInflater.from(context)
        val density = context.resources.displayMetrics.density

        val primary = MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, 0)
        val primaryContainer = MaterialColors.getColor(
            context, com.google.android.material.R.attr.colorPrimaryContainer, 0
        )
        val onPrimaryContainer = MaterialColors.getColor(
            context, com.google.android.material.R.attr.colorOnPrimaryContainer, 0
        )
        val onSurface = MaterialColors.getColor(
            context, com.google.android.material.R.attr.colorOnSurface, 0
        )
        val onSurfaceVariant = MaterialColors.getColor(
            context, com.google.android.material.R.attr.colorOnSurfaceVariant, 0
        )
        val surfaceContainerHigh = MaterialColors.getColor(
            context, com.google.android.material.R.attr.colorSurfaceContainerHigh, 0
        )
        val surfaceContainerHighest = MaterialColors.getColor(
            context, com.google.android.material.R.attr.colorSurfaceContainerHighest, 0
        )
        val primaryCircle = blendColor(primaryContainer, primary, 0.15f)
        val strokePx = (1.5f * density).toInt().coerceAtLeast(1)
        val gapPx = (10f * density).toInt()
        var selectedMode = currentMode
        var rebuild: () -> Unit = {}

        SiliconTypeface.applyWeight(binding.tvVisSheetTitle, 700, "title-large", 400)
        SiliconTypeface.applyWeight(binding.tvVisUniversalLabel, 600, "label-large", 500)
        SiliconTypeface.applyWeight(binding.tvVisAdvancedLabel, 600, "label-large", 500)
        SiliconTypeface.applyWeight(binding.tvQuickOptionsTitle, 600, "title-small", 500)
        SiliconTypeface.applyWeight(binding.tvKeepScreenOnTitle, 600, "title-small", 500)
        SiliconTypeface.applyWeight(binding.btnOpenVisSettings, 500)

        fun buildCard(spec: ModeCardSpec, enabled: Boolean): View {
            val cardBinding = ItemVisualizationModeCardBinding.inflate(inflater)
            applyCardState(
                cardBinding = cardBinding,
                spec = spec,
                selected = spec.mode == selectedMode,
                enabled = enabled,
                primary = primary,
                primaryContainer = primaryContainer,
                onPrimaryContainer = onPrimaryContainer,
                onSurface = onSurface,
                onSurfaceVariant = onSurfaceVariant,
                surfaceContainerHigh = surfaceContainerHigh,
                surfaceContainerHighest = surfaceContainerHighest,
                primaryCircle = primaryCircle,
                strokePx = strokePx
            )
            cardBinding.root.setOnClickListener {
                if (enabled) {
                    selectedMode = spec.mode
                    onSelectMode(spec.mode)
                    rebuild()
                }
            }
            return cardBinding.root
        }

        fun addRow(container: LinearLayout, first: ModeCardSpec?, second: ModeCardSpec?, addTopMargin: Boolean) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (addTopMargin) {
                        topMargin = (8f * density).toInt()
                    }
                }
            }
            if (first != null) {
                row.addView(buildCard(first, availableModes.contains(first.mode)), weightedLp())
            }
            if (second != null) {
                if (first != null) {
                    row.addView(View(context), LinearLayout.LayoutParams(gapPx, 1))
                }
                row.addView(buildCard(second, availableModes.contains(second.mode)), weightedLp())
            }
            container.addView(row)
        }

        rebuild = {
            binding.llUniversalCards.removeAllViews()
            binding.llAdvancedCards.removeAllViews()
            universalModes.chunked(2).forEachIndexed { index, chunk ->
                addRow(binding.llUniversalCards, chunk.getOrNull(0), chunk.getOrNull(1), index > 0)
            }
            advancedModes.chunked(2).forEachIndexed { index, chunk ->
                addRow(binding.llAdvancedCards, chunk.getOrNull(0), chunk.getOrNull(1), index > 0)
            }
            val hasQuickOptions = when (selectedMode) {
                VisualizationMode.ChannelScope -> availableModes.contains(VisualizationMode.ChannelScope)
                VisualizationMode.ProjectM -> true
                VisualizationMode.Starfield -> availableModes.contains(VisualizationMode.Starfield)
                else -> false
            }
            binding.rowQuickOptions.isVisible = hasQuickOptions
            binding.rowKeepScreenOn.isVisible = selectedMode != VisualizationMode.Off
            binding.btnOpenVisSettings.isEnabled = selectedMode != VisualizationMode.Off
        }

        binding.switchKeepScreenOn.isChecked = keepScreenOn
        binding.switchKeepScreenOn.setOnCheckedChangeListener { _, checked ->
            onKeepScreenOnChanged(checked)
        }
        binding.rowKeepScreenOn.setOnClickListener {
            binding.switchKeepScreenOn.toggle()
        }
        binding.rowQuickOptions.setOnClickListener {
            sheet.dismiss()
            onOpenOptions()
        }
        binding.btnVisGear.setOnClickListener {
            sheet.dismiss()
            onOpenSettings()
        }
        binding.btnOpenVisSettings.setOnClickListener {
            sheet.dismiss()
            if (selectedMode != VisualizationMode.Off) {
                onOpenSelectedSettings(selectedMode)
            } else {
                onOpenSettings()
            }
        }
        rebuild()
        sheet.setContentView(binding.root)
        val activityBottomInset = (context as? Activity)?.window?.decorView?.let { decor ->
            ViewCompat.getRootWindowInsets(decor)
                ?.getInsets(WindowInsetsCompat.Type.systemBars())?.bottom
        } ?: 0
        val initialHalfHeight = ((context.resources.displayMetrics.heightPixels * 0.5f).toInt() - activityBottomInset)
            .coerceAtLeast(0)
        sheet.behavior.isFitToContents = true
        sheet.behavior.isGestureInsetBottomIgnored = true
        sheet.behavior.skipCollapsed = false
        sheet.behavior.peekHeight = initialHalfHeight
        sheet.behavior.state = BottomSheetBehavior.STATE_COLLAPSED
        sheet.setOnShowListener {
            val sheetView = sheet.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            val parentView = sheetView?.parent as? View
            if (parentView != null && parentView.height > 0) {
                val bottomInset = ViewCompat.getRootWindowInsets(sheetView)
                    ?.getInsets(WindowInsetsCompat.Type.systemBars())?.bottom ?: 0
                val targetPeek = ((parentView.height * 0.5f).toInt() - bottomInset).coerceAtLeast(0)
                if (sheet.behavior.peekHeight != targetPeek) {
                    sheet.behavior.setPeekHeight(targetPeek, false)
                }
            }
        }
        sheet.show()
        return sheet
    }

    private fun applyCardState(
        cardBinding: ItemVisualizationModeCardBinding,
        spec: ModeCardSpec,
        selected: Boolean,
        enabled: Boolean,
        primary: Int,
        primaryContainer: Int,
        onPrimaryContainer: Int,
        onSurface: Int,
        onSurfaceVariant: Int,
        surfaceContainerHigh: Int,
        surfaceContainerHighest: Int,
        primaryCircle: Int,
        strokePx: Int
    ) {
        cardBinding.root.setCardBackgroundColor(
            ColorStateList.valueOf(if (selected) primaryContainer else surfaceContainerHigh)
        )
        cardBinding.root.setStrokeColor(ColorStateList.valueOf(if (selected) primary else 0))
        cardBinding.root.strokeWidth = if (selected) strokePx else 0
        cardBinding.root.alpha = if (enabled) 1f else 0.45f
        cardBinding.root.isEnabled = enabled
        cardBinding.root.isClickable = enabled
        cardBinding.root.isFocusable = enabled
        cardBinding.modeCardIconCircle.setCardBackgroundColor(
            if (selected) primaryCircle else surfaceContainerHighest
        )
        cardBinding.modeCardIcon.setImageResource(spec.iconRes)
        cardBinding.modeCardIcon.imageTintList = ColorStateList.valueOf(
            if (selected) primary else onSurfaceVariant
        )
        cardBinding.modeCardLabel.text = spec.label
        cardBinding.modeCardLabel.setTextColor(if (selected) onPrimaryContainer else onSurface)
        SiliconTypeface.applyWeight(cardBinding.modeCardLabel, if (selected) 700 else 500)
    }

    private fun weightedLp(): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)

    private fun blendColor(base: Int, overlay: Int, alpha: Float): Int {
        val r = ((overlay shr 16 and 0xFF) * alpha + (base shr 16 and 0xFF) * (1f - alpha)).toInt()
        val g = ((overlay shr 8 and 0xFF) * alpha + (base shr 8 and 0xFF) * (1f - alpha)).toInt()
        val b = ((overlay and 0xFF) * alpha + (base and 0xFF) * (1f - alpha)).toInt()
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
}
