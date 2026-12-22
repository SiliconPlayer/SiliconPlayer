package com.flopster101.siliconplayer.ui.xml.dialogs

import android.content.Context
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.databinding.SheetNetworkTrackPickerBinding
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors

internal data class NetworkSourcePickRow(
    val title: String,
    val subtitle: String
)

internal object NetworkSourcePickerXmlSheet {
    fun show(
        context: Context,
        rows: List<NetworkSourcePickRow>,
        onConfirm: (List<Int>) -> Unit,
        onDismiss: () -> Unit = {}
    ): BottomSheetDialog {
        val binding = SheetNetworkTrackPickerBinding.inflate(LayoutInflater.from(context))
        val selected = LinkedHashSet<Int>()
        lateinit var adapter: RowsAdapter
        val sheet = BottomSheetDialog(context)

        fun updateUi() {
            val count = selected.size
            binding.btnNetworkPickerConfirm.isVisible = count > 0
            if (count > 0) binding.btnNetworkPickerConfirm.text = "Add ($count)"
            binding.rvNetworkPickerSources.isVisible = rows.isNotEmpty()
            binding.tvNetworkPickerEmpty.isVisible = rows.isEmpty()
        }

        adapter = RowsAdapter(
            context = context,
            rows = rows,
            isSelected = { selected.contains(it) },
            onToggle = { index ->
                if (selected.contains(index)) selected.remove(index) else selected.add(index)
                adapter.notifyDataSetChanged()
                updateUi()
            }
        )
        binding.rvNetworkPickerSources.layoutManager = LinearLayoutManager(context)
        binding.rvNetworkPickerSources.adapter = adapter
        binding.btnNetworkPickerClose.setOnClickListener { sheet.dismiss() }
        binding.btnNetworkPickerConfirm.setOnClickListener {
            if (selected.isNotEmpty()) {
                val result = selected.toList()
                sheet.dismiss()
                onConfirm(result)
            }
        }
        sheet.setOnDismissListener { onDismiss() }
        sheet.setContentView(binding.root)
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheet.behavior.skipCollapsed = true
        sheet.show()
        updateUi()
        return sheet
    }

    private class RowsAdapter(
        private val context: Context,
        private val rows: List<NetworkSourcePickRow>,
        private val isSelected: (Int) -> Boolean,
        private val onToggle: (Int) -> Unit
    ) : RecyclerView.Adapter<RowsAdapter.VH>() {
        class VH(val root: LinearLayout, val title: TextView, val subtitle: TextView, val check: CheckBox) :
            RecyclerView.ViewHolder(root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val d = context.resources.displayMetrics.density
            val root = LinearLayout(context).apply {
                layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding((12 * d).toInt(), (6 * d).toInt(), (12 * d).toInt(), (6 * d).toInt())
                isClickable = true
                isFocusable = true
                val tv = android.util.TypedValue()
                context.theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
                setBackgroundResource(tv.resourceId)
            }
            val iconCard = MaterialCardView(context).apply {
                layoutParams = LinearLayout.LayoutParams((42 * d).toInt(), (42 * d).toInt())
                radius = 8 * d
                cardElevation = 0f
                strokeWidth = 0
                setCardBackgroundColor(
                    MaterialColors.getColor(this, com.google.android.material.R.attr.colorSurfaceContainerHigh)
                )
            }
            val icon = ImageView(context).apply {
                layoutParams = android.widget.FrameLayout.LayoutParams((22 * d).toInt(), (22 * d).toInt(), Gravity.CENTER)
                setImageResource(R.drawable.ic_public)
                scaleType = ImageView.ScaleType.FIT_CENTER
                androidx.core.widget.ImageViewCompat.setImageTintList(
                    this,
                    ColorStateList.valueOf(MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary))
                )
            }
            iconCard.addView(icon)
            val column = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = (12 * d).toInt()
                }
            }
            val title = TextView(context).apply {
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge)
                setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface))
                includeFontPadding = false
            }
            val subtitle = TextView(context).apply {
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodySmall)
                setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant))
                includeFontPadding = false
            }
            column.addView(title)
            column.addView(subtitle)
            val check = CheckBox(context).apply {
                isClickable = false
                isFocusable = false
                buttonTintList = ColorStateList.valueOf(
                    MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary)
                )
            }
            root.addView(iconCard)
            root.addView(column)
            root.addView(check)
            return VH(root, title, subtitle, check)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val row = rows[position]
            holder.title.text = row.title
            holder.subtitle.text = row.subtitle
            holder.subtitle.visibility = if (row.subtitle.isBlank()) View.GONE else View.VISIBLE
            holder.check.isChecked = isSelected(position)
            holder.root.setOnClickListener { onToggle(position) }
        }

        override fun getItemCount(): Int = rows.size
    }
}
