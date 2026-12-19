package com.flopster101.siliconplayer

import com.flopster101.siliconplayer.platform.AppPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLDecoder

private const val NETWORK_NODE_TYPE_FOLDER = "folder"
private const val NETWORK_NODE_TYPE_REMOTE_SOURCE = "remote_source"
private const val NETWORK_SOURCE_KIND_GENERIC = "generic"
private const val NETWORK_SOURCE_KIND_SMB = "smb"

internal enum class NetworkNodeType {
    Folder,
    RemoteSource
}

internal enum class NetworkSourceKind {
    Generic,
    Smb
}

internal data class NetworkNode(
    val id: Long,
    val parentId: Long?,
    val type: NetworkNodeType,
    val title: String,
    val source: String? = null,
    val sourceKind: NetworkSourceKind = NetworkSourceKind.Generic,
    val smbHost: String? = null,
    val smbShare: String? = null,
    val smbPath: String? = null,
    val smbUsername: String? = null,
    val smbPassword: String? = null,
    val httpRootPath: String? = null,
    val smbDiscoveredHostName: String? = null,
    val httpDiscoveredSiteName: String? = null,
    val metadataTitle: String? = null,
    val metadataArtist: String? = null
)

internal object NetworkNodesHolder {
    @Volatile
    var current: List<NetworkNode> = emptyList()
}

internal fun nextNetworkNodeId(nodes: List<NetworkNode>): Long {
    return (nodes.maxOfOrNull { it.id } ?: 0L) + 1L
}

private const val NETWORK_NODES_FILE_NAME = "network.json"

internal fun networkNodesFile(configDir: File): File = File(configDir, NETWORK_NODES_FILE_NAME)

internal fun readNetworkNodes(prefs: AppPreferences): List<NetworkNode> {
    return decodeNetworkNodes(prefs.getString(AppPreferenceKeys.NETWORK_SAVED_NODES, null))
}

internal fun readNetworkNodes(
    configDir: File,
    legacyPrefs: AppPreferences? = null
): List<NetworkNode> {
    val file = File(configDir, NETWORK_NODES_FILE_NAME)
    val legacyKey = AppPreferenceKeys.NETWORK_SAVED_NODES
    firstParsableJson(readCandidateTexts(file), isObject = false)?.let { raw ->
        clearLegacyDomainKey(legacyPrefs, legacyKey)
        return decodeNetworkNodes(raw)
    }
    if (legacyPrefs != null && legacyPrefs.contains(legacyKey)) {
        val migrated = decodeNetworkNodes(legacyPrefs.getString(legacyKey, null))
        writeTextAtomic(file, encodeNetworkNodes(migrated))
        clearLegacyDomainKey(legacyPrefs, legacyKey)
        return migrated
    }
    return emptyList()
}

internal fun decodeNetworkNodes(raw: String?): List<NetworkNode> {
    val canonical = SiliconCoreBridge.networkNodesDecodeJson(raw)
    return readNetworkNodesFromJson(JSONArray(canonical)).also { nodes ->
        if (nodes.isNotEmpty() || raw.isNullOrBlank()) {
            NetworkNodesHolder.current = nodes
        }
    }
}

