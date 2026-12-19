package com.flopster101.siliconplayer.export

import com.flopster101.siliconplayer.SiliconCoreBridge
import org.json.JSONArray
import org.json.JSONObject

internal fun exportModelCall(op: String, args: JSONObject): String =
    SiliconCoreBridge.exportModelCall(op, args.toString())

private fun parseModelValue(raw: String): Any? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty() || trimmed == "null") return null
    val wrapper = JSONArray("[$trimmed]")
    if (wrapper.isNull(0)) return null
    return wrapper.get(0)
}

internal fun exportModelString(op: String, args: JSONObject): String? =
    parseModelValue(exportModelCall(op, args)) as? String

internal fun exportModelStringList(op: String, args: JSONObject): List<String> =
    (parseModelValue(exportModelCall(op, args)) as? JSONArray)
        ?.let { array -> (0 until array.length()).mapNotNull { array.optString(it).takeIf { _ -> !array.isNull(it) } } }
        .orEmpty()

internal fun exportModelLong(op: String, args: JSONObject): Long? =
    (parseModelValue(exportModelCall(op, args)) as? Number)?.toLong()

internal fun exportModelLongList(op: String, args: JSONObject): List<Long> =
    (parseModelValue(exportModelCall(op, args)) as? JSONArray)
        ?.let { array -> (0 until array.length()).map { array.optLong(it) } }
        .orEmpty()

internal fun exportModelBool(op: String, args: JSONObject): Boolean =
    parseModelValue(exportModelCall(op, args)) as? Boolean ?: false

internal fun exportModelObject(op: String, args: JSONObject): JSONObject? =
    parseModelValue(exportModelCall(op, args)) as? JSONObject

internal fun parseModelDouble(op: String, args: JSONObject): Double? =
    (parseModelValue(exportModelCall(op, args)) as? Number)?.toDouble()
