package com.flopster101.siliconplayer

import com.flopster101.siliconplayer.platform.CorePreferences
import com.flopster101.siliconplayer.platform.AndroidAppPreferences

fun readPlaylistCoverGenerationMode(prefs: CorePreferences): PlaylistCoverGenerationMode =
    readPlaylistCoverGenerationMode(AndroidAppPreferences(prefs))

fun savePlaylistCoverGenerationMode(
    prefs: CorePreferences,
    mode: PlaylistCoverGenerationMode
) = savePlaylistCoverGenerationMode(AndroidAppPreferences(prefs), mode)

internal fun readPlaylistLibraryState(prefs: CorePreferences): PlaylistLibraryState {
    val dir = DomainStoreDirs.configDir
    return if (dir != null) {
        readPlaylistLibraryState(dir, AndroidAppPreferences(prefs))
    } else {
        readPlaylistLibraryState(AndroidAppPreferences(prefs))
    }
}

internal fun writePlaylistLibraryState(
    prefs: CorePreferences,
    state: PlaylistLibraryState
) {
    val dir = DomainStoreDirs.configDir
    if (dir != null) {
        writePlaylistLibraryState(dir, state)
    } else {
        writePlaylistLibraryState(AndroidAppPreferences(prefs), state)
    }
}

fun readChannelScopeVisibleElementSelection(prefs: CorePreferences): Set<String> =
    readChannelScopeVisibleElementSelection(AndroidAppPreferences(prefs))
