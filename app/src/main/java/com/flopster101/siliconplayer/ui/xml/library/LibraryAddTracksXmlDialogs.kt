package com.flopster101.siliconplayer.ui.xml.library

import android.content.Context
import android.graphics.Color
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import com.flopster101.siliconplayer.AppPreferenceKeys
import com.flopster101.siliconplayer.DecoderArtworkHint
import com.flopster101.siliconplayer.NativeBridge
import com.flopster101.siliconplayer.NetworkNodeType
import com.flopster101.siliconplayer.PlaylistTrackEntry
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.buildDecoderExtensionArtworkHintMap
import com.flopster101.siliconplayer.databinding.DialogAddDirectUrlBinding
import com.flopster101.siliconplayer.databinding.ItemSourceOptionRowBinding
import com.flopster101.siliconplayer.databinding.SheetAddTracksSourceBinding
import com.flopster101.siliconplayer.effectiveTitle
import com.flopster101.siliconplayer.fileMatchesSupportedExtensions
import com.flopster101.siliconplayer.inferredDisplayTitleForName
import com.flopster101.siliconplayer.platform.corePreferences
import com.flopster101.siliconplayer.readNetworkNodes
import com.flopster101.siliconplayer.resolveDecoderArtworkHintForFileName
import com.flopster101.siliconplayer.resolveNetworkNodeDisplayTitle
import com.flopster101.siliconplayer.resolveNetworkNodeOpenInput
import com.flopster101.siliconplayer.library.LibraryTrackEntity
import com.flopster101.siliconplayer.ui.xml.dialogs.LibraryTrackPickerXmlSheet
import com.flopster101.siliconplayer.ui.xml.dialogs.NetworkSourcePickRow
import com.flopster101.siliconplayer.ui.xml.dialogs.NetworkSourcePickerXmlSheet
import com.flopster101.siliconplayer.ui.xml.dialogs.StorageFilePickerXmlSheet
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File
import java.util.UUID

internal object LibraryAddTracksXmlDialogs {

    fun showSourceChooser(
        context: Context,
        playlistTitle: String,
        currentTrack: PlaylistTrackEntry?,
        onLibrary: () -> Unit,
        onStorage: () -> Unit,
        onNetwork: () -> Unit,
        onDirectUrl: () -> Unit,
        onAddCurrentTrack: () -> Unit
    ) {
        val binding = SheetAddTracksSourceBinding.inflate(LayoutInflater.from(context))
        binding.tvAddSourceSubtitle.text = "Add into $playlistTitle"
        val sheet = BottomSheetDialog(context)

        val currentDescription = if (currentTrack != null) {
            val artist = currentTrack.artist?.takeIf { it.isNotBlank() }
            if (artist != null) "$artist • ${currentTrack.effectiveTitle}" else currentTrack.effectiveTitle
        } else {
            "No track currently playing or queued"
        }
        val currentIcon = if (currentTrack == null) {
            R.drawable.ic_music_note
        } else {
            val name = currentTrack.source.substringBefore('?').substringAfterLast('/')
            val hint = runCatching {
                resolveDecoderArtworkHintForFileName(name, buildDecoderExtensionArtworkHintMap())
            }.getOrNull()
            when (hint) {
                DecoderArtworkHint.TrackedFile -> R.drawable.ic_file_tracked
                DecoderArtworkHint.GameFile -> R.drawable.ic_file_game
                else -> R.drawable.ic_file_audio
            }
        }

        data class Option(
            val iconRes: Int,
            val title: String,
            val description: String,
            val enabled: Boolean = true,
            val action: () -> Unit
        )
        val options = listOf(
            Option(
                iconRes = R.drawable.ic_library_music,
                title = "Library",
                description = "Search indexed tracks, albums, and artists",
                action = onLibrary
            ),
            Option(
                iconRes = R.drawable.ic_folder,
                title = "Files & Storage",
                description = "Browse local device storage",
                action = onStorage
            ),
            Option(
                iconRes = R.drawable.ic_public,
                title = "Network & SMB",
                description = "Browse network shares and SMB servers",
                action = onNetwork
            ),
            Option(
                iconRes = R.drawable.ic_link,
                title = "Direct URL",
                description = "Stream or audio link from the web",
                action = onDirectUrl
            ),
            Option(
                iconRes = currentIcon,
                title = "Currently playing",
                description = currentDescription,
                enabled = currentTrack != null,
                action = onAddCurrentTrack
            )
        )

        val density = context.resources.displayMetrics.density
        val primary = MaterialColors.getColor(binding.root, androidx.appcompat.R.attr.colorPrimary)
        val onSurface = MaterialColors.getColor(binding.root, com.google.android.material.R.attr.colorOnSurface)
        val onSurfaceVariant = MaterialColors.getColor(
            binding.root,
            com.google.android.material.R.attr.colorOnSurfaceVariant
        )
        val primaryAlpha = Color.argb(
            if (currentTrack != null) 255 else 97,
            Color.red(primary),
            Color.green(primary),
            Color.blue(primary)
        )
        val enabledAlpha = if (currentTrack != null) 1f else 0.38f
        options.forEachIndexed { index, option ->
            val row = ItemSourceOptionRowBinding.inflate(
                LayoutInflater.from(context),
                binding.sourceOptionsContainer,
                false
            )
            row.tvSourceTitle.text = option.title
            row.tvSourceDescription.text = option.description
            row.ivSourceIcon.setImageResource(option.iconRes)
            row.ivSourceIcon.setColorFilter(
                if (option.enabled) primary else primaryAlpha
            )
            row.tvSourceTitle.setTextColor(if (option.enabled) onSurface else withAlpha(onSurface, 0.38f))
            row.tvSourceDescription.setTextColor(
                if (option.enabled) onSurfaceVariant else withAlpha(onSurfaceVariant, 0.38f)
            )
            row.sourceIconCard.alpha = if (option.enabled) 1f else 0.5f
            row.root.isEnabled = option.enabled
            row.root.alpha = if (option.enabled) 1f else 1f
            row.root.setOnClickListener {
                if (!option.enabled) return@setOnClickListener
                sheet.dismiss()
                option.action()
            }
            val lp = row.root.layoutParams as? ViewGroup.MarginLayoutParams
            if (lp != null && index != options.lastIndex) lp.bottomMargin = (8 * density).toInt()
            binding.sourceOptionsContainer.addView(row.root)
        }

        binding.btnAddSourceClose.setOnClickListener { sheet.dismiss() }
        sheet.setContentView(binding.root)
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheet.behavior.skipCollapsed = true
        sheet.show()
    }

