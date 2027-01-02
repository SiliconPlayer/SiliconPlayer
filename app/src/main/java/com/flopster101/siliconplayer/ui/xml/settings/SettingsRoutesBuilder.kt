package com.flopster101.siliconplayer.ui.xml.settings

import android.content.Context
import android.os.Build
import com.flopster101.siliconplayer.AboutCatalog
import com.flopster101.siliconplayer.AboutEntity
import com.flopster101.siliconplayer.AppDefaults
import com.flopster101.siliconplayer.AppPreferenceKeys
import com.flopster101.siliconplayer.AudioBackendPreference
import com.flopster101.siliconplayer.isAvailableOnCurrentPlatform
import com.flopster101.siliconplayer.AudioBufferPreset
import com.flopster101.siliconplayer.AudioPerformanceMode
import com.flopster101.siliconplayer.AudioResamplerPreference
import com.flopster101.siliconplayer.BrowserNameSortMode
import com.flopster101.siliconplayer.BuildConfig
import com.flopster101.siliconplayer.EndFadeCurve
import com.flopster101.siliconplayer.FilenameDisplayMode
import com.flopster101.siliconplayer.LookaheadClipperMode
import com.flopster101.siliconplayer.MultiChannelOutputMode
import com.flopster101.siliconplayer.PlaylistCoverGenerationMode
import com.flopster101.siliconplayer.PlaylistMetadataRefresher
import com.flopster101.siliconplayer.PlaylistMetadataRefreshStatus
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.SettingsRoute
import com.flopster101.siliconplayer.ThemeMode
import com.flopster101.siliconplayer.library.LibraryContract
import com.flopster101.siliconplayer.library.LibraryScanRoot
import com.flopster101.siliconplayer.library.LibrarySourceStatus
import com.flopster101.siliconplayer.library.SCANNER_CONVENTIONAL_EXTENSIONS
import com.flopster101.siliconplayer.platform.CorePreferences
import com.flopster101.siliconplayer.BitPerfectCoordinator
import com.flopster101.siliconplayer.BitPerfectDriverMethod
import com.flopster101.siliconplayer.BitPerfectSupportStatus
import com.flopster101.siliconplayer.NativeBridge
import com.flopster101.siliconplayer.ui.xml.dialogs.showSteppedIntSliderDialog
import com.flopster101.siliconplayer.usb.DirectUacVolumeMode
import com.flopster101.siliconplayer.usb.UacDriverCoordinator
import java.util.Locale
import kotlin.math.roundToInt

internal object SettingsRoutesBuilder {

    interface HostCallbacks {
        fun onNavigate(route: SettingsRoute)
        fun onThemeChanged()
        fun onUsbAudioRoutingChanged(enabled: Boolean, method: BitPerfectDriverMethod)
        fun onOpenAudioEffects()
        fun onClearSavedAudioParameters()
        fun onClearCacheRequested(streamingOnly: Boolean)
        fun onClearArchiveCacheRequested()
        fun onClearHomeRecents()
        fun onClearSavedNetworkSources()
        fun onClearThumbnailCache()
        fun onExportSettings()
        fun onExportPlaylists()
        fun onImportPlaylists()
        fun onRefreshPlaylistMetadata()
        fun onResetSettings()
        fun onTriggerLibraryScan()
        fun onOpenDirectoryPicker(title: String, onPicked: (String) -> Unit)
        fun onShowSingleChoice(
            title: String,
            options: List<Pair<String, String>>,
            selectedKey: String,
            onSelected: (String) -> Unit
        )
        fun onShowNumberInput(
            title: String,
            hint: String,
            initialValue: String,
            allowDecimal: Boolean,
            onConfirmed: (String) -> Unit
        )
        fun onOpenUrl(url: String)
        fun onShowAppLicense()
        fun onShowAboutEntity(entity: AboutEntity)
        fun onShowMessage(message: String)
        fun onRefresh()
        fun onAudioPipelineChanged() {}
        fun onPlaybackServiceSettingsChanged() {}
    }

    fun buildRoot(
        callbacks: HostCallbacks
    ): List<SettingsRowItem> = listOf(
        SettingsRowItem.SectionHeader("sec_general", "General", isFirst = true),
        SettingsRowItem.Navigation(
            id = "nav_audio_plugins",
            title = "Audio cores",
            description = "Configure each playback core.",
            iconRes = R.drawable.ic_graphic_eq,
            showChevron = true,
            onClick = { callbacks.onNavigate(SettingsRoute.AudioPlugins) }
        ),
        SettingsRowItem.Navigation(
            id = "nav_general_audio",
            title = "General audio settings",
            description = "Global output and playback behavior.",
            iconRes = R.drawable.ic_tune,
            showChevron = true,
            onClick = { callbacks.onNavigate(SettingsRoute.GeneralAudio) }
        ),
        SettingsRowItem.Navigation(
            id = "nav_library",
            title = "Library",
            description = "Media sources, scanner folders and file types.",
            iconRes = R.drawable.ic_library_music,
            showChevron = true,
            onClick = { callbacks.onNavigate(SettingsRoute.Library) }
        ),
        SettingsRowItem.Navigation(
            id = "nav_player",
            title = "Player settings",
            description = "Player behavior and interaction preferences.",
            iconRes = R.drawable.ic_slideshow,
            showChevron = true,
            onClick = { callbacks.onNavigate(SettingsRoute.Player) }
        ),
        SettingsRowItem.Navigation(
            id = "nav_home",
            title = "Home settings",
            description = "Configure recents shown on the Home page.",
            iconRes = R.drawable.ic_home,
            showChevron = true,
            onClick = { callbacks.onNavigate(SettingsRoute.Home) }
        ),
        SettingsRowItem.Navigation(
            id = "nav_file_browser",
            title = "File browser settings",
            description = "Sorting and behavior preferences for the library browser.",
            iconRes = R.drawable.ic_folder,
            showChevron = true,
            onClick = { callbacks.onNavigate(SettingsRoute.FileBrowser) }
        ),
        SettingsRowItem.Navigation(
            id = "nav_network",
            title = "Network settings",
            description = "Manage network source behavior and saved entries.",
            iconRes = R.drawable.ic_public,
            showChevron = true,
            onClick = { callbacks.onNavigate(SettingsRoute.Network) }
        ),
        SettingsRowItem.Navigation(
            id = "nav_visualization",
            title = "Visualization settings",
            description = "Configure player visualizers and rendering style.",
            iconRes = R.drawable.ic_graphic_eq,
            showChevron = true,
            onClick = { callbacks.onNavigate(SettingsRoute.Visualization) }
        ),

        SettingsRowItem.SectionHeader("sec_other", "Other"),
        SettingsRowItem.Navigation(
            id = "nav_url_cache",
            title = "Cache settings",
            description = "Cached file behavior, limits, and cleanup.",
            iconRes = R.drawable.ic_link,
            showChevron = true,
            onClick = { callbacks.onNavigate(SettingsRoute.UrlCache) }
        ),
        SettingsRowItem.Navigation(
            id = "nav_misc",
            title = "Misc settings",
            description = "Other app-wide preferences and utilities.",
            iconRes = R.drawable.ic_build,
            showChevron = true,
            onClick = { callbacks.onNavigate(SettingsRoute.Misc) }
        ),

        SettingsRowItem.SectionHeader("sec_app", "App"),
        SettingsRowItem.Navigation(
            id = "nav_ui",
            title = "UI settings",
            description = "Appearance and layout preferences.",
            iconRes = R.drawable.ic_palette,
            showChevron = true,
            onClick = { callbacks.onNavigate(SettingsRoute.Ui) }
        ),
        SettingsRowItem.Navigation(
            id = "nav_settings_mgmt",
            title = "Settings management",
            description = "Export, import, and reset app settings.",
            iconRes = R.drawable.ic_reset_settings,
            showChevron = true,
            onClick = { callbacks.onNavigate(SettingsRoute.SettingsManagement) }
        ),
        SettingsRowItem.Navigation(
            id = "nav_about",
            title = "About",
            description = "App information, versions, and credits.",
            iconRes = R.drawable.ic_info,
            showChevron = true,
            onClick = { callbacks.onNavigate(SettingsRoute.About) }
        )
    )

