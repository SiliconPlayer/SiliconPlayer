package com.flopster101.siliconplayer.ui.xml.settings

import com.flopster101.siliconplayer.AboutCatalog
import com.flopster101.siliconplayer.AboutEntity
import com.flopster101.siliconplayer.AdPlugConfig
import com.flopster101.siliconplayer.AdPlugDefaults
import com.flopster101.siliconplayer.AdPlugOptionKeys
import com.flopster101.siliconplayer.AppDefaults
import com.flopster101.siliconplayer.AppPreferenceKeys
import com.flopster101.siliconplayer.AyflyConfig
import com.flopster101.siliconplayer.AyflyDefaults
import com.flopster101.siliconplayer.AyflyOptionKeys
import com.flopster101.siliconplayer.CorePreferenceKeys
import com.flopster101.siliconplayer.CrsidConfig
import com.flopster101.siliconplayer.CrsidDefaults
import com.flopster101.siliconplayer.CrsidOptionKeys
import com.flopster101.siliconplayer.DecoderNames
import com.flopster101.siliconplayer.DecoderPlatform
import com.flopster101.siliconplayer.DnfamitrackerDefaults
import com.flopster101.siliconplayer.DnfamitrackerOptionKeys
import com.flopster101.siliconplayer.FfmpegDefaults
import com.flopster101.siliconplayer.FfmpegOptionKeys
import com.flopster101.siliconplayer.FluidSynthConfig
import com.flopster101.siliconplayer.FluidSynthDefaults
import com.flopster101.siliconplayer.FluidSynthOptionKeys
import com.flopster101.siliconplayer.FurnaceConfig
import com.flopster101.siliconplayer.FurnaceDefaults
import com.flopster101.siliconplayer.FurnaceOptionKeys
import com.flopster101.siliconplayer.GmeDefaults
import com.flopster101.siliconplayer.GmeOptionKeys
import com.flopster101.siliconplayer.HivelyTrackerConfig
import com.flopster101.siliconplayer.HivelyTrackerDefaults
import com.flopster101.siliconplayer.HivelyTrackerOptionKeys
import com.flopster101.siliconplayer.IntChoice
import com.flopster101.siliconplayer.KlystrackConfig
import com.flopster101.siliconplayer.KlystrackDefaults
import com.flopster101.siliconplayer.KlystrackOptionKeys
import com.flopster101.siliconplayer.LazyUsf2Defaults
import com.flopster101.siliconplayer.LazyUsf2OptionKeys
import com.flopster101.siliconplayer.LibupseOptionKeys
import com.flopster101.siliconplayer.NativeBridge
import com.flopster101.siliconplayer.NezplugppConfig
import com.flopster101.siliconplayer.NezplugppDefaults
import com.flopster101.siliconplayer.NezplugppOptionKeys
import com.flopster101.siliconplayer.OpenMptDefaults
import com.flopster101.siliconplayer.PLAYBACK_CAP_ASYNC_DIRECT_SEEK
import com.flopster101.siliconplayer.PLAYBACK_CAP_LIVE_REPEAT_MODE
import com.flopster101.siliconplayer.PLAYBACK_CAP_RELIABLE_DURATION
import com.flopster101.siliconplayer.PLAYBACK_CAP_SEEK
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.REPEAT_CAP_TRACK
import com.flopster101.siliconplayer.Sc68Defaults
import com.flopster101.siliconplayer.Sc68OptionKeys
import com.flopster101.siliconplayer.SettingsRoute
import com.flopster101.siliconplayer.SidPlayFpDefaults
import com.flopster101.siliconplayer.SidPlayFpOptionKeys
import com.flopster101.siliconplayer.TIMELINE_MODE_CONTINUOUS_LINEAR
import com.flopster101.siliconplayer.UadeConfig
import com.flopster101.siliconplayer.UadeDefaults
import com.flopster101.siliconplayer.UadeOptionKeys
import com.flopster101.siliconplayer.UfmodDefaults
import com.flopster101.siliconplayer.UfmodOptionKeys
import com.flopster101.siliconplayer.VgmPlayConfig
import com.flopster101.siliconplayer.VgmPlayDefaults
import com.flopster101.siliconplayer.VgmPlayOptionKeys
import com.flopster101.siliconplayer.Vio2sfDefaults
import com.flopster101.siliconplayer.Vio2sfOptionKeys
import com.flopster101.siliconplayer.ViogsfOptionKeys
import com.flopster101.siliconplayer.XmpConfig
import com.flopster101.siliconplayer.XmpDefaults
import com.flopster101.siliconplayer.XmpOptionKeys
import com.flopster101.siliconplayer.buildCoreCapabilitySections
import com.flopster101.siliconplayer.formatMilliBelAsDbLabel
import com.flopster101.siliconplayer.hasFixedSampleRate
import com.flopster101.siliconplayer.isDecoderSupportedOnPlatform
import com.flopster101.siliconplayer.platform.CorePreferences
import com.flopster101.siliconplayer.playback.PlatformDolbyPlayer
import com.flopster101.siliconplayer.soundfont.SoundFontStore
import com.flopster101.siliconplayer.storedLibupseReverb
import com.flopster101.siliconplayer.storedNezplugppFilter
import com.flopster101.siliconplayer.storedNezplugppVolumeDb
import com.flopster101.siliconplayer.storedUfmodQuirks
import com.flopster101.siliconplayer.storedViogsfFilteringPercent
import com.flopster101.siliconplayer.storedViogsfInterpolation
import com.flopster101.siliconplayer.supportsCustomSampleRate
import com.flopster101.siliconplayer.supportsLiveSampleRateChange
import java.io.File
import java.util.Locale

internal object PluginSettingsXmlBuilder {

    interface DetailCallbacks {
        fun onNavigate(route: SettingsRoute)
        fun onShowSingleChoice(
            title: String,
            options: List<Pair<String, String>>,
            selectedKey: String,
            onSelected: (String) -> Unit
        )
        fun onShowIntSlider(
            title: String,
            valueRange: IntRange,
            step: Int,
            currentValue: Int,
            formatValue: (Int) -> String,
            onConfirm: (Int) -> Unit
        )
        fun onShowSwitchSlider(
            title: String,
            switchLabel: String,
            switchChecked: Boolean,
            currentValue: Int,
            valueRange: IntRange,
            formatValueLabel: (Boolean, Int) -> String,
            onConfirm: (Boolean, Int) -> Unit
        )
        fun onShowPriorityPicker(pluginName: String, currentPriority: Int, maxPriority: Int)
        fun onShowExtensionsSelector(pluginName: String)
        fun onShowCoreCapabilities(pluginName: String)
        fun onShowAboutEntity(entity: AboutEntity)
        fun onShowInfoDialog(title: String, message: String)
        fun onRequestPluginReset(pluginName: String)
        fun onRequestRecordAudioPermission()
        fun onChanged()
    }

    private val sampleRateChoices = listOf(
        0 to "Auto",
        8000 to "8,000 Hz",
        11025 to "11,025 Hz",
        12000 to "12,000 Hz",
        16000 to "16,000 Hz",
        22050 to "22,050 Hz",
        24000 to "24,000 Hz",
        32000 to "32,000 Hz",
        44100 to "44,100 Hz",
        48000 to "48,000 Hz",
        88200 to "88,200 Hz",
        96000 to "96,000 Hz"
    )

    fun buildAudioPluginsList(
        prefs: CorePreferences,
        editMode: Boolean,
        orderedPluginNames: List<String>,
        onOpenCore: (String) -> Unit,
        onPluginEnabledChanged: (String, Boolean) -> Unit,
        onRequestClearPluginSettings: () -> Unit,
        onResetPriorityOrder: () -> Unit,
        onChanged: () -> Unit
    ): List<SettingsRowItem> {
        val rows = mutableListOf<SettingsRowItem>()

        rows += SettingsRowItem.SectionHeader("sec_registered_cores", "Registered cores", isFirst = true)

        if (editMode) {
            rows += SettingsRowItem.Hint(
                id = "hint_drag_cores",
                text = "Drag cores to set priority order. Top item has highest priority."
            )
        }

        orderedPluginNames.forEachIndexed { index, pluginName ->
            val enabled = runCatching { NativeBridge.isDecoderEnabled(pluginName) }.getOrDefault(true)
            val extCount = runCatching { NativeBridge.getDecoderEnabledExtensions(pluginName).size }.getOrDefault(0)
            rows += SettingsRowItem.AudioCore(
                id = "core_$pluginName",
                coreName = pluginName,
                priority = index,
                subtitle = "$extCount extensions enabled",
                enabled = enabled,
                editMode = editMode,
                draggable = true,
                onOpen = { onOpenCore(pluginName) },
                onToggle = { checked ->
                    onPluginEnabledChanged(pluginName, checked)
                    onChanged()
                }
            )
        }

        val showPlatformDolbyRow = isDecoderSupportedOnPlatform(DecoderNames.PLATFORM_DOLBY, DecoderPlatform.Android) &&
            orderedPluginNames.none { it.equals(DecoderNames.PLATFORM_DOLBY, ignoreCase = true) }
        if (showPlatformDolbyRow) {
            val platformEnabled = prefs.getBoolean(
                AppPreferenceKeys.PLATFORM_DOLBY_DECODER,
                AppDefaults.OutputPipeline.platformDolbyDecoder
            )
            rows += SettingsRowItem.AudioCore(
                id = "core_${DecoderNames.PLATFORM_DOLBY}",
                coreName = DecoderNames.PLATFORM_DOLBY,
                priority = orderedPluginNames.size,
                subtitle = "Claims 3 formats (system decode)",
                enabled = platformEnabled,
                editMode = false,
                draggable = false,
                onOpen = { onOpenCore(DecoderNames.PLATFORM_DOLBY) },
                onToggle = { checked ->
                    prefs.edit().putBoolean(AppPreferenceKeys.PLATFORM_DOLBY_DECODER, checked).apply()
                    onChanged()
                }
            )
        }

        rows += SettingsRowItem.SectionHeader("sec_danger_zone", "Danger zone")
        rows += SettingsRowItem.Navigation(
            id = "clear_all_core_settings",
            title = "Clear all core settings",
            description = "Reset all core settings to defaults without changing app settings.",
            iconRes = R.drawable.ic_delete_forever,
            showChevron = false,
            onClick = onRequestClearPluginSettings
        )
        rows += SettingsRowItem.Navigation(
            id = "reset_core_priority",
            title = "Reset core priority order",
            description = "Restore core order to built-in defaults and renumber priorities sequentially.",
            iconRes = R.drawable.ic_tune,
            showChevron = false,
            onClick = onResetPriorityOrder
        )

        return rows
    }

