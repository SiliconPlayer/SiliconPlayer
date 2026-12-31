package com.flopster101.siliconplayer.ui.xml.home

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.util.LruCache
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.flopster101.siliconplayer.AppPreferenceKeys
import com.flopster101.siliconplayer.DomainStoreDirs
import com.flopster101.siliconplayer.HomePinnedEntry
import com.flopster101.siliconplayer.PINNED_HOME_ENTRIES_LIMIT
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.RECENT_FILES_LIMIT_DEFAULT
import com.flopster101.siliconplayer.RECENT_FOLDERS_LIMIT_DEFAULT
import com.flopster101.siliconplayer.RecentPathEntry
import com.flopster101.siliconplayer.databinding.FragmentHomeBinding
import com.flopster101.siliconplayer.databinding.ItemHomeGroupedRowBinding
import com.flopster101.siliconplayer.ensureRecentArtworkThumbnailCached
import com.flopster101.siliconplayer.inferredDisplayTitleForName
import com.flopster101.siliconplayer.isSupportedPlaylistFileName
import com.flopster101.siliconplayer.parseHttpSourceSpecFromInput
import com.flopster101.siliconplayer.parseSmbSourceSpecFromInput
import com.flopster101.siliconplayer.placeholderArtworkDrawableResIdForFile
import com.flopster101.siliconplayer.platform.corePreferences
import com.flopster101.siliconplayer.readPinnedHomeEntries
import com.flopster101.siliconplayer.readPlaylistLibraryState
import com.flopster101.siliconplayer.readRecentEntries
import com.flopster101.siliconplayer.recentArtworkThumbnailFile
import com.flopster101.siliconplayer.sortPinnedHomeEntriesForDisplay
import com.flopster101.siliconplayer.ui.screens.BrowserArchiveCapability
import com.flopster101.siliconplayer.ui.screens.browserArchiveCapabilityForName
import com.flopster101.siliconplayer.ui.xml.common.SiliconPopupMenu
import com.flopster101.siliconplayer.ui.xml.common.SiliconTypeface
import com.flopster101.siliconplayer.writePinnedHomeEntries
import com.flopster101.siliconplayer.writeRecentEntries
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class HomeXmlFragment : Fragment() {

    interface Host {
        fun isCurrentTrack(path: String, subtuneIndex: Int? = null): Boolean
        fun onOpenUrlOrPath()
        fun onOpenSettings()
        fun onOpenFiles()
        fun onOpenLibrary()
        fun onOpenNetwork()
        fun onOpenFolder(path: String)
        fun onPlayFile(path: String, title: String?, artist: String?)
        fun onPlayWithFile(path: String, title: String?) {}
        fun onAddFileToPlaylist(path: String, title: String?) {}
        fun onExportAudioFile(path: String, title: String?) {}
        fun onToggleFavoriteFile(path: String, title: String?) {}
        fun onOpenFileLocation(path: String) {
            val parent = File(path).parentFile
            if (parent != null && parent.isDirectory) onOpenFolder(parent.absolutePath)
        }
    }

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!

    var host: Host? = null
    private var bottomPaddingPx: Int = 0
    private var favoriteSources: Set<String> = emptySet()

    private val thumbCache = object : LruCache<String, Bitmap>(4 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        SiliconTypeface.applyToolbarWeights(binding.homeCollapsingToolbar, 700)

        binding.btnOpenUrl.setOnClickListener { host?.onOpenUrlOrPath() }
        binding.btnOpenSettings.setOnClickListener { host?.onOpenSettings() }
        binding.cardQuickFiles.setOnClickListener { host?.onOpenFiles() }
        binding.cardQuickLibrary.setOnClickListener { host?.onOpenLibrary() }
        binding.cardQuickNetwork.setOnClickListener { host?.onOpenNetwork() }

        binding.btnPinnedSectionMore.setOnClickListener { anchor ->
            showSectionClearMenu(anchor, "Clear all pinned items?") {
                clearDomainFile(AppPreferenceKeys.PINNED_HOME_ENTRIES)
                reloadFromStorage()
            }
        }
        binding.btnRecentFoldersMore.setOnClickListener { anchor ->
            showSectionClearMenu(anchor, "Clear all recent folders?") {
                clearDomainFile(AppPreferenceKeys.RECENT_FOLDERS)
                reloadFromStorage()
            }
        }
        binding.btnRecentFilesMore.setOnClickListener { anchor ->
            showSectionClearMenu(anchor, "Clear all recently played files?") {
                clearDomainFile(AppPreferenceKeys.RECENT_PLAYED_FILES)
                reloadFromStorage()
            }
        }

        applyBottomPadding()
        reloadFromStorage()
    }



    override fun onResume() {
        super.onResume()
        if (_binding != null) reloadFromStorage()
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    fun setBottomContentPaddingPx(paddingPx: Int) {
        bottomPaddingPx = paddingPx
        if (_binding != null) applyBottomPadding()
    }

    fun reloadFromStorage() {
        val ctx = context ?: return
        val prefs = ctx.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
        val configDir = DomainStoreDirs.configDir ?: ctx.filesDir

        favoriteSources = runCatching {
            readPlaylistLibraryState(prefs).favorites.map { it.source }.toSet()
        }.getOrDefault(emptySet())

        val folderLimit = prefs.getInt(
            AppPreferenceKeys.RECENT_FOLDERS_LIMIT,
            RECENT_FOLDERS_LIMIT_DEFAULT
        ).coerceAtLeast(1)
        val fileLimit = prefs.getInt(
            AppPreferenceKeys.RECENT_PLAYED_FILES_LIMIT,
            RECENT_FILES_LIMIT_DEFAULT
        ).coerceAtLeast(1)

        val pinned = sortPinnedHomeEntriesForDisplay(
            readPinnedHomeEntries(
                configDir = configDir,
                maxItems = PINNED_HOME_ENTRIES_LIMIT,
                legacyPrefs = prefs
            )
        )
        val recentFolders = readRecentEntries(
            configDir = configDir,
            key = AppPreferenceKeys.RECENT_FOLDERS,
            maxItems = folderLimit,
            legacyPrefs = prefs
        )
        val recentFiles = readRecentEntries(
            configDir = configDir,
            key = AppPreferenceKeys.RECENT_PLAYED_FILES,
            maxItems = fileLimit,
            legacyPrefs = prefs
        )

        renderPinnedSection(pinned)
        renderRecentFoldersSection(recentFolders)
        renderRecentFilesSection(recentFiles, prefs.getBoolean(AppPreferenceKeys.RECENTS_PER_SUBTUNE_ROWS, false))
    }

    private fun renderPinnedSection(entries: List<HomePinnedEntry>) {
        binding.sectionPinned.isVisible = entries.isNotEmpty()
        binding.containerPinnedRows.removeAllViews()
        entries.forEachIndexed { index, entry ->
            val row = ItemHomeGroupedRowBinding.inflate(layoutInflater, binding.containerPinnedRows, false)
            row.rowDivider.isVisible = index > 0
            row.pinBadgeContainer.isVisible = true

            val title = resolvedTitle(entry.path, entry.title, entry.isFolder)
            val (storageIcon, storageLabel) = resolveStorageBadge(entry.path)
            val mainIcon = resolveMainIcon(entry.path, entry.isFolder, entry.decoderName)

            row.ivRowIcon.setImageResource(mainIcon)
            row.tvRowTitle.text = title
            val titleWeight = when {
                entry.isFolder -> 500
                host?.isCurrentTrack(entry.path) == true -> 700
                else -> 400
            }
            SiliconTypeface.applyWeight(row.tvRowTitle, titleWeight, "title-small", 500)
            row.ivStorageIcon.setImageResource(storageIcon)
            row.tvRowSubtitle.text = storageLabel

            if (!entry.isFolder) {
                bindArtworkAsync(entry.path, entry.artworkThumbnailCacheKey, row.ivRowArtwork, row.ivRowIcon)
            }

            row.rowRoot.setOnClickListener {
                if (entry.isFolder) {
                    host?.onOpenFolder(entry.path)
                } else {
                    host?.onPlayFile(entry.path, entry.title, entry.artist)
                }
            }
            row.btnRowMore.setOnClickListener { anchor ->
                showPinnedEntryMenu(anchor, entry, title)
            }
            binding.containerPinnedRows.addView(row.root)
        }
    }

    private fun renderRecentFoldersSection(entries: List<RecentPathEntry>) {
        binding.sectionRecentFolders.isVisible = entries.isNotEmpty()
        binding.containerRecentFolderRows.removeAllViews()
        entries.forEachIndexed { index, entry ->
            val row = ItemHomeGroupedRowBinding.inflate(layoutInflater, binding.containerRecentFolderRows, false)
            row.rowDivider.isVisible = index > 0
            row.pinBadgeContainer.isVisible = false

            val title = resolvedTitle(entry.path, entry.title, isFolder = true)
            val (storageIcon, storageLabel) = resolveStorageBadge(entry.path)
            val mainIcon = resolveMainIcon(entry.path, isFolder = true, decoderName = null)

            row.ivRowIcon.setImageResource(mainIcon)
            row.tvRowTitle.text = title
            SiliconTypeface.applyWeight(row.tvRowTitle, 500, "title-small", 500)
            row.ivStorageIcon.setImageResource(storageIcon)
            row.tvRowSubtitle.text = storageLabel

            row.rowRoot.setOnClickListener { host?.onOpenFolder(entry.path) }
            row.btnRowMore.setOnClickListener { anchor ->
                showRecentFolderMenu(anchor, entry, title)
            }
            binding.containerRecentFolderRows.addView(row.root)
        }
    }

    private fun renderRecentFilesSection(entries: List<RecentPathEntry>, perSubtune: Boolean) {
        binding.sectionRecentFiles.isVisible = entries.isNotEmpty()
        binding.containerRecentFileRows.removeAllViews()
        entries.forEachIndexed { index, entry ->
            val row = ItemHomeGroupedRowBinding.inflate(layoutInflater, binding.containerRecentFileRows, false)
            row.rowDivider.isVisible = index > 0
            row.pinBadgeContainer.isVisible = false

            val title = resolvedTitle(entry.path, entry.title, isFolder = false)
            val (storageIcon, storageLabel) = resolveStorageBadge(entry.path)
            val subtitle = entry.artist?.takeIf { it.isNotBlank() }?.let { "$it • $storageLabel" } ?: storageLabel
            val mainIcon = resolveMainIcon(entry.path, isFolder = false, decoderName = entry.decoderName)

            row.ivRowIcon.setImageResource(mainIcon)
            row.tvRowTitle.text = title
            val subtuneIndex = if (perSubtune) entry.subtuneIndex ?: 0 else null
            val isCurrent = host?.isCurrentTrack(entry.path, subtuneIndex) == true
            SiliconTypeface.applyWeight(row.tvRowTitle, if (isCurrent) 700 else 400, "title-small", 500)
            row.ivStorageIcon.setImageResource(storageIcon)
            row.tvRowSubtitle.text = subtitle

            bindArtworkAsync(entry.path, entry.artworkThumbnailCacheKey, row.ivRowArtwork, row.ivRowIcon)

            row.rowRoot.setOnClickListener { host?.onPlayFile(entry.path, entry.title, entry.artist) }
            row.btnRowMore.setOnClickListener { anchor ->
                showRecentFileMenu(anchor, entry, title)
            }
            binding.containerRecentFileRows.addView(row.root)
        }
    }

    private fun bindArtworkAsync(
        sourcePath: String,
        cacheKey: String?,
        artworkView: ImageView,
        fallbackIconView: ImageView
    ) {
        val ctx = context ?: return
        val memKey = cacheKey?.takeIf { it.isNotBlank() } ?: sourcePath
        thumbCache.get(memKey)?.takeUnless { it.isRecycled }?.let { bmp ->
            artworkView.setImageBitmap(bmp)
            artworkView.isVisible = true
            fallbackIconView.isVisible = false
            return
        }
        artworkView.tag = sourcePath
        viewLifecycleOwner.lifecycleScope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                val resolvedKey = cacheKey?.takeIf { it.isNotBlank() }
                    ?: runCatching { ensureRecentArtworkThumbnailCached(ctx, sourcePath) }.getOrNull()
                val file = resolvedKey?.let { recentArtworkThumbnailFile(ctx, it) }
                file?.let { runCatching { BitmapFactory.decodeFile(it.absolutePath) }.getOrNull() }
            }
            if (!isAdded || _binding == null || artworkView.tag != sourcePath) return@launch
            if (bitmap != null && !bitmap.isRecycled) {
                thumbCache.put(memKey, bitmap)
                artworkView.setImageBitmap(bitmap)
                artworkView.isVisible = true
                fallbackIconView.isVisible = false
            }
        }
    }

    private fun showPinnedEntryMenu(anchor: View, entry: HomePinnedEntry, title: String) {
        val isPlaylistPinned = entry.path.startsWith("playlist://")
        val menuItems = if (entry.isFolder) {
            buildList {
                if (isPlaylistPinned) {
                    add(SiliconPopupMenu.Entry.Action("Play", iconRes = R.drawable.ic_play_arrow) {
                        host?.onOpenFolder(entry.path)
                    })
                    add(SiliconPopupMenu.Entry.Action("Play with\u2026", iconRes = R.drawable.ic_tune) {
                        host?.onPlayWithFile(entry.path, title)
                    })
                }
                add(
                    SiliconPopupMenu.Entry.Action(
                        label = if (isPlaylistPinned) "Open playlist" else "Open location",
                        iconRes = if (isPlaylistPinned) R.drawable.ic_library_music else R.drawable.ic_folder
                    ) { host?.onOpenFolder(entry.path) }
                )
                add(
                    SiliconPopupMenu.Entry.Action(
                        label = if (isPlaylistPinned) "Unpin playlist" else "Unpin folder",
                        iconRes = R.drawable.ic_push_pin
                    ) { removePinnedEntry(entry.path, isFolder = true) }
                )
                if (!isPlaylistPinned) {
                    add(SiliconPopupMenu.Entry.Action("Copy path", iconRes = R.drawable.ic_content_copy) {
                        copyTextToClipboard(entry.path)
                    })
                }
            }
        } else {
            val isFav = favoriteSources.contains(entry.path)
            val canShare = File(entry.path).isFile
            val isPlaylistFile = isSupportedPlaylistFileName(File(entry.path).name)
            buildList {
                add(SiliconPopupMenu.Entry.Action("Play", iconRes = R.drawable.ic_play_arrow) {
                    host?.onPlayFile(entry.path, entry.title, entry.artist)
                })
                if (!isPlaylistFile) {
                    add(SiliconPopupMenu.Entry.Action("Play with\u2026", iconRes = R.drawable.ic_tune) {
                        host?.onPlayWithFile(entry.path, title)
                    })
                }
                add(SiliconPopupMenu.Entry.Action("Open location", iconRes = R.drawable.ic_folder) {
                    host?.onOpenFileLocation(entry.path)
                })
                add(SiliconPopupMenu.Entry.Action("Add to playlist\u2026", iconRes = R.drawable.ic_playlist_add) {
                    host?.onAddFileToPlaylist(entry.path, title)
                })
                add(SiliconPopupMenu.Entry.Action("Export audio", iconRes = R.drawable.ic_file_download) {
                    host?.onExportAudioFile(entry.path, title)
                })
                add(
                    SiliconPopupMenu.Entry.Action(
                        label = if (isFav) "Remove from favorites" else "Add to favorites",
                        iconRes = if (isFav) R.drawable.ic_star_filled else R.drawable.ic_star_outline,
                        tintIconPrimary = true
                    ) {
                        host?.onToggleFavoriteFile(entry.path, title)
                        reloadFromStorage()
                    }
                )
                add(SiliconPopupMenu.Entry.Action("Unpin file", iconRes = R.drawable.ic_push_pin) {
                    removePinnedEntry(entry.path, isFolder = false)
                })
                add(
                    SiliconPopupMenu.Entry.Action(
                        label = "Share file",
                        iconRes = R.drawable.ic_share,
                        enabled = canShare
                    ) { shareLocalFile(entry.path) }
                )
                add(SiliconPopupMenu.Entry.Action("Copy URL/path", iconRes = R.drawable.ic_content_copy) {
                    copyTextToClipboard(entry.path)
                })
            }
        }
        SiliconPopupMenu.show(anchor, menuItems)
    }

    private fun showRecentFolderMenu(anchor: View, entry: RecentPathEntry, title: String) {
        SiliconPopupMenu.show(
            anchor,
            listOf(
                SiliconPopupMenu.Entry.Action("Open location", iconRes = R.drawable.ic_folder) {
                    host?.onOpenFolder(entry.path)
                },
                SiliconPopupMenu.Entry.Action("Delete from recents", iconRes = R.drawable.ic_delete) {
                    removeRecentEntry(AppPreferenceKeys.RECENT_FOLDERS, entry.path)
                },
                SiliconPopupMenu.Entry.Action("Pin folder to home", iconRes = R.drawable.ic_push_pin) {
                    pinEntryToHome(entry, isFolder = true, fallbackTitle = title)
                },
                SiliconPopupMenu.Entry.Action("Copy path", iconRes = R.drawable.ic_content_copy) {
                    copyTextToClipboard(entry.path)
                }
            )
        )
    }

    private fun showRecentFileMenu(anchor: View, entry: RecentPathEntry, title: String) {
        val isFav = favoriteSources.contains(entry.path)
        val canShare = File(entry.path).isFile
        val isPlaylistFile = entry.isPlaylist || isSupportedPlaylistFileName(File(entry.path).name)
        val items = buildList {
            add(SiliconPopupMenu.Entry.Action("Play", iconRes = R.drawable.ic_play_arrow) {
                host?.onPlayFile(entry.path, entry.title, entry.artist)
            })
            if (entry.isPlaylist || !isPlaylistFile) {
                add(SiliconPopupMenu.Entry.Action("Play with\u2026", iconRes = R.drawable.ic_tune) {
                    host?.onPlayWithFile(entry.path, title)
                })
            }
            add(SiliconPopupMenu.Entry.Action("Open location", iconRes = R.drawable.ic_folder) {
                host?.onOpenFileLocation(entry.path)
            })
            if (!entry.isPlaylist) {
                add(SiliconPopupMenu.Entry.Action("Add to playlist\u2026", iconRes = R.drawable.ic_playlist_add) {
                    host?.onAddFileToPlaylist(entry.path, title)
                })
                add(SiliconPopupMenu.Entry.Action("Export audio", iconRes = R.drawable.ic_file_download) {
                    host?.onExportAudioFile(entry.path, title)
                })
                add(
                    SiliconPopupMenu.Entry.Action(
                        label = if (isFav) "Remove from favorites" else "Add to favorites",
                        iconRes = if (isFav) R.drawable.ic_star_filled else R.drawable.ic_star_outline,
                        tintIconPrimary = true
                    ) {
                        host?.onToggleFavoriteFile(entry.path, title)
                        reloadFromStorage()
                    }
                )
            }
            add(SiliconPopupMenu.Entry.Action("Delete from recents", iconRes = R.drawable.ic_delete) {
                removeRecentEntry(AppPreferenceKeys.RECENT_PLAYED_FILES, entry.path)
            })
            add(SiliconPopupMenu.Entry.Action("Pin file to home", iconRes = R.drawable.ic_push_pin) {
                pinEntryToHome(entry, isFolder = false, fallbackTitle = title)
            })
            add(
                SiliconPopupMenu.Entry.Action(
                    label = "Share file",
                    iconRes = R.drawable.ic_share,
                    enabled = canShare
                ) { shareLocalFile(entry.path) }
            )
            add(SiliconPopupMenu.Entry.Action("Copy URL/path", iconRes = R.drawable.ic_content_copy) {
                copyTextToClipboard(entry.path)
            })
        }
        SiliconPopupMenu.show(anchor, items)
    }

    private fun showSectionClearMenu(anchor: View, confirmTitle: String, onClear: () -> Unit) {
        SiliconPopupMenu.show(
            anchor,
            listOf(
                SiliconPopupMenu.Entry.Action(
                    label = "Clear all",
                    iconRes = R.drawable.ic_delete
                ) {
                    MaterialAlertDialogBuilder(requireContext())
                        .setTitle(confirmTitle)
                        .setPositiveButton("Clear all") { _, _ -> onClear() }
                        .setNegativeButton("Cancel", null)
                        .show()
                }
            )
        )
    }

    private fun removePinnedEntry(path: String, isFolder: Boolean) {
        val ctx = context ?: return
        val prefs = ctx.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
        val configDir = DomainStoreDirs.configDir ?: ctx.filesDir
        val existing = readPinnedHomeEntries(configDir = configDir, maxItems = PINNED_HOME_ENTRIES_LIMIT, legacyPrefs = prefs)
        val updated = existing.filterNot { it.path == path && it.isFolder == isFolder }
        writePinnedHomeEntries(configDir = configDir, entries = updated, maxItems = PINNED_HOME_ENTRIES_LIMIT)
        reloadFromStorage()
    }

    private fun pinEntryToHome(entry: RecentPathEntry, isFolder: Boolean, fallbackTitle: String) {
        val ctx = context ?: return
        val prefs = ctx.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
        val configDir = DomainStoreDirs.configDir ?: ctx.filesDir
        val existing = readPinnedHomeEntries(configDir = configDir, maxItems = PINNED_HOME_ENTRIES_LIMIT, legacyPrefs = prefs)
        val pinned = HomePinnedEntry(
            path = entry.path,
            isFolder = isFolder,
            locationId = entry.locationId,
            sourceNodeId = entry.sourceNodeId,
            title = entry.title ?: fallbackTitle,
            artist = entry.artist,
            decoderName = entry.decoderName,
            artworkThumbnailCacheKey = entry.artworkThumbnailCacheKey
        )
        val updated = (listOf(pinned) + existing.filterNot { it.path == entry.path && it.isFolder == isFolder })
            .take(PINNED_HOME_ENTRIES_LIMIT)
        writePinnedHomeEntries(configDir = configDir, entries = updated, maxItems = PINNED_HOME_ENTRIES_LIMIT)
        Toast.makeText(ctx, "Pinned to home", Toast.LENGTH_SHORT).show()
        reloadFromStorage()
    }

    private fun removeRecentEntry(prefKey: String, path: String) {
        val ctx = context ?: return
        val prefs = ctx.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
        val configDir = DomainStoreDirs.configDir ?: ctx.filesDir
        val limit = if (prefKey == AppPreferenceKeys.RECENT_FOLDERS) {
            prefs.getInt(AppPreferenceKeys.RECENT_FOLDERS_LIMIT, RECENT_FOLDERS_LIMIT_DEFAULT)
        } else {
            prefs.getInt(AppPreferenceKeys.RECENT_PLAYED_FILES_LIMIT, RECENT_FILES_LIMIT_DEFAULT)
        }.coerceAtLeast(1)
        val existing = readRecentEntries(configDir, prefKey, limit, prefs)
        val updated = existing.filterNot { it.path == path }
        writeRecentEntries(configDir = configDir, key = prefKey, entries = updated, maxItems = limit, perSubtuneRows = false)
        reloadFromStorage()
    }

    private fun copyTextToClipboard(value: String) {
        val ctx = context ?: return
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText("Path", value))
        Toast.makeText(ctx, "Copied to clipboard", Toast.LENGTH_SHORT).show()
    }

    private fun shareLocalFile(path: String) {
        val ctx = context ?: return
        val file = File(path)
        if (!file.isFile) return
        runCatching {
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "audio/*"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Share file"))
        }.onFailure {
            Toast.makeText(ctx, "Unable to share file", Toast.LENGTH_SHORT).show()
        }
    }

    private fun clearDomainFile(prefKey: String) {
        val ctx = context ?: return
        val prefs = ctx.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().remove(prefKey).apply()
        val configDir = DomainStoreDirs.configDir ?: ctx.filesDir
        val fileName = when (prefKey) {
            AppPreferenceKeys.PINNED_HOME_ENTRIES -> "pinned.json"
            AppPreferenceKeys.RECENT_FOLDERS -> "recent-folders.json"
            AppPreferenceKeys.RECENT_PLAYED_FILES -> "recent-files.json"
            else -> return
        }
        runCatching { File(configDir, fileName).delete() }
    }

    private fun resolvedTitle(path: String, explicitTitle: String?, isFolder: Boolean): String {
        explicitTitle?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        val smb = parseSmbSourceSpecFromInput(path)
        if (smb != null) {
            val leaf = smb.path?.trim('/')?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            return leaf ?: smb.share.ifBlank { smb.host }
        }
        val http = parseHttpSourceSpecFromInput(path)
        if (http != null) {
            val leaf = http.path.trim('/').substringAfterLast('/').takeIf { it.isNotBlank() }
            return leaf ?: http.host
        }
        val fileName = File(path).name.ifBlank { path }
        return if (isFolder) fileName else inferredDisplayTitleForName(fileName)
    }

    private fun resolveStorageBadge(path: String): Pair<Int, String> {
        val smb = parseSmbSourceSpecFromInput(path)
        if (smb != null) {
            return R.drawable.ic_smb_share to "SMB (${smb.host}/${smb.share})"
        }
        val http = parseHttpSourceSpecFromInput(path)
        if (http != null) {
            return R.drawable.ic_public to "HTTP (${http.host})"
        }
        if (path.startsWith("playlist://")) {
            return R.drawable.ic_library_music to "Playlist"
        }
        if (path.startsWith("/storage/") && !path.startsWith("/storage/emulated/")) {
            return R.drawable.ic_folder to "External storage"
        }
        return R.drawable.ic_smartphone to "Internal storage"
    }

    private fun resolveMainIcon(path: String, isFolder: Boolean, decoderName: String?): Int {
        if (path.startsWith("playlist://")) return R.drawable.ic_library_music
        if (isFolder) {
            return when {
                parseSmbSourceSpecFromInput(path) != null -> R.drawable.ic_smb_share
                parseHttpSourceSpecFromInput(path) != null -> R.drawable.ic_public
                browserArchiveCapabilityForName(File(path).name) != BrowserArchiveCapability.None ->
                    R.drawable.ic_folder_zip
                else -> R.drawable.ic_folder
            }
        }
        return placeholderArtworkDrawableResIdForFile(File(path), decoderName)
    }

    private fun applyBottomPadding() {
        val baseBottom = (24 * resources.displayMetrics.density).toInt()
        binding.homeScrollView.setPadding(
            binding.homeScrollView.paddingLeft,
            binding.homeScrollView.paddingTop,
            binding.homeScrollView.paddingRight,
            baseBottom + bottomPaddingPx
        )
    }
}
