package com.flopster101.siliconplayer.ui.xml.library

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.toArgb
import com.flopster101.siliconplayer.ui.theme.AccentHarmony
import androidx.core.view.doOnLayout
import com.flopster101.siliconplayer.loadLibraryThumbnail
import com.flopster101.siliconplayer.peekLibraryThumbnail
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.isActive
import com.flopster101.siliconplayer.PlaylistTrackEntry
import com.flopster101.siliconplayer.PlaylistCoverGenerationMode
import com.flopster101.siliconplayer.platform.androidArtworkCacheSupport
import com.flopster101.siliconplayer.ui.screens.resolvePlaylistCoverArtworks
import com.flopster101.siliconplayer.databinding.ItemLibraryEmptyStateBinding
import com.flopster101.siliconplayer.databinding.ViewLibraryArtworkBinding
import com.flopster101.siliconplayer.databinding.ViewLibraryActionPillBinding
import com.flopster101.siliconplayer.databinding.ItemLibrarySearchSectionBinding
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import androidx.core.widget.ImageViewCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.databinding.ItemLibraryAlbumCardBinding
import com.flopster101.siliconplayer.databinding.ItemLibraryAlbumHeaderBinding
import com.flopster101.siliconplayer.databinding.ItemLibraryArtistTabsBinding
import com.flopster101.siliconplayer.databinding.ItemLibraryAlbumGroupHeaderBinding
import com.flopster101.siliconplayer.databinding.ItemLibraryArtistCardBinding
import com.flopster101.siliconplayer.databinding.ItemLibraryFolderBreadcrumbBinding
import com.flopster101.siliconplayer.databinding.ItemLibraryPlaylistHeroBinding
import com.flopster101.siliconplayer.databinding.ItemLibraryPlaylistTrackRowBinding
import com.flopster101.siliconplayer.databinding.ItemLibraryRowBinding
import com.flopster101.siliconplayer.databinding.ItemLibrarySectionBarBinding
import com.flopster101.siliconplayer.databinding.ItemLibraryTrackRowBinding
import com.flopster101.siliconplayer.ui.xml.common.SiliconTypeface
import com.google.android.material.color.MaterialColors
import java.io.File

enum class LibraryEntryKind {
    Favorites,
    Folder,
    Playlist,
    Album,
    Artist,
    Track
}

enum class LibraryRowPresentation {
    PlaylistRow,
    PlaylistTrackRow,
    AlbumGridCard,
    RoundedCard,
    FlatTrackRow
}

internal data class LibraryEntryUiItem(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val badge: String = "",
    val isPlaying: Boolean = false,
    val isPinned: Boolean = false,
    val editMode: Boolean = false,
    val isSelected: Boolean = false,
    val kind: LibraryEntryKind = LibraryEntryKind.Playlist,
    val presentation: LibraryRowPresentation = LibraryRowPresentation.PlaylistRow,
    @DrawableRes val iconRes: Int = R.drawable.ic_library_music,
    val artworkPath: String? = null,
    val sourcePath: String? = null,
    val artistName: String? = null,
    val showMoreButton: Boolean = true,
    val flat: Boolean = false,
    val cover: LibraryPlaylistCover? = null,
    val trackNumber: Int? = null,
    val tintSecondaryContainer: Boolean = false,
    val showDragHandle: Boolean = false,
    val isDragged: Boolean = false
)

internal data class LibraryPlaylistCover(
    val entries: List<PlaylistTrackEntry>,
    val generationMode: PlaylistCoverGenerationMode,
    val enabled: Boolean = true,
    val tintArgb: Long? = null
)

data class BreadcrumbSegment(
    val folderId: String?,
    val label: String
)

internal sealed class LibraryListRow {
    abstract val rowId: String

    data class Empty(
        override val rowId: String,
        val title: String,
        val body: String,
        val progress: String? = null,
        val centered: Boolean = false,
        val plain: Boolean = false,
        val actionLabel: String? = null
    ) : LibraryListRow()

    data class SearchSection(
        override val rowId: String,
        val title: String
    ) : LibraryListRow()

    data class FolderBreadcrumb(
        override val rowId: String,
        val segments: List<BreadcrumbSegment>
    ) : LibraryListRow()

    data class SectionBar(
        override val rowId: String,
        val summaryText: String,
        val sortLabel: String = "Sort",
        val showSort: Boolean = true,
        val showReorder: Boolean = false,
        val reorderLabel: String = "Reorder",
        val reorderIsDone: Boolean = false
    ) : LibraryListRow()

    data class AlbumHeader(
        override val rowId: String,
        val summaryText: String,
        val isGridMode: Boolean,
        val isArtistAlbumToggle: Boolean = false
    ) : LibraryListRow()

    data class ArtistTabs(
        override val rowId: String,
        val selectedTab: Int
    ) : LibraryListRow()

    data class AlbumGroupHeader(
        override val rowId: String,
        val title: String,
        val subtitle: String,
        val albumRawName: String? = null
    ) : LibraryListRow()

    data class PlaylistHero(
        override val rowId: String,
        val title: String,
        val subtitle: String,
        @DrawableRes val heroIconRes: Int,
        val artworkPath: String? = null,
        val isEditMode: Boolean = false,
        val selectedCount: Int = 0,
        val entryCount: Int = 0,
        val cover: LibraryPlaylistCover? = null,
        val showAdd: Boolean = true,
        val canPlay: Boolean = true,
        val collectionHero: Boolean = false
    ) : LibraryListRow()

    data class Entry(
        val item: LibraryEntryUiItem
    ) : LibraryListRow() {
        override val rowId: String get() = "entry:${item.kind.name}:${item.presentation.name}:${item.id}"
    }
}

