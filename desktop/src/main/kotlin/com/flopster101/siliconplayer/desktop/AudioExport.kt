package com.flopster101.siliconplayer.desktop

import com.flopster101.siliconplayer.AppPreferenceKeys
import com.flopster101.siliconplayer.DomainStoreDirs
import com.flopster101.siliconplayer.EndFadeCurve
import com.flopster101.siliconplayer.GmeDefaults
import com.flopster101.siliconplayer.NativeBridge
import com.flopster101.siliconplayer.REPEAT_CAP_LOOP_POINT
import com.flopster101.siliconplayer.RepeatMode
import com.flopster101.siliconplayer.applyStoredPluginConfigurationsToNative
import com.flopster101.siliconplayer.export.AudioExportFadePlacement
import com.flopster101.siliconplayer.export.AudioExportCodec
import com.flopster101.siliconplayer.export.AudioExportContainer
import com.flopster101.siliconplayer.export.AudioExportEncoder
import com.flopster101.siliconplayer.export.AudioExportLoopType
import com.flopster101.siliconplayer.export.AudioExportMetadata
import com.flopster101.siliconplayer.export.AudioExportProgress
import com.flopster101.siliconplayer.export.AudioExportRenderOptions
import com.flopster101.siliconplayer.export.AudioExportRepeatMode
import com.flopster101.siliconplayer.export.AudioExportSampleFormat
import com.flopster101.siliconplayer.export.AudioExportWriter
import com.flopster101.siliconplayer.export.FfmpegExportWriter
import com.flopster101.siliconplayer.export.applyAudioExportFade
import com.flopster101.siliconplayer.export.audioExportFadeFrames
import com.flopster101.siliconplayer.export.defaultAudioExportBitrate
import com.flopster101.siliconplayer.export.easyFfmpegOutputArguments
import com.flopster101.siliconplayer.export.impliedCodec
import com.flopster101.siliconplayer.export.impliedContainer
import com.flopster101.siliconplayer.export.ffmpegMetadataArguments
import com.flopster101.siliconplayer.export.parseFfmpegArgumentList
import com.flopster101.siliconplayer.export.supportedAudioExportContainers
import com.flopster101.siliconplayer.pushStoredCoreOptionsToNative
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.ceil
import kotlin.system.exitProcess

private const val EXPORT_CHANNELS = 2
private const val EXPORT_CHUNK_FRAMES = 256
private const val PROGRESS_INTERVAL_NS = 200_000_000L

internal data class AudioExportOptions(
    val input: File,
    val output: File,
    val subtuneIndex: Int?,
    val repeatCount: Int = 1,
    val loopType: AudioExportLoopType = AudioExportLoopType.Repeat,
    val repeatMode: AudioExportRepeatMode = AudioExportRepeatMode.LoopPoint,
    val loopDurationSeconds: Double? = null,
    val renderOptions: AudioExportRenderOptions,
    val ffmpegPath: File?,
    val ffmpegArguments: List<String>,
    val force: Boolean,
    val container: AudioExportContainer? = null,
    val codec: AudioExportCodec? = null,
    val bitrateBps: Int? = null,
    val metadata: AudioExportMetadata? = null
)

internal data class AudioExportResult(
    val output: File,
    val frameCount: Long,
    val elapsedSeconds: Double
)

fun main(args: Array<String>) {
    if (args.isEmpty() || args.any { it == "--help" || it == "-h" }) {
        printAudioExportHelp()
        if (args.isEmpty()) exitProcess(2) else return
    }
    try {
        val options = parseAudioExportOptions(args)
        val progressStartNs = System.nanoTime()
        val result = runAudioExport(options) { progress ->
            printAudioExportProgress(progress, options.renderOptions, System.nanoTime() - progressStartNs)
        }
        println(
            "Wrote ${result.output.absolutePath} " +
                "(${formatSeconds(result.frameCount.toDouble() / options.renderOptions.sampleRateHz)}, " +
                "${result.output.length()} bytes, ${formatSeconds(result.elapsedSeconds)} elapsed)"
        )
    } catch (e: IllegalArgumentException) {
        System.err.println("Audio export configuration error: ${e.message}")
        exitProcess(2)
    } catch (t: Throwable) {
        System.err.println("Audio export failed: ${t.message ?: t.javaClass.simpleName}")
        exitProcess(1)
    }
}

