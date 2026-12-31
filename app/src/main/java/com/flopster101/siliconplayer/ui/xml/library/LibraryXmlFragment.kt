package com.flopster101.siliconplayer.ui.xml.library

import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.graphics.ColorUtils
import androidx.core.view.doOnLayout
import androidx.core.widget.ImageViewCompat
import androidx.core.view.children
import com.flopster101.siliconplayer.PlaylistSortMode
import com.flopster101.siliconplayer.PlaylistEntrySortMode
import com.flopster101.siliconplayer.sortStoredPlaylists
import com.flopster101.siliconplayer.sortPlaylistEntries
import com.flopster101.siliconplayer.resolveFolderPath
import com.flopster101.siliconplayer.readPlaylistCoverGenerationMode
import com.flopster101.siliconplayer.PlaylistCoverGenerationMode
import com.flopster101.siliconplayer.samePath
import com.flopster101.siliconplayer.normalizeSourceIdentity
import com.flopster101.siliconplayer.buildUpdatedPinnedHomeEntries
import com.flopster101.siliconplayer.favoritesAsStoredPlaylist
import com.flopster101.siliconplayer.PlaylistExportFormat
import com.flopster101.siliconplayer.suggestedPlaylistExportFileName
import com.flopster101.siliconplayer.platform.exportPlaylistToUri
import com.flopster101.siliconplayer.platform.sharePlaylist
import com.flopster101.siliconplayer.removeStoredPlaylistEntries
import com.flopster101.siliconplayer.removeStoredPlaylistEntry
import androidx.activity.result.contract.ActivityResultContracts
import com.flopster101.siliconplayer.appendStoredPlaylistEntries
import com.flopster101.siliconplayer.upsertFavoriteTrack
import com.flopster101.siliconplayer.updateFavoriteTrack
import com.flopster101.siliconplayer.upsertFavoriteTracks
import com.flopster101.siliconplayer.removeFavoriteTracks
import com.flopster101.siliconplayer.createPlaylistFolder
import com.flopster101.siliconplayer.renamePlaylistFolder
import com.flopster101.siliconplayer.renameStoredPlaylist
import com.flopster101.siliconplayer.togglePinPlaylistFolder
import com.flopster101.siliconplayer.setStoredPlaylistPinned
import com.flopster101.siliconplayer.deletePlaylistFolder
import com.flopster101.siliconplayer.removeStoredPlaylist
import com.flopster101.siliconplayer.moveStoredPlaylistEntry
import com.flopster101.siliconplayer.moveFavoriteTrack
import com.flopster101.siliconplayer.movePlaylistFolder
import com.flopster101.siliconplayer.movePlaylistToFolder
import com.flopster101.siliconplayer.moveStoredPlaylist
import com.flopster101.siliconplayer.duplicateStoredPlaylist
import com.flopster101.siliconplayer.getDescendantFolderIds
import com.flopster101.siliconplayer.updateStoredPlaylistEntry
import com.flopster101.siliconplayer.updateStoredPlaylistCover
import com.flopster101.siliconplayer.clearLibraryArtworkThumbnailCache
import com.flopster101.siliconplayer.platform.playlistCoversDirectory
import com.flopster101.siliconplayer.platform.rotatePlaylistCoverFile
import com.flopster101.siliconplayer.platform.saveNormalizedPlaylistCover
import com.flopster101.siliconplayer.ui.screens.ArtistContentMode
import com.flopster101.siliconplayer.ui.screens.PLAYLIST_COVER_TINT_PALETTE
import com.flopster101.siliconplayer.ui.xml.common.XmlAnimationScaleFragment
import com.flopster101.siliconplayer.ui.xml.dialogs.ColorPickerXmlDialog
import com.flopster101.siliconplayer.ui.xml.dialogs.PlaylistXmlDialogs
import com.flopster101.siliconplayer.ui.xml.dialogs.showFloatingConfirmDialog
import com.flopster101.siliconplayer.PlaylistMetadataRefresher
import com.flopster101.siliconplayer.platform.androidArtworkCacheSupport
import com.flopster101.siliconplayer.platform.DefaultTrackProbeSupport
import com.flopster101.siliconplayer.platform.parsePlaylistDocumentFromUri
import com.flopster101.siliconplayer.parsePlaylistDocument
import com.flopster101.siliconplayer.isSupportedPlaylistFile
import com.flopster101.siliconplayer.ui.xml.dialogs.FilePickerChoiceXmlSheet
import com.flopster101.siliconplayer.ui.xml.dialogs.StorageFilePickerXmlSheet
import com.flopster101.siliconplayer.ui.screens.formatPlaylistInfoDuration
import com.flopster101.siliconplayer.databinding.ItemLibraryEmptyStateBinding
import com.flopster101.siliconplayer.library.LibrarySyncState
import com.flopster101.siliconplayer.library.LibraryAlbumDetail
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.interpolator.view.animation.FastOutLinearInInterpolator
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import androidx.interpolator.view.animation.LinearOutSlowInInterpolator
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.color.MaterialColors
import androidx.viewpager2.widget.ViewPager2
import com.flopster101.siliconplayer.ui.xml.common.SiliconTypeface
import com.flopster101.siliconplayer.AppPreferenceKeys
import com.flopster101.siliconplayer.DecoderArtworkHint
import com.flopster101.siliconplayer.DomainStoreDirs
import com.flopster101.siliconplayer.FAVORITES_PLAYLIST_ID
import com.flopster101.siliconplayer.HomePinnedEntry
import com.flopster101.siliconplayer.PINNED_HOME_ENTRIES_LIMIT
import com.flopster101.siliconplayer.PlaylistFolder
import com.flopster101.siliconplayer.PlaylistLibraryState
import com.flopster101.siliconplayer.PlaylistTrackEntry
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.StoredPlaylist
import com.flopster101.siliconplayer.buildDecoderExtensionArtworkHintMap
import com.flopster101.siliconplayer.databinding.DialogPlaylistCoverBinding
import com.flopster101.siliconplayer.databinding.FragmentLibraryBinding
import com.flopster101.siliconplayer.effectiveTitle
import com.flopster101.siliconplayer.inferredDisplayTitleForName
import com.flopster101.siliconplayer.inferredPrimaryExtensionForName
import com.flopster101.siliconplayer.library.LibraryAlbum
import com.flopster101.siliconplayer.library.LibraryArtist
import com.flopster101.siliconplayer.library.LibraryCollections
import com.flopster101.siliconplayer.library.LibraryContract
import com.flopster101.siliconplayer.library.LibraryRepository
import com.flopster101.siliconplayer.library.LibraryTrackEntity
import com.flopster101.siliconplayer.placeholderArtworkDrawableResIdForFile
import com.flopster101.siliconplayer.platform.corePreferences
import com.flopster101.siliconplayer.readPinnedHomeEntries
import com.flopster101.siliconplayer.readPlaylistLibraryState
import com.flopster101.siliconplayer.recentArtworkThumbnailFile
import com.flopster101.siliconplayer.resolveDecoderArtworkHintForFileName
import com.flopster101.siliconplayer.ui.xml.common.SiliconPopupMenu
import com.flopster101.siliconplayer.ui.xml.dialogs.TrackInfoXmlDialog
import com.flopster101.siliconplayer.writePinnedHomeEntries
import com.flopster101.siliconplayer.writePlaylistLibraryState
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.tabs.TabLayoutMediator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID

internal class LibraryXmlFragment : XmlAnimationScaleFragment() {

    interface Callbacks {
        fun onNavigateBack() {}
        fun onSearchRequested() {}
        fun onRefreshRequested() {}
        fun onSettingsRequested() {}
        fun onCreatePlaylistRequested() {}
        fun isCurrentTrack(path: String, subtuneIndex: Int? = null): Boolean
        fun onPlayTrack(path: String, title: String?, artist: String?) {}
        fun onPlayQueue(playlist: StoredPlaylist, shuffle: Boolean, entryId: String? = null) {}
        fun isActivePlaylist(playlistId: String): Boolean = false
        fun currentTrackEntry(): PlaylistTrackEntry? = null
        fun onAddToPlaylist(path: String, title: String?, artist: String?)
        fun onToggleFavorite(path: String, title: String?, artist: String?)
        fun onToggleTrackPin(path: String, title: String?, isFolder: Boolean = false)
        fun onPlayWithTrack(path: String, title: String?) {}
        fun onExportTrack(path: String, title: String?) {}
        fun onOpenLocation(path: String) {}
        fun onPlaylistSelected(item: LibraryEntryUiItem) {}
        fun onAlbumSelected(item: LibraryEntryUiItem) {}
        fun onArtistSelected(item: LibraryEntryUiItem) {}
        fun onTrackSelected(item: LibraryEntryUiItem) {}
    }

    private sealed class DetailScreen {
        data object Favorites : DetailScreen()
        data class Playlist(val playlistId: String, val title: String) : DetailScreen()
        data class Album(val albumName: String, val displayTitle: String) : DetailScreen()
        data class Artist(val artistName: String) : DetailScreen()
    }

    private var _binding: FragmentLibraryBinding? = null
    private val binding get() = _binding!!

    var callbacks: Callbacks? = null
    private var bottomInsetPx: Int = 0
    private var fabMenuExpanded: Boolean = false
    private var fabMenuAnimator: AnimatorSet? = null
    private var pagerAdapter: LibraryTabsPagerAdapter? = null
    private var detailAdapter: LibraryCollectionAdapter? = null
    private var mediator: TabLayoutMediator? = null

    private var playlistState: PlaylistLibraryState = PlaylistLibraryState()
    private var collections: LibraryCollections = LibraryCollections.Empty
    private var allTracks: List<LibraryTrackEntity> = emptyList()
    private var sortMode: PlaylistSortMode = PlaylistSortMode.RecentlyUpdated
    private var trackSortMode: PlaylistEntrySortMode = PlaylistEntrySortMode.Custom
    private var albumsGridMode: Boolean = true
    private var isSearchActive: Boolean = false
    private var searchQuery: String = ""
    private var selectedPlaylistFolderId: String? = null
    private var activeDetail: DetailScreen? = null
    private var pendingPlaylistDetailId: String? = null
    private var isPlaylistEditMode: Boolean = false
    private var playlistsEditMode: Boolean = false
    private var draggingPlaylistId: String? = null
    private var artistContentMode: ArtistContentMode = ArtistContentMode.Albums
    private var artistAlbumsGridMode: Boolean = true
    private val selectedEntryIds = mutableSetOf<String>()
    private var detailTracks: List<LibraryTrackEntity> = emptyList()
    private var detailAlbum: LibraryAlbum? = null
    private var detailArtistAlbums: List<LibraryAlbum> = emptyList()
    private var albumOpenedFromArtist: DetailScreen.Artist? = null
    private var artistOpenedFromAlbum: DetailScreen.Album? = null
    private var artistDetailPagerAdapter: ArtistDetailTabsPagerAdapter? = null
    private var artistDetailMediator: TabLayoutMediator? = null
    private var artistTabCallback: androidx.viewpager2.widget.ViewPager2.OnPageChangeCallback? = null
    private var detailLoadJob: Job? = null
    private var refreshJob: Job? = null
    private var tabBuildJob: Job? = null
    private var hasLoadedOnce: Boolean = false
    private var needsRefreshOnOpen: Boolean = false
    private var lastScanUiRebuildMs: Long = 0L
    private var pagerWarmupStep: Int = 0
    private val pagerWarmupRunnable = object : Runnable {
        override fun run() {
            val b = _binding ?: return
            if (!isAdded || isHidden) return
            val next = pagerWarmupStep + 1
            if (next <= 3) {
                pagerWarmupStep = next
                b.libraryViewPager.offscreenPageLimit = next
                if (next < 3) {
                    b.root.postDelayed(this, 220L)
                }
            }
        }
    }
    private var tabDataRevision: Int = 0
    private val cachedPrefs by lazy {
        requireContext().applicationContext.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
    }
    private var coverDialog: AlertDialog? = null
    private var coverDialogBinding: DialogPlaylistCoverBinding? = null
    private var coverDialogPlaylist: StoredPlaylist? = null
    private var coverPreviewJob: Job? = null
    private var pendingCoverPlaylistId: String? = null
    private var updatingCoverSwitch: Boolean = false
    private var syncState = LibrarySyncState()
    private var coverMode = PlaylistCoverGenerationMode.AtLeastFour
    private data class LoadedLibrary(
        val playlists: PlaylistLibraryState,
        val collections: LibraryCollections,
        val hints: Map<String, DecoderArtworkHint>,
        val builtTabs: BuiltRootTabs? = null
    )
    private data class BuiltRootTabs(
        val playlistRows: List<LibraryListRow>,
        val albumRows: List<LibraryListRow>,
        val artistRows: List<LibraryListRow>,
        val trackRows: List<LibraryListRow>,
        val albumsGridMode: Boolean
    )
    private var extensionArtworkHints: Map<String, DecoderArtworkHint> = emptyMap()
    private val interpolator = FastOutSlowInInterpolator()
    private val enterFadeInterpolator = LinearOutSlowInInterpolator()
    private val exitFadeInterpolator = FastOutLinearInInterpolator()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentLibraryBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        SiliconTypeface.applyToolbarWeights(binding.libraryCollapsingToolbar)
        val prefs = cachedPrefs
        sortMode = PlaylistSortMode.fromStorage(prefs.getString(AppPreferenceKeys.LIBRARY_PLAYLIST_SORT_MODE, null))
        coverMode = readPlaylistCoverGenerationMode(prefs)

        binding.btnLibraryBack.setOnClickListener {
            if (!handleBack()) {
                callbacks?.onNavigateBack()
            }
        }
        binding.btnLibrarySearch.setOnClickListener {
            setSearchMode(true)
            callbacks?.onSearchRequested()
        }
        binding.etLibrarySearch.doAfterTextChanged { text ->
            searchQuery = text?.toString()?.trim().orEmpty()
            rebuildUi()
        }
        binding.btnLibraryRefresh.setOnClickListener {
            val ctx = context ?: return@setOnClickListener
            LibraryRepository.requestScan(ctx)
            refreshData()
            callbacks?.onRefreshRequested()
        }
        binding.btnLibrarySettings.setOnClickListener { callbacks?.onSettingsRequested() }
        binding.fabScrim.setOnClickListener { setFabMenuExpanded(false) }
        binding.fabNewPlaylist.setOnClickListener {
            setFabMenuExpanded(!fabMenuExpanded)
        }
        val importAction = View.OnClickListener {
            setFabMenuExpanded(false)
            showImportPlaylistPickerChoice()
        }
        binding.fabActionImport.setOnClickListener(importAction)
        binding.fabActionImportButton.setOnClickListener(importAction)
        val folderAction = View.OnClickListener {
            setFabMenuExpanded(false)
            PlaylistXmlDialogs.showNewFolder(
                context = requireContext(),
                existingTitles = playlistState.folders
                    .filter { it.parentFolderId == selectedPlaylistFolderId }
                    .map { it.title }
                    .toSet()
            ) { name -> createFolder(name) }
        }
        binding.fabActionFolder.setOnClickListener(folderAction)
        binding.fabActionFolderButton.setOnClickListener(folderAction)
        val createAction = View.OnClickListener {
            setFabMenuExpanded(false)
            PlaylistXmlDialogs.showNewPlaylist(
                context = requireContext(),
                existingTitles = playlistState.playlists.map { it.title }.toSet()
            ) { name -> createPlaylist(name) }
        }
        binding.fabActionCreate.setOnClickListener(createAction)
        binding.fabActionCreateButton.setOnClickListener(createAction)

