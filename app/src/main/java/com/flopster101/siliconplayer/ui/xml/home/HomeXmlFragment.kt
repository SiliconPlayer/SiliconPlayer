package com.flopster101.siliconplayer.ui.xml.home

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.Configuration
import android.animation.ValueAnimator
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.os.SystemClock
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.TypefaceSpan
import android.util.LruCache
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.core.content.FileProvider
import androidx.core.graphics.ColorUtils
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.flopster101.siliconplayer.AppPreferenceKeys
import com.flopster101.siliconplayer.DomainStoreDirs
import com.flopster101.siliconplayer.FAVORITES_PLAYLIST_ID
import com.flopster101.siliconplayer.NetworkNode
import com.flopster101.siliconplayer.StorageDescriptor
import com.flopster101.siliconplayer.StoragePresentation
import com.flopster101.siliconplayer.buildRecentTrackDisplay
import com.flopster101.siliconplayer.checkStoragePermission
import com.flopster101.siliconplayer.data.isArchiveLogicalFolderPath
import com.flopster101.siliconplayer.data.parseArchiveLogicalPath
import com.flopster101.siliconplayer.data.parseArchiveSourceId
import com.flopster101.siliconplayer.detectStorageDescriptors
import com.flopster101.siliconplayer.folderTitleForDisplay
import com.flopster101.siliconplayer.normalizeHttpPath
import com.flopster101.siliconplayer.normalizeSourceIdentity
import com.flopster101.siliconplayer.readNetworkNodes
import com.flopster101.siliconplayer.sourceLeafNameForDisplay
import com.flopster101.siliconplayer.splitIntoColumns
import com.flopster101.siliconplayer.storagePresentationForEntry
import com.flopster101.siliconplayer.HomePinnedEntry
import com.flopster101.siliconplayer.PINNED_HOME_ENTRIES_LIMIT
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.ui.xml.common.XmlAnimationScaleFragment
import com.flopster101.siliconplayer.RECENT_FILES_LIMIT_DEFAULT
import com.flopster101.siliconplayer.RECENT_FOLDERS_LIMIT_DEFAULT
import com.flopster101.siliconplayer.RecentPathEntry
import com.flopster101.siliconplayer.databinding.FragmentHomeBinding
import com.flopster101.siliconplayer.databinding.ItemHomeGroupedRowBinding
import com.flopster101.siliconplayer.databinding.ItemHomeQuickActionCardBinding
import com.flopster101.siliconplayer.databinding.ItemHomeSectionColumnBinding
import com.flopster101.siliconplayer.ensureRecentArtworkThumbnailCached
import com.flopster101.siliconplayer.inferredDisplayTitleForName
import com.flopster101.siliconplayer.inferredPrimaryExtensionForName
import com.flopster101.siliconplayer.isSupportedPlaylistFileName
import com.flopster101.siliconplayer.parseHttpSourceSpecFromInput
import com.flopster101.siliconplayer.parseSmbSourceSpecFromInput
import com.flopster101.siliconplayer.placeholderArtworkDrawableResIdForFile
import com.flopster101.siliconplayer.platform.corePreferences
import com.flopster101.siliconplayer.readPinnedHomeEntries
import com.flopster101.siliconplayer.readPlaylistLibraryState
import com.flopster101.siliconplayer.readRecentEntries
import com.flopster101.siliconplayer.recentArtworkThumbnailFile
import com.flopster101.siliconplayer.sortPinnedHomeEntriesForDisplay
import com.flopster101.siliconplayer.ui.screens.BrowserArchiveCapability
import com.flopster101.siliconplayer.ui.screens.browserArchiveCapabilityForName
import com.flopster101.siliconplayer.ui.xml.common.SiliconPopupMenu
import com.flopster101.siliconplayer.ui.xml.common.SiliconTypeface
import com.flopster101.siliconplayer.writePinnedHomeEntries
import com.flopster101.siliconplayer.writeRecentEntries
import com.google.android.material.animation.AnimationUtils
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

private const val LIVE_METADATA_SWAP_DELAY_MS = 360L
private const val RECENT_INSERT_ANIM_DURATION_MS = 360L
private const val RECENT_PROMOTE_INITIAL_FRACTION = 0.9f
private const val HOME_INTRO_DURATION_MS = 240L
private const val HOME_INTRO_STAGGER_MS = 34L

class HomeXmlFragment : XmlAnimationScaleFragment() {

    interface Host {
        fun isCurrentTrack(path: String, subtuneIndex: Int? = null): Boolean
        fun onOpenUrlOrPath()
        fun onOpenSettings()
        fun onOpenPlayerSurface() {}
        fun onOpenFiles()
        fun onOpenLibrary()
        fun onOpenNetwork()
        fun onOpenFolder(path: String)
        fun onPlayFile(path: String, title: String?, artist: String?)
        fun onPlayWithFile(path: String, title: String?) {}
        fun onAddFileToPlaylist(path: String, title: String?) {}
        fun onExportAudioFile(path: String, title: String?) {}
        fun onToggleFavoriteFile(path: String, title: String?) {}
        fun currentPlaybackMetadata(): Pair<String, String>? = null
        fun onPersistRecentFileMetadata(
            path: String,
            locationId: String?,
            sourceNodeId: Long?,
            isPlaylist: Boolean,
            title: String,
            artist: String
        ) {}
        fun onOpenFileLocation(path: String) {
            val parent = File(path).parentFile
            if (parent != null && parent.isDirectory) onOpenFolder(parent.absolutePath)
        }
    }

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!
    private var needsReloadOnShow: Boolean = false

    var host: Host? = null
    private var bottomPaddingPx: Int = 0
    private var favoriteSources: Set<String> = emptySet()
    private var storageDescriptors: List<StorageDescriptor> = emptyList()
    private var networkNodes: List<NetworkNode> = emptyList()
    private val liveMetadataSnapshots = mutableMapOf<String, Pair<String, String>>()
    private val persistedMetadataSnapshots = mutableMapOf<String, Pair<String, String>>()
    private val liveMetadataStartedAt = mutableMapOf<String, Long>()
    private var liveMetadataRefreshScheduled: Boolean = false
    private val folderInsertState = RecentInsertState()
    private val fileInsertState = RecentInsertState()
    private val introViews = mutableListOf<Pair<View, Int>>()
    private val pendingRecentAnimations = mutableListOf<Pair<View, Float>>()
    private var homeIntroPlayed: Boolean = false
    private var lastTitleOffset: Int = 0
    private var reloadJob: kotlinx.coroutines.Job? = null
    private var lastPinnedSignature: Any? = null
    private var lastFoldersSignature: Any? = null
    private var lastFilesSignature: Any? = null
    private val cachedPrefs by lazy {
        requireContext().applicationContext.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
    }
    private var titleOffsetListener: AppBarLayout.OnOffsetChangedListener? = null

