package com.flopster101.siliconplayer.platform

import com.flopster101.siliconplayer.library.LibrarySyncState
import kotlinx.coroutines.flow.StateFlow
import java.io.File

interface AppPreferences {
    fun getString(key: String, defValue: String?): String?
    fun getInt(key: String, defValue: Int): Int
    fun getBoolean(key: String, defValue: Boolean): Boolean
    fun getFloat(key: String, defValue: Float): Float
    fun getLong(key: String, defValue: Long): Long
    fun getStringSet(key: String, defValues: Set<String>?): Set<String>?
    fun contains(key: String): Boolean
    fun allKeys(): Set<String>

    interface Editor {
        fun putString(key: String, value: String?): Editor
        fun putInt(key: String, value: Int): Editor
        fun putBoolean(key: String, value: Boolean): Editor
        fun putFloat(key: String, value: Float): Editor
        fun putLong(key: String, value: Long): Editor
        fun putStringSet(key: String, values: Set<String>?): Editor
        fun remove(key: String): Editor
        fun clear(): Editor
        fun apply()
        fun commit(): Boolean
    }

    fun edit(): Editor

    fun interface OnChangeListener {
        fun onPreferenceChanged(prefs: AppPreferences, key: String)
    }

    fun addListener(listener: OnChangeListener)
    fun removeListener(listener: OnChangeListener)
}

interface CorePreferences : AppPreferences

interface PreferencesProvider {
    fun getPreferences(name: String): AppPreferences
}

interface LicenseAssetReader {
    fun read(assetPath: String): String?
}

enum class AudioOutputRouteType {
    Speaker,
    Headphones,
    Usb,
    Bluetooth,
    Hdmi,
    Spdif
}

data class AudioOutputRouteInfo(
    val type: AudioOutputRouteType,
    val name: String
)

interface AudioRouteManager {
    fun openAudioOutputSwitcher()
    fun formatUsbAudioName(rawName: String): String
}

interface ArtworkCacheSupport {
    suspend fun ensureThumbnailCached(sourceId: String, requestUrlHint: String?): String?
    suspend fun ensureArtworkCached(sourceId: String, requireLarge: Boolean): String?
    fun peekGeneratedKey(sourceId: String): String?
    fun cacheFile(cacheKey: String, preferLarge: Boolean): File?
    suspend fun loadImageFile(file: java.io.File): android.graphics.Bitmap?
    suspend fun loadArtworkForSource(sourceId: String, requestUrl: String?): android.graphics.Bitmap?
    fun peekLibraryArtwork(path: String?): android.graphics.Bitmap?
    suspend fun loadLibraryArtwork(path: String): android.graphics.Bitmap?
}

fun interface ToastHandler {
    fun showToast(message: String)
}

interface TrackProbeSupport {
    suspend fun probeFile(path: String, subtuneIndex: Int): ProbedTrackTags?
}

data class ProbedTrackTags(
    val title: String?,
    val artist: String?,
    val album: String?,
    val durationSeconds: Double?
)

sealed interface SoundFontPickResult {
    data class Picked(val path: String) : SoundFontPickResult
    data object Cancelled : SoundFontPickResult
    data object NoPath : SoundFontPickResult
}

interface SoundFontPickerSupport {
    val systemPickerDescription: String
    suspend fun pickSoundFont(): SoundFontPickResult
}

interface LibraryRepositorySupport {
    val isAvailable: Boolean
    val scanState: StateFlow<LibrarySyncState>
}

fun interface PlaylistRefreshNotifier {
    fun update(current: Int, total: Int, title: String?)
}

data class PlatformStorageLocation(
    val id: String,
    val kind: StorageLocationKind,
    val typeLabel: String,
    val name: String,
    val directory: java.io.File
)

enum class StorageLocationKind {
    ROOT,
    INTERNAL,
    USER_HOME,
    SD,
    USB
}
