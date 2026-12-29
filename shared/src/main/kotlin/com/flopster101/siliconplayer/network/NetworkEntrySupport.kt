package com.flopster101.siliconplayer

import java.io.InputStream
import java.net.URI
import java.net.URLDecoder
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class NetworkInfoField(
    val label: String,
    val value: String
)

internal fun collectNodeSubtreeIds(nodes: List<NetworkNode>, rootNodeId: Long): Set<Long> {
    val nodesById = nodes.associateBy { it.id }
    if (!nodesById.containsKey(rootNodeId)) return emptySet()
    val childrenByParent = nodes.groupBy { it.parentId }
    val visited = LinkedHashSet<Long>()
    val pending = ArrayDeque<Long>()
    pending.add(rootNodeId)
    while (pending.isNotEmpty()) {
        val nodeId = pending.removeFirst()
        if (!visited.add(nodeId)) continue
        childrenByParent[nodeId].orEmpty().forEach { child ->
            pending.add(child.id)
        }
    }
    return visited
}

internal fun collectRefreshableRemoteSourceNodeIds(
    nodes: List<NetworkNode>,
    rootNodeIds: Set<Long>
): Set<Long> {
    if (rootNodeIds.isEmpty()) return emptySet()
    val nodesById = nodes.associateBy { it.id }
    val normalizedRootIds = normalizeSelectionRootIds(nodes, rootNodeIds)
    val effectiveRootIds = if (normalizedRootIds.isEmpty()) rootNodeIds.toList() else normalizedRootIds
    val refreshableIds = LinkedHashSet<Long>()
    effectiveRootIds.forEach { rootNodeId ->
        val subtreeIds = collectNodeSubtreeIds(nodes, rootNodeId)
        subtreeIds.forEach { nodeId ->
            val node = nodesById[nodeId] ?: return@forEach
            if (node.type == NetworkNodeType.RemoteSource) {
                refreshableIds += nodeId
            }
        }
    }
    return refreshableIds
}

internal fun normalizeSelectionRootIds(
    nodes: List<NetworkNode>,
    selectedNodeIds: Set<Long>
): List<Long> {
    if (selectedNodeIds.isEmpty()) return emptyList()
    val nodesById = nodes.associateBy { it.id }
    val selectedExistingIds = selectedNodeIds.filter { nodesById.containsKey(it) }.toSet()
    if (selectedExistingIds.isEmpty()) return emptyList()

    fun hasSelectedAncestor(nodeId: Long): Boolean {
        var cursor = nodesById[nodeId]?.parentId
        while (cursor != null) {
            if (selectedExistingIds.contains(cursor)) return true
            cursor = nodesById[cursor]?.parentId
        }
        return false
    }

    return nodes.asSequence()
        .map { it.id }
        .filter { selectedExistingIds.contains(it) }
        .filterNot(::hasSelectedAncestor)
        .toList()
}

internal fun copyNodeSubtreeToParent(
    nodes: List<NetworkNode>,
    sourceNodeId: Long,
    targetParentId: Long?
): List<NetworkNode>? {
    if (targetParentId != null && nodes.none { it.id == targetParentId && it.type == NetworkNodeType.Folder }) {
        return null
    }
    val nodesById = nodes.associateBy { it.id }
    val sourceNode = nodesById[sourceNodeId] ?: return null
    val childrenByParent = nodes.groupBy { it.parentId }
    val orderedSubtreeNodes = mutableListOf<NetworkNode>()
    val pending = ArrayDeque<Long>()
    pending.add(sourceNode.id)
    while (pending.isNotEmpty()) {
        val nodeId = pending.removeFirst()
        val node = nodesById[nodeId] ?: continue
        orderedSubtreeNodes += node
        childrenByParent[nodeId].orEmpty().forEach { child ->
            pending.add(child.id)
        }
    }
    if (orderedSubtreeNodes.isEmpty()) return null

    var nextId = nextNetworkNodeId(nodes)
    val remappedIds = HashMap<Long, Long>(orderedSubtreeNodes.size)
    val copiedNodes = orderedSubtreeNodes.map { node ->
        val newId = nextId++
        remappedIds[node.id] = newId
        val newParentId = if (node.id == sourceNodeId) {
            targetParentId
        } else {
            remappedIds[node.parentId] ?: targetParentId
        }
        node.copy(id = newId, parentId = newParentId)
    }
    return nodes + copiedNodes
}

