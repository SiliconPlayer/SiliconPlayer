package com.flopster101.siliconplayer

import com.flopster101.siliconplayer.ui.xml.settings.settingsTransitionOffsets
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsTransitionTest {
    @Test
    fun forwardAndBackTransitionsUseOppositeDirections() {
        assertEquals(1000f to -250f, settingsTransitionOffsets(1, 1000f, rtl = false))
        assertEquals(-250f to 250f, settingsTransitionOffsets(-1, 1000f, rtl = false))
    }

    @Test
    fun rtlMirrorsTransitionDirections() {
        assertEquals(-1000f to 250f, settingsTransitionOffsets(1, 1000f, rtl = true))
        assertEquals(250f to -250f, settingsTransitionOffsets(-1, 1000f, rtl = true))
    }
}
