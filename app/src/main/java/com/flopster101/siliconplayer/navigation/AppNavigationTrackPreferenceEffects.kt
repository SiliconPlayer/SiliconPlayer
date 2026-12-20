package com.flopster101.siliconplayer

import android.content.Context
import com.flopster101.siliconplayer.platform.CorePreferences
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
@Composable
internal fun AppNavigationTrackPreferenceEffects(
    context: Context,
    prefs: CorePreferences,
    selectedFile: File?,
    currentPlaybackSourceId: String?,
    currentPlaybackRequestUrl: String?,
    artworkReloadToken: Int,
    preferredRepeatMode: RepeatMode,
    isPlayerSurfaceVisible: Boolean,
    autoPlayOnTrackSelect: Boolean,
    openPlayerOnTrackSelect: Boolean,
    autoPlayNextTrackOnEnd: Boolean,
    preloadNextCachedRemoteTrack: Boolean,
    playlistWrapNavigation: Boolean,
    previousRestartsAfterThreshold: Boolean,
    fadePauseResume: Boolean,
    pressBackTwiceToExit: Boolean,
    rememberBrowserLocation: Boolean,
    showParentDirectoryEntry: Boolean,
    showFileIconChipBackground: Boolean,
    sortArchivesBeforeFiles: Boolean,
    browserNameSortMode: BrowserNameSortMode,
    onArtworkBitmapChanged: (androidx.compose.ui.graphics.ImageBitmap?) -> Unit,
    onArtworkResolvedTrackKeyChanged: (String?) -> Unit,
    refreshRepeatModeForTrack: () -> Unit,
    refreshSubtuneState: () -> Unit,
    resetSubtuneUiState: () -> Unit,
    onRememberBrowserLocationCleared: () -> Unit
) {
    LaunchedEffect(selectedFile, preferredRepeatMode) {
        refreshRepeatModeForTrack()
    }

    LaunchedEffect(selectedFile, currentPlaybackSourceId, currentPlaybackRequestUrl, artworkReloadToken) {
        val artworkTrackKey = currentPlaybackSourceId ?: selectedFile?.absolutePath
        if (artworkTrackKey == null) {
            onArtworkBitmapChanged(null)
            onArtworkResolvedTrackKeyChanged(null)
            return@LaunchedEffect
        }
        fun peekCached(): androidx.compose.ui.graphics.ImageBitmap? =
            peekCachedArtworkBitmapForSource(
                displayFile = selectedFile,
                sourceId = currentPlaybackSourceId,
                requestUrl = currentPlaybackRequestUrl
            )?.asImageBitmap()

        peekCached()?.let { cachedArtwork ->
            onArtworkBitmapChanged(cachedArtwork)
            onArtworkResolvedTrackKeyChanged(artworkTrackKey)
            return@LaunchedEffect
        }

        // Chip-format extensions rarely embed art; one attempt then resolve so
        // the previous cover drops instead of riding the retry schedule.
        val artName = currentPlaybackRequestUrl?.substringAfterLast('/')
            ?: artworkTrackKey?.substringAfterLast('/')
        val artUnlikely = artName != null &&
            resolveDecoderArtworkHintForFileName(artName, buildDecoderExtensionArtworkHintMap()) != null

        // Retry full loads with backoff, then keep re-peeking for a while so art a
        // background fetch (notification / recents chip) landed still shows without
        // needing a track switch. peekCached() runs before each load so a cache fill
        // short-circuits the expensive SMB path.
        val maxAttempts = if (artUnlikely) 1 else 12
        var resolvedArtwork: androidx.compose.ui.graphics.ImageBitmap? = null
        repeat(maxAttempts) { attempt ->
            peekCached()?.let { cached ->
                resolvedArtwork = cached
                return@repeat
            }
            resolvedArtwork = withContext(Dispatchers.IO) {
                loadArtworkForSource(
                    context = context,
                    displayFile = selectedFile,
                    sourceId = currentPlaybackSourceId,
                    requestUrl = currentPlaybackRequestUrl
                )
            }
            if (resolvedArtwork != null) return@repeat
            if (attempt < maxAttempts - 1) {
                delay((130L + attempt * 60L).coerceAtMost(500L))
            }
        }
        if (resolvedArtwork == null && !artUnlikely) {
            var waited = 0L
            while (resolvedArtwork == null && waited < 4000L) {
                delay(400L)
                waited += 400L
                resolvedArtwork = peekCached()
            }
        }
        onArtworkBitmapChanged(resolvedArtwork)
        onArtworkResolvedTrackKeyChanged(artworkTrackKey)
    }

    LaunchedEffect(selectedFile, currentPlaybackSourceId, isPlayerSurfaceVisible) {
        if (!isPlayerSurfaceVisible || selectedFile == null) {
            resetSubtuneUiState()
        } else {
            refreshSubtuneState()
        }
    }

    LaunchedEffect(autoPlayOnTrackSelect) {
        prefs.edit()
            .putBoolean(AppPreferenceKeys.AUTO_PLAY_ON_TRACK_SELECT, autoPlayOnTrackSelect)
            .apply()
    }

    LaunchedEffect(openPlayerOnTrackSelect) {
        prefs.edit()
            .putBoolean(AppPreferenceKeys.OPEN_PLAYER_ON_TRACK_SELECT, openPlayerOnTrackSelect)
            .apply()
    }

    LaunchedEffect(autoPlayNextTrackOnEnd) {
        prefs.edit()
            .putBoolean(AppPreferenceKeys.AUTO_PLAY_NEXT_TRACK_ON_END, autoPlayNextTrackOnEnd)
            .apply()
    }

    LaunchedEffect(preloadNextCachedRemoteTrack) {
        prefs.edit()
            .putBoolean(
                AppPreferenceKeys.PRELOAD_NEXT_CACHED_REMOTE_TRACK,
                preloadNextCachedRemoteTrack
            )
            .apply()
    }

    LaunchedEffect(playlistWrapNavigation) {
        prefs.edit()
            .putBoolean(AppPreferenceKeys.PLAYLIST_WRAP_NAVIGATION, playlistWrapNavigation)
            .apply()
    }

    LaunchedEffect(previousRestartsAfterThreshold) {
        prefs.edit()
            .putBoolean(
                AppPreferenceKeys.PREVIOUS_RESTART_AFTER_THRESHOLD,
                previousRestartsAfterThreshold
            )
            .apply()
    }

    LaunchedEffect(fadePauseResume) {
        prefs.edit()
            .putBoolean(AppPreferenceKeys.FADE_PAUSE_RESUME, fadePauseResume)
            .apply()
        PlaybackService.refreshSettings(context)
    }

    LaunchedEffect(pressBackTwiceToExit) {
        prefs.edit()
            .putBoolean(AppPreferenceKeys.PRESS_BACK_TWICE_TO_EXIT, pressBackTwiceToExit)
            .apply()
    }

    LaunchedEffect(rememberBrowserLocation) {
        val editor = prefs.edit()
            .putBoolean(AppPreferenceKeys.REMEMBER_BROWSER_LOCATION, rememberBrowserLocation)
        if (!rememberBrowserLocation) {
            onRememberBrowserLocationCleared()
            editor
                .remove(AppPreferenceKeys.BROWSER_LAST_LOCATION_STATE_JSON)
                .remove(AppPreferenceKeys.BROWSER_LAST_LOCATION_ID)
                .remove(AppPreferenceKeys.BROWSER_LAST_DIRECTORY_PATH)
        }
        editor.apply()
    }

    LaunchedEffect(sortArchivesBeforeFiles) {
        prefs.edit()
            .putBoolean(AppPreferenceKeys.BROWSER_SORT_ARCHIVES_BEFORE_FILES, sortArchivesBeforeFiles)
            .apply()
    }

    LaunchedEffect(showParentDirectoryEntry) {
        prefs.edit()
            .putBoolean(AppPreferenceKeys.BROWSER_SHOW_PARENT_DIRECTORY_ENTRY, showParentDirectoryEntry)
            .apply()
    }

    LaunchedEffect(showFileIconChipBackground) {
        prefs.edit()
            .putBoolean(
                AppPreferenceKeys.BROWSER_SHOW_FILE_ICON_CHIP_BACKGROUND,
                showFileIconChipBackground
            )
            .apply()
    }

    LaunchedEffect(browserNameSortMode) {
        prefs.edit()
            .putString(AppPreferenceKeys.BROWSER_NAME_SORT_MODE, browserNameSortMode.storageValue)
            .apply()
    }
}