internal fun moveNodeToParent(
    nodes: List<NetworkNode>,
    sourceNodeId: Long,
    targetParentId: Long?
): List<NetworkNode>? {
    if (targetParentId != null && nodes.none { it.id == targetParentId && it.type == NetworkNodeType.Folder }) {
        return null
    }
    val sourceNode = nodes.firstOrNull { it.id == sourceNodeId } ?: return null
    if (sourceNode.parentId == targetParentId) {
        return nodes
    }
    val sourceSubtreeIds = collectNodeSubtreeIds(nodes, sourceNodeId)
    if (targetParentId != null && sourceSubtreeIds.contains(targetParentId)) {
        return null
    }
    return nodes.map { node ->
        if (node.id == sourceNodeId) {
            node.copy(parentId = targetParentId)
        } else {
            node
        }
    }
}

internal fun isSmbFolderLikeSource(entry: NetworkNode, sourceId: String): Boolean {
    if (entry.type != NetworkNodeType.RemoteSource || entry.sourceKind != NetworkSourceKind.Smb) {
        return false
    }
    val spec = resolveNetworkNodeSmbSpec(entry) ?: return false
    if (spec.share.isBlank()) return true
    val normalizedPath = spec.path?.trim().orEmpty()
    if (normalizedPath.isBlank()) return true
    val leaf = normalizedPath.substringAfterLast('/').trim()
    if (leaf.isBlank()) return true
    return inferredPrimaryExtensionForName(leaf) == null || sourceId.endsWith("/")
}

internal fun isHttpFolderLikeSource(entry: NetworkNode, sourceId: String): Boolean {
    if (entry.type != NetworkNodeType.RemoteSource || entry.sourceKind == NetworkSourceKind.Smb) {
        return false
    }
    return isLikelyHttpDirectorySource(sourceId)
}

internal fun buildCurrentNetworkInfoFields(entry: NetworkNode): List<NetworkInfoField> {
    val sourceId = resolveNetworkNodeSourceId(entry).orEmpty()
    val scheme = runCatching { URI(sourceId).scheme }.getOrNull()?.lowercase(Locale.ROOT)
    val fields = mutableListOf<NetworkInfoField>()
    fields += NetworkInfoField(
        label = "Entry type",
        value = if (entry.type == NetworkNodeType.Folder) "Folder" else "Remote source"
    )

    if (entry.type == NetworkNodeType.RemoteSource) {
        val sourceKindLabel = when {
            entry.sourceKind == NetworkSourceKind.Smb -> "SMB"
            scheme == "http" -> "HTTP"
            scheme == "https" -> "HTTPS"
            else -> "Generic"
        }
        fields += NetworkInfoField("Source kind", sourceKindLabel)
        val displaySource = resolveNetworkNodeDisplaySource(entry).trim()
        if (displaySource.isNotBlank()) {
            fields += NetworkInfoField("Source", netEntryUriDecode(displaySource))
        }

        when {
            entry.sourceKind == NetworkSourceKind.Smb -> {
                val spec = resolveNetworkNodeSmbSpec(entry) ?: parseSmbSourceSpecFromInput(sourceId)
                fields += NetworkInfoField(
                    "Uses password",
                    if (spec?.password?.isNotBlank() == true) "Yes" else "No"
                )
                spec?.let {
                    fields += NetworkInfoField("Host", it.host)
                    if (it.share.isNotBlank()) {
                        fields += NetworkInfoField("Share", netEntryUriDecode(it.share))
                    }
                    val normalizedPath = it.path?.trim().orEmpty().trim('/')
                    fields += NetworkInfoField(
                        "Path",
                        if (normalizedPath.isBlank()) "/" else netEntryUriDecode("/$normalizedPath")
                    )
                    if (!it.username.isNullOrBlank()) {
                        fields += NetworkInfoField("Username", it.username.orEmpty())
                    }
                }
                entry.smbDiscoveredHostName
                    ?.trim()
                    .takeUnless { it.isNullOrBlank() }
                    ?.let { fields += NetworkInfoField("Resolved host", it) }
            }

            scheme == "http" || scheme == "https" -> {
                val spec = resolveNetworkNodeHttpSpec(entry) ?: resolveCredentialedHttpSpec(sourceId)
                fields += NetworkInfoField(
                    "Uses password",
                    if (spec?.password?.isNotBlank() == true) "Yes" else "No"
                )
                spec?.let {
                    fields += NetworkInfoField("Host", it.host)
                    fields += NetworkInfoField("Path", netEntryUriDecode(normalizeHttpPath(it.path)))
                    if (!it.username.isNullOrBlank()) {
                        fields += NetworkInfoField("Username", it.username.orEmpty())
                    }
                }
                entry.httpDiscoveredSiteName
                    ?.trim()
                    .takeUnless { it.isNullOrBlank() }
                    ?.let { fields += NetworkInfoField("Resolved site", it) }
            }

            else -> {
                fields += NetworkInfoField("Uses password", "No")
            }
        }
    }
    return fields
}