    private val thumbCache = object : LruCache<String, Bitmap>(4 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupTitleTapToPlayer()

        binding.btnOpenUrl.setOnClickListener { host?.onOpenUrlOrPath() }
        binding.btnOpenSettings.setOnClickListener { host?.onOpenSettings() }
        buildQuickActions()

        binding.btnPinnedSectionMore.setOnClickListener { anchor ->
            showSectionClearMenu(anchor, "Clear all pinned items?") {
                clearDomainFile(AppPreferenceKeys.PINNED_HOME_ENTRIES)
                reloadFromStorage()
            }
        }
        binding.btnRecentFoldersMore.setOnClickListener { anchor ->
            showSectionClearMenu(anchor, "Clear all recent folders?") {
                clearDomainFile(AppPreferenceKeys.RECENT_FOLDERS)
                reloadFromStorage()
            }
        }
        binding.btnRecentFilesMore.setOnClickListener { anchor ->
            showSectionClearMenu(anchor, "Clear all recently played files?") {
                clearDomainFile(AppPreferenceKeys.RECENT_PLAYED_FILES)
                reloadFromStorage()
            }
        }

        applyBottomPadding()
        reloadFromStorage()
    }



    private fun setupTitleTapToPlayer() {
        val title = binding.tvHomeTitle
        SiliconTypeface.applyWeight(title, 700, "headline-medium", 400)
        title.setOnClickListener { host?.onOpenPlayerSurface() }
        val listener = AppBarLayout.OnOffsetChangedListener { appBar, verticalOffset ->
            lastTitleOffset = verticalOffset
            updateHomeTitleTransform(appBar.totalScrollRange, verticalOffset)
        }
        titleOffsetListener = listener
        binding.homeAppBar.addOnOffsetChangedListener(listener)
        title.doOnLayout {
            val appBar = _binding?.homeAppBar ?: return@doOnLayout
            updateHomeTitleTransform(appBar.totalScrollRange, lastTitleOffset)
        }
    }

    private fun updateHomeTitleTransform(totalScrollRange: Int, verticalOffset: Int) {
        val title = _binding?.tvHomeTitle ?: return
        if (title.width <= 0 || title.height <= 0) return
        val fraction = if (totalScrollRange > 0) {
            (-verticalOffset / totalScrollRange.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        val density = resources.displayMetrics.density
        val scale = 1f + (22f / 28f - 1f) * fraction
        val bottomCenterPx = (38f + (32f - 38f) * fraction) * density
        val rtl = title.layoutDirection == View.LAYOUT_DIRECTION_RTL
        title.pivotX = if (rtl) title.width - 8f * density else 8f * density
        title.pivotY = title.height / 2f
        title.scaleX = scale
        title.scaleY = scale
        title.translationY = title.height / 2f - bottomCenterPx
    }

    override fun onResume() {
        super.onResume()
        if (_binding != null) reloadFromStorage()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (_binding == null) return
        buildQuickActions()
        reloadFromStorage()
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (!hidden && needsReloadOnShow) reloadFromStorage()
    }

    override fun onDestroyView() {
        titleOffsetListener?.let { _binding?.homeAppBar?.removeOnOffsetChangedListener(it) }
        titleOffsetListener = null
        introViews.clear()
        pendingRecentAnimations.clear()
        _binding = null
        super.onDestroyView()
    }

    fun setBottomContentPaddingPx(paddingPx: Int) {
        bottomPaddingPx = paddingPx
        if (_binding != null) applyBottomPadding()
    }

    private data class HomeReloadData(
        val favorites: Set<String>,
        val storage: List<StorageDescriptor>,
        val nodes: List<NetworkNode>,
        val pinned: List<com.flopster101.siliconplayer.HomePinnedEntry>,
        val recentFolders: List<RecentPathEntry>,
        val recentFiles: List<RecentPathEntry>,
        val perSubtuneRows: Boolean
    )

    fun reloadFromStorage() {
        if (_binding == null || !isAdded || isHidden) {
            needsReloadOnShow = true
            return
        }
        needsReloadOnShow = false
        val ctx = context?.applicationContext ?: return
        val prefs = cachedPrefs
        val configDir = DomainStoreDirs.configDir ?: ctx.filesDir
        reloadJob?.cancel()
        reloadJob = viewLifecycleOwner.lifecycleScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                val favorites = runCatching {
                    readPlaylistLibraryState(prefs).favorites.map { it.source }.toSet()
                }.getOrDefault(emptySet())
                val storage = runCatching { detectStorageDescriptors(ctx) }.getOrDefault(emptyList())
                val nodes = runCatching { readNetworkNodes(prefs) }.getOrDefault(emptyList())
                val folderLimit = prefs.getInt(
                    AppPreferenceKeys.RECENT_FOLDERS_LIMIT,
                    RECENT_FOLDERS_LIMIT_DEFAULT
                ).coerceAtLeast(1)
                val fileLimit = prefs.getInt(
                    AppPreferenceKeys.RECENT_PLAYED_FILES_LIMIT,
                    RECENT_FILES_LIMIT_DEFAULT
                ).coerceAtLeast(1)
                val pinned = sortPinnedHomeEntriesForDisplay(
                    readPinnedHomeEntries(
                        configDir = configDir,
                        maxItems = PINNED_HOME_ENTRIES_LIMIT,
                        legacyPrefs = prefs
                    )
                )
                val recentFolders = readRecentEntries(
                    configDir = configDir,
                    key = AppPreferenceKeys.RECENT_FOLDERS,
                    maxItems = folderLimit,
                    legacyPrefs = prefs
                )
                val recentFiles = readRecentEntries(
                    configDir = configDir,
                    key = AppPreferenceKeys.RECENT_PLAYED_FILES,
                    maxItems = fileLimit,
                    legacyPrefs = prefs
                )
                val perSubtuneRows = prefs.getBoolean(AppPreferenceKeys.RECENTS_PER_SUBTUNE_ROWS, false)
                HomeReloadData(favorites, storage, nodes, pinned, recentFolders, recentFiles, perSubtuneRows)
            }
            if (!isAdded || _binding == null || isHidden) {
                needsReloadOnShow = true
                return@launch
            }
            favoriteSources = loaded.favorites
            storageDescriptors = loaded.storage
            networkNodes = loaded.nodes
            val validKeys = loaded.recentFiles.map { recentFileRowKey(it, loaded.perSubtuneRows) }.toSet()
            liveMetadataSnapshots.keys.retainAll(validKeys)
            liveMetadataStartedAt.keys.retainAll(validKeys)
            renderPinnedSection(loaded.pinned)
            renderRecentFoldersSection(loaded.recentFolders)
            renderRecentFilesSection(loaded.recentFiles, loaded.perSubtuneRows, loaded.recentFolders.size)
            runIntroAnimationsIfReady()
            runRecentInsertAnimations()
        }
    }

