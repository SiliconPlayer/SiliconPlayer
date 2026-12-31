package com.flopster101.siliconplayer.ui.xml.dialogs

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.text.InputType
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.graphics.ColorUtils
import androidx.core.widget.TextViewCompat
import androidx.core.widget.doAfterTextChanged
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.RemoteLoadPhase
import com.flopster101.siliconplayer.RemoteLoadUiState
import com.flopster101.siliconplayer.ui.xml.common.SiliconTypeface
import com.flopster101.siliconplayer.ui.xml.player.ExpressiveSeekSliderView
import com.google.android.material.button.MaterialButton
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import kotlin.math.roundToInt

internal class XmlDialogPalette(context: Context) {
    val density: Float = context.resources.displayMetrics.density
    val primary: Int = MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, Color.BLACK)
    val onPrimary: Int = matColor(context, com.google.android.material.R.attr.colorOnPrimary, Color.WHITE)
    val onSurface: Int = matColor(context, com.google.android.material.R.attr.colorOnSurface, Color.WHITE)
    val onSurfaceVariant: Int = matColor(context, com.google.android.material.R.attr.colorOnSurfaceVariant, Color.GRAY)
    val primaryContainer: Int = matColor(context, com.google.android.material.R.attr.colorPrimaryContainer, Color.DKGRAY)
    val onPrimaryContainer: Int = matColor(context, com.google.android.material.R.attr.colorOnPrimaryContainer, Color.WHITE)
    val secondaryContainer: Int = matColor(context, com.google.android.material.R.attr.colorSecondaryContainer, Color.DKGRAY)
    val onSecondaryContainer: Int = matColor(context, com.google.android.material.R.attr.colorOnSecondaryContainer, Color.WHITE)
    val tertiaryContainer: Int = matColor(context, com.google.android.material.R.attr.colorTertiaryContainer, Color.DKGRAY)
    val onTertiaryContainer: Int = matColor(context, com.google.android.material.R.attr.colorOnTertiaryContainer, Color.WHITE)
    val surfaceContainer: Int = matColorOr(
        context,
        com.google.android.material.R.attr.colorSurfaceContainer,
        com.google.android.material.R.attr.colorSurface
    )
    val surfaceContainerLow: Int = matColorOr(
        context,
        com.google.android.material.R.attr.colorSurfaceContainerLow,
        com.google.android.material.R.attr.colorSurfaceVariant
    )
    val surfaceContainerHigh: Int = matColorOr(
        context,
        com.google.android.material.R.attr.colorSurfaceContainerHigh,
        com.google.android.material.R.attr.colorSurfaceVariant
    )
    val surfaceContainerHighest: Int = matColorOr(
        context,
        com.google.android.material.R.attr.colorSurfaceContainerHighest,
        com.google.android.material.R.attr.colorSurfaceVariant
    )
    val outline: Int = matColor(context, com.google.android.material.R.attr.colorOutline, Color.GRAY)
    val outlineVariant: Int = matColor(context, com.google.android.material.R.attr.colorOutlineVariant, Color.DKGRAY)
    val error: Int = MaterialColors.getColor(context, androidx.appcompat.R.attr.colorError, Color.RED)
    val onError: Int = matColor(context, com.google.android.material.R.attr.colorOnError, Color.WHITE)
    val rippleColor: Int = resolveRippleColor(context, onSurface)

    fun dp(v: Int): Int = (v * density).roundToInt()
    fun dpf(v: Float): Float = v * density

    private fun matColor(context: Context, attr: Int, fallback: Int): Int =
        runCatching { MaterialColors.getColor(context, attr, fallback) }.getOrDefault(fallback)

    private fun matColorOr(context: Context, primaryAttr: Int, fallbackAttr: Int): Int =
        runCatching { MaterialColors.getColor(context, primaryAttr, 0) }
            .getOrNull()
            ?.takeIf { it != 0 }
            ?: matColor(context, fallbackAttr, Color.DKGRAY)

    private fun resolveRippleColor(context: Context, fallbackBase: Int): Int {
        val tv = TypedValue()
        return if (context.theme.resolveAttribute(android.R.attr.colorControlHighlight, tv, true)) {
            if (tv.resourceId != 0) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) context.getColor(tv.resourceId)
                else @Suppress("DEPRECATION") context.resources.getColor(tv.resourceId)
            } else {
                tv.data
            }
        } else {
            ColorUtils.setAlphaComponent(fallbackBase, 31)
        }
    }
}

internal class MaxHeightScrollView(context: Context) : ScrollView(context) {
    var maxHeightPx: Float = Int.MAX_VALUE.toFloat()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val limit = maxHeightPx.roundToInt()
        val mode = MeasureSpec.getMode(heightMeasureSpec)
        val cappedSpec = if (mode == MeasureSpec.UNSPECIFIED) {
            MeasureSpec.makeMeasureSpec(limit, MeasureSpec.AT_MOST)
        } else {
            MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(heightMeasureSpec).coerceAtMost(limit), mode)
        }
        super.onMeasure(widthMeasureSpec, cappedSpec)
    }
}

internal class FloatingXmlDialogHandle(
    val dialog: AlertDialog,
    val scrollView: MaxHeightScrollView,
    val bodyContainer: LinearLayout,
    val confirmButton: MaterialButton? = null,
    val titleView: TextView? = null,
    val dialogRoot: ViewGroup? = null,
    val headerRow: ViewGroup? = null,
    val footerRow: ViewGroup? = null
)

internal class DialogSelectableCardHandle(
    val view: View,
    val setSelected: (Boolean) -> Unit
)

internal fun ImageView.setTintCompat(color: Int) {
    imageTintList = ColorStateList.valueOf(color)
}

internal fun xmlRippleDrawable(
    rippleColor: Int,
    fillColor: Int,
    cornerRadiusPx: Float
): RippleDrawable {
    val content = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = cornerRadiusPx
        setColor(fillColor)
    }
    val mask = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = cornerRadiusPx
        setColor(Color.WHITE)
    }
    return RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask)
}

internal fun xmlRippleOverlayDrawable(
    rippleColor: Int,
    topRadius: Float,
    bottomRadius: Float
): RippleDrawable {
    val mask = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadii = floatArrayOf(
            topRadius, topRadius,
            topRadius, topRadius,
            bottomRadius, bottomRadius,
            bottomRadius, bottomRadius
        )
        setColor(Color.WHITE)
    }
    return RippleDrawable(ColorStateList.valueOf(rippleColor), null, mask)
}

internal fun xmlOutlinedRippleDrawable(
    rippleColor: Int,
    fillColor: Int,
    strokeColor: Int,
    strokeWidthPx: Int,
    cornerRadiusPx: Float
): RippleDrawable {
    val content = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = cornerRadiusPx
        setColor(fillColor)
        setStroke(strokeWidthPx, strokeColor)
    }
    val mask = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = cornerRadiusPx
        setColor(Color.WHITE)
    }
    return RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask)
}

internal fun computeAdaptiveDialogWidthPx(context: Context): Int {
    val config = context.resources.configuration
    val density = context.resources.displayMetrics.density
    val screenWidthPx = context.resources.displayMetrics.widthPixels
    val isLandscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE
    if (!isLandscape) {
        return (screenWidthPx * 0.92f).roundToInt().coerceAtMost((520f * density).roundToInt())
    }
    val screenWidthDp = config.screenWidthDp
    val fraction = when {
        screenWidthDp >= 1400 -> 0.50f
        screenWidthDp >= 1100 -> 0.56f
        screenWidthDp >= 840 -> 0.62f
        else -> 0.68f
    }
    val maxWidthDp = when {
        screenWidthDp >= 1400 -> 900f
        screenWidthDp >= 1100 -> 860f
        else -> 800f
    }
    return (screenWidthPx * fraction).roundToInt().coerceAtMost((maxWidthDp * density).roundToInt())
}