interface PlaylistHeroCallbacks {
    fun onHeroPlay()
    fun onHeroShuffle()
    fun onHeroMore(anchor: View)
    fun onHeroAdd()
    fun onHeroEdit()
    fun onHeroSort(anchor: View)
    fun onSelectAll()
    fun onRemoveSelected()
}

internal class LibraryCollectionAdapter(
    private val artworkScope: CoroutineScope,
    private val onClick: (LibraryEntryUiItem) -> Unit,
    private val onMoreClick: ((LibraryEntryUiItem, View) -> Unit)? = null,
    private val onSortClick: ((View) -> Unit)? = null,
    private val onAlbumLayoutToggle: ((Boolean) -> Unit)? = null,
    private val onBreadcrumbClick: ((String?) -> Unit)? = null,
    private val heroCallbacks: PlaylistHeroCallbacks? = null,
    private val onEmptyAction: (() -> Unit)? = null,
    private val onArtistAlbumLayoutToggle: ((Boolean) -> Unit)? = null,
    private val onArtistTabSelected: ((Int) -> Unit)? = null,
    private val onAlbumGroupClick: ((String) -> Unit)? = null,
    private val onPlaylistReorderClick: ((View) -> Unit)? = null,
    private val onPlaylistDragStep: ((String, Int) -> Unit)? = null,
    private val onPlaylistDragStateChange: ((String?) -> Unit)? = null
) : ListAdapter<LibraryListRow, RecyclerView.ViewHolder>(Diff) {

    var onStartDrag: ((RecyclerView.ViewHolder) -> Boolean)? = null

    fun isFullSpan(position: Int): Boolean {
        if (position < 0 || position >= itemCount) return true
        return getItemViewType(position) != VIEW_TYPE_ALBUM_GRID
    }

    override fun getItemViewType(position: Int): Int = when (val row = getItem(position)) {
        is LibraryListRow.Empty -> VIEW_TYPE_EMPTY
        is LibraryListRow.SearchSection -> VIEW_TYPE_SEARCH_SECTION
        is LibraryListRow.FolderBreadcrumb -> VIEW_TYPE_FOLDER_BREADCRUMB
        is LibraryListRow.SectionBar -> VIEW_TYPE_SECTION_BAR
        is LibraryListRow.AlbumHeader -> VIEW_TYPE_ALBUM_HEADER
        is LibraryListRow.ArtistTabs -> VIEW_TYPE_ARTIST_TABS
        is LibraryListRow.AlbumGroupHeader -> VIEW_TYPE_ALBUM_GROUP_HEADER
        is LibraryListRow.PlaylistHero -> VIEW_TYPE_PLAYLIST_HERO
        is LibraryListRow.Entry -> when (row.item.presentation) {
            LibraryRowPresentation.AlbumGridCard -> VIEW_TYPE_ALBUM_GRID
            LibraryRowPresentation.RoundedCard -> VIEW_TYPE_ROUNDED_CARD
            LibraryRowPresentation.FlatTrackRow -> VIEW_TYPE_FLAT_TRACK
            LibraryRowPresentation.PlaylistTrackRow -> VIEW_TYPE_PLAYLIST_TRACK
            LibraryRowPresentation.PlaylistRow -> VIEW_TYPE_ENTRY
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            VIEW_TYPE_EMPTY -> EmptyVH(
                ItemLibraryEmptyStateBinding.inflate(inflater, parent, false),
                onEmptyAction
            )
            VIEW_TYPE_SEARCH_SECTION -> SearchSectionVH(ItemLibrarySearchSectionBinding.inflate(inflater, parent, false))
            VIEW_TYPE_FOLDER_BREADCRUMB -> FolderBreadcrumbVH(
                ItemLibraryFolderBreadcrumbBinding.inflate(inflater, parent, false)
            )
            VIEW_TYPE_SECTION_BAR -> SectionBarVH(
                ItemLibrarySectionBarBinding.inflate(inflater, parent, false)
            )
            VIEW_TYPE_ALBUM_HEADER -> AlbumHeaderVH(
                ItemLibraryAlbumHeaderBinding.inflate(inflater, parent, false)
            )
            VIEW_TYPE_ARTIST_TABS -> ArtistTabsVH(
                ItemLibraryArtistTabsBinding.inflate(inflater, parent, false)
            )
            VIEW_TYPE_ALBUM_GROUP_HEADER -> AlbumGroupHeaderVH(
                ItemLibraryAlbumGroupHeaderBinding.inflate(inflater, parent, false)
            )
            VIEW_TYPE_PLAYLIST_HERO -> PlaylistHeroVH(
                ItemLibraryPlaylistHeroBinding.inflate(inflater, parent, false)
            )
            VIEW_TYPE_ALBUM_GRID -> AlbumGridVH(
                ItemLibraryAlbumCardBinding.inflate(inflater, parent, false)
            )
            VIEW_TYPE_ROUNDED_CARD -> RoundedCardVH(
                ItemLibraryArtistCardBinding.inflate(inflater, parent, false)
            )
            VIEW_TYPE_FLAT_TRACK -> FlatTrackVH(
                ItemLibraryTrackRowBinding.inflate(inflater, parent, false)
            )
            VIEW_TYPE_PLAYLIST_TRACK -> PlaylistTrackVH(
                ItemLibraryPlaylistTrackRowBinding.inflate(inflater, parent, false)
            )
            else -> EntryVH(
                ItemLibraryRowBinding.inflate(inflater, parent, false)
            )
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = getItem(position)) {
            is LibraryListRow.Empty -> (holder as EmptyVH).bind(row)
            is LibraryListRow.SearchSection -> (holder as SearchSectionVH).bind(row)
            is LibraryListRow.FolderBreadcrumb -> (holder as FolderBreadcrumbVH).bind(row)
            is LibraryListRow.SectionBar -> (holder as SectionBarVH).bind(row)
            is LibraryListRow.AlbumHeader -> (holder as AlbumHeaderVH).bind(row)
            is LibraryListRow.ArtistTabs -> (holder as ArtistTabsVH).bind(row)
            is LibraryListRow.AlbumGroupHeader -> (holder as AlbumGroupHeaderVH).bind(row)
            is LibraryListRow.PlaylistHero -> (holder as PlaylistHeroVH).bind(row)
            is LibraryListRow.Entry -> when (holder) {
                is AlbumGridVH -> holder.bind(row.item)
                is RoundedCardVH -> holder.bind(row.item)
                is FlatTrackVH -> holder.bind(row.item)
                is PlaylistTrackVH -> holder.bind(row.item)
                is EntryVH -> holder.bind(row.item)
            }
        }
    }

    private class EmptyVH(
        private val binding: ItemLibraryEmptyStateBinding,
        private val onAction: (() -> Unit)?
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(row: LibraryListRow.Empty) = bindLibraryEmptyState(binding, row, onAction)
    }

    private class SearchSectionVH(private val binding: ItemLibrarySearchSectionBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(row: LibraryListRow.SearchSection) {
            binding.sectionTitle.text = row.title
            SiliconTypeface.applyWeight(binding.sectionTitle, 600, "title-small", 500)
        }
    }

    private fun bindArtwork(
        artwork: ImageView,
        icon: View,
        path: String?,
        cover: LibraryPlaylistCover? = null,
        onChanged: (Boolean) -> Unit = {}
    ) {
        (artwork.tag as? Job)?.cancel()
        fun show(bitmap: Bitmap?) {
            artwork.setImageBitmap(bitmap)
            artwork.isVisible = bitmap != null
            icon.isVisible = bitmap == null
            onChanged(bitmap != null)
        }
        val cached = peekLibraryThumbnail(path)?.asAndroidBitmap()
        show(cached)
        if (cached != null) return
        if (path == null && (cover == null || !cover.enabled ||
                cover.generationMode == PlaylistCoverGenerationMode.Never)
        ) return
        val context = artwork.context.applicationContext
        artwork.tag = artworkScope.launch {
            val bitmap = if (path != null) {
                loadLibraryThumbnail(context, path)?.asAndroidBitmap()
            } else if (cover != null && cover.enabled) {
                loadPlaylistCoverBitmap(
                    context = context,
                    entries = cover.entries,
                    customArtworkUri = null,
                    autoGenerate = true,
                    generationMode = cover.generationMode
                )
            } else null
            if (isActive) show(bitmap)
        }
    }

    private fun bindEntryClick(view: View, item: LibraryEntryUiItem) {
        view.setOnClickListener { onClick(item) }
        view.setOnLongClickListener {
            val callback = onMoreClick ?: return@setOnLongClickListener false
            callback(item, it)
            true
        }
    }

    private fun bindLibraryArtwork(binding: ViewLibraryArtworkBinding, item: LibraryEntryUiItem) {
        val backdrop = binding.artworkBackdrop
        val primary = MaterialColors.getColor(backdrop, androidx.appcompat.R.attr.colorPrimary)
        val surface = MaterialColors.getColor(backdrop, com.google.android.material.R.attr.colorSurfaceContainerHighest)
        backdrop.doOnLayout { view ->
            view.background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(ColorUtils.compositeColors(ColorUtils.setAlphaComponent(primary, 46), surface), surface)
            ).apply {
                gradientType = GradientDrawable.RADIAL_GRADIENT
                gradientRadius = maxOf(view.width, view.height).coerceAtLeast(1) / 2f
            }
        }
        binding.artworkIcon.setImageResource(item.iconRes)
        bindArtwork(binding.artworkImage, binding.artworkIcon, item.artworkPath)
    }

    private fun bindPill(
        binding: ViewLibraryActionPillBinding,
        label: String,
        icon: Int,
        visible: Boolean = true,
        enabled: Boolean = true,
        onClick: (View) -> Unit
    ) {
        binding.root.isVisible = visible
        binding.root.isEnabled = enabled
        binding.root.alpha = if (enabled) 1f else 0.38f
        binding.pillLabel.text = label
        binding.pillIcon.setImageResource(icon)
        SiliconTypeface.applyWeight(binding.pillLabel, 500)
        binding.root.setOnClickListener(onClick)
    }

    private inner class FolderBreadcrumbVH(
        private val binding: ItemLibraryFolderBreadcrumbBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(row: LibraryListRow.FolderBreadcrumb) {
            val container = binding.breadcrumbSegmentsContainer
            container.removeAllViews()
            val ctx = container.context
            val d = ctx.resources.displayMetrics.density
            val primary = MaterialColors.getColor(container, androidx.appcompat.R.attr.colorPrimary)
            val onSurfaceVariant = MaterialColors.getColor(
                container,
                com.google.android.material.R.attr.colorOnSurfaceVariant
            )

            row.segments.forEachIndexed { index, seg ->
                val isLast = index == row.segments.lastIndex
                if (index > 0) {
                    val chevron = ImageView(ctx).apply {
                        layoutParams = LinearLayout.LayoutParams((14 * d).toInt(), (14 * d).toInt()).apply {
                            marginStart = (2 * d).toInt()
                            marginEnd = (2 * d).toInt()
                        }
                        setImageResource(R.drawable.ic_chevron_right)
                        ImageViewCompat.setImageTintList(this, ColorStateList.valueOf(onSurfaceVariant))
                    }
                    container.addView(chevron)
                }

                val pill = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding((8 * d).toInt(), (5 * d).toInt(), (8 * d).toInt(), (5 * d).toInt())
                    if (!isLast) {
                        isClickable = true
                        isFocusable = true
                        val tv = TypedValue()
                        ctx.theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
                        setBackgroundResource(tv.resourceId)
                        setOnClickListener { onBreadcrumbClick?.invoke(seg.folderId) }
                    }
                }
                if (index == 0) {
                    val folderIcon = ImageView(ctx).apply {
                        layoutParams = LinearLayout.LayoutParams((16 * d).toInt(), (16 * d).toInt()).apply {
                            marginEnd = (5 * d).toInt()
                        }
                        setImageResource(R.drawable.ic_folder)
                        ImageViewCompat.setImageTintList(this, ColorStateList.valueOf(primary))
                    }
                    pill.addView(folderIcon)
                }
                val label = TextView(ctx).apply {
                    text = seg.label
                    val tv = TypedValue()
                    ctx.theme.resolveAttribute(com.google.android.material.R.attr.textAppearanceLabelMedium, tv, true)
                    setTextAppearance(tv.resourceId)
                    setTextColor(primary)
                    SiliconTypeface.applyWeight(this, if (isLast) 700 else 400)
                }
                pill.addView(label)
                container.addView(pill)
            }
        }
    }

    private inner class SectionBarVH(
        private val binding: ItemLibrarySectionBarBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(row: LibraryListRow.SectionBar) {
            binding.tvSectionSummary.text = row.summaryText
            SiliconTypeface.applyWeight(binding.tvSectionSummary, 400)
            bindPill(binding.btnSortPill, row.sortLabel, R.drawable.ic_swap_vert,
                visible = row.showSort && onSortClick != null) { onSortClick?.invoke(it) }
            val reorderVisible = row.showReorder && onPlaylistReorderClick != null
            bindPill(
                binding.btnReorderPill,
                row.reorderLabel,
                if (row.reorderIsDone) R.drawable.ic_check else R.drawable.ic_drag_handle,
                visible = reorderVisible
            ) { onPlaylistReorderClick?.invoke(it) }
            if (reorderVisible) {
                val bgAttr = if (row.reorderIsDone) {
                    com.google.android.material.R.attr.colorPrimaryContainer
                } else {
                    com.google.android.material.R.attr.colorSurfaceContainerHigh
                }
                val fgAttr = if (row.reorderIsDone) {
                    com.google.android.material.R.attr.colorOnPrimaryContainer
                } else {
                    com.google.android.material.R.attr.colorOnSurface
                }
                val bg = MaterialColors.getColor(binding.btnReorderPill.root, bgAttr)
                val fg = MaterialColors.getColor(binding.btnReorderPill.root, fgAttr)
                binding.btnReorderPill.root.setCardBackgroundColor(bg)
                binding.btnReorderPill.pillLabel.setTextColor(fg)
                ImageViewCompat.setImageTintList(binding.btnReorderPill.pillIcon, ColorStateList.valueOf(fg))
            }
        }
    }

    private inner class AlbumHeaderVH(
        private val binding: ItemLibraryAlbumHeaderBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(row: LibraryListRow.AlbumHeader) {
            binding.tvAlbumCount.text = row.summaryText
            val inset = ((if (row.isGridMode) 8 else 2) * binding.root.resources.displayMetrics.density).toInt()
            binding.root.setPadding(inset, binding.root.paddingTop, inset, binding.root.paddingBottom)
            SiliconTypeface.applyWeight(binding.tvAlbumCount, 400)
            val density = binding.root.resources.displayMetrics.density
            val activeBg = MaterialColors.getColor(
                binding.root,
                com.google.android.material.R.attr.colorPrimaryContainer
            )
            val activeFg = MaterialColors.getColor(
                binding.root,
                com.google.android.material.R.attr.colorOnPrimaryContainer
            )
            val inactiveFg = MaterialColors.getColor(
                binding.root,
                com.google.android.material.R.attr.colorOnSurfaceVariant
            )
            fun pillBg(active: Boolean) = if (active) {
                GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 14f * density
                    setColor(activeBg)
                }
            } else {
                null
            }

            binding.btnAlbumGrid.background = pillBg(row.isGridMode)
            binding.btnAlbumList.background = pillBg(!row.isGridMode)
            ImageViewCompat.setImageTintList(
                binding.ivAlbumGrid,
                ColorStateList.valueOf(if (row.isGridMode) activeFg else inactiveFg)
            )
            ImageViewCompat.setImageTintList(
                binding.ivAlbumList,
                ColorStateList.valueOf(if (!row.isGridMode) activeFg else inactiveFg)
            )
            binding.btnAlbumGrid.setOnClickListener {
                if (!row.isGridMode) {
                    if (row.isArtistAlbumToggle) onArtistAlbumLayoutToggle?.invoke(true)
                    else onAlbumLayoutToggle?.invoke(true)
                }
            }
            binding.btnAlbumList.setOnClickListener {
                if (row.isGridMode) {
                    if (row.isArtistAlbumToggle) onArtistAlbumLayoutToggle?.invoke(false)
                    else onAlbumLayoutToggle?.invoke(false)
                }
            }
        }
    }

    private inner class ArtistTabsVH(
        private val binding: ItemLibraryArtistTabsBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(row: LibraryListRow.ArtistTabs) {
            val selectedColor = MaterialColors.getColor(
                binding.root,
                com.google.android.material.R.attr.colorOnSurface
            )
            val unselectedColor = MaterialColors.getColor(
                binding.root,
                com.google.android.material.R.attr.colorOnSurfaceVariant
            )
            val albumsSelected = row.selectedTab == 0
            binding.tvArtistTabAlbums.setTextColor(if (albumsSelected) selectedColor else unselectedColor)
            binding.tvArtistTabTracks.setTextColor(if (!albumsSelected) selectedColor else unselectedColor)
            SiliconTypeface.applyWeight(binding.tvArtistTabAlbums, if (albumsSelected) 600 else 500)
            SiliconTypeface.applyWeight(binding.tvArtistTabTracks, if (!albumsSelected) 600 else 500)
            binding.indicatorArtistAlbums.isVisible = albumsSelected
            binding.indicatorArtistTracks.isVisible = !albumsSelected
            binding.tabArtistAlbums.setOnClickListener { onArtistTabSelected?.invoke(0) }
            binding.tabArtistTracks.setOnClickListener { onArtistTabSelected?.invoke(1) }
        }
    }

    private inner class AlbumGroupHeaderVH(
        private val binding: ItemLibraryAlbumGroupHeaderBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(row: LibraryListRow.AlbumGroupHeader) {
            binding.tvAlbumGroupTitle.text = row.title
            SiliconTypeface.applyWeight(binding.tvAlbumGroupTitle, 600, "title-small", 500)
            binding.tvAlbumGroupSubtitle.text = row.subtitle
            SiliconTypeface.applyWeight(binding.tvAlbumGroupSubtitle, 400)
            val albumName = row.albumRawName
            binding.ivAlbumGroupChevron.isVisible = albumName != null
            binding.albumGroupRoot.isClickable = albumName != null
            binding.albumGroupRoot.setOnClickListener {
                if (albumName != null) onAlbumGroupClick?.invoke(albumName)
            }
        }
    }

    private inner class PlaylistHeroVH(
        private val binding: ItemLibraryPlaylistHeroBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(row: LibraryListRow.PlaylistHero) {
            val primary = MaterialColors.getColor(binding.root, androidx.appcompat.R.attr.colorPrimary)
            val surfaceVariant = MaterialColors.getColor(
                binding.root,
                com.google.android.material.R.attr.colorSurfaceVariant
            )
            val density = binding.root.resources.displayMetrics.density

            val coverTint = harmonizedPlaylistTint(binding.root, row.cover?.tintArgb)
            val iconTint = coverTint ?: primary
            val heroContainer = MaterialColors.getColor(
                binding.root,
                com.google.android.material.R.attr.colorSurfaceContainerHighest
            )
            binding.heroArtworkCard.setCardBackgroundColor(
                if (coverTint != null) {
                    ColorUtils.compositeColors(
                        ColorUtils.setAlphaComponent(coverTint, (255 * 0.18f).toInt()),
                        heroContainer
                    )
                } else heroContainer
            )
            binding.ivHeroIcon.setImageResource(row.heroIconRes)
            ImageViewCompat.setImageTintList(binding.ivHeroIcon, ColorStateList.valueOf(iconTint))

            val radial = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    ColorUtils.setAlphaComponent(primary, (255 * 0.28f).toInt()),
                    surfaceVariant
                )
            ).apply {
                gradientType = GradientDrawable.RADIAL_GRADIENT
                gradientRadius = 140f * density
                setGradientCenter(0.5f, 0.5f)
            }
            binding.heroBackdrop.background = radial

            val innerCircle = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(
                    ColorUtils.setAlphaComponent(
                        iconTint,
                        (255 * if (coverTint != null) 0.22f else 0.14f).toInt()
                    )
                )
            }
            binding.heroIconCircle.background = innerCircle
            bindArtwork(binding.ivHeroArtwork, binding.heroIconCircle, row.artworkPath, row.cover) { hasArt ->
                binding.heroBackdrop.background = if (hasArt) null else radial
            }

            binding.tvHeroTitle.text = row.title
            if (row.collectionHero) {
                binding.tvHeroTitle.setTextAppearance(R.style.TextAppearance_SiliconPlayer_HeadlineLarge)
                SiliconTypeface.applyWeight(binding.tvHeroTitle, 600, "headline-large", 400)
            } else {
                binding.tvHeroTitle.setTextAppearance(R.style.TextAppearance_SiliconPlayer_HeadlineMediumBold)
                SiliconTypeface.applyWeight(binding.tvHeroTitle, 700, "headline-medium", 400)
            }
            bindPill(binding.pillHeroAdd, "Add", R.drawable.ic_add, row.showAdd && !row.isEditMode) {
                heroCallbacks?.onHeroAdd()
            }
            bindPill(binding.pillHeroEdit, if (row.isEditMode) "Done" else "Edit",
                if (row.isEditMode) R.drawable.ic_check else R.drawable.ic_edit, !row.collectionHero) {
                heroCallbacks?.onHeroEdit()
            }
            bindPill(binding.pillHeroSort, "Sort", R.drawable.ic_swap_vert, !row.collectionHero && !row.isEditMode) {
                heroCallbacks?.onHeroSort(it)
            }
            val allSelected = row.entryCount == row.selectedCount
            bindPill(binding.pillHeroSelectAll, if (allSelected) "Deselect all" else "Select all",
                if (allSelected) R.drawable.ic_close else R.drawable.ic_select_all, row.isEditMode && row.entryCount > 0) {
                heroCallbacks?.onSelectAll()
            }
            bindPill(binding.pillHeroRemove, if (row.selectedCount > 0) "Remove (${row.selectedCount})" else "Remove",
                R.drawable.ic_delete, row.isEditMode && row.entryCount > 0, row.selectedCount > 0) {
                heroCallbacks?.onRemoveSelected()
            }
            binding.btnHeroPlay.isEnabled = row.canPlay
            binding.btnHeroShuffle.isEnabled = row.canPlay
            binding.btnHeroPlay.alpha = if (row.canPlay) 1f else 0.38f
            binding.btnHeroShuffle.alpha = if (row.canPlay) 1f else 0.38f
            binding.tvHeroSubtitle.text = row.subtitle
            SiliconTypeface.applyWeight(binding.tvHeroSubtitle, 400)

            binding.btnHeroPlay.setOnClickListener { heroCallbacks?.onHeroPlay() }
            binding.btnHeroShuffle.setOnClickListener { heroCallbacks?.onHeroShuffle() }
            binding.btnHeroMore.setOnClickListener { v -> heroCallbacks?.onHeroMore(v) }
        }
    }

    private inner class PlaylistTrackVH(
        private val binding: ItemLibraryPlaylistTrackRowBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: LibraryEntryUiItem) {
            binding.tvPlaylistTrackTitle.text = item.title
            binding.cbPlaylistTrack.isVisible = item.editMode
            binding.cbPlaylistTrack.setOnCheckedChangeListener(null)
            binding.cbPlaylistTrack.isChecked = item.isSelected
            binding.cbPlaylistTrack.setOnCheckedChangeListener { _, _ -> onClick(item) }
            binding.tvPlaylistTrackTitle.setTextColor(
                MaterialColors.getColor(
                    binding.tvPlaylistTrackTitle,
                    if (item.isPlaying) {
                        androidx.appcompat.R.attr.colorPrimary
                    } else {
                        com.google.android.material.R.attr.colorOnSurface
                    }
                )
            )
            SiliconTypeface.applyWeight(binding.tvPlaylistTrackTitle, 500, "title-small", 500)
            binding.tvPlaylistTrackSubtitle.text = item.subtitle
            SiliconTypeface.applyWeight(binding.tvPlaylistTrackSubtitle, 400)
            binding.tvPlaylistTrackSubtitle.isVisible = item.subtitle.isNotBlank()

            binding.ivPlaylistTrackIcon.setImageResource(item.iconRes)
            bindArtwork(binding.ivPlaylistTrackArtwork, binding.ivPlaylistTrackIcon, item.artworkPath)

            binding.btnPlaylistTrackMore.isVisible = item.showMoreButton && onMoreClick != null
            binding.btnPlaylistTrackMore.setOnClickListener { v -> onMoreClick?.invoke(item, v) }
            binding.root.setOnClickListener { onClick(item) }
            binding.root.setOnLongClickListener { v ->
                if (item.editMode && onStartDrag?.invoke(this) == true) {
                    true
                } else {
                    val callback = onMoreClick ?: return@setOnLongClickListener false
                    callback(item, v)
                    true
                }
            }
        }
    }

    private inner class AlbumGridVH(
        private val binding: ItemLibraryAlbumCardBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: LibraryEntryUiItem) {
            binding.tvAlbumTitle.text = item.title
            SiliconTypeface.applyWeight(binding.tvAlbumTitle, 500, "title-small", 500)
            binding.tvAlbumSubtitle.text = item.subtitle
            SiliconTypeface.applyWeight(binding.tvAlbumSubtitle, 400)
            binding.tvAlbumSubtitle.isVisible = item.subtitle.isNotBlank()

            bindLibraryArtwork(binding.albumArtwork, item)
            bindEntryClick(binding.root, item)
        }
    }

    private inner class RoundedCardVH(
        private val binding: ItemLibraryArtistCardBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: LibraryEntryUiItem) {
            binding.tvArtistTitle.text = item.title
            SiliconTypeface.applyWeight(binding.tvArtistTitle, 500)
            binding.root.setCardBackgroundColor(if (item.flat) android.graphics.Color.TRANSPARENT else
                MaterialColors.getColor(binding.root, com.google.android.material.R.attr.colorSurfaceContainerLow))
            binding.tvArtistSubtitle.text = item.subtitle
            SiliconTypeface.applyWeight(binding.tvArtistSubtitle, 400)
            binding.tvArtistSubtitle.isVisible = item.subtitle.isNotBlank()

            bindLibraryArtwork(binding.artistArtwork, item)
            bindEntryClick(binding.root, item)
        }
    }

    private inner class FlatTrackVH(
        private val binding: ItemLibraryTrackRowBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: LibraryEntryUiItem) {
            binding.tvTrackTitle.text = item.title
            binding.trackIconCard.isVisible = item.trackNumber == null
            binding.tvTrackNumber.isVisible = item.trackNumber != null
            binding.tvTrackNumber.text = item.trackNumber?.toString()
            SiliconTypeface.applyWeight(binding.tvTrackNumber, 400)
            SiliconTypeface.applyWeight(binding.tvTrackTitle, if (item.isPlaying) 600 else 500)
            binding.tvTrackTitle.setTextColor(
                MaterialColors.getColor(
                    binding.tvTrackTitle,
                    if (item.isPlaying) {
                        androidx.appcompat.R.attr.colorPrimary
                    } else {
                        com.google.android.material.R.attr.colorOnSurface
                    }
                )
            )
            binding.tvTrackSubtitle.text = item.subtitle
            SiliconTypeface.applyWeight(binding.tvTrackSubtitle, 400)
            binding.tvTrackSubtitle.isVisible = item.subtitle.isNotBlank()

            bindLibraryArtwork(binding.trackArtwork, item)
            bindEntryClick(binding.root, item)
        }
    }

    private inner class EntryVH(
        private val binding: ItemLibraryRowBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: LibraryEntryUiItem) {
            binding.ivPinIndicator.isVisible = item.isPinned
            binding.tvTitle.text = item.title
            binding.tvTitle.setTextColor(
                MaterialColors.getColor(
                    binding.tvTitle,
                    if (item.isPlaying) {
                        androidx.appcompat.R.attr.colorPrimary
                    } else {
                        com.google.android.material.R.attr.colorOnSurface
                    }
                )
            )
            SiliconTypeface.applyWeight(binding.tvTitle, 600, "title-small", 500)
            binding.tvSubtitle.text = item.subtitle
            SiliconTypeface.applyWeight(binding.tvSubtitle, 400)
            binding.tvSubtitle.isVisible = item.subtitle.isNotBlank()

            val bgAttr = when {
                item.tintSecondaryContainer -> com.google.android.material.R.attr.colorSecondaryContainer
                item.kind == LibraryEntryKind.Folder -> com.google.android.material.R.attr.colorSecondaryContainer
                else -> com.google.android.material.R.attr.colorSurfaceContainerHighest
            }
            val fgAttr = when {
                item.tintSecondaryContainer || item.kind == LibraryEntryKind.Folder ->
                    com.google.android.material.R.attr.colorOnSecondaryContainer
                else -> com.google.android.material.R.attr.colorOnSurfaceVariant
            }
            binding.iconCard.setCardBackgroundColor(MaterialColors.getColor(binding.iconCard, bgAttr))

            val baseTint = MaterialColors.getColor(binding.ivIcon, fgAttr)
            val coverTint = harmonizedPlaylistTint(binding.ivIcon, item.cover?.tintArgb)
            binding.ivIcon.setImageResource(item.iconRes)
            ImageViewCompat.setImageTintList(binding.ivIcon, ColorStateList.valueOf(coverTint ?: baseTint))
            bindArtwork(binding.ivArtwork, binding.ivIcon, item.artworkPath, item.cover) { hasArt ->
                ImageViewCompat.setImageTintList(
                    binding.ivIcon,
                    ColorStateList.valueOf(if (hasArt) baseTint else (coverTint ?: baseTint))
                )
            }

            val density = binding.root.resources.displayMetrics.density
            if (item.isDragged) {
                val draggedColor = MaterialColors.getColor(
                    binding.root,
                    com.google.android.material.R.attr.colorSurfaceContainerHigh
                )
                binding.root.background = GradientDrawable().apply {
                    cornerRadius = 16f * density
                    setColor(draggedColor)
                }
            } else {
                val tv = TypedValue()
                binding.root.context.theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
                binding.root.setBackgroundResource(tv.resourceId)
            }

            val showHandle = item.showDragHandle && onPlaylistDragStep != null
            binding.ivDragHandle.isVisible = showHandle
            if (showHandle) {
                val handleTint = if (item.isDragged) {
                    MaterialColors.getColor(binding.root, androidx.appcompat.R.attr.colorPrimary)
                } else {
                    MaterialColors.getColor(
                        binding.root,
                        com.google.android.material.R.attr.colorOnSurfaceVariant
                    )
                }
                ImageViewCompat.setImageTintList(
                    binding.ivDragHandle,
                    ColorStateList.valueOf(handleTint)
                )
                var lastY = 0f
                var remainder = 0f
                binding.ivDragHandle.setOnTouchListener { v, event ->
                    when (event.actionMasked) {
                        android.view.MotionEvent.ACTION_DOWN -> {
                            lastY = event.rawY
                            remainder = 0f
                            v.isPressed = true
                            binding.root.parent?.requestDisallowInterceptTouchEvent(true)
                            onPlaylistDragStateChange?.invoke(item.id)
                            true
                        }
                        android.view.MotionEvent.ACTION_MOVE -> {
                            val dy = event.rawY - lastY
                            lastY = event.rawY
                            remainder += dy
                            val threshold = 44f * density
                            while (remainder >= threshold) {
                                onPlaylistDragStep?.invoke(item.id, 1)
                                remainder -= threshold
                            }
                            while (remainder <= -threshold) {
                                onPlaylistDragStep?.invoke(item.id, -1)
                                remainder += threshold
                            }
                            true
                        }
                        android.view.MotionEvent.ACTION_UP,
                        android.view.MotionEvent.ACTION_CANCEL -> {
                            v.isPressed = false
                            binding.root.parent?.requestDisallowInterceptTouchEvent(false)
                            onPlaylistDragStateChange?.invoke(null)
                            true
                        }
                        else -> false
                    }
                }
            } else {
                binding.ivDragHandle.setOnTouchListener(null)
            }

            binding.btnMore.isVisible = item.showMoreButton && onMoreClick != null
            binding.btnMore.setOnClickListener { v -> onMoreClick?.invoke(item, v) }

            bindEntryClick(binding.root, item)
        }
    }

    private object Diff : DiffUtil.ItemCallback<LibraryListRow>() {
        override fun areItemsTheSame(oldItem: LibraryListRow, newItem: LibraryListRow): Boolean =
            oldItem.rowId == newItem.rowId

        override fun areContentsTheSame(oldItem: LibraryListRow, newItem: LibraryListRow): Boolean =
            oldItem == newItem
    }

    companion object {
        private const val VIEW_TYPE_FOLDER_BREADCRUMB = 0
        private const val VIEW_TYPE_SECTION_BAR = 1
        private const val VIEW_TYPE_ALBUM_HEADER = 2
        private const val VIEW_TYPE_PLAYLIST_HERO = 3
        private const val VIEW_TYPE_ALBUM_GRID = 4
        private const val VIEW_TYPE_ROUNDED_CARD = 5
        private const val VIEW_TYPE_FLAT_TRACK = 6
        private const val VIEW_TYPE_PLAYLIST_TRACK = 7
        private const val VIEW_TYPE_ENTRY = 8
        private const val VIEW_TYPE_EMPTY = 9
        private const val VIEW_TYPE_SEARCH_SECTION = 10
        private const val VIEW_TYPE_ARTIST_TABS = 11
        private const val VIEW_TYPE_ALBUM_GROUP_HEADER = 12
    }
}

