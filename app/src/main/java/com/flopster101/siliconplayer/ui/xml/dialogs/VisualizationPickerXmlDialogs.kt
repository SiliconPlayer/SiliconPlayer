package com.flopster101.siliconplayer.ui.xml.dialogs

import android.content.Context
import android.view.LayoutInflater
import androidx.appcompat.app.AlertDialog
import com.flopster101.siliconplayer.VisualizationMode
import com.flopster101.siliconplayer.databinding.SheetVisualizationOptionsBinding
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder

object VisualizationPickerXmlDialogs {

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
        keepScreenOn: Boolean = false,
        onSelectMode: (VisualizationMode) -> Unit = {},
        onKeepScreenOnChanged: (Boolean) -> Unit = {},
        onEnterFullscreen: () -> Unit = {},
        onOpenSettings: () -> Unit = {}
    ): BottomSheetDialog {
        val binding = SheetVisualizationOptionsBinding.inflate(LayoutInflater.from(context))
        val sheet = BottomSheetDialog(context)
        val strokePx = (1.5f * context.resources.displayMetrics.density).toInt()

        val modeButtons: List<Pair<MaterialButton, VisualizationMode>> = listOf(
            binding.btnModeOff to VisualizationMode.Off,
            binding.btnModeBars to VisualizationMode.Bars,
            binding.btnModeOsc to VisualizationMode.Oscilloscope,
            binding.btnModeVu to VisualizationMode.VuMeters,
            binding.btnModeChannelScope to VisualizationMode.ChannelScope,
            binding.btnModeProjectM to VisualizationMode.ProjectM,
            binding.btnModeStarfield to VisualizationMode.Starfield
        )
        modeButtons.forEach { (btn, mode) ->
            btn.strokeWidth = if (mode == currentMode) strokePx else 0
            btn.setOnClickListener {
                sheet.dismiss()
                onSelectMode(mode)
            }
        }

        binding.switchKeepScreenOn.isChecked = keepScreenOn
        binding.switchKeepScreenOn.setOnCheckedChangeListener { _, checked ->
            onKeepScreenOnChanged(checked)
        }
        binding.rowQuickOptions.setOnClickListener {
            sheet.dismiss()
            onEnterFullscreen()
        }
        binding.btnVisGear.setOnClickListener {
            sheet.dismiss()
            onOpenSettings()
        }
        binding.btnOpenVisSettings.setOnClickListener {
            sheet.dismiss()
            onOpenSettings()
        }
        sheet.setContentView(binding.root)
        sheet.show()
        return sheet
    }
}
