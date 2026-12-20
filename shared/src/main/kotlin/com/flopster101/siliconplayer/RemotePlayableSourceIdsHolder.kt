package com.flopster101.siliconplayer

import androidx.compose.runtime.mutableStateOf
import org.json.JSONArray
import org.json.JSONObject

internal object RemotePlayableSourceIdsHolder {
    private val state = mutableStateOf(Pair(emptyList<String>(), emptyList<String>()))

    private fun JSONArray.strings(): List<String> = (0 until length()).map(::getString)

    val lastNonEmpty: List<String>
        get() = state.value.second

    var current: List<String>
        get() = state.value.first
        set(value) = synchronized(state) {
            if (state.value.first == value) return@synchronized
            val snapshot = JSONObject(SiliconCoreBridge.playbackRemoteQueueUpdate(JSONArray(value).toString()))
            state.value = snapshot.getJSONArray("current").strings() to
                snapshot.getJSONArray("lastNonEmpty").strings()
        }

    fun resolvedCurrentOrLastForSource(activeSourceId: String?): List<String> {
        val (current, previous) = state.value
        if (current.isEmpty() && previous.isEmpty()) return emptyList()
        return JSONArray(SiliconCoreBridge.playbackRemoteQueueResolve(activeSourceId)).strings()
    }
}