    private class RecentInsertState {
        var previousKeys: List<String> = emptyList()
        var initialized: Boolean = false
        var activeInserted: Set<String> = emptySet()
        var activePromoted: String? = null
        var generation: Int = 0

        fun update(keys: List<String>): Boolean {
            var changed = false
            if (initialized) {
                val insertedNow = keys.toSet() - previousKeys.toSet()
                val currentTop = keys.firstOrNull()
                val previousTop = previousKeys.firstOrNull()
                val promotedNow = if (currentTop != null && currentTop != previousTop) currentTop else null
                if (insertedNow.isNotEmpty() || promotedNow != null) {
                    generation += 1
                    activeInserted = insertedNow
                    activePromoted = promotedNow
                    changed = true
                }
            }
            initialized = true
            previousKeys = keys
            return changed
        }
    }

    private fun scheduleInsertFlagClear(state: RecentInsertState) {
        val generation = state.generation
        viewLifecycleOwner.lifecycleScope.launch {
            delay(RECENT_INSERT_ANIM_DURATION_MS)
            if (state.generation == generation) {
                state.activeInserted = emptySet()
                state.activePromoted = null
            }
        }
    }

    private fun runIntroAnimationsIfReady() {
        if (homeIntroPlayed) {
            introViews.clear()
            return
        }
        val ctx = context ?: run {
            introViews.clear()
            return
        }
        if (!runCatching { checkStoragePermission(ctx) }.getOrDefault(true)) {
            introViews.clear()
            return
        }
        homeIntroPlayed = true
        val views = introViews.toList()
        introViews.clear()
        if (views.isEmpty()) return
        val hiddenOffset = 12f * resources.displayMetrics.density
        views.forEach { (view, order) ->
            val hiddenAlpha = if (order <= 1) 0.52f else 0f
            view.alpha = hiddenAlpha
            view.translationY = hiddenOffset
            view.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(HOME_INTRO_STAGGER_MS * order.coerceAtLeast(0))
                .setDuration(HOME_INTRO_DURATION_MS)
                .setInterpolator(AnimationUtils.FAST_OUT_SLOW_IN_INTERPOLATOR)
                .start()
        }
    }

    private fun runRecentInsertAnimations() {
        if (pendingRecentAnimations.isEmpty()) return
        val pending = pendingRecentAnimations.toList()
        pendingRecentAnimations.clear()
        pending.forEach { (view, initialFraction) ->
            view.post {
                if (view.parent == null) return@post
                val targetHeight = view.height
                if (targetHeight <= 0) return@post
                val collapsedHeight = (targetHeight * initialFraction).toInt().coerceAtLeast(0)
                view.alpha = 0f
                view.scaleX = 0.94f
                view.scaleY = 0.94f
                val lp = view.layoutParams
                lp.height = collapsedHeight
                view.layoutParams = lp
                view.animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(RECENT_INSERT_ANIM_DURATION_MS)
                    .setInterpolator(AnimationUtils.FAST_OUT_SLOW_IN_INTERPOLATOR)
                    .start()
                ValueAnimator.ofInt(collapsedHeight, targetHeight).apply {
                    duration = RECENT_INSERT_ANIM_DURATION_MS
                    interpolator = AnimationUtils.FAST_OUT_SLOW_IN_INTERPOLATOR
                    addUpdateListener { animation ->
                        if (view.parent == null) return@addUpdateListener
                        val params = view.layoutParams
                        params.height = animation.animatedValue as Int
                        view.layoutParams = params
                    }
                }.start()
            }
        }
    }

    private fun renderPinnedSection(entries: List<HomePinnedEntry>) {
        val sig = Triple(entries, favoriteSources, entries.map { host?.isCurrentTrack(it.path) == true })
        if (sig == lastPinnedSignature && binding.containerPinnedColumns.childCount > 0) return
        lastPinnedSignature = sig
        binding.sectionPinned.isVisible = entries.isNotEmpty()
        val ctx = binding.root.context
        populateColumns(binding.containerPinnedColumns, entries) { parent, rowIndex, _, entry ->
            val row = ItemHomeGroupedRowBinding.inflate(layoutInflater, parent, false)
            bindDivider(row, rowIndex > 0, ctx)
            row.pinBadgeContainer.isVisible = true

            if (entry.isFolder) {
                val recentEntry = entry.asRecentPathEntry()
                val storage = storagePresentationFor(ctx, recentEntry)
                val title = resolvedRecentFolderTitle(recentEntry)
                bindFolderRow(
                    row = row,
                    ctx = ctx,
                    iconRes = folderRowIconRes(recentEntry.path, isPinned = true),
                    title = title,
                    subtitle = folderRowSubtitle(recentEntry, storage),
                    storageIconRes = storageIconRes(storage.icon)
                )
                row.rowRoot.setOnClickListener { host?.onOpenFolder(entry.path) }
                row.rowRoot.setOnLongClickListener {
                    showPinnedEntryMenu(row.btnRowMore, entry, title)
                    true
                }
                row.btnRowMore.setOnClickListener { anchor ->
                    showPinnedEntryMenu(anchor, entry, title)
                }
            } else {
                val recentEntry = entry.asRecentPathEntry()
                val storage = storagePresentationFor(ctx, recentEntry)
                val isPlaying = host?.isCurrentTrack(entry.path) == true
                val model = buildTrackRowModel(
                    entry = recentEntry,
                    cachedTitle = entry.title,
                    cachedArtist = entry.artist,
                    decoderName = entry.decoderName,
                    storage = storage,
                    subtuneIndex = entry.subtuneIndex,
                    preferPlaylistIcon = false
                )
                bindFileRow(row, ctx, model, isPlaying)
                bindArtworkAsync(entry.path, entry.artworkThumbnailCacheKey, row.ivRowArtwork, row.ivRowIcon)
                row.rowRoot.setOnClickListener { host?.onPlayFile(entry.path, entry.title, entry.artist) }
                row.rowRoot.setOnLongClickListener {
                    showPinnedEntryMenu(row.btnRowMore, entry, model.title)
                    true
                }
                row.btnRowMore.setOnClickListener { anchor ->
                    showPinnedEntryMenu(anchor, entry, model.title)
                }
            }
            parent.addView(row.root)
        }
    }

