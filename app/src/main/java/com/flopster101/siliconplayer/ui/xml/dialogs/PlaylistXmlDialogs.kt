package com.flopster101.siliconplayer.ui.xml.dialogs

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.transition.AutoTransition
import android.transition.TransitionManager
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.widget.NestedScrollView
import androidx.core.widget.TextViewCompat
import androidx.core.widget.doAfterTextChanged
import com.flopster101.siliconplayer.AppPreferenceKeys
import com.flopster101.siliconplayer.FAVORITES_PLAYLIST_ID
import com.flopster101.siliconplayer.PlaylistCoverGenerationMode
import com.flopster101.siliconplayer.PlaylistFolder
import com.flopster101.siliconplayer.PlaylistSortMode
import com.flopster101.siliconplayer.PlaylistTrackEntry
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.StoredPlaylist
import com.flopster101.siliconplayer.favoritesAsStoredPlaylist
import com.flopster101.siliconplayer.platform.AndroidAppPreferences
import com.flopster101.siliconplayer.platform.corePreferences
import com.flopster101.siliconplayer.readPlaylistCoverGenerationMode
import com.flopster101.siliconplayer.readPlaylistLibraryState
import com.flopster101.siliconplayer.resolveFolderPath
import com.flopster101.siliconplayer.samePath
import com.flopster101.siliconplayer.sortStoredPlaylists
import com.flopster101.siliconplayer.ui.xml.common.SiliconPopupMenu
import com.flopster101.siliconplayer.ui.xml.common.SiliconTypeface
import com.flopster101.siliconplayer.ui.xml.library.harmonizedPlaylistTint
import com.flopster101.siliconplayer.ui.xml.library.loadPlaylistCoverBitmap
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

internal class AddToPlaylistSheetHandle(
    private val sheet: BottomSheetDialog,
    private val updater: (List<StoredPlaylist>, List<PlaylistTrackEntry>) -> Unit
) {
    fun update(playlists: List<StoredPlaylist>, favorites: List<PlaylistTrackEntry>) {
        updater(playlists, favorites)
    }

    fun dismiss() {
        sheet.dismiss()
    }
}

internal object PlaylistXmlDialogs {

    fun showNewPlaylist(
        context: Context,
        existingTitles: Set<String>,
        dialogTitle: String = "Name your playlist",
        confirmText: String = "Create",
        initialTitle: String? = null,
        onConfirm: (String) -> Unit
    ): AlertDialog {
        val defaultTitle = uniqueDefaultTitle(existingTitles, initialTitle, "My Playlist")
        return showFloatingTextInput(
            context = context,
            title = dialogTitle,
            confirmText = confirmText,
            initialValue = initialTitle?.trim().orEmpty(),
            placeholder = defaultTitle,
            allowBlankWithDefault = defaultTitle,
            requireChangedFrom = null,
            onConfirm = onConfirm
        )
    }

    fun showRenamePlaylist(
        context: Context,
        currentTitle: String,
        onConfirm: (String) -> Unit
    ): AlertDialog {
        return showFloatingTextInput(
            context = context,
            title = "Rename playlist",
            confirmText = "Rename",
            initialValue = currentTitle,
            placeholder = null,
            allowBlankWithDefault = null,
            requireChangedFrom = currentTitle,
            onConfirm = onConfirm
        )
    }

    fun showNewFolder(
        context: Context,
        existingTitles: Set<String>,
        dialogTitle: String = "New folder",
        confirmText: String = "Create",
        initialTitle: String? = null,
        onConfirm: (String) -> Unit
    ): AlertDialog {
        val defaultTitle = uniqueDefaultTitle(existingTitles, initialTitle, "New folder")
        return showFloatingTextInput(
            context = context,
            title = dialogTitle,
            confirmText = confirmText,
            initialValue = initialTitle?.trim().orEmpty(),
            placeholder = defaultTitle,
            allowBlankWithDefault = defaultTitle,
            requireChangedFrom = null,
            onConfirm = onConfirm
        )
    }

    fun showRenameFolder(
        context: Context,
        currentTitle: String,
        onConfirm: (String) -> Unit
    ): AlertDialog {
        return showFloatingTextInput(
            context = context,
            title = "Rename folder",
            confirmText = "Rename",
            initialValue = currentTitle,
            placeholder = null,
            allowBlankWithDefault = null,
            requireChangedFrom = currentTitle,
            onConfirm = onConfirm
        )
    }

    fun showDeleteConfirm(
        context: Context,
        title: String,
        message: String,
        confirmText: String = "Delete",
        onConfirm: () -> Unit
    ): AlertDialog {
        return showFloatingConfirmDialog(
            context = context,
            title = title,
            message = message,
            confirmText = confirmText,
            dismissText = "Cancel",
            destructive = true,
            onConfirm = onConfirm
        )
    }

