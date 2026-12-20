package com.flopster101.siliconplayer.platform

import com.flopster101.siliconplayer.SiliconCoreBridge
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import org.json.JSONArray
import org.json.JSONObject

class RustAppPreferences private constructor(private val path: String, initial: String) : AppPreferences {
    private val lock = Any()
    private var values = decode(initial)
    private val listeners = CopyOnWriteArrayList<AppPreferences.OnChangeListener>()

    companion object {
        private val stores = mutableMapOf<String, RustAppPreferences>()

        fun open(configDir: File, name: String, legacy: () -> String): RustAppPreferences {
            require(name.isNotBlank() && name.all { it.isLetterOrDigit() || it == '_' || it == '-' })
            val fileName = if (name == "silicon_player_settings") "settings.json" else "$name.json"
            val path = File(configDir, fileName).canonicalPath
            val existing = synchronized(stores) { stores[path] }
            if (existing != null) {
                existing.refresh()
                return existing
            }
            return synchronized(stores) {
                stores.getOrPut(path) {
                    val initial = SiliconCoreBridge.preferencesOpen(path, null)
                        ?: checkNotNull(SiliconCoreBridge.preferencesOpen(path, legacy()))
                    RustAppPreferences(path, initial)
                }
            }
        }

        private fun decode(raw: String): Map<String, Any> {
            val json = JSONObject(raw)
            return json.keys().asSequence().mapNotNull { key ->
                val value = json.get(key)
                if (value == JSONObject.NULL) null else key to when (value) {
                    is JSONArray -> (0 until value.length()).map { value.getString(it) }.toSet()
                    else -> value
                }
            }.toMap()
        }
    }

    private fun refresh() {
        val changed = synchronized(lock) {
            val raw = SiliconCoreBridge.preferencesOpen(path, null) ?: return
            val next = decode(raw)
            val keys = (values.keys + next.keys).filter { values[it] != next[it] }
            values = next
            keys
        }
        changed.forEach { key -> listeners.forEach { it.onPreferenceChanged(this, key) } }
    }

    private fun value(key: String): Any? = synchronized(lock) { values[key] }
    override fun getString(key: String, defValue: String?): String? = value(key)?.let {
        if (it is Set<*>) it.joinToString("\n") else it.toString()
    } ?: defValue
    override fun getInt(key: String, defValue: Int): Int =
        value(key)?.let { (it as? Number)?.toInt() ?: it.toString().toIntOrNull() } ?: defValue
    override fun getBoolean(key: String, defValue: Boolean): Boolean =
        value(key)?.let { (it as? Boolean) ?: it.toString().lowercase().toBooleanStrictOrNull() } ?: defValue
    override fun getFloat(key: String, defValue: Float): Float =
        value(key)?.let { (it as? Number)?.toFloat() ?: it.toString().toFloatOrNull() } ?: defValue
    override fun getLong(key: String, defValue: Long): Long =
        value(key)?.let { (it as? Number)?.toLong() ?: it.toString().toLongOrNull() } ?: defValue
    override fun getStringSet(key: String, defValues: Set<String>?): Set<String>? =
        when (val value = value(key)) {
            is Set<*> -> value.filterIsInstance<String>().toSet()
            is String -> value.split("\n").filter { it.isNotEmpty() }.toSet()
            else -> defValues
        }
    override fun contains(key: String): Boolean = synchronized(lock) { values.containsKey(key) }
    override fun allKeys(): Set<String> = synchronized(lock) { values.keys.toSet() }
    override fun addListener(listener: AppPreferences.OnChangeListener) { listeners.addIfAbsent(listener) }
    override fun removeListener(listener: AppPreferences.OnChangeListener) { listeners.remove(listener) }
    override fun edit(): AppPreferences.Editor = Editor()

    private inner class Editor : AppPreferences.Editor {
        private val changes = JSONObject()
        private var clear = false
        private fun put(key: String, value: Any?): AppPreferences.Editor = apply {
            changes.put(key, value ?: JSONObject.NULL)
        }
        override fun putString(key: String, value: String?) = put(key, value)
        override fun putInt(key: String, value: Int) = put(key, value)
        override fun putBoolean(key: String, value: Boolean) = put(key, value)
        override fun putFloat(key: String, value: Float) = put(key, if (value.isFinite()) value.toDouble() else value.toString())
        override fun putLong(key: String, value: Long) = put(key, value)
        override fun putStringSet(key: String, values: Set<String>?) = put(key, values?.let { JSONArray(it) })
        override fun remove(key: String) = put(key, null)
        override fun clear(): AppPreferences.Editor = apply { clear = true }
        override fun apply() { commit() }
        override fun commit(): Boolean {
            val changedKeys = synchronized(lock) {
                val raw = SiliconCoreBridge.preferencesEdit(path, clear, changes.toString()) ?: return false
                val next = decode(raw)
                val changed = (values.keys + next.keys).filter { values[it] != next[it] }
                values = next
                changed
            }
            changedKeys.forEach { key -> listeners.forEach { it.onPreferenceChanged(this@RustAppPreferences, key) } }
            return true
        }
    }
}
