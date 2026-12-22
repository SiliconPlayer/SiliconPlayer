package com.flopster101.siliconplayer.ui.xml.dialogs

import android.content.Context
import android.text.Editable
import android.text.TextWatcher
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
import com.flopster101.siliconplayer.databinding.SheetLibraryTrackPickerBinding
import com.flopster101.siliconplayer.library.LibraryTrackEntity
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors

internal object LibraryTrackPickerXmlSheet {

    fun show(
        context: Context,
        tracks: List<LibraryTrackEntity>,
        onConfirm: (List<LibraryTrackEntity>) -> Unit,
        onDismiss: () -> Unit = {}
    ): BottomSheetDialog {
        val binding = SheetLibraryTrackPickerBinding.inflate(LayoutInflater.from(context))
        val selected = LinkedHashMap<String, LibraryTrackEntity>()
        var query = ""
        lateinit var adapter: TrackRowsAdapter

        val sheet = BottomSheetDialog(context)
        val height = (context.resources.displayMetrics.heightPixels * 0.88f).toInt()
        binding.root.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height)

        fun filteredTracks(): List<LibraryTrackEntity> {
            val q = query.trim()
            if (q.isEmpty()) return tracks
            return tracks.filter { track ->
                track.title.contains(q, ignoreCase = true) ||
                    track.artist.contains(q, ignoreCase = true) ||
                    track.album.contains(q, ignoreCase = true)
            }
        }

        fun updateUi() {
            val count = selected.size
            binding.btnLibraryPickerConfirm.isVisible = count > 0
            if (count > 0) binding.btnLibraryPickerConfirm.text = "Add ($count)"
            val filtered = filteredTracks()
            adapter.tracks = filtered
            val empty = filtered.isEmpty()
            binding.rvLibraryPickerTracks.isVisible = !empty
            binding.tvLibraryPickerEmpty.isVisible = empty
            binding.tvLibraryPickerEmpty.text =
                if (query.isNotBlank()) "No matching tracks" else "No indexed tracks in library"
        }

        adapter = TrackRowsAdapter(
            context = context,
            selectedIds = { selected.containsKey(it.path) },
            onToggle = { track ->
                if (selected.containsKey(track.path)) selected.remove(track.path) else selected[track.path] = track
                adapter.notifyDataSetChanged()
                updateUi()
            }
        )
        binding.rvLibraryPickerTracks.layoutManager = LinearLayoutManager(context)
        binding.rvLibraryPickerTracks.adapter = adapter

        binding.btnLibraryPickerClose.setOnClickListener { sheet.dismiss() }
        binding.btnLibraryPickerConfirm.setOnClickListener {
            if (selected.isNotEmpty()) {
                val result = selected.values.toList()
                sheet.dismiss()
                onConfirm(result)
            }
        }
        binding.etLibraryPickerSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString().orEmpty()
                updateUi()
            }
        })
        sheet.setOnDismissListener { onDismiss() }
        sheet.setContentView(binding.root)
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheet.behavior.skipCollapsed = true
        sheet.show()
        updateUi()
        return sheet
    }

    private class TrackRowsAdapter(
        private val context: Context,
        private val selectedIds: (LibraryTrackEntity) -> Boolean,
        private val onToggle: (LibraryTrackEntity) -> Unit
    ) : RecyclerView.Adapter<TrackRowsAdapter.VH>() {
        var tracks: List<LibraryTrackEntity> = emptyList()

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
                setImageResource(R.drawable.ic_music_note)
                scaleType = ImageView.ScaleType.FIT_CENTER
                androidx.core.widget.ImageViewCompat.setImageTintList(
                    this,
                    android.content.res.ColorStateList.valueOf(
                        MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant)
                    )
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
                buttonTintList = android.content.res.ColorStateList.valueOf(
                    MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary)
                )
            }
            root.addView(iconCard)
            root.addView(column)
            root.addView(check)
            return VH(root, title, subtitle, check)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val track = tracks[position]
            holder.title.text = track.title
            val subtext = listOfNotNull(
                track.artist.takeIf { it.isNotBlank() },
                track.album.takeIf { it.isNotBlank() }
            ).joinToString(" • ")
            holder.subtitle.text = subtext
            holder.subtitle.visibility = if (subtext.isBlank()) View.GONE else View.VISIBLE
            holder.check.isChecked = selectedIds(track)
            holder.root.setOnClickListener { onToggle(track) }
        }

        override fun getItemCount(): Int = tracks.size
    }
}