internal fun harmonizedPlaylistTint(view: View, tintArgb: Long?): Int? {
    if (tintArgb == null) return null
    val primary = MaterialColors.getColor(view, androidx.appcompat.R.attr.colorPrimary)
    return AccentHarmony.harmonize(ComposeColor(tintArgb), ComposeColor(primary)).toArgb()
}

internal suspend fun loadPlaylistCoverBitmap(
    context: Context,
    entries: List<PlaylistTrackEntry>,
    customArtworkUri: String?,
    autoGenerate: Boolean,
    generationMode: PlaylistCoverGenerationMode
): Bitmap? {
    if (!customArtworkUri.isNullOrBlank()) {
        val file = File(customArtworkUri)
        if (file.exists() && file.isFile && file.length() > 0L) {
            loadLibraryThumbnail(context, customArtworkUri)?.asAndroidBitmap()?.let { return it }
        }
    }
    if (!autoGenerate || generationMode == PlaylistCoverGenerationMode.Never || entries.isEmpty()) return null
    return withContext(Dispatchers.IO) {
        val images = resolvePlaylistCoverArtworks(
            androidArtworkCacheSupport(context), entries
        ).map { it.asAndroidBitmap() }
        if (images.size >= 4) {
            val size = 360
            val tile = (size - 2) / 2
            Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { result ->
                val canvas = Canvas(result)
                canvas.drawColor(
                    MaterialColors.getColor(
                        context,
                        com.google.android.material.R.attr.colorSurface,
                        Color.BLACK
                    )
                )
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                images.take(4).forEachIndexed { index, image ->
                    val crop = minOf(image.width, image.height)
                    val left = (image.width - crop) / 2
                    val top = (image.height - crop) / 2
                    val x = (index % 2) * (tile + 2)
                    val y = (index / 2) * (tile + 2)
                    canvas.drawBitmap(
                        image,
                        Rect(left, top, left + crop, top + crop),
                        Rect(x, y, x + tile, y + tile),
                        paint
                    )
                }
            }
        } else if (generationMode == PlaylistCoverGenerationMode.AtLeastOne) {
            images.firstOrNull()
        } else {
            null
        }
    }
}

