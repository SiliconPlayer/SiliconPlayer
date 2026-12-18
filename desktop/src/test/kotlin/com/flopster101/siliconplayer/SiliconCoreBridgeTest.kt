package com.flopster101.siliconplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SiliconCoreBridgeTest {
    @Test
    fun healthCheckAnswersFromRustCore() {
        val result = SiliconCoreBridge.healthCheck()
        assertTrue(result.startsWith("ok:silicon_core "))
        assertEquals(SiliconCoreBridge.coreVersion(), result.removePrefix("ok:silicon_core "))
    }
}
