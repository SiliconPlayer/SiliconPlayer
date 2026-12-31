package com.flopster101.siliconplayer

internal fun <T> splitIntoColumns(items: List<T>, columnCount: Int): List<List<Pair<Int, T>>> {
    if (items.isEmpty() || columnCount <= 0) return emptyList()
    val columns = columnCount.coerceAtMost(items.size)
    val baseRows = items.size / columns
    val extra = items.size % columns
    var start = 0
    return List(columns) { column ->
        val count = baseRows + if (column < extra) 1 else 0
        val end = start + count
        val slice = (start until end).map { index -> index to items[index] }
        start = end
        slice
    }
}

internal data class RecentTrackDisplay(
    val primaryText: String,
    val includeFilenameInSubtitle: Boolean
)

internal fun buildRecentTrackDisplay(
    title: String,
    artist: String,
    fallback: String
): RecentTrackDisplay {
    val cleanedArtist = formatDisplayArtist(artist)
    return when {
        title.isNotBlank() && cleanedArtist.isNotBlank() -> {
            RecentTrackDisplay(
                primaryText = "$cleanedArtist - $title",
                includeFilenameInSubtitle = true
            )
        }
        title.isNotBlank() -> {
            RecentTrackDisplay(
                primaryText = "(unknown) - $title",
                includeFilenameInSubtitle = true
            )
        }
        artist.isNotBlank() -> {
            RecentTrackDisplay(
                primaryText = fallback,
                includeFilenameInSubtitle = false
            )
        }
        else -> {
            RecentTrackDisplay(
                primaryText = fallback,
                includeFilenameInSubtitle = false
            )
        }
    }
}
