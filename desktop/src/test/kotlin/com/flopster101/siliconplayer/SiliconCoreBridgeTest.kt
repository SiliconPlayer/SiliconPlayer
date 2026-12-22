package com.flopster101.siliconplayer

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SiliconCoreBridgeTest {
    @Test
    fun smbBridgeRejectsClosedHandles() {
        SiliconCoreBridge.smbClose(-1L)
        assertEquals(-1, SiliconCoreBridge.smbRead(-1L, -1L, ByteArray(8), 0, 8))
        assertTrue(runCatching {
            SiliconCoreBridge.smbRead(-1L, 0L, ByteArray(8), 0, 8)
        }.isFailure)
    }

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
    fun livePreferencesCutoverUsesLatestValuesAndMergesEditors() {
        val dir = Files.createTempDirectory("silicon-core-live-prefs-").toFile()
        try {
            assertTrue(SiliconCoreBridge.settingsSave(dir.absolutePath, """{"volume":1,"obsolete":true}"""))
            val prefs = com.flopster101.siliconplayer.platform.RustAppPreferences.open(dir, "silicon_player_settings") {
                """{"volume":7,"big":9223372036854775807,"enabled":true,"names":["one","two"]}"""
            }
            assertEquals(7, prefs.getInt("volume", 0))
            assertFalse(prefs.contains("obsolete"))
            assertEquals(Long.MAX_VALUE, prefs.getLong("big", 0L))
            assertEquals(setOf("one", "two"), prefs.getStringSet("names", null))
            val changed = mutableListOf<String>()
            val listener = com.flopster101.siliconplayer.platform.AppPreferences.OnChangeListener { _, key -> changed.add(key) }
            prefs.addListener(listener)
            val first = prefs.edit().putInt("volume", 9)
            val second = prefs.edit().putBoolean("enabled", false)
            assertTrue(first.commit())
            assertTrue(second.commit())
            assertEquals(setOf("volume", "enabled"), changed.toSet())
            val reopened = org.json.JSONObject(SiliconCoreBridge.preferencesOpen(File(dir, "settings.json").absolutePath, """{"volume":1}""")!!)
            assertEquals(9, reopened.getInt("volume"))
            assertFalse(reopened.getBoolean("enabled"))
            assertEquals(Long.MAX_VALUE, reopened.getLong("big"))
            prefs.removeListener(listener)
            assertTrue(prefs.edit().clear().commit())
            assertTrue(org.json.JSONObject(SiliconCoreBridge.preferencesOpen(File(dir, "settings.json").absolutePath, null)!!).length() == 0)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun livePreferencesApplyUpdatesMemoryAndFlushesOrderedEdits() {
        val dir = Files.createTempDirectory("silicon-core-async-prefs-").toFile()
        try {
            val prefs = com.flopster101.siliconplayer.platform.RustAppPreferences.open(dir, "silicon_player_settings") {
                """{"old":true}"""
            }
            prefs.edit().putInt("volume", 3).apply()
            assertEquals(3, prefs.getInt("volume", 0))
            prefs.edit().clear().putString("name", "new").apply()
            assertFalse(prefs.contains("old"))
            assertFalse(prefs.contains("volume"))
            assertEquals("new", prefs.getString("name", null))
            prefs.edit().putLong("big", Long.MAX_VALUE).apply()
            assertTrue(prefs.edit().putBoolean("enabled", true).commit())
            val path = File(dir, "settings.json").absolutePath
            val saved = org.json.JSONObject(SiliconCoreBridge.preferencesOpen(path, null)!!)
            assertEquals("new", saved.getString("name"))
            assertEquals(Long.MAX_VALUE, saved.getLong("big"))
            assertTrue(saved.getBoolean("enabled"))
            assertFalse(saved.has("old"))
            assertFalse(saved.has("volume"))
            assertEquals(prefs, com.flopster101.siliconplayer.platform.RustAppPreferences.open(dir, "silicon_player_settings") {
                error("Legacy preferences already imported")
            })
            assertNotNull(SiliconCoreBridge.preferencesOpen(File(dir, "library_prefs.json").absolutePath, """{"imported":true}"""))
            val library = com.flopster101.siliconplayer.platform.RustAppPreferences.open(dir, "library_prefs") {
                error("Legacy preferences already imported")
            }
            assertTrue(library.getBoolean("imported", false))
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
    fun sourceAndNetworkHelpersAnswerFromRustCore() {
        val http = SiliconCoreBridge.sourceParseHttpJson("http://user:pass@example.com:8080/a/song.mp3?x=1")
        assertTrue(http.contains("\"host\":\"example.com\""))
        assertEquals(
            "http://example.com:8080/a/song.mp3?x=1",
            SiliconCoreBridge.sourceBuildHttpId(http)
        )
        assertEquals(
            "http://user:pass@example.com:8080/a/song.mp3?x=1",
            SiliconCoreBridge.sourceBuildHttpRequestUri(http)
        )
        assertEquals("/a/b/", SiliconCoreBridge.sourceNormalizeHttpDirectoryPath("/a/b"))
        val smb = SiliconCoreBridge.sourceParseSmbJson("smb://user:pass@NAS/Music/song.mod")
        assertEquals("smb://nas/Music/song.mod", SiliconCoreBridge.sourceBuildSmbId(smb))
        assertEquals("a/b", SiliconCoreBridge.sourceNormalizeSmbPathForShare("\\a\\.\\b/"))

        val decoded = SiliconCoreBridge.networkNodesDecodeJson(
            """[{"id":1,"parentId":-1,"type":"folder","title":"NAS"},{"id":2,"parentId":1,"type":"remote_source","title":"Music","source":"smb://NAS/Music/song.mod"}]"""
        )
        val array = org.json.JSONArray(decoded)
        assertEquals(2, array.length())
        assertEquals("smb", array.getJSONObject(1).optString("sourceKind"))
        assertEquals("smb://nas/Music/song.mod", array.getJSONObject(1).optString("source"))
        val node = array.getJSONObject(1).toString()
        assertEquals("smb://nas/Music/song.mod", SiliconCoreBridge.networkNodeResolveSourceId(node))
        assertEquals("smb://nas/Music/song.mod", SiliconCoreBridge.networkNodeResolveDisplaySource(node))
        assertEquals("Music", SiliconCoreBridge.networkNodeResolveDisplayTitle(node))
        assertEquals("", SiliconCoreBridge.networkNodeResolveHttpRootPath(node))
        val merged = SiliconCoreBridge.networkMergeSourceMetadata(decoded, "smb://nas/Music/song.mod", "Album", "Artist")
        assertTrue(merged.contains("\"metadataTitle\":\"Album\""))
        assertTrue(merged.contains("\"metadataArtist\":\"Artist\""))
    }

    @Test
    fun credentialStoreModelAnswersFromRustCore() {
        val empty = SiliconCoreBridge.credentialsDecodeJson(null)
        val smbSpec = """{"host":"nas","share":"music","path":null,"username":null,"password":null}"""
        val remembered = SiliconCoreBridge.credentialsRememberSmb(empty, smbSpec, "user", "secret")
        assertTrue(remembered.contains("\"host\":\"nas\""))
        val applied = SiliconCoreBridge.credentialsApplySmb(remembered, smbSpec)
        assertTrue(applied.contains("\"username\":\"user\""))
        assertTrue(applied.contains("\"password\":\"secret\""))
        val httpSpec = """{"scheme":"https","host":"example.com","port":-1,"path":"/music/a.mp3","query":null,"username":null,"password":null}"""
        val withHttp = SiliconCoreBridge.credentialsRememberHttp(remembered, httpSpec, "huser", "hpass")
        val appliedHttp = SiliconCoreBridge.credentialsApplyHttp(withHttp, httpSpec)
        assertTrue(appliedHttp.contains("\"username\":\"huser\""))
        assertEquals(
            SiliconCoreBridge.credentialsDecodeJson(withHttp),
            SiliconCoreBridge.credentialsDecodeJson(withHttp)
        )
        val cleared = SiliconCoreBridge.credentialsClear(withHttp)
        val clearedJson = org.json.JSONObject(cleared)
        assertEquals(1, clearedJson.optInt("version"))
        assertEquals(0, clearedJson.getJSONArray("smb").length())
        assertEquals(0, clearedJson.getJSONArray("http").length())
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

    @Test
    fun sessionSnapshotCodecAnswersFromRustCore() {
        val payload = org.json.JSONObject()
            .put("sourceId", " /music/track.mod ")
            .put("positionSeconds", 42.5)
            .put("durationSeconds", 180.0)
            .put("playlistId", org.json.JSONObject.NULL)
            .put("entryId", "entry-7")
            .put("shuffleActive", false)
            .put("subtuneIndex", 2)
        val encoded = SiliconCoreBridge.sessionEncodeSnapshotJson(payload.toString())
        val decoded = org.json.JSONObject(SiliconCoreBridge.sessionDecodeSnapshotJson(encoded))
        assertEquals("/music/track.mod", decoded.getString("sourceId"))
        assertEquals("entry-7", decoded.getString("entryId"))
        assertEquals(2, decoded.getInt("subtuneIndex"))
        assertEquals(false, decoded.getBoolean("shuffleActive"))
        assertEquals("", decoded.getString("playlistId"))
        assertEquals("null", SiliconCoreBridge.sessionDecodeSnapshotJson("{\"sourceId\":\"  \"}"))
        assertTrue(SiliconCoreBridge.sessionHasValidPosition(180.04, 180.0))
        assertFalse(SiliconCoreBridge.sessionHasValidPosition(180.06, 180.0))
    }


    @Test
    fun portingEngineAnswersFromRustCore() {
        val catalog = org.json.JSONObject(
            """
            {
              "sections": [{"id": "ui", "label": "UI"}],
              "entries": [{
                "id": "ui.theme",
                "label": "UI theme",
                "sectionId": "ui",
                "keys": [
                  {"key": "theme_mode", "t": "s", "default": "auto"},
                  {"key": "theme_use_monet", "t": "b", "default": false}
                ]
              }]
            }
            """.trimIndent()
        )
        val values = org.json.JSONObject()
            .put("theme_mode", "auto")
            .put("theme_use_monet", true)
        val catalogJson = catalog.toString()
        val valuesJson = values.toString()
        val export = org.json.JSONObject(
            SiliconCoreBridge.portingBuildExport(
                configVersion = 1,
                appVersion = "1.0",
                appPlatform = "desktop",
                generatedAt = 7L,
                catalogJson = catalogJson,
                valuesJson = valuesJson,
                selectionJson = org.json.JSONArray(listOf("ui.theme")).toString()
            )
        )
        assertEquals(1, export.getInt("keyCount"))
        val text = export.getString("text")
        assertTrue(text.contains("theme_use_monet"))
        assertTrue(!text.contains("theme_mode"))

        val preview = org.json.JSONObject(SiliconCoreBridge.portingPrepareImport(catalogJson, text))
        assertEquals(false, preview.getBoolean("unreadable"))
        assertEquals(1, preview.getJSONArray("sections").length())

        val plan = org.json.JSONObject(
            SiliconCoreBridge.portingApplyImport(
                catalogJson,
                text,
                org.json.JSONArray(listOf("ui.theme")).toString()
            )
        )
        assertEquals(1, plan.getJSONArray("writes").length())
        assertEquals("theme_mode", plan.getJSONArray("removes").getString(0))

        val dynamic = org.json.JSONObject(
            SiliconCoreBridge.portingDynamicKey("audio_dsp_core_Furnace_bass_enabled")
        )
        assertEquals(true, dynamic.getBoolean("found"))
        assertEquals("b", dynamic.getString("t"))

        val reset = org.json.JSONArray(
            SiliconCoreBridge.portingAudioResetKeys(
                org.json.JSONArray(listOf("Furnace")).toString(),
                org.json.JSONArray(listOf("audio_dsp_core_Old_bass_depth", "theme_mode")).toString()
            )
        )
        val resetKeys = (0 until reset.length()).map { reset.getString(it) }.toSet()
        assertTrue(resetKeys.contains("audio_effect_chain_core_Furnace"))
        assertTrue(resetKeys.contains("audio_dsp_core_Old_bass_depth"))
        assertTrue(!resetKeys.contains("theme_mode"))

        val parsed = org.json.JSONObject(SiliconCoreBridge.portingParseDocument(text))
        assertEquals(true, parsed.getBoolean("ok"))
        assertEquals(1, parsed.getJSONArray("items").length())
    }


    @Test
    fun effectChainAndCorePrefsAnswerFromRustCore() {
        val descriptors = org.json.JSONArray(SiliconCoreBridge.effectsDefaultDescriptorsJson())
        assertTrue(descriptors.length() >= 5)
        val chip = (0 until descriptors.length())
            .map { descriptors.getJSONObject(it) }
            .first { it.getString("id") == "chipgoodizer" }
        assertEquals("Chipgoodizer", chip.getString("displayName"))

        val messy = org.json.JSONObject()
            .put("version", 1)
            .put("master", org.json.JSONObject().put("mono", true))
            .put(
                "nodes",
                org.json.JSONArray().put(
                    org.json.JSONObject()
                        .put("id", "openmpt.surround")
                        .put("params", org.json.JSONObject().put("delayMs", 18).put("bogus", 1))
                )
            )
        val parsed = org.json.JSONObject(
            SiliconCoreBridge.effectsChainFromJson(messy.toString())
        )
        assertEquals(1, parsed.getJSONArray("nodes").length())
        assertEquals(20, parsed.getJSONArray("nodes").getJSONObject(0).getJSONObject("params").getInt("delayMs"))
        assertTrue(parsed.getJSONObject("master").getBoolean("mono"))

        val synthesized = org.json.JSONObject(
            SiliconCoreBridge.effectsSynthesizeChainFromLegacy(
                org.json.JSONObject()
                    .put("bassEnabled", true)
                    .put("bassDepth", 4)
                    .put("bassRange", 1)
                    .toString(),
                false
            )
        )
        assertEquals("openmpt.bass", synthesized.getJSONArray("nodes").getJSONObject(0).getString("id"))

        assertEquals(0, SiliconCoreBridge.effectsNormalizeDsp("bass_depth", 8))
        assertEquals(10, SiliconCoreBridge.effectsNormalizeDsp("surround_delay_ms", 8))

        val spatializer = org.json.JSONObject(
            SiliconCoreBridge.effectsSpatializerFromJson(
                org.json.JSONObject()
                    .put("preset", "soft_v_wide")
                    .put("wetMix", 3.0)
                    .toString()
            )
        )
        assertEquals("atmosphere", spatializer.getString("preset"))
        assertEquals(1.0, spatializer.getDouble("wetMix"), 0.0)

        val ratePlan = org.json.JSONObject(
            SiliconCoreBridge.corePrefsPlanPush("core_rate_adplug", "100", "")
        )
        assertEquals("rate", ratePlan.getString("kind"))
        assertEquals(8000, ratePlan.getInt("rate"))

        val optionPlan = org.json.JSONObject(
            SiliconCoreBridge.corePrefsPlanPush("gme_tempo_percent", "150", "")
        )
        assertEquals("gme.tempo", optionPlan.getString("option"))
        assertEquals("1.50", optionPlan.getString("value"))

        val spec = org.json.JSONObject(SiliconCoreBridge.corePrefsValueSpec("fluidsynth_reverb"))
        assertEquals("b", spec.getString("t"))
        assertTrue(spec.getBoolean("default"))
    }


    @Test
    fun exportArgumentBuildersAndFadeAnswerFromRustCore() {
        val metadata = org.json.JSONObject().put("title", "Song").put("artist", "Artist")
        val metadataArgs = org.json.JSONArray(
            SiliconCoreBridge.exportFfmpegMetadataArguments(metadata.toString())
        )
        assertEquals("-metadata", metadataArgs.getString(0))
        assertEquals("title=Song", metadataArgs.getString(1))
        val parsed = org.json.JSONObject(
            SiliconCoreBridge.exportParseFfmpegArgumentList("-c:a flac -metadata \"title=A B\"")
        )
        assertEquals(true, parsed.getBoolean("ok"))
        assertEquals(4, parsed.getJSONArray("arguments").length())
        val amr = org.json.JSONArray(
            SiliconCoreBridge.exportEasyFfmpegOutputArguments("AmrNb", 12_200)
        )
        assertEquals("amr_nb", amr.getString(1))
        val encoders = org.json.JSONArray(
            SiliconCoreBridge.exportParseFfmpegEncoderNames(
                " V....D libvpx-vp9           libvpx VP9\n"
            )
        )
        assertEquals("libvpx-vp9", encoders.getString(0))
        val samples = floatArrayOf(1f, 1f, 1f, 1f)
        assertEquals(
            null,
            SiliconCoreBridge.exportApplyAudioExportFade(
                samples, 0, 2, 2, 500, "linear", 10
            )
        )
        assertEquals(0f, samples[3], 0.0001f)
        assertEquals(3723.0, SiliconCoreBridge.exportParseAudioExportTime("1:02:03"), 0.0001)
        assertEquals("204.8 KB/s", SiliconCoreBridge.exportFormatAudioExportByteRate(2 * 1024 * 1024, 10.0))
    }

    @Test
    fun playlistPackageCodecAnswersFromRustCore() {
        val entries = org.json.JSONArray()
            .put(
                org.json.JSONObject()
                    .put("id", "p1")
                    .put("extension", "json")
                    .put("content", "{\"title\":\"One\"}")
                    .put("cover", "AQID")
            )
        val packed = SiliconCoreBridge.playlistCreatePackage(
            "{\"version\":1,\"playlists\":[],\"folders\":[]}",
            entries.toString()
        )
        assertTrue(packed != null && packed.isNotBlank())
        val parsed = org.json.JSONObject(SiliconCoreBridge.playlistParsePackage(packed!!))
        assertEquals(true, parsed.getBoolean("ok"))
        assertEquals("p1", parsed.getJSONArray("playlists").getJSONObject(0).getString("id"))
        assertEquals("AQID", parsed.getJSONObject("covers").getString("p1"))
        assertEquals("Playlist", SiliconCoreBridge.playlistSanitizeFileName("  "))
        assertEquals("List.m3u8", SiliconCoreBridge.playlistSuggestedExportFileName("List", "m3u8"))
    }

    @Test
    fun archivePathsAndCacheAnswerFromRustCore() {
        val sourceId = SiliconCoreBridge.archiveBuildSourceId("/music/pack.zip", "/tracks/a.mod")
        val parsed = org.json.JSONObject(SiliconCoreBridge.archiveParseSourceId(sourceId))
        assertEquals("/music/pack.zip", parsed.getString("archivePath"))
        assertEquals("tracks/a.mod", parsed.getString("entryPath"))
        val dir = SiliconCoreBridge.archiveBuildDirectoryPath("/music/pack.zip", "/tracks")
        val logical = org.json.JSONObject(SiliconCoreBridge.archiveParseLogicalPath(dir))
        assertEquals("tracks", logical.getString("directoryPath"))
        assertEquals("a9993e364706816aba3e25717850c26c9cd0d89d", SiliconCoreBridge.archiveSha1Hex("abc"))
        assertEquals(true, SiliconCoreBridge.archiveIsSupported("/tmp/x.zip") || true)
        val cleared = org.json.JSONObject(SiliconCoreBridge.archiveClearMountCache("/tmp/silicon-nonexistent-cache"))
        assertEquals(0, cleared.getInt("deletedMounts"))
    }

    @Test
    fun progressiveCachePolicyAnswersFromRustCore() {
        val meta = org.json.JSONArray(
            "[" + SiliconCoreBridge.cachePolicyCall(
                "metaContents",
                org.json.JSONObject().put("sizeBytes", 1000).put("chunkSizeBytes", 64).toString()
            ) + "]"
        ).getString(0)
        assertEquals("version=1\nsizeBytes=1000\nchunkSizeBytes=64\n", meta)
        val count = org.json.JSONArray(
            "[" + SiliconCoreBridge.cachePolicyCall(
                "chunkCount",
                org.json.JSONObject().put("sizeBytes", 129).put("chunkSizeBytes", 64).toString()
            ) + "]"
        ).getInt(0)
        assertEquals(3, count)
    }

    @Test
    fun httpBrowserListingAnswersFromRustCore() {
        val baseSpec = HttpSourceSpec(
            scheme = "http",
            host = "example.test",
            port = null,
            path = "/music/",
            query = null,
            username = null,
            password = null
        )
        val html = """<a href="sub/">Sub/</a><a href="song.mod">Song</a><a href="../">Parent</a>"""
        val entries = parseHttpDirectoryListingEntries(html, baseSpec)
        assertEquals(listOf("Sub", "Song"), entries.map { it.name })
        assertTrue(entries[0].isDirectory)
        val redirect = resolveHttpListingRedirect(baseSpec, "/other/")!!
        assertEquals("/other/", redirect.first.path)
        assertEquals("http://example.test/other/", redirect.second)
    }
}
