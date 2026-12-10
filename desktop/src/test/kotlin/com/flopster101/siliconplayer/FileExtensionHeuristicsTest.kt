package com.flopster101.siliconplayer

import org.junit.Assert.assertEquals
import org.junit.Test

class FileExtensionHeuristicsTest {

    @Test
    fun versionDotsStayInTheTitle() {
        assertEquals("VendorPack-V3.02", inferredDisplayTitleForName("VendorPack-V3.02.sf2"))
    }

    @Test
    fun extensionPrefixedDownloadsDropThePrefix() {
        assertEquals("Some Song", inferredDisplayTitleForName("mod.Some Song.mod"))
    }
}