    fun buildCoreDetail(
        coreName: String,
        prefs: CorePreferences,
        callbacks: DetailCallbacks
    ): List<SettingsRowItem> {
        val rows = mutableListOf<SettingsRowItem>()
        val isPlatformDolby = isDecoderSupportedOnPlatform(DecoderNames.PLATFORM_DOLBY, DecoderPlatform.Android) &&
            coreName.equals(DecoderNames.PLATFORM_DOLBY, ignoreCase = true)

        if (isPlatformDolby) {
            appendPlatformDolbyRows(rows, prefs, callbacks)
        } else {
            appendCoreStatusRows(rows, coreName, callbacks)
            appendCoreOptionsRows(rows, coreName, prefs, callbacks)
            appendGenericOutputRows(rows, coreName, prefs, callbacks)
        }

        appendInfoRows(rows, coreName, isPlatformDolby, callbacks)
        return rows
    }

    private fun appendPlatformDolbyRows(
        rows: MutableList<SettingsRowItem>,
        prefs: CorePreferences,
        callbacks: DetailCallbacks
    ) {
        rows += SettingsRowItem.SectionHeader("sec_dolby_status", "Core status", isFirst = true)
        val enabled = prefs.getBoolean(
            AppPreferenceKeys.PLATFORM_DOLBY_DECODER,
            AppDefaults.OutputPipeline.platformDolbyDecoder
        )
        rows += SettingsRowItem.Switch(
            id = "dolby_enable",
            title = "Use for Dolby formats",
            description = "Hand E-AC-3 / AC-3 playback to the system decoder so the device's Dolby processing (Atmos / spatializer) applies. Falls back to the FFmpeg core automatically when unsupported or on error.",
            checked = enabled,
            onCheckedChange = { checked ->
                prefs.edit().putBoolean(AppPreferenceKeys.PLATFORM_DOLBY_DECODER, checked).apply()
                callbacks.onChanged()
            }
        )

        val claimedFormats = runCatching { PlatformDolbyPlayer.claimedFormats() }.getOrDefault(emptyList())
        if (claimedFormats.isNotEmpty()) {
            rows += SettingsRowItem.SectionHeader("sec_dolby_formats", "Handled formats")
            claimedFormats.forEachIndexed { idx, (label, component) ->
                rows += SettingsRowItem.Navigation(
                    id = "dolby_fmt_$idx",
                    title = label,
                    description = if (component.isNotBlank()) {
                        "System codec: $component"
                    } else {
                        "No system decoder available; the FFmpeg core handles this format"
                    },
                    iconRes = R.drawable.ic_music_note,
                    showChevron = false,
                    onClick = {}
                )
            }
        }

        rows += SettingsRowItem.SectionHeader("sec_dolby_vis", "Visualizer tap")
        val visSource = runCatching { PlatformDolbyPlayer.visSourceStorageValue() }
            .getOrDefault(PlatformDolbyPlayer.VIS_SOURCE_SHADOW)
        val hasPerm = runCatching { PlatformDolbyPlayer.hasRecordAudioPermission() }.getOrDefault(false)
        val visDesc = when (visSource) {
            PlatformDolbyPlayer.VIS_SOURCE_SYSTEM -> if (hasPerm) {
                "Taps the system output mix. Stereo visualizers only."
            } else {
                "Requires microphone access to capture the output mix."
            }
            PlatformDolbyPlayer.VIS_SOURCE_NONE -> "Visualizers freeze while this core is active."
            else -> "Renders the track silently in-app. All visualizers keep working."
        }
        val visChoices = listOf(
            IntChoice(PlatformDolbyPlayer.VIS_SOURCE_SHADOW, "Shadow decoder (full)"),
            IntChoice(PlatformDolbyPlayer.VIS_SOURCE_SYSTEM, "Android system tap (stereo)"),
            IntChoice(PlatformDolbyPlayer.VIS_SOURCE_NONE, "None (frozen)")
        )
        rows += choiceRow(
            id = "dolby_vis_source",
            title = "Visualizer tap source",
            description = visDesc,
            selectedValue = visSource,
            choices = visChoices,
            callbacks = callbacks
        ) { selected ->
            if (selected == PlatformDolbyPlayer.VIS_SOURCE_SYSTEM && !hasPerm) {
                callbacks.onRequestRecordAudioPermission()
            } else {
                runCatching {
                    PlatformDolbyPlayer.setVisSourceStorageValue(selected)
                    PlatformDolbyPlayer.refreshShadowMute()
                }
                callbacks.onChanged()
            }
        }
    }

    private fun appendCoreStatusRows(
        rows: MutableList<SettingsRowItem>,
        coreName: String,
        callbacks: DetailCallbacks
    ) {
        val slug = coreName.lowercase(Locale.US).replace(" ", "_")
        val enabled = runCatching { NativeBridge.isDecoderEnabled(coreName) }.getOrDefault(true)
        val priority = runCatching { NativeBridge.getDecoderPriority(coreName) }.getOrDefault(0)
        val pluginCount = runCatching { NativeBridge.getRegisteredDecoderNames().size }.getOrDefault(1)
        val maxPriority = (pluginCount - 1).coerceAtLeast(0)
        val supported = runCatching { NativeBridge.getDecoderSupportedExtensions(coreName) }.getOrDefault(emptyArray())
        val enabledExts = runCatching { NativeBridge.getDecoderEnabledExtensions(coreName) }.getOrDefault(emptyArray())

        rows += SettingsRowItem.SectionHeader("sec_core_status", "Core status", isFirst = true)
        rows += SettingsRowItem.Switch(
            id = "core_enable_$slug",
            title = "Enable core",
            description = "When disabled, this core will not be used for any files.",
            checked = enabled,
            onCheckedChange = { checked ->
                runCatching { NativeBridge.setDecoderEnabled(coreName, checked) }
                callbacks.onChanged()
            }
        )
        rows += SettingsRowItem.Navigation(
            id = "core_priority_$slug",
            title = "Core order index",
            description = "Priority values are kept sequential and match the core list order. 0 is first.",
            valueText = priority.toString(),
            showChevron = false,
            onClick = { callbacks.onShowPriorityPicker(coreName, priority, maxPriority) }
        )
        rows += SettingsRowItem.Navigation(
            id = "core_extensions_$slug",
            title = "Extensions enabled",
            description = "Select which file extensions this core should handle.",
            valueText = "${enabledExts.size} of ${supported.size}",
            showChevron = false,
            onClick = { callbacks.onShowExtensionsSelector(coreName) }
        )
    }