internal fun createDialogSectionLabel(
    context: Context,
    palette: XmlDialogPalette,
    text: String,
    bottomPaddingDp: Int = 4
): TextView = TextView(context).apply {
    this.text = text
    TextViewCompat.setTextAppearance(this, R.style.TextAppearance_SiliconPlayer_SectionLabel)
    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
    setTextColor(palette.primary)
    SiliconTypeface.applyWeight(this, 600, "label-large", 500)
    setPadding(palette.dp(4), 0, palette.dp(4), palette.dp(bottomPaddingDp))
}

internal fun createDialogResetButton(
    context: Context,
    palette: XmlDialogPalette,
    text: String = "Reset",
    onClick: () -> Unit
): View {
    val row = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        isClickable = true
        isFocusable = true
        setPadding(palette.dp(8), palette.dp(4), palette.dp(8), palette.dp(4))
        background = xmlRippleDrawable(palette.rippleColor, Color.TRANSPARENT, palette.dpf(8f))
        setOnClickListener { onClick() }
    }
    row.addView(ImageView(context).apply {
        setImageResource(R.drawable.ic_refresh)
        setTintCompat(palette.onSurface)
        layoutParams = LinearLayout.LayoutParams(palette.dp(14), palette.dp(14)).apply {
            marginEnd = palette.dp(4)
        }
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    })
    row.addView(TextView(context).apply {
        this.text = text
        TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelSmall)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        setTextColor(palette.onSurface)
        SiliconTypeface.applyWeight(this, 500)
    })
    return row
}

internal fun createDialogFlatActionButton(
    context: Context,
    palette: XmlDialogPalette,
    text: String,
    iconRes: Int,
    onClick: () -> Unit
): View {
    val rippleTint = ColorUtils.setAlphaComponent(palette.primary, 31)
    val row = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        isClickable = true
        isFocusable = true
        minimumHeight = palette.dp(40)
        setPadding(palette.dp(12), palette.dp(8), palette.dp(12), palette.dp(8))
        background = xmlRippleDrawable(rippleTint, Color.TRANSPARENT, palette.dpf(12f))
        setOnClickListener { onClick() }
    }
    row.addView(ImageView(context).apply {
        setImageResource(iconRes)
        setTintCompat(palette.primary)
        layoutParams = LinearLayout.LayoutParams(palette.dp(18), palette.dp(18)).apply {
            marginEnd = palette.dp(8)
        }
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    })
    row.addView(TextView(context).apply {
        this.text = text
        TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelLarge)
        setTextColor(palette.primary)
        SiliconTypeface.applyWeight(this, 600)
    })
    return row
}

internal fun createDialogFlatIconButton(
    context: Context,
    palette: XmlDialogPalette,
    iconRes: Int,
    contentDescription: String,
    onClick: () -> Unit
): View {
    val rippleTint = ColorUtils.setAlphaComponent(palette.primary, 31)
    val frame = FrameLayout(context).apply {
        this.contentDescription = contentDescription
        isClickable = true
        isFocusable = true
        layoutParams = LinearLayout.LayoutParams(palette.dp(40), palette.dp(40))
        background = xmlRippleDrawable(rippleTint, Color.TRANSPARENT, palette.dpf(20f))
        setOnClickListener { onClick() }
    }
    frame.addView(ImageView(context).apply {
        setImageResource(iconRes)
        setTintCompat(palette.primary)
        layoutParams = FrameLayout.LayoutParams(palette.dp(20), palette.dp(20), Gravity.CENTER)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    })
    return frame
}

internal fun applyDialogFadingScrollbar(scrollView: ScrollView, palette: XmlDialogPalette) {
    scrollView.isVerticalScrollBarEnabled = true
    scrollView.isScrollbarFadingEnabled = true
    scrollView.scrollBarStyle = View.SCROLLBARS_INSIDE_OVERLAY
    scrollView.scrollBarSize = palette.dp(6)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        scrollView.verticalScrollbarThumbDrawable = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = palette.dpf(3f)
            setColor(ColorUtils.setAlphaComponent(palette.primary, (0.68f * 255f).toInt()))
        }
        scrollView.verticalScrollbarTrackDrawable = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = palette.dpf(3f)
            setColor(ColorUtils.setAlphaComponent(palette.onSurfaceVariant, (0.14f * 255f).toInt()))
        }
    }
}

internal fun createDialogSelectableCard(
    context: Context,
    palette: XmlDialogPalette,
    label: String,
    iconRes: Int,
    initialSelected: Boolean,
    enabled: Boolean = true,
    subtitle: String? = null,
    onClick: () -> Unit
): DialogSelectableCardHandle {
    var isSelected = initialSelected
    val cornerPx = palette.dpf(16f)
    val strokePx = (1.5f * palette.density).roundToInt().coerceAtLeast(1)

    fun cardBg(selected: Boolean) = if (selected) palette.primaryContainer else palette.surfaceContainerHigh
    fun cardStroke(selected: Boolean) = if (selected) palette.primary else Color.TRANSPARENT
    fun contentFg(selected: Boolean) = if (selected) palette.onPrimaryContainer else palette.onSurface
    fun iconCircleBg(selected: Boolean) = if (selected) {
        ColorUtils.setAlphaComponent(palette.primary, (0.15f * 255f).toInt())
    } else {
        palette.surfaceContainerHighest
    }
    fun iconFg(selected: Boolean) = if (selected) palette.primary else palette.onSurfaceVariant
    fun subFg(selected: Boolean) = if (selected) {
        ColorUtils.setAlphaComponent(palette.onPrimaryContainer, (0.75f * 255f).toInt())
    } else {
        palette.onSurfaceVariant
    }

    val cardDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = cornerPx
        setColor(cardBg(isSelected))
        setStroke(if (isSelected) strokePx else 0, cardStroke(isSelected))
    }
    val mask = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = cornerPx
        setColor(Color.WHITE)
    }
    val row = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        isClickable = enabled
        isFocusable = enabled
        alpha = if (enabled) 1f else 0.45f
        background = RippleDrawable(ColorStateList.valueOf(palette.rippleColor), cardDrawable, mask)
        setPadding(palette.dp(14), palette.dp(12), palette.dp(14), palette.dp(12))
        if (enabled) setOnClickListener { onClick() }
    }

    val iconCircleBgDrawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(iconCircleBg(isSelected))
    }
    val iconWell = FrameLayout(context).apply {
        background = iconCircleBgDrawable
        layoutParams = LinearLayout.LayoutParams(palette.dp(36), palette.dp(36)).apply {
            marginEnd = palette.dp(10)
        }
    }
    val iconView = ImageView(context).apply {
        setImageResource(iconRes)
        setTintCompat(iconFg(isSelected))
        layoutParams = FrameLayout.LayoutParams(palette.dp(20), palette.dp(20), Gravity.CENTER)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    iconWell.addView(iconView)
    row.addView(iconWell)

    val textCol = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    }
    val titleView = TextView(context).apply {
        text = label
        TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
        setTextColor(contentFg(isSelected))
        SiliconTypeface.applyWeight(this, if (isSelected) 700 else 500)
    }
    textCol.addView(titleView)

    val subView = subtitle?.let { sub ->
        TextView(context).apply {
            text = sub
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelSmall)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(subFg(isSelected))
        }
    }
    if (subView != null) textCol.addView(subView)
    row.addView(textCol)

    val evaluator = ArgbEvaluator()
    var activeAnim: ValueAnimator? = null
    return DialogSelectableCardHandle(row) { selected ->
        if (selected == isSelected) return@DialogSelectableCardHandle
        val oldBg = cardBg(isSelected)
        val oldFg = contentFg(isSelected)
        val oldCircle = iconCircleBg(isSelected)
        val oldIconFg = iconFg(isSelected)
        val oldSub = subFg(isSelected)
        isSelected = selected
        titleView.let { SiliconTypeface.applyWeight(it, if (selected) 700 else 500) }
        cardDrawable.setStroke(if (selected) strokePx else 0, cardStroke(selected))
        activeAnim?.cancel()
        activeAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 180L
            addUpdateListener { anim ->
                val f = anim.animatedValue as Float
                cardDrawable.setColor(evaluator.evaluate(f, oldBg, cardBg(selected)) as Int)
                titleView.setTextColor(evaluator.evaluate(f, oldFg, contentFg(selected)) as Int)
                iconCircleBgDrawable.setColor(evaluator.evaluate(f, oldCircle, iconCircleBg(selected)) as Int)
                iconView.setTintCompat(evaluator.evaluate(f, oldIconFg, iconFg(selected)) as Int)
                subView?.setTextColor(evaluator.evaluate(f, oldSub, subFg(selected)) as Int)
            }
            start()
        }
    }
}

