package com.flopster101.siliconplayer

import java.io.File

internal fun parsePlaylistFileDocument(
    file: File,
    sourceIdHint: String?
): ParsedPlaylistDocument? {
    return runCatching {
        parsePlaylistDocument(file = file, sourceIdHint = sourceIdHint)
    }.getOrNull()
}
