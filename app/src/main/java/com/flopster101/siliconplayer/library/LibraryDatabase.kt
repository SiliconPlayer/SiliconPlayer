package com.flopster101.siliconplayer.library

import android.content.Context

internal typealias LibraryTrackDao = RustLibraryDatabase
internal typealias LibrarySourceDao = RustLibraryDatabase

internal class LibraryDatabase private constructor(private val database: RustLibraryDatabase) {
    fun trackDao(): LibraryTrackDao = database
    fun sourceDao(): LibrarySourceDao = database

    companion object {
        fun get(context: Context): LibraryDatabase = LibraryDatabase(
            RustLibraryDatabase(context.applicationContext.getDatabasePath("library.db"))
        )
    }
}