internal fun createDialogTextField(
    context: Context,
    palette: XmlDialogPalette,
    initialValue: String = "",
    placeholder: String? = null,
    cornerRadiusDp: Float = 12f
): Pair<TextInputLayout, TextInputEditText> {
    val tilCtx = ContextThemeWrapper(
        context,
        com.google.android.material.R.style.Widget_Material3_TextInputLayout_OutlinedBox
    )
    val til = TextInputLayout(tilCtx).apply {
        isHintEnabled = false
        val r = palette.dpf(cornerRadiusDp)
        setBoxCornerRadii(r, r, r, r)
        boxStrokeColor = palette.primary
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }
    val edit = TextInputEditText(til.context).apply {
        setText(initialValue)
        setSelection(initialValue.length)
        hint = placeholder
        isSingleLine = true
        maxLines = 1
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        setTextColor(palette.onSurface)
        setHintTextColor(ColorUtils.setAlphaComponent(palette.onSurfaceVariant, (0.72f * 255f).toInt()))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }
    til.addView(edit)
    return til to edit
}

private fun createFooterTextButton(
    context: Context,
    palette: XmlDialogPalette,
    text: String,
    horizontalPaddingDp: Int = 12,
    onClick: () -> Unit
): MaterialButton {
    val textBtnCtx = ContextThemeWrapper(
        context,
        com.google.android.material.R.style.Widget_Material3_Button_TextButton
    )
    return MaterialButton(textBtnCtx).apply {
        this.text = text
        TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelLarge)
        SiliconTypeface.applyWeight(this, 500)
        setTextColor(palette.primary)
        backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
        rippleColor = ColorStateList.valueOf(ColorUtils.setAlphaComponent(palette.primary, 31))
        cornerRadius = palette.dp(12)
        insetTop = 0
        insetBottom = 0
        minWidth = 0
        minimumWidth = 0
        minHeight = palette.dp(40)
        minimumHeight = palette.dp(40)
        setPadding(palette.dp(horizontalPaddingDp), 0, palette.dp(horizontalPaddingDp), 0)
        stateListAnimator = null
        elevation = 0f
        setOnClickListener { onClick() }
    }
}

internal fun createFloatingXmlDialog(
    context: Context,
    palette: XmlDialogPalette,
    title: String,
    confirmText: String? = null,
    confirmIconRes: Int? = null,
    confirmEnabled: Boolean = true,
    confirmIsDestructive: Boolean = false,
    confirmAsTextButton: Boolean = false,
    dismissText: String? = null,
    bodyMaxHeightDp: Float = 460f,
    footerHorizontalPaddingDp: Int = 24,
    compactTextButtons: Boolean = false,
    headerAction: View? = null,
    leadingFooterAction: View? = null,
    onDismissClick: (() -> Unit)? = null,
    onConfirmClick: ((AlertDialog) -> Unit)? = null,
    onCancel: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null
): FloatingXmlDialogHandle {
    val dialogRoot = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = palette.dpf(28f)
            setColor(palette.surfaceContainer)
        }
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    val headerRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(palette.dp(24), palette.dp(20), palette.dp(24), palette.dp(6))
    }
    val titleView = TextView(context).apply {
        text = title
        TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_TitleLarge)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
        setTextColor(palette.onSurface)
        SiliconTypeface.applyWeight(this, 700, "title-large", 500)
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    }
    headerRow.addView(titleView)
    if (headerAction != null) {
        headerRow.addView(headerAction)
    }
    dialogRoot.addView(headerRow)

    val maxHeightPx = (context.resources.displayMetrics.heightPixels * 0.72f)
        .coerceAtMost(bodyMaxHeightDp * palette.density)
    val scroll = MaxHeightScrollView(context).apply {
        this.maxHeightPx = maxHeightPx
        isFillViewport = false
        isVerticalScrollBarEnabled = true
        scrollBarStyle = View.SCROLLBARS_INSIDE_OVERLAY
    }
    val body = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(palette.dp(20), palette.dp(8), palette.dp(20), palette.dp(8))
    }
    scroll.addView(
        body,
        ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    )
    dialogRoot.addView(
        scroll,
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    )

    val dialog = MaterialAlertDialogBuilder(context)
        .setView(dialogRoot)
        .create()

    var createdConfirmBtn: MaterialButton? = null
    var createdFooterRow: ViewGroup? = null
    val hasConfirm = confirmText != null && onConfirmClick != null
    if (hasConfirm || dismissText != null || leadingFooterAction != null) {
        val footerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setPadding(palette.dp(footerHorizontalPaddingDp), palette.dp(8), palette.dp(footerHorizontalPaddingDp), palette.dp(18))
        }
        createdFooterRow = footerRow
        if (leadingFooterAction != null) {
            footerRow.addView(leadingFooterAction)
            footerRow.addView(View(context), LinearLayout.LayoutParams(0, 0, 1f))
        }
        if (dismissText != null) {
            val btnCancel = createFooterTextButton(
                context,
                palette,
                dismissText,
                horizontalPaddingDp = if (compactTextButtons) 8 else 12
            ) {
                if (onDismissClick != null) onDismissClick() else dialog.cancel()
            }
            footerRow.addView(btnCancel)
        }
        if (hasConfirm) {
            val confirmStyle = when {
                confirmAsTextButton -> com.google.android.material.R.style.Widget_Material3_Button_TextButton
                confirmIsDestructive -> com.google.android.material.R.style.Widget_Material3_Button
                else -> com.google.android.material.R.style.Widget_Material3_Button_TonalButton
            }
            val confirmBg = when {
                confirmAsTextButton -> Color.TRANSPARENT
                confirmIsDestructive -> palette.error
                else -> palette.secondaryContainer
            }
            val confirmFg = when {
                confirmAsTextButton -> palette.primary
                confirmIsDestructive -> palette.onError
                else -> palette.onSecondaryContainer
            }
            val btnConfirm = MaterialButton(ContextThemeWrapper(context, confirmStyle)).apply {
                text = confirmText
                TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelLarge)
                SiliconTypeface.applyWeight(this, 500)
                setTextColor(confirmFg)
                backgroundTintList = ColorStateList.valueOf(confirmBg)
                if (confirmAsTextButton) {
                    rippleColor = ColorStateList.valueOf(ColorUtils.setAlphaComponent(palette.primary, 31))
                }
                if (confirmIconRes != null) {
                    setIconResource(confirmIconRes)
                    iconSize = palette.dp(18)
                    iconPadding = palette.dp(8)
                    iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
                    iconTint = ColorStateList.valueOf(confirmFg)
                }
                cornerRadius = palette.dp(12)
                insetTop = 0
                insetBottom = 0
                minHeight = palette.dp(40)
                minimumHeight = palette.dp(40)
                val padH = when {
                    confirmAsTextButton -> palette.dp(if (compactTextButtons) 8 else 12)
                    confirmIconRes != null -> palette.dp(20)
                    else -> palette.dp(24)
                }
                setPadding(padH, 0, if (confirmAsTextButton) palette.dp(12) else palette.dp(24), 0)
                stateListAnimator = null
                elevation = 0f
                isEnabled = confirmEnabled
                alpha = if (confirmEnabled) 1f else 0.38f
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (dismissText != null) marginStart = palette.dp(8)
                }
                setOnClickListener { onConfirmClick(dialog) }
            }
            createdConfirmBtn = btnConfirm
            footerRow.addView(btnConfirm)
        }
        dialogRoot.addView(footerRow)
    }

    if (onDismiss != null) {
        dialog.setOnDismissListener { onDismiss() }
    }
    if (onCancel != null) {
        dialog.setOnCancelListener { onCancel() }
    }
    return FloatingXmlDialogHandle(
        dialog = dialog,
        scrollView = scroll,
        bodyContainer = body,
        confirmButton = createdConfirmBtn,
        titleView = titleView,
        dialogRoot = dialogRoot,
        headerRow = headerRow,
        footerRow = createdFooterRow
    )
}