    private fun appendCoreOptionsRows(
        rows: MutableList<SettingsRowItem>,
        coreName: String,
        prefs: CorePreferences,
        callbacks: DetailCallbacks
    ) {
        val opts = mutableListOf<SettingsRowItem>()

        fun pushOpt(key: String, value: String) {
            runCatching { NativeBridge.setCoreOption(coreName, key, value) }
        }

        fun boolOpt(
            id: String,
            title: String,
            description: String,
            prefKey: String,
            defaultValue: Boolean,
            nativeKey: String? = null,
            afterChange: ((Boolean) -> Unit)? = null
        ) {
            val current = prefs.getBoolean(prefKey, defaultValue)
            opts += SettingsRowItem.Switch(
                id = id,
                title = title,
                description = description,
                checked = current,
                onCheckedChange = { checked ->
                    prefs.edit().putBoolean(prefKey, checked).apply()
                    if (nativeKey != null) pushOpt(nativeKey, checked.toString())
                    afterChange?.invoke(checked)
                    callbacks.onChanged()
                }
            )
        }

        fun intChoiceOpt(
            id: String,
            title: String,
            description: String,
            prefKey: String,
            defaultValue: Int,
            choices: List<IntChoice>,
            nativeKey: String,
            formatNative: (Int) -> String = { it.toString() }
        ) {
            val current = prefs.getInt(prefKey, defaultValue)
            opts += choiceRow(id, title, description, current, choices, callbacks) { selected ->
                prefs.edit().putInt(prefKey, selected).apply()
                pushOpt(nativeKey, formatNative(selected))
                callbacks.onChanged()
            }
        }

        fun intSliderOpt(
            id: String,
            title: String,
            description: String,
            prefKey: String,
            defaultValue: Int,
            valueRange: IntRange,
            step: Int,
            nativeKey: String,
            formatValue: (Int) -> String,
            formatNative: (Int) -> String = { it.toString() }
        ) {
            val current = prefs.getInt(prefKey, defaultValue).coerceIn(valueRange.first, valueRange.last)
            opts += SettingsRowItem.Navigation(
                id = id,
                title = title,
                description = description,
                valueText = formatValue(current),
                showChevron = false,
                onClick = {
                    callbacks.onShowIntSlider(
                        title = title,
                        valueRange = valueRange,
                        step = step,
                        currentValue = current,
                        formatValue = formatValue,
                        onConfirm = { iv ->
                            val clamped = iv.coerceIn(valueRange.first, valueRange.last)
                            prefs.edit().putInt(prefKey, clamped).apply()
                            pushOpt(nativeKey, formatNative(clamped))
                            callbacks.onChanged()
                        }
                    )
                }
            )
        }

        when (coreName) {
            DecoderNames.FFMPEG -> {
                boolOpt(
                    id = "ffmpeg_gapless",
                    title = "Gapless repeat track",
                    description = "When Repeat Track is active, restart instantly at the beginning without a transition gap.",
                    prefKey = CorePreferenceKeys.FFMPEG_GAPLESS_REPEAT_TRACK,
                    defaultValue = FfmpegDefaults.gaplessRepeatTrack,
                    nativeKey = FfmpegOptionKeys.GAPLESS_REPEAT_TRACK
                )
            }

            DecoderNames.LIB_OPEN_MPT -> {
                intSliderOpt(
                    id = "openmpt_stereo_sep",
                    title = "Stereo separation",
                    description = "Sets mixer stereo separation.",
                    prefKey = CorePreferenceKeys.OPENMPT_STEREO_SEPARATION_PERCENT,
                    defaultValue = OpenMptDefaults.stereoSeparationPercent,
                    valueRange = 0..200,
                    step = 5,
                    nativeKey = "openmpt.stereo_separation_percent",
                    formatValue = { "$it%" }
                )
                intSliderOpt(
                    id = "openmpt_amiga_sep",
                    title = "Amiga stereo separation",
                    description = "Stereo separation used specifically for Amiga modules.",
                    prefKey = CorePreferenceKeys.OPENMPT_STEREO_SEPARATION_AMIGA_PERCENT,
                    defaultValue = OpenMptDefaults.stereoSeparationAmigaPercent,
                    valueRange = 0..200,
                    step = 5,
                    nativeKey = "openmpt.stereo_separation_amiga_percent",
                    formatValue = { "$it%" }
                )
                intChoiceOpt(
                    id = "openmpt_interp",
                    title = "Interpolation filter",
                    description = "Selects interpolation quality for module playback.",
                    prefKey = CorePreferenceKeys.OPENMPT_INTERPOLATION_FILTER_LENGTH,
                    defaultValue = OpenMptDefaults.interpolationFilterLength,
                    choices = listOf(
                        IntChoice(0, "Auto"),
                        IntChoice(1, "None"),
                        IntChoice(2, "Linear"),
                        IntChoice(4, "Cubic"),
                        IntChoice(8, "Sinc (8-tap)")
                    ),
                    nativeKey = "openmpt.interpolation_filter_length"
                )
                intChoiceOpt(
                    id = "openmpt_amiga",
                    title = "Amiga resampler",
                    description = "Choose Amiga resampler mode. None uses interpolation filter.",
                    prefKey = CorePreferenceKeys.OPENMPT_AMIGA_RESAMPLER_MODE,
                    defaultValue = OpenMptDefaults.amigaResamplerMode,
                    choices = listOf(
                        IntChoice(0, "None"),
                        IntChoice(1, "Unfiltered"),
                        IntChoice(2, "Amiga 500"),
                        IntChoice(3, "Amiga 1200")
                    ),
                    nativeKey = "openmpt.amiga_resampler_mode"
                )
                boolOpt(
                    id = "openmpt_amiga_all",
                    title = "Apply Amiga resampler to all modules",
                    description = "When disabled, Amiga resampler is used only on Amiga module formats. High-channel non-Amiga modules can become very expensive with this enabled.",
                    prefKey = CorePreferenceKeys.OPENMPT_AMIGA_RESAMPLER_APPLY_ALL_MODULES,
                    defaultValue = OpenMptDefaults.amigaResamplerApplyAllModules,
                    nativeKey = "openmpt.amiga_resampler_apply_all_modules",
                    afterChange = { enabled ->
                        if (enabled) {
                            callbacks.onShowInfoDialog(
                                title = "Performance warning",
                                message = "This forces the Amiga resampler onto non-Amiga modules too. High-channel module files can become extremely CPU-intensive and may stutter audio or freeze the UI on weaker devices."
                            )
                        }
                    }
                )
                val currentRamp = prefs.getInt(
                    CorePreferenceKeys.OPENMPT_VOLUME_RAMPING_STRENGTH,
                    OpenMptDefaults.volumeRampingStrength
                )
                val autoRamp = currentRamp < 0
                opts += SettingsRowItem.Navigation(
                    id = "openmpt_ramping",
                    title = "Volume ramping strength",
                    description = "Controls smoothing strength for volume changes.",
                    valueText = if (autoRamp) "Auto" else currentRamp.toString(),
                    showChevron = false,
                    onClick = {
                        callbacks.onShowSwitchSlider(
                            title = "Volume ramping strength",
                            switchLabel = "Auto",
                            switchChecked = autoRamp,
                            currentValue = currentRamp.coerceIn(0, 10),
                            valueRange = 0..10,
                            formatValueLabel = { checked, slider ->
                                if (checked) "Current: Auto" else "Current: $slider"
                            },
                            onConfirm = { checked, slider ->
                                val next = if (checked) -1 else slider.coerceIn(0, 10)
                                prefs.edit().putInt(CorePreferenceKeys.OPENMPT_VOLUME_RAMPING_STRENGTH, next).apply()
                                pushOpt("openmpt.volume_ramping_strength", next.toString())
                                callbacks.onChanged()
                            }
                        )
                    }
                )
                boolOpt(
                    id = "openmpt_ft2_ramp",
                    title = "FT2 5ms XM ramping",
                    description = "Apply classic FT2-style 5ms ramping for XM modules only.",
                    prefKey = CorePreferenceKeys.OPENMPT_FT2_XM_VOLUME_RAMPING,
                    defaultValue = OpenMptDefaults.ft2XmVolumeRamping,
                    nativeKey = "openmpt.ft2_xm_volume_ramping"
                )
                intSliderOpt(
                    id = "openmpt_gain",
                    title = "Master gain",
                    description = "Applies decoder gain before output.",
                    prefKey = CorePreferenceKeys.OPENMPT_MASTER_GAIN_MILLIBEL,
                    defaultValue = OpenMptDefaults.masterGainMilliBel,
                    valueRange = -1200..1200,
                    step = 100,
                    nativeKey = "openmpt.master_gain_millibel",
                    formatValue = { formatMilliBelAsDbLabel(it) }
                )
                boolOpt(
                    id = "openmpt_surround",
                    title = "Enable surround sound",
                    description = "Enable surround rendering mode when supported by the playback path.",
                    prefKey = CorePreferenceKeys.OPENMPT_SURROUND_ENABLED,
                    defaultValue = OpenMptDefaults.surroundEnabled,
                    nativeKey = "openmpt.surround_enabled"
                )
            }

            DecoderNames.VGM_PLAY -> {
                intSliderOpt(
                    id = "vgm_loop_count",
                    title = "Loop count",
                    description = "How many loops to play for looped songs in non-loop-point modes.",
                    prefKey = CorePreferenceKeys.VGMPLAY_LOOP_COUNT,
                    defaultValue = VgmPlayDefaults.loopCount,
                    valueRange = 1..99,
                    step = 1,
                    nativeKey = VgmPlayOptionKeys.LOOP_COUNT,
                    formatValue = { it.toString() }
                )
                boolOpt(
                    id = "vgm_allow_non_loop",
                    title = "Allow non-looping loop",
                    description = "Allow repeat-track style looping even when no loop point is present.",
                    prefKey = CorePreferenceKeys.VGMPLAY_ALLOW_NON_LOOPING_LOOP,
                    defaultValue = VgmPlayDefaults.allowNonLoopingLoop,
                    nativeKey = VgmPlayOptionKeys.ALLOW_NON_LOOPING_LOOP
                )
                intChoiceOpt(
                    id = "vgm_vsync",
                    title = "VSync mode",
                    description = "Force playback timing or keep the file's original timing.",
                    prefKey = CorePreferenceKeys.VGMPLAY_VSYNC_RATE,
                    defaultValue = VgmPlayDefaults.vsyncRate,
                    choices = VgmPlayConfig.vsyncRateChoices,
                    nativeKey = VgmPlayOptionKeys.VSYNC_RATE_HZ
                )
                intChoiceOpt(
                    id = "vgm_resample",
                    title = "Resampling mode",
                    description = "Select libvgm chip resampling quality mode.",
                    prefKey = CorePreferenceKeys.VGMPLAY_RESAMPLE_MODE,
                    defaultValue = VgmPlayDefaults.resampleMode,
                    choices = VgmPlayConfig.resampleModeChoices,
                    nativeKey = VgmPlayOptionKeys.RESAMPLE_MODE
                )
                intChoiceOpt(
                    id = "vgm_chip_mode",
                    title = "Chip sample mode",
                    description = "Choose how chip sample rates are resolved.",
                    prefKey = CorePreferenceKeys.VGMPLAY_CHIP_SAMPLE_MODE,
                    defaultValue = VgmPlayDefaults.chipSampleMode,
                    choices = VgmPlayConfig.chipSampleModeChoices,
                    nativeKey = VgmPlayOptionKeys.CHIP_SAMPLE_MODE
                )
                intChoiceOpt(
                    id = "vgm_chip_rate",
                    title = "Chip sample rate",
                    description = "Target chip sample rate for custom/highest sample modes.",
                    prefKey = CorePreferenceKeys.VGMPLAY_CHIP_SAMPLE_RATE,
                    defaultValue = VgmPlayDefaults.chipSampleRate,
                    choices = VgmPlayConfig.chipSampleRateChoices,
                    nativeKey = VgmPlayOptionKeys.CHIP_SAMPLE_RATE_HZ
                )
                opts += SettingsRowItem.Navigation(
                    id = "vgm_chip_settings",
                    title = "Chip settings",
                    description = "Choose emulator core per sound chip.",
                    valueText = "Open",
                    showChevron = false,
                    onClick = { callbacks.onNavigate(SettingsRoute.PluginVgmPlayChipSettings) }
                )
            }

            DecoderNames.GAME_MUSIC_EMU -> {
                intSliderOpt(
                    id = "gme_tempo",
                    title = "Tempo",
                    description = "Playback speed multiplier for GME tracks.",
                    prefKey = CorePreferenceKeys.GME_TEMPO_PERCENT,
                    defaultValue = GmeDefaults.tempoPercent,
                    valueRange = 50..200,
                    step = 5,
                    nativeKey = GmeOptionKeys.TEMPO,
                    formatValue = { "$it%" },
                    formatNative = { String.format(Locale.US, "%.2f", it / 100.0) }
                )
                intSliderOpt(
                    id = "gme_stereo",
                    title = "Stereo separation",
                    description = "Stereo depth used by libgme (0% = mono mix, 100% = maximum depth).",
                    prefKey = CorePreferenceKeys.GME_STEREO_SEPARATION_PERCENT,
                    defaultValue = GmeDefaults.stereoSeparationPercent,
                    valueRange = 0..100,
                    step = 5,
                    nativeKey = GmeOptionKeys.STEREO_SEPARATION,
                    formatValue = { "$it%" },
                    formatNative = { String.format(Locale.US, "%.2f", it / 100.0) }
                )
                boolOpt(
                    id = "gme_echo",
                    title = "SPC echo",
                    description = "Enable libgme SPC DSP echo.",
                    prefKey = CorePreferenceKeys.GME_ECHO_ENABLED,
                    defaultValue = GmeDefaults.echoEnabled,
                    nativeKey = GmeOptionKeys.ECHO_ENABLED
                )
                boolOpt(
                    id = "gme_accuracy",
                    title = "High accuracy emulation",
                    description = "Enable libgme high-accuracy emulation path.",
                    prefKey = CorePreferenceKeys.GME_ACCURACY_ENABLED,
                    defaultValue = GmeDefaults.accuracyEnabled,
                    nativeKey = GmeOptionKeys.ACCURACY_ENABLED
                )
                intSliderOpt(
                    id = "gme_eq_treble",
                    title = "EQ treble",
                    description = "libgme equalizer treble gain.",
                    prefKey = CorePreferenceKeys.GME_EQ_TREBLE_DECIBEL,
                    defaultValue = GmeDefaults.eqTrebleDecibel,
                    valueRange = -50..5,
                    step = 1,
                    nativeKey = GmeOptionKeys.EQ_TREBLE_DB,
                    formatValue = { "$it dB" }
                )
                intSliderOpt(
                    id = "gme_eq_bass",
                    title = "EQ bass",
                    description = "libgme equalizer bass cutoff frequency.",
                    prefKey = CorePreferenceKeys.GME_EQ_BASS_HZ,
                    defaultValue = GmeDefaults.eqBassHz,
                    valueRange = 1..1000,
                    step = 1,
                    nativeKey = GmeOptionKeys.EQ_BASS_HZ,
                    formatValue = { "$it Hz" }
                )
                boolOpt(
                    id = "gme_spc_fade",
                    title = "SPC built-in fade",
                    description = "Use libgme SPC tagged fade behavior instead of app fade override.",
                    prefKey = CorePreferenceKeys.GME_SPC_USE_BUILTIN_FADE,
                    defaultValue = GmeDefaults.spcUseBuiltInFade,
                    nativeKey = GmeOptionKeys.SPC_USE_BUILTIN_FADE
                )
                intChoiceOpt(
                    id = "gme_spc_interp",
                    title = "SPC interpolation",
                    description = "SPC interpolation mode.",
                    prefKey = CorePreferenceKeys.GME_SPC_INTERPOLATION,
                    defaultValue = GmeDefaults.spcInterpolation,
                    choices = listOf(
                        IntChoice(-2, "None"),
                        IntChoice(-1, "Linear"),
                        IntChoice(0, "Gaussian"),
                        IntChoice(1, "Cubic"),
                        IntChoice(2, "Sinc")
                    ),
                    nativeKey = GmeOptionKeys.SPC_INTERPOLATION
                )
                boolOpt(
                    id = "gme_spc_native_rate",
                    title = "Use native SPC sample rate",
                    description = "Force 32,000 Hz render rate for SPC files.",
                    prefKey = CorePreferenceKeys.GME_SPC_USE_NATIVE_SAMPLE_RATE,
                    defaultValue = GmeDefaults.spcUseNativeSampleRate,
                    nativeKey = GmeOptionKeys.SPC_USE_NATIVE_SAMPLE_RATE
                )
            }

            DecoderNames.C_RSID -> {
                intChoiceOpt(
                    id = "crsid_clock",
                    title = "Timing standard",
                    description = "Choose Auto or force a specific system clock for playback timing.",
                    prefKey = CorePreferenceKeys.CRSID_CLOCK_MODE,
                    defaultValue = CrsidDefaults.clockMode,
                    choices = CrsidConfig.clockModeChoices,
                    nativeKey = CrsidOptionKeys.CLOCK_MODE
                )
                intChoiceOpt(
                    id = "crsid_model",
                    title = "SID model",
                    description = "Choose Auto or force a specific SID chip model for playback.",
                    prefKey = CorePreferenceKeys.CRSID_SID_MODEL_MODE,
                    defaultValue = CrsidDefaults.sidModelMode,
                    choices = CrsidConfig.sidModelChoices,
                    nativeKey = CrsidOptionKeys.SID_MODEL_MODE
                )
                intChoiceOpt(
                    id = "crsid_quality",
                    title = "Emulation quality",
                    description = "High is the recommended default. Sinc uses the heavier resampler path, while Light uses the faster low-cost path.",
                    prefKey = CorePreferenceKeys.CRSID_QUALITY_MODE,
                    defaultValue = CrsidDefaults.qualityMode,
                    choices = CrsidConfig.qualityChoices,
                    nativeKey = CrsidOptionKeys.QUALITY_MODE
                )
                intChoiceOpt(
                    id = "crsid_filter_6581",
                    title = "6581 filter preset",
                    description = "Choose the 6581 filter tuning. Stock keeps upstream cRSID behavior, while R4AR, R3, and R2 use revision-style presets.",
                    prefKey = CorePreferenceKeys.CRSID_FILTER_6581_PRESET,
                    defaultValue = CrsidDefaults.filter6581Preset,
                    choices = CrsidConfig.filter6581PresetChoices,
                    nativeKey = CrsidOptionKeys.FILTER_6581_PRESET
                )
            }

            DecoderNames.LIB_SID_PLAY_FP -> {
                intChoiceOpt(
                    id = "sid_backend",
                    title = "Engine",
                    description = "Select SID emulation backend.",
                    prefKey = CorePreferenceKeys.SIDPLAYFP_BACKEND,
                    defaultValue = SidPlayFpDefaults.backend,
                    choices = listOf(
                        IntChoice(2, "ReSID"),
                        IntChoice(0, "ReSIDfp"),
                        IntChoice(1, "SIDLite")
                    ),
                    nativeKey = SidPlayFpOptionKeys.BACKEND
                )
                intChoiceOpt(
                    id = "sid_clock",
                    title = "Timing standard",
                    description = "Select C64 timing mode used for playback.",
                    prefKey = CorePreferenceKeys.SIDPLAYFP_CLOCK_MODE,
                    defaultValue = SidPlayFpDefaults.clockMode,
                    choices = listOf(
                        IntChoice(0, "Auto"),
                        IntChoice(1, "PAL"),
                        IntChoice(2, "NTSC")
                    ),
                    nativeKey = SidPlayFpOptionKeys.CLOCK_MODE
                )
                intChoiceOpt(
                    id = "sid_model",
                    title = "SID model",
                    description = "Choose Auto or force a specific SID model.",
                    prefKey = CorePreferenceKeys.SIDPLAYFP_SID_MODEL_MODE,
                    defaultValue = SidPlayFpDefaults.sidModelMode,
                    choices = listOf(
                        IntChoice(0, "Auto"),
                        IntChoice(1, "MOS6581"),
                        IntChoice(2, "MOS8580")
                    ),
                    nativeKey = SidPlayFpOptionKeys.SID_MODEL_MODE
                )
                boolOpt(
                    id = "sid_filter_6581",
                    title = "Filter for MOS6581",
                    description = "Enable SID filter emulation for 6581 model chips.",
                    prefKey = CorePreferenceKeys.SIDPLAYFP_FILTER_6581_ENABLED,
                    defaultValue = SidPlayFpDefaults.filter6581Enabled,
                    nativeKey = SidPlayFpOptionKeys.FILTER_6581_ENABLED
                )
                boolOpt(
                    id = "sid_filter_8580",
                    title = "Filter for MOS8580",
                    description = "Enable SID filter emulation for 8580 model chips.",
                    prefKey = CorePreferenceKeys.SIDPLAYFP_FILTER_8580_ENABLED,
                    defaultValue = SidPlayFpDefaults.filter8580Enabled,
                    nativeKey = SidPlayFpOptionKeys.FILTER_8580_ENABLED
                )
                boolOpt(
                    id = "sid_digiboost",
                    title = "Digi boost (8580)",
                    description = "Boosts 8580 volume-register digis.",
                    prefKey = CorePreferenceKeys.SIDPLAYFP_DIGI_BOOST_8580,
                    defaultValue = SidPlayFpDefaults.digiBoost8580,
                    nativeKey = SidPlayFpOptionKeys.DIGI_BOOST_8580
                )
                intSliderOpt(
                    id = "sid_curve_6581",
                    title = "Filter curve 6581",
                    description = "ReSIDfp 6581 filter curve.",
                    prefKey = CorePreferenceKeys.SIDPLAYFP_FILTER_CURVE_6581,
                    defaultValue = SidPlayFpDefaults.filterCurve6581Percent,
                    valueRange = 0..100,
                    step = 1,
                    nativeKey = SidPlayFpOptionKeys.FILTER_CURVE_6581,
                    formatValue = { "$it%" }
                )
                intSliderOpt(
                    id = "sid_range_6581",
                    title = "Filter range 6581",
                    description = "ReSIDfp 6581 filter range adjustment.",
                    prefKey = CorePreferenceKeys.SIDPLAYFP_FILTER_RANGE_6581,
                    defaultValue = SidPlayFpDefaults.filterRange6581Percent,
                    valueRange = 0..100,
                    step = 1,
                    nativeKey = SidPlayFpOptionKeys.FILTER_RANGE_6581,
                    formatValue = { "$it%" }
                )
                intSliderOpt(
                    id = "sid_curve_8580",
                    title = "Filter curve 8580",
                    description = "ReSIDfp 8580 filter curve.",
                    prefKey = CorePreferenceKeys.SIDPLAYFP_FILTER_CURVE_8580,
                    defaultValue = SidPlayFpDefaults.filterCurve8580Percent,
                    valueRange = 0..100,
                    step = 1,
                    nativeKey = SidPlayFpOptionKeys.FILTER_CURVE_8580,
                    formatValue = { "$it%" }
                )
                boolOpt(
                    id = "sid_fast_sampling",
                    title = "Fast sampling",
                    description = "Use lower-cost SID sampling path.",
                    prefKey = CorePreferenceKeys.SIDPLAYFP_RESIDFP_FAST_SAMPLING,
                    defaultValue = SidPlayFpDefaults.reSidFpFastSampling,
                    nativeKey = SidPlayFpOptionKeys.RESIDFP_FAST_SAMPLING
                )
                intChoiceOpt(
                    id = "sid_combined_wave",
                    title = "Combined waveforms (ReSIDfp)",
                    description = "Strength of combined waveform emulation.",
                    prefKey = CorePreferenceKeys.SIDPLAYFP_RESIDFP_COMBINED_WAVEFORMS_STRENGTH,
                    defaultValue = SidPlayFpDefaults.reSidFpCombinedWaveformsStrength,
                    choices = listOf(
                        IntChoice(0, "Average"),
                        IntChoice(1, "Weak"),
                        IntChoice(2, "Strong")
                    ),
                    nativeKey = SidPlayFpOptionKeys.RESIDFP_COMBINED_WAVEFORMS_STRENGTH
                )
            }

            DecoderNames.LAZY_USF2 -> {
                boolOpt(
                    id = "lazyusf2_hle",
                    title = "Use HLE audio",
                    description = "Use high-level audio emulation instead of RSP path.",
                    prefKey = CorePreferenceKeys.LAZYUSF2_USE_HLE_AUDIO,
                    defaultValue = LazyUsf2Defaults.useHleAudio,
                    nativeKey = LazyUsf2OptionKeys.USE_HLE_AUDIO
                )
            }

            DecoderNames.VIO2_SF -> {
                intChoiceOpt(
                    id = "vio2sf_interp",
                    title = "Interpolation quality",
                    description = "Internal DS SPU interpolation mode.",
                    prefKey = CorePreferenceKeys.VIO2SF_INTERPOLATION_QUALITY,
                    defaultValue = Vio2sfDefaults.interpolationQuality,
                    choices = listOf(
                        IntChoice(0, "None"),
                        IntChoice(1, "Linear"),
                        IntChoice(2, "Cubic"),
                        IntChoice(3, "Sinc"),
                        IntChoice(4, "SNES style")
                    ),
                    nativeKey = Vio2sfOptionKeys.INTERPOLATION_QUALITY
                )
            }

            DecoderNames.LIB_UPSE -> {
                val reverb = storedLibupseReverb(prefs)
                opts += SettingsRowItem.Switch(
                    id = "libupse_reverb",
                    title = "SPU reverb",
                    description = "PlayStation sound-unit reverberation.",
                    checked = reverb,
                    onCheckedChange = { checked ->
                        prefs.edit().putBoolean(CorePreferenceKeys.LIBUPSE_REVERB, checked).apply()
                        pushOpt(LibupseOptionKeys.REVERB, checked.toString())
                        callbacks.onChanged()
                    }
                )
            }

            DecoderNames.VIOGSF -> {
                val interp = storedViogsfInterpolation(prefs)
                opts += SettingsRowItem.Switch(
                    id = "viogsf_interp",
                    title = "PCM interpolation",
                    description = "Smooths Direct Sound output. Off sounds harsher.",
                    checked = interp,
                    onCheckedChange = { checked ->
                        prefs.edit().putBoolean(CorePreferenceKeys.VIOGSF_INTERPOLATION, checked).apply()
                        pushOpt(ViogsfOptionKeys.INTERPOLATION, checked.toString())
                        callbacks.onChanged()
                    }
                )
                val filtering = storedViogsfFilteringPercent(prefs)
                opts += SettingsRowItem.Navigation(
                    id = "viogsf_filter",
                    title = "PCM filtering",
                    description = "Low-pass filter on Direct Sound output.",
                    valueText = "$filtering%",
                    showChevron = false,
                    onClick = {
                        callbacks.onShowIntSlider(
                            title = "PCM filtering",
                            valueRange = 0..100,
                            step = 5,
                            currentValue = filtering,
                            formatValue = { "$it%" },
                            onConfirm = { iv ->
                                val clamped = iv.coerceIn(0, 100)
                                prefs.edit().putInt(CorePreferenceKeys.VIOGSF_FILTERING, clamped).apply()
                                pushOpt(ViogsfOptionKeys.FILTERING, (clamped / 100.0).toString())
                                callbacks.onChanged()
                            }
                        )
                    }
                )
            }

            DecoderNames.NEZPLUGPP -> {
                val filter = storedNezplugppFilter(prefs)
                opts += choiceRow(
                    id = "nez_filter",
                    title = "Output filter",
                    description = "Post-mix filter on the emulated output.",
                    selectedValue = filter,
                    choices = NezplugppConfig.filterChoices,
                    callbacks = callbacks
                ) { selected ->
                    prefs.edit().putInt(CorePreferenceKeys.NEZPLUGPP_FILTER, selected).apply()
                    pushOpt(NezplugppOptionKeys.FILTER, selected.toString())
                    callbacks.onChanged()
                }
                fun nezVol(id: String, title: String, desc: String, prefKey: String, def: Int, optKey: String) {
                    val db = storedNezplugppVolumeDb(prefs, prefKey, def)
                    val formatDb: (Int) -> String = { iv -> "${if (iv > 0) "+" else ""}$iv dB" }
                    opts += SettingsRowItem.Navigation(
                        id = id,
                        title = title,
                        description = desc,
                        valueText = formatDb(db),
                        showChevron = false,
                        onClick = {
                            callbacks.onShowIntSlider(
                                title = title,
                                valueRange = -20..20,
                                step = 1,
                                currentValue = db,
                                formatValue = formatDb,
                                onConfirm = { iv ->
                                    val clamped = iv.coerceIn(-20, 20)
                                    prefs.edit().putInt(prefKey, clamped).apply()
                                    pushOpt(optKey, clamped.toString())
                                    callbacks.onChanged()
                                }
                            )
                        }
                    )
                }
                nezVol("nez_kss", "KSS volume", "Trim applied to KSS and KSCC songs.", CorePreferenceKeys.NEZPLUGPP_VOLUME_KSS_DB, NezplugppDefaults.volumeKssDb, NezplugppOptionKeys.VOLUME_KSS)
                nezVol("nez_nsf", "NSF volume", "Trim applied to NES songs. NSF rips tend to run quiet.", CorePreferenceKeys.NEZPLUGPP_VOLUME_NSF_DB, NezplugppDefaults.volumeNsfDb, NezplugppOptionKeys.VOLUME_NSF)
                nezVol("nez_gbs", "GBS volume", "Trim applied to Game Boy songs. GBS rips tend to run quiet.", CorePreferenceKeys.NEZPLUGPP_VOLUME_GBS_DB, NezplugppDefaults.volumeGbsDb, NezplugppOptionKeys.VOLUME_GBS)
                nezVol("nez_hes", "HES volume", "Trim applied to PC Engine songs.", CorePreferenceKeys.NEZPLUGPP_VOLUME_HES_DB, NezplugppDefaults.volumeHesDb, NezplugppOptionKeys.VOLUME_HES)
                nezVol("nez_sgc", "SGC volume", "Trim applied to Master System, Game Gear, and ColecoVision songs.", CorePreferenceKeys.NEZPLUGPP_VOLUME_SGC_DB, NezplugppDefaults.volumeSgcDb, NezplugppOptionKeys.VOLUME_SGC)
                nezVol("nez_nsd", "NSD volume", "Trim applied to NSD songs.", CorePreferenceKeys.NEZPLUGPP_VOLUME_NSD_DB, NezplugppDefaults.volumeNsdDb, NezplugppOptionKeys.VOLUME_NSD)
                nezVol("nez_ay", "AY volume", "Trim applied to ZX Spectrum songs.", CorePreferenceKeys.NEZPLUGPP_VOLUME_AY_DB, NezplugppDefaults.volumeAyDb, NezplugppOptionKeys.VOLUME_AY)
            }

            DecoderNames.AD_PLUG -> {
                intChoiceOpt(
                    id = "adplug_opl",
                    title = "Adlib core",
                    description = "OPL emulator backend used by AdPlug.",
                    prefKey = CorePreferenceKeys.ADPLUG_OPL_ENGINE,
                    defaultValue = AdPlugDefaults.oplEngine,
                    choices = AdPlugConfig.oplEngineChoices,
                    nativeKey = AdPlugOptionKeys.OPL_ENGINE
                )
            }

            DecoderNames.AYFLY -> {
                intChoiceOpt(
                    id = "ayfly_chip",
                    title = "Chip model",
                    description = "Auto keeps the song's chip type; an explicit choice forces the level table.",
                    prefKey = CorePreferenceKeys.AYFLY_CHIP_TYPE,
                    defaultValue = AyflyDefaults.chipType,
                    choices = AyflyConfig.chipChoices,
                    nativeKey = AyflyOptionKeys.CHIP_TYPE
                )
                intChoiceOpt(
                    id = "ayfly_mix",
                    title = "Stereo mix order",
                    description = "Auto keeps the song's channel placement; an explicit choice forces the A/B/C order.",
                    prefKey = CorePreferenceKeys.AYFLY_MIX_TYPE,
                    defaultValue = AyflyDefaults.mixType,
                    choices = AyflyConfig.mixChoices,
                    nativeKey = AyflyOptionKeys.MIX_TYPE
                )
                intSliderOpt(
                    id = "ayfly_stereo",
                    title = "Stereo separation",
                    description = "How far the chip channels sit apart. 0% mixes them to mono, 100% keeps each channel on one side only.",
                    prefKey = CorePreferenceKeys.AYFLY_STEREO_SEPARATION_PERCENT,
                    defaultValue = AyflyDefaults.stereoSeparationPercent,
                    valueRange = 0..100,
                    step = 1,
                    nativeKey = AyflyOptionKeys.STEREO_SEPARATION,
                    formatValue = { "$it%" }
                )
                intChoiceOpt(
                    id = "ayfly_oversample",
                    title = "Oversampling",
                    description = "Chip clock oversampling before the output low-pass filter. Higher is cleaner and costs CPU.",
                    prefKey = CorePreferenceKeys.AYFLY_OVERSAMPLE,
                    defaultValue = AyflyDefaults.oversample,
                    choices = AyflyConfig.oversampleChoices,
                    nativeKey = AyflyOptionKeys.OVERSAMPLE
                )
                intChoiceOpt(
                    id = "ayfly_irq",
                    title = "Interrupt frequency",
                    description = "Frame IRQ rate; Auto follows the song (library default 50 Hz). Override for NTSC or 100 Hz rips; the timeline follows it.",
                    prefKey = CorePreferenceKeys.AYFLY_INT_FREQ,
                    defaultValue = AyflyDefaults.intFreq,
                    choices = AyflyConfig.intFreqChoices,
                    nativeKey = AyflyOptionKeys.INT_FREQ
                )
            }

            DecoderNames.FLUID_SYNTH -> {
                val soundFonts = runCatching { SoundFontStore.load(prefs) }.getOrDefault(emptyList())
                val active = soundFonts.firstOrNull { it.enabled && File(it.file).isFile }
                opts += SettingsRowItem.Navigation(
                    id = "fluidsynth_sf",
                    title = "SoundFont",
                    description = active?.label ?: "None",
                    valueText = "Manage",
                    showChevron = false,
                    onClick = { callbacks.onNavigate(SettingsRoute.SoundFont) }
                )
                intSliderOpt(
                    id = "fluidsynth_gain",
                    title = "Master gain",
                    description = "100% is FluidSynth's own level.",
                    prefKey = CorePreferenceKeys.FLUIDSYNTH_GAIN_PERCENT,
                    defaultValue = FluidSynthDefaults.gainPercent,
                    valueRange = FluidSynthConfig.gainPercentRange,
                    step = 5,
                    nativeKey = FluidSynthOptionKeys.GAIN,
                    formatValue = { "$it%" }
                )
                intChoiceOpt(
                    id = "fluidsynth_poly",
                    title = "Polyphony",
                    description = "Maximum voices at once.",
                    prefKey = CorePreferenceKeys.FLUIDSYNTH_POLYPHONY,
                    defaultValue = FluidSynthDefaults.polyphony,
                    choices = FluidSynthConfig.polyphonyChoices.map { IntChoice(it, it.toString()) },
                    nativeKey = FluidSynthOptionKeys.POLYPHONY
                )
                boolOpt(
                    id = "fluidsynth_reverb",
                    title = "Reverb",
                    description = "SoundFont reverb.",
                    prefKey = CorePreferenceKeys.FLUIDSYNTH_REVERB,
                    defaultValue = FluidSynthDefaults.reverb,
                    nativeKey = FluidSynthOptionKeys.REVERB
                )
                boolOpt(
                    id = "fluidsynth_chorus",
                    title = "Chorus",
                    description = "SoundFont chorus.",
                    prefKey = CorePreferenceKeys.FLUIDSYNTH_CHORUS,
                    defaultValue = FluidSynthDefaults.chorus,
                    nativeKey = FluidSynthOptionKeys.CHORUS
                )
                boolOpt(
                    id = "fluidsynth_warn",
                    title = "Warn when no SoundFont loads",
                    description = "Shows a prompt when a MIDI file opens without one.",
                    prefKey = CorePreferenceKeys.FLUIDSYNTH_WARN_MISSING_SOUNDFONT,
                    defaultValue = FluidSynthDefaults.warnMissingSoundFont
                )
            }

            DecoderNames.SC68 -> {
                intChoiceOpt(
                    id = "sc68_asid",
                    title = "aSID filter",
                    description = "Enable the aSIDifier compatibility path for unsupported tunes.",
                    prefKey = CorePreferenceKeys.SC68_ASID,
                    defaultValue = Sc68Defaults.asid,
                    choices = listOf(IntChoice(0, "Off"), IntChoice(1, "On"), IntChoice(2, "Force")),
                    nativeKey = Sc68OptionKeys.ASID
                )
                intChoiceOpt(
                    id = "sc68_ym_engine",
                    title = "YM engine",
                    description = "YM-2149 emulation backend.",
                    prefKey = CorePreferenceKeys.SC68_YM_ENGINE,
                    defaultValue = Sc68Defaults.ymEngine,
                    choices = listOf(IntChoice(0, "BLEP"), IntChoice(1, "Pulse")),
                    nativeKey = Sc68OptionKeys.YM_ENGINE
                )
                intChoiceOpt(
                    id = "sc68_ym_vol",
                    title = "YM volume model",
                    description = "YM-2149 output volume model.",
                    prefKey = CorePreferenceKeys.SC68_YM_VOLMODEL,
                    defaultValue = Sc68Defaults.ymVolModel,
                    choices = listOf(IntChoice(0, "Atari ST"), IntChoice(1, "Linear")),
                    nativeKey = Sc68OptionKeys.YM_VOLMODEL
                )
                boolOpt(
                    id = "sc68_amiga_filter",
                    title = "Amiga filter",
                    description = "Enable Paula low-pass filter when used.",
                    prefKey = CorePreferenceKeys.SC68_AMIGA_FILTER,
                    defaultValue = Sc68Defaults.amigaFilter,
                    nativeKey = Sc68OptionKeys.AMIGA_FILTER
                )
                intSliderOpt(
                    id = "sc68_amiga_blend",
                    title = "Amiga blend",
                    description = "Paula left/right voice blend factor (128 is mono-like).",
                    prefKey = CorePreferenceKeys.SC68_AMIGA_BLEND,
                    defaultValue = Sc68Defaults.amigaBlend,
                    valueRange = 0..255,
                    step = 1,
                    nativeKey = Sc68OptionKeys.AMIGA_BLEND,
                    formatValue = { it.toString() }
                )
                intChoiceOpt(
                    id = "sc68_amiga_clock",
                    title = "Amiga clock",
                    description = "Paula timing standard.",
                    prefKey = CorePreferenceKeys.SC68_AMIGA_CLOCK,
                    defaultValue = Sc68Defaults.amigaClock,
                    choices = listOf(IntChoice(0, "PAL"), IntChoice(1, "NTSC")),
                    nativeKey = Sc68OptionKeys.AMIGA_CLOCK
                )
            }

            DecoderNames.UADE -> {
                boolOpt(
                    id = "uade_filter",
                    title = "Paula filter",
                    description = "Enable Paula low-pass filter emulation.",
                    prefKey = CorePreferenceKeys.UADE_FILTER_ENABLED,
                    defaultValue = UadeDefaults.filterEnabled,
                    nativeKey = UadeOptionKeys.FILTER_ENABLED
                )
                boolOpt(
                    id = "uade_ntsc",
                    title = "NTSC mode",
                    description = "Use NTSC timing instead of PAL timing.",
                    prefKey = CorePreferenceKeys.UADE_NTSC_MODE,
                    defaultValue = UadeDefaults.ntscMode,
                    nativeKey = UadeOptionKeys.NTSC_MODE
                )
                intChoiceOpt(
                    id = "uade_panning",
                    title = "Panning",
                    description = "Stereo crossfeed profile for Paula voices.",
                    prefKey = CorePreferenceKeys.UADE_PANNING_MODE,
                    defaultValue = UadeDefaults.panningMode,
                    choices = UadeConfig.panningModeChoices,
                    nativeKey = UadeOptionKeys.PANNING_MODE
                )
            }

            DecoderNames.HIVELY_TRACKER -> {
                intChoiceOpt(
                    id = "hively_panning",
                    title = "Stereo panning",
                    description = "Channel stereo spread profile used by HivelyTracker playback.",
                    prefKey = CorePreferenceKeys.HIVELYTRACKER_PANNING_MODE,
                    defaultValue = HivelyTrackerDefaults.panningMode,
                    choices = HivelyTrackerConfig.panningModeChoices,
                    nativeKey = HivelyTrackerOptionKeys.PANNING_MODE
                )
                intChoiceOpt(
                    id = "hively_gain",
                    title = "Replay mix gain",
                    description = "Output gain inside HivelyTracker before the app-level volume chain.",
                    prefKey = CorePreferenceKeys.HIVELYTRACKER_MIX_GAIN_PERCENT,
                    defaultValue = HivelyTrackerDefaults.mixGainPercent,
                    choices = HivelyTrackerConfig.mixGainPercentChoices,
                    nativeKey = HivelyTrackerOptionKeys.MIX_GAIN_PERCENT
                )
            }

            DecoderNames.KLYSTRACK -> {
                intChoiceOpt(
                    id = "klystrack_quality",
                    title = "Replay quality",
                    description = "Klystron oversampling quality. Higher values improve high-frequency fidelity and use more CPU.",
                    prefKey = CorePreferenceKeys.KLYSTRACK_PLAYER_QUALITY,
                    defaultValue = KlystrackDefaults.playerQuality,
                    choices = KlystrackConfig.playerQualityChoices,
                    nativeKey = KlystrackOptionKeys.PLAYER_QUALITY
                )
            }

            DecoderNames.LIB_DN_FAMITRACKER -> {
                boolOpt(
                    id = "dnft_seek_exact",
                    title = "Exact seeking",
                    description = "Emulate every tick when seeking. Sample-accurate but takes seconds on long songs.",
                    prefKey = CorePreferenceKeys.DNFAMITRACKER_SEEK_EXACT,
                    defaultValue = DnfamitrackerDefaults.seekExact,
                    nativeKey = DnfamitrackerOptionKeys.SEEK_EXACT
                )
                boolOpt(
                    id = "dnft_dc_block",
                    title = "Scope DC blocker",
                    description = "Center channel scope waveforms with a persistent DC blocker.",
                    prefKey = CorePreferenceKeys.DNFAMITRACKER_SCOPE_DC_BLOCK,
                    defaultValue = DnfamitrackerDefaults.scopeDcBlock,
                    nativeKey = DnfamitrackerOptionKeys.SCOPE_DC_BLOCK
                )
            }

            DecoderNames.FURNACE -> {
                boolOpt(
                    id = "furnace_dc_block",
                    title = "Scope DC blocker",
                    description = "Center channel scope waveforms with a persistent DC blocker.",
                    prefKey = CorePreferenceKeys.FURNACE_SCOPE_DC_BLOCK,
                    defaultValue = FurnaceDefaults.scopeDcBlock,
                    nativeKey = FurnaceOptionKeys.SCOPE_DC_BLOCK
                )
                intChoiceOpt(
                    id = "furnace_ym2612",
                    title = "YM2612 core",
                    description = "Default FM core for Genesis/Mega Drive chip playback.",
                    prefKey = CorePreferenceKeys.FURNACE_YM2612_CORE,
                    defaultValue = FurnaceDefaults.ym2612Core,
                    choices = FurnaceConfig.ym2612CoreChoices,
                    nativeKey = FurnaceOptionKeys.YM2612_CORE
                )
                intChoiceOpt(
                    id = "furnace_sn",
                    title = "SN76489 core",
                    description = "Default PSG emulation core.",
                    prefKey = CorePreferenceKeys.FURNACE_SN_CORE,
                    defaultValue = FurnaceDefaults.snCore,
                    choices = FurnaceConfig.snCoreChoices,
                    nativeKey = FurnaceOptionKeys.SN_CORE
                )
                intChoiceOpt(
                    id = "furnace_nes",
                    title = "NES core",
                    description = "Default APU emulation backend for NES-family chips.",
                    prefKey = CorePreferenceKeys.FURNACE_NES_CORE,
                    defaultValue = FurnaceDefaults.nesCore,
                    choices = FurnaceConfig.nesCoreChoices,
                    nativeKey = FurnaceOptionKeys.NES_CORE
                )
                intChoiceOpt(
                    id = "furnace_c64",
                    title = "C64 core",
                    description = "Default SID emulation core for C64 systems.",
                    prefKey = CorePreferenceKeys.FURNACE_C64_CORE,
                    defaultValue = FurnaceDefaults.c64Core,
                    choices = FurnaceConfig.c64CoreChoices,
                    nativeKey = FurnaceOptionKeys.C64_CORE
                )
                intChoiceOpt(
                    id = "furnace_dsid",
                    title = "dSID quality",
                    description = "Quality level used by the dSID backend.",
                    prefKey = CorePreferenceKeys.FURNACE_DSID_QUALITY,
                    defaultValue = FurnaceDefaults.dsidQuality,
                    choices = FurnaceConfig.qualityChoices,
                    nativeKey = FurnaceOptionKeys.DSID_QUALITY
                )
                intChoiceOpt(
                    id = "furnace_gb",
                    title = "Game Boy quality",
                    description = "Quality/performance level for the Game Boy core.",
                    prefKey = CorePreferenceKeys.FURNACE_GB_QUALITY,
                    defaultValue = FurnaceDefaults.gbQuality,
                    choices = FurnaceConfig.qualityChoices,
                    nativeKey = FurnaceOptionKeys.GB_QUALITY
                )
                intChoiceOpt(
                    id = "furnace_ay",
                    title = "AY core",
                    description = "Default AY-3-8910/YM2149 core selection.",
                    prefKey = CorePreferenceKeys.FURNACE_AY_CORE,
                    defaultValue = FurnaceDefaults.ayCore,
                    choices = FurnaceConfig.ayCoreChoices,
                    nativeKey = FurnaceOptionKeys.AY_CORE
                )
            }

            DecoderNames.LIBXMP -> {
                intChoiceOpt(
                    id = "xmp_interp",
                    title = "Interpolation",
                    description = "Sample interpolation used by the mixer.",
                    prefKey = CorePreferenceKeys.XMP_INTERPOLATION,
                    defaultValue = XmpDefaults.interpolation,
                    choices = XmpConfig.interpolationChoices,
                    nativeKey = XmpOptionKeys.INTERPOLATION,
                    formatNative = { XmpConfig.interpolationOptionValue(it) }
                )
                intSliderOpt(
                    id = "xmp_stereo",
                    title = "Stereo separation",
                    description = "Sets mixer stereo separation. Negative values reverse stereo.",
                    prefKey = CorePreferenceKeys.XMP_STEREO_SEPARATION_PERCENT,
                    defaultValue = XmpDefaults.stereoSeparationPercent,
                    valueRange = -100..100,
                    step = 5,
                    nativeKey = XmpOptionKeys.STEREO_SEPARATION,
                    formatValue = { "$it%" }
                )
                intChoiceOpt(
                    id = "xmp_amiga_model",
                    title = "Amiga mixing",
                    description = "Paula mixer model used for Amiga MODs. The A500 has the fixed 6 kHz filter, the A1200 the lighter leakage filter, and both follow the LED filter when the module enables it.",
                    prefKey = CorePreferenceKeys.XMP_AMIGA_MODEL,
                    defaultValue = XmpDefaults.amigaModel,
                    choices = XmpConfig.amigaModelChoices,
                    nativeKey = XmpOptionKeys.AMIGA_MODEL
                )
                intSliderOpt(
                    id = "xmp_amiga_stereo",
                    title = "Amiga stereo separation",
                    description = "Stereo separation used specifically for Amiga modules.",
                    prefKey = CorePreferenceKeys.XMP_AMIGA_STEREO_SEPARATION_PERCENT,
                    defaultValue = XmpDefaults.amigaStereoSeparationPercent,
                    valueRange = -100..100,
                    step = 5,
                    nativeKey = XmpOptionKeys.AMIGA_STEREO_SEPARATION,
                    formatValue = { "$it%" }
                )
            }

            DecoderNames.UFMOD -> {
                val flags = storedUfmodQuirks(prefs)
                fun updateFlags(next: Int) {
                    prefs.edit().putInt(CorePreferenceKeys.UFMOD_QUIRKS, next).apply()
                    pushOpt(UfmodOptionKeys.QUIRKS, next.toString())
                    callbacks.onChanged()
                }
                opts += SettingsRowItem.Switch(
                    id = "ufmod_q1",
                    title = "Unclamped global volume slide",
                    description = "Preserves volume-slide behavior above the normal XM range.",
                    checked = (flags and 1) != 0,
                    onCheckedChange = { checked -> updateFlags(if (checked) flags or 1 else flags and 1.inv()) }
                )
                opts += SettingsRowItem.Switch(
                    id = "ufmod_q2",
                    title = "Persistent looping voices",
                    description = "Keeps looping voices active after their note volume reaches zero.",
                    checked = (flags and 2) != 0,
                    onCheckedChange = { checked -> updateFlags(if (checked) flags or 2 else flags and 2.inv()) }
                )
            }
        }

        if (opts.isNotEmpty()) {
            rows += SettingsRowItem.SectionHeader("sec_core_options", "Core options")
            rows += opts
        }
    }

