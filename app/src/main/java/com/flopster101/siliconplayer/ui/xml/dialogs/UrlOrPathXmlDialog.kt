package com.flopster101.siliconplayer.ui.xml.dialogs

import android.content.Context
import android.view.LayoutInflater
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import com.flopster101.siliconplayer.databinding.DialogTextInputBinding
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.dialog.MaterialAlertDialogBuilder

object UrlOrPathXmlDialog {

    fun show(
        context: Context,
        initialValue: String = "",
        onOpen: (String) -> Unit
    ): AlertDialog = showWithOptions(context, initialValue) { input, _ -> onOpen(input) }

    fun showWithOptions(
        context: Context,
        initialValue: String = "",
        onOpen: (input: String, forceCaching: Boolean) -> Unit
    ): AlertDialog {
        val binding = DialogTextInputBinding.inflate(LayoutInflater.from(context))
        binding.tvDialogMessage.isVisible = true
        binding.tvDialogMessage.text = "Supported: /unix/path, file:///path/to/file, http(s)://example/file"
        binding.tilInput.hint = "Path or URL"
        binding.etInput.setText(initialValue)

        val checkForceCache = MaterialCheckBox(context).apply {
            text = "Force caching"
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (8 * context.resources.displayMetrics.density).toInt()
            }
        }
        (binding.root as? LinearLayout)?.addView(checkForceCache)

        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle("Open URL or path")
            .setView(binding.root)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Open", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val input = binding.etInput.text?.toString()?.trim().orEmpty()
                if (input.isEmpty()) {
                    binding.tilInput.error = "Enter a URL or file path"
                    return@setOnClickListener
                }
                binding.tilInput.error = null
                dialog.dismiss()
                onOpen(input, checkForceCache.isChecked)
            }
        }
        dialog.show()
        return dialog
    }
}
