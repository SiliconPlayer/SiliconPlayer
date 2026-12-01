package com.flopster101.siliconplayer.desktop

import com.flopster101.siliconplayer.AppPreferenceKeys
import com.flopster101.siliconplayer.DomainStoreDirs
import com.flopster101.siliconplayer.GmeDefaults
import com.flopster101.siliconplayer.NativeBridge
import com.flopster101.siliconplayer.VisualizationChannelScopeAntialiasMethod
import com.flopster101.siliconplayer.VisualizationMode
import com.flopster101.siliconplayer.VisualizationOscTriggerMode
import com.flopster101.siliconplayer.export.AudioExportMetadata
import com.flopster101.siliconplayer.export.VideoExportAudioCodec
import com.flopster101.siliconplayer.export.VideoExportCodec
import com.flopster101.siliconplayer.export.ffmpegMetadataArguments
import com.flopster101.siliconplayer.isVisualizationModeSupported
import com.flopster101.siliconplayer.ui.visualization.OffscreenVisualizationRenderer
import java.io.BufferedOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CancellationException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.system.exitProcess

private const val EXPORT_AUDIO_RATE = 48_000
private const val EXPORT_AUDIO_CHANNELS = 2
private const val DEFAULT_FPS = 30
private const val DEFAULT_WIDTH = 1280
private const val DEFAULT_HEIGHT = 720
private const val DEFAULT_BITRATE = "6M"
private const val PROGRESS_INTERVAL_NS = 200_000_000L

internal data class VideoExportOptions(
    val song: File,
    val output: File,
    val fps: Int = DEFAULT_FPS,
    val width: Int = DEFAULT_WIDTH,
    val height: Int = DEFAULT_HEIGHT,
    val videoBitrate: String = DEFAULT_BITRATE,
    val durationSeconds: Double? = null,
    val visualizationMode: VisualizationMode = VisualizationMode.ChannelScope,
    val channelScopeAntialiasMethod: VisualizationChannelScopeAntialiasMethod =
        VisualizationChannelScopeAntialiasMethod.Fast,
    val channelScopeTriggerMode: VisualizationOscTriggerMode = VisualizationOscTriggerMode.Rising,
    val preferVulkan: Boolean = true,
    val videoCodec: VideoExportCodec = VideoExportCodec.H264,
    val audioCodec: VideoExportAudioCodec = VideoExportAudioCodec.Aac,
    val audioBitrateBps: Int? = 192_000,
    val includeMetadata: Boolean = true,
    val useActiveGain: Boolean = true,
    val useActiveEffects: Boolean = true,
    val ffmpegPath: String? = null,
    val force: Boolean = false
)

internal data class VideoExportProgress(
    val renderedFrames: Long,
    val totalFrames: Long,
    val framesPerSecond: Double,
    val writtenBytes: Long,
    val elapsedSeconds: Double
)

fun main(args: Array<String>) {
    try {
        runVideoExport(parseVideoExportOptions(args))
    } catch (e: IllegalArgumentException) {
        System.err.println("Video export configuration error: ${e.message}")
        exitProcess(2)
    } catch (t: Throwable) {
        System.err.println("Video export failed: ${t.message ?: t.javaClass.simpleName}")
        exitProcess(1)
    }
}

