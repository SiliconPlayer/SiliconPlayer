package com.flopster101.siliconplayer.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.flopster101.siliconplayer.ui.theme.Radius
import com.flopster101.siliconplayer.AppDefaults
import com.flopster101.siliconplayer.AppPreferenceKeys
import com.flopster101.siliconplayer.DecoderNames
import com.flopster101.siliconplayer.NativeBridge
import com.flopster101.siliconplayer.VerticalScrollbarTrack
import com.flopster101.siliconplayer.applyDecoderPriorityOrder
import com.flopster101.siliconplayer.isDecoderSupportedOnCurrentPlatform
import com.flopster101.siliconplayer.onSizeChangedDeferred
import com.flopster101.siliconplayer.platform.AppPreferences
import com.flopster101.siliconplayer.platform.LocalToastHandler
import com.flopster101.siliconplayer.rememberLazyListScrollbarDragHandler
import java.io.File

internal data class PlayWithNativeChoices(
    val claimants: List<String>,
    val disabledSupporters: List<String>,
    val allEnabled: List<String>
)

internal fun readPlayWithNativeChoices(path: String, showDisabled: Boolean): PlayWithNativeChoices {
    val claimants = NativeBridge.getDecoderClaimantsForFile(path).toList()
    val disabled = if (showDisabled) {
        NativeBridge.getDecoderExtensionSupportersForFile(path).filter { it !in claimants }
    } else emptyList()
    return PlayWithNativeChoices(
        claimants,
        disabled,
        NativeBridge.getRegisteredDecoderNames().filter(NativeBridge::isDecoderEnabled)
    )
}

internal fun promoteDecoderForFile(file: File, selected: String, prefs: AppPreferences): Boolean {
    val winner = NativeBridge.getDecoderClaimantsForFile(file.absolutePath).firstOrNull() ?: return false
    if (selected == winner) return false
    val order = NativeBridge.getRegisteredDecoderNames().toMutableList()
    if (!order.remove(selected)) return false
    val winnerIndex = order.indexOf(winner)
    if (winnerIndex < 0) return false
    order.add(winnerIndex, selected)
    applyDecoderPriorityOrder(order, prefs)
    return true
}

@Composable
private fun PlayWithOptionRow(
    label: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(start = 16.dp, top = 4.dp, bottom = 4.dp, end = 8.dp)
    ) {
        Checkbox(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (enabled) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
            }
        )
    }
}

