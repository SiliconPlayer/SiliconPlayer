package com.flopster101.siliconplayer.ui.xml.browser

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import androidx.core.widget.ImageViewCompat
import androidx.core.widget.TextViewCompat
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.databinding.ItemBrowserEntryBinding
import com.flopster101.siliconplayer.databinding.ItemBrowserSkeletonBinding
import com.flopster101.siliconplayer.databinding.ItemBrowserSearchEmptyBinding
import com.flopster101.siliconplayer.isSupportedPlaylistFileName
import com.flopster101.siliconplayer.resolveLocalBrowserThumbnailPreview
import com.flopster101.siliconplayer.ui.xml.common.PlayerAnimations
import com.flopster101.siliconplayer.ui.xml.common.SiliconPopupMenu
import com.flopster101.siliconplayer.ui.xml.common.SiliconTypeface
import com.google.android.material.color.MaterialColors
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class BrowserEntryKind {
    PARENT_DIRECTORY, DIRECTORY, ARCHIVE, SMB_SHARE, HTTP_SOURCE,
    AUDIO, GAME, TRACKED, PREVIEW_TEXT, PREVIEW_IMAGE, UNSUPPORTED, SEARCH_EMPTY, SKELETON
}

data class BrowserEntryUiItem(
    val key: String,
    val title: String,
    val subtitle: String,
    val kind: BrowserEntryKind,
    val isPlaying: Boolean = false,
    val isFavorite: Boolean = false,
    val isRemote: Boolean = false,
    val subtitleIconRes: Int? = null,
    val styledSubtitle: CharSequence? = null,
    val isLoadingMetadata: Boolean = false,
    val thumbnailFile: File? = null
)

