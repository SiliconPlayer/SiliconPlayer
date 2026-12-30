package com.flopster101.siliconplayer.ui.xml.browser

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.os.Bundle
import android.os.Environment
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.isVisible
import androidx.core.widget.ImageViewCompat
import androidx.core.widget.doAfterTextChanged
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import androidx.interpolator.view.animation.LinearOutSlowInInterpolator
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.ui.xml.common.XmlAnimationScaleFragment
import com.flopster101.siliconplayer.databinding.FragmentFileBrowserBinding
import com.flopster101.siliconplayer.ExportFileItem
import com.flopster101.siliconplayer.session.exportFilesToTree
import com.flopster101.siliconplayer.ui.screens.BrowserInfoEntry
import com.flopster101.siliconplayer.ui.screens.buildBrowserInfoFields
import com.flopster101.siliconplayer.ui.screens.readTextPreviewContent
import com.flopster101.siliconplayer.ui.xml.common.SiliconPopupMenu
import com.flopster101.siliconplayer.ui.xml.common.SiliconTypeface
import com.flopster101.siliconplayer.ui.xml.dialogs.BrowserPreviewXmlDialogs
import com.flopster101.siliconplayer.ui.xml.dialogs.PlaylistXmlDialogs
import com.flopster101.siliconplayer.ui.xml.dialogs.TrackInfoXmlDialog
import com.google.android.material.color.MaterialColors
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class BrowserTransitionDirection {
    NONE,
    FORWARD,
    BACKWARD
}

data class RemoteBrowserHeader(
    val isSmb: Boolean,
    val hostLabel: String,
    val iconRes: Int
)

class FileBrowserXmlFragment : XmlAnimationScaleFragment() {

    interface Host : BrowserEntryAdapter.Callbacks {
        fun onNavigateUp()
        fun onDirectoryTreeClick()
        fun onOpenStorageRoot(dir: File) {}
        fun onRefresh()
        fun onSearchQueryChanged(query: String)
        fun onGoHome() {}
        fun onOpenUrlOrPath() {}
        fun onOpenSettings() {}
        fun onDeleteSelectedFiles(paths: List<String>) {}
        fun onShowEntryMenu(item: BrowserEntryUiItem, anchor: View): Boolean = false
        fun onShowSelectionActions(items: List<BrowserEntryUiItem>, anchor: View): Boolean = false
    }

    private var _binding: FragmentFileBrowserBinding? = null
    private val binding get() = _binding!!

    var host: Host? = null
    private var currentPathKey: String = ""
    private var isShowingStorageLocations: Boolean = false
    private var isSearchExpanded: Boolean = false
    private var searchAnimator: ValueAnimator? = null
    private val scrollPositions = HashMap<String, Pair<Int, Int>>()
    private val interpolator = FastOutSlowInInterpolator()
    private val fadeInInterpolator = LinearOutSlowInInterpolator()
    private var isSelectionMode: Boolean = false
    private var currentDisplayPath: String = ""
    private val selectedKeys = LinkedHashSet<String>()
    private var selectionAnchorKey: String? = null
    private var pendingExportFiles: List<File> = emptyList()
    private var paneTransitionAnimator: AnimatorSet? = null
    private var isShowingSkeleton: Boolean = false
    private var isShowingRemoteLoading: Boolean = false
    private var lastRemoteLogLineCount: Int = 0
    private var pendingSkeletonRunnable: Runnable? = null
    private var pendingLoadTransition: BrowserTransitionDirection = BrowserTransitionDirection.NONE
    private var remoteHeader: RemoteBrowserHeader? = null
    private var pendingExportCallback: (() -> Unit)? = null

