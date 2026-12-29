package com.flopster101.siliconplayer.ui.xml.dialogs

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.graphics.ColorUtils
import androidx.core.widget.TextViewCompat
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.ui.dialogs.asArgbInt
import com.flopster101.siliconplayer.ui.dialogs.formatHexRgb
import com.flopster101.siliconplayer.ui.dialogs.hsvToRgb
import com.flopster101.siliconplayer.ui.dialogs.parseHexColor
import com.flopster101.siliconplayer.ui.dialogs.rgbToHsv
import com.flopster101.siliconplayer.ui.xml.common.SiliconTypeface
import com.google.android.material.chip.Chip
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import kotlin.math.roundToInt

object ColorPickerXmlDialog {

    private enum class Mode { Rgb, Hsv }

    fun show(
        context: Context,
        title: String,
        initialColor: Int,
        defaultColor: Int? = null,
        onColorSelected: (Int) -> Unit
    ): AlertDialog {
        val palette = XmlDialogPalette(context)
        var mode = Mode.Rgb
        var red = (initialColor shr 16) and 0xFF
        var green = (initialColor shr 8) and 0xFF
        var blue = initialColor and 0xFF
        val initialHsv = rgbToHsv(red, green, blue)
        var hue = initialHsv.hue
        var saturation = initialHsv.saturation
        var value = initialHsv.value
        var updatingHex = false
        var updatingSliders = false

        val handle = createFloatingXmlDialog(
            context = context,
            palette = palette,
            title = title,
            confirmText = "Save",
            confirmAsTextButton = true,
            dismissText = "Cancel",
            bodyMaxHeightDp = 520f,
            onConfirmClick = { dialog ->
                onColorSelected(asArgbInt(red, green, blue))
                dialog.dismiss()
            }
        )

        val preview = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                palette.dp(44)
            ).apply { bottomMargin = palette.dp(12) }
        }
        handle.bodyContainer.addView(preview)

        val tilHex = TextInputLayout(
            ContextThemeWrapper(context, com.google.android.material.R.style.Widget_Material3_TextInputLayout_OutlinedBox)
        ).apply {
            boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_OUTLINE
            hint = "HEX"
            endIconMode = TextInputLayout.END_ICON_CUSTOM
            setEndIconDrawable(R.drawable.ic_content_copy)
            endIconContentDescription = "Copy HEX"
            setEndIconTintList(ColorStateList.valueOf(palette.onSurfaceVariant))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = palette.dp(12) }
        }
        val editHex = TextInputEditText(tilHex.context).apply {
            isSingleLine = true
            typeface = Typeface.MONOSPACE
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_TitleMedium)
            setTextColor(palette.onSurface)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            imeOptions = EditorInfo.IME_ACTION_DONE
        }
        tilHex.addView(editHex)
        tilHex.setEndIconOnClickListener {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("HEX color", editHex.text?.toString().orEmpty()))
        }
        handle.bodyContainer.addView(tilHex)

        val chipRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = palette.dp(12) }
        }
        val chipRgb = createModeChip(context, palette, "RGB", isStart = true)
        val chipHsv = createModeChip(context, palette, "HSV", isStart = false)
        chipRow.addView(chipRgb)
        chipRow.addView(chipHsv)
        handle.bodyContainer.addView(chipRow)

        val sliderContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        handle.bodyContainer.addView(sliderContainer)

        val s1 = createChannelRow(context, palette)
        val s2 = createChannelRow(context, palette)
        val s3 = createChannelRow(context, palette)
        sliderContainer.addView(s1.root)
        sliderContainer.addView(s2.root)
        sliderContainer.addView(s3.root)

        fun updatePreview() {
            preview.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = palette.dpf(12f)
                setColor(asArgbInt(red, green, blue))
                setStroke(palette.dp(1), ColorUtils.setAlphaComponent(palette.outlineVariant, 153))
            }
        }

        fun updateHexField() {
            val target = formatHexRgb(red, green, blue)
            tilHex.error = null
            if (editHex.text?.toString() != target) {
                updatingHex = true
                editHex.setText(target)
                editHex.setSelection(target.length)
                updatingHex = false
            }
        }

        fun syncChannelRows() {
            updatingSliders = true
            chipRgb.isChecked = mode == Mode.Rgb
            chipHsv.isChecked = mode == Mode.Hsv
            chipRgb.isCheckedIconVisible = mode == Mode.Rgb
            chipHsv.isCheckedIconVisible = mode == Mode.Hsv
            if (mode == Mode.Rgb) {
                s1.bind("Red", "$red", 0f, 255f, red.toFloat())
                s2.bind("Green", "$green", 0f, 255f, green.toFloat())
                s3.bind("Blue", "$blue", 0f, 255f, blue.toFloat())
            } else {
                s1.bind("Hue", "${hue.roundToInt()}°", 0f, 360f, hue.coerceIn(0f, 360f))
                s2.bind("Saturation", "${(saturation * 100f).roundToInt()}%", 0f, 1f, saturation.coerceIn(0f, 1f))
                s3.bind("Value", "${(value * 100f).roundToInt()}%", 0f, 1f, value.coerceIn(0f, 1f))
            }
            updatingSliders = false
        }

        fun onRgbChanged(r: Int, g: Int, b: Int) {
            red = r.coerceIn(0, 255)
            green = g.coerceIn(0, 255)
            blue = b.coerceIn(0, 255)
            val hsv = rgbToHsv(red, green, blue)
            if (hsv.saturation > 0.001f) hue = hsv.hue
            saturation = hsv.saturation
            value = hsv.value
            updatePreview()
            updateHexField()
            s1.valueView.text = "$red"
            s2.valueView.text = "$green"
            s3.valueView.text = "$blue"
        }

        fun onHsvChanged(h: Float, s: Float, v: Float) {
            hue = ((h % 360f) + 360f) % 360f
            saturation = s.coerceIn(0f, 1f)
            value = v.coerceIn(0f, 1f)
            val (r, g, b) = hsvToRgb(hue, saturation, value)
            red = r
            green = g
            blue = b
            updatePreview()
            updateHexField()
            s1.valueView.text = "${hue.roundToInt()}°"
            s2.valueView.text = "${(saturation * 100f).roundToInt()}%"
            s3.valueView.text = "${(value * 100f).roundToInt()}%"
        }

        s1.slider.addOnChangeListener { _, v, fromUser ->
            if (!fromUser || updatingSliders) return@addOnChangeListener
            if (mode == Mode.Rgb) onRgbChanged(v.roundToInt(), green, blue)
            else onHsvChanged(v, saturation, value)
        }
        s2.slider.addOnChangeListener { _, v, fromUser ->
            if (!fromUser || updatingSliders) return@addOnChangeListener
            if (mode == Mode.Rgb) onRgbChanged(red, v.roundToInt(), blue)
            else onHsvChanged(hue, v, value)
        }
        s3.slider.addOnChangeListener { _, v, fromUser ->
            if (!fromUser || updatingSliders) return@addOnChangeListener
            if (mode == Mode.Rgb) onRgbChanged(red, green, v.roundToInt())
            else onHsvChanged(hue, saturation, v)
        }

        chipRgb.setOnClickListener {
            mode = Mode.Rgb
            syncChannelRows()
        }
        chipHsv.setOnClickListener {
            mode = Mode.Hsv
            syncChannelRows()
        }

        editHex.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (updatingHex) return
                val raw = s?.toString().orEmpty()
                val parsed = parseHexColor(raw)
                if (parsed == null) {
                    tilHex.error = if (raw.isNotBlank()) "Invalid HEX" else null
                    return
                }
                tilHex.error = null
                red = (parsed shr 16) and 0xFF
                green = (parsed shr 8) and 0xFF
                blue = parsed and 0xFF
                val hsv = rgbToHsv(red, green, blue)
                if (hsv.saturation > 0.001f) hue = hsv.hue
                saturation = hsv.saturation
                value = hsv.value
                updatePreview()
                syncChannelRows()
            }
        })

        if (defaultColor != null) {
            handle.bodyContainer.addView(createDialogResetButton(context, palette, "Reset to default") {
                red = (defaultColor shr 16) and 0xFF
                green = (defaultColor shr 8) and 0xFF
                blue = defaultColor and 0xFF
                val hsv = rgbToHsv(red, green, blue)
                if (hsv.saturation > 0.001f) hue = hsv.hue
                saturation = hsv.saturation
                value = hsv.value
                updatePreview()
                updateHexField()
                syncChannelRows()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = palette.dp(8) }
            })
        }

        updatePreview()
        updateHexField()
        syncChannelRows()
        handle.dialog.showAdaptiveFloating()
        return handle.dialog
    }

    private fun createModeChip(
        context: Context,
        palette: XmlDialogPalette,
        label: String,
        isStart: Boolean
    ): Chip = Chip(
        ContextThemeWrapper(context, com.google.android.material.R.style.Widget_Material3_Chip_Filter)
    ).apply {
        text = label
        isCheckable = true
        textAlignment = View.TEXT_ALIGNMENT_CENTER
        setCheckedIconResource(R.drawable.ic_check)
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            if (isStart) marginEnd = palette.dp(4) else marginStart = palette.dp(4)
        }
    }

    private class ChannelSliderRow(
        val root: LinearLayout,
        val labelView: TextView,
        val valueView: TextView,
        val slider: com.google.android.material.slider.Slider
    ) {
        fun bind(label: String, valueText: String, min: Float, max: Float, current: Float) {
            labelView.text = label
            valueView.text = valueText
            slider.valueFrom = min
            slider.valueTo = max
            slider.value = current.coerceIn(min, max)
        }
    }

    private fun createChannelRow(context: Context, palette: XmlDialogPalette): ChannelSliderRow {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = palette.dp(6) }
        }
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        val labelView = TextView(context).apply {
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodySmall)
            setTextColor(palette.onSurface)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val valueView = TextView(context).apply {
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelMedium)
            setTextColor(palette.onSurface)
            SiliconTypeface.applyWeight(this, 500)
        }
        header.addView(labelView)
        header.addView(valueView)
        val slider = com.google.android.material.slider.Slider(context).apply {
            isTickVisible = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        root.addView(header)
        root.addView(slider)
        return ChannelSliderRow(root, labelView, valueView, slider)
    }
}
