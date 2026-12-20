package com.flopster101.siliconplayer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import java.io.File
import org.json.JSONObject

internal data class QueueNavigation(
    val first: Int,
    val wrapped: Boolean,
    val candidates: List<Int>
)

internal class CorePlaybackSession : AutoCloseable {
    private val lock = Any()
    private var handle = SiliconCoreBridge.playbackSessionCreate().also { check(it > 0) }

    private inner class Field<T>(
        private val name: String,
        initial: T,
        private val encode: (T) -> Any?
    ) : MutableState<T> {
        private val projection = mutableStateOf(initial)

        override var value: T
            get() = projection.value
            set(value) {
                synchronized(lock) {
                    if (handle == 0L || projection.value == value) return
                    val change = JSONObject().put("field", name).put("value", encode(value) ?: JSONObject.NULL)
                    check(SiliconCoreBridge.playbackSessionChange(handle, change.toString()))
                    projection.value = value
                }
            }

        fun publish(value: T) {
            projection.value = value
        }

        override fun component1(): T = value
        override fun component2(): (T) -> Unit = { value = it }
    }

    private val playlistField = Field<StoredPlaylist?>("playlist", null) {
        it?.let { playlist -> JSONObject(writeStoredPlaylistToJson(playlist)) }
    }
    private val entryField = Field<String?>("entryId", null) { it }
    private val shuffleField = Field("shuffle", false) { it }

    val playlist: MutableState<StoredPlaylist?> get() = playlistField
    val entryId: MutableState<String?> get() = entryField
    val shuffle: MutableState<Boolean> get() = shuffleField

    val sourceId: MutableState<String?> = Field("sourceId", null) { it }
    val requestUrl: MutableState<String?> = Field("requestUrl", null) { it }
    val localFile: MutableState<File?> = Field("localFile", null) { it?.absolutePath }
    private val stoppedFileField = Field<File?>("stoppedFile", null) { it?.absolutePath }
    val stoppedFile: MutableState<File?> get() = stoppedFileField
    private val stoppedSourceIdField = Field<String?>("stoppedSourceId", null) { it }
    val stoppedSourceId: MutableState<String?> get() = stoppedSourceIdField
    val engineSource: MutableState<String?> = Field("engineSource", null) { it }
    private val stoppedEngineSourceField = Field<String?>("stoppedEngineSource", null) { it }
    val stoppedEngineSource: MutableState<String?> get() = stoppedEngineSourceField
    private val stoppedSubtuneField = Field<Int?>("stoppedSubtune", null) { it }
    val stoppedSubtune: MutableState<Int?> get() = stoppedSubtuneField
    val pendingEntryId: MutableState<String?> = Field("pendingEntryId", null) { it }
    val playing: MutableState<Boolean> = Field("playing", false) { it }
    val starting: MutableState<Boolean> = Field("starting", false) { it }
    val subtuneIndex: MutableState<Int> = Field("subtuneIndex", 0) { it }
    val subtuneCount: MutableState<Int> = Field("subtuneCount", 0) { it }
    val repeatMode: MutableState<RepeatMode> = Field("repeatMode", RepeatMode.None) { it.storageValue }

    fun <T> pendingSubtune(initial: T, encode: (T) -> Any?): MutableState<T> =
        Field("pendingSubtune", initial, encode)

    fun <T> stoppedPlaylist(initial: T, encode: (T) -> Any?): MutableState<T> =
        Field("stoppedPlaylist", initial, encode)

    fun activate(queue: StoredPlaylist, shuffle: Boolean, entryId: String? = null, reorder: Boolean = shuffle): StoredPlaylist =
        synchronized(lock) {
            check(handle != 0L)
            if (!reorder && playlistField.value == queue && shuffleField.value == shuffle) {
                entryField.value = entryId ?: queue.entries.firstOrNull()?.id
                return@synchronized queue
            }
            val raw = SiliconCoreBridge.playbackSessionActivate(handle, writeStoredPlaylistToJson(queue), entryId, shuffle, reorder)
            val result = JSONObject(checkNotNull(raw))
            val order = result.getJSONArray("order")
            val active = if (reorder) queue.copy(entries = (0 until order.length()).map { queue.entries[order.getInt(it)] }) else queue
            Snapshot.withMutableSnapshot {
                playlistField.publish(active)
                entryField.publish(result.optString("entryId").takeUnless { result.isNull("entryId") })
                shuffleField.publish(shuffle)
            }
            active
        }

    fun adjacent(entryId: String?, offset: Int, wrap: Boolean): QueueNavigation? = synchronized(lock) {
        if (handle == 0L) return null
        val raw = SiliconCoreBridge.playbackSessionAdjacent(handle, entryId, offset, wrap)
        if (raw == "null") return null
        val result = JSONObject(raw)
        val candidates = result.getJSONArray("candidates")
        QueueNavigation(
            first = result.getInt("first"),
            wrapped = result.getBoolean("wrapped"),
            candidates = (0 until candidates.length()).map(candidates::getInt)
        )
    }

    fun navigationEntry(source: String?, subtune: Int): String? = synchronized(lock) {
        if (handle == 0L) return null
        SiliconCoreBridge.playbackSessionNavigationEntry(handle, source, subtune)
    }

    fun retainStoppedSelection(keep: Boolean, engine: Boolean = false) = synchronized(lock) {
        if (handle == 0L) return@synchronized
        val result = JSONObject(checkNotNull(SiliconCoreBridge.playbackSessionRetainStopped(handle, keep, engine)))
        fun optional(name: String) = result.optString(name).takeUnless { result.isNull(name) }
        Snapshot.withMutableSnapshot {
            stoppedFileField.publish(optional("file")?.let(::File))
            stoppedSourceIdField.publish(optional("source"))
            stoppedEngineSourceField.publish(optional("engineSource"))
            stoppedSubtuneField.publish(result.optInt("subtune").takeUnless { result.isNull("subtune") })
        }
    }

    fun generation(transport: Boolean, advance: Boolean): Long = synchronized(lock) {
        SiliconCoreBridge.playbackSessionGeneration(handle, transport, advance)
    }

    override fun close() {
        synchronized(lock) {
            if (handle != 0L) SiliconCoreBridge.playbackSessionClose(handle)
            handle = 0L
        }
    }
}

@Composable
internal fun rememberCorePlaybackSession(): CorePlaybackSession {
    val session = remember { CorePlaybackSession() }
    DisposableEffect(session) {
        onDispose { session.close() }
    }
    return session
}
