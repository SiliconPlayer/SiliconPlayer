package com.flopster101.siliconplayer.ui.xml.dialogs

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.flopster101.siliconplayer.PlaylistTrackEntry
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.SubtuneEntry
import com.flopster101.siliconplayer.formatShortDuration
import com.flopster101.siliconplayer.placeholderArtworkDrawableResIdForFile
import com.flopster101.siliconplayer.ui.dialogs.playlistSelectorSubtitle
import com.flopster101.siliconplayer.ui.xml.common.SiliconTypeface
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder

private fun Int.dp(context: Context): Int =
    (this * context.resources.displayMetrics.density).toInt()

private fun TextView.applyStyle(
    context: Context,
    sizeSp: Float,
    color: Int,
    weight: Int = 400
) {
    setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, sizeSp)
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

            val card = com.google.android.material.card.MaterialCardView(context).apply {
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
                ellipsize = android.text.TextUtils.TruncateAt.END
                applyStyle(context, 14f, titleColor, 500)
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
                ellipsize = android.text.TextUtils.TruncateAt.END
                applyStyle(context, 12f, detailColor)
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
            addView(scroll, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ))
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
        onSelectEntry: (PlaylistTrackEntry) -> Unit
    ) {
        val d = context.resources.displayMetrics.density
        val primary = MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, 0)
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

        val resolvedSubtitle = subtitle?.trim()?.takeIf { it.isNotEmpty() }
        val dialogTitle = resolvedSubtitle ?: title
        val secondaryTitle = title.takeIf { resolvedSubtitle != null && resolvedSubtitle != title }

        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(dialogTitle)
            .setPositiveButton("Close", null)
            .create()

        if (entries.isEmpty()) {
            dialog.setMessage("No playlist entries available.")
            dialog.show()
            return
        }

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20.dp(context), 8.dp(context), 20.dp(context), 0)
        }
        secondaryTitle?.let { secondary ->
            root.addView(TextView(context).apply {
                text = secondary
                applyStyle(context, 12f, onSurfaceVariant)
                setPadding(0, 0, 0, 8.dp(context))
            })
        }
        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        val gap = 6.dp(context)
        entries.forEachIndexed { index, entry ->
            val isCurrent = entry.id == currentEntryId
            val rowColor = if (isCurrent) primaryContainer else surfaceContainerHigh
            val titleColor = if (isCurrent) onPrimaryContainer else onSurface
            val detailColor = if (isCurrent) {
                (onPrimaryContainer and 0x00FFFFFF) or (0xCC shl 24)
            } else {
                onSurfaceVariant
            }
            val card = com.google.android.material.card.MaterialCardView(context).apply {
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
                    onSelectEntry(entry)
                    dialog.dismiss()
                }
            }
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(10.dp(context), 10.dp(context), 10.dp(context), 10.dp(context))
            }
            val localFile = com.flopster101.siliconplayer.resolvePlaylistEntryLocalFile(entry.source)
            val iconRes = placeholderArtworkDrawableResIdForFile(
                localFile,
                decoderName = null
            )
            row.addView(ImageView(context).apply {
                setImageResource(iconRes)
                setColorFilter(if (isCurrent) onPrimaryContainer else onSurfaceVariant)
                layoutParams = LinearLayout.LayoutParams(24.dp(context), 24.dp(context))
            })
            val textColumn = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = 10.dp(context)
                    marginEnd = 8.dp(context)
                }
            }
            textColumn.addView(TextView(context).apply {
                text = entry.title
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                applyStyle(context, 14f, titleColor, 500)
            })
            textColumn.addView(TextView(context).apply {
                text = playlistSelectorSubtitle(entry)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                applyStyle(context, 12f, detailColor)
            })
            row.addView(textColumn)
            row.addView(TextView(context).apply {
                text = "${index + 1}"
                applyStyle(context, 12f, if (isCurrent) onPrimaryContainer else onSurfaceVariant, 500)
            })
            card.addView(row)
            list.addView(card)
        }
        val scroll = ScrollView(context).apply {
            addView(list)
        }
        root.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        if (shuffleActive) {
            val shuffleRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER or Gravity.CENTER_VERTICAL
                setPadding(0, 10.dp(context), 0, 4.dp(context))
            }
            shuffleRow.addView(ImageView(context).apply {
                setImageResource(R.drawable.ic_shuffle)
                setColorFilter(primary)
                layoutParams = LinearLayout.LayoutParams(16.dp(context), 16.dp(context))
            })
            shuffleRow.addView(TextView(context).apply {
                text = "Shuffle active"
                applyStyle(context, 11f, primary, 500)
                setPadding(4.dp(context), 0, 0, 0)
            })
            root.addView(shuffleRow)
        }
        val maxHeight = (360 * d).toInt()
        dialog.setView(root)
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
}
