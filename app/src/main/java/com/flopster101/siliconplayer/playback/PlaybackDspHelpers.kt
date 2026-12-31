package com.flopster101.siliconplayer

import com.flopster101.siliconplayer.audio.SongVolumeStore
import com.flopster101.siliconplayer.audio.applyEffectiveEffectChainFromPrefsToNative
import com.flopster101.siliconplayer.platform.AndroidAppPreferences
import com.flopster101.siliconplayer.platform.CorePreferences

internal fun applyEffectiveDspSettingsForCoreAction(
    prefs: CorePreferences,
    coreName: String,
    activePlaylist: StoredPlaylist? = null,
    playlistLibraryState: PlaylistLibraryState? = null,
    songVolumeStore: SongVolumeStore? = null,
    songPath: String? = null
) {
    applyEffectiveEffectChainFromPrefsToNative(
        prefs = AndroidAppPreferences(prefs),
        coreName = coreName,
        playlist = activePlaylist,
        playlistState = playlistLibraryState,
        songVolumeStore = songVolumeStore,
        songPath = songPath
    )
}
