package com.flopster101.siliconplayer.ui.xml.playlists

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.databinding.ItemPlaylistRowBinding

data class PlaylistRowUiItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val isFolder: Boolean,
    val isActive: Boolean = false,
    val isSelected: Boolean = false,
    val artwork: Bitmap? = null
)

class PlaylistRowAdapter(
    private val callbacks: Callbacks
) : ListAdapter<PlaylistRowUiItem, PlaylistRowAdapter.RowVH>(DiffCallback) {

    interface Callbacks {
        fun onClick(item: PlaylistRowUiItem)
        fun onLongClick(item: PlaylistRowUiItem)
        fun onOverflowClick(item: PlaylistRowUiItem, anchor: View)
        fun onStartDrag(holder: RecyclerView.ViewHolder)
    }

    var reorderMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                notifyDataSetChanged()
            }
        }

    var selectionMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                notifyDataSetChanged()
            }
        }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RowVH {
        val binding = ItemPlaylistRowBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return RowVH(binding)
    }

    override fun onBindViewHolder(holder: RowVH, position: Int) {
        holder.bind(getItem(position))
    }

    inner class RowVH(
        private val binding: ItemPlaylistRowBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        @SuppressLint("ClickableViewAccessibility")
        fun bind(item: PlaylistRowUiItem) {
            binding.tvPlaylistTitle.text = item.title
            binding.tvPlaylistSubtitle.text = item.subtitle
            binding.ivActiveIndicator.visibility = if (item.isActive) View.VISIBLE else View.GONE
            binding.cbSelect.visibility = if (selectionMode) View.VISIBLE else View.GONE
            binding.cbSelect.isChecked = item.isSelected
            binding.ivDragHandle.visibility = if (reorderMode && !item.isFolder) View.VISIBLE else View.GONE
            binding.btnPlaylistOverflow.visibility = if (reorderMode || selectionMode) View.GONE else View.VISIBLE

            if (item.artwork != null) {
                binding.ivPlaylistArt.setPadding(0, 0, 0, 0)
                binding.ivPlaylistArt.imageTintList = null
                binding.ivPlaylistArt.setImageBitmap(item.artwork)
            } else {
                val pad = (10 * binding.root.resources.displayMetrics.density).toInt()
                binding.ivPlaylistArt.setPadding(pad, pad, pad, pad)
                binding.ivPlaylistArt.setImageResource(
                    if (item.isFolder) R.drawable.ic_folder else R.drawable.ic_queue_music
                )
            }

            binding.cardPlaylistRow.setOnClickListener { callbacks.onClick(item) }
            binding.cardPlaylistRow.setOnLongClickListener {
                callbacks.onLongClick(item)
                true
            }
            binding.btnPlaylistOverflow.setOnClickListener { callbacks.onOverflowClick(item, it) }
            binding.ivDragHandle.setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    callbacks.onStartDrag(this)
                }
                false
            }
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<PlaylistRowUiItem>() {
        override fun areItemsTheSame(oldItem: PlaylistRowUiItem, newItem: PlaylistRowUiItem): Boolean =
            oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: PlaylistRowUiItem, newItem: PlaylistRowUiItem): Boolean =
            oldItem == newItem
    }
}
