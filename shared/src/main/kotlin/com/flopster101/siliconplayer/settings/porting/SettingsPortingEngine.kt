package com.flopster101.siliconplayer.settings.porting

import com.flopster101.siliconplayer.SiliconCoreBridge
import com.flopster101.siliconplayer.platform.AppPreferences
import org.json.JSONArray
import org.json.JSONObject

internal data class PortingSelection(
    val selectedEntryIds: Set<String>
)

internal sealed class ExportResult {
    class Ok(val text: String, val keyCount: Int) : ExportResult()
    class Failed(val message: String) : ExportResult()
}

internal class ImportSkippedItem(
    val sectionLabel: String,
    val entryLabel: String,
    val sectionId: String,
    val entryId: String,
    val key: String,
    val reason: String
)

internal class ImportSectionPreview(
    val sectionId: String,
    val sectionLabel: String,
    val entryId: String,
    val entryLabel: String,
    /** Keys the file carries values for that will be written when confirmed. */
    val toApply: List<Pair<String, PrefType>>,
    /** Keys in this entry that will be reset to default because the file has no value for them. */
    val resetToDefault: List<Pair<String, PrefType>>
)

internal sealed class ImportPreview {
    abstract val meta: PortingFileMeta

    class Ok(
        override val meta: PortingFileMeta,
        val sections: List<ImportSectionPreview>,
        val skipped: List<ImportSkippedItem>
    ) : ImportPreview()

    class Unreadable(override val meta: PortingFileMeta) : ImportPreview()
}

internal object SettingsPortingEngine {
    internal val version get() = PortingFileMeta(
        configVersion = SETTINGS_PORTING_CONFIG_VERSION,
        appVersion = PortingVersionProvider.appVersion,
        appPlatform = PortingPlatformInfo.displayName,
        generatedAt = System.currentTimeMillis()
    )

    fun buildExport(
        prefs: AppPreferences,
        catalog: List<PortingSection>,
        selection: PortingSelection
    ): ExportResult {
        return runCatching {
            val meta = version
            val result = JSONObject(
                SiliconCoreBridge.portingBuildExport(
                    configVersion = meta.configVersion,
                    appVersion = meta.appVersion,
                    appPlatform = meta.appPlatform,
                    generatedAt = meta.generatedAt,
                    catalogJson = catalogToJson(catalog),
                    valuesJson = prefsValuesJson(prefs, catalog),
                    selectionJson = JSONArray(selection.selectedEntryIds.toList()).toString()
                )
            )
            val text = result.optString("text", "")
            if (text.isBlank()) {
                ExportResult.Failed("Export failed")
            } else {
                ExportResult.Ok(text = text, keyCount = result.optInt("keyCount", 0))
            }
        }.getOrElse { error ->
            ExportResult.Failed(error.message ?: "Export failed")
        }
    }

    fun prepareImport(
        prefs: AppPreferences,
        catalog: List<PortingSection>,
        text: String,
        platform: PortingPlatformFamily
    ): ImportPreview {
        val preview = runCatching {
            JSONObject(SiliconCoreBridge.portingPrepareImport(catalogToJson(catalog), text))
        }.getOrNull() ?: return ImportPreview.Unreadable(PortingFileMeta(-1, "", "", 0))
        if (preview.optBoolean("unreadable", true)) {
            return ImportPreview.Unreadable(PortingFileMeta(-1, "", "", 0))
        }
        val metaJson = preview.optJSONObject("meta") ?: JSONObject()
        val meta = PortingFileMeta(
            configVersion = metaJson.optInt("configVersion", -1),
            appVersion = metaJson.optString("appVersion", ""),
            appPlatform = metaJson.optString("appPlatform", ""),
            generatedAt = metaJson.optLong("generatedAt", 0L)
        )
        val sectionByEntry = buildEntryMap(catalog)
        val items = parseDocumentItems(text)

        val skipped = mutableListOf<ImportSkippedItem>()
        preview.optJSONArray("skipped")?.let { array ->
            for (i in 0 until array.length()) {
                array.optJSONObject(i)?.let { skipped += skippedItemFromJson(it) }
            }
        }
        val sections = mutableListOf<ImportSectionPreview>()
        preview.optJSONArray("sections")?.let { array ->
            for (i in 0 until array.length()) {
                val section = array.optJSONObject(i) ?: continue
                val entryId = section.optString("entryId", "")
                val located = sectionByEntry[entryId] ?: continue
                val toApply = mutableListOf<Pair<String, PrefType>>()
                val resetToDefault = mutableListOf<Pair<String, PrefType>>()
                section.optJSONArray("resetToDefault")?.let { list ->
                    for (j in 0 until list.length()) {
                        val pair = list.optJSONArray(j) ?: continue
                        val key = pair.optString(0, "")
                        val type = typeFromTag(pair.optString(1, ""))
                        resetToDefault += key to type
                    }
                }
                section.optJSONArray("toApply")?.let { list ->
                    for (j in 0 until list.length()) {
                        val pair = list.optJSONArray(j) ?: continue
                        val key = pair.optString(0, "")
                        val type = typeFromTag(pair.optString(1, ""))
                        val rawValue = items.firstOrNull { it.entryId == entryId && it.key == key }
                        if (!located.second.isKeyImportable(key, type, rawValue?.value, platform)) {
                            skipped += ImportSkippedItem(
                                located.first.label,
                                located.second.label,
                                located.first.id,
                                entryId,
                                key,
                                "Not available on ${platform.name.lowercase()}"
                            )
                            continue
                        }
                        toApply += key to type
                    }
                }
                val reset = resetToDefault.filter { it.first !in toApply.map { pair -> pair.first } }
                sections += ImportSectionPreview(
                    sectionId = section.optString("sectionId", ""),
                    sectionLabel = section.optString("sectionLabel", ""),
                    entryId = entryId,
                    entryLabel = section.optString("entryLabel", ""),
                    toApply = toApply,
                    resetToDefault = reset
                )
            }
        }
        return ImportPreview.Ok(meta, sections, skipped)
    }

