package com.flopster101.siliconplayer

import com.flopster101.siliconplayer.desktop.buildDesktopAudioExportArguments
import com.flopster101.siliconplayer.export.AudioExportCodec
import com.flopster101.siliconplayer.export.AudioExportContainer
import com.flopster101.siliconplayer.export.AudioExportDialogSource
import com.flopster101.siliconplayer.export.AudioExportEncoder
import com.flopster101.siliconplayer.export.AudioExportFadePlacement
import com.flopster101.siliconplayer.export.AudioExportFfmpegMode
import com.flopster101.siliconplayer.export.AudioExportLoopType
import com.flopster101.siliconplayer.export.AudioExportRenderOptions
import com.flopster101.siliconplayer.export.AudioExportRepeatMode
import com.flopster101.siliconplayer.export.AudioExportUiRequest
import com.flopster101.siliconplayer.export.easyFfmpegOutputArguments
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DesktopAudioExportArgumentsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun mapsUiRequestToIsolatedCliArguments() {
        val input = tempFolder.newFile("song.sid")
        val request = request(input.absolutePath)

        val arguments = buildDesktopAudioExportArguments(request)

        assertEquals("3", arguments.valueAfter("--subtune"))
        assertEquals("2", arguments.valueAfter("--repeatCount"))
        assertEquals("Repeat", arguments.valueAfter("--loopType"))
        assertEquals("loop_point", arguments.valueAfter("--repeatMode"))
        assertEquals("tail", arguments.valueAfter("--fadePlacement"))
        assertEquals("false", arguments.valueAfter("--useGain"))
        assertEquals("false", arguments.valueAfter("--useEffects"))
        assertEquals("Flac", arguments.valueAfter("--container"))
        assertEquals("ffmpeg-custom", arguments.valueAfter("--ffmpeg"))
        assertEquals("-c:a flac", arguments.valueAfter("--ffmpegArgs"))
        assertFalse(arguments.contains("--force"))
    }

    @Test
        fun overwriteRequestPassesForce() {
            val input = tempFolder.newFile("song.sid")

            val arguments = buildDesktopAudioExportArguments(
                request(input.absolutePath).copy(overwriteExisting = true)
            )

            assertTrue(arguments.contains("--force"))
    }

    @Test
    fun mapsFixedLoopDuration() {
        val input = tempFolder.newFile("song.sid")
        val arguments = buildDesktopAudioExportArguments(
            request(input.absolutePath).copy(
                loopType = AudioExportLoopType.Duration,
                repeatCount = 1,
                loopDurationSeconds = 95.5
            )
        )

        assertEquals("Duration", arguments.valueAfter("--loopType"))
        assertEquals("95.5", arguments.valueAfter("--loopDuration"))
    }

    @Test
    fun amrEasyModeForcesSupportedMonoSampleRate() {
        val arguments = easyFfmpegOutputArguments(AudioExportCodec.AmrNb, 12_200)
        assertEquals("1", arguments.valueAfter("-ac"))
        assertEquals("8000", arguments.valueAfter("-ar"))
        assertEquals("12200", arguments.valueAfter("-b:a"))
    }

    @Test
    fun rejectsAndroidEncoderOnDesktop() {
        val input = tempFolder.newFile("song.sid")
        assertThrows(IllegalArgumentException::class.java) {
            buildDesktopAudioExportArguments(
                request(input.absolutePath).copy(encoder = AudioExportEncoder.MediaCodec)
            )
        }
    }

    private fun request(inputPath: String) = AudioExportUiRequest(
        source = AudioExportDialogSource(
            sourceId = inputPath,
            filePath = inputPath,
            title = "Song",
            artist = "Artist",
            decoderName = "Game Music Emu",
            subtuneIndex = 2,
            subtuneCount = 4,
            durationSeconds = 10.0
        ),
        encoder = AudioExportEncoder.ExternalFfmpeg,
        container = AudioExportContainer.Flac,
        codec = AudioExportCodec.Flac,
        bitrateBps = null,
        ffmpegMode = AudioExportFfmpegMode.Advanced,
        ffmpegArguments = "-c:a flac",
        externalBinaryLocation = "ffmpeg-custom",
        destinationLocation = tempFolder.root.resolve("out.flac").absolutePath,
        includeMetadata = true,
        loopType = AudioExportLoopType.Repeat,
        repeatMode = AudioExportRepeatMode.LoopPoint,
        repeatCount = 2,
        loopDurationSeconds = null,
        renderOptions = AudioExportRenderOptions(useActiveGain = false, useActiveEffects = false)
    )

    private fun List<String>.valueAfter(name: String): String = this[indexOf(name) + 1]
}
