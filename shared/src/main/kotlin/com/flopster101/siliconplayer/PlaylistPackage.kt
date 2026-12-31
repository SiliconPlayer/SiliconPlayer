package com.flopster101.siliconplayer

import java.io.File
import org.json.JSONArray
import org.json.JSONObject

internal const val PLAYLIST_PACKAGE_EXTENSION = "sppl"
internal const val PLAYLIST_PACKAGE_MIME_TYPE = "application/x-siliconplayer-playlists"

private const val PLAYLIST_PACKAGE_INDEX = "index.json"
private const val PLAYLIST_PACKAGE_COVERS = "covers/"
private const val PLAYLIST_PACKAGE_MAX_BYTES = 64L * 1024L * 1024L
private const val PLAYLIST_PACKAGE_MAX_ENTRIES = 10_000

internal data class PlaylistPackageImport(
    val state: PlaylistLibraryState,
    val covers: Map<String, ByteArray>
)

private fun playlistPackageExtension(format: PlaylistStoredFormat): String = when (format) {
    PlaylistStoredFormat.Internal -> "json"
    PlaylistStoredFormat.M3u -> "m3u"
    PlaylistStoredFormat.M3u8 -> "m3u8"
}

private fun playlistPackageBase64(playlist: StoredPlaylist): String = when (playlist.format) {
    PlaylistStoredFormat.Internal -> writeStoredPlaylistToJson(playlist)
    PlaylistStoredFormat.M3u,
    PlaylistStoredFormat.M3u8 -> serializePlaylistToM3u(playlist)
}

internal fun createPlaylistPackage(state: PlaylistLibraryState): ByteArray {
    val entries = JSONArray()
    state.playlists.forEach { playlist ->
        val entry = JSONObject()
            .put("id", playlist.id)
            .put("extension", playlistPackageExtension(playlist.format))
            .put("content", playlistPackageBase64(playlist))
        playlist.customArtworkUri?.let { artworkUri ->
            val artworkFile = File(artworkUri)
            if (artworkFile.isFile) {
                entry.put("cover", playlistPackageCoverBase64(artworkFile.readBytes()))
            }
        }
        entries.put(entry)
    }
    val encoded = SiliconCoreBridge.playlistCreatePackage(
        writePlaylistBackupIndex(state),
        entries.toString()
    ) ?: return ByteArray(0)
    return playlistPackageDecodeBase64(encoded)
}

internal fun parsePlaylistPackage(bytes: ByteArray): PlaylistPackageImport? {
    if (bytes.isEmpty() || bytes.size > PLAYLIST_PACKAGE_MAX_BYTES) return null
    val parsed = runCatching {
        JSONObject(SiliconCoreBridge.playlistParsePackage(playlistPackageEncodeBase64(bytes)))
    }.getOrNull() ?: return null
    if (!parsed.optBoolean("ok", false)) return null
    val index = parsed.optString("index", "")
    val state = index.takeIf { it.isNotBlank() }?.let(::readPlaylistBackupIndex) ?: return null
    val covers = mutableMapOf<String, ByteArray>()
    parsed.optJSONObject("covers")?.let { coverMap ->
        coverMap.keys().forEach { id ->
            val encoded = coverMap.optString(id, "")
            if (encoded.isNotBlank()) {
                playlistPackageDecodeBase64(encoded).takeIf { it.isNotEmpty() }?.let { covers[id] = it }
            }
        }
    }
    return PlaylistPackageImport(
        state = state,
        covers = state.playlists.mapNotNull { playlist ->
            covers[playlist.id]?.let { playlist.id to it }
        }.toMap()
    )
}

internal fun restorePlaylistPackageCovers(
    imported: PlaylistPackageImport,
    coversDirectory: File
): PlaylistLibraryState {
    if (imported.covers.isEmpty()) return imported.state
    coversDirectory.mkdirs()
    val playlists = imported.state.playlists.map { playlist ->
        val cover = imported.covers[playlist.id] ?: return@map playlist
        val destination = File.createTempFile("cover-", ".img", coversDirectory)
        destination.writeBytes(cover)
        playlist.copy(customArtworkUri = destination.absolutePath)
    }
    return imported.state.copy(playlists = playlists)
}

private fun playlistPackageEncodeBase64(bytes: ByteArray): String =
    java.util.Base64.getEncoder().encodeToString(bytes)

private fun playlistPackageDecodeBase64(encoded: String): ByteArray =
    java.util.Base64.getDecoder().decode(encoded)

private fun playlistPackageCoverBase64(bytes: ByteArray): String =
    playlistPackageEncodeBase64(bytes)