internal fun runVideoExport(
    options: VideoExportOptions,
    onProgress: (VideoExportProgress) -> Unit = {},
    isCancelled: () -> Boolean = { false }
): File {
    require(options.song.isFile) { "Song does not exist or is not a file: ${options.song}" }
    val song = options.song.canonicalFile
    val output = options.output.absoluteFile
    require(song != output.canonicalFile) { "Output path must not overwrite the input song." }
    if (output.exists()) {
        require(output.isFile) { "Output path is not a file: $output" }
        require(options.force) { "Output exists; use --force to replace it: $output" }
    }
    val outputDir = output.parentFile ?: error("Output has no parent directory: $output")
    require((outputDir.isDirectory || outputDir.mkdirs()) && outputDir.isDirectory) {
        "Could not create output directory: $outputDir"
    }
    val ffmpegExecutable = resolveVideoFfmpegExecutable(options)
    val encoders = requireNotNull(probeFfmpegEncoders(ffmpegExecutable)) {
        "Could not query FFmpeg encoders."
    }
    val videoEncoder = resolveVideoEncoder(options.videoCodec, encoders)
    val audioEncoder = resolveVideoAudioEncoder(options.audioCodec, encoders)

    DesktopPaths.install()
    DomainStoreDirs.configDir = DesktopPaths.configDir()
    val prefs = DesktopPreferencesProvider().getPreferences(AppPreferenceKeys.PREFS_NAME)
    val session = DesktopPlaybackSession()
    session.trackOptionsPrefs = prefs
    var frameRenderer: OffscreenVisualizationRenderer? = null
    val audioFile = File.createTempFile("siliconplayer-export-", ".f32le")
    val temporaryOutput = AtomicReference<File?>(null)
    val shutdownHook = Thread({ temporaryOutput.get()?.delete() }, "video-export-cleanup")
    Runtime.getRuntime().addShutdownHook(shutdownHook)
    var completed = false
    try {
        NativeBridge.setOfflineRenderMode(true)
        applyOfflineAudioPreferencesToNative(
            prefs,
            useActiveGain = options.useActiveGain,
            useActiveEffects = options.useActiveEffects
        )
        check(session.loadFile(song, autoStart = false)) { "Could not load song: $song" }
        val decoder = session.decoderName ?: error("Could not identify the selected decoder.")
        check(isVisualizationModeSupported(options.visualizationMode, decoder)) {
            "$decoder does not support ${options.visualizationMode.label} visualization."
        }
        applyOfflineTrackGainToNative(prefs, song.absolutePath, decoder, options.useActiveGain)
        NativeBridge.setRepeatMode(0)

        val trackDurationSeconds = if (session.hasReliableDuration && session.durationSeconds > 0.0) {
            session.durationSeconds
        } else {
            prefs.getInt(
                AppPreferenceKeys.UNKNOWN_TRACK_DURATION_SECONDS,
                GmeDefaults.unknownDurationSeconds
            ).toDouble()
        }
        check(trackDurationSeconds.isFinite() && trackDurationSeconds > 0.0) {
            "Could not determine a positive track duration."
        }
        val durationSeconds = options.durationSeconds?.let { minOf(it, trackDurationSeconds) }
            ?: trackDurationSeconds
        val frameCount = kotlin.math.ceil(durationSeconds * options.fps).toLong()
        check(frameCount in 1..Int.MAX_VALUE.toLong()) { "Track duration is too long to export." }
        val audioFrameCount = (frameCount * EXPORT_AUDIO_RATE + options.fps - 1) / options.fps
        val metadata = if (options.includeMetadata) readDecoderMetadata(session) else null
        println(
            "Exporting ${session.title} (${"%.2f".format(durationSeconds)}s, " +
                "$frameCount frames, $videoEncoder + $audioEncoder)"
        )

        writeAudioPass(audioFile, audioFrameCount)
        check(session.loadFile(song, autoStart = false)) {
            "Could not reopen song for visualization rendering."
        }
        NativeBridge.setRepeatMode(0)
        val temp = File.createTempFile(".siliconplayer-video-", ".part.mp4", outputDir)
        temporaryOutput.set(temp)
        val pixelBytes = options.width * options.height * 4
        val pixels = ByteBuffer.allocateDirect(pixelBytes)
        frameRenderer = DesktopOffscreenVisualizationRendererFactory.create(
            options.visualizationMode, prefs, decoder, options.width, options.height,
            options.channelScopeAntialiasMethod,
            options.channelScopeTriggerMode,
            DesktopArtworkSupport.loadArtworkForFile(song),
            options.preferVulkan
        )
        val ffmpeg = startFfmpeg(
            ffmpegExecutable, options, audioFile, temp, videoEncoder, audioEncoder, metadata
        )
        try {
            val availableFrames = ArrayBlockingQueue<ByteArray>(3)
            repeat(3) { availableFrames.add(ByteArray(pixelBytes)) }
            val queuedFrames = ArrayBlockingQueue<ByteArray>(3)
            val endOfFrames = ByteArray(0)
            val writerFailure = AtomicReference<Throwable?>()
            val writer = Thread({
                try {
                    BufferedOutputStream(ffmpeg.outputStream, 1024 * 1024).use { video ->
                        while (true) {
                            val framePixels = queuedFrames.take()
                            if (framePixels === endOfFrames) break
                            video.write(framePixels)
                            availableFrames.put(framePixels)
                        }
                    }
                } catch (failure: Throwable) {
                    writerFailure.set(failure)
                }
            }, "video-export-ffmpeg-writer").apply {
                isDaemon = true
                start()
            }
            repeat(2) {
                check(frameRenderer!!.renderFrame(pixels, captureOutput = false)) {
                    "Could not prime offscreen frame readback."
                }
            }
            val renderStartNs = System.nanoTime()
            var intervalStartFrame = 0L
            var lastProgressNs = 0L
            var audioNs = 0L
            var renderNs = 0L
            var copyNs = 0L
            var pipeNs = 0L
            for (frame in 0 until frameCount.toInt()) {
                if (isCancelled()) throw CancellationException("Video export cancelled.")
                val audioStart = frame.toLong() * EXPORT_AUDIO_RATE / options.fps
                val audioEnd = (frame + 1L) * EXPORT_AUDIO_RATE / options.fps
                var stageStartNs = System.nanoTime()
                renderAudioDiscarding(audioEnd - audioStart)
                audioNs += System.nanoTime() - stageStartNs
                stageStartNs = System.nanoTime()
                check(
                    frameRenderer!!.renderFrame(pixels)
                ) { "Offscreen rendering failed at frame $frame." }
                renderNs += System.nanoTime() - stageStartNs
                stageStartNs = System.nanoTime()
                val framePixels = takeExportBuffer(availableFrames, writerFailure, ffmpeg)
                pipeNs += System.nanoTime() - stageStartNs
                stageStartNs = System.nanoTime()
                pixels.position(0)
                pixels.get(framePixels)
                copyNs += System.nanoTime() - stageStartNs
                stageStartNs = System.nanoTime()
                queueExportFrame(queuedFrames, framePixels, writerFailure, ffmpeg)
                pipeNs += System.nanoTime() - stageStartNs
                val renderedFrames = frame + 1L
                val now = System.nanoTime()
                if (now - lastProgressNs >= PROGRESS_INTERVAL_NS || renderedFrames == frameCount) {
                    emitVideoProgress(
                        renderedFrames, frameCount, temp, renderStartNs,
                        renderedFrames - intervalStartFrame, audioNs, renderNs, copyNs, pipeNs,
                        onProgress
                    )
                    intervalStartFrame = renderedFrames
                    audioNs = 0L
                    renderNs = 0L
                    copyNs = 0L
                    pipeNs = 0L
                    lastProgressNs = now
                }
            }
            println()
            queueExportFrame(queuedFrames, endOfFrames, writerFailure, ffmpeg)
            writer.join()
            writerFailure.get()?.let {
                throw IllegalStateException("Failed to send rendered frames to ffmpeg.", it)
            }
            check(ffmpeg.waitFor() == 0) { "ffmpeg failed while encoding the video." }
        } finally {
            if (ffmpeg.isAlive) {
                ffmpeg.destroyForcibly()
            }
        }
        moveCompletedExport(temp, output, options.force)
        completed = true
        println("Wrote ${output.absolutePath}")
        return output
    } finally {
        frameRenderer?.close()
        NativeBridge.setOfflineRenderMode(false)
        session.dispose()
        audioFile.delete()
        if (!completed) temporaryOutput.get()?.delete()
        runCatching { Runtime.getRuntime().removeShutdownHook(shutdownHook) }
    }
}