    private fun withAlpha(color: Int, alpha: Float): Int {
        val a = (Color.alpha(color) * alpha).toInt().coerceIn(0, 255)
        return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
    }

    fun showDirectUrlEditor(
        context: Context,
        onConfirm: (url: String, title: String?, artist: String?) -> Unit
    ) {
        val binding = DialogAddDirectUrlBinding.inflate(LayoutInflater.from(context))
        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle("Add direct URL")
            .setView(binding.root)
            .setPositiveButton("Add", null)
            .setNegativeButton("Cancel", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val url = binding.etDirectUrl.text?.toString()?.trim().orEmpty()
                if (url.isEmpty()) {
                    binding.tilDirectUrl.error = "URL cannot be empty"
                } else {
                    val title = binding.etDirectTitle.text?.toString()?.trim().takeUnless { it.isNullOrEmpty() }
                    val artist = binding.etDirectArtist.text?.toString()?.trim().takeUnless { it.isNullOrEmpty() }
                    dialog.dismiss()
                    onConfirm(url, title, artist)
                }
            }
        }
        dialog.show()
    }

    fun showStoragePicker(
        context: Context,
        onConfirmFiles: (List<File>) -> Unit
    ) {
        val supportedExtensions = runCatching { NativeBridge.getSupportedExtensions().toSet() }.getOrDefault(emptySet())
        StorageFilePickerXmlSheet.show(
            context = context,
            sessionKey = StorageFilePickerXmlSheet.SessionKey.PlaylistAddTracks,
            title = "Add from Storage",
            singleSelect = false,
            fileFilter = { fileMatchesSupportedExtensions(it, supportedExtensions) },
            fileIcon = R.drawable.ic_music_note,
            emptyText = "No folders or supported audio files",
            onConfirmFiles = onConfirmFiles
        )
    }

    fun showLibraryPicker(
        context: Context,
        tracks: List<LibraryTrackEntity>,
        onConfirm: (List<LibraryTrackEntity>) -> Unit
    ) {
        LibraryTrackPickerXmlSheet.show(
            context = context,
            tracks = tracks,
            onConfirm = onConfirm
        )
    }

    fun showNetworkPicker(
        context: Context,
        onConfirmEntries: (List<PlaylistTrackEntry>) -> Unit
    ) {
        val prefs = context.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
        val nodes = runCatching { readNetworkNodes(prefs) }
            .getOrDefault(emptyList())
            .filter { it.type == NetworkNodeType.RemoteSource }
        val rows = nodes.map { node ->
            val source = resolveNetworkNodeOpenInput(node)?.takeIf { it.isNotBlank() }
                ?: node.source?.takeIf { it.isNotBlank() }
                ?: "No URL configured"
            NetworkSourcePickRow(
                title = resolveNetworkNodeDisplayTitle(node),
                subtitle = source
            )
        }
        NetworkSourcePickerXmlSheet.show(
            context = context,
            rows = rows,
            onConfirm = { indices ->
                val entries = indices.mapNotNull { index ->
                    val node = nodes.getOrNull(index) ?: return@mapNotNull null
                    val source = resolveNetworkNodeOpenInput(node)?.takeIf { it.isNotBlank() }
                        ?: node.source?.takeIf { it.isNotBlank() }
                        ?: return@mapNotNull null
                    val title = resolveNetworkNodeDisplayTitle(node)
                        .ifBlank { inferredDisplayTitleForName(source.substringAfterLast('/')) }
                    PlaylistTrackEntry(
                        id = UUID.randomUUID().toString(),
                        source = source,
                        title = title,
                        artist = node.metadataArtist,
                        album = node.metadataTitle
                    )
                }
                onConfirmEntries(entries)
            }
        )
    }
}