internal fun runAudioExport(
    options: AudioExportOptions,
    onProgress: (AudioExportProgress) -> Unit = {}
): AudioExportResult {
    require(options.input.isFile) { "Input does not exist or is not a file: ${options.input}" }
    val input = options.input.canonicalFile
    val output = options.output.absoluteFile
    require(input != output.canonicalFile) { "Output path must not overwrite the input file." }
    if (output.exists()) {
        require(output.isFile) { "Output path is not a file: $output" }
        require(options.force) { "Output exists; use --force to replace it: $output" }
    }
    val outputDir = output.parentFile ?: error("Output has no parent directory: $output")
    require((outputDir.isDirectory || outputDir.mkdirs()) && outputDir.isDirectory) {
        "Could not create output directory: $outputDir"
    }
    val ffmpegExecutable = resolveFfmpegExecutable(options, output)
    val effectiveCodec = options.codec ?: options.container?.impliedCodec()
    val effectiveContainer = options.container ?: effectiveCodec?.impliedContainer()
    if (effectiveContainer != null) {
        require(output.extension.equals(effectiveContainer.extension, ignoreCase = true)) {
            "Output extension .${output.extension} does not match ${effectiveContainer.label}; expected .${effectiveContainer.extension}."
        }
    }
    val effectiveArguments = if (options.ffmpegArguments.isEmpty() && effectiveCodec != null) {
        easyFfmpegOutputArguments(
            effectiveCodec,
            options.bitrateBps ?: defaultAudioExportBitrate(effectiveCodec)
        )
    } else {
        options.ffmpegArguments
    }

    DesktopPaths.install()
    DomainStoreDirs.configDir = DesktopPaths.configDir()
    val prefs = DesktopPreferencesProvider().getPreferences(AppPreferenceKeys.PREFS_NAME)
    require(options.repeatCount > 0) { "Repeat count must be positive." }
    val session = DesktopPlaybackSession().apply {
        trackOptionsPrefs = prefs
        persistLoadCrashGuard = false
    }
    val temporaryFile = AtomicReference<File?>(null)
    val shutdownHook = Thread({ temporaryFile.get()?.delete() }, "audio-export-cleanup")
    Runtime.getRuntime().addShutdownHook(shutdownHook)
    var completed = false
    val startNs = System.nanoTime()
    try {
        NativeBridge.setOfflineRenderMode(true)
        applyStoredPluginConfigurationsToNative(prefs)
        pushStoredCoreOptionsToNative(prefs)
        pushStoredDesktopCorePreferencesToNative(prefs)
        applyOfflineAudioPreferencesToNative(
            prefs,
            useActiveGain = options.renderOptions.useActiveGain,
            useActiveEffects = options.renderOptions.useActiveEffects
        )
        val fadeExtensionFrames = if (options.renderOptions.endFadePlacement == AudioExportFadePlacement.NextLoop) {
            audioExportFadeFrames(
                options.renderOptions.endFadeDurationMs ?: 0,
                options.renderOptions.sampleRateHz
            )
        } else {
            0L
        }
        var loopPassLimit = options.repeatCount
        fun applyRepeatMode(loopPoint: Boolean, counted: Boolean) {
            NativeBridge.setRepeatMode(
                if (loopPoint) RepeatMode.LoopPoint.nativeValue else RepeatMode.None.nativeValue
            )
            NativeBridge.setOfflineLoopPointRepeatPasses(if (loopPoint && counted) loopPassLimit else 0)
        }
        fun loadPass(loopPoint: Boolean = false, counted: Boolean = false): String {
            session.audioExportOptions = options.renderOptions.copy(endFadeDurationMs = 0)
            check(session.loadFile(input, autoStart = false, initialSubtuneIndex = options.subtuneIndex)) {
                "Could not load input: $input"
            }
            if (options.subtuneIndex != null) {
                check(session.subtuneIndex == options.subtuneIndex) {
                    "Subtune ${options.subtuneIndex + 1} is not available; input has ${session.subtuneCount} subtunes."
                }
            }
            val decoder = session.decoderName ?: error("Could not identify the selected decoder.")
            applyOfflineTrackGainToNative(
                prefs,
                input.absolutePath,
                decoder,
                useActiveGain = options.renderOptions.useActiveGain
            )
            applyRepeatMode(loopPoint, counted)
            return decoder
        }
        val decoderName = loadPass()
        val metadata = readDecoderMetadata(session).let { decoderMetadata ->
            options.metadata?.let { override ->
                AudioExportMetadata(
                    title = override.title ?: decoderMetadata.title,
                    artist = override.artist ?: decoderMetadata.artist,
                    album = override.album ?: decoderMetadata.album,
                    composer = override.composer ?: decoderMetadata.composer,
                    genre = override.genre ?: decoderMetadata.genre,
                    date = override.date ?: decoderMetadata.date,
                    copyright = override.copyright ?: decoderMetadata.copyright,
                    comment = override.comment ?: decoderMetadata.comment
                )
            } ?: decoderMetadata
        }

        val unknownDurationSeconds = options.renderOptions.unknownDurationSeconds
            ?: prefs.getInt(AppPreferenceKeys.UNKNOWN_TRACK_DURATION_SECONDS, GmeDefaults.unknownDurationSeconds)
        val entryDurationSeconds = if (session.hasReliableDuration && session.durationSeconds > 0.0) {
            session.durationSeconds
        } else {
            unknownDurationSeconds.toDouble()
        }
        val durationSeconds = options.renderOptions.durationCapSeconds?.let { cap ->
            minOf(cap, entryDurationSeconds)
        } ?: entryDurationSeconds
        check(durationSeconds.isFinite() && durationSeconds > 0.0) {
            "Could not determine a positive track duration."
        }
        val rawFrameCount = ceil(durationSeconds * options.renderOptions.sampleRateHz)
        check(rawFrameCount <= Long.MAX_VALUE.toDouble()) { "Track is too long to export." }
        val framesPerPass = rawFrameCount.toLong()
        check(framesPerPass > 0L) { "Track is too short to export." }
        check(framesPerPass <= Long.MAX_VALUE / options.repeatCount) { "Track is too long to export." }
        val wholeTrackFrames = framesPerPass * options.repeatCount
        val loopPointSupported = NativeBridge.getRepeatModeCapabilities() and REPEAT_CAP_LOOP_POINT != 0
        var useLoopPoint = false
        var continueSession = false
        var totalFrames = Math.addExact(wholeTrackFrames, fadeExtensionFrames)
        if (options.loopType == AudioExportLoopType.Duration) {
            val duration = requireNotNull(options.loopDurationSeconds) { "Loop duration is required." }
            val rawFrames = ceil(duration * options.renderOptions.sampleRateHz)
            check(rawFrames > 0.0 && rawFrames <= Long.MAX_VALUE.toDouble()) { "Invalid loop duration." }
            totalFrames = Math.addExact(rawFrames.toLong(), fadeExtensionFrames)
            if (loopPointSupported && options.repeatMode == AudioExportRepeatMode.LoopPoint) {
                useLoopPoint = true
                applyRepeatMode(loopPoint = true, counted = false)
            }
        } else if ((options.repeatCount > 1 || fadeExtensionFrames > 0L) && loopPointSupported &&
            options.repeatMode == AudioExportRepeatMode.LoopPoint) {
            applyRepeatMode(loopPoint = true, counted = true)
            var probedFrames = 0L
            val samples = FloatArray(EXPORT_CHUNK_FRAMES * EXPORT_CHANNELS)
            while (probedFrames < wholeTrackFrames) {
                if (Thread.currentThread().isInterrupted) throw CancellationException("Audio export cancelled.")
                val frames = minOf(EXPORT_CHUNK_FRAMES.toLong(), wholeTrackFrames - probedFrames).toInt()
                val rendered = NativeBridge.renderOfflineAudioFrames(
                    samples,
                    frames,
                    options.renderOptions.sampleRateHz
                )
                check(rendered >= 0) { "Offline audio rendering failed." }
                if (rendered == 0) break
                probedFrames += rendered
                if (probedFrames >= framesPerPass && NativeBridge.getOfflineLoopPointWrapCount() == 0) break
            }
            if (probedFrames >= framesPerPass && NativeBridge.getOfflineLoopPointWrapCount() >= options.repeatCount) {
                useLoopPoint = true
                totalFrames = Math.addExact(probedFrames, fadeExtensionFrames)
                if (fadeExtensionFrames > 0L) loopPassLimit = Math.addExact(options.repeatCount, 1)
            } else if (probedFrames >= wholeTrackFrames) {
                // No loop point was reported inside the planned length, so keep the
                // running session and let the fade cover the extension instead of
                // restarting the track at the end of the planned audio.
                continueSession = true
                totalFrames = Math.addExact(probedFrames, fadeExtensionFrames)
            }
            if (!continueSession) loadPass(loopPoint = useLoopPoint, counted = useLoopPoint)
        }
        if (ffmpegExecutable == null) {
            val bytesPerFrame = EXPORT_CHANNELS * options.renderOptions.sampleFormat.bytesPerSample
            require(totalFrames <= (0xffffffffL - 64L) / bytesPerFrame) {
                "Output exceeds the standard WAV size limit; use a shorter duration."
            }
        }
        val encoderLabel = if (ffmpegExecutable == null) {
            options.renderOptions.sampleFormat.storageValue
        } else {
            "FFmpeg ${output.extension.ifBlank { "unknown" }}"
        }
        println(
            "Exporting ${session.title} with $decoderName " +
                "(${formatSeconds(durationSeconds)}, ${options.renderOptions.sampleRateHz} Hz, " +
                "$encoderLabel, stereo)"
        )

        val tempSuffix = if (ffmpegExecutable == null) ".part" else ".part.${output.extension}"
        val temp = File.createTempFile(".siliconplayer-audio-", tempSuffix, outputDir)
        temporaryFile.set(temp)
        val exportWriter = if (ffmpegExecutable == null) {
            WavExportWriter(
                temp,
                options.renderOptions.sampleRateHz,
                options.renderOptions.sampleFormat,
                metadata
            )
        } else {
            FfmpegExportWriter(
                file = temp,
                sampleRateHz = options.renderOptions.sampleRateHz,
                executable = ffmpegExecutable,
                arguments = ffmpegOutputArguments(options.copy(ffmpegArguments = effectiveArguments), output, metadata)
            )
        }
        exportWriter.use { writer ->
            var remaining = totalFrames
            var framesLeftInPass = framesPerPass
            var lastProgressNs = 0L
            while (remaining > 0L) {
                if (Thread.currentThread().isInterrupted) throw CancellationException("Audio export cancelled.")
                val frames = minOf(
                    EXPORT_CHUNK_FRAMES.toLong(),
                    remaining,
                    if (useLoopPoint || continueSession) remaining else framesLeftInPass
                ).toInt()
                val samples = FloatArray(frames * EXPORT_CHANNELS)
                var rendered = NativeBridge.renderOfflineAudioFrames(
                    samples,
                    frames,
                    options.renderOptions.sampleRateHz
                )
                if (rendered == 0 && useLoopPoint && options.loopType == AudioExportLoopType.Duration) {
                    useLoopPoint = false
                    loadPass()
                    framesLeftInPass = framesPerPass
                    rendered = NativeBridge.renderOfflineAudioFrames(
                        samples,
                        frames,
                        options.renderOptions.sampleRateHz
                    )
                }
                if (rendered == 0 && (continueSession || framesLeftInPass <= options.renderOptions.sampleRateHz)) {
                    // The decoder ended before the planned frame count (duration
                    // metadata overshoots the decoded tail); pad with silence.
                    samples.fill(0f, 0, frames * EXPORT_CHANNELS)
                    rendered = frames
                }
                check(rendered > 0) {
                    "Offline audio rendering produced no frames at ${totalFrames - remaining}."
                }
                applyAudioExportFade(
                    samples = samples,
                    frameOffset = totalFrames - remaining,
                    frameCount = rendered,
                    totalFrames = totalFrames,
                    fadeDurationMs = options.renderOptions.endFadeDurationMs ?: 0,
                    fadeCurve = options.renderOptions.endFadeCurve ?: EndFadeCurve.Linear,
                    sampleRateHz = options.renderOptions.sampleRateHz
                )
                writer.write(samples, rendered)
                remaining -= rendered
                framesLeftInPass -= rendered
                if (!useLoopPoint && !continueSession && framesLeftInPass == 0L && remaining > 0L) {
                    loadPass()
                    framesLeftInPass = framesPerPass
                }
                val now = System.nanoTime()
                if (now - lastProgressNs >= PROGRESS_INTERVAL_NS || remaining == 0L) {
                    onProgress(
                        AudioExportProgress(
                            renderedFrames = totalFrames - remaining,
                            totalFrames = totalFrames,
                            sampleRateHz = options.renderOptions.sampleRateHz,
                            elapsedSeconds = (System.nanoTime() - startNs) / 1_000_000_000.0,
                            writtenBytes = temp.length()
                        )
                    )
                    lastProgressNs = now
                }
            }
            writer.finish()
            onProgress(
                AudioExportProgress(
                    renderedFrames = totalFrames,
                    totalFrames = totalFrames,
                    sampleRateHz = options.renderOptions.sampleRateHz,
                    elapsedSeconds = (System.nanoTime() - startNs) / 1_000_000_000.0,
                    writtenBytes = temp.length()
                )
            )
        }
        moveCompletedExport(temp, output, options.force)
        completed = true
        return AudioExportResult(
            output = output,
            frameCount = totalFrames,
            elapsedSeconds = (System.nanoTime() - startNs) / 1_000_000_000.0
        )
    } finally {
        NativeBridge.setOfflineRenderMode(false)
        session.dispose()
        if (!completed) temporaryFile.get()?.delete()
        runCatching { Runtime.getRuntime().removeShutdownHook(shutdownHook) }
    }
}

