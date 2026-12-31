package com.flopster101.siliconplayer.ui.xml.dialogs

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.Editable
import android.text.TextWatcher
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListPopupWindow
import android.widget.TextView
import androidx.appcompat.widget.AppCompatEditText
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import androidx.core.widget.TextViewCompat
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.export.AudioExportDialogSource
import com.flopster101.siliconplayer.export.audioExportSubtuneLabel
import com.flopster101.siliconplayer.formatTime
import com.flopster101.siliconplayer.ui.xml.common.SiliconTypeface
import com.flopster101.siliconplayer.ui.xml.common.applyXmlAnimationScale
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.materialswitch.MaterialSwitch
import java.util.WeakHashMap
import kotlin.math.roundToInt

private fun Context.dpView(value: Int): Int =
    (value * resources.displayMetrics.density + 0.5f).toInt()

internal fun exportTextView(
    context: Context,
    palette: XmlDialogPalette,
    text: String = "",
    styleRes: Int = com.google.android.material.R.style.TextAppearance_Material3_BodyLarge,
    color: Int = palette.onSurface,
    weight: Int = Typeface.NORMAL
): TextView = TextView(context).apply {
    this.text = text
    TextViewCompat.setTextAppearance(this, styleRes)
    setTextColor(color)
    if (weight != Typeface.NORMAL) setTypeface(typeface, weight)
    includeFontPadding = false
}

internal fun exportLabel(context: Context, palette: XmlDialogPalette, text: String): TextView =
    exportTextView(
        context,
        palette,
        text,
        com.google.android.material.R.style.TextAppearance_Material3_BodySmall,
        palette.onSurfaceVariant
    ).apply {
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            marginStart = context.dpView(4)
            bottomMargin = context.dpView(6)
        }
    }

internal fun exportSectionLabel(context: Context, palette: XmlDialogPalette, text: String): TextView =
    exportTextView(
        context,
        palette,
        text,
        com.google.android.material.R.style.TextAppearance_Material3_LabelLarge,
        palette.onSurfaceVariant
    ).apply {
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            marginStart = context.dpView(8)
            bottomMargin = context.dpView(8)
        }
    }

internal fun exportSpacer(context: Context, heightDp: Int = 12): View =
    View(context).apply {
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            context.dpView(heightDp)
        )
    }

internal fun exportRowParams(weight: Float = 0f, margins: Int = 0): LinearLayout.LayoutParams =
    LinearLayout.LayoutParams(
        if (weight > 0f) 0 else ViewGroup.LayoutParams.WRAP_CONTENT,
        ViewGroup.LayoutParams.WRAP_CONTENT,
        weight
    ).apply {
        if (margins > 0) marginEnd = margins
    }

internal fun exportCard(
    context: Context,
    palette: XmlDialogPalette,
    clickable: Boolean = false
): MaterialCardView = MaterialCardView(context).apply {
    radius = context.dpView(16).toFloat()
    setCardBackgroundColor(palette.surfaceContainerLow)
    strokeColor = palette.outlineVariant
    strokeWidth = 0
    cardElevation = 0f
    setContentPadding(0, 0, 0, 0)
    isClickable = clickable
    isFocusable = clickable
    layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    )
}

