package com.flopster101.siliconplayer.ui.xml.dialogs

import android.content.Context
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.flopster101.siliconplayer.databinding.DialogTextInputBinding
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder

data class PlaylistChoiceItem(
    val id: String,
    val name: String,
    val subtitle: String = ""
)

data class PlaylistTrackChoiceItem(
    val index: Int,
    val title: String,
    val subtitle: String = "",
    val isCurrent: Boolean = false
)

object PlaylistXmlDialogs {

    fun showNameInput(
        context: Context,
        title: String,
        hint: String,
        initialValue: String = "",
        positiveLabel: String = "Save",
        message: String? = null,
        onConfirm: (String) -> Unit
    ): AlertDialog {
        val binding = DialogTextInputBinding.inflate(LayoutInflater.from(context))
        binding.tilInput.hint = hint
        binding.etInput.setText(initialValue)
        binding.etInput.setSelection(initialValue.length)
        if (!message.isNullOrBlank()) {
            binding.tvDialogMessage.isVisible = true
            binding.tvDialogMessage.text = message
        }

        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(title)
            .setView(binding.root)
            .setNegativeButton("Cancel", null)
            .setPositiveButton(positiveLabel, null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val value = binding.etInput.text?.toString()?.trim().orEmpty()
                if (value.isEmpty()) {
                    binding.tilInput.error = "Name cannot be empty"
                    return@setOnClickListener
                }
                binding.tilInput.error = null
                dialog.dismiss()
                onConfirm(value)
            }
        }
        dialog.show()
        return dialog
    }

    fun showDeleteConfirm(
        context: Context,
        title: String,
        message: String,
        onConfirm: () -> Unit
    ): AlertDialog {
        return MaterialAlertDialogBuilder(context)
            .setTitle(title)
            .setMessage(message)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ -> onConfirm() }
            .show()
    }

    fun showMoveToFolder(
        context: Context,
        folders: List<PlaylistChoiceItem>,
        currentFolderId: String?,
        onSelectFolder: (String?) -> Unit
    ): AlertDialog {
        val labels = (listOf("Root (No folder)") + folders.map { it.name }).toTypedArray()
        val checked = if (currentFolderId == null) 0 else {
            val idx = folders.indexOfFirst { it.id == currentFolderId }
            if (idx >= 0) idx + 1 else 0
        }
        return MaterialAlertDialogBuilder(context)
            .setTitle("Move to folder")
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                val targetId = if (which == 0) null else folders.getOrNull(which - 1)?.id
                onSelectFolder(targetId)
                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    fun showAddToPlaylistSheet(
        context: Context,
        trackTitle: String,
        playlists: List<PlaylistChoiceItem>,
        onSelectPlaylist: (String) -> Unit,
        onCreateNewPlaylist: () -> Unit
    ): BottomSheetDialog {
        val sheet = BottomSheetDialog(context)
        val density = context.resources.displayMetrics.density
        val pad = (16 * density).toInt()

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        root.addView(TextView(context).apply {
            text = "Add to playlist"
            textSize = 18f
        })
        root.addView(TextView(context).apply {
            text = trackTitle
            textSize = 13f
            alpha = 0.72f
            setPadding(0, (4 * density).toInt(), 0, (12 * density).toInt())
        })
        root.addView(MaterialButton(context, null, com.google.android.material.R.attr.materialButtonTonalStyle).apply {
            text = "New playlist"
            setOnClickListener {
                sheet.dismiss()
                onCreateNewPlaylist()
            }
        })

        val rv = RecyclerView(context).apply {
            layoutManager = LinearLayoutManager(context)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (320 * density).toInt()
            )
            adapter = SimpleChoiceAdapter(playlists) { item ->
                sheet.dismiss()
                onSelectPlaylist(item.id)
            }
        }
        root.addView(rv)
        sheet.setContentView(root)
        sheet.show()
        return sheet
    }

    fun showPlaylistTrackSelector(
        context: Context,
        playlistName: String,
        tracks: List<PlaylistTrackChoiceItem>,
        onSelectTrackIndex: (Int) -> Unit
    ): BottomSheetDialog {
        val sheet = BottomSheetDialog(context)
        val density = context.resources.displayMetrics.density
        val pad = (16 * density).toInt()

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, (10 * density).toInt())
        }
        headerRow.addView(TextView(context).apply {
            text = playlistName
            textSize = 18f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        val currentIdx = tracks.indexOfFirst { it.isCurrent }
        val rv = RecyclerView(context).apply {
            layoutManager = LinearLayoutManager(context)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (360 * density).toInt()
            )
            adapter = TrackChoiceAdapter(tracks) { idx ->
                sheet.dismiss()
                onSelectTrackIndex(idx)
            }
        }
        if (currentIdx >= 0) {
            headerRow.addView(MaterialButton(context, null, androidx.appcompat.R.attr.borderlessButtonStyle).apply {
                text = "Current"
                setOnClickListener { rv.scrollToPosition(currentIdx) }
            })
        }
        root.addView(headerRow)
        root.addView(rv)
        sheet.setContentView(root)
        sheet.show()
        if (currentIdx >= 0) rv.scrollToPosition(currentIdx)
        return sheet
    }

    fun showPlaylistOpenAction(
        context: Context,
        fileName: String,
        onPlayNow: () -> Unit,
        onImportPlaylist: () -> Unit
    ): AlertDialog {
        return MaterialAlertDialogBuilder(context)
            .setTitle(fileName)
            .setMessage("Play this playlist immediately or import it into Playlists?")
            .setPositiveButton("Play") { _, _ -> onPlayNow() }
            .setNeutralButton("Import") { _, _ -> onImportPlaylist() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private class SimpleChoiceAdapter(
        private val items: List<PlaylistChoiceItem>,
        private val onClick: (PlaylistChoiceItem) -> Unit
    ) : RecyclerView.Adapter<SimpleChoiceAdapter.VH>() {

        class VH(val view: LinearLayout, val title: TextView, val subtitle: TextView) : RecyclerView.ViewHolder(view)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val ctx = parent.context
            val d = ctx.resources.displayMetrics.density
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding((8 * d).toInt(), (10 * d).toInt(), (8 * d).toInt(), (10 * d).toInt())
                isClickable = true
                isFocusable = true
            }
            val title = TextView(ctx).apply { textSize = 15f }
            val sub = TextView(ctx).apply { textSize = 12f; alpha = 0.7f }
            row.addView(title)
            row.addView(sub)
            return VH(row, title, sub)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = items[position]
            holder.title.text = item.name
            holder.subtitle.text = item.subtitle
            holder.subtitle.isVisible = item.subtitle.isNotBlank()
            holder.view.setOnClickListener { onClick(item) }
        }

        override fun getItemCount(): Int = items.size
    }

    private class TrackChoiceAdapter(
        private val items: List<PlaylistTrackChoiceItem>,
        private val onClick: (Int) -> Unit
    ) : RecyclerView.Adapter<TrackChoiceAdapter.VH>() {

        class VH(val view: LinearLayout, val title: TextView, val subtitle: TextView) : RecyclerView.ViewHolder(view)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val ctx = parent.context
            val d = ctx.resources.displayMetrics.density
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding((8 * d).toInt(), (10 * d).toInt(), (8 * d).toInt(), (10 * d).toInt())
                isClickable = true
                isFocusable = true
            }
            val title = TextView(ctx).apply { textSize = 14f }
            val sub = TextView(ctx).apply { textSize = 12f; alpha = 0.7f }
            row.addView(title)
            row.addView(sub)
            return VH(row, title, sub)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = items[position]
            holder.title.text = if (item.isCurrent) "▶ ${item.title}" else "${item.index + 1}. ${item.title}"
            holder.subtitle.text = item.subtitle
            holder.subtitle.isVisible = item.subtitle.isNotBlank()
            holder.view.setOnClickListener { onClick(item.index) }
        }

        override fun getItemCount(): Int = items.size
    }
}