internal fun isWavOutput(output: File): Boolean = output.extension.equals("wav", ignoreCase = true)

internal fun resolveFfmpegExecutable(
    options: AudioExportOptions,
    output: File,
    systemFfmpegAvailable: Boolean = isSystemFfmpegAvailable()
): String? {
    options.ffmpegPath?.let { executable ->
        require(executable.isFile && executable.canExecute()) {
            "FFmpeg executable is not runnable: $executable"
        }
        return executable.absolutePath
    }
    val required = !isWavOutput(output) || options.ffmpegArguments.isNotEmpty()
    require(!required || systemFfmpegAvailable) {
        "FFmpeg is required for this output; install it or use --ffmpeg <path>."
    }
    return if (systemFfmpegAvailable) "ffmpeg" else null
}

internal fun isSystemFfmpegAvailable(): Boolean = runCatching {
    ProcessBuilder("ffmpeg", "-version")
        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
        .redirectError(ProcessBuilder.Redirect.DISCARD)
        .start()
        .waitFor() == 0
}.getOrDefault(false)

private fun ffmpegOutputArguments(
    options: AudioExportOptions,
    output: File,
    metadata: AudioExportMetadata
): List<String> = buildList {
    if (isWavOutput(output)) {
        add("-c:a")
        add(
            when (options.renderOptions.sampleFormat) {
                AudioExportSampleFormat.Pcm16 -> "pcm_s16le"
                AudioExportSampleFormat.Pcm24 -> "pcm_s24le"
                AudioExportSampleFormat.Float32 -> "pcm_f32le"
            }
        )
        add("-rf64")
        add("auto")
    }
    addAll(ffmpegMetadataArguments(metadata))
    addAll(options.ffmpegArguments)
}