private fun emitVideoProgress(
    renderedFrames: Long,
    totalFrames: Long,
    temp: File,
    renderStartNs: Long,
    intervalFrames: Long,
    audioNs: Long,
    renderNs: Long,
    copyNs: Long,
    pipeNs: Long,
    onProgress: (VideoExportProgress) -> Unit
) {
    val elapsedSeconds = (System.nanoTime() - renderStartNs) / 1_000_000_000.0
    val fps = renderedFrames / elapsedSeconds.coerceAtLeast(0.001)
    val percent = renderedFrames * 100 / totalFrames
    val writtenBytes = temp.length()
    val intervalScale = 1.0 / (1_000_000.0 * intervalFrames.coerceAtLeast(1))
    print(
        "\rRendered $percent% (frames=$renderedFrames/$totalFrames bytes=$writtenBytes " +
            String.format(
                Locale.ROOT,
                "fps=%.1f) | audio %.1f ms, render/readback %.1f ms, copy %.1f ms, FFmpeg queue wait %.1f ms",
                fps,
                audioNs * intervalScale,
                renderNs * intervalScale,
                copyNs * intervalScale,
                pipeNs * intervalScale
            )
    )
    System.out.flush()
    onProgress(
        VideoExportProgress(
            renderedFrames = renderedFrames,
            totalFrames = totalFrames,
            framesPerSecond = fps,
            writtenBytes = writtenBytes,
            elapsedSeconds = elapsedSeconds
        )
    )
}