    fun buildGeneralAudio(
        context: Context,
        prefs: CorePreferences,
        callbacks: HostCallbacks
    ): List<SettingsRowItem> {
        val rows = mutableListOf<SettingsRowItem>()

        rows += SettingsRowItem.SectionHeader("sec_output_behavior", "Output behavior", isFirst = true)
        rows += SettingsRowItem.Switch(
            id = "headset_buttons",
            title = "Respond to headset media buttons",
            description = "Allow headphone/bluetooth media buttons to control playback.",
            checked = prefs.getBoolean(AppPreferenceKeys.RESPOND_HEADPHONE_MEDIA_BUTTONS, true),
            onCheckedChange = { c ->
                prefs.edit().putBoolean(AppPreferenceKeys.RESPOND_HEADPHONE_MEDIA_BUTTONS, c).apply()
                callbacks.onPlaybackServiceSettingsChanged()
                callbacks.onRefresh()
            }
        )
        rows += SettingsRowItem.Switch(
            id = "pause_disconnect",
            title = "Pause on output disconnect",
            description = "Pause playback when headphones/output device disconnects.",
            checked = prefs.getBoolean(AppPreferenceKeys.PAUSE_ON_HEADPHONE_DISCONNECT, true),
            onCheckedChange = { c ->
                prefs.edit().putBoolean(AppPreferenceKeys.PAUSE_ON_HEADPHONE_DISCONNECT, c).apply()
                callbacks.onPlaybackServiceSettingsChanged()
                callbacks.onRefresh()
            }
        )
        rows += SettingsRowItem.Switch(
            id = "audio_focus_interrupt",
            title = "Allow interruption by other apps",
            description = "Pause playback when another app starts playing audio.",
            checked = prefs.getBoolean(AppPreferenceKeys.AUDIO_FOCUS_INTERRUPT, true),
            onCheckedChange = { c ->
                prefs.edit().putBoolean(AppPreferenceKeys.AUDIO_FOCUS_INTERRUPT, c).apply()
                callbacks.onRefresh()
            }
        )
        rows += SettingsRowItem.Switch(
            id = "audio_ducking",
            title = "Duck audio instead of pausing",
            description = "Lower volume temporarily for brief interruptions (e.g., notifications) instead of pausing.",
            checked = prefs.getBoolean(AppPreferenceKeys.AUDIO_DUCKING, true),
            onCheckedChange = { c ->
                prefs.edit().putBoolean(AppPreferenceKeys.AUDIO_DUCKING, c).apply()
                callbacks.onRefresh()
            }
        )

        rows += SettingsRowItem.SectionHeader("sec_audio_processing", "Audio processing")
        rows += SettingsRowItem.Navigation(
            id = "audio_effects",
            title = "Audio effects",
            description = "Volume controls and audio processing.",
            iconRes = R.drawable.ic_tune,
            showChevron = false,
            onClick = { callbacks.onOpenAudioEffects() }
        )
        rows += SettingsRowItem.Switch(
            id = "output_limiter",
            title = "Output limiter",
            description = "Enable dynamic limiting before soft-clip to reduce hard clipping crackle at high gain.",
            checked = prefs.getBoolean(AppPreferenceKeys.AUDIO_OUTPUT_LIMITER_ENABLED, false),
            onCheckedChange = { c ->
                prefs.edit().putBoolean(AppPreferenceKeys.AUDIO_OUTPUT_LIMITER_ENABLED, c).apply()
                callbacks.onAudioPipelineChanged()
                callbacks.onRefresh()
            }
        )
        val clipperMode = LookaheadClipperMode.fromStorage(
            prefs.getString(AppPreferenceKeys.AUDIO_LOOKAHEAD_CLIPPER_MODE, null)
        )
        rows += SettingsRowItem.Navigation(
            id = "lookahead_clipper",
            title = "Lookahead clipper",
            description = "Choose the final overload safety stage after the output limiter.",
            valueText = clipperMode.label,
            showChevron = false,
            onClick = {
                callbacks.onShowSingleChoice(
                    title = "Lookahead clipper",
                    options = listOf(
                        LookaheadClipperMode.Off.storageValue to LookaheadClipperMode.Off.label,
                        LookaheadClipperMode.Soft.storageValue to LookaheadClipperMode.Soft.label,
                        LookaheadClipperMode.Hard.storageValue to LookaheadClipperMode.Hard.label
                    ),
                    selectedKey = clipperMode.storageValue
                ) { picked ->
                    prefs.edit().putString(AppPreferenceKeys.AUDIO_LOOKAHEAD_CLIPPER_MODE, picked).apply()
                    callbacks.onAudioPipelineChanged()
                    callbacks.onRefresh()
                }
            }
        )
        rows += SettingsRowItem.Navigation(
            id = "clear_saved_params",
            title = "Clear saved parameters",
            description = "Reset volume settings for all, cores, or songs",
            showChevron = false,
            onClick = { callbacks.onClearSavedAudioParameters() }
        )

        rows += SettingsRowItem.SectionHeader("sec_audio_pipeline", "Audio output pipeline")
        val backendPref = AudioBackendPreference.fromStorage(
            prefs.getString(AppPreferenceKeys.AUDIO_BACKEND_PREFERENCE, null)
        )
        val availableBackends = AudioBackendPreference.entries.filter {
            it.isAvailableOnCurrentPlatform() || it == backendPref
        }
        rows += SettingsRowItem.Navigation(
            id = "audio_backend",
            title = "Audio output backend",
            description = "Preferred output backend implementation via Miniaudio.",
            valueText = backendPref.label,
            showChevron = false,
            onClick = {
                callbacks.onShowSingleChoice(
                    title = "Audio output backend",
                    options = availableBackends.map { it.storageValue to it.label },
                    selectedKey = backendPref.storageValue
                ) { picked ->
                    prefs.edit().putString(AppPreferenceKeys.AUDIO_BACKEND_PREFERENCE, picked).apply()
                    callbacks.onAudioPipelineChanged()
                    callbacks.onRefresh()
                }
            }
        )

        val perfMode = com.flopster101.siliconplayer.ui.xml.shell.resolveAudioPerformanceMode(prefs, backendPref)
        rows += SettingsRowItem.Navigation(
            id = "audio_perf_mode",
            title = "${backendPref.label} performance mode",
            description = "Stream mode for ${backendPref.label}. None uses the platform's power-efficient deep buffer; low latency trades it for responsiveness.",
            valueText = perfMode.label,
            showChevron = false,
            onClick = {
                callbacks.onShowSingleChoice(
                    title = "${backendPref.label} performance mode",
                    options = listOf(
                        AudioPerformanceMode.LowLatency.storageValue to AudioPerformanceMode.LowLatency.label,
                        AudioPerformanceMode.None.storageValue to AudioPerformanceMode.None.label,
                        AudioPerformanceMode.PowerSaving.storageValue to AudioPerformanceMode.PowerSaving.label
                    ),
                    selectedKey = perfMode.storageValue
                ) { picked ->
                    val editor = prefs.edit()
                        .putString(AppPreferenceKeys.audioPerformanceModeForBackend(backendPref), picked)
                    if (backendPref == AudioBackendPreference.AAudio || backendPref == AudioBackendPreference.Auto) {
                        editor.putString(AppPreferenceKeys.AUDIO_PERFORMANCE_MODE, picked)
                    }
                    editor.apply()
                    callbacks.onAudioPipelineChanged()
                    callbacks.onRefresh()
                }
            }
        )

        val bufferPreset = com.flopster101.siliconplayer.ui.xml.shell.resolveAudioBufferPreset(prefs, backendPref)
        rows += SettingsRowItem.Navigation(
            id = "audio_buffer_preset",
            title = "${backendPref.label} buffer preset",
            description = "Buffer sizing profile for ${backendPref.label}. Large is the recommended default; Very large adds extra underrun headroom on slower devices.",
            valueText = bufferPreset.label,
            showChevron = false,
            onClick = {
                callbacks.onShowSingleChoice(
                    title = "${backendPref.label} buffer preset",
                    options = AudioBufferPreset.entries.map { it.storageValue to it.label },
                    selectedKey = bufferPreset.storageValue
                ) { picked ->
                    val editor = prefs.edit()
                        .putString(AppPreferenceKeys.audioBufferPresetForBackend(backendPref), picked)
                    if (backendPref == AudioBackendPreference.AAudio || backendPref == AudioBackendPreference.Auto) {
                        editor.putString(AppPreferenceKeys.AUDIO_BUFFER_PRESET, picked)
                    }
                    editor.apply()
                    callbacks.onAudioPipelineChanged()
                    callbacks.onRefresh()
                }
            }
        )

        val resampler = AudioResamplerPreference.fromStorage(
            prefs.getString(AppPreferenceKeys.AUDIO_RESAMPLER_PREFERENCE, null)
        )
        rows += SettingsRowItem.Navigation(
            id = "audio_resampler",
            title = "Output resampler",
            description = "Applies before backend output. SoX is experimental and falls back to built-in for discontinuous timeline cores.",
            valueText = resampler.label,
            showChevron = false,
            onClick = {
                callbacks.onShowSingleChoice(
                    title = "Output resampler",
                    options = listOf(
                        AudioResamplerPreference.BuiltIn.storageValue to AudioResamplerPreference.BuiltIn.label,
                        AudioResamplerPreference.Sox.storageValue to AudioResamplerPreference.Sox.label
                    ),
                    selectedKey = resampler.storageValue
                ) { picked ->
                    prefs.edit().putString(AppPreferenceKeys.AUDIO_RESAMPLER_PREFERENCE, picked).apply()
                    callbacks.onAudioPipelineChanged()
                    callbacks.onRefresh()
                }
            }
        )

        rows += SettingsRowItem.Switch(
            id = "audio_backend_fallback",
            title = "Allow backend fallback",
            description = "If selected backend is unavailable, fall back automatically to a working output backend.",
            checked = prefs.getBoolean(AppPreferenceKeys.AUDIO_ALLOW_BACKEND_FALLBACK, true),
            onCheckedChange = { c ->
                prefs.edit().putBoolean(AppPreferenceKeys.AUDIO_ALLOW_BACKEND_FALLBACK, c).apply()
                callbacks.onAudioPipelineChanged()
                callbacks.onRefresh()
            }
        )

        val multiChannel = MultiChannelOutputMode.fromStorage(
            prefs.getString(AppPreferenceKeys.AUDIO_MULTI_CHANNEL_OUTPUT_MODE, null)
        )
        rows += SettingsRowItem.Navigation(
            id = "audio_multichannel",
            title = "Multi-channel audio output",
            description = "Control discrete multi-channel audio output.",
            valueText = multiChannel.label,
            showChevron = false,
            onClick = {
                callbacks.onShowSingleChoice(
                    title = "Multi-channel audio output",
                    options = listOf(
                        MultiChannelOutputMode.FfmpegOnly.storageValue to MultiChannelOutputMode.FfmpegOnly.label,
                        MultiChannelOutputMode.AllDecoders.storageValue to MultiChannelOutputMode.AllDecoders.label,
                        MultiChannelOutputMode.Disabled.storageValue to MultiChannelOutputMode.Disabled.label
                    ),
                    selectedKey = multiChannel.storageValue
                ) { picked ->
                    prefs.edit().putString(AppPreferenceKeys.AUDIO_MULTI_CHANNEL_OUTPUT_MODE, picked).apply()
                    callbacks.onAudioPipelineChanged()
                    callbacks.onRefresh()
                }
            }
        )

        return rows + buildUsbAudioRows(context, prefs, callbacks)
    }

