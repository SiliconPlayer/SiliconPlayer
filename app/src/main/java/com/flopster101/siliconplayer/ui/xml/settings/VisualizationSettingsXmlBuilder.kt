package com.flopster101.siliconplayer.ui.xml.settings

import android.content.Context
import com.flopster101.siliconplayer.AppDefaults
import com.flopster101.siliconplayer.AppPreferenceKeys
import com.flopster101.siliconplayer.CpuHardwareDetector
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.SettingsRoute
import com.flopster101.siliconplayer.StarfieldPreset
import com.flopster101.siliconplayer.VisualizationChannelScopeAntialiasMethod
import com.flopster101.siliconplayer.VisualizationChannelScopeBackgroundMode
import com.flopster101.siliconplayer.VisualizationChannelScopeLayout
import com.flopster101.siliconplayer.VisualizationChannelScopeTextAnchor
import com.flopster101.siliconplayer.VisualizationChannelScopeTextColorMode
import com.flopster101.siliconplayer.VisualizationChannelScopeTextFont
import com.flopster101.siliconplayer.VisualizationChannelScopeTrackTransition
import com.flopster101.siliconplayer.VisualizationChannelScopeTriggerAlgorithm
import com.flopster101.siliconplayer.VisualizationChannelScopeVolumeFormat
import com.flopster101.siliconplayer.VisualizationChannelScopeWaveRenderMode
import com.flopster101.siliconplayer.VisualizationFullscreenMode
import com.flopster101.siliconplayer.VisualizationMode
import com.flopster101.siliconplayer.VisualizationNoteNameFormat
import com.flopster101.siliconplayer.VisualizationOscColorMode
import com.flopster101.siliconplayer.VisualizationOscFpsMode
import com.flopster101.siliconplayer.VisualizationOscTriggerMode
import com.flopster101.siliconplayer.VisualizationPerformanceMode
import com.flopster101.siliconplayer.VisualizationProjectMResolutionMode
import com.flopster101.siliconplayer.VisualizationRenderBackend
import com.flopster101.siliconplayer.VisualizationVuAnchor
import com.flopster101.siliconplayer.channelScopeVisibleElementOptions
import com.flopster101.siliconplayer.channelScopeVisibleElementsSummary
import com.flopster101.siliconplayer.defaultChannelScopeTextSizeSp
import com.flopster101.siliconplayer.defaultChannelScopeVisibleElementSelection
import com.flopster101.siliconplayer.defaultMeshSize
import com.flopster101.siliconplayer.downloads.formatByteSize
import com.flopster101.siliconplayer.parseEnabledVisualizationModes
import com.flopster101.siliconplayer.platform.AndroidAppPreferences
import com.flopster101.siliconplayer.platform.CorePreferences
import com.flopster101.siliconplayer.putChannelScopeVisibleElementSelection
import com.flopster101.siliconplayer.readChannelScopeVisibleElementSelection
import com.flopster101.siliconplayer.resetVisualizationBarsSettings
import com.flopster101.siliconplayer.resetVisualizationChannelScopeSettings
import com.flopster101.siliconplayer.resetVisualizationOscilloscopeSettings
import com.flopster101.siliconplayer.resetVisualizationProjectMSettings
import com.flopster101.siliconplayer.resetVisualizationVuSettings
import com.flopster101.siliconplayer.resolveEffectiveVisualizationPerformanceMode
import com.flopster101.siliconplayer.serializeEnabledVisualizationModes
import com.flopster101.siliconplayer.supportsProjectM
import com.flopster101.siliconplayer.supportsVulkanRendering
import com.flopster101.siliconplayer.ui.screens.starfieldKeysFor
import com.flopster101.siliconplayer.ui.screens.starfieldPresetTuneFor
import com.flopster101.siliconplayer.ui.screens.writeStarfieldFactoryTune
import com.flopster101.siliconplayer.ui.visualization.channel.ChannelScopeGainMapping
import com.flopster101.siliconplayer.ui.visualization.gl.ProjectMPack
import com.flopster101.siliconplayer.ui.visualization.gl.ProjectMPresetDownloader
import com.flopster101.siliconplayer.ui.visualization.gl.ProjectMPresetSet
import com.flopster101.siliconplayer.ui.visualization.gl.ProjectMPresetSets
import com.flopster101.siliconplayer.ui.visualization.gl.SiliconVisNativeBridge
import com.flopster101.siliconplayer.ui.xml.dialogs.ColorPickerXmlDialog
import com.flopster101.siliconplayer.ui.xml.dialogs.FloatingGroupedToggleOption
import com.flopster101.siliconplayer.ui.xml.dialogs.FloatingSingleChoiceOption
import com.flopster101.siliconplayer.ui.xml.dialogs.showFloatingConfirmDialog
import com.flopster101.siliconplayer.ui.xml.dialogs.showFloatingGroupedToggleDialog
import com.flopster101.siliconplayer.ui.xml.dialogs.showFloatingSingleChoiceDialog
import com.flopster101.siliconplayer.ui.xml.dialogs.showFloatingTextInputDialog
import com.flopster101.siliconplayer.ui.xml.dialogs.showSteppedIntSliderDialog
import java.io.File
import java.util.Locale

internal object VisualizationSettingsXmlBuilder {

    data class ProjectMUiState(
        val presetCount: Int? = null,
        val indexing: Boolean = false,
        val downloadingId: String? = null,
        val downloadProgressBytes: Long = 0L,
        val downloadTotalBytes: Long? = null,
        val downloadSpeedBps: Long? = null,
        val downloadError: String? = null
    )

    interface ProjectMCallbacks {
        fun onStartDownload(pack: ProjectMPack)
        fun onCancelDownload()
        fun onRemovePack(pack: ProjectMPack)
        fun onReindex()
    }

    private data class PageEntry(
        val route: SettingsRoute,
        val mode: VisualizationMode,
        val title: String,
        val description: String,
        val iconRes: Int
    )

    private val basicPages = listOf(
        PageEntry(
            route = SettingsRoute.VisualizationBasicBars,
            mode = VisualizationMode.Bars,
            title = "Bars",
            description = "Spectrum bars over artwork or blank background.",
            iconRes = R.drawable.ic_graphic_eq
        ),
        PageEntry(
            route = SettingsRoute.VisualizationBasicOscilloscope,
            mode = VisualizationMode.Oscilloscope,
            title = "Oscilloscope",
            description = "Waveform scope in mono or stereo.",
            iconRes = R.drawable.ic_monitor_heart
        ),
        PageEntry(
            route = SettingsRoute.VisualizationBasicVuMeters,
            mode = VisualizationMode.VuMeters,
            title = "VU meters",
            description = "Channel level meters with configurable anchor.",
            iconRes = R.drawable.ic_equalizer
        )
    )

    private val advancedPagesAll = listOf(
        PageEntry(
            route = SettingsRoute.VisualizationAdvancedChannelScope,
            mode = VisualizationMode.ChannelScope,
            title = "Channel scope",
            description = "Per-channel scope-style visualization for supported cores.",
            iconRes = R.drawable.ic_monitor_heart
        ),
        PageEntry(
            route = SettingsRoute.VisualizationAdvancedStarfield,
            mode = VisualizationMode.Starfield,
            title = "Starfield",
            description = "Hyperspace flight with beat follow and trails.",
            iconRes = R.drawable.ic_star_filled
        ),
        PageEntry(
            route = SettingsRoute.VisualizationAdvancedProjectM,
            mode = VisualizationMode.ProjectM,
            title = "projectM",
            description = "MilkDrop preset packs and projectM settings.",
            iconRes = R.drawable.ic_auto_awesome
        )
    )

