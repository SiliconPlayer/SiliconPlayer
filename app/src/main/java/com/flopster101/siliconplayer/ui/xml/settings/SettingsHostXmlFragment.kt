package com.flopster101.siliconplayer.ui.xml.settings

import android.Manifest
import android.animation.Animator
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.content.res.ColorStateList
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.os.BundleCompat
import androidx.core.view.doOnPreDraw
import androidx.core.view.isVisible
import androidx.core.view.updatePaddingRelative
import androidx.core.widget.ImageViewCompat
import androidx.interpolator.view.animation.FastOutLinearInInterpolator
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import androidx.interpolator.view.animation.LinearOutSlowInInterpolator
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.SimpleItemAnimator
import com.flopster101.siliconplayer.ui.xml.common.SiliconTypeface
import com.flopster101.siliconplayer.AboutCatalog
import com.flopster101.siliconplayer.AboutEntity
import com.flopster101.siliconplayer.AppPreferenceKeys
import com.flopster101.siliconplayer.BitPerfectCoordinator
import com.flopster101.siliconplayer.BitPerfectDriverMethod
import com.flopster101.siliconplayer.usb.UacDriverCoordinator
import com.flopster101.siliconplayer.DomainStoreDirs
import com.flopster101.siliconplayer.clearHomeEntries
import com.flopster101.siliconplayer.DecoderNames
import com.flopster101.siliconplayer.DecoderPlatform
import com.flopster101.siliconplayer.FluidSynthConfig
import com.flopster101.siliconplayer.NativeBridge
import com.flopster101.siliconplayer.PLAYBACK_CAP_ASYNC_DIRECT_SEEK
import com.flopster101.siliconplayer.PLAYBACK_CAP_LIVE_REPEAT_MODE
import com.flopster101.siliconplayer.PLAYBACK_CAP_RELIABLE_DURATION
import com.flopster101.siliconplayer.PLAYBACK_CAP_SEEK
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.ui.xml.common.XmlAnimationScale
import com.flopster101.siliconplayer.ui.xml.common.XmlAnimationScaleFragment
import com.flopster101.siliconplayer.REPEAT_CAP_TRACK
import com.flopster101.siliconplayer.SETTINGS_PAGE_MAX_WIDTH
import com.flopster101.siliconplayer.SETTINGS_TWO_PANE_MIN_WIDTH
import com.flopster101.siliconplayer.SettingsRoute
import com.flopster101.siliconplayer.TIMELINE_MODE_CONTINUOUS_LINEAR
import com.flopster101.siliconplayer.buildCoreCapabilitySections
import com.flopster101.siliconplayer.databinding.FragmentSettingsListBinding
import com.flopster101.siliconplayer.isDecoderSupportedOnPlatform
import com.flopster101.siliconplayer.library.LibraryContract
import com.flopster101.siliconplayer.library.LibraryRepository
import com.flopster101.siliconplayer.library.LibraryScanRoot
import com.flopster101.siliconplayer.library.SCANNER_CONVENTIONAL_EXTENSIONS
import com.flopster101.siliconplayer.platform.CorePreferences
import com.flopster101.siliconplayer.platform.corePreferences
import com.flopster101.siliconplayer.playback.PlatformDolbyPlayer
import com.flopster101.siliconplayer.savePluginConfiguration
import com.flopster101.siliconplayer.settingsRouteOrder
import com.flopster101.siliconplayer.settingsSecondaryTitle
import com.flopster101.siliconplayer.ui.xml.dialogs.AboutEntityXmlDialog
import com.flopster101.siliconplayer.ui.xml.dialogs.DirectoryTreeXmlSheet
import com.flopster101.siliconplayer.ui.xml.dialogs.FilePickerChoiceXmlSheet
import com.flopster101.siliconplayer.ui.xml.dialogs.FloatingDownloadProgressHandle
import com.flopster101.siliconplayer.ui.xml.dialogs.FloatingSingleChoiceOption
import com.flopster101.siliconplayer.ui.xml.dialogs.StorageFilePickerXmlSheet
import com.flopster101.siliconplayer.ui.xml.dialogs.showFloatingConfirmDialog
import com.flopster101.siliconplayer.ui.xml.dialogs.showFloatingDownloadProgressDialog
import com.flopster101.siliconplayer.ui.xml.dialogs.showFloatingSearchableMultiSelectDialog
import com.flopster101.siliconplayer.ui.xml.dialogs.showFloatingSingleChoiceDialog
import com.flopster101.siliconplayer.ui.xml.dialogs.showSteppedIntSliderDialog
import com.flopster101.siliconplayer.downloads.formatByteSize
import com.flopster101.siliconplayer.ui.visualization.gl.ProjectMPack
import com.flopster101.siliconplayer.ui.visualization.gl.ProjectMPresetDownloader
import com.flopster101.siliconplayer.ui.visualization.gl.SiliconVisNativeBridge
import com.flopster101.siliconplayer.ui.visualization.gl.ProjectMPresetSets
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.flopster101.siliconplayer.PlaylistMetadataRefresher
import com.flopster101.siliconplayer.queryRealPathFromUri
import com.flopster101.siliconplayer.soundfont.SoundFontDetails
import com.flopster101.siliconplayer.soundfont.SoundFontEntry
import com.flopster101.siliconplayer.soundfont.SoundFontStore
import com.flopster101.siliconplayer.soundfont.readSoundFontDetails
import java.io.File
import java.util.Collections
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal fun settingsTransitionOffsets(direction: Int, width: Float, rtl: Boolean): Pair<Float, Float> {
    val forward = direction > 0
    val flow = if (rtl) -1f else 1f
    val motion = if (forward) flow else -flow
    val enterOffset = motion * width * if (forward) 1f else 0.25f
    val exitOffset = -motion * width * 0.25f
    return enterOffset to exitOffset
}

class SettingsHostXmlFragment : XmlAnimationScaleFragment() {

    interface HostBridge {
        fun onExitSettings() {}
        fun onOpenAudioEffects() {}
        fun onClearCacheRequested(streamingOnly: Boolean)
        fun onClearArchiveCacheRequested()
        fun onHomeRecentsCleared()
        fun onPlaylistPackageImported()
        fun onRefreshPlaylistMetadata(localOnly: Boolean)
    }

    private data class RouteEntry(
        val route: SettingsRoute,
        val selectedCoreName: String? = null,
        var firstVisiblePosition: Int = 0,
        var firstVisibleOffset: Int = 0,
        var appBarCollapsed: Boolean = false
    )

    private data class OutgoingRoute(
        val rows: List<SettingsRowItem>,
        val firstVisiblePosition: Int,
        val firstVisibleOffset: Int
    )

    private var _binding: FragmentSettingsListBinding? = null
    private val binding get() = _binding!!

    private val backStack = ArrayDeque<RouteEntry>().apply {
        addLast(RouteEntry(SettingsRoute.Root))
    }

    private lateinit var adapter: SettingsListAdapter
    private lateinit var transitionAdapter: SettingsListAdapter
    private lateinit var itemTouchHelper: ItemTouchHelper
    private var displayingLanding = true
    private var routeTransitionGeneration = 0L
    private var routeAnimator: AnimatorSet? = null
    private var appBarVerticalOffset = 0
    private var outgoingRouteForTransition: OutgoingRoute? = null
    private var expandedToolbarHeight: Int = 0
    private var expandedToolbarScrollFlags: Int = 0
    private var singlePaneMaxWidth: Int = 0
    private var singlePaneListPadding: Int = 0
    private var bottomInsetPx: Int = 0
    private var pluginPriorityEditMode: Boolean = false
    private var pluginPriorityDragChanged = false
    private val orderedPluginNames = mutableListOf<String>()
    private val expandedAboutGroups = mutableSetOf<String>()
    private var libraryState = SettingsRoutesBuilder.LibraryState()
    private var projectMState = VisualizationSettingsXmlBuilder.ProjectMUiState()
    private var projectMDownloadJob: Job? = null
    private var projectMProgressHandle: FloatingDownloadProgressHandle? = null
    private var projectMPromptShownForVisit: Boolean = false
    private var soundFontEntries: List<SoundFontEntry> = emptyList()
    private var soundFontDetails: Map<String, SoundFontDetails?> = emptyMap()
    private var soundFontEntriesJob: Job? = null
    private var soundFontDetailsJob: Job? = null
    private var soundFontDownloadController: SoundFontDownloadXmlController? = null
    private val soundFontIoMutex = Mutex()
    var hostBridge: HostBridge? = null
    private val fileActions = SettingsFilesXmlActions(
        fragment = this,
        onSettingsChanged = { activity?.recreate() },
        onPlaylistImported = { hostBridge?.onPlaylistPackageImported() }
    )

