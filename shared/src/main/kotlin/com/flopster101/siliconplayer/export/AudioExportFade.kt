package com.flopster101.siliconplayer.export

import com.flopster101.siliconplayer.EndFadeCurve
import com.flopster101.siliconplayer.SiliconCoreBridge

internal fun applyAudioExportFade(
    samples: FloatArray,
    frameOffset: Long,
    frameCount: Int,
    totalFrames: Long,
    fadeDurationMs: Int,
    fadeCurve: EndFadeCurve,
    sampleRateHz: Int
) {
    val error = SiliconCoreBridge.exportApplyAudioExportFade(
        samples = samples,
        frameOffset = frameOffset,
        frameCount = frameCount,
        totalFrames = totalFrames,
        fadeDurationMs = fadeDurationMs,
        curve = fadeCurve.storageValue,
        sampleRateHz = sampleRateHz
    )
    require(error == null) { error ?: "Audio fade failed." }
}

/** Remaining gain for [progress] through an end fade, 1 at the start and 0 at the end. */
internal fun endFadeGain(progress: Double, fadeCurve: EndFadeCurve): Float =
    SiliconCoreBridge.exportEndFadeGain(progress, fadeCurve.storageValue)

/** Gain for the video frame at [frameIndex] of a [totalFrames] long export. */
internal fun videoExportFadeGain(
    frameIndex: Long,
    totalFrames: Long,
    fadeFrames: Long,
    fadeCurve: EndFadeCurve
): Float = SiliconCoreBridge.exportVideoExportFadeGain(
    frameIndex = frameIndex,
    totalFrames = totalFrames,
    fadeFrames = fadeFrames,
    curve = fadeCurve.storageValue
)

internal fun audioExportFadeFrames(fadeDurationMs: Int, sampleRateHz: Int): Long {
    val frames = SiliconCoreBridge.exportAudioExportFadeFrames(fadeDurationMs, sampleRateHz)
    require(frames >= 0L) { "Sample rate must be positive." }
    return frames
}
