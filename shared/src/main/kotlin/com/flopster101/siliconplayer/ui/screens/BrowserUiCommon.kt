package com.flopster101.siliconplayer.ui.screens

import com.flopster101.siliconplayer.ui.theme.Radius
import com.flopster101.siliconplayer.onGloballyPositionedDeferred
import com.flopster101.siliconplayer.onSizeChangedDeferred
import java.net.URLConnection
import com.flopster101.siliconplayer.platform.LocalIsWatchDevice
import com.flopster101.siliconplayer.ExportConflictAction
import com.flopster101.siliconplayer.VerticalScrollbarTrack
import com.flopster101.siliconplayer.rememberLazyListScrollbarDragHandler
import com.flopster101.siliconplayer.rememberScrollStateScrollbarDragHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.Crossfade
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.Image
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import com.flopster101.siliconplayer.trackTextInputFocus
import com.flopster101.siliconplayer.ui.icons.FileGameIcon
import com.flopster101.siliconplayer.ui.icons.FileTrackedIcon
import com.flopster101.siliconplayer.ui.icons.FileUnsupportedIcon
import com.flopster101.siliconplayer.ui.icons.FolderZipIcon
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.flopster101.siliconplayer.isWatchDevice
import com.flopster101.siliconplayer.WatchDialogContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.flopster101.siliconplayer.NativeBridge
import com.flopster101.siliconplayer.buildDecoderExtensionArtworkHintMap
import com.flopster101.siliconplayer.canonicalDecoderNameForAlias
import com.flopster101.siliconplayer.contextMenuSecondaryClick
import com.flopster101.siliconplayer.tvKeyLongPress
import com.flopster101.siliconplayer.DecoderArtworkHint
import com.flopster101.siliconplayer.decodePercentEncodedForDisplay
import com.flopster101.siliconplayer.extensionCandidatesForName
import com.flopster101.siliconplayer.formatByteCount
import com.flopster101.siliconplayer.fileMatchesSupportedExtensions
import com.flopster101.siliconplayer.inferredPrimaryExtensionForName
import com.flopster101.siliconplayer.resolveDecoderArtworkHintForFileName
import com.flopster101.siliconplayer.FilePreviewKind
import com.flopster101.siliconplayer.detectFilePreviewKind
import com.flopster101.siliconplayer.RemoteLoadPhase
import com.flopster101.siliconplayer.RemoteLoadUiState
import com.flopster101.siliconplayer.rememberDialogScrollbarAlpha
import com.flopster101.siliconplayer.ui.dialogs.dialogScrollableContentNavigation
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import java.io.File

internal enum class BrowserPageNavDirection {
    Forward,
    Backward,
    Neutral
}

private const val BROWSER_SEARCH_DEBOUNCE_MS = 1_000L

internal class BrowserSearchController {
    var isVisible by mutableStateOf(false)
        private set
    var input by mutableStateOf("")
        private set
    var debouncedQuery by mutableStateOf("")
        private set

    fun show() {
        isVisible = true
    }

    fun hide() {
        isVisible = false
        input = ""
        debouncedQuery = ""
    }

    fun onInputChange(value: String) {
        input = value
    }

    internal fun setDebouncedQuery(value: String) {
        debouncedQuery = value
    }
}

internal class BrowserSelectionController<K> {
    var isSelectionMode by mutableStateOf(false)
        private set
    var selectedKeys by mutableStateOf<Set<K>>(emptySet())
        private set
    private var rangeAnchorKey: K? by mutableStateOf(null)

    fun enterSelectionWith(key: K) {
        isSelectionMode = true
        selectedKeys = selectedKeys + key
        rangeAnchorKey = key
    }

    fun toggleSelection(key: K) {
        if (!isSelectionMode) return
        val nextSelectedKeys = if (selectedKeys.contains(key)) {
            selectedKeys - key
        } else {
            selectedKeys + key
        }
        selectedKeys = nextSelectedKeys
        rangeAnchorKey = when {
            nextSelectedKeys.isEmpty() -> null
            key in nextSelectedKeys -> key
            else -> nextSelectedKeys.firstOrNull()
        }
    }

    fun selectRangeTo(
        key: K,
        orderedKeys: List<K>
    ): Boolean {
        if (!isSelectionMode) return false
        val anchor = rangeAnchorKey ?: selectedKeys.singleOrNull() ?: return false
        val anchorIndex = orderedKeys.indexOf(anchor)
        val targetIndex = orderedKeys.indexOf(key)
        if (anchorIndex < 0 || targetIndex < 0) return false
        val start = minOf(anchorIndex, targetIndex)
        val end = maxOf(anchorIndex, targetIndex)
        val rangeSelection = orderedKeys.subList(start, end + 1).toSet()
        selectedKeys = selectedKeys + rangeSelection
        rangeAnchorKey = anchor
        return true
    }

    fun selectAll(keys: Collection<K>) {
        isSelectionMode = true
        selectedKeys = keys.toSet()
        rangeAnchorKey = keys.firstOrNull()
    }

    fun deselectAll() {
        selectedKeys = emptySet()
        rangeAnchorKey = null
    }

    fun exitSelectionMode() {
        isSelectionMode = false
        selectedKeys = emptySet()
        rangeAnchorKey = null
    }
}

@Composable
internal fun rememberIsConstrainedBrowserDevice(): Boolean {
    val isWatch = LocalIsWatchDevice.current
    return remember(isWatch) {
        isWatch || Runtime.getRuntime().availableProcessors().coerceAtLeast(1) <= 4
    }
}

@Composable
internal fun <K> rememberBrowserSelectionController(): BrowserSelectionController<K> {
    return androidx.compose.runtime.remember { BrowserSelectionController<K>() }
}

internal data class BrowserSelectionActionItem(
    val label: String,
    val icon: ImageVector? = null,
    val enabled: Boolean = true,
    val onClick: () -> Unit
)

internal enum class BrowserRemoteEntryVisualKind {
    Directory,
    ArchiveFile,
    TrackedFile,
    GameFile,
    TextFile,
    ImageFile,
    AudioFile,
    VideoFile,
    UnsupportedFile
}