class BrowserEntryAdapter(
    private val callbacks: Callbacks,
    private val isNetworkSourceList: Boolean = false
) : ListAdapter<BrowserEntryUiItem, RecyclerView.ViewHolder>(DiffCallback) {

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
        fun onLongPress(item: BrowserEntryUiItem) {}
    }

    var showFileIconChipBackground: Boolean = true
    var useSelectionOnLongPress: Boolean = false
    var customMenuProvider: ((BrowserEntryUiItem, View) -> Unit)? = null

    var isSelectionMode: Boolean = false
        private set
    private val selectedKeys = HashSet<String>()

    fun updateSelection(keys: Set<String>, selectionMode: Boolean) {
        selectedKeys.clear()
        selectedKeys.addAll(keys)
        isSelectionMode = selectionMode
        notifyDataSetChanged()
    }

    fun showDefaultMenu(item: BrowserEntryUiItem, anchor: View) {
        SiliconPopupMenu.show(anchor, buildDefaultMenuEntries(item))
    }

    private fun buildDefaultMenuEntries(item: BrowserEntryUiItem): List<SiliconPopupMenu.Entry> {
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

        return buildList {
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
    }

    override fun getItemViewType(position: Int): Int = when (getItem(position).kind) {
        BrowserEntryKind.SEARCH_EMPTY -> VIEW_TYPE_SEARCH_EMPTY
        BrowserEntryKind.SKELETON -> VIEW_TYPE_SKELETON
        else -> VIEW_TYPE_ENTRY
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            VIEW_TYPE_SEARCH_EMPTY -> SearchEmptyVH(ItemBrowserSearchEmptyBinding.inflate(inflater, parent, false))
            VIEW_TYPE_SKELETON -> SkeletonVH(ItemBrowserSkeletonBinding.inflate(inflater, parent, false))
            else -> EntryVH(ItemBrowserEntryBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val item = getItem(position)
        if (holder is SkeletonVH) {
            holder.bind(position)
            return
        }
        if (holder is SearchEmptyVH) {
            holder.bind(item)
        } else if (holder is EntryVH) {
            holder.bind(item, position)
        }
        holder.itemView.alpha = 1f
        holder.itemView.translationY = 0f
    }

    private val thumbnailScrollListener = object : RecyclerView.OnScrollListener() {
        override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
            for (index in 0 until recyclerView.childCount) {
                val holder = recyclerView.getChildViewHolder(recyclerView.getChildAt(index)) as? EntryVH
                if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                    holder?.loadThumbnail()
                } else {
                    holder?.cancelThumbnailLoad()
                }
            }
        }
    }

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        if (!isNetworkSourceList) recyclerView.addOnScrollListener(thumbnailScrollListener)
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        recyclerView.removeOnScrollListener(thumbnailScrollListener)
        super.onDetachedFromRecyclerView(recyclerView)
    }

    override fun onViewAttachedToWindow(holder: RecyclerView.ViewHolder) {
        super.onViewAttachedToWindow(holder)
        (holder as? EntryVH)?.loadThumbnail()
    }

    override fun onViewDetachedFromWindow(holder: RecyclerView.ViewHolder) {
        (holder as? EntryVH)?.cancelThumbnailLoad()
        super.onViewDetachedFromWindow(holder)
    }

    override fun onViewRecycled(holder: RecyclerView.ViewHolder) {
        (holder as? EntryVH)?.bindThumbnail(null)
        holder.itemView.animate().cancel()
        holder.itemView.alpha = 1f
        holder.itemView.translationY = 0f
        super.onViewRecycled(holder)
    }

    private class SearchEmptyVH(
        private val binding: ItemBrowserSearchEmptyBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: BrowserEntryUiItem) {
            binding.tvSearchEmptyMessage.text = item.subtitle
        }
    }

    private class SkeletonVH(
        private val binding: ItemBrowserSkeletonBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(position: Int) {
            binding.root.rowIndex = position
        }
    }

    inner class EntryVH(
        private val binding: ItemBrowserEntryBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        private var lastBgState: Int = -1
        private var lastNetworkStyleApplied: Boolean? = null
        private var cachedColorsCtx: android.content.Context? = null
        private var inflatedLoadingRow: View? = null
        private var chipDrawable: GradientDrawable? = null
        private var lastChipColor: Int = Int.MIN_VALUE
        private var lastChipRadius: Float = -1f
        private var colorPrimary = 0
        private var colorOnSurface = 0
        private var colorPrimaryContainer = 0
        private var colorOnPrimaryContainer = 0
        private var colorSecondaryContainer = 0
        private var colorOnSecondaryContainer = 0
        private var colorOverflow = 0
        private var colorRipple = 0
        private var colorSelectedFill = 0

        private var thumbnailFile: File? = null
        private var thumbnailJob: Job? = null
        private var thumbnailLoaded = false

        fun bindThumbnail(file: File?) {
            if (thumbnailFile != file) {
                cancelThumbnailLoad()
                thumbnailFile = file
                thumbnailLoaded = false
                binding.ivEntryThumbnail.animate().cancel()
                binding.ivEntryThumbnail.setImageDrawable(null)
                binding.ivEntryThumbnail.isVisible = false
                binding.ivEntryIcon.isVisible = true
            }
            loadThumbnail()
        }

        fun loadThumbnail() {
            val file = thumbnailFile ?: return
            val recyclerView = itemView.parent as? RecyclerView ?: return
            if (thumbnailLoaded || thumbnailJob != null || recyclerView.scrollState != RecyclerView.SCROLL_STATE_IDLE) return
            val owner = recyclerView.findViewTreeLifecycleOwner() ?: return
            val context = itemView.context.applicationContext
            thumbnailJob = owner.lifecycleScope.launch {
                delay(36L + (file.absolutePath.hashCode().toLong() and Long.MAX_VALUE) % 120L)
                val thumbnail = withContext(thumbnailDispatcher) {
                    resolveLocalBrowserThumbnailPreview(context, file)
                }
                thumbnailJob = null
                thumbnailLoaded = true
                if (thumbnail != null) {
                    binding.ivEntryIcon.isVisible = false
                    binding.ivEntryThumbnail.apply {
                        setImageBitmap(thumbnail)
                        alpha = 0f
                        isVisible = true
                        animate().alpha(1f).setDuration(220L)
                            .setInterpolator(PlayerAnimations.LINEAR_OUT_SLOW_IN).start()
                    }
                }
            }
        }

        fun cancelThumbnailLoad() {
            thumbnailJob?.cancel()
            thumbnailJob = null
        }

        private fun ensureColors(ctx: android.content.Context) {
            if (cachedColorsCtx === ctx) return
            cachedColorsCtx = ctx
            colorPrimary = MaterialColors.getColor(ctx, androidx.appcompat.R.attr.colorPrimary, 0)
            colorOnSurface = MaterialColors.getColor(ctx, com.google.android.material.R.attr.colorOnSurface, 0)
            colorPrimaryContainer = MaterialColors.getColor(ctx, com.google.android.material.R.attr.colorPrimaryContainer, 0)
            colorOnPrimaryContainer = MaterialColors.getColor(ctx, com.google.android.material.R.attr.colorOnPrimaryContainer, 0)
            colorSecondaryContainer = MaterialColors.getColor(ctx, com.google.android.material.R.attr.colorSecondaryContainer, 0)
            colorOnSecondaryContainer = MaterialColors.getColor(ctx, com.google.android.material.R.attr.colorOnSecondaryContainer, 0)
            colorOverflow = ColorUtils.setAlphaComponent(
                MaterialColors.getColor(ctx, com.google.android.material.R.attr.colorOnSurfaceVariant, 0),
                (255 * 0.65f).toInt()
            )
            colorRipple = ColorUtils.setAlphaComponent(colorOnSurface, (255 * 0.12f).toInt())
            colorSelectedFill = ColorUtils.setAlphaComponent(colorPrimaryContainer, (255 * 0.6f).toInt())
            val badgeRadius = 9f * ctx.resources.displayMetrics.density
            binding.ivEntryPlayingBadge.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = badgeRadius
                setColor(colorPrimary)
            }
        }

        fun bind(item: BrowserEntryUiItem, position: Int) {
            val ctx = binding.root.context
            ensureColors(ctx)
            val selectionMode = this@BrowserEntryAdapter.isSelectionMode
            val selectable = item.kind != BrowserEntryKind.PARENT_DIRECTORY
            val isSelected = selectionMode && selectable && selectedKeys.contains(item.key)
            val hasSelectedAbove = isSelected && position > 0 &&
                currentList.getOrNull(position - 1)?.let { above ->
                    above.kind != BrowserEntryKind.PARENT_DIRECTORY && selectedKeys.contains(above.key)
                } == true
            val hasSelectedBelow = isSelected && position < itemCount - 1 &&
                currentList.getOrNull(position + 1)?.let { below ->
                    below.kind != BrowserEntryKind.PARENT_DIRECTORY && selectedKeys.contains(below.key)
                } == true
            applyRowBackground(binding.browserEntryRow, isSelected, hasSelectedAbove, hasSelectedBelow)

            val density = ctx.resources.displayMetrics.density
            binding.tvEntryTitle.text = item.title
            if (isNetworkSourceList) {
                if (lastNetworkStyleApplied != true) {
                    lastNetworkStyleApplied = true
                    TextViewCompat.setTextAppearance(binding.tvEntryTitle, R.style.TextAppearance_SiliconPlayer_TitleSmall)
                    SiliconTypeface.applyWeight(binding.tvEntryTitle, 500, "title-small", 500)
                    (binding.entrySubtitleRow.layoutParams as? ViewGroup.MarginLayoutParams)?.topMargin = 0
                    binding.btnEntryOverflow.layoutParams = binding.btnEntryOverflow.layoutParams.apply {
                        width = (44 * density).toInt()
                        height = (44 * density).toInt()
                    }
                    val pad = (12 * density).toInt()
                    binding.btnEntryOverflow.setPadding(pad, pad, pad, pad)
                }
            } else {
                if (lastNetworkStyleApplied != false) {
                    lastNetworkStyleApplied = false
                    (binding.entrySubtitleRow.layoutParams as? ViewGroup.MarginLayoutParams)?.topMargin = (2 * density).toInt()
                    binding.btnEntryOverflow.layoutParams = binding.btnEntryOverflow.layoutParams.apply {
                        width = (32 * density).toInt()
                        height = (32 * density).toInt()
                    }
                    val pad = (6 * density).toInt()
                    binding.btnEntryOverflow.setPadding(pad, pad, pad, pad)
                }
                SiliconTypeface.applyWeight(binding.tvEntryTitle, if (item.isPlaying) 700 else 400)
            }
            binding.tvEntryTitle.setTextColor(if (item.isPlaying) colorPrimary else colorOnSurface)
            if (item.isLoadingMetadata) {
                val loading = inflatedLoadingRow ?: binding.entryLoadingRowStub.inflate().also {
                    inflatedLoadingRow = it
                }
                loading.isVisible = true
            } else {
                inflatedLoadingRow?.isVisible = false
            }
            val effectiveSubtitle = item.styledSubtitle ?: item.subtitle
            binding.tvEntrySubtitle.text = effectiveSubtitle
            val showSubtitle = effectiveSubtitle.isNotBlank()
            binding.entrySubtitleRow.isVisible = showSubtitle
            if (showSubtitle && item.subtitleIconRes != null) {
                binding.ivEntrySubtitleIcon.setImageResource(item.subtitleIconRes)
                binding.ivEntrySubtitleIcon.isVisible = true
            } else {
                binding.ivEntrySubtitleIcon.isVisible = false
            }
            binding.ivEntryPlayingBadge.visibility = if (item.isPlaying) View.VISIBLE else View.GONE

            val isPrimaryChip = item.kind == BrowserEntryKind.PARENT_DIRECTORY ||
                item.kind == BrowserEntryKind.DIRECTORY ||
                item.kind == BrowserEntryKind.ARCHIVE ||
                item.kind == BrowserEntryKind.SMB_SHARE ||
                item.kind == BrowserEntryKind.HTTP_SOURCE
            val showChip = isPrimaryChip || showFileIconChipBackground
            val chipBgColor = when {
                isPrimaryChip -> colorPrimaryContainer
                showChip -> colorSecondaryContainer
                else -> Color.TRANSPARENT
            }
            val iconTintColor = when {
                isPrimaryChip -> colorOnPrimaryContainer
                showChip -> colorOnSecondaryContainer
                else -> colorPrimary
            }
            val chipRadius = (if (item.kind == BrowserEntryKind.PARENT_DIRECTORY) 14f else 11f) * density
            if (chipDrawable == null) {
                chipDrawable = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = chipRadius
                    setColor(chipBgColor)
                }.also { binding.iconChipContainer.background = it }
                lastChipColor = chipBgColor
                lastChipRadius = chipRadius
            } else {
                if (lastChipColor != chipBgColor) {
                    lastChipColor = chipBgColor
                    chipDrawable!!.setColor(chipBgColor)
                }
                if (lastChipRadius != chipRadius) {
                    lastChipRadius = chipRadius
                    chipDrawable!!.cornerRadius = chipRadius
                    binding.iconChipContainer.invalidateOutline()
                }
            }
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
                    BrowserEntryKind.HTTP_SOURCE -> R.drawable.ic_world_code
                    BrowserEntryKind.GAME -> R.drawable.ic_file_game
                    BrowserEntryKind.TRACKED -> R.drawable.ic_file_tracked
                    BrowserEntryKind.PREVIEW_TEXT -> R.drawable.ic_description
                    BrowserEntryKind.PREVIEW_IMAGE -> R.drawable.ic_photo
                    BrowserEntryKind.UNSUPPORTED -> R.drawable.ic_file_unsupported
                    BrowserEntryKind.AUDIO -> R.drawable.ic_file_audio
                    BrowserEntryKind.SEARCH_EMPTY,
                    BrowserEntryKind.SKELETON -> R.drawable.ic_folder
                }
            )

            binding.iconChipContainer.clipToOutline = true
            bindThumbnail(item.thumbnailFile)

            val showFavoriteToggle = selectionMode &&
                (item.kind == BrowserEntryKind.AUDIO ||
                    item.kind == BrowserEntryKind.GAME ||
                    item.kind == BrowserEntryKind.TRACKED)
            binding.btnEntryFavorite.isVisible = showFavoriteToggle
            if (showFavoriteToggle) {
                binding.btnEntryFavorite.setImageResource(
                    if (item.isFavorite) R.drawable.ic_star_filled else R.drawable.ic_star_outline
                )
                ImageViewCompat.setImageTintList(
                    binding.btnEntryFavorite,
                    ColorStateList.valueOf(colorPrimary)
                )
                binding.btnEntryFavorite.setOnClickListener { callbacks.onToggleFavorite(item) }
            } else {
                binding.btnEntryFavorite.setOnClickListener(null)
            }

            val showOverflow = !selectionMode && item.kind != BrowserEntryKind.PARENT_DIRECTORY
            binding.btnEntryOverflow.isVisible = showOverflow
            binding.btnEntryOverflow.setImageResource(
                if (isNetworkSourceList) R.drawable.ic_more_vert else R.drawable.ic_more_horiz
            )
            ImageViewCompat.setImageTintList(
                binding.btnEntryOverflow,
                ColorStateList.valueOf(colorOverflow)
            )

            binding.browserEntryRow.setOnClickListener { callbacks.onOpenOrPlay(item) }
            if (isNetworkSourceList) {
                binding.browserEntryRow.setOnLongClickListener {
                    if (!selectionMode) callbacks.onLongPress(item)
                    true
                }
                binding.browserEntryRow.setOnKeyListener(null)
                binding.btnEntryOverflow.setOnClickListener { showMeatballMenu(item, it) }
            } else if (useSelectionOnLongPress && item.kind != BrowserEntryKind.PARENT_DIRECTORY) {
                binding.browserEntryRow.setOnLongClickListener {
                    callbacks.onLongPress(item)
                    true
                }
                binding.browserEntryRow.setOnKeyListener(null)
                binding.btnEntryOverflow.setOnClickListener { showMeatballMenu(item, it) }
            } else if (showOverflow) {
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

        private fun applyRowBackground(
            view: View,
            isSelected: Boolean,
            hasSelectedAbove: Boolean,
            hasSelectedBelow: Boolean
        ) {
            val stateKey = (if (isSelected) 1 else 0) or
                (if (hasSelectedAbove) 2 else 0) or
                (if (hasSelectedBelow) 4 else 0)
            if (stateKey == lastBgState && view.background != null) return
            lastBgState = stateKey
            val radius = 18f * view.resources.displayMetrics.density
            val radii = floatArrayOf(
                if (hasSelectedAbove) 0f else radius,
                if (hasSelectedAbove) 0f else radius,
                if (hasSelectedAbove) 0f else radius,
                if (hasSelectedAbove) 0f else radius,
                if (hasSelectedBelow) 0f else radius,
                if (hasSelectedBelow) 0f else radius,
                if (hasSelectedBelow) 0f else radius,
                if (hasSelectedBelow) 0f else radius
            )
            val fillColor = if (isSelected) colorSelectedFill else Color.TRANSPARENT
            val content = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadii = radii
                setColor(fillColor)
            }
            val mask = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadii = radii
                setColor(Color.WHITE)
            }
            view.background = RippleDrawable(ColorStateList.valueOf(colorRipple), content, mask)
        }


        fun showDefaultMeatballMenu(item: BrowserEntryUiItem, anchor: View) {
            SiliconPopupMenu.show(anchor, buildDefaultMenuEntries(item))
        }

        private fun showMeatballMenu(item: BrowserEntryUiItem, anchor: View) {
            customMenuProvider?.let { provider ->
                provider(item, anchor)
                return
            }
            showDefaultMeatballMenu(item, anchor)
        }
    }

    private companion object ViewTypes {
        @OptIn(ExperimentalCoroutinesApi::class)
        val thumbnailDispatcher = Dispatchers.IO.limitedParallelism(1)
        const val VIEW_TYPE_ENTRY = 0
        const val VIEW_TYPE_SEARCH_EMPTY = 1
        const val VIEW_TYPE_SKELETON = 2
    }

    private object DiffCallback : DiffUtil.ItemCallback<BrowserEntryUiItem>() {
        override fun areItemsTheSame(oldItem: BrowserEntryUiItem, newItem: BrowserEntryUiItem): Boolean =
            oldItem.key == newItem.key

        override fun areContentsTheSame(oldItem: BrowserEntryUiItem, newItem: BrowserEntryUiItem): Boolean =
            oldItem == newItem
    }
}
