package com.flopster101.siliconplayer

internal enum class ChannelScopeVisibleElementId(
    val storageId: String,
    val defaultLabel: String,
    val shortLabel: String
) {
    Volume("volume", "Volume", "Vol"),
    EffectPrimary("effect_primary", "Effect", "FX"),
    EffectSecondary("effect_secondary", "Effect 2", "FX2"),
    Chip("chip", "Chip", "Chip"),
    Instrument("instrument", "Instrument", "Inst"),
    Sample("sample", "Sample", "Sample")
}

internal data class ChannelScopeVisibleElementOption(
    val coreId: String,
    val coreLabel: String,
    val elementId: ChannelScopeVisibleElementId,
    val label: String = elementId.defaultLabel
) {
    val storageKey: String
        get() = AppPreferenceKeys.visualizationChannelScopeVisibleElementKey(coreId, elementId.storageId)
}

private fun requiredChannelScopeTextCapabilityBit(elementId: ChannelScopeVisibleElementId): Int {
    return when (elementId) {
        ChannelScopeVisibleElementId.Volume -> ChannelScopeTextCapability.VOLUME
        ChannelScopeVisibleElementId.EffectPrimary,
        ChannelScopeVisibleElementId.EffectSecondary -> ChannelScopeTextCapability.EFFECTS
        ChannelScopeVisibleElementId.Instrument -> ChannelScopeTextCapability.INSTRUMENT
        ChannelScopeVisibleElementId.Sample -> ChannelScopeTextCapability.SAMPLE
        ChannelScopeVisibleElementId.Chip -> 0
    }
}

private fun channelScopeDecoderNameForCoreId(coreId: String): String? {
    return when (coreId) {
        "openmpt" -> DecoderNames.LIB_OPEN_MPT
        "libxmp" -> DecoderNames.LIBXMP
        "furnace" -> DecoderNames.FURNACE
        "gme" -> DecoderNames.GAME_MUSIC_EMU
        "crsid" -> DecoderNames.C_RSID
        "sc68" -> DecoderNames.SC68
        "klystrack" -> DecoderNames.KLYSTRACK
        "hivelytracker" -> DecoderNames.HIVELY_TRACKER
        "dnfamitracker" -> DecoderNames.LIB_DN_FAMITRACKER
        "ayfly" -> DecoderNames.AYFLY
        "uade" -> DecoderNames.UADE
        "libupse" -> DecoderNames.LIB_UPSE
        "viogsf" -> DecoderNames.VIOGSF
        "fluidsynth" -> DecoderNames.FLUID_SYNTH
        else -> null
    }
}

