@file:JvmName("AndroidNetworkSourcesStore")
package com.flopster101.siliconplayer

import com.flopster101.siliconplayer.platform.CorePreferences
import com.flopster101.siliconplayer.platform.AndroidAppPreferences

internal fun readNetworkNodes(prefs: CorePreferences): List<NetworkNode> {
    val dir = DomainStoreDirs.configDir
    return if (dir != null) {
        readNetworkNodes(dir, AndroidAppPreferences(prefs))
    } else {
        readNetworkNodes(AndroidAppPreferences(prefs))
    }
}

internal fun writeNetworkNodes(prefs: CorePreferences, nodes: List<NetworkNode>) {
    val dir = DomainStoreDirs.configDir
    if (dir != null) {
        writeNetworkNodes(dir, nodes)
    } else {
        writeNetworkNodes(AndroidAppPreferences(prefs), nodes)
    }
}

internal fun clearSavedNetworkSources(prefs: CorePreferences) {
    clearSavedNetworkSources(AndroidAppPreferences(prefs))
}
