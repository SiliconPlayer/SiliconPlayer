package com.flopster101.siliconplayer

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SiliconCoreBridgeTest {
    @Test
    fun healthCheckAnswersFromRustCore() {
        val result = SiliconCoreBridge.healthCheck()
        assertTrue(result.startsWith("ok:silicon_core "))
        assertEquals(SiliconCoreBridge.coreVersion(), result.removePrefix("ok:silicon_core "))
    }

    @Test
    fun settingsStoreRoundsThroughRustJson() {
        val dir = Files.createTempDirectory("silicon-core-settings-").toFile()
        try {
            val json = """{"auto_play":true,"limit":42,"theme":"dark","gain":-1.5}"""
            assertTrue(SiliconCoreBridge.settingsSave(dir.absolutePath, json))
            val loaded = SiliconCoreBridge.settingsLoad(dir.absolutePath)
            assertTrue(loaded.contains("\"auto_play\":true"))
            assertTrue(loaded.contains("\"limit\":42"))
            assertTrue(loaded.contains("\"theme\":\"dark\""))
            assertTrue(File(dir, "settings.json").isFile)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun domainTextFallsBackToBackup() {
        val dir = Files.createTempDirectory("silicon-core-domain-").toFile()
        try {
            val name = "recent-files.json"
            assertTrue(SiliconCoreBridge.domainWriteText(dir.absolutePath, name, "[1]"))
            assertTrue(SiliconCoreBridge.domainWriteText(dir.absolutePath, name, "[2]"))
            assertEquals("[2]", SiliconCoreBridge.domainReadText(dir.absolutePath, name))
            File(dir, name).writeText("{broken")
            assertEquals("[1]", SiliconCoreBridge.domainReadText(dir.absolutePath, name))
            assertTrue(SiliconCoreBridge.domainDeleteFile(dir.absolutePath, name))
            assertEquals(null, SiliconCoreBridge.domainReadText(dir.absolutePath, name))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun playbackRepeatAndQueueHelpersAnswerFromRustCore() {
        assertEquals("none", SiliconCoreBridge.playbackRepeatFromStorage("bogus"))
        assertEquals("loop_point", SiliconCoreBridge.playbackRepeatFromStorage("loop_point"))
        assertEquals(2, SiliconCoreBridge.playbackRepeatNativeValue("loop_point"))
        assertEquals(0, SiliconCoreBridge.playbackRepeatNativeValue("playlist"))
        assertEquals(3, SiliconCoreBridge.playbackRepeatFlagsForExtension("xm"))
        assertEquals(1, SiliconCoreBridge.playbackRepeatFlagsForExtension("mp3"))
        assertEquals(
            """["none","track","playlist"]""",
            SiliconCoreBridge.playbackRepeatAvailableModesJson(1, false, true)
        )
        assertEquals("track", SiliconCoreBridge.playbackRepeatResolveForFlags("loop_point", 1, false, true))
        assertEquals("playlist", SiliconCoreBridge.playbackRepeatCycle("track", 1, false, true))
        assertEquals(0, SiliconCoreBridge.playbackResolveAdjacentIndex(4, 1, 5, true))
        assertEquals(Int.MIN_VALUE, SiliconCoreBridge.playbackResolveAdjacentIndex(4, 1, 5, false))
    }

    @Test
    fun playlistDocumentCodecsAnswerFromRustCore() {
        val raw = """
            {"favorites":[{"source":"s","title":"t","subtune_index":3}],
             "playlists":[{"id":"p1","title":"List","format":"m3u8","updated_at_ms":10,
               "entries":[{"source":"a","title":"A"}]}],
             "folders":[{"id":"f","title":"Folder","created_at_ms":1}]}
        """.trimIndent()
        val parsed = SiliconCoreBridge.playlistParseLibraryStateJson(raw)
        assertTrue(parsed.contains("\"id\":\"p1\""))
        assertTrue(parsed.contains("\"format\":\"m3u8\""))
        assertTrue(parsed.contains("\"subtune_index\":3"))
        assertEquals("[]", SiliconCoreBridge.playlistParseEntriesJson("nope"))
        assertTrue(SiliconCoreBridge.playlistParseStoredJson("{\"id\":\"p\",\"title\":\"  \"}").isEmpty())
        assertTrue(
            SiliconCoreBridge.playlistParseStoredJson("{\"id\":\"p\",\"title\":\"T\"}")
                .contains("\"format\":\"internal\"")
        )
        val playlistFile = """{"id":"stale","title":"P","entries":[]}"""
        val fromIndex = SiliconCoreBridge.playlistParseIndex(
            """{"folders":[],"playlists":[{"id":"p1","file":"p1.json"}]}""",
            """[{"source":"fav","title":"Fav"}]""",
            """["p1.json"]""",
            org.json.JSONArray(listOf(playlistFile)).toString()
        )
        assertTrue(fromIndex.contains("\"id\":\"p1\""))
        assertTrue(fromIndex.contains("\"source\":\"fav\""))
        val sorted = SiliconCoreBridge.playlistSortEntriesJson(
            """[{"id":"a","source":"s","title":"b","added_at_ms":5},{"id":"b","source":"s","title":"a","added_at_ms":9}]""",
            "recently_added"
        )
        assertTrue(sorted.indexOf("\"id\":\"b\"") < sorted.indexOf("\"id\":\"a\""))
        val playlistsSorted = SiliconCoreBridge.playlistSortPlaylistsJson(
            """[{"id":"p1","title":"B","updated_at_ms":100,"entries":[]},{"id":"p2","title":"A","updated_at_ms":500,"entries":[]}]""",
            "recently_updated"
        )
        assertTrue(playlistsSorted.indexOf("\"id\":\"p2\"") < playlistsSorted.indexOf("\"id\":\"p1\""))
    }

    @Test
    fun recentsCodecsAnswerFromRustCore() {
        val decoded = SiliconCoreBridge.recentsDecodeRecentEntriesJson(
            """[{"path":"/music/a.mod","title":"A","subtuneIndex":2},{"path":"/music/./a.mod","artist":"Art"}]""",
            20,
            false
        )
        val array = org.json.JSONArray(decoded)
        assertEquals(1, array.length())
        assertEquals("A", array.getJSONObject(0).optString("title"))
        assertEquals("Art", array.getJSONObject(0).optString("artist"))
        assertEquals(2, array.getJSONObject(0).optInt("subtuneIndex"))

        val split = SiliconCoreBridge.recentsDecodeRecentEntriesJson(
            """[{"path":"/a.mod","subtuneIndex":1},{"path":"/a.mod","subtuneIndex":0}]""",
            20,
            true
        )
        assertEquals(2, org.json.JSONArray(split).length())

        val encoded = SiliconCoreBridge.recentsEncodeRecentEntriesJson(
            org.json.JSONArray().put(org.json.JSONObject().put("path", "/music/b.mod")).toString(),
            5,
            false
        )
        val first = org.json.JSONArray(encoded).getJSONObject(0)
        assertEquals(-1, first.optInt("subtuneIndex"))
        assertEquals(true, first.isNull("sourceNodeId"))

        val pinned = SiliconCoreBridge.recentsDecodePinnedEntriesJson(
            """[{"path":"/music","isFolder":true,"pinnedAtEpochMs":10},{"path":"/music/","title":"M","pinnedAtEpochMs":20}]""",
            5
        )
        val pinnedArray = org.json.JSONArray(pinned)
        assertEquals(1, pinnedArray.length())
        assertEquals(true, pinnedArray.getJSONObject(0).optBoolean("isFolder"))
        assertEquals("M", pinnedArray.getJSONObject(0).optString("title"))

        val encodedPinned = SiliconCoreBridge.recentsEncodePinnedEntriesJson(
            org.json.JSONArray()
                .put(org.json.JSONObject().put("path", "/music").put("isFolder", true).put("pinnedAtEpochMs", 4))
                .toString(),
            5
        )
        assertEquals(true, org.json.JSONArray(encodedPinned).getJSONObject(0).optBoolean("isFolder"))
    }

    @Test
    fun migrationRunsOnceAndReportsStatus() {
        val dir = Files.createTempDirectory("silicon-core-migration-").toFile()
        try {
            val settings = """{"theme_mode":"dark","recent_played_files":"[{\"path\":\"/a.mp3\"}]"}"""
            val first = SiliconCoreBridge.migrationRun(dir.absolutePath, settings, null, null)
            assertTrue(first.contains("\"already_completed\":false"))
            assertTrue(first.contains("\"imported_domains\":1"))
            assertTrue(File(dir, "settings.json").isFile)
            assertTrue(File(dir, "recent-files.json").isFile)
            val second = SiliconCoreBridge.migrationRun(dir.absolutePath, settings, null, null)
            assertTrue(second.contains("\"already_completed\":true"))
            val status = SiliconCoreBridge.migrationStatus(dir.absolutePath)
            assertTrue(status.contains("\"already_completed\":true"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun libraryDbSchemaRoundTripsAndDeduplicates() {
        val dir = Files.createTempDirectory("silicon-core-library-").toFile()
        try {
            val db = File(dir, "library.db").absolutePath
            assertTrue(SiliconCoreBridge.libraryOpen(db))
            assertTrue(SiliconCoreBridge.libraryUpsertSource(db, "scanner", true, 10))
            assertTrue(SiliconCoreBridge.libraryUpsertSource(db, "mediastore", true, 20))
            assertTrue(SiliconCoreBridge.librarySetSourceEnabled(db, "mediastore", false))
            val sources = SiliconCoreBridge.libraryAllSourcesJson(db)
            assertNotNull(sources)
            assertTrue(sources.contains("\"scanner\""))
            assertTrue(sources.contains("\"enabled\":false"))
            assertEquals(0L, SiliconCoreBridge.libraryTrackCount(db))
            assertEquals(0L, SiliconCoreBridge.libraryEnabledTrackCount(db, true))
            assertTrue(SiliconCoreBridge.libraryAllTracksJson(db, true) == "[]")
            assertTrue(SiliconCoreBridge.libraryAlbumRowsJson(db, true) == "[]")
            assertTrue(SiliconCoreBridge.libraryArtistRowsJson(db, true) == "[]")
        } finally {
            dir.deleteRecursively()
        }
    }
}
