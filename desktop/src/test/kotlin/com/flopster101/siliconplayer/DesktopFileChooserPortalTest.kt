package com.flopster101.siliconplayer

import com.flopster101.siliconplayer.desktop.DesktopFileFilter
import com.flopster101.siliconplayer.desktop.DesktopWindowHandle
import com.flopster101.siliconplayer.desktop.portalUriToPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopFileChooserPortalTest {

    @Test
    fun extensionsBecomeGlobPatterns() {
        assertEquals(
            listOf("*.m3u", "*.m3u8"),
            DesktopFileFilter("Playlists", listOf("m3u", "m3u8")).globs
        )
        assertEquals(listOf("*"), DesktopFileFilter("Any", listOf("*")).globs)
    }

    @Test
    fun chosenUrisBecomeLocalPaths() {
        assertEquals("/tmp/fixtures/My Track.sid", portalUriToPath("file:///tmp/fixtures/My%20Track.sid"))
        // The portal leaves the host in; it is not part of the path.
        assertEquals("/tmp/a.ogg", portalUriToPath("file://localhost/tmp/a.ogg"))
        assertEquals("/tmp/ünïcode.flac", portalUriToPath("file:///tmp/%C3%BCn%C3%AFcode.flac"))
        assertNull(portalUriToPath("https://example.invalid/a.ogg"))
    }

    @Test
    fun modalBlockTracksDepthAndIsIdempotentOnClose() {
        assertFalse(DesktopWindowHandle.isModalBlocked)
        val first = DesktopWindowHandle.beginModal()
        assertTrue(DesktopWindowHandle.isModalBlocked)
        val second = DesktopWindowHandle.beginModal()
        assertTrue(DesktopWindowHandle.isModalBlocked)

        // Closing the same block twice must not release the remaining active block.
        first.close()
        first.close()
        assertTrue(DesktopWindowHandle.isModalBlocked)

        second.close()
        assertFalse(DesktopWindowHandle.isModalBlocked)
    }
}
