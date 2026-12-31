package com.flopster101.siliconplayer.ui.xml.common

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.widget.ImageViewCompat
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors

object SiliconPopupMenu {

    sealed class Entry {
        data class SectionHeader(val title: String) : Entry()
        data object Divider : Entry()
        data class Action(
            val label: String,
            val subtitle: String? = null,
            @DrawableRes val iconRes: Int? = null,
            @DrawableRes val trailingIconRes: Int? = null,
            val tintIconPrimary: Boolean = false,
            val destructive: Boolean = false,
            val enabled: Boolean = true,
            val onClick: () -> Unit
        ) : Entry()
    }

    fun show(
        anchor: View,
        entries: List<Entry>,
        minWidthDp: Int = 216,
        materialDropdownStyle: Boolean = false
    ): PopupWindow {
        val context = anchor.context
        val density = context.resources.displayMetrics.density
        val surfaceContainer = MaterialColors.getColor(
            anchor,
            com.google.android.material.R.attr.colorSurfaceContainer
        )
        val onSurface = MaterialColors.getColor(
            anchor,
            com.google.android.material.R.attr.colorOnSurface
        )
        val onSurfaceVariant = MaterialColors.getColor(
            anchor,
            com.google.android.material.R.attr.colorOnSurfaceVariant
        )
        val primaryColor = MaterialColors.getColor(
            anchor,
            androidx.appcompat.R.attr.colorPrimary
        )
        val outlineVariant = MaterialColors.getColor(
            anchor,
            com.google.android.material.R.attr.colorOutlineVariant
        )
        val errorColor = MaterialColors.getColor(
            anchor,
            androidx.appcompat.R.attr.colorError
        )

        val card = MaterialCardView(context).apply {
            setCardBackgroundColor(surfaceContainer)
            radius = 16f * density
            cardElevation = (if (materialDropdownStyle) 3f else 6f) * density
            strokeWidth = 0
            useCompatPadding = !materialDropdownStyle
        }

        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            minimumWidth = (minWidthDp * density).toInt()
            val vPad = dp(if (materialDropdownStyle) 8 else 6, density)
            setPadding(0, vPad, 0, vPad)
        }

        val scrollView = ScrollView(context).apply {
            isVerticalScrollBarEnabled = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            addView(
                column,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }

        val popup = PopupWindow(
            card,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            true
        ).apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            isOutsideTouchable = true
            isClippingEnabled = true
            elevation = (if (materialDropdownStyle) 3f else 8f) * density
        }