internal class ExportDropdownControl<T>(
    private val context: Context,
    private val label: String,
    private val palette: XmlDialogPalette,
    private val valueLabel: (T) -> String,
    private val onSelected: (T) -> Unit
) {
    val view: View = LayoutInflater.from(context)
        .inflate(R.layout.view_audio_export_dropdown, null, false).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
    private val labelView = view.findViewById<TextView>(R.id.exportDropdownLabel)
    private val card = view.findViewById<MaterialCardView>(R.id.exportDropdownLayout)
    private val field = view.findViewById<TextView>(R.id.exportDropdownField)
    private val arrow = view.findViewById<ImageView>(R.id.exportDropdownArrow)
    private var values: List<T> = emptyList()
    private var enabled = true

    init {
        labelView.text = label
        card.foreground = xmlRippleDrawable(
            palette.rippleColor,
            Color.TRANSPARENT,
            context.dpView(14).toFloat()
        )
        card.setOnClickListener { showMenu() }
    }

    private fun showMenu() {
        if (!enabled || values.isEmpty()) return
        val popup = ListPopupWindow(context)
        popup.anchorView = card
        popup.width = card.width
        popup.height = if (values.size > 6) {
            context.dpView(288)
        } else {
            ViewGroup.LayoutParams.WRAP_CONTENT
        }
        popup.verticalOffset = context.dpView(4)
        popup.isModal = true
        popup.setBackgroundDrawable(GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = context.dpView(14).toFloat()
            setColor(palette.surfaceContainer)
        })
        popup.setAdapter(object : ArrayAdapter<T>(context, 0, values) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val item = requireNotNull(getItem(position))
                val row = (convertView as? TextView) ?: exportTextView(
                    context,
                    palette,
                    styleRes = com.google.android.material.R.style.TextAppearance_Material3_BodyLarge
                ).apply {
                    minHeight = context.dpView(48)
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(
                        context.dpView(16),
                        context.dpView(8),
                        context.dpView(16),
                        context.dpView(8)
                    )
                    background = xmlRippleDrawable(
                        palette.rippleColor,
                        Color.TRANSPARENT,
                        0f
                    )
                }
                row.text = valueLabel(item)
                return row
            }
        })
        popup.setOnItemClickListener { _, _, position, _ ->
            val chosen = values[position]
            field.text = valueLabel(chosen)
            popup.dismiss()
            onSelected(chosen)
        }
        popup.setOnDismissListener {
            arrow.animate().rotation(0f).setDuration(150L).start()
        }
        arrow.animate().rotation(180f).setDuration(150L).start()
        popup.show()
    }

    fun update(
        values: List<T>,
        selected: T,
        enabled: Boolean = true,
        visible: Boolean = true
    ) {
        this.values = values
        this.enabled = enabled
        field.text = valueLabel(selected)
        card.isEnabled = enabled
        view.alpha = if (enabled) 1f else 0.38f
        view.isVisible = visible
    }
}

internal class ExportInputControl(
    private val context: Context,
    private val label: String,
    private val palette: XmlDialogPalette,
    private val allowed: (String) -> Boolean = { true },
    private val onChanged: (String) -> Unit
) {
    val view: View = LayoutInflater.from(context)
        .inflate(R.layout.view_audio_export_input, null, false).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
    private val labelView = view.findViewById<TextView>(R.id.exportInputLabel)
    private val card = view.findViewById<MaterialCardView>(R.id.exportInputLayout)
    private val edit = view.findViewById<AppCompatEditText>(R.id.exportInputField)
    private var suppress = false
    private var lastValid = ""

    init {
        labelView.text = label
        edit.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (suppress) return
                val raw = s?.toString().orEmpty()
                if (!allowed(raw)) {
                    suppress = true
                    edit.setText(lastValid)
                    edit.setSelection(lastValid.length)
                    suppress = false
                    return
                }
                lastValid = raw
                onChanged(raw)
            }
        })
    }

    fun setLabel(newLabel: String) {
        labelView.text = newLabel
    }

    fun update(
        value: String,
        error: Boolean = false,
        enabled: Boolean = true,
        visible: Boolean = true
    ) {
        suppress = true
        lastValid = value
        if (edit.text?.toString() != value) edit.setText(value)
        suppress = false
        card.strokeColor = if (error) palette.error else palette.outlineVariant
        edit.isEnabled = enabled
        view.alpha = if (enabled) 1f else 0.38f
        view.isVisible = visible
    }
}

internal class ExportSwitchRowControl(
    context: Context,
    palette: XmlDialogPalette,
    title: String,
    initialSubtitle: String? = null,
    private val onCheckedChange: (Boolean) -> Unit
) {
    val view: LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = context.dpView(48)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }
    private val titleView = exportTextView(
        context,
        palette,
        title,
        com.google.android.material.R.style.TextAppearance_Material3_BodyLarge
    )
    private val subtitleView = exportTextView(
        context,
        palette,
        initialSubtitle.orEmpty(),
        com.google.android.material.R.style.TextAppearance_Material3_BodyMedium,
        palette.onSurfaceVariant
    ).apply { isVisible = !initialSubtitle.isNullOrBlank() }
    private var suppress = false
    private val switch = MaterialSwitch(context).apply {
        setOnCheckedChangeListener { _, checked -> if (!suppress) onCheckedChange(checked) }
    }

    init {
        val textColumn = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = context.dpView(12)
            }
        }
        textColumn.addView(titleView)
        textColumn.addView(subtitleView)
        view.addView(textColumn)
        view.addView(switch)
        view.setOnClickListener {
            if (switch.isEnabled) switch.toggle()
        }
    }

    fun update(
        checked: Boolean,
        enabled: Boolean = true,
        subtitleText: String? = null,
        visible: Boolean = true
    ) {
        suppress = true
        if (switch.isChecked != checked) switch.isChecked = checked
        suppress = false
        switch.isEnabled = enabled
        view.alpha = if (enabled) 1f else 0.38f
        view.isEnabled = enabled
        view.isVisible = visible
        if (!subtitleText.isNullOrBlank()) {
            subtitleView.text = subtitleText
            subtitleView.isVisible = true
        } else {
            subtitleView.isVisible = false
        }
    }
}

