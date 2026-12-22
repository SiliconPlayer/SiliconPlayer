package com.flopster101.siliconplayer.ui.xml.dialogs

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.widget.ImageViewCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.databinding.ItemStorageLocationChipBinding
import com.flopster101.siliconplayer.databinding.SheetStorageFilePickerBinding
import com.flopster101.siliconplayer.ui.screens.formatFileSize
import com.flopster101.siliconplayer.inferredDisplayTitleForName
import com.flopster101.siliconplayer.platform.PlatformStorageLocation
import com.flopster101.siliconplayer.platform.StorageLocationKind
import com.flopster101.siliconplayer.platform.detectAndroidStorageLocations
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import java.io.File

internal object StorageFilePickerXmlSheet {

    private data class Descriptor(
        val rootPath: String,
        val label: String,
        @DrawableRes val iconRes: Int
    )

    private data class Row(
        val file: File,
        val isDirectory: Boolean
    )

    fun show(
        context: Context,
        title: String = "Select File",
        initialDirectory: File? = null,
        singleSelect: Boolean = true,
        fileFilter: (File) -> Boolean = { true },
        @DrawableRes fileIcon: Int = R.drawable.ic_music_note,
        emptyText: String = "No folders or supported files",
        onConfirmFiles: (List<File>) -> Unit,
        onDismiss: () -> Unit = {}
    ): BottomSheetDialog {
        val binding = SheetStorageFilePickerBinding.inflate(LayoutInflater.from(context))
        binding.tvStoragePickerTitle.text = title
        binding.btnStoragePickerConfirm.isVisible = false
        binding.btnStoragePickerSelectAll.isVisible = false

        val descriptors = detectAndroidStorageLocations(context).map { location ->
            Descriptor(
                rootPath = location.directory.absolutePath,
                label = when (location.kind) {
                    StorageLocationKind.ROOT -> "/"
                    StorageLocationKind.INTERNAL -> "Internal storage"
                    StorageLocationKind.USER_HOME -> location.name
                    StorageLocationKind.SD -> "SD card"
                    StorageLocationKind.USB -> "USB"
                },
                iconRes = when (location.kind) {
                    StorageLocationKind.ROOT -> R.drawable.ic_tag_hash
                    StorageLocationKind.INTERNAL -> R.drawable.ic_smartphone
                    StorageLocationKind.USER_HOME -> R.drawable.ic_folder
                    StorageLocationKind.SD -> R.drawable.ic_save
                    StorageLocationKind.USB -> R.drawable.ic_save
                }
            )
        }
        fun chooseInitialDirectory(): File {
            if (initialDirectory != null && initialDirectory.exists() && initialDirectory.canRead()) {
                return if (initialDirectory.isDirectory) initialDirectory else initialDirectory.parentFile ?: initialDirectory
            }
            val preferredPath = descriptors.firstOrNull { it.rootPath != "/" }?.rootPath ?: descriptors.firstOrNull()?.rootPath
            val fallback = preferredPath?.let(::File)
            return if (fallback != null && fallback.exists() && fallback.canRead()) fallback
            else File("/")
        }

        var currentDirectory = chooseInitialDirectory()
        val selectedFiles = LinkedHashMap<String, File>()
        lateinit var adapter: StorageRowsAdapter

        val sheet = BottomSheetDialog(context)
        val height = (context.resources.displayMetrics.heightPixels * 0.88f).toInt()
        binding.root.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            height
        )
        binding.root.minimumHeight = height

        val chips = mutableListOf<Pair<ItemStorageLocationChipBinding, Descriptor>>()
        var updatingChips = false
        lateinit var updateChips: () -> Unit
        lateinit var reload: () -> Unit
        if (descriptors.size > 1) {
            binding.scrollStoragePickerLocations.isVisible = true
            descriptors.forEach { descriptor ->
                val chipBinding = ItemStorageLocationChipBinding.inflate(
                    LayoutInflater.from(context),
                    binding.chipGroupStoragePickerLocations,
                    false
                )
                chipBinding.root.text = descriptor.label
                chipBinding.root.setChipIconResource(descriptor.iconRes)
                chipBinding.root.isChipIconVisible = true
                chipBinding.root.isCheckedIconVisible = false
                chipBinding.root.isCheckable = true
                chipBinding.root.isChecked = currentDirectory.absolutePath.startsWith(descriptor.rootPath)
                chipBinding.root.setOnClickListener {
                    val root = File(descriptor.rootPath)
                    if (root.exists() && root.canRead()) {
                        currentDirectory = root
                        reload()
                    } else {
                        updateChips()
                    }
                }
                binding.chipGroupStoragePickerLocations.addView(chipBinding.root)
                chips += chipBinding to descriptor
            }
        }