        val actionRows = ArrayList<View>()
        entries.forEach { entry ->
            when (entry) {
                is Entry.SectionHeader -> {
                    val header = TextView(context).apply {
                        text = entry.title
                        setTextAppearance(resolveAttr(context, com.google.android.material.R.attr.textAppearanceLabelSmall))
                        setTextColor(onSurfaceVariant)
                        setPadding(dp(16, density), dp(8, density), dp(16, density), dp(6, density))
                    }
                    column.addView(header)
                }

                Entry.Divider -> {
                    val divider = View(context).apply {
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            dp(1, density).coerceAtLeast(1)
                        ).apply {
                            topMargin = dp(4, density)
                            bottomMargin = dp(4, density)
                            marginStart = dp(12, density)
                            marginEnd = dp(12, density)
                        }
                        setBackgroundColor(outlineVariant)
                        alpha = 0.45f
                    }
                    column.addView(divider)
                }

                is Entry.Action -> {
                    val row = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        minimumHeight = dp(if (materialDropdownStyle) 48 else 46, density)
                        val hPad = dp(if (materialDropdownStyle) 12 else 16, density)
                        val rVPad = dp(if (materialDropdownStyle) 0 else 9, density)
                        setPadding(hPad, rVPad, hPad, rVPad)
                        background = resolveSelectableItemBackground(context)
                        isClickable = entry.enabled
                        isFocusable = entry.enabled
                        alpha = if (entry.enabled) 1f else 0.38f
                        if (entry.enabled) {
                            setOnClickListener {
                                popup.dismiss()
                                entry.onClick()
                            }
                        }
                    }

                    val contentColor = if (entry.destructive) errorColor else onSurface
                    val iconColor = when {
                        entry.destructive -> errorColor
                        entry.tintIconPrimary -> primaryColor
                        else -> onSurfaceVariant
                    }

                    if (entry.iconRes != null) {
                        val iv = ImageView(context).apply {
                            layoutParams = LinearLayout.LayoutParams(dp(20, density), dp(20, density)).apply {
                                marginEnd = dp(if (materialDropdownStyle) 12 else 14, density)
                            }
                            setImageResource(entry.iconRes)
                            ImageViewCompat.setImageTintList(this, ColorStateList.valueOf(iconColor))
                        }
                        row.addView(iv)
                    }

                    val textCol = LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        )
                    }
                    val titleView = TextView(context).apply {
                        text = entry.label
                        setTextAppearance(
                            resolveAttr(
                                context,
                                if (materialDropdownStyle) {
                                    com.google.android.material.R.attr.textAppearanceLabelLarge
                                } else {
                                    com.google.android.material.R.attr.textAppearanceBodyLarge
                                }
                            )
                        )
                        setTextColor(contentColor)
                        if (materialDropdownStyle) {
                            SiliconTypeface.applyWeight(this, 500)
                        }
                        maxLines = 1
                        ellipsize = android.text.TextUtils.TruncateAt.END
                    }
                    textCol.addView(titleView)

                    if (!entry.subtitle.isNullOrBlank()) {
                        val subView = TextView(context).apply {
                            text = entry.subtitle
                            setTextAppearance(resolveAttr(context, com.google.android.material.R.attr.textAppearanceBodySmall))
                            setTextColor(onSurfaceVariant)
                            maxLines = 1
                            ellipsize = android.text.TextUtils.TruncateAt.END
                        }
                        textCol.addView(subView)
                    }

                    row.addView(textCol)

                    if (entry.trailingIconRes != null) {
                        val trailing = ImageView(context).apply {
                            layoutParams = LinearLayout.LayoutParams(dp(18, density), dp(18, density)).apply {
                                marginStart = dp(10, density)
                            }
                            setImageResource(entry.trailingIconRes)
                            ImageViewCompat.setImageTintList(this, ColorStateList.valueOf(onSurfaceVariant))
                        }
                        row.addView(trailing)
                    }

                    actionRows.add(row)
                    column.addView(
                        row,
                        LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        )
                    )
                }
            }
        }

        card.addView(scrollView)

        val visibleFrame = Rect()
        anchor.rootView.getWindowVisibleDisplayFrame(visibleFrame)
        val anchorLoc = IntArray(2)
        anchor.getLocationOnScreen(anchorLoc)
        val marginPx = dp(8, density)
        val maxWidthPx = (visibleFrame.width() - marginPx * 2).coerceAtLeast(dp(minWidthDp, density))

        card.measure(
            View.MeasureSpec.makeMeasureSpec(maxWidthPx, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val desiredWidth = card.measuredWidth.coerceIn(dp(minWidthDp, density), maxWidthPx)
        val desiredHeight = card.measuredHeight

        val verticalPlacement = popupVerticalPlacement(
            top = visibleFrame.top + marginPx,
            bottom = visibleFrame.bottom - marginPx,
            anchorTop = anchorLoc[1],
            anchorBottom = anchorLoc[1] + anchor.height,
            desiredHeight = desiredHeight,
            gap = dp(2, density)
        )
        val popupHeight = verticalPlacement.height
        val y = verticalPlacement.y

        val maxX = (visibleFrame.right - desiredWidth - marginPx).coerceAtLeast(visibleFrame.left + marginPx)
        val desiredX = if (materialDropdownStyle) anchorLoc[0] + anchor.width - desiredWidth else anchorLoc[0]
        val x = desiredX.coerceIn(visibleFrame.left + marginPx, maxX)
        column.layoutParams = column.layoutParams.apply { width = ViewGroup.LayoutParams.MATCH_PARENT }
        actionRows.forEach { row ->
            row.layoutParams = row.layoutParams.apply { width = ViewGroup.LayoutParams.MATCH_PARENT }
        }
        popup.width = desiredWidth
        popup.height = popupHeight

        val rootLoc = IntArray(2)
        anchor.rootView.getLocationOnScreen(rootLoc)
        val anchorCenterX = anchorLoc[0] + anchor.width / 2f
        card.pivotX = (anchorCenterX - x).coerceIn(0f, desiredWidth.toFloat())
        card.pivotY = (anchorLoc[1] + anchor.height / 2f - y).coerceIn(0f, popupHeight.toFloat())
        val startOffset = dp(8, density).toFloat() * (if (verticalPlacement.opensAbove) 1f else -1f)
        card.alpha = 0f
        card.scaleX = 0.82f
        card.scaleY = 0.82f
        card.translationY = startOffset
        popup.showAtLocation(
            anchor.rootView,
            Gravity.NO_GRAVITY,
            x - rootLoc[0],
            y - rootLoc[1]
        )
        card.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .translationY(0f)
            .setDuration(170L)
            .setInterpolator(android.view.animation.DecelerateInterpolator())
            .start()
        return popup
    }

    private fun resolveAttr(context: Context, attr: Int): Int {
        val tv = TypedValue()
        context.theme.resolveAttribute(attr, tv, true)
        return tv.resourceId
    }

    private fun resolveSelectableItemBackground(context: Context) = runCatching {
        val tv = TypedValue()
        context.theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
        context.getDrawable(tv.resourceId)
    }.getOrNull()

    private fun dp(value: Int, density: Float): Int = (value * density).toInt()
}

internal data class PopupVerticalPlacement(val y: Int, val height: Int, val opensAbove: Boolean)

internal fun popupVerticalPlacement(
    top: Int,
    bottom: Int,
    anchorTop: Int,
    anchorBottom: Int,
    desiredHeight: Int,
    gap: Int
): PopupVerticalPlacement {
    val height = desiredHeight.coerceAtMost((bottom - top).coerceAtLeast(0))
    val below = anchorBottom + gap
    val above = anchorTop - gap
    val spaceBelow = bottom - below
    val spaceAbove = above - top
    val opensAbove = height > spaceBelow && spaceAbove > spaceBelow
    val preferredY = if (opensAbove) above - height else below
    val y = preferredY.coerceIn(top, (bottom - height).coerceAtLeast(top))
    return PopupVerticalPlacement(y, height, opensAbove)
}
