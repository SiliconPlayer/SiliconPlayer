package com.flopster101.siliconplayer

import com.flopster101.siliconplayer.platform.AppPreferences
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

internal fun readRecentEntries(
    prefs: AppPreferences,
    key: String,
    maxItems: Int,
    perSubtuneRows: Boolean = false
): List<RecentPathEntry> {
    return decodeRecentEntries(prefs.getString(key, null), maxItems, perSubtuneRows)
}

internal fun readRecentEntries(
    configDir: File,
    key: String,
    maxItems: Int,
    legacyPrefs: AppPreferences? = null,
    perSubtuneRows: Boolean = false
): List<RecentPathEntry> {
    val file = domainFileForKey(configDir, key)
    firstParsableJson(readCandidateTexts(file), isObject = false)?.let { raw ->
        clearLegacyDomainKey(legacyPrefs, key)
        return decodeRecentEntries(raw, maxItems, perSubtuneRows)
    }
    if (legacyPrefs != null && legacyPrefs.contains(key)) {
        val migrated = decodeRecentEntries(legacyPrefs.getString(key, null), maxItems, perSubtuneRows)
        writeTextAtomic(file, encodeRecentEntries(migrated, maxItems))
        clearLegacyDomainKey(legacyPrefs, key)
        return migrated
    }
    return emptyList()
}

// Playlist-backed recents: while a queue entry from an external playlist is
// playing, recents keep the playlist row, never the underlying file row.
internal data class ExternalPlaylistRecentOverride(
    val playlistPath: String,
    val locationId: String?,
    val sourceHint: String?,
    val referencedSources: Set<String>
)

internal fun externalPlaylistRecentOverride(
    playlist: StoredPlaylist?,
    entryId: String?,
    locationId: String? = null
): ExternalPlaylistRecentOverride? {
    val list = playlist ?: return null
    if (list.format == PlaylistStoredFormat.Internal) return null
    val playlistPath = list.sourceIdHint?.trim()?.takeIf { it.isNotBlank() } ?: return null
    val entry = list.entries.firstOrNull { it.id == entryId } ?: return null
    return ExternalPlaylistRecentOverride(
        playlistPath = playlistPath,
        locationId = locationId,
        sourceHint = entry.source.trim().takeIf { it.isNotBlank() },
        referencedSources = list.entries.map { it.source }.toSet()
    )
}

internal fun buildUpdatedRecentPlayedTracks(
    current: List<RecentPathEntry>,
    newPath: String,
    locationId: String?,
    sourceNodeId: Long? = null,
    title: String? = null,
    artist: String? = null,
    decoderName: String? = null,
    artworkThumbnailCacheKey: String? = null,
    isPlaylist: Boolean = false,
    playlistSourceHint: String? = null,
    subtuneIndex: Int? = null,
    perSubtuneRows: Boolean = false,
    clearBlankMetadataOnUpdate: Boolean = false,
    limit: Int
): List<RecentPathEntry> {
    val normalized = normalizeSourceIdentity(newPath) ?: newPath
    // A playlist row is per playlist: the entry subtune it carries changes as the
    // queue advances, so it must never fork the row under per-subtune dedup.
    val existing = current.firstOrNull {
        if (isPlaylist) samePath(it.path, normalized)
        else if (perSubtuneRows) sameRecentTrack(it.path, it.subtuneIndex, normalized, subtuneIndex)
        else samePath(it.path, normalized)
    }
    val resolvedIsPlaylist = isPlaylist || existing?.isPlaylist == true
    val resolvedPlaylistSourceHint = playlistSourceHint
        ?.trim()
        .takeUnless { it.isNullOrBlank() }
        ?: existing?.playlistSourceHint
    val trimmedTitle = title?.trim()
    val trimmedArtist = artist?.trim()
    // The playlist entry owns the metadata: a passed title/artist always wins,
    // even on playlist rows. Callers without entry metadata pass null.
    val resolvedTitle = when {
        clearBlankMetadataOnUpdate && trimmedTitle != null -> trimmedTitle.ifBlank { null }
        else -> trimmedTitle.takeUnless { it.isNullOrBlank() } ?: existing?.title
    }
    val resolvedArtist = when {
        clearBlankMetadataOnUpdate && trimmedArtist != null -> trimmedArtist.ifBlank { null }
        else -> trimmedArtist.takeUnless { it.isNullOrBlank() } ?: existing?.artist
    }
    val resolvedDecoderName = decoderName?.trim().takeUnless { it.isNullOrBlank() } ?: existing?.decoderName
    val resolvedArtworkThumbnailCacheKey = artworkThumbnailCacheKey
        ?.trim()
        .takeUnless { it.isNullOrBlank() }
        ?: existing?.artworkThumbnailCacheKey
    val updated = listOf(
        RecentPathEntry(
            path = normalized,
            locationId = locationId ?: existing?.locationId,
            title = resolvedTitle,
            artist = resolvedArtist,
            decoderName = resolvedDecoderName,
            sourceNodeId = sourceNodeId ?: existing?.sourceNodeId,
            artworkThumbnailCacheKey = resolvedArtworkThumbnailCacheKey,
            isPlaylist = resolvedIsPlaylist,
            playlistSourceHint = resolvedPlaylistSourceHint,
            subtuneIndex = subtuneIndex ?: existing?.subtuneIndex
        )
    ) + current.filterNot {
        if (isPlaylist) samePath(it.path, normalized)
        else if (perSubtuneRows) sameRecentTrack(it.path, it.subtuneIndex, normalized, subtuneIndex)
        else samePath(it.path, normalized)
    }
    return updated.take(limit)
}

