package com.flopster101.siliconplayer.audio

import com.flopster101.siliconplayer.AppPreferenceKeys
import com.flopster101.siliconplayer.PlaylistLibraryState
import com.flopster101.siliconplayer.StoredPlaylist
import com.flopster101.siliconplayer.platform.AppPreferences
import com.flopster101.siliconplayer.updateStoredPlaylistEffectChain
import org.json.JSONArray
import org.json.JSONObject

internal data class EffectPreset(
    val id: String,
    val name: String,
    val chain: EffectChain
)

internal fun parseEffectPresetsJson(json: String?): List<EffectPreset> {
    if (json.isNullOrBlank()) return emptyList()
    val array = try {
        JSONArray(json)
    } catch (_: Exception) {
        return emptyList()
    }
    val out = ArrayList<EffectPreset>(array.length())
    for (i in 0 until array.length()) {
        val obj = array.optJSONObject(i) ?: continue
        val id = obj.optString("id", "").trim().takeIf { it.isNotEmpty() } ?: continue
        val name = obj.optString("name", "").trim().takeIf { it.isNotEmpty() } ?: continue
        val chainObj = obj.optJSONObject("chain")
        val chainJson = chainObj?.toString() ?: obj.optString("chain", "")
        out.add(
            EffectPreset(
                id = id,
                name = name,
                chain = EffectChain.fromJson(chainJson)
            )
        )
    }
    return out
}

internal fun serializeEffectPresetsJson(presets: List<EffectPreset>): String {
    val array = JSONArray()
    for (preset in presets) {
        val obj = JSONObject()
            .put("id", preset.id)
            .put("name", preset.name)
            .put("chain", JSONObject(preset.chain.toJson()))
        array.put(obj)
    }
    return array.toString()
}

internal fun readEffectPresets(prefs: AppPreferences): List<EffectPreset> =
    parseEffectPresetsJson(prefs.getString(AppPreferenceKeys.AUDIO_EFFECT_PRESETS, null))

internal fun writeEffectPresets(editor: AppPreferences.Editor, presets: List<EffectPreset>) {
    if (presets.isEmpty()) {
        editor.remove(AppPreferenceKeys.AUDIO_EFFECT_PRESETS)
    } else {
        editor.putString(AppPreferenceKeys.AUDIO_EFFECT_PRESETS, serializeEffectPresetsJson(presets))
    }
}

internal fun readBypassAllEffects(prefs: AppPreferences): Boolean =
    prefs.getBoolean(AppPreferenceKeys.AUDIO_EFFECTS_BYPASS_ALL, false)

internal fun writeBypassAllEffects(editor: AppPreferences.Editor, bypassAll: Boolean) {
    editor.putBoolean(AppPreferenceKeys.AUDIO_EFFECTS_BYPASS_ALL, bypassAll)
}

internal data class EffectChainSection(
    val chain: EffectChain = EffectChain.Empty,
    val enabledSections: Map<EffectChainScopeTarget, Boolean> = emptyMap()
) {
    fun toJson(): String? {
        if (chain == EffectChain.Empty && enabledSections.isEmpty()) return null
        val sections = JSONObject()
        enabledSections.forEach { (target, enabled) -> sections.put(target.storageKey, enabled) }
        return JSONObject(chain.toJson()).put("sections", sections).toString()
    }

    companion object {
        fun fromJson(raw: String?, target: EffectChainScopeTarget): EffectChainSection {
            if (raw.isNullOrBlank()) return EffectChainSection()
            val root = runCatching { JSONObject(raw) }.getOrNull() ?: return EffectChainSection()
            val chain = EffectChain.fromJson(raw)
            val sections = root.optJSONObject("sections")
            if (sections == null) return fromLegacyChain(chain, target)
            val enabled = EffectChainScopeTarget.entries.asSequence()
                .mapNotNull { section ->
                    (sections.opt(section.storageKey) as? Boolean)?.let { section to it }
                }.toMap()
            return EffectChainSection(chain, enabled)
        }

        fun fromLegacyChain(chain: EffectChain, target: EffectChainScopeTarget): EffectChainSection =
            EffectChainSection(
                chain,
                if (target == EffectChainScopeTarget.Global) emptyMap()
                else EffectChainScopeTarget.entries.filter { it <= target }.associateWith { it == target }
            )
    }
}

