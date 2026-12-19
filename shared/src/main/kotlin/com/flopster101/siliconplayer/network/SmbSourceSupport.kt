package com.flopster101.siliconplayer

import java.util.Locale

internal data class SmbSourceSpec(
    val host: String,
    val share: String,
    val path: String? = null,
    val username: String? = null,
    val password: String? = null
)

internal fun buildSmbSourceSpec(
    host: String,
    share: String,
    path: String?,
    username: String?,
    password: String?
): SmbSourceSpec? {
    val normalizedHost = host.trim().lowercase(Locale.ROOT).ifBlank { return null }
    val normalizedShare = share.trim().trim('/').trim('\\')
    val normalizedPath = if (normalizedShare.isBlank()) {
        null
    } else {
        normalizeSmbPathForShare(path)
    }
    val normalizedUsername = username?.trim().takeUnless { it.isNullOrBlank() }
    val normalizedPassword = password?.trim().takeUnless { it.isNullOrBlank() }
    return SmbSourceSpec(
        host = normalizedHost,
        share = normalizedShare,
        path = normalizedPath,
        username = normalizedUsername,
        password = normalizedPassword
    )
}

internal fun smbSpecToJson(spec: SmbSourceSpec): String {
    return org.json.JSONObject()
        .put("host", spec.host)
        .put("share", spec.share)
        .put("path", spec.path ?: org.json.JSONObject.NULL)
        .put("username", spec.username ?: org.json.JSONObject.NULL)
        .put("password", spec.password ?: org.json.JSONObject.NULL)
        .toString()
}

private fun parseSmbSpecJson(raw: String): SmbSourceSpec? {
    if (raw.isBlank()) return null
    return runCatching {
        val json = org.json.JSONObject(raw)
        SmbSourceSpec(
            host = json.optString("host"),
            share = json.optString("share"),
            path = json.optString("path", "").ifBlank { null },
            username = json.optString("username", "").ifBlank { null },
            password = json.optString("password", "").ifBlank { null }
        )
    }.getOrNull()
}

internal fun parseSmbSourceSpecFromInput(input: String): SmbSourceSpec? {
    return parseSmbSpecJson(SiliconCoreBridge.sourceParseSmbJson(input))
}

internal fun buildSmbSourceId(spec: SmbSourceSpec): String {
    return SiliconCoreBridge.sourceBuildSmbId(smbSpecToJson(spec))
}

internal fun buildSmbRequestUri(spec: SmbSourceSpec): String {
    return SiliconCoreBridge.sourceBuildSmbRequestUri(smbSpecToJson(spec))
}

internal fun resolveSmbDisplayHost(
    host: String,
    networkNodes: List<NetworkNode> = emptyList()
): String {
    val trimmedHost = host.trim().removePrefix("[").removeSuffix("]").trim()
    if (trimmedHost.isBlank()) return host
    val node = networkNodes.firstOrNull { node ->
        node.type == NetworkNodeType.RemoteSource &&
            node.sourceKind == NetworkSourceKind.Smb &&
            (node.smbHost?.trim().equals(trimmedHost, ignoreCase = true) ||
                node.source?.let(::parseSmbSourceSpecFromInput)?.host?.trim().equals(trimmedHost, ignoreCase = true))
    }
    val candidate = node?.smbDiscoveredHostName?.trim().takeUnless { it.isNullOrBlank() }
        ?: node?.title?.trim().takeUnless { it.isNullOrBlank() || it.startsWith("smb://", ignoreCase = true) }
    if (!candidate.isNullOrBlank()) {
        return candidate
    }
    return trimmedHost
}

internal fun resolveSmbCanonicalHost(
    host: String,
    networkNodes: List<NetworkNode> = NetworkNodesHolder.current
): String {
    val trimmedHost = host.trim().removePrefix("[").removeSuffix("]").trim()
    if (trimmedHost.isBlank()) return host
    val node = networkNodes.firstOrNull { node ->
        node.type == NetworkNodeType.RemoteSource &&
            node.sourceKind == NetworkSourceKind.Smb &&
            (node.title?.trim().equals(trimmedHost, ignoreCase = true) ||
                node.smbDiscoveredHostName?.trim().equals(trimmedHost, ignoreCase = true))
    }
    val canonical = node?.smbHost?.trim().takeUnless { it.isNullOrBlank() }
        ?: node?.source?.let(::parseSmbSourceSpecFromInput)?.host?.trim()
    return canonical ?: trimmedHost
}

internal fun buildSmbDisplayUri(
    spec: SmbSourceSpec,
    networkNodes: List<NetworkNode> = emptyList()
): String {
    val displayHost = resolveSmbDisplayHost(spec.host, networkNodes)
    val path = normalizeSmbPathForShare(spec.path)
    return buildString {
        append("smb://")
        append(displayHost.trim())
        val share = spec.share.trim()
        if (share.isNotBlank()) {
            append("/")
            append(decodePercentEncodedForDisplay(share) ?: share)
        }
        if (share.isNotBlank() && !path.isNullOrBlank()) {
            append("/")
            val decodedPath = path.split('/').map { decodePercentEncodedForDisplay(it) ?: it }.joinToString("/")
            append(decodedPath)
        }
    }
}

internal fun formatSourceIdForDisplay(
    sourceId: String?,
    networkNodes: List<NetworkNode> = emptyList()
): String {
    val normalized = sourceId?.trim().takeUnless { it.isNullOrBlank() } ?: return "Unavailable"
    parseSmbSourceSpecFromInput(normalized)?.let { smbSpec ->
        return buildSmbDisplayUri(smbSpec, networkNodes)
    }
    parseHttpSourceSpecFromInput(normalized)?.let { httpSpec ->
        return buildHttpDisplayUri(httpSpec)
    }
    return normalized
}