        updateChips = {
            updatingChips = true
            chips.forEach { (chip, descriptor) ->
                chip.root.isChecked = currentDirectory.absolutePath.startsWith(descriptor.rootPath)
            }
            updatingChips = false
        }

        fun updateHeader() {
            val count = selectedFiles.size
            val showConfirm = !singleSelect && count > 0
            binding.btnStoragePickerConfirm.isVisible = showConfirm
            if (showConfirm) binding.btnStoragePickerConfirm.text = "Select ($count)"
            val filesInDir = adapter.rows.filterNot { it.isDirectory }
            val allSelected = filesInDir.isNotEmpty() && filesInDir.all { selectedFiles.containsKey(it.file.absolutePath) }
            binding.btnStoragePickerSelectAll.isVisible = !singleSelect && filesInDir.isNotEmpty()
            binding.btnStoragePickerSelectAll.text = if (allSelected) "Deselect folder" else "Select all"
        }

        reload = {
            binding.tvStoragePickerDirName.text = currentDirectory.name.ifBlank { currentDirectory.absolutePath }
            binding.tvStoragePickerDirPath.text = currentDirectory.absolutePath
            val parent = currentDirectory.parentFile
            val canGoUp = parent != null && currentDirectory.absolutePath != "/"
            binding.btnStoragePickerUp.isEnabled = canGoUp
            binding.btnStoragePickerUp.alpha = if (canGoUp) 1f else 0.38f

            val raw = runCatching { currentDirectory.listFiles().orEmpty() }.getOrDefault(emptyArray())
            val dirs = raw
                .filter { it.isDirectory && !it.name.startsWith(".") }
                .sortedWith { a, b -> a.name.compareTo(b.name, ignoreCase = true) }
            val files = raw
                .filter { !it.isDirectory && !it.name.startsWith(".") && fileFilter(it) }
                .sortedWith { a, b -> a.name.compareTo(b.name, ignoreCase = true) }
            val rows = (dirs + files).map { Row(it, it.isDirectory) }
            adapter.rows = rows
            binding.rvStoragePickerFiles.isVisible = rows.isNotEmpty()
            binding.tvStoragePickerEmpty.isVisible = rows.isEmpty()
            binding.tvStoragePickerEmpty.text = emptyText
            updateChips()
            updateHeader()
        }

        adapter = StorageRowsAdapter(
            context = context,
            fileIcon = fileIcon,
            singleSelect = singleSelect,
            isSelected = { selectedFiles.containsKey(it.absolutePath) },
            onClick = { row ->
                if (row.isDirectory) {
                    if (row.file.canRead()) {
                        currentDirectory = row.file
                        reload()
                    }
                } else if (singleSelect) {
                    sheet.dismiss()
                    onConfirmFiles(listOf(row.file))
                } else {
                    val key = row.file.absolutePath
                    if (selectedFiles.containsKey(key)) selectedFiles.remove(key) else selectedFiles[key] = row.file
                    adapter.notifyDataSetChanged()
                    updateHeader()
                }
            }
        )
        binding.rvStoragePickerFiles.layoutManager = LinearLayoutManager(context)
        binding.rvStoragePickerFiles.adapter = adapter

        binding.btnStoragePickerClose.setOnClickListener { sheet.dismiss() }
        binding.btnStoragePickerUp.setOnClickListener {
            val parent = currentDirectory.parentFile
            if (parent != null && parent.canRead()) {
                currentDirectory = parent
                reload()
            }
        }
        binding.btnStoragePickerConfirm.setOnClickListener {
            if (selectedFiles.isNotEmpty()) {
                val result = selectedFiles.values.toList()
                sheet.dismiss()
                onConfirmFiles(result)
            }
        }
        binding.btnStoragePickerSelectAll.setOnClickListener {
            val filesInDir = adapter.rows.filterNot { it.isDirectory }
            val allSelected = filesInDir.isNotEmpty() && filesInDir.all { selectedFiles.containsKey(it.file.absolutePath) }
            if (allSelected) {
                filesInDir.forEach { selectedFiles.remove(it.file.absolutePath) }
            } else {
                filesInDir.forEach { selectedFiles[it.file.absolutePath] = it.file }
            }
            adapter.notifyDataSetChanged()
            updateHeader()
        }