internal fun showFloatingConfirmDialog(
    context: Context,
    title: String,
    message: String,
    confirmText: String,
    dismissText: String? = "Cancel",
    destructive: Boolean = false,
    confirmAsTextButton: Boolean = false,
    onDismissClick: (() -> Unit)? = null,
    onConfirm: () -> Unit
): AlertDialog {
    val palette = XmlDialogPalette(context)
    val handle = createFloatingXmlDialog(
        context = context,
        palette = palette,
        title = title,
        confirmText = confirmText,
        confirmAsTextButton = confirmAsTextButton,
        confirmIsDestructive = destructive,
        dismissText = dismissText,
        onDismissClick = onDismissClick,
        onConfirmClick = { dialog ->
            dialog.dismiss()
            onConfirm()
        }
    )
    handle.bodyContainer.addView(TextView(context).apply {
        text = message
        TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
        setTextColor(palette.onSurfaceVariant)
    })
    handle.dialog.showAdaptiveFloating()
    return handle.dialog
}

internal fun showNoSoundFontDialog(
    context: Context,
    message: String,
    confirmText: String,
    onConsume: () -> Unit,
    onOpenSoundFonts: () -> Unit,
    onDownload: () -> Unit
): AlertDialog {
    val palette = XmlDialogPalette(context)
    var dialogRef: AlertDialog? = null
    val leftActions = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    leftActions.addView(createFooterTextButton(context, palette, "SoundFonts", horizontalPaddingDp = 8) {
        dialogRef?.dismiss()
        onOpenSoundFonts()
    })
    leftActions.addView(createFooterTextButton(context, palette, "Ignore", horizontalPaddingDp = 8) {
        dialogRef?.dismiss()
    })
    val handle = createFloatingXmlDialog(
        context = context,
        palette = palette,
        title = "No SoundFont",
        confirmText = confirmText,
        confirmAsTextButton = true,
        dismissText = null,
        bodyMaxHeightDp = 300f,
        footerHorizontalPaddingDp = 16,
        compactTextButtons = true,
        leadingFooterAction = leftActions,
        onConfirmClick = { dialog ->
            dialog.dismiss()
            onDownload()
        },
        onDismiss = onConsume
    )
    handle.bodyContainer.addView(TextView(context).apply {
        text = message
        TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
        setTextColor(palette.onSurfaceVariant)
    })
    handle.dialog.showAdaptiveFloating()
    dialogRef = handle.dialog
    return handle.dialog
}

internal fun AlertDialog.showAdaptiveFloating() {
    show()
    window?.apply {
        setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        setGravity(Gravity.CENTER)
        setLayout(computeAdaptiveDialogWidthPx(context), WindowManager.LayoutParams.WRAP_CONTENT)
    }
}

internal fun showFloatingHelpDialog(
    context: Context,
    title: String,
    points: List<String>,
    confirmText: String = "Got it"
): AlertDialog {
    val palette = XmlDialogPalette(context)
    val handle = createFloatingXmlDialog(
        context = context,
        palette = palette,
        title = title,
        confirmText = confirmText,
        confirmIconRes = R.drawable.ic_check,
        dismissText = null,
        bodyMaxHeightDp = 420f,
        onConfirmClick = { it.dismiss() }
    )
    points.forEachIndexed { index, point ->
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                if (index > 0) topMargin = palette.dp(14)
            }
        }
        val dot = View(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(palette.primary)
            }
            layoutParams = LinearLayout.LayoutParams(palette.dp(6), palette.dp(6)).apply {
                topMargin = palette.dp(7)
                marginEnd = palette.dp(12)
            }
        }
        val text = TextView(context).apply {
            this.text = point
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
            setTextColor(palette.onSurfaceVariant)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        row.addView(dot)
        row.addView(text)
        handle.bodyContainer.addView(row)
    }
    handle.dialog.showAdaptiveFloating()
    return handle.dialog
}

internal fun showSteppedIntSliderDialog(
    context: Context,
    title: String,
    valueRange: IntRange,
    step: Int,
    currentValue: Int,
    formatValue: (Int) -> String,
    showNudgeButtons: Boolean = true,
    nudgeStep: Int = step,
    confirmText: String = "Apply",
    description: String? = null,
    minLabel: String = valueRange.first.toString(),
    maxLabel: String = valueRange.last.toString(),
    valueToFraction: ((Int) -> Float)? = null,
    fractionToValue: ((Float) -> Int)? = null,
    stepNudge: ((current: Int, increase: Boolean) -> Int)? = null,
    onConfirm: (Int) -> Unit
): AlertDialog {
    val palette = XmlDialogPalette(context)
    val safeStep = step.coerceAtLeast(1)
    val safeNudge = nudgeStep.coerceAtLeast(1)
    val min = valueRange.first
    val max = valueRange.last
    val isNonLinear = valueToFraction != null && fractionToValue != null
    var selectedValue = currentValue.coerceIn(min, max)
    fun normalize(raw: Int): Int =
        (min + (((raw - min).toFloat() / safeStep).roundToInt() * safeStep)).coerceIn(min, max)

    val handle = createFloatingXmlDialog(
        context = context,
        palette = palette,
        title = title,
        confirmText = confirmText,
        confirmAsTextButton = true,
        dismissText = "Cancel",
        bodyMaxHeightDp = 360f,
        onConfirmClick = { dialog ->
            onConfirm(selectedValue)
            dialog.dismiss()
        }
    )

    if (description != null) {
        handle.bodyContainer.addView(TextView(context).apply {
            text = description
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodySmall)
            setTextColor(palette.onSurfaceVariant)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = palette.dp(16) }
        })
    }

    val valueLabel = TextView(context).apply {
        text = formatValue(selectedValue)
        TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_TitleMedium)
        setTextColor(palette.onSurface)
        SiliconTypeface.applyWeight(this, 500)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = palette.dp(10) }
    }
    handle.bodyContainer.addView(valueLabel)

    val slider = ExpressiveSeekSliderView(context).apply {
        valueFrom = if (isNonLinear) 0f else min.toFloat()
        valueTo = if (isNonLinear) 1f else max.toFloat()
        keyStep = if (isNonLinear) 0f else safeNudge.toFloat()
        this.value = if (isNonLinear) valueToFraction!!(selectedValue).coerceIn(0f, 1f) else selectedValue.toFloat()
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    }
    val row = buildNudgeSliderRow(
        context = context,
        palette = palette,
        slider = slider,
        showNudgeButtons = showNudgeButtons,
        onStep = { delta ->
            val next = if (stepNudge != null) {
                stepNudge(selectedValue, delta > 0).coerceIn(min, max)
            } else {
                normalize(selectedValue + delta * safeNudge)
            }
            selectedValue = next
            slider.value = if (isNonLinear) valueToFraction!!(next).coerceIn(0f, 1f) else next.toFloat()
            valueLabel.text = formatValue(next)
            next
        },
        min = min,
        max = max,
        initialValue = selectedValue
    ) { next ->
        selectedValue = next
        valueLabel.text = formatValue(next)
    }
    slider.listener = object : ExpressiveSeekSliderView.Listener {
        override fun onStartTrackingTouch(slider: ExpressiveSeekSliderView) = Unit
        override fun onValueChanged(slider: ExpressiveSeekSliderView, value: Float, fromUser: Boolean) {
            if (!fromUser) return
            val next = if (isNonLinear) {
                fractionToValue!!(value.coerceIn(0f, 1f)).coerceIn(min, max)
            } else {
                normalize(value.roundToInt())
            }
            selectedValue = next
            valueLabel.text = formatValue(next)
            if (!isNonLinear) {
                slider.value = next.toFloat()
            }
            row.updateEnabled(true, next)
        }
        override fun onStopTrackingTouch(slider: ExpressiveSeekSliderView) = Unit
    }
    if (min < max) handle.bodyContainer.addView(row.view)
    handle.bodyContainer.addView(createSliderRangeLabels(context, palette, minLabel, maxLabel))
    handle.dialog.showAdaptiveFloating()
    return handle.dialog
}

