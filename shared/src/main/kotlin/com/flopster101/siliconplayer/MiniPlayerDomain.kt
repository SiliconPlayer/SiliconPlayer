package com.flopster101.siliconplayer

import java.io.File

internal fun resolveMiniPlayerTitle(sanitizedTitle: String, file: File?): String {
    return sanitizedTitle.ifBlank { file?.name?.let(::inferredDisplayTitleForName) ?: "No track loaded" }
}

internal fun resolveMiniPlayerArtist(formattedArtist: String, file: File?): String {
    return formattedArtist.ifBlank { if (file != null) "Unknown Artist" else "Unknown" }
}

internal fun formatTimeForMini(seconds: Double): String {
    val safeSeconds = seconds.coerceAtLeast(0.0).toInt()
    val minutes = safeSeconds / 60
    val remainingSeconds = safeSeconds % 60
    return "%02d:%02d".format(minutes, remainingSeconds)
}
