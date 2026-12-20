package com.flopster101.siliconplayer.platform

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.flopster101.siliconplayer.AndroidSettingsSnapshot
import com.flopster101.siliconplayer.AppPreferenceKeys
import com.flopster101.siliconplayer.SiliconCoreBridge

private val androidStores = mutableMapOf<RustAppPreferences, AndroidCorePreferences>()

internal fun Context.corePreferences(name: String, mode: Int): CorePreferences {
    val app = applicationContext
    if (name != AppPreferenceKeys.PREFS_NAME) app.corePreferences(AppPreferenceKeys.PREFS_NAME, mode)
    val store = RustAppPreferences.open(app.filesDir, name) {
        val snapshot = AndroidSettingsSnapshot.from(app.getSharedPreferences(name, mode))
        if (name == AppPreferenceKeys.PREFS_NAME) {
            val library = AndroidSettingsSnapshot.from(app.getSharedPreferences("library_prefs", Context.MODE_PRIVATE))
            SiliconCoreBridge.migrationRun(
                app.filesDir.absolutePath, snapshot, library,
                app.getDatabasePath("library.db").absolutePath
            )
        }
        snapshot
    }
    return synchronized(androidStores) {
        androidStores.getOrPut(store) { AndroidCorePreferences(store) }
    }
}

private class AndroidCorePreferences(private val store: RustAppPreferences) : CorePreferences, AppPreferences by store {
    private val listeners = mutableMapOf<AppPreferences.OnChangeListener, AppPreferences.OnChangeListener>()
    private val main = Handler(Looper.getMainLooper())

    override fun addListener(listener: AppPreferences.OnChangeListener) {
        synchronized(listeners) {
            if (listeners.containsKey(listener)) return
            val callback = AppPreferences.OnChangeListener { _, key ->
                if (Looper.myLooper() == Looper.getMainLooper()) {
                    listener.onPreferenceChanged(this, key)
                } else {
                    main.post {
                        if (synchronized(listeners) { listeners.containsKey(listener) }) {
                            listener.onPreferenceChanged(this, key)
                        }
                    }
                }
            }
            listeners[listener] = callback
            store.addListener(callback)
        }
    }

    override fun removeListener(listener: AppPreferences.OnChangeListener) {
        synchronized(listeners) {
            listeners.remove(listener)?.let(store::removeListener)
        }
    }
}