    private fun appendGenericOutputRows(
        rows: MutableList<SettingsRowItem>,
        coreName: String,
        prefs: CorePreferences,
        callbacks: DetailCallbacks
    ) {
        val caps = runCatching { NativeBridge.getCoreCapabilities(coreName) }.getOrDefault(0)
        val fixedSampleRateHz = runCatching { NativeBridge.getCoreFixedSampleRateHz(coreName) }.getOrDefault(0)
        val supportsConfigurableRate = supportsCustomSampleRate(caps)
        val supportsLiveRateChange = supportsLiveSampleRateChange(caps)
        val hasFixedRate = hasFixedSampleRate(caps) && fixedSampleRateHz > 0

        val ratePrefKey = sampleRatePrefKeyFor(coreName)
        val selectedHz = if (hasFixedRate) {
            fixedSampleRateHz
        } else if (ratePrefKey != null) {
            prefs.getInt(ratePrefKey, 0)
        } else {
            fixedSampleRateHz
        }

        val fixedRateLabel = if (fixedSampleRateHz > 0) {
            if (fixedSampleRateHz % 1000 == 0) {
                "${fixedSampleRateHz / 1000} kHz"
            } else {
                String.format(Locale.US, "%.1f kHz", fixedSampleRateHz / 1000.0)
            }
        } else {
            "unknown"
        }
        val sampleRateDescription = if (hasFixedRate) {
            "Internal render rate for this core: $fixedRateLabel."
        } else {
            "Preferred internal render sample rate for this core. Audio is resampled to the active output stream rate."
        }
        val sampleRateStatus = when {
            hasFixedRate -> "Fixed rate"
            supportsConfigurableRate && supportsLiveRateChange -> "Applies immediately"
            supportsConfigurableRate -> "Playback restart required"
            else -> "Not configurable"
        }
        val displayedValue = if (selectedHz <= 0) {
            "Auto"
        } else {
            sampleRateChoices.firstOrNull { it.first == selectedHz }?.second
                ?: String.format(Locale.US, "%,d Hz", selectedHz)
        }

        rows += SettingsRowItem.SectionHeader("sec_generic_output", "Generic output options")
        rows += SettingsRowItem.Navigation(
            id = "core_render_rate",
            title = "Render sample rate",
            description = sampleRateDescription,
            statusText = sampleRateStatus,
            valueText = displayedValue,
            showChevron = false,
            enabled = supportsConfigurableRate && ratePrefKey != null,
            onClick = {
                if (!supportsConfigurableRate || ratePrefKey == null) return@Navigation
                callbacks.onShowSingleChoice(
                    title = "Render sample rate",
                    options = sampleRateChoices.map { it.first.toString() to it.second },
                    selectedKey = selectedHz.toString()
                ) { picked ->
                    val hz = picked.toIntOrNull() ?: 0
                    prefs.edit().putInt(ratePrefKey, hz).apply()
                    runCatching { NativeBridge.setCoreOutputSampleRate(coreName, hz) }
                    callbacks.onChanged()
                }
            }
        )
    }

