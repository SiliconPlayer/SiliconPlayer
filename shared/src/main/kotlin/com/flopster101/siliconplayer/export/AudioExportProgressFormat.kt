package com.flopster101.siliconplayer.export

import com.flopster101.siliconplayer.SiliconCoreBridge

internal fun audioExportEstimatedRemainingSeconds(progress: AudioExportProgress): Double? =
    SiliconCoreBridge.exportAudioExportEstimatedRemainingSeconds(
        renderedFrames = progress.renderedFrames,
        totalFrames = progress.totalFrames,
        elapsedSeconds = progress.elapsedSeconds
    ).takeIf { it.isFinite() }

internal fun formatAudioExportByteRate(bytes: Long, elapsedSeconds: Double): String =
    SiliconCoreBridge.exportFormatAudioExportByteRate(bytes, elapsedSeconds)
