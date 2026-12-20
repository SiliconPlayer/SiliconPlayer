package com.flopster101.siliconplayer

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

internal object AndroidSettingsSnapshot {
    fun from(sharedPreferences: SharedPreferences): String {
        val root = JSONObject()
        sharedPreferences.all.forEach { (key, value) ->
            when (value) {
                is Boolean -> root.put(key, value)
                is Int -> root.put(key, value)
                is Long -> root.put(key, value)
                is Float -> root.put(key, if (value.isFinite()) value.toDouble() else value.toString())
                is String -> root.put(key, value)
                is Set<*> -> {
                    val array = JSONArray()
                    value.forEach { item -> if (item is String) array.put(item) }
                    root.put(key, array)
                }
            }
        }
        return root.toString()
    }
}
