package com.flopster101.siliconplayer.export

import com.flopster101.siliconplayer.VisualizationMode
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AndroidMediaCodecAacWriterTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun convertFloatsToPcm16Le_clampsScalesAndWritesLittleEndian() {
        val samples = floatArrayOf(-2.0f, -1.0f, -0.5f, 0.0f, 0.5f, 1.0f, 2.0f)
        val buffer = pcmBuffer(samples.size * 2)

        writeFloatsToPcm16Le(buffer, samples, 0, samples.size)

        assertArrayEquals(
            byteArrayOf(
                0, -128,
                0, -128,
                0, -64,
                0, 0,
                0, 64,
                -1, 127,
                -1, 127
            ),
            buffer.array()
        )
    }

    @Test
    fun defaultMusicFileNameDoesNotOverwriteExistingFile() {
        val directory = tempFolder.newFolder("Music")
        val existing = directory.resolve("Song.m4a")
        existing.writeBytes(byteArrayOf(1))

        val result = uniqueAndroidExportFile(directory, "Song.m4a")

        assertEquals("Song (2).m4a", result.name)
        assertEquals(1, existing.readBytes().size)
    }

    @Test
        fun outputNamePrefersPromptRenameOverSuggestedName() {
            val source = AudioExportDialogSource(
                sourceId = null,
                filePath = null,
                title = "Song",
                artist = "",
                decoderName = null,
                subtuneIndex = 0,
                subtuneCount = 1,
                durationSeconds = 10.0
            )
            val audio = AudioExportUiRequest(
                source = source,
                encoder = AudioExportEncoder.MediaCodec,
                container = AudioExportContainer.M4a,
                codec = AudioExportCodec.Aac,
                bitrateBps = 256_000,
                ffmpegMode = AudioExportFfmpegMode.Easy,
                ffmpegArguments = "",
                externalBinaryLocation = null,
                destinationLocation = "siliconplayer-music",
                destinationName = "Song (2).m4a",
                includeMetadata = true,
                loopType = AudioExportLoopType.Repeat,
                repeatMode = AudioExportRepeatMode.LoopPoint,
                repeatCount = 1,
                loopDurationSeconds = null,
                renderOptions = AudioExportRenderOptions()
            )
            assertEquals("Song (2).m4a", androidExportOutputName(audio))

            val video = VideoExportUiRequest(
                source = source,
                encoder = AudioExportEncoder.MediaCodec,
                externalBinaryLocation = null,
                destinationLocation = "siliconplayer-movies",
                container = VideoExportContainer.Mp4,
                videoCodec = VideoExportCodec.H264,
                fps = 30,
                width = 1920,
                height = 1080,
                videoBitrate = "12M",
                visualizer = VisualizationMode.ChannelScope,
                settingsSource = VideoExportSettingsSource.AppSettings,
                preferVulkan = true,
                channelScopeAntialiasMethod = null,
                channelScopeTriggerMode = null,
                timing = VideoExportTiming(),
                audioCodec = VideoExportAudioCodec.Aac,
                audioBitrateBps = 192_000,
                includeMetadata = true,
                useActiveGain = true,
                useActiveEffects = true
            )
            assertTrue(androidExportOutputName(video).matches(Regex("Song-channel_scope-[0-9]{8}-[0-9]{4}\\.mp4")))
    }

    @Test
    fun amrNbConversionDownmixesStereoToMono() {
        val samples = floatArrayOf(-1.0f, 1.0f, 0.5f, 0.5f, -0.5f, 0.0f)
        val buffer = pcmBuffer(6)

        writeFloatStereoToMonoPcm16Le(buffer, samples, 0, 3)

        assertArrayEquals(byteArrayOf(0, 0, 0, 64, 0, -32), buffer.array())
    }

    private fun pcmBuffer(size: Int): ByteBuffer =
        ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
}
