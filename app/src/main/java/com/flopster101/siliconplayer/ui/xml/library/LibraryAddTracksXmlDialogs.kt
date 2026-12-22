package com.flopster101.siliconplayer.ui.xml.library

import android.content.Context
import android.graphics.Color
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.flopster101.siliconplayer.AppDefaults
import com.flopster101.siliconplayer.AppPreferenceKeys
import com.flopster101.siliconplayer.BrowserNameSortMode
import com.flopster101.siliconplayer.NetworkNode
import com.flopster101.siliconplayer.NetworkNodeType
import com.flopster101.siliconplayer.NativeBridge
import com.flopster101.siliconplayer.PlaylistTrackEntry
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.data.FileItem
import com.flopster101.siliconplayer.data.FileRepository
import com.flopster101.siliconplayer.effectiveTitle
import com.flopster101.siliconplayer.formatByteCount
import com.flopster101.siliconplayer.inferredDisplayTitleForName
import com.flopster101.siliconplayer.platform.corePreferences
import com.flopster101.siliconplayer.readNetworkNodes
import com.flopster101.siliconplayer.resolveNetworkNodeDisplayTitle
import com.flopster101.siliconplayer.resolveNetworkNodeOpenInput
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
        val currentDesc = currentTrack?.let { entry ->
            val artist = entry.artist?.takeIf { it.isNotBlank() }
            if (artist != null) "${entry.effectiveTitle} • $artist" else entry.effectiveTitle
        } ?: "No track currently playing or queued"
        val labels = arrayOf(
            "Library — Search indexed tracks, albums, and artists",
            "Files & Storage — Browse local device storage",
            "Network & SMB — Browse saved network shares and streams",
            "Direct URL — Stream or audio link from the web",
            "Currently playing — $currentDesc"
        )
        MaterialAlertDialogBuilder(context)
            .setTitle("Add tracks — $playlistTitle")
            .setItems(labels) { _, which ->
                when (which) {
                    0 -> onLibrary()
                    1 -> onStorage()
                    2 -> onNetwork()
                    3 -> onDirectUrl()
                    4 -> if (currentTrack != null) {
                        onAddCurrentTrack()
                    } else {
                        Toast.makeText(context, "No track currently playing or queued", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    fun showDirectUrlEditor(
        context: Context,
        onConfirm: (url: String, title: String?, artist: String?) -> Unit
    ) {
        val density = context.resources.displayMetrics.density
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((24 * density).toInt(), (8 * density).toInt(), (24 * density).toInt(), 0)
        }
        fun addField(hint: String, inputType: Int = InputType.TYPE_CLASS_TEXT): EditText {
            val edit = EditText(context).apply {
                this.hint = hint
                this.inputType = inputType
                isSingleLine = true
            }
            container.addView(edit, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (8 * density).toInt() })
            return edit
        }
        val urlField = addField("Stream or Audio URL", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        val titleField = addField("Title (optional)")
        val artistField = addField("Artist (optional)")
        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle("Add direct URL")
            .setView(container)
            .setPositiveButton("Add", null)
            .setNegativeButton("Cancel", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val url = urlField.text?.toString()?.trim().orEmpty()
                if (url.isEmpty()) {
                    Toast.makeText(context, "URL cannot be empty", Toast.LENGTH_SHORT).show()
                } else {
                    val title = titleField.text?.toString()?.trim().takeUnless { it.isNullOrEmpty() }
                    val artist = artistField.text?.toString()?.trim().takeUnless { it.isNullOrEmpty() }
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
        val density = context.resources.displayMetrics.density
        val prefs = context.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
        val supportedExtensions = runCatching { NativeBridge.getSupportedExtensions().toSet() }.getOrDefault(emptySet())
        val repository = FileRepository(
            supportedExtensions = supportedExtensions,
            prefs = prefs,
            sortArchivesBeforeFiles = true,
            nameSortMode = BrowserNameSortMode.Natural
        )
        val root = File(android.os.Environment.getExternalStorageDirectory().absolutePath)
        var currentDir = root
        val selectedFiles = LinkedHashMap<String, File>()

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((20 * density).toInt(), (8 * density).toInt(), (20 * density).toInt(), 0)
        }
        val pathView = TextView(context).apply {
            setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodySmall)
            setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant))
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
        }
        container.addView(pathView)
        val recycler = RecyclerView(context).apply {
            layoutManager = LinearLayoutManager(context)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (380 * density).toInt()
            )
        }
        container.addView(recycler)

        val adapter = StorageAdapter(density)
        recycler.adapter = adapter
        fun reload() {
            pathView.text = currentDir.absolutePath
            val items = runCatching { repository.getFiles(currentDir) }.getOrDefault(emptyList())
                .filter { it.kind == FileItem.Kind.Directory || it.kind == FileItem.Kind.AudioFile }
            val rows: List<StorageRow> = buildList {
                if (currentDir.absolutePath != root.absolutePath) {
                    val parent = currentDir.parentFile
                    if (parent != null) add(StorageRow(FileItem(parent, "..", true, 0L), isParent = true, isSelected = false))
                }
                items.forEach { item ->
                    add(StorageRow(item, isParent = false, isSelected = selectedFiles.containsKey(item.file.absolutePath)))
                }
            }
            adapter.rows = rows
        }
        adapter.onRowClick = { row ->
            if (row.isParent) {
                currentDir.parentFile?.let { currentDir = it; reload() }
            } else if (row.item.isDirectory) {
                currentDir = row.item.file
                reload()
            } else {
                val path = row.item.file.absolutePath
                if (selectedFiles.containsKey(path)) selectedFiles.remove(path) else selectedFiles[path] = row.item.file
                reload()
            }
        }
        reload()

        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle("Add from Storage")
            .setView(container)
            .setPositiveButton("Add (0)", null)
            .setNegativeButton("Cancel", null)
            .create()
        dialog.setOnShowListener {
            val addButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            fun updateButton() {
                addButton.isEnabled = selectedFiles.isNotEmpty()
                addButton.text = if (selectedFiles.isEmpty()) "Add" else "Add (${selectedFiles.size})"
            }
            updateButton()
            val originalClick = adapter.onRowClick
            adapter.onRowClick = { row ->
                originalClick(row)
                updateButton()
            }
            addButton.setOnClickListener {
                val files = selectedFiles.values.toList()
                dialog.dismiss()
                onConfirmFiles(files)
            }
        }
        dialog.show()
    }

    fun showNetworkPicker(
        context: Context,
        onConfirmEntries: (List<PlaylistTrackEntry>) -> Unit
    ) {
        val prefs = context.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
        val nodes = runCatching { readNetworkNodes(prefs) }
            .getOrDefault(emptyList())
            .filter { it.type == NetworkNodeType.RemoteSource }
        if (nodes.isEmpty()) {
            MaterialAlertDialogBuilder(context)
                .setTitle("Add from Network")
                .setMessage("No saved network sources. Add an SMB server or stream in the Network tab first.")
                .setPositiveButton("OK", null)
                .show()
            return
        }
        val labels = nodes.map { node ->
            val source = resolveNetworkNodeOpenInput(node)?.takeIf { it.isNotBlank() }
                ?: node.source?.takeIf { it.isNotBlank() }
                ?: "No URL configured"
            "${resolveNetworkNodeDisplayTitle(node)}\n$source"
        }.toTypedArray()
        val selected = BooleanArray(nodes.size)
        MaterialAlertDialogBuilder(context)
            .setTitle("Add from Network")
            .setMultiChoiceItems(labels, selected) { _, which, checked -> selected[which] = checked }
            .setPositiveButton("Add") { _, _ ->
                val entries = nodes.filterIndexed { index, _ -> selected[index] }.mapNotNull { node ->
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
            .setNegativeButton("Cancel", null)
            .show()
    }
private class StorageRow(val item: FileItem, val isParent: Boolean, val isSelected: Boolean)
private class StorageAdapter(private val density: Float) : RecyclerView.Adapter<StorageAdapter.VH>() {
    var rows: List<StorageRow> = emptyList()
        set(value) { field = value; notifyDataSetChanged() }
    var onRowClick: (StorageRow) -> Unit = {}
    inner class VH(val root: LinearLayout) : RecyclerView.ViewHolder(root) {
        val check = CheckBox(root.context)
        val icon = ImageView(root.context)
        val title = TextView(root.context)
        val subtitle = TextView(root.context)
        init {
            root.orientation = LinearLayout.HORIZONTAL
            root.gravity = Gravity.CENTER_VERTICAL
            root.setPadding((4 * density).toInt(), (8 * density).toInt(), (4 * density).toInt(), (8 * density).toInt())
            val iconLp = LinearLayout.LayoutParams((24 * density).toInt(), (24 * density).toInt())
            root.addView(icon, iconLp)
            val textColumn = LinearLayout(root.context).apply { orientation = LinearLayout.VERTICAL }
            textColumn.addView(title)
            textColumn.addView(subtitle)
            root.addView(textColumn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = (12 * density).toInt()
            })
            root.addView(check)
        }
    }
    override fun getItemCount(): Int = rows.size
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val root = LinearLayout(parent.context)
        root.layoutParams = RecyclerView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        return VH(root)
    }
    override fun onBindViewHolder(holder: VH, position: Int) {
        val row = rows[position]
        val item = row.item
        holder.title.text = if (row.isParent) ".." else item.name
        holder.subtitle.text = when {
            row.isParent -> "Parent folder"
            item.isDirectory -> "Folder"
            else -> formatByteCount(item.size)
        }
        holder.icon.setImageResource(
            if (item.isDirectory || row.isParent) R.drawable.ic_folder else R.drawable.ic_file_audio
        )
        holder.check.isVisible = !item.isDirectory && !row.isParent
        holder.check.isChecked = row.isSelected
        holder.root.setOnClickListener { onRowClick(row) }
    }
}


}
