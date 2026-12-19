package com.flopster101.siliconplayer

import org.json.JSONArray
import org.json.JSONObject

internal fun parseHttpListingJson(raw: String): JSONObject? {
    if (raw.isBlank() || raw == "null") return null
    return runCatching { JSONObject(raw) }.getOrNull()
}

internal fun httpBrowserEntriesFromJson(array: JSONArray): List<HttpBrowserEntry> {
    val entries = mutableListOf<HttpBrowserEntry>()
    for (index in 0 until array.length()) {
        val item = array.optJSONObject(index) ?: continue
        val sourceId = item.optString("sourceId", "")
        if (sourceId.isBlank()) continue
        entries += HttpBrowserEntry(
            name = item.optString("name", ""),
            sourceId = sourceId,
            requestUrl = item.optString("requestUrl", ""),
            isDirectory = item.optBoolean("isDirectory", false)
        )
    }
    return entries
}

internal fun httpBrowserSpecFromJson(json: JSONObject): HttpSourceSpec = HttpSourceSpec(
    scheme = json.optString("scheme"),
    host = json.optString("host"),
    port = json.optInt("port", -1).takeIf { it > 0 },
    path = json.optString("path", "/"),
    query = json.optStringOrNull("query"),
    username = json.optStringOrNull("username"),
    password = json.optStringOrNull("password")
)

private fun JSONObject.optStringOrNull(key: String): String? {
    if (!has(key) || isNull(key)) return null
    return optString(key, "").ifBlank { null }
}

internal fun parseHttpDirectoryListingEntries(
    html: String,
    baseSpec: HttpSourceSpec
): List<HttpBrowserEntry> {
    val args = JSONObject()
        .put("baseSpec", JSONObject(httpSpecToJson(baseSpec)))
        .put("html", html)
    val raw = SiliconCoreBridge.httpBrowserCall("parseEntries", args.toString())
    return httpBrowserEntriesFromJson(JSONArray(raw))
}

internal fun parseHttpDirectoryListing(
    html: String,
    baseSpec: HttpSourceSpec
): Pair<HttpSourceSpec, List<HttpBrowserEntry>>? {
    val args = JSONObject()
        .put("baseSpec", JSONObject(httpSpecToJson(baseSpec)))
        .put("html", html)
    val parsed = parseHttpListingJson(
        SiliconCoreBridge.httpBrowserCall("parseListing", args.toString())
    ) ?: return null
    val resolved = parsed.optJSONObject("resolvedDirectorySpec") ?: return null
    return httpBrowserSpecFromJson(resolved) to
        httpBrowserEntriesFromJson(parsed.optJSONArray("entries") ?: JSONArray())
}

internal fun resolveHttpListingRedirect(
    currentSpec: HttpSourceSpec,
    location: String
): Pair<HttpSourceSpec, String>? {
    val args = JSONObject()
        .put("spec", JSONObject(httpSpecToJson(currentSpec)))
        .put("location", location)
    val resolved = parseHttpListingJson(
        SiliconCoreBridge.httpBrowserCall("resolveRedirect", args.toString())
    ) ?: return null
    if (!resolved.optBoolean("ok", false)) return null
    val spec = resolved.optJSONObject("spec") ?: return null
    return httpBrowserSpecFromJson(spec) to resolved.optString("requestUrl", "")
}