internal enum class BrowserArchiveCapability {
    None,
    Browsable,
    KnownUnsupported
}

@Composable
internal fun rememberBrowserDecoderArtworkHints(): Map<String, DecoderArtworkHint> {
    return androidx.compose.runtime.remember { buildDecoderExtensionArtworkHintMap() }
}

@Composable
internal fun BrowserRemoteEntryIcon(
    visualKind: BrowserRemoteEntryVisualKind,
    tint: Color,
    modifier: Modifier = Modifier
) {
    when (visualKind) {
        BrowserRemoteEntryVisualKind.Directory -> {
            Icon(
                imageVector = Icons.Default.Folder,
                contentDescription = null,
                tint = tint,
                modifier = modifier
            )
        }

        BrowserRemoteEntryVisualKind.ArchiveFile -> {
            Icon(
                imageVector = FolderZipIcon,
                contentDescription = "Archive file",
                tint = tint,
                modifier = modifier
            )
        }

        BrowserRemoteEntryVisualKind.TrackedFile -> {
            Icon(
                imageVector = FileTrackedIcon,
                contentDescription = "Tracked file",
                tint = tint,
                modifier = modifier
            )
        }

        BrowserRemoteEntryVisualKind.GameFile -> {
            Icon(
                imageVector = FileGameIcon,
                contentDescription = "Game file",
                tint = tint,
                modifier = modifier
            )
        }

        BrowserRemoteEntryVisualKind.TextFile -> {
            Icon(
                imageVector = Icons.Default.Description,
                contentDescription = null,
                tint = tint,
                modifier = modifier
            )
        }

        BrowserRemoteEntryVisualKind.ImageFile -> {
            Icon(
                imageVector = Icons.Default.Photo,
                contentDescription = null,
                tint = tint,
                modifier = modifier
            )
        }

        BrowserRemoteEntryVisualKind.VideoFile -> {
            Icon(
                imageVector = Icons.Default.VideoFile,
                contentDescription = null,
                tint = tint,
                modifier = modifier
            )
        }

        BrowserRemoteEntryVisualKind.AudioFile -> {
            Icon(
                imageVector = Icons.Default.AudioFile,
                contentDescription = null,
                tint = tint,
                modifier = modifier
            )
        }

        BrowserRemoteEntryVisualKind.UnsupportedFile -> {
            Icon(
                imageVector = FileUnsupportedIcon,
                contentDescription = null,
                tint = tint,
                modifier = modifier
            )
        }
    }
}

internal data class BrowserExportConflictDialogState(
    val fileName: String,
    val applyToAll: Boolean,
    val onApplyToAllChange: (Boolean) -> Unit,
    val onResolve: (ExportConflictAction, Boolean) -> Unit
)

internal data class BrowserRemoteExportProgressState(
    val currentIndex: Int,
    val totalCount: Int,
    val currentFileName: String,
    val loadState: RemoteLoadUiState?
)

internal data class BrowserInfoEntry(
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long?
)

internal data class BrowserInfoField(
    val label: String,
    val value: String
)

internal fun buildBrowserInfoFields(
    entries: List<BrowserInfoEntry>,
    path: String,
    storageOrHostLabel: String,
    storageOrHost: String
): List<BrowserInfoField> {
    if (entries.isEmpty()) return emptyList()
    val single = entries.size == 1
    val fields = mutableListOf<BrowserInfoField>()
    val displayPath = decodePercentEncodedForDisplay(path) ?: path
    fields += BrowserInfoField("Path", displayPath)
    if (single) {
        fields += BrowserInfoField(
            "Filename",
            decodePercentEncodedForDisplay(entries.first().name) ?: entries.first().name
        )
    }
    fields += BrowserInfoField(
        if (single) "Size" else "Total size",
        describeSize(entries)
    )
    fields += BrowserInfoField(
        storageOrHostLabel,
        decodePercentEncodedForDisplay(storageOrHost) ?: storageOrHost
    )
    fields += BrowserInfoField(
        if (single) "Extension" else "Extensions",
        describeExtensions(entries)
    )
    fields += BrowserInfoField(
        "Compatible cores",
        describePlayableCores(entries)
    )
    return fields
}

private fun describeSize(entries: List<BrowserInfoEntry>): String {
    val singleEntry = entries.singleOrNull()
    if (singleEntry != null) {
        return if (singleEntry.isDirectory) {
            "Folder"
        } else {
            singleEntry.sizeBytes?.takeIf { it >= 0L }?.let(::formatByteCount) ?: "Unknown"
        }
    }
    val fileEntries = entries.filterNot { it.isDirectory }
    if (fileEntries.isEmpty()) return "Folders only"
    val knownSizes = fileEntries.mapNotNull { entry ->
        entry.sizeBytes?.takeIf { it >= 0L }
    }
    val unknownCount = fileEntries.size - knownSizes.size
    val knownTotal = knownSizes.sum()
    if (knownSizes.isEmpty()) return "Unknown"
    if (unknownCount <= 0) return formatByteCount(knownTotal)
    return "${formatByteCount(knownTotal)} + $unknownCount unknown"
}

private fun describeExtensions(entries: List<BrowserInfoEntry>): String {
    val singleEntry = entries.singleOrNull()
    if (singleEntry != null) {
        return extensionLabelForEntry(singleEntry)
    }
    val extensionCounts = entries
        .groupingBy(::extensionLabelForEntry)
        .eachCount()
        .toList()
        .sortedWith(
            compareBy<Pair<String, Int>> { if (it.first == "Folder") 0 else 1 }
                .thenBy { it.first.lowercase(Locale.ROOT) }
        )
    return extensionCounts.joinToString(", ") { (extension, count) ->
        "$extension ($count)"
    }
}

private fun extensionLabelForEntry(entry: BrowserInfoEntry): String {
    if (entry.isDirectory) return "Folder"
    val primary = inferredPrimaryExtensionForName(entry.name) ?: return "Unknown"
    return primary.uppercase(Locale.ROOT)
}