private fun readNetworkNodesFromJson(array: JSONArray): List<NetworkNode> {
    val nodes = mutableListOf<NetworkNode>()
    for (index in 0 until array.length()) {
        val objectValue = array.optJSONObject(index) ?: continue
        val id = objectValue.optLong("id", -1L)
        if (id < 0L) continue
        val parentId = if (objectValue.has("parentId") && !objectValue.isNull("parentId")) {
            objectValue.optLong("parentId", -1L).takeIf { it >= 0L }
        } else {
            null
        }
        val title = objectValue.optString("title", "").trim()
        when (objectValue.optString("type", "")) {
            NETWORK_NODE_TYPE_FOLDER -> nodes += NetworkNode(
                id = id,
                parentId = parentId,
                type = NetworkNodeType.Folder,
                title = title
            )
            NETWORK_NODE_TYPE_REMOTE_SOURCE -> {
                val source = objectValue.optString("source", "").trim()
                rememberEmbeddedNetworkCredentials(source)
                val sourceKind = if (objectValue.optString("sourceKind", "").trim() == NETWORK_SOURCE_KIND_SMB) {
                    NetworkSourceKind.Smb
                } else {
                    NetworkSourceKind.Generic
                }
                val smbSpec = if (sourceKind == NetworkSourceKind.Smb) {
                    buildSmbSourceSpec(
                        host = objectValue.optString("smbHost", "").trim(),
                        share = objectValue.optString("smbShare", "").trim(),
                        path = objectValue.optString("smbPath", "").trim().ifBlank { null },
                        username = objectValue.optString("smbUsername", "").trim().ifBlank { null },
                        password = objectValue.optString("smbPassword", "").trim().ifBlank { null }
                    )?.also { spec ->
                        if (!spec.username.isNullOrBlank() || !spec.password.isNullOrBlank()) {
                            NetworkCredentialStore.remember(spec)
                        }
                    }
                } else {
                    parseHttpSourceSpecFromInput(source)?.also { spec ->
                        if (!spec.username.isNullOrBlank() || !spec.password.isNullOrBlank()) {
                            NetworkCredentialStore.remember(spec)
                        }
                    }
                    null
                }
                nodes += NetworkNode(
                    id = id,
                    parentId = parentId,
                    type = NetworkNodeType.RemoteSource,
                    title = title,
                    source = source,
                    sourceKind = sourceKind,
                    smbHost = smbSpec?.host,
                    smbShare = smbSpec?.share,
                    smbPath = smbSpec?.path,
                    smbUsername = null,
                    smbPassword = null,
                    httpRootPath = objectValue.optString("httpRootPath", "").ifBlank { null },
                    smbDiscoveredHostName = objectValue.optString("smbDiscoveredHostName", "").ifBlank { null },
                    httpDiscoveredSiteName = objectValue.optString("httpDiscoveredSiteName", "").ifBlank { null },
                    metadataTitle = objectValue.optString("metadataTitle", "").ifBlank { null },
                    metadataArtist = objectValue.optString("metadataArtist", "").ifBlank { null }
                )
            }
        }
    }
    return nodes
}

internal fun encodeNetworkNodes(
    nodes: List<NetworkNode>
): String {
    val array = JSONArray()
    nodes.forEach { node ->
        val objectValue = JSONObject()
            .put("id", node.id)
            .put("parentId", node.parentId ?: -1L)
            .put("title", node.title)
        when (node.type) {
            NetworkNodeType.Folder -> {
                objectValue.put("type", NETWORK_NODE_TYPE_FOLDER)
            }
            NetworkNodeType.RemoteSource -> {
                objectValue
                    .put("type", NETWORK_NODE_TYPE_REMOTE_SOURCE)
                    .put("source", node.source.orEmpty())
                    .put("sourceKind", if (node.sourceKind == NetworkSourceKind.Smb) NETWORK_SOURCE_KIND_SMB else NETWORK_SOURCE_KIND_GENERIC)
                    .put("smbHost", node.smbHost.orEmpty())
                    .put("smbShare", node.smbShare.orEmpty())
                    .put("smbPath", node.smbPath.orEmpty())
                    .put("smbUsername", node.smbUsername.orEmpty())
                    .put("smbPassword", node.smbPassword.orEmpty())
                    .put("httpRootPath", node.httpRootPath.orEmpty())
                    .put("smbDiscoveredHostName", node.smbDiscoveredHostName.orEmpty())
                    .put("httpDiscoveredSiteName", node.httpDiscoveredSiteName.orEmpty())
                    .put("metadataTitle", node.metadataTitle.orEmpty())
                    .put("metadataArtist", node.metadataArtist.orEmpty())
            }
        }
        array.put(objectValue)
    }
    return SiliconCoreBridge.networkNodesEncodeJson(array.toString())
}

internal fun writeNetworkNodes(
    prefs: AppPreferences,
    nodes: List<NetworkNode>
) {
    NetworkNodesHolder.current = nodes
    prefs.edit().putString(AppPreferenceKeys.NETWORK_SAVED_NODES, encodeNetworkNodes(nodes)).apply()
}

internal fun writeNetworkNodes(
    configDir: File,
    nodes: List<NetworkNode>
) {
    NetworkNodesHolder.current = nodes
    writeTextAtomic(File(configDir, NETWORK_NODES_FILE_NAME), encodeNetworkNodes(nodes))
}