    private fun readEnabledModes(prefs: CorePreferences): Set<VisualizationMode> {
        val parsed = parseEnabledVisualizationModes(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_ENABLED_MODES, null)
        )
        val projectMMigrated = prefs.getBoolean(
            AppPreferenceKeys.VISUALIZATION_ENABLED_MODES_PROJECTM_MIGRATED,
            false
        )
        val starfieldMigrated = prefs.getBoolean(
            AppPreferenceKeys.VISUALIZATION_ENABLED_MODES_STARFIELD_MIGRATED,
            false
        )
        if (projectMMigrated && starfieldMigrated) return parsed
        var result = parsed
        if (!projectMMigrated) result = result + VisualizationMode.ProjectM
        if (!starfieldMigrated) result = result + VisualizationMode.Starfield
        prefs.edit()
            .putBoolean(AppPreferenceKeys.VISUALIZATION_ENABLED_MODES_PROJECTM_MIGRATED, true)
            .putBoolean(AppPreferenceKeys.VISUALIZATION_ENABLED_MODES_STARFIELD_MIGRATED, true)
            .putString(
                AppPreferenceKeys.VISUALIZATION_ENABLED_MODES,
                serializeEnabledVisualizationModes(result)
            )
            .apply()
        return result
    }

    private fun modeIconRes(mode: VisualizationMode): Int = when (mode) {
        VisualizationMode.Off -> R.drawable.ic_block
        VisualizationMode.Bars -> R.drawable.ic_graphic_eq
        VisualizationMode.Oscilloscope -> R.drawable.ic_monitor_heart
        VisualizationMode.VuMeters -> R.drawable.ic_equalizer
        VisualizationMode.ChannelScope -> R.drawable.ic_monitor_heart
        VisualizationMode.Starfield -> R.drawable.ic_star_filled
        VisualizationMode.ProjectM -> R.drawable.ic_auto_awesome
    }

    private fun formatHex(argb: Int): String = String.format(Locale.US, "#%06X", argb and 0xFFFFFF)

    private fun valuePickerRow(
        id: String,
        title: String,
        description: String,
        valueText: String,
        onClick: () -> Unit
    ): SettingsRowItem.Navigation = SettingsRowItem.Navigation(
        id = id,
        title = title,
        description = description,
        valueText = valueText,
        showChevron = false,
        onClick = onClick
    )

    private fun showColorModeDialog(
        context: Context,
        title: String,
        options: List<VisualizationOscColorMode>,
        selected: VisualizationOscColorMode,
        onSelect: (VisualizationOscColorMode) -> Unit
    ) {
        showFloatingSingleChoiceDialog(
            context = context,
            title = title,
            selectedValue = selected,
            options = options.map { FloatingSingleChoiceOption(it, it.label) },
            onSelected = onSelect
        )
    }

    private fun noArtworkColorOptions(): List<VisualizationOscColorMode> = listOf(
        VisualizationOscColorMode.Monet,
        VisualizationOscColorMode.White,
        VisualizationOscColorMode.Custom
    )

    private fun withArtworkColorOptions(): List<VisualizationOscColorMode> = listOf(
        VisualizationOscColorMode.Artwork,
        VisualizationOscColorMode.Monet,
        VisualizationOscColorMode.White,
        VisualizationOscColorMode.Custom
    )

    fun buildRoot(
        context: Context,
        prefs: CorePreferences,
        onNavigate: (SettingsRoute) -> Unit,
        onChanged: () -> Unit
    ): List<SettingsRowItem> = buildList {
        val projectMSupported = runCatching { supportsProjectM(context) }.getOrDefault(false)
        val advancedPages = advancedPagesAll.filter { it.mode != VisualizationMode.ProjectM || projectMSupported }
        val toggleableModes = (basicPages + advancedPages).map { it.mode }
        val currentMode = VisualizationMode.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_MODE, VisualizationMode.Off.storageValue)
        )
        val enabledModes = readEnabledModes(prefs)
        val perfMode = VisualizationPerformanceMode.fromStorage(
            prefs.getString(
                AppPreferenceKeys.VISUALIZATION_PERFORMANCE_MODE,
                AppDefaults.Visualization.performanceMode.storageValue
            )
        )
        val effectivePerfMode = resolveEffectiveVisualizationPerformanceMode(perfMode, isWatch = false)
        val perfDesc = when (perfMode) {
            VisualizationPerformanceMode.Auto -> "Auto (${effectivePerfMode.label}) • ${CpuHardwareDetector.info.summary}"
            VisualizationPerformanceMode.HighPerformance -> "High performance • Elevated thread priority"
            VisualizationPerformanceMode.Balanced -> "Balanced • Standard display priority"
            VisualizationPerformanceMode.PowerSaving -> "Power saving • Lower thread priority"
        }
        val fallbackMode = VisualizationMode.fromStorage(
            prefs.getString(
                AppPreferenceKeys.VISUALIZATION_ADVANCED_FALLBACK_MODE,
                VisualizationMode.Bars.storageValue
            )
        ).takeIf { it != VisualizationMode.Off } ?: VisualizationMode.Bars
        val fullscreenMode = VisualizationFullscreenMode.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_FULLSCREEN_MODE, null)
        )
        val showDebugInfo = prefs.getBoolean(
            AppPreferenceKeys.VISUALIZATION_SHOW_DEBUG_INFO,
            AppDefaults.Visualization.showDebugInfo
        )
        val keepScreenOn = prefs.getBoolean(
            AppPreferenceKeys.VISUALIZATION_KEEP_SCREEN_ON,
            AppDefaults.Visualization.keepScreenOn
        )

        add(SettingsRowItem.SectionHeader("sec_vis_general", "General", isFirst = true))
        add(valuePickerRow(
            id = "vis_current_mode",
            title = "Current visualization",
            description = "Choose what renders on the player and fullscreen canvas.",
            valueText = currentMode.label
        ) {
            val available = (listOf(VisualizationMode.Off) + toggleableModes.filter { it in enabledModes })
                .filter { it != VisualizationMode.ProjectM || projectMSupported }
            showFloatingSingleChoiceDialog(
                context = context,
                title = "Visualization mode",
                selectedValue = currentMode,
                options = available.map { mode ->
                    FloatingSingleChoiceOption(
                        value = mode,
                        label = mode.label,
                        iconRes = modeIconRes(mode)
                    )
                },
                description = "Available modes depend on enabled visualizations and current core/song.",
                showCancelButton = false
            ) { mode ->
                prefs.edit()
                    .putString(AppPreferenceKeys.VISUALIZATION_MODE, mode.storageValue)
                    .putString(AppPreferenceKeys.VISUALIZATION_REQUESTED_MODE, mode.storageValue)
                    .apply()
                onChanged()
            }
        })
        add(SettingsRowItem.Navigation(
            id = "vis_enabled_modes",
            title = "Enabled visualizations",
            description = "${enabledModes.size}/${toggleableModes.size} modes enabled",
            showChevron = false,
            onClick = {
                val options = buildList {
                    basicPages.forEach { page ->
                        add(FloatingGroupedToggleOption("Basic visualizations", page.mode, page.title))
                    }
                    advancedPages.forEach { page ->
                        add(FloatingGroupedToggleOption("Advanced visualizations", page.mode, page.title))
                    }
                }
                showFloatingGroupedToggleDialog(
                    context = context,
                    title = "Enabled visualizations",
                    options = options,
                    selectedValues = enabledModes,
                    emptyGroupLabels = listOf("Specialized visualizations"),
                    selectAllValues = basicPages.map { it.mode }.toSet()
                ) { selected ->
                    prefs.edit()
                        .putString(
                            AppPreferenceKeys.VISUALIZATION_ENABLED_MODES,
                            serializeEnabledVisualizationModes(selected)
                        )
                        .apply()
                    onChanged()
                }
            }
        ))
        if (!projectMSupported) {
            add(SettingsRowItem.Hint(
                id = "hint_projectm_unsupported",
                text = "projectM requires OpenGL ES 3.0, which this device doesn't support. It is unavailable."
            ))
        }
        add(valuePickerRow(
            id = "vis_perf_mode",
            title = "Visualization performance mode",
            description = perfDesc,
            valueText = perfMode.label
        ) {
            showFloatingSingleChoiceDialog(
                context = context,
                title = "Visualization performance mode",
                selectedValue = perfMode,
                options = VisualizationPerformanceMode.entries.map {
                    FloatingSingleChoiceOption(it, it.label)
                },
                description = "Controls thread priority and scheduling for visualization rendering.",
                showCancelButton = false
            ) { mode ->
                prefs.edit()
                    .putString(AppPreferenceKeys.VISUALIZATION_PERFORMANCE_MODE, mode.storageValue)
                    .apply()
                onChanged()
            }
        })

        add(SettingsRowItem.SectionHeader("sec_vis_behavior", "Behavior"))
        add(valuePickerRow(
            id = "vis_fallback_mode",
            title = "Fallback visualizer",
            description = "Shown when the selected visualization is unavailable for the current track.",
            valueText = fallbackMode.label
        ) {
            val options = listOf(
                VisualizationMode.Bars,
                VisualizationMode.Oscilloscope,
                VisualizationMode.VuMeters,
                VisualizationMode.ProjectM,
                VisualizationMode.Starfield
            )
            showFloatingSingleChoiceDialog(
                context = context,
                title = "Fallback visualizer",
                selectedValue = fallbackMode,
                options = options.map { FloatingSingleChoiceOption(it, it.label) },
                description = "Shown when the selected visualization is unavailable for the current track.",
                showCancelButton = false
            ) { mode ->
                prefs.edit()
                    .putString(AppPreferenceKeys.VISUALIZATION_ADVANCED_FALLBACK_MODE, mode.storageValue)
                    .apply()
                onChanged()
            }
        })
        add(SettingsRowItem.Switch(
            id = "vis_debug_overlay",
            title = "Show debug info overlay",
            description = "Show renderer backend and frame timing/FPS overlay for visualizations.",
            checked = showDebugInfo,
            onCheckedChange = { enabled ->
                prefs.edit().putBoolean(AppPreferenceKeys.VISUALIZATION_SHOW_DEBUG_INFO, enabled).apply()
                onChanged()
            }
        ))
        add(SettingsRowItem.Switch(
            id = "vis_keep_screen_on",
            title = "Keep screen on with visualization",
            description = "Prevent screen from turning off while a visualization is visible and playing.",
            checked = keepScreenOn,
            onCheckedChange = { enabled ->
                prefs.edit().putBoolean(AppPreferenceKeys.VISUALIZATION_KEEP_SCREEN_ON, enabled).apply()
                onChanged()
            }
        ))

        add(SettingsRowItem.SectionHeader("sec_vis_fullscreen", "Fullscreen"))
        add(valuePickerRow(
            id = "vis_fullscreen_mode",
            title = "Fullscreen mode",
            description = "Choose between complete and compact fullscreen layouts.",
            valueText = fullscreenMode.label
        ) {
            showFloatingSingleChoiceDialog(
                context = context,
                title = "Fullscreen mode",
                selectedValue = fullscreenMode,
                options = listOf(VisualizationFullscreenMode.Complete, VisualizationFullscreenMode.Compact)
                    .map { FloatingSingleChoiceOption(it, it.label) },
                description = "Complete shows full controls, Compact shows only transport and title.",
                showCancelButton = false
            ) { mode ->
                prefs.edit()
                    .putString(AppPreferenceKeys.VISUALIZATION_FULLSCREEN_MODE, mode.storageValue)
                    .apply()
                onChanged()
            }
        })
        add(SettingsRowItem.Navigation(
            id = "nav_vis_ticker",
            title = "Track ticker",
            description = "Show the new track's title, artist and format on song change in fullscreen.",
            showChevron = true,
            onClick = { onNavigate(SettingsRoute.VisualizationTrackTicker) }
        ))

        add(SettingsRowItem.SectionHeader("sec_vis_types", "Visualization types"))
        add(SettingsRowItem.Navigation(
            id = "nav_vis_basic",
            title = "Basic visualization settings",
            description = "Configure Bars, Oscilloscope, and VU meters.",
            showChevron = true,
            onClick = { onNavigate(SettingsRoute.VisualizationBasic) }
        ))
        add(SettingsRowItem.Navigation(
            id = "nav_vis_advanced",
            title = "Advanced visualization settings",
            description = "Configure core-specific and specialized visualizations.",
            showChevron = true,
            onClick = { onNavigate(SettingsRoute.VisualizationAdvanced) }
        ))
    }

    fun buildTrackTicker(
        context: Context,
        prefs: CorePreferences,
        onChanged: () -> Unit
    ): List<SettingsRowItem> = buildList {
        val masterEnabled = prefs.getBoolean(AppPreferenceKeys.VISUALIZATION_TICKER_ENABLED, true)
        val durationSeconds = prefs.getInt(AppPreferenceKeys.VISUALIZATION_TICKER_DURATION_SECONDS, 5)
            .coerceIn(2, 15)

        add(SettingsRowItem.Switch(
            id = "ticker_enabled",
            title = "Show track ticker",
            description = "Show the new track's title, artist and format when the song changes in fullscreen.",
            checked = masterEnabled,
            onCheckedChange = { enabled ->
                prefs.edit().putBoolean(AppPreferenceKeys.VISUALIZATION_TICKER_ENABLED, enabled).apply()
                onChanged()
            }
        ))
        add(SettingsRowItem.Navigation(
            id = "ticker_duration",
            title = "Ticker duration",
            description = "$durationSeconds seconds",
            iconRes = R.drawable.ic_timer,
            showChevron = false,
            enabled = masterEnabled,
            onClick = {
                if (!masterEnabled) return@Navigation
                showFloatingSingleChoiceDialog(
                    context = context,
                    title = "Ticker duration",
                    selectedValue = durationSeconds,
                    options = listOf(2, 3, 5, 8, 10, 15).map { sec ->
                        FloatingSingleChoiceOption(
                            value = sec,
                            label = if (sec == 5) "5 seconds (default)" else "$sec seconds"
                        )
                    }
                ) { sec ->
                    prefs.edit()
                        .putInt(AppPreferenceKeys.VISUALIZATION_TICKER_DURATION_SECONDS, sec)
                        .apply()
                    onChanged()
                }
            }
        ))

        add(SettingsRowItem.SectionHeader("sec_ticker_per_vis", "Per visualizer", tintedPrimary = true))
        val perVisualizer = listOf(
            "Bars" to AppPreferenceKeys.VISUALIZATION_TICKER_ENABLED_BARS,
            "Oscilloscope" to AppPreferenceKeys.VISUALIZATION_TICKER_ENABLED_OSCILLOSCOPE,
            "VU meters" to AppPreferenceKeys.VISUALIZATION_TICKER_ENABLED_VU_METERS,
            "Channel scope" to AppPreferenceKeys.VISUALIZATION_TICKER_ENABLED_CHANNEL_SCOPE,
            "Starfield" to AppPreferenceKeys.VISUALIZATION_TICKER_ENABLED_STARFIELD,
            "projectM" to AppPreferenceKeys.VISUALIZATION_TICKER_ENABLED_PROJECTM
        )
        perVisualizer.forEach { (label, key) ->
            add(SettingsRowItem.Switch(
                id = "ticker_vis_$key",
                title = label,
                description = "Show the track ticker in fullscreen $label.",
                checked = prefs.getBoolean(key, true),
                enabled = masterEnabled,
                onCheckedChange = { enabled ->
                    prefs.edit().putBoolean(key, enabled).apply()
                    onChanged()
                }
            ))
        }
    }

    fun buildBasicMenu(onNavigate: (SettingsRoute) -> Unit): List<SettingsRowItem> = buildList {
        add(SettingsRowItem.SectionHeader("sec_vis_basic", "Basic visualizations", isFirst = true))
        basicPages.forEach { page ->
            add(SettingsRowItem.Navigation(
                id = "nav_${page.route.name}",
                title = page.title,
                description = page.description,
                iconRes = page.iconRes,
                showChevron = true,
                onClick = { onNavigate(page.route) }
            ))
        }
    }

    fun buildAdvancedMenu(
        context: Context,
        onNavigate: (SettingsRoute) -> Unit
    ): List<SettingsRowItem> = buildList {
        val projectMSupported = runCatching { supportsProjectM(context) }.getOrDefault(false)
        add(SettingsRowItem.SectionHeader("sec_vis_adv", "Advanced visualizations", isFirst = true))
        advancedPagesAll.forEach { page ->
            if (page.mode == VisualizationMode.ProjectM && !projectMSupported) {
                add(SettingsRowItem.Navigation(
                    id = "nav_${page.route.name}",
                    title = page.title,
                    description = "Requires OpenGL ES 3.0 — unavailable on this device",
                    iconRes = page.iconRes,
                    showChevron = false,
                    enabled = false,
                    onClick = {}
                ))
            } else {
                add(SettingsRowItem.Navigation(
                    id = "nav_${page.route.name}",
                    title = page.title,
                    description = page.description,
                    iconRes = page.iconRes,
                    showChevron = true,
                    onClick = { onNavigate(page.route) }
                ))
            }
        }
    }

    fun buildBars(
        context: Context,
        prefs: CorePreferences,
        onChanged: () -> Unit
    ): List<SettingsRowItem> = buildList {
        val d = AppDefaults.Visualization.Bars
        val renderBackend = VisualizationRenderBackend.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_BAR_RENDER_BACKEND, d.renderBackend.storageValue),
            d.renderBackend
        )
        val fpsMode = VisualizationOscFpsMode.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_BAR_FPS_MODE, d.fpsMode.storageValue)
        )
        val count = prefs.getInt(AppPreferenceKeys.VISUALIZATION_BAR_COUNT, d.count)
            .coerceIn(d.countRange.first, d.countRange.last)
        val smoothing = prefs.getInt(AppPreferenceKeys.VISUALIZATION_BAR_SMOOTHING_PERCENT, d.smoothingPercent)
            .coerceIn(d.smoothingRange.first, d.smoothingRange.last)
        val roundness = prefs.getInt(AppPreferenceKeys.VISUALIZATION_BAR_ROUNDNESS_DP, d.roundnessDp)
            .coerceIn(d.roundnessRange.first, d.roundnessRange.last)
        val overlayArtwork = prefs.getBoolean(AppPreferenceKeys.VISUALIZATION_BAR_OVERLAY_ARTWORK, d.overlayArtwork)
        val useThemeColor = prefs.getBoolean(AppPreferenceKeys.VISUALIZATION_BAR_USE_THEME_COLOR, d.useThemeColor)
        val freqGrid = prefs.getBoolean(AppPreferenceKeys.VISUALIZATION_BAR_FREQUENCY_GRID_ENABLED, d.frequencyGridEnabled)
        val contrastBackdrop = prefs.getBoolean(AppPreferenceKeys.VISUALIZATION_BAR_CONTRAST_BACKDROP_ENABLED, d.contrastBackdropEnabled)
        val colorNoArt = VisualizationOscColorMode.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_BAR_COLOR_MODE_NO_ARTWORK, d.colorModeNoArtwork.storageValue),
            d.colorModeNoArtwork
        )
        val colorWithArt = VisualizationOscColorMode.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_BAR_COLOR_MODE_WITH_ARTWORK, d.colorModeWithArtwork.storageValue),
            d.colorModeWithArtwork
        )
        val customColor = prefs.getInt(AppPreferenceKeys.VISUALIZATION_BAR_CUSTOM_COLOR_ARGB, d.customColorArgb)
        val vulkanSupported = runCatching { supportsVulkanRendering() }.getOrDefault(false)

        add(SettingsRowItem.SectionHeader("sec_bars", "Bars", isFirst = true))
        add(valuePickerRow("bars_backend", "Renderer backend", "Choose Compose or OpenGL ES (TextureView) renderer.", renderBackend.label) {
            showFloatingSingleChoiceDialog(
                context = context,
                title = "Bars renderer backend",
                selectedValue = renderBackend,
                options = listOf(
                    FloatingSingleChoiceOption(VisualizationRenderBackend.Compose, VisualizationRenderBackend.Compose.label),
                    FloatingSingleChoiceOption(VisualizationRenderBackend.OpenGlTexture, VisualizationRenderBackend.OpenGlTexture.label),
                    FloatingSingleChoiceOption(VisualizationRenderBackend.VulkanTexture, VisualizationRenderBackend.VulkanTexture.label, enabled = vulkanSupported),
                    FloatingSingleChoiceOption(VisualizationRenderBackend.VulkanSurface, VisualizationRenderBackend.VulkanSurface.label, enabled = vulkanSupported)
                )
            ) { backend ->
                prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_BAR_RENDER_BACKEND, backend.storageValue).apply()
                onChanged()
            }
        })
        add(valuePickerRow("bars_fps", "Frame rate", "Target update cadence for bars.", fpsMode.label) {
            showFloatingSingleChoiceDialog(
                context = context,
                title = "Bars frame rate",
                selectedValue = fpsMode,
                options = VisualizationOscFpsMode.entries.map { FloatingSingleChoiceOption(it, it.label) }
            ) { mode ->
                prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_BAR_FPS_MODE, mode.storageValue).apply()
                onChanged()
            }
        })
        add(valuePickerRow("bars_count", "Bar count", "Number of frequency bars shown in the spectrum.", "$count") {
            showSteppedIntSliderDialog(context, "Bar count", d.countRange, 1, count, { "$it bars" }, confirmText = "Save") { value ->
                prefs.edit().putInt(AppPreferenceKeys.VISUALIZATION_BAR_COUNT, value).apply()
                onChanged()
            }
        })
        add(valuePickerRow("bars_smoothing", "Smoothing", "How quickly bars react to level changes.", "$smoothing%") {
            showSteppedIntSliderDialog(context, "Bar smoothing", d.smoothingRange, 1, smoothing, { "$it%" }, confirmText = "Save") { value ->
                prefs.edit().putInt(AppPreferenceKeys.VISUALIZATION_BAR_SMOOTHING_PERCENT, value).apply()
                onChanged()
            }
        })
        add(valuePickerRow("bars_roundness", "Roundness", "Corner radius used for each bar.", "${roundness}dp") {
            showSteppedIntSliderDialog(context, "Bar roundness", d.roundnessRange, 1, roundness, { "$it dp" }, confirmText = "Save") { value ->
                prefs.edit().putInt(AppPreferenceKeys.VISUALIZATION_BAR_ROUNDNESS_DP, value).apply()
                onChanged()
            }
        })
        add(SettingsRowItem.Switch("bars_overlay_artwork", "Overlay on artwork", "When disabled, bars are rendered over a blank background.", overlayArtwork) {
            prefs.edit().putBoolean(AppPreferenceKeys.VISUALIZATION_BAR_OVERLAY_ARTWORK, it).apply()
            onChanged()
        })
        add(SettingsRowItem.Switch("bars_theme_color", "Use theme color", "Use app theme color for bars instead of alternate accent.", useThemeColor) {
            prefs.edit().putBoolean(AppPreferenceKeys.VISUALIZATION_BAR_USE_THEME_COLOR, it).apply()
            onChanged()
        })
        add(SettingsRowItem.Switch("bars_freq_grid", "Show frequency grid (debug)", "Draw a behind-bars frequency guide to inspect range distribution.", freqGrid) {
            prefs.edit().putBoolean(AppPreferenceKeys.VISUALIZATION_BAR_FREQUENCY_GRID_ENABLED, it).apply()
            onChanged()
        })
        add(SettingsRowItem.Switch("bars_contrast_backdrop", "Contrast backdrop", "Add a dark backdrop behind bars for better readability over artwork.", contrastBackdrop) {
            prefs.edit().putBoolean(AppPreferenceKeys.VISUALIZATION_BAR_CONTRAST_BACKDROP_ENABLED, it).apply()
            onChanged()
        })

        add(SettingsRowItem.SectionHeader("sec_bars_color_no_art", "Colors (no artwork)"))
        add(valuePickerRow("bars_color_no_art", "Bar color", "Color source used when no artwork is available.", colorNoArt.label) {
            showColorModeDialog(context, "Bar color (no artwork)", noArtworkColorOptions(), colorNoArt) { mode ->
                prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_BAR_COLOR_MODE_NO_ARTWORK, mode.storageValue).apply()
                onChanged()
            }
        })
        add(SettingsRowItem.SectionHeader("sec_bars_color_with_art", "Colors (with artwork)"))
        add(valuePickerRow("bars_color_with_art", "Bar color", "Color source used when artwork is available.", colorWithArt.label) {
            showColorModeDialog(context, "Bar color (with artwork)", withArtworkColorOptions(), colorWithArt) { mode ->
                prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_BAR_COLOR_MODE_WITH_ARTWORK, mode.storageValue).apply()
                onChanged()
            }
        })
        add(SettingsRowItem.SectionHeader("sec_bars_custom_color", "Custom color"))
        add(valuePickerRow("bars_custom_color", "Custom bar color", "RGB color used when color mode is set to Custom.", formatHex(customColor)) {
            ColorPickerXmlDialog.show(context, "Custom bar color", customColor) { argb ->
                prefs.edit().putInt(AppPreferenceKeys.VISUALIZATION_BAR_CUSTOM_COLOR_ARGB, argb).apply()
                onChanged()
            }
        })
    }

    fun buildOscilloscope(
        context: Context,
        prefs: CorePreferences,
        onChanged: () -> Unit
    ): List<SettingsRowItem> = buildList {
        val d = AppDefaults.Visualization.Oscilloscope
        val stereo = prefs.getBoolean(AppPreferenceKeys.VISUALIZATION_OSC_STEREO, d.stereo)
        val windowMs = prefs.getInt(AppPreferenceKeys.VISUALIZATION_OSC_WINDOW_MS, d.windowMs)
            .coerceIn(d.windowRangeMs.first, d.windowRangeMs.last)
        val triggerMode = VisualizationOscTriggerMode.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_OSC_TRIGGER_MODE, d.triggerMode.storageValue)
        )
        val fpsMode = VisualizationOscFpsMode.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_OSC_FPS_MODE, d.fpsMode.storageValue)
        )
        val renderBackend = VisualizationRenderBackend.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_OSC_RENDER_BACKEND, d.renderBackend.storageValue),
            d.renderBackend
        )
        val lineWidthDp = prefs.getInt(AppPreferenceKeys.VISUALIZATION_OSC_LINE_WIDTH_DP, d.lineWidthDp)
            .coerceIn(d.lineWidthRangeDp.first, d.lineWidthRangeDp.last)
        val gridWidthDp = prefs.getInt(AppPreferenceKeys.VISUALIZATION_OSC_GRID_WIDTH_DP, d.gridWidthDp)
            .coerceIn(d.gridWidthRangeDp.first, d.gridWidthRangeDp.last)
        val verticalGrid = prefs.getBoolean(AppPreferenceKeys.VISUALIZATION_OSC_VERTICAL_GRID_ENABLED, d.verticalGridEnabled)
        val centerLine = prefs.getBoolean(AppPreferenceKeys.VISUALIZATION_OSC_CENTER_LINE_ENABLED, d.centerLineEnabled)
        val contrastBackdrop = prefs.getBoolean(AppPreferenceKeys.VISUALIZATION_OSC_CONTRAST_BACKDROP_ENABLED, d.contrastBackdropEnabled)
        val lineNoArt = VisualizationOscColorMode.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_OSC_LINE_COLOR_MODE_NO_ARTWORK, d.lineColorModeNoArtwork.storageValue),
            d.lineColorModeNoArtwork
        )
        val gridNoArt = VisualizationOscColorMode.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_OSC_GRID_COLOR_MODE_NO_ARTWORK, d.gridColorModeNoArtwork.storageValue),
            d.gridColorModeNoArtwork
        )
        val lineWithArt = VisualizationOscColorMode.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_OSC_LINE_COLOR_MODE_WITH_ARTWORK, d.lineColorModeWithArtwork.storageValue),
            d.lineColorModeWithArtwork
        )
        val gridWithArt = VisualizationOscColorMode.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_OSC_GRID_COLOR_MODE_WITH_ARTWORK, d.gridColorModeWithArtwork.storageValue),
            d.gridColorModeWithArtwork
        )
        val customLine = prefs.getInt(AppPreferenceKeys.VISUALIZATION_OSC_CUSTOM_LINE_COLOR_ARGB, d.customLineColorArgb)
        val customGrid = prefs.getInt(AppPreferenceKeys.VISUALIZATION_OSC_CUSTOM_GRID_COLOR_ARGB, d.customGridColorArgb)
        val vulkanSupported = runCatching { supportsVulkanRendering() }.getOrDefault(false)

        add(SettingsRowItem.SectionHeader("sec_osc", "Oscilloscope", isFirst = true))
        add(SettingsRowItem.Switch("osc_stereo", "Stereo mode", "Render stereo waveform when channel layout supports it.", stereo) {
            prefs.edit().putBoolean(AppPreferenceKeys.VISUALIZATION_OSC_STEREO, it).apply()
            onChanged()
        })
        add(valuePickerRow("osc_window", "Visible window", "Time span shown across the oscilloscope view.", "$windowMs ms") {
            showSteppedIntSliderDialog(context, "Visible window", d.windowRangeMs, 1, windowMs, { "$it ms" }, confirmText = "Save") { value ->
                prefs.edit().putInt(AppPreferenceKeys.VISUALIZATION_OSC_WINDOW_MS, value.coerceIn(5, 200)).apply()
                onChanged()
            }
        })
        add(valuePickerRow("osc_trigger", "Trigger", "Sync mode used to stabilize waveform start point.", triggerMode.label) {
            showFloatingSingleChoiceDialog(
                context = context,
                title = "Oscilloscope trigger",
                selectedValue = triggerMode,
                options = VisualizationOscTriggerMode.entries.map { FloatingSingleChoiceOption(it, it.label) }
            ) { mode ->
                prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_OSC_TRIGGER_MODE, mode.storageValue).apply()
                onChanged()
            }
        })
        add(valuePickerRow("osc_fps", "Scope frame rate", "Rendering rate for oscilloscope updates.", fpsMode.label) {
            showFloatingSingleChoiceDialog(
                context = context,
                title = "Scope frame rate",
                selectedValue = fpsMode,
                options = VisualizationOscFpsMode.entries.map { FloatingSingleChoiceOption(it, it.label) }
            ) { mode ->
                prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_OSC_FPS_MODE, mode.storageValue).apply()
                onChanged()
            }
        })
        add(valuePickerRow("osc_backend", "Renderer backend", "Rendering backend used for oscilloscope drawing.", renderBackend.label) {
            showFloatingSingleChoiceDialog(
                context = context,
                title = "Oscilloscope renderer backend",
                selectedValue = renderBackend,
                options = listOf(
                    VisualizationRenderBackend.Compose,
                    VisualizationRenderBackend.OpenGlTexture,
                    VisualizationRenderBackend.VulkanTexture,
                    VisualizationRenderBackend.VulkanSurface
                ).map { backend ->
                    FloatingSingleChoiceOption(
                        value = backend,
                        label = backend.label,
                        enabled = vulkanSupported || (
                            backend != VisualizationRenderBackend.VulkanTexture &&
                                backend != VisualizationRenderBackend.VulkanSurface
                            )
                    )
                }
            ) { backend ->
                prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_OSC_RENDER_BACKEND, backend.storageValue).apply()
                onChanged()
            }
        })
        add(valuePickerRow("osc_line_width", "Line width", "Stroke width for waveform lines.", "${lineWidthDp}dp") {
            showSteppedIntSliderDialog(context, "Scope line width", d.lineWidthRangeDp, 1, lineWidthDp, { "$it dp" }, confirmText = "Save") { value ->
                prefs.edit().putInt(AppPreferenceKeys.VISUALIZATION_OSC_LINE_WIDTH_DP, value.coerceIn(1, 12)).apply()
                onChanged()
            }
        })
        add(valuePickerRow("osc_grid_width", "Grid width", "Stroke width for grid lines.", "${gridWidthDp}dp") {
            showSteppedIntSliderDialog(context, "Grid line width", d.gridWidthRangeDp, 1, gridWidthDp, { "$it dp" }, confirmText = "Save") { value ->
                prefs.edit().putInt(AppPreferenceKeys.VISUALIZATION_OSC_GRID_WIDTH_DP, value.coerceIn(1, 8)).apply()
                onChanged()
            }
        })
        add(SettingsRowItem.Switch("osc_vertical_grid", "Show vertical grid lines", "Display vertical time divisions in the oscilloscope.", verticalGrid) {
            prefs.edit().putBoolean(AppPreferenceKeys.VISUALIZATION_OSC_VERTICAL_GRID_ENABLED, it).apply()
            onChanged()
        })
        add(SettingsRowItem.Switch("osc_center_line", "Show centerline", "Display the waveform center reference line.", centerLine) {
            prefs.edit().putBoolean(AppPreferenceKeys.VISUALIZATION_OSC_CENTER_LINE_ENABLED, it).apply()
            onChanged()
        })
        add(SettingsRowItem.Switch("osc_contrast_backdrop", "Contrast backdrop", "Add a dark backdrop behind waveforms for better readability over artwork.", contrastBackdrop) {
            prefs.edit().putBoolean(AppPreferenceKeys.VISUALIZATION_OSC_CONTRAST_BACKDROP_ENABLED, it).apply()
            onChanged()
        })

        add(SettingsRowItem.SectionHeader("sec_osc_color_no_art", "Colors (no artwork)"))
        add(valuePickerRow("osc_line_no_art", "Line color", "Color source used when no artwork is available.", lineNoArt.label) {
            showColorModeDialog(context, "Line color (no artwork)", noArtworkColorOptions(), lineNoArt) { mode ->
                prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_OSC_LINE_COLOR_MODE_NO_ARTWORK, mode.storageValue).apply()
                onChanged()
            }
        })
        add(valuePickerRow("osc_grid_no_art", "Grid color", "Color source used when no artwork is available.", gridNoArt.label) {
            showColorModeDialog(context, "Grid color (no artwork)", noArtworkColorOptions(), gridNoArt) { mode ->
                prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_OSC_GRID_COLOR_MODE_NO_ARTWORK, mode.storageValue).apply()
                onChanged()
            }
        })
        add(SettingsRowItem.SectionHeader("sec_osc_color_with_art", "Colors (with artwork)"))
        add(valuePickerRow("osc_line_with_art", "Line color", "Color source used when artwork is available.", lineWithArt.label) {
            showColorModeDialog(context, "Line color (with artwork)", withArtworkColorOptions(), lineWithArt) { mode ->
                prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_OSC_LINE_COLOR_MODE_WITH_ARTWORK, mode.storageValue).apply()
                onChanged()
            }
        })
        add(valuePickerRow("osc_grid_with_art", "Grid color", "Color source used when artwork is available.", gridWithArt.label) {
            showColorModeDialog(context, "Grid color (with artwork)", withArtworkColorOptions(), gridWithArt) { mode ->
                prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_OSC_GRID_COLOR_MODE_WITH_ARTWORK, mode.storageValue).apply()
                onChanged()
            }
        })
        add(SettingsRowItem.SectionHeader("sec_osc_custom_colors", "Custom colors"))
        add(valuePickerRow("osc_custom_line", "Custom line color", "RGB color used when line color mode is Custom.", formatHex(customLine)) {
            ColorPickerXmlDialog.show(context, "Custom line color", customLine) { argb ->
                prefs.edit().putInt(AppPreferenceKeys.VISUALIZATION_OSC_CUSTOM_LINE_COLOR_ARGB, argb).apply()
                onChanged()
            }
        })
        add(valuePickerRow("osc_custom_grid", "Custom grid color", "RGB color used when grid color mode is Custom.", formatHex(customGrid)) {
            ColorPickerXmlDialog.show(context, "Custom grid color", customGrid) { argb ->
                prefs.edit().putInt(AppPreferenceKeys.VISUALIZATION_OSC_CUSTOM_GRID_COLOR_ARGB, argb).apply()
                onChanged()
            }
        })
    }

    fun buildVuMeters(
        context: Context,
        prefs: CorePreferences,
        onChanged: () -> Unit
    ): List<SettingsRowItem> = buildList {
        val d = AppDefaults.Visualization.Vu
        val renderBackend = VisualizationRenderBackend.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_VU_RENDER_BACKEND, d.renderBackend.storageValue),
            d.renderBackend
        )
        val anchor = VisualizationVuAnchor.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_VU_ANCHOR, d.anchor.storageValue)
        )
        val fpsMode = VisualizationOscFpsMode.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_VU_FPS_MODE, d.fpsMode.storageValue)
        )
        val smoothing = prefs.getInt(AppPreferenceKeys.VISUALIZATION_VU_SMOOTHING_PERCENT, d.smoothingPercent)
            .coerceIn(d.smoothingRange.first, d.smoothingRange.last)
        val useThemeColor = prefs.getBoolean(AppPreferenceKeys.VISUALIZATION_VU_USE_THEME_COLOR, d.useThemeColor)
        val contrastBackdrop = prefs.getBoolean(AppPreferenceKeys.VISUALIZATION_VU_CONTRAST_BACKDROP_ENABLED, d.contrastBackdropEnabled)
        val colorNoArt = VisualizationOscColorMode.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_VU_COLOR_MODE_NO_ARTWORK, d.colorModeNoArtwork.storageValue),
            d.colorModeNoArtwork
        )
        val colorWithArt = VisualizationOscColorMode.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_VU_COLOR_MODE_WITH_ARTWORK, d.colorModeWithArtwork.storageValue),
            d.colorModeWithArtwork
        )
        val customColor = prefs.getInt(AppPreferenceKeys.VISUALIZATION_VU_CUSTOM_COLOR_ARGB, d.customColorArgb)
        val vulkanSupported = runCatching { supportsVulkanRendering() }.getOrDefault(false)

        add(SettingsRowItem.SectionHeader("sec_vu", "VU meters", isFirst = true))
        add(valuePickerRow("vu_backend", "Renderer backend", "Choose Compose or OpenGL ES (TextureView) renderer.", renderBackend.label) {
            showFloatingSingleChoiceDialog(
                context = context,
                title = "VU renderer backend",
                selectedValue = renderBackend,
                options = listOf(
                    FloatingSingleChoiceOption(VisualizationRenderBackend.Compose, VisualizationRenderBackend.Compose.label),
                    FloatingSingleChoiceOption(VisualizationRenderBackend.OpenGlTexture, VisualizationRenderBackend.OpenGlTexture.label),
                    FloatingSingleChoiceOption(VisualizationRenderBackend.VulkanTexture, VisualizationRenderBackend.VulkanTexture.label, enabled = vulkanSupported),
                    FloatingSingleChoiceOption(VisualizationRenderBackend.VulkanSurface, VisualizationRenderBackend.VulkanSurface.label, enabled = vulkanSupported)
                )
            ) { backend ->
                prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_VU_RENDER_BACKEND, backend.storageValue).apply()
                onChanged()
            }
        })
        add(valuePickerRow("vu_anchor", "Anchor position", "Where VU meter rows are aligned in the artwork area.", anchor.label) {
            showFloatingSingleChoiceDialog(
                context = context,
                title = "VU anchor position",
                selectedValue = anchor,
                options = VisualizationVuAnchor.entries.map { FloatingSingleChoiceOption(it, it.label) }
            ) { selected ->
                prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_VU_ANCHOR, selected.storageValue).apply()
                onChanged()
            }
        })
        add(valuePickerRow("vu_fps", "Frame rate", "Target update cadence for VU meters.", fpsMode.label) {
            showFloatingSingleChoiceDialog(
                context = context,
                title = "VU frame rate",
                selectedValue = fpsMode,
                options = VisualizationOscFpsMode.entries.map { FloatingSingleChoiceOption(it, it.label) }
            ) { mode ->
                prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_VU_FPS_MODE, mode.storageValue).apply()
                onChanged()
            }
        })
        add(valuePickerRow("vu_smoothing", "Smoothing", "How quickly VU levels react to level changes.", "$smoothing%") {
            showSteppedIntSliderDialog(context, "VU smoothing", d.smoothingRange, 1, smoothing, { "$it%" }, confirmText = "Save") { value ->
                prefs.edit().putInt(AppPreferenceKeys.VISUALIZATION_VU_SMOOTHING_PERCENT, value).apply()
                onChanged()
            }
        })
        add(SettingsRowItem.Switch("vu_theme_color", "Use theme color", "Use app theme color for VU bars instead of alternate accent.", useThemeColor) {
            prefs.edit().putBoolean(AppPreferenceKeys.VISUALIZATION_VU_USE_THEME_COLOR, it).apply()
            onChanged()
        })
        add(SettingsRowItem.Switch("vu_contrast_backdrop", "Contrast backdrop", "Add a dark backdrop behind VU meters for better readability over artwork.", contrastBackdrop) {
            prefs.edit().putBoolean(AppPreferenceKeys.VISUALIZATION_VU_CONTRAST_BACKDROP_ENABLED, it).apply()
            onChanged()
        })

        add(SettingsRowItem.SectionHeader("sec_vu_color_no_art", "Colors (no artwork)"))
        add(valuePickerRow("vu_color_no_art", "VU color", "Color source used when no artwork is available.", colorNoArt.label) {
            showColorModeDialog(context, "VU color (no artwork)", noArtworkColorOptions(), colorNoArt) { mode ->
                prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_VU_COLOR_MODE_NO_ARTWORK, mode.storageValue).apply()
                onChanged()
            }
        })
        add(SettingsRowItem.SectionHeader("sec_vu_color_with_art", "Colors (with artwork)"))
        add(valuePickerRow("vu_color_with_art", "VU color", "Color source used when artwork is available.", colorWithArt.label) {
            showColorModeDialog(context, "VU color (with artwork)", withArtworkColorOptions(), colorWithArt) { mode ->
                prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_VU_COLOR_MODE_WITH_ARTWORK, mode.storageValue).apply()
                onChanged()
            }
        })
        add(SettingsRowItem.SectionHeader("sec_vu_custom_color", "Custom color"))
        add(valuePickerRow("vu_custom_color", "Custom VU color", "RGB color used when VU color mode is Custom.", formatHex(customColor)) {
            ColorPickerXmlDialog.show(context, "Custom VU color", customColor) { argb ->
                prefs.edit().putInt(AppPreferenceKeys.VISUALIZATION_VU_CUSTOM_COLOR_ARGB, argb).apply()
                onChanged()
            }
        })
    }

    fun buildChannelScope(
        context: Context,
        prefs: CorePreferences,
        onChanged: () -> Unit
    ): List<SettingsRowItem> = buildList {
        val d = AppDefaults.Visualization.ChannelScope
        val appPrefs = AndroidAppPreferences(prefs)
        val windowMs = prefs.getInt(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_WINDOW_MS, d.windowMs)
            .coerceIn(d.windowRangeMs.first, d.windowRangeMs.last)
        val triggerMode = VisualizationOscTriggerMode.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TRIGGER_MODE, d.triggerMode.storageValue)
        )
        val triggerAlgorithm = VisualizationChannelScopeTriggerAlgorithm.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TRIGGER_ALGORITHM, d.triggerAlgorithm.storageValue)
        )
        val waveRenderMode = VisualizationChannelScopeWaveRenderMode.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_WAVE_RENDER_MODE, d.waveRenderMode.storageValue)
        )
        val antialiasMethod = VisualizationChannelScopeAntialiasMethod.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_ANTIALIAS_METHOD, d.antialiasMethod.storageValue)
        )
        val trackTransition = VisualizationChannelScopeTrackTransition.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TRACK_TRANSITION, d.trackTransition.storageValue)
        )
        val rawBackend = VisualizationRenderBackend.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_RENDER_BACKEND, d.renderBackend.storageValue),
            d.renderBackend
        )
        val renderBackend = if (rawBackend == VisualizationRenderBackend.Compose) {
            VisualizationRenderBackend.OpenGlSurface
        } else rawBackend
        val dcRemoval = prefs.getBoolean(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_DC_REMOVAL_ENABLED, d.dcRemovalEnabled)
        val waveformClipping = prefs.getBoolean(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_WAVEFORM_CLIPPING_ENABLED, d.waveformClippingEnabled)
        val gainPercent = prefs.getInt(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_GAIN_PERCENT, d.gainPercent)
            .coerceIn(d.gainRangePercent.first, d.gainRangePercent.last)
        val fpsMode = VisualizationOscFpsMode.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_FPS_MODE, d.fpsMode.storageValue)
        )
        val layout = VisualizationChannelScopeLayout.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_LAYOUT, d.layout.storageValue)
        )
        val lineWidthDp = prefs.getInt(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_LINE_WIDTH_DP, d.lineWidthDp)
            .coerceIn(d.lineWidthRangeDp.first, d.lineWidthRangeDp.last)
        val gridWidthDp = prefs.getInt(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_GRID_WIDTH_DP, d.gridWidthDp)
            .coerceIn(d.gridWidthRangeDp.first, d.gridWidthRangeDp.last)
        val verticalGrid = prefs.getBoolean(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_VERTICAL_GRID_ENABLED, d.verticalGridEnabled)
        val centerLine = prefs.getBoolean(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_CENTER_LINE_ENABLED, d.centerLineEnabled)
        val showArtworkBg = prefs.getBoolean(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_SHOW_ARTWORK_BACKGROUND, d.showArtworkBackground)
        val contrastBackdrop = prefs.getBoolean(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_CONTRAST_BACKDROP_ENABLED, d.contrastBackdropEnabled)
        val bgMode = VisualizationChannelScopeBackgroundMode.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_BACKGROUND_MODE, d.backgroundMode.storageValue)
        )
        val customBg = prefs.getInt(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_CUSTOM_BACKGROUND_COLOR_ARGB, d.customBackgroundColorArgb)
        val lineNoArt = VisualizationOscColorMode.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_LINE_COLOR_MODE_NO_ARTWORK, d.lineColorModeNoArtwork.storageValue),
            d.lineColorModeNoArtwork
        )
        val gridNoArt = VisualizationOscColorMode.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_GRID_COLOR_MODE_NO_ARTWORK, d.gridColorModeNoArtwork.storageValue),
            d.gridColorModeNoArtwork
        )
        val lineWithArt = VisualizationOscColorMode.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_LINE_COLOR_MODE_WITH_ARTWORK, d.lineColorModeWithArtwork.storageValue),
            d.lineColorModeWithArtwork
        )
        val gridWithArt = VisualizationOscColorMode.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_GRID_COLOR_MODE_WITH_ARTWORK, d.gridColorModeWithArtwork.storageValue),
            d.gridColorModeWithArtwork
        )
        val customLine = prefs.getInt(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_CUSTOM_LINE_COLOR_ARGB, d.customLineColorArgb)
        val customGrid = prefs.getInt(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_CUSTOM_GRID_COLOR_ARGB, d.customGridColorArgb)
        val textEnabled = prefs.getBoolean(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TEXT_ENABLED, d.textEnabled)
        val textAnchor = VisualizationChannelScopeTextAnchor.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TEXT_ANCHOR, d.textAnchor.storageValue)
        )
        val textPaddingDp = prefs.getInt(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TEXT_PADDING_DP, d.textPaddingDp)
            .coerceIn(d.textPaddingRangeDp.first, d.textPaddingRangeDp.last)
        val textSizeSp = prefs.getInt(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TEXT_SIZE_SP, d.textSizeSp)
            .coerceIn(d.textSizeRangeSp.first, d.textSizeRangeSp.last)
        val textFont = VisualizationChannelScopeTextFont.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TEXT_FONT, d.textFont.storageValue)
        )
        val textColorMode = VisualizationChannelScopeTextColorMode.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TEXT_COLOR_MODE, d.textColorMode.storageValue)
        )
        val customTextColor = prefs.getInt(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_CUSTOM_TEXT_COLOR_ARGB, d.customTextColorArgb)
        val textHideOverflow = prefs.getBoolean(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TEXT_HIDE_WHEN_OVERFLOW, d.textHideWhenOverflow)
        val textShadow = prefs.getBoolean(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TEXT_SHADOW_ENABLED, d.textShadowEnabled)
        val noteFormat = VisualizationNoteNameFormat.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TEXT_NOTE_FORMAT, d.textNoteFormat.storageValue)
        )
        val volumeFormat = VisualizationChannelScopeVolumeFormat.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TEXT_VOLUME_FORMAT, d.textVolumeFormat.storageValue)
        )
        val showChannel = prefs.getBoolean(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TEXT_SHOW_CHANNEL, d.textShowChannel)
        val showNote = prefs.getBoolean(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TEXT_SHOW_NOTE, d.textShowNote)
        val visibleElements = readChannelScopeVisibleElementSelection(prefs)
        val vuEnabled = prefs.getBoolean(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TEXT_VU_ENABLED, d.textVuEnabled)
        val vuAnchor = VisualizationVuAnchor.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TEXT_VU_ANCHOR, d.textVuAnchor.storageValue)
        )
        val vuColorMode = VisualizationChannelScopeTextColorMode.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TEXT_VU_COLOR_MODE, d.textVuColorMode.storageValue)
        )
        val vuCustomColor = prefs.getInt(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TEXT_VU_CUSTOM_COLOR_ARGB, d.textVuCustomColorArgb)
        val vulkanSupported = runCatching { supportsVulkanRendering() }.getOrDefault(false)

        add(SettingsRowItem.SectionHeader("sec_chscope", "Channel scope", isFirst = true))
        add(valuePickerRow("scope_window", "Visible window", "Time span represented by each channel trace history.", "$windowMs ms") {
            showSteppedIntSliderDialog(context, "Visible window", d.windowRangeMs, 1, windowMs, { "$it ms" }, confirmText = "Save") { value ->
                prefs.edit().putInt(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_WINDOW_MS, value.coerceIn(5, 200)).apply()
                onChanged()
            }
        })
        add(valuePickerRow("scope_trigger", "Trigger", "Sync mode used to stabilize channel traces.", triggerMode.label) {
            showFloatingSingleChoiceDialog(
                context = context,
                title = "Channel scope trigger",
                selectedValue = triggerMode,
                options = VisualizationOscTriggerMode.entries.map { FloatingSingleChoiceOption(it, it.label) }
            ) { mode ->
                prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TRIGGER_MODE, mode.storageValue).apply()
                onChanged()
            }
        })
        if (triggerMode != VisualizationOscTriggerMode.Off) {
            add(valuePickerRow(
                "scope_trigger_alg",
                "Trigger algorithm",
                "Fast uses zero-crossing detection. Accurate uses correlation-based matching (slower, higher quality).",
                triggerAlgorithm.label
            ) {
                showFloatingSingleChoiceDialog(
                    context = context,
                    title = "Trigger algorithm",
                    selectedValue = triggerAlgorithm,
                    options = VisualizationChannelScopeTriggerAlgorithm.entries.map { FloatingSingleChoiceOption(it, it.label) }
                ) { alg ->
                    prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TRIGGER_ALGORITHM, alg.storageValue).apply()
                    onChanged()
                }
            })
        }
        add(valuePickerRow(
            "scope_wave_render",
            "Wave rendering",
            "Antialiased smooths trace edges. CRT renders steep transitions softer and dimmer, like a phosphor screen.",
            waveRenderMode.label
        ) {
            showFloatingSingleChoiceDialog(
                context = context,
                title = "Wave rendering",
                selectedValue = waveRenderMode,
                options = VisualizationChannelScopeWaveRenderMode.entries.map { FloatingSingleChoiceOption(it, it.label) }
            ) { mode ->
                prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_WAVE_RENDER_MODE, mode.storageValue).apply()
                onChanged()
            }
        })
        if (waveRenderMode == VisualizationChannelScopeWaveRenderMode.Antialiased) {
            add(valuePickerRow(
                "scope_aa_method",
                "Antialiasing method",
                "MSAA resolves edges in hardware. Fast feathers trace edges in-shader, cheaper on slower devices.",
                antialiasMethod.label
            ) {
                showFloatingSingleChoiceDialog(
                    context = context,
                    title = "Antialiasing method",
                    selectedValue = antialiasMethod,
                    options = VisualizationChannelScopeAntialiasMethod.entries.map { FloatingSingleChoiceOption(it, it.label) }
                ) { method ->
                    prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_ANTIALIAS_METHOD, method.storageValue).apply()
                    onChanged()
                }
            })
        }
        add(valuePickerRow(
            "scope_track_transition",
            "Track transition",
            "How the previous song's layout leaves when the track changes.",
            trackTransition.label
        ) {
            showFloatingSingleChoiceDialog(
                context = context,
                title = "Track transition",
                selectedValue = trackTransition,
                options = VisualizationChannelScopeTrackTransition.entries.map { FloatingSingleChoiceOption(it, it.label) }
            ) { transition ->
                prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TRACK_TRANSITION, transition.storageValue).apply()
                onChanged()
            }
        })
        add(valuePickerRow("scope_backend", "Renderer backend", "Select rendering path for Channel scope.", renderBackend.label) {
            showFloatingSingleChoiceDialog(
                context = context,
                title = "Renderer backend",
                selectedValue = renderBackend,
                options = VisualizationRenderBackend.entries
                    .filter { it != VisualizationRenderBackend.Compose }
                    .map { backend ->
                        FloatingSingleChoiceOption(
                            value = backend,
                            label = backend.label,
                            enabled = vulkanSupported || (
                                backend != VisualizationRenderBackend.VulkanTexture &&
                                    backend != VisualizationRenderBackend.VulkanSurface
                                )
                        )
                    }
            ) { backend ->
                prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_RENDER_BACKEND, backend.storageValue).apply()
                onChanged()
            }
        })
        add(SettingsRowItem.Switch("scope_dc_removal", "DC removal", "Center each channel waveform around zero to reduce vertical offset drift.", dcRemoval) {
            prefs.edit().putBoolean(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_DC_REMOVAL_ENABLED, it).apply()
            onChanged()
        })
        add(SettingsRowItem.Switch("scope_waveform_clip", "Waveform clipping", "Constrain channel waveforms to their cell ceiling and floor.", waveformClipping) {
            prefs.edit().putBoolean(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_WAVEFORM_CLIPPING_ENABLED, it).apply()
            onChanged()
        })
        add(valuePickerRow("scope_gain", "Gain", "Output gain applied to channel waveforms.", "$gainPercent%") {
            showSteppedIntSliderDialog(
                context = context,
                title = "Scope gain",
                valueRange = d.gainRangePercent,
                step = 10,
                currentValue = gainPercent,
                formatValue = { "$it%" },
                confirmText = "Save",
                valueToFraction = { ChannelScopeGainMapping.gainPercentToFraction(it) },
                fractionToValue = { ChannelScopeGainMapping.fractionToGainPercent(it) },
                stepNudge = { current, increase -> ChannelScopeGainMapping.nudgeGainPercent(current, increase) }
            ) { value ->
                prefs.edit()
                    .putInt(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_GAIN_PERCENT, value.coerceIn(d.gainRangePercent))
                    .apply()
                onChanged()
            }
        })
        add(valuePickerRow("scope_fps", "Scope frame rate", "Rendering rate for channel-scope updates.", fpsMode.label) {
            showFloatingSingleChoiceDialog(
                context = context,
                title = "Scope frame rate",
                selectedValue = fpsMode,
                options = VisualizationOscFpsMode.entries.map { FloatingSingleChoiceOption(it, it.label) }
            ) { mode ->
                prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_FPS_MODE, mode.storageValue).apply()
                onChanged()
            }
        })
        add(valuePickerRow("scope_layout", "Layout strategy", "Grid arrangement strategy for channel scopes.", layout.label) {
            showFloatingSingleChoiceDialog(
                context = context,
                title = "Layout strategy",
                selectedValue = layout,
                options = VisualizationChannelScopeLayout.entries.map { FloatingSingleChoiceOption(it, it.label) }
            ) { selected ->
                prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_LAYOUT, selected.storageValue).apply()
                onChanged()
            }
        })
        add(valuePickerRow("scope_line_width", "Line width", "Stroke width for channel scope lines.", "${lineWidthDp}dp") {
            showSteppedIntSliderDialog(context, "Scope line width", d.lineWidthRangeDp, 1, lineWidthDp, { "$it dp" }, confirmText = "Save") { value ->
                prefs.edit().putInt(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_LINE_WIDTH_DP, value.coerceIn(1, 12)).apply()
                onChanged()
            }
        })
        add(valuePickerRow("scope_grid_width", "Grid width", "Stroke width for scope grid lines.", "${gridWidthDp}dp") {
            showSteppedIntSliderDialog(context, "Grid line width", d.gridWidthRangeDp, 1, gridWidthDp, { "$it dp" }, confirmText = "Save") { value ->
                prefs.edit().putInt(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_GRID_WIDTH_DP, value.coerceIn(1, 8)).apply()
                onChanged()
            }
        })
        add(SettingsRowItem.Switch("scope_vertical_grid", "Show vertical grid lines", "Display vertical time divisions in each channel scope.", verticalGrid) {
            prefs.edit().putBoolean(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_VERTICAL_GRID_ENABLED, it).apply()
            onChanged()
        })
        add(SettingsRowItem.Switch("scope_center_line", "Show centerline", "Display center reference line in each channel scope.", centerLine) {
            prefs.edit().putBoolean(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_CENTER_LINE_ENABLED, it).apply()
            onChanged()
        })
        add(SettingsRowItem.Switch("scope_artwork_bg", "Show artwork background", "Render album artwork/placeholder behind the channel scope.", showArtworkBg) {
            prefs.edit().putBoolean(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_SHOW_ARTWORK_BACKGROUND, it).apply()
            onChanged()
        })
        add(SettingsRowItem.Switch("scope_contrast_backdrop", "Contrast backdrop", "Add a subtle center-weighted dim backdrop for better trace readability.", contrastBackdrop) {
            prefs.edit().putBoolean(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_CONTRAST_BACKDROP_ENABLED, it).apply()
            onChanged()
        })
        if (!showArtworkBg) {
            add(valuePickerRow("scope_bg_mode", "Background color", "Background source when artwork is hidden.", bgMode.label) {
                showFloatingSingleChoiceDialog(
                    context = context,
                    title = "Scope background color",
                    selectedValue = bgMode,
                    options = VisualizationChannelScopeBackgroundMode.entries.map { FloatingSingleChoiceOption(it, it.label) }
                ) { mode ->
                    prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_BACKGROUND_MODE, mode.storageValue).apply()
                    onChanged()
                }
            })
            if (bgMode == VisualizationChannelScopeBackgroundMode.Custom) {
                add(valuePickerRow("scope_custom_bg", "Custom background color", "RGB color used when background color mode is Custom.", formatHex(customBg)) {
                    ColorPickerXmlDialog.show(context, "Custom scope background color", customBg) { argb ->
                        prefs.edit().putInt(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_CUSTOM_BACKGROUND_COLOR_ARGB, argb).apply()
                        onChanged()
                    }
                })
            }
        }

        add(SettingsRowItem.SectionHeader("sec_scope_color_no_art", "Colors (no artwork)"))
        add(valuePickerRow("scope_line_no_art", "Line color", "Color source used when no artwork is available.", lineNoArt.label) {
            showColorModeDialog(context, "Line color (no artwork)", noArtworkColorOptions(), lineNoArt) { mode ->
                prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_LINE_COLOR_MODE_NO_ARTWORK, mode.storageValue).apply()
                onChanged()
            }
        })
        add(valuePickerRow("scope_grid_no_art", "Grid color", "Color source used when no artwork is available.", gridNoArt.label) {
            showColorModeDialog(context, "Grid color (no artwork)", noArtworkColorOptions(), gridNoArt) { mode ->
                prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_GRID_COLOR_MODE_NO_ARTWORK, mode.storageValue).apply()
                onChanged()
            }
        })
        add(SettingsRowItem.SectionHeader("sec_scope_color_with_art", "Colors (with artwork)"))
        add(valuePickerRow("scope_line_with_art", "Line color", "Color source used when artwork is available.", lineWithArt.label) {
            showColorModeDialog(context, "Line color (with artwork)", withArtworkColorOptions(), lineWithArt) { mode ->
                prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_LINE_COLOR_MODE_WITH_ARTWORK, mode.storageValue).apply()
                onChanged()
            }
        })
        add(valuePickerRow("scope_grid_with_art", "Grid color", "Color source used when artwork is available.", gridWithArt.label) {
            showColorModeDialog(context, "Grid color (with artwork)", withArtworkColorOptions(), gridWithArt) { mode ->
                prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_GRID_COLOR_MODE_WITH_ARTWORK, mode.storageValue).apply()
                onChanged()
            }
        })
        add(SettingsRowItem.SectionHeader("sec_scope_custom_colors", "Custom colors"))
        add(valuePickerRow("scope_custom_line", "Custom line color", "RGB color used when line color mode is Custom.", formatHex(customLine)) {
            ColorPickerXmlDialog.show(context, "Custom line color", customLine) { argb ->
                prefs.edit().putInt(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_CUSTOM_LINE_COLOR_ARGB, argb).apply()
                onChanged()
            }
        })
        add(valuePickerRow("scope_custom_grid", "Custom grid color", "RGB color used when grid color mode is Custom.", formatHex(customGrid)) {
            ColorPickerXmlDialog.show(context, "Custom grid color", customGrid) { argb ->
                prefs.edit().putInt(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_CUSTOM_GRID_COLOR_ARGB, argb).apply()
                onChanged()
            }
        })

        add(SettingsRowItem.SectionHeader("sec_scope_text", "Text overlay"))
        add(SettingsRowItem.Switch("scope_text_enabled", "Show channel text", "Display per-channel labels and live tracker values on each scope.", textEnabled) {
            prefs.edit().putBoolean(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TEXT_ENABLED, it).apply()
            onChanged()
        })
        if (textEnabled) {
            add(valuePickerRow("scope_text_anchor", "Text anchor", "Position of text inside each channel scope.", textAnchor.label) {
                showFloatingSingleChoiceDialog(
                    context = context,
                    title = "Text anchor",
                    selectedValue = textAnchor,
                    options = VisualizationChannelScopeTextAnchor.entries.map { FloatingSingleChoiceOption(it, it.label) }
                ) { entry ->
                    prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TEXT_ANCHOR, entry.storageValue).apply()
                    onChanged()
                }
            })
            add(valuePickerRow("scope_text_padding", "Text padding", "Padding from the selected anchor.", "${textPaddingDp}dp") {
                showSteppedIntSliderDialog(context, "Text padding", d.textPaddingRangeDp, 1, textPaddingDp, { "$it dp" }, confirmText = "Save") { value ->
                    prefs.edit().putInt(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TEXT_PADDING_DP, value.coerceIn(d.textPaddingRangeDp)).apply()
                    onChanged()
                }
            })
            add(valuePickerRow("scope_text_size", "Text size", "Font size for per-channel overlay text.", "${textSizeSp}sp") {
                showSteppedIntSliderDialog(context, "Text size", d.textSizeRangeSp, 1, textSizeSp, { "$it sp" }, confirmText = "Save") { value ->
                    prefs.edit().putInt(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TEXT_SIZE_SP, value.coerceIn(d.textSizeRangeSp)).apply()
                    onChanged()
                }
            })
            add(valuePickerRow("scope_text_font", "Text font", "Typeface used for per-channel overlay text.", textFont.label) {
                showFloatingSingleChoiceDialog(
                    context = context,
                    title = "Text font",
                    selectedValue = textFont,
                    options = VisualizationChannelScopeTextFont.entries.map { FloatingSingleChoiceOption(it, it.label) }
                ) { entry ->
                    prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TEXT_FONT, entry.storageValue).apply()
                    onChanged()
                }
            })
            add(valuePickerRow("scope_text_color_mode", "Text color", "Color source for channel-scope text overlay.", textColorMode.label) {
                showFloatingSingleChoiceDialog(
                    context = context,
                    title = "Text color",
                    selectedValue = textColorMode,
                    options = VisualizationChannelScopeTextColorMode.entries.map { FloatingSingleChoiceOption(it, it.label) }
                ) { entry ->
                    prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TEXT_COLOR_MODE, entry.storageValue).apply()
                    onChanged()
                }
            })
            if (textColorMode == VisualizationChannelScopeTextColorMode.Custom) {
                add(valuePickerRow("scope_custom_text_color", "Custom text color", "RGB color used when text color mode is Custom.", formatHex(customTextColor)) {
                    ColorPickerXmlDialog.show(context, "Custom text color", customTextColor) { argb ->
                        prefs.edit().putInt(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_CUSTOM_TEXT_COLOR_ARGB, argb).apply()
                        onChanged()
                    }
                })
            }
            add(SettingsRowItem.Switch("scope_text_hide_overflow", "Hide when still too large", "Hide text if it still cannot fit after auto downscaling.", textHideOverflow) {
                prefs.edit().putBoolean(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TEXT_HIDE_WHEN_OVERFLOW, it).apply()
                onChanged()
            })
            add(SettingsRowItem.Switch("scope_text_shadow", "Text shadow", "Render a subtle drop shadow for better contrast on bright or matching backgrounds.", textShadow) {
                prefs.edit().putBoolean(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TEXT_SHADOW_ENABLED, it).apply()
                onChanged()
            })
            add(valuePickerRow("scope_note_format", "Note naming", "Format used for note names in the overlay.", noteFormat.label) {
                showFloatingSingleChoiceDialog(
                    context = context,
                    title = "Note naming",
                    selectedValue = noteFormat,
                    options = VisualizationNoteNameFormat.entries.map { FloatingSingleChoiceOption(it, it.label) }
                ) { entry ->
                    prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TEXT_NOTE_FORMAT, entry.storageValue).apply()
                    onChanged()
                }
            })
            add(valuePickerRow("scope_volume_format", "Volume format", "Base used for volume values in the overlay. Auto follows the module format.", volumeFormat.label) {
                showFloatingSingleChoiceDialog(
                    context = context,
                    title = "Volume format",
                    selectedValue = volumeFormat,
                    options = VisualizationChannelScopeVolumeFormat.entries.map { FloatingSingleChoiceOption(it, it.label) }
                ) { entry ->
                    prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TEXT_VOLUME_FORMAT, entry.storageValue).apply()
                    onChanged()
                }
            })
            add(SettingsRowItem.Switch("scope_show_channel", "Show channel label", "Show channel index or Amiga L/R label.", showChannel) {
                prefs.edit().putBoolean(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TEXT_SHOW_CHANNEL, it).apply()
                onChanged()
            })
            add(SettingsRowItem.Switch("scope_show_note", "Show note", "Show current note name.", showNote) {
                prefs.edit().putBoolean(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TEXT_SHOW_NOTE, it).apply()
                onChanged()
            })
            add(valuePickerRow(
                "scope_visible_elements",
                "Visible elements",
                "Choose core-specific tracker fields for the channel-scope text overlay.",
                channelScopeVisibleElementsSummary(visibleElements)
            ) {
                showFloatingGroupedToggleDialog(
                    context = context,
                    title = "Visible elements",
                    options = channelScopeVisibleElementOptions().map { option ->
                        FloatingGroupedToggleOption(option.coreLabel, option.storageKey, option.label)
                    },
                    selectedValues = visibleElements,
                    selectAllValues = defaultChannelScopeVisibleElementSelection(),
                    topDescription = "Channel label and note stay as generic toggles here. Sections are listed per core on purpose, so shared elements repeat wherever they are supported.",
                    compactRows = true,
                    groupSpacingDp = 8,
                    optionSpacingDp = 0,
                    rowVerticalPaddingDp = 0
                ) { selected ->
                    appPrefs.edit().putChannelScopeVisibleElementSelection(selected).apply()
                    onChanged()
                }
            })
            add(SettingsRowItem.Switch("scope_vu_enabled", "Show VU strip", "Show a per-channel VU strip at top or bottom edge.", vuEnabled) {
                prefs.edit().putBoolean(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TEXT_VU_ENABLED, it).apply()
                onChanged()
            })
            if (vuEnabled) {
                add(valuePickerRow("scope_vu_anchor", "VU strip anchor", "Place VU strip at top or bottom of each channel cell.", vuAnchor.label) {
                    showFloatingSingleChoiceDialog(
                        context = context,
                        title = "VU strip anchor",
                        selectedValue = vuAnchor,
                        options = listOf(VisualizationVuAnchor.Top, VisualizationVuAnchor.Bottom)
                            .map { FloatingSingleChoiceOption(it, it.label) }
                    ) { entry ->
                        prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TEXT_VU_ANCHOR, entry.storageValue).apply()
                        onChanged()
                    }
                })
                add(valuePickerRow("scope_vu_color_mode", "VU strip color", "Color source used by the VU strip.", vuColorMode.label) {
                    showFloatingSingleChoiceDialog(
                        context = context,
                        title = "VU strip color",
                        selectedValue = vuColorMode,
                        options = VisualizationChannelScopeTextColorMode.entries.map { FloatingSingleChoiceOption(it, it.label) }
                    ) { entry ->
                        prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TEXT_VU_COLOR_MODE, entry.storageValue).apply()
                        onChanged()
                    }
                })
                if (vuColorMode == VisualizationChannelScopeTextColorMode.Custom) {
                    add(valuePickerRow("scope_vu_custom_color", "Custom VU strip color", "RGB color used when VU strip color mode is Custom.", formatHex(vuCustomColor)) {
                        ColorPickerXmlDialog.show(context, "Custom VU strip color", vuCustomColor) { argb ->
                            prefs.edit().putInt(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TEXT_VU_CUSTOM_COLOR_ARGB, argb).apply()
                            onChanged()
                        }
                    })
                }
            }
        }
    }

    fun buildStarfield(
        context: Context,
        prefs: CorePreferences,
        onChanged: () -> Unit
    ): List<SettingsRowItem> = buildList {
        val d = AppDefaults.Visualization.Starfield
        val appPrefs = AndroidAppPreferences(prefs)
        val activePreset = StarfieldPreset.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_STARFIELD_ACTIVE_PRESET, StarfieldPreset.ClassicAmiga.storageValue)
        )
        val tune = starfieldPresetTuneFor(activePreset)
        val keys = starfieldKeysFor(activePreset)
        val starCount = prefs.getInt(keys.starCount, tune.starCount).coerceIn(d.starCountRange)
        val speedCenti = prefs.getInt(keys.speedCenti, tune.speedCenti).coerceIn(d.speedRangeCenti)
        val fovCenti = prefs.getInt(keys.fovCenti, tune.fovCenti).coerceIn(d.fovRangeCenti)
        val nearMilli = prefs.getInt(keys.nearMilli, tune.nearMilli).coerceIn(d.nearRangeMilli)
        val starColorArgb = prefs.getInt(keys.starColorArgb, tune.starColorArgb)
        val baseSizeDeci = prefs.getInt(keys.baseSizeDeci, tune.baseSizeDeci).coerceIn(d.baseSizeRangeDeci)
        val sizeGrowthCenti = prefs.getInt(keys.sizeGrowthCenti, tune.sizeGrowthCenti).coerceIn(d.sizeGrowthRangeCenti)
        val farDimPercent = prefs.getInt(keys.farDimPercent, tune.farDimPercent).coerceIn(d.percentRange)
        val softnessPercent = prefs.getInt(keys.softnessPercent, tune.softnessPercent).coerceIn(d.percentRange)
        val squarePixels = prefs.getBoolean(keys.squareEnabled, tune.squarePixelsEnabled)
        val beatGlowPercent = prefs.getInt(keys.beatGlowPercent, tune.beatGlowPercent).coerceIn(d.percentRange)
        val glowSizeDeci = prefs.getInt(keys.glowSizeDeci, tune.glowSizeDeci).coerceIn(d.glowSizeRangeDeci)
        val trailPercent = prefs.getInt(keys.trailPercent, tune.trailPercent).coerceIn(d.trailRangePercent)
        val streaksEnabled = prefs.getBoolean(keys.streaksEnabled, tune.streaksEnabled)
        val streakLengthCenti = prefs.getInt(keys.streakLengthCenti, tune.streakLengthCenti).coerceIn(d.streakLengthRangeCenti)
        val centerXCenti = prefs.getInt(keys.centerXCenti, tune.centerXCenti).coerceIn(d.centerRangeCenti)
        val centerYCenti = prefs.getInt(keys.centerYCenti, tune.centerYCenti).coerceIn(d.centerRangeCenti)
        val autoDrift = prefs.getBoolean(keys.autoDriftEnabled, tune.autoDriftEnabled)
        val beatFollow = prefs.getBoolean(AppPreferenceKeys.VISUALIZATION_STARFIELD_BEAT_FOLLOW_ENABLED, d.beatFollowEnabled)
        val reactSpeedCenti = prefs.getInt(keys.reactSpeedCenti, tune.reactSpeedCenti).coerceIn(d.reactSpeedRangeCenti)
        val flashPercent = prefs.getInt(keys.flashPercent, tune.flashPercent).coerceIn(d.percentRange)
        val monochromeBackdrop = prefs.getBoolean(AppPreferenceKeys.VISUALIZATION_STARFIELD_MONOCHROME_BACKDROP_ENABLED, d.monochromeBackdropEnabled)
        val contrastBackdrop = prefs.getBoolean(keys.contrastBackdropEnabled, tune.contrastBackdropEnabled)
        val renderBackend = VisualizationRenderBackend.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_STARFIELD_RENDER_BACKEND, d.renderBackend.storageValue),
            d.renderBackend
        )
        val vulkanSupported = runCatching { supportsVulkanRendering() }.getOrDefault(false)

        add(SettingsRowItem.SectionHeader("sec_sf_preset", "Preset", isFirst = true))
        add(valuePickerRow("sf_preset", "Flight preset", "Preset slot under edit. Tuning below rewrites it.", activePreset.label) {
            showFloatingSingleChoiceDialog(
                context = context,
                title = "Flight preset",
                selectedValue = activePreset,
                options = StarfieldPreset.entries.map { FloatingSingleChoiceOption(it, it.label) }
            ) { preset ->
                prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_STARFIELD_ACTIVE_PRESET, preset.storageValue).apply()
                onChanged()
            }
        })
        add(SettingsRowItem.Navigation(
            id = "sf_reset_preset",
            title = "Reset preset",
            description = "Restore the factory tune for ${activePreset.label}.",
            iconRes = R.drawable.ic_refresh,
            showChevron = false,
            onClick = {
                writeStarfieldFactoryTune(appPrefs, activePreset)
                onChanged()
            }
        ))

        add(SettingsRowItem.SectionHeader("sec_sf_field", "Field"))
        add(valuePickerRow("sf_count", "Star count", "Number of stars in flight.", "$starCount") {
            showSteppedIntSliderDialog(context, "Star count", d.starCountRange, 10, starCount, { "$it stars" }, confirmText = "Save") { v ->
                prefs.edit().putInt(keys.starCount, v.coerceIn(d.starCountRange)).apply()
                onChanged()
            }
        })
        add(valuePickerRow("sf_speed", "Flight speed", "Base forward speed. Beat follow adds energy on top.", String.format(Locale.US, "%.2f", speedCenti / 100f)) {
            showSteppedIntSliderDialog(context, "Flight speed", d.speedRangeCenti, 1, speedCenti, { String.format(Locale.US, "%.2f", it / 100f) }, confirmText = "Save") { v ->
                prefs.edit().putInt(keys.speedCenti, v.coerceIn(d.speedRangeCenti)).apply()
                onChanged()
            }
        })
        add(valuePickerRow("sf_fov", "Field of view", "Projection spread. Higher values push stars wider.", String.format(Locale.US, "%.2f", fovCenti / 100f)) {
            showSteppedIntSliderDialog(context, "Field of view", d.fovRangeCenti, 5, fovCenti, { String.format(Locale.US, "%.2f", it / 100f) }, confirmText = "Save") { v ->
                prefs.edit().putInt(keys.fovCenti, v.coerceIn(d.fovRangeCenti)).apply()
                onChanged()
            }
        })
        add(valuePickerRow("sf_near", "Near plane", "Recycle distance. Stars respawn far past this point.", String.format(Locale.US, "%.3f", nearMilli / 1000f)) {
            showSteppedIntSliderDialog(context, "Near plane", d.nearRangeMilli, 5, nearMilli, { String.format(Locale.US, "%.3f", it / 1000f) }, confirmText = "Save") { v ->
                prefs.edit().putInt(keys.nearMilli, v.coerceIn(d.nearRangeMilli)).apply()
                onChanged()
            }
        })

        add(SettingsRowItem.SectionHeader("sec_sf_look", "Look"))
        add(valuePickerRow("sf_color", "Star color", "Tint applied to every star. White by default.", formatHex(starColorArgb)) {
            ColorPickerXmlDialog.show(context, "Star color", starColorArgb) { argb ->
                prefs.edit().putInt(keys.starColorArgb, argb).apply()
                onChanged()
            }
        })
        add(valuePickerRow("sf_base_size", "Star size", "Base size calibrated for a 1080p canvas.", String.format(Locale.US, "%.1f px", baseSizeDeci / 10f)) {
            showSteppedIntSliderDialog(context, "Star size", d.baseSizeRangeDeci, 1, baseSizeDeci, { String.format(Locale.US, "%.1f px", it / 10f) }, confirmText = "Save") { v ->
                prefs.edit().putInt(keys.baseSizeDeci, v.coerceIn(d.baseSizeRangeDeci)).apply()
                onChanged()
            }
        })
        add(valuePickerRow("sf_size_growth", "Size growth", "How much near stars grow as they approach.", String.format(Locale.US, "%.2f", sizeGrowthCenti / 100f)) {
            showSteppedIntSliderDialog(context, "Size growth", d.sizeGrowthRangeCenti, 5, sizeGrowthCenti, { String.format(Locale.US, "%.2f", it / 100f) }, confirmText = "Save") { v ->
                prefs.edit().putInt(keys.sizeGrowthCenti, v.coerceIn(d.sizeGrowthRangeCenti)).apply()
                onChanged()
            }
        })
        add(valuePickerRow("sf_far_dim", "Far dim", "How much distant stars fade into the background.", "$farDimPercent%") {
            showSteppedIntSliderDialog(context, "Far dim", d.percentRange, 1, farDimPercent, { "$it%" }, confirmText = "Save") { v ->
                prefs.edit().putInt(keys.farDimPercent, v.coerceIn(d.percentRange)).apply()
                onChanged()
            }
        })
        add(valuePickerRow("sf_softness", "Softness", "Sprite edge softness from crisp to hazy.", "$softnessPercent%") {
            showSteppedIntSliderDialog(context, "Softness", d.percentRange, 1, softnessPercent, { "$it%" }, confirmText = "Save") { v ->
                prefs.edit().putInt(keys.softnessPercent, v.coerceIn(d.percentRange)).apply()
                onChanged()
            }
        })
        add(SettingsRowItem.Switch("sf_square", "Square pixels", "Unaliased squares instead of soft dots.", squarePixels) {
            prefs.edit().putBoolean(keys.squareEnabled, it).apply()
            onChanged()
        })

        add(SettingsRowItem.SectionHeader("sec_sf_bloom", "Bloom glow"))
        add(valuePickerRow("sf_halo_strength", "Halo strength", "Post-processed halo riding the beat. Needs beat follow.", "$beatGlowPercent%") {
            showSteppedIntSliderDialog(context, "Halo strength", d.percentRange, 1, beatGlowPercent, { "$it%" }, confirmText = "Save") { v ->
                prefs.edit().putInt(keys.beatGlowPercent, v.coerceIn(d.percentRange)).apply()
                onChanged()
            }
        })
        add(valuePickerRow("sf_halo_spread", "Halo spread", "Halo size around bright stars.", String.format(Locale.US, "%.1f×", glowSizeDeci / 10f)) {
            showSteppedIntSliderDialog(context, "Halo spread", d.glowSizeRangeDeci, 1, glowSizeDeci, { String.format(Locale.US, "%.1f×", it / 10f) }, confirmText = "Save") { v ->
                prefs.edit().putInt(keys.glowSizeDeci, v.coerceIn(d.glowSizeRangeDeci)).apply()
                onChanged()
            }
        })

        add(SettingsRowItem.SectionHeader("sec_sf_trails", "Trails"))
        add(valuePickerRow("sf_trail", "Trail persistence", "Motion blur length. Trails composite over artwork.", "$trailPercent%") {
            showSteppedIntSliderDialog(context, "Trail persistence", d.trailRangePercent, 1, trailPercent, { "$it%" }, confirmText = "Save") { v ->
                prefs.edit().putInt(keys.trailPercent, v.coerceIn(d.trailRangePercent)).apply()
                onChanged()
            }
        })
        add(SettingsRowItem.Switch("sf_streaks", "Warp streaks", "Velocity lines on fast stars. Lines replace dots.", streaksEnabled) {
            prefs.edit().putBoolean(keys.streaksEnabled, it).apply()
            onChanged()
        })
        add(valuePickerRow("sf_streak_length", "Streak length", "Line length multiplier for warp streaks.", String.format(Locale.US, "%.2f", streakLengthCenti / 100f)) {
            showSteppedIntSliderDialog(context, "Streak length", d.streakLengthRangeCenti, 5, streakLengthCenti, { String.format(Locale.US, "%.2f", it / 100f) }, confirmText = "Save") { v ->
                prefs.edit().putInt(keys.streakLengthCenti, v.coerceIn(d.streakLengthRangeCenti)).apply()
                onChanged()
            }
        })

        add(SettingsRowItem.SectionHeader("sec_sf_motion", "Motion"))
        add(valuePickerRow("sf_center_x", "Center X", "Horizontal vanishing point offset.", String.format(Locale.US, "%+.2f", centerXCenti / 100f)) {
            showSteppedIntSliderDialog(context, "Center X", d.centerRangeCenti, 1, centerXCenti, { String.format(Locale.US, "%+.2f", it / 100f) }, confirmText = "Save") { v ->
                prefs.edit().putInt(keys.centerXCenti, v.coerceIn(d.centerRangeCenti)).apply()
                onChanged()
            }
        })
        add(valuePickerRow("sf_center_y", "Center Y", "Vertical vanishing point offset.", String.format(Locale.US, "%+.2f", centerYCenti / 100f)) {
            showSteppedIntSliderDialog(context, "Center Y", d.centerRangeCenti, 1, centerYCenti, { String.format(Locale.US, "%+.2f", it / 100f) }, confirmText = "Save") { v ->
                prefs.edit().putInt(keys.centerYCenti, v.coerceIn(d.centerRangeCenti)).apply()
                onChanged()
            }
        })
        add(SettingsRowItem.Switch("sf_auto_drift", "Auto drift", "Slow wander of the vanishing point.", autoDrift) {
            prefs.edit().putBoolean(keys.autoDriftEnabled, it).apply()
            onChanged()
        })

        add(SettingsRowItem.SectionHeader("sec_sf_beat", "Beat follow"))
        add(SettingsRowItem.Switch("sf_beat_follow", "Follow the beat", "Ride beat energy for speed and glow.", beatFollow) {
            prefs.edit().putBoolean(AppPreferenceKeys.VISUALIZATION_STARFIELD_BEAT_FOLLOW_ENABLED, it).apply()
            onChanged()
        })
        add(valuePickerRow("sf_react_speed", "Speed reaction", "How much the beat pushes flight speed.", String.format(Locale.US, "%.2f×", reactSpeedCenti / 100f)) {
            showSteppedIntSliderDialog(context, "Speed reaction", d.reactSpeedRangeCenti, 5, reactSpeedCenti, { String.format(Locale.US, "%.2f×", it / 100f) }, confirmText = "Save") { v ->
                prefs.edit().putInt(keys.reactSpeedCenti, v.coerceIn(d.reactSpeedRangeCenti)).apply()
                onChanged()
            }
        })
        add(valuePickerRow("sf_flash", "Brightness flash", "How much the beat lifts star brightness.", "$flashPercent%") {
            showSteppedIntSliderDialog(context, "Brightness flash", d.percentRange, 1, flashPercent, { "$it%" }, confirmText = "Save") { v ->
                prefs.edit().putInt(keys.flashPercent, v.coerceIn(d.percentRange)).apply()
                onChanged()
            }
        })

        add(SettingsRowItem.SectionHeader("sec_sf_mono_bg", "Monochrome backdrop"))
        add(SettingsRowItem.Switch("sf_mono_backdrop", "Monochrome backdrop", "Fade fallback art to black and white while playing.", monochromeBackdrop) {
            prefs.edit().putBoolean(AppPreferenceKeys.VISUALIZATION_STARFIELD_MONOCHROME_BACKDROP_ENABLED, it).apply()
            onChanged()
        })

        add(SettingsRowItem.SectionHeader("sec_sf_backdrop", "Backdrop"))
        add(SettingsRowItem.Switch("sf_contrast_backdrop", "Contrast backdrop", "Dark scrim behind stars for readability over artwork.", contrastBackdrop) {
            prefs.edit().putBoolean(keys.contrastBackdropEnabled, it).apply()
            onChanged()
        })

        add(SettingsRowItem.SectionHeader("sec_sf_renderer", "Renderer"))
        add(valuePickerRow(
            "sf_backend",
            "Renderer backend",
            "TextureView composites inside the UI view tree; SurfaceView renders in its own layer.",
            renderBackend.label
        ) {
            showFloatingSingleChoiceDialog(
                context = context,
                title = "Starfield renderer backend",
                selectedValue = renderBackend,
                options = listOf(
                    VisualizationRenderBackend.OpenGlTexture,
                    VisualizationRenderBackend.OpenGlSurface,
                    VisualizationRenderBackend.VulkanSurface
                ).map { backend ->
                    FloatingSingleChoiceOption(
                        value = backend,
                        label = backend.label,
                        enabled = vulkanSupported || backend != VisualizationRenderBackend.VulkanSurface
                    )
                }
            ) { backend ->
                prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_STARFIELD_RENDER_BACKEND, backend.storageValue).apply()
                onChanged()
            }
        })
    }

    fun buildProjectM(
        context: Context,
        prefs: CorePreferences,
        uiState: ProjectMUiState,
        callbacks: ProjectMCallbacks,
        onNavigate: (SettingsRoute) -> Unit,
        onChanged: () -> Unit
    ): List<SettingsRowItem> = buildList {
        val d = AppDefaults.Visualization.ProjectM
        val enabledSets = ProjectMPresetSets.enabledSets(context, prefs)
        fun plural(count: Int, word: String) = "$count $word${if (count == 1) "" else "s"}"
        val packsDescription = "${plural(enabledSets.size, "pack")} · ${uiState.presetCount?.let { plural(it, "preset") } ?: "… presets"}"
        val reindexDescription = if (uiState.indexing) "Re-indexing…" else "Rescan the enabled preset folders."
        val randomStart = prefs.getBoolean(AppPreferenceKeys.VISUALIZATION_PROJECTM_RANDOM_START, true)
        val presetDurationSeconds = prefs.getString(
            AppPreferenceKeys.VISUALIZATION_PROJECTM_PRESET_DURATION_SECONDS,
            d.presetDurationSeconds.toString()
        )?.toDoubleOrNull() ?: d.presetDurationSeconds
        val hardCutEnabled = prefs.getBoolean(AppPreferenceKeys.VISUALIZATION_PROJECTM_HARD_CUT_ENABLED, d.hardCutEnabled)
        val hardCutSensitivity = prefs.getFloat(AppPreferenceKeys.VISUALIZATION_PROJECTM_HARD_CUT_SENSITIVITY, d.hardCutSensitivity)
        val rotationRandom = prefs.getBoolean(AppPreferenceKeys.VISUALIZATION_PROJECTM_ROTATION_RANDOM, d.rotationRandom)
        val meshSize = prefs.getInt(AppPreferenceKeys.VISUALIZATION_PROJECTM_MESH_SIZE, d.defaultMeshSize(context))
        val aspectCorrection = prefs.getBoolean(AppPreferenceKeys.VISUALIZATION_PROJECTM_ASPECT_CORRECTION, d.aspectCorrection)
        val fpsMode = VisualizationOscFpsMode.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_PROJECTM_FPS_MODE, d.fpsMode.storageValue)
        )
        val renderResolution = VisualizationProjectMResolutionMode.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_PROJECTM_RENDER_RESOLUTION, d.renderResolution.storageValue)
        )
        val renderBackend = VisualizationRenderBackend.fromStorage(
            prefs.getString(AppPreferenceKeys.VISUALIZATION_PROJECTM_RENDER_BACKEND, d.renderBackend.storageValue),
            d.renderBackend
        )

        uiState.downloadError?.let { error ->
            add(SettingsRowItem.Hint("pm_download_error", error))
        }

        add(SettingsRowItem.SectionHeader("sec_pm_downloads", "Downloads", isFirst = uiState.downloadError == null))
        ProjectMPresetDownloader.PACKS.filter { it.id != "downloaded_textures" }.forEach { pack ->
            val isDownloaded = ProjectMPresetDownloader.isDownloaded(context, pack.id)
            val isDownloading = uiState.downloadingId == pack.id
            val progressFraction = if (isDownloading && uiState.downloadTotalBytes != null && uiState.downloadTotalBytes > 0L) {
                (uiState.downloadProgressBytes.toFloat() / uiState.downloadTotalBytes.toFloat()).coerceIn(0f, 1f)
            } else null
            val subtitle = when {
                isDownloading -> {
                    val sizeLabel = uiState.downloadTotalBytes?.let { tot ->
                        "${formatByteSize(uiState.downloadProgressBytes)} / ${formatByteSize(tot)}"
                    } ?: formatByteSize(uiState.downloadProgressBytes)
                    val speedLabel = uiState.downloadSpeedBps?.let { "${formatByteSize(it)}/s" }.orEmpty()
                    val percentLabel = uiState.downloadTotalBytes?.let { tot ->
                        if (tot > 0L) "${(uiState.downloadProgressBytes * 100L / tot).toInt()}%" else ""
                    }.orEmpty()
                    listOf(sizeLabel, speedLabel, percentLabel).filter { it.isNotEmpty() }.joinToString(" • ")
                }
                isDownloaded -> "Downloaded"
                else -> pack.sizeLabel
            }
            val trailing = when {
                isDownloading -> SettingsRowItem.TrailingAction(R.drawable.ic_close, "Cancel") {
                    callbacks.onCancelDownload()
                }
                isDownloaded -> SettingsRowItem.TrailingAction(R.drawable.ic_delete, "Remove") {
                    confirmRemoveDownloadedPack(context, pack, callbacks::onRemovePack)
                }
                else -> null
            }
            add(SettingsRowItem.DownloadPack(
                id = "pm_pack_${pack.id}",
                title = pack.label,
                subtitle = subtitle,
                iconRes = if (isDownloaded) R.drawable.ic_folder_copy else R.drawable.ic_file_download,
                isDownloading = isDownloading,
                progressFraction = progressFraction,
                trailingAction = trailing,
                onClick = {
                    when {
                        isDownloading -> callbacks.onCancelDownload()
                        !isDownloaded -> showFloatingConfirmDialog(
                            context = context,
                            title = "Download ${pack.label}?",
                            message = "Download ${pack.label} (${pack.sizeLabel}) from GitHub into internal storage?" +
                                if (pack.requiresTextures) " Textures will be fetched automatically." else "",
                            confirmText = "Download",
                            dismissText = "Cancel",
                            confirmAsTextButton = true
                        ) { callbacks.onStartDownload(pack) }
                        else -> confirmRemoveDownloadedPack(context, pack, callbacks::onRemovePack)
                    }
                }
            ))
        }

        add(SettingsRowItem.SectionHeader("sec_pm_presets", "Presets"))
        add(SettingsRowItem.Navigation(
            id = "nav_projectm_packs",
            title = "Configure preset packs",
            description = packsDescription,
            iconRes = R.drawable.ic_folder_copy,
            showChevron = false,
            onClick = { onNavigate(SettingsRoute.VisualizationAdvancedProjectMPacks) }
        ))
        add(SettingsRowItem.Navigation(
            id = "pm_reindex",
            title = "Re-index presets",
            description = reindexDescription,
            iconRes = R.drawable.ic_refresh,
            showChevron = false,
            onClick = { callbacks.onReindex() }
        ))

        add(SettingsRowItem.SectionHeader("sec_pm_playback", "Playback"))
        add(SettingsRowItem.Switch(
            id = "pm_random_start",
            title = "Random preset on start",
            description = "Start with a random preset each time the visualizer opens.",
            checked = randomStart,
            onCheckedChange = { enabled ->
                prefs.edit().putBoolean(AppPreferenceKeys.VISUALIZATION_PROJECTM_RANDOM_START, enabled).apply()
                onChanged()
            }
        ))

        add(SettingsRowItem.SectionHeader("sec_pm_transitions", "Transitions"))
        add(valuePickerRow("pm_duration", "Preset duration", "Time before switching to the next preset.", "${presetDurationSeconds.toInt()}s") {
            showSteppedIntSliderDialog(context, "Preset duration", 5..120, 1, presetDurationSeconds.toInt(), { "$it s" }, confirmText = "Save") { v ->
                prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_PROJECTM_PRESET_DURATION_SECONDS, v.toDouble().toString()).apply()
                runCatching { SiliconVisNativeBridge.nativeProjectMSetPresetDuration(v.toDouble()) }
                onChanged()
            }
        })
        add(SettingsRowItem.Switch(
            id = "pm_hard_cut",
            title = "Hard cut",
            description = "Allow hard cuts on beat. Sensitivity controls how easily they trigger.",
            checked = hardCutEnabled,
            onCheckedChange = { enabled ->
                prefs.edit().putBoolean(AppPreferenceKeys.VISUALIZATION_PROJECTM_HARD_CUT_ENABLED, enabled).apply()
                runCatching { SiliconVisNativeBridge.nativeProjectMSetHardCutEnabled(enabled) }
                onChanged()
            }
        ))
        if (hardCutEnabled) {
            add(valuePickerRow("pm_hard_cut_sens", "Hard cut sensitivity", "Beat sensitivity for hard cuts.", String.format(Locale.US, "%.1f", hardCutSensitivity)) {
                showSteppedIntSliderDialog(
                    context = context,
                    title = "Hard cut sensitivity",
                    valueRange = 0..50,
                    step = 1,
                    currentValue = (hardCutSensitivity * 10f).toInt(),
                    formatValue = { String.format(Locale.US, "%.1f", it / 10.0) },
                    confirmText = "Save"
                ) { v ->
                    val f = v / 10.0f
                    prefs.edit().putFloat(AppPreferenceKeys.VISUALIZATION_PROJECTM_HARD_CUT_SENSITIVITY, f).apply()
                    runCatching { SiliconVisNativeBridge.nativeProjectMSetHardCutSensitivity(f) }
                    onChanged()
                }
            })
        }
        add(SettingsRowItem.Switch(
            id = "pm_rotation_random",
            title = "Random rotation",
            description = "Pick the next preset randomly instead of sequentially.",
            checked = rotationRandom,
            onCheckedChange = { enabled ->
                prefs.edit().putBoolean(AppPreferenceKeys.VISUALIZATION_PROJECTM_ROTATION_RANDOM, enabled).apply()
                runCatching { SiliconVisNativeBridge.nativeProjectMSetRotationRandom(enabled) }
                onChanged()
            }
        ))

        add(SettingsRowItem.SectionHeader("sec_pm_rendering", "Rendering"))
        add(valuePickerRow("pm_mesh", "Mesh size", "Resolution of the warp mesh.", "${meshSize}x${meshSize}") {
            showFloatingSingleChoiceDialog(
                context = context,
                title = "Mesh size",
                selectedValue = meshSize,
                options = listOf(32, 48, 64, 96, 128).map { FloatingSingleChoiceOption(it, "${it}x${it}") }
            ) { s ->
                prefs.edit().putInt(AppPreferenceKeys.VISUALIZATION_PROJECTM_MESH_SIZE, s).apply()
                runCatching { SiliconVisNativeBridge.nativeProjectMSetMeshSize(s) }
                onChanged()
            }
        })
        add(SettingsRowItem.Switch(
            id = "pm_aspect_correction",
            title = "Aspect correction",
            description = "Correct for non-square pixels.",
            checked = aspectCorrection,
            onCheckedChange = { enabled ->
                prefs.edit().putBoolean(AppPreferenceKeys.VISUALIZATION_PROJECTM_ASPECT_CORRECTION, enabled).apply()
                runCatching { SiliconVisNativeBridge.nativeProjectMSetAspectCorrection(enabled) }
                onChanged()
            }
        ))
        add(valuePickerRow("pm_fps", "Frame rate", "Target frame rate for projectM.", fpsMode.label) {
            showFloatingSingleChoiceDialog(
                context = context,
                title = "Frame rate",
                selectedValue = fpsMode,
                options = VisualizationOscFpsMode.entries.map { FloatingSingleChoiceOption(it, it.label) }
            ) { m ->
                prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_PROJECTM_FPS_MODE, m.storageValue).apply()
                val fps = when (m) {
                    VisualizationOscFpsMode.Default -> 30
                    VisualizationOscFpsMode.Fps60 -> 60
                    VisualizationOscFpsMode.NativeRefresh -> 0
                }
                runCatching { SiliconVisNativeBridge.nativeProjectMSetFps(fps) }
                onChanged()
            }
        })
        add(valuePickerRow(
            "pm_resolution",
            "Render resolution",
            "Maximum resolution projectM renders at. The scene is downscaled to an equivalent resolution preserving the device aspect ratio, then upsampled to fill the screen.",
            renderResolution.label
        ) {
            showFloatingSingleChoiceDialog(
                context = context,
                title = "Render resolution",
                selectedValue = renderResolution,
                options = VisualizationProjectMResolutionMode.entries.map { FloatingSingleChoiceOption(it, it.label) }
            ) { m ->
                prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_PROJECTM_RENDER_RESOLUTION, m.storageValue).apply()
                runCatching { SiliconVisNativeBridge.nativeProjectMSetMaxResolution(m.maxLongEdgePx) }
                onChanged()
            }
        })
        add(valuePickerRow("pm_backend", "Renderer backend", "Rendering backend used for projectM drawing.", renderBackend.label) {
            showFloatingSingleChoiceDialog(
                context = context,
                title = "Renderer backend",
                selectedValue = renderBackend,
                options = listOf(
                    VisualizationRenderBackend.OpenGlTexture,
                    VisualizationRenderBackend.OpenGlSurface
                ).map { FloatingSingleChoiceOption(it, it.label) }
            ) { b ->
                prefs.edit().putString(AppPreferenceKeys.VISUALIZATION_PROJECTM_RENDER_BACKEND, b.storageValue).apply()
                onChanged()
            }
        })
    }

    private fun confirmRemoveDownloadedPack(
        context: Context,
        pack: ProjectMPack,
        onRemove: (ProjectMPack) -> Unit
    ) {
        showFloatingConfirmDialog(
            context = context,
            title = "Remove ${pack.label}?",
            message = "Remove ${pack.label} and its presets from internal storage?",
            confirmText = "Remove",
            dismissText = "Cancel",
            confirmAsTextButton = true
        ) { onRemove(pack) }
    }

    fun buildProjectMPacks(
        context: Context,
        prefs: CorePreferences,
        onRemoveDownloadedPack: (ProjectMPack) -> Unit,
        onChanged: () -> Unit
    ): List<SettingsRowItem> = buildList {
        val sets = ProjectMPresetSets.allSets(context, prefs)
        val enabledIds = ProjectMPresetSets.enabledSetIds(prefs)
        add(SettingsRowItem.SectionHeader("sec_projectm_packs", "Preset packs", isFirst = true))
        sets.forEach { set: ProjectMPresetSet ->
            val enabled = set.id in enabledIds
            val isLastEnabled = enabled && enabledIds.size <= 1
            val downloadedPack = ProjectMPresetDownloader.PACKS.firstOrNull { it.id == set.id }
            val trailing = when {
                set.isInternal -> null
                downloadedPack != null -> SettingsRowItem.TrailingAction(
                    R.drawable.ic_delete,
                    "Remove downloaded pack"
                ) {
                    confirmRemoveDownloadedPack(context, downloadedPack, onRemoveDownloadedPack)
                }
                else -> SettingsRowItem.TrailingAction(R.drawable.ic_delete, "Remove preset folder") {
                    showFloatingConfirmDialog(
                        context = context,
                        title = "Remove preset folder?",
                        message = "\"${set.label}\" will no longer be sampled. The folder is not deleted from storage.",
                        confirmText = "Remove",
                        dismissText = "Cancel",
                        confirmAsTextButton = true
                    ) {
                        ProjectMPresetSets.removeSet(prefs, set.id)
                        onChanged()
                    }
                }
            }
            add(SettingsRowItem.Switch(
                id = "pack:${set.id}",
                title = set.label,
                description = set.dir,
                checked = enabled,
                enabled = !isLastEnabled,
                trailingAction = trailing,
                onCheckedChange = { checked ->
                    if (checked) {
                        if (ProjectMPresetSets.setEnabled(prefs, set.id, true)) onChanged()
                    } else if (enabledIds.size > 1) {
                        if (ProjectMPresetSets.setEnabled(prefs, set.id, false)) onChanged()
                    }
                }
            ))
        }
        add(SettingsRowItem.Navigation(
            id = "pack_add_folder",
            title = "Add preset folder",
            description = "Enter a path to a folder of MilkDrop presets.",
            iconRes = R.drawable.ic_folder,
            showChevron = false,
            onClick = {
                showFloatingTextInputDialog(
                    context = context,
                    title = "Add preset folder",
                    fieldLabel = "Folder path",
                    placeholder = "/storage/emulated/0/Music/presets",
                    supportingText = "The path must exist and be a directory.",
                    confirmText = "Add"
                ) { input ->
                    val trimmed = input.trim()
                    if (trimmed.isEmpty() || !File(trimmed).isDirectory) return@showFloatingTextInputDialog false
                    ProjectMPresetSets.addUserSet(prefs, trimmed)
                    onChanged()
                    true
                }
            }
        ))
        add(SettingsRowItem.Hint(
            id = "hint_projectm_packs",
            text = "At least one pack must stay enabled. Removing a folder does not delete it from storage."
        ))
    }

    fun confirmReset(
        context: Context,
        route: SettingsRoute,
        prefs: CorePreferences,
        onResetDone: (String) -> Unit
    ) {
        val (title, message, messageAfter) = when (route) {
            SettingsRoute.VisualizationBasicBars -> Triple(
                "Reset Bars settings?",
                "Restore Bars visualization settings to their defaults.",
                "Bars settings reset"
            )
            SettingsRoute.VisualizationBasicOscilloscope -> Triple(
                "Reset Oscilloscope settings?",
                "Restore Oscilloscope visualization settings to their defaults.",
                "Oscilloscope settings reset"
            )
            SettingsRoute.VisualizationBasicVuMeters -> Triple(
                "Reset VU meters settings?",
                "Restore VU meters visualization settings to their defaults.",
                "VU meters settings reset"
            )
            SettingsRoute.VisualizationAdvancedChannelScope -> Triple(
                "Reset Channel scope settings?",
                "Restore Channel scope visualization settings to their defaults.",
                "Channel scope settings reset"
            )
            SettingsRoute.VisualizationAdvancedProjectM -> Triple(
                "Reset projectM settings?",
                "Restore projectM preset selection and user preset folders to defaults.",
                "projectM settings reset"
            )
            else -> return
        }
        showFloatingConfirmDialog(
            context = context,
            title = title,
            message = message,
            confirmText = "Reset",
            dismissText = "Cancel",
            confirmAsTextButton = true
        ) {
            val appPrefs = AndroidAppPreferences(prefs)
            when (route) {
                SettingsRoute.VisualizationBasicBars -> resetVisualizationBarsSettings(appPrefs)
                SettingsRoute.VisualizationBasicOscilloscope -> resetVisualizationOscilloscopeSettings(appPrefs)
                SettingsRoute.VisualizationBasicVuMeters -> resetVisualizationVuSettings(appPrefs)
                SettingsRoute.VisualizationAdvancedChannelScope ->
                    resetVisualizationChannelScopeSettings(appPrefs, defaultChannelScopeTextSizeSp(context))
                SettingsRoute.VisualizationAdvancedProjectM -> {
                    resetVisualizationProjectMSettings(
                        appPrefs,
                        setOf(ProjectMPresetSets.INTERNAL_TEST_ID),
                        AppDefaults.Visualization.ProjectM.defaultMeshSize(context)
                    )
                    val defaults = AppDefaults.Visualization.ProjectM
                    runCatching { SiliconVisNativeBridge.nativeClearProjectMLastPreset() }
                    runCatching { SiliconVisNativeBridge.nativeProjectMSetPresetDuration(defaults.presetDurationSeconds) }
                    runCatching { SiliconVisNativeBridge.nativeProjectMSetHardCutEnabled(defaults.hardCutEnabled) }
                    runCatching { SiliconVisNativeBridge.nativeProjectMSetHardCutSensitivity(defaults.hardCutSensitivity) }
                    runCatching { SiliconVisNativeBridge.nativeProjectMSetRotationRandom(defaults.rotationRandom) }
                    runCatching {
                        SiliconVisNativeBridge.nativeProjectMSetMeshSize(defaults.defaultMeshSize(context))
                    }
                    runCatching { SiliconVisNativeBridge.nativeProjectMSetAspectCorrection(defaults.aspectCorrection) }
                    runCatching { SiliconVisNativeBridge.nativeProjectMSetMaxResolution(defaults.renderResolution.maxLongEdgePx) }
                    runCatching {
                        val fps = when (defaults.fpsMode) {
                            VisualizationOscFpsMode.Default -> 30
                            VisualizationOscFpsMode.Fps60 -> 60
                            VisualizationOscFpsMode.NativeRefresh -> 0
                        }
                        SiliconVisNativeBridge.nativeProjectMSetFps(fps)
                    }
                }
                else -> Unit
            }
            onResetDone(messageAfter)
        }
    }
}
