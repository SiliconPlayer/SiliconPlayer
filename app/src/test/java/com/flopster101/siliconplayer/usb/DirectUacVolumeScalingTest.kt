package com.flopster101.siliconplayer.usb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DirectUacVolumeScalingTest {

    @Test
    fun manualVolumeMapsLogarithmicallyToLinearScale() {
        assertEquals(0f, manualVolumeToLinearScale(-0.2f), 1e-6f)
        assertEquals(0f, manualVolumeToLinearScale(0f), 1e-6f)
        assertEquals(1f, manualVolumeToLinearScale(1f), 1e-6f)
        assertEquals(1f, manualVolumeToLinearScale(1.5f), 1e-6f)

        // 50% maps to -30 dB (~0.03162 linear), matching a 60 dB audio taper.
        val half = manualVolumeToLinearScale(0.5f)
        assertEquals(0.031622775f, half, 1e-4f)

        val quarter = manualVolumeToLinearScale(0.25f)
        val threeQuarter = manualVolumeToLinearScale(0.75f)
        assertTrue(quarter > 0f)
        assertTrue(quarter < half)
        assertTrue(half < threeQuarter)
        assertTrue(threeQuarter < 1f)
    }
}
