package com.flopster101.siliconplayer.ui.xml.settings

import androidx.annotation.DrawableRes

sealed interface SettingsRowItem {
    val id: String

    data class SectionHeader(
        override val id: String,
        val title: String,
        val isFirst: Boolean = false,
        val tintedPrimary: Boolean = false
    ) : SettingsRowItem

    data class Hint(
        override val id: String,
        val text: String
    ) : SettingsRowItem

    data class Navigation(
        override val id: String,
        val title: String,
        val description: String? = null,
        val statusText: String? = null,
        val valueText: String? = null,
        @DrawableRes val iconRes: Int? = null,
        val showChevron: Boolean = true,
        val isDestructive: Boolean = false,
        val enabled: Boolean = true,
        val action: TrailingAction? = null,
        val onClick: () -> Unit
    ) : SettingsRowItem

    data class TrailingAction(
        @DrawableRes val iconRes: Int,
        val description: String,
        val onClick: () -> Unit
    )

    data class Switch(
        override val id: String,
        val title: String,
        val description: String? = null,
        val checked: Boolean,
        val enabled: Boolean = true,
        val badgeText: String? = null,
        val errorText: String? = null,
        val onCheckedChange: (Boolean) -> Unit
    ) : SettingsRowItem

    data class LibrarySource(
        override val id: String,
        val title: String,
        val description: String,
        val badgeText: String,
        val checked: Boolean,
        val onOpen: () -> Unit,
        val onCheckedChange: (Boolean) -> Unit
    ) : SettingsRowItem

    data class AudioCore(
        override val id: String,
        val coreName: String,
        val priority: Int,
        val subtitle: String,
        val enabled: Boolean,
        val editMode: Boolean,
        val draggable: Boolean = true,
        val onOpen: () -> Unit,
        val onToggle: (Boolean) -> Unit
    ) : SettingsRowItem

    data class AboutHero(
        override val id: String,
        val versionLabel: String,
        val buildLabel: String,
        val summary: String,
        val useMonet: Boolean,
        val onGithubClick: () -> Unit,
        val onLicenseClick: () -> Unit
    ) : SettingsRowItem

    data class AboutEntryRow(
        val id: String,
        val name: String,
        val subtitle: String
    )

    data class AboutSection(
        override val id: String,
        val title: String,
        val countLabel: String,
        @DrawableRes val iconRes: Int,
        val entries: List<AboutEntryRow>,
        val expanded: Boolean,
        val onToggleExpand: () -> Unit,
        val onEntryClick: (String) -> Unit
    ) : SettingsRowItem

    data class Slider(
        override val id: String,
        val title: String,
        val description: String? = null,
        val value: Float,
        val valueFrom: Float,
        val valueTo: Float,
        val stepSize: Float = 0f,
        val enabled: Boolean = true,
        val formatValue: (Float) -> String = { it.toInt().toString() },
        val onValueChange: (Float) -> Unit
    ) : SettingsRowItem

    data class DropdownOption(
        val key: String,
        val label: String,
        val enabled: Boolean = true
    )

    data class Dropdown(
        override val id: String,
        val title: String,
        val description: String? = null,
        val highlightedDescription: String? = null,
        val selectedKey: String,
        val options: List<DropdownOption>,
        val enabled: Boolean = true,
        val onSelected: (String) -> Unit
    ) : SettingsRowItem
}