internal fun resolveVideoFfmpegExecutable(options: VideoExportOptions): String {
    val executable = options.ffmpegPath ?: "ffmpeg"
    require(runCatching { ProcessBuilder(executable, "-version").start().waitFor() == 0 }
        .getOrDefault(false)) {
        if (options.ffmpegPath == null) {
            "System ffmpeg was not found or failed to start."
        } else {
            "FFmpeg is not runnable: ${options.ffmpegPath}"
        }
    }
    return executable
}

internal fun probeFfmpegEncoders(executable: String): Set<String>? = runCatching {
    val process = ProcessBuilder(executable, "-hide_banner", "-encoders")
        .redirectErrorStream(true)
        .start()
    val output = process.inputStream.bufferedReader().use { it.readText() }
    if (!process.waitFor(20, TimeUnit.SECONDS)) {
        process.destroyForcibly()
        return@runCatching null
    }
    if (process.exitValue() != 0) return@runCatching null
    parseFfmpegEncoderNames(output)
}.getOrNull()

internal fun parseFfmpegEncoderNames(output: String): Set<String> =
    output.lineSequence()
        .mapNotNull { line ->
            val match = Regex("^ ([VA])([.A-Z]{5}) +([^ ]+)").find(line) ?: return@mapNotNull null
            val name = match.groupValues[3]
            if (name == "=" || name.startsWith("-")) null else name
        }
        .toSet()

internal fun availableVideoCodecs(encoders: Set<String>): List<VideoExportCodec> =
    VideoExportCodec.entries.filter { codec -> codec.encoderCandidates.any { it in encoders } }

internal fun availableVideoAudioCodecs(encoders: Set<String>): List<VideoExportAudioCodec> =
    VideoExportAudioCodec.entries.filter { codec -> codec.encoderCandidates.any { it in encoders } }

internal fun resolveVideoEncoder(codec: VideoExportCodec, encoders: Set<String>): String =
    requireNotNull(codec.encoderCandidates.firstOrNull { it in encoders }) {
        "FFmpeg has no ${codec.label} encoder (need " +
            codec.encoderCandidates.joinToString(" or ") + ")."
    }

internal fun resolveVideoAudioEncoder(codec: VideoExportAudioCodec, encoders: Set<String>): String =
    requireNotNull(codec.encoderCandidates.firstOrNull { it in encoders }) {
        "FFmpeg has no ${codec.label} audio encoder."
    }

private fun takeExportBuffer(
    availableFrames: ArrayBlockingQueue<ByteArray>,
    writerFailure: AtomicReference<Throwable?>,
    ffmpeg: Process
): ByteArray {
    while (true) {
        writerFailure.get()?.let {
            throw IllegalStateException("Failed to send rendered frames to ffmpeg.", it)
        }
        availableFrames.poll(100, TimeUnit.MILLISECONDS)?.let { return it }
        check(ffmpeg.isAlive) { "ffmpeg exited while rendering video frames." }
    }
}

private fun queueExportFrame(
    queuedFrames: ArrayBlockingQueue<ByteArray>,
    framePixels: ByteArray,
    writerFailure: AtomicReference<Throwable?>,
    ffmpeg: Process
) {
    while (!queuedFrames.offer(framePixels, 100, TimeUnit.MILLISECONDS)) {
        writerFailure.get()?.let {
            throw IllegalStateException("Failed to send rendered frames to ffmpeg.", it)
        }
        check(ffmpeg.isAlive) { "ffmpeg exited while rendering video frames." }
    }
}

