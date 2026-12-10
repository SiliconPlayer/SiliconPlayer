package com.flopster101.siliconplayer

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private data class PlaybackPollSnapshot(
    val seekInProgress: Boolean,
    val isPlaying: Boolean,
    val durationSeconds: Double,
    val positionSeconds: Double,
    val naturalEnd: Boolean,
    val transportError: Boolean,
    val decoderFallback: Pair<String, String>?,
    val decoderNotice: Pair<String, String>?,
    val trackSnapshot: NativeTrackSnapshot?
)

private suspend fun readPlaybackPollSnapshot(
    localDuration: Double,
    durationRefreshCountdown: Int,
    activeSourceId: String?,
    deferredPlaybackSeek: DeferredPlaybackSeek?
): PlaybackPollSnapshot = withContext(Dispatchers.PlaybackIo) {
    val nextSeekInProgress = NativeBridge.isSeekInProgress()
    val nextIsPlaying = NativeBridge.isEnginePlaying()
    val endedNaturally = NativeBridge.consumeNaturalEndEvent()
    val transportErrored = NativeBridge.consumeTransportErrorEvent()
    val decoderFallback = NativeBridge.consumeDecoderFallbackEvent()
    val decoderNotice = NativeBridge.consumeDecoderNoticeEvent()
    // Skip the expensive snapshot during active seek. The seek worker holds
    // decoderMutex for the entire seek duration, and readNativeTrackSnapshot
    // would block on that mutex, stalling the PlaybackIo thread and freezing
    // UI state updates. The snapshot is only consumed when !seekInProgress.
    val trackSnapshot = if (nextSeekInProgress) null else readNativeTrackSnapshot()

    val nextDuration = if (nextSeekInProgress) {
        localDuration
    } else if (
        durationRefreshCountdown <= 0 ||
        !(localDuration > 0.0) ||
        !localDuration.isFinite()
    ) {
        trackSnapshot?.durationSeconds ?: localDuration
    } else {
        localDuration
    }
    val nextPosition = if (
        deferredPlaybackSeek != null &&
        activeSourceId != null &&
        deferredPlaybackSeek.sourceId == activeSourceId
    ) {
        val maxDuration = nextDuration.coerceAtLeast(0.0)
        if (maxDuration > 0.0) {
            deferredPlaybackSeek.positionSeconds.coerceIn(0.0, maxDuration)
        } else {
            deferredPlaybackSeek.positionSeconds.coerceAtLeast(0.0)
        }
    } else {
        NativeBridge.getPosition()
    }
    PlaybackPollSnapshot(
        seekInProgress = nextSeekInProgress,
        isPlaying = nextIsPlaying,
        durationSeconds = nextDuration,
        positionSeconds = nextPosition,
        naturalEnd = endedNaturally,
        transportError = transportErrored,
        decoderFallback = decoderFallback,
        decoderNotice = decoderNotice,
        trackSnapshot = trackSnapshot
    )
}

