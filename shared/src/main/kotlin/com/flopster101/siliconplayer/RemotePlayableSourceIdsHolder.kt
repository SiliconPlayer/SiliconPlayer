package com.flopster101.siliconplayer

import org.json.JSONArray
import org.json.JSONObject

internal object RemotePlayableSourceIdsHolder {
    private var currentQueue: List<String> = emptyList()
    private var lastNonEmptyQueue: List<String> = emptyList()

    private fun JSONArray.strings(): List<String> = (0 until length()).map(::getString)

    val lastNonEmpty: List<String>
        @Synchronized get() = lastNonEmptyQueue

    var current: List<String>
        @Synchronized get() = currentQueue
        set(value) = synchronized(this) {
            if (currentQueue == value) return
            val snapshot = JSONObject(SiliconCoreBridge.playbackRemoteQueueUpdate(JSONArray(value).toString()))
            currentQueue = snapshot.getJSONArray("current").strings()
            lastNonEmptyQueue = snapshot.getJSONArray("lastNonEmpty").strings()
        }

    fun resolvedCurrentOrLastForSource(activeSourceId: String?): List<String> = synchronized(this) {
        if (currentQueue.isEmpty() && lastNonEmptyQueue.isEmpty()) return emptyList()
        JSONArray(SiliconCoreBridge.playbackRemoteQueueResolve(activeSourceId)).strings()
    }
}