    private fun appendInfoRows(
        rows: MutableList<SettingsRowItem>,
        coreName: String,
        isPlatformDolby: Boolean,
        callbacks: DetailCallbacks
    ) {
        val caps = if (isPlatformDolby) {
            PLAYBACK_CAP_SEEK or PLAYBACK_CAP_RELIABLE_DURATION or
                PLAYBACK_CAP_LIVE_REPEAT_MODE or PLAYBACK_CAP_ASYNC_DIRECT_SEEK
        } else {
            runCatching { NativeBridge.getCoreCapabilities(coreName) }.getOrDefault(0)
        }
        val repeatCaps = if (isPlatformDolby) {
            REPEAT_CAP_TRACK
        } else {
            runCatching { NativeBridge.getCoreRepeatModeCapabilities(coreName) }.getOrDefault(0)
        }
        val timelineMode = if (isPlatformDolby) {
            TIMELINE_MODE_CONTINUOUS_LINEAR
        } else {
            runCatching { NativeBridge.getCoreTimelineMode(coreName) }.getOrDefault(0)
        }
        val capabilitySections = buildCoreCapabilitySections(
            playbackCapabilities = caps,
            repeatCapabilities = repeatCaps,
            timelineMode = timelineMode
        )
        val aboutEntity = AboutCatalog.resolveCoreForPlugin(coreName)

        rows += SettingsRowItem.SectionHeader("sec_core_info", "Info")
        if (capabilitySections.isNotEmpty()) {
            rows += SettingsRowItem.Navigation(
                id = "core_capabilities",
                title = "Core capabilities",
                description = "Reported seek, repeat, timeline, and output capability flags for this core.",
                iconRes = R.drawable.ic_info,
                showChevron = false,
                onClick = { callbacks.onShowCoreCapabilities(coreName) }
            )
        }
        if (aboutEntity != null) {
            rows += SettingsRowItem.Navigation(
                id = "core_about",
                title = "About this core",
                description = "Credits, license info, upstream links, and integration notes.",
                iconRes = R.drawable.ic_info,
                showChevron = false,
                onClick = { callbacks.onShowAboutEntity(aboutEntity) }
            )
        }
        rows += SettingsRowItem.Navigation(
            id = "core_reset",
            title = "Reset core settings",
            description = "Reset this core's settings to their defaults.",
            showChevron = false,
            isDestructive = true,
            onClick = { callbacks.onRequestPluginReset(coreName) }
        )
    }