internal class ExportConnectedToggleControl<T>(
    private val context: Context,
    private val palette: XmlDialogPalette,
    private val values: List<T>,
    private val valueLabel: (T) -> String,
    private val valueIcon: (T) -> Int? = { null },
    private val onSelected: (T) -> Unit
) {
    private class ButtonState(
        val view: FrameLayout,
        val background: GradientDrawable,
        val mask: GradientDrawable,
        val label: TextView,
        val icon: ImageView?,
        val index: Int,
        val value: Any?,
        val cornerHolder: FloatValueHolder,
        val spring: SpringAnimation
    ) {
        var selected = false
        var enabled = true
        var pressed = false
        var initialized = false
        var backgroundColor = Color.TRANSPARENT
        var contentColor = Color.TRANSPARENT
        var backgroundAnimator: ValueAnimator? = null
        var contentAnimator: ValueAnimator? = null
        var startRadii = FloatArray(4)
        var targetRadii = FloatArray(4)
        var currentRadii = FloatArray(4)
    }

    val view = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            context.dpView(40)
        )
    }
    private val buttons = values.mapIndexed { index, value ->
        val background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
        }
        val mask = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(Color.WHITE)
        }
        val button = FrameLayout(context).apply {
            this.background = RippleDrawable(
                ColorStateList.valueOf(palette.rippleColor),
                background,
                mask
            )
            isClickable = true
            isFocusable = true
        }
        val contentRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(context.dpView(12), 0, context.dpView(12), 0)
        }
        val iconRes = valueIcon(value)
        val icon = iconRes?.let { res ->
            ImageView(context).apply {
                setImageResource(res)
                layoutParams = LinearLayout.LayoutParams(
                    context.dpView(18),
                    context.dpView(18)
                ).apply { marginEnd = context.dpView(6) }
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }.also(contentRow::addView)
        }
        val label = exportTextView(
            context,
            palette,
            valueLabel(value),
            com.google.android.material.R.style.TextAppearance_Material3_LabelLarge
        ).apply {
            maxLines = 1
            SiliconTypeface.applyWeight(this, 500)
        }
        contentRow.addView(label)
        button.addView(
            contentRow,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        val holder = FloatValueHolder(1f)
        val spring = SpringAnimation(holder).apply {
            spring = SpringForce(1f).apply {
                dampingRatio = 0.65f
                stiffness = EXPORT_SPRING_STIFFNESS
            }
        }
        ButtonState(
            button,
            background,
            mask,
            label,
            icon,
            index,
            value,
            holder,
            spring
        )
    }

    init {
        buttons.forEach { state ->
            view.addView(
                state.view,
                LinearLayout.LayoutParams(0, context.dpView(40), 1f).apply {
                    if (state.index > 0) marginStart = context.dpView(2)
                }
            )
            state.spring.addUpdateListener { _, fraction, _ ->
                for (corner in 0 until 4) {
                    state.currentRadii[corner] = state.startRadii[corner] +
                        (state.targetRadii[corner] - state.startRadii[corner]) * fraction
                }
                applyRadii(state)
            }
            state.view.setOnClickListener {
                @Suppress("UNCHECKED_CAST")
                onSelected(state.value as T)
            }
            state.view.setOnTouchListener { _, event ->
                if (!state.enabled) return@setOnTouchListener false
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        state.pressed = true
                        updateCorners(state, animate = true)
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        state.pressed = false
                        updateCorners(state, animate = true)
                    }
                }
                false
            }
        }
    }

    private fun targetRadii(state: ButtonState): FloatArray {
        val left = when {
            state.selected || state.index == 0 -> context.dpView(20).toFloat()
            state.pressed -> context.dpView(6).toFloat()
            else -> context.dpView(8).toFloat()
        }
        val right = when {
            state.selected || state.index == values.lastIndex -> context.dpView(20).toFloat()
            state.pressed -> context.dpView(6).toFloat()
            else -> context.dpView(8).toFloat()
        }
        return floatArrayOf(left, right, right, left)
    }

    private fun applyRadii(state: ButtonState) {
        val radii = state.currentRadii
        val flattened = floatArrayOf(
            radii[0], radii[0],
            radii[1], radii[1],
            radii[2], radii[2],
            radii[3], radii[3]
        ).map { it.coerceAtLeast(0f) }.toFloatArray()
        state.background.cornerRadii = flattened
        state.mask.cornerRadii = flattened
    }

    private fun updateCorners(state: ButtonState, animate: Boolean) {
        val targets = targetRadii(state)
        if (!state.initialized || !animate) {
            state.spring.cancel()
            state.currentRadii = targets.copyOf()
            state.startRadii = targets.copyOf()
            state.targetRadii = targets.copyOf()
            applyRadii(state)
            return
        }
        if (state.targetRadii.contentEquals(targets) && state.spring.isRunning) return
        state.spring.cancel()
        state.startRadii = state.currentRadii.copyOf()
        state.targetRadii = targets
        if (!state.spring.spring.applyXmlAnimationScale(context, EXPORT_SPRING_STIFFNESS)) {
            state.currentRadii = targets.copyOf()
            applyRadii(state)
            return
        }
        state.spring.setStartValue(0f)
        state.spring.animateToFinalPosition(1f)
    }

    private fun animateColor(
        from: Int,
        to: Int,
        previous: ValueAnimator?,
        update: (Int) -> Unit
    ): ValueAnimator? {
        previous?.cancel()
        if (from == to) {
            update(to)
            return null
        }
        return ValueAnimator.ofObject(ArgbEvaluator(), from, to).apply {
            duration = 200L
            interpolator = FastOutSlowInInterpolator()
            addUpdateListener { update(it.animatedValue as Int) }
            start()
        }
    }

    fun update(selected: T, enabled: (T) -> Boolean = { true }) {
        buttons.forEach { state ->
            val isSelected = state.value == selected
            val isEnabled = enabled(values[state.index])
            val changed = state.selected != isSelected || state.enabled != isEnabled
            state.selected = isSelected
            state.enabled = isEnabled
            state.view.isSelected = isSelected
            state.view.isEnabled = isEnabled
            state.view.isClickable = isEnabled
            state.view.isFocusable = isEnabled
            val targetBackground = when {
                !isEnabled -> ColorUtils.setAlphaComponent(palette.onSurface, (0.08f * 255).roundToInt())
                isSelected -> palette.secondaryContainer
                else -> palette.surfaceContainerHigh
            }
            val targetContent = when {
                !isEnabled -> ColorUtils.setAlphaComponent(palette.onSurface, (0.38f * 255).roundToInt())
                isSelected -> palette.onSecondaryContainer
                else -> palette.onSurfaceVariant
            }
            if (!state.initialized) {
                state.backgroundColor = targetBackground
                state.contentColor = targetContent
                state.background.setColor(targetBackground)
                state.label.setTextColor(targetContent)
                state.icon?.setTintCompat(targetContent)
            } else if (changed) {
                state.backgroundAnimator = animateColor(
                    state.backgroundColor,
                    targetBackground,
                    state.backgroundAnimator
                ) {
                    state.backgroundColor = it
                    state.background.setColor(it)
                }
                state.contentAnimator = animateColor(
                    state.contentColor,
                    targetContent,
                    state.contentAnimator
                ) {
                    state.contentColor = it
                    state.label.setTextColor(it)
                    state.icon?.setTintCompat(it)
                }
            }
            if (!state.initialized || changed) updateCorners(state, animate = state.initialized)
            state.initialized = true
        }
    }
}

