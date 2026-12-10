package com.flopster101.siliconplayer.ui.dialogs

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.flopster101.siliconplayer.ui.theme.Radius
import com.flopster101.siliconplayer.adaptiveDialogModifier
import com.flopster101.siliconplayer.adaptiveDialogProperties

private const val DEFAULT_SYSTEM_PICKER_DESCRIPTION =
    "Browse using Android's system document picker (SAF)"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FilePickerChoiceSheet(
    title: String = "Select File Picker",
    subtitle: String? = "Choose how to browse for files",
    systemPickerDescription: String = DEFAULT_SYSTEM_PICKER_DESCRIPTION,
    onSelectSaf: () -> Unit,
    onSelectBuiltIn: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        FilePickerChoiceContent(
            title = title,
            subtitle = subtitle,
            systemPickerDescription = systemPickerDescription,
            onSelectSaf = onSelectSaf,
            onSelectBuiltIn = onSelectBuiltIn,
            onDismiss = onDismiss,
            showCloseButton = false
        )
    }
}

@Composable
internal fun FilePickerChoiceDialog(
    title: String = "Select File Picker",
    subtitle: String? = "Choose how to browse for files",
    systemPickerDescription: String = DEFAULT_SYSTEM_PICKER_DESCRIPTION,
    onSelectSaf: () -> Unit,
    onSelectBuiltIn: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = adaptiveDialogProperties()
    ) {
        Card(
            modifier = adaptiveDialogModifier(),
            shape = Radius.Dialog
        ) {
            FilePickerChoiceContent(
                title = title,
                subtitle = subtitle,
                systemPickerDescription = systemPickerDescription,
                onSelectSaf = onSelectSaf,
                onSelectBuiltIn = onSelectBuiltIn,
                onDismiss = onDismiss,
                showCloseButton = true
            )
        }
    }
}

@Composable
private fun FilePickerChoiceContent(
    title: String,
    subtitle: String?,
    systemPickerDescription: String,
    onSelectSaf: () -> Unit,
    onSelectBuiltIn: () -> Unit,
    onDismiss: () -> Unit,
    showCloseButton: Boolean
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 24.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (showCloseButton) {
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close"
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FilePickerOptionCard(
                title = "Built-in file picker",
                description = "Browse folders and storage using SiliconPlayer's internal browser",
                icon = Icons.Default.Folder,
                onClick = onSelectBuiltIn
            )
            FilePickerOptionCard(
                title = "System file picker",
                description = systemPickerDescription,
                icon = Icons.Default.PhoneAndroid,
                onClick = onSelectSaf
            )
        }
    }
}

@Composable
private fun FilePickerOptionCard(
    title: String,
    description: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(Radius.Card)
            .clickable(onClick = onClick),
        shape = Radius.Card,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                modifier = Modifier.size(44.dp),
                shape = Radius.ControlCompact,
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