    fun buildVgmPlayChipSettings(
        prefs: CorePreferences,
        callbacks: DetailCallbacks
    ): List<SettingsRowItem> {
        val rows = mutableListOf<SettingsRowItem>()
        rows += SettingsRowItem.SectionHeader("sec_vgm_chips", "Chip emulator cores", isFirst = true)
        VgmPlayConfig.chipCoreSpecs.forEach { spec ->
            val prefKey = CorePreferenceKeys.vgmPlayChipCoreKey(spec.key)
            val current = prefs.getInt(prefKey, spec.defaultValue)
            rows += choiceRow(
                id = "vgm_chip_${spec.key}",
                title = "${spec.title} emulator core",
                description = "Select the emulation core used for ${spec.title}.",
                selectedValue = current,
                choices = spec.choices.map { IntChoice(it.value, it.label) },
                callbacks = callbacks
            ) { selected ->
                prefs.edit().putInt(prefKey, selected).apply()
                runCatching {
                    NativeBridge.setCoreOption(
                        DecoderNames.VGM_PLAY,
                        "${VgmPlayOptionKeys.CHIP_CORE_PREFIX}${spec.key}",
                        selected.toString()
                    )
                }
                callbacks.onChanged()
            }
        }
        return rows
    }

    private fun choiceRow(
        id: String,
        title: String,
        description: String,
        selectedValue: Int,
        choices: List<IntChoice>,
        callbacks: DetailCallbacks,
        onSelected: (Int) -> Unit
    ): SettingsRowItem.Navigation {
        val label = choices.firstOrNull { it.value == selectedValue }?.label
            ?: choices.firstOrNull()?.label.orEmpty()
        return SettingsRowItem.Navigation(
            id = id,
            title = title,
            description = description,
            valueText = label,
            showChevron = false,
            onClick = {
                callbacks.onShowSingleChoice(
                    title = title,
                    options = choices.map { it.value.toString() to it.label },
                    selectedKey = selectedValue.toString()
                ) { picked ->
                    picked.toIntOrNull()?.let(onSelected)
                }
            }
        )
    }

