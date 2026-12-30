package com.flopster101.siliconplayer.platform

import com.flopster101.siliconplayer.SiliconCoreBridge
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import org.json.JSONArray
import org.json.JSONObject

class RustAppPreferences private constructor(private val path: String, initial: String) : AppPreferences {
    private val lock = Any()
    private val ioLock = ReentrantLock()
    private var values = decode(initial)
    private val pending = mutableListOf<Mutation>()
    private var writing = false
    private val refreshing = AtomicBoolean(false)
    private val lastRefreshMs = AtomicLong(System.currentTimeMillis())
    private val listeners = CopyOnWriteArrayList<AppPreferences.OnChangeListener>()

    companion object {
        private val stores = mutableMapOf<String, RustAppPreferences>()
        private val writers = Executors.newCachedThreadPool { task ->
            Thread(task, "silicon-preferences").apply { isDaemon = true }
        }

        fun flushPendingWrites(): Boolean {
            val snapshot = synchronized(stores) { stores.values.toList() }
            return snapshot.map { it.flush() }.all { it }
        }

        fun open(configDir: File, name: String, legacy: () -> String): RustAppPreferences {
            require(name.isNotBlank() && name.all { it.isLetterOrDigit() || it == '_' || it == '-' })
            val fileName = if (name == "silicon_player_settings") "settings.json" else "$name.json"
            val path = File(configDir, fileName).canonicalPath
            val existing = synchronized(stores) { stores[path] }
            if (existing != null) {
                existing.scheduleRefresh()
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

    private class Mutation(
        val clear: Boolean,
        val changes: Map<String, Any?>,
        synchronous: Boolean
    ) {
        val completion = if (synchronous) CountDownLatch(1) else null
        var success = false

        fun applyTo(target: MutableMap<String, Any>) {
            if (clear) target.clear()
            changes.forEach { (key, value) ->
                if (value == null) target.remove(key) else target[key] = value
            }
        }
    }

    private fun updateValues(next: Map<String, Any>, keys: Set<String> = values.keys + next.keys): List<String> {
        val changed = keys.filter { key ->
            val before = values[key]
            val after = next[key]
            if (before == after) {
                false
            } else if (before is Number && after is Number) {
                before.toString().toBigDecimal().compareTo(after.toString().toBigDecimal()) != 0
            } else {
                true
            }
        }
        values = next
        return changed
    }

    private fun notifyChanged(keys: List<String>) {
        keys.forEach { key -> listeners.forEach { it.onPreferenceChanged(this, key) } }
    }

    private fun scheduleRefresh() {
        val now = System.currentTimeMillis()
        if (now - lastRefreshMs.get() < 5000L) return
        if (!refreshing.compareAndSet(false, true)) return
        writers.execute {
            try {
                lastRefreshMs.set(System.currentTimeMillis())
                refresh()
            } finally {
                refreshing.set(false)
            }
        }
    }

    private fun refresh() {
        if (!ioLock.tryLock()) return
        val changed = try {
            if (synchronized(lock) { pending.isNotEmpty() }) return
            val raw = SiliconCoreBridge.preferencesOpen(path, null) ?: return
            synchronized(lock) {
                val next = decode(raw).toMutableMap()
                pending.forEach { it.applyTo(next) }
                updateValues(next)
            }
        } finally {
            ioLock.unlock()
        }
        notifyChanged(changed)
    }

    private fun scheduleWrite() {
        if (!writing && pending.isNotEmpty()) {
            writing = true
            writers.execute(::writePending)
        }
    }

    private fun writePending() {
        val changed = ioLock.withLock {
            val batch = synchronized(lock) { pending.toList() }
            val changes = linkedMapOf<String, Any?>()
            var clear = false
            batch.forEach { mutation ->
                if (mutation.clear) {
                    clear = true
                    changes.clear()
                }
                changes.putAll(mutation.changes)
            }
            val persisted = try {
                val json = JSONObject()
                changes.forEach { (key, value) ->
                    json.put(key, when (value) {
                        is Set<*> -> JSONArray(value)
                        null -> JSONObject.NULL
                        else -> value
                    })
                }
                SiliconCoreBridge.preferencesEdit(path, clear, json.toString())?.let(::decode)
            } catch (error: Exception) {
                System.err.println("Failed to save preferences: ${error.message}")
                null
            }
            synchronized(lock) {
                writing = false
                if (persisted == null) {
                    System.err.println("Failed to persist Rust preferences")
                    pending.forEach { it.completion?.countDown() }
                    return
                }
                pending.subList(0, batch.size).clear()
                val next = persisted.toMutableMap()
                pending.forEach { it.applyTo(next) }
                val keys = updateValues(next)
                batch.forEach {
                    it.completion?.let { completion ->
                        if (completion.count == 1L) {
                            it.success = true
                            completion.countDown()
                        }
                    }
                }
                scheduleWrite()
                keys
            }
        }
        notifyChanged(changed)
    }

    private fun flush(): Boolean {
        val mutation = synchronized(lock) {
            if (pending.isEmpty()) return true
            Mutation(false, emptyMap(), synchronous = true).also {
                pending.add(it)
                scheduleWrite()
            }
        }
        mutation.completion!!.await()
        return mutation.success
    }

    private fun submit(mutation: Mutation): Boolean {
        val changed = synchronized(lock) {
            val next = values.toMutableMap()
            mutation.applyTo(next)
            val keys = updateValues(next, if (mutation.clear) values.keys + next.keys else mutation.changes.keys)
            pending.add(mutation)
            scheduleWrite()
            keys
        }
        mutation.completion?.await()
        notifyChanged(changed)
        return mutation.completion == null || mutation.success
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
        private val changes = linkedMapOf<String, Any?>()
        private var clear = false
        private fun put(key: String, value: Any?): AppPreferences.Editor = apply {
            changes[key] = value
        }
        override fun putString(key: String, value: String?) = put(key, value)
        override fun putInt(key: String, value: Int) = put(key, value)
        override fun putBoolean(key: String, value: Boolean) = put(key, value)
        override fun putFloat(key: String, value: Float) = put(key, if (value.isFinite()) value.toDouble() else value.toString())
        override fun putLong(key: String, value: Long) = put(key, value)
        override fun putStringSet(key: String, values: Set<String>?) = put(key, values?.toSet())
        override fun remove(key: String) = put(key, null)
        override fun clear(): AppPreferences.Editor = apply { clear = true }
        override fun apply() {
            submit(Mutation(clear, changes.toMap(), synchronous = false))
        }
        override fun commit(): Boolean =
            submit(Mutation(clear, changes.toMap(), synchronous = true))
    }
}