    fun showDeleteFolder(
        context: Context,
        folderTitle: String,
        hasContents: Boolean,
        onConfirm: (deletePlaylists: Boolean) -> Unit
    ): AlertDialog {
        val palette = XmlDialogPalette(context)
        var deletePlaylists = false
        val handle = createFloatingXmlDialog(
            context = context,
            palette = palette,
            title = "Delete folder",
            confirmText = "Delete",
            confirmIsDestructive = true,
            dismissText = "Cancel",
            onConfirmClick = { dialog ->
                dialog.dismiss()
                onConfirm(deletePlaylists)
            }
        )
        if (!hasContents) {
            handle.bodyContainer.addView(TextView(context).apply {
                text = "Are you sure you want to delete \"$folderTitle\"?"
                TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
                setTextColor(palette.onSurfaceVariant)
            })
        } else {
            handle.bodyContainer.addView(TextView(context).apply {
                text = "Choose what to do with the playlists inside \"$folderTitle\":"
                TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
                setTextColor(palette.onSurfaceVariant)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = palette.dp(12) }
            })
            lateinit var keepCard: DialogSelectableCardHandle
            lateinit var deleteCard: DialogSelectableCardHandle
            keepCard = createDialogSelectableCard(
                context = context,
                palette = palette,
                label = "Keep playlists",
                iconRes = R.drawable.ic_drive_file_move,
                initialSelected = true,
                subtitle = "Move contained playlists out to the parent level.",
                onClick = {
                    deletePlaylists = false
                    keepCard.setSelected(true)
                    deleteCard.setSelected(false)
                }
            )
            deleteCard = createDialogSelectableCard(
                context = context,
                palette = palette,
                label = "Delete folder and playlists",
                iconRes = R.drawable.ic_delete_forever,
                initialSelected = false,
                subtitle = "Permanently delete the folder and all playlists inside.",
                onClick = {
                    deletePlaylists = true
                    keepCard.setSelected(false)
                    deleteCard.setSelected(true)
                }
            )
            handle.bodyContainer.addView(
                keepCard.view,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = palette.dp(8) }
            )
            handle.bodyContainer.addView(
                deleteCard.view,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }
        handle.dialog.showAdaptiveFloating()
        return handle.dialog
    }

    fun showMoveToFolder(
        context: Context,
        itemTitle: String,
        currentFolderId: String?,
        allFolders: List<PlaylistFolder>,
        disallowedFolderIds: Set<String> = emptySet(),
        onSelectFolder: (String?) -> Unit
    ): AlertDialog {
        val palette = XmlDialogPalette(context)
        val folderEntries = buildFolderTree(allFolders)
        val handle = createFloatingXmlDialog(
            context = context,
            palette = palette,
            title = "Move to folder",
            confirmText = null
        )
        handle.bodyContainer.addView(TextView(context).apply {
            text = "Select destination for \"$itemTitle\":"
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
            setTextColor(palette.onSurfaceVariant)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = palette.dp(12) }
        })
        val isRootSelected = currentFolderId == null
        val rootCard = createDialogSelectableCard(
            context = context,
            palette = palette,
            label = "Root (No folder)",
            iconRes = R.drawable.ic_home,
            initialSelected = isRootSelected,
            subtitle = if (isRootSelected) "Current location" else "Move to the main playlists list",
            onClick = {
                handle.dialog.dismiss()
                onSelectFolder(null)
            }
        )
        handle.bodyContainer.addView(
            rootCard.view,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                if (folderEntries.isNotEmpty()) bottomMargin = palette.dp(8)
            }
        )
        folderEntries.forEachIndexed { index, (folder, depth) ->
            val isSelected = folder.id == currentFolderId
            val isDisabled = folder.id in disallowedFolderIds
            val path = resolveFolderPath(allFolders, folder.id).joinToString(" / ") { it.title }
            val prefix = if (depth > 0) "— ".repeat(depth) else ""
            val card = createDialogSelectableCard(
                context = context,
                palette = palette,
                label = "$prefix${folder.title}",
                iconRes = if (isSelected) R.drawable.ic_folder_open else R.drawable.ic_folder,
                initialSelected = isSelected,
                enabled = !isDisabled,
                subtitle = when {
                    isDisabled -> "Cannot move into self or subfolder"
                    isSelected -> "Current location"
                    else -> path
                },
                onClick = {
                    if (!isDisabled) {
                        handle.dialog.dismiss()
                        onSelectFolder(folder.id)
                    }
                }
            )
            handle.bodyContainer.addView(
                card.view,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (index < folderEntries.lastIndex) bottomMargin = palette.dp(8)
                }
            )
        }
        handle.dialog.showAdaptiveFloating()
        return handle.dialog
    }

    fun showAddToPlaylistSheet(
        context: Context,
        playlists: List<StoredPlaylist>,
        favorites: List<PlaylistTrackEntry> = emptyList(),
        showFavorites: Boolean = false,
        pendingSources: Set<String>,
        dialogTitle: String = "Add to playlist",
        initialNewPlaylistTitle: String? = null,
        onConfirm: (playlistId: String?, newTitle: String) -> Unit,
        onRemoveFromPlaylist: (playlistId: String) -> Unit,
        onDismiss: () -> Unit = {}
    ): AddToPlaylistSheetHandle {
        val prefs = context.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
        val appPrefs = AndroidAppPreferences(prefs)
        val effectiveShowFavorites = if (showFavorites) {
            true
        } else {
            prefs.getBoolean(AppPreferenceKeys.LIBRARY_SHOW_FAVORITES_IN_PLAYLIST_CHOOSER, false)
        }
        val coverGenerationMode = readPlaylistCoverGenerationMode(appPrefs)
        var currentPlaylists = playlists
        var currentFavorites = if (!effectiveShowFavorites) {
            emptyList()
        } else if (favorites.isNotEmpty()) {
            favorites
        } else {
            readPlaylistLibraryState(prefs).favorites
        }

        val palette = XmlDialogPalette(context)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val sheet = BottomSheetDialog(context)
        var query = ""
        var selectedSortMode = PlaylistSortMode.RecentlyUpdated

        val sheetRoot = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                val r = palette.dpf(28f)
                cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
                setColor(palette.surfaceContainerLow)
            }
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val handleBar = View(context).apply {
            setBackgroundResource(R.drawable.bg_pill_drag_handle)
            layoutParams = LinearLayout.LayoutParams(palette.dp(32), palette.dp(4)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = palette.dp(22)
                bottomMargin = palette.dp(22)
            }
        }
        sheetRoot.addView(handleBar)

        fun effectivePlaylists(): List<StoredPlaylist> = if (effectiveShowFavorites) {
            listOf(favoritesAsStoredPlaylist(currentFavorites)) + currentPlaylists
        } else {
            currentPlaylists
        }

        fun sortWithFavoritesFirst(list: List<StoredPlaylist>, mode: PlaylistSortMode): List<StoredPlaylist> {
            val fav = list.firstOrNull { it.id == FAVORITES_PLAYLIST_ID }
            val rest = list.filterNot { it.id == FAVORITES_PLAYLIST_ID }
            val sortedRest = sortStoredPlaylists(rest, mode)
            return if (fav != null) listOf(fav) + sortedRest else sortedRest
        }

        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(palette.dp(16), palette.dp(4), palette.dp(4), palette.dp(4))
        }
        headerRow.addView(TextView(context).apply {
            text = dialogTitle
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_TitleLarge)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            setTextColor(palette.onSurface)
            SiliconTypeface.applyWeight(this, 400, "title-large", 400)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        val newBtn = MaterialButton(
            ContextThemeWrapper(context, com.google.android.material.R.style.Widget_Material3_Button_TextButton)
        ).apply {
            text = "New"
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelLarge)
            SiliconTypeface.applyWeight(this, 500)
            setTextColor(palette.primary)
            setIconResource(R.drawable.ic_add)
            iconSize = palette.dp(18)
            iconPadding = palette.dp(4)
            iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
            iconTint = ColorStateList.valueOf(palette.primary)
            backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
            rippleColor = ColorStateList.valueOf(ColorUtils.setAlphaComponent(palette.primary, 31))
            cornerRadius = palette.dp(20)
            insetTop = 0
            insetBottom = 0
            minHeight = palette.dp(40)
            minimumHeight = palette.dp(40)
            minWidth = 0
            minimumWidth = 0
            setPadding(palette.dp(12), 0, palette.dp(12), 0)
            stateListAnimator = null
            elevation = 0f
            setOnClickListener {
                showNewPlaylist(
                    context = context,
                    existingTitles = effectivePlaylists().map { it.title }.toSet(),
                    initialTitle = initialNewPlaylistTitle,
                    onConfirm = { title -> onConfirm(null, title) }
                )
            }
        }
        headerRow.addView(newBtn)

        val closeBtn = FrameLayout(context).apply {
            contentDescription = "Close"
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(palette.dp(48), palette.dp(48))
            background = xmlRippleDrawable(palette.rippleColor, Color.TRANSPARENT, palette.dpf(24f))
            setOnClickListener { sheet.dismiss() }
            addView(ImageView(context).apply {
                setImageResource(R.drawable.ic_close)
                setTintCompat(palette.onSurface)
                layoutParams = FrameLayout.LayoutParams(palette.dp(24), palette.dp(24), Gravity.CENTER)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            })
        }
        headerRow.addView(closeBtn)
        sheetRoot.addView(headerRow)

        val searchRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(palette.dp(16), palette.dp(4), palette.dp(8), palette.dp(8))
        }
        val (searchTil, searchEdit) = createDialogTextField(
            context = context,
            palette = palette,
            placeholder = "Find playlist",
            cornerRadiusDp = 24f
        )
        searchTil.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        searchTil.setStartIconDrawable(R.drawable.ic_search)
        searchTil.setStartIconTintList(ColorStateList.valueOf(palette.onSurfaceVariant))
        searchTil.endIconMode = com.google.android.material.textfield.TextInputLayout.END_ICON_CUSTOM
        searchTil.setEndIconDrawable(R.drawable.ic_close)
        searchTil.setEndIconTintList(ColorStateList.valueOf(palette.onSurfaceVariant))
        searchTil.endIconContentDescription = "Clear search"
        searchTil.isEndIconVisible = false
        searchTil.setEndIconOnClickListener { searchEdit.setText("") }
        searchEdit.imeOptions = EditorInfo.IME_ACTION_SEARCH
        searchRow.addView(searchTil)

        lateinit var renderList: (animate: Boolean) -> Unit

        val sortBtn = FrameLayout(context).apply {
            contentDescription = "Sort playlists"
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(palette.dp(48), palette.dp(48))
            background = xmlRippleDrawable(palette.rippleColor, Color.TRANSPARENT, palette.dpf(24f))
            addView(ImageView(context).apply {
                setImageResource(R.drawable.ic_swap_vert)
                setTintCompat(palette.onSurface)
                layoutParams = FrameLayout.LayoutParams(palette.dp(24), palette.dp(24), Gravity.CENTER)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            })
            setOnClickListener { anchor ->
                SiliconPopupMenu.show(
                    anchor = anchor,
                    entries = PlaylistSortMode.entries.map { mode ->
                        SiliconPopupMenu.Entry.Action(
                            label = mode.label,
                            iconRes = if (mode == selectedSortMode) R.drawable.ic_check else null,
                            tintIconPrimary = mode == selectedSortMode
                        ) {
                            selectedSortMode = mode
                            renderList(true)
                        }
                    }
                )
            }
        }
        searchRow.addView(sortBtn)
        sheetRoot.addView(searchRow)

        val baseBottomPad = palette.dp(24)
        val listContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(palette.dp(16), 0, palette.dp(16), baseBottomPad)
        }
        val scroll = NestedScrollView(context).apply {
            isFillViewport = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            addView(
                listContainer,
                ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
        }
        sheetRoot.addView(scroll)

        ViewCompat.setOnApplyWindowInsetsListener(sheetRoot) { _, insets ->
            val navBottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            val imeBottom = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            listContainer.setPadding(
                palette.dp(16),
                0,
                palette.dp(16),
                baseBottomPad + maxOf(navBottom, imeBottom)
            )
            insets
        }

        val rowHolders = HashMap<String, ChooserRowHolder>()
        val singleSource = pendingSources.singleOrNull()

        fun showDuplicateConfirm(targetPlaylist: StoredPlaylist) {
            val duplicates = targetPlaylist.entries.filter { entry ->
                pendingSources.any { samePath(entry.source, it) }
            }
            val isSingle = pendingSources.size == 1
            val message = if (isSingle) {
                "This track is already in \"${targetPlaylist.title}\". Do you want to add it again?"
            } else {
                "${duplicates.size} of the ${pendingSources.size} tracks are already in \"${targetPlaylist.title}\". Do you want to add them anyway?"
            }
            val dupPalette = XmlDialogPalette(context)
            val dupRoot = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dupPalette.dpf(28f)
                    setColor(dupPalette.surfaceContainerHigh)
                }
            }
            dupRoot.addView(TextView(context).apply {
                text = if (isSingle) "Already in playlist" else "Duplicate tracks"
                TextViewCompat.setTextAppearance(this, R.style.TextAppearance_SiliconPlayer_HeadlineSmall)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
                setTextColor(dupPalette.onSurface)
                SiliconTypeface.applyWeight(this, 400, "headline-small", 400)
                setPadding(dupPalette.dp(24), dupPalette.dp(24), dupPalette.dp(24), dupPalette.dp(16))
            })
            dupRoot.addView(TextView(context).apply {
                text = message
                TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
                setTextColor(dupPalette.onSurfaceVariant)
                setPadding(dupPalette.dp(24), 0, dupPalette.dp(24), dupPalette.dp(24))
            })
            val dupDialog = MaterialAlertDialogBuilder(context).setView(dupRoot).create()
            val footer = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
                setPadding(dupPalette.dp(24), 0, dupPalette.dp(24), dupPalette.dp(20))
            }
            footer.addView(
                MaterialButton(ContextThemeWrapper(context, com.google.android.material.R.style.Widget_Material3_Button_TextButton)).apply {
                    text = "Cancel"
                    TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelLarge)
                    setTextColor(dupPalette.primary)
                    insetTop = 0
                    insetBottom = 0
                    setOnClickListener { dupDialog.dismiss() }
                }
            )
            footer.addView(
                MaterialButton(ContextThemeWrapper(context, com.google.android.material.R.style.Widget_Material3_Button)).apply {
                    text = "Add anyway"
                    TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelLarge)
                    insetTop = 0
                    insetBottom = 0
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { marginStart = dupPalette.dp(8) }
                    setOnClickListener {
                        dupDialog.dismiss()
                        onConfirm(targetPlaylist.id, "")
                    }
                }
            )
            dupRoot.addView(footer)
            dupDialog.showAdaptiveFloating()
        }

        fun onRowClicked(playlist: StoredPlaylist, contained: Boolean) {
            if (contained) {
                onRemoveFromPlaylist(playlist.id)
            } else {
                val hasDuplicates = playlist.entries.any { entry ->
                    pendingSources.any { samePath(entry.source, it) }
                }
                if (hasDuplicates) {
                    showDuplicateConfirm(playlist)
                } else {
                    onConfirm(playlist.id, "")
                }
            }
        }

        fun obtainRowHolder(playlist: StoredPlaylist, contained: Boolean): ChooserRowHolder {
            val existing = rowHolders[playlist.id]
            if (existing != null) {
                existing.bind(playlist, contained) { onRowClicked(playlist, contained) }
                return existing
            }
            val holder = ChooserRowHolder(context, palette, scope, coverGenerationMode)
            holder.bind(playlist, contained, animateIcon = false) { onRowClicked(playlist, contained) }
            rowHolders[playlist.id] = holder
            return holder
        }

        renderList = { animate ->
            if (animate) {
                TransitionManager.beginDelayedTransition(
                    listContainer,
                    AutoTransition().apply {
                        duration = 200L
                        interpolator = FastOutSlowInInterpolator()
                    }
                )
            }
            val all = effectivePlaylists()
            val savedIn = if (singleSource == null) {
                emptyList()
            } else {
                val matching = all.filter { playlist ->
                    playlist.entries.any { entry -> samePath(entry.source, singleSource) }
                }
                sortWithFavoritesFirst(matching, selectedSortMode)
            }
            val savedInIds = savedIn.map { it.id }.toSet()
            val filtered = sortWithFavoritesFirst(
                if (query.isBlank()) all else all.filter { it.title.contains(query, ignoreCase = true) },
                selectedSortMode
            )
            val otherPlaylists = filtered.filter { it.id !in savedInIds }

            val activeIds = (savedIn + otherPlaylists + filtered).map { it.id }.toSet()
            rowHolders.keys.filter { it !in activeIds }.forEach { removedId ->
                rowHolders.remove(removedId)?.cancelJob()
            }

            listContainer.removeAllViews()

            fun addRowView(playlist: StoredPlaylist, contained: Boolean, topGapDp: Int) {
                val holder = obtainRowHolder(playlist, contained)
                (holder.root.parent as? ViewGroup)?.removeView(holder.root)
                listContainer.addView(
                    holder.root,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply {
                        if (topGapDp > 0) topMargin = palette.dp(topGapDp)
                    }
                )
            }

            when {
                all.isEmpty() -> {
                    listContainer.addView(TextView(context).apply {
                        text = "No playlists yet"
                        TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
                        setTextColor(palette.onSurfaceVariant)
                        gravity = Gravity.CENTER
                        setPadding(0, palette.dp(32), 0, palette.dp(32))
                    })
                }
                query.isNotBlank() -> {
                    if (filtered.isEmpty()) {
                        listContainer.addView(TextView(context).apply {
                            text = "No matching playlists"
                            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
                            setTextColor(palette.onSurfaceVariant)
                            gravity = Gravity.CENTER
                            setPadding(0, palette.dp(24), 0, palette.dp(24))
                        })
                    } else {
                        filtered.forEachIndexed { idx, playlist ->
                            addRowView(
                                playlist = playlist,
                                contained = singleSource != null && playlist.id in savedInIds,
                                topGapDp = if (idx > 0) 4 else 0
                            )
                        }
                    }
                }
                else -> {
                    if (savedIn.isNotEmpty()) {
                        listContainer.addView(TextView(context).apply {
                            text = "Saved in"
                            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_TitleSmall)
                            setTextColor(palette.primary)
                            SiliconTypeface.applyWeight(this, 500, "title-small", 500)
                            setPadding(0, palette.dp(4), 0, palette.dp(2))
                        })
                        savedIn.forEach { playlist ->
                            addRowView(playlist = playlist, contained = true, topGapDp = 4)
                        }
                    }
                    if (savedIn.isNotEmpty() && otherPlaylists.isNotEmpty()) {
                        listContainer.addView(View(context).apply {
                            setBackgroundColor(ColorUtils.setAlphaComponent(palette.outlineVariant, (0.5f * 255f).toInt()))
                            layoutParams = LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                palette.dp(1).coerceAtLeast(1)
                            ).apply {
                                topMargin = palette.dp(8)
                            }
                        })
                        listContainer.addView(TextView(context).apply {
                            text = "Other playlists"
                            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_TitleSmall)
                            setTextColor(palette.onSurfaceVariant)
                            SiliconTypeface.applyWeight(this, 500, "title-small", 500)
                            setPadding(0, palette.dp(8), 0, palette.dp(2))
                        })
                    }
                    otherPlaylists.forEachIndexed { idx, playlist ->
                        addRowView(
                            playlist = playlist,
                            contained = false,
                            topGapDp = if (idx > 0 || savedIn.isNotEmpty()) 4 else 0
                        )
                    }
                }
            }
        }

        searchEdit.doAfterTextChanged { text ->
            val next = text?.toString().orEmpty()
            searchTil.isEndIconVisible = next.isNotEmpty()
            if (next != query) {
                query = next
                renderList(false)
            }
        }

        renderList(false)

        sheet.setContentView(sheetRoot)
        sheet.behavior.apply {
            isFitToContents = true
            skipCollapsed = false
            state = BottomSheetBehavior.STATE_COLLAPSED
        }
        sheet.setOnDismissListener {
            rowHolders.values.forEach { it.cancelJob() }
            scope.cancel()
            onDismiss()
        }
        sheet.setOnShowListener {
            val bottomSheet = sheet.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
                ?: return@setOnShowListener
            bottomSheet.setBackgroundColor(Color.TRANSPARENT)
            val parentView = bottomSheet.parent as? View
            if (parentView != null && parentView.height > 0) {
                val bottomInset = ViewCompat.getRootWindowInsets(bottomSheet)
                    ?.getInsets(WindowInsetsCompat.Type.systemBars())?.bottom ?: 0
                val targetPeek = ((parentView.height * 0.5f).toInt() - bottomInset).coerceAtLeast(0)
                if (sheet.behavior.peekHeight != targetPeek) {
                    sheet.behavior.setPeekHeight(targetPeek, false)
                }
            }
        }
        sheet.show()

        return AddToPlaylistSheetHandle(sheet) { newPlaylists, newFavorites ->
            currentPlaylists = newPlaylists
            if (effectiveShowFavorites) {
                currentFavorites = newFavorites
            }
            renderList(true)
        }
    }

    fun showPlaylistOpenAction(
        context: Context,
        title: String,
        entryCount: Int,
        onPlayNow: () -> Unit,
        onBrowseEntries: () -> Unit,
        onSaveAsPlaylist: (() -> Unit)? = null,
        onDismiss: () -> Unit = {}
    ): AlertDialog {
        val message = if (entryCount == 1) {
            "This playlist contains 1 entry. You can play it immediately or inspect its tracks first."
        } else {
            "This playlist contains $entryCount entries. You can play from the top or inspect its tracks first."
        }
        val palette = XmlDialogPalette(context)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = palette.dpf(28f)
                setColor(palette.surfaceContainerHigh)
            }
        }
        root.addView(TextView(context).apply {
            text = title
            TextViewCompat.setTextAppearance(this, R.style.TextAppearance_SiliconPlayer_HeadlineSmall)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
            setTextColor(palette.onSurface)
            SiliconTypeface.applyWeight(this, 400, "headline-small", 400)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setPadding(palette.dp(24), palette.dp(24), palette.dp(24), palette.dp(16))
        })
        root.addView(TextView(context).apply {
            text = message
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
            setTextColor(palette.onSurfaceVariant)
            setPadding(palette.dp(24), 0, palette.dp(24), palette.dp(24))
        })
        val dialog = MaterialAlertDialogBuilder(context).setView(root).create()
        val textBtnCtx = ContextThemeWrapper(context, com.google.android.material.R.style.Widget_Material3_Button_TextButton)
        fun actionBtn(label: String, onClick: () -> Unit): MaterialButton =
            MaterialButton(textBtnCtx).apply {
                text = label
                TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelLarge)
                SiliconTypeface.applyWeight(this, 500)
                setTextColor(palette.primary)
                backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
                rippleColor = ColorStateList.valueOf(ColorUtils.setAlphaComponent(palette.primary, 31))
                cornerRadius = palette.dp(20)
                insetTop = 0
                insetBottom = 0
                minWidth = 0
                minimumWidth = 0
                setPadding(palette.dp(12), 0, palette.dp(12), 0)
                stateListAnimator = null
                elevation = 0f
                setOnClickListener { onClick() }
            }
        val footer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setPadding(palette.dp(24), 0, palette.dp(24), palette.dp(20))
        }
        val dismissArea = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        if (onSaveAsPlaylist != null) {
            dismissArea.addView(actionBtn("Save") {
                dialog.dismiss()
                onSaveAsPlaylist()
            })
        }
        dismissArea.addView(actionBtn("List tracks") {
            dialog.dismiss()
            onBrowseEntries()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                if (onSaveAsPlaylist != null) marginStart = palette.dp(8)
            }
        })
        dismissArea.addView(actionBtn("Cancel") { dialog.dismiss() }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = palette.dp(8) }
        })
        footer.addView(dismissArea)
        footer.addView(actionBtn("Play") {
            dialog.dismiss()
            onPlayNow()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = palette.dp(8) }
        })
        root.addView(footer)
        dialog.setOnDismissListener { onDismiss() }
        dialog.showAdaptiveFloating()
        return dialog
    }

    private fun showFloatingTextInput(
        context: Context,
        title: String,
        confirmText: String,
        initialValue: String,
        placeholder: String?,
        allowBlankWithDefault: String?,
        requireChangedFrom: String?,
        onConfirm: (String) -> Unit
    ): AlertDialog {
        val palette = XmlDialogPalette(context)
        val (til, edit) = createDialogTextField(
            context = context,
            palette = palette,
            initialValue = initialValue,
            placeholder = placeholder
        )
        fun isValid(text: String): Boolean {
            if (requireChangedFrom != null) {
                return text.isNotBlank() && text.trim() != requireChangedFrom.trim()
            }
            return allowBlankWithDefault != null || text.isNotBlank()
        }
        val handle = createFloatingXmlDialog(
            context = context,
            palette = palette,
            title = title,
            confirmText = confirmText,
            confirmEnabled = isValid(initialValue),
            dismissText = "Cancel",
            onConfirmClick = { dialog ->
                val trimmed = edit.text?.toString()?.trim().orEmpty()
                if (!isValid(trimmed)) return@createFloatingXmlDialog
                val result = if (trimmed.isBlank()) allowBlankWithDefault.orEmpty() else trimmed
                dialog.dismiss()
                onConfirm(result)
            }
        )
        handle.bodyContainer.addView(til)
        edit.doAfterTextChanged { text ->
            val enabled = isValid(text?.toString().orEmpty())
            handle.confirmButton?.isEnabled = enabled
            handle.confirmButton?.alpha = if (enabled) 1f else 0.38f
        }
        handle.dialog.showAdaptiveFloating()
        handle.dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        edit.requestFocus()
        return handle.dialog
    }

    private fun uniqueDefaultTitle(
        existingTitles: Set<String>,
        initialTitle: String?,
        fallback: String
    ): String {
        val base = initialTitle?.trim()?.takeIf { it.isNotBlank() } ?: fallback
        var candidate = base
        var suffix = 2
        while (candidate in existingTitles) {
            candidate = "$base $suffix"
            suffix += 1
        }
        return candidate
    }

    private fun buildFolderTree(allFolders: List<PlaylistFolder>): List<Pair<PlaylistFolder, Int>> {
        val sortedByPinTitle = compareByDescending<PlaylistFolder> { it.isPinned }
            .thenBy { it.title.lowercase() }
        fun walk(parentId: String?, depth: Int): List<Pair<PlaylistFolder, Int>> {
            val result = mutableListOf<Pair<PlaylistFolder, Int>>()
            allFolders.filter { it.parentFolderId == parentId }
                .sortedWith(sortedByPinTitle)
                .forEach { folder ->
                    result.add(folder to depth)
                    result.addAll(walk(folder.id, depth + 1))
                }
            return result
        }
        return walk(null, 0)
    }

    private class ChooserRowHolder(
        private val context: Context,
        private val palette: XmlDialogPalette,
        private val scope: CoroutineScope,
        private val coverGenerationMode: PlaylistCoverGenerationMode
    ) {
        val root: LinearLayout
        private val coverCard: MaterialCardView
        private val coverBackdrop: FrameLayout
        private val coverIcon: ImageView
        private val coverImage: ImageView
        private val titleView: TextView
        private val subtitleView: TextView
        private val actionBtn: FrameLayout
        private val actionIcon: ImageView
        private var coverJob: Job? = null
        private var lastCoverKey: String? = null
        private var lastContained: Boolean? = null

        init {
            root = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                isClickable = true
                isFocusable = true
                background = xmlRippleDrawable(palette.rippleColor, Color.TRANSPARENT, palette.dpf(12f))
                setPadding(0, palette.dp(8), 0, palette.dp(8))
            }
            coverCard = MaterialCardView(context).apply {
                radius = palette.dpf(12f)
                cardElevation = 0f
                strokeWidth = 0
                setCardBackgroundColor(palette.surfaceContainerHighest)
                layoutParams = LinearLayout.LayoutParams(palette.dp(56), palette.dp(56)).apply {
                    marginEnd = palette.dp(12)
                }
            }
            coverBackdrop = FrameLayout(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
            coverIcon = ImageView(context).apply {
                layoutParams = FrameLayout.LayoutParams(palette.dp(30), palette.dp(30), Gravity.CENTER)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            coverImage = ImageView(context).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                isVisible = false
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            coverBackdrop.addView(coverIcon)
            coverBackdrop.addView(coverImage)
            coverCard.addView(coverBackdrop)
            root.addView(coverCard)

            val textCol = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = palette.dp(12)
                }
            }
            titleView = TextView(context).apply {
                TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_TitleMedium)
                setTextColor(palette.onSurface)
                SiliconTypeface.applyWeight(this, 500, "title-medium", 500)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            subtitleView = TextView(context).apply {
                TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodySmall)
                setTextColor(palette.onSurfaceVariant)
                SiliconTypeface.applyWeight(this, 400)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            textCol.addView(titleView)
            textCol.addView(subtitleView)
            root.addView(textCol)

            actionBtn = FrameLayout(context).apply {
                isClickable = true
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(palette.dp(48), palette.dp(48))
                background = xmlRippleDrawable(palette.rippleColor, Color.TRANSPARENT, palette.dpf(24f))
            }
            actionIcon = ImageView(context).apply {
                layoutParams = FrameLayout.LayoutParams(palette.dp(26), palette.dp(26), Gravity.CENTER)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            actionBtn.addView(actionIcon)
            root.addView(actionBtn)
        }

        fun bind(
            playlist: StoredPlaylist,
            contained: Boolean,
            animateIcon: Boolean = true,
            onClick: () -> Unit
        ) {
            titleView.text = playlist.title
            subtitleView.text = when (playlist.entries.size) {
                0 -> "No tracks yet"
                1 -> "1 track"
                else -> "${playlist.entries.size} tracks"
            }
            root.setOnClickListener { onClick() }
            actionBtn.setOnClickListener { onClick() }
            actionBtn.contentDescription = if (contained) "Remove from playlist" else "Add to playlist"

            val previousContained = lastContained
            lastContained = contained
            if (previousContained == null || previousContained == contained || !animateIcon) {
                actionIcon.animate().cancel()
                actionIcon.alpha = 1f
                actionIcon.scaleX = 1f
                actionIcon.scaleY = 1f
                applyActionIcon(contained)
            } else {
                actionIcon.animate().cancel()
                actionIcon.animate()
                    .alpha(0f)
                    .scaleX(0.7f)
                    .scaleY(0.7f)
                    .setDuration(75L)
                    .setListener(object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: Animator) {
                            applyActionIcon(contained)
                            actionIcon.animate()
                                .alpha(1f)
                                .scaleX(1f)
                                .scaleY(1f)
                                .setDuration(120L)
                                .setListener(null)
                                .start()
                        }
                    })
                    .start()
            }

            val iconRes = if (playlist.id == FAVORITES_PLAYLIST_ID) R.drawable.ic_star_filled else R.drawable.ic_library_music
            val coverTint = harmonizedPlaylistTint(root, playlist.iconTintArgb)
            val effectiveIconTint = coverTint ?: palette.primary
            coverCard.setCardBackgroundColor(
                if (coverTint != null) {
                    ColorUtils.compositeColors(
                        ColorUtils.setAlphaComponent(coverTint, (0.18f * 255f).toInt()),
                        palette.surfaceContainerHighest
                    )
                } else {
                    palette.surfaceContainerHighest
                }
            )
            val radial = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    ColorUtils.setAlphaComponent(palette.primary, (0.28f * 255f).toInt()),
                    palette.surfaceContainerHighest
                )
            ).apply {
                gradientType = GradientDrawable.RADIAL_GRADIENT
                gradientRadius = palette.dpf(42f)
                setGradientCenter(0.5f, 0.5f)
            }
            coverIcon.setImageResource(iconRes)
            coverIcon.setTintCompat(effectiveIconTint)

            val coverKey = "${playlist.id}|${playlist.customArtworkUri}|${playlist.autoGenerateCover}|${playlist.entries.take(4).joinToString(",") { it.source }}"
            if (coverKey != lastCoverKey) {
                lastCoverKey = coverKey
                coverJob?.cancel()
                coverImage.isVisible = false
                coverIcon.isVisible = true
                coverBackdrop.background = radial
                if (!playlist.customArtworkUri.isNullOrBlank() ||
                    (playlist.autoGenerateCover && coverGenerationMode != PlaylistCoverGenerationMode.Never && playlist.entries.isNotEmpty())
                ) {
                    coverJob = scope.launch {
                        val bitmap = loadPlaylistCoverBitmap(
                            context = context.applicationContext,
                            entries = playlist.entries,
                            customArtworkUri = playlist.customArtworkUri,
                            autoGenerate = playlist.autoGenerateCover,
                            generationMode = coverGenerationMode
                        )
                        if (isActive && bitmap != null && lastCoverKey == coverKey) {
                            coverImage.setImageBitmap(bitmap)
                            coverImage.isVisible = true
                            coverIcon.isVisible = false
                            coverBackdrop.background = null
                        }
                    }
                }
            }
        }

        private fun applyActionIcon(contained: Boolean) {
            if (contained) {
                actionIcon.setImageResource(R.drawable.ic_check_circle)
                actionIcon.setTintCompat(palette.primary)
            } else {
                actionIcon.setImageResource(R.drawable.ic_add_circle_outline)
                actionIcon.setTintCompat(palette.onSurfaceVariant)
            }
        }

        fun cancelJob() {
            coverJob?.cancel()
            coverJob = null
        }
    }
}
