package com.flopster101.siliconplayer.ui.xml.browser

import android.content.Context
import android.text.InputType
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout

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
    val password: String = ""
)

object NetworkSourceXmlDialogs {

    fun showAddSourceChooser(
        context: Context,
        onAddSmb: () -> Unit,
        onAddHttp: () -> Unit
    ): AlertDialog {
        val options = arrayOf("SMB / Windows share", "HTTP / Web directory")
        return MaterialAlertDialogBuilder(context)
            .setTitle("Add network source")
            .setItems(options) { _, which ->
                if (which == 0) onAddSmb() else onAddHttp()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    fun showSmbEditor(
        context: Context,
        initial: SmbSourceInput? = null,
        onSave: (SmbSourceInput) -> Unit
    ): AlertDialog {
        val container = buildFormContainer(context)
        val etTitle = addField(container, "Display name", initial?.title.orEmpty())
        val etHost = addField(container, "Host / IP", initial?.host.orEmpty())
        val etShare = addField(container, "Share name", initial?.share.orEmpty())
        val etPath = addField(container, "Subpath (optional)", initial?.path.orEmpty())
        val etUser = addField(container, "Username (optional)", initial?.username.orEmpty())
        val etPass = addField(container, "Password (optional)", initial?.password.orEmpty(), isPassword = true)

        return MaterialAlertDialogBuilder(context)
            .setTitle(if (initial == null) "Add SMB source" else "Edit SMB source")
            .setView(container)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save") { _, _ ->
                val host = etHost.text?.toString()?.trim().orEmpty()
                val share = etShare.text?.toString()?.trim().orEmpty()
                if (host.isNotEmpty() && share.isNotEmpty()) {
                    onSave(
                        SmbSourceInput(
                            title = etTitle.text?.toString()?.trim().orEmpty().ifBlank { "$host/$share" },
                            host = host,
                            share = share,
                            path = etPath.text?.toString()?.trim().orEmpty(),
                            username = etUser.text?.toString()?.trim().orEmpty(),
                            password = etPass.text?.toString().orEmpty()
                        )
                    )
                }
            }
            .show()
    }

    fun showHttpEditor(
        context: Context,
        initial: HttpSourceInput? = null,
        onSave: (HttpSourceInput) -> Unit
    ): AlertDialog {
        val container = buildFormContainer(context)
        val etTitle = addField(container, "Display name", initial?.title.orEmpty())
        val etUrl = addField(container, "Base URL (http:// or https://)", initial?.baseUrl.orEmpty())
        val etUser = addField(container, "Username (optional)", initial?.username.orEmpty())
        val etPass = addField(container, "Password (optional)", initial?.password.orEmpty(), isPassword = true)

        return MaterialAlertDialogBuilder(context)
            .setTitle(if (initial == null) "Add HTTP source" else "Edit HTTP source")
            .setView(container)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save") { _, _ ->
                val url = etUrl.text?.toString()?.trim().orEmpty()
                if (url.isNotEmpty()) {
                    onSave(
                        HttpSourceInput(
                            title = etTitle.text?.toString()?.trim().orEmpty().ifBlank { url },
                            baseUrl = url,
                            username = etUser.text?.toString()?.trim().orEmpty(),
                            password = etPass.text?.toString().orEmpty()
                        )
                    )
                }
            }
            .show()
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
}
