package com.flopster101.siliconplayer

import com.flopster101.siliconplayer.ui.xml.common.XmlAnimationTime
import org.junit.Assert.assertEquals
import org.junit.Test

class XmlAnimationTimeTest {
    @Test
    fun scalesFrameDeltasWithoutChangingSpeed() {
        val time = XmlAnimationTime()

        time.reset(frameTimeMs = 1_000L)
        assertEquals(500L, time.elapsed(frameTimeMs = 1_100L, scale = 5f))
        assertEquals(650L, time.elapsed(frameTimeMs = 1_200L, scale = 1.5f))
        assertEquals(850L, time.elapsed(frameTimeMs = 1_300L, scale = 2f))
    }

    @Test
    fun zeroScalePausesTimeAndResetStartsAtZero() {
        val time = XmlAnimationTime()

        time.reset(frameTimeMs = 1_000L)
        assertEquals(300L, time.elapsed(frameTimeMs = 1_100L, scale = 3f))
        assertEquals(300L, time.elapsed(frameTimeMs = 2_000L, scale = 0f))
        assertEquals(400L, time.elapsed(frameTimeMs = 2_100L, scale = 1f))
        assertEquals(400L, time.elapsed(frameTimeMs = 1_900L, scale = 1f))

        time.reset(frameTimeMs = 2_500L)
        assertEquals(0L, time.elapsed(frameTimeMs = 2_500L, scale = 3f))
    }
}