    private fun renderRecentFoldersSection(entries: List<RecentPathEntry>) {
        val sig = entries
        if (sig == lastFoldersSignature && binding.containerRecentFolderColumns.childCount > 0) return
        lastFoldersSignature = sig
        binding.sectionRecentFolders.isVisible = entries.isNotEmpty()
        val ctx = binding.root.context
        val keys = entries.map { "${it.locationId.orEmpty()}|${it.path}" }
        if (folderInsertState.update(keys)) scheduleInsertFlagClear(folderInsertState)
        populateColumns(binding.containerRecentFolderColumns, entries) { parent, rowIndex, itemIndex, entry ->
            val row = ItemHomeGroupedRowBinding.inflate(layoutInflater, parent, false)
            bindDivider(row, rowIndex > 0, ctx)
            row.pinBadgeContainer.isVisible = false

            val storage = storagePresentationFor(ctx, entry)
            val title = resolvedRecentFolderTitle(entry)
            bindFolderRow(
                row = row,
                ctx = ctx,
                iconRes = folderRowIconRes(entry.path, isPinned = false),
                title = title,
                subtitle = folderRowSubtitle(entry, storage),
                storageIconRes = storageIconRes(storage.icon)
            )
            row.rowRoot.setOnClickListener { host?.onOpenFolder(entry.path) }
            row.rowRoot.setOnLongClickListener {
                showRecentFolderMenu(row.btnRowMore, entry, title)
                true
            }
            row.btnRowMore.setOnClickListener { anchor ->
                showRecentFolderMenu(anchor, entry, title)
            }
            val key = keys[itemIndex]
            if (key in folderInsertState.activeInserted || key == folderInsertState.activePromoted) {
                pendingRecentAnimations.add(row.root to 0f)
            }
            if (!homeIntroPlayed) introViews.add(row.root to (3 + itemIndex))
            parent.addView(row.root)
        }
    }

    private fun recentFileRowKey(entry: RecentPathEntry, perSubtune: Boolean): String {
        val rowKey = "${entry.locationId.orEmpty()}|${entry.path}"
        return if (perSubtune) "$rowKey|${entry.subtuneIndex ?: 0}" else rowKey
    }

    private fun renderRecentFilesSection(
        entries: List<RecentPathEntry>,
        perSubtune: Boolean,
        recentFolderCount: Int
    ) {
        val playback = host?.currentPlaybackMetadata()
        val liveTitle = playback?.first.orEmpty().trim()
        val liveArtist = playback?.second.orEmpty().trim()
        val liveMetadataReady = liveTitle.isNotBlank() || liveArtist.isNotBlank()
        val currentFlags = entries.map {
            host?.isCurrentTrack(it.path, if (perSubtune) it.subtuneIndex ?: 0 else null) == true
        }
        val sig = listOf(entries, perSubtune, favoriteSources, currentFlags, liveTitle, liveArtist)
        if (sig == lastFilesSignature && binding.containerRecentFileColumns.childCount > 0) return
        lastFilesSignature = sig
        binding.sectionRecentFiles.isVisible = entries.isNotEmpty()
        val ctx = binding.root.context
        val now = SystemClock.uptimeMillis()
        val keys = entries.map { recentFileRowKey(it, perSubtune) }
        if (fileInsertState.update(keys)) scheduleInsertFlagClear(fileInsertState)
        populateColumns(binding.containerRecentFileColumns, entries) { parent, rowIndex, itemIndex, entry ->
            val row = ItemHomeGroupedRowBinding.inflate(layoutInflater, parent, false)
            bindDivider(row, rowIndex > 0, ctx)
            row.pinBadgeContainer.isVisible = false

            val storage = storagePresentationFor(ctx, entry)
            val subtuneIndex = if (perSubtune) entry.subtuneIndex ?: 0 else null
            val isCurrent = host?.isCurrentTrack(entry.path, subtuneIndex) == true
            val rowKey = recentFileRowKey(entry, perSubtune)
            val useLiveMetadata = isCurrent && !entry.isPlaylist
            if (useLiveMetadata && liveMetadataReady) {
                liveMetadataSnapshots[rowKey] = liveTitle to liveArtist
            }
            if (useLiveMetadata) {
                val startedAt = liveMetadataStartedAt.getOrPut(rowKey) { now }
                if (liveMetadataReady) {
                    val elapsed = now - startedAt
                    if (elapsed >= LIVE_METADATA_SWAP_DELAY_MS) {
                        val signature = liveTitle to liveArtist
                        if (persistedMetadataSnapshots[rowKey] != signature) {
                            persistedMetadataSnapshots[rowKey] = signature
                            host?.onPersistRecentFileMetadata(
                                path = entry.path,
                                locationId = entry.locationId,
                                sourceNodeId = entry.sourceNodeId,
                                isPlaylist = entry.isPlaylist,
                                title = liveTitle,
                                artist = liveArtist
                            )
                        }
                    } else if (!liveMetadataRefreshScheduled) {
                        liveMetadataRefreshScheduled = true
                        viewLifecycleOwner.lifecycleScope.launch {
                            delay(LIVE_METADATA_SWAP_DELAY_MS - elapsed)
                            liveMetadataRefreshScheduled = false
                            if (_binding != null && isAdded) reloadFromStorage()
                        }
                    }
                }
            } else {
                liveMetadataStartedAt.remove(rowKey)
            }
            val snapshot = liveMetadataSnapshots[rowKey]
            val displayTitle = if (useLiveMetadata && liveMetadataReady) {
                liveTitle
            } else {
                snapshot?.first ?: entry.title.orEmpty()
            }
            val displayArtist = if (useLiveMetadata && liveMetadataReady) {
                liveArtist
            } else {
                snapshot?.second ?: entry.artist.orEmpty()
            }
            val model = buildTrackRowModel(
                entry = entry,
                cachedTitle = displayTitle,
                cachedArtist = displayArtist,
                decoderName = entry.decoderName,
                storage = storage,
                subtuneIndex = subtuneIndex,
                preferPlaylistIcon = true
            )
            bindFileRow(row, ctx, model, isCurrent)
            bindArtworkAsync(entry.path, entry.artworkThumbnailCacheKey, row.ivRowArtwork, row.ivRowIcon)
            row.rowRoot.setOnClickListener { host?.onPlayFile(entry.path, entry.title, entry.artist) }
            row.rowRoot.setOnLongClickListener {
                showRecentFileMenu(row.btnRowMore, entry, model.title)
                true
            }
            row.btnRowMore.setOnClickListener { anchor ->
                showRecentFileMenu(anchor, entry, model.title)
            }
            val key = keys[itemIndex]
            if (itemIndex == 0 && fileInsertState.activePromoted == key) {
                pendingRecentAnimations.add(row.root to RECENT_PROMOTE_INITIAL_FRACTION)
            }
            if (!homeIntroPlayed) introViews.add(row.root to (3 + recentFolderCount + itemIndex))
            parent.addView(row.root)
        }
    }

    private class QuickActionSpec(
        val title: String,
        val iconRes: Int,
        val containerColorAttr: Int,
        val contentColorAttr: Int,
        val order: Int,
        val onClick: () -> Unit
    )

