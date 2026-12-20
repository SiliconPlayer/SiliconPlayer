package com.flopster101.siliconplayer.library

import com.flopster101.siliconplayer.SiliconCoreBridge
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

internal class RustLibraryDatabase(file: File) {
    private val path = file.absolutePath

    private fun call(op: String, args: JSONObject = JSONObject()): String =
        SiliconCoreBridge.libraryCall(path, op, args.toString())

    private fun args(vararg values: Pair<String, Any>): JSONObject =
        JSONObject().apply { values.forEach { (key, value) -> put(key, value) } }

    private fun <T> rows(op: String, args: JSONObject = JSONObject(), decode: (JSONObject) -> T): List<T> {
        val array = JSONArray(call(op, args))
        return List(array.length()) { decode(array.getJSONObject(it)) }
    }

    fun tracksForSource(sourceId: String) = rows("tracksForSource", args("sourceId" to sourceId), ::decodeTrack)
    fun trackCount(): Int = call("trackCount").toInt()
    fun enabledTrackCount(dedupe: Boolean): Int = call("enabledTrackCount", args("dedupe" to dedupe)).toInt()
    fun trackCountForSource(sourceId: String): Long = call("trackCountForSource", args("sourceId" to sourceId)).toLong()
    fun trackSourcePairs() = rows("trackSourcePairs") { LibraryTrackSourcePair(it.getString("path"), it.getString("sourceId")) }
    fun albumTracks(album: String, dedupe: Boolean) = rows("albumTracks", args("album" to album, "dedupe" to dedupe), ::decodeTrack)
    fun artistTracks(artist: String, dedupe: Boolean) = rows("artistTracks", args("artist" to artist, "dedupe" to dedupe), ::decodeTrack)
    fun artistAlbumRows(artist: String, dedupe: Boolean) = rows("artistAlbumRows", args("artist" to artist, "dedupe" to dedupe), ::decodeAlbum)
    fun albumRows(dedupe: Boolean) = rows("albumRows", args("dedupe" to dedupe), ::decodeAlbum)
    fun artistRows(dedupe: Boolean) = rows("artistRows", args("dedupe" to dedupe), ::decodeArtist)
    fun searchAlbumRows(pattern: String, dedupe: Boolean) = rows("searchAlbumRows", args("pattern" to pattern, "dedupe" to dedupe), ::decodeAlbum)
    fun searchArtistRows(pattern: String, dedupe: Boolean) = rows("searchArtistRows", args("pattern" to pattern, "dedupe" to dedupe), ::decodeArtist)
    fun searchTracks(pattern: String, dedupe: Boolean) = rows("searchTracks", args("pattern" to pattern, "dedupe" to dedupe), ::decodeTrack)
    fun allTracks(dedupe: Boolean) = rows("allTracks", args("dedupe" to dedupe), ::decodeTrack)
    fun upsertTracks(tracks: List<LibraryTrackEntity>) { call("upsertTracks", args("tracks" to encodeTracks(tracks))) }
    fun deleteTracksByPath(paths: List<String>) { call("deleteTracksByPath", args("paths" to JSONArray(paths))) }
    fun source(id: String): LibrarySourceEntity? =
        call("source", args("id" to id)).takeUnless { it == "null" }?.let { decodeSource(JSONObject(it)) }
    fun allSources() = rows("allSources", decode = ::decodeSource)
    fun upsertSource(source: LibrarySourceEntity) {
        call("upsertSource", args("id" to source.id, "enabled" to source.enabled, "lastSyncMs" to source.lastSyncMs))
    }
    fun setSourceEnabled(id: String, enabled: Boolean) { call("setSourceEnabled", args("id" to id, "enabled" to enabled)) }
    fun setSourceSynced(id: String, syncedAtMs: Long) { call("setSourceSynced", args("id" to id, "syncedAtMs" to syncedAtMs)) }
    fun replaceSourceTracks(sourceId: String, tracks: List<LibraryTrackEntity>) {
        call("replaceSourceTracks", args("sourceId" to sourceId, "tracks" to encodeTracks(tracks)))
    }
    fun desktopImported(): Boolean = call("desktopImported") == "true"
    fun importDesktop(tracks: List<LibraryTrackEntity>, enabled: Boolean, lastSyncMs: Long) {
        call("importDesktop", args("tracks" to encodeTracks(tracks), "enabled" to enabled, "lastSyncMs" to lastSyncMs))
    }

    private fun encodeTracks(tracks: List<LibraryTrackEntity>): JSONArray = JSONArray().apply {
        tracks.forEach { track ->
            put(args(
                "path" to track.path, "sourceId" to track.sourceId, "dedupKey" to track.dedupKey,
                "title" to track.title, "artist" to track.artist, "albumArtist" to track.albumArtist,
                "album" to track.album, "trackNo" to track.trackNo, "discNo" to track.discNo,
                "durationMs" to track.durationMs, "year" to track.year, "format" to track.format,
                "sizeBytes" to track.sizeBytes, "mtimeMs" to track.mtimeMs, "addedAtMs" to track.addedAtMs
            ))
        }
    }

    private fun decodeTrack(json: JSONObject) = LibraryTrackEntity(
        path = json.getString("path"), sourceId = json.getString("sourceId"), dedupKey = json.getString("dedupKey"),
        title = json.getString("title"), artist = json.getString("artist"), albumArtist = json.getString("albumArtist"),
        album = json.getString("album"), trackNo = json.getInt("trackNo"), discNo = json.getInt("discNo"),
        durationMs = json.getLong("durationMs"), year = json.getInt("year"), format = json.getString("format"),
        sizeBytes = json.getLong("sizeBytes"), mtimeMs = json.getLong("mtimeMs"), addedAtMs = json.getLong("addedAtMs")
    )

    private fun decodeAlbum(json: JSONObject) = LibraryAlbumRow(
        json.getString("name"), json.getString("artist"), json.getInt("distinctArtists"),
        json.getInt("trackCount"), json.getLong("durationMs"), json.getInt("year"), artworkPath(json)
    )
    private fun decodeArtist(json: JSONObject) = LibraryArtistRow(
        json.getString("name"), json.getInt("trackCount"), json.getInt("albumCount"), artworkPath(json)
    )
    private fun decodeSource(json: JSONObject) = LibrarySourceEntity(
        json.getString("id"), json.getBoolean("enabled"), json.getLong("lastSyncMs")
    )
    private fun artworkPath(json: JSONObject): String? =
        if (json.isNull("artworkPath")) null else json.getString("artworkPath").takeIf { it.isNotEmpty() }
}

internal fun LibraryAlbumRow.toLibraryAlbum(): LibraryAlbum = LibraryAlbum(
    name = name.ifBlank { LibraryContract.UNKNOWN_ALBUM },
    artist = if (distinctArtists > 1) LibraryContract.VARIOUS_ARTISTS else artist.ifBlank { LibraryContract.UNKNOWN_ARTIST },
    trackCount = trackCount, durationMs = durationMs, year = year, artworkPath = artworkPath, rawName = name
)

internal fun LibraryArtistRow.toLibraryArtist(): LibraryArtist = LibraryArtist(
    name = name, trackCount = trackCount, albumCount = albumCount, artworkPath = artworkPath
)

internal fun librarySearchPattern(query: String): String =
    "%" + query.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
