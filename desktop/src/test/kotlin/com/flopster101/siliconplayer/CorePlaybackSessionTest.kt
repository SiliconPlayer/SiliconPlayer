package com.flopster101.siliconplayer

import java.io.File
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue

class CorePlaybackSessionTest {
    @Test
    fun queueActivationAndNativeNavigationKeepProjectionInSync() {
        CorePlaybackSession().use { session ->
            val one = PlaylistTrackEntry(id = "one", source = "/fixture/one.mod", title = "One", subtuneIndex = 0)
            val two = PlaylistTrackEntry(id = "two", source = "/fixture/one.mod", title = "Two", subtuneIndex = 1)
            val three = PlaylistTrackEntry(id = "three", source = "/fixture/three.mod", title = "Three")
            val queue = StoredPlaylist(id = "fixture", title = "Queue", entries = listOf(one, two, three))

            session.activate(queue, shuffle = false, entryId = two.id)
            assertEquals(queue, session.playlist.value)
            assertEquals(two.id, session.entryId.value)
            assertEquals(one.id, session.navigationEntry(one.source, 0))
            assertEquals(2, session.adjacent(two.id, 1, false)?.first)
            session.entryId.value = three.id
            assertNull(session.adjacent(three.id, 1, false))
            val wrapped = checkNotNull(session.adjacent(three.id, 1, true))
            assertTrue(wrapped.wrapped)
            assertEquals(listOf(0, 1, 2), wrapped.candidates)

            val shuffled = session.activate(queue, shuffle = true, entryId = two.id)
            assertEquals(two, shuffled.entries.first())
            assertEquals(queue.entries.toSet(), shuffled.entries.toSet())
            assertTrue(session.shuffle.value)
            assertEquals(shuffled, session.playlist.value)
        }
    }

    @Test
    fun nativeSessionSnapshotsAreIndependent() {
        val first = SiliconCoreBridge.playbackSessionCreate()
        val second = SiliconCoreBridge.playbackSessionCreate()
        try {
            val change = """{"field":"sourceId","value":"https://example.org/track.flac"}"""
            assertTrue(SiliconCoreBridge.playbackSessionChange(first, change))
            val firstSnapshot = org.json.JSONObject(checkNotNull(SiliconCoreBridge.playbackSessionSnapshot(first)))
            val secondSnapshot = org.json.JSONObject(checkNotNull(SiliconCoreBridge.playbackSessionSnapshot(second)))
            assertEquals("https://example.org/track.flac", firstSnapshot.getString("sourceId"))
            assertTrue(secondSnapshot.isNull("sourceId"))
        } finally {
            SiliconCoreBridge.playbackSessionClose(first)
            SiliconCoreBridge.playbackSessionClose(second)
        }
        assertNull(SiliconCoreBridge.playbackSessionSnapshot(first))
    }

    @Test
    fun retainsResumeIdentityAndRejectsSupersededGenerations() {
        CorePlaybackSession().use { session ->
            val source = "https://example.org/track.flac"
            session.localFile.value = File("/fixture/cache.flac")
            session.sourceId.value = source
            session.requestUrl.value = "$source?token=fixture"
            session.playing.value = true
            session.retainStoppedSelection(keep = true)
            assertEquals("$source?token=fixture", session.stoppedSourceId.value)
            assertEquals(session.localFile.value, session.stoppedFile.value)

            session.engineSource.value = source
            session.subtuneCount.value = 3
            session.subtuneIndex.value = 2
            session.retainStoppedSelection(keep = true, engine = true)
            assertEquals(source, session.stoppedEngineSource.value)
            assertEquals(2, session.stoppedSubtune.value)

            val load = session.generation(transport = false, advance = true)
            val transport = session.generation(transport = true, advance = true)
            assertEquals(load, session.generation(transport = false, advance = false))
            session.generation(transport = false, advance = true)
            assertFalse(load == session.generation(transport = false, advance = false))
            assertEquals(transport, session.generation(transport = true, advance = false))
        }
    }
}