@Composable
internal fun PlayWithDialog(
    file: File,
    prefs: AppPreferences,
    showDontAskAgain: Boolean = false,
    onPlay: () -> Unit,
    onDismiss: () -> Unit
) {
    val toastHandler = LocalToastHandler.current
    val showDisabledCores = remember(prefs) {
        prefs.getBoolean(AppPreferenceKeys.PLAY_WITH_SHOW_DISABLED_CORES, true)
    }
    val (claimants, disabledSupporters, allEnabled) = remember(file, showDisabledCores) {
        readPlayWithNativeChoices(file.absolutePath, showDisabledCores)
    }
    // The platform core is not in the native registry, so it is appended
    // last and only when the device can actually decode this file.
    val platformEnabled = remember(prefs) {
        prefs.getBoolean(
            AppPreferenceKeys.PLATFORM_DOLBY_DECODER,
            AppDefaults.OutputPipeline.platformDolbyDecoder
        )
    }
    val platformSupported = isDecoderSupportedOnCurrentPlatform(DecoderNames.PLATFORM_DOLBY)
    // Deciding this needs a header probe, so the row appears once it lands.
    var platformClaims by remember(file) { mutableStateOf(false) }
    LaunchedEffect(file, platformSupported) {
        if (platformSupported) {
            platformClaims = withContext(Dispatchers.IO) {
                NativeBridge.platformDolbyClaims(file.absolutePath)
            }
        }
    }
    val showPlatformRow = (platformEnabled || showDisabledCores) && platformSupported && platformClaims
    var showAll by remember(file) { mutableStateOf(false) }
    var alwaysPrioritize by remember(file) { mutableStateOf(false) }
    var dontAskAgain by remember(file) { mutableStateOf(false) }
    val rows = (if (showAll) allEnabled else claimants + disabledSupporters) +
        if (showPlatformRow) listOf(DecoderNames.PLATFORM_DOLBY) else emptyList()
    var selected by remember(file, showAll, showPlatformRow, platformEnabled) {
        mutableStateOf(
            if (showPlatformRow && platformEnabled) {
                DecoderNames.PLATFORM_DOLBY
            } else {
                claimants.firstOrNull()
                    ?: allEnabled.firstOrNull()
                    ?: DecoderNames.PLATFORM_DOLBY.takeIf { showPlatformRow }
            }
        )
    }
    val prioritizeAllowed = claimants.size >= 2 && selected != null && selected in claimants

    val listState = rememberLazyListState()
    var listViewportHeightPx by remember { mutableFloatStateOf(0f) }
    val lazyListLayoutInfo = listState.layoutInfo
    val visibleItems = lazyListLayoutInfo.visibleItemsInfo
    val totalItems = lazyListLayoutInfo.totalItemsCount
    val averageItemSizePx = if (visibleItems.isNotEmpty()) {
        visibleItems.map { it.size }.average().toFloat()
    } else {
        0f
    }
    val hasScrollableResults = averageItemSizePx > 0f && totalItems > visibleItems.size
    val thumbFraction = if (hasScrollableResults && listViewportHeightPx > 0f) {
        ((visibleItems.size * averageItemSizePx) / listViewportHeightPx).coerceIn(0.05f, 1f)
    } else {
        1f
    }
    val offsetFraction = if (hasScrollableResults) {
        val firstVisible = visibleItems.firstOrNull()
        val scrollRange = ((totalItems - visibleItems.size) * averageItemSizePx).coerceAtLeast(1f)
        val scrolledPx = if (firstVisible != null) {
            (firstVisible.index * averageItemSizePx + firstVisible.offset).coerceAtLeast(0f)
        } else {
            0f
        }
        (scrolledPx / scrollRange).coerceIn(0f, 1f)
    } else {
        0f
    }
    val onListDragToFraction = rememberLazyListScrollbarDragHandler(
        listState = listState,
        totalItems = totalItems,
        visibleCount = visibleItems.size,
        averageItemSizePx = averageItemSizePx
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Play with...") },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = file.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 240.dp)
                        .clip(Radius.Control)
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    if (rows.isEmpty()) {
                        Text(
                            text = "No compatible cores found.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(horizontal = 16.dp)
                        )
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .onSizeChangedDeferred { listViewportHeightPx = it.height.toFloat() }
                                .padding(start = 8.dp, top = 6.dp, bottom = 6.dp, end = 18.dp)
                        ) {
                            items(items = rows, key = { it }) { decoderName ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { selected = decoderName }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    RadioButton(
                                        selected = selected == decoderName,
                                        onClick = { selected = decoderName },
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = if (
                                            (decoderName in disabledSupporters && !showAll) ||
                                            (decoderName == DecoderNames.PLATFORM_DOLBY && !platformEnabled)
                                        ) {
                                            "$decoderName (disabled)"
                                        } else {
                                            decoderName
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        if (hasScrollableResults && listViewportHeightPx > 0f) {
                            VerticalScrollbarTrack(
                                thumbFraction = thumbFraction,
                                offsetFraction = offsetFraction,
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .width(10.dp)
                                    .fillMaxHeight(),
                                onDragFractionChanged = { onListDragToFraction(it) }
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                PlayWithOptionRow(
                    label = "Show all cores",
                    checked = showAll,
                    onCheckedChange = { showAll = it }
                )
                PlayWithOptionRow(
                    label = "Always prioritize this core",
                    checked = alwaysPrioritize && prioritizeAllowed,
                    enabled = prioritizeAllowed,
                    onCheckedChange = { alwaysPrioritize = it }
                )
                if (showDontAskAgain) {
                    PlayWithOptionRow(
                        label = "Don't ask again",
                        checked = dontAskAgain,
                        onCheckedChange = { dontAskAgain = it }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = selected != null,
                onClick = {
                    val chosen = selected ?: return@TextButton
                    if (chosen == DecoderNames.PLATFORM_DOLBY) {
                        NativeBridge.prioritizeNextOpenWith(chosen)
                    } else {
                        if (alwaysPrioritize && prioritizeAllowed) {
                            if (promoteDecoderForFile(file, chosen, prefs)) {
                                toastHandler.showToast("Prioritized $chosen for this format")
                            }
                        } else if (chosen != claimants.firstOrNull()) {
                            NativeBridge.prioritizeNextOpenWith(chosen)
                        }
                        if (platformClaims) {
                            // The platform core would otherwise claim this file.
                            NativeBridge.suppressPlatformCoreForNextOpen()
                        }
                    }
                    if (dontAskAgain) {
                        prefs.edit()
                            .putBoolean(AppPreferenceKeys.PLAY_WITH_EXTERNAL_OPEN_DIALOG, false)
                            .apply()
                    }
                    onPlay()
                }
            ) {
                Text("Play")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
