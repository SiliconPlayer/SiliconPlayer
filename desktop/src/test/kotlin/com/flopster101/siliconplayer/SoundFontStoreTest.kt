package com.flopster101.siliconplayer

import com.flopster101.siliconplayer.platform.AppPreferences
import com.flopster101.siliconplayer.soundfont.SoundFontEntry
import com.flopster101.siliconplayer.soundfont.SoundFontStore
import com.flopster101.siliconplayer.soundfont.readSoundFontDetails
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundFontStoreTest {

    private class FakePrefs : AppPreferences {
        val values = mutableMapOf<String, Any>()
        val strings = mutableMapOf<String, String?>()
        override fun getString(key: String, defValue: String?): String? = strings.getOrDefault(key, defValue)
        override fun getInt(key: String, defValue: Int): Int = values.getOrDefault(key, defValue) as Int
        override fun getBoolean(key: String, defValue: Boolean): Boolean = values.getOrDefault(key, defValue) as Boolean
        override fun getFloat(key: String, defValue: Float): Float = values.getOrDefault(key, defValue) as Float
        override fun getLong(key: String, defValue: Long): Long = values.getOrDefault(key, defValue) as Long
        override fun getStringSet(key: String, defValues: Set<String>?): Set<String>? = defValues
        override fun contains(key: String): Boolean = values.containsKey(key) || strings.containsKey(key)
        override fun allKeys(): Set<String> = values.keys + strings.keys
        override fun edit(): AppPreferences.Editor = FakeEditor()
        override fun addListener(listener: AppPreferences.OnChangeListener) {}
        override fun removeListener(listener: AppPreferences.OnChangeListener) {}

        private inner class FakeEditor : AppPreferences.Editor {
            override fun putString(key: String, value: String?): AppPreferences.Editor {
                if (value == null) strings.remove(key) else strings[key] = value
                return this
            }
            override fun putInt(key: String, value: Int): AppPreferences.Editor { values[key] = value; return this }
            override fun putBoolean(key: String, value: Boolean): AppPreferences.Editor { values[key] = value; return this }
            override fun putFloat(key: String, value: Float): AppPreferences.Editor { values[key] = value; return this }
            override fun putLong(key: String, value: Long): AppPreferences.Editor { values[key] = value; return this }
            override fun putStringSet(key: String, values: Set<String>?): AppPreferences.Editor = this
            override fun remove(key: String): AppPreferences.Editor {
                values.remove(key); strings.remove(key)
                return this
            }
            override fun clear(): AppPreferences.Editor { values.clear(); strings.clear(); return this }
            override fun apply() {}
            override fun commit(): Boolean = true
        }
    }

    @Test
    fun roundTripsOrderAndFlags() {
        val prefs = FakePrefs()
        val first = "/tmp/sf-test/first.sf2"
        val second = "/tmp/sf-test/second.sf3"
        SoundFontStore.save(
            prefs,
            listOf(
                SoundFontEntry(first, "First", 120, true),
                SoundFontEntry(second, "Second", 80, false)
            )
        )
        val loaded = SoundFontStore.load(prefs)
        assertEquals(2, loaded.size)
        assertEquals(first, loaded[0].file)
        assertEquals(120, loaded[0].gainPercent)
        assertFalse(loaded[1].enabled)
        assertEquals("SF3", loaded[1].formatLabel)
    }

    @Test
    fun activePathsFollowPriorityAndSkipDisabled() {
        val dir = Files.createTempDirectory("sf-store").toFile()
        try {
            val usable = File(dir, "usable.sf2").apply { writeBytes(ByteArray(64)) }
            val disabled = File(dir, "disabled.sf2").apply { writeBytes(ByteArray(64)) }
            val missing = File(dir, "missing.sf2")
            val prefs = FakePrefs()
            SoundFontStore.save(
                prefs,
                listOf(
                    SoundFontEntry(missing.absolutePath, "Missing"),
                    SoundFontEntry(disabled.absolutePath, "Off", 100, false),
                    SoundFontEntry(usable.absolutePath, "Usable")
                )
            )
            assertEquals(listOf(usable.absolutePath), SoundFontStore.activePaths(prefs))
            assertTrue(SoundFontStore.hasActiveSoundFont(prefs))

            SoundFontStore.moveToFront(prefs, usable.absolutePath)
            assertEquals(usable.absolutePath, SoundFontStore.load(prefs).first().file)

            SoundFontStore.remove(prefs, usable.absolutePath)
            assertFalse(SoundFontStore.hasActiveSoundFont(prefs))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun clearEmptiesTheList() {
        val dir = Files.createTempDirectory("sf-clear").toFile()
        try {
            val first = File(dir, "one.sf2").apply { writeBytes(ByteArray(64)) }
            val second = File(dir, "two.sf2").apply { writeBytes(ByteArray(64)) }
            val downloads = File(dir, "downloads").apply { mkdirs() }
            val downloaded = File(downloads, "downloaded.sf2").apply { writeBytes(ByteArray(64)) }
            val prefs = FakePrefs()
            SoundFontStore.save(
                prefs,
                listOf(
                    SoundFontEntry(first.absolutePath, "One"),
                    SoundFontEntry(downloaded.absolutePath, "Downloaded")
                )
            )

            SoundFontStore.clear(prefs, downloads)

            assertTrue(SoundFontStore.load(prefs).isEmpty())
            assertFalse(SoundFontStore.hasActiveSoundFont(prefs))
            assertFalse(downloaded.exists())
            assertTrue(first.exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun addKeepsTheFileNameAndPrefersTheEmbeddedTitle() {
        val dir = Files.createTempDirectory("sf-add").toFile()
        try {
            val named = File(dir, "my-collection-v2.sf2").apply {
                writeBytes(fakeSoundFont(presetRecords = 2, title = "GeneralUser GS v1.471"))
            }
            val plain = File(dir, "plain.sf2").apply { writeBytes(fakeSoundFont(presetRecords = 2)) }
            val prefs = FakePrefs()

            SoundFontStore.add(prefs, named.absolutePath)
            SoundFontStore.add(prefs, plain.absolutePath)

            val entries = SoundFontStore.load(prefs)
            assertEquals(named.absolutePath, entries[0].file)
            assertEquals("GeneralUser GS v1.471", entries[0].label)
            assertEquals("plain", entries[1].label)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun readsPresetCountFromPhdr() {
        val dir = Files.createTempDirectory("sf-phdr").toFile()
        try {
            val file = File(dir, "probe.sf2")
            file.writeBytes(fakeSoundFont(presetRecords = 3))
            val details = readSoundFontDetails(file)
            assertNotNull(details)
            assertEquals(2, details!!.presetCount)
            assertEquals(file.length(), details.sizeBytes)
        } finally {
            dir.deleteRecursively()
        }
    }

    // Minimal RIFF/sfbk skeleton: a LIST pdta holding a phdr with N records,
    // plus a LIST INFO holding the INAM title.
    private fun fakeSoundFont(presetRecords: Int, title: String = ""): ByteArray {
        val phdr = ByteArray(presetRecords * 38)
        val pdtaBody = "pdta".toByteArray(Charsets.US_ASCII) +
            "phdr".toByteArray(Charsets.US_ASCII) + le32(phdr.size) + phdr
        val pdta = "LIST".toByteArray(Charsets.US_ASCII) + le32(pdtaBody.size) + pdtaBody
        val nam = title.toByteArray(Charsets.ISO_8859_1)
        val infoBody = if (nam.isEmpty()) {
            ByteArray(0)
        } else {
            "INFO".toByteArray(Charsets.US_ASCII) +
                "INAM".toByteArray(Charsets.US_ASCII) + le32(nam.size) + nam
        }
        val info = if (infoBody.isEmpty()) {
            ByteArray(0)
        } else {
            "LIST".toByteArray(Charsets.US_ASCII) + le32(infoBody.size) + infoBody
        }
        val body = "sfbk".toByteArray(Charsets.US_ASCII) + info + pdta
        return "RIFF".toByteArray(Charsets.US_ASCII) + le32(body.size) + body
    }

    private fun le32(value: Int): ByteArray = byteArrayOf(
        (value and 0xFF).toByte(),
        ((value shr 8) and 0xFF).toByte(),
        ((value shr 16) and 0xFF).toByte(),
        ((value shr 24) and 0xFF).toByte()
    )
}
