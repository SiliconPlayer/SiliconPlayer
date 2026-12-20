@file:JvmName("AndroidBrowserLocationPersistence")

package com.flopster101.siliconplayer

import com.flopster101.siliconplayer.platform.CorePreferences
import com.flopster101.siliconplayer.platform.AndroidAppPreferences

internal fun readRememberedBrowserLaunchState(
    prefs: CorePreferences
): BrowserLaunchState = readRememberedBrowserLaunchState(AndroidAppPreferences(prefs))

internal fun persistRememberedBrowserLaunchState(
    prefs: CorePreferences,
    state: BrowserLaunchState
) = persistRememberedBrowserLaunchState(AndroidAppPreferences(prefs), state)

internal fun clearRememberedBrowserLaunchState(
    prefs: CorePreferences
) = clearRememberedBrowserLaunchState(AndroidAppPreferences(prefs))