// Saved sources and their stored credentials are cleared together on both
// platforms until a dedicated credential manager exists.
internal fun clearSavedNetworkSources(prefs: AppPreferences) {
    NetworkCredentialStore.clearAll()
    NetworkNodesHolder.current = emptyList()
    prefs.edit()
        .remove(AppPreferenceKeys.NETWORK_SAVED_NODES)
        .remove(AppPreferenceKeys.NETWORK_CREDENTIALS_JSON)
        .apply()
    DomainStoreDirs.configDir?.let { deleteStoreFile(networkNodesFile(it)) }
}

internal fun mergeNetworkSourceMetadata(
    nodes: List<NetworkNode>,
    sourceId: String,
    title: String?,
    artist: String?
): List<NetworkNode> {
    val nodesJson = JSONArray().apply { nodes.forEach { put(networkNodeToJson(it)) } }
    val merged = SiliconCoreBridge.networkMergeSourceMetadata(
        nodesJson.toString(),
        sourceId,
        title,
        artist
    )
    return readNetworkNodesFromJson(JSONArray(merged))
}

internal fun formatNetworkFolderSummary(
    folderCount: Int,
    sourceCount: Int
): String {
    val parts = mutableListOf<String>()
    if (folderCount > 0) {
        parts += pluralizeNetworkCount(folderCount, "folder")
    }
    if (sourceCount > 0 || folderCount == 0) {
        parts += pluralizeNetworkCount(sourceCount, "source")
    }
    return parts.joinToString(" • ")
}

private fun pluralizeNetworkCount(count: Int, singular: String): String {
    val word = if (count == 1) singular else "${singular}s"
    return "$count $word"
}

private fun networkNodeToJson(node: NetworkNode): JSONObject {
    val objectValue = JSONObject()
        .put("id", node.id)
        .put("parentId", node.parentId ?: -1L)
        .put("title", node.title)
        .put("source", node.source ?: JSONObject.NULL)
        .put("sourceKind", if (node.sourceKind == NetworkSourceKind.Smb) NETWORK_SOURCE_KIND_SMB else NETWORK_SOURCE_KIND_GENERIC)
        .put("smbHost", node.smbHost ?: JSONObject.NULL)
        .put("smbShare", node.smbShare ?: JSONObject.NULL)
        .put("smbPath", node.smbPath ?: JSONObject.NULL)
        .put("smbUsername", node.smbUsername ?: JSONObject.NULL)
        .put("smbPassword", node.smbPassword ?: JSONObject.NULL)
        .put("httpRootPath", node.httpRootPath ?: JSONObject.NULL)
        .put("smbDiscoveredHostName", node.smbDiscoveredHostName ?: JSONObject.NULL)
        .put("httpDiscoveredSiteName", node.httpDiscoveredSiteName ?: JSONObject.NULL)
        .put("metadataTitle", node.metadataTitle ?: JSONObject.NULL)
        .put("metadataArtist", node.metadataArtist ?: JSONObject.NULL)
    return objectValue.put(
        "type",
        if (node.type == NetworkNodeType.Folder) NETWORK_NODE_TYPE_FOLDER else NETWORK_NODE_TYPE_REMOTE_SOURCE
    )
}

internal fun resolveNetworkNodeSmbSpec(node: NetworkNode): SmbSourceSpec? {
    if (node.type != NetworkNodeType.RemoteSource || node.sourceKind != NetworkSourceKind.Smb) return null
    val parsed = buildSmbSourceSpec(
        host = node.smbHost.orEmpty(),
        share = node.smbShare.orEmpty(),
        path = node.smbPath,
        username = node.smbUsername,
        password = node.smbPassword
    ) ?: node.source?.let(::parseSmbSourceSpecFromInput)
    return parsed?.let(NetworkCredentialStore::applyTo)
}

internal fun resolveNetworkNodeHttpSpec(node: NetworkNode): HttpSourceSpec? {
    if (node.type != NetworkNodeType.RemoteSource || node.sourceKind == NetworkSourceKind.Smb) {
        return null
    }
    val source = node.source?.trim().takeUnless { it.isNullOrBlank() } ?: return null
    val parsed = parseHttpSourceSpecFromInput(source) ?: return null
    return NetworkCredentialStore.applyTo(parsed)
}

