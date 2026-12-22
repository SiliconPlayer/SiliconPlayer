package com.flopster101.siliconplayer.ui.xml.browser

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.os.Bundle
import android.os.Environment
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import androidx.recyclerview.widget.LinearLayoutManager
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.databinding.FragmentFileBrowserBinding
import com.flopster101.siliconplayer.databinding.ItemBreadcrumbChipBinding
import com.flopster101.siliconplayer.ui.xml.common.SiliconPopupMenu
import com.flopster101.siliconplayer.ui.xml.common.SiliconTypeface
import com.google.android.material.color.MaterialColors
import java.io.File

enum class BrowserTransitionDirection {
    NONE,
    FORWARD,
    BACKWARD
}

class FileBrowserXmlFragment : Fragment() {

    interface Host : BrowserEntryAdapter.Callbacks {
        fun onNavigateUp()
        fun onDirectoryTreeClick()
        fun onOpenStorageRoot(dir: File) {}
        fun onRefresh()
        fun onSearchQueryChanged(query: String)
        fun onBreadcrumbClick(path: String)
        fun onGoHome() {}
        fun onOpenUrlOrPath() {}
        fun onOpenSettings() {}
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

    private val adapter by lazy {
        BrowserEntryAdapter(object : BrowserEntryAdapter.Callbacks {
            override fun onOpenOrPlay(item: BrowserEntryUiItem) { host?.onOpenOrPlay(item) }
            override fun onPlayWith(item: BrowserEntryUiItem) { host?.onPlayWith(item) }
            override fun onAddToPlaylist(item: BrowserEntryUiItem) { host?.onAddToPlaylist(item) }
            override fun onExportAudio(item: BrowserEntryUiItem) { host?.onExportAudio(item) }
            override fun onToggleFavorite(item: BrowserEntryUiItem) { host?.onToggleFavorite(item) }
            override fun onPinHome(item: BrowserEntryUiItem) { host?.onPinHome(item) }
            override fun onDetails(item: BrowserEntryUiItem) { host?.onDetails(item) }
            override fun onSelect(item: BrowserEntryUiItem) { host?.onSelect(item) }
            override fun onDelete(item: BrowserEntryUiItem) { host?.onDelete(item) }
        })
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

        binding.toolbar.setNavigationOnClickListener { host?.onNavigateUp() }
        binding.btnBrowserHome.setOnClickListener { host?.onGoHome() }
        binding.btnBrowserUrl.setOnClickListener { host?.onOpenUrlOrPath() }
        binding.btnBrowserSettings.setOnClickListener { host?.onOpenSettings() }
        binding.btnDirectoryTree.setOnClickListener { showStorageSelectorPopup(binding.tvStorageLabel) }
        binding.btnRefresh.setOnClickListener { triggerRefreshAction() }
        binding.btnRetry.setOnClickListener { triggerRefreshAction() }

        binding.tvStorageInternalPath.text = Environment.getExternalStorageDirectory().absolutePath
        binding.cardStorageHome.setOnClickListener { host?.onGoHome() }
        binding.cardStorageRoot.setOnClickListener {
            hideStorageLocations()
            host?.onOpenStorageRoot(File("/"))
        }
        binding.cardStorageInternal.setOnClickListener {
            hideStorageLocations()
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
    }

    private fun showStorageSelectorPopup(anchor: View) {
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
                hideStorageLocations()
                host?.onOpenStorageRoot(File("/"))
            },
            SiliconPopupMenu.Entry.Action(
                label = "Internal storage",
                subtitle = Environment.getExternalStorageDirectory().absolutePath,
                iconRes = R.drawable.ic_smartphone
            ) {
                hideStorageLocations()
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

    fun showStorageLocations() {
        if (_binding == null) return
        isShowingStorageLocations = true
        binding.tvStorageLabel.text = "File Browser"
        binding.pathSubtitleRow.isVisible = true
        binding.ivPathIcon.setImageResource(R.drawable.ic_home)
        binding.tvCurrentPath.text = "Storage locations"
        binding.breadcrumbScroll.isVisible = false
        binding.storageLocationsView.isVisible = true
        binding.swipeRefresh.isVisible = false
        binding.loadingView.isVisible = false
        binding.emptyView.isVisible = false
        binding.errorView.isVisible = false
        binding.storageLocationsView.alpha = 0f
        binding.storageLocationsView.translationX = -24f * resources.displayMetrics.density
        binding.storageLocationsView.animate()
            .alpha(1f)
            .translationX(0f)
            .setDuration(220L)
            .setInterpolator(interpolator)
            .start()
    }

    private fun hideStorageLocations() {
        if (_binding == null) return
        isShowingStorageLocations = false
        binding.storageLocationsView.isVisible = false
        binding.swipeRefresh.isVisible = true
        binding.pathSubtitleRow.isVisible = true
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

    fun submitDirectory(
        pathKey: String,
        title: String,
        breadcrumbs: List<Pair<String, String>>,
        entries: List<BrowserEntryUiItem>,
        restoreScroll: Boolean,
        transition: BrowserTransitionDirection = BrowserTransitionDirection.NONE,
        forceAppearAnimation: Boolean = false,
        showFileIconChipBackground: Boolean = true
    ) {
        if (_binding == null) return
        hideStorageLocations()
        saveCurrentScrollPosition()
        currentPathKey = pathKey
        adapter.showFileIconChipBackground = showFileIconChipBackground

        val internalRoot = Environment.getExternalStorageDirectory().absolutePath
        val isInternal = pathKey.startsWith(internalRoot)
        binding.tvStorageLabel.text = when {
            isInternal -> "Internal storage"
            pathKey == "/" -> "Root"
            else -> title
        }
        binding.ivPathIcon.setImageResource(if (isInternal) R.drawable.ic_smartphone else R.drawable.ic_tag_hash)
        binding.tvCurrentPath.text = pathKey

        binding.swipeRefresh.postDelayed({ _binding?.swipeRefresh?.isRefreshing = false }, 180L)
        binding.loadingView.visibility = View.GONE
        binding.errorView.visibility = View.GONE
        binding.emptyView.visibility = if (entries.isEmpty()) View.VISIBLE else View.GONE
        binding.rvBrowserEntries.visibility = if (entries.isEmpty()) View.GONE else View.VISIBLE

        renderBreadcrumbs(breadcrumbs)

        val shouldAnimateRows = transition != BrowserTransitionDirection.NONE || forceAppearAnimation
        if (shouldAnimateRows) {
            adapter.triggerEntryAppearAnimation()
        }

        val submitListBlock = {
            adapter.submitList(if (forceAppearAnimation) entries.toList() else entries) {
                val rv = _binding?.rvBrowserEntries ?: return@submitList
                val lm = rv.layoutManager as? LinearLayoutManager ?: return@submitList
                if (restoreScroll) {
                    val saved = scrollPositions[pathKey]
                    if (saved != null) lm.scrollToPositionWithOffset(saved.first, saved.second)
                } else {
                    lm.scrollToPositionWithOffset(0, 0)
                }
                if (forceAppearAnimation) {
                    adapter.notifyDataSetChanged()
                }
                animateDirectoryTransition(rv, transition)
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

    private fun animateDirectoryTransition(rv: View, direction: BrowserTransitionDirection) {
        if (direction == BrowserTransitionDirection.NONE) return
        rv.animate().cancel()
        val width = rv.width.takeIf { it > 0 }?.toFloat()
            ?: resources.displayMetrics.widthPixels.toFloat()
        val startX = when (direction) {
            BrowserTransitionDirection.FORWARD -> width * 0.45f
            BrowserTransitionDirection.BACKWARD -> -width * 0.25f
            BrowserTransitionDirection.NONE -> 0f
        }
        rv.translationX = startX
        rv.alpha = 0f
        rv.animate()
            .translationX(0f)
            .alpha(1f)
            .setDuration(260L)
            .setInterpolator(interpolator)
            .start()
    }

    fun showLoading(label: String = "Loading directory…") {
        binding.tvLoadingTitle.text = label
        binding.loadingView.visibility = View.VISIBLE
        binding.emptyView.visibility = View.GONE
        binding.errorView.visibility = View.GONE
    }

    fun showError(message: String) {
        binding.swipeRefresh.isRefreshing = false
        binding.loadingView.visibility = View.GONE
        binding.emptyView.visibility = View.GONE
        binding.rvBrowserEntries.visibility = View.GONE
        binding.tvErrorMessage.text = message
        binding.errorView.visibility = View.VISIBLE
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

    private fun renderBreadcrumbs(breadcrumbs: List<Pair<String, String>>) {
        binding.breadcrumbChipGroup.removeAllViews()
        val inflater = LayoutInflater.from(requireContext())
        breadcrumbs.forEach { (path, label) ->
            val chipBinding = ItemBreadcrumbChipBinding.inflate(inflater, binding.breadcrumbChipGroup, false)
            chipBinding.root.text = label
            chipBinding.root.setOnClickListener { host?.onBreadcrumbClick(path) }
            binding.breadcrumbChipGroup.addView(chipBinding.root)
        }
        binding.breadcrumbScroll.post {
            _binding?.breadcrumbScroll?.fullScroll(View.FOCUS_RIGHT)
        }
    }

    override fun onDestroyView() {
        searchAnimator?.cancel()
        searchAnimator = null
        saveCurrentScrollPosition()
        super.onDestroyView()
        _binding = null
    }
}
