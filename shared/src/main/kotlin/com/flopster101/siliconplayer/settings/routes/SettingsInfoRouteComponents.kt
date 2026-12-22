package com.flopster101.siliconplayer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.flopster101.siliconplayer.platform.LocalIsWatchDevice
import com.flopster101.siliconplayer.platform.LocalAppVersionInfo
import com.flopster101.siliconplayer.ui.icons.AboutAppIconColor
import com.flopster101.siliconplayer.ui.icons.AboutAppIconMonochrome
import com.flopster101.siliconplayer.ui.icons.BalanceIcon
import com.flopster101.siliconplayer.ui.icons.GithubIcon

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AboutSettingsBody(
    useMonet: Boolean
) {
    val uriHandler = LocalUriHandler.current
    val versionInfo = LocalAppVersionInfo.current
    val isWatch = LocalIsWatchDevice.current
    val versionLabel = listOf(
        "v${versionInfo.versionName}",
        versionInfo.platform.replaceFirstChar { it.uppercase() }
    ).filter { it.isNotBlank() }.joinToString(" · ")
    val buildLabel = listOf(versionInfo.abiOrArch, versionInfo.gitSha)
        .filter { it.isNotBlank() }
        .joinToString(" · ")
    var selectedAboutEntry by remember { mutableStateOf<AboutEntity?>(null) }
    var showAppLicense by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            )
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AboutAppIcon(useMonet = useMonet)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Silicon Player",
                            style = if (isWatch) MaterialTheme.typography.titleMedium
                            else MaterialTheme.typography.headlineSmall
                        )
                        Text(
                            text = versionLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (buildLabel.isNotBlank()) {
                            Text(
                                text = buildLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "Open-source, multi-format chiptune, tracker and modern music player.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    AboutActionButton(
                        icon = GithubIcon,
                        label = "GitHub",
                        onClick = {
                            uriHandler.openUri("https://github.com/SiliconPlayer/SiliconPlayer")
                        }
                    )
                    AboutActionButton(
                        icon = BalanceIcon,
                        label = "GPL v3",
                        onClick = { showAppLicense = true }
                    )
                }
            }
        }

        Text(
            text = "Open-source components",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .padding(start = 16.dp, top = 24.dp, bottom = 8.dp)
                .semantics { heading() }
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AboutComponentSection(
                title = "Audio cores",
                countLabel = "${AboutCatalog.cores.size} cores",
                icon = Icons.Default.GraphicEq,
                entries = AboutCatalog.cores,
                onEntryClick = { selectedAboutEntry = it }
            )
            AboutComponentSection(
                title = "Libraries",
                countLabel = "${AboutCatalog.libraries.size} libraries",
                icon = Icons.Default.Link,
                entries = AboutCatalog.libraries,
                onEntryClick = { selectedAboutEntry = it }
            )
            AboutComponentSection(
                title = "Rust crates",
                countLabel = "${AboutCatalog.rustCrates.size} components",
                icon = Icons.Outlined.ViewInAr,
                entries = AboutCatalog.rustCrates,
                onEntryClick = { selectedAboutEntry = it }
            )
        }
    }

    selectedAboutEntry?.let { entity ->
        AboutEntityDialog(
            entity = entity,
            onDismiss = { selectedAboutEntry = null }
        )
    }

    if (showAppLicense) {
        val appLicenseAssets = remember {
            AboutCatalog.resolveLicenseAssets(AboutCatalog.applicationEntity.id)
        }
        AboutLicenseTextDialog(
            entity = AboutCatalog.applicationEntity,
            assets = appLicenseAssets,
            onDismiss = { showAppLicense = false }
        )
    }
}

@Composable
private fun AboutActionButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    FilledTonalButton(onClick = onClick) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge
        )
    }
}

@Composable
private fun AboutAppIcon(useMonet: Boolean) {
    Image(
        imageVector = if (useMonet) AboutAppIconMonochrome else AboutAppIconColor,
        contentDescription = null,
        modifier = Modifier.size(48.dp),
        colorFilter = if (useMonet) {
            ColorFilter.tint(MaterialTheme.colorScheme.primary)
        } else {
            null
        }
    )
}

@Composable
private fun AboutComponentSection(
    title: String,
    countLabel: String,
    icon: ImageVector,
    entries: List<AboutEntity>,
    onEntryClick: (AboutEntity) -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val easing = remember { CubicBezierEasing(0.2f, 0f, 0f, 1f) }
    val durationMillis = if (expanded) 300 else 200
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(durationMillis = durationMillis, easing = easing),
        label = "aboutSectionChevron"
    )
    val colors = MaterialTheme.colorScheme
    val headerColor by animateColorAsState(
        targetValue = if (expanded) colors.surfaceContainer else colors.surfaceContainerLow,
        animationSpec = tween(durationMillis = durationMillis, easing = easing),
        label = "aboutSectionHeaderColor"
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerLow)
    ) {
        ListItem(
            headlineContent = { Text(title) },
            supportingContent = { Text(countLabel) },
            leadingContent = {
                Icon(imageVector = icon, contentDescription = null)
            },
            trailingContent = {
                Icon(
                    imageVector = Icons.Default.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.rotate(chevronRotation)
                )
            },
            colors = ListItemDefaults.colors(
                containerColor = headerColor
            ),
            modifier = Modifier
                .clickable(role = Role.Button) { expanded = !expanded }
                .semantics {
                    heading()
                    stateDescription = if (expanded) "Expanded" else "Collapsed"
                }
        )
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(
                expandFrom = Alignment.Top,
                animationSpec = tween(durationMillis = 300, easing = easing)
            ) + fadeIn(animationSpec = tween(durationMillis = 150, easing = easing)),
            exit = shrinkVertically(
                shrinkTowards = Alignment.Top,
                animationSpec = tween(durationMillis = 200, easing = easing)
            ) + fadeOut(animationSpec = tween(durationMillis = 100, easing = easing))
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                HorizontalDivider(color = colors.outlineVariant)
                entries.forEachIndexed { index, entry ->
                    key(entry.id) {
                        AboutEntityListItem(
                            entity = entry,
                            onClick = { onEntryClick(entry) }
                        )
                        if (index != entries.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                color = colors.outlineVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AboutEntityListItem(
    entity: AboutEntity,
    onClick: () -> Unit
) {
    val version = remember(entity.id) { AboutCatalog.resolveVersion(entity.id) }
    val subtitle = listOf(entity.license, version)
        .filterNotNull()
        .filter { it.isNotBlank() }
        .joinToString(" · ")
    ListItem(
        headlineContent = { Text(entity.name) },
        supportingContent = { Text(subtitle) },
        trailingContent = {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null
            )
        },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.clickable(role = Role.Button, onClick = onClick)
    )
}

@Composable
internal fun ClearAudioParametersCard(
    onClearAll: () -> Unit,
    onClearPlugins: () -> Unit,
    onClearSongs: () -> Unit
) {
    var showDialog by remember { mutableStateOf(false) }
    SettingsItemCard(
        title = "Clear saved parameters",
        description = "Reset volume settings for all, cores, or songs",
        onClick = { showDialog = true }
    )

    if (showDialog) {
        SettingsActionListDialog(
            title = "Clear saved parameters",
            message = "Choose which audio parameters to reset:",
            actions = listOf(
                SettingsActionDialogItem("Clear all", onClearAll),
                SettingsActionDialogItem("Clear core volumes", onClearPlugins),
                SettingsActionDialogItem("Clear song volumes", onClearSongs)
            ),
            onDismiss = { showDialog = false }
        )
    }
}