internal fun bindLibraryEmptyState(
    binding: ItemLibraryEmptyStateBinding,
    row: LibraryListRow.Empty,
    onAction: (() -> Unit)? = null
) {
    val context = binding.root.context
    val density = context.resources.displayMetrics.density
    binding.emptyTitle.text = row.title
    binding.emptyBody.text = row.body
    binding.emptyProgress.text = row.progress
    binding.emptyProgress.isVisible = row.progress != null
    val transparent = row.centered || row.plain
    binding.root.setCardBackgroundColor(if (transparent) android.graphics.Color.TRANSPARENT else
        MaterialColors.getColor(binding.root, com.google.android.material.R.attr.colorSurfaceContainer))
    val showAction = !row.actionLabel.isNullOrBlank()
    binding.emptyAction.isVisible = showAction
    if (showAction) {
        binding.emptyAction.text = row.actionLabel
        binding.emptyAction.setOnClickListener { onAction?.invoke() }
    } else {
        binding.emptyAction.setOnClickListener(null)
    }
    if (row.plain) {
        val padH = (6 * density).toInt()
        val padV = (2 * density).toInt()
        binding.emptyContent.setPadding(padH, padV, padH, padV)
    }
    val rootLp = binding.root.layoutParams as? ViewGroup.MarginLayoutParams
    if (rootLp != null) {
        rootLp.topMargin = ((if (row.plain) 0 else 10) * density).toInt()
        binding.root.layoutParams = rootLp
    }
    binding.emptyTitle.setTextAppearance(if (row.centered) R.style.TextAppearance_SiliconPlayer_TitleLarge
        else R.style.TextAppearance_SiliconPlayer_TitleSmall)
    binding.emptyBody.setTextAppearance(if (row.centered) R.style.TextAppearance_SiliconPlayer_BodyMedium
        else R.style.TextAppearance_SiliconPlayer_BodySmall)
    SiliconTypeface.applyWeight(binding.emptyTitle, if (row.centered) 400 else 600,
        if (row.centered) "title-large" else "title-small", if (row.centered) 400 else 500)
    SiliconTypeface.applyWeight(binding.emptyBody, 400)
    SiliconTypeface.applyWeight(binding.emptyProgress, 500)
    binding.emptyBody.letterSpacing = if (row.centered) 0.00892857f else 0.01666667f
    binding.emptyTitle.gravity = if (row.centered) Gravity.CENTER else Gravity.CENTER_VERTICAL
    binding.emptyBody.gravity = if (row.centered) Gravity.CENTER else Gravity.CENTER_VERTICAL
    val lp = binding.emptyBody.layoutParams as ViewGroup.MarginLayoutParams
    lp.topMargin = ((if (row.centered) 8 else 4) * density).toInt()
    binding.emptyBody.layoutParams = lp
}
