package com.flopster101.siliconplayer

import com.flopster101.siliconplayer.export.AudioExportDialogSource
import com.flopster101.siliconplayer.export.VideoExportAudioCodec
import com.flopster101.siliconplayer.export.formatVideoExportBitrate
import com.flopster101.siliconplayer.export.formatVideoExportSizeEstimate
import com.flopster101.siliconplayer.export.parseVideoExportBitrateBps
import com.flopster101.siliconplayer.export.plannedVideoExportSeconds
import com.flopster101.siliconplayer.export.suggestedVideoExportFileName
import com.flopster101.siliconplayer.export.videoExportFrameCount
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoExportUiModelsTest {

    @Test
    fun parsesBitrateValues() {
        assertEquals(12_000_000L, parseVideoExportBitrateBps("12M"))
        assertEquals(12_000_000L, parseVideoExportBitrateBps("12m"))
        assertEquals(6_000_000L, parseVideoExportBitrateBps("6000k"))
        assertEquals(1_500_000L, parseVideoExportBitrateBps("1.5M"))
        assertEquals(850_000L, parseVideoExportBitrateBps(" 850000 "))
        assertNull(parseVideoExportBitrateBps("fast"))
        assertNull(parseVideoExportBitrateBps("0"))
        assertNull(parseVideoExportBitrateBps(""))
        assertNull(parseVideoExportBitrateBps("-4M"))
    }

    @Test
    fun formatsBitrateLabels() {
        assertEquals("12 Mbps", formatVideoExportBitrate(12_000_000L))
        assertEquals("192 kbps", formatVideoExportBitrate(192_000L))
    }

    @Test
    fun clampsPlannedDurationToTheTrack() {
        val source = source(duration = 42.0)
        assertEquals(42.0, plannedVideoExportSeconds(source, null), 0.0001)
        assertEquals(12.0, plannedVideoExportSeconds(source, 12.0), 0.0001)
        assertEquals(42.0, plannedVideoExportSeconds(source, 120.0), 0.0001)
    }

    @Test
    fun computesFrameCountFromDuration() {
        assertEquals(1_260L, videoExportFrameCount(42.0, 30))
        assertEquals(2_520L, videoExportFrameCount(42.0, 60))
        assertEquals(1L, videoExportFrameCount(0.001, 30))
    }

    @Test
    fun estimatesSizeFromVideoAndAudioBitrates() {
        val estimate = formatVideoExportSizeEstimate(
            durationSeconds = 60.0,
            videoBitrateBps = 12_000_000L,
            audioCodec = VideoExportAudioCodec.Aac,
            audioBitrateBps = 192_000
        )
        assertEquals("≈ 87.2 MB", estimate)

        val lossless = formatVideoExportSizeEstimate(
            durationSeconds = 60.0,
            videoBitrateBps = 6_000_000L,
            audioCodec = VideoExportAudioCodec.Flac,
            audioBitrateBps = null
        )
        assertEquals("≈ 42.9 MB · lossless audio", lossless)

        assertEquals(
            "Size depends on quality",
            formatVideoExportSizeEstimate(60.0, null, VideoExportAudioCodec.Aac, 192_000)
        )
        assertEquals(
            "Size depends on duration",
            formatVideoExportSizeEstimate(0.0, 6_000_000L, VideoExportAudioCodec.Aac, 192_000)
        )
    }

    @Test
    fun sanitizesSuggestedFileName() {
        assertEquals("Song.mp4", suggestedVideoExportFileName("Song"))
        assertEquals("a_b_c.mp4", suggestedVideoExportFileName(" a:b*c "))
        assertEquals("video-export.mp4", suggestedVideoExportFileName("   "))
    }

    private fun source(duration: Double) = AudioExportDialogSource(
        sourceId = "song.sid",
        filePath = "song.sid",
        title = "Song",
        artist = "Artist",
        decoderName = "Game Music Emu",
        subtuneIndex = 0,
        subtuneCount = 1,
        durationSeconds = duration
    )
}