internal fun readDecoderMetadata(session: DesktopPlaybackSession): AudioExportMetadata {
    val subtuneArtist = if (session.subtuneCount > 1) {
        NativeBridge.getSubtuneArtist(session.subtuneIndex).trim().takeIf { it.isNotEmpty() }
    } else {
        null
    }
    return AudioExportMetadata(
        title = session.title.trim().takeIf { it.isNotEmpty() },
        artist = subtuneArtist
            ?: NativeBridge.getTrackArtist().trim().takeIf { it.isNotEmpty() },
        album = session.album.trim().takeIf { it.isNotEmpty() },
        composer = NativeBridge.getTrackComposer().trim().takeIf { it.isNotEmpty() },
        genre = NativeBridge.getTrackGenre().trim().takeIf { it.isNotEmpty() },
        date = NativeBridge.getTrackDate().trim().takeIf { it.isNotEmpty() }
            ?: NativeBridge.getTrackYear().trim().takeIf { it.isNotEmpty() },
        copyright = NativeBridge.getTrackCopyright().trim().takeIf { it.isNotEmpty() },
        comment = NativeBridge.getTrackComment().trim().takeIf { it.isNotEmpty() }
    )
}

internal fun moveCompletedExport(temp: File, output: File, force: Boolean) {
    if (!force) {
        try {
            Files.createLink(output.toPath(), temp.toPath())
            Files.delete(temp.toPath())
        } catch (_: UnsupportedOperationException) {
            Files.move(temp.toPath(), output.toPath())
        }
        return
    }
    try {
        Files.move(
            temp.toPath(), output.toPath(),
            StandardCopyOption.ATOMIC_MOVE,
            StandardCopyOption.REPLACE_EXISTING
        )
    } catch (_: AtomicMoveNotSupportedException) {
        Files.move(temp.toPath(), output.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }
}

internal fun parseAudioExportOptions(args: Array<String>): AudioExportOptions {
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
            "input", "output", "subtune", "sampleRate", "sampleFormat", "duration",
            "unknownDuration", "fadeMs", "fadeCurve", "fadeAll", "repeatCount", "loopType", "loopDuration", "repeatMode", "fadePlacement",
            "useGain", "useEffects", "ffmpeg", "ffmpegArgs", "container", "codec", "bitrate",
            "title", "artist", "album", "composer", "genre", "date", "copyright", "comment"
        )) { "Unknown option: --$name" }
        require(index + 1 < args.size) { "Missing value for --$name" }
        require(values.put(name, args[index + 1]) == null) { "Duplicate option: --$name" }
        index += 2
    }
    fun requiredPath(name: String): File {
        return requireNotNull(values[name]) { "Missing --$name <path>." }.let(::expandAudioExportPath)
    }
    fun doubleValue(name: String): Double? = values[name]?.let { raw ->
        raw.toDoubleOrNull() ?: throw IllegalArgumentException("--$name must be a number: $raw")
    }
    fun intValue(name: String): Int? = values[name]?.let { raw ->
        requireNotNull(raw.toIntOrNull()) { "--$name must be an integer." }
    }
    fun booleanValue(name: String): Boolean? = values[name]?.let { raw ->
        require(raw == "true" || raw == "false") { "--$name must be true or false." }
        raw.toBoolean()
    }
    val input = requiredPath("input")
    val output = requiredPath("output")
    val subtuneIndex = intValue("subtune")?.let { subtune ->
        require(subtune >= 1) { "--subtune must be a positive one-based index." }
        subtune - 1
    }
    val sampleFormat = values["sampleFormat"]?.let { raw ->
        requireNotNull(AudioExportSampleFormat.fromStorage(raw)) {
            "--sampleFormat must be pcm16, pcm24, or float32."
        }
    } ?: AudioExportSampleFormat.Pcm24
    val fadeAll = booleanValue("fadeAll")
    val fadeCurve = values["fadeCurve"]?.let { raw ->
        requireNotNull(EndFadeCurve.entries.firstOrNull { it.storageValue == raw }) {
            "--fadeCurve must be linear, ease_in, or ease_out."
        }
    }
    val duration = values["duration"]?.let { raw ->
        requireNotNull(raw.toDoubleOrNull()) { "--duration must be a number." }
    }
    val container = values["container"]?.let { raw ->
        AudioExportContainer.entries.firstOrNull {
            it.extension.equals(raw, ignoreCase = true) || it.name.equals(raw, ignoreCase = true)
        } ?: throw IllegalArgumentException("--container is not supported: $raw")
    }
    val codec = values["codec"]?.let { raw ->
        AudioExportCodec.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
            ?: throw IllegalArgumentException("--codec is not supported: $raw")
    }
    if (container != null && codec != null) {
        require(container in supportedAudioExportContainers(
            codec,
            AudioExportEncoder.SystemFfmpeg
        )) {
            "--container does not support the selected codec."
        }
    }
    val bitrateBps = intValue("bitrate").also { value ->
        require(value == null || value > 0) { "--bitrate must be positive bits per second." }
    }
    val metadata = AudioExportMetadata(
        title = values["title"],
        artist = values["artist"],
        album = values["album"],
        composer = values["composer"],
        genre = values["genre"],
        date = values["date"],
        copyright = values["copyright"],
        comment = values["comment"]
    ).takeIf { options ->
        listOf(
            options.title, options.artist, options.album, options.composer,
            options.genre, options.date, options.copyright, options.comment
        ).any { !it.isNullOrBlank() }
    }
    return AudioExportOptions(
        input = input,
        output = output,
        subtuneIndex = subtuneIndex,
        repeatCount = (intValue("repeatCount") ?: 1).also {
            require(it > 0) { "--repeatCount must be positive." }
        },
        loopType = values["loopType"]?.let { raw ->
            AudioExportLoopType.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
                ?: throw IllegalArgumentException("--loopType must be Repeat or Duration.")
        } ?: AudioExportLoopType.Repeat,
        repeatMode = values["repeatMode"]?.let { raw ->
            AudioExportRepeatMode.entries.firstOrNull { it.storageValue == raw }
                ?: throw IllegalArgumentException("--repeatMode must be track or loop_point.")
        } ?: AudioExportRepeatMode.LoopPoint,
        loopDurationSeconds = doubleValue("loopDuration").also {
            require(it == null || it.isFinite() && it > 0.0) { "--loopDuration must be positive." }
        },
        ffmpegPath = values["ffmpeg"]?.let(::expandAudioExportPath),
        ffmpegArguments = values["ffmpegArgs"]?.let(::parseFfmpegArgumentList).orEmpty(),
        container = container,
        codec = codec,
        bitrateBps = bitrateBps,
        metadata = metadata,
        renderOptions = AudioExportRenderOptions(
            sampleRateHz = intValue("sampleRate") ?: 48_000,
            sampleFormat = sampleFormat,
            durationCapSeconds = duration,
            unknownDurationSeconds = intValue("unknownDuration"),
            endFadeDurationMs = intValue("fadeMs"),
            endFadeCurve = fadeCurve,
            endFadeApplyToAllTracks = fadeAll,
            endFadePlacement = values["fadePlacement"]?.let { raw ->
                AudioExportFadePlacement.entries.firstOrNull { it.storageValue == raw }
                    ?: throw IllegalArgumentException("--fadePlacement must be tail or next_loop.")
            } ?: AudioExportFadePlacement.Tail,
            useActiveGain = booleanValue("useGain") ?: true,
            useActiveEffects = booleanValue("useEffects") ?: true
        ),
        force = force
    )
}

