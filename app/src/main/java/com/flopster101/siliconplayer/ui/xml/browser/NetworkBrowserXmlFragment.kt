package com.flopster101.siliconplayer.ui.xml.browser

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import com.flopster101.siliconplayer.ui.xml.common.SiliconTypeface
import com.google.android.material.color.MaterialColors
import com.flopster101.siliconplayer.AppPreferenceKeys
import com.flopster101.siliconplayer.NetworkNode
import com.flopster101.siliconplayer.NetworkNodeType
import com.flopster101.siliconplayer.NetworkSourceKind
import com.flopster101.siliconplayer.databinding.FragmentNetworkBrowserBinding
import com.flopster101.siliconplayer.databinding.ItemBreadcrumbChipBinding
import com.flopster101.siliconplayer.readNetworkNodes
import com.flopster101.siliconplayer.writeNetworkNodes
import com.flopster101.siliconplayer.nextNetworkNodeId
import com.flopster101.siliconplayer.platform.corePreferences
import com.flopster101.siliconplayer.resolveNetworkNodeDisplaySource
import com.flopster101.siliconplayer.resolveNetworkNodeDisplayTitle
import com.flopster101.siliconplayer.resolveNetworkNodeOpenInput
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class NetworkBrowserXmlFragment : Fragment() {

    interface Host {
        fun onNavigateBack()
        fun onOpenRemoteInput(input: String)
    }

    var host: Host? = null

    private var _binding: FragmentNetworkBrowserBinding? = null
    private val binding get() = _binding!!

    private var bottomInsetPx = 0
    private var currentParentId: Long? = null
    private var allNodes: List<NetworkNode> = emptyList()
    private lateinit var adapter: BrowserEntryAdapter

    private val adapterCallbacks = object : BrowserEntryAdapter.Callbacks {
        override fun onOpenOrPlay(item: BrowserEntryUiItem) {
            val id = item.key.toLongOrNull() ?: return
            val node = allNodes.firstOrNull { it.id == id } ?: return
            if (node.type == NetworkNodeType.Folder && node.source.isNullOrBlank() && node.smbHost.isNullOrBlank()) {
                currentParentId = node.id
                renderCurrentFolder()
                return
            }
            val openInput = resolveNetworkNodeOpenInput(node)
            if (!openInput.isNullOrBlank()) {
                host?.onOpenRemoteInput(openInput)
            } else {
                Toast.makeText(requireContext(), "No URL configured for ${item.title}", Toast.LENGTH_SHORT).show()
            }
        }

        override fun onPlayWith(item: BrowserEntryUiItem) = onOpenOrPlay(item)
        override fun onAddToPlaylist(item: BrowserEntryUiItem) = Unit
        override fun onExportAudio(item: BrowserEntryUiItem) = Unit
        override fun onToggleFavorite(item: BrowserEntryUiItem) = Unit
        override fun onPinHome(item: BrowserEntryUiItem) = Unit
        override fun onDetails(item: BrowserEntryUiItem) {
            val id = item.key.toLongOrNull() ?: return
            val node = allNodes.firstOrNull { it.id == id } ?: return
            val source = resolveNetworkNodeDisplaySource(node).orEmpty()
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(resolveNetworkNodeDisplayTitle(node))
                .setMessage(source.ifBlank { "Folder" })
                .setPositiveButton("Close", null)
                .show()
        }

        override fun onSelect(item: BrowserEntryUiItem) = Unit

        override fun onDelete(item: BrowserEntryUiItem) {
            val id = item.key.toLongOrNull() ?: return
            val node = allNodes.firstOrNull { it.id == id } ?: return
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("Remove network source?")
                .setMessage("Remove \"${resolveNetworkNodeDisplayTitle(node)}\" from Network?")
                .setPositiveButton("Remove") { _, _ ->
                    val prefs = requireContext().corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
                    val updated = allNodes.filterNot { it.id == id || it.parentId == id }
                    writeNetworkNodes(prefs, updated)
                    refreshNodes()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentNetworkBrowserBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        SiliconTypeface.applyToolbarWeights(binding.collapsingToolbar)
        adapter = BrowserEntryAdapter(adapterCallbacks, isNetworkSourceList = true)
        binding.rvNetworkEntries.layoutManager = LinearLayoutManager(requireContext())
        binding.rvNetworkEntries.adapter = adapter

        binding.btnBack.setOnClickListener {
            if (!handleBack()) {
                host?.onNavigateBack()
            }
        }
        binding.swipeRefresh.setProgressBackgroundColorSchemeColor(
            MaterialColors.getColor(binding.swipeRefresh, com.google.android.material.R.attr.colorSurfaceContainerHigh)
        )
        binding.swipeRefresh.setColorSchemeColors(
            MaterialColors.getColor(binding.swipeRefresh, androidx.appcompat.R.attr.colorPrimary)
        )
        binding.swipeRefresh.setOnRefreshListener {
            refreshNodes()
            binding.swipeRefresh.isRefreshing = false
        }
        binding.fabAddNetworkSource.setOnClickListener {
            NetworkSourceXmlDialogs.showAddSourceChooser(
                context = requireContext(),
                onAddSmb = {
                    NetworkSourceXmlDialogs.showSmbEditor(requireContext()) { input ->
                        addSmbNode(input)
                    }
                },
                onAddHttp = {
                    NetworkSourceXmlDialogs.showHttpEditor(requireContext()) { input ->
                        addHttpNode(input)
                    }
                }
            )
        }

        applyBottomPadding()
        refreshNodes()
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    fun refreshNodes() {
        val ctx = context ?: return
        val prefs = ctx.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
        allNodes = runCatching { readNetworkNodes(prefs) }.getOrDefault(emptyList())
        if (_binding != null) renderCurrentFolder()
    }

    private fun renderCurrentFolder() {
        val visible = allNodes.filter { it.parentId == currentParentId }
        val entries = visible.map { node ->
            val isSmb = node.sourceKind == NetworkSourceKind.Smb || !node.smbHost.isNullOrBlank()
            val kind = when {
                isSmb -> BrowserEntryKind.SMB_SHARE
                node.type == NetworkNodeType.RemoteSource -> BrowserEntryKind.HTTP_SOURCE
                else -> BrowserEntryKind.DIRECTORY
            }
            val title = resolveNetworkNodeDisplayTitle(node)
            val subtitle = buildSubtitle(node, isSmb)
            BrowserEntryUiItem(
                key = node.id.toString(),
                title = title,
                subtitle = subtitle,
                kind = kind,
                isRemote = true
            )
        }
        adapter.submitList(entries)
        binding.tvEmptyNetwork.isVisible = entries.isEmpty()

        val crumbs = buildBreadcrumbs()
        binding.breadcrumbScroll.isVisible = crumbs.isNotEmpty()
        binding.breadcrumbChipGroup.removeAllViews()
        crumbs.forEach { (id, label) ->
            val chipBinding = ItemBreadcrumbChipBinding.inflate(
                layoutInflater,
                binding.breadcrumbChipGroup,
                false
            )
            chipBinding.root.text = label
            chipBinding.root.setOnClickListener {
                currentParentId = id
                renderCurrentFolder()
            }
            binding.breadcrumbChipGroup.addView(chipBinding.root)
        }
    }

    private fun buildSubtitle(node: NetworkNode, isSmb: Boolean): String {
        val displaySource = resolveNetworkNodeDisplaySource(node).orEmpty()
        if (isSmb) {
            val host = node.smbHost?.trim().orEmpty()
            val prefix = if (host.isNotBlank()) "SMB ($host)" else "SMB"
            val parts = listOfNotNull(
                prefix,
                "Folder",
                displaySource.takeIf { it.isNotBlank() }
            )
            return parts.joinToString(" \u2022 ")
        }
        if (node.type == NetworkNodeType.RemoteSource) {
            val scheme = when {
                displaySource.startsWith("https://", ignoreCase = true) -> "HTTPS"
                displaySource.startsWith("http://", ignoreCase = true) -> "HTTP"
                else -> "URL"
            }
            val parts = listOfNotNull(
                scheme,
                "Folder",
                displaySource.takeIf { it.isNotBlank() }
            )
            return parts.joinToString(" \u2022 ")
        }
        return "Folder"
    }

    private fun buildBreadcrumbs(): List<Pair<Long?, String>> {
        if (currentParentId == null) return emptyList()
        val chain = mutableListOf<Pair<Long?, String>>()
        var cursor: Long? = currentParentId
        val visited = mutableSetOf<Long>()
        while (cursor != null && visited.add(cursor)) {
            val node = allNodes.firstOrNull { it.id == cursor } ?: break
            chain.add(node.id to resolveNetworkNodeDisplayTitle(node))
            cursor = node.parentId
        }
        chain.add(null to "Network")
        return chain.reversed()
    }

    private fun addSmbNode(input: SmbSourceInput) {
        val prefs = requireContext().corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
        val existing = readNetworkNodes(prefs)
        val cleanShare = input.share.trim().trim('/')
        val cleanPath = input.path.trim().trim('/')
        val url = buildString {
            append("smb://")
            append(input.host.trim())
            if (cleanShare.isNotBlank()) {
                append('/').append(cleanShare)
                if (cleanPath.isNotBlank()) append('/').append(cleanPath)
            }
        }
        val node = NetworkNode(
            id = nextNetworkNodeId(existing),
            parentId = currentParentId,
            type = NetworkNodeType.RemoteSource,
            title = input.title.trim().ifBlank { input.host.trim() },
            source = url,
            sourceKind = NetworkSourceKind.Smb,
            smbHost = input.host.trim(),
            smbShare = cleanShare.ifBlank { null },
            smbPath = cleanPath.ifBlank { null },
            smbUsername = input.username.trim().ifBlank { null },
            smbPassword = input.password.ifBlank { null }
        )
        writeNetworkNodes(prefs, existing + node)
        refreshNodes()
    }

    private fun addHttpNode(input: HttpSourceInput) {
        val prefs = requireContext().corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
        val existing = readNetworkNodes(prefs)
        val url = input.baseUrl.trim()
        val node = NetworkNode(
            id = nextNetworkNodeId(existing),
            parentId = currentParentId,
            type = NetworkNodeType.RemoteSource,
            title = input.title.trim().ifBlank { url },
            source = url,
            sourceKind = NetworkSourceKind.Generic,
            smbUsername = input.username.trim().ifBlank { null },
            smbPassword = input.password.ifBlank { null }
        )
        writeNetworkNodes(prefs, existing + node)
        refreshNodes()
    }

    fun applyBottomInset(bottomPx: Int) {
        bottomInsetPx = bottomPx
        if (_binding != null) applyBottomPadding()
    }

    fun handleBack(): Boolean {
        val parent = currentParentId ?: return false
        currentParentId = allNodes.firstOrNull { it.id == parent }?.parentId
        renderCurrentFolder()
        return true
    }

    private fun applyBottomPadding() {
        val rv = binding.rvNetworkEntries
        val basePad = (96 * resources.displayMetrics.density).toInt()
        rv.setPadding(rv.paddingLeft, rv.paddingTop, rv.paddingRight, basePad + bottomInsetPx)
        binding.fabAddNetworkSource.translationY = -bottomInsetPx.toFloat()
    }
}
