package com.flopster101.siliconplayer

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.flopster101.siliconplayer.downloads.DownloadPromptDialog
import com.flopster101.siliconplayer.downloads.formatByteSize
import com.flopster101.siliconplayer.platform.LocalAppFilesDir
import com.flopster101.siliconplayer.platform.LocalAppPreferences
import com.flopster101.siliconplayer.platform.LocalSoundFontPickerSupport
import com.flopster101.siliconplayer.platform.LocalToastHandler
import com.flopster101.siliconplayer.platform.SoundFontPickResult
import com.flopster101.siliconplayer.soundfont.SoundFontDetails
import com.flopster101.siliconplayer.soundfont.SoundFontDownloadDialog
import com.flopster101.siliconplayer.soundfont.SoundFontEntry
import com.flopster101.siliconplayer.soundfont.SoundFontStore
import com.flopster101.siliconplayer.soundfont.readSoundFontDetails
import com.flopster101.siliconplayer.soundfont.rememberSoundFontDownload
import com.flopster101.siliconplayer.soundfont.soundFontDownloadTarget
import com.flopster101.siliconplayer.ui.dialogs.FilePickerChoiceDialog
import com.flopster101.siliconplayer.ui.dialogs.StorageFilePickerDialog
import com.flopster101.siliconplayer.ui.theme.Radius
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun isSoundFontFile(file: File): Boolean =
    file.extension.lowercase() in setOf("sf2", "sf3", "sf2pack")

@Composable
internal fun SoundFontRouteContent() {
    val prefs = LocalAppPreferences.current
    val appFilesDir = LocalAppFilesDir.current
    val picker = LocalSoundFontPickerSupport.current
    val toast = LocalToastHandler.current
    val scope = rememberCoroutineScope()

    var entries by remember { mutableStateOf(SoundFontStore.load(prefs)) }
    var details by remember { mutableStateOf<Map<String, SoundFontDetails?>>(emptyMap()) }
    var showPickerChoice by remember { mutableStateOf(false) }
    var showBuiltInPicker by remember { mutableStateOf(false) }
    var showDownloadPrompt by remember { mutableStateOf(false) }
    var showClearPrompt by remember { mutableStateOf(false) }
    val download = rememberSoundFontDownload(SoundFontStore.downloadDirectory(appFilesDir))
    val downloadTarget = remember(appFilesDir) {
        soundFontDownloadTarget(SoundFontStore.downloadDirectory(appFilesDir)).absolutePath
    }
    val alreadyDownloaded = entries.any { it.file == downloadTarget && File(it.file).isFile }

    // Keyed on the paths alone: dragging a gain slider must not re-read every
    // SoundFont header.
    val soundFontFiles = entries.joinToString("\n") { it.file }
    LaunchedEffect(soundFontFiles) {
        details = withContext(Dispatchers.IO) {
            entries.associate { it.file to readSoundFontDetails(File(it.file)) }
        }
    }

    fun apply(next: List<SoundFontEntry>) {
        entries = next
        SoundFontStore.pushToCore(prefs)
    }

    fun addPath(path: String) {
        if (!File(path).isFile) {
            toast.showToast("SoundFont not found")
            return
        }
        apply(SoundFontStore.add(prefs, path))
        toast.showToast("Added ${File(path).name}")
    }

    val active = entries.firstOrNull { it.enabled && File(it.file).isFile }

    SettingsRowsHost {
        SettingsSectionLabel("SoundFonts", forceTopSpacing = false)
        SoundFontGroup(
            entries = entries,
            details = details,
            activeLabel = active?.label,
            onReorder = { from, to -> apply(SoundFontStore.move(prefs, from, to)) },
            onGainChanged = { entry, value ->
                apply(SoundFontStore.update(prefs, entry.file) { it.copy(gainPercent = value) })
            },
            onUse = { entry -> apply(SoundFontStore.moveToFront(prefs, entry.file)) },
            onToggle = { entry, enabled ->
                apply(SoundFontStore.update(prefs, entry.file) { it.copy(enabled = enabled) })
            },
            onRemove = { entry -> apply(SoundFontStore.remove(prefs, entry.file)) },
            onAddRequested = { showPickerChoice = true }
        )

        SettingsSectionLabel("Library")
        SettingsItemCard(
            title = "Download ${FluidSynthConfig.downloadLabel}",
            description = if (alreadyDownloaded) {
                "Already in the list."
            } else {
                "${FluidSynthConfig.downloadSizeLabel} General MIDI SoundFont."
            },
            icon = Icons.Default.FileDownload,
            onClick = { showDownloadPrompt = true },
            enabled = !alreadyDownloaded
        )
        SettingsRowSpacer()
        SettingsItemCard(
            title = "Clear all SoundFonts",
            description = "Empties the list and deletes the downloaded copy. Your own files stay put.",
            icon = Icons.Default.Delete,
            onClick = { showClearPrompt = true }
        )
    }

    if (showPickerChoice) {
        FilePickerChoiceDialog(
            title = "Add SoundFont",
            subtitle = null,
            systemPickerDescription = picker.systemPickerDescription,
            onSelectSaf = {
                showPickerChoice = false
                scope.launch {
                    when (val result = picker.pickSoundFont()) {
                        is SoundFontPickResult.Picked -> addPath(result.path)
                        SoundFontPickResult.NoPath -> toast.showToast(
                            "That location has no file path. Use the built-in picker."
                        )
                        SoundFontPickResult.Cancelled -> Unit
                    }
                }
            },
            onSelectBuiltIn = {
                showPickerChoice = false
                showBuiltInPicker = true
            },
            onDismiss = { showPickerChoice = false }
        )
    }

    if (showBuiltInPicker) {
        StorageFilePickerDialog(
            title = "Add SoundFont",
            fileFilter = ::isSoundFontFile,
            emptyText = "No folders or SoundFont files (.sf2, .sf3)",
            onConfirmFiles = { files ->
                showBuiltInPicker = false
                files.firstOrNull()?.let { addPath(it.absolutePath) }
            },
            onDismiss = { showBuiltInPicker = false }
        )
    }

    if (showDownloadPrompt) {
        DownloadPromptDialog(
            title = "Download ${FluidSynthConfig.downloadLabel}",
            body = "${FluidSynthConfig.downloadLabel} (${FluidSynthConfig.downloadSizeLabel}) " +
                "is saved to the app's SoundFont folder and used right away.",
            onConfirm = {
                showDownloadPrompt = false
                download.start { result ->
                    result
                        .onSuccess { addPath(it.absolutePath) }
                        .onFailure { toast.showToast("Download failed: ${it.message ?: "unknown error"}") }
                }
            },
            onDismiss = { showDownloadPrompt = false }
        )
    }

    if (showClearPrompt) {
        SettingsConfirmDialog(
            title = "Clear all SoundFonts?",
            message = "The list is emptied and MIDI files play silently until a SoundFont is added.",
            confirmLabel = "Clear",
            onDismiss = { showClearPrompt = false },
            onConfirm = { apply(SoundFontStore.clear(prefs, SoundFontStore.downloadDirectory(appFilesDir))) }
        )
    }
    SoundFontDownloadDialog(download)
}

