package com.flopster101.siliconplayer.desktop

import com.flopster101.siliconplayer.AppPreferenceKeys
import com.flopster101.siliconplayer.DomainStoreDirs
import com.flopster101.siliconplayer.EndFadeCurve
import com.flopster101.siliconplayer.GmeDefaults
import com.flopster101.siliconplayer.NativeBridge
import com.flopster101.siliconplayer.REPEAT_CAP_LOOP_POINT
import com.flopster101.siliconplayer.RepeatMode
import com.flopster101.siliconplayer.VisualizationChannelScopeAntialiasMethod
import com.flopster101.siliconplayer.VisualizationMode
import com.flopster101.siliconplayer.VisualizationOscTriggerMode
import com.flopster101.siliconplayer.export.AudioExportFadePlacement
import com.flopster101.siliconplayer.export.AudioExportLoopType
import com.flopster101.siliconplayer.export.AudioExportMetadata
import com.flopster101.siliconplayer.export.AudioExportRepeatMode
import com.flopster101.siliconplayer.export.MAX_VIDEO_EXPORT_REPEATS
import com.flopster101.siliconplayer.export.VideoExportAudioCodec
import com.flopster101.siliconplayer.export.VideoExportCodec
import com.flopster101.siliconplayer.export.VideoExportContainer
import com.flopster101.siliconplayer.export.VideoExportSchedule
import com.flopster101.siliconplayer.export.VideoExportTiming
import com.flopster101.siliconplayer.export.applyAudioExportFade
import com.flopster101.siliconplayer.export.buildFfmpegVideoArguments
import com.flopster101.siliconplayer.export.probeFfmpegEncoders
import com.flopster101.siliconplayer.export.resolveVideoAudioEncoder
import com.flopster101.siliconplayer.export.resolveVideoEncoder
import com.flopster101.siliconplayer.export.videoExportContainerOf
import com.flopster101.siliconplayer.export.videoExportFadeGain
import com.flopster101.siliconplayer.export.videoExportSchedule
import com.flopster101.siliconplayer.export.videoLoopPointProbeFrames
import com.flopster101.siliconplayer.export.withProbedLoopPoint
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
import kotlin.math.ceil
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
    val timing: VideoExportTiming = VideoExportTiming(),
    val visualizationMode: VisualizationMode = VisualizationMode.ChannelScope,
    val channelScopeAntialiasMethod: VisualizationChannelScopeAntialiasMethod =
        VisualizationChannelScopeAntialiasMethod.Fast,
    val channelScopeTriggerMode: VisualizationOscTriggerMode = VisualizationOscTriggerMode.Rising,
    val preferVulkan: Boolean = true,
    val container: VideoExportContainer = VideoExportContainer.Mp4,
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
        NativeBridge.setRepeatMode(RepeatMode.None.nativeValue)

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
        var schedule = videoExportSchedule(trackDurationSeconds, options.timing, options.fps)
        val loopPointSupported = NativeBridge.getRepeatModeCapabilities() and REPEAT_CAP_LOOP_POINT != 0
        val wantsCountedLoopPasses = options.timing.loopType == AudioExportLoopType.Repeat &&
            (options.timing.repeatCount > 1 || schedule.fadeFrames > 0L) &&
            options.timing.repeatMode == AudioExportRepeatMode.LoopPoint &&
            loopPointSupported
        val wantsDurationLoopPasses = options.timing.loopType == AudioExportLoopType.Duration &&
            options.timing.repeatMode == AudioExportRepeatMode.LoopPoint &&
            loopPointSupported
        var loopPassLimit = options.timing.repeatCount
        if (wantsCountedLoopPasses) {
            NativeBridge.setRepeatMode(RepeatMode.LoopPoint.nativeValue)
            NativeBridge.setOfflineLoopPointRepeatPasses(loopPassLimit)
            val trackFrames = ceil(trackDurationSeconds * EXPORT_AUDIO_RATE).toLong()
            var probedFrames = 0L
            val samples = FloatArray(4096 * EXPORT_AUDIO_CHANNELS)
            while (probedFrames < trackFrames * options.timing.repeatCount) {
                val frames = minOf(
                    4096L,
                    trackFrames * options.timing.repeatCount - probedFrames
                ).toInt()
                val rendered = NativeBridge.renderOfflineAudioFrames(
                    samples, frames, EXPORT_AUDIO_RATE
                )
                check(rendered >= 0) { "Probing loop point failed." }
                if (rendered == 0) break
                probedFrames += rendered
                if (probedFrames >= trackFrames &&
                    NativeBridge.getOfflineLoopPointWrapCount() == 0) break
            }
            val probedVideoFrames = videoLoopPointProbeFrames(
                probedFrames = probedFrames,
                wrapCount = NativeBridge.getOfflineLoopPointWrapCount(),
                requiredWraps = options.timing.repeatCount,
                trackFrames = trackFrames,
                sampleRateHz = EXPORT_AUDIO_RATE,
                fps = options.fps
            )
            if (probedVideoFrames != null) {
                schedule = schedule.withProbedLoopPoint(probedVideoFrames, options.timing)
                if (schedule.fadeFrames > 0L &&
                    options.timing.endFadePlacement == AudioExportFadePlacement.NextLoop) {
                    loopPassLimit = Math.addExact(options.timing.repeatCount, 1)
                }
                check(session.loadFile(song, autoStart = false)) {
                    "Could not reopen song for the probed loop rendering."
                }
                NativeBridge.setRepeatMode(RepeatMode.LoopPoint.nativeValue)
                NativeBridge.setOfflineLoopPointRepeatPasses(loopPassLimit)
            } else {
                NativeBridge.setRepeatMode(RepeatMode.None.nativeValue)
                NativeBridge.setOfflineLoopPointRepeatPasses(0)
                check(session.loadFile(song, autoStart = false)) {
                    "Could not reopen song after the loop probe."
                }
                NativeBridge.setRepeatMode(RepeatMode.None.nativeValue)
            }
        } else if (wantsDurationLoopPasses) {
            NativeBridge.setRepeatMode(RepeatMode.LoopPoint.nativeValue)
            NativeBridge.setOfflineLoopPointRepeatPasses(0)
            schedule = schedule.copy(continuousPlayback = true)
        }
        val probedLoopPoint = schedule.continuousPlayback
        val frameCount = schedule.totalFrames
        check(frameCount in 1..Int.MAX_VALUE.toLong()) { "Track duration is too long to export." }
        val metadata = if (options.includeMetadata) readDecoderMetadata(session) else null
        println(
            "Exporting ${session.title} (${"%.2f".format(frameCount.toDouble() / options.fps)}s, " +
                "$frameCount frames, $videoEncoder + $audioEncoder)"
        )

        fun reloadTrack() {
            check(session.loadFile(song, autoStart = false)) {
                "Could not reopen song for the next repeat."
            }
            if (probedLoopPoint) {
                NativeBridge.setRepeatMode(RepeatMode.LoopPoint.nativeValue)
                NativeBridge.setOfflineLoopPointRepeatPasses(loopPassLimit)
            } else {
                NativeBridge.setRepeatMode(RepeatMode.None.nativeValue)
                NativeBridge.setOfflineLoopPointRepeatPasses(0)
            }
        }
        writeAudioPass(audioFile, options.fps, schedule, options.timing, ::reloadTrack)
        check(session.loadFile(song, autoStart = false)) {
            "Could not reopen song for visualization rendering."
        }
        if (probedLoopPoint) {
            NativeBridge.setRepeatMode(RepeatMode.LoopPoint.nativeValue)
            NativeBridge.setOfflineLoopPointRepeatPasses(loopPassLimit)
        } else {
            NativeBridge.setRepeatMode(RepeatMode.None.nativeValue)
            NativeBridge.setOfflineLoopPointRepeatPasses(0)
        }
        val temp = File.createTempFile(
            ".siliconplayer-video-", ".part.${options.container.extension}", outputDir
        )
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
                if (!schedule.continuousPlayback && frame > 0 &&
                    frame.toLong() % schedule.passFrames == 0L) reloadTrack()
                val audioStart = frame.toLong() * EXPORT_AUDIO_RATE / options.fps
                val audioEnd = (frame + 1L) * EXPORT_AUDIO_RATE / options.fps
                val frameFade = if (options.timing.fadeVideo) {
                    videoExportFadeGain(
                        frameIndex = frame.toLong(),
                        totalFrames = schedule.totalFrames,
                        fadeFrames = schedule.fadeFrames,
                        fadeCurve = options.timing.endFadeCurve
                    )
                } else {
                    1f
                }
                var stageStartNs = System.nanoTime()
                renderAudioDiscarding(audioEnd - audioStart)
                audioNs += System.nanoTime() - stageStartNs
                stageStartNs = System.nanoTime()
                check(
                    frameRenderer!!.renderFrame(pixels, fadeGain = frameFade)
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

private fun writeAudioPass(
    file: File,
    fps: Int,
    schedule: VideoExportSchedule,
    timing: VideoExportTiming,
    reloadTrack: () -> Unit
) {
    val totalFrames = audioFramesForVideoFrames(schedule.totalFrames, fps)
    BufferedOutputStream(file.outputStream(), 1024 * 1024).use { output ->
        val bytes = ByteBuffer.allocate(4096 * EXPORT_AUDIO_CHANNELS * 4)
            .order(ByteOrder.LITTLE_ENDIAN)
        var written = 0L
        var passIndex = 0L
        while (written < totalFrames) {
            val passEnd = if (schedule.continuousPlayback) {
                totalFrames
            } else {
                minOf(
                    totalFrames,
                    audioFramesForVideoFrames((passIndex + 1) * schedule.passFrames, fps)
                )
            }
            if (!schedule.continuousPlayback && passIndex > 0) reloadTrack()
            while (written < passEnd) {
                val frames = minOf(4096L, passEnd - written).toInt()
                val samples = FloatArray(frames * EXPORT_AUDIO_CHANNELS)
                val rendered = NativeBridge.renderOfflineAudioFrames(samples, frames, EXPORT_AUDIO_RATE)
                if (rendered < 0) throw IllegalStateException("Offline audio rendering failed.")
                if (rendered < frames) samples.fill(0f, rendered * EXPORT_AUDIO_CHANNELS, samples.size)
                applyAudioExportFade(
                    samples = samples,
                    frameOffset = written,
                    frameCount = frames,
                    totalFrames = totalFrames,
                    fadeDurationMs = timing.endFadeDurationMs,
                    fadeCurve = timing.endFadeCurve,
                    sampleRateHz = EXPORT_AUDIO_RATE
                )
                bytes.clear()
                bytes.asFloatBuffer().put(samples)
                output.write(bytes.array(), 0, samples.size * 4)
                written += frames
            }
            passIndex += 1
        }
    }
}

// Rounded up so the audio is never shorter than the video; -shortest would
// otherwise clip the last frame.
private fun audioFramesForVideoFrames(videoFrames: Long, fps: Int): Long =
    (videoFrames * EXPORT_AUDIO_RATE + fps - 1) / fps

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
    return ProcessBuilder(
        buildFfmpegVideoArguments(
            executable = executable,
            audioFile = audioFile,
            output = output,
            width = options.width,
            height = options.height,
            fps = options.fps,
            audioSampleRateHz = EXPORT_AUDIO_RATE,
            videoBitrate = options.videoBitrate,
            videoEncoder = videoEncoder,
            audioEncoder = audioEncoder,
            audioCodec = options.audioCodec,
            audioBitrateBps = options.audioBitrateBps,
            metadata = metadata,
            container = options.container
        )
    )
        .redirectError(ProcessBuilder.Redirect.INHERIT)
        .start()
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
            "container", "vcodec", "audioCodec", "audioBitrate", "metadata", "useGain",
            "useEffects", "ffmpeg", "loopType", "repeats", "repeatMode", "loopDuration", "fadeMs", "fadeCurve",
            "fadePlacement", "fadeVideo"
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
    val requestedContainer = values["container"]?.let { raw ->
        requireNotNull(
            VideoExportContainer.entries.firstOrNull { it.label.equals(raw, ignoreCase = true) }
        ) {
            "--container must be one of " +
                VideoExportContainer.entries.joinToString(", ") { it.label } + "."
        }
    }
    val output = values["output"]?.let(::expandUserPath)
        ?: File(
            song.absoluteFile.parentFile,
            "${song.nameWithoutExtension}." +
                (requestedContainer ?: VideoExportContainer.Mp4).extension
        )
    val container = requestedContainer
        ?: videoExportContainerOf(output.name)
        ?: VideoExportContainer.Mp4
    require(container.extension == output.extension.lowercase(Locale.ROOT)) {
        "--output must end with .${container.extension} for ${container.label}."
    }
    val fps = intValue("fps") ?: DEFAULT_FPS
    val width = intValue("width") ?: DEFAULT_WIDTH
    val height = intValue("height") ?: DEFAULT_HEIGHT
    val bitrate = values["bitrate"] ?: DEFAULT_BITRATE
    val duration = values["duration"]?.let { raw ->
        requireNotNull(raw.toDoubleOrNull()) { "--duration must be a number." }
    }
    val loopType = values["loopType"]?.let { raw ->
        requireNotNull(AudioExportLoopType.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }) {
            "--loopType must be one of ${AudioExportLoopType.entries.joinToString(", ") { it.name }}."
        }
    } ?: AudioExportLoopType.Duration
    val repeats = intValue("repeats") ?: 1
    val repeatMode = values["repeatMode"]?.let { raw ->
        requireNotNull(AudioExportRepeatMode.entries.firstOrNull { it.storageValue == raw }) {
            "--repeatMode must be track or loop_point."
        }
    } ?: AudioExportRepeatMode.LoopPoint
    val loopDuration = values["loopDuration"]?.let { raw ->
        requireNotNull(raw.toDoubleOrNull()) { "--loopDuration must be a number." }
    }
    val fadeMs = intValue("fadeMs") ?: 0
    val fadeCurve = values["fadeCurve"]?.let { raw ->
        requireNotNull(EndFadeCurve.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }) {
            "--fadeCurve must be one of ${EndFadeCurve.entries.joinToString(", ") { it.name }}."
        }
    } ?: EndFadeCurve.EaseOut
    val fadePlacement = values["fadePlacement"]?.let { raw ->
        requireNotNull(AudioExportFadePlacement.entries.firstOrNull {
            it.name.equals(raw, ignoreCase = true)
        }) {
            "--fadePlacement must be one of " +
                AudioExportFadePlacement.entries.joinToString(", ") { it.name } + "."
        }
    } ?: AudioExportFadePlacement.Tail
    val fadeVideo = booleanValue("fadeVideo") ?: true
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
    require(container.supports(videoCodec)) {
        "${container.label} cannot carry ${videoCodec.label}."
    }
    require(audioCodec in container.audioCodecs) {
        "${container.label} cannot carry ${audioCodec.label} audio."
    }
    require(visualizer != VisualizationMode.Off) { "--visualizer must name a visualization mode." }
    require(repeats in 1..MAX_VIDEO_EXPORT_REPEATS) {
        "--repeats must be between 1 and $MAX_VIDEO_EXPORT_REPEATS."
    }
    require(loopDuration == null || (loopDuration.isFinite() && loopDuration > 0.0)) {
        "--loopDuration must be a positive number of seconds."
    }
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
        timing = VideoExportTiming(
            loopType = loopType,
            repeatCount = repeats,
            repeatMode = repeatMode,
            loopDurationSeconds = loopDuration,
            durationCapSeconds = duration,
            endFadeDurationMs = fadeMs,
            endFadeCurve = fadeCurve,
            endFadePlacement = fadePlacement,
            fadeVideo = fadeVideo
        ),
        visualizationMode = visualizer,
        channelScopeAntialiasMethod = antialias,
        channelScopeTriggerMode = trigger,
        preferVulkan = backend == "vulkan",
        container = container,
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