    private val recordAudioPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            runCatching {
                PlatformDolbyPlayer.setVisSourceStorageValue(PlatformDolbyPlayer.VIS_SOURCE_SYSTEM)
                PlatformDolbyPlayer.refreshShadowMute()
            }
        } else {
            runCatching {
                PlatformDolbyPlayer.setVisSourceStorageValue(PlatformDolbyPlayer.VIS_SOURCE_SHADOW)
                PlatformDolbyPlayer.refreshShadowMute()
            }
        }
        renderCurrentRoute(restoreScroll = false, animateDirection = 0)
    }

    private val soundFontDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        val ctx = context ?: return@registerForActivityResult
        viewLifecycleOwner.lifecycleScope.launch {
            val path = withContext(Dispatchers.IO) {
                runCatching { queryRealPathFromUri(ctx, uri) }.getOrNull()
            }
            if (!isAdded) return@launch
            if (path != null) {
                addSoundFontPath(path)
            } else {
                Toast.makeText(
                    requireContext(),
                    "That location has no file path. Use the built-in picker.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private val prefs: CorePreferences by lazy {
        requireContext().applicationContext.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val libraryCallbacks = object : SettingsRoutesBuilder.LibraryCallbacks {
        override fun onSetSourceEnabled(sourceId: String, enabled: Boolean) {
            val ctx = context ?: return
            viewLifecycleOwner.lifecycleScope.launch {
                withContext(Dispatchers.IO) {
                    LibraryRepository.setSourceEnabled(ctx, sourceId, enabled)
                }
                refreshLibraryState()
            }
        }

        override fun onSetDeduplicateSources(enabled: Boolean) {
            val ctx = context ?: return
            libraryState = libraryState.copy(deduplicateSources = enabled)
            renderCurrentRoute(restoreScroll = false, animateDirection = 0)
            viewLifecycleOwner.lifecycleScope.launch {
                withContext(Dispatchers.IO) {
                    LibraryRepository.setDeduplicateSources(ctx, enabled)
                }
                refreshLibraryState()
            }
        }

        override fun onAddScanRoot(path: String) {
            val ctx = context ?: return
            val existing = libraryState.scanRoots
            if (existing.any { it.path == path }) return
            val updated = existing + LibraryScanRoot(path = path, enabled = true)
            libraryState = libraryState.copy(scanRoots = updated)
            renderCurrentRoute(restoreScroll = false, animateDirection = 0)
            viewLifecycleOwner.lifecycleScope.launch {
                withContext(Dispatchers.IO) {
                    LibraryRepository.setScanRoots(ctx, updated)
                    if (!LibraryRepository.sourceEnabled(ctx, LibraryContract.SOURCE_SCANNER)) {
                        LibraryRepository.setSourceEnabled(ctx, LibraryContract.SOURCE_SCANNER, true)
                    }
                }
                refreshLibraryState()
            }
        }

        override fun onToggleScanRoot(path: String) {
            val updated = libraryState.scanRoots.map { root ->
                if (root.path == path) root.copy(enabled = !root.enabled) else root
            }
            updateScanRoots(updated)
        }

        override fun onRemoveScanRoot(path: String) {
            updateScanRoots(libraryState.scanRoots.filterNot { it.path == path })
        }

        private fun updateScanRoots(updated: List<LibraryScanRoot>) {
            val ctx = context ?: return
            libraryState = libraryState.copy(scanRoots = updated)
            renderCurrentRoute(restoreScroll = false, animateDirection = 0)
            viewLifecycleOwner.lifecycleScope.launch {
                LibraryRepository.setScanRoots(ctx, updated)
                refreshLibraryState()
            }
        }

        override fun onSetAutoScanEnabled(enabled: Boolean) {
            val ctx = context ?: return
            libraryState = libraryState.copy(autoScanEnabled = enabled)
            renderCurrentRoute(restoreScroll = false, animateDirection = 0)
            viewLifecycleOwner.lifecycleScope.launch {
                withContext(Dispatchers.IO) {
                    LibraryRepository.setAutoScanEnabled(ctx, enabled)
                }
                refreshLibraryState()
            }
        }

        override fun onEditScannerExtensions() {
            val allExtensions = buildSet {
                addAll(SCANNER_CONVENTIONAL_EXTENSIONS)
                addAll(libraryState.scannerExtensions)
                runCatching {
                    NativeBridge.getRegisteredDecoderNames().forEach { core ->
                        addAll(NativeBridge.getDecoderSupportedExtensions(core).map { it.lowercase(Locale.US) })
                    }
                }
            }.sorted()
            showFloatingSearchableMultiSelectDialog(
                context = requireContext(),
                title = "File types",
                searchPlaceholder = "Search file types...",
                options = allExtensions.map { it to it.uppercase(Locale.ROOT) },
                selectedValues = libraryState.scannerExtensions.map { it.lowercase(Locale.US) }.toSet()
            ) { nextSelected ->
                val ctx = context ?: return@showFloatingSearchableMultiSelectDialog
                libraryState = libraryState.copy(scannerExtensions = nextSelected)
                renderCurrentRoute(restoreScroll = false, animateDirection = 0)
                viewLifecycleOwner.lifecycleScope.launch {
                    withContext(Dispatchers.IO) {
                        LibraryRepository.setScannerExtensions(ctx, nextSelected)
                    }
                    refreshLibraryState()
                }
            }
        }
    }

    private val pluginDetailCallbacks = object : PluginSettingsXmlBuilder.DetailCallbacks {
        override fun onNavigate(route: SettingsRoute) = navigateTo(route)

        override fun onShowSingleChoice(
            title: String,
            options: List<Pair<String, String>>,
            selectedKey: String,
            onSelected: (String) -> Unit
        ) = routeCallbacks.onShowSingleChoice(title, options, selectedKey, onSelected)

        override fun onShowIntSlider(
            title: String,
            valueRange: IntRange,
            step: Int,
            currentValue: Int,
            formatValue: (Int) -> String,
            onConfirm: (Int) -> Unit
        ) {
            showSteppedIntSliderDialog(
                context = requireContext(),
                title = title,
                valueRange = valueRange,
                step = step,
                currentValue = currentValue,
                formatValue = formatValue,
                onConfirm = onConfirm
            )
        }

        override fun onShowSwitchSlider(
            title: String,
            switchLabel: String,
            switchChecked: Boolean,
            currentValue: Int,
            valueRange: IntRange,
            formatValueLabel: (Boolean, Int) -> String,
            onConfirm: (Boolean, Int) -> Unit
        ) {
            com.flopster101.siliconplayer.ui.xml.dialogs.showSwitchSliderDialog(
                context = requireContext(),
                title = title,
                switchLabel = switchLabel,
                switchChecked = switchChecked,
                currentValue = currentValue,
                valueRange = valueRange,
                formatValueLabel = formatValueLabel,
                onConfirm = onConfirm
            )
        }

        override fun onShowPriorityPicker(pluginName: String, currentPriority: Int, maxPriority: Int) {
            showSteppedIntSliderDialog(
                context = requireContext(),
                title = "Set core priority",
                description = "Priorities are order indexes: 0 is first. Values stay sequential to match the core list.",
                valueRange = 0..maxPriority,
                step = 1,
                currentValue = currentPriority,
                formatValue = { "Priority: $it" },
                showNudgeButtons = false,
                minLabel = "0 (Highest)",
                maxLabel = "$maxPriority (Lowest)"
            ) { target ->
                if (orderedPluginNames.isEmpty()) loadOrderedPluginNames()
                val currentIndex = orderedPluginNames.indexOf(pluginName)
                if (currentIndex >= 0 && currentIndex != target) {
                    orderedPluginNames.removeAt(currentIndex)
                    orderedPluginNames.add(target.coerceAtMost(orderedPluginNames.size), pluginName)
                    persistPluginPriorityOrder()
                    renderCurrentRoute(restoreScroll = false, animateDirection = 0)
                }
            }
        }

        override fun onShowExtensionsSelector(pluginName: String) {
            val supported = runCatching { NativeBridge.getDecoderSupportedExtensions(pluginName) }
                .getOrDefault(emptyArray())
            val enabled = runCatching { NativeBridge.getDecoderEnabledExtensions(pluginName) }
                .getOrDefault(emptyArray())
                .toSet()
            showFloatingSearchableMultiSelectDialog(
                context = requireContext(),
                title = "Select extensions",
                searchPlaceholder = "Search extensions...",
                options = supported.map { it to it.uppercase(Locale.ROOT) },
                selectedValues = enabled
            ) { newEnabled ->
                if (newEnabled != enabled) {
                    runCatching {
                        NativeBridge.setDecoderEnabledExtensions(pluginName, newEnabled.toTypedArray())
                        savePluginConfiguration(prefs, pluginName)
                    }
                    renderCurrentRoute(restoreScroll = false, animateDirection = 0)
                }
            }
        }

        override fun onShowCoreCapabilities(pluginName: String) {
            showCoreCapabilitiesDialog(pluginName)
        }

        override fun onShowAboutEntity(entity: AboutEntity) {
            routeCallbacks.onShowAboutEntity(entity)
        }

        override fun onShowInfoDialog(title: String, message: String) {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("OK", null)
                .show()
        }

        override fun onRequestPluginReset(pluginName: String) {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("Reset $pluginName settings?")
                .setMessage("Reset this core's settings to their defaults.")
                .setPositiveButton("Reset") { _, _ ->
                    runCatching { NativeBridge.setDecoderEnabled(pluginName, true) }
                    runCatching {
                        NativeBridge.setDecoderEnabledExtensions(
                            pluginName,
                            NativeBridge.getDecoderSupportedExtensions(pluginName)
                        )
                        savePluginConfiguration(prefs, pluginName)
                    }
                    runCatching { NativeBridge.setCoreOutputSampleRate(pluginName, 0) }
                    routeCallbacks.onShowMessage("$pluginName settings reset")
                    renderCurrentRoute(restoreScroll = false, animateDirection = 0)
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        override fun onRequestRecordAudioPermission() {
            recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }

        override fun onChanged() {
            renderCurrentRoute(restoreScroll = false, animateDirection = 0)
        }
    }

    private val soundFontCallbacks = object : SoundFontXmlBuilder.Callbacks {
        override fun onAddRequested() = showSoundFontPickerChoice()

        override fun onDownloadRequested() = showSoundFontDownloadPrompt()

        override fun onClearRequested() = showSoundFontClearPrompt()

        override fun onGainPreview(entry: SoundFontEntry, value: Int) {
            soundFontEntries = soundFontEntries.map {
                if (it.file == entry.file) it.copy(gainPercent = value) else it
            }
        }

        override fun onGainCommit(entry: SoundFontEntry, value: Int) {
            commitSoundFontGain(entry.file, value)
        }

        override fun onUse(entry: SoundFontEntry) {
            mutateSoundFonts { SoundFontStore.moveToFront(prefs, entry.file) }
        }

        override fun onToggle(entry: SoundFontEntry, enabled: Boolean) {
            mutateSoundFonts {
                SoundFontStore.update(prefs, entry.file) { it.copy(enabled = enabled) }
            }
        }

        override fun onRemove(entry: SoundFontEntry) {
            mutateSoundFonts { SoundFontStore.remove(prefs, entry.file) }
        }
    }

    private val routeCallbacks = object : SettingsRoutesBuilder.HostCallbacks {
        override fun onNavigate(route: SettingsRoute) = navigateTo(route)

        override fun onThemeChanged() {
            activity?.recreate()
        }

        override fun onUsbAudioRoutingChanged(enabled: Boolean, method: BitPerfectDriverMethod) {
            val context = requireContext()
            val useDirectUac = enabled && method == BitPerfectDriverMethod.DirectUac
            viewLifecycleOwner.lifecycleScope.launch {
                val device = if (useDirectUac) UacDriverCoordinator.findUsbAudioDevice(context) else null
                if (device != null && !UacDriverCoordinator.requestPermission(context, device)) {
                    onRefresh()
                    onShowMessage("USB permission not granted")
                    return@launch
                }

                val releasedDirectUac = !useDirectUac && UacDriverCoordinator.isOpen.value
                withContext(Dispatchers.IO) {
                    if (releasedDirectUac) UacDriverCoordinator.close()
                    if (useDirectUac) BitPerfectCoordinator.clearBitPerfectMixer(context)
                    prefs.edit()
                        .putBoolean(AppPreferenceKeys.BIT_PERFECT_USB_AUDIO, enabled)
                        .putString(AppPreferenceKeys.BIT_PERFECT_DRIVER_METHOD, method.storageValue)
                        .apply()
                }
                onPlaybackServiceSettingsChanged()
                onRefresh()
                if (releasedDirectUac && !enabled) {
                    showFloatingConfirmDialog(
                        context = context,
                        title = "Device reconnect notice",
                        message = "You may need to reconnect the USB DAC to restore Android's standard audio routing.",
                        confirmText = "Got it",
                        dismissText = null,
                        onConfirm = {}
                    )
                }
            }
        }

        override fun onOpenAudioEffects() {
            hostBridge?.onOpenAudioEffects()
        }

        override fun onClearSavedAudioParameters() {
            val items = arrayOf("Clear all", "Clear core volumes", "Clear song volumes")
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("Clear saved parameters")
                .setItems(items) { _, which ->
                    when (which) {
                        0 -> {
                            prefs.edit()
                                .remove(AppPreferenceKeys.AUDIO_MASTER_VOLUME_DB)
                                .remove(AppPreferenceKeys.AUDIO_PLUGIN_VOLUME_DB)
                                .apply()
                            onShowMessage("Cleared all saved audio parameters")
                        }
                        1 -> {
                            prefs.edit().remove(AppPreferenceKeys.AUDIO_PLUGIN_VOLUME_DB).apply()
                            onShowMessage("Cleared core volumes")
                        }
                        2 -> onShowMessage("Cleared song volumes")
                    }
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        override fun onClearCacheRequested(streamingOnly: Boolean) {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(if (streamingOnly) "Clear streaming cache now?" else "Clear cached files now?")
                .setMessage(
                    if (streamingOnly) {
                        "This will remove all cached streaming files, except the currently active one if it is being played."
                    } else {
                        "This will remove all cached files, except the currently active one if it is being played."
                    }
                )
                .setPositiveButton("Clear cache") { _, _ ->
                    hostBridge?.onClearCacheRequested(streamingOnly)
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        override fun onClearArchiveCacheRequested() {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("Clear archive cache now?")
                .setMessage("This removes extracted archive mounts in app cache.")
                .setPositiveButton("Clear archive cache") { _, _ ->
                    hostBridge?.onClearArchiveCacheRequested()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        override fun onClearHomeRecents() {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("Clear home recents?")
                .setMessage("Remove recent folders and recently played shortcuts from the Home screen.")
                .setPositiveButton("Clear") { _, _ ->
                    val configDir = DomainStoreDirs.configDir ?: requireContext().filesDir
                    viewLifecycleOwner.lifecycleScope.launch {
                        withContext(Dispatchers.IO) {
                            clearHomeEntries(
                                configDir,
                                prefs,
                                AppPreferenceKeys.RECENT_FOLDERS,
                                AppPreferenceKeys.RECENT_PLAYED_FILES
                            )
                        }
                        hostBridge?.onHomeRecentsCleared()
                        onShowMessage("Home recents cleared")
                    }
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        override fun onClearSavedNetworkSources() {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("Clear saved network sources?")
                .setMessage("This removes all user-saved network folders, remote sources, and their saved credentials.")
                .setPositiveButton("Clear") { _, _ ->
                    prefs.edit()
                        .remove(AppPreferenceKeys.NETWORK_SAVED_NODES)
                        .remove(AppPreferenceKeys.NETWORK_CREDENTIALS_JSON)
                        .apply()
                    onShowMessage("Saved network sources cleared")
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        override fun onClearThumbnailCache() {
            val cacheDir = File(requireContext().cacheDir, "thumbnails")
            var deleted = 0
            if (cacheDir.exists()) {
                cacheDir.walkBottomUp().forEach { f ->
                    if (f.isFile && f.delete()) deleted++
                }
            }
            onShowMessage(
                if (deleted > 0) "Cleared $deleted thumbnail previews" else "Thumbnail preview cache is already empty"
            )
        }

        override fun onExportSettings() = fileActions.showSettingsTransfer()

        override fun onExportPlaylists() = fileActions.exportPlaylists()

        override fun onImportPlaylists() = fileActions.importPlaylists()

        override fun onRefreshPlaylistMetadata() {
            showFloatingSingleChoiceDialog(
                context = requireContext(),
                title = "Refresh all metadata?",
                description = "Refreshing metadata probes all playlist tracks to update titles, artists, albums, " +
                    "and track durations. It may take a while depending on playlist size, and music playback " +
                    "will be stopped while it happens.",
                selectedValue = false,
                options = listOf(
                    FloatingSingleChoiceOption(
                        false,
                        "All tracks",
                        subtitle = "Refreshes local tracks first, then remote streams"
                    ),
                    FloatingSingleChoiceOption(
                        true,
                        "Local-only tracks",
                        subtitle = "Skips network and remote stream tracks"
                    )
                ),
                confirmText = "Refresh"
            ) { localOnly -> hostBridge?.onRefreshPlaylistMetadata(localOnly) }
        }

        override fun onResetSettings() {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("Clear all app settings?")
                .setMessage("Reset app settings to their out-of-box defaults. Core settings are kept.")
                .setPositiveButton("Reset") { _, _ ->
                    fileActions.resetSettings()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        override fun onTriggerLibraryScan() {
            context?.let(LibraryRepository::requestScan)
        }

        override fun onOpenDirectoryPicker(title: String, onPicked: (String) -> Unit) {
            val start = Environment.getExternalStorageDirectory()
            DirectoryTreeXmlSheet.show(requireContext(), File(start.absolutePath), title) { dir ->
                onPicked(dir.absolutePath)
            }
        }

        override fun onShowSingleChoice(
            title: String,
            options: List<Pair<String, String>>,
            selectedKey: String,
            onSelected: (String) -> Unit
        ) {
            showFloatingSingleChoiceDialog(
                context = requireContext(),
                title = title,
                selectedValue = selectedKey,
                options = options.map { (key, label) -> FloatingSingleChoiceOption(key, label) },
                onSelected = onSelected
            )
        }

        override fun onShowNumberInput(
            title: String,
            hint: String,
            initialValue: String,
            allowDecimal: Boolean,
            onConfirmed: (String) -> Unit
        ) {
            val ctx = requireContext()
            val container = FrameLayout(ctx).apply {
                val padH = (24 * resources.displayMetrics.density).toInt()
                val padTop = (12 * resources.displayMetrics.density).toInt()
                setPadding(padH, padTop, padH, 0)
            }
            val edit = EditText(ctx).apply {
                setText(initialValue)
                setSelection(initialValue.length)
                this.hint = hint
                inputType = if (allowDecimal) {
                    InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                } else {
                    InputType.TYPE_CLASS_NUMBER
                }
            }
            container.addView(edit)
            MaterialAlertDialogBuilder(ctx)
                .setTitle(title)
                .setView(container)
                .setPositiveButton("Save") { _, _ ->
                    onConfirmed(edit.text?.toString().orEmpty())
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        override fun onOpenUrl(url: String) {
            runCatching {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            }.onFailure {
                onShowMessage("Unable to open link")
            }
        }

        override fun onShowAppLicense() {
            val assets = AboutCatalog.resolveLicenseAssets(AboutCatalog.applicationEntity.id)
            AboutEntityXmlDialog.showLicenseText(requireContext(), AboutCatalog.applicationEntity, assets)
        }

        override fun onShowAboutEntity(entity: AboutEntity) {
            AboutEntityXmlDialog.show(requireContext(), entity)
        }

        override fun onShowMessage(message: String) {
            if (isAdded) Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
        }

        override fun onRefresh() {
            renderCurrentRoute(restoreScroll = false, animateDirection = 0)
        }

        override fun onAudioPipelineChanged() {
            com.flopster101.siliconplayer.ui.xml.shell.applyAudioPipelineSettingsToNative(prefs)
        }

        override fun onPlaybackServiceSettingsChanged() {
            context?.let { com.flopster101.siliconplayer.PlaybackService.refreshSettings(it) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val savedRoutes = savedInstanceState?.let {
            BundleCompat.getParcelableArrayList(it, STATE_ROUTES, Bundle::class.java)
        } ?: return
        val entries = savedRoutes.mapNotNull { entry ->
            val route = SettingsRoute.entries.firstOrNull { it.name == entry.getString("route") }
                ?: return@mapNotNull null
            RouteEntry(
                route,
                entry.getString("core"),
                entry.getInt("position"),
                entry.getInt("offset"),
                entry.getBoolean("collapsed")
            )
        }
        if (entries.isNotEmpty()) {
            backStack.clear()
            backStack.addAll(entries)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSettingsListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        displayingLanding = true
        fileActions.restoreState(savedInstanceState)
        SiliconTypeface.applyToolbarWeights(binding.collapsingToolbar)
        val toolbarParams = binding.collapsingToolbar.layoutParams as AppBarLayout.LayoutParams
        expandedToolbarHeight = toolbarParams.height
        expandedToolbarScrollFlags = toolbarParams.scrollFlags
        binding.appBarLayout.addOnOffsetChangedListener { _, verticalOffset ->
            appBarVerticalOffset = verticalOffset
        }
        singlePaneMaxWidth = (binding.settingsRecyclerView.layoutParams as ConstraintLayout.LayoutParams)
            .matchConstraintMaxWidth
        singlePaneListPadding = binding.settingsRecyclerView.paddingStart
        viewLifecycleOwner.lifecycleScope.launch {
            val names = withContext(Dispatchers.IO) {
                val registered = runCatching { NativeBridge.getRegisteredDecoderNames().toList() }.getOrDefault(emptyList())
                registered.sortedBy { name -> runCatching { NativeBridge.getDecoderPriority(name) }.getOrDefault(0) }
            }
            if (!isAdded || _binding == null) return@launch
            orderedPluginNames.clear()
            orderedPluginNames.addAll(names)
            if (backStack.lastOrNull()?.route == SettingsRoute.AudioPlugins) {
                renderCurrentRoute(restoreScroll = false, animateDirection = 0)
            }
        }

        itemTouchHelper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN,
            0
        ) {
            override fun isLongPressDragEnabled(): Boolean = false

            override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
                super.clearView(recyclerView, viewHolder)
                if (pluginPriorityDragChanged) savePluginPriorityOrder()
            }

            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                val fromPos = viewHolder.bindingAdapterPosition
                val toPos = target.bindingAdapterPosition
                val items = adapter.currentList
                val fromCore = items.getOrNull(fromPos) as? SettingsRowItem.AudioCore
                val toCore = items.getOrNull(toPos) as? SettingsRowItem.AudioCore
                if (fromCore != null && toCore != null) {
                    if (!fromCore.draggable || !toCore.draggable) return false
                    val fromIdx = orderedPluginNames.indexOf(fromCore.coreName)
                    val toIdx = orderedPluginNames.indexOf(toCore.coreName)
                    if (fromIdx < 0 || toIdx < 0 || fromIdx == toIdx) return false
                    Collections.swap(orderedPluginNames, fromIdx, toIdx)
                    pluginPriorityDragChanged = true
                    applyPluginPriorityOrder()
                    renderCurrentRoute(restoreScroll = false, animateDirection = 0)
                    return true
                }
                val fromFont = items.getOrNull(fromPos) as? SettingsRowItem.SoundFontCard ?: return false
                val toFont = items.getOrNull(toPos) as? SettingsRowItem.SoundFontCard ?: return false
                val fromIdx = soundFontEntries.indexOfFirst { it.file == fromFont.file }
                val toIdx = soundFontEntries.indexOfFirst { it.file == toFont.file }
                if (fromIdx < 0 || toIdx < 0 || fromIdx == toIdx) return false
                val reordered = soundFontEntries.toMutableList()
                Collections.swap(reordered, fromIdx, toIdx)
                soundFontEntries = reordered
                persistSoundFontOrder(reordered)
                renderCurrentRoute(restoreScroll = false, animateDirection = 0)
                return true
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) = Unit
        })

        adapter = SettingsListAdapter(
            onStartDrag = { vh -> itemTouchHelper.startDrag(vh) }
        )
        binding.settingsRecyclerView.layoutManager = LinearLayoutManager(requireContext())
        binding.settingsRecyclerView.adapter = adapter
        adapter.stateRestorationPolicy = RecyclerView.Adapter.StateRestorationPolicy.PREVENT_WHEN_EMPTY
        adapter.configureRecycledPool(binding.settingsRecyclerView.recycledViewPool)
        (binding.settingsRecyclerView.itemAnimator as? SimpleItemAnimator)?.supportsChangeAnimations = false

        transitionAdapter = SettingsListAdapter()
        binding.settingsRecyclerViewTransition.layoutManager = LinearLayoutManager(requireContext())
        binding.settingsRecyclerViewTransition.adapter = transitionAdapter
        binding.settingsRecyclerViewTransition.itemAnimator = null
        transitionAdapter.configureRecycledPool(binding.settingsRecyclerViewTransition.recycledViewPool)
        itemTouchHelper.attachToRecyclerView(binding.settingsRecyclerView)

        val sectionsAdapter = SettingsListAdapter().apply {
            submitList(buildRowsFor(RouteEntry(SettingsRoute.Root)))
        }
        binding.settingsLandingList.layoutManager = LinearLayoutManager(requireContext())
        binding.settingsLandingList.adapter = sectionsAdapter
        binding.settingsSections.layoutManager = LinearLayoutManager(requireContext())
        binding.settingsSections.adapter = sectionsAdapter

        binding.btnBack.setOnClickListener {
            if (!popRoute()) {
                hostBridge?.onExitSettings()
            }
        }
        binding.btnToolbarAction.setOnClickListener { handleToolbarActionClick() }

        applyBottomPadding()
        renderCurrentRoute(restoreScroll = false, animateDirection = 0)
        applyAppBarState(backStack.last(), animate = false)
        when (backStack.last().route) {
            SettingsRoute.SoundFont -> enterSoundFontRoute()
            SettingsRoute.VisualizationAdvancedProjectM -> scanProjectMCounts()
            else -> Unit
        }
        viewLifecycleOwner.lifecycleScope.launch {
            PlaylistMetadataRefresher.state.collect {
                if (backStack.last().route == SettingsRoute.Library) {
                    renderCurrentRoute(restoreScroll = false, animateDirection = 0)
                }
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            LibraryRepository.scanState
                .map { it.isScanning to it.lastSyncedAtMs }
                .distinctUntilChanged()
                .collect { (isScanning, _) ->
                    libraryState = libraryState.copy(isScanning = isScanning)
                    if (isLibraryRoute()) {
                        renderCurrentRoute(restoreScroll = false, animateDirection = 0)
                    }
                    if (!isScanning) refreshLibraryState()
                }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        saveCurrentScrollPosition()
        if (backStack.last().route != SettingsRoute.Root && _binding?.settingsSections?.isVisible == true) {
            saveSettingsSectionsScrollPosition()
        }
        outState.putParcelableArrayList(STATE_ROUTES, ArrayList(backStack.map { entry ->
            Bundle().apply {
                putString("route", entry.route.name)
                putString("core", entry.selectedCoreName)
                putInt("position", entry.firstVisiblePosition)
                putInt("offset", entry.firstVisibleOffset)
                putBoolean("collapsed", entry.appBarCollapsed)
            }
        }))
        fileActions.saveState(outState)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (_binding != null) updatePaneLayout(backStack.last().route)
    }

    private val projectMCallbacks = object : VisualizationSettingsXmlBuilder.ProjectMCallbacks {
        override fun onStartDownload(pack: ProjectMPack) {
            startProjectMDownload(pack, fromPrompt = false)
        }

        override fun onCancelDownload() {
            cancelProjectMDownload()
        }

        override fun onRemovePack(pack: ProjectMPack) {
            removeProjectMPack(pack)
        }

        override fun onReindex() {
            reindexProjectM()
        }
    }

    override fun onDestroyView() {
        if (pluginPriorityDragChanged) savePluginPriorityOrder()
        cancelRouteAnimator()
        routeTransitionGeneration++
        cancelProjectMDownload()
        leaveSoundFontRoute()
        soundFontDownloadController?.dismiss()
        soundFontDownloadController = null
        fileActions.dismissDialogs()
        _binding = null
        super.onDestroyView()
    }

    fun navigateTo(route: SettingsRoute, coreName: String? = null, resetHistory: Boolean = false) {
        val current = backStack.last()
        val previous = current.route
        if (!resetHistory && route == previous && coreName == current.selectedCoreName) return
        if (previous == SettingsRoute.SoundFont && route != SettingsRoute.SoundFont) {
            leaveSoundFontRoute()
        }
        if (resetHistory) {
            backStack.clear()
            outgoingRouteForTransition = null
        } else {
            saveCurrentScrollPosition()
            outgoingRouteForTransition = if (previous != SettingsRoute.Root && route != SettingsRoute.Root) {
                OutgoingRoute(
                    rows = buildRowsFor(current),
                    firstVisiblePosition = current.firstVisiblePosition,
                    firstVisibleOffset = current.firstVisibleOffset
                )
            } else {
                null
            }
        }
        pluginPriorityEditMode = false
        if (route == SettingsRoute.AudioPlugins) {
            loadOrderedPluginNames()
        }
        backStack.addLast(RouteEntry(route, selectedCoreName = coreName))
        val dir = if (settingsRouteOrder(route) >= settingsRouteOrder(previous)) 1 else -1
        renderCurrentRoute(restoreScroll = false, animateDirection = dir)
        if (route == SettingsRoute.Library || route == SettingsRoute.LibraryScanner) {
            refreshLibraryState()
        }
        if (route == SettingsRoute.SoundFont) {
            enterSoundFontRoute()
        }
        if (route == SettingsRoute.VisualizationAdvancedProjectM) {
            enterProjectMRoute()
        }
    }

    fun popRoute(): Boolean {
        if (backStack.size <= 1) return false
        val poppedEntry = backStack.last()
        val popped = poppedEntry.route
        saveCurrentScrollPosition()
        backStack.removeLast()
        val curEntry = backStack.last()
        val cur = curEntry.route
        outgoingRouteForTransition = if (popped != SettingsRoute.Root && cur != SettingsRoute.Root) {
            OutgoingRoute(
                rows = buildRowsFor(poppedEntry),
                firstVisiblePosition = poppedEntry.firstVisiblePosition,
                firstVisibleOffset = poppedEntry.firstVisibleOffset
            )
        } else {
            null
        }
        pluginPriorityEditMode = false
        if (popped == SettingsRoute.SoundFont && cur != SettingsRoute.SoundFont) {
            leaveSoundFontRoute()
        }
        renderCurrentRoute(restoreScroll = true, animateDirection = -1)
        if (cur == SettingsRoute.Library || cur == SettingsRoute.LibraryScanner) {
            refreshLibraryState()
        }
        if (cur == SettingsRoute.SoundFont) {
            enterSoundFontRoute()
        }
        if (cur == SettingsRoute.VisualizationAdvancedProjectM) {
            scanProjectMCounts()
        } else if (cur == SettingsRoute.VisualizationAdvanced) {
            projectMPromptShownForVisit = false
        }
        return true
    }

    private fun enterProjectMRoute() {
        val ctx = context ?: return
        scanProjectMCounts()
        if (projectMPromptShownForVisit) return
        projectMPromptShownForVisit = true
        val dismissed = prefs.getBoolean(ProjectMPresetDownloader.PREF_DOWNLOAD_PROMPT_DISMISSED, false)
        if (!dismissed && !ProjectMPresetDownloader.isAnyDownloaded(ctx)) {
            fun markDismissed() {
                prefs.edit().putBoolean(ProjectMPresetDownloader.PREF_DOWNLOAD_PROMPT_DISMISSED, true).apply()
            }
            lateinit var prompt: androidx.appcompat.app.AlertDialog
            prompt = showFloatingConfirmDialog(
                context = ctx,
                title = "Download MilkDrop presets?",
                message = "projectM ships with 37 test presets.\n\nDownload the original MilkDrop " +
                    "collection + textures (~80 MB) from GitHub into internal storage?\n\n" +
                    "You can download more packs in settings.",
                confirmText = "Download",
                dismissText = "Not now",
                confirmAsTextButton = true,
                onDismissClick = {
                    markDismissed()
                    prompt.dismiss()
                }
            ) {
                val pack = ProjectMPresetDownloader.PACKS.firstOrNull { it.id == "downloaded_milkdrop_original" }
                if (pack != null) startProjectMDownload(pack, fromPrompt = true)
            }
            prompt.setOnCancelListener { markDismissed() }
        }
    }

    private fun refreshProjectMIfVisible() {
        if (_binding != null && backStack.lastOrNull()?.route == SettingsRoute.VisualizationAdvancedProjectM) {
            renderCurrentRoute(restoreScroll = false, animateDirection = 0)
        }
    }

    private fun scanProjectMCounts() {
        val ctx = context ?: return
        projectMState = projectMState.copy(indexing = true)
        refreshProjectMIfVisible()
        viewLifecycleOwner.lifecycleScope.launch {
            val total = withContext(Dispatchers.Default) {
                ProjectMPresetSets.enabledSets(ctx, prefs).sumOf {
                    ProjectMPresetSets.presetCountForIndexed(ctx, it)
                }
            }
            projectMState = projectMState.copy(presetCount = total, indexing = false)
            refreshProjectMIfVisible()
        }
    }

    private fun reindexProjectM() {
        val ctx = context ?: return
        projectMState = projectMState.copy(indexing = true)
        refreshProjectMIfVisible()
        viewLifecycleOwner.lifecycleScope.launch {
            val total = withContext(Dispatchers.Default) {
                runCatching { ProjectMPresetSets.reindex(ctx, prefs) }
                ProjectMPresetSets.enabledSets(ctx, prefs).sumOf {
                    ProjectMPresetSets.presetCountForIndexed(ctx, it)
                }
            }
            projectMState = projectMState.copy(presetCount = total, indexing = false)
            refreshProjectMIfVisible()
        }
    }

    private fun soundFontDownload(): SoundFontDownloadXmlController {
        val existing = soundFontDownloadController
        if (existing != null) return existing
        return SoundFontDownloadXmlController(requireContext(), viewLifecycleOwner.lifecycleScope)
            .also { soundFontDownloadController = it }
    }

    private fun enterSoundFontRoute() {
        if (!isAdded) return
        soundFontEntriesJob?.cancel()
        soundFontDetailsJob?.cancel()
        soundFontDetails = emptyMap()
        soundFontEntriesJob = viewLifecycleOwner.lifecycleScope.launch {
            val loaded = withContext(Dispatchers.IO) { SoundFontStore.load(prefs) }
            if (!isAdded || _binding == null || backStack.lastOrNull()?.route != SettingsRoute.SoundFont) {
                return@launch
            }
            soundFontEntries = loaded
            scheduleSoundFontDetails(loaded)
            renderCurrentRoute(restoreScroll = false, animateDirection = 0)
        }
    }

    private fun leaveSoundFontRoute() {
        soundFontEntriesJob?.cancel()
        soundFontEntriesJob = null
        soundFontDetailsJob?.cancel()
        soundFontDetailsJob = null
        soundFontDownloadController?.cancel()
    }

    private fun scheduleSoundFontDetails(entries: List<SoundFontEntry>) {
        val missing = entries.map { it.file }.distinct()
            .filter { !soundFontDetails.containsKey(it) }
        if (missing.isEmpty()) return
        soundFontDetailsJob?.cancel()
        val base = soundFontDetails
        soundFontDetailsJob = viewLifecycleOwner.lifecycleScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                missing.associateWith { readSoundFontDetails(File(it)) }
            }
            if (!isAdded || _binding == null) return@launch
            soundFontDetails = base + loaded
            if (backStack.lastOrNull()?.route == SettingsRoute.SoundFont) {
                renderCurrentRoute(restoreScroll = false, animateDirection = 0)
            }
        }
    }

    private fun mutateSoundFonts(
        message: String? = null,
        mutation: () -> List<SoundFontEntry>
    ) {
        val ctx = context ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            val next = withContext(Dispatchers.IO) {
                soundFontIoMutex.withLock {
                    mutation().also { SoundFontStore.pushToCore(prefs) }
                }
            }
            if (!isAdded || _binding == null) return@launch
            soundFontEntries = next
            val activeFiles = next.map { it.file }.toSet()
            soundFontDetails = soundFontDetails.filterKeys { it in activeFiles }
            scheduleSoundFontDetails(next)
            if (message != null) Toast.makeText(ctx, message, Toast.LENGTH_SHORT).show()
            if (backStack.lastOrNull()?.route == SettingsRoute.SoundFont) {
                renderCurrentRoute(restoreScroll = false, animateDirection = 0)
            }
        }
    }

    private fun commitSoundFontGain(file: String, value: Int) {
        viewLifecycleOwner.lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                soundFontIoMutex.withLock {
                    SoundFontStore.update(prefs, file) { it.copy(gainPercent = value) }
                    SoundFontStore.pushToCore(prefs)
                }
            }
        }
    }

    private fun persistSoundFontOrder(entries: List<SoundFontEntry>) {
        viewLifecycleOwner.lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                soundFontIoMutex.withLock {
                    SoundFontStore.save(prefs, entries)
                    SoundFontStore.pushToCore(prefs)
                }
            }
        }
    }

    private fun addSoundFontPath(path: String) {
        val ctx = context ?: return
        if (!File(path).isFile) {
            Toast.makeText(ctx, "SoundFont not found", Toast.LENGTH_SHORT).show()
            return
        }
        soundFontDetails = soundFontDetails - path
        mutateSoundFonts(message = "Added ${File(path).name}") {
            SoundFontStore.add(prefs, path)
        }
    }

    private fun showSoundFontPickerChoice() {
        val ctx = context ?: return
        FilePickerChoiceXmlSheet.show(
            context = ctx,
            title = "Add SoundFont",
            subtitle = null,
            systemPickerDescription = "Browse with Android's document picker (SAF)",
            onSelectSaf = {
                soundFontDocumentLauncher.launch(
                    arrayOf("audio/x-soundfont", "application/x-soundfont", "application/octet-stream", "*/*")
                )
            },
            onSelectBuiltIn = {
                if (isAdded) {
                    StorageFilePickerXmlSheet.show(
                        context = requireContext(),
                        sessionKey = StorageFilePickerXmlSheet.SessionKey.SoundFonts,
                        title = "Add SoundFont",
                        singleSelect = true,
                        fileFilter = ::isSoundFontFile,
                        fileIcon = R.drawable.ic_music_note,
                        emptyText = "No folders or SoundFont files (.sf2, .sf3)",
                        onConfirmFiles = { files ->
                            files.firstOrNull()?.let { addSoundFontPath(it.absolutePath) }
                        }
                    )
                }
            }
        )
    }

    private fun showSoundFontDownloadPrompt() {
        val ctx = context ?: return
        showFloatingConfirmDialog(
            context = ctx,
            title = "Download ${FluidSynthConfig.downloadLabel}",
            message = "${FluidSynthConfig.downloadLabel} (${FluidSynthConfig.downloadSizeLabel}) " +
                "is saved to the app's SoundFont folder and used right away.",
            confirmText = "Download",
            dismissText = "Not now",
            confirmAsTextButton = true
        ) {
            soundFontDownload().start { result ->
                if (isAdded) {
                    result.onSuccess { addSoundFontPath(it.absolutePath) }
                        .onFailure { error ->
                            Toast.makeText(
                                requireContext(),
                                "Download failed: ${error.message ?: "unknown error"}",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                }
            }
        }
    }

    private fun showSoundFontClearPrompt() {
        val ctx = context ?: return
        val appContext = ctx.applicationContext
        showFloatingConfirmDialog(
            context = ctx,
            title = "Clear all SoundFonts?",
            message = "The list is emptied and MIDI files play silently until a SoundFont is added.",
            confirmText = "Clear",
            dismissText = "Cancel",
            confirmAsTextButton = true
        ) {
            mutateSoundFonts {
                SoundFontStore.clear(
                    prefs,
                    SoundFontStore.downloadDirectory(appContext.filesDir)
                )
            }
        }
    }

    private fun removeProjectMPack(pack: ProjectMPack) {
        val ctx = context ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                ProjectMPresetDownloader.remove(ctx, pack.id)
                ProjectMPresetSets.removeSet(prefs, pack.id)
                runCatching { ProjectMPresetSets.reindex(ctx, prefs) }
            }
            if (!isAdded || _binding == null) return@launch
            scanProjectMCounts()
            renderCurrentRoute(restoreScroll = false, animateDirection = 0)
        }
    }

    private fun cancelProjectMDownload() {
        projectMDownloadJob?.cancel()
        projectMDownloadJob = null
        projectMProgressHandle?.dialog?.dismiss()
        projectMProgressHandle = null
        projectMState = projectMState.copy(
            downloadingId = null,
            downloadProgressBytes = 0L,
            downloadTotalBytes = null,
            downloadSpeedBps = null
        )
        refreshProjectMIfVisible()
    }

    private fun startProjectMDownload(pack: ProjectMPack, fromPrompt: Boolean) {
        val ctx = context ?: return
        if (projectMState.downloadingId != null) return
        projectMState = projectMState.copy(
            downloadingId = pack.id,
            downloadError = null,
            downloadProgressBytes = 0L,
            downloadTotalBytes = null,
            downloadSpeedBps = null
        )
        if (fromPrompt) {
            projectMProgressHandle = showFloatingDownloadProgressDialog(ctx, pack.label) {
                cancelProjectMDownload()
            }
        }
        refreshProjectMIfVisible()
        var lastBytes = 0L
        var lastTime = System.currentTimeMillis()
        var lastSpeed: Long? = null
        val uiScope = viewLifecycleOwner.lifecycleScope
        val job = uiScope.launch(Dispatchers.IO) {
            fun reportProgress(dl: Long, tot: Long?) {
                val now = System.currentTimeMillis()
                val dt = now - lastTime
                if (dt >= 500) {
                    val dBytes = dl - lastBytes
                    lastSpeed = if (dt > 0) dBytes * 1000L / dt else null
                    lastBytes = dl
                    lastTime = now
                }
                val speed = lastSpeed
                uiScope.launch(Dispatchers.Main) {
                    if (projectMState.downloadingId != pack.id) return@launch
                    projectMState = projectMState.copy(
                        downloadProgressBytes = dl,
                        downloadTotalBytes = tot,
                        downloadSpeedBps = speed
                    )
                    projectMProgressHandle?.update(dl, tot, speed, ::formatByteSize)
                    refreshProjectMIfVisible()
                }
            }

            val texturePack = ProjectMPresetDownloader.PACKS.firstOrNull { it.id == "downloaded_textures" }
            if (pack.requiresTextures && texturePack != null && !ProjectMPresetDownloader.isDownloaded(ctx, texturePack.id)) {
                val rTex = ProjectMPresetDownloader.download(ctx, texturePack) { dl, tot ->
                    reportProgress(dl, tot)
                }
                if (rTex.isFailure) {
                    val ex = rTex.exceptionOrNull()
                    withContext(Dispatchers.Main) {
                        val err = if (ex is CancellationException) null else (ex?.message ?: "Texture download failed")
                        projectMState = projectMState.copy(downloadingId = null, downloadError = err)
                        projectMProgressHandle?.dialog?.dismiss()
                        projectMProgressHandle = null
                        projectMDownloadJob = null
                        refreshProjectMIfVisible()
                    }
                    return@launch
                }
            }

            val result = ProjectMPresetDownloader.download(ctx, pack) { dl, tot ->
                reportProgress(dl, tot)
            }
            withContext(Dispatchers.Main) {
                if (result.isSuccess) {
                    if (pack.requiresTextures) ProjectMPresetDownloader.ensureTexturesForPack(ctx, pack.id)
                    ProjectMPresetSets.setEnabled(prefs, pack.id, true)
                    runCatching { ProjectMPresetSets.reindex(ctx, prefs) }
                    projectMState = projectMState.copy(downloadingId = null, downloadError = null)
                    projectMProgressHandle?.dialog?.dismiss()
                    projectMProgressHandle = null
                    projectMDownloadJob = null
                    scanProjectMCounts()
                } else {
                    val ex = result.exceptionOrNull()
                    val err = if (ex is CancellationException) null else (ex?.message ?: "Download failed")
                    projectMState = projectMState.copy(downloadingId = null, downloadError = err)
                    projectMProgressHandle?.dialog?.dismiss()
                    projectMProgressHandle = null
                    projectMDownloadJob = null
                    refreshProjectMIfVisible()
                }
            }
        }
        projectMDownloadJob = job
        job.invokeOnCompletion { projectMDownloadJob = null }
    }

    fun applyBottomInset(bottomPx: Int) {
        bottomInsetPx = bottomPx
        if (_binding != null) applyBottomPadding()
    }

    private fun isLibraryRoute(): Boolean {
        val route = backStack.lastOrNull()?.route
        return route == SettingsRoute.Library || route == SettingsRoute.LibraryScanner
    }

    private fun refreshLibraryState() {
        val ctx = context ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                val sources = runCatching { LibraryRepository.sourceStatuses(ctx) }.getOrDefault(emptyList())
                val dedup = runCatching { LibraryRepository.deduplicateSources(ctx) }.getOrDefault(true)
                val roots = runCatching { LibraryRepository.scanRoots(ctx) }.getOrDefault(emptyList())
                val autoScan = runCatching { LibraryRepository.autoScanEnabled(ctx) }.getOrDefault(true)
                val exts = runCatching { LibraryRepository.scannerExtensions(ctx) }
                    .getOrDefault(SCANNER_CONVENTIONAL_EXTENSIONS)
                SettingsRoutesBuilder.LibraryState(
                    sources = sources.ifEmpty { libraryState.sources },
                    deduplicateSources = dedup,
                    scanRoots = roots,
                    autoScanEnabled = autoScan,
                    scannerExtensions = exts
                )
            }
            if (!isAdded || _binding == null) return@launch
            libraryState = loaded.copy(isScanning = LibraryRepository.scanState.value.isScanning)
            if (isLibraryRoute()) {
                renderCurrentRoute(restoreScroll = false, animateDirection = 0)
            }
        }
    }

    private fun showCoreCapabilitiesDialog(pluginName: String) {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val isPlatformDolby = isDecoderSupportedOnPlatform(DecoderNames.PLATFORM_DOLBY, DecoderPlatform.Android) &&
            pluginName.equals(DecoderNames.PLATFORM_DOLBY, ignoreCase = true)

        val isPlaying = runCatching { NativeBridge.isEnginePlaying() }.getOrDefault(false)
        val currentDecoder = runCatching { NativeBridge.getCurrentDecoderName() }.getOrDefault("")
        val isLive = !isPlatformDolby && isPlaying && currentDecoder == pluginName

        val sections = if (isLive) {
            buildCoreCapabilitySections(
                playbackCapabilities = runCatching { NativeBridge.getPlaybackCapabilities() }.getOrDefault(0),
                repeatCapabilities = runCatching { NativeBridge.getRepeatModeCapabilities() }.getOrDefault(0),
                timelineMode = runCatching { NativeBridge.getTimelineMode() }.getOrDefault(0)
            )
        } else {
            val caps = if (isPlatformDolby) {
                PLAYBACK_CAP_SEEK or PLAYBACK_CAP_RELIABLE_DURATION or
                    PLAYBACK_CAP_LIVE_REPEAT_MODE or PLAYBACK_CAP_ASYNC_DIRECT_SEEK
            } else {
                runCatching { NativeBridge.getCoreCapabilities(pluginName) }.getOrDefault(0)
            }
            val repeatCaps = if (isPlatformDolby) {
                REPEAT_CAP_TRACK
            } else {
                runCatching { NativeBridge.getCoreRepeatModeCapabilities(pluginName) }.getOrDefault(0)
            }
            val timelineMode = if (isPlatformDolby) {
                TIMELINE_MODE_CONTINUOUS_LINEAR
            } else {
                runCatching { NativeBridge.getCoreTimelineMode(pluginName) }.getOrDefault(0)
            }
            buildCoreCapabilitySections(caps, repeatCaps, timelineMode)
        }

        val primaryColor = MaterialColors.getColor(ctx, androidx.appcompat.R.attr.colorPrimary, 0)
        val onSurfaceColor = MaterialColors.getColor(ctx, com.google.android.material.R.attr.colorOnSurface, 0)
        val onSurfaceVariant = MaterialColors.getColor(ctx, com.google.android.material.R.attr.colorOnSurfaceVariant, 0)

        val scroll = ScrollView(ctx)
        val content = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            val padH = (24 * density).toInt()
            val padV = (12 * density).toInt()
            setPadding(padH, padV, padH, padV)
        }
        scroll.addView(content)

        val subtitle = TextView(ctx).apply {
            text = if (isLive) {
                "Capabilities reported by the active track for this core."
            } else {
                "Default capabilities reported by this core before loading a specific track."
            }
            setTextColor(onSurfaceVariant)
            textSize = 13f
            setPadding(0, 0, 0, (12 * density).toInt())
        }
        content.addView(subtitle)

        sections.forEach { section ->
            val header = TextView(ctx).apply {
                text = section.title
                setTextColor(onSurfaceColor)
                setTypeface(typeface, Typeface.BOLD)
                textSize = 15f
                setPadding(0, (8 * density).toInt(), 0, (6 * density).toInt())
            }
            content.addView(header)

            section.items.forEach { item ->
                val idView = TextView(ctx).apply {
                    text = item.id
                    setTextColor(primaryColor)
                    setTypeface(typeface, Typeface.BOLD)
                    textSize = 13f
                }
                val descView = TextView(ctx).apply {
                    text = item.description
                    setTextColor(onSurfaceVariant)
                    textSize = 13f
                    setPadding(0, (2 * density).toInt(), 0, (8 * density).toInt())
                }
                content.addView(idView)
                content.addView(descView)
            }
        }

        MaterialAlertDialogBuilder(ctx)
            .setTitle("Core capabilities")
            .setView(scroll)
            .setPositiveButton("Close", null)
            .show()
    }

    private fun applyBottomPadding() {
        val basePad = (24 * resources.displayMetrics.density).toInt()
        for (list in listOf(
            binding.settingsRecyclerView,
            binding.settingsRecyclerViewTransition,
            binding.settingsSections,
            binding.settingsLandingList
        )) {
            list.setPaddingRelative(list.paddingStart, list.paddingTop, list.paddingEnd, basePad + bottomInsetPx)
        }
    }

    private fun updateDetailLayout(wide: Boolean) {
        val sections = binding.settingsSections
        val detail = binding.settingsRecyclerView
        val paneGap = sections.paddingEnd
        binding.settingsDetail.updatePaddingRelative(start = if (wide) paneGap else 0)
        val listPadding = if (wide) 0 else singlePaneListPadding
        val maxWidth = if (wide) {
            (SETTINGS_PAGE_MAX_WIDTH.value * resources.displayMetrics.density).toInt()
        } else {
            singlePaneMaxWidth
        }
        for (list in listOf(detail, binding.settingsRecyclerViewTransition)) {
            list.setNestedScrollingEnabled(!wide)
            list.updatePaddingRelative(start = listPadding, end = listPadding)
            val params = list.layoutParams as ConstraintLayout.LayoutParams
            if (params.matchConstraintMaxWidth != maxWidth) {
                params.matchConstraintMaxWidth = maxWidth
                list.layoutParams = params
            }
        }
    }

    private fun updatePaneLayout(route: SettingsRoute) {
        val wide = resources.configuration.screenWidthDp >= SETTINGS_TWO_PANE_MIN_WIDTH.value
        val sections = binding.settingsSections
        if (wide != sections.isVisible) {
            if (wide) {
                restoreSettingsSectionsScrollPosition()
            } else if (route != SettingsRoute.Root) {
                saveSettingsSectionsScrollPosition()
            }
            sections.isVisible = wide
            binding.settingsPaneDivider.isVisible = wide
        }
        updateDetailLayout(wide)

        val compactHeader = wide && route != SettingsRoute.Root
        if (compactHeader != binding.compactTitle.isVisible) {
            binding.compactTitle.isVisible = compactHeader
            binding.collapsingToolbar.isTitleEnabled = !compactHeader

            val toolbar = binding.collapsingToolbar
            val appBarParams = toolbar.layoutParams as AppBarLayout.LayoutParams
            appBarParams.height = if (compactHeader) binding.toolbar.layoutParams.height else expandedToolbarHeight
            appBarParams.scrollFlags = if (compactHeader) 0 else expandedToolbarScrollFlags
            toolbar.layoutParams = appBarParams
        }
        if (compactHeader) {
            binding.appBarLayout.setExpanded(true, false)
        }
    }

    private fun applyAppBarState(entry: RouteEntry, animate: Boolean) {
        val wide = resources.configuration.screenWidthDp >= SETTINGS_TWO_PANE_MIN_WIDTH.value
        if (wide && entry.route != SettingsRoute.Root) {
            binding.appBarLayout.setExpanded(true, false)
            return
        }
        binding.appBarLayout.setExpanded(!entry.appBarCollapsed, animate)
    }

    private fun loadOrderedPluginNames() {
        val names = runCatching { NativeBridge.getRegisteredDecoderNames().toList() }.getOrDefault(emptyList())
        orderedPluginNames.clear()
        orderedPluginNames.addAll(
            names.sortedBy { name -> runCatching { NativeBridge.getDecoderPriority(name) }.getOrDefault(0) }
        )
    }

    private fun applyPluginPriorityOrder() {
        orderedPluginNames.forEachIndexed { index, name ->
            runCatching { NativeBridge.setDecoderPriority(name, index) }
        }
    }

    private fun savePluginPriorityOrder() {
        pluginPriorityDragChanged = false
        val edit = prefs.edit()
        orderedPluginNames.forEachIndexed { index, name ->
            edit.putInt(AppPreferenceKeys.decoderPriorityKey(name), index)
        }
        edit.apply()
    }

    private fun persistPluginPriorityOrder() {
        applyPluginPriorityOrder()
        savePluginPriorityOrder()
    }

    private fun handleToolbarActionClick() {
        val current = backStack.lastOrNull()?.route ?: return
        when (current) {
            SettingsRoute.AudioPlugins -> {
                pluginPriorityEditMode = !pluginPriorityEditMode
                renderCurrentRoute(restoreScroll = false, animateDirection = 0)
            }
            SettingsRoute.VisualizationBasicBars,
            SettingsRoute.VisualizationBasicOscilloscope,
            SettingsRoute.VisualizationBasicVuMeters,
            SettingsRoute.VisualizationAdvancedChannelScope,
            SettingsRoute.VisualizationAdvancedProjectM -> {
                VisualizationSettingsXmlBuilder.confirmReset(requireContext(), current, prefs) { message ->
                    routeCallbacks.onShowMessage(message)
                    if (current == SettingsRoute.VisualizationAdvancedProjectM) {
                        runCatching { SiliconVisNativeBridge.nativeClearProjectMLastPreset() }
                        scanProjectMCounts()
                    }
                    renderCurrentRoute(restoreScroll = false, animateDirection = 0)
                }
            }
            else -> Unit
        }
    }

    private fun updateToolbarAction(route: SettingsRoute) {
        val actionBtn = binding.btnToolbarAction
        val actionIcon = binding.ivToolbarAction
        when (route) {
            SettingsRoute.AudioPlugins -> {
                actionBtn.isVisible = true
                actionIcon.setImageResource(R.drawable.ic_swap_vert)
                if (pluginPriorityEditMode) {
                    val bg = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(MaterialColors.getColor(actionBtn, com.google.android.material.R.attr.colorPrimaryContainer))
                    }
                    actionBtn.background = bg
                    val tint = MaterialColors.getColor(actionIcon, com.google.android.material.R.attr.colorOnPrimaryContainer)
                    ImageViewCompat.setImageTintList(actionIcon, ColorStateList.valueOf(tint))
                } else {
                    actionBtn.background = null
                    val tint = MaterialColors.getColor(actionIcon, com.google.android.material.R.attr.colorOnSurfaceVariant)
                    ImageViewCompat.setImageTintList(actionIcon, ColorStateList.valueOf(tint))
                }
            }
            SettingsRoute.VisualizationBasicBars,
            SettingsRoute.VisualizationBasicOscilloscope,
            SettingsRoute.VisualizationBasicVuMeters,
            SettingsRoute.VisualizationAdvancedChannelScope,
            SettingsRoute.VisualizationAdvancedProjectM -> {
                actionBtn.isVisible = true
                actionBtn.background = null
                actionIcon.setImageResource(R.drawable.ic_restore)
                val tint = MaterialColors.getColor(actionIcon, com.google.android.material.R.attr.colorOnSurfaceVariant)
                ImageViewCompat.setImageTintList(actionIcon, ColorStateList.valueOf(tint))
            }
            else -> {
                actionBtn.isVisible = false
            }
        }
    }

    private fun saveCurrentScrollPosition() {
        val views = _binding ?: return
        val current = backStack.last()
        val list = if (current.route == SettingsRoute.Root) views.settingsLandingList else views.settingsRecyclerView
        saveScrollPosition(list, current)
        val range = views.appBarLayout.totalScrollRange
        if (range > 0) {
            val tolerance = (4 * resources.displayMetrics.density).toInt()
            current.appBarCollapsed = appBarVerticalOffset <= -range + tolerance
        }
    }

    private fun saveSettingsSectionsScrollPosition() {
        val root = backStack.firstOrNull()?.takeIf { it.route == SettingsRoute.Root } ?: return
        saveScrollPosition(binding.settingsSections, root)
    }

    private fun restoreSettingsSectionsScrollPosition() {
        val root = backStack.firstOrNull()?.takeIf { it.route == SettingsRoute.Root } ?: return
        restoreScrollPosition(binding.settingsSections, root)
    }

    private fun saveScrollPosition(list: RecyclerView, entry: RouteEntry) {
        val layoutManager = list.layoutManager as? LinearLayoutManager ?: return
        val position = layoutManager.findFirstVisibleItemPosition()
        val first = layoutManager.findViewByPosition(position) ?: return
        entry.firstVisiblePosition = position
        entry.firstVisibleOffset = layoutManager.getDecoratedTop(first) - list.paddingTop
    }

    private fun restoreScrollPosition(list: RecyclerView, entry: RouteEntry) {
        (list.layoutManager as LinearLayoutManager)
            .scrollToPositionWithOffset(entry.firstVisiblePosition, entry.firstVisibleOffset)
    }

    private fun cancelRouteAnimator() {
        routeAnimator?.cancel()
        routeAnimator = null
    }

    private fun startSlideFadeTransition(
        incoming: View,
        outgoing: View,
        incomingOffset: Float,
        outgoingOffset: Float,
        generation: Long,
        onFinished: () -> Unit
    ) {
        val scale = XmlAnimationScale.get(requireContext())
        val finish = {
            if (generation == routeTransitionGeneration) {
                routeAnimator = null
                onFinished()
                outgoing.visibility = View.GONE
                outgoing.alpha = 1f
                outgoing.translationX = 0f
                incoming.alpha = 1f
                incoming.translationX = 0f
            }
        }
        outgoing.animate().cancel()
        incoming.animate().cancel()
        outgoing.visibility = View.VISIBLE
        outgoing.translationX = 0f
        outgoing.alpha = 1f
        incoming.visibility = View.VISIBLE
        incoming.translationX = incomingOffset
        incoming.alpha = 0f
        if (scale <= 0f) {
            finish()
            return
        }
        val animator = AnimatorSet().apply {
            playTogether(
                ObjectAnimator.ofFloat(outgoing, View.TRANSLATION_X, 0f, outgoingOffset).apply {
                    duration = (300L * scale).toLong()
                    interpolator = FastOutSlowInInterpolator()
                },
                ObjectAnimator.ofFloat(outgoing, View.ALPHA, 1f, 0f).apply {
                    duration = (120L * scale).toLong()
                    interpolator = FastOutLinearInInterpolator()
                },
                ObjectAnimator.ofFloat(incoming, View.TRANSLATION_X, incomingOffset, 0f).apply {
                    duration = (300L * scale).toLong()
                    interpolator = FastOutSlowInInterpolator()
                },
                ObjectAnimator.ofFloat(incoming, View.ALPHA, 0f, 1f).apply {
                    duration = (210L * scale).toLong()
                    startDelay = (60L * scale).toLong()
                    interpolator = LinearOutSlowInInterpolator()
                }
            )
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) = finish()
                override fun onAnimationCancel(animation: android.animation.Animator) = finish()
            })
        }
        routeAnimator = animator
        animator.start()
    }

    private fun animateRouteTransition(direction: Int) {
        cancelRouteAnimator()
        val generation = ++routeTransitionGeneration
        val incoming = binding.settingsRecyclerView
        val outgoing = binding.settingsRecyclerViewTransition
        val width = incoming.width.takeIf { it > 0 }?.toFloat()
            ?: resources.displayMetrics.widthPixels.toFloat()
        val (enterOffset, exitOffset) = settingsTransitionOffsets(
            direction,
            width,
            incoming.layoutDirection == View.LAYOUT_DIRECTION_RTL
        )
        startSlideFadeTransition(incoming, outgoing, enterOffset, exitOffset, generation) {}
    }

    private data class ExpandedTitlePosition(val start: Int, val bottom: Int, val expansion: Float)

    private fun expandedTitlePosition(): ExpandedTitlePosition? {
        val range = binding.appBarLayout.totalScrollRange
        if (range <= 0) return null
        val expansion = (1f + appBarVerticalOffset.toFloat() / range).coerceIn(0f, 1f)
        if (expansion == 0f) return null
        val toolbar = binding.collapsingToolbar
        val bounds = Rect(0, 0, toolbar.width, toolbar.height)
        binding.root.offsetDescendantRectToMyCoords(toolbar, bounds)
        val start = if (toolbar.layoutDirection == View.LAYOUT_DIRECTION_RTL) {
            bounds.right - toolbar.expandedTitleMarginStart
        } else {
            bounds.left + toolbar.expandedTitleMarginStart
        }
        return ExpandedTitlePosition(start, bounds.bottom - toolbar.expandedTitleMarginBottom, expansion)
    }

    private fun animatePageLayout(
        showLanding: Boolean,
        direction: Int,
        wide: Boolean,
        expandedTitle: ExpandedTitlePosition?
    ) {
        if (wide) {
            animateSplitLayout(showLanding, expandedTitle)
            return
        }
        cancelRouteAnimator()
        val generation = ++routeTransitionGeneration
        val incoming = if (showLanding) binding.settingsLanding else binding.settingsPages
        val outgoing = if (showLanding) binding.settingsPages else binding.settingsLanding
        val width = binding.root.width.takeIf { it > 0 }?.toFloat()
            ?: resources.displayMetrics.widthPixels.toFloat()
        val (incomingOffset, outgoingOffset) = settingsTransitionOffsets(
            direction,
            width,
            binding.root.layoutDirection == View.LAYOUT_DIRECTION_RTL
        )
        startSlideFadeTransition(incoming, outgoing, incomingOffset, outgoingOffset, generation) {
            finishPageTransition(showLanding)
        }
    }

    private fun animateSplitLayout(showLanding: Boolean, expandedTitle: ExpandedTitlePosition?) {
        val generation = ++routeTransitionGeneration
        cancelRouteAnimator()
        val landing = binding.settingsLanding
        val pages = binding.settingsPages
        val sections = binding.settingsSections
        val divider = binding.settingsPaneDivider
        val detail = binding.settingsDetail
        val outgoing = if (showLanding) pages else landing
        val originalTop = outgoing.top
        if (XmlAnimationScale.get(requireContext()) <= 0f) {
            finishPageTransition(showLanding)
            return
        }

        landing.alpha = if (showLanding) 0f else 1f
        binding.root.doOnPreDraw {
            if (_binding == null || generation != routeTransitionGeneration) return@doOnPreDraw
            val direction = if (pages.layoutDirection == View.LAYOUT_DIRECTION_RTL) -1f else 1f
            val sectionsOffset = direction * (detail.width - pages.width)
            val detailOffset = direction * detail.width
            outgoing.translationY = (originalTop - outgoing.top).toFloat()

            fun slide(view: View, offset: Float): ObjectAnimator {
                val start = if (showLanding) 0f else offset
                val end = if (showLanding) offset else 0f
                view.translationX = start
                return ObjectAnimator.ofFloat(view, View.TRANSLATION_X, start, end).apply {
                    duration = 300L
                    interpolator = FastOutSlowInInterpolator()
                }
            }

            val fade = ObjectAnimator.ofFloat(
                landing, View.ALPHA, landing.alpha, if (showLanding) 1f else 0f
            ).apply {
                duration = 180L
                startDelay = if (showLanding) 120L else 0L
                interpolator = FastOutSlowInInterpolator()
            }
            val animations = mutableListOf<Animator>(
                slide(sections, sectionsOffset),
                slide(divider, sectionsOffset),
                slide(detail, detailOffset),
                fade
            )
            expandedTitle?.let { animations.add(floatTitleAnimator(it)) }
            routeAnimator = AnimatorSet().apply {
                playTogether(animations)
                addListener(object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        if (generation != routeTransitionGeneration) return
                        routeAnimator = null
                        finishPageTransition(showLanding)
                    }
                })
                start()
            }
        }
    }

    private fun floatTitleAnimator(position: ExpandedTitlePosition): Animator {
        val root = binding.root
        val title = binding.compactTitle
        val bounds = Rect(0, 0, title.width, title.height)
        root.offsetDescendantRectToMyCoords(title, bounds)
        val rtl = title.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val floating = TextView(title.context).apply {
            text = title.text
            typeface = title.typeface
            setTextSize(TypedValue.COMPLEX_UNIT_PX, title.textSize)
            setTextColor(title.currentTextColor)
            letterSpacing = title.letterSpacing
            includeFontPadding = title.includeFontPadding
            gravity = title.gravity
            textDirection = title.textDirection
            layoutDirection = title.layoutDirection
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            measure(
                View.MeasureSpec.makeMeasureSpec(bounds.width(), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(bounds.height(), View.MeasureSpec.EXACTLY)
            )
            layout(bounds.left, bounds.top, bounds.right, bounds.bottom)
            pivotX = if (rtl) width.toFloat() else 0f
            pivotY = baseline.toFloat()
        }
        val attrs = title.context.obtainStyledAttributes(
            R.style.TextAppearance_SiliconPlayer_SettingsTitleExpanded,
            intArrayOf(android.R.attr.textSize)
        )
        val expandedScale = attrs.getDimension(0, title.textSize) / title.textSize
        attrs.recycle()
        val scale = 1f + (expandedScale - 1f) * position.expansion
        val targetStart = if (rtl) bounds.right else bounds.left
        val dx = (position.start - targetStart) * position.expansion
        val dy = (position.bottom - floating.paint.descent() * scale - bounds.top - floating.baseline) *
            position.expansion
        floating.translationX = dx
        floating.translationY = dy
        floating.scaleX = scale
        floating.scaleY = scale
        root.overlay.add(floating)
        title.alpha = 0f
        return AnimatorSet().apply {
            playTogether(
                ObjectAnimator.ofFloat(floating, View.TRANSLATION_X, dx, 0f),
                ObjectAnimator.ofFloat(floating, View.TRANSLATION_Y, dy, 0f),
                ObjectAnimator.ofFloat(floating, View.SCALE_X, scale, 1f),
                ObjectAnimator.ofFloat(floating, View.SCALE_Y, scale, 1f)
            )
            duration = 300L
            interpolator = FastOutSlowInInterpolator()
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    root.overlay.remove(floating)
                    title.alpha = 1f
                }
            })
        }
    }

    private fun finishPageTransition(showLanding: Boolean) {
        binding.settingsLanding.translationX = 0f
        binding.settingsLanding.translationY = 0f
        binding.settingsLanding.alpha = 1f
        binding.settingsPages.translationX = 0f
        binding.settingsPages.translationY = 0f
        binding.settingsPages.alpha = 1f
        binding.settingsSections.translationX = 0f
        binding.settingsPaneDivider.translationX = 0f
        binding.settingsDetail.translationX = 0f
        binding.settingsLanding.isVisible = showLanding
        binding.settingsPages.isVisible = !showLanding
        binding.settingsRecyclerViewTransition.visibility = View.GONE
    }

    private fun resetPageTransition(showLanding: Boolean) {
        routeTransitionGeneration++
        cancelRouteAnimator()
        listOf(binding.settingsLanding, binding.settingsPages, binding.settingsRecyclerViewTransition).forEach {
            it.animate().cancel()
        }
        binding.settingsRecyclerView.animate().cancel()
        binding.settingsRecyclerView.translationX = 0f
        binding.settingsRecyclerView.alpha = 1f
        binding.settingsRecyclerViewTransition.translationX = 0f
        binding.settingsRecyclerViewTransition.alpha = 1f
        finishPageTransition(showLanding)
    }

    private fun renderCurrentRoute(restoreScroll: Boolean, animateDirection: Int) {
        val current = backStack.last()
        val showLanding = current.route == SettingsRoute.Root
        val changesPageLayout = showLanding != displayingLanding
        val animateRoute = animateDirection != 0
        if (changesPageLayout) {
            if (showLanding && binding.settingsSections.isVisible) saveSettingsSectionsScrollPosition()
            if (!showLanding && animateRoute) restoreSettingsSectionsScrollPosition()
        }

        val wide = resources.configuration.screenWidthDp >= SETTINGS_TWO_PANE_MIN_WIDTH.value
        val expandedTitle = if (wide && changesPageLayout && !showLanding && animateRoute) {
            expandedTitlePosition()
        } else {
            null
        }
        val title = settingsSecondaryTitle(current.route, current.selectedCoreName) ?: "Settings"
        updatePaneLayout(current.route)
        binding.collapsingToolbar.title = title
        binding.compactTitle.text = title
        updateToolbarAction(current.route)

        if (animateRoute) {
            applyAppBarState(current, animate = !(wide && changesPageLayout))
        }

        val detailList = binding.settingsRecyclerView
        val transitionList = binding.settingsRecyclerViewTransition
        val landingList = binding.settingsLandingList
        val outgoingRoute = outgoingRouteForTransition
        outgoingRouteForTransition = null

        if (changesPageLayout) {
            displayingLanding = showLanding
            if (!animateRoute) {
                resetPageTransition(showLanding)
                if (!showLanding) {
                    adapter.submitList(buildRowsFor(current))
                    restoreScrollPosition(detailList, current)
                } else if (restoreScroll) {
                    restoreScrollPosition(landingList, current)
                }
                return
            }
            resetPageTransition(!showLanding)
            binding.settingsLanding.visibility = View.VISIBLE
            binding.settingsPages.visibility = View.VISIBLE
            transitionList.visibility = View.GONE
            if (!showLanding) {
                adapter.submitListNow(buildRowsFor(current))
                detailList.scrollToPosition(0)
            }
            animatePageLayout(showLanding, animateDirection, wide, expandedTitle)
            if (showLanding && restoreScroll) {
                restoreScrollPosition(landingList, current)
            }
            return
        }

        if (!animateRoute) {
            if (changesPageLayout) resetPageTransition(showLanding)
            if (showLanding) {
                if (restoreScroll) restoreScrollPosition(landingList, current)
            } else {
                adapter.submitList(buildRowsFor(current))
                if (restoreScroll) restoreScrollPosition(detailList, current)
            }
            return
        }

        if (showLanding) {
            resetPageTransition(showLanding = true)
            if (restoreScroll) restoreScrollPosition(landingList, current)
            return
        }

        val rows = buildRowsFor(current)
        if (!outgoingRoute?.rows.isNullOrEmpty()) {
            resetPageTransition(showLanding = false)
            transitionAdapter.submitListNow(outgoingRoute.rows)
            (transitionList.layoutManager as LinearLayoutManager).scrollToPositionWithOffset(
                outgoingRoute.firstVisiblePosition,
                outgoingRoute.firstVisibleOffset
            )
            adapter.submitListNow(rows)
            if (restoreScroll) restoreScrollPosition(detailList, current) else detailList.scrollToPosition(0)
            animateRouteTransition(animateDirection)
        } else {
            resetPageTransition(showLanding = false)
            adapter.submitListNow(rows)
            if (restoreScroll) restoreScrollPosition(detailList, current) else detailList.scrollToPosition(0)
        }
    }

    private companion object {
        const val STATE_ROUTES = "settings.routes"
    }

    private fun buildRowsFor(entry: RouteEntry): List<SettingsRowItem> = when (entry.route) {
        SettingsRoute.Root -> SettingsRoutesBuilder.buildRoot(routeCallbacks)
        SettingsRoute.GeneralAudio -> SettingsRoutesBuilder.buildGeneralAudio(requireContext(), prefs, routeCallbacks)
        SettingsRoute.AudioPlugins -> PluginSettingsXmlBuilder.buildAudioPluginsList(
            prefs = prefs,
            editMode = pluginPriorityEditMode,
            orderedPluginNames = orderedPluginNames,
            onOpenCore = { core -> navigateTo(SettingsRoute.PluginDetail, core) },
            onPluginEnabledChanged = { name, enabled ->
                runCatching { NativeBridge.setDecoderEnabled(name, enabled) }
            },
            onRequestClearPluginSettings = {
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle("Clear all core settings?")
                    .setMessage("Reset all core settings to defaults without changing app settings.")
                    .setPositiveButton("Clear") { _, _ ->
                        routeCallbacks.onShowMessage("Core settings reset")
                        renderCurrentRoute(restoreScroll = false, animateDirection = 0)
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            },
            onResetPriorityOrder = {
                val defaults = orderedPluginNames.sortedBy { name ->
                    runCatching { NativeBridge.getDecoderDefaultPriority(name) }.getOrDefault(0)
                }
                orderedPluginNames.clear()
                orderedPluginNames.addAll(defaults)
                persistPluginPriorityOrder()
                routeCallbacks.onShowMessage("Core priority order reset")
                renderCurrentRoute(restoreScroll = false, animateDirection = 0)
            },
            onChanged = { renderCurrentRoute(restoreScroll = false, animateDirection = 0) }
        )
        SettingsRoute.PluginDetail -> PluginSettingsXmlBuilder.buildCoreDetail(
            coreName = entry.selectedCoreName ?: DecoderNames.FFMPEG,
            prefs = prefs,
            callbacks = pluginDetailCallbacks
        )
        SettingsRoute.PluginFfmpeg -> PluginSettingsXmlBuilder.buildCoreDetail(
            coreName = DecoderNames.FFMPEG,
            prefs = prefs,
            callbacks = pluginDetailCallbacks
        )
        SettingsRoute.PluginOpenMpt -> PluginSettingsXmlBuilder.buildCoreDetail(
            coreName = DecoderNames.LIB_OPEN_MPT,
            prefs = prefs,
            callbacks = pluginDetailCallbacks
        )
        SettingsRoute.PluginVgmPlay -> PluginSettingsXmlBuilder.buildCoreDetail(
            coreName = DecoderNames.VGM_PLAY,
            prefs = prefs,
            callbacks = pluginDetailCallbacks
        )
        SettingsRoute.PluginVgmPlayChipSettings -> PluginSettingsXmlBuilder.buildVgmPlayChipSettings(
            prefs = prefs,
            callbacks = pluginDetailCallbacks
        )
        SettingsRoute.SoundFont -> SoundFontXmlBuilder.build(
            entries = soundFontEntries,
            details = soundFontDetails,
            downloadDirectory = File(
                requireContext().applicationContext.filesDir,
                FluidSynthConfig.soundFontDirectoryName
            ),
            callbacks = soundFontCallbacks
        )
        SettingsRoute.UrlCache -> SettingsRoutesBuilder.buildUrlCache(prefs, routeCallbacks)
        SettingsRoute.CacheManager -> SettingsRoutesBuilder.buildCacheManager(false, routeCallbacks)
        SettingsRoute.StreamingCacheManager -> SettingsRoutesBuilder.buildCacheManager(true, routeCallbacks)
        SettingsRoute.Library -> SettingsRoutesBuilder.buildLibrary(
            prefs = prefs,
            state = libraryState,
            callbacks = routeCallbacks,
            libraryCallbacks = libraryCallbacks
        )
        SettingsRoute.LibraryScanner -> SettingsRoutesBuilder.buildLibraryScanner(
            state = libraryState,
            callbacks = routeCallbacks,
            libraryCallbacks = libraryCallbacks
        )
        SettingsRoute.Home -> SettingsRoutesBuilder.buildHome(prefs, routeCallbacks)
        SettingsRoute.FileBrowser -> SettingsRoutesBuilder.buildFileBrowser(prefs, routeCallbacks)
        SettingsRoute.Network -> SettingsRoutesBuilder.buildNetwork(routeCallbacks)
        SettingsRoute.Player -> SettingsRoutesBuilder.buildPlayer(prefs, routeCallbacks)
        SettingsRoute.Visualization -> VisualizationSettingsXmlBuilder.buildRoot(
            context = requireContext(),
            prefs = prefs,
            onNavigate = { route -> navigateTo(route) },
            onChanged = { renderCurrentRoute(restoreScroll = false, animateDirection = 0) }
        )
        SettingsRoute.VisualizationBasic -> VisualizationSettingsXmlBuilder.buildBasicMenu { navigateTo(it) }
        SettingsRoute.VisualizationBasicBars -> VisualizationSettingsXmlBuilder.buildBars(
            context = requireContext(),
            prefs = prefs
        ) {
            renderCurrentRoute(restoreScroll = false, animateDirection = 0)
        }
        SettingsRoute.VisualizationBasicOscilloscope -> VisualizationSettingsXmlBuilder.buildOscilloscope(
            context = requireContext(),
            prefs = prefs
        ) {
            renderCurrentRoute(restoreScroll = false, animateDirection = 0)
        }
        SettingsRoute.VisualizationBasicVuMeters -> VisualizationSettingsXmlBuilder.buildVuMeters(
            context = requireContext(),
            prefs = prefs
        ) {
            renderCurrentRoute(restoreScroll = false, animateDirection = 0)
        }
        SettingsRoute.VisualizationAdvanced -> VisualizationSettingsXmlBuilder.buildAdvancedMenu(
            context = requireContext(),
            onNavigate = { navigateTo(it) }
        )
        SettingsRoute.VisualizationAdvancedChannelScope -> VisualizationSettingsXmlBuilder.buildChannelScope(
            context = requireContext(),
            prefs = prefs
        ) {
            renderCurrentRoute(restoreScroll = false, animateDirection = 0)
        }
        SettingsRoute.VisualizationAdvancedStarfield -> VisualizationSettingsXmlBuilder.buildStarfield(
            context = requireContext(),
            prefs = prefs
        ) {
            renderCurrentRoute(restoreScroll = false, animateDirection = 0)
        }
        SettingsRoute.VisualizationAdvancedProjectM -> VisualizationSettingsXmlBuilder.buildProjectM(
            context = requireContext(),
            prefs = prefs,
            uiState = projectMState,
            callbacks = projectMCallbacks,
            onNavigate = { route -> navigateTo(route) },
            onChanged = { renderCurrentRoute(restoreScroll = false, animateDirection = 0) }
        )
        SettingsRoute.VisualizationAdvancedProjectMPacks -> VisualizationSettingsXmlBuilder.buildProjectMPacks(
            context = requireContext(),
            prefs = prefs,
            onRemoveDownloadedPack = { pack -> removeProjectMPack(pack) },
            onChanged = { renderCurrentRoute(restoreScroll = false, animateDirection = 0) }
        )
        SettingsRoute.VisualizationTrackTicker -> VisualizationSettingsXmlBuilder.buildTrackTicker(
            context = requireContext(),
            prefs = prefs
        ) {
            renderCurrentRoute(restoreScroll = false, animateDirection = 0)
        }
        SettingsRoute.Misc -> SettingsRoutesBuilder.buildMisc(routeCallbacks)
        SettingsRoute.Ui -> SettingsRoutesBuilder.buildUi(prefs, routeCallbacks)
        SettingsRoute.SettingsManagement -> SettingsRoutesBuilder.buildSettingsManagement(routeCallbacks)
        SettingsRoute.About -> SettingsRoutesBuilder.buildAbout(
            context = requireContext(),
            prefs = prefs,
            expandedGroups = expandedAboutGroups,
            onToggleGroup = { groupId ->
                if (!expandedAboutGroups.add(groupId)) expandedAboutGroups.remove(groupId)
            },
            callbacks = routeCallbacks
        )
    }
}
