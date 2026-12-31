package com.flopster101.siliconplayer

import com.flopster101.siliconplayer.ui.xml.common.PopupVerticalPlacement
import com.flopster101.siliconplayer.ui.xml.common.popupVerticalPlacement
import org.junit.Assert.assertEquals
import org.junit.Test

class PopupVerticalPlacementTest {
    @Test
    fun prefersBelowAndFlipsAboveWhenNeeded() {
        assertEquals(PopupVerticalPlacement(142, 300, false), popupVerticalPlacement(20, 800, 100, 140, 300, 2))
        assertEquals(PopupVerticalPlacement(398, 300, true), popupVerticalPlacement(20, 800, 700, 740, 300, 2))
    }

    @Test
    fun overlapsMiddleAnchorToKeepAllActionsVisible() {
        assertEquals(PopupVerticalPlacement(200, 600, false), popupVerticalPlacement(20, 800, 375, 415, 600, 2))
        assertEquals(PopupVerticalPlacement(20, 600, true), popupVerticalPlacement(20, 800, 410, 450, 600, 2))
    }

    @Test
    fun capsMenusThatAreTallerThanTheVisibleWindow() {
        assertEquals(PopupVerticalPlacement(20, 780, false), popupVerticalPlacement(20, 800, 375, 415, 1000, 2))
    }
}
