package com.flopster101.siliconplayer

import com.flopster101.siliconplayer.platform.AppPreferences
import org.json.JSONArray

internal fun applyStoredPluginConfigurationsToNative(prefs: AppPreferences) {
    val decoderNames = NativeBridge.getRegisteredDecoderNames()

    for (decoderName in decoderNames) {
        val enabled = prefs.getBoolean(AppPreferenceKeys.decoderEnabledKey(decoderName), true)
        NativeBridge.setDecoderEnabled(decoderName, enabled)

        val currentPriority = NativeBridge.getDecoderPriority(decoderName)
        val priority = prefs.getInt(AppPreferenceKeys.decoderPriorityKey(decoderName), currentPriority)
        if (priority != currentPriority) {
            NativeBridge.setDecoderPriority(decoderName, priority)
        }

        applyStoredDecoderExtensions(prefs, decoderName)
    }
}

internal fun applyStoredDecoderExtensions(prefs: AppPreferences, decoderName: String) {
    val key = AppPreferenceKeys.decoderEnabledExtensionsKey(decoderName)
    val extensions = prefs.getStringSet(key, null) ?: return
    // Older versions stored comma-separated values under the same key.
    val decoded = extensions.flatMap { it.split(',') }.map { it.trim() }.filter { it.isNotEmpty() }
    NativeBridge.setDecoderEnabledExtensions(decoderName, decoded.distinct().toTypedArray())
}

internal fun loadPluginConfigurations(prefs: AppPreferences) {
    applyStoredPluginConfigurationsToNative(prefs)
    normalizeDecoderPriorityValues()
    persistAllPluginConfigurations(prefs)
    pushStoredCoreOptionsToNative(prefs)
}

internal fun savePluginConfiguration(prefs: AppPreferences, decoderName: String) {
    val editor = prefs.edit()

    val enabled = NativeBridge.isDecoderEnabled(decoderName)
    editor.putBoolean(AppPreferenceKeys.decoderEnabledKey(decoderName), enabled)

    val priority = NativeBridge.getDecoderPriority(decoderName)
    editor.putInt(AppPreferenceKeys.decoderPriorityKey(decoderName), priority)

    val extensionsKey = AppPreferenceKeys.decoderEnabledExtensionsKey(decoderName)
    if (NativeBridge.hasDecoderExtensionOverride(decoderName)) {
        editor.putStringSet(extensionsKey, NativeBridge.getDecoderEnabledExtensions(decoderName).toSet())
    } else {
        editor.remove(extensionsKey)
    }

    editor.apply()
}

internal fun normalizeDecoderPriorityValues() {
    val decoderNames = NativeBridge.getRegisteredDecoderNames().toList()
    val priorities = JSONArray()
    decoderNames.forEach { name ->
        priorities.put(JSONArray().put(name).put(NativeBridge.getDecoderPriority(name)))
    }
    val ordered = JSONArray(SiliconCoreBridge.playbackDecoderOrder(priorities.toString()))
    val sorted = List(ordered.length()) { ordered.getString(it) }
    sorted.forEachIndexed { index, decoderName ->
        if (NativeBridge.getDecoderPriority(decoderName) != index) {
            NativeBridge.setDecoderPriority(decoderName, index)
        }
    }
}

internal fun persistAllPluginConfigurations(prefs: AppPreferences) {
    NativeBridge.getRegisteredDecoderNames().forEach { decoderName ->
        savePluginConfiguration(prefs, decoderName)
    }
}

internal fun applyDecoderPriorityOrder(
    orderedDecoderNames: List<String>,
    prefs: AppPreferences
) {
    orderedDecoderNames.forEachIndexed { index, decoderName ->
        NativeBridge.setDecoderPriority(decoderName, index)
    }
    normalizeDecoderPriorityValues()
    persistAllPluginConfigurations(prefs)
}

internal fun readPluginVolumeForDecoder(
    prefs: AppPreferences,
    decoderName: String?
): Float {
    if (decoderName.isNullOrBlank()) return 0f
    return prefs.getFloat(AppPreferenceKeys.decoderPluginVolumeDbKey(decoderName), 0f)
}

internal fun writePluginVolumeForDecoder(
    prefs: AppPreferences,
    decoderName: String?,
    valueDb: Float
) {
    if (decoderName.isNullOrBlank()) return
    prefs.edit()
        .putFloat(AppPreferenceKeys.decoderPluginVolumeDbKey(decoderName), valueDb)
        .apply()
}

internal fun clearAllDecoderPluginVolumes(prefs: AppPreferences) {
    val editor = prefs.edit()
    editor.remove(AppPreferenceKeys.AUDIO_PLUGIN_VOLUME_DB)
    val decoderNames = NativeBridge.getRegisteredDecoderNames()
    for (decoderName in decoderNames) {
        editor.remove(AppPreferenceKeys.decoderPluginVolumeDbKey(decoderName))
    }
    editor.apply()
}