    fun applyImport(
        prefs: AppPreferences,
        catalog: List<PortingSection>,
        text: String,
        selection: PortingSelection,
        platform: PortingPlatformFamily
    ): List<ImportSkippedItem> {
        val sectionByEntry = buildEntryMap(catalog)
        val items = parseDocumentItems(text)
        val plan = runCatching {
            JSONObject(
                SiliconCoreBridge.portingApplyImport(
                    catalogToJson(catalog),
                    text,
                    JSONArray(selection.selectedEntryIds.toList()).toString()
                )
            )
        }.getOrNull() ?: return emptyList()

        val skipped = mutableListOf<ImportSkippedItem>()
        val blockedKeysByEntry = mutableMapOf<String, MutableSet<String>>()
        val editor = prefs.edit()

        plan.optJSONArray("skipped")?.let { array ->
            for (i in 0 until array.length()) {
                array.optJSONObject(i)?.let { skipped += skippedItemFromJson(it) }
            }
        }
        plan.optJSONArray("writes")?.let { array ->
            for (i in 0 until array.length()) {
                val write = array.optJSONObject(i) ?: continue
                val entryId = write.optString("entryId", "")
                val key = write.optString("key", "")
                val type = typeFromTag(write.optString("t", ""))
                val located = sectionByEntry[entryId] ?: continue
                val rawValue = items.firstOrNull { it.entryId == entryId && it.key == key }?.value
                if (!located.second.isKeyImportable(key, type, rawValue, platform)) {
                    skipped += ImportSkippedItem(
                        located.first.label,
                        located.second.label,
                        located.first.id,
                        entryId,
                        key,
                        "Not available on ${platform.name.lowercase()}"
                    )
                    blockedKeysByEntry.getOrPut(entryId) { mutableSetOf() }.add(key)
                    continue
                }
                val value = jsonValueToKotlin(type, write.opt("value"))
                type.write(editor, key, value)
            }
        }
        plan.optJSONArray("removes")?.let { array ->
            for (i in 0 until array.length()) {
                val key = array.optString(i, "")
                if (key.isEmpty()) continue
                val entryId = selection.selectedEntryIds.firstOrNull { id ->
                    sectionByEntry[id]?.second?.keys?.any { it.key == key } == true
                } ?: continue
                if (blockedKeysByEntry[entryId]?.contains(key) == true) continue
                editor.remove(key)
            }
        }
        editor.apply()
        return skipped
    }

    private data class DocumentItem(
        val entryId: String,
        val key: String,
        val malformed: Boolean,
        val reason: String,
        val type: PrefType,
        val value: Any?
    )