    private fun buildUsbAudioRows(
        context: Context,
        prefs: CorePreferences,
        callbacks: HostCallbacks
    ): List<SettingsRowItem> = buildList {
        val method = BitPerfectDriverMethod.fromStorage(
            prefs.getString(AppPreferenceKeys.BIT_PERFECT_DRIVER_METHOD, null)
        )
        val enabled = prefs.getBoolean(AppPreferenceKeys.BIT_PERFECT_USB_AUDIO, false)
        val description = when (BitPerfectCoordinator.checkBitPerfectSupport(context, method)) {
            BitPerfectSupportStatus.Supported -> "Bypass the Android mixer for bit-perfect output."
            BitPerfectSupportStatus.UnsupportedAudioHal -> "This audio HAL does not support platform bit-perfect routing."
            BitPerfectSupportStatus.UnsupportedApiLevel -> "Platform bit-perfect routing requires Android 14 or higher."
            BitPerfectSupportStatus.NoUsbDeviceConnected -> "No compatible USB audio device connected."
        }
        add(SettingsRowItem.SectionHeader("sec_usb_audio", "USB audio"))
        add(SettingsRowItem.Switch(
            id = "bit_perfect_usb_audio",
            title = "Bit-perfect USB audio",
            description = description,
            checked = enabled,
            badgeText = method.displayName,
            errorText = UacDriverCoordinator.lastErrorMessage.value.takeIf { method == BitPerfectDriverMethod.DirectUac },
            onCheckedChange = { callbacks.onUsbAudioRoutingChanged(it, method) }
        ))
        add(SettingsRowItem.Navigation(
            id = "bit_perfect_driver",
            title = "Bit-perfect driver mode",
            description = "Choose between the Android audio HAL and the direct UAC driver.",
            valueText = method.displayName,
            showChevron = false,
            onClick = {
                callbacks.onShowSingleChoice(
                    title = "Bit-perfect driver mode",
                    options = BitPerfectDriverMethod.entries.map { it.storageValue to it.displayName },
                    selectedKey = method.storageValue
                ) { callbacks.onUsbAudioRoutingChanged(enabled, BitPerfectDriverMethod.fromStorage(it)) }
            }
        ))
        if (method != BitPerfectDriverMethod.DirectUac) return@buildList

        add(SettingsRowItem.Switch(
            id = "uac_settle_pilot_tone",
            title = "USB DAC settle pilot tone",
            description = "Emit a near-silent tone for about 60 ms on fresh USB starts to help the DAC lock channel sync.",
            checked = prefs.getBoolean(AppPreferenceKeys.UAC_SETTLE_PILOT_TONE, false),
            onCheckedChange = {
                prefs.edit().putBoolean(AppPreferenceKeys.UAC_SETTLE_PILOT_TONE, it).apply()
                NativeBridge.setUacSettlePilotTone(it)
                callbacks.onRefresh()
            }
        ))
        val volumeMode = DirectUacVolumeMode.fromStorage(prefs.getString(AppPreferenceKeys.DIRECT_UAC_VOLUME_MODE, null))
        add(SettingsRowItem.Navigation(
            id = "uac_volume_scaling",
            title = "Direct UAC volume scaling",
            description = "Choose how output volume sent to the USB DAC is scaled.",
            valueText = volumeMode.displayName,
            showChevron = false,
            onClick = {
                callbacks.onShowSingleChoice(
                    title = "Direct UAC volume scaling",
                    options = DirectUacVolumeMode.entries.map { it.storageValue to it.displayName },
                    selectedKey = volumeMode.storageValue
                ) {
                    UacDriverCoordinator.setVolumeMode(context, DirectUacVolumeMode.fromStorage(it))
                    callbacks.onRefresh()
                }
            }
        ))
        if (volumeMode == DirectUacVolumeMode.Manual) {
            val percent = (prefs.getFloat(
                AppPreferenceKeys.DIRECT_UAC_MANUAL_VOLUME,
                AppDefaults.OutputPipeline.directUacManualVolume
            ) * 100f).roundToInt().coerceIn(0, 100)
            add(SettingsRowItem.Navigation(
                id = "uac_manual_volume",
                title = "Manual volume level",
                description = "Set the output volume level sent to the USB DAC.",
                valueText = "$percent%",
                showChevron = false,
                onClick = {
                    showSteppedIntSliderDialog(context, "Manual volume level", 0..100, 1, percent, { "$it%" }) {
                        UacDriverCoordinator.setManualVolume(context, it / 100f)
                        callbacks.onRefresh()
                    }
                }
            ))
        }
    }

    data class LibraryState(
        val sources: List<LibrarySourceStatus> = listOf(
            LibrarySourceStatus(LibraryContract.SOURCE_MEDIASTORE, enabled = true, trackCount = 0, lastSyncMs = 0L),
            LibrarySourceStatus(LibraryContract.SOURCE_SCANNER, enabled = false, trackCount = 0, lastSyncMs = 0L)
        ),
        val deduplicateSources: Boolean = true,
        val isScanning: Boolean = false,
        val scanRoots: List<LibraryScanRoot> = emptyList(),
        val autoScanEnabled: Boolean = true,
        val scannerExtensions: Set<String> = SCANNER_CONVENTIONAL_EXTENSIONS
    )

    interface LibraryCallbacks {
        fun onSetSourceEnabled(sourceId: String, enabled: Boolean)
        fun onSetDeduplicateSources(enabled: Boolean)
        fun onAddScanRoot(path: String)
        fun onToggleScanRoot(path: String)
        fun onRemoveScanRoot(path: String)
        fun onSetAutoScanEnabled(enabled: Boolean)
        fun onEditScannerExtensions()
    }

    private fun librarySourceLabel(sourceId: String): String = when (sourceId) {
        LibraryContract.SOURCE_MEDIASTORE -> "MediaStore"
        LibraryContract.SOURCE_SCANNER -> "Storage scanner"
        else -> sourceId
    }

    private fun librarySourceDescription(sourceId: String): String = when (sourceId) {
        LibraryContract.SOURCE_MEDIASTORE ->
            "System media index. Covers conventional formats with no configuration."
        LibraryContract.SOURCE_SCANNER ->
            "Scans your folders directly, including formats MediaStore cannot index."
        else -> ""
    }