internal class XmlCollapsibleSection(
    private val context: Context,
    private val palette: XmlDialogPalette,
    title: String,
    styleHeader: (title: TextView, summary: TextView) -> Unit = { _, _ -> }
) {
    private var expanded = false
    private val card = exportCard(context, palette)
    private val header = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(
            context.dpView(14),
            context.dpView(12),
            context.dpView(14),
            context.dpView(12)
        )
    }
    private val titleView = exportTextView(
        context,
        palette,
        title,
        com.google.android.material.R.style.TextAppearance_Material3_BodyLarge
    )
    private val summaryView = exportTextView(
        context,
        palette,
        "",
        com.google.android.material.R.style.TextAppearance_Material3_BodySmall,
        palette.onSurfaceVariant
    ).apply {
        gravity = Gravity.END
        maxLines = 1
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = context.dpView(8)
        }
    }
    private val chevron = ImageView(context).apply {
        setImageResource(R.drawable.ic_keyboard_arrow_down)
        setTintCompat(palette.onSurfaceVariant)
        layoutParams = LinearLayout.LayoutParams(context.dpView(20), context.dpView(20))
        contentDescription = "Expand"
    }
    val content = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(
            context.dpView(14),
            0,
            context.dpView(14),
            context.dpView(14)
        )
        isVisible = false
    }
    val view: View = card

    init {
        styleHeader(titleView, summaryView)
        header.addView(titleView)
        header.addView(summaryView)
        header.addView(chevron)
        header.setOnClickListener { setExpanded(!expanded, notify = true) }
        card.addView(
            LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(header)
                addView(content)
            }
        )
    }

    var onToggle: ((Boolean) -> Unit)? = null

    fun updateSummary(summary: String) {
        summaryView.text = summary
    }

    fun setExpanded(value: Boolean, notify: Boolean = false, animate: Boolean = true) {
        if (expanded == value) return
        expanded = value
        animateExportVisibility(content, value, animate)
        chevron.rotation = if (value) 180f else 0f
        chevron.contentDescription = if (value) "Collapse" else "Expand"
        if (notify) onToggle?.invoke(value)
    }

    fun addContent(child: View) {
        val params = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = context.dpView(12) }
        content.addView(child, params)
    }
}