internal fun resolveEnabledEffectSections(
    sections: Map<EffectChainScopeTarget, EffectChainSection>,
    through: EffectChainScopeTarget = EffectChainScopeTarget.Song
): Set<EffectChainScopeTarget> {
    val enabled = sections.keys.toMutableSet()
    for (target in EffectChainScopeTarget.entries) {
        if (target > through) break
        val section = sections[target] ?: continue
        section.enabledSections.forEach { (affected, useSection) ->
            if (affected in sections) {
                if (useSection) enabled.add(affected) else enabled.remove(affected)
            }
        }
    }
    return enabled
}

internal fun resolveEffectiveEffectChain(
    sections: Map<EffectChainScopeTarget, EffectChainSection>,
    bypassAll: Boolean = false
): EffectChain {
    if (bypassAll) return EffectChain.Empty
    val enabled = resolveEnabledEffectSections(sections)
    val chains = EffectChainScopeTarget.entries.asReversed()
        .filter { it in enabled }
        .mapNotNull { sections[it]?.chain?.takeUnless { chain -> chain == EffectChain.Empty } }
    if (chains.isEmpty()) return EffectChain.Empty
    if (chains.size == 1) return chains.first()

    return EffectChain(
        input = chains.first().input,
        master = chains.last().master,
        nodes = buildList {
            chains.forEachIndexed { index, chain ->
                if (index > 0) chain.input.asEffectNode()?.let(::add)
                addAll(chain.nodes)
                if (index < chains.lastIndex) chain.master.asEffectNode()?.let(::add)
            }
        }
    )
}

private fun NodeOptions.asEffectNode(): EffectNode? =
    if (this == NodeOptions()) null
    else EffectNode(id = EffectNodeIds.GAIN, options = this, params = mapOf("gainDb" to gainDb))

internal fun dspSettingsToJson(settings: DspSettings): String = JSONObject()
    .put("bassEnabled", settings.bassEnabled)
    .put("bassDepth", settings.bassDepth)
    .put("bassRange", settings.bassRange)
    .put("surroundEnabled", settings.surroundEnabled)
    .put("surroundDepth", settings.surroundDepth)
    .put("surroundDelayMs", settings.surroundDelayMs)
    .put("reverbEnabled", settings.reverbEnabled)
    .put("reverbDepth", settings.reverbDepth)
    .put("reverbPreset", settings.reverbPreset)
    .put("bitCrushEnabled", settings.bitCrushEnabled)
    .put("bitCrushBits", settings.bitCrushBits)
    .toString()

internal fun synthesizeEffectChainFromLegacy(
    settings: DspSettings,
    forceMono: Boolean = false
): EffectChain = EffectChain.fromJson(
    com.flopster101.siliconplayer.SiliconCoreBridge.effectsSynthesizeChainFromLegacy(
        dspSettingsToJson(settings),
        forceMono
    )
)

internal fun readEffectChainSections(
    prefs: AppPreferences,
    coreName: String? = null,
    playlist: StoredPlaylist? = null,
    playlistState: PlaylistLibraryState? = null,
    playlistId: String? = playlist?.id,
    songVolumeStore: SongVolumeStore? = null,
    songPath: String? = null
): Map<EffectChainScopeTarget, EffectChainSection> = buildMap {
    val global = if (prefs.contains(AppPreferenceKeys.AUDIO_EFFECT_CHAIN)) {
        EffectChainSection.fromJson(
            prefs.getString(AppPreferenceKeys.AUDIO_EFFECT_CHAIN, null),
            EffectChainScopeTarget.Global
        )
    } else {
        EffectChainSection(
            synthesizeEffectChainFromLegacy(
                readGlobalDspSettings(prefs),
                prefs.getBoolean(AppPreferenceKeys.AUDIO_FORCE_MONO, false)
            )
        )
    }
    put(EffectChainScopeTarget.Global, global)
    coreName?.takeIf { it.isNotBlank() }?.let { name ->
        val key = AppPreferenceKeys.audioEffectChainCoreKey(name)
        val core = when {
            prefs.contains(key) -> EffectChainSection.fromJson(
                prefs.getString(key, null), EffectChainScopeTarget.Core
            )
            hasCoreDspOverrides(prefs, name) || readCoreIgnoreGlobalDsp(prefs, name) ->
                EffectChainSection.fromLegacyChain(
                    synthesizeEffectChainFromLegacy(readCoreDspSettings(prefs, name), global.chain.master.mono),
                    EffectChainScopeTarget.Core
                )
            else -> EffectChainSection()
        }
        put(EffectChainScopeTarget.Core, core)
    }
    val storedPlaylist = playlistState?.playlists?.firstOrNull { it.id == playlistId }
        ?: playlist?.takeIf { it.id == playlistId }
    if (storedPlaylist != null) {
        put(
            EffectChainScopeTarget.Playlist,
            EffectChainSection.fromJson(storedPlaylist.effectChain, EffectChainScopeTarget.Playlist)
        )
    }
    songPath?.trim()?.takeIf { it.isNotEmpty() }?.let { path ->
        put(
            EffectChainScopeTarget.Song,
            EffectChainSection.fromJson(songVolumeStore?.getSongEffectChain(path), EffectChainScopeTarget.Song)
        )
    }
}

