package com.flopster101.siliconplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopSmbCancelTest {
    @Test
    fun cancelClosesAvioHandlesButKeepsWarmPrefetch() {
        val uri = System.getenv("SILICONPLAYER_SMB_TEST_URI") ?: return
        if (NetworkCredentialStore.preferencesProvider == null) {
            NetworkCredentialStore.preferencesProvider = { com.flopster101.siliconplayer.desktop.DesktopAppPreferences("smb_streaming_test") }
        }
        val handle = NativeBridge.openSmbAvioHandle(uri)
        val warm = SiliconCoreBridge.smbCachedOpen(uri, 0L, -1L, false)
        try {
            assertTrue(handle > 0L && warm > 0L)
            NativeBridge.cancelActiveSmbAvioHandles()
            assertEquals(-1L, NativeBridge.getSmbAvioHandleSize(handle))
            assertTrue(SiliconCoreBridge.smbCachedSize(warm) > 0L)
            assertTrue(runCatching { NativeBridge.readSmbAvioHandle(handle, 0L, ByteArray(32), 32) }.isFailure)
        } finally {
            NativeBridge.closeSmbAvioHandle(handle)
            SiliconCoreBridge.smbCachedClose(warm)
        }
    }
}