    fun buildLibrary(
        prefs: CorePreferences,
        state: LibraryState,
        callbacks: HostCallbacks,
        libraryCallbacks: LibraryCallbacks
    ): List<SettingsRowItem> {
        val coverMode = PlaylistCoverGenerationMode.fromStorage(
            prefs.getString(AppPreferenceKeys.PLAYLIST_COVER_GENERATION_MODE, null)
        )
        val rows = mutableListOf<SettingsRowItem>()

        rows += SettingsRowItem.SectionHeader("sec_lib_sources", "Sources", isFirst = true)
        state.sources.forEach { source ->
            val badge = if (source.lastSyncMs > 0L) {
                "${source.trackCount} tracks"
            } else {
                "Not scanned yet"
            }
            if (source.id == LibraryContract.SOURCE_SCANNER) {
                rows += SettingsRowItem.LibrarySource(
                    id = "lib_source_${source.id}",
                    title = librarySourceLabel(source.id),
                    description = librarySourceDescription(source.id),
                    badgeText = badge,
                    checked = source.enabled,
                    onOpen = { callbacks.onNavigate(SettingsRoute.LibraryScanner) },
                    onCheckedChange = { checked -> libraryCallbacks.onSetSourceEnabled(source.id, checked) }
                )
            } else {
                rows += SettingsRowItem.Switch(
                    id = "lib_source_${source.id}",
                    title = librarySourceLabel(source.id),
                    description = librarySourceDescription(source.id),
                    badgeText = badge,
                    checked = source.enabled,
                    onCheckedChange = { checked -> libraryCallbacks.onSetSourceEnabled(source.id, checked) }
                )
            }
        }

        rows += SettingsRowItem.SectionHeader("sec_lib_duplicates", "Duplicates")
        rows += SettingsRowItem.Switch(
            id = "lib_deduplicate",
            title = "Deduplicate tracks",
            description = "List files found by both MediaStore and the storage scanner only once, keeping the scanner copy. Takes effect the next time the library loads.",
            checked = state.deduplicateSources,
            onCheckedChange = { checked -> libraryCallbacks.onSetDeduplicateSources(checked) }
        )

        rows += SettingsRowItem.SectionHeader("sec_lib_playlists", "Playlists")
        rows += SettingsRowItem.Switch(
            id = "lib_fav_chooser",
            title = "Show Favorites in playlist menu",
            description = "Include Favorites as the top entry in the Add to playlist menu.",
            checked = prefs.getBoolean(AppPreferenceKeys.LIBRARY_SHOW_FAVORITES_IN_PLAYLIST_CHOOSER, false),
            onCheckedChange = { c ->
                prefs.edit().putBoolean(AppPreferenceKeys.LIBRARY_SHOW_FAVORITES_IN_PLAYLIST_CHOOSER, c).apply()
                callbacks.onRefresh()
            }
        )
        rows += SettingsRowItem.Navigation(
            id = "lib_cover_gen",
            title = "Auto-generate playlist covers",
            description = "Requirements for generating cover collages from album artwork.",
            valueText = coverMode.label,
            showChevron = false,
            onClick = {
                callbacks.onShowSingleChoice(
                    title = "Auto-generate playlist covers",
                    options = PlaylistCoverGenerationMode.entries.map { it.storageValue to it.label },
                    selectedKey = coverMode.storageValue
                ) { picked ->
                    prefs.edit().putString(AppPreferenceKeys.PLAYLIST_COVER_GENERATION_MODE, picked).apply()
                    callbacks.onRefresh()
                }
            }
        )

        rows += SettingsRowItem.SectionHeader("sec_lib_scanning", "Scanning")
        rows += SettingsRowItem.Navigation(
            id = "lib_scan_now",
            title = "Scan now",
            description = if (state.isScanning) "Scanning…" else "Refresh all enabled sources now.",
            showChevron = false,
            enabled = !state.isScanning,
            onClick = { callbacks.onTriggerLibraryScan() }
        )
        val metadata = PlaylistMetadataRefresher.state.value
        val (metadataTitle, metadataDescription) = when (metadata.status) {
            PlaylistMetadataRefreshStatus.Idle ->
                "Refresh all metadata" to "Probe and refresh tags and durations for all playlist tracks. Playback stops during the refresh."
            PlaylistMetadataRefreshStatus.Running ->
                "Refreshing metadata…" to "Refreshing track ${metadata.current} of ${metadata.total}…"
            PlaylistMetadataRefreshStatus.Success ->
                "All metadata refreshed" to "Successfully refreshed ${metadata.succeededCount} tracks. Tap to clear."
            PlaylistMetadataRefreshStatus.PartialSuccess ->
                "Metadata partially refreshed" to "${metadata.succeededCount} refreshed, ${metadata.failedCount} failed. Tap to clear."
            PlaylistMetadataRefreshStatus.Failed ->
                "Metadata refresh failed" to "Failed to refresh ${metadata.failedCount} tracks. Tap to clear."
        }
        rows += SettingsRowItem.Navigation(
            id = "lib_refresh_metadata",
            title = metadataTitle,
            description = metadataDescription,
            showChevron = false,
            enabled = metadata.status != PlaylistMetadataRefreshStatus.Running,
            onClick = {
                if (metadata.status == PlaylistMetadataRefreshStatus.Idle) callbacks.onRefreshPlaylistMetadata()
                else PlaylistMetadataRefresher.resetState()
            }
        )

        rows += SettingsRowItem.SectionHeader("sec_lib_advanced", "Advanced")
        rows += SettingsRowItem.Navigation(
            id = "lib_export_playlists",
            title = "Export playlists",
            description = "Back up all playlists, including their order and metadata.",
            showChevron = false,
            onClick = { callbacks.onExportPlaylists() }
        )
        rows += SettingsRowItem.Navigation(
            id = "lib_import_playlists",
            title = "Import playlists",
            description = "Restore playlists from a Silicon Player backup package.",
            showChevron = false,
            onClick = { callbacks.onImportPlaylists() }
        )

        return rows
    }

    fun buildLibraryScanner(
        state: LibraryState,
        callbacks: HostCallbacks,
        libraryCallbacks: LibraryCallbacks
    ): List<SettingsRowItem> {
        val rows = mutableListOf<SettingsRowItem>()
        rows += SettingsRowItem.SectionHeader("sec_scan_folders", "Folders", isFirst = true)
        state.scanRoots.forEach { root ->
            rows += SettingsRowItem.Navigation(
                id = "scan_root:${root.path}",
                title = root.path,
                description = if (root.enabled) "Included in scans" else "Excluded from scans",
                iconRes = R.drawable.ic_library_music,
                showChevron = false,
                action = SettingsRowItem.TrailingAction(R.drawable.ic_delete, "Remove folder") {
                    libraryCallbacks.onRemoveScanRoot(root.path)
                },
                onClick = { libraryCallbacks.onToggleScanRoot(root.path) }
            )
        }
        rows += SettingsRowItem.Navigation(
            id = "scan_add_folder",
            title = "Add folder",
            description = "Scan a folder and its subfolders.",
            iconRes = R.drawable.ic_add,
            showChevron = false,
            onClick = {
                callbacks.onOpenDirectoryPicker("Add scanner folder") { dir ->
                    libraryCallbacks.onAddScanRoot(dir)
                }
            }
        )

        rows += SettingsRowItem.SectionHeader("sec_scan_opts", "Scanning")
        rows += SettingsRowItem.Switch(
            id = "scan_auto",
            title = "Scan automatically",
            description = "Refresh the library when it opens if sources are stale.",
            checked = state.autoScanEnabled,
            onCheckedChange = { c -> libraryCallbacks.onSetAutoScanEnabled(c) }
        )
        rows += SettingsRowItem.Navigation(
            id = "scan_file_types",
            title = "File types",
            description = "Choose which file extensions the storage scanner indexes.",
            valueText = "${state.scannerExtensions.size} types",
            showChevron = false,
            onClick = { libraryCallbacks.onEditScannerExtensions() }
        )
        return rows
    }

