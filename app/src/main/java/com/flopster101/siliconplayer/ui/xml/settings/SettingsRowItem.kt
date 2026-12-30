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
        val trailingAction: TrailingAction? = null,
        val onCheckedChange: (Boolean) -> Unit
    ) : SettingsRowItem

    data class DownloadPack(
        override val id: String,
        val title: String,
        val subtitle: String,
        @DrawableRes val iconRes: Int,
        val isDownloading: Boolean = false,
        val progressFraction: Float? = null,
        val trailingAction: TrailingAction? = null,
        val onClick: () -> Unit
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

    data class SoundFontLoaded(
        override val id: String,
        val subtitle: String
    ) : SettingsRowItem

    data class SoundFontCard(
        override val id: String,
        val file: String,
        val label: String,
        val formatLabel: String,
        val enabled: Boolean,
        val path: String,
        val detailsText: String,
        val missing: Boolean,
        val gainPercent: Int,
        val onGainPreview: (Int) -> Unit,
        val onGainCommit: (Int) -> Unit,
        val onUse: () -> Unit,
        val onToggle: (Boolean) -> Unit,
        val onRemove: () -> Unit
    ) : SettingsRowItem

    data class SoundFontAdd(
        override val id: String,
        val onClick: () -> Unit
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
}