        pagerAdapter = LibraryTabsPagerAdapter(
            artworkScope = viewLifecycleOwner.lifecycleScope,
            onItemClick = { item -> handleEntryClick(item) },
            onMoreClick = { item, anchor -> handleMoreClick(item, anchor) },
            onSortClick = { anchor -> showSortMenu(anchor) },
            onAlbumLayoutToggle = { isGrid ->
                if (albumsGridMode != isGrid) {
                    animateAlbumLayoutSwap(isGrid)
                }
            },
            onBreadcrumbClick = { targetFolderId ->
                selectedPlaylistFolderId = targetFolderId
                rebuildUi()
            },
            onPlaylistReorderClick = {
                playlistsEditMode = !playlistsEditMode
                draggingPlaylistId = null
                rebuildUi()
            },
            onPlaylistDragStep = { playlistId, offset ->
                val next = moveStoredPlaylist(
                    state = playlistState,
                    playlistId = playlistId,
                    offset = offset,
                    targetFolderId = selectedPlaylistFolderId
                )
                if (next !== playlistState) persistPlaylistState(next)
            },
            onPlaylistDragStateChange = { id ->
                draggingPlaylistId = id
                if (id == null) rebuildUi()
            }
        )
        binding.libraryViewPager.adapter = pagerAdapter
        binding.libraryViewPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                updateFabVisibility()
                updateScanBanner()
            }
        })
        mediator = TabLayoutMediator(binding.libraryTabs, binding.libraryViewPager, false) { tab, position ->
            tab.text = when (position) {
                0 -> "Playlists"
                1 -> "Albums"
                2 -> "Artists"
                else -> "Tracks"
            }
        }.also { it.attach() }
        binding.libraryTabs.doOnLayout {
            (binding.libraryTabs.getChildAt(0) as? ViewGroup)?.children?.forEach { tab ->
                (tab as? ViewGroup)?.children?.filterIsInstance<TextView>()?.forEach { text ->
                    SiliconTypeface.applyWeight(text, 500, "title-small", 500)
                }
            }
        }

        detailAdapter = LibraryCollectionAdapter(
            artworkScope = viewLifecycleOwner.lifecycleScope,
            onClick = { item -> handleEntryClick(item) },
            onMoreClick = { item, anchor -> handleMoreClick(item, anchor) },
            onSortClick = { anchor -> showTrackSortMenu(anchor) },
            onEmptyAction = { showAddTracksDialog() },
            heroCallbacks = object : PlaylistHeroCallbacks {
                override fun onHeroPlay() = playActivePlaylist(shuffle = false)
                override fun onHeroShuffle() = playActivePlaylist(shuffle = true)
                override fun onHeroMore(anchor: View) {
                    val detail = activeDetail
                    if (detail is DetailScreen.Album || detail is DetailScreen.Artist) {
                        val item = if (detail is DetailScreen.Album) {
                            LibraryEntryUiItem(detail.albumName, detail.displayTitle, kind = LibraryEntryKind.Album)
                        } else {
                            val artist = detail as DetailScreen.Artist
                            LibraryEntryUiItem(artist.artistName, artist.artistName, kind = LibraryEntryKind.Artist)
                        }
                        showCollectionMenu(item, anchor)
                    } else showPlaylistDetailHeaderMenu(anchor)
                }
                override fun onHeroAdd() {
                    showAddTracksDialog()
                }
                override fun onHeroEdit() {
                    isPlaylistEditMode = !isPlaylistEditMode
                    selectedEntryIds.clear()
                    rebuildUi()
                }
                override fun onHeroSort(anchor: View) = showTrackSortMenu(anchor)
                override fun onSelectAll() {
                    val entries = activePlaylistEntries()
                    if (selectedEntryIds.size == entries.size) selectedEntryIds.clear()
                    else selectedEntryIds.addAll(entries.map { it.id })
                    rebuildUi()
                }
                override fun onRemoveSelected() = confirmRemoveSelectedEntries()
            },
            onAlbumGroupClick = { rawName, displayName ->
                handleEntryClick(
                    LibraryEntryUiItem(
                        id = rawName,
                        title = displayName,
                        kind = LibraryEntryKind.Album
                    )
                )
            },
            onPlaylistReorderClick = {
                playlistsEditMode = !playlistsEditMode
                draggingPlaylistId = null
                rebuildUi()
            },
            onPlaylistDragStep = { playlistId, offset ->
                val next = moveStoredPlaylist(
                    state = playlistState,
                    playlistId = playlistId,
                    offset = offset,
                    targetFolderId = selectedPlaylistFolderId
                )
                if (next !== playlistState) persistPlaylistState(next)
            },
            onPlaylistDragStateChange = { id ->
                draggingPlaylistId = id
                if (id == null) rebuildUi()
            }
        )
        artistDetailPagerAdapter = ArtistDetailTabsPagerAdapter(
            artworkScope = viewLifecycleOwner.lifecycleScope,
            onItemClick = { item -> handleEntryClick(item) },
            onMoreClick = { item, anchor -> handleMoreClick(item, anchor) },
            onAlbumLayoutToggle = { isGrid ->
                if (artistAlbumsGridMode != isGrid) {
                    artistAlbumsGridMode = isGrid
                    rebuildUi()
                }
            },
            onAlbumGroupClick = { rawName, displayName ->
                handleEntryClick(
                    LibraryEntryUiItem(
                        id = rawName,
                        title = displayName,
                        kind = LibraryEntryKind.Album
                    )
                )
            }
        )
        binding.artistDetailViewPager.adapter = artistDetailPagerAdapter
        (binding.artistDetailViewPager.getChildAt(0) as? RecyclerView)?.itemAnimator = null
        artistTabCallback = object : androidx.viewpager2.widget.ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                val mode = if (position == 0) ArtistContentMode.Albums else ArtistContentMode.Tracks
                artistContentMode = mode
            }
        }.also { binding.artistDetailViewPager.registerOnPageChangeCallback(it) }
        artistDetailMediator = TabLayoutMediator(binding.artistDetailTabs, binding.artistDetailViewPager) { tab, position ->
            tab.text = ArtistContentMode.entries[position].label
        }.also { it.attach() }
        binding.artistDetailTabs.doOnLayout {
            (binding.artistDetailTabs.getChildAt(0) as? ViewGroup)?.children?.forEach { tab ->
                (tab as? ViewGroup)?.children?.filterIsInstance<TextView>()?.forEach { text ->
                    SiliconTypeface.applyWeight(text, 500, "title-small", 500)
                }
            }
        }
        binding.rvLibraryDetail.layoutManager = LinearLayoutManager(requireContext())
        binding.rvLibraryDetail.adapter = detailAdapter
        var detailDragDirty = false
        val detailTouchHelper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0
        ) {
            override fun isLongPressDragEnabled(): Boolean = false
            override fun getMovementFlags(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder): Int {
                val row = detailAdapter?.currentList?.getOrNull(viewHolder.bindingAdapterPosition)
                val detail = activeDetail
                val canDrag = isPlaylistEditMode &&
                    trackSortMode == PlaylistEntrySortMode.Custom &&
                    (detail is DetailScreen.Favorites || detail is DetailScreen.Playlist) &&
                    row is LibraryListRow.Entry &&
                    row.item.presentation == LibraryRowPresentation.PlaylistTrackRow
                return if (canDrag) makeMovementFlags(ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0) else 0
            }
            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                val fromPos = viewHolder.bindingAdapterPosition
                val toPos = target.bindingAdapterPosition
                if (fromPos < 0 || toPos < 0) return false
                val rows = detailAdapter?.currentList ?: return false
                val fromRow = rows.getOrNull(fromPos) as? LibraryListRow.Entry ?: return false
                val toRow = rows.getOrNull(toPos) as? LibraryListRow.Entry ?: return false
                if (fromRow.item.presentation != LibraryRowPresentation.PlaylistTrackRow ||
                    toRow.item.presentation != LibraryRowPresentation.PlaylistTrackRow
                ) return false
                val entries = activePlaylistEntries()
                val fromIndex = entries.indexOfFirst { it.id == fromRow.item.id }
                val toIndex = entries.indexOfFirst { it.id == toRow.item.id }
                if (fromIndex < 0 || toIndex < 0) return false
                moveEntryDuringDrag(fromIndex, toIndex)
                detailDragDirty = true
                return true
            }
            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) = Unit
            override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
                super.onSelectedChanged(viewHolder, actionState)
                if (actionState == ItemTouchHelper.ACTION_STATE_IDLE && detailDragDirty) {
                    detailDragDirty = false
                    persistPlaylistState(playlistState)
                }
            }
        })
        detailTouchHelper.attachToRecyclerView(binding.rvLibraryDetail)
        detailAdapter?.onStartDrag = { holder ->
            val detail = activeDetail
            if (isPlaylistEditMode &&
                trackSortMode == PlaylistEntrySortMode.Custom &&
                (detail is DetailScreen.Favorites || detail is DetailScreen.Playlist)
            ) {
                detailTouchHelper.startDrag(holder)
                true
            } else false
        }

        var initialScanEmission = true
        viewLifecycleOwner.lifecycleScope.launch {
            LibraryRepository.scanState.collectLatest { state ->
                if (_binding == null) return@collectLatest
                val wasInitial = initialScanEmission
                initialScanEmission = false
                syncState = state
                updateScanBanner()
                if (state.isScanning) {
                    binding.tvScanStatus.text = "Scanning library… · ${state.scannedFiles} files checked · ${state.indexedTracks} tracks indexed"
                    val now = android.os.SystemClock.uptimeMillis()
                    if (now - lastScanUiRebuildMs >= 500L) {
                        lastScanUiRebuildMs = now
                        rebuildUi()
                    }
                } else if (!wasInitial) {
                    refreshData()
                }
            }
        }

        applyBottomInset(bottomInsetPx)
        refreshData()
    }

    override fun onDestroyView() {
        _binding?.root?.removeCallbacks(pagerWarmupRunnable)
        pagerWarmupStep = 0
        coverPreviewJob?.cancel()
        coverPreviewJob = null
        coverDialog?.dismiss()
        coverDialog = null
        coverDialogBinding = null
        coverDialogPlaylist = null
        fabMenuAnimator?.cancel()
        fabMenuAnimator = null
        mediator?.detach()
        mediator = null
        artistDetailMediator?.detach()
        artistDetailMediator = null
        artistTabCallback?.let { _binding?.artistDetailViewPager?.unregisterOnPageChangeCallback(it) }
        artistTabCallback = null
        artistDetailPagerAdapter = null
        pagerAdapter = null
        detailAdapter = null
        _binding = null
        super.onDestroyView()
    }

    private fun setSearchMode(active: Boolean) {
        if (_binding == null || isSearchActive == active) return
        isSearchActive = active

        binding.ivLibraryBackIcon.animate().cancel()
        binding.ivLibraryBackIcon.animate()
            .alpha(0f)
            .setDuration(90L)
            .withEndAction {
                if (_binding == null) return@withEndAction
                binding.ivLibraryBackIcon.setImageResource(
                    if (active) R.drawable.ic_close else R.drawable.ic_arrow_back
                )
                binding.ivLibraryBackIcon.animate().alpha(1f).setDuration(140L).start()
            }
            .start()

        binding.btnLibrarySearch.isVisible = !active
        binding.librarySearchContainer.isVisible = active
        if (active) {
            binding.librarySearchContainer.alpha = 0f
            binding.librarySearchContainer.animate().alpha(1f).setDuration(200L).start()
        }

        val imm = context?.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        if (active) {
            binding.etLibrarySearch.requestFocus()
            binding.etLibrarySearch.post {
                imm?.showSoftInput(binding.etLibrarySearch, InputMethodManager.SHOW_IMPLICIT)
            }
        } else {
            imm?.hideSoftInputFromWindow(binding.etLibrarySearch.windowToken, 0)
            if (!binding.etLibrarySearch.text.isNullOrEmpty()) {
                binding.etLibrarySearch.setText("")
            }
            searchQuery = ""
        }
        rebuildUi()
    }

    fun resetSearchState() {
        if (_binding == null || !isSearchActive) return
        setSearchMode(false)
    }

    fun handleBack(): Boolean {
        if (fabMenuExpanded) {
            setFabMenuExpanded(false)
            return true
        }
        if (isSearchActive) {
            setSearchMode(false)
            return true
        }
        if (isPlaylistEditMode) {
            isPlaylistEditMode = false
            selectedEntryIds.clear()
            rebuildUi()
            return true
        }
        if (playlistsEditMode && activeDetail == null) {
            playlistsEditMode = false
            draggingPlaylistId = null
            rebuildUi()
            return true
        }
        if (activeDetail != null) {
            val fromArtist = albumOpenedFromArtist
            if (activeDetail is DetailScreen.Album && fromArtist != null) {
                albumOpenedFromArtist = null
                popBackToArtistDetail(fromArtist)
                return true
            }
            val fromAlbum = artistOpenedFromAlbum
            if (activeDetail is DetailScreen.Artist && fromAlbum != null) {
                artistOpenedFromAlbum = null
                popBackToAlbumDetail(fromAlbum)
                return true
            }
            detailLoadJob?.cancel()
            albumOpenedFromArtist = null
            artistOpenedFromAlbum = null
            exitDetailWithAnimation()
            return true
        }
        val currentFolderId = selectedPlaylistFolderId
        if (currentFolderId != null) {
            selectedPlaylistFolderId = playlistState.folders
                .firstOrNull { it.id == currentFolderId }
                ?.parentFolderId
            rebuildUi()
            return true
        }
        return false
    }

    private fun enterDetailWithAnimation(next: DetailScreen) {
        activeDetail = next
        selectedEntryIds.clear()
        isPlaylistEditMode = false
        trackSortMode = PlaylistEntrySortMode.Custom
        _binding?.libraryAppBar?.setExpanded(true, false)
        rebuildUi()
        val detailView = _binding?.libraryDetailContainer ?: return
        val w = detailView.width.takeIf { it > 0 }?.toFloat()
            ?: resources.displayMetrics.widthPixels.toFloat()
        detailView.animate().cancel()
        detailView.translationX = w
        detailView.alpha = 0f
        val set = android.animation.AnimatorSet()
        set.playTogether(
            ObjectAnimator.ofFloat(detailView, View.TRANSLATION_X, w, 0f).apply {
                duration = 280L
                interpolator = this@LibraryXmlFragment.interpolator
            },
            ObjectAnimator.ofFloat(detailView, View.ALPHA, 0f, 1f).apply {
                duration = 210L
                startDelay = 40L
                interpolator = enterFadeInterpolator
            }
        )
        set.start()
    }

    private fun fadeDetailInPlace(next: DetailScreen) {
        activeDetail = next
        selectedEntryIds.clear()
        isPlaylistEditMode = false
        _binding?.libraryAppBar?.setExpanded(true, false)
        rebuildUi()
        val detailView = _binding?.libraryDetailContainer ?: return
        detailView.animate().cancel()
        detailView.translationX = 0f
        detailView.alpha = 0f
        detailView.animate()
            .alpha(1f)
            .setDuration(210L)
            .setInterpolator(enterFadeInterpolator)
            .start()
    }

    private fun exitDetailWithAnimation() {
        val detailView = _binding?.libraryDetailContainer
        val pager = _binding?.libraryViewPager
        if (detailView == null || !detailView.isVisible) {
            activeDetail = null
            detailTracks = emptyList()
            rebuildUi()
            return
        }
        val w = detailView.width.takeIf { it > 0 }?.toFloat()
            ?: resources.displayMetrics.widthPixels.toFloat()
        detailView.animate().cancel()
        detailView.translationZ = 1f
        pager?.let { p ->
            p.animate().cancel()
            p.isVisible = true
            p.alpha = 0f
        }
        val set = android.animation.AnimatorSet()
        val anims = mutableListOf<android.animation.Animator>(
            ObjectAnimator.ofFloat(detailView, View.TRANSLATION_X, detailView.translationX, w).apply {
                duration = 280L
                interpolator = this@LibraryXmlFragment.interpolator
            },
            ObjectAnimator.ofFloat(detailView, View.ALPHA, detailView.alpha, 0f).apply {
                duration = 110L
                interpolator = exitFadeInterpolator
            }
        )
        if (pager != null) {
            anims += ObjectAnimator.ofFloat(pager, View.ALPHA, 0f, 1f).apply {
                duration = 210L
                startDelay = 40L
                interpolator = enterFadeInterpolator
            }
        }
        set.playTogether(anims)
        set.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) {
                if (_binding == null) return
                detailView.translationZ = 0f
                detailView.translationX = 0f
                detailView.alpha = 1f
                pager?.alpha = 1f
                activeDetail = null
                detailTracks = emptyList()
                rebuildUi()
            }
        })
        set.start()
    }

    fun onLibraryOpened() {
        val ctx = context ?: return
        if (refreshJob?.isActive != true && (!hasLoadedOnce || needsRefreshOnOpen)) {
            refreshData()
        }
        if (pagerWarmupStep < 3) {
            _binding?.root?.let { root ->
                root.removeCallbacks(pagerWarmupRunnable)
                root.postDelayed(pagerWarmupRunnable, 360L)
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            LibraryRepository.maybeStartAutoScan(ctx)
        }
    }

    fun refreshData() {
        needsRefreshOnOpen = false
        val ctx = context?.applicationContext ?: return
        val prefs = cachedPrefs
        val buildRootNow = !isSearchActive && activeDetail == null
        val qSnap = searchQuery.lowercase(Locale.ROOT)
        val folderSnap = selectedPlaylistFolderId
        val gridSnap = albumsGridMode
        val sortSnap = sortMode
        val editSnap = playlistsEditMode
        val dragSnap = draggingPlaylistId
        val coverSnap = coverMode
        val cb = callbacks
        refreshJob?.cancel()
        refreshJob = viewLifecycleOwner.lifecycleScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                val pState = runCatching { readPlaylistLibraryState(prefs) }.getOrDefault(PlaylistLibraryState())
                val cols = runCatching { LibraryRepository.collections(ctx) }.getOrDefault(LibraryCollections.Empty)
                val hints = runCatching { buildDecoderExtensionArtworkHintMap() }.getOrDefault(emptyMap())
                val built = if (buildRootNow) {
                    BuiltRootTabs(
                        playlistRows = buildPlaylistsRootRowsFrom(
                            pState, qSnap, folderSnap, sortSnap, editSnap, dragSnap, coverSnap, cb
                        ),
                        albumRows = buildAlbumRowsFrom(cols.albums, qSnap, gridSnap, hints),
                        artistRows = buildArtistRowsFrom(cols.artists, qSnap, hints),
                        trackRows = buildTrackRowsFrom(cols.tracks, qSnap, hints, cb),
                        albumsGridMode = gridSnap
                    )
                } else null
                LoadedLibrary(pState, cols, hints, built)
            }
            if (!isAdded || _binding == null) return@launch
            hasLoadedOnce = true
            playlistState = loaded.playlists
            collections = loaded.collections
            allTracks = loaded.collections.tracks
            extensionArtworkHints = loaded.hints
            val built = loaded.builtTabs
            if (built != null && !isSearchActive && activeDetail == null &&
                qSnap == searchQuery.lowercase(Locale.ROOT) &&
                folderSnap == selectedPlaylistFolderId &&
                gridSnap == albumsGridMode
            ) {
                applyRootChrome()
                tabDataRevision += 1
                pagerAdapter?.updateData(
                    built.playlistRows, built.albumRows, built.artistRows, built.trackRows,
                    built.albumsGridMode, bottomInsetPx, syncState, tabDataRevision
                )
            } else {
                rebuildUi()
            }
            if (pendingPlaylistDetailId != null) openPendingPlaylistDetail()
        }
    }

    fun openPlaylistDetail(playlistId: String) {
        pendingPlaylistDetailId = playlistId
        if (_binding == null) return
        if (isSearchActive) setSearchMode(false)
        if (playlistId == FAVORITES_PLAYLIST_ID ||
            playlistState.playlists.any { it.id == playlistId }
        ) {
            openPendingPlaylistDetail()
        } else if (refreshJob?.isActive != true) {
            refreshData()
        }
    }

    private fun openPendingPlaylistDetail() {
        val id = pendingPlaylistDetailId ?: return
        if (_binding == null) return
        if (id == FAVORITES_PLAYLIST_ID) {
            pendingPlaylistDetailId = null
            selectedPlaylistFolderId = null
            enterDetailWithAnimation(DetailScreen.Favorites)
            return
        }
        val playlist = playlistState.playlists.firstOrNull { it.id == id }
        pendingPlaylistDetailId = null
        if (playlist == null) return
        selectedPlaylistFolderId = null
        enterDetailWithAnimation(DetailScreen.Playlist(playlist.id, playlist.title))
    }

    fun applyBottomInset(bottomPx: Int) {
        bottomInsetPx = bottomPx
        if (_binding != null) {
            binding.fabMenuContainer.translationY = -bottomPx.toFloat()
            val density = resources.displayMetrics.density
            val sidePad = (16 * density).toInt()
            binding.rvLibraryDetail.setPadding(sidePad, (8 * density).toInt(), sidePad, bottomPx + (16 * density).toInt())
        }
        pagerAdapter?.updateBottomInset(bottomPx)
        artistDetailPagerAdapter?.updateBottomInset(bottomPx)
    }

    private fun updateScanBanner() {
        if (_binding == null) return
        binding.libraryScanBanner.isVisible = syncState.isScanning && !isSearchActive &&
            activeDetail == null && binding.libraryViewPager.currentItem != 0 &&
            when (binding.libraryViewPager.currentItem) {
                1 -> collections.albums.isNotEmpty()
                2 -> collections.artists.isNotEmpty()
                else -> allTracks.isNotEmpty()
            }
    }

    fun refreshPlayingRows() {
        if (_binding != null && !isHidden) {
            rebuildUi()
        } else {
            needsRefreshOnOpen = true
        }
    }

    private fun updateFabVisibility() {
        if (_binding == null) return
        if (isSearchActive || activeDetail != null) {
            setFabMenuExpanded(false, animate = false)
            binding.fabMenuContainer.isVisible = false
            return
        }
        val show = binding.libraryViewPager.currentItem == 0
        if (!show) setFabMenuExpanded(false, animate = false)
        binding.fabMenuContainer.isVisible = show
    }

    private fun setFabMenuExpanded(expanded: Boolean, animate: Boolean = true) {
        if (_binding == null) return
        if (fabMenuExpanded == expanded && animate) return
        fabMenuExpanded = expanded
        fabMenuAnimator?.cancel()
        val context = context ?: return
        val density = resources.displayMetrics.density
        val rows = listOf(
            Triple(binding.fabActionCreate, binding.fabActionCreateButton, 0L),
            Triple(binding.fabActionFolder, binding.fabActionFolderButton, 35L),
            Triple(binding.fabActionImport, binding.fabActionImportButton, 70L)
        )
        val primaryContainer = MaterialColors.getColor(
            binding.fabNewPlaylist,
            com.google.android.material.R.attr.colorPrimaryContainer
        )
        val onPrimaryContainer = MaterialColors.getColor(
            binding.fabNewPlaylist,
            com.google.android.material.R.attr.colorOnPrimaryContainer
        )
        val secondaryContainer = MaterialColors.getColor(
            binding.fabNewPlaylist,
            com.google.android.material.R.attr.colorSecondaryContainer
        )
        val onSecondaryContainer = MaterialColors.getColor(
            binding.fabNewPlaylist,
            com.google.android.material.R.attr.colorOnSecondaryContainer
        )
        binding.fabNewPlaylist.backgroundTintList =
            ColorStateList.valueOf(if (expanded) secondaryContainer else primaryContainer)
        binding.ivFabNewPlaylistIcon.imageTintList =
            ColorStateList.valueOf(if (expanded) onSecondaryContainer else onPrimaryContainer)
        binding.fabNewPlaylist.contentDescription = if (expanded) "Close" else "Add playlist"
        binding.fabScrim.isVisible = expanded

        if (!animate) {
            rows.forEach { (row, button, _) ->
                row.isVisible = expanded
                row.alpha = if (expanded) 1f else 0f
                row.translationY = 0f
                button.scaleX = 1f
                button.scaleY = 1f
            }
            binding.ivFabNewPlaylistIcon.rotation = if (expanded) 45f else 0f
            return
        }

        val set = AnimatorSet()
        val animators = mutableListOf<android.animation.Animator>()
        if (expanded) {
            rows.forEach { (row, button, delay) ->
                row.isVisible = true
                row.alpha = 0f
                row.translationY = 24f * density
                button.scaleX = 0.35f
                button.scaleY = 0.35f
                val duration = when (delay) {
                    0L -> 180L
                    35L -> 220L
                    else -> 260L
                }
                animators += ObjectAnimator.ofFloat(row, View.ALPHA, 0f, 1f).apply {
                    this.duration = duration
                    startDelay = delay
                }
                animators += ObjectAnimator.ofFloat(row, View.TRANSLATION_Y, 24f * density, 0f).apply {
                    this.duration = duration
                    startDelay = delay
                }
                animators += ObjectAnimator.ofFloat(button, View.SCALE_X, 0.35f, 1f).apply {
                    this.duration = duration
                    startDelay = delay
                }
                animators += ObjectAnimator.ofFloat(button, View.SCALE_Y, 0.35f, 1f).apply {
                    this.duration = duration
                    startDelay = delay
                }
            }
        } else {
            rows.forEach { (row, button, _) ->
                val duration = when (button.id) {
                    R.id.fabActionCreateButton -> 120L
                    R.id.fabActionFolderButton -> 100L
                    else -> 80L
                }
                animators += ObjectAnimator.ofFloat(row, View.ALPHA, row.alpha, 0f).apply {
                    this.duration = duration
                }
                animators += ObjectAnimator.ofFloat(row, View.TRANSLATION_Y, row.translationY, 24f * density).apply {
                    this.duration = duration
                }
                animators += ObjectAnimator.ofFloat(button, View.SCALE_X, button.scaleX, 0.35f).apply {
                    this.duration = duration
                }
                animators += ObjectAnimator.ofFloat(button, View.SCALE_Y, button.scaleY, 0.35f).apply {
                    this.duration = duration
                }
            }
        }
        animators += ObjectAnimator.ofFloat(
            binding.ivFabNewPlaylistIcon,
            View.ROTATION,
            binding.ivFabNewPlaylistIcon.rotation,
            if (expanded) 45f else 0f
        ).apply {
            duration = if (expanded) 180L else 120L
        }
        set.playTogether(animators)
        set.interpolator = FastOutSlowInInterpolator()
        set.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) {
                if (fabMenuAnimator !== set) return
                fabMenuAnimator = null
                if (_binding == null || fabMenuExpanded) return
                rows.forEach { (row, _, _) -> row.isVisible = false }
            }
        })
        fabMenuAnimator = set
        set.start()
    }

    private fun animateAlbumLayoutSwap(isGrid: Boolean) {
        albumsGridMode = isGrid
        rebuildUi()
    }

    private fun updateDetailLayoutManager() {
        val rv = _binding?.rvLibraryDetail ?: return
        val ctx = context ?: return
        if (rv.layoutManager !is LinearLayoutManager ||
            rv.layoutManager is GridLayoutManager
        ) {
            rv.layoutManager = LinearLayoutManager(ctx)
        }
    }

    private fun applyRootChrome() {
        binding.libraryCollapsingToolbar.title = "Library"
        binding.btnLibrarySearch.isVisible = true
        binding.btnLibraryRefresh.isVisible = true
        binding.btnLibrarySettings.isVisible = true
        binding.libraryTabs.isVisible = true
        binding.libraryTabsDivider.isVisible = true
        binding.libraryViewPager.isVisible = true
        binding.libraryDetailContainer.isVisible = false
        binding.rvLibraryDetail.isVisible = true
        binding.libraryArtistDetailContainer.isVisible = false
        updateFabVisibility()
    }

    private fun rebuildUi() {
        if (_binding == null) return
        updateScanBanner()

        if (isSearchActive) {
            tabBuildJob?.cancel()
            binding.libraryCollapsingToolbar.title = "Library"
            binding.btnLibrarySearch.isVisible = false
            binding.btnLibraryRefresh.isVisible = true
            binding.btnLibrarySettings.isVisible = true
            binding.libraryTabs.isVisible = false
            binding.libraryTabsDivider.isVisible = false
            binding.libraryViewPager.isVisible = false
            binding.libraryDetailContainer.isVisible = true
            binding.rvLibraryDetail.isVisible = true
            binding.libraryArtistDetailContainer.isVisible = false
            val q = searchQuery.lowercase(Locale.ROOT)
            val results = if (q.isBlank()) emptyList() else buildSearchResults(q).ifEmpty {
                listOf(LibraryListRow.Empty("search-empty", "No results", "Nothing matches \"$searchQuery\" in the indexed library."))
            }
            updateDetailLayoutManager()
            detailAdapter?.submitList(results)
            updateFabVisibility()
            return
        }

        val detail = activeDetail
        if (detail != null) {
            tabBuildJob?.cancel()
            val isPlaylistSurface = detail is DetailScreen.Favorites || detail is DetailScreen.Playlist
            val isArtist = detail is DetailScreen.Artist
            binding.libraryTabs.isVisible = false
            binding.libraryTabsDivider.isVisible = false
            binding.libraryViewPager.isVisible = false
            binding.libraryDetailContainer.isVisible = true
            binding.rvLibraryDetail.isVisible = !isArtist
            binding.libraryArtistDetailContainer.isVisible = isArtist
            binding.btnLibrarySearch.isVisible = false
            binding.btnLibraryRefresh.isVisible = false
            binding.btnLibrarySettings.isVisible = false
            binding.libraryCollapsingToolbar.title = if (isPlaylistSurface) "Playlists" else "Library"
            if (isArtist) {
                renderArtistDetail(detail)
            } else {
                updateDetailLayoutManager()
                detailAdapter?.submitList(buildDetailRows(detail))
            }
            updateFabVisibility()
            return
        }

        applyRootChrome()
        val pState = playlistState
        val cols = collections
        val tracks = allTracks
        val hints = extensionArtworkHints
        val q = searchQuery.lowercase(Locale.ROOT)
        val folderId = selectedPlaylistFolderId
        val sortSnap = sortMode
        val editSnap = playlistsEditMode
        val dragSnap = draggingPlaylistId
        val coverSnap = coverMode
        val gridSnap = albumsGridMode
        val insetSnap = bottomInsetPx
        val syncSnap = syncState
        val cb = callbacks
        tabBuildJob?.cancel()
        tabBuildJob = viewLifecycleOwner.lifecycleScope.launch {
            val built = withContext(Dispatchers.Default) {
                BuiltRootTabs(
                    playlistRows = buildPlaylistsRootRowsFrom(
                        pState, q, folderId, sortSnap, editSnap, dragSnap, coverSnap, cb
                    ),
                    albumRows = buildAlbumRowsFrom(cols.albums, q, gridSnap, hints),
                    artistRows = buildArtistRowsFrom(cols.artists, q, hints),
                    trackRows = buildTrackRowsFrom(tracks, q, hints, cb),
                    albumsGridMode = gridSnap
                )
            }
            if (!isAdded || _binding == null || isSearchActive || activeDetail != null) return@launch
            tabDataRevision += 1
            pagerAdapter?.updateData(
                built.playlistRows, built.albumRows, built.artistRows, built.trackRows,
                built.albumsGridMode, insetSnap, syncSnap, tabDataRevision
            )
        }
    }

    private fun buildSearchResults(query: String): List<LibraryListRow> = buildList {
        fun addSection(title: String, rows: List<LibraryListRow>) {
            if (rows.isEmpty()) return
            add(LibraryListRow.SearchSection("search:$title", title))
            addAll(rows)
        }
        addSection("Albums", buildAlbumRows(collections.albums, query, grid = false, showHeader = false, flat = true))
        addSection("Artists", buildArtistRows(collections.artists, query, flat = true))
        addSection("Tracks", buildTrackRows(allTracks, query, numbered = true))
    }

    private fun buildFolderBreadcrumbs(folderId: String): List<BreadcrumbSegment> =
        listOf(BreadcrumbSegment(null, "All Playlists")) +
            resolveFolderPath(playlistState.folders, folderId).map { BreadcrumbSegment(it.id, it.title) }

    private fun trackCountLabel(count: Int) = if (count == 0) "No tracks yet" else formatCount(count, "track", "tracks")

    private fun buildPlaylistsRootRowsFrom(
        pState: PlaylistLibraryState,
        query: String,
        folderId: String?,
        sortSnap: PlaylistSortMode,
        editSnap: Boolean,
        dragSnap: String?,
        coverSnap: PlaylistCoverGenerationMode,
        cb: Callbacks?
    ): List<LibraryListRow> {
        val rows = mutableListOf<LibraryListRow>()
        if (folderId != null) {
            rows.add(
                LibraryListRow.FolderBreadcrumb(
                    rowId = "breadcrumb:$folderId",
                    segments = listOf(BreadcrumbSegment(null, "All Playlists")) +
                        resolveFolderPath(pState.folders, folderId).map { BreadcrumbSegment(it.id, it.title) }
                )
            )
        } else if (query.isBlank() || "favorites".contains(query)) {
            val favCount = pState.favorites.size
            rows.add(
                LibraryListRow.Entry(
                    LibraryEntryUiItem(
                        id = FAVORITES_PLAYLIST_ID,
                        title = "Favorites",
                        subtitle = trackCountLabel(favCount),
                        kind = LibraryEntryKind.Favorites,
                        presentation = LibraryRowPresentation.PlaylistRow,
                        iconRes = R.drawable.ic_star_filled,
                        isPlaying = cb?.isActivePlaylist(FAVORITES_PLAYLIST_ID) == true,
                        cover = LibraryPlaylistCover(pState.favorites, coverSnap)
                    )
                )
            )
        }
        val childFolders = pState.folders
            .filter { it.parentFolderId == folderId }
            .filter { query.isBlank() || it.title.lowercase(Locale.ROOT).contains(query) }
            .sortedWith(compareByDescending<PlaylistFolder> { it.isPinned }.thenBy { it.title.lowercase(Locale.ROOT) })
        val scopedPlaylists = pState.playlists
            .filter { it.folderId == folderId }
            .filter { query.isBlank() || it.title.lowercase(Locale.ROOT).contains(query) }
        val childPlaylists = sortStoredPlaylists(scopedPlaylists.filter { it.isPinned }, sortSnap) +
            sortStoredPlaylists(scopedPlaylists.filterNot { it.isPinned }, sortSnap)
        if (childFolders.isEmpty() && childPlaylists.isEmpty()) {
            rows.add(LibraryListRow.Empty(
                "empty:playlists:${folderId ?: "root"}",
                if (folderId == null) "No playlists yet" else "Empty folder",
                if (folderId == null) "Playlists you create will show up here."
                else "Add playlists or subfolders here using the + button."
            ))
            return rows
        }
        val summaryParts = mutableListOf<String>()
        if (childFolders.isNotEmpty()) {
            summaryParts.add(formatCount(childFolders.size, "folder", "folders"))
        }
        if (childPlaylists.isNotEmpty() || childFolders.isEmpty()) {
            summaryParts.add(formatCount(childPlaylists.size, "playlist", "playlists"))
        }
        val showReorder = editSnap || (sortSnap == PlaylistSortMode.Custom && childPlaylists.size > 1)
        rows.add(
            LibraryListRow.SectionBar(
                rowId = "section:playlists:${folderId ?: "root"}",
                summaryText = summaryParts.joinToString(" • "),
                sortLabel = "Sort",
                showSort = true,
                showReorder = showReorder,
                reorderLabel = if (editSnap) "Done" else "Reorder",
                reorderIsDone = editSnap
            )
        )
        childFolders.forEach { folder ->
            val pCount = pState.playlists.count { it.folderId == folder.id }
            rows.add(
                LibraryListRow.Entry(
                    LibraryEntryUiItem(
                        id = folder.id,
                        title = folder.title,
                        subtitle = listOfNotNull(
                            pState.folders.count { it.parentFolderId == folder.id }.takeIf { it > 0 }?.let { formatCount(it, "folder", "folders") },
                            formatCount(pCount, "playlist", "playlists")
                        ).joinToString(" • "),
                        isPinned = folder.isPinned,
                        kind = LibraryEntryKind.Folder,
                        presentation = LibraryRowPresentation.PlaylistRow,
                        iconRes = R.drawable.ic_folder,
                        tintSecondaryContainer = true
                    )
                )
            )
        }
        childPlaylists.forEach { playlist ->
            rows.add(
                LibraryListRow.Entry(
                    LibraryEntryUiItem(
                        id = playlist.id,
                        title = playlist.title,
                        subtitle = trackCountLabel(playlist.entries.size),
                        isPinned = playlist.isPinned,
                        isPlaying = cb?.isActivePlaylist(playlist.id) == true,
                        kind = LibraryEntryKind.Playlist,
                        presentation = LibraryRowPresentation.PlaylistRow,
                        iconRes = resolveCommonPlaylistFormatIconRes(playlist.entries),
                        artworkPath = playlist.customArtworkUri,
                        cover = LibraryPlaylistCover(
                            playlist.entries,
                            coverSnap,
                            playlist.autoGenerateCover,
                            playlist.iconTintArgb
                        ),
                        showDragHandle = editSnap && sortSnap == PlaylistSortMode.Custom,
                        isDragged = dragSnap == playlist.id
                    )
                )
            )
        }
        return rows
    }

    private fun buildAlbumRowsFrom(
        albums: List<LibraryAlbum>,
        query: String,
        grid: Boolean,
        hints: Map<String, DecoderArtworkHint>,
        showHeader: Boolean = true,
        flat: Boolean = false
    ): List<LibraryListRow> {
        val filtered = albums.filter {
            query.isBlank() ||
                it.name.lowercase(Locale.ROOT).contains(query) ||
                it.artist.lowercase(Locale.ROOT).contains(query)
        }
        if (filtered.isEmpty()) return emptyList()
        val rows = ArrayList<LibraryListRow>(filtered.size + 1)
        if (showHeader) {
            rows.add(LibraryListRow.AlbumHeader(rowId = "header:albums", summaryText = "", isGridMode = grid))
        }
        val presentation = if (grid) LibraryRowPresentation.AlbumGridCard else LibraryRowPresentation.RoundedCard
        filtered.forEach { album ->
            val sub = buildString {
                if (album.artist.isNotBlank() && album.artist != LibraryContract.UNKNOWN_ARTIST) {
                    append(album.artist).append(" · ")
                }
                append(formatCount(album.trackCount, "track", "tracks"))
            }
            rows.add(
                LibraryListRow.Entry(
                    LibraryEntryUiItem(
                        id = album.rawName,
                        title = album.name,
                        subtitle = sub,
                        kind = LibraryEntryKind.Album,
                        presentation = presentation,
                        iconRes = album.artworkPath?.let { resolveLibraryTrackIconFrom(it, hints) } ?: R.drawable.ic_file_audio,
                        artworkPath = album.artworkPath,
                        flat = flat,
                        showMoreButton = false
                    )
                )
            )
        }
        return rows
    }

    private fun buildArtistRowsFrom(
        artists: List<LibraryArtist>,
        query: String,
        hints: Map<String, DecoderArtworkHint>,
        flat: Boolean = false
    ): List<LibraryListRow> {
        val filtered = artists.filter {
            query.isBlank() || it.name.lowercase(Locale.ROOT).contains(query)
        }
        if (filtered.isEmpty()) return emptyList()
        return filtered.map { artist ->
            val sub = "${formatCount(artist.albumCount, "album", "albums")} · ${formatCount(artist.trackCount, "track", "tracks")}"
            LibraryListRow.Entry(
                LibraryEntryUiItem(
                    id = artist.name,
                    title = artist.name,
                    subtitle = sub,
                    kind = LibraryEntryKind.Artist,
                    presentation = LibraryRowPresentation.RoundedCard,
                    iconRes = artist.artworkPath?.let { resolveLibraryTrackIconFrom(it, hints) } ?: R.drawable.ic_file_audio,
                    artworkPath = artist.artworkPath,
                    flat = flat,
                    showMoreButton = false
                )
            )
        }
    }

    private fun buildTrackRowsFrom(
        tracks: List<LibraryTrackEntity>,
        query: String,
        hints: Map<String, DecoderArtworkHint>,
        cb: Callbacks?,
        numbered: Boolean = false,
        showDividers: Boolean = false
    ): List<LibraryListRow> {
        val filtered = if (query.isBlank()) tracks else tracks.filter {
            it.title.lowercase(Locale.ROOT).contains(query) ||
                it.artist.lowercase(Locale.ROOT).contains(query) ||
                it.album.lowercase(Locale.ROOT).contains(query)
        }
        if (filtered.isEmpty()) return emptyList()
        return filtered.mapIndexed { index, track ->
            val durationStr = track.durationMs.takeIf { it > 0 }?.let { formatPlaylistInfoDuration(it / 1000.0) }
            val artistStr = track.artist.takeIf {
                it.isNotBlank() && !it.equals(LibraryContract.UNKNOWN_ARTIST, ignoreCase = true)
            }
            val sub = listOfNotNull(durationStr, artistStr).joinToString(" · ")
            val position = if (numbered) {
                if (track.trackNo > 0) track.trackNo else index + 1
            } else null
            LibraryListRow.Entry(
                LibraryEntryUiItem(
                    id = track.path,
                    title = track.title.ifBlank { track.path.substringAfterLast('/') },
                    subtitle = sub,
                    kind = LibraryEntryKind.Track,
                    presentation = LibraryRowPresentation.FlatTrackRow,
                    iconRes = resolveLibraryTrackIconFrom(track.path, hints),
                    sourcePath = track.path,
                    artworkPath = track.path.takeUnless { numbered },
                    trackNumber = position,
                    isPlaying = cb?.isCurrentTrack(track.path) == true,
                    artistName = track.artist,
                    showMoreButton = false,
                    showDivider = showDividers && index < filtered.lastIndex
                )
            )
        }
    }

    private fun resolveLibraryTrackIconFrom(path: String, hints: Map<String, DecoderArtworkHint>): Int {
        val hint = resolveDecoderArtworkHintForFileName(path.substringAfterLast('/'), hints)
        return when (hint) {
            DecoderArtworkHint.TrackedFile -> R.drawable.ic_file_tracked
            DecoderArtworkHint.GameFile -> R.drawable.ic_file_game
            null -> R.drawable.ic_file_audio
        }
    }

    private fun resolveCommonPlaylistFormatIconRes(entries: List<PlaylistTrackEntry>): Int {
        val exts = entries.mapNotNull { entry ->
            inferredPrimaryExtensionForName(File(entry.source).name)?.lowercase(Locale.ROOT)
        }.distinct()
        if (exts.size == 1) {
            return placeholderArtworkDrawableResIdForFile(File("dummy.${exts.first()}"), decoderName = null)
        }
        return R.drawable.ic_library_music
    }

    private fun buildAlbumRows(albums: List<LibraryAlbum>, query: String, grid: Boolean = albumsGridMode, showHeader: Boolean = true, flat: Boolean = false): List<LibraryListRow> =
        buildAlbumRowsFrom(albums, query, grid, extensionArtworkHints, showHeader, flat)

    private fun buildArtistRows(artists: List<LibraryArtist>, query: String, flat: Boolean = false): List<LibraryListRow> =
        buildArtistRowsFrom(artists, query, extensionArtworkHints, flat)

    private fun buildTrackRows(
        tracks: List<LibraryTrackEntity>,
        query: String,
        numbered: Boolean = false,
        showDividers: Boolean = false
    ): List<LibraryListRow> =
        buildTrackRowsFrom(tracks, query, extensionArtworkHints, callbacks, numbered, showDividers)

    private fun isKnownLibraryArtist(artist: String): Boolean =
        artist.isNotBlank() &&
            !artist.equals(LibraryContract.UNKNOWN_ARTIST, ignoreCase = true) &&
            !artist.equals(LibraryContract.VARIOUS_ARTISTS, ignoreCase = true)

    private fun resolveLibraryTrackIcon(path: String): Int =
        resolveLibraryTrackIconFrom(path, extensionArtworkHints)

    private fun activePlaylistEntries(): List<PlaylistTrackEntry> {
        val raw = when (val detail = activeDetail) {
            DetailScreen.Favorites -> playlistState.favorites
            is DetailScreen.Playlist -> playlistState.playlists.firstOrNull { it.id == detail.playlistId }?.entries.orEmpty()
            else -> emptyList()
        }
        return sortPlaylistEntries(raw, trackSortMode)
    }

    private fun buildDetailRows(detail: DetailScreen): List<LibraryListRow> {
        val ctx = context
        return when (detail) {
            DetailScreen.Favorites, is DetailScreen.Playlist -> {
                val playlist = (detail as? DetailScreen.Playlist)?.let { selected ->
                    playlistState.playlists.firstOrNull { it.id == selected.playlistId }
                        ?: return emptyList()
                }
                val entries = activePlaylistEntries()
                val favorites = detail is DetailScreen.Favorites
                buildList {
                    add(LibraryListRow.PlaylistHero(
                        rowId = "hero:${playlist?.id ?: FAVORITES_PLAYLIST_ID}",
                        title = playlist?.title ?: "Favorites",
                        subtitle = trackCountLabel(entries.size),
                        heroIconRes = if (favorites) R.drawable.ic_star_filled else resolveCommonPlaylistFormatIconRes(entries),
                        artworkPath = playlist?.customArtworkUri,
                        cover = LibraryPlaylistCover(
                            entries,
                            coverMode,
                            playlist?.autoGenerateCover ?: true,
                            playlist?.iconTintArgb
                        ),
                        isEditMode = isPlaylistEditMode,
                        selectedCount = selectedEntryIds.size,
                        entryCount = entries.size,
                        showAdd = true,
                        canPlay = entries.isNotEmpty()
                    ))
                    if (entries.isEmpty()) add(LibraryListRow.Empty(
                        "detail-empty", "Nothing here yet",
                        if (favorites) "Your favorites will show up here." else "This playlist has no tracks.",
                        plain = true,
                        actionLabel = "Add tracks"
                    ))
                    else entries.forEach { add(buildPlaylistTrackRow(it, ctx)) }
                }
            }
            is DetailScreen.Album -> buildList {
                val album = detailAlbum
                if (album != null) {
                    val subtitle = listOfNotNull(
                        album.artist.takeIf(::isKnownLibraryArtist),
                        album.year.takeIf { it > 0 }?.toString(),
                        trackCountLabel(album.trackCount),
                        album.durationMs.takeIf { it > 0 }?.let { formatPlaylistInfoDuration(it / 1000.0) }
                    ).joinToString(" · ")
                    add(LibraryListRow.PlaylistHero("album-hero:${album.rawName}", album.name, subtitle,
                        R.drawable.ic_file_audio, artworkPath = album.artworkPath, showAdd = false,
                        canPlay = detailTracks.isNotEmpty(), collectionHero = true))
                }
                addAll(buildTrackRows(detailTracks, "", numbered = true, showDividers = true))
            }
            is DetailScreen.Artist -> emptyList()
        }
    }

    private fun renderArtistDetail(detail: DetailScreen.Artist) {
        val fallbackArtist = collections.artists.firstOrNull { it.name == detail.artistName }
        val albumCount = if (detailArtistAlbums.isNotEmpty()) detailArtistAlbums.size else fallbackArtist?.albumCount ?: 0
        val trackCount = if (detailArtistAlbums.isNotEmpty()) detailArtistAlbums.sumOf { it.trackCount } else fallbackArtist?.trackCount ?: 0
        binding.tvArtistDetailName.text = detail.artistName
        SiliconTypeface.applyWeight(binding.tvArtistDetailName, 400, "title-large", 400)
        binding.tvArtistDetailSubtitle.text = "${formatCount(albumCount, "album", "albums")} · ${trackCountLabel(trackCount)}"
        SiliconTypeface.applyWeight(binding.tvArtistDetailSubtitle, 400)
        val desiredPage = artistContentMode.ordinal
        if (binding.artistDetailViewPager.currentItem != desiredPage) {
            binding.artistDetailViewPager.setCurrentItem(desiredPage, false)
        }
        val albumRows = buildList {
            if (detailArtistAlbums.isEmpty()) {
                add(LibraryListRow.Empty("artist-empty-albums", "No albums indexed for this artist.", "", plain = true))
            } else {
                detailArtistAlbums.sortedByDescending { it.year }.groupBy { it.year }.entries.forEachIndexed { groupIndex, (year, albums) ->
                    add(
                        LibraryListRow.AlbumGroupHeader(
                            rowId = "artist-year:$year",
                            title = if (year > 0) year.toString() else "Unknown year",
                            subtitle = formatCount(albums.size, "album", "albums"),
                            albumRawName = null,
                            topPaddingDp = if (groupIndex > 0) 12 else if (artistAlbumsGridMode) 0 else 4,
                            sidePaddingDp = if (artistAlbumsGridMode) 18 else 12
                        )
                    )
                    addAll(
                        buildAlbumRows(
                            albums,
                            "",
                            grid = artistAlbumsGridMode,
                            showHeader = false
                        )
                    )
                }
            }
        }
        val trackRows = buildList {
            if (detailTracks.isEmpty()) {
                add(LibraryListRow.Empty("artist-empty-tracks", "No tracks indexed for this artist.", "", plain = true))
            } else {
                detailTracks.groupBy { it.album }.entries.forEachIndexed { groupIndex, (groupKey, groupTracks) ->
                    val groupAlbum = detailArtistAlbums.firstOrNull { it.rawName == groupKey }
                        ?: collections.albums.firstOrNull { it.rawName == groupKey }
                    val groupName = groupKey.ifBlank { LibraryContract.UNKNOWN_ALBUM }
                    val groupYear = groupAlbum?.year ?: 0
                    val groupSubtitle = buildString {
                        if (groupYear > 0) append("$groupYear · ")
                        append(formatCount(groupTracks.size, "track", "tracks"))
                    }
                    add(
                        LibraryListRow.AlbumGroupHeader(
                            rowId = "artist-album:$groupKey",
                            title = groupName,
                            subtitle = groupSubtitle,
                            albumRawName = groupAlbum?.rawName,
                            topPaddingDp = if (groupIndex > 0) 12 else 4
                        )
                    )
                    addAll(buildTrackRows(groupTracks, "", numbered = false, showDividers = false))
                }
            }
        }
        artistDetailPagerAdapter?.updateData(albumRows, trackRows, artistAlbumsGridMode, bottomInsetPx)
    }

    private fun buildPlaylistTrackRow(entry: PlaylistTrackEntry, ctx: Context?): LibraryListRow.Entry {
        val durationPart = entry.durationSecondsOverride?.takeIf { it > 0 }?.let(::formatPlaylistInfoDuration) ?: "-:--"
        val artistPart = entry.artist?.takeIf { it.isNotBlank() } ?: "Unknown Artist"
        val albumPart = entry.album?.takeIf { it.isNotBlank() }
        val subtitle = listOfNotNull(durationPart, artistPart, albumPart).joinToString(" • ")
        val thumbPath = ctx?.let { c ->
            recentArtworkThumbnailFile(c, entry.artworkThumbnailCacheKey)?.absolutePath
        }
        return LibraryListRow.Entry(
            LibraryEntryUiItem(
                id = entry.id,
                title = entry.effectiveTitle,
                subtitle = subtitle,
                kind = LibraryEntryKind.Track,
                presentation = LibraryRowPresentation.PlaylistTrackRow,
                iconRes = placeholderArtworkDrawableResIdForFile(File(entry.source), decoderName = null),
                artworkPath = thumbPath ?: entry.source,
                sourcePath = entry.source,
                isPlaying = callbacks?.isCurrentTrack(entry.source, entry.subtuneIndex) == true,
                editMode = isPlaylistEditMode,
                isSelected = entry.id in selectedEntryIds,
                artistName = entry.artist,
                showMoreButton = true
            )
        )
    }

    private fun playActivePlaylist(shuffle: Boolean) {
        val detail = activeDetail
        val queue = when (detail) {
            is DetailScreen.Favorites -> favoritesAsStoredPlaylist(activePlaylistEntries())
            is DetailScreen.Playlist -> {
                val pl = playlistState.playlists.firstOrNull { it.id == detail.playlistId } ?: return
                pl.copy(entries = activePlaylistEntries())
            }
            is DetailScreen.Album -> StoredPlaylist(
                title = detail.displayTitle,
                entries = detailTracks.map { it.toPlaylistEntry() }
            )
            is DetailScreen.Artist -> StoredPlaylist(
                title = detail.artistName,
                entries = detailTracks.map { it.toPlaylistEntry() }
            )
            null -> {
                val tracks = if (isSearchActive) {
                    filterTracksForQuery(allTracks, searchQuery.lowercase(Locale.ROOT))
                } else {
                    allTracks
                }
                StoredPlaylist(
                    title = if (isSearchActive) searchQuery.ifBlank { "Search" } else "All tracks",
                    entries = tracks.map { it.toPlaylistEntry() }
                )
            }
        }
        if (queue.entries.isEmpty()) {
            Toast.makeText(requireContext(), "No tracks in playlist", Toast.LENGTH_SHORT).show()
            return
        }
        callbacks?.onPlayQueue(queue, shuffle)
    }

    private fun filterTracksForQuery(tracks: List<LibraryTrackEntity>, query: String): List<LibraryTrackEntity> {
        if (query.isBlank()) return tracks
        return tracks.filter {
            it.title.lowercase(Locale.ROOT).contains(query) ||
                it.artist.lowercase(Locale.ROOT).contains(query) ||
                it.album.lowercase(Locale.ROOT).contains(query)
        }
    }

    private fun playTrackItem(item: LibraryEntryUiItem) {
        val path = item.sourcePath ?: item.id
        val detail = activeDetail
        when (detail) {
            is DetailScreen.Favorites, is DetailScreen.Playlist -> {
                val entries = activePlaylistEntries()
                val entry = entries.firstOrNull { it.id == item.id }
                    ?: entries.firstOrNull { samePath(it.source, path) }
                    ?: return
                val queue = if (detail is DetailScreen.Favorites) {
                    favoritesAsStoredPlaylist(entries)
                } else {
                    val playlistId = (detail as DetailScreen.Playlist).playlistId
                    val pl = playlistState.playlists.firstOrNull { it.id == playlistId } ?: return
                    pl.copy(entries = entries)
                }
                callbacks?.onPlayQueue(queue, shuffle = false, entryId = entry.id)
            }
            is DetailScreen.Album -> {
                val tracks = detailTracks
                val index = tracks.indexOfFirst { samePath(it.path, path) }
                if (index < 0) {
                    callbacks?.onPlayTrack(path, item.title, item.artistName)
                    return
                }
                val queue = StoredPlaylist(
                    title = detail.displayTitle,
                    entries = tracks.map { it.toPlaylistEntry() }
                )
                callbacks?.onPlayQueue(queue, shuffle = false, entryId = queue.entries.getOrNull(index)?.id)
            }
            is DetailScreen.Artist -> {
                val tracks = detailTracks
                val index = tracks.indexOfFirst { samePath(it.path, path) }
                if (index < 0) {
                    callbacks?.onPlayTrack(path, item.title, item.artistName)
                    return
                }
                val queue = StoredPlaylist(
                    title = detail.artistName,
                    entries = tracks.map { it.toPlaylistEntry() }
                )
                callbacks?.onPlayQueue(queue, shuffle = false, entryId = queue.entries.getOrNull(index)?.id)
            }
            null -> {
                val query = if (isSearchActive) searchQuery.lowercase(Locale.ROOT) else ""
                val tracks = filterTracksForQuery(allTracks, query)
                val index = tracks.indexOfFirst { samePath(it.path, path) }
                if (index < 0) {
                    callbacks?.onPlayTrack(path, item.title, item.artistName)
                    return
                }
                val queue = StoredPlaylist(
                    title = if (isSearchActive) searchQuery.ifBlank { "Search" } else "All tracks",
                    entries = tracks.map { it.toPlaylistEntry() }
                )
                callbacks?.onPlayQueue(queue, shuffle = false, entryId = queue.entries.getOrNull(index)?.id)
            }
        }
    }

    private fun handleEntryClick(item: LibraryEntryUiItem) {
        if (isSearchActive && item.kind != LibraryEntryKind.Track) {
            setSearchMode(false)
        }
        when (item.kind) {
            LibraryEntryKind.Favorites -> {
                enterDetailWithAnimation(DetailScreen.Favorites)
                callbacks?.onPlaylistSelected(item)
            }
            LibraryEntryKind.Folder -> {
                selectedPlaylistFolderId = item.id
                rebuildUi()
                callbacks?.onPlaylistSelected(item)
            }
            LibraryEntryKind.Playlist -> {
                enterDetailWithAnimation(DetailScreen.Playlist(item.id, item.title))
                callbacks?.onPlaylistSelected(item)
            }
            LibraryEntryKind.Album -> {
                val ctx = context ?: return
                albumOpenedFromArtist = activeDetail as? DetailScreen.Artist
                artistOpenedFromAlbum = null
                val next = DetailScreen.Album(item.id, item.title)
                detailLoadJob?.cancel()
                detailAlbum = collections.albums.firstOrNull { it.rawName == item.id }
                    ?: detailArtistAlbums.firstOrNull { it.rawName == item.id }
                detailTracks = emptyList()
                enterDetailWithAnimation(next)
                detailLoadJob = viewLifecycleOwner.lifecycleScope.launch {
                    val loaded = LibraryRepository.albumDetail(ctx, item.id)
                    if (_binding == null || activeDetail != next) return@launch
                    detailAlbum = loaded?.album ?: detailAlbum
                    detailTracks = loaded?.tracks.orEmpty()
                    rebuildUi()
                }
                callbacks?.onAlbumSelected(item)
            }
            LibraryEntryKind.Artist -> {
                artistOpenedFromAlbum = null
                albumOpenedFromArtist = null
                openArtistDetail(item.id)
            }
            LibraryEntryKind.Track -> {
                if (item.editMode) {
                    if (!selectedEntryIds.add(item.id)) selectedEntryIds.remove(item.id)
                    rebuildUi()
                    return
                }
                playTrackItem(item)
                callbacks?.onTrackSelected(item)
            }
        }
    }

    private fun openArtistDetail(name: String, fadeInPlace: Boolean = false) {
        val ctx = context ?: return
        val next = DetailScreen.Artist(name)
        detailLoadJob?.cancel()
        detailTracks = emptyList()
        detailArtistAlbums = emptyList()
        if (fadeInPlace) fadeDetailInPlace(next) else enterDetailWithAnimation(next)
        loadArtistDetailData(ctx, next)
    }

    private fun popBackToArtistDetail(artist: DetailScreen.Artist) {
        openArtistDetail(artist.artistName, fadeInPlace = true)
    }

    private fun popBackToAlbumDetail(album: DetailScreen.Album) {
        val ctx = context ?: return
        detailLoadJob?.cancel()
        detailAlbum = collections.albums.firstOrNull { it.rawName == album.albumName }
            ?: detailArtistAlbums.firstOrNull { it.rawName == album.albumName }
        detailTracks = emptyList()
        fadeDetailInPlace(album)
        detailLoadJob = viewLifecycleOwner.lifecycleScope.launch {
            val loaded = LibraryRepository.albumDetail(ctx, album.albumName)
            if (_binding == null || activeDetail != album) return@launch
            detailAlbum = loaded?.album ?: detailAlbum
            detailTracks = loaded?.tracks.orEmpty()
            rebuildUi()
        }
    }

    private fun loadArtistDetailData(ctx: Context, next: DetailScreen.Artist) {
        detailLoadJob = viewLifecycleOwner.lifecycleScope.launch {
            val tracks = LibraryRepository.artistTracks(ctx, next.artistName)
            val albums = LibraryRepository.artistAlbums(ctx, next.artistName)
            if (_binding == null || activeDetail != next) return@launch
            detailTracks = tracks
            detailArtistAlbums = albums
            rebuildUi()
        }
    }

    private fun handleMoreClick(item: LibraryEntryUiItem, anchor: View) {
        when (item.kind) {
            LibraryEntryKind.Favorites -> {
                val favorites = favoritesAsStoredPlaylist(playlistState.favorites)
                SiliconPopupMenu.show(anchor, listOf(
                    SiliconPopupMenu.Entry.Action(
                        if (isPlaylistPinnedToHome(FAVORITES_PLAYLIST_ID)) "Unpin from home" else "Pin to home",
                        iconRes = R.drawable.ic_push_pin
                    ) {
                        pinPlaylistToHome(FAVORITES_PLAYLIST_ID, "Favorites")
                    },
                    SiliconPopupMenu.Entry.Action("Duplicate", iconRes = R.drawable.ic_content_copy) {
                        val defaultTitle = uniqueTitle("Favorites (Copy)", playlistState.playlists.map { it.title })
                        PlaylistXmlDialogs.showNewPlaylist(
                            context = requireContext(),
                            existingTitles = playlistState.playlists.map { it.title }.toSet(),
                            dialogTitle = "Duplicate playlist",
                            confirmText = "Duplicate",
                            initialTitle = defaultTitle
                        ) { newTitle ->
                            val copy = StoredPlaylist(title = newTitle, entries = favorites.entries)
                            persistPlaylistState(playlistState.copy(playlists = playlistState.playlists + copy))
                            enterDetailWithAnimation(DetailScreen.Playlist(copy.id, copy.title))
                        }
                    },
                    SiliconPopupMenu.Entry.Action("Export to file\u2026", iconRes = R.drawable.ic_save) {
                        showPlaylistExport(favorites)
                    },
                    SiliconPopupMenu.Entry.Action("Export audio", iconRes = R.drawable.ic_file_download, enabled = false) {},
                    SiliconPopupMenu.Entry.Action("Share playlist\u2026", iconRes = R.drawable.ic_share) {
                        sharePlaylist(requireContext(), favorites)
                    },
                    SiliconPopupMenu.Entry.Action("Refresh metadata", iconRes = R.drawable.ic_refresh) {
                        refreshPlaylistMetadata(FAVORITES_PLAYLIST_ID)
                    }
                ))
            }
            LibraryEntryKind.Folder -> {
                val folder = playlistState.folders.firstOrNull { it.id == item.id }
                SiliconPopupMenu.show(
                    anchor,
                    listOf(
                        SiliconPopupMenu.Entry.Action(
                            label = if (folder?.isPinned == true) "Unpin from top" else "Pin to top",
                            iconRes = R.drawable.ic_push_pin
                        ) { togglePinFolder(item.id) },
                        SiliconPopupMenu.Entry.Action("Rename", iconRes = R.drawable.ic_edit) {
                            showRenameDialog(item)
                        },
                        SiliconPopupMenu.Entry.Action("Move to folder\u2026", iconRes = R.drawable.ic_folder) {
                            val disallowed = getDescendantFolderIds(playlistState.folders, item.id) + item.id
                            PlaylistXmlDialogs.showMoveToFolder(
                                context = requireContext(),
                                itemTitle = item.title,
                                currentFolderId = folder?.parentFolderId,
                                allFolders = playlistState.folders,
                                disallowedFolderIds = disallowed
                            ) { target ->
                                persistPlaylistState(movePlaylistFolder(playlistState, item.id, target))
                            }
                        },
                        SiliconPopupMenu.Entry.Divider,
                        SiliconPopupMenu.Entry.Action("Delete", iconRes = R.drawable.ic_delete, destructive = true) {
                            confirmDeleteItem(item)
                        }
                    )
                )
            }
            LibraryEntryKind.Playlist -> {
                val pl = playlistState.playlists.firstOrNull { it.id == item.id }
                val actions = buildList {
                    add(SiliconPopupMenu.Entry.Action("Change cover\u2026", iconRes = R.drawable.ic_palette) {
                        pl?.let(::showPlaylistCoverDialog)
                    })
                    add(SiliconPopupMenu.Entry.Action(
                        label = if (pl?.isPinned == true) "Unpin from top" else "Pin to top",
                        iconRes = R.drawable.ic_push_pin
                    ) { togglePinPlaylist(item.id) })
                    add(SiliconPopupMenu.Entry.Action(
                        if (isPlaylistPinnedToHome(item.id)) "Unpin from home" else "Pin to home",
                        iconRes = R.drawable.ic_push_pin
                    ) {
                        pinPlaylistToHome(item.id, item.title)
                    })
                    add(SiliconPopupMenu.Entry.Action("Rename", iconRes = R.drawable.ic_edit) {
                        showRenameDialog(item)
                    })
                    add(SiliconPopupMenu.Entry.Action("Duplicate", iconRes = R.drawable.ic_content_copy) {
                        duplicatePlaylist(item.id)
                    })
                    add(SiliconPopupMenu.Entry.Action("Export to file\u2026", iconRes = R.drawable.ic_save) {
                        pl?.let(::showPlaylistExport)
                    })
                    add(SiliconPopupMenu.Entry.Action("Export audio", iconRes = R.drawable.ic_file_download, enabled = false) {})
                    add(SiliconPopupMenu.Entry.Action("Share playlist\u2026", iconRes = R.drawable.ic_share) {
                        sharePlaylistText(item.title, pl?.entries.orEmpty())
                    })
                    add(SiliconPopupMenu.Entry.Action("Refresh metadata", iconRes = R.drawable.ic_refresh) {
                        refreshPlaylistMetadata(item.id)
                    })
                    add(SiliconPopupMenu.Entry.Action("Move to folder\u2026", iconRes = R.drawable.ic_folder) {
                        PlaylistXmlDialogs.showMoveToFolder(
                            context = requireContext(),
                            itemTitle = item.title,
                            currentFolderId = pl?.folderId,
                            allFolders = playlistState.folders
                        ) { target ->
                            persistPlaylistState(movePlaylistToFolder(playlistState, item.id, target))
                        }
                    })
                    if (sortMode == PlaylistSortMode.Custom && pl != null) {
                        val scoped = playlistState.playlists.filter {
                            it.folderId == pl.folderId && it.isPinned == pl.isPinned
                        }
                        val index = scoped.indexOfFirst { it.id == pl.id }
                        add(SiliconPopupMenu.Entry.Action(
                            label = "Move up",
                            iconRes = R.drawable.ic_arrow_upward,
                            enabled = index > 0
                        ) { persistPlaylistState(moveStoredPlaylist(playlistState, pl.id, -1)) })
                        add(SiliconPopupMenu.Entry.Action(
                            label = "Move down",
                            iconRes = R.drawable.ic_arrow_downward,
                            enabled = index >= 0 && index < scoped.lastIndex
                        ) { persistPlaylistState(moveStoredPlaylist(playlistState, pl.id, 1)) })
                    }
                    add(SiliconPopupMenu.Entry.Divider)
                    add(SiliconPopupMenu.Entry.Action("Delete", iconRes = R.drawable.ic_delete, destructive = true) {
                        confirmDeleteItem(item)
                    })
                }
                SiliconPopupMenu.show(anchor, actions)
            }
            LibraryEntryKind.Track -> if (item.presentation == LibraryRowPresentation.PlaylistTrackRow) {
                showPlaylistTrackMenu(item, anchor)
            } else showLibraryTrackMenu(item, anchor)
            LibraryEntryKind.Album, LibraryEntryKind.Artist -> showCollectionMenu(item, anchor)
        }
    }

    private fun LibraryTrackEntity.toPlaylistEntry() = PlaylistTrackEntry(
        source = path, title = title.ifBlank { path.substringAfterLast('/') },
        artist = artist, album = album, durationSecondsOverride = durationMs.takeIf { it > 0 }?.div(1000.0)
    )

    private fun showLibraryTrackMenu(item: LibraryEntryUiItem, anchor: View) {
        val path = item.sourcePath ?: item.id
        val favorite = playlistState.favorites.any { samePath(it.source, path) }
        val ctx = requireContext()
        val configDir = DomainStoreDirs.configDir ?: ctx.filesDir
        val pinned = readPinnedHomeEntries(configDir, maxItems = PINNED_HOME_ENTRIES_LIMIT)
            .any { samePath(it.path, path) }
        SiliconPopupMenu.show(anchor, listOf(
            SiliconPopupMenu.Entry.Action(if (favorite) "Remove from favorites" else "Add to favorites",
                iconRes = R.drawable.ic_star_filled) {
                callbacks?.onToggleFavorite(path, item.title, item.artistName)
            },
            SiliconPopupMenu.Entry.Action(if (pinned) "Unpin from home" else "Pin to home",
                iconRes = R.drawable.ic_push_pin) { callbacks?.onToggleTrackPin(path, item.title) },
            SiliconPopupMenu.Entry.Action("Add to playlist…", iconRes = R.drawable.ic_playlist_add) {
                callbacks?.onAddToPlaylist(path, item.title, item.artistName)
            }
        ))
    }

    private fun showCollectionMenu(item: LibraryEntryUiItem, anchor: View) {
        val ctx = requireContext()
        val noun = if (item.kind == LibraryEntryKind.Album) "album" else "artist"
        val isAlbumDetailHero = item.kind == LibraryEntryKind.Album && activeDetail is DetailScreen.Album
        fun withTracks(action: (List<PlaylistTrackEntry>) -> Unit) {
            viewLifecycleOwner.lifecycleScope.launch {
                val tracks = if (item.kind == LibraryEntryKind.Album) LibraryRepository.albumTracks(ctx, item.id)
                    else LibraryRepository.artistTracks(ctx, item.id)
                if (_binding != null) action(tracks.map { it.toPlaylistEntry() })
            }
        }
        val actions = if (isAlbumDetailHero) {
            val album = detailAlbum ?: collections.albums.firstOrNull { it.rawName == item.id }
            val artist = album?.artist.orEmpty()
            val artistKnown = isKnownLibraryArtist(artist)
            val tracks = detailTracks
            val favKeys = playlistState.favorites.mapNotNull { normalizeSourceIdentity(it.source) }.toSet()
            val trackKeys = tracks.mapNotNull { normalizeSourceIdentity(it.path) }
            val isFavorite = trackKeys.isNotEmpty() && trackKeys.all { it in favKeys }
            val configDir = DomainStoreDirs.configDir ?: ctx.filesDir
            val currentPins = readPinnedHomeEntries(configDir, maxItems = PINNED_HOME_ENTRIES_LIMIT)
            val pinnedFolderKeys = currentPins.filter { it.isFolder }
                .mapNotNull { normalizeSourceIdentity(it.path) }.toSet()
            val folderPins = tracks.map { it.path.substringBeforeLast('/') }.distinct().map { folder ->
                HomePinnedEntry(path = folder, isFolder = true, title = folder.substringAfterLast('/'))
            }
            val isPinned = folderPins.isNotEmpty() && folderPins.all { pin ->
                val key = normalizeSourceIdentity(pin.path)
                key != null && key in pinnedFolderKeys
            }
            listOf(
                SiliconPopupMenu.Entry.Action(
                    "Go to artist",
                    iconRes = R.drawable.ic_library_music,
                    enabled = artistKnown
                ) {
                    artistOpenedFromAlbum = activeDetail as? DetailScreen.Album
                    albumOpenedFromArtist = null
                    openArtistDetail(artist)
                },
                SiliconPopupMenu.Entry.Action(
                    if (isFavorite) "Remove album from favorites" else "Add album to favorites",
                    iconRes = if (isFavorite) R.drawable.ic_star_filled else R.drawable.ic_star_outline
                ) {
                    val next = if (isFavorite) {
                        val removeIds = playlistState.favorites.filter { fav ->
                            val key = normalizeSourceIdentity(fav.source)
                            key != null && key in trackKeys
                        }.map { it.id }.toSet()
                        removeFavoriteTracks(playlistState, removeIds)
                    } else {
                        upsertFavoriteTracks(playlistState, tracks.map { it.toPlaylistEntry() })
                    }
                    persistPlaylistState(next)
                },
                SiliconPopupMenu.Entry.Action(
                    if (isPinned) "Unpin album from home" else "Pin album to home",
                    iconRes = R.drawable.ic_push_pin
                ) {
                    if (isPinned) {
                        val removeKeys = folderPins.mapNotNull { normalizeSourceIdentity(it.path) }.toSet()
                        writePinnedHomeEntries(
                            configDir,
                            currentPins.filterNot { normalizeSourceIdentity(it.path) in removeKeys },
                            maxItems = PINNED_HOME_ENTRIES_LIMIT
                        )
                    } else {
                        pinHomeEntries(folderPins)
                    }
                },
                SiliconPopupMenu.Entry.Action("Add album to playlist…", iconRes = R.drawable.ic_playlist_add) {
                    showPlaylistDestinationDialog(tracks.map { it.toPlaylistEntry() })
                }
            )
        } else {
            listOf(
                SiliconPopupMenu.Entry.Action("Add $noun to favorites", iconRes = R.drawable.ic_star_outline) {
                    withTracks { persistPlaylistState(upsertFavoriteTracks(playlistState, it)) }
                },
                SiliconPopupMenu.Entry.Action("Pin $noun to home", iconRes = R.drawable.ic_push_pin) {
                    withTracks { entries ->
                        val folders = entries.mapNotNull { File(it.source).parentFile?.takeIf(File::isDirectory) }.distinct()
                        pinHomeEntries(folders.map { HomePinnedEntry(path = it.absolutePath, isFolder = true,
                            title = if (noun == "album") item.title else it.name) })
                    }
                },
                SiliconPopupMenu.Entry.Action("Add to playlist…", iconRes = R.drawable.ic_playlist_add) {
                    withTracks { showPlaylistDestinationDialog(it) }
                }
            )
        }
        SiliconPopupMenu.show(anchor, actions)
    }

    private fun showPlaylistDestinationDialog(entries: List<PlaylistTrackEntry>) {
        if (entries.isEmpty()) return
        val ctx = requireContext()
        var sheetHandle: com.flopster101.siliconplayer.ui.xml.dialogs.AddToPlaylistSheetHandle? = null
        val pendingSources = entries.map { it.source }.toSet()
        sheetHandle = PlaylistXmlDialogs.showAddToPlaylistSheet(
            context = ctx,
            playlists = playlistState.playlists,
            favorites = playlistState.favorites,
            pendingSources = pendingSources,
            onConfirm = { playlistId, newTitle ->
                val next = when {
                    playlistId == FAVORITES_PLAYLIST_ID -> {
                        Toast.makeText(
                            ctx,
                            if (entries.size == 1) "Added to favorites" else "Added ${entries.size} tracks to favorites",
                            Toast.LENGTH_SHORT
                        ).show()
                        upsertFavoriteTracks(playlistState, entries)
                    }
                    playlistId != null -> {
                        val targetName = playlistState.playlists.firstOrNull { it.id == playlistId }?.title ?: "playlist"
                        Toast.makeText(ctx, "Added to $targetName", Toast.LENGTH_SHORT).show()
                        appendStoredPlaylistEntries(playlistState, playlistId, entries)
                    }
                    else -> {
                        val created = StoredPlaylist(
                            title = newTitle,
                            entries = entries,
                            folderId = selectedPlaylistFolderId
                        )
                        Toast.makeText(ctx, "Added to \"$newTitle\"", Toast.LENGTH_SHORT).show()
                        playlistState.copy(playlists = playlistState.playlists + created)
                    }
                }
                persistPlaylistState(next)
                sheetHandle?.update(next.playlists, next.favorites)
            },
            onRemoveFromPlaylist = { playlistId ->
                val single = entries.singleOrNull() ?: return@showAddToPlaylistSheet
                val next = if (playlistId == FAVORITES_PLAYLIST_ID) {
                    val ids = playlistState.favorites.filter { samePath(it.source, single.source) }.map { it.id }.toSet()
                    if (ids.isEmpty()) return@showAddToPlaylistSheet
                    Toast.makeText(ctx, "Removed from favorites", Toast.LENGTH_SHORT).show()
                    removeFavoriteTracks(playlistState, ids)
                } else {
                    val target = playlistState.playlists.firstOrNull { it.id == playlistId } ?: return@showAddToPlaylistSheet
                    val matchId = target.entries.firstOrNull { samePath(it.source, single.source) }?.id
                        ?: return@showAddToPlaylistSheet
                    Toast.makeText(ctx, "Removed from ${target.title}", Toast.LENGTH_SHORT).show()
                    removeStoredPlaylistEntry(playlistState, playlistId, matchId)
                }
                persistPlaylistState(next)
                sheetHandle?.update(next.playlists, next.favorites)
            }
        )
    }

    private fun showAddTracksDialog() {
        val detail = activeDetail
        val isFavorites = detail is DetailScreen.Favorites
        val playlist = detail as? DetailScreen.Playlist
        if (!isFavorites && playlist == null) return
        val title = if (isFavorites) "Favorites" else playlist?.title ?: "Playlist"
        val ctx = requireContext()
        LibraryAddTracksXmlDialogs.showSourceChooser(
            context = ctx,
            playlistTitle = title,
            currentTrack = callbacks?.currentTrackEntry(),
            onLibrary = {
                LibraryAddTracksXmlDialogs.showLibraryPicker(ctx, allTracks) { tracks ->
                    appendEntriesToActivePlaylist(tracks.map { it.toPlaylistEntry() })
                }
            },
            onStorage = {
                LibraryAddTracksXmlDialogs.showStoragePicker(ctx) { files ->
                    val entries = files.map { file ->
                        PlaylistTrackEntry(
                            source = file.absolutePath,
                            title = inferredDisplayTitleForName(file.name),
                            addedAtMs = System.currentTimeMillis()
                        )
                    }
                    appendEntriesToActivePlaylist(entries)
                }
            },
            onNetwork = {
                LibraryAddTracksXmlDialogs.showNetworkPicker(ctx) { entries ->
                    appendEntriesToActivePlaylist(entries)
                }
            },
            onDirectUrl = {
                LibraryAddTracksXmlDialogs.showDirectUrlEditor(ctx) { url, title, artist ->
                    val entryTitle = title ?: url.substringAfterLast('/').substringBefore('?').ifBlank { "Network Stream" }
                    appendEntriesToActivePlaylist(listOf(
                        PlaylistTrackEntry(
                            source = url,
                            title = entryTitle,
                            artist = artist,
                            addedAtMs = System.currentTimeMillis()
                        )
                    ))
                }
            },
            onAddCurrentTrack = {
                callbacks?.currentTrackEntry()?.let { entry ->
                    appendEntriesToActivePlaylist(listOf(entry.copy(id = UUID.randomUUID().toString(), addedAtMs = System.currentTimeMillis())))
                }
            }
        )
    }

    private fun appendEntriesToActivePlaylist(entries: List<PlaylistTrackEntry>) {
        if (entries.isEmpty()) return
        val normalized = entries.map {
            it.copy(id = UUID.randomUUID().toString(), addedAtMs = System.currentTimeMillis())
        }
        val detail = activeDetail
        when (detail) {
            DetailScreen.Favorites -> {
                persistPlaylistState(upsertFavoriteTracks(playlistState, normalized))
                val message = if (normalized.size == 1) "Added track to favorites" else "Added ${normalized.size} tracks to favorites"
                Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
            }
            is DetailScreen.Playlist -> {
                persistPlaylistState(appendStoredPlaylistEntries(playlistState, detail.playlistId, normalized))
                val message = if (normalized.size == 1) "Added track to playlist" else "Added ${normalized.size} tracks to playlist"
                Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
            }
            else -> Unit
        }
    }


    private fun refreshPlaylistMetadata(playlistId: String) {
        val ctx = context ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            val isFavorites = playlistId == FAVORITES_PLAYLIST_ID
            val entries = if (isFavorites) {
                playlistState.favorites
            } else {
                playlistState.playlists.firstOrNull { it.id == playlistId }?.entries.orEmpty()
            }
            if (entries.isEmpty()) {
                Toast.makeText(ctx, "No tracks to refresh", Toast.LENGTH_SHORT).show()
                return@launch
            }
            Toast.makeText(ctx, "Refreshing metadata…", Toast.LENGTH_SHORT).show()
            val cache = androidArtworkCacheSupport(ctx)
            var state = playlistState
            var succeeded = 0
            for (entry in entries) {
                val probed = withContext(Dispatchers.IO) {
                    runCatching {
                        PlaylistMetadataRefresher.probeTrack(
                            cacheDir = ctx.cacheDir,
                            artworkCache = cache,
                            trackProbe = DefaultTrackProbeSupport,
                            entry = entry
                        )
                    }.getOrNull()
                }
                if (probed != null) {
                    succeeded++
                    state = if (isFavorites) {
                        updateFavoriteTrack(state, probed)
                    } else {
                        updateStoredPlaylistEntry(state, playlistId, probed)
                    }
                }
            }
            if (state != playlistState) persistPlaylistState(state)
            val message = when {
                succeeded == entries.size -> "Refreshed metadata for ${entries.size} tracks"
                succeeded > 0 -> "Refreshed $succeeded of ${entries.size} tracks"
                else -> "Failed to refresh metadata"
            }
            Toast.makeText(ctx, message, Toast.LENGTH_SHORT).show()
        }
    }

    private fun refreshTrackMetadata(entryId: String) {
        val ctx = context ?: return
        val entry = playlistState.favorites.firstOrNull { it.id == entryId }
            ?: playlistState.playlists.asSequence().flatMap { it.entries.asSequence() }.firstOrNull { it.id == entryId }
            ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            val probed = withContext(Dispatchers.IO) {
                runCatching {
                    PlaylistMetadataRefresher.probeTrack(
                        cacheDir = ctx.cacheDir,
                        artworkCache = androidArtworkCacheSupport(ctx),
                        trackProbe = DefaultTrackProbeSupport,
                        entry = entry
                    )
                }.getOrNull()
            }
            if (probed == null) {
                Toast.makeText(ctx, "Could not refresh metadata", Toast.LENGTH_SHORT).show()
                return@launch
            }
            val now = System.currentTimeMillis()
            val next = playlistState.copy(
                favorites = playlistState.favorites.map { if (it.id == entryId) probed else it },
                playlists = playlistState.playlists.map { pl ->
                    if (pl.entries.any { it.id == entryId }) {
                        pl.copy(entries = pl.entries.map { if (it.id == entryId) probed else it }, updatedAtMs = now)
                    } else pl
                }
            )
            persistPlaylistState(next)
            Toast.makeText(ctx, "Metadata refreshed", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showPlaylistDetailHeaderMenu(anchor: View) {
        val detail = activeDetail ?: return
        val isFavorites = detail is DetailScreen.Favorites
        val playlistId = (detail as? DetailScreen.Playlist)?.playlistId
        val pl = playlistId?.let { id -> playlistState.playlists.firstOrNull { it.id == id } }
        val title = if (isFavorites) "Favorites" else pl?.title ?: "Playlist"
        val entries = activePlaylistEntries()

        val items = buildList {
            if (!isFavorites && pl != null) {
                add(SiliconPopupMenu.Entry.Action("Change cover\u2026", iconRes = R.drawable.ic_palette) {
                    showPlaylistCoverDialog(pl)
                })
            }
            add(SiliconPopupMenu.Entry.Action("Refresh metadata", iconRes = R.drawable.ic_refresh) {
                refreshPlaylistMetadata(playlistId ?: FAVORITES_PLAYLIST_ID)
            })
            if (!isFavorites && pl != null) {
                add(SiliconPopupMenu.Entry.Action("Move to folder\u2026", iconRes = R.drawable.ic_folder) {
                    PlaylistXmlDialogs.showMoveToFolder(
                        context = requireContext(),
                        itemTitle = pl.title,
                        currentFolderId = pl.folderId,
                        allFolders = playlistState.folders
                    ) { target ->
                        persistPlaylistState(movePlaylistToFolder(playlistState, pl.id, target))
                    }
                })
                add(
                    SiliconPopupMenu.Entry.Action(
                        label = if (pl.isPinned) "Unpin from top" else "Pin to top",
                        iconRes = R.drawable.ic_push_pin
                    ) { togglePinPlaylist(pl.id) }
                )
            }
            val homeId = playlistId ?: FAVORITES_PLAYLIST_ID
            add(SiliconPopupMenu.Entry.Action(
                if (isPlaylistPinnedToHome(homeId)) "Unpin from home" else "Pin to home",
                iconRes = R.drawable.ic_push_pin
            ) {
                pinPlaylistToHome(homeId, title)
            })
            if (!isFavorites && pl != null) {
                add(SiliconPopupMenu.Entry.Action("Rename playlist", iconRes = R.drawable.ic_edit) {
                    showRenameDialog(
                        LibraryEntryUiItem(id = pl.id, title = pl.title, kind = LibraryEntryKind.Playlist)
                    )
                })
            }
            add(SiliconPopupMenu.Entry.Action("Export to file\u2026", iconRes = R.drawable.ic_save) {
                showPlaylistExport(pl ?: favoritesAsStoredPlaylist(entries))
            })
            add(SiliconPopupMenu.Entry.Action("Export audio", iconRes = R.drawable.ic_file_download, enabled = false) {})
            add(SiliconPopupMenu.Entry.Action("Share playlist\u2026", iconRes = R.drawable.ic_share) {
                sharePlaylistText(title, entries)
            })
            add(SiliconPopupMenu.Entry.Action("Duplicate playlist", iconRes = R.drawable.ic_content_copy) {
                if (isFavorites) {
                    val defaultTitle = uniqueTitle("Favorites (Copy)", playlistState.playlists.map { it.title })
                    PlaylistXmlDialogs.showNewPlaylist(
                        context = requireContext(),
                        existingTitles = playlistState.playlists.map { it.title }.toSet(),
                        dialogTitle = "Duplicate playlist",
                        confirmText = "Duplicate",
                        initialTitle = defaultTitle
                    ) { newTitle ->
                        val copy = StoredPlaylist(title = newTitle, entries = entries)
                        persistPlaylistState(playlistState.copy(playlists = playlistState.playlists + copy))
                        enterDetailWithAnimation(DetailScreen.Playlist(copy.id, copy.title))
                    }
                } else if (playlistId != null) {
                    duplicatePlaylist(playlistId)
                }
            })
            if (!isFavorites && pl != null) {
                add(SiliconPopupMenu.Entry.Action("Delete playlist", iconRes = R.drawable.ic_delete) {
                    confirmDeleteItem(
                        LibraryEntryUiItem(id = pl.id, title = pl.title, kind = LibraryEntryKind.Playlist)
                    )
                })
            }
            add(SiliconPopupMenu.Entry.Action("Delete all entries", iconRes = R.drawable.ic_delete) {
                confirmDeleteAllEntries(isFavorites, playlistId, title)
            })
        }
        SiliconPopupMenu.show(anchor, items)
    }

    private fun showPlaylistTrackMenu(item: LibraryEntryUiItem, anchor: View) {
        val entries = activePlaylistEntries()
        val index = entries.indexOfFirst { it.id == item.id }
        val source = item.sourcePath ?: item.id
        val localFile = File(source).takeIf { it.isFile }
        val isRemote = source.startsWith("http://", ignoreCase = true) ||
            source.startsWith("https://", ignoreCase = true) ||
            source.startsWith("smb://", ignoreCase = true)

        val menuItems = buildList {
            add(SiliconPopupMenu.Entry.Action("Play", iconRes = R.drawable.ic_play_arrow) {
                playTrackItem(item)
            })
            add(SiliconPopupMenu.Entry.Action("Play with\u2026", iconRes = R.drawable.ic_tune) {
                callbacks?.onPlayWithTrack(source, item.title)
            })
            if (!isRemote && localFile != null) {
                add(SiliconPopupMenu.Entry.Action("Export audio", iconRes = R.drawable.ic_file_download) {
                    callbacks?.onExportTrack(source, item.title)
                })
            }
            add(SiliconPopupMenu.Entry.Action("Remove from playlist", iconRes = R.drawable.ic_delete) {
                removeEntryFromActivePlaylist(item.id)
            })
            if (!isRemote && localFile != null) {
                add(SiliconPopupMenu.Entry.Action("Open location", iconRes = R.drawable.ic_folder_open) {
                    callbacks?.onOpenLocation(source)
                })
            }
            if (isRemote) {
                add(SiliconPopupMenu.Entry.Action("Copy URL", iconRes = R.drawable.ic_content_copy) {
                    val cm = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("URL", source))
                    Toast.makeText(requireContext(), "Copied URL", Toast.LENGTH_SHORT).show()
                })
            } else if (localFile != null) {
                add(SiliconPopupMenu.Entry.Action("Share", iconRes = R.drawable.ic_share) {
                    runCatching {
                        val uri = FileProvider.getUriForFile(
                            requireContext(),
                            "${requireContext().packageName}.fileprovider",
                            localFile
                        )
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "audio/*"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        startActivity(Intent.createChooser(intent, "Share track"))
                    }
                })
            }
            add(SiliconPopupMenu.Entry.Action("Info", iconRes = R.drawable.ic_info) {
                TrackInfoXmlDialog.show(
                    requireContext(),
                    listOf(
                        TrackInfoXmlDialog.InfoSection(
                            "Track",
                            listOf(
                                "Title" to item.title,
                                "Artist" to (item.artistName?.takeIf { it.isNotBlank() } ?: "Unknown Artist"),
                                "Source" to source
                            )
                        )
                    )
                )
            })
            add(SiliconPopupMenu.Entry.Action("Refresh metadata", iconRes = R.drawable.ic_refresh) {
                refreshTrackMetadata(item.id)
            })
            if (trackSortMode == PlaylistEntrySortMode.Custom && index >= 0) {
                add(
                    SiliconPopupMenu.Entry.Action(
                        label = "Move up",
                        iconRes = R.drawable.ic_arrow_upward,
                        enabled = index > 0
                    ) { moveEntryInActivePlaylist(index, index - 1) }
                )
                add(
                    SiliconPopupMenu.Entry.Action(
                        label = "Move down",
                        iconRes = R.drawable.ic_arrow_downward,
                        enabled = index < entries.lastIndex
                    ) { moveEntryInActivePlaylist(index, index + 1) }
                )
            }
        }
        SiliconPopupMenu.show(anchor, menuItems)
    }

    private fun confirmRemoveSelectedEntries() {
        val ids = selectedEntryIds.toSet()
        if (ids.isEmpty()) return
        showFloatingConfirmDialog(
            context = requireContext(),
            title = "Remove ${formatCount(ids.size, "track", "tracks")}?",
            message = "Remove the selected tracks from this playlist?",
            confirmText = "Remove",
            destructive = true
        ) {
            val next = when (val detail = activeDetail) {
                DetailScreen.Favorites -> removeFavoriteTracks(playlistState, ids)
                is DetailScreen.Playlist -> removeStoredPlaylistEntries(playlistState, detail.playlistId, ids)
                else -> return@showFloatingConfirmDialog
            }
            selectedEntryIds.clear()
            persistPlaylistState(next)
        }
    }

    private fun removeEntryFromActivePlaylist(entryId: String) {
        val next = when (val detail = activeDetail) {
            DetailScreen.Favorites -> playlistState.copy(
                favorites = playlistState.favorites.filterNot { it.id == entryId }
            )
            is DetailScreen.Playlist -> playlistState.copy(
                playlists = playlistState.playlists.map { pl ->
                    if (pl.id == detail.playlistId) {
                        pl.copy(entries = pl.entries.filterNot { it.id == entryId }, updatedAtMs = System.currentTimeMillis())
                    } else pl
                }
            )
            else -> return
        }
        persistPlaylistState(next)
    }

    private fun moveEntryDuringDrag(fromIndex: Int, toIndex: Int) {
        val detail = activeDetail ?: return
        val entries = activePlaylistEntries()
        if (fromIndex !in entries.indices || toIndex !in entries.indices || fromIndex == toIndex) return
        val mutable = entries.toMutableList()
        val moved = mutable.removeAt(fromIndex)
        mutable.add(toIndex, moved)
        playlistState = when (detail) {
            DetailScreen.Favorites -> playlistState.copy(favorites = mutable)
            is DetailScreen.Playlist -> playlistState.copy(
                playlists = playlistState.playlists.map { pl ->
                    if (pl.id == detail.playlistId) {
                        pl.copy(entries = mutable, updatedAtMs = System.currentTimeMillis())
                    } else pl
                }
            )
            else -> return
        }
        detailAdapter?.submitList(buildDetailRows(detail))
    }

    private fun moveEntryInActivePlaylist(fromIndex: Int, toIndex: Int) {
        val entries = activePlaylistEntries()
        val entry = entries.getOrNull(fromIndex) ?: return
        val offset = toIndex - fromIndex
        if (toIndex !in entries.indices || offset == 0) return
        val updated = when (val detail = activeDetail) {
            DetailScreen.Favorites -> moveFavoriteTrack(playlistState, entry.id, offset)
            is DetailScreen.Playlist -> moveStoredPlaylistEntry(playlistState, detail.playlistId, entry.id, offset)
            else -> return
        }
        persistPlaylistState(updated)
    }

    private fun confirmDeleteAllEntries(isFavorites: Boolean, playlistId: String?, title: String) {
        showFloatingConfirmDialog(
            context = requireContext(),
            title = if (isFavorites) "Delete all favorites?" else "Delete all entries?",
            message = if (isFavorites) {
                "This will remove every track from Favorites."
            } else {
                "This will remove every track from \"$title\"."
            },
            confirmText = "Delete all",
            destructive = true
        ) {
            val next = if (isFavorites) {
                playlistState.copy(favorites = emptyList())
            } else {
                playlistState.copy(
                    playlists = playlistState.playlists.map { pl ->
                        if (pl.id == playlistId) pl.copy(entries = emptyList(), updatedAtMs = System.currentTimeMillis())
                        else pl
                    }
                )
            }
            persistPlaylistState(next)
        }
    }

    private fun togglePinPlaylist(playlistId: String) {
        val playlist = playlistState.playlists.firstOrNull { it.id == playlistId } ?: return
        persistPlaylistState(setStoredPlaylistPinned(playlistState, playlistId, !playlist.isPinned))
    }

    private fun togglePinFolder(folderId: String) {
        persistPlaylistState(togglePinPlaylistFolder(playlistState, folderId))
    }

    private fun duplicatePlaylist(playlistId: String) {
        val src = playlistState.playlists.firstOrNull { it.id == playlistId } ?: return
        val defaultTitle = uniqueTitle("${src.title} (Copy)", playlistState.playlists.map { it.title })
        PlaylistXmlDialogs.showNewPlaylist(
            context = requireContext(),
            existingTitles = playlistState.playlists.map { it.title }.toSet(),
            dialogTitle = "Duplicate playlist",
            confirmText = "Duplicate",
            initialTitle = defaultTitle
        ) { newTitle ->
            val copy = duplicateStoredPlaylist(src, newTitle)
            persistPlaylistState(playlistState.copy(playlists = playlistState.playlists + copy))
            enterDetailWithAnimation(DetailScreen.Playlist(copy.id, copy.title))
        }
    }

    private fun isPlaylistPinnedToHome(playlistId: String): Boolean {
        val ctx = context ?: return false
        val configDir = DomainStoreDirs.configDir ?: ctx.filesDir
        val path = "playlist://$playlistId"
        return readPinnedHomeEntries(configDir, maxItems = PINNED_HOME_ENTRIES_LIMIT)
            .any { samePath(it.path, path) }
    }

    private fun pinPlaylistToHome(playlistId: String, title: String) {
        val ctx = context ?: return
        val configDir = DomainStoreDirs.configDir ?: ctx.filesDir
        val path = "playlist://$playlistId"
        val current = readPinnedHomeEntries(configDir, maxItems = PINNED_HOME_ENTRIES_LIMIT)
        if (current.any { samePath(it.path, path) }) {
            writePinnedHomeEntries(configDir, current.filterNot { samePath(it.path, path) }, maxItems = PINNED_HOME_ENTRIES_LIMIT)
        } else pinHomeEntries(listOf(HomePinnedEntry(path = path, isFolder = true, title = title)))
    }

    private fun pinHomeEntries(entries: List<HomePinnedEntry>) {
        if (entries.isEmpty()) return
        val ctx = requireContext()
        val configDir = DomainStoreDirs.configDir ?: ctx.filesDir
        val current = readPinnedHomeEntries(configDir, maxItems = PINNED_HOME_ENTRIES_LIMIT)
        val updated = entries.fold(current) { state, entry -> buildUpdatedPinnedHomeEntries(state, entry) }
        val persist = { writePinnedHomeEntries(configDir, updated, maxItems = PINNED_HOME_ENTRIES_LIMIT) }
        if (current.any { old -> updated.none { samePath(it.path, old.path) } }) {
            MaterialAlertDialogBuilder(ctx).setTitle("Pin limit reached")
                .setMessage("Replace older pinned items?")
                .setPositiveButton("Pin") { _, _ -> persist() }
                .setNegativeButton("Cancel", null).show()
        } else persist()
    }

    private val coverImagePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        handleCoverPicked(uri)
    }

    private fun showPlaylistCoverDialog(playlist: StoredPlaylist) {
        val ctx = context ?: return
        coverDialog?.dismiss()
        val binding = DialogPlaylistCoverBinding.inflate(LayoutInflater.from(ctx))
        val dialog = MaterialAlertDialogBuilder(ctx)
            .setTitle("Playlist cover")
            .setView(binding.root)
            .setPositiveButton("Done", null)
            .create()
        coverDialog = dialog
        coverDialogBinding = binding
        coverDialogPlaylist = playlist
        binding.btnCoverPickImage.setOnClickListener {
            val current = coverDialogPlaylist ?: return@setOnClickListener
            pendingCoverPlaylistId = current.id
            coverImagePicker.launch(arrayOf("image/*"))
        }
        binding.btnCoverRotate.setOnClickListener {
            val current = coverDialogPlaylist ?: return@setOnClickListener
            val path = current.customArtworkUri ?: return@setOnClickListener
            viewLifecycleOwner.lifecycleScope.launch {
                val rotated = withContext(Dispatchers.IO) {
                    rotatePlaylistCoverFile(File(path), 90f)
                }
                if (!rotated || _binding == null) return@launch
                clearLibraryArtworkThumbnailCache(requireContext())
                val latest = playlistState.playlists.firstOrNull { it.id == current.id } ?: return@launch
                applyCoverUpdate(
                    playlistId = latest.id,
                    customArtworkUri = latest.customArtworkUri,
                    iconTintArgb = latest.iconTintArgb,
                    autoGenerateCover = latest.autoGenerateCover
                )
            }
        }
        binding.btnCoverRemove.setOnClickListener {
            val current = coverDialogPlaylist ?: return@setOnClickListener
            current.customArtworkUri?.let { path -> runCatching { File(path).delete() } }
            applyCoverUpdate(
                playlistId = current.id,
                customArtworkUri = null,
                iconTintArgb = current.iconTintArgb,
                autoGenerateCover = current.autoGenerateCover
            )
        }
        binding.switchAutoCover.setOnCheckedChangeListener { _, checked ->
            if (updatingCoverSwitch) return@setOnCheckedChangeListener
            val current = coverDialogPlaylist ?: return@setOnCheckedChangeListener
            if (current.autoGenerateCover == checked) return@setOnCheckedChangeListener
            applyCoverUpdate(
                playlistId = current.id,
                customArtworkUri = current.customArtworkUri,
                iconTintArgb = current.iconTintArgb,
                autoGenerateCover = checked
            )
        }
        binding.rowAutoCover.setOnClickListener {
            binding.switchAutoCover.toggle()
        }
        dialog.setOnDismissListener {
            coverPreviewJob?.cancel()
            coverPreviewJob = null
            if (coverDialog === dialog) {
                coverDialog = null
                coverDialogBinding = null
                coverDialogPlaylist = null
            }
        }
        updateCoverDialog(playlist)
        dialog.show()
    }

    private fun handleCoverPicked(uri: android.net.Uri?) {
        val playlistId = pendingCoverPlaylistId
        pendingCoverPlaylistId = null
        if (uri == null || playlistId == null) return
        val ctx = context ?: return
        val targetFile = File(playlistCoversDirectory(ctx), "$playlistId.jpg")
        viewLifecycleOwner.lifecycleScope.launch {
            val saved = withContext(Dispatchers.IO) {
                saveNormalizedPlaylistCover(ctx, uri, targetFile)
            }
            if (!saved || _binding == null) return@launch
            clearLibraryArtworkThumbnailCache(requireContext())
            val latest = playlistState.playlists.firstOrNull { it.id == playlistId } ?: return@launch
            applyCoverUpdate(
                playlistId = playlistId,
                customArtworkUri = targetFile.absolutePath,
                iconTintArgb = latest.iconTintArgb,
                autoGenerateCover = latest.autoGenerateCover
            )
        }
    }

    private fun applyCoverUpdate(
        playlistId: String,
        customArtworkUri: String?,
        iconTintArgb: Long?,
        autoGenerateCover: Boolean
    ) {
        val next = updateStoredPlaylistCover(
            state = playlistState,
            playlistId = playlistId,
            customArtworkUri = customArtworkUri,
            iconTintArgb = iconTintArgb,
            autoGenerateCover = autoGenerateCover
        )
        persistPlaylistState(next)
        next.playlists.firstOrNull { it.id == playlistId }?.let(::updateCoverDialog)
    }

    private fun updateCoverDialog(playlist: StoredPlaylist) {
        val binding = coverDialogBinding ?: return
        coverDialogPlaylist = playlist
        val hasCustom = !playlist.customArtworkUri.isNullOrBlank()
        binding.btnCoverRotate.isVisible = hasCustom
        binding.btnCoverRemove.isVisible = hasCustom
        updatingCoverSwitch = true
        binding.switchAutoCover.isChecked = playlist.autoGenerateCover
        updatingCoverSwitch = false
        renderCoverSwatches(binding, playlist)
        renderCoverPreview(binding, playlist)
    }

    private fun renderCoverPreview(binding: DialogPlaylistCoverBinding, playlist: StoredPlaylist) {
        val ctx = binding.root.context
        coverPreviewJob?.cancel()
        val primary = MaterialColors.getColor(binding.root, androidx.appcompat.R.attr.colorPrimary)
        val surfaceVariant = MaterialColors.getColor(
            binding.root,
            com.google.android.material.R.attr.colorSurfaceVariant
        )
        val container = MaterialColors.getColor(
            binding.root,
            com.google.android.material.R.attr.colorSurfaceContainerHighest
        )
        val density = binding.root.resources.displayMetrics.density
        val tint = harmonizedPlaylistTint(binding.root, playlist.iconTintArgb)
        val iconTint = tint ?: primary
        binding.ivCoverPreviewIcon.setImageResource(resolveCommonPlaylistFormatIconRes(playlist.entries))
        ImageViewCompat.setImageTintList(
            binding.ivCoverPreviewIcon,
            ColorStateList.valueOf(iconTint)
        )
        binding.coverPreviewIconCircle.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(
                ColorUtils.setAlphaComponent(
                    iconTint,
                    (255 * if (tint != null) 0.22f else 0.14f).toInt()
                )
            )
        }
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
        binding.cvCoverPreview.setCardBackgroundColor(
            if (tint != null) {
                ColorUtils.compositeColors(
                    ColorUtils.setAlphaComponent(tint, (255 * 0.18f).toInt()),
                    container
                )
            } else container
        )
        binding.coverPreviewBackdrop.background = if (tint != null) null else radial
        binding.ivCoverPreview.setImageDrawable(null)
        binding.ivCoverPreview.isVisible = false
        binding.coverPreviewIconCircle.isVisible = true

        if (!playlist.customArtworkUri.isNullOrBlank() ||
            (playlist.autoGenerateCover && coverMode != PlaylistCoverGenerationMode.Never)
        ) {
            coverPreviewJob = viewLifecycleOwner.lifecycleScope.launch {
                val bitmap = loadPlaylistCoverBitmap(
                    context = ctx.applicationContext,
                    entries = playlist.entries,
                    customArtworkUri = playlist.customArtworkUri,
                    autoGenerate = playlist.autoGenerateCover,
                    generationMode = coverMode
                )
                if (bitmap != null && coverDialogBinding === binding &&
                    coverDialogPlaylist?.id == playlist.id
                ) {
                    binding.ivCoverPreview.setImageBitmap(bitmap)
                    binding.ivCoverPreview.isVisible = true
                    binding.coverPreviewIconCircle.isVisible = false
                    binding.cvCoverPreview.setCardBackgroundColor(container)
                    binding.coverPreviewBackdrop.background = null
                }
            }
        }
    }

    private fun renderCoverSwatches(binding: DialogPlaylistCoverBinding, playlist: StoredPlaylist) {
        val ctx = binding.root.context
        val density = ctx.resources.displayMetrics.density
        val palette = PLAYLIST_COVER_TINT_PALETTE
        val rows = listOf(
            binding.tintRow1 to palette.take(5),
            binding.tintRow2 to palette.slice(5 until 10),
            binding.tintRow3 to palette.drop(10)
        )
        val primary = MaterialColors.getColor(binding.root, androidx.appcompat.R.attr.colorPrimary)
        val surfaceVariant = MaterialColors.getColor(
            binding.root,
            com.google.android.material.R.attr.colorSurfaceVariant
        )
        val onSurfaceVariant = MaterialColors.getColor(
            binding.root,
            com.google.android.material.R.attr.colorOnSurfaceVariant
        )
        val outlineVariant = MaterialColors.getColor(
            binding.root,
            com.google.android.material.R.attr.colorOutlineVariant
        )
        val unselectedBorder = ColorUtils.setAlphaComponent(outlineVariant, 128)
        fun selectTint(value: Long?) {
            val current = coverDialogPlaylist ?: return
            applyCoverUpdate(
                playlistId = current.id,
                customArtworkUri = current.customArtworkUri,
                iconTintArgb = value,
                autoGenerateCover = current.autoGenerateCover
            )
        }
        rows.forEachIndexed { index, (row, tints) ->
            row.removeAllViews()
            tints.forEach { tintValue ->
                val selected = playlist.iconTintArgb == tintValue
                val cell = FrameLayout(ctx).apply {
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                }
                val swatchColor = tintValue?.let { it.toInt() } ?: surfaceVariant
                val swatch = com.google.android.material.card.MaterialCardView(ctx).apply {
                    layoutParams = FrameLayout.LayoutParams(
                        (38 * density).toInt(),
                        (38 * density).toInt(),
                        android.view.Gravity.CENTER
                    )
                    setRadius(19f * density)
                    setCardElevation(0f)
                    setStrokeWidth((density * if (selected) 2.5f else 1f).toInt().coerceAtLeast(1))
                    setStrokeColor(if (selected) primary else unselectedBorder)
                    setCardBackgroundColor(swatchColor)
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { selectTint(tintValue) }
                }
                val icon = ImageView(ctx).apply {
                    layoutParams = FrameLayout.LayoutParams(
                        (18 * density).toInt(),
                        (18 * density).toInt(),
                        android.view.Gravity.CENTER
                    )
                }
                if (tintValue == null) {
                    icon.setImageResource(if (selected) R.drawable.ic_check else R.drawable.ic_palette)
                    ImageViewCompat.setImageTintList(
                        icon,
                        ColorStateList.valueOf(if (selected) primary else onSurfaceVariant)
                    )
                } else if (selected) {
                    icon.setImageResource(R.drawable.ic_check)
                    val luminance = ColorUtils.calculateLuminance(swatchColor)
                    val iconColor = if (luminance > 0.5) Color.BLACK else Color.WHITE
                    ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(iconColor))
                }
                swatch.addView(icon)
                cell.addView(swatch)
                row.addView(cell)
            }
            if (index == 2) {
                val customValue = playlist.iconTintArgb
                val isCustomSelected = customValue != null && customValue !in palette
                val cell = FrameLayout(ctx).apply {
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                }
                val rainbow = GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(
                        0xFFE53935.toInt(),
                        0xFFFFB300.toInt(),
                        0xFF43A047.toInt(),
                        0xFF00ACC1.toInt(),
                        0xFF1E88E5.toInt(),
                        0xFF8E24AA.toInt()
                    )
                ).apply {
                    shape = GradientDrawable.OVAL
                    setStroke(
                        (density * if (isCustomSelected) 2.5f else 1f).toInt().coerceAtLeast(1),
                        if (isCustomSelected) primary else unselectedBorder
                    )
                }
                val customSwatch = FrameLayout(ctx).apply {
                    layoutParams = FrameLayout.LayoutParams(
                        (38 * density).toInt(),
                        (38 * density).toInt(),
                        android.view.Gravity.CENTER
                    )
                    background = rainbow
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        val current = coverDialogPlaylist ?: return@setOnClickListener
                        val initial = current.iconTintArgb?.toInt() ?: 0xFF4A5FBEL.toInt()
                        ColorPickerXmlDialog.show(ctx, "Custom icon tint", initial) { chosen ->
                            val chosenLong = chosen.toLong() and 0xFFFFFFFFL
                            applyCoverUpdate(
                                playlistId = current.id,
                                customArtworkUri = current.customArtworkUri,
                                iconTintArgb = chosenLong,
                                autoGenerateCover = current.autoGenerateCover
                            )
                        }
                    }
                }
                if (isCustomSelected && customValue != null) {
                    val innerColor = customValue.toInt()
                    val inner = FrameLayout(ctx).apply {
                        layoutParams = FrameLayout.LayoutParams(
                            (24 * density).toInt(),
                            (24 * density).toInt(),
                            android.view.Gravity.CENTER
                        )
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(innerColor)
                            setStroke((1 * density).toInt().coerceAtLeast(1), ColorUtils.setAlphaComponent(Color.WHITE, 153))
                        }
                    }
                    val check = ImageView(ctx).apply {
                        layoutParams = FrameLayout.LayoutParams(
                            (15 * density).toInt(),
                            (15 * density).toInt(),
                            android.view.Gravity.CENTER
                        )
                        setImageResource(R.drawable.ic_check)
                        val lum = ColorUtils.calculateLuminance(innerColor)
                        ImageViewCompat.setImageTintList(
                            this,
                            ColorStateList.valueOf(if (lum > 0.5) Color.BLACK else Color.WHITE)
                        )
                    }
                    inner.addView(check)
                    customSwatch.addView(inner)
                }
                cell.addView(customSwatch)
                row.addView(cell)
            }
        }
    }

    private val importPlaylistDocument = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        val ctx = context ?: return@registerForActivityResult
        viewLifecycleOwner.lifecycleScope.launch {
            val doc = withContext(Dispatchers.IO) { parsePlaylistDocumentFromUri(ctx, uri) }
            finishImportedPlaylist(doc)
        }
    }

    private fun showImportPlaylistPickerChoice() {
        val ctx = context ?: return
        FilePickerChoiceXmlSheet.show(
            context = ctx,
            title = "Import playlist",
            subtitle = "Choose how to browse for playlist files",
            systemPickerDescription = "Pick a playlist file (.m3u, .m3u8) using Android's document picker",
            onSelectSaf = {
                importPlaylistDocument.launch(arrayOf("audio/x-mpegurl", "text/plain", "*/*"))
            },
            onSelectBuiltIn = { showBuiltInPlaylistPicker() }
        )
    }

    private fun showBuiltInPlaylistPicker() {
        val ctx = context ?: return
        StorageFilePickerXmlSheet.show(
            context = ctx,
            sessionKey = StorageFilePickerXmlSheet.SessionKey.PlaylistImport,
            title = "Import playlist",
            singleSelect = true,
            fileFilter = { isSupportedPlaylistFile(it) },
            fileIcon = R.drawable.ic_library_music,
            emptyText = "No folders or playlist files (.m3u, .m3u8)",
            onConfirmFiles = { files ->
                val file = files.firstOrNull() ?: return@show
                val ctxInner = context ?: return@show
                viewLifecycleOwner.lifecycleScope.launch {
                    val doc = withContext(Dispatchers.IO) {
                        parsePlaylistDocument(file, allowUnresolvedFiles = true)
                    }
                    finishImportedPlaylist(doc)
                }
            }
        )
    }

    private fun finishImportedPlaylist(doc: com.flopster101.siliconplayer.ParsedPlaylistDocument?) {
        val ctx = context ?: return
        if (doc == null || doc.entries.isEmpty()) {
            Toast.makeText(ctx, "No valid tracks found in playlist", Toast.LENGTH_SHORT).show()
            return
        }
        PlaylistXmlDialogs.showNewPlaylist(
            context = ctx,
            existingTitles = playlistState.playlists.map { it.title }.toSet(),
            initialTitle = doc.title
        ) { name ->
            val playlist = StoredPlaylist(
                title = name,
                format = doc.format,
                sourceIdHint = doc.sourceIdHint,
                entries = doc.entries,
                folderId = selectedPlaylistFolderId
            )
            persistPlaylistState(playlistState.copy(playlists = playlistState.playlists + playlist))
            enterDetailWithAnimation(DetailScreen.Playlist(playlist.id, playlist.title))
            Toast.makeText(
                ctx,
                "Imported ${doc.entries.size} tracks into ${playlist.title}",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private var pendingExport: Pair<StoredPlaylist, PlaylistExportFormat>? = null
    private val exportDocument = registerForActivityResult(ActivityResultContracts.CreateDocument("audio/x-mpegurl")) { uri ->
        val pending = pendingExport
        pendingExport = null
        if (uri == null || pending == null) return@registerForActivityResult
        val ctx = requireContext()
        viewLifecycleOwner.lifecycleScope.launch {
            val success = withContext(Dispatchers.IO) { exportPlaylistToUri(ctx, uri, pending.first, pending.second) }
            Toast.makeText(ctx, if (success) "Playlist exported" else "Export failed", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showPlaylistExport(playlist: StoredPlaylist) {
        val formats = PlaylistExportFormat.entries
        MaterialAlertDialogBuilder(requireContext()).setTitle("Export playlist")
            .setItems(formats.map { it.displayName }.toTypedArray()) { _, index ->
                val format = formats[index]
                pendingExport = playlist to format
                exportDocument.launch(suggestedPlaylistExportFileName(playlist, format))
            }.setNegativeButton("Cancel", null).show()
    }

    private fun sharePlaylistText(title: String, entries: List<PlaylistTrackEntry>) {
        sharePlaylist(requireContext(), StoredPlaylist(title = title, entries = entries))
    }

    private fun showSortMenu(anchor: View) {
        val entries = PlaylistSortMode.entries.map { mode ->
            SiliconPopupMenu.Entry.Action(
                label = mode.label,
                iconRes = if (mode == sortMode) R.drawable.ic_check else null,
                tintIconPrimary = mode == sortMode
            ) {
                sortMode = mode
                if (mode != PlaylistSortMode.Custom) {
                    playlistsEditMode = false
                    draggingPlaylistId = null
                }
                requireContext().corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE).edit().putString(AppPreferenceKeys.LIBRARY_PLAYLIST_SORT_MODE, mode.storageValue).apply()
                rebuildUi()
            }
        }
        SiliconPopupMenu.show(anchor, entries)
    }

    private fun showTrackSortMenu(anchor: View) {
        val entries = PlaylistEntrySortMode.entries.map { mode ->
            SiliconPopupMenu.Entry.Action(
                label = mode.label,
                iconRes = if (mode == trackSortMode) R.drawable.ic_check else null,
                tintIconPrimary = mode == trackSortMode
            ) {
                trackSortMode = mode
                rebuildUi()
            }
        }
        SiliconPopupMenu.show(anchor, entries)
    }

    private fun showRenameDialog(item: LibraryEntryUiItem) {
        if (item.kind == LibraryEntryKind.Folder) {
            PlaylistXmlDialogs.showRenameFolder(requireContext(), item.title) { newName ->
                persistPlaylistState(renamePlaylistFolder(playlistState, item.id, newName))
            }
        } else if (item.kind == LibraryEntryKind.Playlist) {
            PlaylistXmlDialogs.showRenamePlaylist(requireContext(), item.title) { newName ->
                persistPlaylistState(renameStoredPlaylist(playlistState, item.id, newName))
            }
        }
    }

    private fun confirmDeleteItem(item: LibraryEntryUiItem) {
        if (item.kind == LibraryEntryKind.Folder) {
            val descendantFolderIds = getDescendantFolderIds(playlistState.folders, item.id) + item.id
            val hasContents = playlistState.playlists.any { it.folderId in descendantFolderIds }
            PlaylistXmlDialogs.showDeleteFolder(
                context = requireContext(),
                folderTitle = item.title,
                hasContents = hasContents
            ) { deletePlaylists ->
                if (selectedPlaylistFolderId == item.id ||
                    (selectedPlaylistFolderId != null &&
                        item.id in resolveFolderPath(playlistState.folders, selectedPlaylistFolderId).map { it.id })
                ) {
                    val folder = playlistState.folders.firstOrNull { it.id == item.id }
                    selectedPlaylistFolderId = folder?.parentFolderId
                }
                persistPlaylistState(deletePlaylistFolder(playlistState, item.id, deletePlaylists))
            }
            return
        }
        if (item.kind != LibraryEntryKind.Playlist) return
        PlaylistXmlDialogs.showDeleteConfirm(
            context = requireContext(),
            title = "Delete playlist?",
            message = "Are you sure you want to delete \"${item.title}\"? This cannot be undone."
        ) {
            if ((activeDetail as? DetailScreen.Playlist)?.playlistId == item.id) activeDetail = null
            persistPlaylistState(removeStoredPlaylist(playlistState, item.id))
        }
    }

    private fun createPlaylist(title: String) {
        val playlist = StoredPlaylist(title = title, folderId = selectedPlaylistFolderId)
        persistPlaylistState(playlistState.copy(playlists = playlistState.playlists + playlist))
        enterDetailWithAnimation(DetailScreen.Playlist(playlist.id, playlist.title))
    }

    private fun createFolder(title: String) {
        persistPlaylistState(createPlaylistFolder(playlistState, title, selectedPlaylistFolderId).first)
    }

    private fun persistPlaylistState(next: PlaylistLibraryState) {
        val ctx = context ?: return
        playlistState = next
        rebuildUi()
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            val prefs = ctx.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
            runCatching { writePlaylistLibraryState(prefs, next) }
        }
    }

    private fun uniqueTitle(base: String, existing: Collection<String>): String {
        val taken = existing.toSet()
        var candidate = base
        var suffix = 2
        while (candidate in taken) {
            candidate = "$base $suffix"
            suffix += 1
        }
        return candidate
    }

    private fun formatCount(count: Int, singular: String, plural: String): String =
        "$count ${if (count == 1) singular else plural}"

    private class LibraryTabsPagerAdapter(
        private val artworkScope: CoroutineScope,
        private val onItemClick: (LibraryEntryUiItem) -> Unit,
        private val onMoreClick: (LibraryEntryUiItem, View) -> Unit,
        private val onSortClick: (View) -> Unit,
        private val onAlbumLayoutToggle: (Boolean) -> Unit,
        private val onBreadcrumbClick: (String?) -> Unit,
        private val onPlaylistReorderClick: (View) -> Unit,
        private val onPlaylistDragStep: (String, Int) -> Unit,
        private val onPlaylistDragStateChange: (String?) -> Unit
    ) : RecyclerView.Adapter<LibraryTabsPagerAdapter.PageVH>() {

        private var playlists: List<LibraryListRow> = emptyList()
        private var albums: List<LibraryListRow> = emptyList()
        private var artists: List<LibraryListRow> = emptyList()
        private var tracks: List<LibraryListRow> = emptyList()
        private var albumsGridMode: Boolean = true
        private var bottomPadPx: Int = 0
        private var syncState = LibrarySyncState()
        private var revision: Int = -1
        private val attachedHolders = HashMap<Int, PageVH>(4)

        class PageVH(
            val container: FrameLayout,
            val recyclerView: RecyclerView,
            val emptyView: ItemLibraryEmptyStateBinding,
            val listAdapter: LibraryCollectionAdapter
        ) : RecyclerView.ViewHolder(container)

        override fun getItemCount(): Int = 4

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageVH {
            val ctx = parent.context
            val container = FrameLayout(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
            val rv = RecyclerView(ctx).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                clipToPadding = false
                layoutManager = LinearLayoutManager(ctx)
            }
            val empty = ItemLibraryEmptyStateBinding.inflate(LayoutInflater.from(ctx), container, false)
            empty.root.layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, android.view.Gravity.CENTER)
            empty.root.visibility = View.GONE
            val adapter = LibraryCollectionAdapter(
                artworkScope = artworkScope,
                onClick = onItemClick,
                onMoreClick = onMoreClick,
                onSortClick = onSortClick,
                onAlbumLayoutToggle = onAlbumLayoutToggle,
                onBreadcrumbClick = onBreadcrumbClick,
                onPlaylistReorderClick = onPlaylistReorderClick,
                onPlaylistDragStep = onPlaylistDragStep,
                onPlaylistDragStateChange = onPlaylistDragStateChange
            )
            rv.adapter = adapter
            container.addView(rv)
            container.addView(empty.root)
            return PageVH(container, rv, empty, adapter)
        }

        override fun onBindViewHolder(holder: PageVH, position: Int) {
            attachedHolders[position] = holder
            val ctx = holder.recyclerView.context
            val density = ctx.resources.displayMetrics.density
            val topPad = ((if (position == 0) 14 else 16) * density).toInt()
            val bottomPad = bottomPadPx + (16 * density).toInt()
            val sidePad = ((if (position == 1 && albumsGridMode) 10 else 16) * density).toInt()
            if (holder.recyclerView.paddingLeft != sidePad ||
                holder.recyclerView.paddingTop != topPad ||
                holder.recyclerView.paddingRight != sidePad ||
                holder.recyclerView.paddingBottom != bottomPad
            ) {
                holder.recyclerView.setPadding(sidePad, topPad, sidePad, bottomPad)
            }

            if (position == 1 && albumsGridMode) {
                val glm = holder.recyclerView.layoutManager as? GridLayoutManager
                val width = holder.recyclerView.width.takeIf { it > 0 } ?: ctx.resources.displayMetrics.widthPixels
                val spans = (((width / density) - 32 + 12) / (156 + 12)).toInt().coerceAtLeast(1)
                if (glm == null || glm.spanCount != spans) {
                    holder.recyclerView.layoutManager = GridLayoutManager(ctx, spans).apply {
                        spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                            override fun getSpanSize(pos: Int): Int =
                                if (holder.listAdapter.isFullSpan(pos)) spans else 1
                        }
                    }
                }
            } else if (holder.recyclerView.layoutManager !is LinearLayoutManager ||
                holder.recyclerView.layoutManager is GridLayoutManager
            ) {
                holder.recyclerView.layoutManager = LinearLayoutManager(ctx)
            }

            val rows = when (position) {
                0 -> playlists
                1 -> albums
                2 -> artists
                else -> tracks
            }
            holder.listAdapter.submitList(rows)
            val noun = when (position) {
                1 -> "albums"
                2 -> "artists"
                else -> "tracks"
            }
            if (rows.isEmpty() && position != 0) {
                bindLibraryEmptyState(holder.emptyView, LibraryListRow.Empty(
                    "empty:$noun",
                    if (syncState.isScanning) "Scanning library…" else "No $noun yet",
                    if (syncState.isScanning) "Indexing tracks…" else "${noun.replaceFirstChar { it.uppercase() }} from your media library will appear here.",
                    if (syncState.isScanning) "${syncState.scannedFiles} files · ${syncState.indexedTracks} tracks" else null,
                    centered = true
                ))
            }
            holder.emptyView.root.isVisible = rows.isEmpty() && position != 0
            holder.emptyView.root.translationY = -bottomPadPx / 2f

        }

        override fun onViewRecycled(holder: PageVH) {
            val pos = holder.bindingAdapterPosition
            if (attachedHolders[pos] === holder) {
                attachedHolders.remove(pos)
            }
            super.onViewRecycled(holder)
        }

        fun updateData(
            playlists: List<LibraryListRow>,
            albums: List<LibraryListRow>,
            artists: List<LibraryListRow>,
            tracks: List<LibraryListRow>,
            albumsGridMode: Boolean,
            bottomInsetPx: Int,
            syncState: LibrarySyncState,
            dataRevision: Int
        ) {
            val revChanged = this.revision != dataRevision
            val insetChanged = this.bottomPadPx != bottomInsetPx
            val gridChanged = this.albumsGridMode != albumsGridMode
            val syncChanged = this.syncState != syncState
            if (!revChanged && !insetChanged && !gridChanged && !syncChanged) return
            this.revision = dataRevision
            this.syncState = syncState
            this.playlists = playlists
            this.albums = albums
            this.artists = artists
            this.tracks = tracks
            this.albumsGridMode = albumsGridMode
            this.bottomPadPx = bottomInsetPx
            for (pos in 0 until 4) {
                val holder = attachedHolders[pos]
                if (holder != null) {
                    onBindViewHolder(holder, pos)
                } else {
                    notifyItemChanged(pos)
                }
            }
        }

        fun updateBottomInset(bottomInsetPx: Int) {
            if (this.bottomPadPx == bottomInsetPx) return
            this.bottomPadPx = bottomInsetPx
            for (pos in 0 until 4) {
                val holder = attachedHolders[pos]
                if (holder != null) {
                    onBindViewHolder(holder, pos)
                } else {
                    notifyItemChanged(pos)
                }
            }
        }
    }

    private class ArtistDetailTabsPagerAdapter(
        private val artworkScope: CoroutineScope,
        private val onItemClick: (LibraryEntryUiItem) -> Unit,
        private val onMoreClick: (LibraryEntryUiItem, View) -> Unit,
        private val onAlbumLayoutToggle: (Boolean) -> Unit,
        private val onAlbumGroupClick: (String, String) -> Unit
    ) : RecyclerView.Adapter<ArtistDetailTabsPagerAdapter.PageVH>() {

        private var albumRows: List<LibraryListRow> = emptyList()
        private var trackRows: List<LibraryListRow> = emptyList()
        private var gridMode: Boolean = true
        private var bottomPadPx: Int = 0

        class PageVH(
            val container: LinearLayout,
            val toggleBinding: com.flopster101.siliconplayer.databinding.ItemLibraryAlbumHeaderBinding?,
            val recyclerView: RecyclerView,
            val listAdapter: LibraryCollectionAdapter
        ) : RecyclerView.ViewHolder(container)

        override fun getItemCount(): Int = 2

        override fun getItemViewType(position: Int): Int = position

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageVH {
            val ctx = parent.context
            val density = ctx.resources.displayMetrics.density
            val container = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
            val toggleBinding = if (viewType == 0) {
                com.flopster101.siliconplayer.databinding.ItemLibraryAlbumHeaderBinding
                    .inflate(LayoutInflater.from(ctx), container, false).also { b ->
                        b.root.setPadding((16 * density).toInt(), (4 * density).toInt(), (16 * density).toInt(), 0)
                        container.addView(b.root)
                    }
            } else null
            val rv = RecyclerView(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    0,
                    1f
                )
                clipToPadding = false
                layoutManager = LinearLayoutManager(ctx)
            }
            val adapter = LibraryCollectionAdapter(
                artworkScope = artworkScope,
                onClick = onItemClick,
                onMoreClick = onMoreClick,
                onAlbumGroupClick = onAlbumGroupClick
            )
            rv.adapter = adapter
            container.addView(rv)
            return PageVH(container, toggleBinding, rv, adapter)
        }

        override fun onBindViewHolder(holder: PageVH, position: Int) {
            val ctx = holder.recyclerView.context
            val density = ctx.resources.displayMetrics.density
            val bottomPad = bottomPadPx + (16 * density).toInt()
            if (position == 0) {
                holder.toggleBinding?.let { toggle ->
                    bindAlbumLayoutToggle(
                        binding = toggle,
                        summaryText = "",
                        isGridMode = gridMode,
                        adjustGridPadding = false,
                        onToggle = onAlbumLayoutToggle
                    )
                }
                val sidePad = ((if (gridMode) 10 else 16) * density).toInt()
                val topPad = ((if (gridMode) 10 else 4) * density).toInt()
                holder.recyclerView.setPadding(sidePad, topPad, sidePad, bottomPad)
                if (gridMode) {
                    val width = holder.recyclerView.width.takeIf { it > 0 } ?: ctx.resources.displayMetrics.widthPixels
                    val spans = (((width / density) - 32 + 12) / (156 + 12)).toInt().coerceAtLeast(1)
                    val glm = holder.recyclerView.layoutManager as? GridLayoutManager
                    if (glm == null || glm.spanCount != spans) {
                        holder.recyclerView.layoutManager = GridLayoutManager(ctx, spans).apply {
                            spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                                override fun getSpanSize(pos: Int): Int =
                                    if (holder.listAdapter.isFullSpan(pos)) spans else 1
                            }
                        }
                    }
                } else if (holder.recyclerView.layoutManager !is LinearLayoutManager ||
                    holder.recyclerView.layoutManager is GridLayoutManager
                ) {
                    holder.recyclerView.layoutManager = LinearLayoutManager(ctx)
                }
                holder.listAdapter.submitList(albumRows)
            } else {
                val sidePad = (16 * density).toInt()
                holder.recyclerView.setPadding(sidePad, (4 * density).toInt(), sidePad, bottomPad)
                holder.listAdapter.submitList(trackRows)
            }
        }

        fun updateData(
            albumRows: List<LibraryListRow>,
            trackRows: List<LibraryListRow>,
            gridMode: Boolean,
            bottomInsetPx: Int
        ) {
            val albumsChanged = this.albumRows != albumRows || this.gridMode != gridMode || this.bottomPadPx != bottomInsetPx
            val tracksChanged = this.trackRows != trackRows || this.bottomPadPx != bottomInsetPx
            this.albumRows = albumRows
            this.trackRows = trackRows
            this.gridMode = gridMode
            this.bottomPadPx = bottomInsetPx
            if (albumsChanged) notifyItemChanged(0)
            if (tracksChanged) notifyItemChanged(1)
        }

        fun updateBottomInset(bottomInsetPx: Int) {
            if (this.bottomPadPx == bottomInsetPx) return
            this.bottomPadPx = bottomInsetPx
            notifyDataSetChanged()
        }
    }
}
