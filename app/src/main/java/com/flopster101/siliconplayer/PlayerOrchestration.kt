package com.flopster101.siliconplayer

import android.content.Context
import android.widget.Toast
import java.io.File

internal fun readCurrentDecoderName(): String? {
    return NativeBridge.getCurrentDecoderName().trim().takeIf { it.isNotEmpty() }
}

internal fun syncPlaybackServiceForState(
    context: Context,
    selectedFile: File?,
    sourceId: String?,
    requestUrl: String?,
    metadataTitle: String,
    metadataArtist: String,
    durationSeconds: Double,
    positionSeconds: Double,
    isPlaying: Boolean,
    preferredRepeatMode: RepeatMode,
    activeRepeatMode: RepeatMode,
    repeatModeCapabilitiesFlags: Int,
    playbackCapabilitiesFlags: Int
) {
    val sanitizedTitle = sanitizeRemoteCachedMetadataTitle(metadataTitle, selectedFile)
    PlaybackService.syncFromUi(
        context = context,
        path = sourceId ?: selectedFile?.absolutePath,
        requestUrl = requestUrl,
        title = sanitizedTitle.ifBlank {
            selectedFile?.name?.let(::inferredDisplayTitleForName).orEmpty()
        },
        artist = metadataArtist.ifBlank { "Unknown Artist" },
        durationSeconds = durationSeconds,
        positionSeconds = positionSeconds,
        isPlaying = isPlaying,
        preferredRepeatMode = preferredRepeatMode,
        activeRepeatMode = activeRepeatMode,
        repeatModeCapabilitiesFlags = repeatModeCapabilitiesFlags,
        playbackCapabilitiesFlags = playbackCapabilitiesFlags
    )
}

internal fun maybeShowCoreOptionRestartToast(
    context: Context,
    coreName: String,
    selectedFile: File?,
    isPlaying: Boolean,
    policy: CoreOptionApplyPolicy,
    optionLabel: String?
) {
    if (policy != CoreOptionApplyPolicy.RequiresPlaybackRestart) return
    if (!isPlaying || selectedFile == null) return
    val currentDecoderName = NativeBridge.getCurrentDecoderName()
    if (!currentDecoderName.equals(coreName, ignoreCase = true)) return
    val name = optionLabel?.ifBlank { null } ?: "This option"
    Toast.makeText(
        context,
        "$name will apply after restarting playback",
        Toast.LENGTH_SHORT
    ).show()
}

