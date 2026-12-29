package com.flopster101.siliconplayer.ui.xml.dialogs

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import androidx.core.widget.TextViewCompat
import com.flopster101.siliconplayer.PlaylistTrackEntry
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.SubtuneEntry
import com.flopster101.siliconplayer.formatShortDuration
import com.flopster101.siliconplayer.placeholderArtworkDrawableResIdForFile
import com.flopster101.siliconplayer.platform.androidArtworkCacheSupport
import com.flopster101.siliconplayer.resolvePlaylistEntryLocalFile
import com.flopster101.siliconplayer.ui.dialogs.playlistSelectorSubtitle
import com.flopster101.siliconplayer.ui.xml.common.SiliconPopupMenu
import com.flopster101.siliconplayer.ui.xml.common.SiliconTypeface
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun Int.dp(context: Context): Int =
    (this * context.resources.displayMetrics.density).toInt()

private fun TextView.applyStyle(
    sizeSp: Float,
    color: Int,
    weight: Int = 400
) {
    setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
    setTextColor(color)
    SiliconTypeface.applyWeight(this, weight)
}

internal object PlayerSelectorsXmlDialogs {

    fun showSubtunes(
        context: Context,
        entries: List<SubtuneEntry>,
        currentSubtuneIndex: Int,
        onSelectSubtune: (Int) -> Unit
    ) {
        val d = context.resources.displayMetrics.density
        val onPrimaryContainer = MaterialColors.getColor(
            context,
            com.google.android.material.R.attr.colorOnPrimaryContainer,
            0
        )
        val onSurface = MaterialColors.getColor(
            context,
            com.google.android.material.R.attr.colorOnSurface,
            0
        )
        val onSurfaceVariant = MaterialColors.getColor(
            context,
            com.google.android.material.R.attr.colorOnSurfaceVariant,
            0
        )
        val primaryContainer = MaterialColors.getColor(
            context,
            com.google.android.material.R.attr.colorPrimaryContainer,
            0
        )
        val surfaceContainerHigh = MaterialColors.getColor(
            context,
            com.google.android.material.R.attr.colorSurfaceContainerHigh,
            0
        )

        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle("Subtunes")
            .setPositiveButton("Close", null)
            .create()

        if (entries.isEmpty()) {
            dialog.setMessage("No subtunes available.")
            dialog.show()
            return
        }

        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        val gap = 8.dp(context)
        entries.forEachIndexed { index, entry ->
            val isCurrent = entry.index == currentSubtuneIndex
            val rowColor = if (isCurrent) primaryContainer else surfaceContainerHigh
            val titleColor = if (isCurrent) onPrimaryContainer else onSurface
            val detailColor = if (isCurrent) onPrimaryContainer else onSurfaceVariant

            val card = MaterialCardView(context).apply {
                radius = 12f * d
                cardElevation = 0f
                strokeWidth = 0
                setCardBackgroundColor(rowColor)
                isClickable = true
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (index > 0) topMargin = gap
                }
                setOnClickListener {
                    onSelectSubtune(entry.index)
                    dialog.dismiss()
                }
            }
            val column = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(12.dp(context), 10.dp(context), 12.dp(context), 10.dp(context))
            }
            column.addView(TextView(context).apply {
                text = "${entry.index + 1}. ${entry.title}"
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                applyStyle(14f, titleColor, 500)
            })
            val details = buildString {
                append(formatShortDuration(entry.durationSeconds))
                if (entry.artist.isNotBlank()) {
                    append(" • ")
                    append(entry.artist)
                }
            }
            column.addView(TextView(context).apply {
                text = details
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                applyStyle(12f, detailColor)
            })
            card.addView(column)
            list.addView(card)
        }
        val scroll = ScrollView(context).apply {
            isFillViewport = false
            addView(list)
        }
        val maxHeight = (360 * d).toInt()
        val wrap = FrameLayout(context).apply {
            setPadding(20.dp(context), 8.dp(context), 20.dp(context), 0)
            addView(
                scroll,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }
        scroll.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        dialog.setView(wrap)
        dialog.setOnShowListener {
            scroll.post {
                if (scroll.height > maxHeight && maxHeight > 0) {
                    val params = scroll.layoutParams
                    params.height = maxHeight
                    scroll.layoutParams = params
                    scroll.requestLayout()
                }
            }
        }
        dialog.show()
    }

    fun showActivePlaylist(
        context: Context,
        title: String,
        subtitle: String?,
        shuffleActive: Boolean,
        entries: List<PlaylistTrackEntry>,
        currentEntryId: String?,
        onSelectEntry: (PlaylistTrackEntry) -> Unit,
        onSaveAsPlaylist: (() -> Unit)? = null,
        onEntryAddTrackToPlaylist: ((PlaylistTrackEntry) -> Unit)? = null,
        onEntryToggleFavorite: ((PlaylistTrackEntry) -> Unit)? = null,
        isEntryFavorite: ((PlaylistTrackEntry) -> Boolean)? = null
    ) {
        val palette = XmlDialogPalette(context)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val artworkCache = androidArtworkCacheSupport(context.applicationContext)

        val resolvedSubtitle = subtitle?.trim()?.takeIf { it.isNotEmpty() }
        val resolvedPrimaryTitle = resolvedSubtitle ?: title
        val resolvedSecondaryTitle = title.takeIf { resolvedPrimaryTitle != title }

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = palette.dpf(28f)
                setColor(palette.surfaceContainerHigh)
            }
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val headerCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(palette.dp(24), palette.dp(20), palette.dp(24), palette.dp(14))
        }
        headerCol.addView(TextView(context).apply {
            text = resolvedPrimaryTitle
            TextViewCompat.setTextAppearance(this, R.style.TextAppearance_SiliconPlayer_HeadlineSmall)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
            setTextColor(palette.onSurface)
            SiliconTypeface.applyWeight(this, 400, "headline-small", 400)
            includeFontPadding = false
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.MARQUEE
            marqueeRepeatLimit = -1
            isSelected = true
            isHorizontalFadingEdgeEnabled = false
        })
        if (resolvedSecondaryTitle != null) {
            headerCol.addView(TextView(context).apply {
                text = resolvedSecondaryTitle
                TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
                setTextColor(palette.onSurfaceVariant)
                includeFontPadding = false
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = palette.dp(6) }
            })
        }
        root.addView(headerCol)

        val bodyCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(palette.dp(24), 0, palette.dp(24), 0)
        }

        val dialog = MaterialAlertDialogBuilder(context).setView(root).create()
        var scrollToHighlight: Pair<MaxHeightScrollView, View>? = null

        if (entries.isEmpty()) {
            bodyCol.addView(TextView(context).apply {
                text = "No playlist entries available."
                TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
                setTextColor(palette.onSurfaceVariant)
            })
        } else {
            val scroll = MaxHeightScrollView(context).apply {
                maxHeightPx = palette.dpf(360f)
                isFillViewport = false
                applyDialogFadingScrollbar(this, palette)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginEnd = -palette.dp(10)
                }
            }
            val listCol = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 0, palette.dp(10), 0)
            }
            val currentIndex = if (currentEntryId != null) {
                entries.indexOfFirst { it.id == currentEntryId }
            } else -1
            val targetHighlightIndex = if (currentIndex > 0) currentIndex - 1 else currentIndex

            entries.forEachIndexed { index, entry ->
                val isCurrent = entry.id == currentEntryId
                val rowBgColor = if (isCurrent) {
                    ColorUtils.setAlphaComponent(palette.primaryContainer, (0.72f * 255f).toInt())
                } else {
                    Color.TRANSPARENT
                }
                val titleColor = if (isCurrent) palette.onPrimaryContainer else palette.onSurface
                val detailColor = if (isCurrent) {
                    ColorUtils.setAlphaComponent(palette.onPrimaryContainer, (0.8f * 255f).toInt())
                } else {
                    palette.onSurfaceVariant
                }
                val indexColor = if (isCurrent) {
                    ColorUtils.setAlphaComponent(palette.onPrimaryContainer, (0.72f * 255f).toInt())
                } else {
                    palette.onSurfaceVariant
                }

                val itemWrapper = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                }
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    isClickable = true
                    isFocusable = true
                    background = xmlRippleDrawable(palette.rippleColor, rowBgColor, palette.dpf(24f))
                    setPadding(palette.dp(8), palette.dp(10), palette.dp(8), palette.dp(10))
                    setOnClickListener {
                        dialog.dismiss()
                        onSelectEntry(entry)
                    }
                }

                val chipCard = MaterialCardView(context).apply {
                    radius = palette.dpf(23f)
                    cardElevation = 0f
                    strokeWidth = 0
                    setCardBackgroundColor(
                        if (isCurrent) palette.secondaryContainer else palette.surfaceContainerHighest
                    )
                    layoutParams = LinearLayout.LayoutParams(palette.dp(46), palette.dp(46)).apply {
                        marginEnd = palette.dp(12)
                    }
                }
                val chipFrame = FrameLayout(context).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
                val localFile = resolvePlaylistEntryLocalFile(entry.source)
                val fallbackIcon = ImageView(context).apply {
                    setImageResource(placeholderArtworkDrawableResIdForFile(localFile, decoderName = null))
                    setTintCompat(if (isCurrent) palette.onSecondaryContainer else palette.onSurfaceVariant)
                    layoutParams = FrameLayout.LayoutParams(palette.dp(28), palette.dp(28), Gravity.CENTER)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }
                val artView = ImageView(context).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    isVisible = false
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }
                chipFrame.addView(fallbackIcon)
                chipFrame.addView(artView)
                chipCard.addView(chipFrame)
                row.addView(chipCard)

                scope.launch {
                    val bitmap = withContext(Dispatchers.IO) {
                        runCatching {
                            artworkCache.loadArtworkForSource(entry.source, entry.requestUrlHint)?.asAndroidBitmap()
                        }.getOrNull()
                    }
                    if (isActive && bitmap != null) {
                        artView.setImageBitmap(bitmap)
                        artView.isVisible = true
                        fallbackIcon.isVisible = false
                    }
                }

                val textCol = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginEnd = palette.dp(12)
                    }
                }
                textCol.addView(TextView(context).apply {
                    text = entry.title
                    TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_TitleSmall)
                    setTextColor(titleColor)
                    SiliconTypeface.applyWeight(this, 500, "title-small", 500)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                })
                textCol.addView(TextView(context).apply {
                    text = playlistSelectorSubtitle(entry)
                    TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodySmall)
                    setTextColor(detailColor)
                    SiliconTypeface.applyWeight(this, 400)
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = palette.dp(2) }
                })
                row.addView(textCol)

                row.addView(TextView(context).apply {
                    text = "${index + 1}"
                    TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelLarge)
                    setTextColor(indexColor)
                    SiliconTypeface.applyWeight(this, 500)
                })

                if (onEntryAddTrackToPlaylist != null || onEntryToggleFavorite != null) {
                    val moreBtn = FrameLayout(context).apply {
                        contentDescription = "Track options"
                        isClickable = true
                        isFocusable = true
                        layoutParams = LinearLayout.LayoutParams(palette.dp(32), palette.dp(32)).apply {
                            marginStart = palette.dp(2)
                        }
                        background = xmlRippleDrawable(palette.rippleColor, Color.TRANSPARENT, palette.dpf(16f))
                        addView(ImageView(context).apply {
                            setImageResource(R.drawable.ic_more_vert)
                            setTintCompat(palette.onSurfaceVariant)
                            layoutParams = FrameLayout.LayoutParams(palette.dp(18), palette.dp(18), Gravity.CENTER)
                            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                        })
                        setOnClickListener { anchor ->
                            val menuItems = buildList {
                                if (onEntryAddTrackToPlaylist != null) {
                                    add(
                                        SiliconPopupMenu.Entry.Action(
                                            label = "Add to playlist…",
                                            iconRes = R.drawable.ic_playlist_add
                                        ) { onEntryAddTrackToPlaylist(entry) }
                                    )
                                }
                                if (onEntryToggleFavorite != null) {
                                    val isFav = isEntryFavorite?.invoke(entry) == true
                                    add(
                                        SiliconPopupMenu.Entry.Action(
                                            label = if (isFav) "Remove from favorites" else "Add to favorites",
                                            iconRes = if (isFav) R.drawable.ic_star_filled else R.drawable.ic_star_outline
                                        ) { onEntryToggleFavorite(entry) }
                                    )
                                }
                            }
                            SiliconPopupMenu.show(
                                anchor = anchor,
                                entries = menuItems,
                                minWidthDp = 112,
                                materialDropdownStyle = true
                            )
                        }
                    }
                    row.addView(moreBtn)
                }

                itemWrapper.addView(row)
                if (index < entries.lastIndex) {
                    itemWrapper.addView(View(context).apply {
                        setBackgroundColor(ColorUtils.setAlphaComponent(palette.outlineVariant, (0.55f * 255f).toInt()))
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            palette.dp(1).coerceAtLeast(1)
                        ).apply { marginStart = palette.dp(58) }
                    })
                }
                listCol.addView(itemWrapper)
                if (index == targetHighlightIndex) {
                    scrollToHighlight = scroll to itemWrapper
                }
            }
            scroll.addView(listCol)
            bodyCol.addView(scroll)
        }

        bodyCol.addView(View(context).apply {
            setBackgroundColor(ColorUtils.setAlphaComponent(palette.outlineVariant, (0.45f * 255f).toInt()))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                palette.dp(1).coerceAtLeast(1)
            ).apply {
                topMargin = palette.dp(10)
                bottomMargin = palette.dp(10)
            }
        })
        bodyCol.addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            setPadding(palette.dp(4), 0, 0, 0)
            addView(ImageView(context).apply {
                setImageResource(R.drawable.ic_shuffle)
                contentDescription = if (shuffleActive) "Shuffle active" else "Shuffle inactive"
                setTintCompat(
                    if (shuffleActive) palette.onSurface
                    else ColorUtils.setAlphaComponent(palette.onSurfaceVariant, (0.38f * 255f).toInt())
                )
                layoutParams = LinearLayout.LayoutParams(palette.dp(20), palette.dp(20))
            })
        })
        root.addView(bodyCol)

        val footer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setPadding(palette.dp(24), palette.dp(16), palette.dp(24), palette.dp(20))
        }
        if (onSaveAsPlaylist != null) {
            val tonalCtx = ContextThemeWrapper(context, com.google.android.material.R.style.Widget_Material3_Button_TonalButton)
            footer.addView(MaterialButton(tonalCtx).apply {
                text = "Save playlist"
                TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelLarge)
                SiliconTypeface.applyWeight(this, 500)
                setTextColor(palette.onSecondaryContainer)
                backgroundTintList = ColorStateList.valueOf(palette.secondaryContainer)
                setIconResource(R.drawable.ic_playlist_add)
                iconSize = palette.dp(18)
                iconPadding = palette.dp(6)
                iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
                iconTint = ColorStateList.valueOf(palette.onSecondaryContainer)
                cornerRadius = palette.dp(20)
                insetTop = 0
                insetBottom = 0
                minHeight = palette.dp(40)
                minimumHeight = palette.dp(40)
                setPadding(palette.dp(12), 0, palette.dp(12), 0)
                stateListAnimator = null
                elevation = 0f
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    palette.dp(40)
                )
                setOnClickListener {
                    dialog.dismiss()
                    onSaveAsPlaylist()
                }
            })
        }
        val textBtnCtx = ContextThemeWrapper(context, com.google.android.material.R.style.Widget_Material3_Button_TextButton)
        footer.addView(MaterialButton(textBtnCtx).apply {
            text = "Close"
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelLarge)
            SiliconTypeface.applyWeight(this, 500)
            setTextColor(palette.primary)
            backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
            rippleColor = ColorStateList.valueOf(ColorUtils.setAlphaComponent(palette.primary, 31))
            cornerRadius = palette.dp(20)
            insetTop = 0
            insetBottom = 0
            minHeight = palette.dp(40)
            minimumHeight = palette.dp(40)
            minWidth = 0
            minimumWidth = 0
            setPadding(palette.dp(12), 0, palette.dp(12), 0)
            stateListAnimator = null
            elevation = 0f
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                palette.dp(40)
            ).apply {
                if (onSaveAsPlaylist != null) marginStart = palette.dp(8)
            }
            setOnClickListener { dialog.dismiss() }
        })
        root.addView(footer)

        dialog.setOnDismissListener { scope.cancel() }
        dialog.showAdaptiveFloating()
        scrollToHighlight?.let { (sv, target) ->
            sv.post { sv.scrollTo(0, target.top) }
        }
    }
}