    fun buildPlayer(
        prefs: CorePreferences,
        callbacks: HostCallbacks
    ): List<SettingsRowItem> {
        val unknownDurationSec = prefs.getInt(AppPreferenceKeys.UNKNOWN_TRACK_DURATION_SECONDS, 180)
        val endFadeMs = prefs.getInt(AppPreferenceKeys.END_FADE_DURATION_MS, 10000)
        val endFadeCurve = EndFadeCurve.fromStorage(
            prefs.getString(AppPreferenceKeys.END_FADE_CURVE, null)
        )
        val artworkCornerDp = prefs.getInt(AppPreferenceKeys.PLAYER_ARTWORK_CORNER_RADIUS_DP, 16)
        val tapSeekSec = prefs.getInt(AppPreferenceKeys.CANVAS_TAP_TO_SEEK_SECONDS, 10)
        val filenameMode = FilenameDisplayMode.fromStorage(
            prefs.getString(AppPreferenceKeys.FILENAME_DISPLAY_MODE, null)
        )
        val filenameDesc = when (filenameMode) {
            FilenameDisplayMode.Always -> "Always show filename"
            FilenameDisplayMode.Never -> "Never show filename"
            FilenameDisplayMode.TrackerOnly -> "Show for tracker/chiptune formats only"
        }

        return listOf(
            SettingsRowItem.SectionHeader("sec_duration", "Track duration fallback", isFirst = true),
            SettingsRowItem.Navigation(
                id = "unknown_duration",
                title = "Unknown track duration",
                description = "${unknownDurationSec}s (default 180s)",
                showChevron = false,
                onClick = {
                    callbacks.onShowNumberInput(
                        title = "Unknown track duration",
                        hint = "Seconds",
                        initialValue = unknownDurationSec.toString(),
                        allowDecimal = false
                    ) { input ->
                        val parsed = input.trim().toIntOrNull()
                        if (parsed != null && parsed in 1..86400) {
                            prefs.edit().putInt(AppPreferenceKeys.UNKNOWN_TRACK_DURATION_SECONDS, parsed).apply()
                            callbacks.onRefresh()
                        }
                    }
                }
            ),

            SettingsRowItem.SectionHeader("sec_fadeout", "End fadeout"),
            SettingsRowItem.Switch(
                id = "fade_all_tracks",
                title = "Apply to tracks with known duration",
                description = "When disabled, end fadeout only applies to unknown/unreliable-duration tracks.",
                checked = prefs.getBoolean(AppPreferenceKeys.END_FADE_APPLY_TO_ALL_TRACKS, false),
                onCheckedChange = { c ->
                    prefs.edit().putBoolean(AppPreferenceKeys.END_FADE_APPLY_TO_ALL_TRACKS, c).apply()
                    callbacks.onRefresh()
                }
            ),
            SettingsRowItem.Navigation(
                id = "fade_duration",
                title = "Fade duration",
                description = String.format(Locale.US, "%.1f seconds", endFadeMs / 1000.0),
                showChevron = false,
                onClick = {
                    callbacks.onShowNumberInput(
                        title = "Fade duration",
                        hint = "Seconds (0.1 to 120)",
                        initialValue = String.format(Locale.US, "%.1f", endFadeMs / 1000.0),
                        allowDecimal = true
                    ) { input ->
                        val sec = input.trim().toDoubleOrNull()
                        if (sec != null && sec in 0.1..120.0) {
                            prefs.edit().putInt(AppPreferenceKeys.END_FADE_DURATION_MS, (sec * 1000.0).toInt()).apply()
                            callbacks.onRefresh()
                        }
                    }
                }
            ),
            SettingsRowItem.Navigation(
                id = "fade_curve",
                title = "Fade curve",
                description = endFadeCurve.label,
                showChevron = false,
                onClick = {
                    callbacks.onShowSingleChoice(
                        title = "Fade curve",
                        options = EndFadeCurve.entries.map { it.storageValue to it.label },
                        selectedKey = endFadeCurve.storageValue
                    ) { picked ->
                        prefs.edit().putString(AppPreferenceKeys.END_FADE_CURVE, picked).apply()
                        callbacks.onRefresh()
                    }
                }
            ),

            SettingsRowItem.SectionHeader("sec_track_select", "Track selection"),
            SettingsRowItem.Switch(
                id = "auto_play_select",
                title = "Play on track select",
                description = "Start playback immediately when a file is tapped.",
                checked = prefs.getBoolean(AppPreferenceKeys.AUTO_PLAY_ON_TRACK_SELECT, true),
                onCheckedChange = { c ->
                    prefs.edit().putBoolean(AppPreferenceKeys.AUTO_PLAY_ON_TRACK_SELECT, c).apply()
                    callbacks.onRefresh()
                }
            ),
            SettingsRowItem.Switch(
                id = "open_player_select",
                title = "Open player on track select",
                description = "Open full player when selecting a file. Disable to keep mini-player only.",
                checked = prefs.getBoolean(AppPreferenceKeys.OPEN_PLAYER_ON_TRACK_SELECT, false),
                onCheckedChange = { c ->
                    prefs.edit().putBoolean(AppPreferenceKeys.OPEN_PLAYER_ON_TRACK_SELECT, c).apply()
                    callbacks.onRefresh()
                }
            ),
            SettingsRowItem.Switch(
                id = "play_with_external",
                title = "Play with... on external open",
                description = "Ask which core when a file is opened from another app. Off uses the winner core.",
                checked = prefs.getBoolean(AppPreferenceKeys.PLAY_WITH_EXTERNAL_OPEN_DIALOG, true),
                onCheckedChange = { c ->
                    prefs.edit().putBoolean(AppPreferenceKeys.PLAY_WITH_EXTERNAL_OPEN_DIALOG, c).apply()
                    callbacks.onRefresh()
                }
            ),
            SettingsRowItem.Switch(
                id = "play_with_disabled",
                title = "Show disabled cores in Play with...",
                description = "List cores that handle the format but are disabled for it. Off hides them.",
                checked = prefs.getBoolean(AppPreferenceKeys.PLAY_WITH_SHOW_DISABLED_CORES, true),
                onCheckedChange = { c ->
                    prefs.edit().putBoolean(AppPreferenceKeys.PLAY_WITH_SHOW_DISABLED_CORES, c).apply()
                    callbacks.onRefresh()
                }
            ),
            SettingsRowItem.Switch(
                id = "auto_play_next",
                title = "Auto-play next track when current ends",
                description = "Automatically start the next visible track after natural playback end.",
                checked = prefs.getBoolean(AppPreferenceKeys.AUTO_PLAY_NEXT_TRACK_ON_END, true),
                onCheckedChange = { c ->
                    prefs.edit().putBoolean(AppPreferenceKeys.AUTO_PLAY_NEXT_TRACK_ON_END, c).apply()
                    callbacks.onRefresh()
                }
            ),
            SettingsRowItem.Switch(
                id = "preload_next_remote",
                title = "Preload next cached remote track",
                description = "Downloads the next remote track in advance for cached playback modes.",
                checked = prefs.getBoolean(AppPreferenceKeys.PRELOAD_NEXT_CACHED_REMOTE_TRACK, true),
                onCheckedChange = { c ->
                    prefs.edit().putBoolean(AppPreferenceKeys.PRELOAD_NEXT_CACHED_REMOTE_TRACK, c).apply()
                    callbacks.onRefresh()
                }
            ),
            SettingsRowItem.Switch(
                id = "wrap_playlist",
                title = "Wrap prev/next across playlist",
                description = "When enabled, Previous on first jumps to last and Next on last jumps to first.",
                checked = prefs.getBoolean(AppPreferenceKeys.PLAYLIST_WRAP_NAVIGATION, true),
                onCheckedChange = { c ->
                    prefs.edit().putBoolean(AppPreferenceKeys.PLAYLIST_WRAP_NAVIGATION, c).apply()
                    callbacks.onRefresh()
                }
            ),
            SettingsRowItem.Switch(
                id = "prev_restart",
                title = "Previous track button behavior",
                description = "If more than 3 seconds have elapsed, the Previous track button restarts the current track instead of moving to the previous track.",
                checked = prefs.getBoolean(AppPreferenceKeys.PREVIOUS_RESTART_AFTER_THRESHOLD, true),
                onCheckedChange = { c ->
                    prefs.edit().putBoolean(AppPreferenceKeys.PREVIOUS_RESTART_AFTER_THRESHOLD, c).apply()
                    callbacks.onRefresh()
                }
            ),
            SettingsRowItem.Switch(
                id = "fade_pause_resume",
                title = "Fade on pause/resume",
                description = "Apply a brief volume attenuation when pausing and resuming playback.",
                checked = prefs.getBoolean(AppPreferenceKeys.FADE_PAUSE_RESUME, true),
                onCheckedChange = { c ->
                    prefs.edit().putBoolean(AppPreferenceKeys.FADE_PAUSE_RESUME, c).apply()
                    callbacks.onRefresh()
                }
            ),
            SettingsRowItem.Switch(
                id = "open_from_notif",
                title = "Open player from notification",
                description = "When tapping playback notification, open the full player instead of normal app start destination.",
                checked = prefs.getBoolean(AppPreferenceKeys.OPEN_PLAYER_FROM_NOTIFICATION, false),
                onCheckedChange = { c ->
                    prefs.edit().putBoolean(AppPreferenceKeys.OPEN_PLAYER_FROM_NOTIFICATION, c).apply()
                    callbacks.onRefresh()
                }
            ),
            SettingsRowItem.Switch(
                id = "persist_repeat",
                title = "Persist repeat mode",
                description = "Keep selected repeat mode across app restarts.",
                checked = prefs.getBoolean(AppPreferenceKeys.PERSIST_REPEAT_MODE, true),
                onCheckedChange = { c ->
                    prefs.edit().putBoolean(AppPreferenceKeys.PERSIST_REPEAT_MODE, c).apply()
                    callbacks.onRefresh()
                }
            ),
            SettingsRowItem.Switch(
                id = "keep_screen_on",
                title = "Keep screen on",
                description = "Prevent screen from turning off when the player is expanded.",
                checked = prefs.getBoolean(AppPreferenceKeys.KEEP_SCREEN_ON, false),
                onCheckedChange = { c ->
                    prefs.edit().putBoolean(AppPreferenceKeys.KEEP_SCREEN_ON, c).apply()
                    callbacks.onRefresh()
                }
            ),
            SettingsRowItem.Navigation(
                id = "artwork_corner_radius",
                title = "Artwork corner radius",
                description = "Rounded corner size for the player artwork/scope container.",
                valueText = "${artworkCornerDp}dp",
                showChevron = false,
                onClick = {
                    callbacks.onShowNumberInput(
                        title = "Artwork corner radius",
                        hint = "0 to 48 dp",
                        initialValue = artworkCornerDp.toString(),
                        allowDecimal = false
                    ) { input ->
                        val v = input.trim().toIntOrNull()
                        if (v != null && v in 0..48) {
                            prefs.edit().putInt(AppPreferenceKeys.PLAYER_ARTWORK_CORNER_RADIUS_DP, v).apply()
                            callbacks.onRefresh()
                        }
                    }
                }
            ),
            SettingsRowItem.Navigation(
                id = "canvas_tap_seek",
                title = "Double-tap canvas to seek",
                description = if (tapSeekSec <= 0) "Disabled" else "$tapSeekSec seconds",
                showChevron = false,
                onClick = {
                    val opts = listOf(
                        "0" to "Disabled",
                        "5" to "5 seconds",
                        "10" to "10 seconds (default)",
                        "15" to "15 seconds",
                        "20" to "20 seconds",
                        "30" to "30 seconds",
                        "60" to "60 seconds"
                    )
                    callbacks.onShowSingleChoice(
                        title = "Double-tap canvas to seek",
                        options = opts,
                        selectedKey = tapSeekSec.toString()
                    ) { picked ->
                        prefs.edit().putInt(AppPreferenceKeys.CANVAS_TAP_TO_SEEK_SECONDS, picked.toIntOrNull() ?: 10).apply()
                        callbacks.onRefresh()
                    }
                }
            ),
            SettingsRowItem.Navigation(
                id = "filename_display",
                title = "Show filename",
                description = filenameDesc,
                showChevron = false,
                onClick = {
                    callbacks.onShowSingleChoice(
                        title = "Show filename",
                        options = listOf(
                            FilenameDisplayMode.Always.storageValue to "Always show filename",
                            FilenameDisplayMode.TrackerOnly.storageValue to "Show for tracker/chiptune formats only",
                            FilenameDisplayMode.Never.storageValue to "Never show filename"
                        ),
                        selectedKey = filenameMode.storageValue
                    ) { picked ->
                        prefs.edit().putString(AppPreferenceKeys.FILENAME_DISPLAY_MODE, picked).apply()
                        callbacks.onRefresh()
                    }
                }
            ),
            SettingsRowItem.Switch(
                id = "filename_only_missing_title",
                title = "Show filename only when title missing",
                description = "Only display filename when track has no title metadata.",
                checked = prefs.getBoolean(AppPreferenceKeys.FILENAME_ONLY_WHEN_TITLE_MISSING, false),
                enabled = filenameMode != FilenameDisplayMode.Never,
                onCheckedChange = { c ->
                    prefs.edit().putBoolean(AppPreferenceKeys.FILENAME_ONLY_WHEN_TITLE_MISSING, c).apply()
                    callbacks.onRefresh()
                }
            ),
            SettingsRowItem.Switch(
                id = "show_audio_route",
                title = "Show audio output route",
                description = "Display active output route chip in the player header.",
                checked = prefs.getBoolean(AppPreferenceKeys.PLAYER_SHOW_AUDIO_OUTPUT_CHIP, true),
                onCheckedChange = { c ->
                    prefs.edit().putBoolean(AppPreferenceKeys.PLAYER_SHOW_AUDIO_OUTPUT_CHIP, c).apply()
                    callbacks.onRefresh()
                }
            )
        )
    }