private fun writeAudioPass(file: File, frameCount: Long) {
    BufferedOutputStream(file.outputStream(), 1024 * 1024).use { output ->
        var remaining = frameCount
        while (remaining > 0) {
            val frames = minOf(4096L, remaining).toInt()
            val samples = FloatArray(frames * EXPORT_AUDIO_CHANNELS)
            check(NativeBridge.renderOfflineAudioFrames(samples, frames, EXPORT_AUDIO_RATE) >= 0) {
                "Offline audio rendering failed."
            }
            val bytes = ByteBuffer.allocate(samples.size * 4).order(ByteOrder.LITTLE_ENDIAN)
            bytes.asFloatBuffer().put(samples)
            output.write(bytes.array())
            remaining -= frames
        }
    }
}

private fun renderAudioDiscarding(frameCount: Long) {
    var remaining = frameCount
    while (remaining > 0) {
        val frames = minOf(4096L, remaining).toInt()
        check(
            NativeBridge.renderOfflineAudioFrames(
                FloatArray(frames * EXPORT_AUDIO_CHANNELS), frames, EXPORT_AUDIO_RATE
            ) >= 0
        ) { "Offline audio rendering failed." }
        remaining -= frames
    }
}

private fun startFfmpeg(
    executable: String,
    options: VideoExportOptions,
    audioFile: File,
    output: File,
    videoEncoder: String,
    audioEncoder: String,
    metadata: AudioExportMetadata?
): Process {
    output.absoluteFile.parentFile?.mkdirs()
    val command = mutableListOf(
        executable, "-hide_banner", "-loglevel", "warning", "-y",
        "-f", "rawvideo", "-pixel_format", "rgba",
        "-video_size", "${options.width}x${options.height}",
        "-framerate", options.fps.toString(), "-i", "pipe:0",
        "-f", "f32le", "-ar", EXPORT_AUDIO_RATE.toString(),
        "-ac", EXPORT_AUDIO_CHANNELS.toString(), "-i", audioFile.absolutePath,
        "-map", "0:v:0", "-map", "1:a:0",
        "-c:v", videoEncoder
    )
    command += videoEncoderPresetArguments(videoEncoder)
    command += listOf("-b:v", options.videoBitrate, "-pix_fmt", "yuv420p")
    if (videoEncoder == "libx265") {
        command += listOf("-tag:v", "hvc1")
    }
    command += listOf("-c:a", audioEncoder)
    if (options.audioCodec != VideoExportAudioCodec.Flac) {
        val bitrate = options.audioBitrateBps ?: 192_000
        command += listOf("-b:a", "${bitrate / 1000}k")
    }
    if (metadata != null) {
        command += ffmpegMetadataArguments(metadata)
    }
    command += listOf("-shortest", "-movflags", "+faststart", output.absolutePath)
    return ProcessBuilder(command)
        .redirectError(ProcessBuilder.Redirect.INHERIT)
        .start()
}

private fun videoEncoderPresetArguments(encoder: String): List<String> = when (encoder) {
    "libx264", "libx265" -> listOf("-preset", "veryfast")
    "libsvtav1" -> listOf("-preset", "10")
    else -> emptyList()
}