internal fun decodeRecentEntries(
    raw: String?,
    maxItems: Int,
    perSubtuneRows: Boolean = false
): List<RecentPathEntry> {
    return runCatching {
        val canonical = SiliconCoreBridge.recentsDecodeRecentEntriesJson(
            raw = raw,
            maxItems = maxItems,
            perSubtuneRows = perSubtuneRows
        )
        readRecentEntriesFromJson(JSONArray(canonical))
    }.getOrElse { emptyList() }
}

private fun readRecentEntriesFromJson(array: JSONArray): List<RecentPathEntry> {
    val entries = mutableListOf<RecentPathEntry>()
    for (index in 0 until array.length()) {
        val objectValue = array.optJSONObject(index) ?: continue
        val path = objectValue.optString("path", "").trim()
        if (path.isBlank()) continue
        entries += RecentPathEntry(
            path = path,
            locationId = objectValue.optNullableString("locationId"),
            title = objectValue.optNullableString("title"),
            artist = objectValue.optNullableString("artist"),
            decoderName = objectValue.optNullableString("decoderName"),
            sourceNodeId = if (objectValue.has("sourceNodeId") && !objectValue.isNull("sourceNodeId")) {
                objectValue.optLong("sourceNodeId").takeIf { it > 0L }
            } else {
                null
            },
            artworkThumbnailCacheKey = objectValue.optNullableString("artworkThumbnailCacheKey"),
            isPlaylist = objectValue.optBoolean("isPlaylist", false),
            playlistSourceHint = objectValue.optNullableString("playlistSourceHint"),
            subtuneIndex = objectValue.optInt("subtuneIndex", -1).takeIf { it >= 0 }
        )
    }
    return entries
}

internal fun readPinnedHomeEntries(
    prefs: AppPreferences,
    key: String = AppPreferenceKeys.PINNED_HOME_ENTRIES,
    maxItems: Int = PINNED_HOME_ENTRIES_LIMIT
): List<HomePinnedEntry> {
    return decodePinnedHomeEntries(prefs.getString(key, null), maxItems)
}

internal fun readPinnedHomeEntries(
    configDir: File,
    key: String = AppPreferenceKeys.PINNED_HOME_ENTRIES,
    maxItems: Int = PINNED_HOME_ENTRIES_LIMIT,
    legacyPrefs: AppPreferences? = null
): List<HomePinnedEntry> {
    val file = domainFileForKey(configDir, key)
    firstParsableJson(readCandidateTexts(file), isObject = false)?.let { raw ->
        clearLegacyDomainKey(legacyPrefs, key)
        return decodePinnedHomeEntries(raw, maxItems)
    }
    if (legacyPrefs != null && legacyPrefs.contains(key)) {
        val migrated = decodePinnedHomeEntries(legacyPrefs.getString(key, null), maxItems)
        writeTextAtomic(file, encodePinnedHomeEntries(migrated, maxItems))
        clearLegacyDomainKey(legacyPrefs, key)
        return migrated
    }
    return emptyList()
}

internal fun decodePinnedHomeEntries(
    raw: String?,
    maxItems: Int
): List<HomePinnedEntry> {
    return runCatching {
        val canonical = SiliconCoreBridge.recentsDecodePinnedEntriesJson(raw, maxItems)
        readPinnedHomeEntriesFromJson(JSONArray(canonical))
    }.getOrElse { emptyList() }
}