internal fun showSwitchSliderDialog(
    context: Context,
    title: String,
    switchLabel: String,
    switchChecked: Boolean,
    currentValue: Int,
    valueRange: IntRange,
    formatValueLabel: (Boolean, Int) -> String,
    showNudgeButtons: Boolean = true,
    nudgeStep: Int = 1,
    confirmText: String = "Apply",
    onConfirm: (Boolean, Int) -> Unit
): AlertDialog {
    val palette = XmlDialogPalette(context)
    val safeNudge = nudgeStep.coerceAtLeast(1)
    val min = valueRange.first
    val max = valueRange.last
    var checked = switchChecked
    var sliderVal = currentValue.coerceIn(min, max)

    val handle = createFloatingXmlDialog(
        context = context,
        palette = palette,
        title = title,
        confirmText = confirmText,
        confirmAsTextButton = true,
        dismissText = "Cancel",
        bodyMaxHeightDp = 380f,
        onConfirmClick = { dialog ->
            onConfirm(checked, sliderVal)
            dialog.dismiss()
        }
    )

    val switchRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = palette.dp(8) }
    }
    switchRow.addView(TextView(context).apply {
        text = switchLabel
        TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodyLarge)
        setTextColor(palette.onSurface)
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    })
    val toggle = MaterialSwitch(context).apply { isChecked = checked }
    switchRow.addView(toggle)
    handle.bodyContainer.addView(switchRow)

    val valueLabel = TextView(context).apply {
        text = formatValueLabel(checked, sliderVal)
        TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
        setTextColor(palette.onSurfaceVariant)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = palette.dp(6) }
    }
    handle.bodyContainer.addView(valueLabel)

    val slider = ExpressiveSeekSliderView(context).apply {
        valueFrom = min.toFloat()
        valueTo = max.toFloat()
        keyStep = safeNudge.toFloat()
        value = sliderVal.toFloat()
        isEnabled = !checked
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    }
    val row = buildNudgeSliderRow(
        context = context,
        palette = palette,
        slider = slider,
        showNudgeButtons = showNudgeButtons,
        onStep = { delta ->
            val next = (sliderVal + delta * safeNudge).coerceIn(min, max)
            sliderVal = next
            slider.value = next.toFloat()
            valueLabel.text = formatValueLabel(checked, next)
            next
        },
        min = min,
        max = max,
        initialValue = sliderVal
    ) { next ->
        sliderVal = next
        valueLabel.text = formatValueLabel(checked, next)
    }
    row.updateEnabled(!checked, sliderVal)
    slider.listener = object : ExpressiveSeekSliderView.Listener {
        override fun onStartTrackingTouch(slider: ExpressiveSeekSliderView) = Unit
        override fun onValueChanged(slider: ExpressiveSeekSliderView, value: Float, fromUser: Boolean) {
            if (!fromUser) return
            val next = value.roundToInt().coerceIn(min, max)
            sliderVal = next
            slider.value = next.toFloat()
            valueLabel.text = formatValueLabel(checked, next)
            row.updateEnabled(!checked, next)
        }
        override fun onStopTrackingTouch(slider: ExpressiveSeekSliderView) = Unit
    }
    toggle.setOnCheckedChangeListener { _, isChecked ->
        checked = isChecked
        slider.isEnabled = !isChecked
        valueLabel.text = formatValueLabel(isChecked, sliderVal)
        row.updateEnabled(!isChecked, sliderVal)
    }
    handle.bodyContainer.addView(row.view)
    handle.bodyContainer.addView(createSliderRangeLabels(context, palette, min.toString(), max.toString()))
    handle.dialog.showAdaptiveFloating()
    return handle.dialog
}

private class NudgeSliderRowHandle(
    val view: LinearLayout,
    val updateEnabled: (enabled: Boolean, value: Int) -> Unit
)

private fun buildNudgeSliderRow(
    context: Context,
    palette: XmlDialogPalette,
    slider: ExpressiveSeekSliderView,
    showNudgeButtons: Boolean,
    onStep: (Int) -> Int,
    min: Int,
    max: Int,
    initialValue: Int,
    @Suppress("UNUSED_PARAMETER") onValue: (Int) -> Unit
): NudgeSliderRowHandle {
    val row = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }
    var decBtn: View? = null
    var incBtn: View? = null
    fun makeNudgeButton(iconRes: Int, cd: String, delta: Int, isStart: Boolean): View {
        val icon = ImageView(context).apply {
            setImageResource(iconRes)
            setTintCompat(palette.primary)
            layoutParams = FrameLayout.LayoutParams(palette.dp(20), palette.dp(20), Gravity.CENTER)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        return FrameLayout(context).apply {
            isClickable = true
            isFocusable = true
            contentDescription = cd
            background = xmlOutlinedRippleDrawable(
                rippleColor = ColorUtils.setAlphaComponent(palette.primary, 31),
                fillColor = Color.TRANSPARENT,
                strokeColor = palette.outline,
                strokeWidthPx = palette.dp(1),
                cornerRadiusPx = palette.dpf(20f)
            )
            addView(icon)
            layoutParams = LinearLayout.LayoutParams(palette.dp(56), palette.dp(40)).apply {
                if (isStart) marginEnd = palette.dp(8) else marginStart = palette.dp(8)
            }
            setOnClickListener {
                val next = onStep(delta)
                val dec = decBtn
                val inc = incBtn
                dec?.let {
                    it.isEnabled = next > min
                    it.alpha = if (it.isEnabled) 1f else 0.38f
                }
                inc?.let {
                    it.isEnabled = next < max
                    it.alpha = if (it.isEnabled) 1f else 0.38f
                }
            }
        }
    }
    if (showNudgeButtons) {
        decBtn = makeNudgeButton(R.drawable.ic_remove, "Decrease", -1, isStart = true)
        row.addView(decBtn)
    }
    row.addView(slider)
    if (showNudgeButtons) {
        incBtn = makeNudgeButton(R.drawable.ic_add, "Increase", 1, isStart = false)
        row.addView(incBtn)
    }
    val updateEnabled: (Boolean, Int) -> Unit = { enabled, value ->
        decBtn?.let {
            it.isEnabled = enabled && value > min
            it.alpha = if (it.isEnabled) 1f else 0.38f
        }
        incBtn?.let {
            it.isEnabled = enabled && value < max
            it.alpha = if (it.isEnabled) 1f else 0.38f
        }
    }
    updateEnabled(slider.isEnabled, initialValue)
    return NudgeSliderRowHandle(row, updateEnabled)
}

private fun createSliderRangeLabels(
    context: Context,
    palette: XmlDialogPalette,
    minLabel: String,
    maxLabel: String
): LinearLayout = LinearLayout(context).apply {
    orientation = LinearLayout.HORIZONTAL
    layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = palette.dp(6) }
    fun endpoint(text: String, weight: Float): TextView = TextView(context).apply {
        this.text = text
        TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelSmall)
        setTextColor(palette.onSurfaceVariant)
        SiliconTypeface.applyWeight(this, 500)
        layoutParams = LinearLayout.LayoutParams(
            if (weight > 0f) 0 else ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            weight
        )
    }
    addView(endpoint(minLabel, 1f))
    addView(endpoint(maxLabel, 0f))
}

internal data class FloatingSingleChoiceOption<T>(
    val value: T,
    val label: String,
    val enabled: Boolean = true,
    val iconRes: Int? = null,
    val subtitle: String? = null
)