internal fun parseVideoExportOptions(args: Array<String>): VideoExportOptions {
    val values = mutableMapOf<String, String>()
    var force = false
    var index = 0
    while (index < args.size) {
        val argument = args[index]
        require(argument.startsWith("--")) { "Unexpected argument: $argument" }
        val name = argument.removePrefix("--")
        if (name == "force") {
            force = true
            index++
            continue
        }
        require(name in setOf(
            "song", "output", "fps", "width", "height", "bitrate", "duration",
            "visualizer", "antialias", "trigger", "backend",
            "vcodec", "audioCodec", "audioBitrate", "metadata", "useGain", "useEffects", "ffmpeg"
        )) { "Unknown option: --$name" }
        require(index + 1 < args.size) { "Missing value for --$name" }
        require(values.put(name, args[index + 1]) == null) { "Duplicate option: --$name" }
        index += 2
    }
    fun requiredPath(name: String): File {
        return requireNotNull(values[name]) { "Missing --$name <path>." }.let(::expandUserPath)
    }
    fun intValue(name: String): Int? = values[name]?.let { raw ->
        requireNotNull(raw.toIntOrNull()) { "--$name must be an integer." }
    }
    fun booleanValue(name: String): Boolean? = values[name]?.let { raw ->
        require(raw == "true" || raw == "false") { "--$name must be true or false." }
        raw.toBoolean()
    }
    val song = requiredPath("song")
    val output = values["output"]?.let(::expandUserPath)
        ?: File(song.absoluteFile.parentFile, "${song.nameWithoutExtension}.mp4")
    val fps = intValue("fps") ?: DEFAULT_FPS
    val width = intValue("width") ?: DEFAULT_WIDTH
    val height = intValue("height") ?: DEFAULT_HEIGHT
    val bitrate = values["bitrate"] ?: DEFAULT_BITRATE
    val duration = values["duration"]?.let { raw ->
        requireNotNull(raw.toDoubleOrNull()) { "--duration must be a number." }
    }
    val visualizer = values["visualizer"]?.let(VisualizationMode::fromStorage)
        ?: VisualizationMode.ChannelScope
    val antialias = values["antialias"]?.let(VisualizationChannelScopeAntialiasMethod::fromStorage)
        ?: VisualizationChannelScopeAntialiasMethod.Fast
    val trigger = values["trigger"]?.let(VisualizationOscTriggerMode::fromStorage)
        ?: VisualizationOscTriggerMode.Rising
    val backend = values["backend"] ?: "vulkan"
    require(backend in setOf("vulkan", "gl")) { "--backend must be vulkan or gl." }
    val videoCodec = values["vcodec"]?.let { raw ->
        requireNotNull(VideoExportCodec.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }) {
            "--vcodec must be one of ${VideoExportCodec.entries.joinToString(", ") { it.name }}."
        }
    } ?: VideoExportCodec.H264
    val audioCodec = values["audioCodec"]?.let { raw ->
        requireNotNull(VideoExportAudioCodec.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }) {
            "--audioCodec must be one of ${VideoExportAudioCodec.entries.joinToString(", ") { it.name }}."
        }
    } ?: VideoExportAudioCodec.Aac
    val audioBitrate = intValue("audioBitrate")?.also { value ->
        require(value > 0) { "--audioBitrate must be positive bits per second." }
    }
    require(duration == null || (duration.isFinite() && duration > 0.0)) {
        "--duration must be a positive number of seconds."
    }
    require(visualizer != VisualizationMode.Off) { "--visualizer must name a visualization mode." }
    require(fps in 1..120) { "--fps must be between 1 and 120." }
    require(width in 16..7680 && height in 16..4320) { "Invalid output dimensions." }
    require(width % 2 == 0 && height % 2 == 0) { "Output dimensions must be even for yuv420p." }
    require(bitrate.matches(Regex("[1-9][0-9]*[kKmM]?"))) { "Invalid --bitrate value." }
    return VideoExportOptions(
        song = song,
        output = output,
        fps = fps,
        width = width,
        height = height,
        videoBitrate = bitrate,
        durationSeconds = duration,
        visualizationMode = visualizer,
        channelScopeAntialiasMethod = antialias,
        channelScopeTriggerMode = trigger,
        preferVulkan = backend == "vulkan",
        videoCodec = videoCodec,
        audioCodec = audioCodec,
        audioBitrateBps = audioBitrate,
        includeMetadata = booleanValue("metadata") ?: true,
        useActiveGain = booleanValue("useGain") ?: true,
        useActiveEffects = booleanValue("useEffects") ?: true,
        ffmpegPath = values["ffmpeg"]?.let(::expandUserPath)?.absolutePath,
        force = force
    )
}

private fun expandUserPath(path: String): File {
    val home = System.getProperty("user.home")
    return when {
        path == "~" -> File(home)
        path.startsWith("~/") || path.startsWith("~\\") -> File(home, path.substring(2))
        else -> File(path)
    }
}