private fun describePlayableCores(entries: List<BrowserInfoEntry>): String {
    val candidateExtensions = entries
        .asSequence()
        .filterNot { it.isDirectory }
        .flatMap { entry -> extensionCandidatesForName(entry.name).asSequence() }
        .mapNotNull(::normalizeExtensionToken)
        .toSet()
    if (candidateExtensions.isEmpty()) return "None"

    val matchingCores = NativeBridge.getRegisteredDecoderNames()
        .asSequence()
        .map { it.trim() }
        .filter { it.isNotBlank() && NativeBridge.isDecoderEnabled(it) }
        .mapNotNull { decoderName ->
            val enabledExtensions = NativeBridge.getDecoderEnabledExtensions(decoderName)
                .asSequence()
                .mapNotNull(::normalizeExtensionToken)
                .toSet()
            val supportedExtensions = if (enabledExtensions.isNotEmpty()) {
                enabledExtensions
            } else {
                NativeBridge.getDecoderSupportedExtensions(decoderName)
                    .asSequence()
                    .mapNotNull(::normalizeExtensionToken)
                    .toSet()
            }
            if (supportedExtensions.intersect(candidateExtensions).isEmpty()) return@mapNotNull null
            DecoderMatch(
                label = canonicalDecoderNameForAlias(decoderName) ?: decoderName,
                priority = NativeBridge.getDecoderPriority(decoderName)
            )
        }
        .sortedWith(compareBy<DecoderMatch> { it.priority }.thenBy { it.label.lowercase(Locale.ROOT) })
        .map { it.label }
        .distinct()
        .toList()

    if (matchingCores.isEmpty()) return "None"
    return matchingCores.joinToString(", ")
}

private data class DecoderMatch(
    val label: String,
    val priority: Int
)

private fun normalizeExtensionToken(raw: String?): String? {
    val normalized = raw
        ?.trim()
        ?.lowercase(Locale.ROOT)
        ?.removePrefix("*.")
        ?.removePrefix(".")
        ?.takeUnless { it.isNullOrBlank() }
        ?: return null
    return normalized
}

@Composable
internal fun BrowserInfoDialog(
    title: String,
    fields: List<BrowserInfoField>,
    onDismiss: () -> Unit
) {
    val contentScrollState = rememberScrollState()
    val contentFocusRequester = remember { FocusRequester() }
    val closeButtonFocusRequester = remember { FocusRequester() }
    var contentViewportHeightPx by remember { mutableStateOf(0) }
    val scrollbarAlpha = rememberDialogScrollbarAlpha(
        enabled = true,
        scrollState = contentScrollState,
        label = "browserInfoDialogScrollbarAlpha"
    )
    val isWatch = isWatchDevice()
    LaunchedEffect(isWatch) {
        if (!isWatch) {
            runCatching { contentFocusRequester.requestFocus() }
        }
    }
    if (isWatch) {
        WatchDialogContainer(
            title = title,
            onDismissRequest = onDismiss
        ) {
            fields.forEach { field ->
                Text(
                    text = buildAnnotatedString {
                        withStyle(style = SpanStyle(fontWeight = FontWeight.SemiBold)) {
                            append("${field.label}: ")
                        }
                        append(field.value)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                shape = Radius.Control
            ) {
                Text("Close")
            }
        }
    } else {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(title) },
            text = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .onSizeChangedDeferred { contentViewportHeightPx = it.height }
                ) {
                    SelectionContainer {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .dialogScrollableContentNavigation(
                                    scrollState = contentScrollState,
                                    focusRequester = contentFocusRequester,
                                    viewportHeightPx = contentViewportHeightPx,
                                    actionFocusRequester = closeButtonFocusRequester
                                )
                                .verticalScroll(contentScrollState)
                                .padding(end = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            fields.forEach { field ->
                                Text(
                                    text = buildAnnotatedString {
                                        withStyle(style = SpanStyle(fontWeight = FontWeight.SemiBold)) {
                                            append("${field.label}: ")
                                        }
                                        append(field.value)
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    BrowserScrollStateScrollbar(
                        scrollState = contentScrollState,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 2.dp)
                            .fillMaxHeight()
                            .width(4.dp)
                            .alpha(scrollbarAlpha)
                    )
                }
            },
            confirmButton = {
                TextButton(
                    modifier = Modifier
                        .focusRequester(closeButtonFocusRequester)
                        .focusProperties {
                            up = contentFocusRequester
                        },
                    onClick = onDismiss
                ) {
                    Text("Close")
                }
            }
        )
    }
}

@Composable
internal fun BrowserTextPreviewDialog(
    fileName: String,
    textContent: String,
    onDismiss: () -> Unit
) {
    val clipboardManager = LocalClipboardManager.current
    val contentScrollState = rememberScrollState()
    val contentFocusRequester = remember { FocusRequester() }
    val closeButtonFocusRequester = remember { FocusRequester() }
    val copyButtonFocusRequester = remember { FocusRequester() }
    var contentViewportHeightPx by remember { mutableStateOf(0) }
    val scrollbarAlpha = rememberDialogScrollbarAlpha(
        enabled = true,
        scrollState = contentScrollState,
        label = "browserTextPreviewScrollbarAlpha"
    )
    val isWatch = isWatchDevice()
    LaunchedEffect(isWatch) {
        if (!isWatch) {
            runCatching { contentFocusRequester.requestFocus() }
        }
    }
    if (isWatch) {
        WatchDialogContainer(
            title = decodePercentEncodedForDisplay(fileName) ?: fileName,
            onDismissRequest = onDismiss
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                shape = Radius.ControlCompact
            ) {
                SelectionContainer {
                    Text(
                        text = textContent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            FilledTonalButton(
                onClick = {
                    clipboardManager.setText(AnnotatedString(textContent))
                },
                modifier = Modifier.fillMaxWidth(),
                shape = Radius.Control
            ) {
                Text("Copy all")
            }
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Close")
            }
        }
    } else {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(text = decodePercentEncodedForDisplay(fileName) ?: fileName) },
            text = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .onSizeChangedDeferred { contentViewportHeightPx = it.height }
                ) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .dialogScrollableContentNavigation(
                                scrollState = contentScrollState,
                                focusRequester = contentFocusRequester,
                                viewportHeightPx = contentViewportHeightPx,
                                actionFocusRequester = closeButtonFocusRequester
                            )
                            .verticalScroll(contentScrollState)
                            .padding(end = 10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                        shape = Radius.ControlCompact
                    ) {
                        SelectionContainer {
                            Text(
                                text = textContent,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    BrowserScrollStateScrollbar(
                        scrollState = contentScrollState,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 2.dp)
                            .fillMaxHeight()
                            .width(4.dp)
                            .alpha(scrollbarAlpha)
                    )
                }
            },
            confirmButton = {
                TextButton(
                    modifier = Modifier
                        .focusRequester(copyButtonFocusRequester)
                        .focusProperties {
                            up = contentFocusRequester
                            left = closeButtonFocusRequester
                        },
                    onClick = {
                        clipboardManager.setText(AnnotatedString(textContent))
                    }
                ) {
                    Text("Copy all")
                }
            },
            dismissButton = {
                TextButton(
                    modifier = Modifier
                        .focusRequester(closeButtonFocusRequester)
                        .focusProperties {
                            up = contentFocusRequester
                            right = copyButtonFocusRequester
                        },
                    onClick = onDismiss
                ) {
                    Text("Close")
                }
            }
        )
    }
}

