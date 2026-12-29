package com.flopster101.siliconplayer.ui.xml.browser

import android.content.Context
import android.text.InputType
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import androidx.core.widget.doAfterTextChanged
import androidx.core.widget.TextViewCompat
import android.widget.ScrollView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.flopster101.siliconplayer.discoverSmbHostsOnLocalNetwork
import com.flopster101.siliconplayer.SmbDiscoveredHost

data class FolderSourceInput(
    val title: String
)

data class SmbSourceInput(
    val title: String,
    val host: String,
    val share: String,
    val path: String = "",
    val username: String = "",
    val password: String = ""
)

data class HttpSourceInput(
    val title: String,
    val baseUrl: String,
    val username: String = "",
    val password: String = "",
    val treatAsRoot: Boolean = true
)

object NetworkSourceXmlDialogs {

    fun showFolderEditor(
        context: Context,
        initial: FolderSourceInput? = null,
        onSave: (FolderSourceInput) -> Unit
    ): AlertDialog {
        val container = buildFormContainer(context)
        val etName = addField(container, "Folder name", initial?.title.orEmpty())
        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(if (initial == null) "Create folder" else "Edit folder")
            .setView(ScrollView(context).apply { addView(container) })
            .setNegativeButton("Cancel", null)
            .setPositiveButton(if (initial == null) "Create" else "Save", null)
            .create()
        dialog.setOnShowListener {
            val button = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            fun update() {
                button.isEnabled = !etName.text?.toString().isNullOrBlank()
            }
            update()
            etName.doAfterTextChanged { update() }
            button.setOnClickListener {
                val name = etName.text?.toString()?.trim().orEmpty()
                if (name.isNotEmpty()) {
                    dialog.dismiss()
                    onSave(FolderSourceInput(name))
                }
            }
        }
        dialog.show()
        return dialog
    }

    fun showRemoteSourceEditor(
        context: Context,
        initialName: String = "",
        initialPath: String = "",
        editing: Boolean = false,
        onSave: (title: String, source: String) -> Unit
    ): AlertDialog {
        val container = buildFormContainer(context)
        val etTitle = addField(container, "Name (optional)", initialName)
        val etPath = addField(container, "URL or path", initialPath)
        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(if (editing) "Edit remote source" else "Add remote source")
            .setView(ScrollView(context).apply { addView(container) })
            .setNegativeButton("Cancel", null)
            .setPositiveButton(if (editing) "Save" else "Add", null)
            .create()
        dialog.setOnShowListener {
            val button = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            fun update() {
                button.isEnabled = !etPath.text?.toString().isNullOrBlank()
            }
            update()
            etPath.doAfterTextChanged { update() }
            button.setOnClickListener {
                val source = etPath.text?.toString()?.trim().orEmpty()
                if (source.isNotEmpty()) {
                    dialog.dismiss()
                    onSave(etTitle.text?.toString()?.trim().orEmpty(), source)
                }
            }
        }
        dialog.show()
        return dialog
    }

