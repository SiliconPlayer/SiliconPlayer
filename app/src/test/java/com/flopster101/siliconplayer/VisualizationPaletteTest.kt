package com.flopster101.siliconplayer

import com.flopster101.siliconplayer.ui.visualization.Color
import com.flopster101.siliconplayer.ui.visualization.lerpOklab
import org.junit.Assert.assertEquals
import org.junit.Test

class VisualizationPaletteTest {
    @Test
    fun `scope blends match the previous dark and light palettes`() {
        val darkTint = lerpOklab(Color(0xFFBAC4FF.toInt()), Color.Black, 0.62f)
        val lightTint = lerpOklab(Color(0xFF4A5FBE.toInt()), Color.White, 0.62f)

        assertEquals(
            0xFF272A3B.toInt(),
            lerpOklab(Color(0xFF181B2C.toInt()), Color(darkTint.toArgb()), 0.70f).toArgb()
        )
        assertEquals(
            0xFFCBD4F0.toInt(),
            lerpOklab(Color.White, Color(lightTint.toArgb()), 0.70f).toArgb()
        )
    }
}