@Composable
internal fun BrowserImagePreviewDialog(
    fileName: String,
    imageFile: File,
    onDismiss: () -> Unit
) {
    var imageBitmap by androidx.compose.runtime.remember(imageFile.absolutePath) {
        mutableStateOf<ImageBitmap?>(null)
    }
    var isLoaded by androidx.compose.runtime.remember(imageFile.absolutePath) {
        mutableStateOf(false)
    }
    val thumbnailLoader = com.flopster101.siliconplayer.platform.LocalArtworkThumbnailLoader.current
    LaunchedEffect(imageFile.absolutePath) {
        imageBitmap = withContext(Dispatchers.IO) {
            thumbnailLoader.load(imageFile.absolutePath)
        }
        isLoaded = true
    }

    var scale by androidx.compose.runtime.remember(imageFile.absolutePath) { mutableStateOf(1f) }
    var offset by androidx.compose.runtime.remember(imageFile.absolutePath) { mutableStateOf(Offset.Zero) }
    val imageAspectRatio = remember(imageBitmap) {
        val bitmap = imageBitmap ?: return@remember 1f
        val width = bitmap.width.toFloat()
        val height = bitmap.height.toFloat()
        if (width <= 0f || height <= 0f) 1f else (width / height).coerceIn(0.4f, 2.5f)
    }
    if (isWatchDevice()) {
        WatchDialogContainer(
            title = decodePercentEncodedForDisplay(fileName) ?: fileName,
            onDismissRequest = onDismiss
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(imageAspectRatio)
                    .clip(Radius.ControlCompact)
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)),
                contentAlignment = Alignment.Center
            ) {
                when {
                    !isLoaded -> {
                        CircularProgressIndicator()
                    }
                    imageBitmap == null -> {
                        Text(
                            text = "Unable to load image preview.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    else -> {
                        Image(
                            bitmap = imageBitmap ?: return@Box,
                            contentDescription = null,
                            modifier = Modifier
                                .fillMaxSize()
                                .clipToBounds()
                                .pointerInput(imageFile.absolutePath) {
                                    detectTransformGestures { _, pan, zoom, _ ->
                                        val nextScale = (scale * zoom).coerceIn(1f, 5f)
                                        scale = nextScale
                                        offset = if (nextScale <= 1.01f) {
                                            Offset.Zero
                                        } else {
                                            offset + pan
                                        }
                                    }
                                }
                                .graphicsLayer(
                                    scaleX = scale,
                                    scaleY = scale,
                                    translationX = offset.x,
                                    translationY = offset.y
                                )
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                shape = Radius.Control
            ) {
                Text("Close")
            }
        }
    } else {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(text = decodePercentEncodedForDisplay(fileName) ?: fileName) },
            text = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(imageAspectRatio)
                        .heightIn(min = 180.dp, max = 420.dp)
                        .clip(Radius.ControlCompact)
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        !isLoaded -> {
                            CircularProgressIndicator()
                        }
                        imageBitmap == null -> {
                            Text(
                                text = "Unable to load image preview.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        else -> {
                            Image(
                                bitmap = imageBitmap ?: return@Box,
                                contentDescription = null,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clipToBounds()
                                    .pointerInput(imageFile.absolutePath) {
                                        detectTransformGestures { _, pan, zoom, _ ->
                                            val nextScale = (scale * zoom).coerceIn(1f, 5f)
                                            scale = nextScale
                                            offset = if (nextScale <= 1.01f) {
                                                Offset.Zero
                                            } else {
                                                offset + pan
                                            }
                                        }
                                    }
                                    .graphicsLayer(
                                        scaleX = scale,
                                        scaleY = scale,
                                        translationX = offset.x,
                                        translationY = offset.y
                                    )
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onDismiss) {
                    Text("Close")
                }
            }
        )
    }
}

@Composable
private fun BrowserScrollStateScrollbar(
    scrollState: ScrollState,
    modifier: Modifier = Modifier
) {
    val maxScrollPx = scrollState.maxValue.toFloat()
    if (maxScrollPx <= 0f) return

    val dragToFraction = rememberScrollStateScrollbarDragHandler(scrollState)
    BoxWithConstraints(
        modifier = modifier
    ) {
        val viewportPx = with(LocalDensity.current) { maxHeight.toPx() }.coerceAtLeast(1f)
        val contentPx = (viewportPx + maxScrollPx).coerceAtLeast(viewportPx)
        val thumbHeightFraction = (viewportPx / contentPx).coerceIn(0.08f, 1f)
        val offsetFraction = (scrollState.value.toFloat() / maxScrollPx).coerceIn(0f, 1f)
        VerticalScrollbarTrack(
            thumbFraction = thumbHeightFraction,
            offsetFraction = offsetFraction,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxSize(),
            onDragFractionChanged = dragToFraction
        )
    }
}

