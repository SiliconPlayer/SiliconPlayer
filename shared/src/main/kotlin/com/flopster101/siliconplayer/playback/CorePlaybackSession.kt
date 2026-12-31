package com.flopster101.siliconplayer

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
    private var activeQueue: StoredPlaylist? = null
    private var activeEntryId: String? = null
    private var activeShuffle: Boolean = false

    fun activate(
        queue: StoredPlaylist,
        shuffle: Boolean,
        entryId: String? = null,
        reorder: Boolean = shuffle
    ): StoredPlaylist = synchronized(lock) {
        check(handle != 0L)
        if (!reorder && activeQueue == queue && activeShuffle == shuffle) {
            activeEntryId = entryId ?: queue.entries.firstOrNull()?.id
            return@synchronized queue
        }
        val raw = SiliconCoreBridge.playbackSessionActivate(
            handle,
            writeStoredPlaylistToJson(queue),
            entryId,
            shuffle,
            reorder
        )
        val result = JSONObject(checkNotNull(raw))
        val order = result.getJSONArray("order")
        val active = if (reorder) {
            queue.copy(entries = (0 until order.length()).map { queue.entries[order.getInt(it)] })
        } else queue
        activeQueue = active
        activeEntryId = result.optString("entryId").takeUnless { result.isNull("entryId") }
        activeShuffle = shuffle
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
        SiliconCoreBridge.playbackSessionRetainStopped(handle, keep, engine)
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