internal fun writeGlobalEffectChain(editor: AppPreferences.Editor, section: EffectChainSection) {
    editor.putString(AppPreferenceKeys.AUDIO_EFFECT_CHAIN, section.toJson() ?: EffectChain.Empty.toJson())
}

internal fun writeCoreEffectChain(editor: AppPreferences.Editor, coreName: String, section: EffectChainSection) {
    val key = AppPreferenceKeys.audioEffectChainCoreKey(coreName)
    val json = section.toJson()
    if (json != null) {
        editor.putString(key, json)
    } else {
        editor.remove(key)
        editor.remove(AppPreferenceKeys.audioDspCoreBassEnabledKey(coreName))
        editor.remove(AppPreferenceKeys.audioDspCoreBassDepthKey(coreName))
        editor.remove(AppPreferenceKeys.audioDspCoreBassRangeKey(coreName))
        editor.remove(AppPreferenceKeys.audioDspCoreSurroundEnabledKey(coreName))
        editor.remove(AppPreferenceKeys.audioDspCoreSurroundDepthKey(coreName))
        editor.remove(AppPreferenceKeys.audioDspCoreSurroundDelayMsKey(coreName))
        editor.remove(AppPreferenceKeys.audioDspCoreReverbEnabledKey(coreName))
        editor.remove(AppPreferenceKeys.audioDspCoreReverbDepthKey(coreName))
        editor.remove(AppPreferenceKeys.audioDspCoreReverbPresetKey(coreName))
        editor.remove(AppPreferenceKeys.audioDspCoreBitCrushEnabledKey(coreName))
        editor.remove(AppPreferenceKeys.audioDspCoreBitCrushBitsKey(coreName))
        editor.remove(AppPreferenceKeys.audioDspCoreIgnoreGlobalKey(coreName))
    }
}

internal fun writePlaylistEffectChain(
    state: PlaylistLibraryState,
    playlistId: String,
    section: EffectChainSection
): PlaylistLibraryState = updateStoredPlaylistEffectChain(
    state = state,
    playlistId = playlistId,
    effectChain = section.toJson()
)

internal fun writeSongEffectChain(
    songVolumeStore: SongVolumeStore,
    songPath: String,
    section: EffectChainSection
) {
    val path = songPath.trim()
    if (path.isEmpty()) return
    songVolumeStore.setSongEffectChain(path, section.toJson())
}

internal fun resolveEffectiveEffectChainForPrefs(
    prefs: AppPreferences,
    coreName: String? = null,
    playlist: StoredPlaylist? = null,
    playlistState: PlaylistLibraryState? = null,
    playlistId: String? = playlist?.id,
    songVolumeStore: SongVolumeStore? = null,
    songPath: String? = null
): EffectChain {
    if (readBypassAllEffects(prefs)) return EffectChain.Empty
    return resolveEffectiveEffectChain(
        readEffectChainSections(prefs, coreName, playlist, playlistState, playlistId, songVolumeStore, songPath)
    )
}

internal fun applyEffectiveEffectChainFromPrefsToNative(
    prefs: AppPreferences,
    coreName: String? = null,
    playlist: StoredPlaylist? = null,
    playlistState: PlaylistLibraryState? = null,
    playlistId: String? = playlist?.id,
    songVolumeStore: SongVolumeStore? = null,
    songPath: String? = null
) {
    applyEffectChainToNative(
        resolveEffectiveEffectChainForPrefs(
            prefs = prefs,
            coreName = coreName,
            playlist = playlist,
            playlistState = playlistState,
            playlistId = playlistId,
            songVolumeStore = songVolumeStore,
            songPath = songPath
        )
    )
}

internal enum class EffectChainScopeTarget(val storageKey: String, val label: String) {
    Global("global", "Global"),
    Core("core", "Decoder"),
    Playlist("playlist", "Playlist"),
    Song("song", "Song");

    companion object {
        fun fromStorageKey(value: String?): EffectChainScopeTarget =
            entries.firstOrNull { it.storageKey == value } ?: Global
    }
}