    fun buildHome(
        prefs: CorePreferences,
        callbacks: HostCallbacks
    ): List<SettingsRowItem> {
        val folderLimit = prefs.getInt(AppPreferenceKeys.RECENT_FOLDERS_LIMIT, 3)
        val fileLimit = prefs.getInt(AppPreferenceKeys.RECENT_PLAYED_FILES_LIMIT, 5)
        return listOf(
            SettingsRowItem.SectionHeader("sec_home_recents", "Recents", isFirst = true),
            SettingsRowItem.Navigation(
                id = "recent_folders_limit",
                title = "Recent folders limit",
                description = "$folderLimit folders",
                iconRes = R.drawable.ic_folder,
                showChevron = false,
                onClick = {
                    callbacks.onShowNumberInput(
                        title = "Recent folders limit",
                        hint = "1-50 (default 3)",
                        initialValue = folderLimit.toString(),
                        allowDecimal = false
                    ) { input ->
                        val v = input.trim().toIntOrNull()
                        if (v != null && v in 1..50) {
                            prefs.edit().putInt(AppPreferenceKeys.RECENT_FOLDERS_LIMIT, v).apply()
                            callbacks.onRefresh()
                        }
                    }
                }
            ),
            SettingsRowItem.Navigation(
                id = "recent_files_limit",
                title = "Recent files limit",
                description = "$fileLimit files",
                iconRes = R.drawable.ic_music_note,
                showChevron = false,
                onClick = {
                    callbacks.onShowNumberInput(
                        title = "Recent files limit",
                        hint = "1-50 (default 5)",
                        initialValue = fileLimit.toString(),
                        allowDecimal = false
                    ) { input ->
                        val v = input.trim().toIntOrNull()
                        if (v != null && v in 1..50) {
                            prefs.edit().putInt(AppPreferenceKeys.RECENT_PLAYED_FILES_LIMIT, v).apply()
                            callbacks.onRefresh()
                        }
                    }
                }
            ),
            SettingsRowItem.Switch(
                id = "recents_per_subtune",
                title = "One recents row per subtune",
                description = "List every played subtune of multi-subtune songs as its own row instead of updating the song's row to the last played subtune.",
                checked = prefs.getBoolean(AppPreferenceKeys.RECENTS_PER_SUBTUNE_ROWS, false),
                onCheckedChange = { c ->
                    prefs.edit().putBoolean(AppPreferenceKeys.RECENTS_PER_SUBTUNE_ROWS, c).apply()
                    callbacks.onRefresh()
                }
            ),
            SettingsRowItem.SectionHeader("sec_home_nav", "Navigation"),
            SettingsRowItem.Switch(
                id = "back_twice_exit",
                title = "Press back twice to exit",
                description = "Require pressing back twice quickly on the Home screen to exit the app.",
                checked = prefs.getBoolean(AppPreferenceKeys.PRESS_BACK_TWICE_TO_EXIT, false),
                onCheckedChange = { c ->
                    prefs.edit().putBoolean(AppPreferenceKeys.PRESS_BACK_TWICE_TO_EXIT, c).apply()
                    callbacks.onRefresh()
                }
            )
        )
    }

    fun buildFileBrowser(
        prefs: CorePreferences,
        callbacks: HostCallbacks
    ): List<SettingsRowItem> {
        val sortMode = BrowserNameSortMode.fromStorage(
            prefs.getString(AppPreferenceKeys.BROWSER_NAME_SORT_MODE, null)
        )
        return listOf(
            SettingsRowItem.SectionHeader("sec_browser_behavior", "Browser behavior", isFirst = true),
            SettingsRowItem.Switch(
                id = "remember_location",
                title = "Remember browser location",
                description = "Restore last storage and folder when reopening the library browser.",
                checked = prefs.getBoolean(AppPreferenceKeys.REMEMBER_BROWSER_LOCATION, true),
                onCheckedChange = { c ->
                    val editor = prefs.edit().putBoolean(AppPreferenceKeys.REMEMBER_BROWSER_LOCATION, c)
                    if (!c) {
                        editor
                            .remove(AppPreferenceKeys.BROWSER_LAST_LOCATION_STATE_JSON)
                            .remove(AppPreferenceKeys.BROWSER_LAST_LOCATION_ID)
                            .remove(AppPreferenceKeys.BROWSER_LAST_DIRECTORY_PATH)
                    }
                    editor.apply()
                    callbacks.onRefresh()
                }
            ),
            SettingsRowItem.Switch(
                id = "show_parent_entry",
                title = "Show parent directory entry (..)",
                description = "Show a '..' row at the top of file lists to go one level up.",
                checked = prefs.getBoolean(AppPreferenceKeys.BROWSER_SHOW_PARENT_DIRECTORY_ENTRY, true),
                onCheckedChange = { c ->
                    prefs.edit().putBoolean(AppPreferenceKeys.BROWSER_SHOW_PARENT_DIRECTORY_ENTRY, c).apply()
                    callbacks.onRefresh()
                }
            ),
            SettingsRowItem.Switch(
                id = "show_file_chip_bg",
                title = "Show file icon chip background",
                description = "Draw the same rounded chip background behind file icons as folders.",
                checked = prefs.getBoolean(AppPreferenceKeys.BROWSER_SHOW_FILE_ICON_CHIP_BACKGROUND, true),
                onCheckedChange = { c ->
                    prefs.edit().putBoolean(AppPreferenceKeys.BROWSER_SHOW_FILE_ICON_CHIP_BACKGROUND, c).apply()
                    callbacks.onRefresh()
                }
            ),
            SettingsRowItem.Switch(
                id = "show_local_thumbs",
                title = "Show local music thumbnails",
                description = "Slowly load cached artwork previews for local playable files in folder lists.",
                checked = prefs.getBoolean(
                    AppPreferenceKeys.BROWSER_SHOW_LOCAL_THUMBNAIL_PREVIEWS,
                    AppDefaults.Browser.showLocalThumbnailPreviews
                ),
                onCheckedChange = { c ->
                    prefs.edit().putBoolean(AppPreferenceKeys.BROWSER_SHOW_LOCAL_THUMBNAIL_PREVIEWS, c).apply()
                    callbacks.onRefresh()
                }
            ),
            SettingsRowItem.Switch(
                id = "show_unsupported",
                title = "Show unsupported files",
                description = "Display files that no enabled decoder core can open.",
                checked = prefs.getBoolean(
                    AppPreferenceKeys.BROWSER_SHOW_UNSUPPORTED_FILES,
                    AppDefaults.Browser.showUnsupportedFiles
                ),
                onCheckedChange = { c ->
                    prefs.edit().putBoolean(AppPreferenceKeys.BROWSER_SHOW_UNSUPPORTED_FILES, c).apply()
                    callbacks.onRefresh()
                }
            ),
            SettingsRowItem.Switch(
                id = "show_preview_files",
                title = "Show text and image files",
                description = "Display previewable text/image files in browser lists.",
                checked = prefs.getBoolean(
                    AppPreferenceKeys.BROWSER_SHOW_PREVIEW_FILES,
                    AppDefaults.Browser.showPreviewFiles
                ),
                onCheckedChange = { c ->
                    prefs.edit().putBoolean(AppPreferenceKeys.BROWSER_SHOW_PREVIEW_FILES, c).apply()
                    callbacks.onRefresh()
                }
            ),
            SettingsRowItem.Switch(
                id = "show_hidden",
                title = "Show hidden files and folders",
                description = "Display hidden entries (such as dot-prefixed names).",
                checked = prefs.getBoolean(
                    AppPreferenceKeys.BROWSER_SHOW_HIDDEN_FILES_AND_FOLDERS,
                    AppDefaults.Browser.showHiddenFilesAndFolders
                ),
                onCheckedChange = { c ->
                    prefs.edit().putBoolean(AppPreferenceKeys.BROWSER_SHOW_HIDDEN_FILES_AND_FOLDERS, c).apply()
                    callbacks.onRefresh()
                }
            ),
            SettingsRowItem.Navigation(
                id = "browser_sort_mode",
                title = "File name sort mode",
                description = "Choose how names with numbers are ordered in browser lists and track navigation.",
                valueText = sortMode.label,
                showChevron = false,
                onClick = {
                    callbacks.onShowSingleChoice(
                        title = "File name sort mode",
                        options = listOf(
                            BrowserNameSortMode.Natural.storageValue to BrowserNameSortMode.Natural.label,
                            BrowserNameSortMode.Lexicographic.storageValue to BrowserNameSortMode.Lexicographic.label
                        ),
                        selectedKey = sortMode.storageValue
                    ) { picked ->
                        prefs.edit().putString(AppPreferenceKeys.BROWSER_NAME_SORT_MODE, picked).apply()
                        callbacks.onRefresh()
                    }
                }
            ),
            SettingsRowItem.Switch(
                id = "sort_archives_first",
                title = "Sort ZIP archives before files",
                description = "List ZIP archives after folders but before regular files.",
                checked = prefs.getBoolean(AppPreferenceKeys.BROWSER_SORT_ARCHIVES_BEFORE_FILES, true),
                onCheckedChange = { c ->
                    prefs.edit().putBoolean(AppPreferenceKeys.BROWSER_SORT_ARCHIVES_BEFORE_FILES, c).apply()
                    callbacks.onRefresh()
                }
            ),
            SettingsRowItem.SectionHeader("sec_browser_actions", "Actions"),
            SettingsRowItem.Navigation(
                id = "clear_thumb_cache",
                title = "Clear thumbnail preview cache",
                description = "Delete cached local file browser and library artwork thumbnails.",
                showChevron = false,
                onClick = { callbacks.onClearThumbnailCache() }
            )
        )
    }

