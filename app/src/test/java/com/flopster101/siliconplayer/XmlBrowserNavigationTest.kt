package com.flopster101.siliconplayer

import com.flopster101.siliconplayer.ui.xml.browser.isXmlBrowserPathWithinRoot
import com.flopster101.siliconplayer.ui.xml.browser.resolveXmlBrowserLocationRoot
import com.flopster101.siliconplayer.ui.xml.browser.resolveXmlBrowserUpDirectory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class XmlBrowserNavigationTest {
    private val storageRoots = listOf("/", "/storage/emulated/0", "/storage/67EF-7DF5")

    @Test
    fun `isWithinRoot checks segment boundaries and slash root`() {
        assertTrue(isXmlBrowserPathWithinRoot("/storage/emulated/0/Music", "/storage/emulated/0"))
        assertFalse(isXmlBrowserPathWithinRoot("/storage/emulated/0abc", "/storage/emulated/0"))
        assertTrue(isXmlBrowserPathWithinRoot("/storage/67EF-7DF5/Music", "/"))
    }

    @Test
    fun `root lookup falls back to first containing storage location like Compose`() {
        assertEquals("/", resolveXmlBrowserLocationRoot("/storage/emulated/0/Music", null, storageRoots))
        assertEquals(
            "/storage/emulated/0",
            resolveXmlBrowserLocationRoot("/storage/emulated/0/Music", "/storage/emulated/0", storageRoots)
        )
    }

    @Test
    fun `back walks parents inside selected root then moves to browser home at that root`() {
        assertEquals(
            "/storage/67EF-7DF5/Music",
            resolveXmlBrowserUpDirectory("/storage/67EF-7DF5/Music/SyncedMusic", "/")
        )
        assertEquals(
            "/storage/67EF-7DF5",
            resolveXmlBrowserUpDirectory(
                "/storage/67EF-7DF5/Music",
                resolveXmlBrowserLocationRoot("/storage/67EF-7DF5/Music", null, storageRoots)!!
            )
        )
        assertNull(resolveXmlBrowserUpDirectory("/", "/"))
        assertEquals(
            "/storage/emulated/0",
            resolveXmlBrowserUpDirectory("/storage/emulated/0/Music", "/storage/emulated/0")
        )
        assertNull(resolveXmlBrowserUpDirectory("/storage/emulated/0", "/storage/emulated/0"))
    }
}
