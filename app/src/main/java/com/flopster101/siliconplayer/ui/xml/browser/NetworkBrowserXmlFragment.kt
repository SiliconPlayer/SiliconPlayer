package com.flopster101.siliconplayer.ui.xml.browser

import android.content.Context
import android.graphics.Typeface
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.StyleSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.flopster101.siliconplayer.AppPreferenceKeys
import com.flopster101.siliconplayer.DecoderArtworkHint
import com.flopster101.siliconplayer.DomainStoreDirs
import com.flopster101.siliconplayer.HomePinnedEntry
import com.flopster101.siliconplayer.NativeBridge
import com.flopster101.siliconplayer.NetworkCredentialStore
import com.flopster101.siliconplayer.NetworkNode
import com.flopster101.siliconplayer.NetworkNodeType
import com.flopster101.siliconplayer.NetworkSourceKind
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.ui.xml.common.XmlAnimationScaleFragment
import com.flopster101.siliconplayer.buildCurrentNetworkInfoFields
import com.flopster101.siliconplayer.buildDecoderExtensionArtworkHintMap
import com.flopster101.siliconplayer.buildHttpSourceId
import com.flopster101.siliconplayer.buildRecentTrackDisplay
import com.flopster101.siliconplayer.buildSmbSourceId
import com.flopster101.siliconplayer.buildSmbSourceSpec
import com.flopster101.siliconplayer.buildUpdatedPinnedHomeEntries
import com.flopster101.siliconplayer.collectNodeSubtreeIds
import com.flopster101.siliconplayer.collectRefreshableRemoteSourceNodeIds
import com.flopster101.siliconplayer.copyNodeSubtreeToParent
import com.flopster101.siliconplayer.databinding.FragmentNetworkBrowserBinding
import com.flopster101.siliconplayer.databinding.ItemBreadcrumbChipBinding
import com.flopster101.siliconplayer.fetchRemoteNetworkInfoFields
import com.flopster101.siliconplayer.fileMatchesSupportedExtensions
import com.flopster101.siliconplayer.formatNetworkFolderSummary
import com.flopster101.siliconplayer.inferredPrimaryExtensionForName
import com.flopster101.siliconplayer.isHttpFolderLikeSource
import com.flopster101.siliconplayer.isLikelyHttpDirectorySource
import com.flopster101.siliconplayer.isSmbFolderLikeSource
import com.flopster101.siliconplayer.mergeNetworkSourceMetadata
import com.flopster101.siliconplayer.moveNodeToParent
import com.flopster101.siliconplayer.nextNetworkNodeId
import com.flopster101.siliconplayer.normalizeHttpDirectoryPath
import com.flopster101.siliconplayer.normalizeSelectionRootIds
import com.flopster101.siliconplayer.parseHttpSourceSpecFromInput
import com.flopster101.siliconplayer.parseSmbSourceSpecFromInput
import com.flopster101.siliconplayer.platform.corePreferences
import com.flopster101.siliconplayer.previewPinnedHomeEntryInsertion
import com.flopster101.siliconplayer.readNetworkNodes
import com.flopster101.siliconplayer.readPinnedHomeEntries
import com.flopster101.siliconplayer.resolveDecoderArtworkHintForFileName
import com.flopster101.siliconplayer.resolveHttpSiteDisplayName
import com.flopster101.siliconplayer.resolveNetworkNodeDisplaySource
import com.flopster101.siliconplayer.resolveNetworkNodeDisplayTitle
import com.flopster101.siliconplayer.resolveNetworkNodeHttpRootPath
import com.flopster101.siliconplayer.resolveNetworkNodeHttpSpec
import com.flopster101.siliconplayer.resolveNetworkNodeOpenInput
import com.flopster101.siliconplayer.resolveNetworkNodeSmbSpec
import com.flopster101.siliconplayer.resolveNetworkNodeSourceId
import com.flopster101.siliconplayer.resolveSmbHostDisplayName
import com.flopster101.siliconplayer.scheduleNetworkSourceMetadataBackfill
import com.flopster101.siliconplayer.sourceLeafNameForDisplay
import com.flopster101.siliconplayer.ui.xml.common.SiliconPopupMenu
import com.flopster101.siliconplayer.ui.xml.common.SiliconTypeface
import com.flopster101.siliconplayer.writeNetworkNodes
import com.flopster101.siliconplayer.writePinnedHomeEntries
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File
import java.net.URI
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class NetworkBrowserXmlFragment : XmlAnimationScaleFragment() {

    interface Host {
        fun onNavigateBack()
        fun onOpenRemoteInput(input: String, forceCaching: Boolean = false)
        fun onBrowseSmbSource(input: String, sourceNodeId: Long)
        fun onBrowseHttpSource(input: String, sourceNodeId: Long, rootPath: String?)
        fun onPinsChanged()
    }

    var host: Host? = null

    private var _binding: FragmentNetworkBrowserBinding? = null
    private val binding get() = _binding!!

    private var bottomInsetPx = 0
    private var currentParentId: Long? = null
    private var allNodes: List<NetworkNode> = emptyList()
    private lateinit var adapter: BrowserEntryAdapter

    private val prefs by lazy {
        requireContext().applicationContext.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
    }
    private var selectionMode = false
    private val selectedIds = mutableSetOf<Long>()
    private data class Clipboard(val ids: Set<Long>, val move: Boolean)
    private var clipboard: Clipboard? = null
    private val metadataRequests = mutableMapOf<String, Set<Long>>()
    private val supportedExtensions by lazy {
        runCatching {
            NativeBridge.getSupportedExtensions()
                .asSequence()
                .map { it.trim().lowercase(Locale.ROOT) }
                .filter { it.isNotBlank() }
                .toSet()
        }.getOrDefault(emptySet())
    }
    private val decoderExtensionHints: Map<String, DecoderArtworkHint> by lazy {
        runCatching { buildDecoderExtensionArtworkHintMap() }.getOrDefault(emptyMap())
    }

    private fun nodeFor(item: BrowserEntryUiItem) = allNodes.firstOrNull { it.id.toString() == item.key }

    private val adapterCallbacks = object : BrowserEntryAdapter.Callbacks {
        override fun onOpenOrPlay(item: BrowserEntryUiItem) {
            val node = nodeFor(item) ?: return
            when {
                selectionMode -> toggleSelection(node.id)
                clipboard != null -> if (node.type == NetworkNodeType.Folder) {
                    currentParentId = node.id
                    renderCurrentFolder()
                }
                else -> openNode(node)
            }
        }

        override fun onLongPress(item: BrowserEntryUiItem) {
            nodeFor(item)?.let {
                clipboard = null
                toggleSelection(it.id)
            }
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
        val openInput = resolveNetworkNodeOpenInput(node)
        if (!forceCaching && openInput != null && node.sourceKind == NetworkSourceKind.Smb) {
            host?.onBrowseSmbSource(openInput, node.id)
            return
        }
        if (!forceCaching && openInput != null && isHttpFolderLikeSource(node, source)) {
            host?.onBrowseHttpSource(openInput, node.id, resolveNetworkNodeHttpRootPath(node))
            return
        }
        openInput?.let { host?.onOpenRemoteInput(it, forceCaching) }
            ?: toast("No URL configured")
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
        binding.btnNetworkToggles.setOnClickListener { showSelectionToggles(it) }
        binding.btnNetworkPaste.setOnClickListener { paste() }
        binding.btnNetworkCancel.setOnClickListener {
            clipboard = null
            clearSelection()
        }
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
        binding.fabAddNetworkSource.setOnClickListener { anchor ->
            SiliconPopupMenu.show(
                anchor,
                listOf(
                    SiliconPopupMenu.Entry.Action("Folder", iconRes = R.drawable.ic_create_new_folder) { showEditor(0) },
                    SiliconPopupMenu.Entry.Action("Remote source", iconRes = R.drawable.ic_link) { showEditor(1) },
                    SiliconPopupMenu.Entry.Action("SMB share", iconRes = R.drawable.ic_smb_share) { showEditor(2) },
                    SiliconPopupMenu.Entry.Action("HTTP/HTTPS server", iconRes = R.drawable.ic_world_code) { showEditor(3) }
                )
            )
        }

        applyBottomPadding()
        refreshNodes()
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
        val visible = allNodes.filter { it.parentId == currentParentId }
        val entries = visible
            .sortedWith(
                compareBy<NetworkNode> { node ->
                    val sourceId = resolveNetworkNodeSourceId(node).orEmpty()
                    when {
                        node.type == NetworkNodeType.Folder -> 0
                        isSmbFolderLikeSource(node, sourceId) -> 1
                        isHttpFolderLikeSource(node, sourceId) -> 2
                        else -> 3
                    }
                }.thenBy { resolveNetworkNodeDisplayTitle(it).lowercase(Locale.ROOT) }
            )
            .map { node ->
                val isFolder = node.type == NetworkNodeType.Folder
                val sourceId = resolveNetworkNodeSourceId(node).orEmpty()
                val sourceScheme = runCatching { URI(sourceId).scheme }.getOrNull()?.lowercase(Locale.ROOT)
                val isSmbFolder = isSmbFolderLikeSource(node, sourceId)
                val isHttpFolder = isHttpFolderLikeSource(node, sourceId)
                val fallbackTitle = resolveNetworkNodeDisplayTitle(node)
                val displayTitle = if (isFolder) {
                    node.title
                } else {
                    buildRecentTrackDisplay(
                        title = node.metadataTitle.orEmpty(),
                        artist = node.metadataArtist.orEmpty(),
                        fallback = fallbackTitle
                    ).primaryText.orEmpty()
                }
                val kind = when {
                    isFolder -> BrowserEntryKind.DIRECTORY
                    isSmbFolder -> BrowserEntryKind.SMB_SHARE
                    isHttpFolder -> BrowserEntryKind.HTTP_SOURCE
                    else -> resolveRemoteFileKind(sourceId)
                }
                val subtitleIcon = if (isFolder) {
                    null
                } else {
                    when (sourceScheme) {
                        "smb" -> R.drawable.ic_smb_share
                        "http", "https" -> R.drawable.ic_world_code
                        else -> R.drawable.ic_public
                    }
                }
                val styledSub = if (isFolder) {
                    null
                } else {
                    buildStyledSubtitle(node, sourceId, sourceScheme, isSmbFolder, isHttpFolder)
                }
                val plainSub = if (isFolder) buildFolderSummary(node) else styledSub?.toString().orEmpty()
                BrowserEntryUiItem(
                    key = node.id.toString(),
                    title = displayTitle,
                    subtitle = plainSub,
                    kind = kind,
                    isRemote = true,
                    subtitleIconRes = subtitleIcon,
                    styledSubtitle = styledSub,
                    isLoadingMetadata = !isFolder && metadataRequests.values.any { node.id in it }
                )
            }
        adapter.submitList(entries)
        adapter.updateSelection(selectedIds.mapTo(mutableSetOf(), Long::toString), selectionMode)
        binding.networkEmptyCard.isVisible = entries.isEmpty()
        binding.networkEmptyTitle.text = if (currentParentId == null) "No network shares yet" else "This folder is empty"
        binding.tvEmptyNetwork.isVisible = false
        binding.fabAddNetworkSource.isVisible = !selectionMode
        val showControls = selectionMode || clipboard != null
        binding.networkControls.isVisible = showControls
        binding.tvNetworkStatus.isVisible = showControls
        binding.btnNetworkActions.isVisible = selectionMode
        binding.btnNetworkActions.isEnabled = selectedIds.isNotEmpty()
        binding.btnNetworkToggles.isVisible = selectionMode
        binding.btnNetworkPaste.isVisible = clipboard != null
        binding.btnNetworkCancel.contentDescription = if (selectionMode) {
            "Cancel selection mode"
        } else {
            "Cancel clipboard"
        }
        binding.tvNetworkStatus.text = if (selectionMode) {
            "${selectedIds.size} selected"
        } else {
            clipboard?.let {
                val modeLabel = if (it.move) "Move" else "Copy"
                "$modeLabel mode active. Open destination folder and tap Paste."
            }.orEmpty()
        }

        val crumbs = buildBreadcrumbs()
        binding.breadcrumbScroll.isVisible = crumbs.isNotEmpty()
        binding.breadcrumbChipGroup.removeAllViews()
        crumbs.forEach { (id, label) ->
            val chip = ItemBreadcrumbChipBinding.inflate(layoutInflater, binding.breadcrumbChipGroup, false).root
            chip.text = label
            chip.setOnClickListener {
                currentParentId = id
                clearSelection()
            }
            binding.breadcrumbChipGroup.addView(chip)
        }
    }

    private fun resolveRemoteFileKind(sourceId: String): BrowserEntryKind {
        val leafName = sourceLeafNameForDisplay(sourceId).orEmpty()
        if (leafName.isBlank()) return BrowserEntryKind.AUDIO
        return when (resolveDecoderArtworkHintForFileName(leafName, decoderExtensionHints)) {
            DecoderArtworkHint.TrackedFile -> BrowserEntryKind.TRACKED
            DecoderArtworkHint.GameFile -> BrowserEntryKind.GAME
            else -> if (fileMatchesSupportedExtensions(File(leafName), supportedExtensions)) {
                BrowserEntryKind.AUDIO
            } else {
                BrowserEntryKind.UNSUPPORTED
            }
        }
    }

    private fun buildFolderSummary(node: NetworkNode): String {
        val children = allNodes.filter { it.parentId == node.id }
        val folders = children.count { it.type == NetworkNodeType.Folder }
        return formatNetworkFolderSummary(folders, children.size - folders)
    }

    private fun buildStyledSubtitle(
        node: NetworkNode,
        sourceId: String,
        sourceScheme: String?,
        isSmbFolder: Boolean,
        isHttpFolder: Boolean
    ): CharSequence {
        val sourceTypeLabel = when (sourceScheme) {
            "smb" -> {
                val smbHostLabel = node.smbDiscoveredHostName
                    ?.trim()
                    .takeUnless { it.isNullOrBlank() }
                    ?: parseSmbSourceSpecFromInput(sourceId)?.host?.let(::normalizeSmbHostLabelForUi)
                if (smbHostLabel == null) "SMB" else "SMB ($smbHostLabel)"
            }
            "http" -> "HTTP"
            "https" -> "HTTPS"
            else -> null
        }
        val sourceLabel = resolveNetworkNodeDisplaySource(node)
        val formatLabel = if (isSmbFolder || isHttpFolder) {
            "Folder"
        } else {
            val leaf = sourceLeafNameForDisplay(sourceLabel).orEmpty()
            inferredPrimaryExtensionForName(leaf)?.uppercase(Locale.ROOT) ?: "Unknown"
        }
        return SpannableStringBuilder().apply {
            sourceTypeLabel?.let { label ->
                val trimmed = label.trim()
                val splitIndex = trimmed.indexOfFirst { it == ' ' || it == '(' }.let { idx ->
                    if (idx < 0) trimmed.length else idx
                }
                val start = length
                append(trimmed)
                if (splitIndex > 0) {
                    setSpan(StyleSpan(Typeface.BOLD), start, start + splitIndex, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                append(" \u2022 ")
            }
            append(formatLabel)
            if (sourceLabel.isNotBlank()) {
                append(" \u2022 ")
                append(sourceLabel)
            }
        }
    }

    private fun normalizeSmbHostLabelForUi(rawHost: String?): String? {
        val host = rawHost?.trim().takeUnless { it.isNullOrBlank() } ?: return null
        val withoutLocal = host.removeSuffix(".local").removeSuffix(".LOCAL").trimEnd('.')
        return withoutLocal.ifBlank { host }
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
                        save(draft.copy(
                            title = input.title,
                            source = buildSmbSourceId(smb.copy(username = null, password = null)),
                            sourceKind = NetworkSourceKind.Smb,
                            smbHost = smb.host,
                            smbShare = smb.share,
                            smbPath = smb.path
                        ))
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
                        val source = buildHttpSourceId(http.copy(username = null, password = null))
                        val root = normalizeHttpDirectoryPath(http.path).takeIf { input.treatAsRoot && isLikelyHttpDirectorySource(source) }
                        save(draft.copy(title = input.title, source = source, httpRootPath = root))
                    }
                }
            }
        }
    }

    private fun showEntryMenu(item: BrowserEntryUiItem, anchor: View) {
        val node = nodeFor(item) ?: return
        val source = resolveNetworkNodeSourceId(node).orEmpty()
        val folder = node.type == NetworkNodeType.Folder
        val type = when {
            folder -> 0
            node.sourceKind == NetworkSourceKind.Smb -> 2
            isHttpFolderLikeSource(node, source) -> 3
            else -> 1
        }
        val isFolderLike = !folder && (isSmbFolderLikeSource(node, source) || isHttpFolderLikeSource(node, source))
        SiliconPopupMenu.show(
            anchor,
            listOf(
                SiliconPopupMenu.Entry.Action("Edit", iconRes = R.drawable.ic_edit) { showEditor(type, node) },
                SiliconPopupMenu.Entry.Action("Info", iconRes = R.drawable.ic_info) { showInfo(node) },
                SiliconPopupMenu.Entry.Action("Copy", iconRes = R.drawable.ic_content_copy) { setClipboard(setOf(node.id), false) },
                SiliconPopupMenu.Entry.Action("Move", iconRes = R.drawable.ic_drive_file_move) { setClipboard(setOf(node.id), true) },
                SiliconPopupMenu.Entry.Action(
                    label = if (isFolderLike) "Pin folder to home" else "Pin file to home",
                    iconRes = R.drawable.ic_home,
                    enabled = !folder
                ) { pinNode(node) },
                SiliconPopupMenu.Entry.Action("Delete", iconRes = R.drawable.ic_delete) { deleteNodes(setOf(node.id)) },
                SiliconPopupMenu.Entry.Action("Refresh", iconRes = R.drawable.ic_refresh) { requestRefresh(setOf(node.id)) }
            )
        )
    }

    private fun showSelectionToggles(anchor: View) {
        SiliconPopupMenu.show(anchor, listOf(
            SiliconPopupMenu.Entry.Action("Select all", iconRes = R.drawable.ic_select_all) {
                allNodes.filter { it.parentId == currentParentId }.mapTo(selectedIds) { it.id }
                renderCurrentFolder()
            },
            SiliconPopupMenu.Entry.Action("Deselect all", iconRes = R.drawable.ic_close) {
                selectedIds.clear()
                renderCurrentFolder()
            }
        ))
    }

    private fun showSelectionMenu(anchor: View) {
        val ids = selectedIds.toSet()
        if (ids.isEmpty()) return
        SiliconPopupMenu.show(
            anchor,
            listOf(
                SiliconPopupMenu.Entry.Action("Info", iconRes = R.drawable.ic_info) {
                    val single = ids.singleOrNull()?.let { id -> allNodes.firstOrNull { it.id == id } }
                    if (single != null) showInfo(single)
                    else toast("Info is available for one entry at a time.")
                },
                SiliconPopupMenu.Entry.Action("Copy", iconRes = R.drawable.ic_content_copy) { setClipboard(ids, false) },
                SiliconPopupMenu.Entry.Action("Move", iconRes = R.drawable.ic_drive_file_move) { setClipboard(ids, true) },
                SiliconPopupMenu.Entry.Action("Delete", iconRes = R.drawable.ic_delete) { deleteNodes(ids) },
                SiliconPopupMenu.Entry.Action("Refresh", iconRes = R.drawable.ic_refresh) { requestRefresh(ids) }
            )
        )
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
            toast("Cannot move/copy into this location.")
            return
        }
        var updated = latest
        for (id in payload.ids) {
            val result = if (payload.move) moveNodeToParent(updated, id, currentParentId) else copyNodeSubtreeToParent(updated, id, currentParentId)
            if (result == null) {
                toast("Cannot move/copy into this location.")
                return
            }
            updated = result
        }
        writeNetworkNodes(prefs, updated)
        clipboard = null
        refreshNodes()
    }

    private fun deleteNodes(ids: Set<Long>) {
        val roots = normalizeSelectionRootIds(allNodes, ids)
        val single = roots.singleOrNull()?.let { id -> allNodes.firstOrNull { it.id == id } }
        val title = if (roots.size == 1) "Delete entry" else "Delete entries"
        val message = if (single != null) {
            "Delete \"${single.title}\" and all of its contents?"
        } else {
            "Delete ${roots.size} selected entries and their contents?"
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(title)
            .setMessage(message)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ ->
                val latest = readNetworkNodes(prefs)
                val deleted = roots.flatMapTo(mutableSetOf()) { collectNodeSubtreeIds(latest, it) }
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
            .setTitle("Info")
            .setMessage(buildString {
                appendLine(resolveNetworkNodeDisplayTitle(node))
                appendLine()
                fields.forEach { appendLine("${it.label}: ${it.value}") }
                if (node.type == NetworkNodeType.RemoteSource) {
                    appendLine()
                    appendLine("Remote")
                    append("Fetching additional info...")
                }
            })
            .setPositiveButton("Close", null)
            .show()
        if (node.type == NetworkNodeType.RemoteSource) {
            val job = viewLifecycleOwner.lifecycleScope.launch {
                val result = withContext(Dispatchers.IO) { runCatching { fetchRemoteNetworkInfoFields(node) } }
                if (!dialog.isShowing) return@launch
                dialog.setMessage(buildString {
                    appendLine(resolveNetworkNodeDisplayTitle(node))
                    appendLine()
                    fields.forEach { appendLine("${it.label}: ${it.value}") }
                    appendLine()
                    appendLine("Remote")
                    result.onSuccess { remote ->
                        if (remote.isEmpty()) {
                            append("No additional remote info available.")
                        } else {
                            remote.forEachIndexed { idx, field ->
                                if (idx > 0) appendLine()
                                append("${field.label}: ${field.value}")
                            }
                        }
                    }.onFailure { err ->
                        append(err.message?.takeIf { it.isNotBlank() } ?: "Failed to fetch remote info.")
                    }
                })
            }
            dialog.setOnDismissListener { job.cancel() }
        }
    }

    private fun requestRefresh(ids: Set<Long>) {
        val remoteIds = collectRefreshableRemoteSourceNodeIds(allNodes, ids)
        if (remoteIds.isEmpty()) {
            toast("No files available to refresh.")
        } else if (ids.size > 1 || allNodes.any { it.id in ids && it.type == NetworkNodeType.Folder }) {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("Refresh files")
                .setMessage("Refresh ${remoteIds.size} ${if (remoteIds.size == 1) "file" else "files"}?")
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
                .setTitle("Pin limit reached")
                .setMessage("Pinning this entry will replace $replaced.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Continue") { _, _ -> pin() }
                .show()
        } else pin()
    }

    private fun toast(message: String) {
        Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
    }

    fun handleBack(): Boolean {
        if (_binding == null) return false
        if (selectionMode) {
            clearSelection()
            return true
        }
        if (clipboard != null) {
            clipboard = null
            renderCurrentFolder()
            return true
        }
        val parent = currentParentId ?: return false
        currentParentId = allNodes.firstOrNull { it.id == parent }?.parentId
        renderCurrentFolder()
        return true
    }

    fun applyBottomInset(bottomPx: Int) {
        bottomInsetPx = bottomPx
        if (_binding != null) applyBottomPadding()
    }

    private fun applyBottomPadding() {
        val rv = binding.rvNetworkEntries
        val basePad = (96 * resources.displayMetrics.density).toInt()
        rv.setPadding(rv.paddingLeft, rv.paddingTop, rv.paddingRight, basePad + bottomInsetPx)
        binding.fabAddNetworkSource.translationY = -bottomInsetPx.toFloat()
    }
}