private fun readPinnedHomeEntriesFromJson(array: JSONArray): List<HomePinnedEntry> {
    val entries = mutableListOf<HomePinnedEntry>()
    for (index in 0 until array.length()) {
        val objectValue = array.optJSONObject(index) ?: continue
        val path = objectValue.optString("path", "").trim()
        if (path.isBlank()) continue
        entries += HomePinnedEntry(
            path = path,
            isFolder = objectValue.optBoolean("isFolder", false),
            locationId = objectValue.optNullableString("locationId"),
            title = objectValue.optNullableString("title"),
            artist = objectValue.optNullableString("artist"),
            decoderName = objectValue.optNullableString("decoderName"),
            sourceNodeId = if (objectValue.has("sourceNodeId") && !objectValue.isNull("sourceNodeId")) {
                objectValue.optLong("sourceNodeId").takeIf { it > 0L }
            } else {
                null
            },
            artworkThumbnailCacheKey = objectValue.optNullableString("artworkThumbnailCacheKey"),
            subtuneIndex = objectValue.optInt("subtuneIndex", -1).takeIf { it >= 0 },
            pinnedAtEpochMs = objectValue.optLong("pinnedAtEpochMs", 0L)
        )
    }
    return entries
}

internal fun encodePinnedHomeEntries(
    entries: List<HomePinnedEntry>,
    maxItems: Int = PINNED_HOME_ENTRIES_LIMIT
): String {
    val array = JSONArray()
    entries.forEach { entry ->
        array.put(
            JSONObject()
                .put("path", entry.path)
                .put("isFolder", entry.isFolder)
                .put("locationId", entry.locationId ?: "")
                .put("title", entry.title ?: "")
                .put("artist", entry.artist ?: "")
                .put("decoderName", entry.decoderName ?: "")
                .put("sourceNodeId", entry.sourceNodeId)
                .put("artworkThumbnailCacheKey", entry.artworkThumbnailCacheKey ?: "")
                .put("subtuneIndex", entry.subtuneIndex ?: -1)
                .put("pinnedAtEpochMs", entry.pinnedAtEpochMs)
        )
    }
    return SiliconCoreBridge.recentsEncodePinnedEntriesJson(array.toString(), maxItems)
}

internal fun writePinnedHomeEntries(
    prefs: AppPreferences,
    entries: List<HomePinnedEntry>,
    key: String = AppPreferenceKeys.PINNED_HOME_ENTRIES,
    maxItems: Int = PINNED_HOME_ENTRIES_LIMIT
) {
    prefs.edit().putString(key, encodePinnedHomeEntries(entries, maxItems)).apply()
}

internal fun writePinnedHomeEntries(
    configDir: File,
    entries: List<HomePinnedEntry>,
    key: String = AppPreferenceKeys.PINNED_HOME_ENTRIES,
    maxItems: Int = PINNED_HOME_ENTRIES_LIMIT
) {
    writeTextAtomic(domainFileForKey(configDir, key), encodePinnedHomeEntries(entries, maxItems))
}

internal fun encodeRecentEntries(
    entries: List<RecentPathEntry>,
    maxItems: Int,
    perSubtuneRows: Boolean = false
): String {
    val array = JSONArray()
    entries.forEach { entry ->
        array.put(
            JSONObject()
                .put("path", entry.path)
                .put("locationId", entry.locationId ?: "")
                .put("title", entry.title ?: "")
                .put("artist", entry.artist ?: "")
                .put("decoderName", entry.decoderName ?: "")
                .put("sourceNodeId", entry.sourceNodeId)
                .put("artworkThumbnailCacheKey", entry.artworkThumbnailCacheKey ?: "")
                .put("isPlaylist", entry.isPlaylist)
                .put("playlistSourceHint", entry.playlistSourceHint ?: "")
                .put("subtuneIndex", entry.subtuneIndex ?: -1)
        )
    }
    return SiliconCoreBridge.recentsEncodeRecentEntriesJson(
        array.toString(),
        maxItems,
        perSubtuneRows
    )
}

internal fun writeRecentEntries(
    prefs: AppPreferences,
    key: String,
    entries: List<RecentPathEntry>,
    maxItems: Int,
    perSubtuneRows: Boolean = false
) {
    prefs.edit().putString(key, encodeRecentEntries(entries, maxItems, perSubtuneRows)).apply()
}

internal fun writeRecentEntries(
    configDir: File,
    key: String,
    entries: List<RecentPathEntry>,
    maxItems: Int,
    perSubtuneRows: Boolean = false
) {
    writeTextAtomic(domainFileForKey(configDir, key), encodeRecentEntries(entries, maxItems, perSubtuneRows))
}

internal fun clearHomeEntries(configDir: File, prefs: AppPreferences, vararg keys: String) {
    prefs.edit().apply {
        keys.forEach { remove(it) }
    }.apply()
    keys.forEach { deleteDomainFile(configDir, it) }
}

internal fun clearLegacyDomainKey(prefs: AppPreferences?, key: String) {
    if (prefs != null && prefs.contains(key)) {
        runCatching { prefs.edit().remove(key).apply() }
    }
}
