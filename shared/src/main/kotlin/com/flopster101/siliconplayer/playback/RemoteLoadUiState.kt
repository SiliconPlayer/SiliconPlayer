package com.flopster101.siliconplayer

import java.io.File
import java.util.Locale

internal enum class RemoteLoadPhase {
    Connecting,
    Downloading,
    Opening
}

internal data class RemoteLoadUiState(
    val sourceId: String,
    val phase: RemoteLoadPhase,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long? = null,
    val bytesPerSecond: Long? = null,
    val percent: Int? = null,
    val indeterminate: Boolean = true
)

internal fun remoteLoadProgressLabel(remoteLoadUiState: RemoteLoadUiState?): String {
    if (remoteLoadUiState == null) return "Loading track..."
    val phaseLabel = when (remoteLoadUiState.phase) {
        RemoteLoadPhase.Connecting -> "Connecting..."
        RemoteLoadPhase.Downloading -> "Downloading..."
        RemoteLoadPhase.Opening -> "Opening..."
    }
    if (remoteLoadUiState.phase == RemoteLoadPhase.Connecting) return phaseLabel
    val downloadedLabel = formatByteCount(remoteLoadUiState.downloadedBytes)
    val sizeLabel = remoteLoadUiState.totalBytes
        ?.takeIf { it > 0L }
        ?.let { total -> "$downloadedLabel / ${formatByteCount(total)}" }
        ?: downloadedLabel
    val percentLabel = remoteLoadUiState.percent
        ?.takeIf { it in 0..100 }
        ?.let { percent -> " • $percent%" }
        .orEmpty()
    return "$phaseLabel $sizeLabel$percentLabel"
}

internal data class RemoteDownloadResult(
    val file: File?,
    val errorMessage: String? = null,
    val cancelled: Boolean = false
)

data class SubtuneEntry(
    val index: Int,
    val title: String,
    val artist: String,
    val durationSeconds: Double
)

internal fun formatByteCount(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var unitIndex = -1
    while (value >= 1024.0 && unitIndex < units.lastIndex) {
        value /= 1024.0
        unitIndex++
    }
    return String.format(Locale.US, "%.1f %s", value, units[unitIndex])
}

fun formatShortDuration(seconds: Double): String {
    if (seconds <= 0.0 || !seconds.isFinite()) return "--:--"
    val totalSeconds = seconds.toInt().coerceAtLeast(0)
    val minutes = totalSeconds / 60
    val remainingSeconds = totalSeconds % 60
    return String.format(Locale.US, "%d:%02d", minutes, remainingSeconds)
}