internal fun <T> showFloatingSingleChoiceDialog(
    context: Context,
    title: String,
    selectedValue: T,
    options: List<FloatingSingleChoiceOption<T>>,
    description: String? = null,
    showCancelButton: Boolean = true,
    confirmText: String? = null,
    onSelected: (T) -> Unit
): AlertDialog {
    val palette = XmlDialogPalette(context)
    var pendingValue = selectedValue
    val radios = mutableListOf<Pair<T, android.widget.RadioButton>>()
    val maxHeightDp = context.resources.configuration.screenHeightDp * 0.62f
    val handle = createFloatingXmlDialog(
        context = context,
        palette = palette,
        title = title,
        confirmText = confirmText,
        confirmAsTextButton = true,
        dismissText = if (showCancelButton) "Cancel" else null,
        bodyMaxHeightDp = maxHeightDp,
        onConfirmClick = { dialog ->
            onSelected(pendingValue)
            dialog.dismiss()
        }
    )
    if (!description.isNullOrBlank()) {
        handle.bodyContainer.addView(TextView(context).apply {
            text = description
            TextViewCompat.setTextAppearance(this, if (confirmText == null) com.google.android.material.R.style.TextAppearance_Material3_BodySmall
            else com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
            setTextColor(palette.onSurfaceVariant)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = palette.dp(8) }
        })
    }
    options.forEach { option ->
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = option.enabled
            isFocusable = option.enabled
            isEnabled = option.enabled
            background = if (option.enabled) {
                xmlRippleDrawable(palette.rippleColor, Color.TRANSPARENT, palette.dpf(8f))
            } else null
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                if (option.subtitle == null) palette.dp(42) else ViewGroup.LayoutParams.WRAP_CONTENT
            )
            if (option.subtitle != null) setPadding(0, palette.dp(8), 0, palette.dp(8))
        }
        val radio = android.widget.RadioButton(context).apply {
            isChecked = option.value == selectedValue
            isEnabled = option.enabled
            isClickable = false
            isFocusable = false
            minimumWidth = 0
            minimumHeight = 0
            setPadding(0, 0, 0, 0)
            buttonTintList = ColorStateList(
                arrayOf(
                    intArrayOf(-android.R.attr.state_enabled),
                    intArrayOf(android.R.attr.state_checked),
                    intArrayOf()
                ),
                intArrayOf(
                    ColorUtils.setAlphaComponent(palette.onSurface, 97),
                    palette.primary,
                    palette.onSurfaceVariant
                )
            )
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = palette.dp(8) }
        }
        radios.add(option.value to radio)
        row.addView(radio)
        if (option.enabled) {
            row.setOnClickListener {
                if (confirmText == null) {
                    onSelected(option.value)
                    handle.dialog.dismiss()
                } else {
                    pendingValue = option.value
                    radios.forEach { (value, button) -> button.isChecked = value == pendingValue }
                }
            }
        }
        option.iconRes?.let { iconRes ->
            row.addView(ImageView(context).apply {
                setImageResource(iconRes)
                setTintCompat(
                    if (option.enabled) palette.onSurfaceVariant
                    else ColorUtils.setAlphaComponent(palette.onSurfaceVariant, 128)
                )
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                layoutParams = LinearLayout.LayoutParams(palette.dp(20), palette.dp(20)).apply {
                    marginEnd = palette.dp(8)
                }
            })
        }
        val labels = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        labels.addView(TextView(context).apply {
            text = option.label
            val appearance = if (option.subtitle == null) {
                com.google.android.material.R.style.TextAppearance_Material3_BodyLarge
            } else {
                com.google.android.material.R.style.TextAppearance_Material3_BodyMedium
            }
            TextViewCompat.setTextAppearance(this, appearance)
            if (option.subtitle != null) SiliconTypeface.applyWeight(this, 500)
            setTextColor(if (option.enabled) palette.onSurface else palette.onSurfaceVariant)
        })
        option.subtitle?.let { subtitle ->
            labels.addView(TextView(context).apply {
                text = subtitle
                TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodySmall)
                setTextColor(palette.onSurfaceVariant)
            })
        }
        row.addView(labels)
        handle.bodyContainer.addView(row)
    }
    handle.dialog.showAdaptiveFloating()
    return handle.dialog
}