internal suspend fun fetchRemoteNetworkInfoFields(entry: NetworkNode): List<NetworkInfoField> {
    if (entry.type != NetworkNodeType.RemoteSource) return emptyList()
    val sourceId = resolveNetworkNodeSourceId(entry).orEmpty()
    if (sourceId.isBlank()) return emptyList()
    return when {
        entry.sourceKind == NetworkSourceKind.Smb -> fetchSmbRemoteInfoFields(entry, sourceId)
        resolveNetworkNodeHttpSpec(entry) != null || resolveCredentialedHttpSpec(sourceId) != null ->
            fetchHttpRemoteInfoFields(
                resolveNetworkNodeHttpSpec(entry)
                    ?: resolveCredentialedHttpSpec(sourceId)
                    ?: return emptyList()
            )
        else -> emptyList()
    }
}

internal suspend fun fetchSmbRemoteInfoFields(
    entry: NetworkNode,
    sourceId: String
): List<NetworkInfoField> {
    val spec = resolveNetworkNodeSmbSpec(entry) ?: parseSmbSourceSpecFromInput(sourceId) ?: return emptyList()
    val fields = mutableListOf<NetworkInfoField>()
    resolveSmbHostDisplayName(spec)
        .getOrThrow()
        ?.trim()
        .takeUnless { it.isNullOrBlank() }
        ?.let { fields += NetworkInfoField("Resolved host", it) }

    if (spec.share.isBlank()) {
        val shares = listSmbHostShareEntries(spec).getOrThrow()
        fields += NetworkInfoField("Shares found", shares.size.toString())
        val sampleShares = shares
            .take(6)
            .joinToString(", ") { it.name }
            .trim()
        if (sampleShares.isNotBlank()) {
            fields += NetworkInfoField("Sample shares", sampleShares)
        }
    } else {
        val entries = listSmbDirectoryEntries(spec, spec.path).getOrThrow()
        val folders = entries.count { it.isDirectory }
        val files = entries.size - folders
        fields += NetworkInfoField("Remote entries", entries.size.toString())
        fields += NetworkInfoField("Folders", folders.toString())
        fields += NetworkInfoField("Files", files.toString())
    }
    return fields
}

internal suspend fun fetchHttpRemoteInfoFields(spec: HttpSourceSpec): List<NetworkInfoField> {
    return withContext(Dispatchers.IO) {
        val credentialedSpec = NetworkCredentialStore.applyTo(spec)
        val resolvedSiteName = resolveHttpSiteDisplayName(credentialedSpec).getOrNull()
            ?.trim()
            .takeUnless { it.isNullOrBlank() }
        val connection = NativeHttpConnection(buildHttpRequestUri(credentialedSpec)).apply {
            connectTimeout = 15_000
            readTimeout = 20_000
            instanceFollowRedirects = true
            requestMethod = "HEAD"
            setRequestProperty("User-Agent", "SiliconPlayer/1.0 (Android)")
            httpBasicAuthorizationHeader(credentialedSpec.username, credentialedSpec.password)?.let { header ->
                setRequestProperty("Authorization", header)
            }
        }

        try {
            val responseCode = connection.responseCode
            val responseMessage = connection.responseMessage.orEmpty()
            if (responseCode !in 200..399) {
                throw IllegalStateException(
                    if (responseMessage.isBlank()) {
                        "HTTP $responseCode"
                    } else {
                        "HTTP $responseCode: $responseMessage"
                    }
                )
            }

            buildList {
                resolvedSiteName?.let { add(NetworkInfoField("Resolved site", it)) }
                val statusLabel = if (responseMessage.isBlank()) {
                    responseCode.toString()
                } else {
                    "$responseCode $responseMessage"
                }
                add(NetworkInfoField("HTTP status", statusLabel))

                connection.getHeaderField("Server")
                    ?.trim()
                    .takeUnless { it.isNullOrBlank() }
                    ?.let { add(NetworkInfoField("Server", it)) }

                connection.getHeaderField("Content-Type")
                    ?.trim()
                    .takeUnless { it.isNullOrBlank() }
                    ?.let { add(NetworkInfoField("Content type", it)) }

                val contentLength = connection.getHeaderFieldLong("Content-Length", -1L)
                if (contentLength >= 0L) {
                    add(NetworkInfoField("Content length", formatByteCount(contentLength)))
                }

                val lastModified = connection.lastModified
                if (lastModified > 0L) {
                    add(NetworkInfoField("Last modified", Date(lastModified).toString()))
                }

                connection.getHeaderField("Accept-Ranges")
                    ?.trim()
                    .takeUnless { it.isNullOrBlank() }
                    ?.let { add(NetworkInfoField("Accept-Ranges", it)) }
            }
        } finally {
            connection.disconnect()
        }
    }
}