/**
 * One merged group: the loaded row, the priority list and the add button share
 * the card, so the corner radii follow the row above and below like the effects
 * editor does. Only the ends get the panel radius.
 */
@Composable
private fun SoundFontGroup(
    entries: List<SoundFontEntry>,
    details: Map<String, SoundFontDetails?>,
    activeLabel: String?,
    onReorder: (from: Int, to: Int) -> Unit,
    onGainChanged: (SoundFontEntry, Int) -> Unit,
    onUse: (SoundFontEntry) -> Unit,
    onToggle: (SoundFontEntry, Boolean) -> Unit,
    onRemove: (SoundFontEntry) -> Unit,
    onAddRequested: () -> Unit
) {
    val latestEntries by rememberUpdatedState(entries)
    val latestOnReorder by rememberUpdatedState(onReorder)
    var draggingKey by remember { mutableStateOf<String?>(null) }
    var dragOffsetPx by remember { mutableFloatStateOf(0f) }
    var dragStepPx by remember { mutableFloatStateOf(0f) }
    val rowTops = remember { mutableStateMapOf<String, Float>() }

    // Row tops already carry the gap, so the distance between two neighbours is
    // the drag step. Sampled once per drag: the row being moved is offset by
    // the gesture and would skew a live reading.
    fun measureStepPx(): Float {
        val current = latestEntries
        if (current.size < 2) return 0f
        val first = rowTops[current[0].file] ?: return 0f
        val second = rowTops[current[1].file] ?: return 0f
        return abs(second - first)
    }

    fun endDrag() {
        draggingKey = null
        dragOffsetPx = 0f
        dragStepPx = 0f
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(SettingsInterRowSpacing)
    ) {
        GroupedRowCard(isFirst = true, isLast = false) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 13.dp)
            ) {
                Text(text = "Loaded", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = activeLabel ?: "Nothing loaded. MIDI files play silently.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        entries.forEach { entry ->
            key(entry.file) {
                val isDragging = draggingKey == entry.file
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { coordinates ->
                            rowTops[entry.file] = coordinates.positionInParent().y
                        }
                ) {
                    SoundFontEntryCard(
                        entry = entry,
                        details = details[entry.file],
                        dragging = isDragging,
                        modifier = Modifier
                            .zIndex(if (isDragging) 1f else 0f)
                            .then(
                                if (isDragging) {
                                    Modifier.offset { IntOffset(0, dragOffsetPx.roundToInt()) }
                                } else {
                                    Modifier
                                }
                            ),
                        onDragStart = {
                            if (draggingKey == null || draggingKey == entry.file) {
                                draggingKey = entry.file
                                dragOffsetPx = 0f
                                dragStepPx = measureStepPx()
                            }
                        },
                        onDragDelta = { deltaY ->
                            if (draggingKey != entry.file) return@SoundFontEntryCard
                            dragOffsetPx += deltaY
                            val step = dragStepPx
                            if (step <= 0f) return@SoundFontEntryCard
                            val threshold = step / 2f
                            var current = latestEntries.indexOfFirst { it.file == entry.file }
                            while (dragOffsetPx > threshold && current < latestEntries.lastIndex) {
                                latestOnReorder(current, current + 1)
                                dragOffsetPx -= step
                                current += 1
                            }
                            while (dragOffsetPx < -threshold && current > 0) {
                                latestOnReorder(current, current - 1)
                                dragOffsetPx += step
                                current -= 1
                            }
                        },
                        onDragEnd = ::endDrag,
                        onGainChanged = { value -> onGainChanged(entry, value) },
                        onUse = { onUse(entry) },
                        onToggle = { enabled -> onToggle(entry, enabled) },
                        onRemove = { onRemove(entry) }
                    )
                }
            }
        }

        GroupedRowCard(isFirst = false, isLast = true) {
            TextButton(
                onClick = onAddRequested,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                shape = Radius.ControlCompact,
                contentPadding = PaddingValues(vertical = 6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Add SoundFont",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun SoundFontEntryCard(
    entry: SoundFontEntry,
    details: SoundFontDetails?,
    dragging: Boolean,
    modifier: Modifier,
    onDragStart: () -> Unit,
    onDragDelta: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onGainChanged: (Int) -> Unit,
    onUse: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onRemove: () -> Unit
) {
    var menuOpen by remember(entry.file) { mutableStateOf(false) }
    val file = remember(entry.file) { File(entry.file) }
    val missing = !file.isFile

    GroupedRowCard(isFirst = false, isLast = false, modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = entry.label,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Text(
                            text = entry.formatLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (!entry.enabled) {
                            Text(
                                text = "OFF",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Text(
                        text = entry.file,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when {
                            missing -> "Not available"
                            details != null && details.presetCount > 0 ->
                                "${details.presetCount} presets, ${formatByteSize(details.sizeBytes)}"
                            details != null -> formatByteSize(details.sizeBytes)
                            else -> "Reading…"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (missing) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
                Box(
                    modifier = Modifier
                        .size(width = 34.dp, height = 34.dp)
                        .clip(Radius.Compact)
                        .pointerInput(entry.file) {
                            detectDragGestures(
                                onDragStart = { onDragStart() },
                                onDragEnd = onDragEnd,
                                onDragCancel = onDragEnd,
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    onDragDelta(dragAmount.y)
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.DragIndicator,
                        contentDescription = "Drag to change priority",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "SoundFont options",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Use this one") },
                            onClick = {
                                menuOpen = false
                                onUse()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (entry.enabled) "Disable" else "Enable") },
                            onClick = {
                                menuOpen = false
                                onToggle(!entry.enabled)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Remove") },
                            onClick = {
                                menuOpen = false
                                onRemove()
                            }
                        )
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text = "Gain", style = MaterialTheme.typography.bodySmall)
                SliderNudge(
                    value = entry.gainPercent,
                    valueRange = FluidSynthConfig.gainPercentRange,
                    step = 5,
                    label = "gain",
                    valueLabel = { "$it%" },
                    onValueChanged = onGainChanged,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp)
                )
            }
        }
    }
}