internal fun showFloatingSearchableMultiSelectDialog(
    context: Context,
    title: String,
    searchPlaceholder: String,
    options: List<Pair<String, String>>,
    selectedValues: Set<String>,
    onApply: (Set<String>) -> Unit
): AlertDialog {
    val palette = XmlDialogPalette(context)
    val pending = selectedValues.toMutableSet()
    val handle = createFloatingXmlDialog(
        context = context,
        palette = palette,
        title = title,
        confirmText = "Apply",
        confirmAsTextButton = true,
        dismissText = "Cancel",
        bodyMaxHeightDp = 300f,
        onConfirmClick = { dialog ->
            onApply(pending.toSet())
            dialog.dismiss()
        }
    )

    val (searchField, searchInput) = createDialogTextField(
        context = context,
        palette = palette,
        placeholder = searchPlaceholder,
        cornerRadiusDp = 24f
    )
    val iconTint = ColorStateList.valueOf(palette.onSurfaceVariant)
    searchField.setStartIconDrawable(R.drawable.ic_search)
    searchField.setStartIconTintList(iconTint)
    searchField.endIconMode = TextInputLayout.END_ICON_CUSTOM
    searchField.setEndIconDrawable(R.drawable.ic_close)
    searchField.setEndIconTintList(iconTint)
    searchField.endIconContentDescription = "Clear search"
    searchField.setEndIconOnClickListener { searchInput.setText("") }
    searchField.isEndIconVisible = false
    searchInput.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
    searchInput.imeOptions = EditorInfo.IME_ACTION_SEARCH

    val choices = options.distinctBy { it.first }.map { (value, label) ->
        val checkbox = MaterialCheckBox(context).apply {
            text = label
            isChecked = value in pending
            minimumHeight = palette.dp(48)
            compoundDrawablePadding = palette.dp(8)
            background = xmlRippleDrawable(palette.rippleColor, Color.TRANSPARENT, palette.dpf(8f))
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
            setTextColor(palette.onSurface)
            setOnCheckedChangeListener { _, checked ->
                if (checked) pending.add(value) else pending.remove(value)
            }
        }
        Triple(value, label, checkbox)
    }
    val actions = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(0, palette.dp(8), 0, 0)
        addView(createFooterTextButton(context, palette, "Select All") {
            choices.forEach { (_, _, checkbox) -> checkbox.isChecked = true }
        })
        addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        addView(createFooterTextButton(context, palette, "Deselect All") {
            choices.forEach { (_, _, checkbox) -> checkbox.isChecked = false }
        })
    }
    val controls = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(palette.dp(24), palette.dp(8), palette.dp(24), 0)
        addView(searchField)
        addView(actions)
    }
    val root = requireNotNull(handle.dialogRoot)
    root.isFocusableInTouchMode = true
    root.addView(controls, root.indexOfChild(handle.scrollView))
    (handle.scrollView.layoutParams as LinearLayout.LayoutParams).weight = 1f
    applyDialogFadingScrollbar(handle.scrollView, palette)

    fun filterChoices(query: String) {
        searchField.isEndIconVisible = query.isNotEmpty()
        handle.bodyContainer.removeAllViews()
        choices.forEach { (value, label, checkbox) ->
            if (query.isBlank() || label.contains(query, ignoreCase = true) ||
                value.contains(query, ignoreCase = true)
            ) {
                handle.bodyContainer.addView(
                    checkbox,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
        }
        handle.scrollView.scrollTo(0, 0)
    }
    searchInput.doAfterTextChanged { filterChoices(it?.toString().orEmpty()) }
    filterChoices("")
    root.requestFocus()
    handle.dialog.window?.setSoftInputMode(
        WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
            WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
    )
    handle.dialog.showAdaptiveFloating()
    return handle.dialog
}

internal data class FloatingGroupedToggleOption<T>(
    val groupLabel: String,
    val value: T,
    val label: String
)

internal fun <T> showFloatingGroupedToggleDialog(
    context: Context,
    title: String,
    options: List<FloatingGroupedToggleOption<T>>,
    selectedValues: Set<T>,
    emptyGroupLabels: List<String> = emptyList(),
    selectAllValues: Set<T>? = null,
    topDescription: String? = null,
    compactRows: Boolean = false,
    groupSpacingDp: Int = 6,
    optionSpacingDp: Int = 6,
    rowVerticalPaddingDp: Int = 2,
    onApply: (Set<T>) -> Unit
): AlertDialog {
    val palette = XmlDialogPalette(context)
    val pendingSelected = selectedValues.toMutableSet()
    val grouped = options.groupBy { it.groupLabel }
    val checkboxes = mutableListOf<Pair<T, com.google.android.material.checkbox.MaterialCheckBox>>()

    val handle = createFloatingXmlDialog(
        context = context,
        palette = palette,
        title = title,
        confirmText = "Apply",
        confirmAsTextButton = true,
        dismissText = "Cancel",
        bodyMaxHeightDp = 420f,
        onConfirmClick = { dialog ->
            onApply(pendingSelected.toSet())
            dialog.dismiss()
        }
    )

    if (selectAllValues != null) {
        val actionsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = palette.dp(groupSpacingDp) }
        }
        fun makeOutlinedPill(label: String, isStart: Boolean, onClick: () -> Unit): MaterialButton =
            MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                text = label
                isAllCaps = false
                backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
                strokeColor = ColorStateList.valueOf(palette.outline)
                strokeWidth = palette.dp(1)
                setTextColor(palette.primary)
                cornerRadius = palette.dp(20)
                minWidth = 0
                minimumWidth = 0
                stateListAnimator = null
                elevation = 0f
                setPadding(palette.dp(20), 0, palette.dp(20), 0)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    palette.dp(40)
                ).apply {
                    topMargin = palette.dp(4)
                    bottomMargin = palette.dp(4)
                    if (isStart) marginEnd = palette.dp(6)
                }
                setOnClickListener { onClick() }
            }
        actionsRow.addView(makeOutlinedPill("All", isStart = true) {
            pendingSelected.clear()
            pendingSelected.addAll(selectAllValues)
            checkboxes.forEach { (v, cb) -> cb.isChecked = v in pendingSelected }
        })
        actionsRow.addView(makeOutlinedPill("None", isStart = false) {
            pendingSelected.clear()
            checkboxes.forEach { (_, cb) -> cb.isChecked = false }
        })
        handle.bodyContainer.addView(actionsRow)
    }

    if (!topDescription.isNullOrBlank()) {
        handle.bodyContainer.addView(TextView(context).apply {
            text = topDescription
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodySmall)
            setTextColor(palette.onSurfaceVariant)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = palette.dp(groupSpacingDp) }
        })
    }

    val orderedGroups = buildList {
        addAll(grouped.keys)
        emptyGroupLabels.forEach { if (it !in this) add(it) }
    }
    orderedGroups.forEachIndexed { groupIdx, groupLabel ->
        handle.bodyContainer.addView(TextView(context).apply {
            text = groupLabel
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelLarge)
            setTextColor(palette.onSurface)
            SiliconTypeface.applyWeight(this, 500, "label-large", 500)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                if (groupIdx > 0) topMargin = palette.dp(groupSpacingDp)
                bottomMargin = palette.dp(optionSpacingDp)
            }
        })
        val items = grouped[groupLabel].orEmpty()
        if (items.isEmpty()) {
            handle.bodyContainer.addView(TextView(context).apply {
                text = "No options yet."
                TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodySmall)
                setTextColor(palette.onSurfaceVariant)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = palette.dp(groupSpacingDp) }
            })
        } else {
            items.forEachIndexed { itemIdx, option ->
                val checkbox = com.google.android.material.checkbox.MaterialCheckBox(context).apply {
                    isChecked = option.value in pendingSelected
                    isClickable = false
                    isFocusable = false
                    isCenterIfNoTextEnabled = true
                    minWidth = 0
                    minimumWidth = 0
                    minHeight = 0
                    minimumHeight = 0
                    setPadding(0, 0, 0, 0)
                    layoutParams = LinearLayout.LayoutParams(
                        if (compactRows) palette.dp(36) else palette.dp(40),
                        if (compactRows) palette.dp(36) else palette.dp(40)
                    ).apply { marginEnd = palette.dp(if (compactRows) 6 else 8) }
                }
                checkboxes.add(option.value to checkbox)
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    isClickable = true
                    isFocusable = true
                    background = xmlRippleDrawable(palette.rippleColor, Color.TRANSPARENT, palette.dpf(8f))
                    setPadding(0, palette.dp(rowVerticalPaddingDp), 0, palette.dp(rowVerticalPaddingDp))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply {
                        if (itemIdx < items.lastIndex && optionSpacingDp > 0) {
                            bottomMargin = palette.dp(optionSpacingDp)
                        }
                    }
                    setOnClickListener {
                        if (option.value in pendingSelected) pendingSelected.remove(option.value)
                        else pendingSelected.add(option.value)
                        checkbox.isChecked = option.value in pendingSelected
                    }
                }
                row.addView(checkbox)
                row.addView(TextView(context).apply {
                    text = option.label
                    TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodyLarge)
                    setTextColor(palette.onSurface)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                handle.bodyContainer.addView(row)
            }
        }
    }
    handle.dialog.showAdaptiveFloating()
    return handle.dialog
}

internal fun showFloatingTextInputDialog(
    context: Context,
    title: String,
    fieldLabel: String,
    initialValue: String = "",
    placeholder: String? = null,
    supportingText: String? = null,
    confirmText: String = "Save",
    dismissText: String = "Cancel",
    onConfirm: (String) -> Boolean
): AlertDialog {
    val palette = XmlDialogPalette(context)
    val til = TextInputLayout(
        ContextThemeWrapper(context, com.google.android.material.R.style.Widget_Material3_TextInputLayout_OutlinedBox)
    ).apply {
        boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_OUTLINE
        hint = fieldLabel
        helperText = supportingText
        setBoxCornerRadii(palette.dpf(24f), palette.dpf(24f), palette.dpf(24f), palette.dpf(24f))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }
    val edit = TextInputEditText(til.context).apply {
        setText(initialValue)
        setSelection(initialValue.length)
        placeholder?.let { hint = it }
        isSingleLine = true
        inputType = InputType.TYPE_CLASS_TEXT
    }
    til.addView(edit)
    val handle = createFloatingXmlDialog(
        context = context,
        palette = palette,
        title = title,
        confirmText = confirmText,
        confirmAsTextButton = true,
        dismissText = dismissText,
        bodyMaxHeightDp = 300f,
        onConfirmClick = { dialog ->
            if (onConfirm(edit.text?.toString().orEmpty())) {
                dialog.dismiss()
            }
        }
    )
    handle.bodyContainer.addView(til)
    handle.dialog.showAdaptiveFloating()
    return handle.dialog
}