    private fun buildQuickActions() {
        val container = binding.quickActionsContainer
        container.removeAllViews()
        val ctx = container.context
        val density = resources.displayMetrics.density
        val availableDp = resources.configuration.screenWidthDp - 40
        val specs = listOf(
            QuickActionSpec(
                title = "Files",
                iconRes = R.drawable.ic_folder,
                containerColorAttr = com.google.android.material.R.attr.colorPrimaryContainer,
                contentColorAttr = com.google.android.material.R.attr.colorOnPrimaryContainer,
                order = 0
            ) { host?.onOpenFiles() },
            QuickActionSpec(
                title = "Library",
                iconRes = R.drawable.ic_library_music,
                containerColorAttr = com.google.android.material.R.attr.colorSecondaryContainer,
                contentColorAttr = com.google.android.material.R.attr.colorOnSecondaryContainer,
                order = 1
            ) { host?.onOpenLibrary() },
            QuickActionSpec(
                title = "Network",
                iconRes = R.drawable.ic_public,
                containerColorAttr = com.google.android.material.R.attr.colorTertiaryContainer,
                contentColorAttr = com.google.android.material.R.attr.colorOnTertiaryContainer,
                order = 2
            ) { host?.onOpenNetwork() }
        )
        val gapPx = (10 * density).toInt()
        val cardHeightPx = (108 * density).toInt()

        fun makeCard(spec: QuickActionSpec): View {
            val card = ItemHomeQuickActionCardBinding.inflate(layoutInflater, container, false)
            card.tvQuickActionTitle.text = spec.title
            card.ivQuickActionIcon.setImageResource(spec.iconRes)
            card.quickActionChip.setCardBackgroundColor(
                MaterialColors.getColor(ctx, spec.containerColorAttr, 0)
            )
            card.ivQuickActionIcon.setColorFilter(
                MaterialColors.getColor(ctx, spec.contentColorAttr, 0)
            )
            card.quickActionCard.setOnClickListener { spec.onClick() }
            if (!homeIntroPlayed) introViews.add(card.root to spec.order)
            return card.root
        }

        fun addRow(cards: List<View>, trailingSpacerCount: Int) {
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            cards.forEachIndexed { index, card ->
                val lp = LinearLayout.LayoutParams(0, cardHeightPx, 1f)
                if (index > 0) lp.marginStart = gapPx
                row.addView(card, lp)
            }
            repeat(trailingSpacerCount) {
                val spacer = View(ctx)
                row.addView(
                    spacer,
                    LinearLayout.LayoutParams(0, 1, 1f).apply { marginStart = gapPx }
                )
            }
            container.addView(
                row,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }

        if (availableDp >= 600) {
            // Compose lays quick actions out on a four-slot grid on wide screens.
            addRow(specs.map(::makeCard), trailingSpacerCount = 1)
        } else {
            addRow(specs.take(2).map(::makeCard), trailingSpacerCount = 0)
            val networkRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            networkRow.addView(
                makeCard(specs[2]),
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    cardHeightPx
                )
            )
            container.addView(
                networkRow,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = gapPx }
            )
        }
    }

    private fun <T> populateColumns(
        container: LinearLayout,
        items: List<T>,
        renderRow: (parent: LinearLayout, rowIndex: Int, itemIndex: Int, item: T) -> Unit
    ) {
        container.removeAllViews()
        if (items.isEmpty()) return
        val density = resources.displayMetrics.density
        val availableDp = resources.configuration.screenWidthDp - 40
        val gridColumns = when {
            availableDp < 600 -> 1
            availableDp < 1000 -> 2
            else -> 3
        }
        val spacingPx = (8 * density).toInt()
        val availablePx = (availableDp * density).toInt()
        val cellWidthPx = (availablePx - spacingPx * (gridColumns - 1)) / gridColumns
        val columnCount = gridColumns.coerceAtMost(items.size).coerceAtLeast(1)
        splitIntoColumns(items, columnCount).forEachIndexed { columnIndex, columnItems ->
            val columnBinding = ItemHomeSectionColumnBinding.inflate(layoutInflater, container, false)
            val lp = LinearLayout.LayoutParams(cellWidthPx, ViewGroup.LayoutParams.WRAP_CONTENT)
            if (columnIndex > 0) lp.marginStart = spacingPx
            container.addView(columnBinding.root, lp)
            columnItems.forEachIndexed { rowIndex, (itemIndex, item) ->
                renderRow(columnBinding.sectionColumn, rowIndex, itemIndex, item)
            }
        }
    }

    private fun bindDivider(row: ItemHomeGroupedRowBinding, visible: Boolean, ctx: Context) {
        row.rowDivider.isVisible = visible
        if (!visible) return
        val color = MaterialColors.getColor(ctx, com.google.android.material.R.attr.colorOnSurface, 0)
        row.rowDivider.setBackgroundColor(
            ColorUtils.setAlphaComponent(color, (0.08f * 255f).roundToInt())
        )
    }

    private fun bindFolderRow(
        row: ItemHomeGroupedRowBinding,
        ctx: Context,
        iconRes: Int,
        title: String,
        subtitle: String,
        storageIconRes: Int
    ) {
        val chipBg = MaterialColors.getColor(ctx, com.google.android.material.R.attr.colorPrimaryContainer, 0)
        val chipTint = MaterialColors.getColor(ctx, com.google.android.material.R.attr.colorOnPrimaryContainer, 0)
        row.iconChipContainer.setCardBackgroundColor(chipBg)
        row.ivRowArtwork.isVisible = false
        row.ivRowIcon.setImageResource(iconRes)
        row.ivRowIcon.setColorFilter(chipTint)
        row.ivRowIcon.isVisible = true
        row.tvRowTitle.text = title
        SiliconTypeface.applyWeight(row.tvRowTitle, 500, "title-small", 500)
        row.tvRowTitle.setTextColor(
            MaterialColors.getColor(ctx, com.google.android.material.R.attr.colorOnSurface, 0)
        )
        row.ivStorageIcon.setImageResource(storageIconRes)
        row.tvRowSubtitle.text = subtitle
        row.playingBadgeContainer.isVisible = false
    }

    private fun bindFileRow(
        row: ItemHomeGroupedRowBinding,
        ctx: Context,
        model: TrackRowModel,
        isPlaying: Boolean
    ) {
        val chipBg = MaterialColors.getColor(ctx, com.google.android.material.R.attr.colorSecondaryContainer, 0)
        val chipTint = MaterialColors.getColor(ctx, com.google.android.material.R.attr.colorOnSecondaryContainer, 0)
        row.iconChipContainer.setCardBackgroundColor(chipBg)
        row.ivRowArtwork.isVisible = false
        row.ivRowIcon.setImageResource(model.mainIconRes)
        row.ivRowIcon.setColorFilter(chipTint)
        row.ivRowIcon.isVisible = true
        row.tvRowTitle.text = model.title
        SiliconTypeface.applyWeight(row.tvRowTitle, if (isPlaying) 700 else 400, "title-small", 500)
        val titleColorAttr = if (isPlaying) {
            androidx.appcompat.R.attr.colorPrimary
        } else {
            com.google.android.material.R.attr.colorOnSurface
        }
        row.tvRowTitle.setTextColor(MaterialColors.getColor(ctx, titleColorAttr, 0))
        row.ivStorageIcon.setImageResource(model.subtitleIconRes)
        row.tvRowSubtitle.text = model.subtitle
        row.playingBadgeContainer.isVisible = isPlaying
    }

    private data class TrackRowModel(
        val title: String,
        val subtitle: CharSequence,
        val mainIconRes: Int,
        val subtitleIconRes: Int
    )

    private fun buildTrackRowModel(
        entry: RecentPathEntry,
        cachedTitle: String?,
        cachedArtist: String?,
        decoderName: String?,
        storage: StoragePresentation,
        subtuneIndex: Int?,
        preferPlaylistIcon: Boolean
    ): TrackRowModel {
        val archiveSource = parseArchiveSourceId(entry.path)
        val trackFile = if (archiveSource != null) {
            File(archiveSource.entryPath)
        } else {
            val normalized = normalizeSourceIdentity(entry.path) ?: entry.path
            resolveDisplayFile(normalized)
        }
        val playlistSourceFile = entry.playlistSourceHint?.let { hint ->
            val normalized = normalizeSourceIdentity(hint) ?: hint
            resolveDisplayFile(normalized)
        }
        val iconSourceFile = if (entry.isPlaylist) playlistSourceFile ?: trackFile else trackFile
        val extensionLabel = if (entry.isPlaylist) {
            val sourceExtension = inferredPrimaryExtensionForName(playlistSourceFile?.name.orEmpty())?.uppercase()
            val playlistExtension = inferredPrimaryExtensionForName(trackFile.name)?.uppercase() ?: "PLAYLIST"
            if (!sourceExtension.isNullOrBlank() && sourceExtension != playlistExtension) {
                "$sourceExtension on $playlistExtension"
            } else {
                playlistExtension
            }
        } else {
            inferredPrimaryExtensionForName(trackFile.name)?.uppercase() ?: "UNKNOWN"
        }
        val fallback = inferredDisplayTitleForName(trackFile.name)
        val display = buildRecentTrackDisplay(
            title = cachedTitle.orEmpty().trim(),
            artist = cachedArtist.orEmpty().trim(),
            fallback = fallback
        )
        val subtitleText = buildString {
            append(storage.label)
            storage.qualifier?.takeIf { it.isNotBlank() }?.let {
                append(" • ")
                append(it)
            }
            append(" • ")
            append(extensionLabel)
            if (subtuneIndex != null) {
                append(" • Subtune ${subtuneIndex + 1}")
            }
            if (display.includeFilenameInSubtitle) {
                append(" • ")
                append(fallback)
            }
        }
        val subtitle: CharSequence = if (isNetworkStorage(storage.icon)) {
            boldLeadingSourceToken(subtitleText)
        } else {
            subtitleText
        }
        val subtitleIconRes = when {
            preferPlaylistIcon && entry.isPlaylist -> R.drawable.ic_library_music
            archiveSource != null -> R.drawable.ic_folder_zip
            else -> storageIconRes(storage.icon)
        }
        return TrackRowModel(
            title = display.primaryText,
            subtitle = subtitle,
            mainIconRes = placeholderArtworkDrawableResIdForFile(iconSourceFile, decoderName),
            subtitleIconRes = subtitleIconRes
        )
    }

    private fun resolveDisplayFile(sourcePath: String): File {
        if (sourcePath.startsWith("file:", ignoreCase = true)) {
            val path = sourcePath.removePrefix("file://").removePrefix("file:")
            return File(path)
        }
        val schemeIndex = sourcePath.indexOf("://")
        if (schemeIndex > 0) {
            val leaf = sourceLeafNameForDisplay(sourcePath)?.trim()?.takeIf { it.isNotBlank() }
            return File(leaf ?: sourcePath)
        }
        return File(sourcePath)
    }

    private fun isNetworkStorage(icon: ImageVector): Boolean {
        val name = icon.name.substringAfterLast('.').substringAfterLast('/')
        return name == "world_code" || name == "smb_share" || name == "Public"
    }

    private fun boldLeadingSourceToken(label: String): CharSequence {
        val trimmed = label.trim()
        if (trimmed.isEmpty()) return label
        val splitIndex = trimmed.indexOfFirst { it == ' ' || it == '(' }.let { idx ->
            if (idx < 0) trimmed.length else idx
        }
        val token = trimmed.substring(0, splitIndex)
        val suffix = trimmed.substring(splitIndex)
        return SpannableStringBuilder()
            .append(token, TypefaceSpan("sans-serif-medium"), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            .append(suffix)
    }

    private fun storagePresentationFor(ctx: Context, entry: RecentPathEntry): StoragePresentation {
        return runCatching {
            storagePresentationForEntry(ctx, entry, storageDescriptors, networkNodes)
        }.getOrElse {
            StoragePresentation("Unknown storage", Icons.Default.Folder)
        }
    }

    private fun storageIconRes(icon: ImageVector): Int {
        val name = icon.name.substringAfterLast('.').substringAfterLast('/')
        return when (name) {
            "LibraryMusic" -> R.drawable.ic_library_music
            "PhoneAndroid", "TabletAndroid" -> R.drawable.ic_smartphone
            "SdCard" -> R.drawable.ic_sd_card
            "Usb" -> R.drawable.ic_usb
            "smb_share" -> R.drawable.ic_smb_share
            "world_code", "Public" -> R.drawable.ic_public
            else -> R.drawable.ic_folder
        }
    }

    private fun folderRowIconRes(path: String, isPinned: Boolean): Int {
        if (isPinned) {
            if (path == "playlist://$FAVORITES_PLAYLIST_ID") return R.drawable.ic_star_filled
            if (path.startsWith("playlist://")) return R.drawable.ic_library_music
        }
        if (isArchiveLogicalFolderPath(path)) return R.drawable.ic_folder_zip
        if (parseSmbSourceSpecFromInput(path) != null) return R.drawable.ic_smb_share
        if (parseHttpSourceSpecFromInput(path) != null) return R.drawable.ic_public
        return R.drawable.ic_folder
    }

    private fun folderRowSubtitle(entry: RecentPathEntry, storage: StoragePresentation): String {
        val archiveName = parseArchiveLogicalPath(entry.path)
            ?.takeIf { it.second != null }
            ?.first
            ?.let { sourceLeafNameForDisplay(it) }
            ?.takeIf { it.isNotBlank() }
        return if (archiveName != null) "${storage.label} • $archiveName" else storage.label
    }

    private fun resolvedRecentFolderTitle(entry: RecentPathEntry): String {
        if (entry.path.startsWith("playlist://")) {
            return entry.title?.trim()?.takeUnless { it.isEmpty() } ?: "Playlist"
        }
        val fallback = folderTitleForDisplay(entry.path)
        val title = entry.title?.trim().takeUnless { it.isNullOrBlank() } ?: return fallback
        parseSmbSourceSpecFromInput(entry.path)?.let { smbSpec ->
            val isHostRoot = smbSpec.share.isBlank() && smbSpec.path.isNullOrBlank()
            return if (isHostRoot) title else fallback
        }
        parseHttpSourceSpecFromInput(entry.path)?.let { httpSpec ->
            val isRoot = normalizeHttpPath(httpSpec.path) == "/"
            return if (isRoot) title else fallback
        }
        return fallback
    }

    private fun bindArtworkAsync(
        sourcePath: String,
        cacheKey: String?,
        artworkView: ImageView,
        fallbackIconView: ImageView
    ) {
        val ctx = context ?: return
        val memKey = cacheKey?.takeIf { it.isNotBlank() } ?: sourcePath
        thumbCache.get(memKey)?.takeUnless { it.isRecycled }?.let { bmp ->
            artworkView.setImageBitmap(bmp)
            artworkView.isVisible = true
            fallbackIconView.isVisible = false
            return
        }
        artworkView.tag = sourcePath
        viewLifecycleOwner.lifecycleScope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                val resolvedKey = cacheKey?.takeIf { it.isNotBlank() }
                    ?: runCatching { ensureRecentArtworkThumbnailCached(ctx, sourcePath) }.getOrNull()
                val file = resolvedKey?.let { recentArtworkThumbnailFile(ctx, it) }
                file?.let { runCatching { BitmapFactory.decodeFile(it.absolutePath) }.getOrNull() }
            }
            if (!isAdded || _binding == null || artworkView.tag != sourcePath) return@launch
            if (bitmap != null && !bitmap.isRecycled) {
                thumbCache.put(memKey, bitmap)
                artworkView.setImageBitmap(bitmap)
                artworkView.isVisible = true
                fallbackIconView.isVisible = false
            }
        }
    }

    private fun showPinnedEntryMenu(anchor: View, entry: HomePinnedEntry, title: String) {
        val isPlaylistPinned = entry.path.startsWith("playlist://")
        val menuItems = if (entry.isFolder) {
            buildList {
                if (isPlaylistPinned) {
                    add(SiliconPopupMenu.Entry.Action("Play", iconRes = R.drawable.ic_play_arrow) {
                        host?.onOpenFolder(entry.path)
                    })
                    add(SiliconPopupMenu.Entry.Action("Play with\u2026", iconRes = R.drawable.ic_tune) {
                        host?.onPlayWithFile(entry.path, title)
                    })
                }
                add(
                    SiliconPopupMenu.Entry.Action(
                        label = if (isPlaylistPinned) "Open playlist" else "Open location",
                        iconRes = if (isPlaylistPinned) R.drawable.ic_library_music else R.drawable.ic_folder
                    ) { host?.onOpenFolder(entry.path) }
                )
                add(
                    SiliconPopupMenu.Entry.Action(
                        label = if (isPlaylistPinned) "Unpin playlist" else "Unpin folder",
                        iconRes = R.drawable.ic_push_pin
                    ) { removePinnedEntry(entry.path, isFolder = true) }
                )
                if (!isPlaylistPinned) {
                    add(SiliconPopupMenu.Entry.Action("Copy path", iconRes = R.drawable.ic_content_copy) {
                        copyTextToClipboard(entry.path)
                    })
                }
            }
        } else {
            val isFav = favoriteSources.contains(entry.path)
            val canShare = File(entry.path).isFile
            val isPlaylistFile = isSupportedPlaylistFileName(File(entry.path).name)
            buildList {
                add(SiliconPopupMenu.Entry.Action("Play", iconRes = R.drawable.ic_play_arrow) {
                    host?.onPlayFile(entry.path, entry.title, entry.artist)
                })
                if (!isPlaylistFile) {
                    add(SiliconPopupMenu.Entry.Action("Play with\u2026", iconRes = R.drawable.ic_tune) {
                        host?.onPlayWithFile(entry.path, title)
                    })
                }
                add(SiliconPopupMenu.Entry.Action("Open location", iconRes = R.drawable.ic_folder) {
                    host?.onOpenFileLocation(entry.path)
                })
                add(SiliconPopupMenu.Entry.Action("Add to playlist\u2026", iconRes = R.drawable.ic_playlist_add) {
                    host?.onAddFileToPlaylist(entry.path, title)
                })
                add(SiliconPopupMenu.Entry.Action("Export audio", iconRes = R.drawable.ic_file_download) {
                    host?.onExportAudioFile(entry.path, title)
                })
                add(
                    SiliconPopupMenu.Entry.Action(
                        label = if (isFav) "Remove from favorites" else "Add to favorites",
                        iconRes = if (isFav) R.drawable.ic_star_filled else R.drawable.ic_star_outline,
                        tintIconPrimary = true
                    ) {
                        host?.onToggleFavoriteFile(entry.path, title)
                        reloadFromStorage()
                    }
                )
                add(SiliconPopupMenu.Entry.Action("Unpin file", iconRes = R.drawable.ic_push_pin) {
                    removePinnedEntry(entry.path, isFolder = false)
                })
                add(
                    SiliconPopupMenu.Entry.Action(
                        label = "Share file",
                        iconRes = R.drawable.ic_share,
                        enabled = canShare
                    ) { shareLocalFile(entry.path) }
                )
                add(SiliconPopupMenu.Entry.Action("Copy URL/path", iconRes = R.drawable.ic_content_copy) {
                    copyTextToClipboard(entry.path)
                })
            }
        }
        SiliconPopupMenu.show(anchor, menuItems)
    }

    private fun showRecentFolderMenu(anchor: View, entry: RecentPathEntry, title: String) {
        SiliconPopupMenu.show(
            anchor,
            listOf(
                SiliconPopupMenu.Entry.Action("Open location", iconRes = R.drawable.ic_folder) {
                    host?.onOpenFolder(entry.path)
                },
                SiliconPopupMenu.Entry.Action("Delete from recents", iconRes = R.drawable.ic_delete) {
                    removeRecentEntry(AppPreferenceKeys.RECENT_FOLDERS, entry.path)
                },
                SiliconPopupMenu.Entry.Action("Pin folder to home", iconRes = R.drawable.ic_push_pin) {
                    pinEntryToHome(entry, isFolder = true, fallbackTitle = title)
                },
                SiliconPopupMenu.Entry.Action("Copy path", iconRes = R.drawable.ic_content_copy) {
                    copyTextToClipboard(entry.path)
                }
            )
        )
    }

    private fun showRecentFileMenu(anchor: View, entry: RecentPathEntry, title: String) {
        val isFav = favoriteSources.contains(entry.path)
        val canShare = File(entry.path).isFile
        val isPlaylistFile = entry.isPlaylist || isSupportedPlaylistFileName(File(entry.path).name)
        val items = buildList {
            add(SiliconPopupMenu.Entry.Action("Play", iconRes = R.drawable.ic_play_arrow) {
                host?.onPlayFile(entry.path, entry.title, entry.artist)
            })
            if (entry.isPlaylist || !isPlaylistFile) {
                add(SiliconPopupMenu.Entry.Action("Play with\u2026", iconRes = R.drawable.ic_tune) {
                    host?.onPlayWithFile(entry.path, title)
                })
            }
            add(SiliconPopupMenu.Entry.Action("Open location", iconRes = R.drawable.ic_folder) {
                host?.onOpenFileLocation(entry.path)
            })
            if (!entry.isPlaylist) {
                add(SiliconPopupMenu.Entry.Action("Add to playlist\u2026", iconRes = R.drawable.ic_playlist_add) {
                    host?.onAddFileToPlaylist(entry.path, title)
                })
                add(SiliconPopupMenu.Entry.Action("Export audio", iconRes = R.drawable.ic_file_download) {
                    host?.onExportAudioFile(entry.path, title)
                })
                add(
                    SiliconPopupMenu.Entry.Action(
                        label = if (isFav) "Remove from favorites" else "Add to favorites",
                        iconRes = if (isFav) R.drawable.ic_star_filled else R.drawable.ic_star_outline,
                        tintIconPrimary = true
                    ) {
                        host?.onToggleFavoriteFile(entry.path, title)
                        reloadFromStorage()
                    }
                )
            }
            add(SiliconPopupMenu.Entry.Action("Delete from recents", iconRes = R.drawable.ic_delete) {
                removeRecentEntry(AppPreferenceKeys.RECENT_PLAYED_FILES, entry.path)
            })
            add(SiliconPopupMenu.Entry.Action("Pin file to home", iconRes = R.drawable.ic_push_pin) {
                pinEntryToHome(entry, isFolder = false, fallbackTitle = title)
            })
            add(
                SiliconPopupMenu.Entry.Action(
                    label = "Share file",
                    iconRes = R.drawable.ic_share,
                    enabled = canShare
                ) { shareLocalFile(entry.path) }
            )
            add(SiliconPopupMenu.Entry.Action("Copy URL/path", iconRes = R.drawable.ic_content_copy) {
                copyTextToClipboard(entry.path)
            })
        }
        SiliconPopupMenu.show(anchor, items)
    }

    private fun showSectionClearMenu(anchor: View, confirmTitle: String, onClear: () -> Unit) {
        SiliconPopupMenu.show(
            anchor,
            listOf(
                SiliconPopupMenu.Entry.Action(
                    label = "Clear all",
                    iconRes = R.drawable.ic_delete
                ) {
                    MaterialAlertDialogBuilder(requireContext())
                        .setTitle(confirmTitle)
                        .setPositiveButton("Clear all") { _, _ -> onClear() }
                        .setNegativeButton("Cancel", null)
                        .show()
                }
            )
        )
    }

    private fun removePinnedEntry(path: String, isFolder: Boolean) {
        val ctx = context ?: return
        val prefs = ctx.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
        val configDir = DomainStoreDirs.configDir ?: ctx.filesDir
        val existing = readPinnedHomeEntries(configDir = configDir, maxItems = PINNED_HOME_ENTRIES_LIMIT, legacyPrefs = prefs)
        val updated = existing.filterNot { it.path == path && it.isFolder == isFolder }
        writePinnedHomeEntries(configDir = configDir, entries = updated, maxItems = PINNED_HOME_ENTRIES_LIMIT)
        reloadFromStorage()
    }

    private fun pinEntryToHome(entry: RecentPathEntry, isFolder: Boolean, fallbackTitle: String) {
        val ctx = context ?: return
        val prefs = ctx.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
        val configDir = DomainStoreDirs.configDir ?: ctx.filesDir
        val existing = readPinnedHomeEntries(configDir = configDir, maxItems = PINNED_HOME_ENTRIES_LIMIT, legacyPrefs = prefs)
        val pinned = HomePinnedEntry(
            path = entry.path,
            isFolder = isFolder,
            locationId = entry.locationId,
            sourceNodeId = entry.sourceNodeId,
            title = entry.title ?: fallbackTitle,
            artist = entry.artist,
            decoderName = entry.decoderName,
            artworkThumbnailCacheKey = entry.artworkThumbnailCacheKey
        )
        val updated = (listOf(pinned) + existing.filterNot { it.path == entry.path && it.isFolder == isFolder })
            .take(PINNED_HOME_ENTRIES_LIMIT)
        writePinnedHomeEntries(configDir = configDir, entries = updated, maxItems = PINNED_HOME_ENTRIES_LIMIT)
        Toast.makeText(ctx, "Pinned to home", Toast.LENGTH_SHORT).show()
        reloadFromStorage()
    }

    private fun removeRecentEntry(prefKey: String, path: String) {
        val ctx = context ?: return
        val prefs = ctx.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
        val configDir = DomainStoreDirs.configDir ?: ctx.filesDir
        val limit = if (prefKey == AppPreferenceKeys.RECENT_FOLDERS) {
            prefs.getInt(AppPreferenceKeys.RECENT_FOLDERS_LIMIT, RECENT_FOLDERS_LIMIT_DEFAULT)
        } else {
            prefs.getInt(AppPreferenceKeys.RECENT_PLAYED_FILES_LIMIT, RECENT_FILES_LIMIT_DEFAULT)
        }.coerceAtLeast(1)
        val existing = readRecentEntries(configDir, prefKey, limit, prefs)
        val updated = existing.filterNot { it.path == path }
        writeRecentEntries(configDir = configDir, key = prefKey, entries = updated, maxItems = limit, perSubtuneRows = false)
        reloadFromStorage()
    }

    private fun copyTextToClipboard(value: String) {
        val ctx = context ?: return
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText("Path", value))
        Toast.makeText(ctx, "Copied to clipboard", Toast.LENGTH_SHORT).show()
    }

    private fun shareLocalFile(path: String) {
        val ctx = context ?: return
        val file = File(path)
        if (!file.isFile) return
        runCatching {
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "audio/*"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Share file"))
        }.onFailure {
            Toast.makeText(ctx, "Unable to share file", Toast.LENGTH_SHORT).show()
        }
    }

    private fun clearDomainFile(prefKey: String) {
        val ctx = context ?: return
        val prefs = ctx.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().remove(prefKey).apply()
        val configDir = DomainStoreDirs.configDir ?: ctx.filesDir
        val fileName = when (prefKey) {
            AppPreferenceKeys.PINNED_HOME_ENTRIES -> "pinned.json"
            AppPreferenceKeys.RECENT_FOLDERS -> "recent-folders.json"
            AppPreferenceKeys.RECENT_PLAYED_FILES -> "recent-files.json"
            else -> return
        }
        runCatching { File(configDir, fileName).delete() }
    }

    private fun applyBottomPadding() {
        val baseBottom = (16 * resources.displayMetrics.density).toInt()
        binding.homeScrollView.setPadding(
            binding.homeScrollView.paddingLeft,
            binding.homeScrollView.paddingTop,
            binding.homeScrollView.paddingRight,
            baseBottom + bottomPaddingPx
        )
    }
}
