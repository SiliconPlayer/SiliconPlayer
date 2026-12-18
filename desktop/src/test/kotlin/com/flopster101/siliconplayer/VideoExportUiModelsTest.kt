package com.flopster101.siliconplayer

import com.flopster101.siliconplayer.VisualizationMode
import com.flopster101.siliconplayer.export.AudioExportDialogSource
import com.flopster101.siliconplayer.export.AudioExportFadePlacement
import com.flopster101.siliconplayer.export.AudioExportLoopType
import com.flopster101.siliconplayer.export.AudioExportRepeatMode
import com.flopster101.siliconplayer.export.VideoExportAudioCodec
import com.flopster101.siliconplayer.export.VideoExportContainer
import com.flopster101.siliconplayer.export.VideoExportTiming
import com.flopster101.siliconplayer.export.defaultVideoExportFileName
import com.flopster101.siliconplayer.export.formatVideoExportBitrate
import com.flopster101.siliconplayer.export.formatVideoExportSizeEstimate
import com.flopster101.siliconplayer.export.formatVideoExportTimestamp
import com.flopster101.siliconplayer.export.parseVideoExportBitrateBps
import com.flopster101.siliconplayer.export.plannedVideoExportSeconds
import com.flopster101.siliconplayer.export.suggestedVideoExportFileName
import com.flopster101.siliconplayer.export.videoExportFrameCount
import com.flopster101.siliconplayer.export.videoExportSchedule
import com.flopster101.siliconplayer.export.videoExportTrackSeconds
import com.flopster101.siliconplayer.export.videoLoopPointProbeFrames
import com.flopster101.siliconplayer.export.withProbedLoopPoint
import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
        val track = videoExportTrackSeconds(source)
        assertEquals(42.0, plannedVideoExportSeconds(track, VideoExportTiming(), 30), 0.0001)
        assertEquals(
            12.0,
            plannedVideoExportSeconds(
                track,
                VideoExportTiming(durationCapSeconds = 12.0),
                30
            ),
            0.0001
        )
        assertEquals(
            42.0,
            plannedVideoExportSeconds(
                track,
                VideoExportTiming(durationCapSeconds = 120.0),
                30
            ),
            0.0001
        )
    }

    @Test
    fun repeatsMultiplyThePassAndTheFadeExtendsIt() {
        val track = 42.0
        val repeat = VideoExportTiming(loopType = AudioExportLoopType.Repeat, repeatCount = 2)
        val schedule = videoExportSchedule(track, repeat, 30)
        assertEquals(1_260L, schedule.passFrames)
        assertEquals(2_520L, schedule.totalFrames)

        val fade = repeat.copy(
            endFadeDurationMs = 3_000,
            endFadePlacement = AudioExportFadePlacement.NextLoop
        )
        val faded = videoExportSchedule(track, fade, 30)
        assertEquals(2_610L, faded.totalFrames)
        assertEquals(90L, faded.fadeFrames)

        val tail = videoExportSchedule(
            track,
            VideoExportTiming(endFadeDurationMs = 3_000, endFadePlacement = AudioExportFadePlacement.Tail),
            30
        )
        assertEquals(1_260L, tail.totalFrames)
    }

    @Test
    fun theDurationLoopTypeUsesItsOwnLength() {
        val schedule = videoExportSchedule(
            42.0,
            VideoExportTiming(loopType = AudioExportLoopType.Duration, loopDurationSeconds = 10.0),
            30
        )
        assertEquals(300L, schedule.passFrames)
        assertEquals(300L, schedule.totalFrames)
    }

    @Test
    fun defaultsToLoopPointRepeatMode() {
        assertEquals(AudioExportRepeatMode.LoopPoint, VideoExportTiming().repeatMode)
        assertEquals(AudioExportRepeatMode.LoopPoint, VideoExportTiming().repeatMode)
    }

    @Test
    fun probedLoopPointSpansCountedPassesPlusFadeHead() {
        val track = 42.0
        val timing = VideoExportTiming(
            loopType = AudioExportLoopType.Repeat,
            repeatCount = 2,
            endFadeDurationMs = 3_000,
            endFadePlacement = AudioExportFadePlacement.NextLoop
        )
        val schedule = videoExportSchedule(track, timing, 30)
        // 42s intro + 20s loop section, rendered twice with native wraps.
        val probeFrames = videoLoopPointProbeFrames(
            probedFrames = 62L * 48_000 * 2,
            wrapCount = 2,
            requiredWraps = 2,
            trackFrames = (42.0 * 48_000).toLong(),
            sampleRateHz = 48_000,
            fps = 30
        ) ?: error("probe expected frames")
        assertEquals(3_720L, probeFrames)
        val continuous = schedule.withProbedLoopPoint(probeFrames, timing)
        assertTrue(continuous.continuousPlayback)
        assertEquals(3_810L, continuous.totalFrames)

        assertNull(
            videoLoopPointProbeFrames(
                probedFrames = 62L * 48_000,
                wrapCount = 1,
                requiredWraps = 2,
                trackFrames = (42.0 * 48_000).toLong(),
                sampleRateHz = 48_000,
                fps = 30
            )
        )
        assertNull(
            videoLoopPointProbeFrames(
                probedFrames = 10L * 48_000,
                wrapCount = 2,
                requiredWraps = 2,
                trackFrames = (42.0 * 48_000).toLong(),
                sampleRateHz = 48_000,
                fps = 30
            )
        )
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

    @Test
        fun defaultVideoNameStampsVisualizerAndLocalTime() {
            val calendar = Calendar.getInstance().apply {
                set(2026, Calendar.DECEMBER, 18, 15, 45, 0)
                set(Calendar.MILLISECOND, 0)
    }
        val now = calendar.timeInMillis
        assertEquals("20261218-1545", formatVideoExportTimestamp(now))
        assertEquals(
            "Song-channel_scope-20261218-1545.mp4",
            defaultVideoExportFileName("Song", VisualizationMode.ChannelScope, VideoExportContainer.Mp4, now)
        )
        assertEquals(
            "Song-bars-20261218-1545.webm",
            defaultVideoExportFileName("Song", VisualizationMode.Bars, VideoExportContainer.WebM, now)
        )
        assertEquals(
            "a_b-bars-20261218-1545.mp4",
            defaultVideoExportFileName(" a:b ", VisualizationMode.Bars, VideoExportContainer.Mp4, now)
        )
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