internal class ExportDestinationCard(
    private val context: Context,
    private val palette: XmlDialogPalette,
    onChoose: () -> Unit
) {
    private val card = exportCard(context, palette)
    private val label = exportTextView(
        context,
        palette,
        "",
        com.google.android.material.R.style.TextAppearance_Material3_TitleMedium,
        palette.onSurface
    ).apply {
        maxLines = 1
        SiliconTypeface.applyWeight(this, 500)
    }
    private val description = exportTextView(
        context,
        palette,
        "",
        com.google.android.material.R.style.TextAppearance_Material3_BodyMedium,
        palette.onSurfaceVariant
    ).apply { maxLines = 1 }
    val view: View = card

    init {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dpView(12), context.dpView(12), context.dpView(4), context.dpView(12))
        }
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        column.addView(label)
        column.addView(description)
        row.addView(column)
        row.addView(
            ImageButton(context).apply {
                setImageResource(R.drawable.ic_folder)
                setTintCompat(palette.onSurfaceVariant)
                contentDescription = "Choose destination"
                background = null
                layoutParams = LinearLayout.LayoutParams(context.dpView(44), context.dpView(44))
                setOnClickListener { onChoose() }
            }
        )
        card.addView(row)
    }

    fun update(labelText: String, descriptionText: String) {
        label.text = labelText
        description.text = descriptionText
    }
}

internal fun buildExportSourceCard(
    context: Context,
    palette: XmlDialogPalette,
    source: AudioExportDialogSource
): View {
    val view = LayoutInflater.from(context)
        .inflate(R.layout.dialog_audio_export, null, false)
    view.findViewById<TextView>(R.id.tvExportSource).apply {
        text = source.title
        SiliconTypeface.applyWeight(this, 500)
    }
    view.findViewById<TextView>(R.id.tvExportArtist).text = source.artist
    val details = listOfNotNull(
        audioExportSubtuneLabel(source.subtuneIndex, source.subtuneCount),
        source.decoderName?.takeIf { it.isNotBlank() }
    ).joinToString(" · ")
    val detailsView = view.findViewById<TextView>(R.id.tvExportDetails)
    detailsView.text = details
    detailsView.isVisible = details.isNotEmpty()
    val durationView = view.findViewById<TextView>(R.id.tvExportDuration)
    if (source.durationSeconds > 0.0 && source.durationSeconds.isFinite()) {
        durationView.text = formatTime(source.durationSeconds)
        durationView.isVisible = true
    } else {
        durationView.isVisible = false
    }
    return view
}

