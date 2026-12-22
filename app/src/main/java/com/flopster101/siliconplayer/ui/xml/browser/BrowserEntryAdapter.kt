package com.flopster101.siliconplayer.ui.xml.browser

import android.content.res.ColorStateList
import android.graphics.Color
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import androidx.core.widget.ImageViewCompat
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.databinding.ItemBrowserEntryBinding
import com.flopster101.siliconplayer.isSupportedPlaylistFileName
import com.flopster101.siliconplayer.ui.xml.common.SiliconPopupMenu
import com.flopster101.siliconplayer.ui.xml.common.SiliconTypeface
import com.google.android.material.color.MaterialColors

enum class BrowserEntryKind {
    PARENT_DIRECTORY, DIRECTORY, ARCHIVE, SMB_SHARE, HTTP_SOURCE,
    AUDIO, GAME, TRACKED, PREVIEW_TEXT, PREVIEW_IMAGE, UNSUPPORTED
}

data class BrowserEntryUiItem(
    val key: String,
    val title: String,
    val subtitle: String,
    val kind: BrowserEntryKind,
    val isPlaying: Boolean = false,
    val isFavorite: Boolean = false,
    val isRemote: Boolean = false
)

class BrowserEntryAdapter(
    private val callbacks: Callbacks,
    private val isNetworkSourceList: Boolean = false
) : ListAdapter<BrowserEntryUiItem, BrowserEntryAdapter.EntryVH>(DiffCallback) {

    interface Callbacks {
        fun onOpenOrPlay(item: BrowserEntryUiItem)
        fun onPlayWith(item: BrowserEntryUiItem)
        fun onAddToPlaylist(item: BrowserEntryUiItem)
        fun onExportAudio(item: BrowserEntryUiItem)
        fun onToggleFavorite(item: BrowserEntryUiItem)
        fun onPinHome(item: BrowserEntryUiItem)
        fun onDetails(item: BrowserEntryUiItem)
        fun onSelect(item: BrowserEntryUiItem)
        fun onDelete(item: BrowserEntryUiItem)
    }

    var showFileIconChipBackground: Boolean = true

    private var animationEpoch: Int = 0
    private var animatedEpoch: Int = -1
    private var lastAnimatedPosition: Int = -1
    private val interpolator = FastOutSlowInInterpolator()

    fun triggerEntryAppearAnimation() {
        animationEpoch += 1
        lastAnimatedPosition = -1
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): EntryVH {
        val binding = ItemBrowserEntryBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return EntryVH(binding)
    }

    override fun onBindViewHolder(holder: EntryVH, position: Int) {
        holder.bind(getItem(position))
        applyAppearAnimationIfNeeded(holder.itemView, position)
    }

    override fun onViewRecycled(holder: EntryVH) {
        holder.itemView.animate().cancel()
        holder.itemView.alpha = 1f
        holder.itemView.translationY = 0f
        super.onViewRecycled(holder)
    }

    private fun applyAppearAnimationIfNeeded(view: View, position: Int) {
        view.animate().cancel()
        if (animatedEpoch != animationEpoch) {
            animatedEpoch = animationEpoch
            lastAnimatedPosition = -1
        }
        if (position > lastAnimatedPosition && position < 14) {
            lastAnimatedPosition = position
            val offsetPx = 14f * view.resources.displayMetrics.density
            view.alpha = 0f
            view.translationY = offsetPx
            view.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(position * 18L)
                .setDuration(220L)
                .setInterpolator(interpolator)
                .start()
        } else {
            view.alpha = 1f
            view.translationY = 0f
        }
    }

    inner class EntryVH(
        private val binding: ItemBrowserEntryBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: BrowserEntryUiItem) {
            val ctx = binding.root.context
            binding.tvEntryTitle.text = item.title
            if (isNetworkSourceList) {
                SiliconTypeface.applyWeight(binding.tvEntryTitle, 500, "title-small", 500)
            } else {
                SiliconTypeface.applyWeight(binding.tvEntryTitle, if (item.isPlaying) 700 else 400)
            }
            val titleAttr = if (item.isPlaying) {
                androidx.appcompat.R.attr.colorPrimary
            } else {
                com.google.android.material.R.attr.colorOnSurface
            }
            binding.tvEntryTitle.setTextColor(MaterialColors.getColor(ctx, titleAttr, 0))
            binding.tvEntrySubtitle.text = item.subtitle
            binding.tvEntrySubtitle.isVisible = item.subtitle.isNotBlank()
            binding.ivEntryPlayingBadge.visibility = if (item.isPlaying) View.VISIBLE else View.GONE

            val isPrimaryChip = item.kind == BrowserEntryKind.PARENT_DIRECTORY ||
                item.kind == BrowserEntryKind.DIRECTORY ||
                item.kind == BrowserEntryKind.ARCHIVE ||
                item.kind == BrowserEntryKind.SMB_SHARE ||
                item.kind == BrowserEntryKind.HTTP_SOURCE
            val showChip = isPrimaryChip || showFileIconChipBackground
            val chipBgColor = when {
                isPrimaryChip -> MaterialColors.getColor(
                    ctx,
                    com.google.android.material.R.attr.colorPrimaryContainer,
                    0
                )
                showChip -> MaterialColors.getColor(
                    ctx,
                    com.google.android.material.R.attr.colorSecondaryContainer,
                    0
                )
                else -> Color.TRANSPARENT
            }
            val iconTintColor = when {
                isPrimaryChip -> MaterialColors.getColor(
                    ctx,
                    com.google.android.material.R.attr.colorOnPrimaryContainer,
                    0
                )
                showChip -> MaterialColors.getColor(
                    ctx,
                    com.google.android.material.R.attr.colorOnSecondaryContainer,
                    0
                )
                else -> MaterialColors.getColor(ctx, androidx.appcompat.R.attr.colorPrimary, 0)
            }
            val density = ctx.resources.displayMetrics.density
            binding.iconChipContainer.radius = (if (item.kind == BrowserEntryKind.PARENT_DIRECTORY) 14f else 11f) * density
            binding.iconChipContainer.setCardBackgroundColor(chipBgColor)
            ImageViewCompat.setImageTintList(
                binding.ivEntryIcon,
                ColorStateList.valueOf(iconTintColor)
            )

            binding.ivEntryIcon.setImageResource(
                when (item.kind) {
                    BrowserEntryKind.PARENT_DIRECTORY,
                    BrowserEntryKind.DIRECTORY -> R.drawable.ic_folder
                    BrowserEntryKind.ARCHIVE -> R.drawable.ic_folder_zip
                    BrowserEntryKind.SMB_SHARE -> R.drawable.ic_smb_share
                    BrowserEntryKind.HTTP_SOURCE -> R.drawable.ic_public
                    BrowserEntryKind.GAME -> R.drawable.ic_file_game
                    BrowserEntryKind.TRACKED -> R.drawable.ic_file_tracked
                    BrowserEntryKind.PREVIEW_TEXT -> R.drawable.ic_description
                    BrowserEntryKind.PREVIEW_IMAGE -> R.drawable.ic_photo
                    BrowserEntryKind.UNSUPPORTED -> R.drawable.ic_file_unsupported
                    BrowserEntryKind.AUDIO -> R.drawable.ic_file_audio
                }
            )

            val showOverflow = item.kind != BrowserEntryKind.PARENT_DIRECTORY
            binding.btnEntryOverflow.isVisible = showOverflow
            binding.btnEntryOverflow.setImageResource(
                if (isNetworkSourceList) R.drawable.ic_more_vert else R.drawable.ic_more_horiz
            )
            val overflowColor = ColorUtils.setAlphaComponent(
                MaterialColors.getColor(ctx, com.google.android.material.R.attr.colorOnSurfaceVariant, 0),
                (255 * 0.65f).toInt()
            )
            ImageViewCompat.setImageTintList(
                binding.btnEntryOverflow,
                ColorStateList.valueOf(overflowColor)
            )

            binding.browserEntryRow.setOnClickListener { callbacks.onOpenOrPlay(item) }
            if (showOverflow) {
                binding.browserEntryRow.setOnLongClickListener {
                    showMeatballMenu(item, binding.btnEntryOverflow)
                    true
                }
                binding.browserEntryRow.setOnKeyListener { _, keyCode, event ->
                    if (event.action == KeyEvent.ACTION_UP &&
                        (keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_SPACE)
                    ) {
                        showMeatballMenu(item, binding.btnEntryOverflow)
                        true
                    } else {
                        false
                    }
                }
                binding.btnEntryOverflow.setOnClickListener { showMeatballMenu(item, it) }
            } else {
                binding.browserEntryRow.setOnLongClickListener(null)
                binding.browserEntryRow.setOnKeyListener(null)
                binding.btnEntryOverflow.setOnClickListener(null)
            }
        }

        private fun showMeatballMenu(item: BrowserEntryUiItem, anchor: View) {
            val isContainer = item.kind == BrowserEntryKind.DIRECTORY ||
                item.kind == BrowserEntryKind.ARCHIVE ||
                item.kind == BrowserEntryKind.SMB_SHARE ||
                item.kind == BrowserEntryKind.HTTP_SOURCE
            val isFile = !isContainer
            val isUnsupported = item.kind == BrowserEntryKind.UNSUPPORTED
            val isPlayableAudio = item.kind == BrowserEntryKind.AUDIO ||
                item.kind == BrowserEntryKind.GAME ||
                item.kind == BrowserEntryKind.TRACKED
            val isPlaylistPreview = item.kind == BrowserEntryKind.PREVIEW_TEXT &&
                isSupportedPlaylistFileName(item.title)

            val entries = buildList<SiliconPopupMenu.Entry> {
                val primaryLabel = when {
                    !isFile -> "Open"
                    isUnsupported -> "Play with..."
                    else -> "Play"
                }
                val primaryIcon = when {
                    !isFile -> R.drawable.ic_folder_open
                    isUnsupported -> R.drawable.ic_tune
                    else -> R.drawable.ic_play_arrow
                }
                add(SiliconPopupMenu.Entry.Action(primaryLabel, iconRes = primaryIcon) {
                    callbacks.onOpenOrPlay(item)
                })

                if (isFile && !isUnsupported && (isPlayableAudio || isPlaylistPreview)) {
                    add(SiliconPopupMenu.Entry.Action("Play with...", iconRes = R.drawable.ic_tune) {
                        callbacks.onPlayWith(item)
                    })
                }
                if (isPlayableAudio) {
                    add(SiliconPopupMenu.Entry.Action("Add to playlist...", iconRes = R.drawable.ic_playlist_add) {
                        callbacks.onAddToPlaylist(item)
                    })
                }
                if (isPlayableAudio && !item.isRemote) {
                    add(SiliconPopupMenu.Entry.Action("Export audio", iconRes = R.drawable.ic_file_download) {
                        callbacks.onExportAudio(item)
                    })
                }
                if (isPlayableAudio) {
                    val favLabel = if (item.isFavorite) "Remove from favorites" else "Add to favorites"
                    val favIcon = if (item.isFavorite) R.drawable.ic_star_filled else R.drawable.ic_star_outline
                    add(SiliconPopupMenu.Entry.Action(favLabel, iconRes = favIcon, tintIconPrimary = true) {
                        callbacks.onToggleFavorite(item)
                    })
                }
                add(SiliconPopupMenu.Entry.Action(if (isContainer) "Pin folder to home" else "Pin file to home", iconRes = R.drawable.ic_home) {
                    callbacks.onPinHome(item)
                })
                add(SiliconPopupMenu.Entry.Action("Details", iconRes = R.drawable.ic_info) {
                    callbacks.onDetails(item)
                })
                add(SiliconPopupMenu.Entry.Action("Select", iconRes = R.drawable.ic_check_circle) {
                    callbacks.onSelect(item)
                })

                val canDelete = (isFile && !item.isRemote) ||
                    item.kind == BrowserEntryKind.SMB_SHARE ||
                    item.kind == BrowserEntryKind.HTTP_SOURCE
                if (canDelete) {
                    add(SiliconPopupMenu.Entry.Divider)
                    add(
                        SiliconPopupMenu.Entry.Action(
                            label = "Delete",
                            iconRes = R.drawable.ic_delete,
                            destructive = true
                        ) { callbacks.onDelete(item) }
                    )
                }
            }
            SiliconPopupMenu.show(anchor, entries)
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<BrowserEntryUiItem>() {
        override fun areItemsTheSame(oldItem: BrowserEntryUiItem, newItem: BrowserEntryUiItem): Boolean =
            oldItem.key == newItem.key

        override fun areContentsTheSame(oldItem: BrowserEntryUiItem, newItem: BrowserEntryUiItem): Boolean =
            oldItem == newItem
    }
}
