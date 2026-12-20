@file:JvmName("AndroidPluginConfigurationStore")
package com.flopster101.siliconplayer

import com.flopster101.siliconplayer.platform.CorePreferences
import com.flopster101.siliconplayer.platform.AndroidAppPreferences

internal fun loadPluginConfigurations(prefs: CorePreferences) =
    loadPluginConfigurations(AndroidAppPreferences(prefs))

internal fun savePluginConfiguration(prefs: CorePreferences, decoderName: String) =
    savePluginConfiguration(AndroidAppPreferences(prefs), decoderName)

internal fun persistAllPluginConfigurations(prefs: CorePreferences) =
    persistAllPluginConfigurations(AndroidAppPreferences(prefs))

internal fun applyDecoderPriorityOrder(orderedDecoderNames: List<String>, prefs: CorePreferences) =
    applyDecoderPriorityOrder(orderedDecoderNames, AndroidAppPreferences(prefs))

internal fun readPluginVolumeForDecoder(prefs: CorePreferences, decoderName: String?): Float =
    readPluginVolumeForDecoder(AndroidAppPreferences(prefs), decoderName)

internal fun writePluginVolumeForDecoder(prefs: CorePreferences, decoderName: String?, valueDb: Float) =
    writePluginVolumeForDecoder(AndroidAppPreferences(prefs), decoderName, valueDb)

internal fun clearAllDecoderPluginVolumes(prefs: CorePreferences) =
    clearAllDecoderPluginVolumes(AndroidAppPreferences(prefs))
