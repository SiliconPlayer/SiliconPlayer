package com.flopster101.siliconplayer

import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.Locale
import org.json.JSONObject

internal data class HttpSourceSpec(
    val scheme: String,
    val host: String,
    val port: Int?,
    val path: String,
    val query: String?,
    val username: String?,
    val password: String?
)

internal fun JSONObject.optNullableString(key: String): String? {
    if (!has(key) || isNull(key)) return null
    return optString(key, "").ifBlank { null }
}

internal fun httpSpecToJson(spec: HttpSourceSpec): String {
    return JSONObject()
        .put("scheme", spec.scheme)
        .put("host", spec.host)
        .put("port", spec.port ?: -1)
        .put("path", spec.path)
        .put("query", spec.query ?: JSONObject.NULL)
        .put("username", spec.username ?: JSONObject.NULL)
        .put("password", spec.password ?: JSONObject.NULL)
        .toString()
}

private fun parseHttpSpecJson(raw: String): HttpSourceSpec? {
    if (raw.isBlank()) return null
    return runCatching {
        val json = JSONObject(raw)
        HttpSourceSpec(
            scheme = json.optString("scheme"),
            host = json.optString("host"),
            port = json.optInt("port", -1).takeIf { it > 0 },
            path = json.optString("path", "/"),
            query = json.optNullableString("query"),
            username = json.optNullableString("username"),
            password = json.optNullableString("password")
        )
    }.getOrNull()
}

internal fun parseHttpSourceSpecFromInput(input: String): HttpSourceSpec? {
    return parseHttpSpecJson(SiliconCoreBridge.sourceParseHttpJson(input))
}

internal fun buildHttpSourceId(spec: HttpSourceSpec): String {
    return SiliconCoreBridge.sourceBuildHttpId(httpSpecToJson(spec))
}

internal fun buildHttpRequestUri(spec: HttpSourceSpec): String {
    return SiliconCoreBridge.sourceBuildHttpRequestUri(httpSpecToJson(spec))
}

internal fun buildHttpDisplayUri(spec: HttpSourceSpec): String {
    return buildHttpSourceId(spec)
}

internal fun httpBasicAuthorizationHeader(
    username: String?,
    password: String?
): String? {
    val normalizedUsername = username?.trim().orEmpty()
    val normalizedPassword = password?.trim().orEmpty()
    if (normalizedUsername.isBlank() && normalizedPassword.isBlank()) return null
    val token = "$normalizedUsername:$normalizedPassword"
    val encoded = Base64.getEncoder().encodeToString(token.toByteArray(StandardCharsets.UTF_8))
    return "Basic $encoded"
}

// Only these schemes may be followed across a redirect. A file: or jar: hop
// would read a local file into the download cache.
internal val HTTP_REDIRECT_PROTOCOLS = setOf("http", "https")

internal fun sanitizeHttpUrlForLog(rawUrl: String): String {
    val parsed = parseHttpSourceSpecFromInput(rawUrl) ?: return rawUrl
    return buildHttpDisplayUri(parsed)
}

internal fun isLikelyHttpDirectorySource(sourceId: String): Boolean {
    val spec = parseHttpSourceSpecFromInput(sourceId) ?: return false
    val normalizedPath = normalizeHttpPath(spec.path)
    if (normalizedPath.endsWith("/")) return true
    val leaf = normalizedPath.substringAfterLast('/').trim()
    if (leaf.isBlank()) return true
    return inferredPrimaryExtensionForName(leaf) == null
}

internal fun normalizeHttpPath(path: String?): String {
    return SiliconCoreBridge.sourceNormalizeHttpPath(path)
}

internal fun normalizeHttpDirectoryPath(path: String?): String {
    return SiliconCoreBridge.sourceNormalizeHttpDirectoryPath(path)
}