@Composable
internal fun BrowserExportConflictDialog(
    state: BrowserExportConflictDialogState
) {
    if (isWatchDevice()) {
        WatchDialogContainer(
            title = "File exists",
            onDismissRequest = {}
        ) {
            Text(
                text = "\"${state.fileName}\" already exists in destination.",
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(Radius.Control)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .clickable { state.onApplyToAllChange(!state.applyToAll) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = state.applyToAll,
                    onCheckedChange = state.onApplyToAllChange
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Apply to all",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Button(
                onClick = {
                    state.onResolve(ExportConflictAction.Overwrite, state.applyToAll)
                },
                modifier = Modifier.fillMaxWidth(),
                shape = Radius.Control
            ) {
                Text("Overwrite")
            }
            FilledTonalButton(
                onClick = {
                    state.onResolve(ExportConflictAction.Skip, state.applyToAll)
                },
                modifier = Modifier.fillMaxWidth(),
                shape = Radius.Control
            ) {
                Text("Skip")
            }
            TextButton(
                onClick = {
                    state.onResolve(ExportConflictAction.Cancel, state.applyToAll)
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Cancel")
            }
        }
    } else {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("File already exists") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "\"${state.fileName}\" already exists in the destination folder.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { state.onApplyToAllChange(!state.applyToAll) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = state.applyToAll,
                            onCheckedChange = state.onApplyToAllChange
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Apply to all",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        state.onResolve(ExportConflictAction.Overwrite, state.applyToAll)
                    }
                ) {
                    Text("Overwrite")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            state.onResolve(ExportConflictAction.Skip, state.applyToAll)
                        }
                    ) {
                        Text("Skip")
                    }
                    TextButton(
                        onClick = {
                            state.onResolve(ExportConflictAction.Cancel, state.applyToAll)
                        }
                    ) {
                        Text("Cancel")
                    }
                }
            }
        )
    }
}