private fun channelScopeVisibleElementOptionCatalog(): List<ChannelScopeVisibleElementOption> {
    return listOf(
        ChannelScopeVisibleElementOption(
            coreId = "openmpt",
            coreLabel = "OpenMPT",
            elementId = ChannelScopeVisibleElementId.Volume
        ),
        ChannelScopeVisibleElementOption(
            coreId = "openmpt",
            coreLabel = "OpenMPT",
            elementId = ChannelScopeVisibleElementId.EffectPrimary
        ),
        ChannelScopeVisibleElementOption(
            coreId = "openmpt",
            coreLabel = "OpenMPT",
            elementId = ChannelScopeVisibleElementId.Instrument
        ),
        ChannelScopeVisibleElementOption(
            coreId = "openmpt",
            coreLabel = "OpenMPT",
            elementId = ChannelScopeVisibleElementId.Sample
        ),
        ChannelScopeVisibleElementOption(
            coreId = "libxmp",
            coreLabel = "libxmp",
            elementId = ChannelScopeVisibleElementId.Volume
        ),
        ChannelScopeVisibleElementOption(
            coreId = "libxmp",
            coreLabel = "libxmp",
            elementId = ChannelScopeVisibleElementId.EffectPrimary
        ),
        ChannelScopeVisibleElementOption(
            coreId = "libxmp",
            coreLabel = "libxmp",
            elementId = ChannelScopeVisibleElementId.Instrument
        ),
        ChannelScopeVisibleElementOption(
            coreId = "libxmp",
            coreLabel = "libxmp",
            elementId = ChannelScopeVisibleElementId.Sample
        ),
        ChannelScopeVisibleElementOption(
            coreId = "furnace",
            coreLabel = "Furnace",
            elementId = ChannelScopeVisibleElementId.Volume
        ),
        ChannelScopeVisibleElementOption(
            coreId = "furnace",
            coreLabel = "Furnace",
            elementId = ChannelScopeVisibleElementId.EffectPrimary
        ),
        ChannelScopeVisibleElementOption(
            coreId = "furnace",
            coreLabel = "Furnace",
            elementId = ChannelScopeVisibleElementId.EffectSecondary
        ),
        ChannelScopeVisibleElementOption(
            coreId = "furnace",
            coreLabel = "Furnace",
            elementId = ChannelScopeVisibleElementId.Instrument
        ),
        ChannelScopeVisibleElementOption(
            coreId = "furnace",
            coreLabel = "Furnace",
            elementId = ChannelScopeVisibleElementId.Sample
        ),
        ChannelScopeVisibleElementOption(
            coreId = "ayfly",
            coreLabel = "AyFly",
            elementId = ChannelScopeVisibleElementId.Volume
        ),
        ChannelScopeVisibleElementOption(
            coreId = "ayfly",
            coreLabel = "AyFly",
            elementId = ChannelScopeVisibleElementId.EffectPrimary
        ),
        ChannelScopeVisibleElementOption(
            coreId = "ayfly",
            coreLabel = "AyFly",
            elementId = ChannelScopeVisibleElementId.Instrument
        ),
        ChannelScopeVisibleElementOption(
            coreId = "ayfly",
            coreLabel = "AyFly",
            elementId = ChannelScopeVisibleElementId.Sample
        ),
        ChannelScopeVisibleElementOption(
            coreId = "gme",
            coreLabel = "Game Music Emu",
            elementId = ChannelScopeVisibleElementId.Volume
        ),
        ChannelScopeVisibleElementOption(
            coreId = "gme",
            coreLabel = "Game Music Emu",
            elementId = ChannelScopeVisibleElementId.Chip
        ),
        ChannelScopeVisibleElementOption(
            coreId = "crsid",
            coreLabel = "cRSID",
            elementId = ChannelScopeVisibleElementId.Chip
        ),
        ChannelScopeVisibleElementOption(
            coreId = "klystrack",
            coreLabel = "Klystrack",
            elementId = ChannelScopeVisibleElementId.Volume
        ),
        ChannelScopeVisibleElementOption(
            coreId = "klystrack",
            coreLabel = "Klystrack",
            elementId = ChannelScopeVisibleElementId.EffectPrimary
        ),
        ChannelScopeVisibleElementOption(
            coreId = "klystrack",
            coreLabel = "Klystrack",
            elementId = ChannelScopeVisibleElementId.Instrument
        ),
        ChannelScopeVisibleElementOption(
            coreId = "hivelytracker",
            coreLabel = "HivelyTracker",
            elementId = ChannelScopeVisibleElementId.Volume
        ),
        ChannelScopeVisibleElementOption(
            coreId = "hivelytracker",
            coreLabel = "HivelyTracker",
            elementId = ChannelScopeVisibleElementId.EffectPrimary,
            label = "Effect 1"
        ),
        ChannelScopeVisibleElementOption(
            coreId = "hivelytracker",
            coreLabel = "HivelyTracker",
            elementId = ChannelScopeVisibleElementId.EffectSecondary,
            label = "Effect 2"
        ),
        ChannelScopeVisibleElementOption(
            coreId = "hivelytracker",
            coreLabel = "HivelyTracker",
            elementId = ChannelScopeVisibleElementId.Instrument
        ),
        ChannelScopeVisibleElementOption(
            coreId = "uade",
            coreLabel = "UADE",
            elementId = ChannelScopeVisibleElementId.Volume
        ),
        ChannelScopeVisibleElementOption(
            coreId = "sc68",
            coreLabel = "SC68",
            elementId = ChannelScopeVisibleElementId.Volume
        ),
        ChannelScopeVisibleElementOption(
            coreId = "dnfamitracker",
            coreLabel = "Dn-FamiTracker",
            elementId = ChannelScopeVisibleElementId.Volume
        ),
        ChannelScopeVisibleElementOption(
            coreId = "dnfamitracker",
            coreLabel = "Dn-FamiTracker",
            elementId = ChannelScopeVisibleElementId.EffectPrimary
        ),
        ChannelScopeVisibleElementOption(
            coreId = "dnfamitracker",
            coreLabel = "Dn-FamiTracker",
            elementId = ChannelScopeVisibleElementId.EffectSecondary
        ),
        ChannelScopeVisibleElementOption(
            coreId = "dnfamitracker",
            coreLabel = "Dn-FamiTracker",
            elementId = ChannelScopeVisibleElementId.Instrument
        ),
        ChannelScopeVisibleElementOption(
            coreId = "dnfamitracker",
            coreLabel = "Dn-FamiTracker",
            elementId = ChannelScopeVisibleElementId.Sample
        ),
        ChannelScopeVisibleElementOption(
            coreId = "fluidsynth",
            coreLabel = "FluidSynth",
            elementId = ChannelScopeVisibleElementId.Volume
        ),
        ChannelScopeVisibleElementOption(
            coreId = "fluidsynth",
            coreLabel = "FluidSynth",
            elementId = ChannelScopeVisibleElementId.EffectPrimary
        ),
        ChannelScopeVisibleElementOption(
            coreId = "fluidsynth",
            coreLabel = "FluidSynth",
            elementId = ChannelScopeVisibleElementId.EffectSecondary
        )
    )
}