internal fun netEntryUriDecode(value: String): String =
    try { URLDecoder.decode(value, "UTF-8") } catch (_: Exception) { value }

internal suspend fun resolveHttpSiteDisplayName(spec: HttpSourceSpec): Result<String?> =
    withContext(Dispatchers.IO) {
        runCatching {
            val normalizedSpec = NetworkCredentialStore.applyTo(spec).copy(query = null)
            val rootSpec = normalizedSpec.copy(path = "/", query = null)
            resolveHttpSiteDisplayNameForSpec(normalizedSpec)
                ?: resolveHttpSiteDisplayNameForSpec(rootSpec)
        }
    }

private fun resolveHttpSiteDisplayNameForSpec(spec: HttpSourceSpec): String? {
    val requestUrl = buildHttpRequestUri(spec)
    val connection = NativeHttpConnection(requestUrl).apply {
        connectTimeout = 15_000
        readTimeout = 20_000
        instanceFollowRedirects = true
        requestMethod = "GET"
        setRequestProperty("User-Agent", "SiliconPlayer/1.0 (Android)")
        setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
        setRequestProperty("Connection", "close")
        httpBasicAuthorizationHeader(spec.username, spec.password)?.let { header ->
            setRequestProperty("Authorization", header)
        }
    }
    return try {
        val responseCode = connection.responseCode
        if (responseCode !in 200..299) return null
        val contentType = connection.contentType.orEmpty()
        if (!contentType.contains("text/html", ignoreCase = true) &&
            !contentType.contains("application/xhtml", ignoreCase = true)
        ) {
            return null
        }
        val htmlSnippet = connection.inputStream.use { input ->
            readLimitedUtf8Text(input, maxBytes = 24 * 1024)
        }
        parseHttpSiteNameFromHtml(htmlSnippet)
    } finally {
        connection.disconnect()
    }
}

private fun readLimitedUtf8Text(
    input: InputStream,
    maxBytes: Int
): String {
    val buffer = ByteArray(maxBytes)
    var totalRead = 0
    while (totalRead < maxBytes) {
        val read = input.read(buffer, totalRead, maxBytes - totalRead)
        if (read <= 0) break
        totalRead += read
    }
    return buffer.copyOf(totalRead).toString(Charsets.UTF_8)
}

private val HTTP_META_SITE_NAME_REGEX = Regex(
    "<meta[^>]+(?:property|name)\\s*=\\s*[\"'](?:og:site_name|application-name)[\"'][^>]*content\\s*=\\s*[\"']([^\"']+)[\"'][^>]*>",
    RegexOption.IGNORE_CASE
)
private val HTTP_META_SITE_NAME_ALT_REGEX = Regex(
    "<meta[^>]*content\\s*=\\s*[\"']([^\"']+)[\"'][^>]+(?:property|name)\\s*=\\s*[\"'](?:og:site_name|application-name)[\"'][^>]*>",
    RegexOption.IGNORE_CASE
)
private val HTTP_TITLE_REGEX = Regex(
    "<title[^>]*>(.*?)</title>",
    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
)

private fun parseHttpSiteNameFromHtml(html: String): String? {
    fun normalizeCandidate(raw: String?): String? {
        val normalized = raw
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            ?.let(::netEntryUriDecode)
            .orEmpty()
        if (normalized.isBlank()) return null
        return normalized
    }

    val fromMeta = HTTP_META_SITE_NAME_REGEX.find(html)?.groupValues?.getOrNull(1)
        ?: HTTP_META_SITE_NAME_ALT_REGEX.find(html)?.groupValues?.getOrNull(1)
    normalizeCandidate(fromMeta)?.let { return it }

    val fromTitle = HTTP_TITLE_REGEX.find(html)?.groupValues?.getOrNull(1)
    normalizeCandidate(fromTitle)?.let { return it }

    return null
}