    private fun sampleRatePrefKeyFor(coreName: String): String? = when (coreName) {
        DecoderNames.FFMPEG -> CorePreferenceKeys.CORE_RATE_FFMPEG
        DecoderNames.LIB_OPEN_MPT -> CorePreferenceKeys.CORE_RATE_OPENMPT
        DecoderNames.VGM_PLAY -> CorePreferenceKeys.CORE_RATE_VGMPLAY
        DecoderNames.GAME_MUSIC_EMU -> CorePreferenceKeys.CORE_RATE_GME
        DecoderNames.C_RSID -> CorePreferenceKeys.CORE_RATE_CRSID
        DecoderNames.LIB_SID_PLAY_FP -> CorePreferenceKeys.CORE_RATE_SIDPLAYFP
        DecoderNames.LAZY_USF2 -> CorePreferenceKeys.CORE_RATE_LAZYUSF2
        DecoderNames.AD_PLUG -> CorePreferenceKeys.CORE_RATE_ADPLUG
        DecoderNames.HIVELY_TRACKER -> CorePreferenceKeys.CORE_RATE_HIVELYTRACKER
        DecoderNames.KLYSTRACK -> CorePreferenceKeys.CORE_RATE_KLYSTRACK
        DecoderNames.LIB_DN_FAMITRACKER -> CorePreferenceKeys.CORE_RATE_DNFAMITRACKER
        DecoderNames.FURNACE -> CorePreferenceKeys.CORE_RATE_FURNACE
        DecoderNames.SC68 -> CorePreferenceKeys.CORE_RATE_SC68
        DecoderNames.UADE -> CorePreferenceKeys.CORE_RATE_UADE
        DecoderNames.LIBXMP -> CorePreferenceKeys.CORE_RATE_XMP
        DecoderNames.UFMOD -> CorePreferenceKeys.CORE_RATE_UFMOD
        DecoderNames.FLUID_SYNTH -> CorePreferenceKeys.CORE_RATE_FLUIDSYNTH
        DecoderNames.AYFLY -> CorePreferenceKeys.CORE_RATE_AYFLY
        else -> null
    }
}
