package com.flopster101.siliconplayer.ui.xml.dialogs

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import androidx.appcompat.app.AlertDialog
import com.flopster101.siliconplayer.databinding.DialogColorPickerBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder

object ColorPickerXmlDialog {

    fun show(
        context: Context,
        title: String,
        initialColor: Int,
        defaultColor: Int? = null,
        onColorSelected: (Int) -> Unit
    ): AlertDialog {
        val binding = DialogColorPickerBinding.inflate(LayoutInflater.from(context))
        val hsv = FloatArray(3)
        Color.colorToHSV(initialColor, hsv)
        var currentColor = initialColor or (0xFF shl 24)
        var updating = false

        fun updateSwatch(color: Int, syncHex: Boolean) {
            currentColor = color or (0xFF shl 24)
            binding.colorPreviewSwatch.background = GradientDrawable().apply {
                setColor(currentColor)
                cornerRadius = 14f * context.resources.displayMetrics.density
            }
            if (syncHex) {
                updating = true
                binding.etHex.setText(String.format("#%06X", currentColor and 0xFFFFFF))
                updating = false
            }
        }

        fun syncSlidersFromColor(color: Int) {
            updating = true
            Color.colorToHSV(color, hsv)
            binding.sliderHue.value = hsv[0].coerceIn(0f, 360f)
            binding.sliderSaturation.value = hsv[1].coerceIn(0f, 1f)
            binding.sliderValue.value = hsv[2].coerceIn(0f, 1f)
            updating = false
            updateSwatch(color, syncHex = true)
        }

        syncSlidersFromColor(currentColor)

        val onSliderChange = {
            if (!updating) {
                hsv[0] = binding.sliderHue.value
                hsv[1] = binding.sliderSaturation.value
                hsv[2] = binding.sliderValue.value
                updateSwatch(Color.HSVToColor(hsv), syncHex = true)
            }
        }
        binding.sliderHue.addOnChangeListener { _, _, _ -> onSliderChange() }
        binding.sliderSaturation.addOnChangeListener { _, _, _ -> onSliderChange() }
        binding.sliderValue.addOnChangeListener { _, _, _ -> onSliderChange() }

        binding.etHex.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (updating) return
                val raw = s?.toString()?.trim().orEmpty()
                val normalized = if (raw.startsWith("#")) raw else "#$raw"
                if (normalized.length == 7) {
                    runCatching { Color.parseColor(normalized) }.onSuccess { parsed ->
                        binding.tilHex.error = null
                        updating = true
                        Color.colorToHSV(parsed, hsv)
                        binding.sliderHue.value = hsv[0].coerceIn(0f, 360f)
                        binding.sliderSaturation.value = hsv[1].coerceIn(0f, 1f)
                        binding.sliderValue.value = hsv[2].coerceIn(0f, 1f)
                        updating = false
                        updateSwatch(parsed, syncHex = false)
                    }.onFailure {
                        binding.tilHex.error = "Invalid hex color"
                    }
                }
            }
        })

        val builder = MaterialAlertDialogBuilder(context)
            .setTitle(title)
            .setView(binding.root)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Apply") { _, _ -> onColorSelected(currentColor) }

        if (defaultColor != null) {
            builder.setNeutralButton("Reset") { _, _ -> onColorSelected(defaultColor) }
        }
        return builder.show()
    }
}