@Composable
internal fun AppNavigationPlaybackPollEffects(
    selectedFile: File?,
    isPlayingProvider: () -> Boolean,
    selectedFileProvider: () -> File?,
    isAnimatingProvider: () -> Boolean,
    deferredPlaybackSeekProvider: () -> DeferredPlaybackSeek?,
    seekInProgress: Boolean,
    seekStartedAtMs: Long,
    seekRequestedAtMs: Long,
    seekUiBusyThresholdMs: Long,
    duration: Double,
    durationOverrideSeconds: Double?,
    subtuneCountProvider: () -> Int,
    currentSubtuneIndexProvider: () -> Int,
    activeRepeatModeProvider: () -> RepeatMode,
    nextTrackPathProvider: () -> String?,
    currentPlaybackSourceIdProvider: () -> String?,
    playbackWatchPath: String?,
    metadataTitleProvider: () -> String,
    metadataArtistProvider: () -> String,
    metadataAlbumProvider: () -> String,
    lastBrowserLocationId: String?,
    onSeekInProgressChanged: (Boolean) -> Unit,
    onSeekStartedAtMsChanged: (Long) -> Unit,
    onSeekRequestedAtMsChanged: (Long) -> Unit,
    onSeekUiBusyChanged: (Boolean) -> Unit,
    onDurationChanged: (Double) -> Unit,
    onPositionChanged: (Double) -> Unit,
    onIsPlayingChanged: (Boolean) -> Unit,
    onPlaybackWatchPathChanged: (String?) -> Unit,
    onMetadataTitleChanged: (String) -> Unit,
    onMetadataArtistChanged: (String) -> Unit,
    onMetadataAlbumChanged: (String) -> Unit,
    onMetadataSampleRateChanged: (Int) -> Unit,
    onMetadataChannelCountChanged: (Int) -> Unit,
    onMetadataBitDepthLabelChanged: (String) -> Unit,
    onLastUsedCoreNameChanged: (String?) -> Unit,
    onSubtuneCountChanged: (Int) -> Unit,
    onCurrentSubtuneIndexChanged: (Int) -> Unit,
    onRepeatModeCapabilitiesFlagsChanged: (Int) -> Unit,
    onPlaybackCapabilitiesFlagsChanged: (Int) -> Unit,
    onSubtuneCursorChanged: (File?) -> Unit,
    onAddRecentPlayedTrack: (path: String, locationId: String?, title: String?, artist: String?) -> Unit,
    onPlayAdjacentTrack: (offset: Int, wrapOverride: Boolean?, notifyWrap: Boolean) -> Boolean,
    onRestartCurrentTrack: () -> Unit,
    onStopPlaybackAndUnload: () -> Unit,
    onTransportError: () -> Unit,
    onDecoderFallback: (String, String) -> Unit,
    onDecoderNotice: (String, String) -> Unit,
    isLocalPlayableFile: (File?) -> Boolean
) {
    val latestDurationOverrideSeconds = rememberUpdatedState(durationOverrideSeconds)
    val latestSeekRequestedAtMs = rememberUpdatedState(seekRequestedAtMs)
    val latestIsPlayingProvider = rememberUpdatedState(isPlayingProvider)
    val latestSelectedFileProvider = rememberUpdatedState(selectedFileProvider)
    val latestIsAnimatingProvider = rememberUpdatedState(isAnimatingProvider)
    val latestDeferredPlaybackSeekProvider = rememberUpdatedState(deferredPlaybackSeekProvider)
    val latestSubtuneCountProvider = rememberUpdatedState(subtuneCountProvider)
    val latestCurrentSubtuneIndexProvider = rememberUpdatedState(currentSubtuneIndexProvider)
    val latestActiveRepeatModeProvider = rememberUpdatedState(activeRepeatModeProvider)
    val latestNextTrackPathProvider = rememberUpdatedState(nextTrackPathProvider)
    val latestCurrentPlaybackSourceIdProvider = rememberUpdatedState(currentPlaybackSourceIdProvider)
    val latestMetadataTitleProvider = rememberUpdatedState(metadataTitleProvider)
    val latestMetadataArtistProvider = rememberUpdatedState(metadataArtistProvider)
    val latestMetadataAlbumProvider = rememberUpdatedState(metadataAlbumProvider)
    val latestLastBrowserLocationId = rememberUpdatedState(lastBrowserLocationId)
    val latestOnSubtuneCursorChanged = rememberUpdatedState(onSubtuneCursorChanged)

    LaunchedEffect(selectedFile) {
        var metadataPollElapsedMs = 0L
        var subtunePollElapsedMs = 0L
        var localSeekInProgress = seekInProgress
        var localSeekStartedAtMs = seekStartedAtMs
        var localSeekRequestedAtMs = seekRequestedAtMs
        var localDuration = duration
        var localPosition = 0.0
        var hasPublishedPosition = false
        var localIsPlaying = latestIsPlayingProvider.value()
        var localPlaybackWatchPath = playbackWatchPath
        var lastObservedExplicitSeekRequestMs = seekRequestedAtMs
        var suppressTrackEndEventsUntilMs = 0L
        var durationRefreshCountdown = 0
        var lastPersistedRecentMetadata: Triple<String, String, String>? = null
        var suppressedSyntheticEndSourceId: String? = null

        while (latestSelectedFileProvider.value() != null) {
            val currentFile = latestSelectedFileProvider.value()
            val activeSourceId = latestCurrentPlaybackSourceIdProvider.value() ?: currentFile?.absolutePath
            val deferredPlaybackSeek = latestDeferredPlaybackSeekProvider.value()
            val snapshot = readPlaybackPollSnapshot(
                localDuration = localDuration,
                durationRefreshCountdown = durationRefreshCountdown,
                activeSourceId = activeSourceId,
                deferredPlaybackSeek = deferredPlaybackSeek
            )
            val nextSeekInProgress = snapshot.seekInProgress
            val nextIsPlaying = snapshot.isPlaying
            val isAnimating = latestIsAnimatingProvider.value()
            val pollDelayMs = when {
                isAnimating -> 500L
                nextSeekInProgress -> 120L
                nextIsPlaying -> 180L
                else -> 320L
            }
            val nowMs = SystemClock.elapsedRealtime()
            val externalSeekRequestMs = latestSeekRequestedAtMs.value
            if (externalSeekRequestMs > lastObservedExplicitSeekRequestMs) {
                lastObservedExplicitSeekRequestMs = externalSeekRequestMs
                suppressTrackEndEventsUntilMs = maxOf(
                    suppressTrackEndEventsUntilMs,
                    externalSeekRequestMs + 1500L
                )
            }
            if (nextSeekInProgress) {
                if (!localSeekInProgress) {
                    localSeekStartedAtMs = if (localSeekRequestedAtMs > 0L) localSeekRequestedAtMs else nowMs
                    localSeekRequestedAtMs = 0L
                    onSeekRequestedAtMsChanged(localSeekRequestedAtMs)
                } else if (localSeekStartedAtMs <= 0L) {
                    localSeekStartedAtMs = nowMs
                }
                onSeekStartedAtMsChanged(localSeekStartedAtMs)
                onSeekUiBusyChanged(
                    localSeekStartedAtMs > 0L && (nowMs - localSeekStartedAtMs) >= seekUiBusyThresholdMs
                )
            } else {
                localSeekStartedAtMs = 0L
                localSeekRequestedAtMs = 0L
                onSeekStartedAtMsChanged(0L)
                onSeekRequestedAtMsChanged(0L)
                onSeekUiBusyChanged(false)
            }
            val nextDuration = snapshot.durationSeconds
            if (!nextSeekInProgress) {
                if (
                    durationRefreshCountdown <= 0 ||
                    !(localDuration > 0.0) ||
                    !localDuration.isFinite()
                ) {
                    durationRefreshCountdown = if (nextIsPlaying) 6 else 2
                } else {
                    durationRefreshCountdown -= 1
                }
            } else {
                durationRefreshCountdown = durationRefreshCountdown.coerceAtLeast(0)
            }
            val nextPosition = snapshot.positionSeconds
            val previousDuration = localDuration
            localSeekInProgress = nextSeekInProgress
            localDuration = nextDuration
            onSeekInProgressChanged(nextSeekInProgress)
            if (!isAnimating && abs(nextDuration - previousDuration) > 0.0001) {
                onDurationChanged(nextDuration)
            }
            if (!isAnimating && (!hasPublishedPosition || abs(nextPosition - localPosition) > 0.001)) {
                onPositionChanged(nextPosition)
                localPosition = nextPosition
                hasPublishedPosition = true
            }
            if (nextIsPlaying != localIsPlaying) {
                onIsPlayingChanged(nextIsPlaying)
                localIsPlaying = nextIsPlaying
            }
            snapshot.decoderFallback?.let { (unavailable, fallback) ->
                onDecoderFallback(unavailable, fallback)
            }
            snapshot.decoderNotice?.let { (kind, decoder) ->
                onDecoderNotice(kind, decoder)
            }

            if (!nextSeekInProgress && !isAnimating) {
                if (snapshot.transportError) {
                    onTransportError()
                    continue
                }
                val suppressTrackEndEvents = nowMs < suppressTrackEndEventsUntilMs
                val durationOverrideThreshold = latestDurationOverrideSeconds.value
                    ?.takeIf { it.isFinite() && it > 0.0 }
                val syntheticEndPositionResetThreshold = durationOverrideThreshold
                    ?.let { (it - 0.25).coerceAtLeast(0.0) }

                if (
                    durationOverrideThreshold != null &&
                    suppressedSyntheticEndSourceId != null &&
                    activeSourceId == suppressedSyntheticEndSourceId &&
                    nextPosition <= (syntheticEndPositionResetThreshold ?: 0.0)
                ) {
                    suppressedSyntheticEndSourceId = null
                }

                subtunePollElapsedMs += pollDelayMs
                val subtunePollIntervalMs = if (nextIsPlaying) 360L else 900L
                if (subtunePollElapsedMs >= subtunePollIntervalMs) {
                    subtunePollElapsedMs = 0L
                    val nativeSubtuneCursor = withContext(Dispatchers.PlaybackIo) {
                        readNativeSubtuneCursor()
                    }
                    // The cursor floors its count at 1 while state can report 0;
                    // with no subtunes the pair never matches, so skip the poll.
                    if ((nativeSubtuneCursor.count > 1 || latestSubtuneCountProvider.value() > 1) &&
                        hasNativeSubtuneCursorChanged(
                            nativeSubtuneCursor,
                            latestSubtuneCountProvider.value(),
                            latestCurrentSubtuneIndexProvider.value()
                        )
                    ) {
                        latestOnSubtuneCursorChanged.value(currentFile)
                        val recentSourceId = latestCurrentPlaybackSourceIdProvider.value() ?: currentFile?.absolutePath
                        if (nextIsPlaying && recentSourceId != null) {
                            onAddRecentPlayedTrack(
                                recentSourceId,
                                if (isLocalPlayableFile(currentFile)) latestLastBrowserLocationId.value else null,
                                latestMetadataTitleProvider.value(),
                                latestMetadataArtistProvider.value()
                            )
                        }
                    }
                }

                val currentPath = latestCurrentPlaybackSourceIdProvider.value() ?: currentFile?.absolutePath
                if (currentPath != localPlaybackWatchPath) {
                    suppressedSyntheticEndSourceId = null
                    localPlaybackWatchPath = currentPath
                    onPlaybackWatchPathChanged(currentPath)
                } else {
                    val endedAtPlaylistDuration = durationOverrideThreshold != null &&
                        currentPath != null &&
                        nextIsPlaying &&
                        !suppressTrackEndEvents &&
                        suppressedSyntheticEndSourceId == null &&
                        nextPosition + 0.02 >= durationOverrideThreshold
                    if (endedAtPlaylistDuration) {
                        suppressedSyntheticEndSourceId = currentPath
                        val repeatMode = latestActiveRepeatModeProvider.value()
                        when (repeatMode) {
                            RepeatMode.None -> {
                                val moved = onPlayAdjacentTrack(1, false, false)
                                if (!moved) {
                                    onStopPlaybackAndUnload()
                                }
                            }
                            RepeatMode.Playlist -> {
                                val moved = onPlayAdjacentTrack(1, true, false)
                                if (!moved) {
                                    onStopPlaybackAndUnload()
                                }
                            }
                            RepeatMode.LoopPoint -> {
                                // For playlist-backed tracks with a duration override, LoopPoint
                                // should still behave like the direct-file path: let the native
                                // loop-point repeat continue instead of downgrading to a full
                                // high-level restart at the override boundary.
                            }
                            else -> {
                                onRestartCurrentTrack()
                            }
                        }
                        continue
                    }
                    val endedNaturally = snapshot.naturalEnd
                    if (endedNaturally && suppressTrackEndEvents) {
                        continue
                    }
                    // Platform Dolby core: prime a gapless framework handoff
                    // while nearing the end of the track. Only repeat modes
                    // that actually advance; restart/stop modes keep the
                    // regular natural-end handling.
                    if (!endedNaturally && nextIsPlaying && !nextSeekInProgress) {
                        val repeatForHandoff = latestActiveRepeatModeProvider.value()
                        if (repeatForHandoff == RepeatMode.None || repeatForHandoff == RepeatMode.Playlist) {
                            val remaining = nextDuration - nextPosition
                            if (nextDuration > 0.0 && remaining in 0.0..5.0) {
                                NativeBridge.preparePlatformHandoff(latestNextTrackPathProvider.value())
                            }
                        }
                    }
                    if (endedNaturally) {
                        val repeatMode = latestActiveRepeatModeProvider.value()
                        val moved = when (repeatMode) {
                            RepeatMode.None -> onPlayAdjacentTrack(1, false, false)
                            RepeatMode.Playlist -> onPlayAdjacentTrack(1, true, false)
                            else -> false
                        }
                        if (moved) {
                            continue
                        }
                        if (repeatMode == RepeatMode.Track || repeatMode == RepeatMode.Subtune) {
                            onRestartCurrentTrack()
                            continue
                        }
                        if (repeatMode == RepeatMode.None) {
                            onStopPlaybackAndUnload()
                        }
                    }
                }
                metadataPollElapsedMs += pollDelayMs
                val currentMetadataTitle = latestMetadataTitleProvider.value()
                val currentMetadataArtist = latestMetadataArtistProvider.value()
                val currentMetadataAlbum = latestMetadataAlbumProvider.value()
                if (shouldPollTrackMetadata(metadataPollElapsedMs, currentMetadataTitle, currentMetadataArtist)) {
                    metadataPollElapsedMs = 0L
                    val trackSnapshot = snapshot.trackSnapshot ?: continue
                    val nextTitle = sanitizeRemoteCachedMetadataTitle(
                        rawTitle = trackSnapshot.title,
                        selectedFile = currentFile
                    )
                    val nextArtist = trackSnapshot.artist
                    val nextAlbum = trackSnapshot.album

                    if (nextTitle != currentMetadataTitle) {
                        onMetadataTitleChanged(nextTitle)
                    }
                    if (nextArtist != currentMetadataArtist) {
                        onMetadataArtistChanged(nextArtist)
                    }
                    if (nextAlbum != currentMetadataAlbum) {
                        onMetadataAlbumChanged(nextAlbum)
                    }
                    onMetadataSampleRateChanged(trackSnapshot.sampleRateHz)
                    onMetadataChannelCountChanged(trackSnapshot.channelCount)
                    onMetadataBitDepthLabelChanged(trackSnapshot.bitDepthLabel)
                    // Blank/missing name = decoder mid-swap: keep the
                    // previous core so the visualization mode doesn't
                    // bounce to the fallback (VU) and back on slow loads.
                    trackSnapshot.decoderName?.trim()?.takeIf { it.isNotEmpty() }?.let {
                        onLastUsedCoreNameChanged(it)
                    }
                    onSubtuneCountChanged(trackSnapshot.subtuneCount)
                    onCurrentSubtuneIndexChanged(trackSnapshot.currentSubtuneIndex)
                    onRepeatModeCapabilitiesFlagsChanged(trackSnapshot.repeatModeCapabilitiesFlags)
                    onPlaybackCapabilitiesFlagsChanged(trackSnapshot.playbackCapabilitiesFlags)

                    val recentSourceId = latestCurrentPlaybackSourceIdProvider.value() ?: currentFile?.absolutePath
                    if (nextIsPlaying && (nextTitle != currentMetadataTitle || nextArtist != currentMetadataArtist) && recentSourceId != null) {
                        onAddRecentPlayedTrack(
                            recentSourceId,
                            if (isLocalPlayableFile(currentFile)) latestLastBrowserLocationId.value else null,
                            nextTitle,
                            nextArtist
                        )
                    }
                    if (nextIsPlaying && recentSourceId != null) {
                        val normalizedTitle = nextTitle.trim()
                        val normalizedArtist = nextArtist.trim()
                        if (normalizedTitle.isNotBlank() || normalizedArtist.isNotBlank()) {
                            val metadataSignature =
                                Triple(recentSourceId, normalizedTitle, normalizedArtist)
                            if (metadataSignature != lastPersistedRecentMetadata) {
                                onAddRecentPlayedTrack(
                                    recentSourceId,
                                    if (isLocalPlayableFile(currentFile)) latestLastBrowserLocationId.value else null,
                                    nextTitle,
                                    nextArtist
                                )
                                lastPersistedRecentMetadata = metadataSignature
                            }
                        }
                    }
                }
            } else {
                metadataPollElapsedMs = 0L
                subtunePollElapsedMs = 0L
            }
            delay(pollDelayMs)
        }
    }
}