    private fun parseDocumentItems(text: String): List<DocumentItem> {
        val parsed = runCatching { JSONObject(SiliconCoreBridge.portingParseDocument(text)) }.getOrNull()
            ?: return emptyList()
        if (!parsed.optBoolean("ok", false)) return emptyList()
        val items = mutableListOf<DocumentItem>()
        parsed.optJSONArray("items")?.let { array ->
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val entryId = item.optString("entryId", "")
                val key = item.optString("key", "")
                if (item.optBoolean("malformed", false)) {
                    items += DocumentItem(
                        entryId = entryId,
                        key = key,
                        malformed = true,
                        reason = item.optString("reason", ""),
                        type = PrefType.String,
                        value = null
                    )
                } else {
                    val type = typeFromTag(item.optString("t", ""))
                    items += DocumentItem(
                        entryId = entryId,
                        key = key,
                        malformed = false,
                        reason = "",
                        type = type,
                        value = jsonValueToKotlin(type, item.opt("v"))
                    )
                }
            }
        }
        return items
    }

    private fun skippedItemFromJson(json: JSONObject): ImportSkippedItem =
        ImportSkippedItem(
            sectionLabel = json.optString("sectionLabel", ""),
            entryLabel = json.optString("entryLabel", ""),
            sectionId = json.optString("sectionId", ""),
            entryId = json.optString("entryId", ""),
            key = json.optString("key", ""),
            reason = json.optString("reason", "")
        )

    private fun catalogToJson(catalog: List<PortingSection>): String {
        val sections = JSONArray()
        val entries = JSONArray()
        for (section in catalog) {
            sections.put(JSONObject().put("id", section.id).put("label", section.label))
            for (holder in flattenNodes(section.children)) {
                val entry = holder.entry
                val keys = JSONArray()
                for (kv in entry.keys) {
                    keys.put(
                        JSONObject()
                            .put("key", kv.key)
                            .put("t", kv.type.tag)
                            .put("default", defaultToJson(kv.type, kv.default(EmptyPreferences)))
                            .put("onlyWhenSet", kv.onlyWhenSet)
                    )
                }
                entries.put(
                    JSONObject()
                        .put("id", entry.id)
                        .put("label", entry.label)
                        .put("sectionId", section.id)
                        .put("keys", keys)
                        .put("dynamic", entry.dynamicKey != null)
                )
            }
        }
        return JSONObject().put("sections", sections).put("entries", entries).toString()
    }

    private fun defaultToJson(type: PrefType, value: Any?): Any = when (type) {
        PrefType.StringSet -> JSONArray((value as? Set<*>)?.filterIsInstance<String>().orEmpty())
        PrefType.Float -> (value as? Number)?.toDouble() ?: 0.0
        else -> value ?: JSONObject.NULL
    }

    private fun prefsValuesJson(prefs: AppPreferences, catalog: List<PortingSection>): String {
        val values = JSONObject()
        for (holder in flattenEntries(catalog)) {
            for (kv in holder.entry.keys) {
                val current = readTyped(prefs, kv.type, kv.key, kv.default(prefs))
                if (current == null) continue
                values.put(kv.key, if (kv.type == PrefType.Float) (current as Number).toDouble() else current)
            }
        }
        return values.toString()
    }

    private fun typeFromTag(tag: String): PrefType =
        PrefType.entries.firstOrNull { it.tag == tag } ?: PrefType.String

    private fun jsonValueToKotlin(type: PrefType, raw: Any?): Any? = when (type) {
        PrefType.Int -> (raw as? Number)?.toInt()
        PrefType.Long -> (raw as? Number)?.toLong()
        PrefType.Float -> (raw as? Number)?.toFloat()
        PrefType.Boolean -> raw as? Boolean
        PrefType.String -> raw as? String
        PrefType.StringSet -> (raw as? JSONArray)?.let { array ->
            val set = LinkedHashSet<String>()
            for (i in 0 until array.length()) {
                val item = array.opt(i)
                if (item is String) set += item
            }
            set
        }
    }

    private fun buildEntryMap(
        catalog: List<PortingSection>
    ): Map<String, Pair<PortingSection, PortingEntry>> {
        val map = LinkedHashMap<String, Pair<PortingSection, PortingEntry>>()
        for (section in catalog) {
            flattenNodes(section.children).forEach { holder ->
                map[holder.entry.id] = section to holder.entry
            }
        }
        return map
    }

    private fun flattenEntries(catalog: List<PortingSection>): List<PortingNode.EntryHolder> =
        catalog.flatMap { flattenNodes(it.children) }

    private fun flattenNodes(
        nodes: List<PortingNode>
    ): List<PortingNode.EntryHolder> =
        nodes.flatMap { node ->
            when (node) {
                is PortingNode.Label -> emptyList()
                is PortingNode.EntryHolder -> listOf(node) + flattenNodes(node.children)
            }
        }

    // A value can be stored under an older type, and the typed getter then
    // throws; skip that key instead of failing the whole export.
    private fun readTyped(prefs: AppPreferences, type: PrefType, key: String, default: Any): Any? = try {
        when (type) {
            PrefType.Int -> prefs.getInt(key, default as Int)
            PrefType.Long -> prefs.getLong(key, default as Long)
            PrefType.Float -> prefs.getFloat(key, default as Float)
            PrefType.Boolean -> prefs.getBoolean(key, default as Boolean)
            PrefType.String -> prefs.getString(key, default as? String)
            PrefType.StringSet -> prefs.getStringSet(key, (default as? Set<*>)?.filterIsInstance<String>()?.toSet())
        }
    } catch (_: ClassCastException) {
        null
    }

    private object EmptyPreferences : AppPreferences {
        override fun getString(key: String, defValue: String?): String? = defValue
        override fun getInt(key: String, defValue: Int): Int = defValue
        override fun getBoolean(key: String, defValue: Boolean): Boolean = defValue
        override fun getFloat(key: String, defValue: Float): Float = defValue
        override fun getLong(key: String, defValue: Long): Long = defValue
        override fun getStringSet(key: String, defValues: Set<String>?): Set<String>? = defValues
        override fun contains(key: String): Boolean = false
        override fun allKeys(): Set<String> = emptySet()
        override fun edit(): AppPreferences.Editor = throw UnsupportedOperationException()
        override fun addListener(listener: AppPreferences.OnChangeListener) {}
        override fun removeListener(listener: AppPreferences.OnChangeListener) {}
    }
}

internal object PortingVersionProvider {
    var appVersion: String = "dev"
}