internal fun resolveNetworkNodeSourceId(node: NetworkNode): String? {
    if (node.type != NetworkNodeType.RemoteSource) return null
    return if (node.sourceKind == NetworkSourceKind.Smb) {
        resolveNetworkNodeSmbSpec(node)?.let(::buildSmbSourceId)
    } else {
        resolveNetworkNodeHttpSpec(node)?.let(::buildHttpSourceId)
            ?: node.source?.trim().takeUnless { it.isNullOrBlank() }
    }
}

internal fun resolveNetworkNodeOpenInput(node: NetworkNode): String? {
    if (node.type != NetworkNodeType.RemoteSource) return null
    return if (node.sourceKind == NetworkSourceKind.Smb) {
        resolveNetworkNodeSmbSpec(node)?.let(::buildSmbRequestUri)
    } else {
        val httpSpec = resolveNetworkNodeHttpSpec(node)
        if (httpSpec != null) {
            buildHttpRequestUri(httpSpec)
        } else {
            node.source?.trim().takeUnless { it.isNullOrBlank() }
        }
    }
}

internal fun resolveNetworkNodeHttpRootPath(node: NetworkNode): String? {
    return SiliconCoreBridge.networkNodeResolveHttpRootPath(networkNodeToJson(node).toString())
        .takeUnless { it.isBlank() }
}

internal fun resolveNetworkNodeDisplaySource(node: NetworkNode): String {
    return SiliconCoreBridge.networkNodeResolveDisplaySource(networkNodeToJson(node).toString())
}

internal fun resolveNetworkNodeDisplayTitle(node: NetworkNode): String {
    return SiliconCoreBridge.networkNodeResolveDisplayTitle(networkNodeToJson(node).toString())
}

internal fun rememberHttpCredentialsForNetworkNode(
    nodes: List<NetworkNode>,
    sourceNodeId: Long?,
    username: String?,
    password: String?
): List<NetworkNode> {
    val targetSpec = sourceNodeId
        ?.let { id -> nodes.firstOrNull { it.id == id } }
        ?.let(::resolveNetworkNodeHttpSpec)
    if (targetSpec != null) {
        NetworkCredentialStore.remember(targetSpec, username, password)
    }
    return nodes
}

private fun isLegacyAutoSmbTitle(title: String, spec: SmbSourceSpec?): Boolean {
    if (spec == null) return false
    val normalizedTitle = title.trim()
    if (normalizedTitle.isBlank()) return false
    val autoCandidates = buildList {
        add(spec.host)
        if (spec.share.isNotBlank()) {
            add("${spec.host}/${spec.share}")
            if (!spec.path.isNullOrBlank()) {
                add("${spec.host}/${spec.share}/${spec.path}")
            }
        }
    }
    return autoCandidates.any { candidate ->
        normalizedTitle.equals(candidate, ignoreCase = true)
    }
}

private fun isLegacyAutoHttpTitle(title: String, spec: HttpSourceSpec?): Boolean {
    if (spec == null) return false
    val normalizedTitle = title.trim()
    if (normalizedTitle.isBlank()) return false
    val displayUri = buildHttpDisplayUri(spec)
    val decodedDisplayUri = try { URLDecoder.decode(displayUri, "UTF-8") } catch (_: Exception) { displayUri }
    val normalizedTitleNoSlash = normalizedTitle.removeSuffix("/")
    val displayUriNoSlash = displayUri.removeSuffix("/")
    val decodedDisplayUriNoSlash = decodedDisplayUri.removeSuffix("/")
    return normalizedTitle.equals(displayUri, ignoreCase = true) ||
        normalizedTitle.equals(decodedDisplayUri, ignoreCase = true) ||
        normalizedTitleNoSlash.equals(displayUriNoSlash, ignoreCase = true) ||
        normalizedTitleNoSlash.equals(decodedDisplayUriNoSlash, ignoreCase = true)
}

private fun normalizeSmbHostDisplayLabel(rawHost: String): String {
    val host = rawHost.trim()
    if (host.isBlank()) return host
    val withoutLocal = host.removeSuffix(".local").removeSuffix(".LOCAL").trimEnd('.')
    return withoutLocal.ifBlank { host }
}
