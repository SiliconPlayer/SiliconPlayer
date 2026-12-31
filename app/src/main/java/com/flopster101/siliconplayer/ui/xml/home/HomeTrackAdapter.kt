package com.flopster101.siliconplayer.ui.xml.home

import android.graphics.Bitmap
import android.graphics.Typeface
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.ui.xml.common.SiliconTypeface
import com.flopster101.siliconplayer.databinding.ItemHomeSectionHeaderBinding
import com.flopster101.siliconplayer.databinding.ItemHomeTrackBinding
import com.google.android.material.color.MaterialColors

sealed interface HomeListItem {
    val stableId: String

    data class SectionHeader(
        override val stableId: String,
        val title: String,
        val actionLabel: String? = null
    ) : HomeListItem

    data class Entry(
        override val stableId: String,
        val title: String,
        val subtitle: String,
        val isFolder: Boolean,
        val isPinned: Boolean,
        val isPlaying: Boolean,
        val isFavorite: Boolean,
        val showFavoriteButton: Boolean,
        val artwork: Bitmap? = null
    ) : HomeListItem
}

class HomeTrackAdapter(
    private val callbacks: Callbacks
) : ListAdapter<HomeListItem, RecyclerView.ViewHolder>(DiffCallback) {

    interface Callbacks {
        fun onSectionAction(header: HomeListItem.SectionHeader)
        fun onEntryClick(entry: HomeListItem.Entry)
        fun onFavoriteClick(entry: HomeListItem.Entry)
        fun onOverflowClick(entry: HomeListItem.Entry, anchor: View)
    }

    override fun getItemViewType(position: Int): Int = when (getItem(position)) {
        is HomeListItem.SectionHeader -> TYPE_HEADER
        is HomeListItem.Entry -> TYPE_ENTRY
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_HEADER -> HeaderVH(ItemHomeSectionHeaderBinding.inflate(inflater, parent, false))
            TYPE_ENTRY -> EntryVH(ItemHomeTrackBinding.inflate(inflater, parent, false))
            else -> error("Unknown viewType: $viewType")
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = getItem(position)) {
            is HomeListItem.SectionHeader -> (holder as HeaderVH).bind(item)
            is HomeListItem.Entry -> (holder as EntryVH).bind(item)
        }
    }

    private inner class HeaderVH(
        private val binding: ItemHomeSectionHeaderBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: HomeListItem.SectionHeader) {
            binding.tvSectionTitle.text = item.title
            if (item.actionLabel != null) {
                binding.btnSectionAction.visibility = View.VISIBLE
                binding.btnSectionAction.text = item.actionLabel
                binding.btnSectionAction.setOnClickListener { callbacks.onSectionAction(item) }
            } else {
                binding.btnSectionAction.visibility = View.GONE
            }
        }
    }

    private inner class EntryVH(
        private val binding: ItemHomeTrackBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: HomeListItem.Entry) {
            val ctx = binding.root.context
            binding.tvTitle.text = item.title
            SiliconTypeface.applyWeight(binding.tvTitle, if (item.isPlaying) 700 else 400, "title-small", 500)
            val titleColorAttr = if (item.isPlaying) {
                androidx.appcompat.R.attr.colorPrimary
            } else {
                com.google.android.material.R.attr.colorOnSurface
            }
            binding.tvTitle.setTextColor(MaterialColors.getColor(ctx, titleColorAttr, 0))
            binding.tvSubtitle.text = item.subtitle
            binding.ivPinnedBadge.visibility = if (item.isPinned) View.VISIBLE else View.GONE
            binding.ivPlayingBadge.visibility = if (item.isPlaying) View.VISIBLE else View.GONE

            if (item.artwork != null) {
                binding.ivArtwork.setPadding(0, 0, 0, 0)
                binding.ivArtwork.imageTintList = null
                binding.ivArtwork.setImageBitmap(item.artwork)
            } else {
                val pad = (8 * ctx.resources.displayMetrics.density).toInt()
                binding.ivArtwork.setPadding(pad, pad, pad, pad)
                binding.ivArtwork.setImageResource(
                    if (item.isFolder) R.drawable.ic_folder else R.drawable.ic_placeholder_music_note
                )
            }

            binding.btnFavorite.visibility = if (item.showFavoriteButton) View.VISIBLE else View.GONE
            binding.btnFavorite.setIconResource(
                if (item.isFavorite) R.drawable.ic_star_filled else R.drawable.ic_star_outline
            )
            binding.cardHomeItem.setOnClickListener { callbacks.onEntryClick(item) }
            binding.btnFavorite.setOnClickListener { callbacks.onFavoriteClick(item) }
            binding.btnOverflow.setOnClickListener { callbacks.onOverflowClick(item, it) }
        }
    }

    companion object {
        private const val TYPE_HEADER = 0
        private const val TYPE_ENTRY = 1

                fun reorderColumnMajor(entries: List<HomeListItem.Entry>, columns: Int): List<HomeListItem.Entry> {
            if (columns <= 1 || entries.size <= 1) return entries
            val rows = (entries.size + columns - 1) / columns
            val result = ArrayList<HomeListItem.Entry>(entries.size)
            for (r in 0 until rows) {
                for (c in 0 until columns) {
                    val idx = c * rows + r
                    if (idx < entries.size) result.add(entries[idx])
                }
            }
            return result
        }

        private object DiffCallback : DiffUtil.ItemCallback<HomeListItem>() {
            override fun areItemsTheSame(oldItem: HomeListItem, newItem: HomeListItem): Boolean =
                oldItem.stableId == newItem.stableId

            override fun areContentsTheSame(oldItem: HomeListItem, newItem: HomeListItem): Boolean =
                oldItem == newItem
        }
    }
}