internal class ExportExternalBinaryRow(
    context: Context,
    palette: XmlDialogPalette,
    onChoose: () -> Unit
) {
    val view: LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.BOTTOM
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }
    private val valueView = exportTextView(
        context,
        palette,
        "No binary imported",
        com.google.android.material.R.style.TextAppearance_Material3_BodyLarge
    ).apply {
        maxLines = 1
        setPadding(context.dpView(12), context.dpView(12), context.dpView(12), context.dpView(12))
    }

    init {
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        column.addView(exportLabel(context, palette, "FFmpeg binary"))
        column.addView(exportCard(context, palette).apply {
            strokeWidth = context.dpView(1)
            radius = context.dpView(14).toFloat()
            addView(
                valueView,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        })
        val button = MaterialButton(
            ContextThemeWrapper(context, com.google.android.material.R.style.Widget_Material3_Button_OutlinedButton)
        ).apply {
            text = "Import"
            insetTop = 0
            insetBottom = 0
            minHeight = context.dpView(40)
            minimumHeight = context.dpView(40)
            cornerRadius = context.dpView(12)
            setOnClickListener { onChoose() }
        }
        view.addView(column)
        view.addView(
            button,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = context.dpView(12) }
        )
    }

    fun update(label: String?) {
        valueView.text = label ?: "No binary imported"
    }
}

internal fun exportFieldRow(
    context: Context,
    vararg children: Pair<View, Float>
): LinearLayout = LinearLayout(context).apply {
    layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    )
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.TOP
    children.forEachIndexed { index, (child, weight) ->
        val params = LinearLayout.LayoutParams(
            if (weight > 0f) 0 else ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            weight
        )
        if (index > 0) params.marginStart = context.dpView(10)
        addView(child, params)
    }
}


private val exportVisibilityAnimators = WeakHashMap<View, ValueAnimator>()

internal fun animateExportVisibility(view: View, visible: Boolean, animate: Boolean = true) {
    exportVisibilityAnimators.remove(view)?.cancel()
    if (!animate) {
        view.isVisible = visible
        view.alpha = 1f
        view.layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
        return
    }
    if (visible) {
        val parentWidth = (view.parent as? View)?.width?.takeIf { it > 0 }
            ?: view.resources.displayMetrics.widthPixels
        view.layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
        view.measure(
            View.MeasureSpec.makeMeasureSpec(parentWidth, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val startHeight = if (view.isVisible) view.height else 0
        val targetHeight = view.measuredHeight.coerceAtLeast(1)
        view.isVisible = true
        view.layoutParams.height = startHeight
        view.alpha = if (startHeight == 0) 0f else view.alpha
        view.requestLayout()
        ValueAnimator.ofInt(startHeight, targetHeight).apply {
            duration = 220L
            interpolator = FastOutSlowInInterpolator()
            addUpdateListener { animator ->
                view.layoutParams.height = animator.animatedValue as Int
                view.alpha = animator.animatedFraction
                view.requestLayout()
            }
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(animation: Animator) { cancelled = true }
                override fun onAnimationEnd(animation: Animator) {
                    exportVisibilityAnimators.remove(view)
                    if (!cancelled) {
                        view.layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
                        view.alpha = 1f
                        view.requestLayout()
                    }
                }
            })
            exportVisibilityAnimators[view] = this
            start()
        }
    } else {
        if (!view.isVisible) return
        val startHeight = view.height
        val startAlpha = view.alpha
        ValueAnimator.ofInt(startHeight, 0).apply {
            duration = 200L
            interpolator = FastOutSlowInInterpolator()
            addUpdateListener { animator ->
                view.layoutParams.height = animator.animatedValue as Int
                view.alpha = startAlpha * (1f - animator.animatedFraction)
                view.requestLayout()
            }
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(animation: Animator) { cancelled = true }
                override fun onAnimationEnd(animation: Animator) {
                    exportVisibilityAnimators.remove(view)
                    if (!cancelled) {
                        view.isVisible = false
                        view.layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
                        view.alpha = 1f
                        view.requestLayout()
                    }
                }
            })
            exportVisibilityAnimators[view] = this
            start()
        }
    }
}

private const val EXPORT_SPRING_STIFFNESS = 420f
