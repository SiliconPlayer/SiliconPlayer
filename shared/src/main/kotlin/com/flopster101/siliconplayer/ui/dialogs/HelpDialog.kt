package com.flopster101.siliconplayer.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.flopster101.siliconplayer.WatchDialogContainer
import com.flopster101.siliconplayer.isWatchDevice
import com.flopster101.siliconplayer.ui.theme.Radius

/**
 * Reusable help dialog for context-specific guidance opened from a help button.
 * Callers supply the title and the points to explain, so no context is baked in.
 */
@Composable
internal fun HelpDialog(
    title: String,
    points: List<String>,
    onDismiss: () -> Unit,
    confirmText: String = "Got it",
    bodyMaxHeight: Dp = 420.dp
) {
    if (isWatchDevice()) {
        WatchDialogContainer(
            title = title,
            onDismissRequest = onDismiss
        ) {
            HelpPoints(points = points)
            Spacer(modifier = Modifier.height(4.dp))
            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                shape = Radius.Control
            ) {
                Text(confirmText)
            }
        }
    } else {
        FloatingActionDialog(
            title = title,
            onDismiss = onDismiss,
            confirmText = confirmText,
            dismissText = null,
            confirmIcon = Icons.Default.Check,
            onConfirm = onDismiss,
            bodyMaxHeight = bodyMaxHeight
        ) {
            HelpPoints(points = points)
        }
    }
}

@Composable
private fun HelpPoints(points: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        points.forEach { point ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    modifier = Modifier
                        .padding(top = 7.dp)
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                )
                Text(
                    text = point,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
