package com.flopster101.siliconplayer

import com.flopster101.siliconplayer.ui.xml.shell.shouldCaptureXmlChannelScope
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class XmlVisualizationCapturePolicyTest {
    @Test
    fun keepsCaptureAliveWhenPlayerCollapsesToMiniPlayer() {
        assertTrue(
            shouldCaptureXmlChannelScope(
                hasSupportedDecoder = true,
                visualizationMode = VisualizationMode.ChannelScope,
                isPlayerSurfaceVisible = true,
                isHostResumed = true
            )
        )
    }

    @Test
    fun disablesCaptureWhenSurfaceHiddenPausedHostOrSwitchingMode() {
        assertFalse(shouldCaptureXmlChannelScope(false, VisualizationMode.ChannelScope, true, true))
        assertFalse(shouldCaptureXmlChannelScope(true, VisualizationMode.ChannelScope, false, true))
        assertFalse(shouldCaptureXmlChannelScope(true, VisualizationMode.ChannelScope, true, false))
        assertFalse(shouldCaptureXmlChannelScope(true, VisualizationMode.Bars, true, true))
    }
}