private fun expandAudioExportPath(path: String): File {
    val home = System.getProperty("user.home")
    return when {
        path == "~" -> File(home)
        path.startsWith("~/") || path.startsWith("~\\") -> File(home, path.substring(2))
        else -> File(path)
    }
}

private fun printAudioExportProgress(
    progress: AudioExportProgress,
    options: AudioExportRenderOptions,
    elapsedNs: Long
) {
    val renderedSeconds = progress.renderedFrames.toDouble() / options.sampleRateHz
    val totalSeconds = progress.totalFrames.toDouble() / options.sampleRateHz
    val elapsedSeconds = elapsedNs / 1_000_000_000.0
    val speed = renderedSeconds / elapsedSeconds.coerceAtLeast(0.001)
    val etaSeconds = if (speed > 0.0) (totalSeconds - renderedSeconds) / speed else 0.0
    print(
        "\rExported ${String.format(Locale.ROOT, "%6.2f", progress.fraction * 100.0)}% " +
            "(${formatSeconds(renderedSeconds)} / ${formatSeconds(totalSeconds)}), " +
            "${String.format(Locale.ROOT, "%.1f", speed)}x realtime, ETA ${formatSeconds(etaSeconds)} " +
            "frames=${progress.renderedFrames}/${progress.totalFrames} bytes=${progress.writtenBytes}"
    )
    System.out.flush()
    if (progress.renderedFrames == progress.totalFrames) println()
}

