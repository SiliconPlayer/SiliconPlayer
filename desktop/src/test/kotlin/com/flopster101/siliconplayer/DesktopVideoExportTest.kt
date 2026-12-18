package com.flopster101.siliconplayer

import com.flopster101.siliconplayer.desktop.buildDesktopVideoExportArguments
import com.flopster101.siliconplayer.desktop.parseVideoExportOptions
import com.flopster101.siliconplayer.export.AudioExportDialogSource
import com.flopster101.siliconplayer.export.AudioExportEncoder
import com.flopster101.siliconplayer.export.AudioExportRepeatMode
import com.flopster101.siliconplayer.export.VideoExportAudioCodec
import com.flopster101.siliconplayer.export.VideoExportCodec
import com.flopster101.siliconplayer.export.VideoExportContainer
import com.flopster101.siliconplayer.export.VideoExportSettingsSource
import com.flopster101.siliconplayer.export.VideoExportTiming
import com.flopster101.siliconplayer.export.VideoExportUiRequest
import com.flopster101.siliconplayer.export.availableVideoAudioCodecs
import com.flopster101.siliconplayer.export.availableVideoCodecs
import com.flopster101.siliconplayer.export.parseFfmpegEncoderNames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DesktopVideoExportTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun mapsCustomSettingsToCliArguments() {
        val input = tempFolder.newFile("song.sid")

        val arguments = buildDesktopVideoExportArguments(request(input.absolutePath))

        assertEquals(input.absolutePath, arguments.valueAfter("--song"))
        assertEquals("Hevc", arguments.valueAfter("--vcodec"))
        assertEquals("60", arguments.valueAfter("--fps"))
        assertEquals("1920", arguments.valueAfter("--width"))
        assertEquals("1080", arguments.valueAfter("--height"))
        assertEquals("12M", arguments.valueAfter("--bitrate"))
        assertEquals("channel_scope", arguments.valueAfter("--visualizer"))
        assertEquals("gl", arguments.valueAfter("--backend"))
        assertEquals("msaa", arguments.valueAfter("--antialias"))
        assertEquals("falling", arguments.valueAfter("--trigger"))
        assertEquals("Opus", arguments.valueAfter("--audioCodec"))
        assertEquals("256000", arguments.valueAfter("--audioBitrate"))
        assertEquals("false", arguments.valueAfter("--metadata"))
        assertEquals("false", arguments.valueAfter("--useGain"))
        assertEquals("false", arguments.valueAfter("--useEffects"))
        assertEquals("15.5", arguments.valueAfter("--duration"))
        assertEquals("loop_point", arguments.valueAfter("--repeatMode"))
        assertEquals("ffmpeg-custom", arguments.valueAfter("--ffmpeg"))
        assertFalse(arguments.contains("--force"))
    }

    @Test
        fun overwriteRequestPassesForce() {
            val input = tempFolder.newFile("song.sid")

            val arguments = buildDesktopVideoExportArguments(
                request(input.absolutePath).copy(overwriteExisting = true)
            )

            assertTrue(arguments.contains("--force"))
    }

    @Test
    fun appSettingsOmitsVisualizationOverrides() {
        val input = tempFolder.newFile("song.sid")

        val arguments = buildDesktopVideoExportArguments(
            request(input.absolutePath).copy(
                settingsSource = VideoExportSettingsSource.AppSettings,
                encoder = AudioExportEncoder.SystemFfmpeg,
                externalBinaryLocation = null
            )
        )

        assertFalse(arguments.contains("--backend"))
        assertFalse(arguments.contains("--antialias"))
        assertFalse(arguments.contains("--trigger"))
        assertFalse(arguments.contains("--ffmpeg"))
    }

    @Test
    fun rejectsAndroidEncoderAndMissingInput() {
        assertThrows(IllegalArgumentException::class.java) {
            buildDesktopVideoExportArguments(
                request(tempFolder.newFile("song.sid").absolutePath)
                    .copy(encoder = AudioExportEncoder.MediaCodec)
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            buildDesktopVideoExportArguments(
                request(tempFolder.root.resolve("missing.sid").absolutePath)
            )
        }
    }

    @Test
    fun parsesCliOptionsWithDefaults() {
        val input = tempFolder.newFile("song.sid")

        val defaults = parseVideoExportOptions(
            arrayOf("--song", input.absolutePath, "--output", "/tmp/out.mp4")
        )
        assertEquals(30, defaults.fps)
        assertEquals(1280, defaults.width)
        assertEquals(720, defaults.height)
        assertEquals("6M", defaults.videoBitrate)
        assertEquals(VisualizationMode.ChannelScope, defaults.visualizationMode)
        assertEquals(AudioExportRepeatMode.LoopPoint, defaults.timing.repeatMode)

        val trackRepeated = parseVideoExportOptions(
            arrayOf(
                "--song", input.absolutePath,
                "--output", "/tmp/out.mp4",
                "--loopType", "Repeat",
                "--repeats", "3",
                "--repeatMode", "track"
            )
        )
        assertEquals(AudioExportRepeatMode.Track, trackRepeated.timing.repeatMode)
        assertEquals(3, trackRepeated.timing.repeatCount)
        assertTrue(defaults.preferVulkan)
        assertEquals(VideoExportCodec.H264, defaults.videoCodec)
        assertEquals(VideoExportAudioCodec.Aac, defaults.audioCodec)
        assertTrue(defaults.includeMetadata)
        assertFalse(defaults.force)

        val explicit = parseVideoExportOptions(
            arrayOf(
                "--song", input.absolutePath,
                "--container", "mkv",
                "--vcodec", "av1",
                "--audioCodec", "flac",
                "--backend", "gl",
                "--metadata", "false",
                "--force"
            )
        )
        assertEquals(VideoExportContainer.Mkv, explicit.container)
        assertEquals(VideoExportCodec.Av1, explicit.videoCodec)
        assertEquals(VideoExportAudioCodec.Flac, explicit.audioCodec)
        assertFalse(explicit.preferVulkan)
        assertFalse(explicit.includeMetadata)
        assertTrue(explicit.force)
        assertNull(explicit.timing.durationCapSeconds)
    }

    @Test
    fun rejectsInvalidCliOptions() {
        val input = tempFolder.newFile("song.sid").absolutePath
        assertThrows(IllegalArgumentException::class.java) {
            parseVideoExportOptions(arrayOf("--song", input, "--width", "1921"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            parseVideoExportOptions(arrayOf("--song", input, "--backend", "metal"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            parseVideoExportOptions(arrayOf("--song", input, "--bitrate", "fast"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            parseVideoExportOptions(arrayOf("--song", input, "--vcodec", "mpeg2"))
        }
    }

    @Test
    fun filtersCodecsByFfmpegEncoders() {
        val listing = """
            Encoders:
             V..... = Video
             A..... = Audio
             ------
             V....D libx264              libx264 H.264 / AVC (codec h264)
             A....D aac                  AAC (Advanced Audio Coding)
             A....D flac                 FLAC (Free Lossless Audio Codec)
        """.trimIndent()

        val encoders = parseFfmpegEncoderNames(listing)

        assertEquals(setOf("libx264", "aac", "flac"), encoders)
        assertEquals(listOf(VideoExportCodec.H264), availableVideoCodecs(encoders))
        assertEquals(
            listOf(VideoExportAudioCodec.Aac, VideoExportAudioCodec.Flac),
            availableVideoAudioCodecs(encoders)
        )
    }

    private fun request(inputPath: String) = VideoExportUiRequest(
        source = AudioExportDialogSource(
            sourceId = inputPath,
            filePath = inputPath,
            title = "Song",
            artist = "Artist",
            decoderName = "Game Music Emu",
            subtuneIndex = 0,
            subtuneCount = 1,
            durationSeconds = 30.0
        ),
        encoder = AudioExportEncoder.ExternalFfmpeg,
        externalBinaryLocation = "ffmpeg-custom",
        destinationLocation = tempFolder.root.resolve("out.mp4").absolutePath,
        container = VideoExportContainer.Mp4,
        videoCodec = VideoExportCodec.Hevc,
        fps = 60,
        width = 1920,
        height = 1080,
        videoBitrate = "12M",
        visualizer = VisualizationMode.ChannelScope,
        settingsSource = VideoExportSettingsSource.Custom,
        preferVulkan = false,
        channelScopeAntialiasMethod = VisualizationChannelScopeAntialiasMethod.Msaa,
        channelScopeTriggerMode = VisualizationOscTriggerMode.Falling,
        timing = VideoExportTiming(durationCapSeconds = 15.5),
        audioCodec = VideoExportAudioCodec.Opus,
        audioBitrateBps = 256_000,
        includeMetadata = false,
        useActiveGain = false,
        useActiveEffects = false
    )

    private fun List<String>.valueAfter(name: String): String = this[indexOf(name) + 1]
}
