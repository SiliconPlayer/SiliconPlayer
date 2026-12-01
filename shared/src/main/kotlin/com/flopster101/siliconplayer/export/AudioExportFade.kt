package com.flopster101.siliconplayer.export

import com.flopster101.siliconplayer.EndFadeCurve

internal fun applyAudioExportFade(
    samples: FloatArray,
    frameOffset: Long,
    frameCount: Int,
    totalFrames: Long,
    fadeDurationMs: Int,
    fadeCurve: EndFadeCurve,
    sampleRateHz: Int
) {
    require(frameOffset >= 0L && totalFrames >= 0L) { "Frame offsets must not be negative." }
    require(frameCount >= 0 && frameCount <= samples.size / EXPORT_STEREO_CHANNELS) {
        "Stereo output must contain frameCount frames."
    }
    require(frameOffset <= totalFrames - frameCount) { "Frames exceed the export duration." }
    if (fadeDurationMs <= 0 || totalFrames == 0L) return
    require(sampleRateHz > 0) { "Sample rate must be positive." }
    val fadeFrames = minOf(totalFrames, audioExportFadeFrames(fadeDurationMs, sampleRateHz))
    if (fadeFrames <= 0L) return
    val fadeStart = totalFrames - fadeFrames
    val denominator = (fadeFrames - 1L).coerceAtLeast(1L).toDouble()
    for (frame in 0 until frameCount) {
        val position = frameOffset + frame
        if (position < fadeStart) continue
        val progress = ((position - fadeStart).toDouble() / denominator).coerceIn(0.0, 1.0)
        val gain = endFadeGain(progress, fadeCurve)
        samples[frame * 2] *= gain
        samples[frame * 2 + 1] *= gain
    }
}

/** Remaining gain for [progress] through an end fade, 1 at the start and 0 at the end. */
internal fun endFadeGain(progress: Double, fadeCurve: EndFadeCurve): Float {
    val clamped = progress.coerceIn(0.0, 1.0)
    val remaining = 1.0 - clamped
    return when (fadeCurve) {
        EndFadeCurve.Linear -> remaining
        EndFadeCurve.EaseIn -> 1.0 - clamped * clamped
        EndFadeCurve.EaseOut -> remaining * remaining
    }.toFloat()
}

/** Gain for the video frame at [frameIndex] of a [totalFrames] long export. */
internal fun videoExportFadeGain(
    frameIndex: Long,
    totalFrames: Long,
    fadeFrames: Long,
    fadeCurve: EndFadeCurve
): Float {
    if (fadeFrames <= 0L || totalFrames <= 0L) return 1f
    val span = minOf(fadeFrames, totalFrames)
    val start = totalFrames - span
    if (frameIndex < start) return 1f
    val denominator = (span - 1L).coerceAtLeast(1L).toDouble()
    return endFadeGain((frameIndex - start).toDouble() / denominator, fadeCurve)
}

internal fun audioExportFadeFrames(fadeDurationMs: Int, sampleRateHz: Int): Long {
    if (fadeDurationMs <= 0) return 0L
    require(sampleRateHz > 0) { "Sample rate must be positive." }
    return (fadeDurationMs.toLong() * sampleRateHz + 999L) / 1_000L
}

private const val EXPORT_STEREO_CHANNELS = 2
