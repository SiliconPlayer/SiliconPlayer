package com.flopster101.siliconplayer

import java.io.File

val trackerModuleExtensions = setOf(
    "mod", "xm", "it", "s3m", "mptm", "mtm", "stm", "ult", "ptm", "okt",
    "amf", "ams", "dbm", "dmf", "dsm", "far", "gdm", "imf", "j2b", "med",
    "mdl", "mt2", "nst", "psm", "umx", "669", "mo3", "wow", "ice"
)

const val REPEAT_CAP_TRACK = 1 shl 0
const val REPEAT_CAP_LOOP_POINT = 1 shl 1
const val REPEAT_CAP_ALL = REPEAT_CAP_TRACK or REPEAT_CAP_LOOP_POINT

enum class RepeatMode(
    val storageValue: String,
    val label: String,
) {
    None(
        storageValue = "none",
        label = "No repeat",
    ),
    Track(
        storageValue = "track",
        label = "Repeat track",
    ),
    Subtune(
        storageValue = "subtune",
        label = "Repeat subtune",
    ),
    Playlist(
        storageValue = "playlist",
        label = "Repeat playlist",
    ),
    LoopPoint(
        storageValue = "loop_point",
        label = "Repeat at loop point",
    );

    // Engine setRepeatMode value (0..3); Playlist is UI-level so native sees no-repeat.
    val nativeValue: Int
        get() = SiliconCoreBridge.playbackRepeatNativeValue(storageValue)

    companion object {
        fun fromStorage(value: String?): RepeatMode {
            val storage = SiliconCoreBridge.playbackRepeatFromStorage(value)
            return entries.firstOrNull { it.storageValue == storage } ?: None
        }
    }
}

data class RepeatCapabilities(
    val supportsLoopPointRepeat: Boolean
)

// Sequenced formats that can carry their own loop markers.
private val loopPointExtensions = trackerModuleExtensions + setOf("mid", "midi", "rmi", "kar")

fun repeatCapabilitiesForFile(file: File?): RepeatCapabilities {
    val extension = file?.extension?.lowercase().orEmpty()
    return RepeatCapabilities(
        supportsLoopPointRepeat = extension in loopPointExtensions
    )
}

fun availableRepeatModesForFile(file: File?): List<RepeatMode> {
    return availableRepeatModesForFlags(repeatModeCapabilitiesFlagsForFileFallback(file))
}

fun repeatModeCapabilitiesFlagsForFileFallback(file: File?): Int {
    return SiliconCoreBridge.playbackRepeatFlagsForExtension(file?.extension)
}

fun availableRepeatModesForFlags(
    flags: Int,
    includeSubtuneRepeat: Boolean = false,
    includeTrackRepeat: Boolean = true
): List<RepeatMode> {
    val json = SiliconCoreBridge.playbackRepeatAvailableModesJson(
        flags,
        includeSubtuneRepeat,
        includeTrackRepeat
    )
    return parseRepeatModeList(json)
}

fun resolveRepeatModeForFile(preferredMode: RepeatMode, file: File?): RepeatMode {
    return resolveRepeatModeForFlags(preferredMode, repeatModeCapabilitiesFlagsForFileFallback(file))
}

// Preferred mode resolved against live decoder caps; subtune repeat only
// offered for multi-subtune tracks. Shared with Android's track-load path.
fun resolveActiveRepeatMode(
    preferredRepeatMode: RepeatMode,
    repeatModeCapabilitiesFlags: Int,
    includeSubtuneRepeat: Boolean = false,
    includeTrackRepeat: Boolean = true
): RepeatMode {
    return resolveRepeatModeForFlags(
        preferredRepeatMode,
        repeatModeCapabilitiesFlags,
        includeSubtuneRepeat,
        includeTrackRepeat
    )
}

// Next mode in the cycle order, or null when the list is empty.
fun cycleRepeatModeValue(
    activeRepeatMode: RepeatMode,
    repeatModeCapabilitiesFlags: Int,
    includeSubtuneRepeat: Boolean = false,
    includeTrackRepeat: Boolean = true
): RepeatMode? {
    val storage = SiliconCoreBridge.playbackRepeatCycle(
        activeRepeatMode.storageValue,
        repeatModeCapabilitiesFlags,
        includeSubtuneRepeat,
        includeTrackRepeat
    ) ?: return null
    return RepeatMode.fromStorage(storage)
}

fun resolveRepeatModeForFlags(
    preferredMode: RepeatMode,
    flags: Int,
    includeSubtuneRepeat: Boolean = false,
    includeTrackRepeat: Boolean = true
): RepeatMode {
    val storage = SiliconCoreBridge.playbackRepeatResolveForFlags(
        preferredMode.storageValue,
        flags,
        includeSubtuneRepeat,
        includeTrackRepeat
    )
    return RepeatMode.fromStorage(storage)
}

private fun parseRepeatModeList(json: String): List<RepeatMode> {
    if (json.isBlank()) return emptyList()
    val array = org.json.JSONArray(json)
    return buildList {
        for (index in 0 until array.length()) {
            add(RepeatMode.fromStorage(array.optString(index)))
        }
    }
}