        sheet.setOnDismissListener { onDismiss() }
        sheet.setContentView(binding.root)
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheet.behavior.skipCollapsed = true
        sheet.show()
        reload()
        return sheet
    }

    private class StorageRowsAdapter(
        private val context: Context,
        @DrawableRes private val fileIcon: Int,
        private val singleSelect: Boolean,
        private val isSelected: (File) -> Boolean,
        private val onClick: (Row) -> Unit
    ) : RecyclerView.Adapter<StorageRowsAdapter.VH>() {
        var rows: List<Row> = emptyList()
            set(value) {
                field = value
                notifyDataSetChanged()
            }

        class VH(
            val root: LinearLayout,
            val icon: ImageView,
            val title: TextView,
            val subtitle: TextView,
            val check: CheckBox,
            val chevron: ImageView
        ) : RecyclerView.ViewHolder(root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val d = context.resources.displayMetrics.density
            val root = LinearLayout(context).apply {
                layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding((12 * d).toInt(), (6 * d).toInt(), (12 * d).toInt(), (6 * d).toInt())
                isClickable = true
                isFocusable = true
                val tv = TypedValue()
                context.theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
                setBackgroundResource(tv.resourceId)
            }
            val iconCard = MaterialCardView(context).apply {
                layoutParams = LinearLayout.LayoutParams((42 * d).toInt(), (42 * d).toInt())
                radius = 8 * d
                cardElevation = 0f
                strokeWidth = 0
                setCardBackgroundColor(
                    MaterialColors.getColor(this, com.google.android.material.R.attr.colorSurfaceContainerHigh)
                )
            }
            val icon = ImageView(context).apply {
                layoutParams = android.widget.FrameLayout.LayoutParams((22 * d).toInt(), (22 * d).toInt(), Gravity.CENTER)
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            iconCard.addView(icon)
            val column = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = (12 * d).toInt()
                }
            }
            val title = TextView(context).apply {
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge)
                setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface))
                includeFontPadding = false
            }
            val subtitle = TextView(context).apply {
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodySmall)
                setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant))
                includeFontPadding = false
            }
            column.addView(title)
            column.addView(subtitle)
            val check = CheckBox(context).apply {
                isClickable = false
                isFocusable = false
                buttonTintList = ColorStateList.valueOf(
                    MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary)
                )
            }
            val chevron = ImageView(context).apply {
                layoutParams = LinearLayout.LayoutParams((20 * d).toInt(), (20 * d).toInt())
                setImageResource(R.drawable.ic_chevron_right)
                scaleType = ImageView.ScaleType.FIT_CENTER
                ImageViewCompat.setImageTintList(
                    this,
                    ColorStateList.valueOf(
                        MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant)
                    )
                )
            }
            root.addView(iconCard)
            root.addView(column)
            root.addView(check)
            root.addView(chevron)
            return VH(root, icon, title, subtitle, check, chevron)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val row = rows[position]
            val d = context.resources.displayMetrics.density
            if (row.isDirectory) {
                holder.icon.setImageResource(R.drawable.ic_folder)
                ImageViewCompat.setImageTintList(
                    holder.icon,
                    ColorStateList.valueOf(MaterialColors.getColor(holder.icon, androidx.appcompat.R.attr.colorPrimary))
                )
                holder.title.text = row.file.name
                holder.subtitle.text = ""
                holder.subtitle.visibility = View.GONE
                holder.check.visibility = View.GONE
                holder.chevron.visibility = View.VISIBLE
            } else {
                holder.icon.setImageResource(fileIcon)
                ImageViewCompat.setImageTintList(
                    holder.icon,
                    ColorStateList.valueOf(
                        MaterialColors.getColor(holder.icon, com.google.android.material.R.attr.colorOnSurfaceVariant)
                    )
                )
                holder.title.text = inferredDisplayTitleForName(row.file.name)
                val ext = row.file.name.substringAfterLast('.', "").uppercase()
                val size = formatFileSize(row.file.length())
                holder.subtitle.text = if (ext.isNotEmpty()) "$ext • $size" else size
                holder.subtitle.visibility = View.VISIBLE
                holder.check.visibility = if (singleSelect) View.GONE else View.VISIBLE
                holder.chevron.visibility = View.GONE
                holder.check.isChecked = isSelected(row.file)
            }
            holder.root.setOnClickListener { onClick(row) }
        }

        override fun getItemCount(): Int = rows.size
    }
}