    private val exportTreeLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        val targets = pendingExportFiles
        val doneCallback = pendingExportCallback
        pendingExportFiles = emptyList()
        pendingExportCallback = null
        if (treeUri == null || targets.isEmpty()) {
            doneCallback?.invoke()
            return@registerForActivityResult
        }
        if (!isAdded) {
            doneCallback?.invoke()
            return@registerForActivityResult
        }
        val appContext = requireContext().applicationContext
        lifecycleScope.launch {
            val exportItems = targets.map { ExportFileItem(it) }
            val result = withContext(Dispatchers.IO) {
                exportFilesToTree(appContext, treeUri, exportItems)
            }
            doneCallback?.invoke()
            val prefix = if (remoteHeader != null) "Downloaded" else "Saved"
            Toast.makeText(appContext, "$prefix ${result.exportedCount} file(s)", Toast.LENGTH_SHORT).show()
        }
    }

    private val adapter by lazy {
        BrowserEntryAdapter(object : BrowserEntryAdapter.Callbacks {
            override fun onOpenOrPlay(item: BrowserEntryUiItem) {
                if (isSelectionMode && item.kind != BrowserEntryKind.PARENT_DIRECTORY) {
                    toggleSelection(item)
                } else {
                    host?.onOpenOrPlay(item)
                }
            }
            override fun onPlayWith(item: BrowserEntryUiItem) { host?.onPlayWith(item) }
            override fun onAddToPlaylist(item: BrowserEntryUiItem) { host?.onAddToPlaylist(item) }
            override fun onExportAudio(item: BrowserEntryUiItem) { host?.onExportAudio(item) }
            override fun onToggleFavorite(item: BrowserEntryUiItem) { host?.onToggleFavorite(item) }
            override fun onPinHome(item: BrowserEntryUiItem) { host?.onPinHome(item) }
            override fun onDetails(item: BrowserEntryUiItem) { host?.onDetails(item) }
            override fun onSelect(item: BrowserEntryUiItem) { enterSelectionMode(item) }
            override fun onDelete(item: BrowserEntryUiItem) { host?.onDelete(item) }
            override fun onLongPress(item: BrowserEntryUiItem) { handleEntryLongPress(item) }
        }).also { entryAdapter ->
            entryAdapter.customMenuProvider = { item, anchor ->
                if (host?.onShowEntryMenu(item, anchor) != true) {
                    entryAdapter.showDefaultMenu(item, anchor)
                }
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentFileBrowserBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.rvBrowserEntries.layoutManager = LinearLayoutManager(requireContext())
        binding.rvBrowserEntries.adapter = adapter
        binding.rvBrowserEntries.itemAnimator = null
        binding.rvBrowserEntries.recycledViewPool.setMaxRecycledViews(0, 32)
        adapter.useSelectionOnLongPress = true

        binding.toolbar.setNavigationOnClickListener { host?.onNavigateUp() }
        binding.btnBrowserHome.setOnClickListener { host?.onGoHome() }
        binding.btnBrowserUrl.setOnClickListener { host?.onOpenUrlOrPath() }
        binding.btnBrowserSettings.setOnClickListener { host?.onOpenSettings() }
        binding.btnDirectoryTree.setOnClickListener { showStorageSelectorPopup(binding.tvStorageLabel) }
        binding.btnRefresh.setOnClickListener { triggerRefreshAction() }
        binding.btnRetry.setOnClickListener { triggerRefreshAction() }
        binding.btnSelectionCancel.setOnClickListener { exitSelectionMode() }
        binding.btnSelectionActions.setOnClickListener { showSelectionActionsMenu() }
        binding.btnSelectionToggles.setOnClickListener { showSelectionTogglesMenu() }

        binding.tvStorageInternalPath.text = Environment.getExternalStorageDirectory().absolutePath
        binding.cardStorageHome.setOnClickListener { host?.onGoHome() }
        binding.cardStorageRoot.setOnClickListener {
            host?.onOpenStorageRoot(File("/"))
        }
        binding.cardStorageInternal.setOnClickListener {
            host?.onOpenStorageRoot(Environment.getExternalStorageDirectory())
        }

        binding.swipeRefresh.setProgressBackgroundColorSchemeColor(
            MaterialColors.getColor(binding.swipeRefresh, com.google.android.material.R.attr.colorSurfaceContainerHigh)
        )
        binding.swipeRefresh.setColorSchemeColors(
            MaterialColors.getColor(binding.swipeRefresh, androidx.appcompat.R.attr.colorPrimary)
        )
        binding.swipeRefresh.setOnRefreshListener { triggerRefreshAction(fromSwipe = true) }
        binding.browserScrollbar.attachToRecyclerView(binding.rvBrowserEntries)

        binding.btnSearch.setOnClickListener {
            setSearchExpanded(!isSearchExpanded)
        }
        binding.btnCloseSearch.setOnClickListener {
            setSearchExpanded(false)
        }
        binding.etSearch.doAfterTextChanged { text ->
            host?.onSearchQueryChanged(text?.toString().orEmpty())
        }
        SiliconTypeface.applyWeight(binding.tvStorageLocationsHeader, 600, "title-medium", 600)
        SiliconTypeface.applyWeight(binding.tvRemoteLoadingTitle, 600, "title-small", 600)
        SiliconTypeface.applyWeight(binding.tvErrorTitle, 600, "title-small", 600)
        applyRemoteChrome()
    }

    fun setRemoteMode(header: RemoteBrowserHeader?) {
        remoteHeader = header
        if (_binding != null) applyRemoteChrome()
    }

    private fun applyRemoteChrome() {
        binding.btnRefresh.isVisible = remoteHeader == null
    }

    private fun showStorageSelectorPopup(anchor: View) {
        val remote = remoteHeader
        if (remote != null) {
            val entries = listOf(
                SiliconPopupMenu.Entry.SectionHeader("Storage locations"),
                SiliconPopupMenu.Entry.Action(
                    label = if (remote.isSmb) "SMB server" else "HTTP server",
                    subtitle = remote.hostLabel,
                    iconRes = remote.iconRes,
                    enabled = false
                ) {},
                SiliconPopupMenu.Entry.Divider,
                SiliconPopupMenu.Entry.SectionHeader("Directory tree"),
                SiliconPopupMenu.Entry.Action(
                    label = "Coming soon",
                    enabled = false
                ) {}
            )
            SiliconPopupMenu.show(anchor, entries, minWidthDp = 180)
            return
        }
        val entries = listOf(
            SiliconPopupMenu.Entry.SectionHeader("Storage locations"),
            SiliconPopupMenu.Entry.Action(
                label = "Browser home",
                subtitle = "Storage locations",
                iconRes = R.drawable.ic_home
            ) { showStorageLocations() },
            SiliconPopupMenu.Entry.Action(
                label = "Root",
                subtitle = "/",
                iconRes = R.drawable.ic_tag_hash
            ) {
                host?.onOpenStorageRoot(File("/"))
            },
            SiliconPopupMenu.Entry.Action(
                label = "Internal storage",
                subtitle = Environment.getExternalStorageDirectory().absolutePath,
                iconRes = R.drawable.ic_smartphone
            ) {
                host?.onOpenStorageRoot(Environment.getExternalStorageDirectory())
            },
            SiliconPopupMenu.Entry.Divider,
            SiliconPopupMenu.Entry.SectionHeader("Directory tree"),
            SiliconPopupMenu.Entry.Action(
                label = "Browse directory tree\u2026",
                iconRes = R.drawable.ic_folder
            ) { host?.onDirectoryTreeClick() }
        )
        SiliconPopupMenu.show(anchor, entries, minWidthDp = 180)
    }

    fun isShowingStorageLocations(): Boolean = isShowingStorageLocations

    fun handleBack(): Boolean {
        if (isSelectionMode) {
            exitSelectionMode()
            return true
        }
        return false
    }

    private fun selectedItems(): List<BrowserEntryUiItem> =
        adapter.currentList.filter {
            it.kind != BrowserEntryKind.PARENT_DIRECTORY &&
                it.kind != BrowserEntryKind.SEARCH_EMPTY &&
                selectedKeys.contains(it.key)
        }

    private fun isRegularFileItem(item: BrowserEntryUiItem): Boolean {
        if (item.kind == BrowserEntryKind.PARENT_DIRECTORY ||
            item.kind == BrowserEntryKind.SEARCH_EMPTY ||
            item.kind == BrowserEntryKind.DIRECTORY ||
            item.kind == BrowserEntryKind.ARCHIVE ||
            item.kind == BrowserEntryKind.SMB_SHARE ||
            item.kind == BrowserEntryKind.HTTP_SOURCE
        ) {
            return false
        }
        val file = File(item.key)
        return file.exists() && file.isFile
    }

    private fun applySelectionUi() {
        if (_binding == null) return
        adapter.updateSelection(selectedKeys, isSelectionMode)
        binding.selectionControls.isVisible = isSelectionMode
    }

    fun enterSelectionModeForExternal(item: BrowserEntryUiItem) = enterSelectionMode(item)

    private fun enterSelectionMode(item: BrowserEntryUiItem) {
        if (item.kind == BrowserEntryKind.PARENT_DIRECTORY) return
        isSelectionMode = true
        selectedKeys.clear()
        selectedKeys.add(item.key)
        selectionAnchorKey = item.key
        applySelectionUi()
    }

    private fun toggleSelection(item: BrowserEntryUiItem) {
        if (!isSelectionMode) return
        if (selectedKeys.contains(item.key)) {
            selectedKeys.remove(item.key)
        } else {
            selectedKeys.add(item.key)
        }
        selectionAnchorKey = when {
            selectedKeys.isEmpty() -> null
            selectedKeys.contains(item.key) -> item.key
            else -> selectedKeys.firstOrNull()
        }
        applySelectionUi()
    }

    private fun selectRangeTo(item: BrowserEntryUiItem): Boolean {
        if (!isSelectionMode) return false
        val anchor = selectionAnchorKey ?: selectedKeys.singleOrNull() ?: return false
        val orderedKeys = adapter.currentList
            .filter { it.kind != BrowserEntryKind.PARENT_DIRECTORY && it.kind != BrowserEntryKind.SEARCH_EMPTY }
            .map { it.key }
        val anchorIndex = orderedKeys.indexOf(anchor)
        val targetIndex = orderedKeys.indexOf(item.key)
        if (anchorIndex < 0 || targetIndex < 0) return false
        val start = minOf(anchorIndex, targetIndex)
        val end = maxOf(anchorIndex, targetIndex)
        selectedKeys.addAll(orderedKeys.subList(start, end + 1))
        selectionAnchorKey = anchor
        applySelectionUi()
        return true
    }

    private fun handleEntryLongPress(item: BrowserEntryUiItem) {
        if (item.kind == BrowserEntryKind.PARENT_DIRECTORY) return
        if (isSelectionMode) {
            if (!selectRangeTo(item)) toggleSelection(item)
        } else {
            enterSelectionMode(item)
        }
    }

    private fun selectAllEntries() {
        val keys = adapter.currentList
            .filter { it.kind != BrowserEntryKind.PARENT_DIRECTORY && it.kind != BrowserEntryKind.SEARCH_EMPTY }
            .map { it.key }
        isSelectionMode = true
        selectedKeys.clear()
        selectedKeys.addAll(keys)
        selectionAnchorKey = keys.firstOrNull()
        applySelectionUi()
    }

    private fun deselectAllEntries() {
        selectedKeys.clear()
        selectionAnchorKey = null
        applySelectionUi()
    }

    fun exitSelectionMode() {
        if (!isSelectionMode && selectedKeys.isEmpty()) return
        isSelectionMode = false
        selectedKeys.clear()
        selectionAnchorKey = null
        applySelectionUi()
    }

    private fun showSelectionTogglesMenu() {
        val canSelectAny = adapter.currentList.any {
            it.kind != BrowserEntryKind.PARENT_DIRECTORY && it.kind != BrowserEntryKind.SEARCH_EMPTY
        }
        val entries = listOf(
            SiliconPopupMenu.Entry.Action(
                label = "Select all",
                iconRes = R.drawable.ic_select_all,
                enabled = canSelectAny
            ) { selectAllEntries() },
            SiliconPopupMenu.Entry.Action(
                label = "Deselect all",
                iconRes = R.drawable.ic_close
            ) { deselectAllEntries() }
        )
        SiliconPopupMenu.show(binding.btnSelectionToggles, entries, minWidthDp = 180)
    }

    private fun showSelectionActionsMenu() {
        val items = selectedItems()
        if (host?.onShowSelectionActions(items, binding.btnSelectionActions) == true) return
        val regularFiles = items.filter(::isRegularFileItem)
        val singleRegular = regularFiles.singleOrNull()
        val singleAny = items.singleOrNull()
        val entries = listOf(
            SiliconPopupMenu.Entry.Action(
                label = "Play",
                iconRes = R.drawable.ic_play_arrow,
                enabled = singleRegular != null
            ) {
                if (singleRegular != null) {
                    exitSelectionMode()
                    host?.onOpenOrPlay(singleRegular)
                }
            },
            SiliconPopupMenu.Entry.Action(
                label = if (regularFiles.size == 1) "Save file" else "Save files",
                iconRes = R.drawable.ic_save,
                enabled = regularFiles.isNotEmpty()
            ) {
                if (regularFiles.isNotEmpty()) startExport(regularFiles.map { File(it.key) })
            },
            SiliconPopupMenu.Entry.Action(
                label = singleAny?.let {
                    if (it.kind == BrowserEntryKind.DIRECTORY) "Pin folder to home" else "Pin file to home"
                } ?: "Pin to home",
                iconRes = R.drawable.ic_home,
                enabled = singleAny != null
            ) {
                if (singleAny != null) host?.onPinHome(singleAny)
            },
            SiliconPopupMenu.Entry.Action(
                label = "Delete",
                iconRes = R.drawable.ic_delete,
                enabled = regularFiles.isNotEmpty()
            ) {
                if (regularFiles.isNotEmpty()) confirmDeleteSelection(regularFiles)
            },
            SiliconPopupMenu.Entry.Action(
                label = "Info",
                iconRes = R.drawable.ic_info,
                enabled = items.isNotEmpty()
            ) {
                if (items.isNotEmpty()) showSelectionInfo(items)
            }
        )
        SiliconPopupMenu.show(binding.btnSelectionActions, entries, minWidthDp = 180)
    }

    fun launchExportFiles(files: List<File>, onComplete: (() -> Unit)? = null) {
        if (files.isEmpty()) {
            onComplete?.invoke()
            return
        }
        pendingExportFiles = files
        pendingExportCallback = onComplete
        exitSelectionMode()
        exportTreeLauncher.launch(null)
    }

    private fun startExport(files: List<File>) = launchExportFiles(files)

    private fun confirmDeleteSelection(regularFiles: List<BrowserEntryUiItem>) {
        PlaylistXmlDialogs.showDeleteConfirm(
            context = requireContext(),
            title = "Delete files",
            message = "Delete ${regularFiles.size} selected file(s)?"
        ) {
            exitSelectionMode()
            host?.onDeleteSelectedFiles(regularFiles.map { it.key })
        }
    }

    private fun showSelectionInfo(items: List<BrowserEntryUiItem>) {
        if (_binding == null) return
        val entries = items.map { item ->
            val file = File(item.key)
            BrowserInfoEntry(
                name = item.title,
                isDirectory = item.kind == BrowserEntryKind.DIRECTORY,
                sizeBytes = if (item.kind == BrowserEntryKind.DIRECTORY) null else file.length()
            )
        }
        val infoPath = currentDisplayPath.ifBlank { currentPathKey }
        val storageLabel = when {
            infoPath.startsWith(Environment.getExternalStorageDirectory().absolutePath) -> "Internal storage"
            infoPath == "/" -> "Root"
            else -> "Storage"
        }
        val fields = buildBrowserInfoFields(
            entries = entries,
            path = infoPath,
            storageOrHostLabel = "Storage",
            storageOrHost = storageLabel
        )
        TrackInfoXmlDialog.show(
            context = requireContext(),
            sections = listOf(TrackInfoXmlDialog.InfoSection("Details", fields.map { it.label to it.value })),
            title = "Info"
        )
    }

    fun openTextPreview(item: BrowserEntryUiItem) {
        if (_binding == null) return
        val file = File(item.key)
        viewLifecycleOwner.lifecycleScope.launch {
            val content = withContext(Dispatchers.IO) { readTextPreviewContent(file) }
            if (!isAdded || _binding == null) return@launch
            if (content != null) {
                BrowserPreviewXmlDialogs.showTextPreview(requireContext(), item.title, content)
            } else {
                Toast.makeText(requireContext(), "Unable to preview text file", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun openTextPreviewContent(fileName: String, content: String) {
        if (_binding == null || !isAdded) return
        BrowserPreviewXmlDialogs.showTextPreview(requireContext(), fileName, content)
    }

    fun openImagePreviewFile(fileName: String, imageFile: File) {
        if (_binding == null || !isAdded) return
        BrowserPreviewXmlDialogs.showImagePreview(
            context = requireContext(),
            fileName = fileName,
            imageFile = imageFile,
            scope = viewLifecycleOwner.lifecycleScope
        )
    }

    fun openImagePreview(item: BrowserEntryUiItem) {
        if (_binding == null) return
        BrowserPreviewXmlDialogs.showImagePreview(
            context = requireContext(),
            fileName = item.title,
            imageFile = File(item.key),
            scope = viewLifecycleOwner.lifecycleScope
        )
    }

    fun updateFavoriteState(path: String, isFavorite: Boolean) {
        if (_binding == null) return
        val current = adapter.currentList
        if (current.none { it.key == path && it.isFavorite != isFavorite }) return
        adapter.submitList(current.map { item ->
            if (item.key == path) item.copy(isFavorite = isFavorite) else item
        })
    }

    fun showStorageLocations() {
        if (_binding == null) return
        if (isShowingStorageLocations) return
        cancelPendingSkeleton()
        exitSelectionMode()
        isShowingStorageLocations = true
        isShowingRemoteLoading = false
        binding.tvStorageLabel.text = "File Browser"
        binding.pathSubtitleRow.isVisible = true
        binding.ivPathIcon.setImageResource(R.drawable.ic_home)
        binding.tvCurrentPath.text = "Storage locations"
        binding.storageLocationsView.isVisible = true
        binding.swipeRefresh.isVisible = false
        binding.remoteLoadingView.isVisible = false
        binding.emptyView.isVisible = false
        binding.errorView.isVisible = false
        animatePaneChange(
            incoming = binding.storageLocationsView,
            direction = BrowserTransitionDirection.BACKWARD
        )
    }

    private fun hideStorageLocations() {
        if (_binding == null) return
        isShowingStorageLocations = false
        binding.storageLocationsView.isVisible = false
        binding.swipeRefresh.isVisible = true
        binding.pathSubtitleRow.isVisible = true
    }

    private fun contentContainer(): ViewGroup? =
        (_binding?.swipeRefresh?.parent as? ViewGroup)

    private fun cancelPendingSkeleton() {
        pendingSkeletonRunnable?.let { _binding?.root?.removeCallbacks(it) }
        pendingSkeletonRunnable = null
    }

    private fun clearPaneTransition() {
        paneTransitionAnimator?.cancel()
        paneTransitionAnimator = null
        val container = contentContainer() ?: return
        for (i in 0 until container.childCount) {
            val child = container.getChildAt(i)
            child.animate().cancel()
            child.translationX = 0f
            child.translationY = 0f
            child.alpha = 1f
        }
    }

    private fun animatePaneChange(
        incoming: View?,
        direction: BrowserTransitionDirection,
        loadingTransition: Boolean = false
    ) {
        val container = contentContainer() ?: return
        if (incoming == null) return
        clearPaneTransition()
        val width = container.width.takeIf { it > 0 }?.toFloat()
            ?: resources.displayMetrics.widthPixels.toFloat()
        val height = container.height.takeIf { it > 0 }?.toFloat()
            ?: resources.displayMetrics.heightPixels.toFloat()
        val forward = direction == BrowserTransitionDirection.FORWARD
        val backward = direction == BrowserTransitionDirection.BACKWARD
        val animators = ArrayList<Animator>()

        val enterX: Float
        val enterY: Float
        val slideDuration: Long
        val fadeDuration: Long
        val fadeDelay: Long
        if (loadingTransition) {
            enterX = 0f
            enterY = height / 14f
            slideDuration = 190L
            fadeDuration = 170L
            fadeDelay = 0L
        } else when {
            forward -> {
                enterX = width / 2f
                enterY = 0f
                slideDuration = 260L
                fadeDuration = 180L
                fadeDelay = 40L
            }
            backward -> {
                enterX = -width / 4f
                enterY = 0f
                slideDuration = 260L
                fadeDuration = 180L
                fadeDelay = 40L
            }
            else -> {
                enterX = 0f
                enterY = 0f
                slideDuration = 240L
                fadeDuration = 180L
                fadeDelay = 0L
            }
        }
        incoming.animate().cancel()
        incoming.translationX = enterX
        incoming.translationY = enterY
        incoming.alpha = 0f
        if (enterX != 0f) {
            animators += ObjectAnimator.ofFloat(incoming, View.TRANSLATION_X, enterX, 0f).apply {
                duration = slideDuration
                interpolator = this@FileBrowserXmlFragment.interpolator
            }
        }
        if (enterY != 0f) {
            animators += ObjectAnimator.ofFloat(incoming, View.TRANSLATION_Y, enterY, 0f).apply {
                duration = slideDuration
                interpolator = this@FileBrowserXmlFragment.interpolator
            }
        }
        animators += ObjectAnimator.ofFloat(incoming, View.ALPHA, 0f, 1f).apply {
            duration = fadeDuration
            startDelay = fadeDelay
            interpolator = fadeInInterpolator
        }

        if (animators.isEmpty()) return
        val set = AnimatorSet()
        set.playTogether(animators)
        set.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                if (paneTransitionAnimator === set) {
                    paneTransitionAnimator = null
                }
            }
        })
        paneTransitionAnimator = set
        set.start()
    }

    private fun triggerRefreshAction(fromSwipe: Boolean = false) {
        if (_binding == null) return
        if (!fromSwipe) {
            binding.btnRefresh.animate().cancel()
            binding.btnRefresh.rotation = 0f
            binding.btnRefresh.animate()
                .rotation(360f)
                .setDuration(420L)
                .setInterpolator(interpolator)
                .start()
            binding.swipeRefresh.isRefreshing = true
        }
        if (isShowingStorageLocations) {
            binding.swipeRefresh.postDelayed({ _binding?.swipeRefresh?.isRefreshing = false }, 220L)
            return
        }
        host?.onRefresh()
    }

    fun resetSearchState() {
        if (_binding == null || !isSearchExpanded) return
        searchAnimator?.cancel()
        isSearchExpanded = false
        val container = binding.searchContainer
        container.visibility = View.GONE
        container.alpha = 1f
        container.translationY = 0f
        container.layoutParams = container.layoutParams.apply {
            height = ViewGroup.LayoutParams.WRAP_CONTENT
        }
        if (!binding.etSearch.text.isNullOrEmpty()) {
            binding.etSearch.setText("")
        }
        binding.etSearch.clearFocus()
        host?.onSearchQueryChanged("")
    }

    private fun setSearchExpanded(expand: Boolean) {
        if (_binding == null || isSearchExpanded == expand) return
        isSearchExpanded = expand
        searchAnimator?.cancel()
        val container = binding.searchContainer

        if (expand) {
            container.visibility = View.VISIBLE
            container.measure(
                View.MeasureSpec.makeMeasureSpec(binding.appBarLayout.width.coerceAtLeast(1), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            )
            val targetHeight = container.measuredHeight.coerceAtLeast((56 * resources.displayMetrics.density).toInt())
            container.layoutParams = container.layoutParams.apply { height = 0 }
            container.alpha = 0f
            container.translationY = -12f * resources.displayMetrics.density
            searchAnimator = ValueAnimator.ofInt(0, targetHeight).apply {
                duration = 220L
                interpolator = this@FileBrowserXmlFragment.interpolator
                addUpdateListener { anim ->
                    val frac = anim.animatedFraction
                    container.layoutParams = container.layoutParams.apply { height = anim.animatedValue as Int }
                    container.alpha = frac
                    container.translationY = -12f * resources.displayMetrics.density * (1f - frac)
                    container.requestLayout()
                }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        container.layoutParams = container.layoutParams.apply {
                            height = ViewGroup.LayoutParams.WRAP_CONTENT
                        }
                        container.alpha = 1f
                        container.translationY = 0f
                    }
                })
                start()
            }
        } else {
            val imm = context?.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.hideSoftInputFromWindow(binding.etSearch.windowToken, 0)
            if (!binding.etSearch.text.isNullOrEmpty()) {
                binding.etSearch.setText("")
            }
            host?.onSearchQueryChanged("")
            val startHeight = container.height.coerceAtLeast(1)
            searchAnimator = ValueAnimator.ofInt(startHeight, 0).apply {
                duration = 200L
                interpolator = this@FileBrowserXmlFragment.interpolator
                addUpdateListener { anim ->
                    val frac = anim.animatedFraction
                    container.layoutParams = container.layoutParams.apply { height = anim.animatedValue as Int }
                    container.alpha = 1f - frac
                    container.translationY = -12f * resources.displayMetrics.density * frac
                    container.requestLayout()
                }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        container.visibility = View.GONE
                        container.layoutParams = container.layoutParams.apply {
                            height = ViewGroup.LayoutParams.WRAP_CONTENT
                        }
                        container.alpha = 1f
                        container.translationY = 0f
                    }
                })
                start()
            }
        }
    }

    fun beginDirectoryLoad(
        pathKey: String,
        title: String,
        showLoadingView: Boolean = true,
        exitSelection: Boolean = true,
        displayPath: String = pathKey,
        storageLabelOverride: String? = null,
        pathIconRes: Int? = null,
        transition: BrowserTransitionDirection = BrowserTransitionDirection.NONE,
        showParentEntry: Boolean = true,
        parentKeyOverride: String? = null
    ) {
        if (_binding == null) return
        val oldWasStorageLocations = isShowingStorageLocations
        cancelPendingSkeleton()
        clearPaneTransition()
        hideStorageLocations()
        if (exitSelection) exitSelectionMode()
        saveCurrentScrollPosition()
        currentPathKey = pathKey
        pendingLoadTransition = when {
            transition != BrowserTransitionDirection.NONE -> transition
            oldWasStorageLocations -> BrowserTransitionDirection.FORWARD
            else -> BrowserTransitionDirection.NONE
        }
        updatePathHeader(pathKey, title, displayPath, storageLabelOverride, pathIconRes)
        if (showLoadingView) {
            val runnable = Runnable {
                val b = _binding ?: return@Runnable
                if (currentPathKey != pathKey) return@Runnable
                isShowingSkeleton = true
                b.emptyView.isVisible = false
                b.errorView.isVisible = false
                b.swipeRefresh.isVisible = true
                b.swipeRefresh.isRefreshing = false
                b.rvBrowserEntries.visibility = View.VISIBLE
                val skeletonEntries = buildList {
                    if (showParentEntry) {
                        val parentKey = parentKeyOverride ?: File(pathKey).parentFile?.absolutePath ?: pathKey
                        add(
                            BrowserEntryUiItem(
                                key = parentKey,
                                title = "..",
                                subtitle = "Parent directory",
                                kind = BrowserEntryKind.PARENT_DIRECTORY
                            )
                        )
                    }
                    repeat(SKELETON_ROW_COUNT) { index ->
                        add(
                            BrowserEntryUiItem(
                                key = "skeleton-$index",
                                title = "",
                                subtitle = "",
                                kind = BrowserEntryKind.SKELETON
                            )
                        )
                    }
                }
                adapter.submitList(skeletonEntries)
            }
            pendingSkeletonRunnable = runnable
            binding.root.postDelayed(runnable, SKELETON_SHOW_DELAY_MS)
        }
    }

    private fun updatePathHeader(
        pathKey: String,
        title: String,
        displayPath: String = pathKey,
        storageLabelOverride: String? = null,
        pathIconRes: Int? = null
    ) {
        val remote = remoteHeader
        if (remote != null) {
            currentDisplayPath = displayPath
            binding.tvStorageLabel.text = storageLabelOverride ?: "File Browser"
            binding.ivPathIcon.setImageResource(pathIconRes ?: remote.iconRes)
            binding.tvCurrentPath.text = displayPath
            return
        }
        val internalRoot = Environment.getExternalStorageDirectory().absolutePath
        val isInternal = pathKey.startsWith(internalRoot)
        currentDisplayPath = displayPath
        binding.tvStorageLabel.text = storageLabelOverride ?: when {
            isInternal -> "Internal storage"
            pathKey == "/" -> "Root"
            else -> title
        }
        binding.ivPathIcon.setImageResource(
            pathIconRes ?: if (isInternal) R.drawable.ic_smartphone else R.drawable.ic_tag_hash
        )
        binding.tvCurrentPath.text = displayPath
    }

    fun submitDirectory(
        pathKey: String,
        title: String,
        entries: List<BrowserEntryUiItem>,
        restoreScroll: Boolean,
        transition: BrowserTransitionDirection = BrowserTransitionDirection.NONE,
        forceAppearAnimation: Boolean = false,
        showFileIconChipBackground: Boolean = true,
        displayPath: String = pathKey,
        storageLabelOverride: String? = null,
        pathIconRes: Int? = null
    ) {
        if (_binding == null) return
        cancelPendingSkeleton()
        hideStorageLocations()
        currentPathKey = pathKey
        adapter.showFileIconChipBackground = showFileIconChipBackground
        updatePathHeader(pathKey, title, displayPath, storageLabelOverride, pathIconRes)

        val wasSkeleton = isShowingSkeleton
        val wasRemoteLoading = isShowingRemoteLoading
        isShowingRemoteLoading = false
        binding.remoteLoadingView.isVisible = false
        binding.swipeRefresh.isVisible = true
        val effectiveTransition = if (transition != BrowserTransitionDirection.NONE) {
            transition
        } else {
            pendingLoadTransition
        }
        pendingLoadTransition = BrowserTransitionDirection.NONE
        if (wasRemoteLoading) {
            animatePaneChange(
                incoming = binding.swipeRefresh,
                direction = BrowserTransitionDirection.NONE,
                loadingTransition = true
            )
        } else if (effectiveTransition != BrowserTransitionDirection.NONE && !wasSkeleton) {
            animatePaneChange(
                incoming = binding.swipeRefresh,
                direction = effectiveTransition
            )
        }

        fun commitBlock() {
            val b = _binding ?: return
            val rv = b.rvBrowserEntries
            if (currentPathKey != pathKey) return
            isShowingSkeleton = false
            b.errorView.visibility = View.GONE
            b.swipeRefresh.isRefreshing = false
            val isEmpty = entries.isEmpty()
            b.emptyView.visibility = if (isEmpty) View.VISIBLE else View.GONE
            rv.visibility = if (isEmpty) View.GONE else View.VISIBLE
            if (!isEmpty) {
                val lm = rv.layoutManager as? LinearLayoutManager ?: return
                if (restoreScroll) {
                    val saved = scrollPositions[pathKey]
                    if (saved != null) lm.scrollToPositionWithOffset(saved.first, saved.second)
                } else {
                    lm.scrollToPositionWithOffset(0, 0)
                }
            }
            if (forceAppearAnimation) {
                adapter.notifyDataSetChanged()
            }
            if (isEmpty && wasSkeleton) {
                b.emptyView.alpha = 0f
                b.emptyView.animate()
                    .alpha(1f)
                    .setDuration(180L)
                    .setInterpolator(interpolator)
                    .start()
            }
        }

        fun submitListBlock() {
            adapter.submitList(if (forceAppearAnimation) entries.toList() else entries) {
                commitBlock()
            }
        }

        if (forceAppearAnimation) {
            adapter.submitList(null) { submitListBlock() }
        } else {
            submitListBlock()
        }
    }

    fun updateFolderSummaries(summaries: Map<String, String>) {
        if (_binding == null || summaries.isEmpty()) return
        val current = adapter.currentList
        val updated = current.map { item ->
            val summary = summaries[item.key]
            if (summary != null && item.kind == BrowserEntryKind.DIRECTORY) {
                item.copy(subtitle = summary)
            } else {
                item
            }
        }
        adapter.submitList(updated)
    }

    fun showRemoteLoading(
        pathKey: String,
        title: String,
        displayPath: String,
        pathIconRes: Int,
        cardTitle: String,
        cardSubtitle: String,
        logLines: List<String>,
        waitingLine: String,
        exitSelection: Boolean = true,
        showActions: Boolean = false,
        showNowEnabled: Boolean = false,
        onShowNow: (() -> Unit)? = null,
        onCancel: (() -> Unit)? = null
    ) {
        if (_binding == null) return
        val wasAlreadyLoading = isShowingRemoteLoading
        cancelPendingSkeleton()
        clearPaneTransition()
        hideStorageLocations()
        if (exitSelection) exitSelectionMode()
        saveCurrentScrollPosition()
        currentPathKey = pathKey
        pendingLoadTransition = BrowserTransitionDirection.NONE
        isShowingSkeleton = false
        isShowingRemoteLoading = true
        lastRemoteLogLineCount = 0
        updatePathHeader(pathKey, title, displayPath, storageLabelOverride = "File Browser", pathIconRes = pathIconRes)

        binding.swipeRefresh.isRefreshing = false
        binding.swipeRefresh.isVisible = false
        binding.emptyView.isVisible = false
        binding.errorView.isVisible = false
        binding.ivRemoteLoadingIcon.setImageResource(pathIconRes)
        binding.tvRemoteLoadingTitle.text = cardTitle
        binding.tvRemoteLoadingSubtitle.text = cardSubtitle
        binding.remoteLoadingActions.isVisible = showActions
        binding.btnRemoteShowNow.isEnabled = showNowEnabled
        binding.btnRemoteShowNow.setOnClickListener { onShowNow?.invoke() }
        binding.btnRemoteCancel.setOnClickListener { onCancel?.invoke() }
        renderRemoteLoadingLogs(logLines, waitingLine)
        binding.remoteLoadingView.isVisible = true
        if (!wasAlreadyLoading) {
            animatePaneChange(
                incoming = binding.remoteLoadingView,
                direction = BrowserTransitionDirection.NONE,
                loadingTransition = true
            )
        }
    }

    fun updateRemoteLoading(
        cardSubtitle: String,
        logLines: List<String>,
        waitingLine: String,
        showNowEnabled: Boolean
    ) {
        val b = _binding ?: return
        if (!isShowingRemoteLoading) return
        b.tvRemoteLoadingSubtitle.text = cardSubtitle
        b.btnRemoteShowNow.isEnabled = showNowEnabled
        renderRemoteLoadingLogs(logLines, waitingLine)
    }

    private fun renderRemoteLoadingLogs(logLines: List<String>, waitingLine: String) {
        val b = _binding ?: return
        if (logLines.isEmpty()) {
            b.tvRemoteLoadingLog.text = waitingLine
            lastRemoteLogLineCount = 0
            return
        }
        b.tvRemoteLoadingLog.text = logLines.joinToString("\n")
        if (logLines.size != lastRemoteLogLineCount) {
            lastRemoteLogLineCount = logLines.size
            b.remoteLoadingLogScroll.post {
                _binding?.remoteLoadingLogScroll?.fullScroll(View.FOCUS_DOWN)
            }
        }
    }

    fun showError(
        message: String,
        titleOverride: String? = null,
        showParentRow: Boolean = false,
        onParentClick: (() -> Unit)? = null
    ) {
        if (_binding == null) return
        val wasRemoteLoading = isShowingRemoteLoading
        cancelPendingSkeleton()
        binding.swipeRefresh.isRefreshing = false
        isShowingSkeleton = false
        isShowingRemoteLoading = false
        binding.remoteLoadingView.isVisible = false
        binding.swipeRefresh.isVisible = false
        binding.emptyView.isVisible = false
        binding.rvBrowserEntries.visibility = View.GONE

        binding.tvErrorTitle.text = titleOverride ?: "Unable to open directory"
        binding.tvErrorMessage.text = message
        val parentRow = binding.errorParentRow
        parentRow.root.isVisible = showParentRow && onParentClick != null
        if (showParentRow && onParentClick != null) {
            val density = resources.displayMetrics.density
            val primaryContainer = MaterialColors.getColor(
                parentRow.root,
                com.google.android.material.R.attr.colorPrimaryContainer
            )
            val onPrimaryContainer = MaterialColors.getColor(
                parentRow.root,
                com.google.android.material.R.attr.colorOnPrimaryContainer
            )
            parentRow.iconChipContainer.background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                cornerRadius = 14f * density
                setColor(primaryContainer)
            }
            parentRow.ivEntryIcon.setImageResource(R.drawable.ic_folder)
            ImageViewCompat.setImageTintList(
                parentRow.ivEntryIcon,
                ColorStateList.valueOf(onPrimaryContainer)
            )
            parentRow.ivEntryPlayingBadge.isVisible = false
            parentRow.btnEntryFavorite.isVisible = false
            parentRow.btnEntryOverflow.isVisible = false
            parentRow.tvEntryTitle.text = ".."
            parentRow.tvEntrySubtitle.text = "Parent directory"
            parentRow.ivEntrySubtitleIcon.isVisible = false
            parentRow.root.setOnClickListener { onParentClick() }
        } else {
            parentRow.root.setOnClickListener(null)
        }
        binding.errorView.isVisible = true
        if (wasRemoteLoading) {
            animatePaneChange(
                incoming = binding.errorView,
                direction = BrowserTransitionDirection.NONE,
                loadingTransition = true
            )
        }
    }

    fun setBottomContentPaddingPx(paddingPx: Int) {
        _binding?.rvBrowserEntries?.let { rv ->
            rv.setPadding(rv.paddingLeft, rv.paddingTop, rv.paddingRight, paddingPx)
        }
        _binding?.storageLocationsView?.let { sv ->
            sv.setPadding(sv.paddingLeft, sv.paddingTop, sv.paddingRight, paddingPx + (16 * resources.displayMetrics.density).toInt())
        }
    }

    private fun saveCurrentScrollPosition() {
        if (currentPathKey.isBlank()) return
        val lm = _binding?.rvBrowserEntries?.layoutManager as? LinearLayoutManager ?: return
        val firstPos = lm.findFirstVisibleItemPosition()
        val firstView = lm.findViewByPosition(firstPos)
        scrollPositions[currentPathKey] = firstPos to (firstView?.top ?: 0)
    }

    override fun onDestroyView() {
        cancelPendingSkeleton()
        searchAnimator?.cancel()
        searchAnimator = null
        clearPaneTransition()
        isShowingRemoteLoading = false
        isShowingSkeleton = false
        saveCurrentScrollPosition()
        super.onDestroyView()
        _binding = null
    }
    private companion object {
        const val SKELETON_ROW_COUNT = 8
        const val SKELETON_SHOW_DELAY_MS = 120L
    }

}