    fun showSmbEditor(
        context: Context,
        initial: SmbSourceInput? = null,
        scope: CoroutineScope? = null,
        onSave: (SmbSourceInput) -> Unit
    ): AlertDialog {
        val container = buildFormContainer(context)
        val etTitle = addField(container, "Name (optional)", initial?.title.orEmpty())
        val etHost = addField(container, "Host", initial?.host.orEmpty())
        val etShare = addField(container, "Share (optional)", initial?.share.orEmpty())
        val etPath = addField(container, "Path inside share (optional)", initial?.path.orEmpty())
        val etUser = addField(container, "Username (optional)", initial?.username.orEmpty())
        val etPass = addPasswordField(container, "Password (optional)", initial?.password.orEmpty())

        val builder = MaterialAlertDialogBuilder(context)
            .setTitle(if (initial == null) "Add SMB share" else "Edit SMB share")
            .setView(ScrollView(context).apply { addView(container) })
            .setNegativeButton("Cancel", null)
            .setNeutralButton("Scan", null)
            .setPositiveButton(if (initial == null) "Add" else "Save", null)
        val dialog = builder.create()
        dialog.setOnShowListener {
            val button = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            fun update() {
                button.isEnabled = (etHost.text?.toString()?.trim().orEmpty().isNotEmpty())
            }
            update()
            etHost.doAfterTextChanged { update() }
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                if (scope == null) return@setOnClickListener
                showSmbHostScanDialog(context, scope) { host ->
                    etHost.setText(host)
                }
            }
            button.setOnClickListener {
                val host = etHost.text?.toString()?.trim().orEmpty()
                if (host.isNotEmpty()) {
                    dialog.dismiss()
                    onSave(
                        SmbSourceInput(
                            title = etTitle.text?.toString()?.trim().orEmpty(),
                            host = host,
                            share = etShare.text?.toString()?.trim().orEmpty(),
                            path = etPath.text?.toString()?.trim().orEmpty(),
                            username = etUser.text?.toString()?.trim().orEmpty(),
                            password = etPass.text?.toString().orEmpty()
                        )
                    )
                }
            }
        }
        dialog.show()
        return dialog
    }

    fun showHttpEditor(
        context: Context,
        initial: HttpSourceInput? = null,
        onSave: (HttpSourceInput) -> Unit
    ): AlertDialog {
        val container = buildFormContainer(context)
        val density = context.resources.displayMetrics.density
        val etTitle = addField(container, "Name (optional)", initial?.title.orEmpty())
        val etUrl = addField(container, "Server URL", initial?.baseUrl.orEmpty())
        val etUser = addField(container, "Username (optional)", initial?.username.orEmpty())
        val etPass = addPasswordField(container, "Password (optional)", initial?.password.orEmpty())
        val checkRoot = CheckBox(context).apply {
            text = "Treat URL directory as browser root"
            isChecked = initial?.treatAsRoot ?: true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (4 * density).toInt()
                bottomMargin = (4 * density).toInt()
            }
        }
        container.addView(checkRoot)

        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(if (initial == null) "Add HTTP/HTTPS server" else "Edit HTTP/HTTPS server")
            .setView(ScrollView(context).apply { addView(container) })
            .setNegativeButton("Cancel", null)
            .setPositiveButton(if (initial == null) "Add" else "Save", null)
            .create()
        dialog.setOnShowListener {
            val button = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            fun update() {
                val url = etUrl.text?.toString()?.trim().orEmpty()
                button.isEnabled = url.isNotEmpty() &&
                    (url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true))
            }
            update()
            etUrl.doAfterTextChanged { update() }
            button.setOnClickListener {
                val url = etUrl.text?.toString()?.trim().orEmpty()
                if (url.isNotEmpty()) {
                    dialog.dismiss()
                    onSave(
                        HttpSourceInput(
                            title = etTitle.text?.toString()?.trim().orEmpty(),
                            baseUrl = url,
                            username = etUser.text?.toString()?.trim().orEmpty(),
                            password = etPass.text?.toString().orEmpty(),
                            treatAsRoot = checkRoot.isChecked
                        )
                    )
                }
            }
        }
        dialog.show()
        return dialog
    }

    fun showSmbHostScanDialog(
        context: Context,
        scope: CoroutineScope,
        onSelect: (String) -> Unit
    ): AlertDialog {
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val d = context.resources.displayMetrics.density
            setPadding((20 * d).toInt(), (12 * d).toInt(), (20 * d).toInt(), (4 * d).toInt())
        }
        val status = android.widget.TextView(context).apply {
            text = "Scanning local network…"
        }
        container.addView(status)
        val entriesContainer = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        container.addView(entriesContainer)
        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle("Scan SMB hosts")
            .setView(ScrollView(context).apply { addView(container) })
            .setNegativeButton("Cancel", null)
            .setNeutralButton("Refresh", null)
            .create()
        val density = context.resources.displayMetrics.density
        var scanJob: kotlinx.coroutines.Job? = null
        fun startScan() {
            scanJob?.cancel()
            entriesContainer.removeAllViews()
            status.text = "Scanning local network…"
            status.visibility = android.view.View.VISIBLE
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.isEnabled = false
            scanJob = scope.launch {
                val result = withContext(Dispatchers.IO) { discoverSmbHostsOnLocalNetwork() }
                if (!dialog.isShowing) return@launch
                dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.isEnabled = true
                result.onSuccess { hosts ->
                    renderScanEntries(context, entriesContainer, status, hosts, density) { host ->
                        dialog.dismiss()
                        onSelect(host)
                    }
                }.onFailure { error ->
                    status.text = error.message?.takeIf { it.isNotBlank() } ?: "Unable to scan hosts."
                }
            }
        }
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener { startScan() }
            startScan()
        }
        dialog.setOnDismissListener { scanJob?.cancel() }
        dialog.show()
        return dialog
    }

    private fun renderScanEntries(
        context: Context,
        container: LinearLayout,
        status: android.widget.TextView,
        hosts: List<SmbDiscoveredHost>,
        density: Float,
        onSelect: (String) -> Unit
    ) {
        status.text = if (hosts.isEmpty()) "No hosts found on the local network." else "Found ${hosts.size} host(s). Tap to use."
        hosts.forEach { host ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                isClickable = true
                isFocusable = true
                setPadding((4 * density).toInt(), (10 * density).toInt(), (4 * density).toInt(), (10 * density).toInt())
            }
            val title = android.widget.TextView(context).apply {
                text = host.hostName
                TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodyLarge)
                setTextColor(com.google.android.material.color.MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface))
            }
            val subtitle = android.widget.TextView(context).apply {
                val sub = if (!host.mdnsHostName.isNullOrBlank()) {
                    "${host.mdnsHostName} • ${host.ipAddress}"
                } else host.ipAddress
                text = sub
                TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodySmall)
                setTextColor(com.google.android.material.color.MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant))
            }
            row.addView(title)
            row.addView(subtitle)
            row.setOnClickListener { onSelect(host.connectionHost) }
            container.addView(row)
        }
    }

    private fun buildFormContainer(context: Context): LinearLayout {
        val d = context.resources.displayMetrics.density
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((20 * d).toInt(), (12 * d).toInt(), (20 * d).toInt(), (4 * d).toInt())
        }
    }

    private fun addField(
        parent: LinearLayout,
        hintText: String,
        value: String,
        isPassword: Boolean = false
    ): TextInputEditText {
        val ctx = parent.context
        val d = ctx.resources.displayMetrics.density
        val til = TextInputLayout(
            ctx,
            null,
            com.google.android.material.R.attr.textInputOutlinedStyle
        ).apply {
            hint = hintText
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (8 * d).toInt() }
        }
        val edit = TextInputEditText(til.context).apply {
            setText(value)
            maxLines = 1
            if (isPassword) {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            }
        }
        til.addView(edit)
        parent.addView(til)
        return edit
    }

    private fun addPasswordField(
        parent: LinearLayout,
        hintText: String,
        value: String
    ): TextInputEditText {
        val ctx = parent.context
        val d = ctx.resources.displayMetrics.density
        val til = TextInputLayout(
            ctx,
            null,
            com.google.android.material.R.attr.textInputOutlinedStyle
        ).apply {
            hint = hintText
            endIconMode = TextInputLayout.END_ICON_PASSWORD_TOGGLE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (8 * d).toInt() }
        }
        val edit = TextInputEditText(til.context).apply {
            setText(value)
            maxLines = 1
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        til.addView(edit)
        parent.addView(til)
        return edit
    }
}