// Options actually offered: an element needing decoder text columns is listed
// only when that core reports the matching capability bit. Chip labels come
// from toggle names, which are always real, so they need no bit.
internal fun channelScopeVisibleElementOptions(): List<ChannelScopeVisibleElementOption> {
    return channelScopeVisibleElementOptionCatalog().filter { option ->
        val bit = requiredChannelScopeTextCapabilityBit(option.elementId)
        if (bit == 0) return@filter true
        val decoderName = channelScopeDecoderNameForCoreId(option.coreId) ?: return@filter false
        channelScopeTextCapabilities(decoderName) and bit != 0
    }
}

internal fun defaultChannelScopeVisibleElementSelection(): Set<String> {
    return channelScopeVisibleElementOptions()
        .mapTo(linkedSetOf()) { it.storageKey }
}

internal fun readChannelScopeVisibleElementSelection(prefs: com.flopster101.siliconplayer.platform.AppPreferences): Set<String> {
    val defaults = defaultChannelScopeVisibleElementSelection()
    return channelScopeVisibleElementOptions()
        .mapNotNullTo(linkedSetOf()) { option ->
            if (prefs.getBoolean(option.storageKey, defaults.contains(option.storageKey))) {
                option.storageKey
            } else {
                null
            }
        }
}

internal fun com.flopster101.siliconplayer.platform.AppPreferences.Editor.putChannelScopeVisibleElementSelection(
    selectedStorageKeys: Set<String>
): com.flopster101.siliconplayer.platform.AppPreferences.Editor {
    channelScopeVisibleElementOptions().forEach { option ->
        putBoolean(option.storageKey, selectedStorageKeys.contains(option.storageKey))
    }
    return this
}


internal fun channelScopeVisibleElementsSummary(selectedStorageKeys: Set<String>): String {
    val count = channelScopeVisibleElementOptions()
        .count { selectedStorageKeys.contains(it.storageKey) }
    return when {
        count <= 0 -> "None"
        count == 1 -> "1 selected"
        else -> "$count selected"
    }
}

internal fun channelScopeCoreIdForDecoderName(decoderName: String?): String? {
    return when (pluginNameForCoreName(decoderName)) {
        DecoderNames.LIB_OPEN_MPT -> "openmpt"
        DecoderNames.LIBXMP -> "libxmp"
        DecoderNames.FURNACE -> "furnace"
        DecoderNames.GAME_MUSIC_EMU -> "gme"
        DecoderNames.C_RSID -> "crsid"
        DecoderNames.SC68 -> "sc68"
        DecoderNames.KLYSTRACK -> "klystrack"
        DecoderNames.HIVELY_TRACKER -> "hivelytracker"
        DecoderNames.LIB_DN_FAMITRACKER -> "dnfamitracker"
        DecoderNames.AYFLY -> "ayfly"
        DecoderNames.UADE -> "uade"
        DecoderNames.LIB_UPSE -> "libupse"
        DecoderNames.VIOGSF -> "viogsf"
        DecoderNames.FLUID_SYNTH -> "fluidsynth"
        else -> null
    }
}

internal fun isChannelScopeVisibleElementEnabled(
    selectedStorageKeys: Set<String>,
    decoderName: String?,
    elementId: ChannelScopeVisibleElementId
): Boolean {
    val coreId = channelScopeCoreIdForDecoderName(decoderName) ?: return false
    val bit = requiredChannelScopeTextCapabilityBit(elementId)
    if (bit != 0 && channelScopeTextCapabilities(decoderName) and bit == 0) return false
    val storageKey = AppPreferenceKeys.visualizationChannelScopeVisibleElementKey(
        coreId = coreId,
        elementId = elementId.storageId
    )
    return selectedStorageKeys.contains(storageKey)
}
