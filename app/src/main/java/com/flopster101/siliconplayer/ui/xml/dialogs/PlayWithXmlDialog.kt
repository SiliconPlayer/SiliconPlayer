package com.flopster101.siliconplayer.ui.xml.dialogs

import android.content.Context
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.flopster101.siliconplayer.databinding.DialogPlayWithBinding
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder

data class PlayWithCoreOption(
    val coreName: String,
    val description: String = "",
    val isDefault: Boolean = false
)

object PlayWithXmlDialog {

    fun show(
        context: Context,
        fileName: String,
        options: List<PlayWithCoreOption>,
        onSelectCore: (String) -> Unit
    ): AlertDialog {
        val binding = DialogPlayWithBinding.inflate(LayoutInflater.from(context))
        binding.tvPlayWithSubtitle.text = fileName

        var dialog: AlertDialog? = null
        binding.rvCoreChoices.layoutManager = LinearLayoutManager(context)
        binding.rvCoreChoices.adapter = CoreOptionAdapter(options) { coreName ->
            dialog?.dismiss()
            onSelectCore(coreName)
        }

        dialog = MaterialAlertDialogBuilder(context)
            .setTitle("Play with")
            .setView(binding.root)
            .setNegativeButton("Cancel", null)
            .show()
        return dialog
    }

    private class CoreOptionAdapter(
        private val items: List<PlayWithCoreOption>,
        private val onClick: (String) -> Unit
    ) : RecyclerView.Adapter<CoreOptionAdapter.VH>() {

        class VH(
            val card: MaterialCardView,
            val title: TextView,
            val subtitle: TextView
        ) : RecyclerView.ViewHolder(card)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val ctx = parent.context
            val density = ctx.resources.displayMetrics.density
            val pad = (12 * density).toInt()
            val marginV = (4 * density).toInt()

            val card = MaterialCardView(ctx).apply {
                layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, marginV, 0, marginV) }
                radius = 14f * density
                strokeWidth = 0
                setCardBackgroundColor(
                    MaterialColors.getColor(
                        this,
                        com.google.android.material.R.attr.colorSurfaceContainerHigh
                    )
                )
                isClickable = true
                isFocusable = true
            }
            val col = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(pad, pad, pad, pad)
            }
            val title = TextView(ctx).apply {
                textSize = 15f
                setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface))
            }
            val subtitle = TextView(ctx).apply {
                textSize = 12f
                setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant))
            }
            col.addView(title)
            col.addView(subtitle)
            card.addView(col)
            return VH(card, title, subtitle)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = items[position]
            holder.title.text = if (item.isDefault) "${item.coreName} (Default)" else item.coreName
            holder.subtitle.text = item.description
            holder.subtitle.visibility = if (item.description.isBlank()) ViewGroup.GONE else ViewGroup.VISIBLE
            holder.card.setOnClickListener { onClick(item.coreName) }
        }

        override fun getItemCount(): Int = items.size
    }
}
