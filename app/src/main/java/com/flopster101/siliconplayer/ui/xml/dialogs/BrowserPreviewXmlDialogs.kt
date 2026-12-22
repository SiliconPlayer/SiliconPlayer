package com.flopster101.siliconplayer.ui.xml.dialogs

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import androidx.appcompat.app.AlertDialog
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import com.flopster101.siliconplayer.databinding.DialogImagePreviewBinding
import com.flopster101.siliconplayer.databinding.DialogTextPreviewBinding
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object BrowserPreviewXmlDialogs {

    fun showTextPreview(
        context: Context,
        fileName: String,
        textContent: String
    ): AlertDialog {
        val binding = DialogTextPreviewBinding.inflate(LayoutInflater.from(context))
        binding.tvTextPreview.text = textContent
        binding.root.background = previewBackground(context)
        return MaterialAlertDialogBuilder(context)
            .setTitle(fileName)
            .setView(binding.root)
            .setPositiveButton("Copy all") { _, _ ->
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                clipboard?.setPrimaryClip(ClipData.newPlainText("Text preview", textContent))
            }
            .setNegativeButton("Close", null)
            .show()
    }

    fun showImagePreview(
        context: Context,
        fileName: String,
        imageFile: File,
        scope: CoroutineScope
    ): AlertDialog {
        val binding = DialogImagePreviewBinding.inflate(LayoutInflater.from(context))
        binding.root.background = previewBackground(context)
        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(fileName)
            .setView(binding.root)
            .setPositiveButton("Close", null)
            .show()
        scope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                runCatching { BitmapFactory.decodeFile(imageFile.absolutePath) }.getOrNull()
            }
            binding.imagePreviewProgress.isVisible = false
            if (bitmap != null) {
                binding.imagePreviewImage.setImageBitmap(bitmap)
                binding.imagePreviewImage.isVisible = true
            } else {
                binding.imagePreviewError.isVisible = true
            }
        }
        return dialog
    }

    private fun previewBackground(context: Context): GradientDrawable {
        val density = context.resources.displayMetrics.density
        val surfaceVariant = MaterialColors.getColor(
            context,
            com.google.android.material.R.attr.colorSurfaceVariant,
            0
        )
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 12f * density
            setColor(ColorUtils.setAlphaComponent(surfaceVariant, (255 * 0.42f).toInt()))
        }
    }
}