internal class FloatingDownloadProgressHandle(
    val dialog: AlertDialog,
    private val statusView: TextView,
    private val progressBar: com.google.android.material.progressindicator.LinearProgressIndicator,
    private val sizeView: TextView,
    private val percentView: TextView,
    private val speedView: TextView
) {
    fun update(
        downloadedBytes: Long,
        totalBytes: Long?,
        speedBps: Long?,
        formatSize: (Long) -> String
    ) {
        val fraction = if (totalBytes != null && totalBytes > 0L) {
            (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
        } else null
        statusView.text = if (fraction != null) "Downloading…" else "Connecting…"
        if (fraction != null) {
            progressBar.isIndeterminate = false
            progressBar.setProgress((fraction * 1000f).roundToInt(), false)
            percentView.visibility = View.VISIBLE
            percentView.text = "${(fraction * 100f).toInt()}%"
        } else {
            progressBar.isIndeterminate = true
            percentView.visibility = View.GONE
        }
        sizeView.text = if (totalBytes != null) {
            "${formatSize(downloadedBytes)} / ${formatSize(totalBytes)}"
        } else {
            formatSize(downloadedBytes)
        }
        if (speedBps != null && speedBps > 0L) {
            speedView.visibility = View.VISIBLE
            speedView.text = "${formatSize(speedBps)}/s"
        } else {
            speedView.visibility = View.GONE
        }
    }
}

private fun centeredProgressText(
    context: Context,
    palette: XmlDialogPalette,
    appearance: Int,
    color: Int,
    bottomDp: Int = 10,
    gravity: Int = Gravity.CENTER_HORIZONTAL
): TextView = TextView(context).apply {
    TextViewCompat.setTextAppearance(this, appearance)
    setTextColor(color)
    this.gravity = gravity
    layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { if (bottomDp > 0) bottomMargin = palette.dp(bottomDp) }
}

internal fun showFloatingDownloadProgressDialog(
    context: Context,
    title: String,
    onCancel: () -> Unit
): FloatingDownloadProgressHandle {
    val palette = XmlDialogPalette(context)
    val handle = createFloatingXmlDialog(
        context = context,
        palette = palette,
        title = title,
        confirmText = "Cancel",
        confirmAsTextButton = true,
        dismissText = null,
        bodyMaxHeightDp = 300f,
        onConfirmClick = { dialog ->
            onCancel()
            dialog.dismiss()
        }
    )
    handle.dialog.setCancelable(false)
    handle.dialog.setCanceledOnTouchOutside(false)
    val statusView = centeredProgressText(
        context,
        palette,
        com.google.android.material.R.style.TextAppearance_Material3_BodyLarge,
        palette.onSurface
    ).apply {
        text = "Connecting…"
    }
    val progressBar = com.google.android.material.progressindicator.LinearProgressIndicator(context).apply {
        max = 1000
        isIndeterminate = true
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = palette.dp(10) }
    }
    val sizeView = centeredProgressText(
        context,
        palette,
        com.google.android.material.R.style.TextAppearance_Material3_BodyMedium,
        palette.onSurfaceVariant
    ).apply {
        text = "0 B"
    }
    val percentView = centeredProgressText(
        context,
        palette,
        com.google.android.material.R.style.TextAppearance_Material3_BodyMedium,
        palette.onSurfaceVariant
    ).apply {
        visibility = View.GONE
    }
    val speedView = centeredProgressText(
        context,
        palette,
        com.google.android.material.R.style.TextAppearance_Material3_BodyMedium,
        palette.onSurfaceVariant,
        bottomDp = 0
    ).apply {
        visibility = View.GONE
    }
    handle.bodyContainer.addView(statusView)
    handle.bodyContainer.addView(progressBar)
    handle.bodyContainer.addView(sizeView)
    handle.bodyContainer.addView(percentView)
    handle.bodyContainer.addView(speedView)
    handle.dialog.showAdaptiveFloating()
    return FloatingDownloadProgressHandle(handle.dialog, statusView, progressBar, sizeView, percentView, speedView)
}

internal class FloatingRemoteDownloadProgressHandle(
    val dialog: AlertDialog,
    private val indexView: TextView,
    private val fileNameView: TextView,
    private val phaseView: TextView,
    private val progressBar: com.google.android.material.progressindicator.LinearProgressIndicator,
    private val sizeView: TextView,
    private val percentView: TextView,
    private val speedView: TextView,
    private val bottomSpacingPx: Int
) {
    fun update(
        currentIndex: Int,
        totalCount: Int,
        currentFileName: String,
        loadState: RemoteLoadUiState?,
        formatSize: (Long) -> String,
        decodeName: (String?) -> String?
    ) {
        indexView.text = "File $currentIndex of $totalCount"
        fileNameView.text = decodeName(currentFileName) ?: currentFileName
        phaseView.text = when (loadState?.phase) {
            RemoteLoadPhase.Connecting -> "Connecting..."
            RemoteLoadPhase.Downloading -> "Downloading..."
            RemoteLoadPhase.Opening -> "Preparing..."
            null -> "Preparing..."
        }
        if (loadState == null || loadState.indeterminate) {
            progressBar.isIndeterminate = true
        } else {
            progressBar.isIndeterminate = false
            val fraction = ((loadState.percent ?: 0).coerceIn(0, 100)) / 100f
            progressBar.setProgress((fraction * 1000f).roundToInt(), false)
        }
        if (loadState != null) {
            val downloadedLabel = formatSize(loadState.downloadedBytes)
            sizeView.visibility = View.VISIBLE
            sizeView.text = loadState.totalBytes
                ?.takeIf { it > 0L }
                ?.let { total -> "$downloadedLabel / ${formatSize(total)}" }
                ?: downloadedLabel
            val percent = loadState.percent
            if (percent != null) {
                percentView.visibility = View.VISIBLE
                percentView.text = "$percent%"
            } else {
                percentView.visibility = View.GONE
            }
            val speed = loadState.bytesPerSecond?.takeIf { it > 0L }
            if (speed != null) {
                speedView.visibility = View.VISIBLE
                speedView.text = "${formatSize(speed)}/s"
            } else {
                speedView.visibility = View.GONE
            }
            (progressBar.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
                if (lp.bottomMargin != bottomSpacingPx) {
                    lp.bottomMargin = bottomSpacingPx
                    progressBar.layoutParams = lp
                }
            }
        } else {
            sizeView.visibility = View.GONE
            percentView.visibility = View.GONE
            speedView.visibility = View.GONE
            (progressBar.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
                if (lp.bottomMargin != 0) {
                    lp.bottomMargin = 0
                    progressBar.layoutParams = lp
                }
            }
        }
    }
}

internal fun showFloatingRemoteDownloadProgressDialog(
    context: Context,
    onCancel: () -> Unit
): FloatingRemoteDownloadProgressHandle {
    val palette = XmlDialogPalette(context)
    val handle = createFloatingXmlDialog(
        context = context,
        palette = palette,
        title = "Downloading files",
        confirmText = "Cancel",
        confirmAsTextButton = true,
        dismissText = null,
        bodyMaxHeightDp = 360f,
        onConfirmClick = { dialog ->
            onCancel()
            dialog.dismiss()
        }
    )
    handle.dialog.setCancelable(false)
    handle.dialog.setCanceledOnTouchOutside(false)
    val indexView = centeredProgressText(
        context,
        palette,
        com.google.android.material.R.style.TextAppearance_Material3_BodyMedium,
        palette.onSurface,
        gravity = Gravity.START
    )
    val fileNameView = centeredProgressText(
        context,
        palette,
        com.google.android.material.R.style.TextAppearance_Material3_BodySmall,
        palette.onSurfaceVariant,
        gravity = Gravity.START
    ).apply {
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
    }
    val phaseView = centeredProgressText(
        context,
        palette,
        com.google.android.material.R.style.TextAppearance_Material3_BodyMedium,
        palette.onSurface,
        gravity = Gravity.START
    )
    val progressBar = com.google.android.material.progressindicator.LinearProgressIndicator(context).apply {
        max = 1000
        isIndeterminate = true
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = palette.dp(10) }
    }
    val sizeView = centeredProgressText(
        context,
        palette,
        com.google.android.material.R.style.TextAppearance_Material3_BodyMedium,
        palette.onSurface,
        gravity = Gravity.START
    ).apply { visibility = View.GONE }
    val percentView = centeredProgressText(
        context,
        palette,
        com.google.android.material.R.style.TextAppearance_Material3_BodyMedium,
        palette.onSurface,
        gravity = Gravity.START
    ).apply { visibility = View.GONE }
    val speedView = centeredProgressText(
        context,
        palette,
        com.google.android.material.R.style.TextAppearance_Material3_BodyMedium,
        palette.onSurface,
        bottomDp = 0,
        gravity = Gravity.START
    ).apply { visibility = View.GONE }
    handle.bodyContainer.addView(indexView)
    handle.bodyContainer.addView(fileNameView)
    handle.bodyContainer.addView(phaseView)
    handle.bodyContainer.addView(progressBar)
    handle.bodyContainer.addView(sizeView)
    handle.bodyContainer.addView(percentView)
    handle.bodyContainer.addView(speedView)
    handle.dialog.showAdaptiveFloating()
    return FloatingRemoteDownloadProgressHandle(
        dialog = handle.dialog,
        indexView = indexView,
        fileNameView = fileNameView,
        phaseView = phaseView,
        progressBar = progressBar,
        sizeView = sizeView,
        percentView = percentView,
        speedView = speedView,
        bottomSpacingPx = palette.dp(10)
    )
}
