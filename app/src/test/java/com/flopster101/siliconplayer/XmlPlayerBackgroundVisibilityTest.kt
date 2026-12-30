package com.flopster101.siliconplayer

import com.flopster101.siliconplayer.ui.xml.shell.shouldDrawXmlPlayerBackground
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class XmlPlayerBackgroundVisibilityTest {
    @Test
    fun backgroundIsDrawnForEveryUncoveredState() {
        assertFalse(shouldDrawXmlPlayerBackground(true, false))
        assertTrue(shouldDrawXmlPlayerBackground(true, true))
        assertTrue(shouldDrawXmlPlayerBackground(false, true))
        assertTrue(shouldDrawXmlPlayerBackground(false, false))
    }
}