private fun formatSeconds(seconds: Double): String {
    return String.format(Locale.ROOT, "%.2fs", seconds)
}

private fun printAudioExportHelp() {
    println(
        """
        Usage: ./gradlew :desktop:exportAudio -Pinput=<file> -Poutput=<wav> [options]

        Options:
          -Psubtune=<1-based index>       Export one subtune instead of the default
          -PsampleRate=<8000..192000>     Output sample rate (default 48000)
          -PsampleFormat=<format>         pcm16, pcm24 (default), or float32
          -Pduration=<seconds>            Optional positive duration cap
          -PunknownDuration=<1..86400>    Export-only unknown-duration fallback
          -PfadeMs=<0|100..120000>       Export-only fade duration; 0 disables
          -PfadeCurve=<curve>             linear, ease_in, or ease_out
          -PfadeAll=<true|false>          Apply fade to reliable-duration tracks
          -PrepeatCount=<1+>              Total loop-point/track passes (default 1)
          -PloopType=Repeat|Duration      Counted passes or fixed total duration
          -PloopDuration=<seconds>     Required with loopType=Duration
          -PrepeatMode=track|loop_point   Repeat mode for counted passes (default loop_point)
          -PfadePlacement=tail|next_loop  Fade final song tail or next loop head
          -PuseGain=<true|false>          Use active master/core/song gain
          -PuseEffects=<true|false>       Use active DSP effects
          -Pffmpeg=<path>                 Use a specific FFmpeg executable
          -PffmpegArgs="<arguments>"      Output codec/options, e.g. "-c:a flac"
          -Pcodec=<codec>                 AAC, AMR-NB, FLAC, MP3, Opus, or PCM 24-bit
          -Pcontainer=<extension>         m4a, aac, amr, webm, 3gp, mp3, ogg, flac, or wav
          -Pbitrate=<bits per second>     Encoder bitrate, e.g. 256000
          -Ptitle=<text>                  Override exported title metadata
          -Partist=<text>                 Override exported artist metadata
          -Palbum=<text>                  Override exported album metadata
          -Pcomposer=<text>               Override exported composer metadata
          -Pgenre=<text>                  Override exported genre metadata
          -Pdate=<text>                   Override exported date metadata
          -Pcopyright=<text>              Override exported copyright metadata
          -Pcomment=<text>                Override exported comment metadata
          -Pforce=true                    Replace an existing output file
        """.trimIndent()
    )
}