@Composable
internal fun BrowserRemoteExportProgressDialog(
    state: BrowserRemoteExportProgressState,
    onCancel: () -> Unit
) {
    if (isWatchDevice()) {
        WatchDialogContainer(
            title = "Downloading",
            onDismissRequest = {}
        ) {
            Text(
                text = "File ${state.currentIndex} of ${state.totalCount}",
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = decodePercentEncodedForDisplay(state.currentFileName) ?: state.currentFileName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            val loadState = state.loadState
            val phaseText = when (loadState?.phase) {
                RemoteLoadPhase.Connecting -> "Connecting..."
                RemoteLoadPhase.Downloading -> "Downloading..."
                RemoteLoadPhase.Opening -> "Preparing..."
                null -> "Preparing..."
            }
            Text(
                text = phaseText,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            if (loadState == null || loadState.indeterminate) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            } else {
                val progress = (loadState.percent ?: 0).coerceIn(0, 100) / 100f
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            loadState?.let { progressState ->
                val downloadedLabel = formatByteCount(progressState.downloadedBytes)
                val sizeLabel = progressState.totalBytes?.let { total ->
                    "$downloadedLabel / ${formatByteCount(total)}"
                } ?: downloadedLabel
                Text(
                    text = sizeLabel,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                progressState.percent?.let { percent ->
                    Text(
                        text = "$percent%",
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                progressState.bytesPerSecond?.takeIf { it > 0L }?.let { speed ->
                    Text(
                        text = "${formatByteCount(speed)}/s",
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Button(
                onClick = onCancel,
                modifier = Modifier.fillMaxWidth(),
                shape = Radius.Control
            ) {
                Text("Cancel")
            }
        }
    } else {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Downloading files") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "File ${state.currentIndex} of ${state.totalCount}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = decodePercentEncodedForDisplay(state.currentFileName) ?: state.currentFileName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val loadState = state.loadState
                    val phaseText = when (loadState?.phase) {
                        RemoteLoadPhase.Connecting -> "Connecting..."
                        RemoteLoadPhase.Downloading -> "Downloading..."
                        RemoteLoadPhase.Opening -> "Preparing..."
                        null -> "Preparing..."
                    }
                    Text(phaseText)
                    if (loadState == null || loadState.indeterminate) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    } else {
                        val progress = (loadState.percent ?: 0).coerceIn(0, 100) / 100f
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    loadState?.let { progressState ->
                        val downloadedLabel = formatByteCount(progressState.downloadedBytes)
                        val sizeLabel = progressState.totalBytes?.let { total ->
                            "$downloadedLabel / ${formatByteCount(total)}"
                        } ?: downloadedLabel
                        Text(
                            text = sizeLabel,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        progressState.percent?.let { percent ->
                            Text(
                                text = "$percent%",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        progressState.bytesPerSecond?.takeIf { it > 0L }?.let { speed ->
                            Text(
                                text = "${formatByteCount(speed)}/s",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onCancel) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
internal fun rememberBrowserSearchController(): BrowserSearchController {
    val controller = androidx.compose.runtime.remember { BrowserSearchController() }
    LaunchedEffect(controller.isVisible, controller.input) {
        if (!controller.isVisible) {
            controller.setDebouncedQuery("")
            return@LaunchedEffect
        }
        delay(BROWSER_SEARCH_DEBOUNCE_MS)
        controller.setDebouncedQuery(controller.input.trim())
    }
    return controller
}

internal fun matchesBrowserSearchQuery(
    candidate: String,
    query: String
): Boolean {
    if (query.isBlank()) return true
    return candidate.contains(query, ignoreCase = true)
}

internal fun browserArchiveCapabilityForName(name: String): BrowserArchiveCapability {
    val extension = inferredPrimaryExtensionForName(name)
        ?.lowercase(Locale.ROOT)
        ?: return BrowserArchiveCapability.None
    return when {
        extension in BROWSABLE_ARCHIVE_EXTENSIONS -> BrowserArchiveCapability.Browsable
        extension in KNOWN_ARCHIVE_EXTENSIONS -> BrowserArchiveCapability.KnownUnsupported
        else -> BrowserArchiveCapability.None
    }
}

internal fun isBrowsableArchiveName(name: String): Boolean {
    return browserArchiveCapabilityForName(name) == BrowserArchiveCapability.Browsable
}

internal fun shouldShowRemoteBrowserEntry(
    name: String,
    isDirectory: Boolean,
    supportedExtensions: Set<String>,
    showUnsupportedFiles: Boolean = false,
    showPreviewFiles: Boolean = true,
    showHiddenFilesAndFolders: Boolean = false,
    isHiddenHint: Boolean = false
): Boolean {
    val isHiddenName = name.startsWith(".")
    if (!showHiddenFilesAndFolders && (isHiddenHint || isHiddenName)) return false
    if (isDirectory) return true
    if (browserArchiveCapabilityForName(name) != BrowserArchiveCapability.None) return true
    if (showPreviewFiles && browserPreviewKindForName(name) != null) return true
    return showUnsupportedFiles || fileMatchesSupportedExtensions(File(name), supportedExtensions)
}

internal fun browserRemoteEntryVisualKind(
    name: String,
    isDirectory: Boolean,
    supportedExtensions: Set<String>,
    decoderExtensionArtworkHints: Map<String, DecoderArtworkHint> = emptyMap()
): BrowserRemoteEntryVisualKind {
    if (isDirectory) return BrowserRemoteEntryVisualKind.Directory
    if (browserArchiveCapabilityForName(name) != BrowserArchiveCapability.None) {
        return BrowserRemoteEntryVisualKind.ArchiveFile
    }
    val decoderArtworkHint = resolveDecoderArtworkHintForFileName(name, decoderExtensionArtworkHints)
    if (decoderArtworkHint == DecoderArtworkHint.TrackedFile) {
        return BrowserRemoteEntryVisualKind.TrackedFile
    }
    if (decoderArtworkHint == DecoderArtworkHint.GameFile) {
        return BrowserRemoteEntryVisualKind.GameFile
    }
    when (browserPreviewKindForName(name)) {
        FilePreviewKind.Text -> return BrowserRemoteEntryVisualKind.TextFile
        FilePreviewKind.Image -> return BrowserRemoteEntryVisualKind.ImageFile
        null -> Unit
    }
    val extension = inferredPrimaryExtensionForName(name)?.lowercase(Locale.ROOT)
    val mimeType = extension
        ?.let { ext -> runCatching { URLConnection.guessContentTypeFromName("file.$ext") }.getOrNull() }
        .orEmpty()
        .lowercase(Locale.ROOT)
    return if (
        mimeType.startsWith("video/") ||
        (extension != null && extension in REMOTE_FALLBACK_VIDEO_EXTENSIONS)
    ) {
        BrowserRemoteEntryVisualKind.VideoFile
    } else if (fileMatchesSupportedExtensions(File(name), supportedExtensions)) {
        BrowserRemoteEntryVisualKind.AudioFile
    } else {
        BrowserRemoteEntryVisualKind.UnsupportedFile
    }
}

internal fun browserPreviewKindForName(name: String): FilePreviewKind? {
    return detectFilePreviewKind(name)
}

private val REMOTE_FALLBACK_VIDEO_EXTENSIONS = setOf(
    "3g2", "3gp", "asf", "avi", "divx", "f4v", "flv", "m2ts", "m2v", "m4v",
    "mkv", "mov", "mp4", "mpeg", "mpg", "mts", "ogm", "ogv", "rm", "rmvb",
    "ts", "vob", "webm", "wmv"
)

private val BROWSABLE_ARCHIVE_EXTENSIONS = setOf(
    "zip"
)

private val KNOWN_ARCHIVE_EXTENSIONS = setOf(
    "zip",
    "7z",
    "rar",
    "tar",
    "gz",
    "bz2",
    "xz",
    "lz",
    "lzma",
    "zst",
    "lha",
    "lzh"
)


internal fun browserPageContentTransform(
    navDirection: BrowserPageNavDirection
): ContentTransform {
    val forward = navDirection == BrowserPageNavDirection.Forward
    val backward = navDirection == BrowserPageNavDirection.Backward
    val enterOffset = when {
        forward -> { width: Int -> width / 2 }
        backward -> { width: Int -> -width / 4 }
        else -> { _: Int -> 0 }
    }
    val exitOffset = when {
        forward -> { width: Int -> -width / 5 }
        backward -> { width: Int -> width / 3 }
        else -> { _: Int -> 0 }
    }
    return (
        slideInHorizontally(
            initialOffsetX = enterOffset,
            animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
        ) +
            fadeIn(
                animationSpec = tween(
                    durationMillis = 180,
                    delayMillis = if (forward || backward) 40 else 0,
                    easing = LinearOutSlowInEasing
                )
            )
        ) togetherWith (
        slideOutHorizontally(
            targetOffsetX = exitOffset,
            animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing)
        ) +
            fadeOut(animationSpec = tween(durationMillis = 120, easing = FastOutLinearInEasing))
        )
}

internal fun browserContentTransform(
    navDirection: BrowserPageNavDirection,
    loadingTransition: Boolean,
    loadingPageEnabled: Boolean = true
): ContentTransform {
    return if (loadingTransition && loadingPageEnabled) {
        browserLoadingContentTransform()
    } else {
        browserPageContentTransform(navDirection)
    }
}

internal fun browserLoadingContentTransform(): ContentTransform {
    return (
        fadeIn(animationSpec = tween(durationMillis = 170, easing = LinearOutSlowInEasing)) +
            slideInVertically(
                initialOffsetY = { fullHeight -> fullHeight / 14 },
                animationSpec = tween(durationMillis = 190, easing = FastOutSlowInEasing)
            )
        ) togetherWith (
        fadeOut(animationSpec = tween(durationMillis = 120, easing = FastOutLinearInEasing)) +
            slideOutVertically(
                targetOffsetY = { fullHeight -> -fullHeight / 16 },
                animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing)
            )
        )
}

@Composable
internal fun BrowserLoadingCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    logLines: List<String>,
    waitingLine: String,
    primaryActionLabel: String? = null,
    primaryActionEnabled: Boolean = true,
    onPrimaryAction: (() -> Unit)? = null,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null
) {
    val logListState = rememberLazyListState()
    LaunchedEffect(logLines.size) {
        if (logLines.isNotEmpty()) {
            logListState.animateScrollToItem(logLines.lastIndex)
        }
    }

    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = Radius.ControlCompact
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(108.dp)
                    .background(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = Radius.ControlCompact
                    )
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                if (logLines.isEmpty()) {
                    Text(
                        text = waitingLine,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        state = logListState,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(logLines.size, key = { index -> "$index:${logLines[index]}" }) { index ->
                            Text(
                                text = logLines[index],
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
            if (
                (primaryActionLabel != null && onPrimaryAction != null) ||
                (secondaryActionLabel != null && onSecondaryAction != null)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    if (primaryActionLabel != null && onPrimaryAction != null) {
                        TextButton(
                            onClick = onPrimaryAction,
                            enabled = primaryActionEnabled
                        ) {
                            Text(primaryActionLabel)
                        }
                    }
                    if (secondaryActionLabel != null && onSecondaryAction != null) {
                        TextButton(onClick = onSecondaryAction) {
                            Text(secondaryActionLabel)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BrowserToolbarSubtitle(
    subtitle: String,
    modifier: Modifier = Modifier
) {
    Crossfade(targetState = subtitle, label = "browserToolbarSubtitle") { text ->
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier.fillMaxWidth()
        )
    }
}

@Composable
internal fun BrowserToolbarPathRow(
    icon: ImageVector,
    subtitle: String,
    contentStartPadding: Dp = 6.dp,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = contentStartPadding),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        BrowserToolbarSubtitle(
            subtitle = subtitle,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
internal fun BrowserToolbarSelectorLabel(
    expanded: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    label: String = "File Browser",
    enabled: Boolean = true,
    focusRequester: FocusRequester? = null
) {
    val focusModifier = if (focusRequester != null) {
        Modifier.focusRequester(focusRequester)
    } else {
        Modifier
    }
    Row(
        modifier = modifier
            .then(focusModifier)
            .clip(Radius.Small)
            .tvKeyLongPress(if (enabled) onLongClick else null)
            .contextMenuSecondaryClick(if (enabled) onLongClick else null)
            .combinedClickable(
                enabled = enabled,
                onClick = onClick,
                onLongClick = onLongClick
            )
            .focusable(enabled = enabled)
            .padding(horizontal = 6.dp, vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall
        )
        Icon(
            imageVector = Icons.Default.KeyboardArrowDown,
            contentDescription = if (expanded) "Collapse selector" else "Expand selector",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
internal fun BrowserToolbarSearchButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    IconButton(
        onClick = onClick,
        modifier = modifier.size(48.dp)
    ) {
        Icon(
            imageVector = Icons.Default.Search,
            contentDescription = "Search this folder",
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
internal fun BrowserToolbarRefreshButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    IconButton(
        onClick = onClick,
        modifier = modifier.size(48.dp)
    ) {
        Icon(
            imageVector = Icons.Default.Refresh,
            contentDescription = "Refresh",
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
internal fun BrowserSelectionToolbarControls(
    visible: Boolean,
    canSelectAny: Boolean,
    onSelectAll: () -> Unit,
    onDeselectAll: () -> Unit,
    actionItems: List<BrowserSelectionActionItem>,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!visible) return

    var showSelectionToggleMenu by androidx.compose.runtime.remember(visible) { mutableStateOf(false) }
    var showSelectionActionsMenu by androidx.compose.runtime.remember(visible) { mutableStateOf(false) }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onCancel,
            modifier = Modifier.size(48.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Cancel selection mode",
                modifier = Modifier.size(20.dp)
            )
        }

        Box {
            IconButton(
                onClick = { showSelectionActionsMenu = true },
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.MoreVert,
                    contentDescription = "Selection actions",
                    modifier = Modifier.size(20.dp)
                )
            }
            DropdownMenu(
                expanded = showSelectionActionsMenu,
                onDismissRequest = { showSelectionActionsMenu = false }
            ) {
                actionItems.forEach { actionItem ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = actionItem.label,
                                style = MaterialTheme.typography.bodyLarge
                            )
                        },
                        leadingIcon = actionItem.icon?.let { iconVector ->
                            {
                                Icon(
                                    imageVector = iconVector,
                                    contentDescription = null,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        },
                        contentPadding = PaddingValues(start = 14.dp, end = 18.dp),
                        colors = MenuDefaults.itemColors(
                            textColor = MaterialTheme.colorScheme.onSurface,
                            leadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            disabledTextColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                            disabledLeadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                        ),
                        enabled = actionItem.enabled,
                        onClick = {
                            showSelectionActionsMenu = false
                            actionItem.onClick()
                        }
                    )
                }
                if (actionItems.isEmpty()) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = "Info",
                                style = MaterialTheme.typography.bodyLarge
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                modifier = Modifier.size(22.dp)
                            )
                        },
                        contentPadding = PaddingValues(start = 14.dp, end = 18.dp),
                        colors = MenuDefaults.itemColors(
                            textColor = MaterialTheme.colorScheme.onSurface,
                            leadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        enabled = false,
                        onClick = {}
                    )
                }
            }
        }

        Box {
            IconButton(
                onClick = { showSelectionToggleMenu = true },
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.SelectAll,
                    contentDescription = "Selection toggles",
                    modifier = Modifier.size(20.dp)
                )
            }
            DropdownMenu(
                expanded = showSelectionToggleMenu,
                onDismissRequest = { showSelectionToggleMenu = false }
            ) {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = "Select all",
                            style = MaterialTheme.typography.bodyLarge
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.SelectAll,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp)
                        )
                    },
                    contentPadding = PaddingValues(start = 14.dp, end = 18.dp),
                    colors = MenuDefaults.itemColors(
                        textColor = MaterialTheme.colorScheme.onSurface,
                        leadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        disabledTextColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                        disabledLeadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                    ),
                    enabled = canSelectAny,
                    onClick = {
                        showSelectionToggleMenu = false
                        onSelectAll()
                    }
                )
                DropdownMenuItem(
                    text = {
                        Text(
                            text = "Deselect all",
                            style = MaterialTheme.typography.bodyLarge
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp)
                        )
                    },
                    contentPadding = PaddingValues(start = 14.dp, end = 18.dp),
                    colors = MenuDefaults.itemColors(
                        textColor = MaterialTheme.colorScheme.onSurface,
                        leadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                    onClick = {
                        showSelectionToggleMenu = false
                        onDeselectAll()
                    }
                )
            }
        }
    }
}

@Composable
internal fun BrowserSearchToolbarRow(
    visible: Boolean,
    queryInput: String,
    onQueryInputChanged: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut()
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = queryInput,
                    onValueChange = onQueryInputChanged,
                    modifier = Modifier.weight(1f).trackTextInputFocus(),
                    singleLine = true,
                    label = { Text("Search this folder") }
                )
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .padding(start = 6.dp)
                        .size(40.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close search",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
internal fun BrowserSearchNoResultsCard(
    query: String,
    modifier: Modifier = Modifier
) {
    ElevatedCard(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "No results",
                style = MaterialTheme.typography.titleSmall
            )
            Text(
                text = "No entries match \"$query\"",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Start
            )
        }
    }
}

private data class BrowserScrollbarSnapshot(
    val totalItems: Int,
    val visibleCount: Int,
    val averageItemSizePx: Float,
    val firstVisibleItemIndex: Int,
    val firstVisibleItemScrollOffset: Int,
    val canScrollBackward: Boolean,
    val canScrollForward: Boolean
)

@Composable
internal fun BrowserLazyListScrollbar(
    listState: LazyListState,
    modifier: Modifier = Modifier,
    onDragActiveChanged: ((Boolean) -> Unit)? = null
) {
    val snapshot by remember(listState) {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val visibleItems = layoutInfo.visibleItemsInfo
            val totalItems = layoutInfo.totalItemsCount
            if (visibleItems.isEmpty() || totalItems <= 0) {
                null
            } else {
                val averageItemSizePx = visibleItems
                    .firstOrNull { it.size > 0 }
                    ?.size
                    ?.toFloat()
                    ?.coerceAtLeast(1f)
                    ?: 1f
                BrowserScrollbarSnapshot(
                    totalItems = totalItems,
                    visibleCount = visibleItems.size,
                    averageItemSizePx = averageItemSizePx,
                    firstVisibleItemIndex = listState.firstVisibleItemIndex,
                    firstVisibleItemScrollOffset = listState.firstVisibleItemScrollOffset,
                    canScrollBackward = listState.canScrollBackward,
                    canScrollForward = listState.canScrollForward
                )
            }
        }
    }

    val current = snapshot ?: return
    if (
        !current.canScrollBackward &&
        !current.canScrollForward &&
        current.visibleCount >= current.totalItems
    ) {
        return
    }

    val dragToFraction = rememberLazyListScrollbarDragHandler(
        listState = listState,
        totalItems = current.totalItems,
        visibleCount = current.visibleCount,
        averageItemSizePx = current.averageItemSizePx
    )

    BoxWithConstraints(
        modifier = modifier
    ) {
        val viewportPx = with(LocalDensity.current) { maxHeight.toPx() }.coerceAtLeast(1f)
        val estimatedContentPx =
            (current.averageItemSizePx * current.totalItems.toFloat()).coerceAtLeast(viewportPx)
        val thumbHeightFraction = (viewportPx / estimatedContentPx).coerceIn(0.08f, 1f)
        val absoluteScrollPx = (
            (current.firstVisibleItemIndex.toFloat() * current.averageItemSizePx) +
                current.firstVisibleItemScrollOffset.toFloat()
            ).coerceAtLeast(0f)
        val maxScrollPx = (estimatedContentPx - viewportPx).coerceAtLeast(1f)
        val offsetFraction = (absoluteScrollPx / maxScrollPx).coerceIn(0f, 1f)
        VerticalScrollbarTrack(
            thumbFraction = thumbHeightFraction,
            offsetFraction = offsetFraction,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .width(20.dp)
                .fillMaxHeight(),
            onDragFractionChanged = dragToFraction,
            onDragActiveChanged = onDragActiveChanged
        )
    }
}

internal val BROWSER_ICON_BOX_SIZE = 38.dp
internal val BROWSER_ICON_GLYPH_SIZE = 26.dp

@Composable
internal fun remoteAuthDialogTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    focusedBorderColor = MaterialTheme.colorScheme.primary,
    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
)

@Composable
internal fun BrowserParentDirectoryRow(
    isWatch: Boolean = false,
    onClick: () -> Unit
) {
    val rowShape = Radius.row(isWatch)
    val rowBackground = if (isWatch) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surface.copy(alpha = 0f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(rowBackground)
            .clickable(onClick = onClick)
            .padding(horizontal = if (isWatch) 10.dp else 16.dp, vertical = if (isWatch) 6.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(if (isWatch) 32.dp else BROWSER_ICON_BOX_SIZE),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = Radius.chip(isWatch, wide = true)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Folder,
                    contentDescription = "Parent directory",
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(if (isWatch) 16.dp else BROWSER_ICON_GLYPH_SIZE)
                )
            }
        }
        Spacer(modifier = Modifier.width(if (isWatch) 10.dp else 16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "..",
                style = if (isWatch) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyLarge,
                maxLines = 1
            )
            Text(
                text = "Parent directory",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun BrowserInfoCard(
    title: String,
    subtitle: String
) {
    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

internal fun inferBrowserFormatLabel(name: String): String {
    val ext = inferredPrimaryExtensionForName(name)
    return ext?.uppercase(Locale.ROOT) ?: "Unknown"
}

internal fun readRemoteTextPreviewContent(
    file: File,
    maxBytes: Int = 512 * 1024
): String? {
    if (!file.exists() || !file.isFile) return null
    return runCatching {
        val bytes = file.inputStream().use { input ->
            val buffer = ByteArray(maxBytes + 1)
            var totalRead = 0
            while (totalRead < buffer.size) {
                val read = input.read(buffer, totalRead, buffer.size - totalRead)
                if (read <= 0) break
                totalRead += read
            }
            buffer.copyOf(totalRead)
        }
        val wasTruncated = bytes.size > maxBytes
        val previewBytes = if (wasTruncated) bytes.copyOf(maxBytes) else bytes
        val text = previewBytes.toString(Charsets.UTF_8)
        if (wasTruncated) {
            "$text\n\n[Preview truncated at ${maxBytes / 1024} KB]"
        } else {
            text
        }
    }.getOrNull()
}

@Composable
internal fun MenuSectionDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
    )
}
