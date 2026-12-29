package com.flopster101.siliconplayer.ui.xml.browser

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import com.flopster101.siliconplayer.ui.xml.common.SiliconPopupMenu
import com.flopster101.siliconplayer.ui.xml.common.SiliconTypeface
import com.google.android.material.color.MaterialColors
import com.flopster101.siliconplayer.AppPreferenceKeys
import com.flopster101.siliconplayer.DomainStoreDirs
import com.flopster101.siliconplayer.HomePinnedEntry
import com.flopster101.siliconplayer.NetworkCredentialStore
import com.flopster101.siliconplayer.SmbSourceSpec
import com.flopster101.siliconplayer.HttpSourceSpec
import com.flopster101.siliconplayer.buildHttpRequestUri
import com.flopster101.siliconplayer.buildHttpSourceId
import com.flopster101.siliconplayer.buildSmbRequestUri
import com.flopster101.siliconplayer.buildSmbSourceId
import com.flopster101.siliconplayer.buildSmbSourceSpec
import com.flopster101.siliconplayer.buildCurrentNetworkInfoFields
import com.flopster101.siliconplayer.buildUpdatedPinnedHomeEntries
import com.flopster101.siliconplayer.collectNodeSubtreeIds
import com.flopster101.siliconplayer.collectRefreshableRemoteSourceNodeIds
import com.flopster101.siliconplayer.copyNodeSubtreeToParent
import com.flopster101.siliconplayer.fetchRemoteNetworkInfoFields
import com.flopster101.siliconplayer.formatNetworkFolderSummary
import com.flopster101.siliconplayer.isHttpFolderLikeSource
import com.flopster101.siliconplayer.isLikelyHttpDirectorySource
import com.flopster101.siliconplayer.isSmbFolderLikeSource
import com.flopster101.siliconplayer.listHttpDirectoryEntries
import com.flopster101.siliconplayer.listSmbDirectoryEntries
import com.flopster101.siliconplayer.listSmbHostShareEntries
import com.flopster101.siliconplayer.mergeNetworkSourceMetadata
import com.flopster101.siliconplayer.moveNodeToParent
import com.flopster101.siliconplayer.normalizeHttpDirectoryPath
import com.flopster101.siliconplayer.normalizeSelectionRootIds
import com.flopster101.siliconplayer.parseHttpSourceSpecFromInput
import com.flopster101.siliconplayer.previewPinnedHomeEntryInsertion
import com.flopster101.siliconplayer.readPinnedHomeEntries
import com.flopster101.siliconplayer.resolveCredentialedHttpSpec
import com.flopster101.siliconplayer.resolveCredentialedSmbSpec
import com.flopster101.siliconplayer.resolveNetworkNodeHttpRootPath
import com.flopster101.siliconplayer.resolveNetworkNodeHttpSpec
import com.flopster101.siliconplayer.resolveNetworkNodeSmbSpec
import com.flopster101.siliconplayer.resolveNetworkNodeSourceId
import com.flopster101.siliconplayer.resolveSmbHostDisplayName
import com.flopster101.siliconplayer.resolveHttpSiteDisplayName
import com.flopster101.siliconplayer.scheduleNetworkSourceMetadataBackfill
import com.flopster101.siliconplayer.writePinnedHomeEntries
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
        fun onOpenRemoteInput(input: String, forceCaching: Boolean = false)
        fun onPinsChanged()
    }

    var host: Host? = null

    private var _binding: FragmentNetworkBrowserBinding? = null
    private val binding get() = _binding!!

    private var bottomInsetPx = 0
    private var currentParentId: Long? = null
    private var allNodes: List<NetworkNode> = emptyList()
    private lateinit var adapter: BrowserEntryAdapter

    private val prefs get() = requireContext().corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
    private var selectionMode = false
    private val selectedIds = mutableSetOf<Long>()
    private data class Clipboard(val ids: Set<Long>, val move: Boolean)
    private var clipboard: Clipboard? = null
    private val metadataRequests = mutableMapOf<String, Set<Long>>()
    private var listingJob: Job? = null
    private data class RemoteLocation(
        val label: String,
        val smb: SmbSourceSpec? = null,
        val http: HttpSourceSpec? = null,
        val httpRoot: String? = null
    )
    private data class RemoteEntry(
        val label: String,
        val input: String,
        val directory: RemoteLocation?
    )
    private val remoteTrail = mutableListOf<RemoteLocation>()
    private var remoteEntries = emptyList<RemoteEntry>()

    private fun nodeFor(item: BrowserEntryUiItem) = allNodes.firstOrNull { it.id.toString() == item.key }
    private fun remoteFor(item: BrowserEntryUiItem) = remoteEntries.firstOrNull { it.input == item.key }

    private val adapterCallbacks = object : BrowserEntryAdapter.Callbacks {
        override fun onOpenOrPlay(item: BrowserEntryUiItem) {
            if (remoteTrail.isNotEmpty()) {
                val entry = remoteFor(item) ?: return
                val directory = entry.directory
                if (directory != null) {
                    remoteTrail.add(directory)
                    loadRemoteDirectory()
                } else {
                    host?.onOpenRemoteInput(entry.input)
                }
                return
            }
            val node = nodeFor(item) ?: return
            if (selectionMode) toggleSelection(node.id) else openNode(node)
        }

        override fun onLongPress(item: BrowserEntryUiItem) {
            nodeFor(item)?.takeIf { remoteTrail.isEmpty() }?.let { toggleSelection(it.id) }
        }

        override fun onPlayWith(item: BrowserEntryUiItem) = onOpenOrPlay(item)
        override fun onAddToPlaylist(item: BrowserEntryUiItem) = Unit
        override fun onExportAudio(item: BrowserEntryUiItem) = Unit
        override fun onToggleFavorite(item: BrowserEntryUiItem) = Unit
        override fun onPinHome(item: BrowserEntryUiItem) { nodeFor(item)?.let(::pinNode) }
        override fun onDetails(item: BrowserEntryUiItem) { nodeFor(item)?.let(::showInfo) }
        override fun onSelect(item: BrowserEntryUiItem) = onLongPress(item)
        override fun onDelete(item: BrowserEntryUiItem) { nodeFor(item)?.let { deleteNodes(setOf(it.id)) } }
    }

    private fun openNode(node: NetworkNode, forceCaching: Boolean = false) {
        if (node.type == NetworkNodeType.Folder) {
            currentParentId = node.id
            renderCurrentFolder()
            return
        }
        val source = resolveNetworkNodeSourceId(node).orEmpty()
        if (!forceCaching && isSmbFolderLikeSource(node, source)) {
            resolveNetworkNodeSmbSpec(node)?.let {
                enterRemote(RemoteLocation(resolveNetworkNodeDisplayTitle(node), smb = it))
                return
            }
        }
        if (!forceCaching && isHttpFolderLikeSource(node, source)) {
            resolveNetworkNodeHttpSpec(node)?.let {
                enterRemote(RemoteLocation(resolveNetworkNodeDisplayTitle(node), http = it, httpRoot = resolveNetworkNodeHttpRootPath(node)))
                return
            }
        }
        resolveNetworkNodeOpenInput(node)?.let { host?.onOpenRemoteInput(it, forceCaching) }
            ?: toast("No URL configured")
    }

    fun openRemoteFolder(input: String) {
        if (_binding == null) {
            pendingRemoteFolder = input
            return
        }
        val node = allNodes.firstOrNull { resolveNetworkNodeSourceId(it) == input }
        val label = node?.let(::resolveNetworkNodeDisplayTitle)
        val smb = resolveCredentialedSmbSpec(input)
        val http = resolveCredentialedHttpSpec(input)
        when {
            smb != null -> enterRemote(RemoteLocation(label ?: smb.host, smb = smb))
            http != null -> enterRemote(RemoteLocation(label ?: http.host, http = http, httpRoot = node?.let(::resolveNetworkNodeHttpRootPath)))
        }
    }

    private var pendingRemoteFolder: String? = null

    private fun enterRemote(location: RemoteLocation) {
        selectedIds.clear()
        selectionMode = false
        remoteTrail.clear()
        remoteTrail.add(location)
        loadRemoteDirectory()
    }

    private fun loadRemoteDirectory() {
        listingJob?.cancel()
        val location = remoteTrail.last()
        remoteEntries = emptyList()
        renderCurrentFolder()
        binding.tvEmptyNetwork.text = "Loading…"
        binding.swipeRefresh.isRefreshing = true
        listingJob = viewLifecycleOwner.lifecycleScope.launch {
            val smb = location.smb
            val result = if (smb != null) {
                val sharePicker = smb.share.isBlank()
                val entries = if (sharePicker) listSmbHostShareEntries(smb) else listSmbDirectoryEntries(smb, smb.path)
                entries.map { rows ->
                    rows.filterNot { it.isHidden }.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() })).map { row ->
                        val target = if (sharePicker) smb.copy(share = row.name, path = null) else {
                            smb.copy(path = listOfNotNull(smb.path?.trim('/')?.takeIf(String::isNotEmpty), row.name).joinToString("/"))
                        }
                        val folder = if (row.isDirectory || sharePicker) RemoteLocation(row.name, smb = target) else null
                        RemoteEntry(row.name, buildSmbRequestUri(target), folder)
                    }
                }
            } else {
                listHttpDirectoryEntries(checkNotNull(location.http)).map { listing ->
                    val resolved = listing.resolvedDirectorySpec
                    val root = location.httpRoot?.takeIf { resolved.path.startsWith(it) }
                        ?: if (location.httpRoot != null) resolved.path else null
                    remoteTrail[remoteTrail.lastIndex] = location.copy(http = resolved, httpRoot = root)
                    listing.entries.map { row ->
                        val target = parseHttpSourceSpecFromInput(row.requestUrl)?.let(NetworkCredentialStore::applyTo)
                        val folder = if (row.isDirectory && target != null) {
                            RemoteLocation(row.name, http = target, httpRoot = root)
                        } else null
                        RemoteEntry(row.name, row.requestUrl, folder)
                    }
                }
            }
            remoteEntries = result.getOrDefault(emptyList())
            renderCurrentFolder()
            binding.swipeRefresh.isRefreshing = false
            if (result.isFailure) binding.tvEmptyNetwork.text = "Unable to list this folder. Swipe down to retry."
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
        adapter.customMenuProvider = ::showEntryMenu
        binding.btnNetworkActions.setOnClickListener { showSelectionMenu(it) }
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
            if (remoteTrail.isNotEmpty()) loadRemoteDirectory() else {
                refreshNodes()
                binding.swipeRefresh.isRefreshing = false
            }
        }
        binding.fabAddNetworkSource.setOnClickListener {
            val types = arrayOf("Folder", "Remote source", "SMB share", "HTTP/HTTPS server")
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("Add network source")
                .setItems(types) { _, position -> showEditor(position) }
                .setNegativeButton("Cancel", null)
                .show()
        }

        applyBottomPadding()
        refreshNodes()
        pendingRemoteFolder?.let {
            pendingRemoteFolder = null
            openRemoteFolder(it)
        } ?: run {
            if (remoteTrail.isNotEmpty()) loadRemoteDirectory()
        }
    }

    override fun onDestroyView() {
        metadataRequests.clear()
        _binding = null
        super.onDestroyView()
    }

    fun refreshNodes() {
        val ctx = context ?: return
        val prefs = ctx.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
        allNodes = runCatching { readNetworkNodes(prefs) }.getOrDefault(emptyList())
        if (currentParentId != null && allNodes.none { it.id == currentParentId }) currentParentId = null
        selectedIds.retainAll(allNodes.filter { it.parentId == currentParentId }.map { it.id }.toSet())
        if (_binding != null) renderCurrentFolder()
    }

    private fun renderCurrentFolder() {
        val browsingRemote = remoteTrail.isNotEmpty()
        val visible = allNodes.filter { it.parentId == currentParentId }
        val entries = if (browsingRemote) {
            remoteEntries.map { entry ->
                BrowserEntryUiItem(
                    key = entry.input,
                    title = entry.label,
                    subtitle = if (entry.directory != null) "Folder" else "",
                    kind = if (entry.directory != null) BrowserEntryKind.DIRECTORY else BrowserEntryKind.AUDIO,
                    isRemote = true
                )
            }
        } else {
            visible.sortedWith(compareBy({ it.type != NetworkNodeType.Folder }, { resolveNetworkNodeDisplayTitle(it).lowercase() })).map { node ->
                BrowserEntryUiItem(
                    key = node.id.toString(),
                    title = resolveNetworkNodeDisplayTitle(node),
                    subtitle = buildSubtitle(node),
                    kind = when {
                        node.type == NetworkNodeType.Folder -> BrowserEntryKind.DIRECTORY
                        node.sourceKind == NetworkSourceKind.Smb -> BrowserEntryKind.SMB_SHARE
                        else -> BrowserEntryKind.HTTP_SOURCE
                    },
                    isRemote = true
                )
            }
        }
        adapter.submitList(entries)
        adapter.updateSelection(selectedIds.mapTo(mutableSetOf(), Long::toString), selectionMode)
        binding.tvEmptyNetwork.isVisible = entries.isEmpty()
        binding.tvEmptyNetwork.text = if (browsingRemote) "This folder is empty." else "No network sources in this folder."
        binding.fabAddNetworkSource.isVisible = !browsingRemote && !selectionMode
        binding.networkActions.isVisible = !browsingRemote && (selectionMode || clipboard != null)
        binding.tvNetworkStatus.text = if (selectionMode) {
            "${selectedIds.size} selected"
        } else {
            clipboard?.let { "${if (it.move) "Moving" else "Copying"} ${it.ids.size} entries" }.orEmpty()
        }

        val crumbs = if (browsingRemote) {
            listOf("Network") + remoteTrail.map { it.label }
        } else buildBreadcrumbs().map { it.second }
        binding.breadcrumbScroll.isVisible = crumbs.isNotEmpty()
        binding.breadcrumbChipGroup.removeAllViews()
        crumbs.forEachIndexed { index, label ->
            val chip = ItemBreadcrumbChipBinding.inflate(layoutInflater, binding.breadcrumbChipGroup, false).root
            chip.text = label
            chip.setOnClickListener {
                if (browsingRemote) {
                    if (index == 0) leaveRemote() else {
                        remoteTrail.subList(index, remoteTrail.size).clear()
                        loadRemoteDirectory()
                    }
                } else {
                    currentParentId = buildBreadcrumbs().getOrNull(index)?.first
                    clearSelection()
                }
            }
            binding.breadcrumbChipGroup.addView(chip)
        }
    }

    private fun buildSubtitle(node: NetworkNode): String {
        if (node.type == NetworkNodeType.Folder) {
            val children = allNodes.filter { it.parentId == node.id }
            val folders = children.count { it.type == NetworkNodeType.Folder }
            return formatNetworkFolderSummary(folders, children.size - folders)
        }
        val source = resolveNetworkNodeDisplaySource(node)
        val sourceId = resolveNetworkNodeSourceId(node).orEmpty()
        val protocol = when {
            node.sourceKind == NetworkSourceKind.Smb -> "SMB"
            source.startsWith("https://", ignoreCase = true) -> "HTTPS"
            source.startsWith("http://", ignoreCase = true) -> "HTTP"
            else -> "URL"
        }
        return listOfNotNull(
            protocol,
            "Folder".takeIf { isSmbFolderLikeSource(node, sourceId) || isHttpFolderLikeSource(node, sourceId) },
            "Loading…".takeIf { metadataRequests.values.any { node.id in it } },
            source.takeIf(String::isNotBlank)
        ).joinToString(" • ")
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

    private fun showEditor(type: Int, existing: NetworkNode? = null) {
        val context = requireContext()
        val parentId = existing?.parentId ?: currentParentId
        fun save(node: NetworkNode) {
            if (_binding == null) return
            val latest = readNetworkNodes(prefs)
            val prior = existing?.let { old -> latest.firstOrNull { it.id == old.id } }
            if (existing != null && prior == null) return
            val sameSource = prior != null && resolveNetworkNodeSourceId(prior) == resolveNetworkNodeSourceId(node)
            val updated = node.copy(
                id = prior?.id ?: nextNetworkNodeId(latest),
                parentId = if (prior != null) prior.parentId else parentId,
                metadataTitle = prior?.metadataTitle?.takeIf { sameSource },
                metadataArtist = prior?.metadataArtist?.takeIf { sameSource },
                smbDiscoveredHostName = prior?.smbDiscoveredHostName?.takeIf { sameSource },
                httpDiscoveredSiteName = prior?.httpDiscoveredSiteName?.takeIf { sameSource }
            )
            writeNetworkNodes(prefs, if (prior == null) latest + updated else latest.map { if (it.id == updated.id) updated else it })
            refreshNodes()
            if (updated.type == NetworkNodeType.RemoteSource) refreshMetadata(setOf(updated.id))
        }
        val draft = NetworkNode(0, parentId, NetworkNodeType.RemoteSource, "")
        when (type) {
            0 -> NetworkSourceXmlDialogs.showFolderEditor(context, existing?.let { FolderSourceInput(it.title) }) {
                save(draft.copy(type = NetworkNodeType.Folder, title = it.title))
            }
            1 -> NetworkSourceXmlDialogs.showRemoteSourceEditor(context, existing?.title.orEmpty(), existing?.source.orEmpty(), existing != null) { title, source ->
                save(draft.copy(title = title, source = source))
            }
            2 -> {
                val spec = existing?.let(::resolveNetworkNodeSmbSpec)
                val initial = spec?.let { SmbSourceInput(existing?.title.orEmpty(), it.host, it.share, it.path.orEmpty(), it.username.orEmpty(), it.password.orEmpty()) }
                NetworkSourceXmlDialogs.showSmbEditor(context, initial, viewLifecycleOwner.lifecycleScope) { input ->
                    val smb = buildSmbSourceSpec(input.host, input.share, input.path, input.username, input.password)
                    if (smb == null) {
                        toast("Invalid SMB source")
                    } else {
                        NetworkCredentialStore.remember(smb)
                        save(draft.copy(title = input.title, source = buildSmbSourceId(smb), sourceKind = NetworkSourceKind.Smb,
                            smbHost = smb.host, smbShare = smb.share, smbPath = smb.path))
                    }
                }
            }
            3 -> {
                val spec = existing?.let(::resolveNetworkNodeHttpSpec)
                val initial = spec?.let {
                    HttpSourceInput(existing?.title.orEmpty(), buildHttpSourceId(it), it.username.orEmpty(), it.password.orEmpty(), existing?.httpRootPath != null)
                }
                NetworkSourceXmlDialogs.showHttpEditor(context, initial) { input ->
                    val parsed = parseHttpSourceSpecFromInput(input.baseUrl)
                    if (parsed == null) {
                        toast("Invalid HTTP source")
                    } else {
                        val http = parsed.copy(
                            username = input.username.ifBlank { parsed.username.orEmpty() }.ifBlank { null },
                            password = input.password.ifBlank { parsed.password.orEmpty() }.ifBlank { null }
                        )
                        NetworkCredentialStore.remember(http)
                        val source = buildHttpSourceId(http)
                        val root = normalizeHttpDirectoryPath(http.path).takeIf { input.treatAsRoot && isLikelyHttpDirectorySource(source) }
                        save(draft.copy(title = input.title, source = source, httpRootPath = root))
                    }
                }
            }
        }
    }

    private fun showEntryMenu(item: BrowserEntryUiItem, anchor: View) {
        val actions = mutableListOf<Pair<String, () -> Unit>>()
        if (remoteTrail.isNotEmpty()) {
            val entry = remoteFor(item) ?: return
            if (entry.directory == null) {
                actions += "Play" to { host?.onOpenRemoteInput(entry.input) }
                actions += "Play from cache" to { host?.onOpenRemoteInput(entry.input, true) }
            } else {
                actions += "Open" to { adapterCallbacks.onOpenOrPlay(item) }
            }
        } else {
            val node = nodeFor(item) ?: return
            val source = resolveNetworkNodeSourceId(node).orEmpty()
            val folder = node.type == NetworkNodeType.Folder
            val type = when {
                folder -> 0
                node.sourceKind == NetworkSourceKind.Smb -> 2
                resolveNetworkNodeHttpSpec(node) != null -> 3
                else -> 1
            }
            actions += "Edit" to { showEditor(type, node) }
            actions += "Info" to { showInfo(node) }
            if (!folder && !isSmbFolderLikeSource(node, source) && !isHttpFolderLikeSource(node, source)) {
                actions += "Play" to { openNode(node) }
                actions += "Play from cache" to { openNode(node, true) }
            }
            actions += "Copy" to { setClipboard(setOf(node.id), false) }
            actions += "Move" to { setClipboard(setOf(node.id), true) }
            if (!folder) actions += "Pin to home" to { pinNode(node) }
            actions += "Refresh" to { requestRefresh(setOf(node.id)) }
            actions += "Select" to { toggleSelection(node.id) }
            actions += "Delete" to { deleteNodes(setOf(node.id)) }
        }
        showMenu(anchor, actions)
    }

    private fun showSelectionMenu(anchor: View) {
        val actions = mutableListOf<Pair<String, () -> Unit>>()
        val ids = selectedIds.toSet()
        if (selectionMode) {
            val visible = allNodes.filter { it.parentId == currentParentId }.map { it.id }
            actions += "Select all" to {
                selectedIds.addAll(visible)
                renderCurrentFolder()
            }
            actions += "Deselect all" to {
                selectedIds.clear()
                renderCurrentFolder()
            }
            if (ids.isNotEmpty()) {
                allNodes.firstOrNull { ids.size == 1 && it.id in ids }?.let { node ->
                    actions += "Info" to { showInfo(node) }
                    actions += "Open" to {
                        clearSelection()
                        openNode(node)
                    }
                    if (node.type == NetworkNodeType.RemoteSource) actions += "Pin to home" to { pinNode(node) }
                }
                actions += "Copy" to { setClipboard(ids, false) }
                actions += "Move" to { setClipboard(ids, true) }
                actions += "Refresh" to { requestRefresh(ids) }
                actions += "Delete" to { deleteNodes(ids) }
            }
            actions += "Exit selection" to ::clearSelection
        }
        if (clipboard != null) {
            actions += "Paste here" to ::paste
            actions += "Cancel clipboard" to {
                clipboard = null
                renderCurrentFolder()
            }
        }
        showMenu(anchor, actions)
    }

    private fun showMenu(anchor: View, actions: List<Pair<String, () -> Unit>>) {
        SiliconPopupMenu.show(anchor, actions.map { (label, action) ->
            SiliconPopupMenu.Entry.Action(label, destructive = label == "Delete", onClick = action)
        })
    }

    private fun toggleSelection(id: Long) {
        selectionMode = true
        if (!selectedIds.add(id)) selectedIds.remove(id)
        renderCurrentFolder()
    }

    private fun clearSelection() {
        selectionMode = false
        selectedIds.clear()
        renderCurrentFolder()
    }

    private fun setClipboard(ids: Set<Long>, move: Boolean) {
        clipboard = Clipboard(normalizeSelectionRootIds(allNodes, ids).toSet(), move)
        clearSelection()
    }

    private fun paste() {
        val payload = clipboard ?: return
        val latest = readNetworkNodes(prefs)
        if (payload.ids.any { currentParentId in collectNodeSubtreeIds(latest, it) }) {
            toast("Choose a destination outside the selected folders")
            return
        }
        var updated = latest
        for (id in payload.ids) {
            val result = if (payload.move) moveNodeToParent(updated, id, currentParentId) else copyNodeSubtreeToParent(updated, id, currentParentId)
            if (result == null) {
                toast("Unable to paste the selected entries")
                return
            }
            updated = result
        }
        writeNetworkNodes(prefs, updated)
        clipboard = null
        refreshNodes()
    }

    private fun deleteNodes(ids: Set<Long>) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Remove network entries?")
            .setMessage("Remove the selected entries and any folders or sources inside them?")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Remove") { _, _ ->
                val latest = readNetworkNodes(prefs)
                val deleted = ids.flatMapTo(mutableSetOf()) { collectNodeSubtreeIds(latest, it) }
                writeNetworkNodes(prefs, latest.filterNot { it.id in deleted })
                selectionMode = false
                selectedIds.clear()
                clipboard = clipboard?.let { it.copy(ids = it.ids - deleted).takeIf { clip -> clip.ids.isNotEmpty() } }
                refreshNodes()
            }.show()
    }

    private fun showInfo(node: NetworkNode) {
        val fields = buildCurrentNetworkInfoFields(node)
        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(resolveNetworkNodeDisplayTitle(node))
            .setMessage(fields.joinToString("\n") { "${it.label}: ${it.value}" })
            .setPositiveButton("Close", null)
            .show()
        if (node.type == NetworkNodeType.RemoteSource) {
            val job = viewLifecycleOwner.lifecycleScope.launch {
                val remote = withContext(Dispatchers.IO) { runCatching { fetchRemoteNetworkInfoFields(node) }.getOrDefault(emptyList()) }
                if (dialog.isShowing) dialog.setMessage((fields + remote).joinToString("\n") { "${it.label}: ${it.value}" })
            }
            dialog.setOnDismissListener { job.cancel() }
        }
    }

    private fun requestRefresh(ids: Set<Long>) {
        val remoteIds = collectRefreshableRemoteSourceNodeIds(allNodes, ids)
        if (remoteIds.isEmpty()) {
            toast("No remote sources to refresh")
        } else if (ids.size > 1 || allNodes.any { it.id in ids && it.type == NetworkNodeType.Folder }) {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("Refresh network sources?")
                .setMessage("Refresh metadata for ${remoteIds.size} sources?")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Refresh") { _, _ -> refreshMetadata(remoteIds) }
                .show()
        } else refreshMetadata(remoteIds)
    }

    private fun refreshMetadata(ids: Set<Long>) {
        val scope = viewLifecycleOwner.lifecycleScope
        val context = requireContext().applicationContext
        allNodes.filter { it.id in ids }.groupBy(::resolveNetworkNodeSourceId).forEach { (source, nodes) ->
            if (source.isNullOrBlank() || source in metadataRequests) return@forEach
            val node = nodes.first()
            metadataRequests[source] = nodes.mapTo(mutableSetOf()) { it.id }
            scope.launch {
                val smb = resolveNetworkNodeSmbSpec(node)
                val http = resolveNetworkNodeHttpSpec(node)
                val hostName = smb?.let { resolveSmbHostDisplayName(it).getOrNull() }
                val siteName = http?.let { resolveHttpSiteDisplayName(it).getOrNull() }
                if (hostName != null || siteName != null) {
                    val latest = readNetworkNodes(prefs)
                    writeNetworkNodes(prefs, latest.map {
                        if (resolveNetworkNodeSourceId(it) != source) it else it.copy(
                            smbDiscoveredHostName = hostName ?: it.smbDiscoveredHostName,
                            httpDiscoveredSiteName = siteName ?: it.httpDiscoveredSiteName
                        )
                    })
                }
                val input = resolveNetworkNodeOpenInput(node)
                if (input == null || isSmbFolderLikeSource(node, source) || isHttpFolderLikeSource(node, source)) {
                    metadataRequests.remove(source)
                    refreshNodes()
                } else {
                    scheduleNetworkSourceMetadataBackfill(scope, context, input, { id, title, artist ->
                        writeNetworkNodes(prefs, mergeNetworkSourceMetadata(readNetworkNodes(prefs), id, title, artist))
                    }, {
                        metadataRequests.remove(source)
                        refreshNodes()
                    })
                }
            }
        }
        renderCurrentFolder()
    }

    private fun pinNode(node: NetworkNode) {
        val source = resolveNetworkNodeSourceId(node) ?: return
        val folder = isSmbFolderLikeSource(node, source) || isHttpFolderLikeSource(node, source)
        val entry = HomePinnedEntry(path = source, isFolder = folder, title = resolveNetworkNodeDisplayTitle(node), sourceNodeId = node.id)
        val configDir = DomainStoreDirs.configDir ?: requireContext().filesDir
        val current = readPinnedHomeEntries(configDir, legacyPrefs = prefs)
        val preview = previewPinnedHomeEntryInsertion(current, entry)
        fun pin() {
            val latest = readPinnedHomeEntries(configDir, legacyPrefs = prefs)
            writePinnedHomeEntries(configDir, buildUpdatedPinnedHomeEntries(latest, entry))
            host?.onPinsChanged()
            toast(if (folder) "Pinned folder to home" else "Pinned file to home")
        }
        if (preview.requiresConfirmation) {
            val replaced = preview.evictionCandidate?.let { it.title ?: it.path }.orEmpty()
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("Replace a home pin?")
                .setMessage("Pinning this entry will replace $replaced.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Replace") { _, _ -> pin() }
                .show()
        } else pin()
    }

    private fun toast(message: String) {
        Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
    }

    private fun leaveRemote() {
        listingJob?.cancel()
        remoteTrail.clear()
        remoteEntries = emptyList()
        binding.swipeRefresh.isRefreshing = false
        renderCurrentFolder()
    }

    fun applyBottomInset(bottomPx: Int) {
        bottomInsetPx = bottomPx
        if (_binding != null) applyBottomPadding()
    }

    fun handleBack(): Boolean {
        if (_binding == null) return false
        if (remoteTrail.size > 1) {
            remoteTrail.removeAt(remoteTrail.lastIndex)
            loadRemoteDirectory()
            return true
        }
        if (remoteTrail.isNotEmpty()) {
            val location = remoteTrail.single()
            val http = location.http
            if (http != null) {
                val directory = normalizeHttpDirectoryPath(http.path)
                val root = location.httpRoot ?: "/"
                if (directory != root && directory.startsWith(root)) {
                    val parent = normalizeHttpDirectoryPath(directory.trimEnd('/').substringBeforeLast('/'))
                    remoteTrail[0] = location.copy(http = http.copy(path = parent, query = null))
                    loadRemoteDirectory()
                    return true
                }
            }
            leaveRemote()
            return true
        }
        if (selectionMode) {
            clearSelection()
            return true
        }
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