    fun buildNetwork(
        callbacks: HostCallbacks
    ): List<SettingsRowItem> = listOf(
        SettingsRowItem.SectionHeader("sec_net_saved", "Saved network sources", isFirst = true),
        SettingsRowItem.Navigation(
            id = "net_clear_sources",
            title = "Clear saved sources",
            description = "Remove all saved network folders, remote sources, and their saved credentials.",
            showChevron = false,
            onClick = { callbacks.onClearSavedNetworkSources() }
        )
    )

    fun buildUrlCache(
        prefs: CorePreferences,
        callbacks: HostCallbacks
    ): List<SettingsRowItem> {
        val fileMaxTracks = prefs.getInt(AppPreferenceKeys.FILE_CACHE_MAX_TRACKS, 100)
        val fileMaxBytes = prefs.getLong(AppPreferenceKeys.FILE_CACHE_MAX_BYTES, 1024L * 1024L * 1024L)
        val streamMaxTracks = prefs.getInt(AppPreferenceKeys.STREAMING_CACHE_MAX_TRACKS, 100)
        val streamMaxBytes = prefs.getLong(AppPreferenceKeys.STREAMING_CACHE_MAX_BYTES, 1024L * 1024L * 1024L)
        val archiveMaxMounts = prefs.getInt(AppPreferenceKeys.ARCHIVE_CACHE_MAX_MOUNTS, 24)
        val archiveMaxBytes = prefs.getLong(AppPreferenceKeys.ARCHIVE_CACHE_MAX_BYTES, 1024L * 1024L * 1024L)
        val archiveMaxAgeDays = prefs.getInt(AppPreferenceKeys.ARCHIVE_CACHE_MAX_AGE_DAYS, 14)

        fun fmtGb(bytes: Long): String = String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))

        return listOf(
            SettingsRowItem.SectionHeader("sec_file_cache", "File cache", isFirst = true),
            SettingsRowItem.Switch(
                id = "file_cache_clear_launch",
                title = "Clear cache on app launch",
                description = "Delete all cached files each time the app starts.",
                checked = prefs.getBoolean(AppPreferenceKeys.FILE_CACHE_CLEAR_ON_LAUNCH, false),
                onCheckedChange = { c ->
                    prefs.edit().putBoolean(AppPreferenceKeys.FILE_CACHE_CLEAR_ON_LAUNCH, c).apply()
                    callbacks.onRefresh()
                }
            ),
            SettingsRowItem.Navigation(
                id = "file_cache_tracks",
                title = "Cache song limit",
                description = "$fileMaxTracks songs",
                showChevron = false,
                onClick = {
                    callbacks.onShowNumberInput("Cache song limit", "Max songs", fileMaxTracks.toString(), false) { input ->
                        val v = input.trim().toIntOrNull()
                        if (v != null && v > 0) {
                            prefs.edit().putInt(AppPreferenceKeys.FILE_CACHE_MAX_TRACKS, v).apply()
                            callbacks.onRefresh()
                        }
                    }
                }
            ),
            SettingsRowItem.Navigation(
                id = "file_cache_size",
                title = "Cache size limit",
                description = fmtGb(fileMaxBytes),
                showChevron = false,
                onClick = {
                    callbacks.onShowNumberInput("Cache size limit", "GB", String.format(Locale.US, "%.2f", fileMaxBytes / (1024.0 * 1024.0 * 1024.0)), true) { input ->
                        val gb = input.trim().toDoubleOrNull()
                        if (gb != null && gb > 0.0) {
                            prefs.edit().putLong(AppPreferenceKeys.FILE_CACHE_MAX_BYTES, (gb * 1024.0 * 1024.0 * 1024.0).toLong()).apply()
                            callbacks.onRefresh()
                        }
                    }
                }
            ),
            SettingsRowItem.Navigation(
                id = "file_cache_mgr",
                title = "Manage cached files",
                description = "Browse cached files, long-press multi-select, delete, and export.",
                showChevron = true,
                onClick = { callbacks.onNavigate(SettingsRoute.CacheManager) }
            ),
            SettingsRowItem.Navigation(
                id = "file_cache_clear_now",
                title = "Clear cache now",
                description = "Delete all currently cached files immediately.",
                iconRes = R.drawable.ic_delete,
                showChevron = false,
                onClick = { callbacks.onClearCacheRequested(streamingOnly = false) }
            ),

            SettingsRowItem.SectionHeader("sec_stream_cache", "URL/Streaming cache"),
            SettingsRowItem.Switch(
                id = "stream_cache_clear_launch",
                title = "Clear cache on app launch",
                description = "Delete streaming cache each time the app starts.",
                checked = prefs.getBoolean(AppPreferenceKeys.STREAMING_CACHE_CLEAR_ON_LAUNCH, false),
                onCheckedChange = { c ->
                    prefs.edit().putBoolean(AppPreferenceKeys.STREAMING_CACHE_CLEAR_ON_LAUNCH, c).apply()
                    callbacks.onRefresh()
                }
            ),
            SettingsRowItem.Navigation(
                id = "stream_cache_tracks",
                title = "Cache song limit",
                description = "$streamMaxTracks songs",
                showChevron = false,
                onClick = {
                    callbacks.onShowNumberInput("Cache song limit", "Max songs", streamMaxTracks.toString(), false) { input ->
                        val v = input.trim().toIntOrNull()
                        if (v != null && v > 0) {
                            prefs.edit().putInt(AppPreferenceKeys.STREAMING_CACHE_MAX_TRACKS, v).apply()
                            callbacks.onRefresh()
                        }
                    }
                }
            ),
            SettingsRowItem.Navigation(
                id = "stream_cache_size",
                title = "Cache size limit",
                description = fmtGb(streamMaxBytes),
                showChevron = false,
                onClick = {
                    callbacks.onShowNumberInput("Cache size limit", "GB", String.format(Locale.US, "%.2f", streamMaxBytes / (1024.0 * 1024.0 * 1024.0)), true) { input ->
                        val gb = input.trim().toDoubleOrNull()
                        if (gb != null && gb > 0.0) {
                            prefs.edit().putLong(AppPreferenceKeys.STREAMING_CACHE_MAX_BYTES, (gb * 1024.0 * 1024.0 * 1024.0).toLong()).apply()
                            callbacks.onRefresh()
                        }
                    }
                }
            ),
            SettingsRowItem.Navigation(
                id = "stream_cache_mgr",
                title = "Manage cached files",
                description = "Browse cached streaming files, long-press multi-select, delete, and export.",
                showChevron = true,
                onClick = { callbacks.onNavigate(SettingsRoute.StreamingCacheManager) }
            ),
            SettingsRowItem.Navigation(
                id = "stream_cache_clear_now",
                title = "Clear cache now",
                description = "Delete all currently cached streaming files immediately.",
                iconRes = R.drawable.ic_delete,
                showChevron = false,
                onClick = { callbacks.onClearCacheRequested(streamingOnly = true) }
            ),

            SettingsRowItem.SectionHeader("sec_archive_cache", "Archive cache"),
            SettingsRowItem.Switch(
                id = "archive_cache_clear_launch",
                title = "Clear archive cache on app launch",
                description = "Delete mounted ZIP extraction folders each time the app starts.",
                checked = prefs.getBoolean(AppPreferenceKeys.ARCHIVE_CACHE_CLEAR_ON_LAUNCH, false),
                onCheckedChange = { c ->
                    prefs.edit().putBoolean(AppPreferenceKeys.ARCHIVE_CACHE_CLEAR_ON_LAUNCH, c).apply()
                    callbacks.onRefresh()
                }
            ),
            SettingsRowItem.Navigation(
                id = "archive_cache_mounts",
                title = "Archive mount limit",
                description = "$archiveMaxMounts mounted archives",
                showChevron = false,
                onClick = {
                    callbacks.onShowNumberInput("Archive mount limit", "Max mounted archives", archiveMaxMounts.toString(), false) { input ->
                        val v = input.trim().toIntOrNull()
                        if (v != null && v > 0) {
                            prefs.edit().putInt(AppPreferenceKeys.ARCHIVE_CACHE_MAX_MOUNTS, v).apply()
                            callbacks.onRefresh()
                        }
                    }
                }
            ),
            SettingsRowItem.Navigation(
                id = "archive_cache_size",
                title = "Archive cache size limit",
                description = fmtGb(archiveMaxBytes),
                showChevron = false,
                onClick = {
                    callbacks.onShowNumberInput("Archive cache size limit", "GB", String.format(Locale.US, "%.2f", archiveMaxBytes / (1024.0 * 1024.0 * 1024.0)), true) { input ->
                        val gb = input.trim().toDoubleOrNull()
                        if (gb != null && gb > 0.0) {
                            prefs.edit().putLong(AppPreferenceKeys.ARCHIVE_CACHE_MAX_BYTES, (gb * 1024.0 * 1024.0 * 1024.0).toLong()).apply()
                            callbacks.onRefresh()
                        }
                    }
                }
            ),
            SettingsRowItem.Navigation(
                id = "archive_cache_age",
                title = "Archive max age",
                description = "$archiveMaxAgeDays days",
                showChevron = false,
                onClick = {
                    callbacks.onShowNumberInput("Archive max age", "Max age (days)", archiveMaxAgeDays.toString(), false) { input ->
                        val v = input.trim().toIntOrNull()
                        if (v != null && v > 0) {
                            prefs.edit().putInt(AppPreferenceKeys.ARCHIVE_CACHE_MAX_AGE_DAYS, v).apply()
                            callbacks.onRefresh()
                        }
                    }
                }
            ),
            SettingsRowItem.Navigation(
                id = "archive_cache_clear_now",
                title = "Clear archive cache now",
                description = "Delete mounted ZIP extraction folders immediately.",
                iconRes = R.drawable.ic_delete,
                showChevron = false,
                onClick = { callbacks.onClearArchiveCacheRequested() }
            )
        )
    }

    fun buildCacheManager(
        streamingOnly: Boolean,
        callbacks: HostCallbacks
    ): List<SettingsRowItem> = listOf(
        SettingsRowItem.SectionHeader(
            id = "sec_cache_mgr",
            title = if (streamingOnly) "URL/Streaming cache" else "File cache",
            isFirst = true
        ),
        SettingsRowItem.Navigation(
            id = "cache_mgr_clear",
            title = "Clear cache now",
            description = if (streamingOnly) {
                "Delete all currently cached streaming files immediately."
            } else {
                "Delete all currently cached files immediately."
            },
            iconRes = R.drawable.ic_delete,
            showChevron = false,
            onClick = { callbacks.onClearCacheRequested(streamingOnly) }
        )
    )

    fun buildMisc(
        callbacks: HostCallbacks
    ): List<SettingsRowItem> = listOf(
        SettingsRowItem.SectionHeader("sec_misc_utils", "Utilities", isFirst = true),
        SettingsRowItem.Navigation(
            id = "misc_clear_recents",
            title = "Clear home recents",
            description = "Remove recent folders and recently played shortcuts from the Home screen.",
            iconRes = R.drawable.ic_delete_forever,
            showChevron = false,
            onClick = { callbacks.onClearHomeRecents() }
        )
    )

    fun buildUi(
        prefs: CorePreferences,
        callbacks: HostCallbacks
    ): List<SettingsRowItem> {
        val themeMode = ThemeMode.fromStorage(prefs.getString(AppPreferenceKeys.THEME_MODE, null))
        val useMonet = prefs.getBoolean(AppPreferenceKeys.THEME_USE_MONET, true)
        val monetAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

        val rows = mutableListOf<SettingsRowItem>()
        rows += SettingsRowItem.SectionHeader("sec_ui_general", "General", isFirst = true)
        rows += SettingsRowItem.Navigation(
            id = "ui_theme_mode",
            title = "App theme",
            description = "Choose Auto, Light, or Dark theme behavior.",
            valueText = themeMode.label,
            showChevron = false,
            onClick = {
                callbacks.onShowSingleChoice(
                    title = "App theme",
                    options = listOf(
                        ThemeMode.Auto.storageValue to "Auto",
                        ThemeMode.Light.storageValue to "Light",
                        ThemeMode.Dark.storageValue to "Dark"
                    ),
                    selectedKey = themeMode.storageValue
                ) { picked ->
                    if (picked != themeMode.storageValue) {
                        prefs.edit().putString(AppPreferenceKeys.THEME_MODE, picked).apply()
                        callbacks.onThemeChanged()
                    }
                }
            }
        )
        if (monetAvailable) {
            rows += SettingsRowItem.Switch(
                id = "ui_use_monet",
                title = "Use Monet colors",
                description = "Use Android wallpaper-based dynamic colors instead of SiliconPlayer's custom palette.",
                checked = useMonet,
                onCheckedChange = { c ->
                    prefs.edit().putBoolean(AppPreferenceKeys.THEME_USE_MONET, c).apply()
                    callbacks.onThemeChanged()
                }
            )
        }
        return rows
    }

    fun buildSettingsManagement(
        callbacks: HostCallbacks
    ): List<SettingsRowItem> = listOf(
        SettingsRowItem.SectionHeader("sec_settings_mgmt", "Settings management", isFirst = true),
        SettingsRowItem.Navigation(
            id = "mgmt_export_import",
            title = "Export and import settings",
            description = "Save parts of your configuration to a .spxs file, share it, or import one.",
            showChevron = false,
            onClick = { callbacks.onExportSettings() }
        ),
        SettingsRowItem.Navigation(
            id = "mgmt_clear_all",
            title = "Clear all app settings",
            description = "Reset app settings to their out-of-box defaults. Core settings are kept.",
            showChevron = false,
            isDestructive = true,
            onClick = { callbacks.onResetSettings() }
        )
    )

    fun buildAbout(
        context: Context,
        prefs: CorePreferences,
        expandedGroups: Set<String>,
        onToggleGroup: (String) -> Unit,
        callbacks: HostCallbacks
    ): List<SettingsRowItem> {
        val abi = when (val primary = Build.SUPPORTED_ABIS.firstOrNull()?.lowercase()) {
            "arm64-v8a" -> "arm64"
            "armeabi-v7a" -> "armv7a"
            "armeabi" -> "arm"
            null -> "unknown"
            else -> primary.replace("-", "")
        }
        val versionLabel = "v${BuildConfig.VERSION_NAME} · Android"
        val buildLabel = listOf(abi, BuildConfig.GIT_SHA).filter { it.isNotBlank() }.joinToString(" · ")
        val useMonet = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            prefs.getBoolean(AppPreferenceKeys.THEME_USE_MONET, true)

        fun mapEntries(list: List<AboutEntity>): List<SettingsRowItem.AboutEntryRow> = list.map { entity ->
            val ver = AboutCatalog.resolveVersion(entity.id)
            val sub = listOf(entity.license, ver).filterNotNull().filter { it.isNotBlank() }.joinToString(" · ")
            SettingsRowItem.AboutEntryRow(entity.id, entity.name, sub)
        }

        val allEntities = (AboutCatalog.cores + AboutCatalog.libraries + AboutCatalog.rustCrates)
            .associateBy { it.id }

        return listOf(
            SettingsRowItem.AboutHero(
                id = "about_hero",
                versionLabel = versionLabel,
                buildLabel = buildLabel,
                summary = "Open-source, multi-format chiptune, tracker and modern music player.",
                useMonet = useMonet,
                onGithubClick = { callbacks.onOpenUrl("https://github.com/SiliconPlayer/SiliconPlayer") },
                onLicenseClick = { callbacks.onShowAppLicense() }
            ),
            SettingsRowItem.SectionHeader(
                id = "sec_about_oss",
                title = "Open-source components",
                tintedPrimary = true
            ),
            SettingsRowItem.AboutSection(
                id = "about_cores",
                title = "Audio cores",
                countLabel = "${AboutCatalog.cores.size} cores",
                iconRes = R.drawable.ic_graphic_eq,
                entries = mapEntries(AboutCatalog.cores),
                expanded = "about_cores" in expandedGroups,
                onToggleExpand = { onToggleGroup("about_cores") },
                onEntryClick = { id -> allEntities[id]?.let { callbacks.onShowAboutEntity(it) } }
            ),
            SettingsRowItem.AboutSection(
                id = "about_libraries",
                title = "Libraries",
                countLabel = "${AboutCatalog.libraries.size} libraries",
                iconRes = R.drawable.ic_link,
                entries = mapEntries(AboutCatalog.libraries),
                expanded = "about_libraries" in expandedGroups,
                onToggleExpand = { onToggleGroup("about_libraries") },
                onEntryClick = { id -> allEntities[id]?.let { callbacks.onShowAboutEntity(it) } }
            ),
            SettingsRowItem.AboutSection(
                id = "about_rust_crates",
                title = "Rust crates",
                countLabel = "${AboutCatalog.rustCrates.size} components",
                iconRes = R.drawable.ic_view_in_ar,
                entries = mapEntries(AboutCatalog.rustCrates),
                expanded = "about_rust_crates" in expandedGroups,
                onToggleExpand = { onToggleGroup("about_rust_crates") },
                onEntryClick = { id -> allEntities[id]?.let { callbacks.onShowAboutEntity(it) } }
            )
        )
    }
}
