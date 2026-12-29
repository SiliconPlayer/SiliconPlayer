package com.flopster101.siliconplayer.ui.xml.dialogs

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.graphics.ColorUtils
import androidx.core.widget.TextViewCompat
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.ui.xml.common.SiliconTypeface
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlin.math.roundToInt

internal class XmlDialogPalette(context: Context) {
    val density: Float = context.resources.displayMetrics.density
    val primary: Int = MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, Color.BLACK)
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
        super.onMeasure(
            widthMeasureSpec,
            MeasureSpec.makeMeasureSpec(maxHeightPx.roundToInt(), MeasureSpec.AT_MOST)
        )
    }
}

internal class FloatingXmlDialogHandle(
    val dialog: AlertDialog,
    val scrollView: MaxHeightScrollView,
    val bodyContainer: LinearLayout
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

internal fun createFloatingXmlDialog(
    context: Context,
    palette: XmlDialogPalette,
    title: String,
    confirmText: String? = null,
    confirmIconRes: Int? = null,
    dismissText: String? = null,
    bodyMaxHeightDp: Float = 460f,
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

    if (confirmText != null && onConfirmClick != null) {
        val footerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setPadding(palette.dp(24), palette.dp(8), palette.dp(24), palette.dp(18))
        }
        if (leadingFooterAction != null) {
            footerRow.addView(leadingFooterAction)
            footerRow.addView(View(context), LinearLayout.LayoutParams(0, 0, 1f))
        }
        if (dismissText != null) {
            val textBtnCtx = ContextThemeWrapper(
                context,
                com.google.android.material.R.style.Widget_Material3_Button_TextButton
            )
            val btnCancel = MaterialButton(textBtnCtx).apply {
                text = dismissText
                TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelLarge)
                SiliconTypeface.applyWeight(this, 500)
                setTextColor(palette.primary)
                backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
                rippleColor = ColorStateList.valueOf(ColorUtils.setAlphaComponent(palette.primary, 31))
                cornerRadius = palette.dp(12)
                insetTop = 0
                insetBottom = 0
                minHeight = palette.dp(40)
                minimumHeight = palette.dp(40)
                setPadding(palette.dp(12), 0, palette.dp(12), 0)
                stateListAnimator = null
                elevation = 0f
                setOnClickListener {
                    if (onDismissClick != null) onDismissClick() else dialog.cancel()
                }
            }
            footerRow.addView(btnCancel)
        }
        val tonalCtx = ContextThemeWrapper(
            context,
            com.google.android.material.R.style.Widget_Material3_Button_TonalButton
        )
        val btnConfirm = MaterialButton(tonalCtx).apply {
            text = confirmText
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelLarge)
            SiliconTypeface.applyWeight(this, 500)
            setTextColor(palette.onSecondaryContainer)
            backgroundTintList = ColorStateList.valueOf(palette.secondaryContainer)
            if (confirmIconRes != null) {
                setIconResource(confirmIconRes)
                iconSize = palette.dp(18)
                iconPadding = palette.dp(8)
                iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
                iconTint = ColorStateList.valueOf(palette.onSecondaryContainer)
            }
            cornerRadius = palette.dp(12)
            insetTop = 0
            insetBottom = 0
            minHeight = palette.dp(40)
            minimumHeight = palette.dp(40)
            setPadding(palette.dp(if (confirmIconRes != null) 20 else 24), 0, palette.dp(24), 0)
            stateListAnimator = null
            elevation = 0f
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                if (dismissText != null) marginStart = palette.dp(8)
            }
            setOnClickListener { onConfirmClick(dialog) }
        }
        footerRow.addView(btnConfirm)
        dialogRoot.addView(footerRow)
    }

    if (onDismiss != null) {
        dialog.setOnDismissListener { onDismiss() }
    }
    if (onCancel != null) {
        dialog.setOnCancelListener { onCancel() }
    }
    return FloatingXmlDialogHandle(dialog, scroll, body)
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
