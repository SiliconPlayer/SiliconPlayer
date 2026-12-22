package com.flopster101.siliconplayer.ui.xml.dialogs

import android.content.Context
import android.view.LayoutInflater
import com.flopster101.siliconplayer.databinding.SheetFilePickerChoiceBinding
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog

internal object FilePickerChoiceXmlSheet {
    fun show(
        context: Context,
        title: String = "Select File Picker",
        subtitle: String? = "Choose how to browse for files",
        systemPickerDescription: String = "Use Android's document picker",
        onSelectSaf: () -> Unit,
        onSelectBuiltIn: () -> Unit
    ): BottomSheetDialog {
        val binding = SheetFilePickerChoiceBinding.inflate(LayoutInflater.from(context))
        binding.tvPickerChoiceTitle.text = title
        binding.tvPickerChoiceSubtitle.text = subtitle.orEmpty()
        binding.tvPickerChoiceSubtitle.visibility =
            if (subtitle.isNullOrBlank()) android.view.View.GONE else android.view.View.VISIBLE
        binding.tvSystemPickerDescription.text = systemPickerDescription

        val sheet = BottomSheetDialog(context)
        binding.cardBuiltInPicker.setOnClickListener {
            sheet.dismiss()
            onSelectBuiltIn()
        }
        binding.cardSystemPicker.setOnClickListener {
            sheet.dismiss()
            onSelectSaf()
        }
        sheet.setContentView(binding.root)
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheet.behavior.skipCollapsed = true
        sheet.show()
        return sheet
    }
}
